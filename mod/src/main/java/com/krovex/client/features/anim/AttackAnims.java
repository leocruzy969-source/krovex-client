package com.krovex.client.features.anim;

import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Third-person attack styles, laid over whatever the body is doing. Saved by index: only ever append. */
public final class AttackAnims {
    private AttackAnims() {}

    public static final String[] NAMES = {"Vanilla", "Slash combo", "Overhead chop", "Thrust", "Spin cut", "Heavy two-handed", "Quick jab"};

    /**
     * Rows of {time, torso yaw, pitch, roll, arm pitch, yaw, twist, other arm pitch, out, how much of it, shoulder forward},
     * degrees, for the right arm. Torso and arm yaw above 0 = to the player's right, pitch below 0 = arm forward and up.
     * Twist turns the blade: 0 = up when the arm points forward, -90 = to the left, 90 = to the right.
     */
    private static final float[][] CUT_LEFT = {                       // high right to low left
            {0, 0, 0, 0, -20, 8, 0, 0, 10, 0, 0},
            {.15f, 42, -6, -6, -122, 60, -30, -48, 10, .75f, -.6f},
            {.33f, -2, 9, 3, -90, 14, -70, -10, 26, .8f, 1.4f},
            {.49f, -42, 14, 8, -52, -20, -62, 44, 34, .85f, 1.6f},
            {.74f, -24, 6, 3, -30, -10, -34, 24, 20, .5f, .6f},
            {1, 0, 0, 0, -12, 0, 0, 0, 10, 0, 0}};
    private static final float[][] CUT_RIGHT = {                      // low left to high right
            {0, 0, 0, 0, -20, 0, 0, 0, 10, 0, 0},
            {.15f, -46, 11, 7, -44, -26, -70, 30, 26, .7f, 1.2f},
            {.33f, 0, 4, 0, -84, 6, -74, 6, 30, .8f, 1},
            {.49f, 48, -5, -8, -116, 60, -44, -46, 14, .8f, -.4f},
            {.74f, 26, 0, -3, -58, 34, -20, -24, 12, .5f, 0},
            {1, 0, 0, 0, -12, 0, 0, 0, 10, 0, 0}};
    private static final float[][] CHOP = {
            {0, 0, 0, 0, -40, 0, 0, 0, 10, 0, 0},
            {.18f, 12, -15, -3, -190, 4, 0, -62, 8, .7f, 0},
            {.35f, -6, 12, 2, -98, -4, 0, 4, 20, .8f, 1.2f},
            {.48f, -12, 22, 3, -32, -8, 0, 40, 26, .85f, 1.6f},
            {.74f, -6, 10, 2, -20, -4, 0, 20, 16, .5f, .6f},
            {1, 0, 0, 0, -10, 0, 0, 0, 10, 0, 0}};
    private static final float[][] THRUST = {
            {0, 0, 0, 0, 0, 0, 0, 0, 10, 0, 0},
            {.16f, 48, 3, -3, 52, 8, 0, -58, 14, .85f, -2.4f},
            {.33f, -36, 18, 3, -48, 26, 0, 36, 26, .85f, 3.4f},
            {.48f, -42, 20, 3, -54, 31, 0, 44, 30, .85f, 3.9f},
            {.74f, -14, 7, 1, -20, 10, 0, 16, 16, .5f, 1},
            {1, 0, 0, 0, -6, 0, 0, 0, 10, 0, 0}};
    private static final float[][] SPIN = {                           // the torso yaw of the turn itself is added in apply
            {0, 0, 0, 0, -20, 10, 0, 0, 10, 0, 0},
            {.14f, 16, 0, 0, -84, 66, -60, -30, 40, .9f, 0},
            {.38f, 0, 5, 0, -86, 58, -96, -12, 74, .95f, .6f},
            {.62f, -10, 6, 0, -82, 34, -100, -8, 66, .9f, .6f},
            {.80f, -8, 3, 0, -48, 8, -60, 4, 30, .5f, .3f},
            {1, 0, 0, 0, -14, 0, 0, 0, 10, 0, 0}};
    private static final float[][] HEAVY = {                          // both hands on the handle
            {0, 0, 0, 0, -40, 0, 0, 0, 0, 0, 0},
            {.09f, 14, -8, -3, -104, 2, 6, 0, 0, 1, .3f},
            {.21f, 32, -18, -8, -170, 6, 14, 0, 0, 1, .4f},
            {.36f, 2, 12, 0, -106, -16, -10, 0, 0, 1, 1},
            {.51f, -34, 38, 9, -44, -30, -34, 0, 0, 1, 1.6f},
            {.76f, -20, 19, 4, -36, -20, -18, 0, 0, .8f, .8f},
            {1, 0, 0, 0, -14, 0, 0, 0, 0, 0, 0}};
    private static final float[][] JAB = {
            {0, 0, 0, 0, -30, 0, 0, 0, 10, 0, 0},
            {.10f, 14, 0, 0, -42, 10, -10, -46, -6, .7f, -1.6f},
            {.24f, -20, 6, 0, -80, 12, -34, -30, -4, .7f, 2.4f},
            {.36f, -14, 4, 0, -66, 9, -26, -34, -4, .7f, 1.2f},
            {.60f, -3, 1, 0, -34, 2, -8, -18, 4, .4f, 0},
            {1, 0, 0, 0, -10, 0, 0, 0, 10, 0, 0}};

