package com.krovex.client.features.anim;

import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * The rig a style poses. Set the values, call {@link #torso()}, place the arms, then {@link #finish()} (the mixer does the
 * last one). The torso turns about the hips and takes neck and shoulders with it; feet are put somewhere and the legs reach
 * for them (there are no knees: a bent leg is a shorter one). Same idea as the emotes (EmotePoses.Rig).
 */
public final class AnimRig extends AnimPose {
    public static final float PI = (float) Math.PI, GROUND = 24, HAND = 9;

    /** Hips: sideways, down (+), front (-) to back (+), whole figure off the ground (+ = up); turn of the whole figure. */
    public float hipX, drop, hipZ, lift, spin;
    /** Whole-figure lean about the ground point under the middle (radians): forward is positive, to the right is positive. */
    public float leanForward, leanSide;
    /** Radians. Body pitch forward is positive; head angles are absolute (start from in.lookPitch / in.lookYaw). */
    public float bodyPitch, bodyYaw, bodyRoll, headPitch, headYaw, headRoll, shrug;
    /** right x, z, up; left x, z, up. */
    private final float[] foot = new float[6];
    private final boolean[] free = new boolean[2];
    private final Vector3f hips = new Vector3f();

    public void clear() {
        hipX = drop = hipZ = lift = spin = leanForward = leanSide = 0;
        bodyPitch = bodyYaw = bodyRoll = headPitch = headYaw = headRoll = shrug = 0;
        feet(2.1f, 0, 0, 2.1f, 0, 0);
        free[0] = free[1] = false;
        java.util.Arrays.fill(length, 1);
    }

    /** Both feet: distance out from the middle line, front (-) to back (+), and how far off the ground. */
    public void feet(float rightOut, float rightZ, float rightUp, float leftOut, float leftZ, float leftUp) {
        foot[0] = -rightOut; foot[1] = rightZ; foot[2] = rightUp;
        foot[3] = leftOut; foot[4] = leftZ; foot[5] = leftUp;
    }

    /** One foot (0 = right, 1 = left). */
    public void foot(int side, float out, float z, float up) {
        foot[side * 3] = side == 0 ? -out : out; foot[side * 3 + 1] = z; foot[side * 3 + 2] = up;
    }

    /** A leg in a direction seen from the torso instead of standing on a spot (air, water). len 1 = straight. */
    public void leg(int side, float x, float y, float z, float len) {
        free[side] = true;
        foot[side * 3] = x; foot[side * 3 + 1] = y; foot[side * 3 + 2] = z;
        length[RIGHT_LEG + side] = len;
    }

    /** Torso, neck and shoulders from the values set so far. Arms come after it. */
    public void torso() {
        hips.set(hipX, 12 + drop - lift, hipZ);
        Quaternionf q = turn[BODY].rotationZYX(bodyRoll, bodyYaw, bodyPitch);
        q.transform(at[BODY].set(0, -12, 0)).add(hips);
        at[HEAD].set(at[BODY]);
        turn[HEAD].rotationZYX(headRoll, headYaw, headPitch);
        q.transform(at[RIGHT_ARM].set(-5, -10 - shrug, 0)).add(hips);
        q.transform(at[LEFT_ARM].set(5, -10 - shrug, 0)).add(hips);
    }

    /** An arm in a direction seen from the torso: (0, 1, 0) hangs down, (0, 0, -1) points forward. */
    public void arm(int part, float x, float y, float z) {
        Vector3f d = turn[BODY].transform(new Vector3f(x, y, z));
        if (d.lengthSquared() < 1e-6f) d.set(0, 1, 0);
        d.normalize();
        turn[part].rotationTo(0, 1, 0, d.x, d.y, d.z);
    }

    /** An arm swinging like a pendulum: pitch (forward is NEGATIVE, like Minecraft) and out from the body (always positive). */
    public void swingArm(int part, float pitch, float out) {
        turn[part].set(turn[BODY]).rotateZ(part == RIGHT_ARM ? out : -out).rotateX(pitch);
    }

    /** Extra twist of an arm about its own length, after placing it (turns the held item). */
    public void twist(int part, float angle) { turn[part].rotateY(angle); }

    /** A hand on a spot in model space: the arm points there, a touch longer or shorter if needed. */
    public void hand(int part, Vector3f spot) {
        Vector3f d = new Vector3f(spot).sub(at[part]);
        length[part] = Math.clamp(d.length() / HAND, .84f, 1.12f);
        if (d.lengthSquared() < 1e-6f) d.set(0, 1, 0);
        d.normalize();
        turn[part].rotationTo(0, 1, 0, d.x, d.y, d.z);
    }

    /** A spot given on the head / on the torso (their own space), as model space. */
    public Vector3f onHead(float x, float y, float z) { return turn[HEAD].transform(new Vector3f(x, y, z)).add(at[HEAD]); }
    public Vector3f onBody(float x, float y, float z) { return turn[BODY].transform(new Vector3f(x, y, z)).add(at[BODY]); }

    /** Legs from the hips to the feet, then lean and turn of the whole figure. Called by the mixer after a style. */
    public void finish() {
        for (int i = 0; i < 2; i++) {
            int part = RIGHT_LEG + i;
            at[part].set(hips);
            Vector3f side = new Vector3f(i == 0 ? -1.9f : 1.9f, 0, 0);
            if (free[i]) turn[BODY].transform(side);
            at[part].add(side);
            Vector3f d = free[i] ? turn[BODY].transform(new Vector3f(foot[i * 3], foot[i * 3 + 1], foot[i * 3 + 2]))
                    : new Vector3f(foot[i * 3], GROUND - lift - foot[i * 3 + 2], foot[i * 3 + 1]).sub(at[part]);
            if (!free[i]) length[part] = Math.clamp(d.length() / 12, .62f, 1.1f);
            if (d.lengthSquared() < 1e-6f) d.set(0, 1, 0);
            d.normalize();
            turn[part].rotationTo(0, 1, 0, d.x, d.y, d.z);
        }
        if (leanForward != 0 || leanSide != 0) {
            Quaternionf q = new Quaternionf().rotationZYX(-leanSide, 0, leanForward);
            for (int i = 0; i < 6; i++) {
                at[i].y -= GROUND; q.transform(at[i]); at[i].y += GROUND;
                turn[i].premul(q);
            }
        }
        if (spin != 0) for (int i = 0; i < 6; i++) { at[i].rotateY(spin); turn[i].rotateLocalY(spin); }
    }

    // ------------------------------------------------------------------ small helpers for the styles

    public static float mix(float a, float b, float k) { return a + (b - a) * k; }
    public static float sin(float a) { return (float) Math.sin(a); }
    public static float cos(float a) { return (float) Math.cos(a); }
    public static float sat(float x) { return Math.clamp(x, 0f, 1f); }

    /** 0 to 1 between {@code from} and {@code to}, soft at both ends. */
    public static float ease(float t, float from, float to) {
        float k = sat((t - from) / (to - from));
        return k * k * k * (k * (k * 6 - 15) + 10);
    }

    /** A quick move that shoots a little past its end and settles: 0 before {@code from}, then to 1. */
    public static float snap(float t, float from, float speed) {
        float u = (t - from) * speed;
        return u <= 0 ? 0 : 1 - (float) Math.exp(-4.2f * u) * (cos(5.2f * u) + .8f * sin(5.2f * u));
    }

    /** A short dip around {@code at}: 0, 1 in the middle, 0. */
    public static float dip(float t, float at, float width) {
        float k = Math.abs(t - at) / width;
        return k >= 1 ? 0 : .5f + .5f * cos(k * PI);
    }
}
