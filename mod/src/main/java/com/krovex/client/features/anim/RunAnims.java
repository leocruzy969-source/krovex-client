package com.krovex.client.features.anim;

import static com.krovex.client.features.anim.AnimPose.LEFT_ARM;
import static com.krovex.client.features.anim.AnimPose.RIGHT_ARM;
import static com.krovex.client.features.anim.AnimRig.PI;
import static com.krovex.client.features.anim.AnimRig.cos;
import static com.krovex.client.features.anim.AnimRig.sin;
import static com.krovex.client.features.anim.WalkAnims.ahead;
import static com.krovex.client.features.anim.WalkAnims.face;
import static com.krovex.client.features.anim.WalkAnims.step;
import static com.krovex.client.features.anim.WalkAnims.steps;
import static com.krovex.client.features.anim.WalkAnims.thump;

/** Styles for slot RUN. Saved by index: only ever append. */
public final class RunAnims {
    private RunAnims() {}

    public static final String[] NAMES = {"Vanilla", "Sprinter", "Ninja", "Charge", "Skip", "Hero", "Panic"};

    static void pose(AnimRig r, int style, AnimIn in) {
        switch (style) {
            case 1 -> sprinter(r, in);
            case 2 -> ninja(r, in);
            case 3 -> charge(r, in);
            case 4 -> skip(r, in);
            case 5 -> hero(r, in);
            case 6 -> panic(r, in);
            default -> r.torso();
        }
    }

    /** 1 in the middle of the moment both feet are off the ground, 0 over the standing foot. */
    private static float flight(float s, float late) { return .5f + .5f * cos(2 * s - .84f * PI - late); }

    /** Track and field: lean in, heels kick up, short arms pump hard against the legs. */
    private static void sprinter(AnimRig r, AnimIn in) {
        float s = in.stride, fly = flight(s, 0), late = flight(s, .7f);
        face(r, in, .5f);
        float a = ahead(r, in);
        r.lift = 1.5f * fly;
        r.drop = 1.5f * (1 - fly);
        r.hipX = .4f * cos(s);
        r.bodyPitch = .30f + .04f * (1 - late);
        r.bodyYaw = .24f * a * sin(s - .1f);
        r.bodyRoll = -.03f * cos(s - .2f);
        r.headPitch += .03f * (1 - late);
        steps(r, in, .40f, 9.8f, 6.2f, .72f, 1.7f);
        r.torso();
        float w = sin(s - .2f);
        r.swingArm(RIGHT_ARM, a * (1.15f * w - .28f) - .1f, .10f);
        r.swingArm(LEFT_ARM, a * (-1.15f * w - .28f) - .1f, .10f);
        r.length[RIGHT_ARM] = r.length[LEFT_ARM] = .88f;
    }

    /** Body flat over the ground, both arms streaming straight back, quick flat steps. */
    private static void ninja(AnimRig r, AnimIn in) {
        float s = in.stride, fly = flight(s, 0);
        face(r, in, .5f);
        float a = ahead(r, in);
        r.lift = .5f * fly;
        r.drop = 2.3f - .5f * fly;
        r.hipZ = 3.2f;
        r.hipX = .3f * cos(s);
        r.bodyPitch = .80f + .02f * sin(2 * s);
        r.bodyYaw = .07f * a * sin(s);
        r.bodyRoll = -.05f * cos(s - .4f);
        r.headPitch += .05f;
        steps(r, in, .40f, 9.4f, 4.2f, .75f, 1.6f);
        r.torso();
        float w = .06f * sin(2 * s - .8f), v = .05f * sin(s - .9f);
        r.arm(RIGHT_ARM, -.36f + v, .42f + w, 1);
        r.arm(LEFT_ARM, .36f + v, .42f - w, 1);
    }

