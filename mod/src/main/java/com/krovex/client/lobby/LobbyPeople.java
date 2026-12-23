package com.krovex.client.lobby;

import com.krovex.client.features.EmoteDuo;
import com.krovex.client.features.EmotePoses;
import com.krovex.client.lobby.LobbyFigure.Picture;
import com.krovex.client.lobby.LobbyScene.Spot;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import net.minecraft.entity.player.SkinTextures;
import org.joml.Vector3f;

/**
 * Everybody in the lobby: you, and the friends and party members who are online now. Who is there and what they wear comes
 * from {@link LobbySkins} (the only part that asks the game); this class moves them and hands their figures to the renderer.
 * You walk around freely ({@link LobbyWalk}); nobody else sees that, and friends stay at their places.
 */
public final class LobbyPeople {
    /** One person as the pages see them. {@code line} = "You", "In the menus", "Playing on hypixel.net". */
    public record Person(UUID uuid, String name, boolean you, boolean party, boolean leader, String line) {}

    /** What the mouse does to people this frame: the look direction from the camera (unit) and its eye. */
    public record Pointer(float ex, float ey, float ez, float dx, float dy, float dz, boolean valid) {}

    /**
     * A person for pictures made outside the game: {@code emote} -1 = none, else it plays {@code emoteAt} seconds into it.
     * The first one is you, the others get the scene's spots in order.
     */
    record Example(String name, int[] skin, int skinW, int skinH, boolean slim, int[] cape, int capeW, int capeH,
                   int wings, int hat, int pet, int emote, float emoteAt) {}

    private static final int WAVE = 0, HIGH_FIVE = EmotePoses.FIRST_DUO;
    private static final float DEG = (float) (Math.PI / 180), HOP = .44f, NEAR = 15, SWING = .32f, DUCK = .62f;
    /** How far in front of a friend you stop for a high five; the last bit and the way to the side the figures do ({@link EmoteDuo}). */
    private static final float ARMS = 1.05f;
    /** The same in front of somebody who sits (they only lift the arm), and how much to the side. */
    private static final float SEAT = 1.12f, ASIDE = .42f;

    /** Hands met at this point. */
    interface Clap { void at(float x, float y, float z); }
    Clap clap = (x, y, z) -> {};

    private static final class Someone {
        Person is;
        final LobbyFigure figure = new LobbyFigure();
        final LobbyPose pose = new LobbyPose();
        final Random dice;
        final float own;                                     // their own offset in time, so nobody moves in step
        int spot;                                            // index in the scene's spots, -1 = your place
        float x, y, z, yaw, alpha, sit, walk, cycle, lean, headYaw, headPitch;
        /** The way they are walking, how long it is and how far they are; null = they are at their place. */
        List<float[]> way;
        float wayLength, gone;
        boolean leaving;
        int emote = -1;
        /** The one a high five is with, and whether the hands have met. */
        Someone with;
        boolean met;
        final EmoteDuo.Meet meet = new EmoteDuo.Meet();
        double emoteStart, hopStart = -9, spoke = -99;
        long emoteSeen, spokeSeen;
        /** What they look at: 0 ahead, 1 you, 2 a fire, 3 another friend, 4 the camera. */
        int look;
        Someone lookTo;
        double lookUntil;
        /** Turned this way for a moment instead of the way their place faces. */
        float faceYaw;
        double faceUntil = -1, duckStart = -9;
        float run, air, much = 1;                            // how much of a runner, of a jump and of the emote shows
        float tagY = Float.NaN;

        Someone(Person is) {
            this.is = is;
            dice = new Random(is.uuid.getLeastSignificantBits());
            own = dice.nextFloat() * 60;
        }
    }

    private final List<Someone> all = new ArrayList<>();
    private final List<FigureMesh> meshes = new ArrayList<>();
    private List<Person> list = List.of();
    private LobbyScene here;
    private double clock, entered, askGuests, askClothes;
    private float turn, turnTo;
    private int pokes;
    private SkinTextures trying;
    /** You were not there yet when the scene asked you to walk in. */
    private boolean walkIn;
    private boolean example;

    /** Your own feet, once the walk in is over. */
    private final LobbyWalk feet = new LobbyWalk();
    private LobbyGround ground;
    private float swingAt = 9, present = Float.NaN;
    /** The light where you are; made anew only when it changes. */
    private Spot lit;
    private final float[] light = new float[2], at = new float[4], petAt = new float[3];