    private static final float RAD = AnimRig.PI / 180;

    /** Changes {@code p} (the current pose of the whole body) to this moment of the swing; the mixer fades it in and out. */
    static void apply(AnimPose p, int style, AnimIn in) {
        float[][] k = switch (style) {
            case 1 -> (in.swings & 1) == 0 ? CUT_LEFT : CUT_RIGHT;
            case 2 -> CHOP;
            case 3 -> THRUST;
            case 4 -> SPIN;
            case 5 -> HEAVY;
            case 6 -> JAB;
            default -> null;
        };
        if (k == null) return;
        float t = AnimRig.sat(in.swing), s = in.swingLeft ? -1 : 1;
        int arm = in.swingLeft ? AnimPose.LEFT_ARM : AnimPose.RIGHT_ARM, other = in.swingLeft ? AnimPose.RIGHT_ARM : AnimPose.LEFT_ARM;

        // torso, turned about the hips; neck and shoulders go with it, the head keeps looking where the player looks
        float turn = style == 4 ? -360 * AnimRig.ease(t, .05f, .73f) : 0;
        Quaternionf body = p.turn[AnimPose.BODY], old = new Quaternionf(body);
        Vector3f hips = body.transform(new Vector3f(0, 12, 0)).add(p.at[AnimPose.BODY]);
        body.rotateY((key(k, 1, t) + turn) * s * RAD).rotateX(key(k, 2, t) * RAD).rotateZ(key(k, 3, t) * -s * RAD);
        Quaternionf by = new Quaternionf(body).mul(old.conjugate());
        for (int i : new int[]{AnimPose.BODY, AnimPose.HEAD, AnimPose.RIGHT_ARM, AnimPose.LEFT_ARM}) by.transform(p.at[i].sub(hips)).add(hips);
        by.normalize();
        p.turn[other].premul(by);
        if (style == 4) p.turn[AnimPose.HEAD].premul(new Quaternionf().rotationY(-360 * AnimRig.ease(t, .13f, .70f) * s * RAD));

        // the arm that swings, in the torso's space
        p.at[arm].add(body.transform(new Vector3f(0, 0, -key(k, 10, t))));
        p.length[arm] = 1;
        p.turn[arm].set(body).rotateY(key(k, 5, t) * s * RAD).rotateX(key(k, 4, t) * RAD).rotateY(key(k, 6, t) * s * RAD);

        // the other one: balance, or a second hand on the handle
        float w = key(k, 9, t);
        if (w <= 0) return;
        Quaternionf goal;
        if (style == 5) {
            Vector3f grip = p.turn[arm].transform(new Vector3f(.4f * s, 8.2f, -.4f)).add(p.at[arm]);
            p.at[other].add(body.transform(new Vector3f(0, 0, -1.6f * w)));
            Vector3f d = grip.sub(p.at[other]);
            p.length[other] += (Math.clamp(d.length() / AnimRig.HAND, .8f, 1.12f) - p.length[other]) * w;
            goal = along(d, body);
        } else goal = new Quaternionf(body).rotateZ(key(k, 8, t) * -s * RAD).rotateX(key(k, 7, t) * RAD);
        p.turn[other].slerp(goal, Math.min(1, w)).normalize();
    }

    /** An arm pointing along {@code d}, its width kept level with the torso: no sudden turn over when it points straight up. */
    private static Quaternionf along(Vector3f d, Quaternionf body) {
        Vector3f y = new Vector3f(d).normalize(), x = body.transform(new Vector3f(1, 0, 0));
        x.sub(new Vector3f(y).mul(x.dot(y)));
        if (x.lengthSquared() < 1e-4f) x.set(1, 0, 0);
        x.normalize();
        Vector3f z = new Vector3f(x).cross(y);
        return new Quaternionf().setFromNormalized(new org.joml.Matrix3f(x, y, z)).normalize();
    }

    /** Column {@code c} of a key table at time {@code t}: a smooth line through the keys that never goes past them. */
    static float key(float[][] k, int c, float t) {
        int n = k.length, i = 0;
        if (t <= k[0][0]) return k[0][c];
        if (t >= k[n - 1][0]) return k[n - 1][c];
        while (t > k[i + 1][0]) i++;
        float h = k[i + 1][0] - k[i][0], u = (t - k[i][0]) / h, a = k[i][c], b = k[i + 1][c];
        float m0 = slope(k, c, i) * h, m1 = slope(k, c, i + 1) * h, u2 = u * u, u3 = u2 * u;
        return (2 * u3 - 3 * u2 + 1) * a + (u3 - 2 * u2 + u) * m0 + (3 * u2 - 2 * u3) * b + (u3 - u2) * m1;
    }

    private static float slope(float[][] k, int c, int i) {
        if (i == 0 || i == k.length - 1) return 0;
        float h0 = k[i][0] - k[i - 1][0], h1 = k[i + 1][0] - k[i][0], d0 = (k[i][c] - k[i - 1][c]) / h0, d1 = (k[i + 1][c] - k[i][c]) / h1;
        if (d0 * d1 <= 0) return 0;
        float w0 = 2 * h1 + h0, w1 = h1 + 2 * h0;
        return (w0 + w1) / (w0 / d0 + w1 / d1);
    }
}
