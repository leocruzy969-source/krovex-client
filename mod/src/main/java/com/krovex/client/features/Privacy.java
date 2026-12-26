package com.krovex.client.features;

import com.krovex.client.KrovexClientMod;
import com.krovex.client.gui.deck.KrovexToast;
import com.krovex.theme.json.Json;
import net.minecraft.client.MinecraftClient;

import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * What the Krovex server keeps about your privacy (per account, so it counts in every instance and the launcher): appear
 * offline, who may ask you, blocked players, and deleting everything. Read from GET /friends, so nothing extra is asked.
 * Every change shows at once; an answer that was asked for before it does not undo it.
 */
public final class Privacy {
    private Privacy() {}

    public enum Choice {
        APPEAR_OFFLINE("appearOffline"), FRIEND_REQUESTS("friendRequests"), MESSAGE_REQUESTS("messageRequests");

        private final String key;
        Choice(String key) { this.key = key; }
    }

    /** A player you blocked. uuid = 32 hex without dashes. */
    public record Blocked(String uuid, String name) {}

    private static final Choice[] CHOICES = Choice.values();
    private static final long LIST_NS = 60_000_000_000L, AGAIN_NS = 10_000_000_000L;
    private static final String NOT_YET = "The Krovex server can't do this yet.", NO_ANSWER = "The Krovex server did not answer. Try again in a moment.";

    /** By {@link Choice#ordinal}: what the server has, and what you want (shown). Never changed in place. */
    private static volatile boolean[] have = {false, true, true}, want = have;
    private static volatile boolean known, sending;
    /** Counts account switches / every change of yours: older answers do not count. */
    private static volatile int era;
    private static int changes;

    private static volatile List<Blocked> blocked = List.of();
    private static volatile boolean blockedKnown;
    private static boolean asking;
    private static int blockChanges, blockSending;
    private static long askedAt;

    /** False until the server told your choices once (pages then grey the switches out). */
    public static boolean known() { return known; }

    /** Your choice now, shown at once after {@link #set}; defaults: not hidden, both kinds of requests on. */
    public static boolean get(Choice c) { return want[c.ordinal()]; }

    /** Changes one choice; when the server does not take it, it jumps back and a card says so. Game thread. */
    public static void set(Choice c, boolean on) {
        int then;
        synchronized (Privacy.class) {
            if (!known || want[c.ordinal()] == on) return;
            boolean[] w = want.clone();
            w[c.ordinal()] = on;
            want = w;
            changes++;
            if (sending) return;                                      // the one that is under way sends this too
            sending = true;
            then = era;
        }
        Thread.ofVirtual().start(() -> send(then));
    }

    /** One question at a time until the server has what you want: two quick clicks can not arrive the wrong way round. */
    private static void send(int then) {
        while (true) {
            boolean[] now;
            StringBuilder json = new StringBuilder();
            synchronized (Privacy.class) {
                if (then != era) return;
                now = want;
                for (Choice c : CHOICES)
                    if (now[c.ordinal()] != have[c.ordinal()]) json.append(json.isEmpty() ? "{" : ",").append('"').append(c.key).append("\":").append(now[c.ordinal()]);
                if (json.isEmpty()) { sending = false; changes++; return; }
            }
            int code = 0;
            try {
                HttpResponse<String> r = CapeSync.call("PUT", "/privacy", json.append('}').toString());
                code = r == null ? 0 : r.statusCode();
            } catch (Exception ignored) { }
            synchronized (Privacy.class) {
                if (then != era) return;
                if (code != 200) { want = have; sending = false; changes++; }
                else {
                    boolean seenAgain = have[0] && !now[0];
                    have = now;
                    if (seenAgain) Friends.presenceChanged();         // friends see you now, not in half a minute
                }
            }
            if (code != 200) { card("Not saved", code == 404 ? NOT_YET : NO_ANSWER); return; }
        }
    }

    /** Remember this before asking the server, and hand it back with the answer. */
    static synchronized long mark() { return sending ? -1 : (long) era << 32 | changes; }

