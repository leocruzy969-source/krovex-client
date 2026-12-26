package com.krovex.client.lobby;

import com.krovex.client.KrovexClientMod;
import com.krovex.client.features.Outfits;
import com.krovex.client.features.PartySky;
import com.krovex.client.lobby.games.LobbyMatch;
import com.krovex.client.lobby.games.Match;
import com.krovex.client.lobby.games.RaceTrack;
import com.krovex.client.lobby.LobbyPeople.Person;
import com.krovex.client.lobby.live.LobbyLive;
import com.krovex.client.lobby.live.LobbyLive.Act;
import com.krovex.client.lobby.live.LobbyLive.Guest;
import com.krovex.client.lobby.live.LobbyLive.Move;
import com.krovex.client.lobby.live.LobbyLive.Place;
import com.krovex.client.lobby.things.LobbyThings;
import com.krovex.client.sky.SkyPreset;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Lobby together, the picture's side of it: where the others are now (a little behind, so that they glide from one report to
 * the next), what they do, which lamps are on, and which place and sky a visitor sees. {@link LobbyStage} asks it every frame,
 * {@link LobbyPeople} and {@link LobbyThings} show what comes from it and tell it what you do. Render thread only.
 * <p>
 * What somebody did travels as an {@link Act}; the words ({@code what}: {@code id}, numbers a b c d):
 * <pre>
 * emote  : the emote's key                     swing, hop : -
 * five   : who the high five is with (32 hex)  pet        : -
 * hold   : -, a = how many balls, b = of what  throw      : a thing, "who:" + 32 hex or "", a b c = where it lands, d = of what
 * lamp   : thing, a = 1 on, b = its version    ring, stir : thing, a = how hard, d = 1 by a ball
 * hit    : thing, a = hearts, b = 1 critical, c = which way it is pushed, d = 1 by a ball
 * rocket : thing, a b c = where it bursts, d = its colour
 * game   : the games, see {@link LobbyMatch}
 * </pre>
 * A thing is {@code <place>:<its id>}: what happens in another place than the one on screen shows nothing here. Everything that
 * comes in was sent by another PC, so every number is checked again before it is used.
 */
public final class LobbyShared implements LobbyLive.Scene {
    /** Where the news come from and go to: {@link LobbyLive}, or a made-up line in tests. */
    interface Line {
        /** 0 = not in a shared Lobby (or not yet), 1 = you host it, 2 = you visit. Stays while a broken line comes back. */
        int side();
        boolean on();
        List<Guest> people();
        Place place();
        void me(float x, float y, float z, float yaw, int flags);
        void act(Act a);
        default long now() { return System.nanoTime(); }
    }

    private static final Line LIVE = new Line() {
        @Override public int side() { return LobbyLive.visiting() ? 2 : LobbyLive.hosting() ? 1 : 0; }
        @Override public boolean on() { return LobbyLive.on(); }
        @Override public List<Guest> people() { return LobbyLive.people(); }
        @Override public Place place() { return LobbyLive.place(); }
        @Override public void me(float x, float y, float z, float yaw, int flags) { LobbyLive.me(x, y, z, yaw, flags); }
        @Override public void act(Act a) { LobbyLive.act(a); }
    };

    private static final long MS = 1_000_000L, SECOND = 1_000 * MS;
    /** How far behind now the others are drawn: enough that the next report is usually there, more when the line is bumpy. */
    private static final long BEHIND = 150 * MS, MOST = 450 * MS, BETWEEN = 135 * MS;
    /** Two reports further apart than this: somebody stood still in between, and set off only just before the second one. */
    private static final long PAUSE = 300 * MS, SET_OFF = 150 * MS;
    /** Something older than this is not shown any more (the title was covered for a while). */
    private static final long OLD = 1500 * MS;
    private static final int KEPT = 32, WAITING = 64, LAMPS = 64;
    /** What this player sends at most: so many at once, so many a second. */
    private static final float BURST = 20, PER_SECOND = 6;

    /** Where somebody is now. One object per person, used again. */
    static final class Where {
        float x, y, z, yaw;
        boolean sit, air;
    }

    /** What is known about one of the others. */
    private static final class Trail {
        final ArrayList<Move> moves = new ArrayList<>();
        final ArrayDeque<Due> acts = new ArrayDeque<>();
        final Where now = new Where();
        double behind = BEHIND, late;
    }