    /** Moves everybody on by {@code dt} seconds and returns what to draw now (render thread; the list is reused). */
    public List<FigureMesh> frame(LobbyScene scene, double seconds, float dt, LobbyCam cam, Pointer mouse) {
        meshes.clear();
        if (scene == null) return meshes;
        if (scene != here) enter(scene, false);
        dt = Math.clamp(dt, 0f, .1f);
        clock += dt;
        if (!example) ask();
        turn += (turnTo - turn) * ease(dt, 14);
        swingAt += dt;
        for (int i = all.size() - 1; i >= 0; i--) {
            Someone p = all.get(i);
            p.alpha = Math.clamp(p.alpha + (p.leaving ? -dt : dt) / .5f, 0f, 1f);
            if (p.leaving && p.alpha == 0) all.remove(i);
        }
        for (Someone p : all) {
            if (p.is.you && p.way == null) walk(p, dt);
            else move(p, dt);
            look(p, dt, cam, mouse);
            pose(p, cam);
            meshes.add(p.figure.mesh);
        }
        return meshes;
    }

    private static float ease(float dt, float speed) { return 1 - (float) Math.exp(-dt * speed); }

    // ------------------------------------------------------------------ who is there

    private void ask() {
        if (clock >= askGuests) {
            askGuests = clock + .5;
            guests(LobbySkins.guests());
        }
        boolean clothes = clock >= askClothes;
        if (clothes) askClothes = clock + .045;
        for (Someone p : all) {
            if (clothes && !p.leaving) LobbySkins.dress(p.figure, p.is, p.is.you ? trying : null);
            if (p.is.you) continue;
            LobbySkins.Doing d = LobbySkins.emoteOf(p.is.uuid);
            if (d != null && d.seen() != p.emoteSeen) {
                p.emoteSeen = d.seen();
                play(p, d.index());
            }
            long said = LobbySkins.spoke(p.is.uuid);
            if (said != p.spokeSeen) { p.spokeSeen = said; p.spoke = clock; }
        }
    }

    /** The people who should be here, you first and then the closest places first. Who is already here keeps their place. */
    private void guests(List<Person> want) {
        for (Someone p : all) p.leaving = !p.is.you && want.stream().noneMatch(g -> g.uuid.equals(p.is.uuid));
        for (Person g : want) {
            Someone p = null;
            for (Someone s : all) if (g.you ? s.is.you : !s.is.you && s.is.uuid.equals(g.uuid)) { p = s; break; }
            if (p != null) {
                p.is = g;
                continue;
            }
            int spot = g.you ? -1 : free();
            if (spot >= here.spots.size()) continue;         // full
            p = new Someone(g);
            p.spot = spot;
            put(p);
            if (!g.you && clock - entered > 1.5 && !LobbySkins.still() && !spot(p).sit()) comeIn(p);
            if (g.you && walkIn && here.walk.size() > 1 && !LobbySkins.still()) walk(p, here.walk);
            if (g.you) walkIn = false;
            all.add(p);
        }
        relist();
    }

    /** They walk the last steps, from behind their place or from another side with nothing in the way; else they are just there. */
    private void comeIn(Someone p) {
        float[] to = {p.x, p.y, p.z};
        for (int i = 0; ground != null && i < 7; i++) {
            float a = (p.yaw + (i + 1) / 2 * ((i & 1) == 0 ? 30 : -30)) * DEG, x = p.x + (float) Math.sin(a) * 1.5f, z = p.z - (float) Math.cos(a) * 1.5f;
            float y = ground.stand(x, p.y, z, LobbyGround.STEP, -1e6f);
            float[] from = {x, y, z};
            if (Float.isNaN(y) || !ground.straight(from, to)) continue;
            walk(p, List.of(from, to));
            return;
        }
    }

    private void relist() {
        List<Person> l = new ArrayList<>();
        for (Someone p : all) if (!p.leaving) l.add(p.is);
        if (!l.equals(list)) list = List.copyOf(l);
    }

    private int free() {
        for (int i = 0; ; i++) {
            boolean used = false;
            for (Someone p : all) if (p.spot == i) { used = true; break; }
            if (!used) return i;
        }
    }

    private Spot spot(Someone p) { return p.spot < 0 ? here.you : here.spots.get(p.spot); }

