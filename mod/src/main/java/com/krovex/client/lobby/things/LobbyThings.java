package com.krovex.client.lobby.things;

import com.krovex.client.features.Features;
import com.krovex.client.lobby.LobbyCam;
import com.krovex.client.lobby.LobbyFx;
import com.krovex.client.lobby.LobbyPeople;
import com.krovex.client.lobby.LobbyPeople.Pointer;
import com.krovex.client.lobby.LobbyPlaces;
import com.krovex.client.lobby.LobbyScene;
import com.krovex.client.lobby.LobbyShared;
import com.krovex.client.lobby.LobbySounds;
import com.krovex.client.lobby.LobbySounds.Sound;
import com.krovex.client.lobby.PropMesh;
import com.krovex.client.lobby.games.LobbyMatch;
import com.krovex.client.lobby.games.Match;
import com.krovex.client.lobby.games.RaceTrack;
import com.krovex.client.lobby.live.LobbyLive;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

/** The things of the place on screen: which one the mouse is on, what using it does, and the parts of them that move. Render thread. */
public final class LobbyThings {
    /** Block pictures the moving parts use ({@link com.krovex.client.lobby.LobbyPictures} names); they go into the atlas of every place. */
    public static final String[] TEXTURES = ThingModels.TEXTURES;

    /** How high the shapes in {@link ThingModels} are: a box of another height makes them bigger or smaller. */
    private static float high(Thing.Kind k) {
        return switch (k) { case BELL -> 1.54f; case JUKEBOX -> .9f; case MIRROR -> 2.13f; case BOARD -> 1.86f; case GATE -> 2.17f; case DUMMY -> 1.76f; case FIREWORKS -> .95f; case PILE -> .5f; default -> 0; };
    }

    /** How high one sits: a higher box has a backrest. */
    private static float top(Thing seat) { return Math.min(seat.h(), .56f); }

    private static final int BALLS = 3, ROCKETS = 5;
    private static final float KEEP = 15, REACH = 18;       // seconds you hold on to unused balls; how far you throw

    /** A thing with everything that changes about it. */
    private static final class State {
        final Thing is;
        final boolean drawn;                                 // no block of the place shows it: all of it is drawn here
        float sky, sun;
        /** It stands on a floor nobody sees: no shadow under it. */
        boolean aloft;
        int fire = -1;                                       // its light in the scene's fires
        boolean on = true;
        float hover, level = 1;
        double since = -99;                                  // when it was last used
        float force, push;                                   // how hard, and which way
        int count;
        float left = ROCKETS;

        State(Thing is, boolean drawn) { this.is = is; this.drawn = drawn; }
    }

    private record Later(double at, Runnable run) {}

    private final LobbyPeople people;
    private final LobbyFx fx;
    private final ThingModels models = new ThingModels();
    private final Random dice = new Random();
    private LobbyActions actions = LobbyActions.NONE;
    private LobbyScene scene;
    private List<Thing> list = List.of();
    private final List<State> all = new ArrayList<>();
    private final List<Later> later = new ArrayList<>();
    private double clock, mouse = -9, note, petted = -9;
    private float shown, playing;
    /** Where the camera is: rockets go up in front of it. */
    private LobbyCam cam;
    /** What you hold to throw: how many, the last time you took or threw one, and where they came from. */
    private int balls;
    private double held;
    private int what;
    /** What the next one flies at, and when it does so at the latest. */
    private Thing target;
    private boolean atPoint;
    private double due;
    /** The seat you are on; null = you stand. */
    private Thing seat;
    /** The pet, the point and the person you aim at are things for as long as the mouse is on them. */
    private Thing pet, aim, person;
    private LobbyPeople.Person whom;
    /** The shared Lobby (null in tests without one), and what the others in it hold: how many, of what. */
    private LobbyShared shared;
    private final Map<UUID, int[]> theirs = new HashMap<>();
    /** Your own lamps as they were before a visit: on = 1 for every fire of a place. */
    private final Map<LobbyScene, float[]> own = new HashMap<>();

    public LobbyThings(LobbyPeople people, LobbyFx fx) {
        this.people = people;
        this.fx = fx;
    }

    public void actions(LobbyActions a) { actions = a; }
    public void shared(LobbyShared s) { shared = s; }

    /** Another place is on screen. */
    public void enter(LobbyScene scene) {
        this.scene = scene;
        list = scene.things;
        all.clear();
        later.clear();
        balls = 0;
        seat = target = person = null;
        theirs.clear();
        what = own();
        snow = false;
        lamps(scene);
        boolean server = LobbyPlaces.server(scene.key);
        for (int i = 0; i < scene.fireLevel.length; i++) scene.fireLevel[i] = scene.fireLevel[i] < .5f ? 0 : 1;      // a lamp you switched off stays off
        for (Thing t : list) {
            boolean blocks = t.kind() == Thing.Kind.CAMPFIRE || t.kind() == Thing.Kind.LAMP || t.kind() == Thing.Kind.SEAT;
            State s = new State(t, t.kind() != Thing.Kind.CAMPFIRE && (server || !blocks));
            reach(s);
            s.aloft = scene.unseen(t.x(), t.y(), t.z());
            if (t.kind() == Thing.Kind.LAMP || t.kind() == Thing.Kind.CAMPFIRE) {
                float best = Math.max(t.w(), t.d()) / 2 + .7f;
                for (int i = 0; i < scene.fires.size(); i++) {
                    LobbyScene.Fire f = scene.fires.get(i);
                    float far = (float) Math.hypot(f.x() - t.x(), f.z() - t.z());
                    if (far < best && f.y() > t.y() - .5f && f.y() < t.y() + t.h() + .6f) { best = far; s.fire = i; }
                }
                if (t.kind() == Thing.Kind.LAMP && s.fire >= 0) { s.on = lit(t, scene.fireLevel[s.fire] > .5f); s.level = s.on ? 1 : 0; scene.fireLevel[s.fire] = s.level; }
            }
            all.add(s);
        }
    }