    private record Due(long at, Act act) {}

    /** A lamp: on or off, how often it was switched, and who did it last (null = the host). */
    private record Lamp(boolean on, int version, UUID by) {}

    private final Line line;
    private final LobbyPeople people;
    private final LobbyThings things;
    private final Map<UUID, Trail> trails = new HashMap<>();
    private final Map<String, Lamp> lamps = new LinkedHashMap<>();
    private final Set<String> unsent = new LinkedHashSet<>();     // lamps whose news still have to go out
    private boolean in;                                            // in a shared Lobby, as far as the scene knows
    private int visits;                                            // how many of them so far: every one is another place
    private UUID host;
    private List<Guest> crowd = List.of();
    private Place theirs;                                          // the host's place, also while a broken line comes back
    private String shown, wanted;                                  // the place on screen, and the one that should be
    private boolean shownVisit;                                    // that is the place of a host you visit
    private final Map<String, Act> games = new LinkedHashMap<>();  // what the game still has to tell, the newest of each kind
    private long gamesFrom;                                        // since when some of it waits
    private int hits;
    private final LobbyMatch match;
    private float round;
    private LobbyScene scene;                                      // for the race: the place on screen, and its rings once asked for
    private LobbyGround ground;
    private List<float[]> gates;
    private float budget = BURST;
    private long budgetAt;

    LobbyShared(LobbyPeople people, LobbyThings things) { this(people, things, LIVE); }

    LobbyShared(LobbyPeople people, LobbyThings things, Line line) {
        this.people = people;
        this.things = things;
        this.line = line;
        match = line == LIVE ? LobbyMatch.get() : new LobbyMatch();
        match.room(room);
        people.shared(this);
        things.shared(this);
    }

    // ------------------------------------------------------------------ in and out

    /** Notices that a shared Lobby began or ended; the news of a new one may come before the next frame. */
    private void notice() {
        int side = line.side();
        if (side == 0) {
            if (!in) return;
            in = false;
            crowd = List.of();
            trails.clear();
            unsent.clear();
            over();
            return;
        }
        List<Guest> now = line.people();
        UUID its = null;
        for (Guest g : now) if (g.host()) { its = g.uuid(); break; }
        if (!in || its != null && host != null && !its.equals(host)) {
            in = true;
            visits++;
            host = null;
            theirs = null;
            trails.clear();
            lamps.clear();
            unsent.clear();
            over();
            budget = BURST;
        }
        if (its != null) host = its;
        Place p = side == 2 ? line.place() : null;
        if (p != null) theirs = p;
        if (!now.isEmpty() && now != crowd) {                      // while a broken line comes back everybody just stands there
            crowd = now;
            trails.keySet().removeIf(who -> now.stream().noneMatch(g -> g.uuid().equals(who)));       // whoever left is forgotten
        }
    }

    boolean visiting() { return in && line.side() == 2; }
    private boolean hosting() { return in && line.side() == 1; }

    /** The picture on screen is that of a shared Lobby: only its people are there, and what you do is seen by them. */
    public boolean active() { return shownVisit || hosting() && shown != null && known(shown); }

    /** You came into somebody else's place: you start next to them. */
    public boolean guest() { return shownVisit; }

    /** The place to show instead of your own ({@code mine}): the host's while visiting; a host never shows a saved spawn. */
    String place(String mine) {
        notice();
        if (visiting() && theirs != null) return theirs.scene() != null && known(theirs.scene()) ? theirs.scene() : LobbyScene.KEYS[0];
        return hosting() && !known(mine) ? LobbyScene.KEYS[0] : mine;
    }

    private static boolean known(String key) { return List.of(LobbyScene.KEYS).contains(key); }

    /** Another word for every visit: going there and back always goes dark, also when both show the same place. */
    String visit() {
        notice();
        return visiting() && theirs != null ? visits + ":" : "";
    }

    /** This place is on screen now. */
    void shown(String key, boolean visit) {
        shown = key;
        shownVisit = visit;
    }

    /** The things of the new place are there: visitors who are in it already hear which lamps are off. */
    void entered() { if (hosting()) unsent.addAll(lampsHere()); }

    /** The place that should be on screen; null while another one comes. */
    void want(String key) { wanted = key; }