    /** The three choices in an answer of the server ({@code o} = null when an old server does not know them). Any thread. */
    static synchronized void server(long asked, Object o) {
        if (asked < 0 || asked != mark() || !(o instanceof Map<?, ?> m)) return;
        boolean[] now = have.clone();
        for (Choice c : CHOICES) if (m.get(c.key) instanceof Boolean b) now[c.ordinal()] = b;
        have = want = now;
        known = true;
    }

    // ------------------------------------------------------------------------------------------------ blocked players

    /** The players you blocked, by name. Call it every frame while a list shows: the first call asks the server. */
    public static List<Blocked> blocked() {
        ask();
        return blocked;
    }

    /** True once {@link #blocked} has an answer. */
    public static boolean blockedKnown() { return blockedKnown; }

    /** Somebody you blocked in this run, or who is on the list {@link #blocked} read. The server keeps the others away by itself. */
    public static boolean isBlocked(String uuid) {
        List<Blocked> l = blocked;
        if (l.isEmpty()) return false;
        String id = norm(uuid);
        for (Blocked b : l) if (b.uuid.equals(id)) return true;
        return false;
    }

    private static void ask() {
        int then, no;
        long mark;
        synchronized (Privacy.class) {
            long now = System.nanoTime();
            if (asking || blockSending > 0 || !Friends.on() || CapeSync.localOnly() || askedAt != 0 && now - askedAt < (blockedKnown ? LIST_NS : AGAIN_NS)) return;
            asking = true;
            askedAt = now;
            then = era;
            no = blockChanges;
            mark = mark();
        }
        Thread.ofVirtual().start(() -> {
            List<Blocked> l = null;
            Object all = null;
            try {
                HttpResponse<String> r = CapeSync.call("GET", "/privacy", null);
                if (r != null && r.statusCode() == 200) {
                    Map<String, Object> o = Json.parseObject(r.body());
                    all = o;
                    l = new ArrayList<>();
                    if (o.get("blocked") instanceof List<?> got)
                        for (Object x : got) if (x instanceof Map<?, ?> m && norm(String.valueOf(m.get("uuid"))).matches("[0-9a-f]{32}"))
                            l.add(new Blocked(norm(String.valueOf(m.get("uuid"))), Friends.shown(m.get("name"))));
                    l.sort(Comparator.comparing(Blocked::name, String.CASE_INSENSITIVE_ORDER));
                }
            } catch (Exception ignored) { }
            synchronized (Privacy.class) {
                if (then != era) return;
                asking = false;
                if (l == null) return;
                if (no == blockChanges) { blocked = List.copyOf(l); blockedKnown = true; }
                else askedAt = 0;                                     // you changed it meanwhile: ask again
                server(mark, all);
            }
        });
    }

    /** Blocks: no longer friends, no requests, no messages, not in one party. They are not told. Game thread. */
    public static void block(String uuid, String name) {
        String id = norm(uuid);
        if (!id.matches("[0-9a-f]{32}") || isBlocked(id)) return;
        String who = Friends.shown(name);
        list(id, who);
        HostWorld.unfriended(id);
        com.krovex.client.lobby.live.LobbyLive.unfriended(id);
        Friends.drop(id);
        int party = Party.blocked(id);
        change("POST", "/blocks", "{\"uuid\":\"" + id + "\"}", (code, sameAccount) -> {
            Party.answered(party);
            if (!sameAccount) return;
            if (code != 200) {
                unlist(id);
                card(who + " is not blocked", code == 400 ? "Your list of blocked players is full." : code == 404 ? NOT_YET : NO_ANSWER);
            }
            Friends.listSoon();
        });
    }

    public static void unblock(String uuid) {
        String id = norm(uuid);
        String who = null;
        for (Blocked b : blocked) if (b.uuid.equals(id)) who = b.name;
        if (who == null) return;
        String name = who;
        unlist(id);
        change("DELETE", "/blocks/" + id, null, (code, sameAccount) -> {
            if (!sameAccount) return;
            if (code != 200) {
                list(id, name);
                card(name + " is still blocked", code == 404 ? NOT_YET : NO_ANSWER);
            }
            Friends.listSoon();
        });
    }

