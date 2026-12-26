package com.krovex.client.lobby.games;

import com.krovex.client.lobby.LobbyShared;
import com.krovex.client.lobby.live.LobbyLive.Act;
import com.krovex.client.lobby.live.LobbyLive.Guest;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The running game of the shared Lobby, for the scene and the pages. {@link Match} knows the rules, this class brings them together
 * with where everybody is: the host's PC decides, every other one only claims ("my snowball hit Krz") and shows what the host said.
 * The words on the line are Acts named {@code game}. Render thread only.
 */
public final class LobbyMatch {
    /** One line of the score list, best first. {@code time} = seconds (race, when done). */
    public record Row(UUID who, String name, boolean you, int points, boolean it, boolean done, float time) {}

    /** The shared Lobby as a game needs it: {@link LobbyShared}, or a made-up one in tests. */
    public interface Room {
        /** In a shared Lobby (also while a broken line comes back), and whether it is yours. */
        boolean in();
        boolean host();
        /** The place on screen is the shared one; its key, null = none. */
        boolean shows();
        String key();
        /** Seconds on this PC's clock. */
        double now();
        UUID me();
        UUID hostId();
        List<Guest> crowd();
        /** Where somebody is drawn now {x, y, z, ..}; null = not here. */
        float[] seen(UUID who);
        /** Where somebody was reported in the last moment: the newest report, or the one closest to {@code near}. Null = nothing known. */
        float[] recent(UUID who, float[] near);
        /** The rings of this place, x y z yaw. */
        List<float[]> gates();
        void send(Act a);
    }

    /** How close a snowball has to land, how far one can reach in Tag, how close one passes a ring; and up or down. */
    private static final float HIT = .9f, TOUCH = 1.7f, RING = 1.6f, HIGH = 2.2f;
    /** After a tag nobody can be tagged for a moment; a claim the host did not take is made again after a while. */
    private static final double SAFE = 2, AGAIN = .5, LOST = 1.2;

    private static final LobbyMatch IT = new LobbyMatch();
    public static LobbyMatch get() { return IT; }

    private final Match match = new Match();
    private final Map<UUID, String> names = new HashMap<>();       // also of those who went home before the end
    private Room room;
    private String place;                                          // where the host started it
    private List<Row> rows = List.of();
    private double rowsAt = -1;
    private boolean wasIt;
    private double free, claimed;                                  // from when on you may tag; when you claimed something last
    private int passed;                                            // rings, also those the host has not confirmed yet

    public LobbyMatch() {}

    /** The scene this game is played in. */
    public void room(Room r) { room = r; }

    // ------------------------------------------------------------------ for the pages

    /** "" = the host can start a game now, else one plain line why not ("You need at least 2 players."). */
    public String whyNot() {
        if (room == null || !room.in()) return "Open your Lobby for friends first.";
        if (!room.host()) return "Only the host can start a game.";
        if (!room.shows()) return "Your Lobby is still loading. Try again in a moment.";
        if (running()) return "A game is already running.";
        return room.crowd().size() < 2 ? "You need at least 2 players." : "";
    }

    public boolean host() { return room != null && room.in() && room.host(); }

    public void start(Match.Kind kind) {
        if (kind == null || !whyNot().isEmpty()) return;
        int gates = kind == Match.Kind.RACE ? room.gates().size() : 0;
        if (kind == Match.Kind.RACE && gates == 0) return;         // no room for a race here
        place = room.key();
        fresh();
        match.asks(room.me());
        say(match.start(kind, here(), gates, room.now()));
    }

    public void stop() { if (host() && running()) say(match.stop(room.now())); }

    public Match.Phase phase() { return room == null ? Match.Phase.NONE : match.phase(room.now()); }
    public Match.Kind kind() { return match.kind(); }
    /** Why the last game ended: {@link Match#TIME_UP}, ALL_DONE, STOPPED or TOO_FEW. */
    public int reason() { return match.reason(); }
    public double left() { return room == null ? 0 : Math.max(0, match.left(room.now())); }