    /** What lies around here to throw. */
    private int own() { return scene.air.equals("snow") ? 0 : scene.air.equals("petals") ? 1 : 2; }

    /** While visiting, the lamps are the host's; your own ones are back at home as you left them. */
    private void lamps(LobbyScene scene) {
        float[] level = scene.fireLevel;
        if (shared != null && shared.guest()) {
            own.putIfAbsent(scene, level.clone());
            java.util.Arrays.fill(level, 1);
        } else {
            float[] was = own.remove(scene);
            if (was != null) System.arraycopy(was, 0, level, 0, level.length);
        }
    }

    /** What the scene does not say about a lamp the shared Lobby knows. */
    private boolean lit(Thing lamp, boolean on) {
        Boolean theirs = shared == null || !shared.active() ? null : shared.lit(id(lamp));
        return theirs == null ? on : theirs;
    }

    /** How much sky and sun a thing gets: like the people around it, the closest ones most. */
    private void reach(State s) {
        float all = 0;
        for (int i = -1; i < scene.spots.size(); i++) {
            LobbyScene.Spot p = i < 0 ? scene.you : scene.spots.get(i);
            float dx = p.x() - s.is.x(), dz = p.z() - s.is.z(), k = 1 / (.2f + dx * dx + dz * dz);
            k *= k;
            s.sky += p.sky() * k;
            s.sun += p.sun() * k;
            all += k;
        }
        s.sky /= all;
        s.sun /= all;
    }

    public List<Thing> list() { return list; }

    /** With something to throw in your hand a click on this person throws it at them. */
    public boolean aims(LobbyPeople.Person at) { return balls > 0 && people.live() && !at.you(); }

    // ------------------------------------------------------------------ the mouse

    /** The thing a ray hits (its box), and nothing behind {@code far} blocks; null = none. While you hold something to throw, the point behind the mouse is one too. */
    public Thing at(Pointer p, float far) {
        mouse = clock;
        Thing found = null;
        float near = far;
        for (Thing t : list) {
            // a seat is low and seen from the side: the air one sits in counts too; lanterns are small
            float up = t.kind() == Thing.Kind.SEAT ? .6f : .1f, out = t.w() < .6f ? .3f : .1f, hit = hit(p, t.x(), t.y() - (out - .1f) / 2, t.z(), t.w() + out, t.h() + up + out, t.d() + out, t.yaw(), near);
            if (hit < near) { near = hit; found = t; }
        }
        float[] at = people.pet();
        if (at != null && hit(p, at[0], at[1] - .3f, at[2], .7f, .65f, .7f, 0, near) < near) {
            if (pet == null || Math.abs(pet.x() - at[0]) + Math.abs(pet.y() + .3f - at[1]) + Math.abs(pet.z() - at[2]) > .02f)
                pet = new Thing("pet", Thing.Kind.PET, at[0], at[1] - .3f, at[2], .7f, .65f, .7f, 0, at[0], at[2]);
            return pet;
        }
        person = null;
        if (balls > 0 && people.live() && (whom = people.hit(p, near)) != null && !whom.you()) {      // friends really are there: throw at them
            float[] w = people.where(whom.uuid());
            if (w != null) return person = new Thing("who:" + LobbyShared.hex(whom.uuid()), Thing.Kind.PILE, w[0], w[1], w[2], .6f, 1.8f, .6f, 0, 0, 0);
        }
        if (found != null || balls == 0) return found;
        float reach = Math.min(REACH, far - .5f);            // the ground there, or something in the air
        aim = new Thing("aim", Thing.Kind.PILE, p.ex() + p.dx() * reach, p.ey() + p.dy() * reach, p.ez() + p.dz() * reach, .6f, 0, .6f, 0, 0, 0);
        return aim;
    }

    /** Is a thing, or your pet, in front of whatever this ray meets after {@code near} blocks? */
    public boolean covers(Pointer p, float near) {
        for (Thing t : list) if (hit(p, t.x(), t.y(), t.z(), t.w(), t.h(), t.d(), t.yaw(), near) < near) return true;
        float[] at = people.pet();
        return at != null && hit(p, at[0], at[1] - .3f, at[2], .7f, .65f, .7f, 0, near) < near;
    }

