package com.krovex.client.features.world;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;

/**
 * The host's side of Host World: one line to the relay, and for every guest one connection to Minecraft's own server on this
 * computer. Plain Java, no Minecraft classes. All callbacks come one after the other from one tunnel thread.
 */
public final class HostTunnel implements AutoCloseable {
    /** A friend in the world. uuid without dashes. The same friend gets a new id when they join again. */
    public record Guest(int id, String uuid, String name) {}

    public interface Events {
        /** Friends can join now. Once; not again after a short break of the line. */
        void ready();
        /** The relay let this friend in. Minecraft's server sees their connection only after this method returned. */
        void joined(Guest g);
        void left(Guest g);
        /** The tunnel is over: once, last, also after close(). plainReason is "" after close(), else a sentence for the player. */
        void ended(String plainReason);
    }

    private static final long GIVE_UP = 60_000_000_000L;       // ns without a line before the tunnel ends
    private static final long[] WAITS = { 500, 1000, 2000, 4000, 8000 };

    private final String base, token;
    private final int port;
    private final Events events;
    private final String session = UUID.randomUUID().toString();
    private final ExecutorService teller = Executors.newSingleThreadExecutor(run -> WorldLine.thread("events", run));

    private final Object lock = new Object();
    private final Map<Integer, Seat> seats = new LinkedHashMap<>();
    private Rules rules;
    private WorldLine line;
    private boolean closed, ready, online;

    private record Seat(Guest guest, WorldPipe pipe) {}

    /** Returns at once and connects in the background. When the line drops it comes back by itself, for up to 60 seconds. */
    public static HostTunnel open(String base, String token, int localPort, Rules rules, Events events) {
        HostTunnel t = new HostTunnel(base, token, localPort, rules, events);
        WorldLine.thread("host", t::run).start();
        return t;
    }

    private HostTunnel(String base, String token, int port, Rules rules, Events events) {
        this.base = base;
        this.token = token;
        this.port = port;
        this.rules = rules;
        this.events = events;
    }

    /** Changes who may join. Friends who are in the world already stay. */
    public void rules(Rules rules) {
        synchronized (lock) {
            this.rules = rules;
            if (line != null) line.text(opening(rules));
        }
    }

    /** Throws this friend out. They can't come back to this world until they are invited again (WorldInvite). */
    public void kick(String uuid) {
        String who = WorldLine.bare(uuid);
        synchronized (lock) {
            for (Seat s : List.copyOf(seats.values()))
                if (s.guest.uuid.equals(who)) leave(s, "kick");
        }
    }

    public List<Guest> guests() {
        synchronized (lock) {
            return seats.values().stream().map(Seat::guest).toList();
        }
    }

    /** False while the line to the relay is being made (again). */
    public boolean online() {
        synchronized (lock) {
            return online && !closed;
        }
    }

    /** Ends everything. Returns at once; the guests are disconnected. */
    @Override
    public void close() {
        synchronized (lock) {
            closed = true;
            lock.notifyAll();
        }
    }

    // ---- the line ----

