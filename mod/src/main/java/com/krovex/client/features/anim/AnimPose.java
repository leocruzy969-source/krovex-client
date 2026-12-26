package com.krovex.client.features.anim;

import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Where the six parts of a player model are: origin, rotation and length. Model space in pixels: -x = the player's right,
 * -z = forward, y DOWN (neck 0, hips 12, ground 24). Only maths, no game classes, so it can be drawn outside the game.
 */
public class AnimPose {
    public static final int BODY = 0, HEAD = 1, RIGHT_ARM = 2, LEFT_ARM = 3, RIGHT_LEG = 4, LEFT_LEG = 5;

    public final Vector3f[] at = new Vector3f[6];
    public final Quaternionf[] turn = new Quaternionf[6];
    public final float[] length = new float[6];

    public AnimPose() { for (int i = 0; i < 6; i++) { at[i] = new Vector3f(); turn[i] = new Quaternionf(); length[i] = 1; } }

    public final void set(AnimPose o) {
        for (int i = 0; i < 6; i++) { at[i].set(o.at[i]); turn[i].set(o.turn[i]); length[i] = o.length[i]; }
    }

    /** Left and right swapped. */
    public final void mirror() {
        for (int i = 0; i < 6; i++) { at[i].x = -at[i].x; Quaternionf q = turn[i]; q.set(q.x, -q.y, -q.z, q.w); }
        for (int i = RIGHT_ARM; i <= RIGHT_LEG; i += 2) {
            Vector3f a = at[i]; at[i] = at[i + 1]; at[i + 1] = a;
            Quaternionf t = turn[i]; turn[i] = turn[i + 1]; turn[i + 1] = t;
            float l = length[i]; length[i] = length[i + 1]; length[i + 1] = l;
        }
    }

    /** All parts from here toward {@code o} by {@code w} (0 = stay, 1 = there). */
    public final void toward(AnimPose o, float w) { for (int i = 0; i < 6; i++) toward(i, o, w); }

    public final void toward(int i, AnimPose o, float w) {
        if (w <= 0) return;
        if (w > 1) w = 1;
        at[i].lerp(o.at[i], w);
        turn[i].slerp(o.turn[i], w).normalize();
        length[i] += (o.length[i] - length[i]) * w;
    }
}