    /** How far along the ray this turned box is; {@code far} = not hit before that. */
    private static float hit(Pointer p, float x, float y, float z, float w, float h, float d, float yaw, float far) {
        float a = (float) Math.toRadians(yaw), c = (float) Math.cos(a), s = (float) Math.sin(a), ox = p.ex() - x, oz = p.ez() - z, from = 0, to = far;
        for (int i = 0; i < 3 && from <= to; i++) {
            float o = i == 0 ? c * ox + s * oz : i == 1 ? p.ey() - y : c * oz - s * ox, e = i == 0 ? c * p.dx() + s * p.dz() : i == 1 ? p.dy() : c * p.dz() - s * p.dx();
            float low = i == 0 ? -w / 2 : i == 1 ? 0 : -d / 2, high = i == 0 ? w / 2 : i == 1 ? h : d / 2;
            if (Math.abs(e) < 1e-6f) { if (o < low || o > high) return far; continue; }
            float t0 = (low - o) / e, t1 = (high - o) / e;
            from = Math.max(from, Math.min(t0, t1));
            to = Math.min(to, Math.max(t0, t1));
        }
        return from <= to ? from : far;
    }

    /** The small word over a thing under the mouse. */
    public String word(Thing t) {
        if (t == aim) return "Throw here";
        if (t == person) return "Throw at " + whom.name();
        if (balls > 0 && t.kind() != Thing.Kind.PET) return t.kind() == Thing.Kind.PILE && !snow ? "Put them back" : "Throw at it";
        State s = state(t);
        return switch (t.kind()) {
            case LAMP -> s != null && s.on ? "Turn off" : "Turn on";
            case BELL -> "Ring the bell";
            case JUKEBOX -> actions.musicPlaying() ? "Pause the music" : "Play music";
            case SEAT -> t == seat && people.sitting() ? "Stand up" : place(t) == null ? "Taken" : "Sit down";
            case BOARD -> actions.news() > 0 ? "Social \u00b7 " + actions.news() + " new" : "Social";
            case DUMMY -> s != null && s.count > 0 ? s.count + (s.count == 1 ? " hit" : " hits") : "Hit it";
            case FIREWORKS -> "Launch a rocket";
            case PILE -> what == 0 ? "Take snowballs" : what == 1 ? "Take petals" : "Take leaves";
            default -> t.kind().word;
        };
    }

    private State state(Thing t) {
        for (int i = 0; i < all.size(); i++) if (all.get(i).is == t) return all.get(i);
        return null;
    }

    // ------------------------------------------------------------------ using them

    /** A click on it: you walk there, then it happens. */
    public void use(Thing t) {
        if (t.kind() == Thing.Kind.PET) { pet(); return; }
        if (balls > 0 && (t.kind() != Thing.Kind.PILE || snow) || t == aim || t == person) { toss(t); return; }
        if (t == seat && people.sitting()) {
            seat = null;
            people.stand();
            LobbySounds.play(Sound.SIT, .7f, 1.15f);
            return;
        }
        State s = state(t);
        if (s == null) return;
        LobbyScene here = scene;
        float[] you = people.where();
        boolean far = you != null && Math.hypot(you[0] - t.atX(), you[2] - t.atZ()) > 5;
        people.walkTo(t.atX(), t.y(), t.atZ(), far, () -> { if (scene == here) happen(s); });
    }

    /** Where one sits on it: x, y, z, yaw. Is somebody there already, next to them on the same bench; null = no room. */
    private float[] place(Thing t) {
        if (!people.sitsAt(t.x(), t.z())) return new float[] {t.x(), t.y() + top(t), t.z(), t.yaw()};
        float[] best = null;
        double near = 2.3;
        for (LobbyScene.Spot p : scene.spots) {
            double far = Math.hypot(p.x() - t.x(), p.z() - t.z());
            if (!p.sit() || far >= near || Math.abs(p.y() - t.y() - top(t)) > .2f || people.sitsAt(p.x(), p.z())) continue;
            near = far;
            best = new float[] {p.x(), p.y(), p.z(), p.yaw()};
        }
        return best;
    }

    // ------------------------------------------------------------------ in a shared Lobby

    /** The same thing on every PC. */
    private String id(Thing t) { return scene.key + ":" + t.id(); }

    /** The others see it too. {@code ball} = it was hit by something thrown, else with your hand. */
    private void did(String what, State s, float a, float b, float c, boolean ball) { if (shared != null) shared.did(what, id(s.is), a, b, c, ball ? 1 : 0); }

    /** The lamps that are off here, for somebody who comes in. */
    public List<String> dark() {
        List<String> off = new ArrayList<>();
        for (State s : all) if (s.is.kind() == Thing.Kind.LAMP && !s.on) off.add(id(s.is));
        return off;
    }

    private State named(String id) {
        for (State s : all) if (id.equals(id(s.is))) return s;
        return null;
    }

    /** A lamp was switched by somebody; {@code quiet} = a while ago. */
    public void lamp(String id, boolean quiet) {
        State s = named(id);
        if (s == null || s.is.kind() != Thing.Kind.LAMP) return;
        boolean on = lit(s.is, s.on);
        if (on == s.on) return;
        s.on = on;
        if (!quiet) click(s, people.hears(s.is.x(), s.is.z()));
    }