    private void put(Someone p) {
        Spot s = spot(p);
        p.x = s.x();
        p.y = s.y();
        p.z = s.z();
        p.yaw = s.yaw();
        p.sit = s.sit() ? 1 : 0;
        p.walk = p.run = p.air = 0;
        p.way = null;
        p.tagY = Float.NaN;
        if (!p.is.you) return;
        feet.put(p.x, p.y, p.z, p.yaw);
        lit = s;
        if (s.sit()) {                                       // up from there goes to the ground in front of it
            float a = p.yaw * DEG;
            feet.put(p.x - (float) Math.sin(a) * .7f, ground == null ? 0 : floorBelow(p.x - (float) Math.sin(a) * .7f, p.y, p.z + (float) Math.cos(a) * .7f), p.z + (float) Math.cos(a) * .7f, p.yaw);
            feet.sit(p.x, p.y, p.z, p.yaw);
            feet.seated = 1;
        }
    }

    private float floorBelow(float x, float y, float z) {
        float h = ground.height(x, y, z);
        return Float.isNaN(h) ? y - .5f : h;
    }

    public List<Person> list() { return list; }

    private Someone you() {
        for (Someone p : all) if (p.is.you) return p;
        return null;
    }

    private Someone find(UUID who) {
        for (Someone p : all) if (p.is.uuid.equals(who)) return p;
        return null;
    }

    // ------------------------------------------------------------------ moving

    private void walk(Someone p, List<float[]> way) {
        p.wayLength = p.gone = 0;
        for (int i = 1; i < way.size(); i++) p.wayLength += length(way.get(i - 1), way.get(i));
        if (p.wayLength < .05f) return;
        p.way = way;
        p.walk = 1;
        p.sit = 0;
        along(p);
        p.yaw = heading(p);
    }

    private static float length(float[] a, float[] b) { return (float) Math.hypot(b[0] - a[0], b[2] - a[2]); }

    /** Puts p on their way, {@code gone} blocks from its start; returns the part they are on. */
    private static int along(Someone p) {
        float d = p.gone;
        for (int i = 1; ; i++) {
            float[] a = p.way.get(i - 1), b = p.way.get(i);
            float l = length(a, b);
            if (d <= l || i == p.way.size() - 1) {
                float k = l == 0 ? 1 : Math.min(1, d / l);
                p.x = a[0] + (b[0] - a[0]) * k;
                p.y = a[1] + (b[1] - a[1]) * k;
                p.z = a[2] + (b[2] - a[2]) * k;
                return i;
            }
            d -= l;
        }
    }

    private static float heading(Someone p) {
        int i = along(p);
        float[] a = p.way.get(i - 1), b = p.way.get(i);
        return (float) Math.atan2(a[0] - b[0], b[2] - a[2]) / DEG;
    }

    /** On the way in, and friends: along their way or at their place. */
    private void move(Someone p, float dt) {
        Spot s = spot(p);
        if (p.way != null && p.is.you && feet.wishes() && takeOver(p)) return;
        if (p.way != null) {
            float left = p.wayLength - p.gone;
            float speed = Math.min(Math.clamp(p.wayLength / 1.9f, 2.2f, 4.3f), .35f + left * 3.4f);
            p.gone += speed * dt;
            strides(p, speed, dt);
            float to = left < .7f ? s.yaw() : heading(p);
            along(p);
            p.yaw += wrap(to - p.yaw) * ease(dt, 7);
            if (p.gone >= p.wayLength) {
                p.way = null;
                p.x = s.x();
                p.y = s.y();
                p.z = s.z();
                if (p.is.you) feet.put(p.x, p.y, p.z, p.yaw);
            }
            if (p.emote >= 0) p.emoteStart = clock;          // it starts when they are there
            return;
        }
        strides(p, 0, dt);
        boolean turned = clock < p.faceUntil && !s.sit();
        p.yaw += wrap((turned ? p.faceYaw : s.yaw()) - p.yaw) * ease(dt, turned ? 8 : 4);
        p.sit += ((s.sit() ? 1 : 0) - p.sit) * ease(dt, 5);
    }

    /** You take over from the walk in; false = not here (something is in the way), it goes on. */
    private boolean takeOver(Someone you) {
        if (ground == null || !ground.free(you.x, you.y, you.z)) return false;
        you.way = null;
        feet.put(you.x, you.y, you.z, you.yaw);
        return true;
    }

    /** The legs: how much of a step shows, and how far along it is. */
    private void strides(Someone p, float speed, float dt) {
        p.walk += (Math.min(1, speed / 1.7f) - p.walk) * ease(dt, speed > .1f ? 12 : 10);
        p.run += (Math.clamp((speed - 4) / 1.4f, 0f, 1f) - p.run) * ease(dt, 9);
        float before = p.cycle;
        p.cycle += speed < .05f ? p.walk * dt * .5f : speed * dt / (LobbyPose.cycle(p.run) * Math.max(.3f, p.walk));
        // a foot comes down twice in a cycle
        if (p.is.you && p.way == null && !feet.flying && speed > .8f && Math.floor(before * 2) != Math.floor(p.cycle * 2)) footfall(.7f + .5f * p.run, .92f + p.dice.nextFloat() * .16f);
        p.cycle %= 1024;
    }

