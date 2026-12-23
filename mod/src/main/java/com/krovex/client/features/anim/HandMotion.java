package com.krovex.client.features.anim;

import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * First-person movement of ONE hand: swing, draw, breathing, jump weight and inspecting. Everything it gives is measured from
 * the place Minecraft puts the item: with nothing going on it is exactly zero. Only maths, no game classes, so the preview tool
 * draws the same thing. Space: x right, y up, z toward your eyes, blocks; made for the right hand, mirrored for the left.
 */
public final class HandMotion {
    /** Saved by index: only ever append. */
    public static final String[] SWINGS = {"Vanilla", "Slash combo", "Chop", "Thrust", "Smooth arc", "Old school", "Flick"};
    public static final String[] DRAWS = {"Vanilla", "Spin draw", "From below", "From the side", "Twirl"};
    public static final String[] SWAYS = {"Off", "Soft", "Strong"};
    public static final int OLD_SCHOOL = 5;
    /** Seconds a draw and a full inspection take. */
    public static final float DRAW = .46f, INSPECT = 2.9f;

    /** Where the fist is, seen from the point Minecraft moves the item to: turns go round it. */
    private static final float GX = .07f, GY = -.12f, GZ = -.04f;
    private static final float PI = (float) Math.PI, RAD = PI / 180;

    /** Moved by {@code at}, turned by {@code turn} round the fist. */
    public static final class Pose {
        public final Vector3f at = new Vector3f();
        public final Quaternionf turn = new Quaternionf();

        public Pose zero() { at.zero(); turn.identity(); return this; }
        public Pose set(Pose o) { at.set(o.at); turn.set(o.turn); return this; }
        public Pose toward(Pose o, float w) {
            if (w > 0) { at.lerp(o.at, Math.min(1, w)); turn.slerp(o.turn, Math.min(1, w)).normalize(); }
            return this;
        }
        /** This pose with {@code o} on the outside. */
        Pose under(Pose o) { at.add(o.at); turn.premul(o.turn); return this; }
        public boolean still() { return at.lengthSquared() < 1e-12f && Math.abs(turn.w) > .9999999f; }

        /** What to translate by before the turn, and after it (the second one is the same for every pose). */
        public Vector3f before(boolean left) { return new Vector3f(left ? -at.x - GX : at.x + GX, at.y + GY, at.z + GZ); }
        public Vector3f after(boolean left) { return new Vector3f(left ? GX : -GX, -GY, -GZ); }
        public Quaternionf turn(boolean left) { return left ? new Quaternionf(turn.x, -turn.y, -turn.z, turn.w) : new Quaternionf(turn); }
        public Matrix4f matrix(boolean left) { return new Matrix4f().translate(before(left)).rotate(turn(left)).translate(after(left)); }

        /** From the angles of the key tables (degrees): twist about the item's own length first, then pitch, yaw, roll. */
        void keys(float x, float y, float z, float roll, float yaw, float pitch, float twist) {
            at.set(x, y, z);
            turn.rotationZ(roll * RAD).rotateY(yaw * RAD).rotateX(pitch * RAD).rotateY(twist * RAD);
        }
    }

    // ------------------------------------------------------------------ settings

    public int swingStyle, drawStyle, sway;
    public boolean weight;
    /** How far an item is turned by a swing (blocks and food less than tools). */
    public float amount = 1;
    /** A swing has begun in the game, even if its number still says 0 (that is so for the first tick). */
    public boolean begun;

    // ------------------------------------------------------------------ what to draw (after step)

    /** For the inside of the swing: replaces Minecraft's swing. */
    public final Pose swing = new Pose();
    /** Everything else, applied before the swing. */
    public final Pose extra = new Pose();
    /** How far the item is lowered, 0..1: use instead of Minecraft's own value. */
    public float lowered;

    // ------------------------------------------------------------------ state

    private final Pose from = new Pose(), tmp = new Pose(), draw = new Pose(), look = new Pose();
    private float lastSwing, fade = 1, drawTime = DRAW, inspect = INSPECT, inspectW, busy, rest = 1, clock;
    private boolean settling, wasGround = true;
    private float push, pushSpeed, lastFall;
    private int swings;

    /** A different item came into the hand: it is drawn. */
    public void drawn() {
        settling = true;
        inspect = INSPECT;
        inspectW = 0;
        if (drawStyle == 0) return;
        drawTime = 0;
        lowered = 0;
        from.zero();
        fade = 1;
    }

    /** Look at the item, or stop looking at it. */
    public void inspect() { inspect = inspecting() ? INSPECT : 0; }
    public void stopInspect() { inspect = INSPECT; }
    public boolean inspecting() { return inspect < INSPECT; }