    private void run() {
        String reason = "";
        long lost = System.nanoTime();
        int tries = 0;
        try {
            while (reason.isEmpty()) {
                Ear ear = new Ear();
                WorldLine l = null;
                WorldLine.Refused refused = null;
                try {
                    l = WorldLine.connect(base, "/host", token, true, ear);
                } catch (WorldLine.Refused r) {
                    refused = r;
                }
                if (l != null) {
                    synchronized (lock) {
                        if (!ear.over && !closed) {               // closed meanwhile: say nothing, the relay then keeps a newer line
                            line = l;
                            ear.line = l;
                            l.text(opening(rules));
                        }
                        while (!closed && !ear.over) lock.wait();
                        if (ear.confirmed) {
                            lost = System.nanoTime();
                            tries = 0;
                        }
                        line = null;
                        online = false;
                        for (Seat s : List.copyOf(seats.values())) {
                            seats.remove(s.guest.id);
                            s.pipe.finish();
                            tell(() -> events.left(s.guest));
                        }
                    }
                    l.finish();
                    if (ear.code == WorldLine.REPLACED) reason = "You opened a world in another game, so this one was closed for friends.";
                    if (ear.code == WorldLine.TRAFFIC) reason = "Your world has used up its data for today. It works again tomorrow.";
                } else {
                    reason = WorldLine.finalWords(refused);
                }
                synchronized (lock) {
                    if (closed) return;
                    if (!reason.isEmpty()) break;
                    long left = GIVE_UP - (System.nanoTime() - lost);
                    // a full or broken relay does not get better in a minute: when it never worked, say so soon
                    if (left <= 0 || (refused != null && !ready && tries >= 3)) {
                        reason = refused == null ? WorldLine.NO_CONNECTION : WorldLine.words(refused);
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
            String last;
            synchronized (lock) {
                last = closed ? "" : reason;
                closed = true;
            }
            tell(() -> events.ended(last));
            teller.shutdown();
        }
    }

    private JsonObject opening(Rules r) {
        JsonObject o = new JsonObject();
        o.addProperty("t", "open");
        o.addProperty("s", session);
        o.addProperty("mode", r.friends() ? "friends" : "invited");
        JsonArray allow = new JsonArray();
        r.invited().forEach(u -> allow.add(WorldLine.bare(u)));
        o.add("allow", allow);
        o.addProperty("max", r.max());
        return o;
    }

    private void tell(Runnable what) {
        try {
            teller.execute(() -> {
                try {
                    what.run();
                } catch (RuntimeException e) {
                    // the game's own trouble; the tunnel goes on
                }
            });
        } catch (RejectedExecutionException e) {
            // already ended
        }
    }

    private static JsonObject about(String what, int id) {
        JsonObject o = new JsonObject();
        o.addProperty("t", what);
        o.addProperty("id", id);
        return o;
    }

    /** Takes a guest out from this side ("close" = the game ended the connection, "kick" = the host did). Holds the lock. */
    private void leave(Seat s, String how) {
        if (seats.get(s.guest.id) != s) return;
        seats.remove(s.guest.id);
        if (line != null) line.text(about(how, s.guest.id));
        if (how.equals("kick")) s.pipe.close();
        tell(() -> events.left(s.guest));
    }

    private final class Ear implements WorldLine.Owner {
        private WorldLine line;            // all fields: under the lock
        private boolean over, confirmed;
        private int code;

        @Override
        public void text(JsonObject m) {
            String t = m.has("t") ? m.get("t").getAsString() : "";
            int id = m.has("id") ? m.get("id").getAsInt() : 0;
            synchronized (lock) {
                if (over || closed) return;
                Seat s = seats.get(id);
                switch (t) {
                    case "ok" -> {
                        confirmed = online = true;
                        if (!ready) {
                            ready = true;
                            tell(events::ready);
                        }
                    }
                    case "join" -> {
                        Guest g = new Guest(id, WorldLine.bare(m.get("uuid").getAsString()), m.get("name").getAsString());
                        Seat[] seat = new Seat[1];
                        WorldPipe pipe = new WorldPipe(line, id, () -> {
                            synchronized (lock) {
                                leave(seat[0], "close");
                            }
                        });
                        seat[0] = new Seat(g, pipe);
                        seats.put(id, seat[0]);
                        tell(() -> {
                            try {
                                events.joined(g);
                            } finally {
                                WorldLine.thread("dial", () -> dial(seat[0])).start();
                            }
                        });
                    }
                    case "gone" -> {
                        if (s != null) {
                            seats.remove(id);
                            s.pipe.finish();
                            tell(() -> events.left(s.guest));
                        }
                    }
                    case "ack" -> {
                        if (s != null) s.pipe.acked(m.get("n").getAsInt());
                    }
                    default -> { }
                }
            }
        }

        @Override
        public void bytes(byte[] f) {
            for (int at = 0; at + 4 <= f.length; ) {
                int id = f[at] & 255, n = (f[at + 1] & 255) << 16 | (f[at + 2] & 255) << 8 | f[at + 3] & 255;
                at += 4;
                if (at + n > f.length) return;
                Seat s;
                synchronized (lock) {
                    s = over ? null : seats.get(id);
                }
                if (s != null) s.pipe.receive(Arrays.copyOfRange(f, at, at + n));
                at += n;
            }
        }

        @Override
        public void down(int code) {
            synchronized (lock) {
                over = true;
                this.code = code;
                lock.notifyAll();
            }
        }
    }

    private void dial(Seat s) {
        Socket socket = new Socket();
        try {
            socket.connect(new InetSocketAddress(InetAddress.getByAddress(new byte[] { 127, 0, 0, 1 }), port), 5000);
            s.pipe.start(socket);
        } catch (IOException e) {
            try {
                socket.close();
            } catch (IOException ignored) {
                // was never open
            }
            s.pipe.close();
            synchronized (lock) {
                leave(s, "close");
            }
        }
    }

    /** For tests: messages sent on the current line. */
    int sent() {
        synchronized (lock) {
            return line == null ? 0 : line.sent();
        }
    }
}