    /** The Lobby is not on screen any more (a world was joined). */
    void release() {
        shown = null;
        shownVisit = false;
        scene = null;
        ground = null;
        gates = null;
        match.tick();                                              // a game you host ends with it
    }

    // ------------------------------------------------------------------ the games

    /** The game of this Lobby. */
    public LobbyMatch match() { return match; }

    /** The place on screen and its walk map. */
    void track(LobbyScene scene, LobbyGround ground) {
        if (scene == this.scene && ground == this.ground) return;
        if (scene != this.scene) gates = null;
        this.scene = scene;
        this.ground = ground;
    }

    /** Every client tick, also while something covers the title. */
    void tick() {
        notice();
        if (!in) return;
        match.tick();
        gamesOut();
    }

    private void over() {
        games.clear();
        round = 0;
        match.clear();
    }

    /** Before anything else you do: a score or a hit must arrive, a wave may get lost. */
    private void gamesOut() {
        if (games.isEmpty() || !line.on()) { gamesFrom = line.now(); return; }
        // in a snowball fight scores come all the time: they leave room for your own throws, but never wait for long
        boolean calm = match.host() && match.kind() == Match.Kind.SNOW && match.running() && line.now() - gamesFrom < SECOND;
        for (var i = games.values().iterator(); i.hasNext(); i.remove()) {
            Act a = i.next();
            if (!spend(calm && a.id().startsWith("score:") ? 4 : 1)) return;
            a = match.fresh(a);
            if (a != null) line.act(a);
        }
        gamesFrom = line.now();
    }

    /** Somebody was here at most this long ago. */
    private static final long JUST_NOW = 600 * MS;

    private final LobbyMatch.Room room = new LobbyMatch.Room() {
        @Override public boolean in() { return in; }
        @Override public boolean host() { return hosting(); }
        @Override public boolean shows() { return active(); }
        @Override public String key() { return shown; }
        @Override public double now() { return line.now() / 1e9; }
        @Override public UUID hostId() { return host; }
        @Override public List<Guest> crowd() { return crowd; }
        @Override public float[] seen(UUID who) { return people.where(who); }

        @Override public UUID me() {
            for (Guest g : crowd) if (g.you()) return g.uuid();
            return people.me();
        }

        @Override public float[] recent(UUID who, float[] near) {
            Trail t = trails.get(who);
            if (t == null) return who != null && who.equals(me()) ? people.where(who) : null;
            Move best = null;
            float far = 0;
            long now = line.now();
            for (int i = t.moves.size() - 1; i >= 0; i--) {        // the newest one always counts: whoever stands still tells nothing
                Move m = t.moves.get(i);
                if (!here(m) || best != null && (near == null || now - m.at() > JUST_NOW)) break;
                float d = near == null ? 0 : (float) Math.hypot(m.x() - near[0], m.z() - near[2]);
                if (best == null || d < far) { best = m; far = d; }
            }
            return best == null ? null : new float[] {best.x(), best.y(), best.z(), best.yaw()};
        }

        @Override public List<float[]> gates() {
            if (gates == null && scene != null && ground != null) gates = RaceTrack.gates(scene, ground);
            return gates == null ? List.of() : gates;
        }

        @Override public void send(Act a) {
            if (a.id().startsWith("start:") && a.a() != round) {   // the same one again only sets the clock right
                games.clear();
                round = a.a();
            }
            boolean hit = a.id().startsWith("hit:");
            if (!line.on() && (hit || a.id().startsWith("tag:"))) return;     // too late once the line is back
            String key = a.id().equals("gate") ? "gate" + a.b() : hit ? a.id() + "#" + hits++ : a.id();      // two hits are two points
            games.remove(key);                                     // the newest goes last: an end never overtakes a score
            games.put(key, a);
        }
    };

    // ------------------------------------------------------------------ the sky

    private String skyWire = "";
    private SkyPreset sky;

    /** The host's sky while their place is on screen; null = your own. */
    SkyPreset sky() {
        if (!shownVisit) return null;
        Place p = visiting() ? theirs : null;                      // on the way home theirs stays until it is dark
        if (p != null && p.sky() != null && !p.sky().equals(skyWire)) {
            skyWire = p.sky();
            sky = PartySky.read(skyWire);
        }
        if (sky == null) return null;
        var store = KrovexClientMod.skyPresetStore();              // less motion is your own choice
        sky.setLowMotion(store != null && store.findById(sky.id()).map(SkyPreset::lowMotion).orElse(false));
        return sky;
    }