    private void footfall(float volume, float pitch) { if (!example) LobbySounds.play(LobbySounds.Sound.STEP, volume, pitch); }

    /** You, wherever your feet go. */
    private void walk(Someone you, float dt) {
        feet.othersCount = 0;
        for (Someone p : all) if (p != you && !p.leaving && p.way == null && feet.othersCount * 2 < feet.others.length) {
            feet.others[feet.othersCount * 2] = p.x;
            feet.others[feet.othersCount++ * 2 + 1] = p.z;
        }
        boolean flying = feet.flying, shown = !Float.isNaN(present);
        if (shown) {                                         // the Wardrobe is open: stand still and be looked at
            feet.stand();
            feet.stop();
        }
        feet.step(dt);
        if (shown) feet.yaw += wrap(present - feet.yaw) * ease(dt, 6);
        else feet.settle(dt);
        you.x = feet.x;
        you.y = feet.y;
        you.z = feet.z;
        you.yaw = feet.yaw;
        you.sit = feet.seated * feet.seated * (3 - 2 * feet.seated);
        float speed = feet.speed();
        strides(you, you.sit > 0 ? 0 : speed, dt);
        you.air += ((feet.flying ? 1 : 0) - you.air) * ease(dt, feet.flying ? 16 : 22);
        if (!flying && feet.flying) footfall(.8f, 1.15f);
        if (flying && !feet.flying) footfall(.8f + Math.min(.6f, feet.impact / 14), .85f);
        // an emote ends when you walk off
        you.much = Math.clamp(you.much + (speed > .6f || feet.flying ? -dt : dt) / .18f, 0f, 1f);
        if (you.emote >= 0 && you.much == 0) you.emote = -1;
        shine(dt);
    }

    /** The light around you: at your place what the scene says, elsewhere what falls on the ground there. */
    private void shine(float dt) {
        Spot home = here.you;
        float far = (float) Math.hypot(feet.x - home.x(), feet.z - home.z()), sky = home.sky(), sun = home.sun();
        if (far > .05f && ground != null) {
            float k = Math.min(1, far / .8f);
            if (ground.light(feet.x, feet.floor, feet.z, light)) {
                sky += (light[0] - sky) * k;
                sun += (light[1] - sun) * k;
            } else {
                sky = lit.sky();
                sun = lit.sun();
            }
        }
        sky = lit.sky() + (sky - lit.sky()) * ease(dt, 9);
        sun = lit.sun() + (sun - lit.sun()) * ease(dt, 9);
        if (Math.abs(sky - lit.sky()) + Math.abs(sun - lit.sun()) > .002f) lit = new Spot(home.x(), home.y(), home.z(), home.yaw(), false, sky, sun);
    }

    private static float wrap(float deg) { return deg - 360 * Math.round(deg / 360); }

    // ------------------------------------------------------------------ looking around

    private final Vector3f target = new Vector3f();

    /** Turns the head toward what p looks at, as far as a neck can. */
    private void look(Someone p, float dt, LobbyCam cam, Pointer mouse) {
        float yaw = 0, pitch = 0;
        boolean hand = p.is.you && mouse != null && mouse.valid, at = hand ? atMouse(p, mouse) : atSomething(p, cam);
        float bodyYaw = p.yaw + (p.is.you ? turn : 0);
        if (at) {
            float dx = target.x - p.figure.face.x, dy = target.y - p.figure.face.y, dz = target.z - p.figure.face.z;
            float flat = (float) Math.hypot(dx, dz);
            yaw = wrap((float) Math.atan2(-dx, dz) / DEG - bodyYaw);
            pitch = Math.clamp((float) -Math.atan2(dy, flat) / DEG * (hand ? 1 : .75f), -38f, hand ? 34f : 22f);
            float behind = Math.clamp((Math.abs(yaw) - 100) / 40, 0f, 1f);   // nobody looks through their own back
            yaw = Math.clamp(yaw, -62f, 62f) * (1 - behind);
            pitch *= 1 - behind;
        }
        if (p.walk > .02f) {                                 // on the move one looks ahead
            float ahead = 1 - .7f * p.walk;
            yaw *= ahead;
            pitch *= ahead;
        }
        float k = ease(dt, p.is.you ? 9 : 3.2f);
        p.lean += ((p.sit > .5f ? 0 : Math.clamp(yaw * .26f, -15f, 15f)) - p.lean) * ease(dt, p.is.you ? 5 : 2);
        p.headYaw += (yaw - p.lean - p.headYaw) * k;
        p.headPitch += (pitch - p.headPitch) * k;
    }

