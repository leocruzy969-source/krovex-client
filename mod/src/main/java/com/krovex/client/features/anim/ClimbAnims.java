package com.krovex.client.features.anim;

import org.joml.Vector3f;

import static com.krovex.client.features.anim.AnimPose.*;
import static com.krovex.client.features.anim.AnimRig.*;
import static com.krovex.client.features.anim.JumpAnims.*;

/**
 * Styles for slot CLIMB. Saved by index: only ever append. The ladder is about 8 pixels in front of the body. climbPhase starts
 * over at 2 PI, so only whole multiples of it are used.
 */
public final class ClimbAnims {
    private ClimbAnims() {}

    public static final String[] NAMES = {"Vanilla", "Hand over hand", "Quick", "Relaxed"};

    static void pose(AnimRig r, int style, AnimIn in) {
        float p = in.climbPhase, s = in.time, breath = sin(s * 1.8f);
        switch (style) {
            case 1 -> {                                                     // a hand reaches up, the other pulls; the opposite foot steps
                r.hipX = 1.1f * sin(p - .4f);
                r.hipZ = -.6f;
                r.lift = .5f * sin(2 * p);
                r.bodyYaw = .2f * sin(p);
                r.bodyRoll = -.12f * sin(p - .3f);
                r.bodyPitch = .06f + .02f * breath;
                r.headPitch -= .12f;
                r.torso();
                grip(r, 0, p, 6.2f, 4.2f, -8.2f, 2.2f);
                grip(r, 1, p + PI, 6.2f, 4.2f, -8.2f, 2.2f);
                step(r, 0, p + PI, 2.4f, 1.2f, 6.4f, -6.2f, 1.6f);
                step(r, 1, p, 2.4f, 1.2f, 6.4f, -6.2f, 1.6f);
            }
            case 2 -> {                                                     // low and close to the wall, short steps at twice the pace
                float q = 2 * p;
                r.drop = 1.6f;
                r.hipZ = 2.6f;
                r.hipX = .5f * sin(q);
                r.lift = .5f + .5f * sin(2 * q);
                r.bodyPitch = .42f + .03f * breath;
                r.bodyYaw = .14f * sin(q);
                r.headPitch -= .4f;
                r.torso();
                grip(r, 0, q, 5, 5.2f, -8.2f, 1.6f);
                grip(r, 1, q + PI, 5, 5.2f, -8.2f, 1.6f);
                step(r, 0, q + PI, 3.6f, 3, 7.4f, -5.4f, 1.4f);
                step(r, 1, q, 3.6f, 3, 7.4f, -5.4f, 1.4f);
            }
            case 3 -> {                                                     // hanging back on long arms, looking around, unhurried
                r.hipX = 1.5f * sin(p - .5f) + .3f * breath;
                r.hipZ = -1.2f;
                r.bodyPitch = -.24f + .03f * breath;
                r.bodyYaw = .3f * sin(p);
                r.bodyRoll = .1f * sin(p - .5f);
                r.headPitch += .12f;
                r.headYaw += .22f * sin(p - .8f);
                r.headRoll = .08f * sin(p - .6f);
                r.torso();
                grip(r, 0, p, 3.4f, 3.2f, -8.4f, 3.4f);
                grip(r, 1, p + PI, 3.4f, 3.2f, -8.4f, 3.4f);
                step(r, 0, p + PI, 2.8f, .6f, 4.6f, -6.6f, 2.4f);
                step(r, 1, p, 2.8f, .6f, 4.6f, -6.6f, 2.4f);
            }
            default -> r.torso();
        }
    }

    /** 0 = at the top, 1 = at the bottom: holds on for six tenths of the way (even speed down), then quickly up again. */
    private static float ride(float p) {
        float k = p / (2 * PI);
        k -= (float) Math.floor(k);
        return k < .6f ? k / .6f : 1 - ease(k, .6f, 1);
    }

    /** 0 while holding on, up to 1 while the hand or foot is on its way up. */
    private static float loose(float p) {
        float k = p / (2 * PI);
        k -= (float) Math.floor(k);
        return k < .6f ? 0 : sin((k - .6f) / .4f * PI);
    }

    /** A hand on the ladder between {@code top} above and {@code bottom} below the shoulder line, off it by {@code off} on the way up. */
    private static void grip(AnimRig r, int side, float p, float top, float bottom, float z, float off) {
        r.hand(RIGHT_ARM + side, new Vector3f(side == 0 ? -3.8f : 3.8f, 1 + mix(-top, bottom, ride(p)), z + off * loose(p)));
    }

    /** A foot on a rung, {@code low} to {@code high} pixels off the ground. */
    private static void step(AnimRig r, int side, float p, float out, float low, float high, float z, float off) {
        r.foot(side, out, z + off * loose(p), mix(high, low, ride(p)));
    }
}
