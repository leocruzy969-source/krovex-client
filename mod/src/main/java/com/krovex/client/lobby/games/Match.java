package com.krovex.client.lobby.games;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/**
 * The rules of the Lobby games. Plain Java: no game classes, times in seconds from the caller's clock.
 * The host's PC decides everything: guests claim (hit, tag, gate), the host checks and tells the scores. A guest's
 * Match only repeats what it hears, so both sides show the same list. Ask {@link #phase} or {@link #left} once a
 * frame before {@link #scores}: they carry the clock on.
 */
public final class Match {
    public enum Kind { SNOW, TAG, RACE; public String word() { return name().toLowerCase(Locale.ROOT); } }
    public enum Phase { NONE, READY, RUN, OVER }
    /** One player. SNOW: points = hits; TAG: seconds not being it; RACE: gates passed, {@code time} when done. */
    public record Score(UUID who, int points, boolean it, boolean done, float time) {}
    /** Something to tell the others: the id and four numbers of an Act "game". */
    public record Out(String id, float a, float b, float c, float d) {}
    /** What the host can check: where somebody stands (null = unknown) and where a gate is. */
    public interface View { float[] at(UUID who); float[] gate(int number); }

    /** Why it ended, see {@link #reason}. */
    public static final int TIME_UP = 0, ALL_DONE = 1, STOPPED = 2, TOO_FEW = 3;
    /** Seconds: until go, of play, and of the result card. */
    public static final double COUNTDOWN = 4, SNOW_TIME = 90, TAG_TIME = 90, RACE_TIME = 150, CARD = 6;
    /** After the first one is through all gates the others get this long. */
    public static final double LAST_CALL = 30;
    /** After a tag nobody can be tagged for this long. */
    public static final double SAFE = 2;
    public static final int MIN = 2;

    // flags of a score act
    private static final int IT = 1, DONE = 2, LEFT = 4;
    /** How far apart people may be for a claim to count; a bit more than the scene allows, because places arrive late. */
    private static final double HIT_REACH = 48, TAG_REACH = 3.5, GATE_REACH = 3.8;
    private static final double GRACE = 3;
    /** Throws come at most every .4 s, but two may land close together: this many seconds a hit costs, and how much may be owed. */
    private static final double HIT_EVERY = .35, HIT_OWED = .4;
    /** Older mods do not know the games: whoever does not answer the start for this long is not in it. */
    private static final double ANSWER = 3;
    /** A short break of somebody's line does not end the game, and a list told again is complete after this long. */
    private static final double AWAY = 6, TOLD = 3;
    private static final int MOST = 64;

    private static final class Player {
        final UUID who;
        int points;          // hits or gates
        double secs, since;  // TAG: seconds kept so far, and from when on they go on counting
        boolean it, done;
        float at;            // RACE: seconds at the last gate
        double hit = -1e9;   // SNOW: the hits so far are paid until then
        boolean ready;       // their mod knows the game (host only)
        double asked;        // since when we wait for that
        boolean stale;       // the host tells the list again, this one was not in it yet (guest only)
        Player(UUID who) { this.who = who; }
    }

    private final Random random = new Random();
    private final Map<UUID, Player> in = new LinkedHashMap<>();
    /** Left while it runs (host only): who comes back goes on where they were. */
    private final Map<UUID, Player> gone = new LinkedHashMap<>();
    /** Here, but their mod does not know the games (host only). */
    private final Set<UUID> watch = new HashSet<>();
    private UUID asks;                   // the host when everybody has to answer the start; null = nobody has to
    private Kind kind = Kind.SNOW;
    private boolean host, running, over;
    private int round, gates, reason;
    private double clock, go, end, until, safe, few = -1, told = -1;

    public Phase phase(double now) {
        seen(now);
        if (running) return clock < go ? Phase.READY : Phase.RUN;
        return over ? Phase.OVER : Phase.NONE;
    }
    public Kind kind() { return kind; }
    public int round() { return round; }
    public int gates() { return gates; }
    /** Why the last match ended: TIME_UP, ALL_DONE, STOPPED or TOO_FEW. */
    public int reason() { return reason; }
    /** Seconds until go (READY), of play (RUN), or of the result card (OVER). */
    public double left(double now) {
        return Math.max(0, switch (phase(now)) { case NONE -> 0; case READY -> go - clock; case RUN -> end - clock; case OVER -> until - clock; });
    }
    /** TAG: seconds in which nobody can be tagged. */
    public double safe(double now) { return phase(now) == Phase.RUN && kind == Kind.TAG ? Math.max(0, safe - clock) : 0; }