    /**
     * One picture further.
     * @param swingNow  Minecraft's swing, 0 = none, else 0..1
     * @param again     clicked again before the swing was over: Minecraft rushes through the rest of it in one tick, this does not
     * @param plain     use Minecraft's swing for this one (mining)
     * @param equip     Minecraft's own "lowered" value: 1 = out of sight
     * @param leaving   another item is about to come: this one goes down
     * @param using     eating, blocking, aiming ...: everything of ours fades out
     */
    public void step(float dt, float swingNow, boolean again, boolean plain, float equip, boolean leaving, boolean using, float moving, boolean ground, float vy) {
        dt = Math.clamp(dt, 0, .1f);
        clock = (clock + dt) % 3600;
        if (again && lastSwing > 0 && swingNow > lastSwing) swingNow = Math.min(1, lastSwing + dt * 3.3f);
        boolean swinging = swingNow > 0;

        // ---- swing: a click in the middle of a swing goes on from where the item is instead of jumping back
        if (swinging && (lastSwing <= 0 || swingNow < lastSwing - .02f)) {
            swings++;
            from.set(swing);
            fade = lastSwing > 0 || !swing.still() ? 0 : 1;
        } else if (!swinging && lastSwing > 0) {
            from.set(swing);
            fade = 0;
        }
        lastSwing = swingNow;
        fade = Math.min(1, fade + dt / .07f);
        int style = plain ? 0 : swingStyle;
        if (swinging) swing(tmp, style, swingNow, swings, style == 0 ? 1 : amount); else tmp.zero();
        if (fade < 1) { swing.set(from).toward(tmp, AnimRig.ease(fade, 0, 1)); } else swing.set(tmp);
        if (swinging || using || leaving) stopInspect();

        // ---- lowering: the dip after a hit waits until the cut is done; a drawn item comes in its own way
        if (settling && equip < .03f && drawTime >= DRAW) settling = false;
        boolean own = drawStyle != 0 && settling && !leaving;
        float target = own ? 0 : equip;
        if (!leaving && !settling && style != 0) {
            if (style == OLD_SCHOOL) target = 0;
            else if (swinging || begun) target *= AnimRig.ease(swingNow, .5f, 1);
        }
        lowered = Math.abs(target - lowered) <= 8.6f * dt + .01f ? target : toward(lowered, target, 8.6f * dt);

        // ---- draw
        if (drawTime < DRAW) drawTime = Math.min(DRAW, drawTime + dt * (swinging ? 2.5f : 1));
        if (drawTime < DRAW) draw(draw, drawStyle, drawTime / DRAW); else draw.zero();
        extra.zero().toward(draw, 1 - busy);

        // ---- jump weight: a soft spring the vertical speed pulls at
        weigh(dt, ground, vy);
        busy = toward(busy, using ? 1 : 0, dt / .09f);
        rest = toward(rest, swinging ? 0 : 1 - .55f * AnimRig.sat(moving), dt / .3f);
        float free = 1 - busy;
        if (weight && Math.abs(push) > 1e-5f) {
            tmp.keys(0, push * free, Math.abs(push) * .12f * free, push * -28 * free, 0, push * 95 * free, 0);
            extra.under(tmp);
        }

        // ---- breathing
        if (sway > 0 && rest * free > .001f) { sway(tmp, sway, clock, rest * free); extra.under(tmp); }

        // ---- inspecting
        if (inspecting()) inspect = Math.min(INSPECT, inspect + dt);
        if (inspecting()) { inspectW = 1; inspect(look, inspect / INSPECT); }
        else inspectW = Math.max(0, inspectW - dt / .12f);
        if (inspectW > 0) { tmp.zero().toward(look, AnimRig.ease(inspectW, 0, 1)); extra.under(tmp); }
    }

    private static float toward(float v, float goal, float by) { return v + Math.clamp(goal - v, -by, by); }

    private void weigh(float dt, boolean ground, float vy) {
        if (!weight) { push = pushSpeed = 0; wasGround = ground; return; }
        if (!ground) lastFall = Math.clamp(vy, -24, 12);
        if (wasGround && !ground && vy > 2) pushSpeed -= .9f;                                       // take-off: the item stays behind
        if (!wasGround && ground && lastFall < -1.5f) pushSpeed -= .35f + .13f * Math.min(20, -lastFall);  // landing: it drops and swings back
        wasGround = ground;
        float goal = ground ? 0 : Math.clamp(-lastFall * .0105f, -.07f, .13f);
        for (float left = dt; left > 1e-5f; left -= 1 / 240f) {
            float h = Math.min(left, 1 / 240f);
            pushSpeed += ((goal - push) * 210 - pushSpeed * 17) * h;
            push += pushSpeed * h;
        }
        push = Math.clamp(push, -.22f, .16f);
    }

