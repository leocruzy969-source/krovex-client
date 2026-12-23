package com.krovex.client.features.anim;

import static com.krovex.client.features.anim.AnimPose.LEFT_ARM;
import static com.krovex.client.features.anim.AnimPose.RIGHT_ARM;
import static com.krovex.client.features.anim.AnimRig.cos;
import static com.krovex.client.features.anim.AnimRig.mix;
import static com.krovex.client.features.anim.AnimRig.sin;

/** Styles for slot IDLE. Saved by index: only ever append. */
public final class IdleAnims {
    private IdleAnims() {}

    public static final String[] NAMES = {"Vanilla", "Relaxed", "Confident", "Fighter", "Exhausted", "Swordsman", "Levitate"};

    static void pose(AnimRig r, int style, AnimIn in) {
        switch (style) {
            case 1 -> relaxed(r, in);
            case 2 -> confident(r, in);
            case 3 -> fighter(r, in);
            case 4 -> exhausted(r, in);
            case 5 -> swordsman(r, in);
            case 6 -> levitate(r, in);
            default -> r.torso();
        }
    }

    /** Rests on one side, moves over, rests on the other: -1..1, a sine with long stops. */
    private static float sway(float t) {
        float q = sin(t) * 2.6f;
        return q / (float) Math.sqrt(1 + q * q) * 1.07f;
    }

    /** Weight from one leg to the other, slow breathing, a look around now and then, arms that follow late. */
    private static void relaxed(AnimRig r, AnimIn in) {
        float t = in.time, side = sway(t * 1.05f), late = sway(t * 1.05f - .35f), breath = sin(t * 1.9f);
        r.hipX = 1.75f * side;
        r.drop = .45f - .15f * Math.abs(side);
        r.bodyRoll = -.075f * side;
        r.bodyYaw = .10f * late;
        r.bodyPitch = .015f + .018f * breath;
        r.shrug = .16f * breath;
        r.headYaw += .22f * sin(t * .53f) * sin(t * .31f + 1);
        r.headPitch += .03f + .02f * sin(t * 1.9f - .7f);
        r.headRoll = .07f * late;
        r.feet(2.8f, .5f, 0, 3, -1.8f, 0);
        r.torso();
        r.swingArm(RIGHT_ARM, -.10f + .06f * sin(t * 1.05f - .9f) + .02f * breath, .08f + .05f * late + .02f * breath);
        r.swingArm(LEFT_ARM, -.06f - .06f * sin(t * 1.05f - .9f) + .02f * breath, .08f - .05f * late + .02f * breath);
    }

    /** Chest out, wide on both feet, one hand on the hip, a slow nod. */
    private static void confident(AnimRig r, AnimIn in) {
        float t = in.time, breath = sin(t * 1.7f), slow = sin(t * .75f);
        r.hipX = -1.3f + .25f * slow;                                       // on the right leg, left foot out in front
        r.drop = .5f;
        r.bodyRoll = .085f + .012f * slow;
        r.bodyYaw = -.26f + .04f * slow;
        r.bodyPitch = -.12f - .02f * breath;
        r.shrug = .18f * breath;
        r.headPitch -= .07f - .05f * AnimRig.dip(t % 5.3f, 2.2f, .35f);
        r.headRoll = -.08f + .02f * sin(t * .75f - .6f);
        r.feet(2.8f, .8f, 0, 4.8f, -3.2f, 0);
        r.torso();
        r.swingArm(RIGHT_ARM, .06f + .03f * sin(t * .75f - .8f), .20f + .02f * breath);
        r.hand(LEFT_ARM, r.onBody(7.3f, 9.2f, -1.6f));
    }

