package com.krovex.client.features.anim;

/** A short scene for the module's preview: standing, walking, running with a jump, sneaking, two attacks, again and again. After it one part for each of eating, drinking, a map, a boat and riding. */
public final class AnimDemo {
    private AnimDemo() {}

    public static final float LENGTH = 11;
    /** The parts for the five kinds from {@link AnimMixer#EAT} on start at LENGTH, this many seconds each. */
    public static final float PART = 2.8f;
    private static final String[] HELD = {"Eating", "Drinking", "Holding a map", "Rowing", "Riding"};

    /** Which of the five is shown at {@code t} (0 = eating), or -1 in the scene before them. */
    public static int held(float t) { return t < LENGTH ? -1 : Math.min(4, (int) ((t - LENGTH) / PART)); }

    /** What the demo shows at {@code t}, for the line under the preview. */
    public static String name(float t) {
        if (t >= LENGTH) return HELD[held(t)];
        t %= LENGTH;
        return t < 1.6f ? "Standing" : t < 3.6f ? "Walking" : t < 6.4f ? t > 4.55f && t < 5.35f ? "Jumping" : "Running" : t < 7 ? "Standing" : t < 9 ? "Sneaking" : "Attacking";
    }

    /** Fills {@code in} for {@code t}; returns how high the player is off the ground (blocks). */
    public static float fill(AnimIn in, float t) {
        int part = held(t);
        float u0 = t - LENGTH - part * PART, on = part < 0 ? 0 : AnimRig.ease(u0, 0, .25f) * (1 - AnimRig.ease(u0, PART - .25f, PART));
        in.eat = part == 0 ? on : 0;
        in.drink = part == 1 ? on : 0;
        in.map = part == 2 ? on : 0;
        in.boat = part == 3 ? on : 0;
        in.ride = part == 4 ? on : 0;
        in.eatTime = in.drinkTime = in.mapTime = in.rideTime = Math.max(0, u0);
        in.eatLeft = in.drinkLeft = in.mapLeft = false;
        in.eatBoth = in.drinkBoth = in.mapBoth = 1;
        in.pullRight = in.pullLeft = part == 3 ? AnimRig.ease(u0, .4f, .55f) : 0;
        in.rowRight = in.rowLeft = part == 3 ? Math.max(0, u0 - .4f) * 2.5f * AnimRig.PI : 0;
        in.rideSpeed = part == 4 ? AnimRig.ease(u0, .3f, 1.2f) : 0;
        in.seat = part >= 3 ? on : 0;
        if (part >= 0) {
            in.time = t;
            in.move = in.run = in.forward = in.strafe = in.sneak = in.stride = in.swim = in.tread = in.climb = in.swing = in.air = in.vy = in.lookPitch = in.lookYaw = 0;
            in.glide = in.seat;                                             // Minecraft's own sitting pose underneath
            in.idle = u0;
            in.landTime = 99;
            in.swingLeft = in.jumped = false;
            return -.5f * in.seat;
        }
        t %= LENGTH;
        float move = hold(t, 1.6f, 6.4f), run = hold(t, 3.6f, 6.2f), sneak = hold(t, 7, 9), creep = hold(t, 7.5f, 8.6f), up = 0;
        in.time = t;
        in.move = Math.max(move, .35f * creep);
        in.run = run;
        in.forward = Math.max(move, creep);
        in.strafe = 0;
        in.sneak = sneak;
        in.stride = Math.max(0, t - 1.6f) * 9.6f + Math.max(0, t - 3.6f) * 2.9f;
        in.idle = t < 1.6f ? t + 1 : move > 0 ? 0 : t - 6.4f;
        in.swim = in.tread = in.climb = in.glide = in.swing = 0;
        in.lookPitch = 0;
        in.lookYaw = 0;
        in.jumps = 1;
        in.jumped = true;
        float a = 4.6f, len = .6f, g = 29, v = 8.7f;
        in.landTime = 99;
        in.landHard = .25f;
        in.airTime = len;
        in.air = in.vy = 0;
        if (t >= a && t < a + len) {
            float u = t - a;
            in.air = AnimRig.ease(u, 0, .08f);
            in.airTime = u;
            in.vy = v - g * u;
            up = Math.max(0, v * u - g * u * u / 2);
        } else if (t >= a + len) {
            in.air = 1 - AnimRig.ease(t - a - len, 0, .12f);
            in.landTime = t - a - len;
        }
        in.swingLeft = false;
        for (int i = 0; i < 3; i++) {
            float q = (t - 9.2f - i * .55f) / .3f;
            if (q > 0 && q < 1) { in.swing = q; in.swings = i; }
        }
        return up;
    }

    private static float hold(float t, float a, float b) { return AnimRig.ease(t, a, a + .25f) * (1 - AnimRig.ease(t, b - .05f, b + .2f)); }
}