    private String told = "", seen = "";
    private int ticks, still;

    /** What a host shows the others, asked every tick: the sky only when it has stayed the same for half a second. */
    Place mine(String place, SkyPreset own) {
        if (ticks++ % 5 == 0) {
            String now = PartySky.write(own);
            still = now.equals(seen) ? still + 1 : 0;
            seen = now;
            if (still >= 2 || told.isEmpty()) told = now;
        }
        return new Place(place(place), told);
    }

    // ------------------------------------------------------------------ what comes in (from LobbyLive.tick)

    @Override public void move(UUID who, Move m) {
        notice();
        if (!in || who == null || m == null || !fine(m.x(), 512) || !fine(m.y(), 512) || !fine(m.z(), 512) || !Float.isFinite(m.yaw())) return;
        Trail t = trail(who);
        if (t == null) return;
        long now = line.now(), at = Math.min(m.at(), now);
        // how late it is here: up at once, down again slowly
        double late = Math.min(now - at, MOST);
        t.late = Math.max(late, t.late + (late - t.late) * .04);
        ArrayList<Move> l = t.moves;
        if (!l.isEmpty()) at = Math.max(at, l.getLast().at() + MS);
        l.add(at == m.at() ? m : new Move(m.x(), m.y(), m.z(), m.yaw(), m.flags(), at));
        if (l.size() > KEPT) l.removeFirst();
    }

    private static boolean fine(float v, float most) { return Float.isFinite(v) && Math.abs(v) <= most; }

    private Trail trail(UUID who) {
        Trail t = trails.get(who);
        if (t == null && trails.size() < 32) trails.put(who, t = new Trail());
        return t;
    }

    @Override public void act(UUID who, Act a) {
        notice();
        if (!in || who == null || a == null || a.what() == null || a.id() == null || !fine(a.a(), 1e6f) || !fine(a.b(), 1e6f) || !fine(a.c(), 1e6f) || !Float.isFinite(a.d())) return;
        // a lamp counts even when nobody looks; the news about it only make it click
        if (a.what().equals("lamp") && !lamp(a.id(), a.a() > .5f, Math.max(0, Math.round(a.b())), who.equals(host) ? null : who)) return;
        if (a.what().equals("game")) { match.act(who, a); return; }  // at once, also when nobody looks
        Trail t = trail(who);
        if (t == null) return;
        if (t.acts.size() >= WAITING) t.acts.removeFirst();
        t.acts.add(new Due(line.now() + (long) t.behind, a));
    }

    /** Takes over a switched lamp; false = we know better. Two at the same time: the host's counts, else the greater id's. */
    private boolean lamp(String id, boolean on, int version, UUID by) {
        Lamp was = lamps.get(id);
        if (was != null && (version < was.version || version == was.version && by != null && (was.by == null || was.by.compareTo(by) > 0))) return false;
        if (was == null && lamps.size() >= LAMPS) return false;
        lamps.put(id, new Lamp(on, version, by));
        unsent.remove(id);
        return true;
    }

    /** For somebody who just came in: every lamp of the place that is off or was switched. */
    @Override public List<Act> now() {
        notice();
        if (!hosting()) return List.of();
        List<Act> out = new ArrayList<>();
        for (String id : lampsHere()) out.add(news(id));
        out.addAll(match.now());
        return out;
    }

    private Act news(String id) {
        Lamp l = lamps.get(id);
        return new Act("lamp", id, l.on ? 1 : 0, l.version, 0, 0);
    }

    /** The lamps of the place that somebody else has to hear about; those that were off before are written down now. */
    private List<String> lampsHere() {
        List<String> out = new ArrayList<>();
        if (shown == null || !known(shown)) return out;              // a saved spawn never leaves this PC, not even its lamps
        for (String id : things.dark()) lamps.putIfAbsent(id, new Lamp(false, 0, null));
        for (String id : lamps.keySet()) if (id.startsWith(shown + ":")) out.add(id);
        return out;
    }

    // ------------------------------------------------------------------ for the things

    /** Is this lamp on? null = nobody switched it, it is as it was. */
    public Boolean lit(String id) {
        Lamp l = lamps.get(id);
        return l == null ? null : l.on;
    }