    /** Somebody else did this; the numbers were made by another PC. */
    public void act(UUID who, LobbyLive.Act a) {
        float[] at = people.where(who);
        if (at == null) return;
        switch (a.what()) {
            case "hold" -> {
                int n = Math.clamp(Math.round(a.a()), 0, BALLS), of = Math.clamp(Math.round(a.b()), 0, 2);
                people.swing(who);
                LobbySounds.play(soft(of), .6f * people.hears(at[0], at[2]), 1.1f);
                if (snow) return;                            // everybody has some then
                if (n == 0) theirs.remove(who); else theirs.put(who, new int[] {n, of});
            }
            case "throw" -> thrown(who, at, a);
            case "pet" -> {
                float[] p = people.pet(who);
                people.swing(who);
                if (p != null) fx.burst(LobbyFx.Kind.HEARTS, p[0], p[1] + .4f, p[2], 0xFF5A6E, .8f);
            }
            default -> {
                State s = named(a.id());
                if (s == null) return;
                boolean ball = a.d() > .5f;
                float loud = people.hears(s.is.x(), s.is.z());
                switch (s.is.kind()) {
                    case BELL -> {
                        if (!a.what().equals("ring")) return;
                        if (!ball) people.swing(who);
                        ring(s, Math.clamp(a.a(), 0f, 1f), loud);
                    }
                    case CAMPFIRE -> {
                        if (!a.what().equals("stir")) return;
                        if (!ball) people.swing(who);
                        stir(s, Math.clamp(a.a(), 0f, 1f), loud);
                    }
                    case DUMMY -> {
                        if (a.what().equals("hit")) struck(s, Math.clamp(Math.round(a.a()), 1, 12), a.b() > .5f, a.c() % 360, ball, loud);
                    }
                    case FIREWORKS -> {
                        if (!a.what().equals("rocket")) return;
                        people.swing(who);
                        s.left = Math.max(0, s.left - 1);
                        Thing t = s.is;
                        fly(t, Math.clamp(a.a(), t.x() - 30, t.x() + 30), Math.clamp(a.b(), t.y() + 3, t.y() + 12), Math.clamp(a.c(), t.z() - 30, t.z() + 30), Math.round(a.d()) & 0xFFFFFF, loud);
                    }
                    default -> { }
                }
            }
        }
    }

    /** One of their balls: from their hand to where it lands. What it does to a thing they tell themselves. */
    private void thrown(UUID who, float[] at, LobbyLive.Act a) {
        int of = Math.clamp(Math.round(a.d()), 0, 2);
        int[] held = theirs.get(who);
        if (held != null && --held[0] <= 0) theirs.remove(who);
        people.swing(who);
        LobbySounds.play(Sound.THROW, people.hears(at[0], at[2]), .9f + dice.nextFloat() * .2f);
        float x = a.a(), y = a.b(), z = a.c();
        // at a person: where that one is here, but in a snowball fight one can step aside
        float[] aimed = !snow && a.id().startsWith("who:") ? people.where(LobbyShared.uuid(a.id().substring(4))) : null;
        if (aimed != null) { x = aimed[0]; y = aimed[1] + 1.1f; z = aimed[2]; }
        float dx = x - at[0], dy = y - at[1], dz = z - at[2], far = (float) Math.sqrt(dx * dx + dy * dy + dz * dz), k = far > 2 * REACH ? 2 * REACH / far : 1;
        fly(at, of, at[0] + dx * k, at[1] + dy * k, at[2] + dz * k, who, null);
    }

    private void fly(float[] from, int of, float x, float y, float z, UUID by, State s) {
        float dx = x - from[0], dz = z - from[2], far = Math.max(.01f, (float) Math.hypot(dx, dz));
        LobbyScene here = scene;
        fx.toss(ball(of), from[0] + dx / far * .35f, from[1] + 1.45f, from[2] + dz / far * .35f, x, y, z, tone(of), () -> { if (scene == here) land(x, y, z, of, by, s); });
    }

    private void happen(State s) {
        Thing t = s.is;
        switch (t.kind()) {
            case MIRROR -> actions.wardrobe();
            case BOARD -> actions.social();
            case GATE -> actions.servers();
            case JUKEBOX -> {
                s.since = clock;
                LobbySounds.play(Sound.SWITCH, .8f, .8f);
                actions.music();
            }
            case SEAT -> {
                float[] on = place(t);
                if (on == null) return;
                s.since = clock;
                people.sit(on[0], on[1], on[2], on[3]);
                LobbySounds.play(Sound.SIT);
                seat = t;
            }
            case CAMPFIRE -> {
                people.swing();
                stir(s, 1, 1);
                did("stir", s, 1, 0, 0, false);
            }
            case LAMP -> {
                people.swing();
                if (shared != null) shared.did("swing", "", 0, 0, 0, 0);
                flip(s);
            }
            case BELL -> {
                people.swing();
                ring(s, 1, 1);
                did("ring", s, 1, 0, 0, false);
            }
            case DUMMY -> {
                people.swing();
                if (shared != null) shared.did("swing", "", 0, 0, 0, 0);
                LobbySounds.play(Sound.SWING);
                after(.12f, () -> strike(s, false));
            }
            case FIREWORKS -> launch(s);
            case PILE -> take(s);
            case PET -> { }
        }
    }

    private void after(float seconds, Runnable run) { later.add(new Later(clock + seconds, run)); }

    private void stir(State s, float force, float loud) {
        s.since = clock;
        s.force = Math.min(1.4f, heat(s) + force);
        Thing t = s.is;
        LobbySounds.play(Sound.STIR, loud, 1);
        fx.burst(LobbyFx.Kind.SPARKS, t.x(), t.y() + .45f, t.z(), 0xFFB050, 1.2f * force);
        after(.35f, () -> {
            LobbySounds.play(Sound.STIR, .7f * loud, 1.2f);
            fx.burst(LobbyFx.Kind.SPARKS, t.x(), t.y() + .7f, t.z(), 0xFFB050, .6f * force);
        });
    }

