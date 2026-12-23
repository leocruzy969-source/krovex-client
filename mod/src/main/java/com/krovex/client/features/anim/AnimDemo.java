package com.krovex.client.features.anim;

/** A short scene for the module's preview: standing, walking, running with a jump, sneaking, two attacks, again and again. */
public final class AnimDemo {
    private AnimDemo() {}

    public static final float LENGTH = 11;

    /** What the demo shows at {@code t}, for the line under the preview. */
    public static String name(float t) {
        t %= LENGTH;
        return t < 1.6f ? "Standing" : t < 3.6f ? "Walking" : t < 6.4f ? t > 4.55f && t < 5.35f ? "Jumping" : "Running" : t < 7 ? "Standing" : t < 9 ? "Sneaking" : "Attacking";
    }

    /** Fills {@code in} for {@code t}; returns how high the player is off the ground (blocks). */
    public static float fill(AnimIn in, float t) {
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