    /** The spot the pointer is over, as if it were on a pane of glass between you and the camera. */
    private boolean atMouse(Someone p, Pointer m) {
        Vector3f f = p.figure.face;
        float d = (f.x - m.ex) * m.dx + (f.y - m.ey) * m.dy + (f.z - m.ez) * m.dz;
        float far = Math.max(1, d * .62f);
        target.set(m.ex + m.dx * far, m.ey + m.dy * far, m.ez + m.dz * far);
        return true;
    }

    private boolean atSomething(Someone p, LobbyCam cam) {
        if (p.figure.face.lengthSquared() == 0) return false;
        Someone star = null;                                 // whoever does or says something is looked at
        double latest = clock - 4.5;
        for (Someone o : all) {
            double when = Math.max(o.spoke, o.emote >= 0 ? o.emoteStart : -99);
            if (o != p && !o.leaving && when > latest) { star = o; latest = when; }
        }
        if (star != null) { target.set(star.figure.face); return true; }
        if (clock > p.lookUntil || p.look == 3 && (p.lookTo == null || p.lookTo.leaving)) {
            p.lookUntil = clock + 2.5 + p.dice.nextFloat() * 5;
            float r = p.dice.nextFloat();
            p.look = r < .34f ? 1 : r < .56f && !here.fires.isEmpty() ? 2 : r < .74f ? 3 : r < .86f ? 4 : 0;
            p.lookTo = p.look == 3 ? all.get(p.dice.nextInt(all.size())) : null;
            if (p.lookTo == p) p.look = 0;
        }
        Someone you = you();
        // you walk by, or the two of you do something together
        if (you != null && you != p && (clock < p.faceUntil || you.walk > .3f && you.way == null && Math.hypot(you.x - p.x, you.z - p.z) < 4.5)) { target.set(you.figure.face); return true; }
        switch (p.look) {
            case 1 -> { if (you == null || you == p) return false; target.set(you.figure.face); }
            case 2 -> {
                LobbyScene.Fire best = here.fires.getFirst();
                float near = 1e9f;
                for (LobbyScene.Fire f : here.fires) {
                    float d = Vector3f.distanceSquared(f.x(), f.y(), f.z(), p.x, p.y, p.z) / Math.max(.1f, f.strength());
                    if (d < near) { near = d; best = f; }
                }
                target.set(best.x(), best.y(), best.z());
            }
            case 3 -> target.set(p.lookTo.figure.face);
            case 4 -> { if (cam == null) return false; target.set(cam.ex(), cam.ey(), cam.ez()); }
            default -> { return false; }
        }
        return true;
    }

    // ------------------------------------------------------------------ the figure

    private void pose(Someone p, LobbyCam cam) {
        double since = (clock - p.hopStart) / HOP;
        float hop = since > 0 && since < 1 ? (float) (4 * since * (1 - since)) : 0, t = (float) (clock % 3600) + p.own;
        float pitch = p.headPitch * DEG, yaw = p.headYaw * DEG;
        boolean mine = p.is.you && p.way == null;
        double ducked = (clock - p.duckStart) / DUCK;
        p.pose.run = p.run;
        p.pose.air = p.air;
        p.pose.bent = mine && feet.landed < .26f ? Math.min(1, feet.impact / 9) * (float) Math.sin(Math.PI * Math.sqrt(feet.landed / .26f)) : 0;
        p.pose.swing = p.is.you ? Math.min(1, swingAt / SWING) : 0;
        p.pose.duck = ducked > 0 && ducked < 1 ? smooth(Math.min(1, (float) ducked * 6)) * (1 - smooth((float) Math.max(0, ducked * 1.8 - .8))) : 0;
        p.pose.set(t, p.walk, p.cycle, p.sit, hop, pitch, yaw);
        float faces = p.yaw + p.lean + (p.is.you ? turn : 0), done = (float) (clock - p.emoteStart);
        if (p.emote >= 0 && p.way == null && !p.pose.emote(p.emote, done, p.is.you ? smooth(p.much) : 1, p.sit, pitch, yaw, together(p, faces, done))) p.emote = -1;
        boolean near = cam == null || Vector3f.distanceSquared(cam.ex(), cam.ey(), cam.ez(), p.x, p.y + 1, p.z) < NEAR * NEAR;
        p.figure.build(here, mine ? lit : spot(p), p.x, p.y, p.z, faces, p.pose, t, p.walk, near);
        FigureMesh m = p.figure.mesh;
        m.shadowX = p.x;
        m.shadowY = mine ? feet.floor : p.y;
        m.shadowZ = p.z;
        m.shadowR = .5f - .12f * hop - (mine ? Math.clamp((p.y - feet.floor) * .16f, 0f, .2f) : 0);
        if (ground != null && ground.unseen(m.shadowX, m.shadowY, m.shadowZ)) m.shadowR = 0;       // no shadow in the air
        m.alpha = smooth(p.alpha) * clear(p, cam);
        float top = p.figure.top.y;                          // the name plate follows softly, not every breath
        p.tagY = Float.isNaN(p.tagY) ? top : p.tagY + (top - p.tagY) * .12f;
    }