    /** A boxer: side on, both fists up, light on the toes. */
    private static void fighter(AnimRig r, AnimIn in) {
        float t = in.time, b = t * 6.6f, hop = .5f - .5f * cos(b), late = .5f - .5f * cos(b - .8f), side = sin(t * 1.65f);
        r.hipX = .7f * side;
        r.hipZ = .3f + .35f * sin(t * 1.65f + 1.2f);
        r.drop = 1.9f - 1.1f * hop;
        r.bodyYaw = .42f + .05f * side;
        r.bodyPitch = .17f + .03f * late;
        r.bodyRoll = -.03f * side;
        r.shrug = .5f + .35f * late;
        r.headPitch += .06f;
        r.headRoll = .03f * side;
        r.feet(3.1f, 3.6f, .7f * hop, 2.9f, -3.6f, .35f * hop);
        r.torso();
        float w = .7f * late, c = sin(t * 2.2f);
        r.hand(RIGHT_ARM, r.onBody(-3.6f, 2.6f - w, -8.2f + .3f * c));
        r.hand(LEFT_ARM, r.onBody(3.2f, .9f - w, -9.4f - .4f * c));
    }

    /** Out of breath: bent over with a hand on the knee, the back heaves, the sword arm just hangs. */
    private static void exhausted(AnimRig r, AnimIn in) {
        float t = in.time, b = sin(t * 3.1f), late = sin(t * 3.1f - .8f), slow = sin(t * .8f);
        r.hipX = .7f + .3f * slow;
        r.hipZ = 2.6f;
        r.drop = 1.5f - .35f * b;
        r.bodyPitch = .80f - .075f * b;
        r.bodyRoll = -.05f + .02f * slow;
        r.bodyYaw = .08f;
        r.shrug = .55f * b;
        r.headPitch += .20f - .10f * late;
        r.headRoll = .05f * slow;
        r.feet(3.3f, .8f, 0, 3.3f, -2.2f, 0);
        r.torso();
        org.joml.Vector3f knee = new org.joml.Vector3f(3.4f, 17.2f, -3.6f);
        r.hand(LEFT_ARM, knee);
        r.swingArm(RIGHT_ARM, -r.bodyPitch - .05f + .06f * sin(t * 1.6f), .10f + .04f * late);
    }

    /** Sword arm ready low in front, the other hand behind for balance, knees soft. */
    private static void swordsman(AnimRig r, AnimIn in) {
        float t = in.time, b = sin(t * 1.8f), late = sin(t * 1.8f - .7f), slow = sin(t * .9f);
        r.hipZ = .4f * slow;
        r.hipX = -.3f;
        r.drop = 2.3f + .25f * b;
        r.bodyYaw = -.62f + .04f * slow;
        r.bodyPitch = .12f + .02f * b;
        r.bodyRoll = .02f * slow;
        r.headPitch += .03f;
        r.feet(2.4f, -4.4f, 0, 3.5f, 4.2f, 0);
        r.torso();
        r.arm(RIGHT_ARM, -.55f + .04f * slow, .88f + .07f * late, -.80f);
        r.arm(LEFT_ARM, .80f, .34f + .06f * late, .62f + .05f * slow);
    }

    /** Off the ground, drifting up and down, legs dangling, hands open at the sides. */
    private static void levitate(AnimRig r, AnimIn in) {
        float t = in.time, up = sin(t * 1.5f), late = sin(t * 1.5f - .9f), side = sin(t * .85f);
        r.lift = 5.2f + 1.4f * up;
        r.leanSide = .035f * side;
        r.bodyPitch = -.05f + .03f * late;
        r.bodyRoll = -.03f * side;
        r.bodyYaw = .05f * sin(t * .6f);
        r.shrug = -.25f * late;
        r.headPitch += .05f - .03f * late;
        r.headRoll = -.03f * side;
        r.leg(0, -.10f, 1, .14f + .07f * late, 1);
        r.leg(1, .06f, 1, -.16f + .06f * sin(t * 1.5f - 1.4f), .80f);       // one knee drawn up a little
        r.torso();
        float w = .07f * late, v = .08f * sin(t * 1.1f);
        r.arm(RIGHT_ARM, -.62f + w, 1, -.22f + v);
        r.arm(LEFT_ARM, .62f - w, 1, -.22f - v);
        r.twist(LEFT_ARM, mix(.5f, .7f, .5f + .5f * side));
    }
}
