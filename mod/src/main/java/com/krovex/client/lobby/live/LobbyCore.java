package com.krovex.client.lobby.live;

import com.krovex.client.features.world.LobbyTunnel;
import com.krovex.client.lobby.live.LobbyLive.Act;
import com.krovex.client.lobby.live.LobbyLive.Guest;
import com.krovex.client.lobby.live.LobbyLive.Move;
import com.krovex.client.lobby.live.LobbyLive.Place;
import com.krovex.client.lobby.live.LobbyLive.Scene;
import com.krovex.client.lobby.live.LobbyLive.State;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Pattern;

/**
 * What {@link LobbyLive} knows about the Lobby you share or visit, without the game around it: who is there, what is sent how often, and when
 * the others were where. One thread only (the game's); the line's threads just fill a queue that {@link #tick} empties.
 */
final class LobbyCore {
    /** What it needs from outside. {@code token} is asked on a thread of its own and may block. */
    interface Home {
        String base();
        String token();
        void badToken();
        boolean blocked(String uuid);
    }

    static final long STEP = 125_000_000L;                                    // ns between two moves of somebody who walks
    private static final long REST = 2 * STEP, GRACE = 6_000_000_000L, SKY_STILL = 1_000_000_000L;
    private static final float WIDE = 512;                                    // the server takes no place further out
    /** The server allows 20 a second and 60 at once; this stays well below. */
    private static final double PER_SECOND = 15, BURST = 40;
    private static final int KEEP_ACTS = 100, KEEP_EARLY = 200, KEEP_EVENTS = 4000;
    private static final Pattern WORD = Pattern.compile("[a-z0-9_:-]{0,40}"), SCENE_KEY = Pattern.compile("[a-z0-9_-]{1,40}");

    /** One visit or one open Lobby. */
    private static final class Session {
        final boolean host;
        final ConcurrentLinkedQueue<LobbyTunnel.Event> events = new ConcurrentLinkedQueue<>();
        final AtomicInteger waiting = new AtomicInteger();
        LobbyTunnel tunnel;
        Session(boolean host) { this.host = host; }

        /** From the line's threads. When the game stands still for long, single moves and acts may be lost, never who comes and goes. */
        void hear(LobbyTunnel.Event e) {
            if ((e instanceof LobbyTunnel.Moved || e instanceof LobbyTunnel.Did) && waiting.get() > KEEP_EVENTS) return;
            waiting.incrementAndGet();
            events.add(e);
        }
    }

    private final Home home;
    private Session session;
    private State state = State.OFF;
    private String hostName = "", trouble = "";
    private UUID hostId, me;
    private boolean wrong;

    private final Map<UUID, LobbyTunnel.Person> in = new LinkedHashMap<>();
    /** They were here before the line broke and have not been back since: until when they stay on the list. */
    private final Map<UUID, Long> late = new HashMap<>();
    private List<Guest> people = List.of();
    private final Map<UUID, Move> last = new HashMap<>();

    private Scene scene;
    private record Early(UUID who, Act act) {}
    /** What was done before the scene listened. */
    private final ArrayDeque<Early> early = new ArrayDeque<>();
    /** The host's scene still has to tell them how things are. */
    private final Set<UUID> newcomers = new HashSet<>();

    private Place theirs, mine = new Place("campfire", "");
    private boolean walkIn, placeChanged;
    private String skyNow = "";
    private long skySince;

    private double left = BURST;
    private long filledAt;
    /** {@code to} null = for everybody. */
    private record Out(Act act, String to) {}
    private final ArrayDeque<Out> out = new ArrayDeque<>();
    private float[] at, sentAt;
    private long movedAt;

    LobbyCore(Home home) { this.home = home; }

    State state() { return state; }
    boolean hosting() { return session != null && session.host; }
    boolean visiting() { return session != null && !session.host; }
    String hostName() { return hostName; }
    /** Whose Lobby you visit, null = nobody's. */
    UUID hostId() { return hostId; }
    String trouble() { return trouble; }
    /** The trouble is a failure (not a host who closed the Lobby or removed you). */
    boolean wrong() { return wrong; }
    void trouble(String words, boolean failed) { trouble = words; wrong = failed; }
    List<Guest> people() { return people; }
    Place place() { return visiting() && state == State.ON ? theirs : null; }

    // ------------------------------------------------------------------------------------------------ begin and end

    void open() {
        if (session != null) return;
        Session s = begin(true);
        s.tunnel = LobbyTunnel.host(home.base(), home::token, home::badToken, walkIn, mine.scene(), mine.sky(), s::hear);
    }

    void visit(UUID host, String name) {
        leave(0);
        Session s = begin(false);
        hostId = host;
        hostName = name;
        s.tunnel = LobbyTunnel.visit(home.base(), home::token, home::badToken, host.toString(), name, s::hear);
    }

