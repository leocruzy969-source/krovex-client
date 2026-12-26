package com.krovex.client.features.world;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Lobby together: the line of one player to the Lobby a host shows (their own, or a friend's). Plain Java, no Minecraft classes. When the line
 * drops it is made again quietly, and only when that does not work it is over. Everything that comes in is handed to one {@link Event} listener,
 * from threads of the line and one after the other; sending never blocks.
 */
public final class LobbyTunnel implements AutoCloseable {
    /** uuid without dashes. */
    public record Person(String uuid, String name, boolean host) {}

    public sealed interface Event {}
    /** The line stands (again): who is there (you too), and the host's place. */
    public record Here(String you, List<Person> people, String scene, String sky) implements Event {}
    public record Came(Person who) implements Event {}
    public record Gone(String uuid) implements Event {}
    public record Place(String scene, String sky) implements Event {}
    /** {@code at} = System.nanoTime when it arrived. */
    public record Moved(String uuid, float[] v, long at) implements Event {}
    public record Did(String uuid, String what, String id, float[] v) implements Event {}
    /** It is over: once, last, not after close(). {@code wrong} = something failed (else the host closed the Lobby or removed you). */
    public record Ended(String reason, boolean wrong) implements Event {}

    /** The host's last word: visitors go home at once. Without it a missing host is only a broken line that may come back. */
    static final String BYE = "lobby:bye";

    private static final String NOT_SIGNED_IN = "Could not sign in to the Krovex server. Try again in a moment.";
    private static final String FULL_OR_DOWN = "The Krovex server is full for today or down. Try again later.", NO_CONNECTION = "No connection to the Krovex server.";
    private static final long HOST_GIVE_UP = 45_000_000_000L, GUEST_GIVE_UP = Long.getLong("krovex.lobbyWait", 20_000L) * 1_000_000L;      // ns without a line
    private static final long HELD = 10_000_000_000L;                       // a line that breaks sooner does not count as being back
    private static final long[] WAITS = {400, 800, 1500, 2500, 4000};

    private final String base, path, hostName;
    private final boolean hosting;
    private final Supplier<String> token;
    private final Runnable badToken;
    private final Consumer<Event> events;
    private final String session = UUID.randomUUID().toString();
    private final Thread runner;

    private final Object lock = new Object();
    /** From here on: under the lock. */
    private String opening, told;                  // the host's "open": as it should be, and what this line was told last
    private final Set<String> removed = new LinkedHashSet<>();
    private WorldLine line;
    private boolean closed, online, confirmed;

    /**
     * Opens your own Lobby. {@code token} may block and gives null when the sign-in did not work; {@code badToken} = the server does not know it
     * (any more), so the next one must be a new one.
     */
    public static LobbyTunnel host(String base, Supplier<String> token, Runnable badToken, boolean walkIn, String scene, String sky, Consumer<Event> events) {
        LobbyTunnel t = new LobbyTunnel(true, base, "/lobby/host", "", token, badToken, events);
        t.show(walkIn, scene, sky);
        t.runner.start();
        return t;
    }

    /** Visits this friend. */
    public static LobbyTunnel visit(String base, Supplier<String> token, Runnable badToken, String uuid, String name, Consumer<Event> events) {
        LobbyTunnel t = new LobbyTunnel(false, base, "/lobby/join/" + WorldLine.bare(uuid), name, token, badToken, events);
        t.runner.start();
        return t;
    }

    private LobbyTunnel(boolean hosting, String base, String path, String hostName, Supplier<String> token, Runnable badToken, Consumer<Event> events) {
        this.base = base;
        this.path = path;
        this.hostName = hostName;
        this.hosting = hosting;
        this.token = token;
        this.badToken = badToken;
        this.events = events;
        this.runner = WorldLine.thread("lobby", this::run);
    }

    // ---- sending (any thread; what cannot be sent now is dropped, but the place and who was removed are told when the line is back)

    /** The host: who may walk in, and the place. */
    public void show(boolean walkIn, String scene, String sky) {
        JsonObject o = about("open");
        o.addProperty("s", session);
        o.addProperty("walkIn", walkIn);
        o.addProperty("scene", scene);
        o.addProperty("sky", sky);
        synchronized (lock) {
            opening = o.toString();
            if (line != null && online) tellOpening();
        }
    }

    /** Under the lock, with a line. */
    private void tellOpening() {
        if (opening.equals(told)) return;
        told = opening;
        line.text(JsonParser.parseString(opening).getAsJsonObject());
    }

    /** The host: this visitor goes home, and needs a new invite. */
    public void remove(String uuid) {
        String who = WorldLine.bare(uuid);
        synchronized (lock) {
            if (line != null && online) line.text(kick(who)); else removed.add(who);
        }
    }

    /** True = it is on its way. */
    public boolean move(float[] v) {
        JsonObject o = about("m");
        o.add("v", numbers(v));
        return send(o);
    }

    /** {@code to} null = for everybody; only the host may name somebody. */
    public boolean act(String what, String id, float[] v, String to) {
        JsonObject o = about("a");
        o.addProperty("w", what);
        o.addProperty("i", id);
        o.add("v", numbers(v));
        if (to != null) o.addProperty("to", to);
        return send(o);
    }

    private boolean send(JsonObject o) {
        synchronized (lock) {
            if (line == null || !online) return false;
            line.text(o);
            return true;
        }
    }

    public boolean online() { synchronized (lock) { return online && !closed; } }

    /** Ends it and returns at once; nothing is told any more. A host's visitors go home. */
    @Override
    public void close() {
        synchronized (lock) {
            if (closed) return;
            if (hosting) act(BYE, "", new float[4], null);
            closed = true;
            lock.notifyAll();
        }
    }

    /** The game stops: gives the goodbye this long to get out. */
    public void close(long millis) {
        close();
        try { runner.join(millis); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
    }

    private static JsonObject about(String what) {
        JsonObject o = new JsonObject();
        o.addProperty("t", what);
        return o;
    }

    private static JsonObject kick(String uuid) {
        JsonObject o = about("kick");
        o.addProperty("uuid", uuid);
        return o;
    }

    private static JsonArray numbers(float[] v) {
        JsonArray a = new JsonArray();
        for (float f : v) {
            double d = Float.isFinite(f) ? Math.round(f * 1000.0) / 1000.0 : 0;
            if (d == Math.rint(d)) a.add((long) d); else a.add(d);
        }
        return a;
    }

    // ---- the line

    private void run() {
        String reason = "";
        boolean wrong = true, signedAgain = false;
        long lost = System.nanoTime(), since;                              // without a line that held since then
        int tries = 0;
        try {
            while (true) {
                String key = null;
                try { key = token.get(); } catch (RuntimeException e) { /* no sign-in */ }
                synchronized (lock) { if (closed) return; }
                Ear ear = new Ear();
                WorldLine l = null;
                WorldLine.Refused refused = null;
                if (key != null) try { l = WorldLine.connect(base, path, key, false, ear); } catch (WorldLine.Refused r) { refused = r; }
                since = System.nanoTime();
                if (l != null) {
                    synchronized (lock) {
                        ear.line = l;
                        if (!ear.over && !closed) {
                            line = l;
                            online = ear.welcome;                          // the visitor's welcome may be here already
                            told = null;
                            if (hosting) tellOpening();
                        }
                        while (!closed && !ear.over && !ear.bye) lock.wait();
                        if (ear.welcome) confirmed = true;
                        if (ear.welcome && System.nanoTime() - since > HELD) {
                            lost = System.nanoTime();
                            tries = 0;
                            signedAgain = false;
                        }
                        line = null;
                        online = false;
                        ear.over = true;                                   // nothing it still hears counts
                    }
                    if (closed()) { finish(l); return; }
                    l.finish();
                    if (ear.bye) { reason = hostName + " closed the Lobby."; wrong = false; }
                    else switch (ear.code) {
                        case WorldLine.REPLACED -> reason = hosting ? "You opened your Lobby in another game, so this one is closed." : "You went there with another game, so you left the Lobby here.";
                        case WorldLine.NOT_INVITED -> {
                            wrong = !confirmed;
                            reason = confirmed ? hostName + " removed you from the Lobby." : "You need an invite from " + hostName + " for this.";
                        }
                        case WorldLine.NO_WORLD -> { if (!confirmed) reason = hostName + "'s Lobby is not open right now."; }
                        case WorldLine.FULL -> reason = hostName + "'s Lobby is full.";
                        case 4400, 4429 -> reason = "The Krovex server closed the line. Update Krovex if this happens again.";
                        default -> { }                                     // only broken: again
                    }
                } else if (key == null) {
                    if (!confirmed) reason = NOT_SIGNED_IN;
                } else if (refused.status == 401) {
                    if (signedAgain) reason = WorldLine.SIGN_IN;
                    else { signedAgain = true; badToken.run(); }
                } else if (refused.status == 403 || refused.status == 404) reason = words(refused);
                if (!reason.isEmpty()) break;
                synchronized (lock) {
                    long left = (hosting ? HOST_GIVE_UP : GUEST_GIVE_UP) - (System.nanoTime() - lost);
                    // what never worked does not get better by waiting: say so soon
                    if (left <= 0 || !confirmed && tries >= 2) {
                        wrong = refused != null || !confirmed || hosting;
                        reason = refused != null ? words(refused) : wrong ? NO_CONNECTION : hostName + "'s Lobby is closed.";
                        break;
                    }
                    long until = System.nanoTime() + Math.min(left, WAITS[Math.min(tries++, WAITS.length - 1)] * 1_000_000L);
                    for (long w; !closed && (w = until - System.nanoTime()) > 0; ) lock.wait(w / 1_000_000L + 1);
                    if (closed) return;
                }
            }
        } catch (InterruptedException e) {
            // nobody interrupts this thread; end it like close()
        } finally {
            Ended last = null;
            synchronized (lock) {
                if (!closed) last = new Ended(reason, wrong);
                closed = true;
            }
            if (last != null) events.accept(last);
        }
    }

    private boolean closed() { synchronized (lock) { return closed; } }

    /** The last words and the goodbye get a moment to go out. */
    private static void finish(WorldLine l) throws InterruptedException {
        l.finish();
        for (int i = 0; i < 60 && !l.over(); i++) Thread.sleep(10);
    }

    private String words(WorldLine.Refused r) { return words(r, hosting ? "Opening your Lobby" : "Visiting a Lobby"); }

    private static String words(WorldLine.Refused r, String what) {
        if (r.status == 401) return WorldLine.SIGN_IN;
        if (r.status == 403) return r.why.contains("offline") ? WorldLine.OFFLINE_ACCOUNT : "You can only visit friends who also added you.";
        if (r.status == 429 || r.status >= 500) return FULL_OR_DOWN;
        return r.status == 0 ? NO_CONNECTION : what + " does not work right now. Try again later.";
    }

    private final class Ear implements WorldLine.Owner {
        private WorldLine line;            // all fields: under the lock
        private boolean over, welcome, bye;
        private int code;

        @Override
        public void text(JsonObject m) {
            long at = System.nanoTime();
            // the lock is held while it is told, so nothing comes after the end
            synchronized (lock) {
                if (over || closed) return;
                Event e;
                switch (str(m, "t")) {
                    case "ok" -> {
                        List<Person> people = new ArrayList<>();
                        for (JsonElement x : m.getAsJsonArray("people")) people.add(person(x.getAsJsonObject()));
                        welcome = true;
                        if (LobbyTunnel.this.line == line && line != null) online = true;
                        if (line != null && hosting) {
                            for (String who : removed) line.text(kick(who));
                            removed.clear();
                            tellOpening();
                        }
                        e = new Here(WorldLine.bare(str(m, "you")), people, str(m, "scene"), str(m, "sky"));
                    }
                    case "in" -> e = new Came(person(m));
                    case "out" -> e = new Gone(WorldLine.bare(str(m, "uuid")));
                    case "place" -> e = new Place(str(m, "scene"), str(m, "sky"));
                    case "m" -> e = new Moved(WorldLine.bare(str(m, "u")), floats(m, 5), at);
                    case "a" -> {
                        if (str(m, "w").equals(BYE)) {
                            // only the host's own goodbye ends the visit; the tunnel does not know who that is until the welcome said so
                            if (!hosting && WorldLine.bare(str(m, "u")).equals(path.substring(path.lastIndexOf('/') + 1))) {
                                bye = true;
                                lock.notifyAll();
                            }
                            return;
                        }
                        e = new Did(WorldLine.bare(str(m, "u")), str(m, "w"), str(m, "i"), floats(m, 4));
                    }
                    default -> { return; }
                }
                events.accept(e);
            }
        }

        @Override public void bytes(byte[] frame) { }

        @Override
        public void down(int code) {
            synchronized (lock) {
                if (!over) { over = true; this.code = code; }
                lock.notifyAll();
            }
        }
    }

    private static Person person(JsonObject o) {
        return new Person(WorldLine.bare(str(o, "uuid")), str(o, "name"), o.has("host") && o.get("host").getAsBoolean());
    }

    private static String str(JsonObject o, String key) {
        JsonElement e = o.get(key);
        return e == null || e.isJsonNull() ? "" : e.getAsString();
    }

    private static float[] floats(JsonObject m, int n) {
        JsonArray a = m.getAsJsonArray("v");
        if (a.size() != n) throw new IllegalStateException("numbers");
        float[] v = new float[n];
        for (int i = 0; i < n; i++) {
            v[i] = a.get(i).getAsFloat();
            if (!Float.isFinite(v[i])) throw new IllegalStateException("numbers");
        }
        return v;
    }

    // ---- invites

    /** Invites a mutual friend to the Lobby you have open. Blocks, so call it off the game thread. "" when sent, else a plain reason. */
    public static String invite(String base, Supplier<String> token, Runnable badToken, String toUuid) {
        String key = token.get();
        if (key == null) return NOT_SIGNED_IN;
        String no = invite(base, key, toUuid);
        if (!no.equals(WorldLine.SIGN_IN)) return no;
        badToken.run();                                                    // too old, or from another server: once more with a new one
        key = token.get();
        return key == null ? NOT_SIGNED_IN : invite(base, key, toUuid);
    }

    static String invite(String base, String token, String toUuid) {
        JsonObject o = new JsonObject();
        o.addProperty("to", WorldLine.bare(toUuid));
        HttpResponse<String> r;
        try {
            r = WorldLine.post(base, "/lobby/invite", token, o.toString());
        } catch (IOException e) {
            return NO_CONNECTION;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return NO_CONNECTION;
        }
        if (r.statusCode() == 200) return "";
        String why = r.headers().firstValue("x-krovex-error").orElse("");
        return switch (why) {
            case "slow down" -> "You sent a lot of messages. Wait a minute and try again.";
            case "friend has offline account" -> "This friend plays without a Microsoft account and can't visit you.";
            case "not friends" -> "You can only invite friends who also added you.";
            case "no lobby open" -> "Your Lobby is not open right now.";
            default -> words(new WorldLine.Refused(r.statusCode(), why), "Inviting to your Lobby");
        };
    }
}