    /** The two of a high five: where the other one is; null = p does it alone. */
    private EmoteDuo.Meet together(Someone p, float faces, float done) {
        Someone o = p.with;
        if (o == null || p.emote != HIGH_FIVE || o.with != p || o.leaving || p.sit > .5f || o.sit > .5f || o.emote != HIGH_FIVE || o.emoteStart != p.emoteStart) return null;
        p.meet.set(HIGH_FIVE, p.x, p.y, p.z, faces, o.x, o.y, o.z, 0, 1, p.figure.slim());
        float at = EmotePoses.CONTACT[0];
        p.meet.close = 1;
        p.meet.step = smooth(Math.clamp((done - .05f) / (at - .15f), 0f, 1f));
        if (p.is.you && !p.met && done >= at) {
            p.met = true;
            clap.at((p.x + o.x) / 2, (p.y + o.y) / 2 + EmoteDuo.height(HIGH_FIVE, o.y - p.y), (p.z + o.z) / 2);
            if (!example) LobbySounds.play(LobbySounds.Sound.SWING, 1.4f, 1.6f);
        }
        return p.meet;
    }

    private static float smooth(float k) { return k * k * (3 - 2 * k); }

    /** Somebody right in front of the lens is see-through, so that the picture is never full of a shoulder. */
    private static float clear(Someone p, LobbyCam cam) {
        if (cam == null) return 1;
        float d = (float) Math.sqrt(Vector3f.distanceSquared(cam.ex(), 0, cam.ez(), p.x, 0, p.z)), high = Math.max(0, Math.max(cam.ey() - p.y - 1.9f, p.y - cam.ey()));
        return smooth(Math.clamp(((float) Math.hypot(d, high) - .55f) / .6f, 0f, 1f));
    }

    /** The point just above a person's head (hat included), in scene blocks; null when they are not there. */
    public float[] above(UUID who) {
        Someone p = find(who);
        return p == null || p.leaving || Float.isNaN(p.tagY) ? null : new float[] {p.figure.top.x, p.tagY + .14f, p.figure.top.z};
    }

    /** The person a ray hits (their box), or null. */
    public Person hit(Pointer p) { return hit(p, Float.MAX_VALUE); }

    /** How far away {@link #hit} met them. */
    private float met;
    float met() { return met; }

    /** The person a ray hits before it is {@code far} blocks long, or null. */
    Person hit(Pointer p, float far) {
        if (p == null || !p.valid) return null;
        Person found = null;
        float best = far;
        for (Someone s : all) {
            if (s.leaving || Float.isNaN(s.tagY)) continue;
            float low = s.y - (s.sit > .5f ? .5f : .05f), high = Math.max(s.figure.top.y, s.y + 1) + .08f;
            float from = 0, to = best;
            for (int i = 0; i < 3 && from <= to; i++) {
                float o = i == 0 ? p.ex - s.x : i == 1 ? p.ey : p.ez - s.z, d = i == 0 ? p.dx : i == 1 ? p.dy : p.dz;
                float a = i == 1 ? low : -.5f, b = i == 1 ? high : .5f;
                if (Math.abs(d) < 1e-6f) { if (o < a || o > b) to = -1; continue; }
                float t0 = (a - o) / d, t1 = (b - o) / d;
                from = Math.max(from, Math.min(t0, t1));
                to = Math.min(to, Math.max(t0, t1));
            }
            if (from <= to && from < best) { best = from; found = s.is; }
        }
        met = best;
        return found;
    }

    // ------------------------------------------------------------------ what you do

    private void play(Someone p, int index) {
        p.emote = index;
        p.emoteStart = clock;
        p.with = null;
        p.met = false;
    }