    private Session begin(boolean host) {
        trouble("", false);
        state = State.CONNECTING;
        placeChanged = false;                                                  // the first "open" says it
        return session = new Session(host);
    }

    /** {@code millis} = how long to wait until the goodbye is out (the game stops), 0 = not at all. */
    void leave(long millis) {
        Session s = session;
        if (s == null) return;
        clear();
        if (millis > 0) s.tunnel.close(millis); else s.tunnel.close();
    }

    private void clear() {
        session = null;
        state = State.OFF;
        hostName = "";
        hostId = me = null;
        in.clear();
        late.clear();
        people = List.of();
        last.clear();
        early.clear();
        newcomers.clear();
        theirs = null;
        out.clear();
        at = sentAt = null;
        left = BURST;
        filledAt = movedAt = 0;
    }

    /** The host: out, and not in again without a new invite. */
    void remove(UUID who) {
        if (!hosting() || who.equals(me)) return;
        session.tunnel.remove(who.toString());
        spend();
        if (in.remove(who) != null) { forget(who); list(); }
    }

    // ------------------------------------------------------------------------------------------------ the host's place

    void walkIn(boolean on) {
        if (walkIn == on) return;
        walkIn = on;
        placeChanged = true;
    }

    /** Every frame. Another place is told at once, a sky once it stays (not every step of a slider). */
    void showing(String key, String sky, long now) {
        if (!SCENE_KEY.matcher(key).matches()) return;
        if (!sky.equals(skyNow)) { skyNow = sky; skySince = now; }
        String tell = state == State.OFF || now - skySince >= SKY_STILL ? sky : mine.sky();
        if (key.equals(mine.scene()) && tell.equals(mine.sky())) return;
        mine = new Place(key, tell);
        placeChanged = true;
    }

    // ------------------------------------------------------------------------------------------------ what you do

    void me(float x, float y, float z, float yaw, int flags, long now) {
        if (state != State.ON || !Float.isFinite(x) || !Float.isFinite(y) || !Float.isFinite(z) || !fine(yaw)) return;
        at = new float[] {wide(x), wide(y), wide(z), yaw, flags};
        move(now);
    }

    private static float wide(float v) { return Math.clamp(v, -WIDE, WIDE); }

    private void move(long now) {
        if (at == null || movedAt != 0 && now - movedAt < STEP || !moved(at, sentAt)) return;
        fill(now);
        if (left < 1 || !session.tunnel.move(at)) return;
        spend();
        sentAt = at;
        movedAt = now;
    }

    private static boolean moved(float[] a, float[] b) {
        return b == null || Math.abs(a[0] - b[0]) > .004f || Math.abs(a[1] - b[1]) > .004f || Math.abs(a[2] - b[2]) > .004f || Math.abs(a[3] - b[3]) > .5f || a[4] != b[4];
    }

    void act(Act a) {
        if (state != State.ON || !fine(a)) return;
        if (out.size() >= KEEP_ACTS) out.poll();
        out.add(new Out(a, null));
    }

    private static boolean fine(Act a) {
        return a != null && a.what() != null && a.id() != null && !a.id().startsWith("server:") && WORD.matcher(a.what()).matches() && WORD.matcher(a.id()).matches()
                && fine(a.a()) && fine(a.b()) && fine(a.c()) && fine(a.d());
    }

    private static boolean fine(float v) { return Math.abs(v) <= 1e9f; }        // NaN is not

    private void fill(long now) {
        if (filledAt != 0) left = Math.min(BURST, left + (now - filledAt) / 1e9 * PER_SECOND);
        filledAt = now;
    }

    private void spend() { left = Math.max(0, left - 1); }

    // ------------------------------------------------------------------------------------------------ every tick

    /** The scene that shows the others; null = none does now. */
    void scene(Scene s) {
        if (s == scene) return;
        scene = s;
        if (s != null) for (Map.Entry<UUID, Move> e : last.entrySet()) if (!hidden(e.getKey())) s.move(e.getKey(), e.getValue());
    }

    void tick(long now) {
        Session s = session;
        if (s == null) return;
        for (LobbyTunnel.Event e; session == s && (e = s.events.poll()) != null; ) {
            s.waiting.decrementAndGet();
            take(e, now);
        }
        if (session != s) return;
        boolean gone = false;
        for (UUID who : List.copyOf(late.keySet())) if (late.get(who) - now < 0) { in.remove(who); forget(who); gone = true; }
        if (gone) list();
        if (state != State.ON) return;
        if (scene != null) {
            while (!early.isEmpty()) { Early e = early.poll(); scene.act(e.who, e.act); }
            if (!newcomers.isEmpty()) welcome();
        }
        fill(now);
        if (placeChanged && s.host && left >= 1) {
            placeChanged = false;
            s.tunnel.show(walkIn, mine.scene(), mine.sky());
            spend();
        }
        move(now);
        while (left >= 3 && !out.isEmpty()) {                                  // somebody who does a lot can still walk
            Act a = out.peek().act;
            if (!s.tunnel.act(a.what(), a.id(), new float[] {a.a(), a.b(), a.c(), a.d()}, out.peek().to)) break;
            out.poll();
            spend();
        }
    }