    /** What is left of a stirred fire's heat. */
    private float heat(State s) { return s.force * (float) Math.exp(-(clock - s.since) / 1.6); }

    private void flip(State s) {
        s.on = !s.on;
        click(s, 1);
        if (shared != null) shared.switched(id(s.is), s.on);
    }

    private void click(State s, float loud) {
        s.since = clock;
        LobbySounds.play(Sound.SWITCH, loud, s.on ? 1.15f : .9f);
        if (s.on) fx.burst(LobbyFx.Kind.SPARKS, s.is.x(), s.is.y() + s.is.h() * .6f, s.is.z(), 0xFFC070, .2f);
    }

    private void ring(State s, float force, float loud) {
        s.force = Math.min(1.3f, swing(s) / 26 + force);
        s.since = clock;
        LobbySounds.play(Sound.BELL, force * loud, 1);
    }

    /** How far the bell swings now, degrees at the end of a swing. */
    private float swing(State s) { return 26 * s.force * (float) Math.exp(-(clock - s.since) / 1.3); }

    /** Like a sword in the game: a blow right after another one does little. */
    private void strike(State s, boolean ball) {
        Thing t = s.is;
        float ready = Math.clamp((float) (clock - s.since) / .6f, .15f, 1f);
        boolean crit = !ball && ready == 1 && dice.nextInt(4) == 0;
        int hearts = ball ? 1 : crit ? 12 : Math.max(1, Math.round(8 * ready * ready));
        float[] you = people.where();
        float push = you == null ? s.push : (float) Math.toDegrees(Math.atan2(you[0] - t.x(), you[2] - t.z())) + t.yaw();
        struck(s, hearts, crit, push, ball, 1);
        did("hit", s, hearts, crit ? 1 : 0, push, ball);
    }

    private void struck(State s, int hearts, boolean crit, float push, boolean ball, float loud) {
        Thing t = s.is;
        if (clock - s.since > 20) s.count = 0;
        s.count++;
        s.force = ball ? .4f : crit ? 1.3f : .35f + .65f * (float) Math.sqrt(Math.min(1, hearts / 8f));
        s.since = clock;
        s.push = push;
        LobbySounds.play(Sound.HIT, (ball ? .6f : 1) * loud, crit ? 1.2f : .95f + dice.nextFloat() * .1f);
        float a = (float) Math.toRadians(t.yaw()), side = (dice.nextFloat() - .5f) * .5f, front = .3f;
        float x = t.x() - (float) Math.sin(a) * front + (float) Math.cos(a) * side, z = t.z() + (float) Math.cos(a) * front + (float) Math.sin(a) * side;
        fx.word(crit ? hearts + " critical" : Integer.toString(hearts), x, t.y() + t.h() + .12f, z, crit ? 0xFFFFD24A : 0xFFFF6B5E);
        fx.burst(LobbyFx.Kind.DUST, x, t.y() + t.h() * .55f, z, 0xD9B45A, crit ? .9f : .4f * s.force);
    }

    private void launch(State s) {
        if (s.left < 1) return;
        s.left -= 1;
        Thing t = s.is;
        people.swing();
        // up and away from the camera, so it bursts in the sky of the picture whichever way that looks
        LobbyCam c = cam == null ? scene.play : cam;
        float dx = c.tx() - c.ex(), dz = c.tz() - c.ez(), len = Math.max(.01f, (float) Math.hypot(dx, dz));
        dx /= len;
        dz /= len;
        float away = Math.max(6, (t.x() - c.ex()) * dx + (t.z() - c.ez()) * dz) + 11 + dice.nextFloat() * 3, side = (dice.nextFloat() - .5f) * 6;
        float up = c.ey() + away * (float) Math.tan(Math.atan2(c.ty() - c.ey(), len) + .22f);
        float x = c.ex() + dx * away - dz * side, y = Math.clamp(up, t.y() + 4.5f, t.y() + 7.4f) + dice.nextFloat() * .9f, z = c.ez() + dz * away + dx * side;
        int rgb = Features.accentBright() & 0xFFFFFF;
        fly(t, x, y, z, rgb, 1);
        if (shared != null) shared.did("rocket", id(t), x, y, z, rgb);
    }

    /** A rocket goes up and bursts there. */
    private void fly(Thing t, float x, float y, float z, int rgb, float loud) {
        LobbySounds.play(Sound.SWITCH, .6f * loud, 1.4f);
        fx.burst(LobbyFx.Kind.SPARKS, t.x(), t.y() + .7f, t.z(), 0xFFD080, .35f);
        LobbyScene here = scene;
        after(.3f, () -> {
            LobbySounds.play(Sound.LAUNCH, loud, 1);
            fx.toss(LobbyFx.Kind.FIREWORK, t.x(), t.y() + .8f, t.z(), x, y, z, rgb, () -> { if (scene == here) LobbySounds.play(Sound.BLAST, loud, 1); });
        });
    }