    /** You play an emote (index as in Emotes); friends see it too when sharing is on. */
    public void emote(int index) {
        Someone you = you();
        if (you == null || index < 0) return;
        feet.stop();
        you.much = 1;
        play(you, index);
        if (!example) LobbySkins.sendEmote(index);
    }

    /** You wave / jump a little: a click on yourself. */
    public void poke() {
        Someone you = you();
        if (you == null || you.way != null || you.emote >= 0 || feet.onWay() || feet.speed() > .3f || clock - you.hopStart < HOP) return;
        if (you.sit > .5f || pokes++ % 2 == 0) play(you, WAVE);
        else you.hopStart = clock;
    }

    // ------------------------------------------------------------------ walking around (friends do not see it)

    /** The walk map of the place; set before {@link #enter}. */
    public void ground(LobbyGround g) {
        ground = g;
        feet.ground(g);
    }

    /** Keys, every frame: -1..1 forward and to the right as {@code cam} looks. Both 0 and no jump = no keys. */
    public void steer(float forward, float side, boolean run, boolean jump, LobbyCam cam) {
        if (cam == null || !Float.isNaN(present)) { feet.wish(0, 0, false, false); return; }
        float dx = cam.tx() - cam.ex(), dz = cam.tz() - cam.ez(), len = Math.max(1e-4f, (float) Math.hypot(dx, dz));
        feet.wish((dx * forward - dz * side) / len, (dz * forward + dx * side) / len, run, jump);
    }

    /** You walk (or run) to a spot about as high as you are; see below. */
    public void walkTo(float x, float z, boolean run, Runnable there) { go(x, floor(), z, run, there); }

    /**
     * You walk (or run) there around the blocks, to the ground at or below {@code y}; {@code there} runs when you arrive (may be
     * null). Nothing happens when one cannot get there.
     */
    public void walkTo(float x, float y, float z, boolean run, Runnable there) {
        float h = ground == null ? y : ground.height(x, y, z);
        go(x, Float.isNaN(h) ? y : h, z, run, there);
    }

    /** You stop where you are, and what you were going to do does not happen. */
    void halt() { feet.stop(); }

    private boolean go(float x, float y, float z, boolean run, Runnable there) {
        Someone you = you();
        if (you == null || here == null || !Float.isNaN(present)) return false;
        if (you.way != null && !takeOver(you)) return false;
        return feet.go(x, y, z, run, there);
    }

    /** When you arrive you turn to this spot (the thing one uses there); nothing without a way. */
    void face(float x, float z) { feet.face(x, z); }

    /** Where you are walking to: {x, y, z}; null = nowhere. */
    float[] goal() { return feet.end(); }

    /** You wave at a friend, or give them a high five (then you walk up to them first). They see your emote as always, not your way. */
    public void greet(UUID who, boolean highFive) {
        Someone p = find(who), you = you();
        if (p == null || you == null || p == you) return;
        if (!highFive) {
            turnTo(you, p);
            emote(WAVE);
            p.faceUntil = clock + 3;
            p.faceYaw = to(p, you);
            return;
        }
        // in front of them on the side you come from
        boolean seat = spot(p).sit();
        float dx = you.x - p.x, dz = you.z - p.z, len = (float) Math.hypot(dx, dz);
        if (len < .2f || seat) { float a = p.yaw * DEG; dx = -(float) Math.sin(a); dz = (float) Math.cos(a); len = 1; }
        dx /= len;
        dz /= len;
        float far = seat ? SEAT : ARMS, side = seat ? ASIDE : 0, x = p.x + dx * far - dz * side, z = p.z + dz * far + dx * side;
        Runnable meet = () -> {
            p.faceUntil = clock + 3;
            p.faceYaw = to(p, you);
            emote(HIGH_FIVE);
            play(p, HIGH_FIVE);
            you.with = p;
            p.with = you;
        };
        if (go(x, p.y, z, false, meet)) feet.face(p.x, p.z);
        else greet(who, false);
    }

    private static float to(Someone from, Someone at) { return (float) Math.atan2(from.x - at.x, at.z - from.z) / DEG; }

    /** You turn to somebody where you stand. */
    private void turnTo(Someone you, Someone p) { if (you.way == null) feet.look(p.x, p.z); }

    /** You sit down at this point (the seat's top), facing {@code yaw}; walking or {@link #stand} ends it. */
    public void sit(float x, float y, float z, float yaw) {
        Someone you = you();
        if (you == null || you.way != null || !Float.isNaN(present)) return;
        feet.sit(x, y, z, yaw);
    }