    // ------------------------------------------------------------------ the movements

    /** {time, x, y, z, roll, yaw, pitch, twist} per row. Pitch below 0 tips the item forward, yaw / roll above 0 turn it to the left. */
    private static final float[][] CUT_LEFT = {                       // right to left, a little downward
            {0, 0, 0, 0, 0, 0, 0, 0},
            {.10f, .06f, .10f, .02f, 0, -34, -28, -55},
            {.27f, -.34f, .13f, -.20f, 0, 14, -78, -88},
            {.42f, -.80f, .03f, -.12f, 0, 66, -84, -92},
            {.68f, -.36f, -.22f, .02f, 0, 38, -42, -40},
            {1, 0, 0, 0, 0, 0, 0, 0}};
    private static final float[][] CUT_RIGHT = {                      // and back, left to right, rising
            {0, 0, 0, 0, 0, 0, 0, 0},
            {.12f, -.52f, .02f, -.06f, 0, 58, -58, 60},
            {.28f, -.26f, .10f, -.20f, 0, 16, -80, 88},
            {.44f, .16f, .16f, -.08f, 0, -48, -66, 92},
            {.70f, .14f, .06f, .02f, 0, -26, -24, 38},
            {1, 0, 0, 0, 0, 0, 0, 0}};
    private static final float[][] CHOP = {
            {0, 0, 0, 0, 0, 0, 0, 0},
            {.13f, -.10f, .30f, .06f, 4, 6, 26, 0},
            {.32f, -.30f, .20f, -.26f, 8, 16, -74, 0},
            {.45f, -.32f, -.06f, -.24f, 8, 18, -108, 0},
            {.72f, -.12f, -.20f, -.04f, 4, 8, -46, 0},
            {1, 0, 0, 0, 0, 0, 0, 0}};
    private static final float[][] THRUST = {
            {0, 0, 0, 0, 0, 0, 0, 0},
            {.13f, .04f, .04f, .14f, 0, 12, -52, -50},
            {.30f, -.24f, .17f, -.54f, 0, 14, -82, -84},
            {.43f, -.26f, .17f, -.60f, 0, 14, -83, -88},
            {.68f, -.04f, -.02f, -.02f, 0, 8, -46, -40},
            {1, 0, 0, 0, 0, 0, 0, 0}};
    private static final float[][] ARC = {
            {0, 0, 0, 0, 0, 0, 0, 0},
            {.20f, .02f, .32f, -.10f, -8, -16, -26, -50},
            {.42f, -.40f, .20f, -.26f, 12, 26, -70, -80},
            {.66f, -.78f, -.10f, -.12f, 14, 60, -68, -76},
            {.86f, -.26f, -.18f, 0, 6, 22, -26, -26},
            {1, 0, 0, 0, 0, 0, 0, 0}};
    private static final float[][] FLICK = {
            {0, 0, 0, 0, 0, 0, 0, 0},
            {.09f, .02f, .04f, .02f, -5, -6, 10, 0},
            {.25f, -.13f, .08f, -.10f, 12, 14, -58, -18},
            {.42f, -.08f, .02f, -.05f, 7, 8, -30, -8},
            {.62f, .008f, -.01f, .01f, -1.5f, -1, 4, 0},
            {1, 0, 0, 0, 0, 0, 0, 0}};

    /** Moment {@code p} (0..1) of a swing; {@code count} goes up by one with every swing. */
    public static void swing(Pose out, int style, float p, int count, float amount) {
        p = AnimRig.sat(p);
        switch (style) {
            case 1 -> keys(out, (count & 1) == 1 ? CUT_LEFT : CUT_RIGHT, p);
            case 2 -> keys(out, CHOP, p);
            case 3 -> keys(out, THRUST, p);
            case 4 -> keys(out, ARC, p);
            case OLD_SCHOOL -> old(out, p);
            case 6 -> keys(out, FLICK, p);
            default -> vanilla(out, p);
        }
        if (amount < 1) { out.at.mul(amount); out.turn.set(new Quaternionf().slerp(out.turn, amount)); }
    }

    /** HeldItemRenderer.swingArm + applySwingOffset, number for number. */
    private static void vanilla(Pose out, float p) {
        float r = (float) Math.sqrt(p), f = AnimRig.sin(p * p * PI), g = AnimRig.sin(r * PI);
        out.turn.rotationY((45 - 20 * f) * RAD).rotateZ(-20 * g * RAD).rotateX(-80 * g * RAD).rotateY(-45 * RAD);
        about(out, -.4f * g, .2f * AnimRig.sin(r * PI * 2), -.2f * AnimRig.sin(p * PI));
    }