    private void pet() {
        float[] at = people.pet();
        if (at == null || clock - petted < .4) return;
        petted = clock;
        LobbySounds.play(Sound.PET, 1, .95f + dice.nextFloat() * .2f);
        fx.burst(LobbyFx.Kind.HEARTS, at[0], at[1] + .4f, at[2], 0xFF5A6E, .8f);
        if (shared != null) shared.did("pet", "", 0, 0, 0, 0);
    }

    // ------------------------------------------------------------------ throwing

    private static LobbyFx.Kind ball(int what) { return what == 0 ? LobbyFx.Kind.SNOW : what == 1 ? LobbyFx.Kind.PETALS : LobbyFx.Kind.LEAVES; }
    private static Sound soft(int what) { return what == 0 ? Sound.SNOW : Sound.LEAVES; }
    private static int tone(int what) { return what == 0 ? 0xF4F9FF : what == 1 ? 0xF7B6D2 : 0x7FB24A; }

    /** The others see what is at your shoulder. */
    private void holding() { if (shared != null) shared.did("hold", "", balls, what, 0, 0); }

    private void take(State s) {
        if (snow) return;
        people.swing();
        LobbySounds.play(soft(what), .8f, 1.1f);
        Thing t = s.is;
        fx.burst(ball(what), t.x(), t.y() + t.h(), t.z(), tone(what), .3f);
        balls = balls > 0 ? 0 : BALLS;
        holding();
        held = clock;
        s.since = clock;
    }

    /** You turn that way with a small step, then throw; a quick second click throws the first one at once. */
    private void toss(Thing at) {
        float[] you = people.where();
        if (you == null) return;
        if (target != null) toss();
        if (balls == 0) return;
        if (snow && clock - held < PAUSE) return;
        target = at;
        atPoint = at == aim;
        if (snow) {                                          // on the run, without a step first
            people.turnTo(at.x(), at.z());
            toss();
            return;
        }
        due = clock + .75;
        held = clock;
        float dx = at.x() - you[0], dz = at.z() - you[2], far = (float) Math.hypot(dx, dz);
        if (people.sitting() || far < .6f) toss();
        else people.walkTo(you[0] + dx / far * .15f, you[2] + dz / far * .15f, false, () -> { if (target == at) toss(); });
    }

    private void toss() {
        Thing at = target;
        float[] you = people.where();
        target = null;
        if (you == null || balls == 0) return;
        if (!snow) balls--;
        held = clock;
        people.swing();
        LobbySounds.play(Sound.THROW, 1, .9f + dice.nextFloat() * .2f);
        float x = at.x(), y = at.y() + (atPoint ? .05f : at.h() * .6f), z = at.z();
        State s = atPoint ? null : state(at);
        fly(you, what, x, y, z, null, s);
        if (shared != null) shared.did("throw", at.id().startsWith("who:") ? at.id() : "", x, y, z, what);
    }

    /** A ball hits: whoever stands close flinches, and some things mind. {@code by} = who threw it, null = you. */
    private void land(float x, float y, float z, int of, UUID by, State s) {
        LobbySounds.play(soft(of), people.hears(x, z), 1);
        people.flinch(x, z, 1.7f, by);
        if (by == null && shared != null && shared.match().landed(x, y, z) != null) {
            burstX = x;
            burstY = y;
            burstZ = z;
            LobbySounds.play(Sound.HIT, 1, 1.3f);
            fx.burst(LobbyFx.Kind.SNOW, x, y, z, 0xF4F9FF, 1);
        }
        if (s == null) return;
        switch (s.is.kind()) {
            case BELL -> { ring(s, .7f, 1); did("ring", s, .7f, 0, 0, true); }
            case LAMP -> flip(s);
            case DUMMY -> strike(s, true);
            case CAMPFIRE -> { stir(s, .5f, 1); did("stir", s, .5f, 0, 0, true); }
            default -> { }
        }
    }

    // ------------------------------------------------------------------ every frame

    /** The camera of this frame. */
    public void look(LobbyCam c) { cam = c; }

    /** Moves on by {@code dt} seconds and writes the moving parts; {@code hover} = the thing under the mouse or null. */
    public void frame(double seconds, float dt, Thing hover, PropMesh out, boolean reduced) {
        if (scene == null) return;
        clock += dt;
        for (int i = 0; i < later.size(); i++) if (later.get(i).at <= clock) later.remove(i--).run.run();
        if (target != null && clock > due) toss();
        game(seconds, out, reduced);
        if (balls > 0 && !snow && clock - held > KEEP) {
            balls = 0;
            holding();
        }
        if (seat != null && !people.sitting() && clock - state(seat).since > 2) seat = null;
        boolean music = actions.musicPlaying();
        playing += ((music ? 1 : 0) - playing) * ease(dt, 5);
        shown += ((clock - mouse < .1 && balls == 0 ? 1 : 0) - shown) * ease(dt, 7);
        int news = actions.news();
        models.begin(scene, out);
        marks(seconds, reduced);
        for (int i = 0; i < all.size(); i++) {
            State s = all.get(i);
            s.hover += ((s.is == hover ? 1 : 0) - s.hover) * ease(dt, 14);
            draw(s, seconds, dt, music, news, reduced);
        }
        if (hover == aim && aim != null) fx.light(aim.x(), aim.y() + .05f, aim.z(), .45f, tone(what), .5f);
        else if (hover == person && person != null) fx.light(person.x(), person.y() + 1.1f, person.z(), .8f, tone(what), .35f);
        else if (hover != null && hover == pet) fx.light(pet.x(), pet.y() + .35f, pet.z(), .7f, 0xFFB0C0, .3f);
        if (balls > 0) hold(people.where(), scene.you, balls, what, seconds, reduced);
        theirs.keySet().removeIf(who -> people.where(who) == null);
        theirs.forEach((who, h) -> hold(people.where(who), people.lit(who), h[0], h[1], seconds, reduced));
    }