    public void stand() { feet.stand(); }
    public boolean sitting() { return you() != null && feet.sitting(); }

    /** You swing your arm (hit, throw, ring). */
    public void swing() { if (swingAt > SWING * .6f) swingAt = 0; }

    /** Something burst here: friends within {@code r} blocks flinch. */
    public void flinch(float x, float z, float r) {
        for (Someone p : all) if (!p.is.you && Math.hypot(p.x - x, p.z - z) <= r && clock - p.duckStart > DUCK) p.duckStart = clock + p.dice.nextFloat() * .07;
    }

    /** Your feet and yaw: {x, y, z, yaw}; null while you are not there. The array is new or reused, do not keep it. */
    public float[] where() {
        Someone you = you();
        if (you == null) return null;
        at[0] = you.x;
        at[1] = you.y;
        at[2] = you.z;
        at[3] = you.yaw;
        return at;
    }

    /** The ground under you (or the seat): the camera follows this, not your jumps. */
    float floor() {
        Someone you = you();
        return you == null ? 0 : you.way != null ? you.y : feet.floor;
    }

    /** Is this person within {@code far} blocks of you? */
    public boolean near(UUID who, float far) {
        Someone you = you(), p = find(who);
        return you != null && p != null && Math.hypot(p.x - you.x, p.z - you.z) <= far;
    }

    /** The middle of your pet in scene blocks; null = you have none on. The array is reused. */
    public float[] pet() {
        Someone you = you();
        if (you == null || !you.figure.hasPet() || Float.isNaN(you.figure.petAt.x)) return null;
        petAt[0] = you.figure.petAt.x;
        petAt[1] = you.figure.petAt.y;
        petAt[2] = you.figure.petAt.z;
        return petAt;
    }

    /** Tells the camera where your friends stand. */
    void around(LobbyFlight flight) { flight.others(feet.others, feet.othersCount); }

    /** The Wardrobe is open: you stand still and face this way (degrees); NaN = it is not. */
    void present(float yaw) { present = yaw; }

    /** Turns you by this many degrees (Wardrobe: dragging); eases back when the Wardrobe closes. */
    public void turn(float degrees) { turnTo += degrees; }
    public void turnBack() { turnTo = 360 * Math.round(turn / 360); }

    /** Shows this skin on you instead of your own (trying one on); null = your own again. */
    public void trySkin(SkinTextures skin) {
        trying = skin;
        askClothes = 0;
    }

    /** The scene (or its light) changed: everybody goes to their place there; you walk in when {@code walk}. */
    public void enter(LobbyScene scene, boolean walk) {
        if (scene == null) return;
        here = scene;
        entered = clock;
        all.removeIf(p -> p.leaving || p.spot >= scene.spots.size());
        for (Someone p : all) {
            put(p);
            if (p.is.you && walk && scene.walk.size() > 1 && (example || !LobbySkins.still())) walk(p, scene.walk);
        }
        walkIn = walk && you() == null;
        relist();
    }

    /** Frees textures and forgets everybody (a world was joined). */
    public void release() {
        all.clear();
        meshes.clear();
        list = List.of();
        here = null;
        trying = null;
        turn = turnTo = 0;
        present = Float.NaN;
        ground(null);
        askGuests = askClothes = 0;
        if (!example) LobbySkins.release();
    }

    // ------------------------------------------------------------------ pictures outside the game

    /** Fills the lobby with example people and never asks the game. Call {@link #frame} afterwards. */
    void example(LobbyScene scene, List<Example> people) {
        example = true;
        all.clear();
        enter(scene, false);
        for (int i = 0; i < Math.min(people.size(), scene.spots.size() + 1); i++) {
            Example e = people.get(i);
            Person is = new Person(UUID.nameUUIDFromBytes(e.name.getBytes(StandardCharsets.UTF_8)), e.name, i == 0, i == 1, i == 1,
                    i == 0 ? "You" : i % 2 == 0 ? "In the menus" : "Playing on hypixel.net");
            Someone p = new Someone(is);
            p.spot = i - 1;
            put(p);
            p.alpha = 1;
            p.figure.skin(e.skin == null ? null : new Picture(e.skin, e.skinW, e.skinH), e.slim, LobbyFigure.ALL);
            p.figure.cape(e.cape == null ? null : new Picture(e.cape, e.capeW, e.capeH));
            p.figure.outfit(e.wings, 0, e.hat, e.pet);
            if (e.emote >= 0) {
                p.emote = e.emote;
                p.emoteStart = clock - e.emoteAt;
            }
            all.add(p);
        }
        relist();
    }
}