    /** Tells who just came in what is on and off. */
    private void welcome() {
        List<Act> now = scene.now();
        if (now != null) for (UUID to : newcomers) for (Act a : now) if (fine(a)) out.add(new Out(a, to.toString().replace("-", "")));
        newcomers.clear();
    }

    private void take(LobbyTunnel.Event event, long now) {
        switch (event) {
            case LobbyTunnel.Here e -> {
                Map<UUID, LobbyTunnel.Person> before = new LinkedHashMap<>(in);
                me = id(e.you());
                in.clear();
                late.clear();
                for (LobbyTunnel.Person p : e.people()) {
                    UUID who = id(p.uuid());
                    in.put(who, p);
                    before.remove(who);
                    if (hosting() && !p.host()) newcomers.add(who);
                }
                for (Map.Entry<UUID, LobbyTunnel.Person> b : before.entrySet()) { in.put(b.getKey(), b.getValue()); late.put(b.getKey(), now + GRACE); }
                theirs = new Place(e.scene(), e.sky());
                state = State.ON;
                sentAt = null;                                                 // the server may have forgotten where you are
                list();
            }
            case LobbyTunnel.Came e -> {
                UUID who = id(e.who().uuid());
                in.put(who, e.who());
                late.remove(who);
                if (hosting()) newcomers.add(who);
                list();
            }
            case LobbyTunnel.Gone e -> {
                UUID who = id(e.uuid());
                in.remove(who);
                forget(who);
                list();
            }
            case LobbyTunnel.Place e -> theirs = new Place(e.scene(), e.sky());
            case LobbyTunnel.Moved e -> moved(id(e.uuid()), e.v(), e.at());
            case LobbyTunnel.Did e -> {
                UUID who = id(e.uuid());
                if (who.equals(me) || !in.containsKey(who) || hidden(who)) return;
                float[] v = e.v();
                Act a = new Act(e.what(), e.id(), v[0], v[1], v[2], v[3]);
                if (scene != null && early.isEmpty()) scene.act(who, a);
                else { if (early.size() >= KEEP_EARLY) early.poll(); early.add(new Early(who, a)); }
            }
            case LobbyTunnel.Ended e -> {
                clear();
                trouble(e.reason(), e.wrong());
            }
        }
    }

    private void moved(UUID who, float[] v, long when) {
        if (who.equals(me) || !in.containsKey(who)) return;
        Move prev = last.get(who);
        boolean show = scene != null && !hidden(who);
        if (prev != null && when - prev.at() > REST) {
            // they stood still until a moment ago: without this they would slide there all the time since their last move
            if (show) scene.move(who, new Move(prev.x(), prev.y(), prev.z(), prev.yaw(), prev.flags(), when - STEP));
        } else if (prev != null) {
            // steps are made evenly, only the net brings them unevenly
            long even = prev.at() + STEP, off = when - even;
            when = even + (off < 0 ? off / 2 : off / 10);
        }
        Move m = new Move(v[0], v[1], v[2], v[3], (int) v[4], when);
        last.put(who, m);
        if (show) scene.move(who, m);
    }

    private boolean hidden(UUID who) { return home.blocked(who.toString()); }

    private void forget(UUID who) {
        last.remove(who);
        late.remove(who);
        newcomers.remove(who);
        early.removeIf(e -> e.who.equals(who));
    }

    /** Makes the list anew: somebody came, went, was blocked or unblocked. */
    void list() {
        Set<UUID> before = new HashSet<>();
        for (Guest g : people) before.add(g.uuid());
        List<Guest> l = new ArrayList<>();
        for (Map.Entry<UUID, LobbyTunnel.Person> e : in.entrySet()) {
            boolean you = e.getKey().equals(me);
            if (you || !hidden(e.getKey())) l.add(new Guest(e.getKey(), e.getValue().name(), e.getValue().host(), you));
        }
        l.sort((a, b) -> Boolean.compare(b.host(), a.host()));                 // stable: the others in the order they came
        people = List.copyOf(l);
        if (scene != null) for (Guest g : people) {                            // unblocked: where they stand is known already
            Move m = g.you() || before.contains(g.uuid()) ? null : last.get(g.uuid());
            if (m != null) scene.move(g.uuid(), new Move(m.x(), m.y(), m.z(), m.yaw(), m.flags(), System.nanoTime()));
        }
    }

    /** 32 hex digits, as the server writes them. */
    static UUID id(String hex) {
        if (hex.length() != 32) return new UUID(0, 0);
        try { return new UUID(Long.parseUnsignedLong(hex, 0, 16, 16), Long.parseUnsignedLong(hex, 16, 32, 16)); }
        catch (NumberFormatException e) { return new UUID(0, 0); }
    }
}