    // ------------------------------------------------------------------ the games

    /** Seconds between two throws in a snowball fight: a steady hand, and the line keeps up. */
    private static final float PAUSE = .4f;
    /** A snowball fight goes on: nobody's snowballs run out. */
    private boolean snow;
    /** What the game was like a frame ago, for the sounds. */
    private Match.Phase phase = Match.Phase.NONE;
    private int second, points, gate;
    private boolean it;
    private float burstX = Float.NaN, burstY, burstZ;

    private void game(double seconds, PropMesh out, boolean reduced) {
        if (shared == null) return;
        LobbyMatch m = shared.match();
        boolean fight = m.plays(Match.Kind.SNOW) && m.you() != null;
        if (fight != snow) {
            snow = fight;
            target = null;
            theirs.clear();
            what = fight ? 0 : own();
            balls = fight ? BALLS : 0;
        }
        Match.Phase now = shared.active() ? m.phase() : Match.Phase.NONE;
        if (now != phase) {
            if (now == Match.Phase.RUN && phase == Match.Phase.READY) LobbySounds.play(Sound.NOTE, 1.4f, 2);
            if (now == Match.Phase.OVER) LobbySounds.play(Sound.BELL, 1, 1.2f);
            phase = now;
            second = points = gate = 0;
            it = false;
        }
        if (now == Match.Phase.READY) {
            int left = (int) Math.ceil(m.left());
            if (left != second && left <= 3 && left > 0) LobbySounds.play(Sound.NOTE, 1.2f, 1);
            second = left;
        }
        boolean race = m.kind() == Match.Kind.RACE && (now == Match.Phase.READY || now == Match.Phase.RUN);
        if (race) RaceTrack.draw(fx, out, m.track(), m.gate(), seconds, reduced);
        LobbyMatch.Row you = now == Match.Phase.RUN ? m.you() : null;
        if (you == null) return;
        if (snow && you.points() > points && !Float.isNaN(burstX)) fx.word("Hit!", burstX, burstY + .9f, burstZ, 0xFFFFD24A);
        points = you.points();
        if (race && m.gate() > gate) {
            List<float[]> t = m.track();
            float[] g = m.gate() <= t.size() ? t.get(m.gate() - 1) : null;
            LobbySounds.play(Sound.NOTE, 1.3f, Math.min(2, 1 + m.gate() * .1f));
            if (g != null) fx.burst(LobbyFx.Kind.SPARKS, g[0], g[1] + 1.2f, g[2], 0xFFD080, .9f);
        }
        gate = m.gate();
        if (you.it() && !it) LobbySounds.play(Sound.HIT, 1.2f, .8f);
        it = you.it();
    }

    /** The mark over whoever is "it", and the snowballs of everybody in a fight. */
    private void marks(double t, boolean reduced) {
        if (shared == null || !snow && !shared.match().plays(Match.Kind.TAG)) return;
        for (LobbyMatch.Row r : shared.match().rows()) {
            float[] at = r.you() && snow ? null : people.where(r.who());
            if (at == null) continue;
            if (snow) { hold(at, people.lit(r.who()), BALLS, 0, t, reduced); continue; }
            float[] top = r.it() ? people.above(r.who()) : null;
            if (top == null) continue;
            float y = top[1] + .62f + (reduced ? 0 : .06f * (float) Math.sin(t * 4));
            models.place(top[0], y, top[2], 0, 1, 1, 1, 0);
            models.pip(.17f, reduced ? 0 : (float) (t * 2.4 % (Math.PI * 2)));
            fx.light(top[0], y, top[2], .55f, 0xFF4A30, .7f);
            fx.light(at[0], at[1] + 1, at[2], 1.25f, 0xFF4A30, .38f);
            fx.light(at[0], at[1] + .06f, at[2], .8f, 0xFF4A30, .4f);
        }
    }

    private static float ease(float dt, float speed) { return 1 - (float) Math.exp(-dt * speed); }