    /** Best first. */
    public List<Score> scores() {
        List<Score> l = new ArrayList<>(in.size());
        for (Player p : sorted()) l.add(new Score(p.who, points(p), p.it, p.done, p.done ? p.at : 0));
        return l;
    }

    /** null = nobody or a draw. */
    public UUID winner() {
        List<Player> l = sorted();
        if (l.isEmpty() || !running && !over) return null;
        Player a = l.get(0);
        if (over && reason != TIME_UP && reason != ALL_DONE && !a.done) return null;    // broken off
        if (points(a) <= 0) return null;
        return l.size() > 1 && better(a, l.get(1)) == 0 ? null : a.who;
    }

    // host

    /** From now on everybody but the host has to answer a start with the claim "ready"; who does not only watches. */
    public void asks(UUID host) { asks = host; }

    /** A new match; whatever ran before is dropped. Empty = it cannot start (fewer than two players, a race without gates). */
    public List<Out> start(Kind kind, List<UUID> players, int gates, double now) {
        List<UUID> l = players == null ? List.of() : players.stream().filter(java.util.Objects::nonNull).distinct().toList();
        if (kind == null || l.size() < MIN || kind == Kind.RACE && gates < 1) return List.of();
        begin(kind, round % 9999 + 1, kind == Kind.RACE ? gates : 0, now, COUNTDOWN, switch (kind) { case SNOW -> SNOW_TIME; case TAG -> TAG_TIME; case RACE -> RACE_TIME; });
        host = true;
        for (UUID u : l) join(new Player(u));
        if (kind == Kind.TAG) in.get(l.get(random.nextInt(l.size()))).it = true;
        return tell(now);
    }

    public List<Out> claim(UUID from, String id, float a, float b, float c, float d, View view, double now) {
        if (!host || from == null || id == null || view == null || a != round) return List.of();
        seen(now);
        Player p = in.get(from);
        if (id.equals("ready")) {
            watch.remove(from);                                           // late, but there: tick() takes them in
            if (p == null) p = gone.get(from);
            if (p != null) p.ready = true;
            return List.of();
        }
        if (p == null || phase(now) != Phase.RUN || clock >= end) return List.of();
        p.ready = true;
        if (id.startsWith("hit:") && kind == Kind.SNOW) {
            Player o = in.get(who(id, 4));
            if (o == null || o == p || p.hit > clock + HIT_OWED || !near(view.at(from), view.at(o.who), HIT_REACH)) return List.of();
            p.hit = Math.max(p.hit, clock) + HIT_EVERY;
            p.points++;
            return List.of(score(p));
        }
        if (id.startsWith("tag:") && kind == Kind.TAG) {
            Player o = in.get(who(id, 4));
            if (o == null || o == p || !p.it || clock < safe || !near(view.at(from), view.at(o.who), TAG_REACH)) return List.of();
            it(o);
            return List.of(score(p), score(o));
        }
        if (id.equals("gate") && kind == Kind.RACE) {
            if (p.done || b != p.points || !near(view.at(from), view.gate(p.points), GATE_REACH)) return List.of();
            p.points++;
            p.at = (float) (clock - go);
            if (p.points < gates) return List.of(score(p));
            p.done = true;
            List<Out> l = new ArrayList<>(List.of(score(p)));
            if (allDone()) l.addAll(finish(ALL_DONE));
            else if (end > clock + LAST_CALL) { end = clock + LAST_CALL; return tell(now); }       // the whole list, see hear()
            return l;
        }
        return List.of();
    }

