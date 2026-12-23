package com.krovex.client.features.anim;

import static com.krovex.client.features.anim.AnimPose.LEFT_ARM;
import static com.krovex.client.features.anim.AnimPose.RIGHT_ARM;
import static com.krovex.client.features.anim.AnimRig.PI;
import static com.krovex.client.features.anim.AnimRig.cos;
import static com.krovex.client.features.anim.AnimRig.mix;
import static com.krovex.client.features.anim.AnimRig.sin;
import static com.krovex.client.features.anim.WalkAnims.along;
import static com.krovex.client.features.anim.WalkAnims.beat;
import static com.krovex.client.features.anim.WalkAnims.face;
import static com.krovex.client.features.anim.WalkAnims.raised;
import static com.krovex.client.features.anim.WalkAnims.step;

/** Styles for slot SNEAK. Saved by index: only ever append. All of them keep the head as low as Minecraft's own sneaking. */
public final class SneakAnims {
    private SneakAnims() {}

    public static final String[] NAMES = {"Vanilla", "Tactical", "Prowl", "Duck", "Shadow"};

    static void pose(AnimRig r, int style, AnimIn in) {
        float go = AnimRig.sat(in.move * 3.2f);                              // 0 = still, 1 = creeping along
        switch (style) {
            case 1 -> tactical(r, in, go);
            case 2 -> prowl(r, in, go);
            case 3 -> duck(r, in, go);
            case 4 -> shadow(r, in, go);
            default -> r.torso();
        }
    }

    /** A foot that stands on (stillOut, stillZ) and takes steps from there once moving. */
    private static void creep(AnimRig r, AnimIn in, float go, int side, float reach, float high, float out, float z, float stillOut, float stillZ) {
        step(r, in, side, .54f, reach * go, high * go, .9f, mix(stillOut, out, go), mix(stillZ, z, go));
    }

    /** Knees bent, shoulders square and low, both hands ready in front. */
    private static void tactical(AnimRig r, AnimIn in, float go) {
        float s = in.stride, breath = sin(in.time * 1.9f);
        face(r, in, .4f);
        r.drop = 4.4f - .3f * go * cos(2 * s) + .12f * breath;
        r.hipX = .7f * go * cos(s);
        r.hipZ = 3;
        r.bodyPitch = .66f + .02f * breath;
        r.bodyYaw = .22f + .07f * go * sin(s - .2f);
        r.bodyRoll = -.03f * go * cos(s);
        creep(r, in, go, 0, 6, 1.8f, 3, 1.5f, 3.4f, 4.6f);
        creep(r, in, go, 1, 6, 1.8f, 3, 1.5f, 3.2f, -2.4f);
        r.torso();
        float w = .4f * go * sin(2 * s - .6f) + .25f * breath;
        r.hand(RIGHT_ARM, r.onBody(-3.4f, 5.6f + w, -8));
        r.hand(LEFT_ARM, r.onBody(2.4f, 4.4f + w, -9));
    }

    /** Down on the hands like a big cat, back flat, one hand after the other. */
    private static void prowl(AnimRig r, AnimIn in, float go) {
        float s = in.stride, breath = sin(in.time * 1.7f);
        face(r, in, .3f);
        r.drop = 4.3f + .15f * breath;
        r.hipX = .7f * go * cos(s);
        r.hipZ = 6.2f;
        r.bodyPitch = 1.22f + .015f * breath;
        r.bodyRoll = .09f * go * cos(s - .3f);
        r.bodyYaw = .09f * go * sin(s - .3f);
        r.headRoll = -.04f * go * cos(s - .8f);
        creep(r, in, go, 0, 5, 1.6f, 3, 7.6f, 3.2f, 8.6f);
        creep(r, in, go, 1, 5, 1.6f, 3, 7.6f, 3.2f, 5.6f);
        r.torso();
        paw(r, in, go, RIGHT_ARM, s + PI);
        paw(r, in, go, LEFT_ARM, s);
    }

    private static void paw(AnimRig r, AnimIn in, float go, int arm, float stride) {
        int side = arm - RIGHT_ARM;
        float u = beat(side, stride - .35f), way = along(u, .56f) * 4.2f * go, still = (1 - go) * (side == 0 ? -1.2f : 1.4f);
        float x = side == 0 ? -4.6f : 4.6f;
        r.hand(arm, new org.joml.Vector3f(x - .5f * way * in.strafe, 22.6f - 2.6f * go * raised(u, .56f, 1), -6.4f + still - way * in.forward));
    }

    /** Squatting with the feet turned out, elbows as little wings, waddling from side to side. */
    private static void duck(AnimRig r, AnimIn in, float go) {
        float s = in.stride, idle = in.time * 2.1f, w = mix(.35f * sin(idle), cos(s), go), late = mix(.35f * sin(idle - .5f), cos(s - .5f), go);
        face(r, in, .3f);
        r.drop = 5.1f + .25f * go * cos(2 * s);
        r.hipZ = 2.6f;
        r.hipX = 1.5f * w;
        r.bodyPitch = .56f;
        r.bodyRoll = .17f * w;
        r.bodyYaw = .12f * go * sin(s - .3f);
        r.headRoll = -.10f * late;
        r.headPitch += .05f * go * sin(2 * s - .6f);
        creep(r, in, go, 0, 4.6f, 1.9f, 4.4f, .6f, 4.6f, .8f);
        creep(r, in, go, 1, 4.6f, 1.9f, 4.4f, .6f, 4.6f, .8f);
        r.torso();
        float flap = .10f * sin(mix(idle, 2 * s, go));
        r.arm(RIGHT_ARM, -.80f, .95f + .16f * late + flap, .55f);
        r.arm(LEFT_ARM, .80f, .95f - .16f * late + flap, .55f);
    }

    /** Turned sideways behind a raised arm that hides the face, the blade out of sight behind. */
    private static void shadow(AnimRig r, AnimIn in, float go) {
        float s = in.stride, breath = sin(in.time * 1.5f);
        face(r, in, .3f);
        r.drop = 4.3f - .2f * go * cos(2 * s) + .15f * breath;
        r.hipX = .5f * go * cos(s);
        r.hipZ = 2.8f;
        r.bodyPitch = .64f + .015f * breath;
        r.bodyYaw = .72f + .05f * go * sin(s - .2f);
        r.headPitch += .04f;
        creep(r, in, go, 0, 6, 1.3f, 2.8f, 2.2f, 3.2f, 5.6f);
        creep(r, in, go, 1, 6, 1.3f, 2.8f, .4f, 2.6f, -3);
        r.torso();
        r.hand(LEFT_ARM, r.onHead(-2.6f, -2.3f + .2f * breath, -6.8f));
        r.arm(RIGHT_ARM, -.50f, .85f + .05f * breath, .70f + .06f * go * sin(s - .5f));
    }
}