    public List<Row> rows() {
        if (room == null || phase() == Match.Phase.NONE) return List.of();
        double now = room.now();
        if (rowsAt >= 0 && now - rowsAt < .1) return rows;
        rowsAt = now;
        for (Guest g : room.crowd()) names.put(g.uuid(), g.name());
        UUID me = room.me();
        List<Row> l = new ArrayList<>();
        for (Match.Score s : match.scores()) l.add(new Row(s.who(), names.getOrDefault(s.who(), "Somebody"), s.who().equals(me), s.points(), s.it(), s.done(), s.time()));
        return rows = List.copyOf(l);
    }

    /** null = nobody or a draw. */
    public Row winner() {
        UUID w = phase() == Match.Phase.OVER ? match.winner() : null;
        if (w != null) for (Row r : rows()) if (r.who().equals(w)) return r;
        return null;
    }

    public boolean youAreIt() {
        Row you = you();
        return you != null && you.it() && kind() == Match.Kind.TAG && running();
    }

    /** The next gate you have to pass (from 0) and how many there are. */
    public int gate() { Row you = you(); return Math.max(passed, you == null || kind() != Match.Kind.RACE ? 0 : you.points()); }
    public int gates() { return match.gates(); }

    // ------------------------------------------------------------------ for the scene

    /** Your line; null = you only watch. */
    public Row you() {
        for (Row r : rows()) if (r.you()) return r;
        return null;
    }

    public boolean running() { Match.Phase p = phase(); return p == Match.Phase.READY || p == Match.Phase.RUN; }

    /** This game is being played, here on screen. */
    public boolean plays(Match.Kind kind) { return room != null && room.in() && room.shows() && kind() == kind && phase() == Match.Phase.RUN; }

    /** The rings of the place on screen. */
    public List<float[]> track() { return room == null ? List.of() : room.gates(); }

    /** News from another PC: from the host what is, from everybody else only claims. */
    public void act(UUID who, Act a) {
        if (room == null || who == null || !room.in()) return;
        double now = room.now();
        if (!room.host()) {
            if (!who.equals(room.hostId())) return;
            if (a.id().startsWith("start:") && Math.round(a.a()) != match.round()) fresh();
            match.hear(a.id(), a.a(), a.b(), a.c(), a.d(), now);
            if (a.id().startsWith("start:") && running()) room.send(new Act("game", "ready", match.round(), 0, 0, 0));      // this mod knows the game
            rowsAt = -1;
            return;
        }
        if (claim(a.id()) && !who.equals(room.me())) say(match.claim(who, a.id(), a.a(), a.b(), a.c(), a.d(), view(who, a), now));
    }

    private static boolean claim(String id) { return id.startsWith("hit:") || id.startsWith("tag:") || id.equals("gate") || id.equals("ready"); }

    /** For somebody who just came in. */
    public List<Act> now() { return host() ? acts(match.tell(room.now())) : List.of(); }

    /** A word of the host that had to wait (the line was gone for a moment), as it is now; null = not needed any more. */
    public Act fresh(Act a) {
        if (!host() || !a.id().startsWith("start:") && !a.id().startsWith("score:")) return a;
        boolean runs = running();
        if (runs) for (Match.Out o : match.tell(room.now())) if (o.id().equals(a.id())) return new Act("game", o.id(), o.a(), o.b(), o.c(), o.d());
        return a.id().startsWith("start:") ? null : a;
    }

    /** You are not in that shared Lobby any more. */
    public void clear() {
        match.clear();
        names.clear();
        place = null;
        fresh();
    }

    /** Time goes on, also while something covers the Lobby: only the host has something to decide. */
    public void tick() {
        if (!host() || phase() == Match.Phase.NONE) return;
        if (running() && (!room.shows() || !room.key().equals(place))) { stop(); return; }
        if (!room.crowd().isEmpty()) say(match.tick(here(), room.now()));
    }