    /** Every frame on the host: who left, who came, and the end. */
    public List<Out> tick(List<UUID> here, double now) {
        seen(now);
        if (!host || !running) return List.of();
        List<Out> l = null;
        if (here != null) {
            for (Player p : List.copyOf(in.values())) {
                boolean mute = !answers(p) && clock - p.asked > ANSWER;
                if (here.contains(p.who) && !mute) continue;
                if (mute) watch.add(p.who);
                if (l == null) l = new ArrayList<>();
                keep(p, clock);
                in.remove(p.who);
                gone.put(p.who, p);
                l.add(new Out(id(p.who), 0, round, LEFT, 0));
                p.it = false;
            }
            watch.retainAll(here);                                        // back with a newer mod, maybe
            for (UUID u : here) {
                if (u == null || in.containsKey(u) || watch.contains(u)) continue;
                if (l == null) l = new ArrayList<>();
                Player p = gone.remove(u);
                l.add(score(join(p != null ? p : new Player(u))));
            }
        }
        if (kind == Kind.TAG) {                                           // whoever was it is gone: now who did best so far
            Player next = null;
            boolean any = false;
            for (Player o : in.values()) {
                any |= o.it;
                if (answers(o) && (next == null || secs(o, clock) > secs(next, clock))) next = o;
            }
            if (!any && next != null) {
                it(next);
                if (l == null) l = new ArrayList<>();
                l.add(score(next));
            }
        }
        List<Out> e = clock >= end ? finish(TIME_UP) : tooFew() ? finish(TOO_FEW) : kind == Kind.RACE && allDone() ? finish(ALL_DONE) : List.of();
        if (l == null) return e;
        l.addAll(e);
        return l;
    }

    /** Alone, and nobody comes back. */
    private boolean tooFew() {
        if (in.size() >= MIN) { few = -1; return false; }
        if (few < 0) few = clock;
        for (UUID u : gone.keySet()) if (!watch.contains(u)) return clock - few >= AWAY;
        return true;
    }
    private boolean answers(Player p) { return asks == null || p.ready || p.who.equals(asks); }

    public List<Out> stop(double now) {
        seen(now);
        return host && running ? finish(STOPPED) : List.of();
    }

    /** For somebody who just came in, or came back: they may have missed the end. */
    public List<Out> tell(double now) {
        seen(now);
        if (!host || round < 1) return List.of();
        if (!running) return List.of(new Out("end", round, reason, 0, 0));
        List<Out> l = new ArrayList<>(in.size() + 1);
        l.add(head());
        for (Player p : in.values()) l.add(score(p));
        return l;
    }

    // guest (only what the host said is passed in)

    public void hear(String id, float a, float b, float c, float d, double now) {
        if (id == null || !(Math.abs(a) < 1e6f && Math.abs(b) < 1e6f && Math.abs(c) < 1e6f && Math.abs(d) < 1e6f)) return;    // also not a number
        seen(now);
        if (id.startsWith("start:")) {
            Kind k = null;
            for (Kind x : Kind.values()) if (x.word().equals(id.substring(6))) k = x;
            int g = (int) d;
            if (k == null || a < 1 || k == Kind.RACE && (g < 1 || g > 64)) return;
            double wait = Math.clamp(b, 0, 60), play = Math.clamp(c, 0, 3600);
            if (running && !host && (int) a == round && k == kind) {      // told again for a newcomer: only the clock is set right
                if (clock < go || wait > 0) go = clock + wait;
                end = clock + wait + play;
                for (Player p : in.values()) p.stale = true;              // all scores follow: who is not among them left meanwhile
                told = clock + TOLD;
                return;
            }
            begin(k, (int) a, k == Kind.RACE ? g : 0, clock, wait, play);
            return;
        }
        if (host || !running) return;
        if (id.equals("end")) {
            if ((int) a != round) return;
            over(Math.clamp((int) b, TIME_UP, TOO_FEW));
            return;
        }
        if (!id.startsWith("score:") || (int) b != round) return;
        UUID u = who(id, 6);
        if (u == null) return;
        int f = (int) c;
        if ((f & LEFT) != 0) { in.remove(u); return; }
        if (in.size() >= MOST && !in.containsKey(u)) return;
        Player p = in.computeIfAbsent(u, Player::new);
        p.stale = false;
        p.points = Math.clamp((int) a, 0, 9999);
        p.done = (f & DONE) != 0;
        p.at = kind == Kind.RACE ? Math.max(0, d) : 0;
        p.secs = Math.max(0, d);
        p.since = Math.max(clock, go);
        boolean was = p.it;
        p.it = (f & IT) != 0;
        if (p.it && !was) {
            for (Player o : in.values()) if (o != p && o.it) { o.it = false; o.since = p.since; }
            if (clock > go + .5) safe = clock + SAFE;
        }
    }

    public void clear() {
        in.clear();
        gone.clear();
        watch.clear();
        few = told = -1;
        host = running = over = false;
        gates = 0;
    }