    /** You switched a lamp. */
    public void switched(String id, boolean on) {
        if (!active()) return;
        Lamp was = lamps.get(id);
        if (was == null && lamps.size() >= LAMPS) return;
        lamps.put(id, new Lamp(on, was == null ? 1 : was.version + 1, hosting() ? null : people.me()));
        unsent.add(id);
        lampsOut();
    }

    /** News that do not fit now go out with one of the next frames: in the end every lamp is the same everywhere. */
    private void lampsOut() {
        for (var i = unsent.iterator(); i.hasNext() && line.on() && spend(); i.remove()) line.act(news(i.next()));
    }

    /** You did something the others should see; nothing happens outside a shared Lobby. */
    public void did(String what, String id, float a, float b, float c, float d) {
        if (active() && line.on() && spend()) line.act(new Act(what, id, a, b, c, d));
    }

    private boolean spend() { return spend(1); }

    /** Takes one when there are at least {@code least}. */
    private boolean spend(float least) {
        long now = line.now();
        if (budgetAt != 0) budget = Math.min(BURST, budget + (now - budgetAt) / 1e9f * PER_SECOND);
        budgetAt = now;
        if (budget < least) return false;
        budget--;
        return true;
    }

    /** An id for the wire: 32 small hex digits. */
    public static String hex(UUID who) { return who.toString().replace("-", ""); }