    /** Shoulder first, like a bull: heavy ground-shaking steps, one arm braced, the weapon dragged behind. */
    private static void charge(AnimRig r, AnimIn in) {
        float s = in.stride, hit = thump(s), late = thump(s - .5f);
        face(r, in, .35f);
        float a = ahead(r, in);
        r.drop = .9f + 1.8f * hit;
        r.hipX = 1.1f * cos(s - .1f);
        r.hipZ = 2;
        r.bodyPitch = .52f + .08f * late;
        r.bodyYaw = .62f + .10f * a * sin(s - .3f);
        r.bodyRoll = -.09f * cos(s - .3f);
        r.shrug = .6f - .6f * late;
        r.headPitch += .10f + .05f * late;
        r.headRoll = .05f * cos(s - .7f);
        steps(r, in, .42f, 8.6f, 5, .95f, 3.1f);
        r.torso();
        float w = sin(s - .5f);
        r.hand(LEFT_ARM, r.onBody(-1.6f, 2.9f + .5f * late, -7.4f));
        r.arm(RIGHT_ARM, -.60f, 1, .42f + .16f * w);
    }

    /** Light and happy: a hop on every step, knee up, arms swinging high. */
    private static void skip(AnimRig r, AnimIn in) {
        float s = in.stride, fly = flight(s, .25f), late = flight(s, 1.1f);
        face(r, in, .45f);
        float a = ahead(r, in);
        r.lift = 4 * fly;
        r.drop = 1.4f * (1 - fly) - .3f;
        r.hipX = .5f * cos(s);
        r.bodyPitch = -.02f + .10f * (1 - late);
        r.bodyYaw = .20f * a * sin(s - .2f);
        r.bodyRoll = -.10f * cos(s - .3f);
        r.shrug = .8f * late - .3f;
        r.headPitch -= .04f - .10f * (1 - late);
        r.headRoll = .12f * cos(s - .6f);
        steps(r, in, .38f, 7.4f, 6.4f, 1.25f, 2);
        r.torso();
        float w = sin(s - .3f), wide = .22f + .38f * late;
        r.swingArm(RIGHT_ARM, a * (1.25f * w - .35f), wide);
        r.swingArm(LEFT_ARM, a * (-1.25f * w - .35f), wide);
    }

    /** Long proud strides, chest open, the blade trailing low behind, the free arm driving. */
    private static void hero(AnimRig r, AnimIn in) {
        float s = in.stride, fly = flight(s, 0), late = flight(s, .8f);
        face(r, in, .5f);
        float a = ahead(r, in);
        r.lift = 2.6f * fly;
        r.drop = 1.9f * (1 - fly);
        r.hipX = .5f * cos(s);
        r.hipZ = -.6f;
        r.leanForward = .13f;
        r.bodyPitch = .04f + .05f * (1 - late);
        r.bodyYaw = -.26f + .13f * a * sin(s - .2f);
        r.bodyRoll = -.04f * cos(s - .3f);
        r.headPitch -= .11f - .03f * (1 - late);
        steps(r, in, .37f, 11, 4.4f, 1.05f, 1.8f);
        r.torso();
        float w = sin(s - .35f);
        r.arm(RIGHT_ARM, -.62f, .70f - .08f * late, .74f + .14f * w);
        r.swingArm(LEFT_ARM, a * (-.80f * w - .20f) - .05f, .20f);
        r.length[LEFT_ARM] = .92f;
    }

    /** Arms in the air, tiny frantic steps, the head all over the place. */
    private static void panic(AnimRig r, AnimIn in) {
        float s = in.stride, q = s * 2;
        face(r, in, .4f);
        float a = ahead(r, in);
        r.drop = 1.3f - .6f * cos(2 * q);
        r.hipX = .9f * cos(q);
        r.hipZ = -1.2f * a;
        r.bodyPitch = -.10f + .04f * sin(q);
        r.bodyRoll = -.10f * cos(q - .3f) + .06f * sin(s);
        r.bodyYaw = .14f * sin(q);
        r.shrug = 1;
        r.headPitch -= .08f;
        r.headYaw += .20f * sin(s - .4f);
        r.headRoll = .10f * cos(s);
        step(r, in, 0, q, .42f, 5, 3.6f, 1, 2.3f, 0);
        step(r, in, 1, q, .42f, 5, 3.6f, 1, 2.3f, 0);
        r.torso();
        float w = sin(q), v = cos(q - .4f);
        r.arm(RIGHT_ARM, -.62f + .30f * w, -1, -.10f + .38f * v);
        r.arm(LEFT_ARM, .62f + .30f * w, -1, -.10f - .38f * v);
    }
}