    /** Every frame, once everybody has moved: who you touch, which ring you go through. */
    public void frame() {
        Row you = phase() == Match.Phase.RUN && room.shows() ? you() : null;
        if (you == null) { wasIt = false; return; }
        double now = room.now();
        float[] at = room.seen(you.who());
        if (kind() == Match.Kind.TAG) {
            if (you.it() && !wasIt) free = now + SAFE;
            wasIt = you.it();
            if (!you.it() || at == null || now < free || now - claimed < AGAIN) return;
            UUID who = closest(at, TOUCH, HIGH, HIGH);
            if (who != null) claim("tag:" + Match.hex(who), 0);
        } else if (kind() == Match.Kind.RACE) {
            // the host did not see you there: go through it again
            passed = passed > you.points() && now - claimed > LOST ? you.points() : Math.max(passed, you.points());
            List<float[]> gates = room.gates();
            if (you.done() || at == null || passed >= Math.min(gates.size(), match.gates())) return;
            float[] g = gates.get(passed);
            if (Math.hypot(at[0] - g[0], at[2] - g[2]) <= RING && Math.abs(at[1] - g[1]) <= HIGH) claim("gate", passed++);
        }
    }

    /** Your snowball lands here: whoever still stands there is hit; null = nobody. */
    public UUID landed(float x, float y, float z) {
        if (!plays(Match.Kind.SNOW) || you() == null) return null;
        UUID who = closest(new float[] {x, y, z}, HIT, 2.1f, .4f);
        if (who != null) claim("hit:" + Match.hex(who), 0);
        return who;
    }

    // ------------------------------------------------------------------ helpers

    /** The closest other player around this point whose feet are at most so far below or above it. */
    private UUID closest(float[] at, float far, float below, float above) {
        UUID best = null;
        double near = far;
        for (Row r : rows()) {
            float[] p = r.you() ? null : room.seen(r.who());
            if (p == null || at[1] - p[1] > below || p[1] - at[1] > above) continue;
            double d = Math.hypot(p[0] - at[0], p[2] - at[2]);
            if (d <= near) { near = d; best = r.who(); }
        }
        return best;
    }

    /** You claim something: the host's own game decides at once, else it goes to the host. */
    private void claim(String id, float b) {
        claimed = room.now();
        Act a = new Act("game", id, match.round(), b, 0, 0);
        if (room.host()) say(match.claim(room.me(), id, a.a(), b, 0, 0, view(room.me(), a), claimed));
        else room.send(a);
    }

    /** What the host knows about it. Reports come a little apart: of the last ones the one that fits best counts for whoever claims. */
    private Match.View view(UUID from, Act a) {
        return new Match.View() {
            @Override public float[] at(UUID who) {
                boolean tag = a.id().startsWith("tag:");
                if (!who.equals(from)) return room.recent(who, tag ? room.recent(from, null) : null);      // they saw each other a little late
                UUID other = tag ? Match.who(a.id()) : null;
                return room.recent(who, other != null ? room.recent(other, null) : a.id().equals("gate") ? gate(Math.round(a.b())) : null);
            }

            @Override public float[] gate(int number) {
                List<float[]> g = room.gates();
                return number < 0 || number >= g.size() ? null : g.get(number);
            }
        };
    }

    private List<UUID> here() {
        List<UUID> l = new ArrayList<>();
        for (Guest g : room.crowd()) l.add(g.uuid());
        return l;
    }

    private void say(List<Match.Out> out) {
        if (out.isEmpty()) return;
        rowsAt = -1;
        for (Act a : acts(out)) room.send(a);
    }

    private static List<Act> acts(List<Match.Out> out) {
        List<Act> l = new ArrayList<>();
        for (Match.Out o : out) l.add(new Act("game", o.id(), o.a(), o.b(), o.c(), o.d()));
        return l;
    }

    private void fresh() {
        rows = List.of();
        rowsAt = -1;
        passed = 0;
        wasIt = false;
        free = claimed = 0;
    }
}