    // inside

    private void begin(Kind k, int r, int g, double now, double wait, double play) {
        clear();
        clock = now;
        kind = k; round = r; gates = g; reason = TIME_UP;
        go = now + wait;
        end = go + play;
        safe = go + (wait > 0 ? SAFE : 0);
        running = true;
    }

    private void seen(double now) {
        if (now > clock || !running && !over) clock = now;
        if (told >= 0 && clock >= told) { told = -1; if (running && !host) in.values().removeIf(p -> p.stale); }
        if (running && !host && clock > end + GRACE) {                    // the end never came
            for (Player p : in.values()) keep(p, end);
            over(TIME_UP);
        }
        if (over && clock >= until) { over = false; in.clear(); gone.clear(); }
    }

    private Player join(Player p) { p.since = Math.max(clock, go); p.asked = clock; in.put(p.who, p); return p; }

    private void it(Player next) {
        for (Player o : in.values()) { keep(o, clock); o.it = o == next; }
        safe = Math.max(clock, go) + SAFE;
    }

    /** TAG: writes down the seconds up to {@code t}. */
    private void keep(Player p, double t) {
        p.secs = secs(p, t);
        p.since = Math.max(p.since, Math.min(t, end));
    }
    private double secs(Player p, double t) { return kind != Kind.TAG || p.it ? p.secs : p.secs + Math.max(0, Math.min(t, end) - p.since); }
    private int points(Player p) { return kind != Kind.TAG ? p.points : (int) (running ? secs(p, clock) : p.secs); }

    /** The host ends it: the last seconds of TAG go out first, so that every list is the same. */
    private List<Out> finish(int why) {
        List<Out> l = new ArrayList<>();
        if (kind == Kind.TAG) for (Player p : in.values()) {
            keep(p, clock);
            p.secs = Math.floor(p.secs + 1e-6);
            l.add(score(p));
        }
        l.add(new Out("end", round, why, 0, 0));
        over(why);
        return l;
    }
    private void over(int why) { running = false; over = true; reason = why; until = clock + CARD; }

    private boolean allDone() {
        for (Player p : in.values()) if (!p.done) return false;
        return in.size() >= MIN;                                          // the other one may only have a short break
    }

    private Out head() { return new Out("start:" + kind.word(), round, (float) Math.max(0, go - clock), (float) (end - Math.max(clock, go)), gates); }
    private Out score(Player p) {
        double s = secs(p, clock);
        return new Out(id(p.who), kind == Kind.TAG ? (int) s : p.points, round, (p.it ? IT : 0) | (p.done ? DONE : 0), kind == Kind.TAG ? (float) s : p.at);
    }

    private List<Player> sorted() {
        List<Player> l = new ArrayList<>(in.values());
        l.sort((a, b) -> { int c = better(a, b); return c != 0 ? c : a.who.compareTo(b.who); });    // the same order on every PC
        return l;
    }
    /** Below 0 = {@code a} is ahead, 0 = level. In the race who was at the last gate first is ahead. */
    private int better(Player a, Player b) {
        int c = Integer.compare(points(b), points(a));
        return c != 0 || kind != Kind.RACE ? c : Float.compare(a.at, b.at);
    }

    private static boolean near(float[] a, float[] b, double reach) {
        if (a == null || b == null || a.length < 3 || b.length < 3) return false;
        double x = a[0] - b[0], y = a[1] - b[1], z = a[2] - b[2];
        return x * x + y * y + z * z <= reach * reach;                    // false for "not a number"
    }

    private static String id(UUID u) { return "score:" + hex(u); }
    /** A uuid as it is written in the acts: 32 small hex letters. */
    public static String hex(UUID u) { return u.toString().replace("-", ""); }
    /** The player an act is about ("hit:...", "tag:...", "score:..."); null = not readable. */
    public static UUID who(String id) { return who(id, id == null ? 0 : id.indexOf(':') + 1); }
    private static UUID who(String id, int from) {
        if (id == null || id.length() != from + 32) return null;
        for (int i = from; i < id.length(); i++) if (Character.digit(id.charAt(i), 16) < 0) return null;
        return new UUID(Long.parseUnsignedLong(id, from, from + 16, 16), Long.parseUnsignedLong(id, from + 16, from + 32, 16));
    }
}