    /** The swing from before the combat update: higher, flatter across the screen, and the item does not sink after a hit. */
    private static void old(Pose out, float p) {
        float r = (float) Math.sqrt(p), f = AnimRig.sin(p * p * PI), g = AnimRig.sin(r * PI);
        out.turn.rotationY((45 - 20 * f) * RAD).rotateZ(26 * g * RAD).rotateX(-72 * g * RAD).rotateY(-45 * RAD);
        about(out, -.46f * g, .26f * AnimRig.sin(r * PI * 2) + .07f * g, -.2f * AnimRig.sin(p * PI));
    }

    /** Turns were meant round the item's own point: the same movement, told round the fist. */
    private static void about(Pose out, float x, float y, float z) {
        out.turn.transform(out.at.set(GX, GY, GZ)).add(x - GX, y - GY, z - GZ);
    }

    private static final float[][] IN_SIDE = {
            {0, .95f, -.30f, .25f, -75, -50, -20, 0},
            {.45f, -.10f, .06f, -.05f, 13, 12, -10, 0},
            {.72f, .025f, -.012f, .01f, -3.5f, -3, 2, 0},
            {1, 0, 0, 0, 0, 0, 0, 0}};

    /** Moment {@code t} (0..1) of drawing an item; at 0 it is out of sight, at 1 in its place. */
    public static void draw(Pose out, int style, float t) {
        t = AnimRig.sat(t);
        float end = 1 - AnimRig.ease(t, .8f, 1);                       // what is left of an overshoot fades to exactly nothing
        switch (style) {
            case 1 -> {                                                // up from below, one full turn over the fist, caught
                float up = 1 - AnimRig.snap(t, 0, 2.3f), k = AnimRig.ease(t, .06f, .78f), side = AnimRig.sin(AnimRig.sat(t / .8f) * PI);
                float settle = AnimRig.sin(AnimRig.sat((t - .74f) / .26f) * PI) * 9;
                out.keys(-.24f * side, -.95f * up * end + .34f * side, -.22f * side, 12 * side, 38 * side, -360 * k - settle, 0);
            }
            case 2 -> {
                float s = 1 - AnimRig.snap(t, 0, 2.6f);
                s *= end;
                out.keys(-.04f * s, -.9f * s, .05f * s, -6 * s, 0, 42 * s, 0);
            }
            case 3 -> keys(out, IN_SIDE, t);
            case 4 -> {                                                // spins about its own length while it comes up
                float up = (1 - AnimRig.snap(t, 0, 2.2f)) * end, k = 1 - AnimRig.ease(t, 0, .9f), side = AnimRig.sin(AnimRig.sat(t) * PI);
                out.keys(-.10f * side, -.9f * up, -.06f * side, 14 * side, 0, -16 * side, 720 * k);
            }
            default -> out.zero();
        }
    }

    /** Breathing: a small slow movement round the normal place. */
    public static void sway(Pose out, int strength, float time, float w) {
        float k = (strength >= 2 ? 2.4f : 1) * w, a = AnimRig.sin(time * 1.75f), b = AnimRig.sin(time * .875f + .9f), c = AnimRig.sin(time * 1.75f - .8f);
        out.keys(.0045f * b * k, .0065f * a * k, .003f * c * k, .9f * b * k, .5f * b * k, .8f * c * k, 0);
    }

    private static final float[][] LOOK = {
            {0, 0, 0, 0, 0, 0, 0, 0},
            {.12f, -.26f, .10f, -.14f, 20, 58, -10, 0},
            {.20f, -.30f, .15f, -.18f, 48, 80, -4, 0},
            {.40f, -.33f, .19f, -.20f, 62, 100, 6, 0},
            {.49f, -.46f, .24f, -.24f, 22, 62, 0, -90},
            {.58f, -.60f, .16f, -.22f, -30, 22, -8, -128},
            {.76f, -.58f, .12f, -.20f, -44, 12, -14, -140},
            {.87f, -.24f, .16f, -.10f, -12, 6, -24, -420},
            {.95f, -.03f, .03f, -.01f, 0, 1, -5, -700},
            {1, 0, 0, 0, 0, 0, 0, -720}};

    /** Moment {@code t} (0..1) of looking at the item: one side, the other side, a turn in the hand, back. */
    public static void inspect(Pose out, float t) { keys(out, LOOK, AnimRig.sat(t)); }

    // ------------------------------------------------------------------ key tables

    private static void keys(Pose out, float[][] k, float t) {
        out.keys(AttackAnims.key(k, 1, t), AttackAnims.key(k, 2, t), AttackAnims.key(k, 3, t),
                AttackAnims.key(k, 4, t), AttackAnims.key(k, 5, t), AttackAnims.key(k, 6, t), AttackAnims.key(k, 7, t));
    }
}