    /** You added this player: the server took them off your blocked list. */
    static void added(String uuid) { unlist(norm(uuid)); }

    private static synchronized void list(String id, String name) {
        List<Blocked> l = new ArrayList<>(blocked);
        l.removeIf(b -> b.uuid.equals(id));
        l.add(new Blocked(id, name));
        l.sort(Comparator.comparing(Blocked::name, String.CASE_INSENSITIVE_ORDER));
        blocked = List.copyOf(l);
        blockChanges++;
    }

    private static synchronized void unlist(String id) {
        List<Blocked> l = new ArrayList<>(blocked);
        if (!l.removeIf(b -> b.uuid.equals(id))) return;
        blocked = List.copyOf(l);
        blockChanges++;
    }

    private interface Answer { void got(int code, boolean sameAccount); }

    /** {@code then} runs on the game thread with the server's answer (0 = none). */
    private static void change(String method, String path, String json, Answer then) {
        int no;
        synchronized (Privacy.class) { blockSending++; no = era; }
        Thread.ofVirtual().start(() -> {
            int code = 0;
            try {
                HttpResponse<String> r = CapeSync.call(method, path, json);
                code = r == null ? 0 : r.statusCode();
            } catch (Exception ignored) { }
            int got = code;
            MinecraftClient.getInstance().execute(() -> {
                boolean same;
                synchronized (Privacy.class) {
                    same = no == era;
                    if (same) { blockSending--; blockChanges++; }
                }
                then.got(got, same);
            });
        });
    }

    // ------------------------------------------------------------------------------------------------ delete everything

    private static volatile boolean deleting;

    /** While your data is being deleted nothing new is sent. */
    static boolean deleting() { return deleting; }

    /**
     * Deletes everything the Krovex server has about this account, and turns Friends and sharing cosmetics off so nothing is
     * sent again. {@code done} gets "" when it worked, else a plain sentence. Called on the game thread.
     */
    public static void deleteMyData(Consumer<String> done) {
        if (deleting) { done.accept("This is already running."); return; }
        deleting = true;
        Thread.ofVirtual().start(() -> {
            String no;
            try { no = CapeSync.deleteMe(); } catch (RuntimeException e) { no = NO_ANSWER; }
            String why = no;
            MinecraftClient.getInstance().execute(() -> {
                try {
                    if (why.isEmpty()) {
                        var store = KrovexClientMod.moduleStateStore();
                        var s = store.stateFor("capes");
                        s.setFlag("friends", false);
                        s.setFlag("online", false);
                        s.setValue(DeletedData.SEEN, DeletedData.at(CapeSync.myId()));
                        store.save();
                        Friends.deleted();
                    }
                } finally {
                    CapeSync.deleteOver(why.isEmpty());
                    deleting = false;
                }
                done.accept(why);
            });
        });
    }

    /** The data was deleted in another instance ({@code when} = its time): the same switches go off here, once. Game thread. */
    static void deletedElsewhere(long when) {
        var store = KrovexClientMod.moduleStateStore();
        if (store == null) return;
        var s = store.stateFor("capes");
        if ((long) s.value(DeletedData.SEEN, 0) == when) return;
        s.setValue(DeletedData.SEEN, when);
        s.setFlag("friends", false);
        s.setFlag("online", false);
        store.save();
        Friends.deleted();
        card("Friends and sharing are off", "You deleted your Krovex data. You can switch them on again any time.");
    }

    // ------------------------------------------------------------------------------------------------ helpers

    /** Another account: its own choices and list are read from the start. */
    static synchronized void reset() {
        era++;
        have = want = new boolean[] {false, true, true};
        known = sending = false;
        blocked = List.of();
        blockedKnown = asking = false;
        blockSending = 0;
        askedAt = 0;
    }

    private static void card(String title, String line) {
        MinecraftClient.getInstance().execute(() -> KrovexToast.warn("privacy", title, line, null));
    }

    private static String norm(String uuid) { return Friends.norm(uuid); }
}