    /** The other way round; null = none. */
    public static UUID uuid(String hex) {
        if (hex.length() != 32) return null;
        try {
            return new UUID(Long.parseUnsignedLong(hex, 0, 16, 16), Long.parseUnsignedLong(hex, 16, 32, 16));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    // ------------------------------------------------------------------ every frame

    /** Before the people move: what is due now happens. */
    void frame(float dt) {
        notice();
        long now = line.now();
        for (Trail t : trails.values()) {
            // the delay itself changes slowly, or they would jump
            double want = Math.clamp(BETWEEN + t.late, BEHIND, MOST);
            t.behind += Math.clamp(want - t.behind, -.05 * dt * SECOND, .25 * dt * SECOND);
        }
        match.tick();
        gamesOut();
        if (!active()) return;
        lampsOut();
        for (UUID who : List.copyOf(trails.keySet())) {
            Trail t = trails.get(who);
            while (t != null && !t.acts.isEmpty() && t.acts.peek().at <= now) {
                Due d = t.acts.poll();
                play(who, d.act, now - d.at > OLD);
            }
        }
    }

    private void play(UUID who, Act a, boolean old) {
        if (a.what().equals("lamp")) { things.lamp(a.id(), old); return; }
        if (old) return;
        switch (a.what()) {
            case "emote" -> people.does(who, Outfits.emoteIndex(a.id()));
            case "five" -> { UUID with = uuid(a.id()); if (with != null) people.five(who, with); }
            case "hop" -> people.hop(who);
            case "swing" -> people.swing(who);
            default -> things.act(who, a);
        }
    }

    /** Where you are, after your feet moved. */
    void me(float x, float y, float z, float yaw, boolean sit, boolean run, boolean air) {
        if (!active() || !line.on() || !shown.equals(wanted)) return;
        line.me(x, y, z, yaw, (sit ? LobbyLive.SIT : 0) | (run ? LobbyLive.RUN : 0) | (air ? LobbyLive.AIR : 0) | tag());
    }

    /** The place goes along with the flags: whoever is not in this one yet (or any more) is not drawn here. */
    private int tag() { return LobbyScene.index(shown) + 1 << 4; }

    private boolean here(Move m) {
        int of = m.flags() >> 4 & 15;
        return of == 0 || of == LobbyScene.index(shown) + 1;
    }

    /** Everybody in the shared Lobby, the host first, you among them. */
    List<Person> guests() {
        List<Person> out = new ArrayList<>();
        boolean you = false;
        for (Guest g : crowd) {
            you |= g.you();
            out.add(LobbySkins.guest(g));
        }
        if (!you) out.addFirst(people.self());
        return out;
    }

    /** Which one of the visitors you are, from 0. */
    int number() {
        int n = 0;
        for (Guest g : crowd) if (g.you()) return n; else if (!g.host()) n++;
        return n;
    }

    /** Where the host stands: x, y, z, yaw and 1 when they sit; null = not known, or still on their way. */
    float[] host() {
        Trail t = host == null ? null : trails.get(host);
        if (t == null || t.moves.isEmpty() || !here(t.moves.getLast())) return null;
        Move m = t.moves.getLast();
        int n = t.moves.size();
        if (n > 1 && line.now() - m.at() < 400 * MS && far(t.moves.get(n - 2), m) > .05f) return null;
        return new float[] {m.x(), m.y(), m.z(), m.yaw(), m.flags() & LobbyLive.SIT};
    }

    /** Does one of the others stand (or arrive) here? */
    boolean taken(float x, float z) {
        for (Trail t : trails.values()) {
            Move m = t.moves.isEmpty() ? null : t.moves.getLast();
            if (m != null && here(m) && Math.hypot(m.x() - x, m.z() - z) < .8) return true;
        }
        return false;
    }

    private static float far(Move a, Move b) { return (float) Math.hypot(b.x() - a.x(), b.z() - a.z()); }

    /** Where this one is now; null = nothing heard yet, or they are in another place. */
    Where where(UUID who) {
        Trail t = trails.get(who);
        return t == null || t.moves.isEmpty() ? null : at(t, line.now() - (long) t.behind) ? t.now : null;
    }

    /** Puts {@code t.now} where they were at this time; false = in another place. */
    private boolean at(Trail t, long when) {
        List<Move> l = t.moves;
        int i = l.size() - 1;
        while (i >= 0 && l.get(i).at() > when) i--;                // the last report before
        while (i > 2) { l.removeFirst(); i--; }                    // one more stays: which way they came from
        Move a = l.get(Math.max(i, 0));
        if (!here(a)) return false;
        Where w = t.now;
        w.x = a.x();
        w.y = a.y();
        w.z = a.z();
        w.yaw = a.yaw();
        w.sit = (a.flags() & LobbyLive.SIT) != 0;
        w.air = (a.flags() & LobbyLive.AIR) != 0;
        if (i < 0 || i == l.size() - 1) return true;
        Move b = l.get(i + 1);
        long from = b.at() - a.at() > PAUSE ? b.at() - SET_OFF : a.at();
        float k = (when - from) / (float) (b.at() - from);
        if (k <= 0 || !here(b) || far(a, b) > 6) return true;
        w.sit = (b.flags() & LobbyLive.SIT) != 0;
        w.air |= (b.flags() & LobbyLive.AIR) != 0;
        w.yaw = a.yaw() + LobbyWalk.wrap(b.yaw() - a.yaw()) * k;
        float span = (b.at() - from) / 1e9f;
        Move before = i > 0 && a.at() == from && a.at() - l.get(i - 1).at() <= PAUSE ? l.get(i - 1) : null;
        Move after = i + 2 < l.size() && l.get(i + 2).at() - b.at() <= PAUSE ? l.get(i + 2) : null;
        boolean rests = before == null, stops = i + 2 < l.size() && after == null;
        w.x = curve(k, span, before == null ? 0 : before.x(), a.x(), b.x(), after == null ? 0 : after.x(), gap(before, a), gap(b, after), rests, stops);
        w.y = curve(k, span, before == null ? 0 : before.y(), a.y(), b.y(), after == null ? 0 : after.y(), gap(before, a), gap(b, after), rests, stops);
        w.z = curve(k, span, before == null ? 0 : before.z(), a.z(), b.z(), after == null ? 0 : after.z(), gap(before, a), gap(b, after), rests, stops);
        return true;
    }

    private static float gap(Move a, Move b) { return a == null || b == null ? 0 : (b.at() - a.at()) / 1e9f; }

    /** From a to b without a corner at either: the speeds there come from the reports around them, and never overshoot. */
    private static float curve(float k, float span, float before, float a, float b, float after, float gapA, float gapB, boolean rests, boolean stops) {
        float slope = (b - a) / span;
        float in = gapA > 0 ? both((a - before) / gapA, slope) : rests ? 0 : slope, out = gapB > 0 ? both(slope, (after - b) / gapB) : stops ? 0 : slope;
        float k2 = k * k, k3 = k2 * k;
        return a * (2 * k3 - 3 * k2 + 1) + in * span * (k3 - 2 * k2 + k) + b * (3 * k2 - 2 * k3) + out * span * (k3 - k2);
    }

    private static float both(float p, float q) { return p * q <= 0 ? 0 : 2 * p * q / (p + q); }
}