    private void draw(State s, double t, float dt, boolean music, int news, boolean reduced) {
        Thing is = s.is;
        float from = (float) (clock - s.since);
        switch (is.kind()) {
            case CAMPFIRE -> {
                float heat = heat(s);
                if (s.fire >= 0) scene.fireLevel[s.fire] = 1 + .9f * heat;
                if (heat > .03f) {
                    models.place(is.x(), is.y(), is.z(), 0, 1, 1, 1, 0);
                    models.flames(Math.min(1, heat), reduced ? 0 : t);
                }
            }
            case LAMP -> {
                s.level += ((s.on ? 1 : 0) - s.level) * ease(dt, 16);
                if (s.fire >= 0) scene.fireLevel[s.fire] = s.on && s.level > .99f ? 1 : !s.on && s.level < .01f ? 0 : s.level;
                boolean lit = s.level > .4f;
                if (s.drawn) {
                    models.place(is.x(), is.y(), is.z(), is.yaw(), 1, s.sky, s.sun, s.hover);
                    if (!s.aloft) models.shadow(.38f, .38f, .4f);
                    models.lamp(lit, is.h());
                    if (lit) fx.light(is.x(), is.y() + is.h() - .3f, is.z(), .8f, 0xFFB060, .34f * s.level);
                }
            }
            case SEAT -> {
                if (s.drawn) {
                    models.place(is.x(), is.y(), is.z(), is.yaw(), 1, s.sky, s.sun, s.hover);
                    if (!s.aloft) models.shadow(is.w() - .3f, is.d() - .1f, .35f);
                    models.bench(is.w(), top(is), is.d(), is.h());
                }
            }
            case PET -> { }
            default -> {
                float scale = is.h() / high(is.kind());
                models.place(is.x(), is.y(), is.z(), is.yaw(), scale, s.sky, s.sun, s.hover);
                if (!s.aloft) switch (is.kind()) {           // the others stand on thin legs
                    case JUKEBOX -> models.shadow(.9f, .9f, .5f);
                    case FIREWORKS -> models.shadow(.9f, .6f, .5f);
                    case DUMMY -> models.shadow(.68f, .68f, .4f);
                    default -> { }
                }
                models.place(is.x(), is.y(), is.z(), is.yaw(), scale * (1 + .035f * s.hover), s.sky, s.sun, s.hover);
                shape(s, from, t, dt, music, news, reduced);
            }
        }
        mark(s, t, reduced);
    }

    private void shape(State s, float from, double t, float dt, boolean music, int news, boolean reduced) {
        Thing is = s.is;
        switch (is.kind()) {
            case BELL -> {
                float swing = swing(s);
                models.bell(swing < .3f || reduced ? 0 : swing * (float) Math.sin(from * 7.5), s.since < 0 ? 0 : .5f * (float) Math.exp(-from * 4));
            }
            case JUKEBOX -> {
                models.jukebox(playing, reduced ? 0 : (float) Math.sin(t * 5));
                if (music && clock > note) {
                    note = clock + .75 + dice.nextFloat() * .5;
                    fx.burst(LobbyFx.Kind.NOTES, is.x(), is.y() + is.h() + .25f, is.z(), java.awt.Color.HSBtoRGB(dice.nextFloat(), .7f, 1) & 0xFFFFFF, .3f);
                }
            }
            case MIRROR -> models.mirror(s.hover);
            case BOARD -> models.board(news, reduced ? 0 : (float) (.5 + .5 * Math.sin(t * 3)));
            case GATE -> models.sign();
            case DUMMY -> {
                float swing = reduced || from > 3 ? 0 : s.force * (float) Math.exp(-from * 2.6);
                models.dummy(20 * swing * (float) Math.cos(from * 10 - 1.1), s.push, 16 * swing * (float) Math.sin(from * 8), from < 3 ? (float) Math.exp(-from * 5) : 0);
            }
            case FIREWORKS -> {
                s.left = Math.min(ROCKETS, s.left + dt / 1.6f);
                models.fireworks(s.left);
            }
            case PILE -> models.pile(what, 1 - balls / (float) BALLS);
            default -> { }
        }
    }

    /** While the mouse is on the place, a small diamond over everything one can use; the thing under the mouse gets corners of light instead. */
    private void mark(State s, double t, boolean reduced) {
        Thing is = s.is;
        if (s.hover > .02f) {
            // the light sits in front of it, or the thing itself would hide it
            float big = Math.max(is.h(), Math.max(is.w(), is.d())), a = (float) Math.toRadians(is.yaw()), front = is.d() / 2 + .25f;
            fx.light(is.x() - (float) Math.sin(a) * front, is.y() + is.h() / 2, is.z() + (float) Math.cos(a) * front, big * .9f, 0xFFE2B0, .16f * s.hover);
            models.place(is.x(), is.y() + .02f, is.z(), is.yaw(), 1, 1, 1, 0);
            models.corners(is.w() + .10f, is.h() + .06f, is.d() + .10f, s.hover);
        }
        float size = shown * (1 - s.hover);
        if (size < .03f) return;
        float y = is.y() + is.h() + .26f + (is.kind() == Thing.Kind.JUKEBOX ? .36f * playing : 0) + (reduced ? 0 : .03f * (float) Math.sin(t * 2 + is.x() * 3));
        models.place(is.x(), y, is.z(), 0, 1, 1, 1, 0);
        models.pip(.055f * size, reduced ? 0 : (float) (t * 1.2 % (Math.PI * 2)));
        fx.light(is.x(), y, is.z(), .2f, 0xFFF0D8, .35f * size);
    }

    /** The balls somebody still has, at their shoulder. */
    private void hold(float[] you, LobbyScene.Spot p, int balls, int what, double t, boolean reduced) {
        if (you == null) return;
        models.place(you[0], you[1], you[2], you[3], 1, p.sky(), p.sun(), 0);
        for (int i = 0; i < balls; i++) {
            float bob = reduced ? 0 : .03f * (float) Math.sin(t * 2.6 + i * 1.3);
            models.ball(-.56f - .05f * i, 1.30f + i * .24f + bob, .08f, .08f, what);
        }
    }
}
