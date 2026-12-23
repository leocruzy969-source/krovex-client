package com.krovex.client.features.anim;

import static com.krovex.client.features.anim.AnimPose.LEFT_ARM;
import static com.krovex.client.features.anim.AnimPose.RIGHT_ARM;
import static com.krovex.client.features.anim.AnimRig.PI;
import static com.krovex.client.features.anim.AnimRig.cos;
import static com.krovex.client.features.anim.AnimRig.mix;
import static com.krovex.client.features.anim.AnimRig.sin;

/** Styles for slot WALK. Saved by index: only ever append. Also holds the footwork the run and sneak styles share. */
public final class WalkAnims {
    private WalkAnims() {}

    public static final String[] NAMES = {"Vanilla", "Natural", "Swagger", "March", "Ninja", "Bouncy", "Heavy", "Zombie"};

    static void pose(AnimRig r, int style, AnimIn in) {
        switch (style) {
            case 1 -> natural(r, in);
            case 2 -> swagger(r, in);
            case 3 -> march(r, in);
            case 4 -> ninja(r, in);
            case 5 -> bouncy(r, in);
            case 6 -> heavy(r, in);
            case 7 -> zombie(r, in);
            default -> r.torso();
        }
    }

    // ------------------------------------------------------------------ footwork

    /** The whole figure turns a little toward where it goes sideways (walking back: away from it); the head stays on the look. */
    static void face(AnimRig r, AnimIn in, float most) {
        r.spin = most * in.strafe * mix(-1, 1, AnimRig.ease(in.forward, -.5f, -.05f));
        r.headYaw -= r.spin;
    }

    /** How much of the way goes to the figure's own front: 1 forward, -1 back, a part of it sideways. Call after face(). */
    static float ahead(AnimRig r, AnimIn in) { return in.forward * cos(r.spin) + in.strafe * sin(r.spin); }

    /** One foot along the way, -1 (toe-off) to 1 (touch-down): on the ground it goes back at an even speed, then swings through. */
    static float along(float u, float duty) {
        if (u < duty) return 1 - 2 * u / duty;
        float w = (u - duty) / (1 - duty), m = -1.7f * (1 - duty) / duty, w2 = w * w, w3 = w2 * w;
        return -(2 * w3 - 3 * w2 + 1) + (w3 - 2 * w2 + w) * m + (3 * w2 - 2 * w3) + (w3 - w2) * m;
    }

    /** How far that foot is off the ground, 0..1; {@code early} below 1 = highest soon after toe-off, above 1 = late (knee drive). */
    static float raised(float u, float duty, float early) {
        if (u <= duty) return 0;
        float k = sin(PI * (float) Math.pow((u - duty) / (1 - duty), early));
        return k * k;
    }

    /** 0..1 since this foot (0 = right, 1 = left) touched down. */
    static float beat(int side, float stride) {
        float u = stride / (2 * PI) - .25f + .5f * side;
        return u - (float) Math.floor(u);
    }

    /** One foot of the walk cycle. {@code reach} = half the length of the step, {@code high} = how far it is picked up. */
    static void step(AnimRig r, AnimIn in, int side, float duty, float reach, float high, float early, float out, float z) {
        step(r, in, side, in.stride, duty, reach, high, early, out, z);
    }

    static void step(AnimRig r, AnimIn in, int side, float stride, float duty, float reach, float high, float early, float out, float z) {
        float u = beat(side, stride), go = along(u, duty) * reach, c = cos(r.spin), s = sin(r.spin);
        float dx = -in.strafe * c + in.forward * s, dz = -in.strafe * s - in.forward * c;
        go *= 1 - .4f * dx * dx;                                            // sideways steps are shorter
        float x = out + (side == 0 ? -1 : 1) * go * dx, over = x - .9f;     // sideways steps close up, but the legs never cross
        x = mix(x, .5f * (x + .9f + (float) Math.sqrt(over * over + 1)), Math.min(1, Math.abs(dx) * 2));
        r.foot(side, x, z + go * dz, high * raised(u, duty, early));
    }

    static void steps(AnimRig r, AnimIn in, float duty, float reach, float high, float early, float out) {
        step(r, in, 0, duty, reach, high, early, out, 0);
        step(r, in, 1, duty, reach, high, early, out, 0);
    }

    /** A soft thump just after each foot lands, 0..1. */
    static float thump(float stride) {
        float u = beat(0, stride) * 2;
        u -= (float) Math.floor(u);
        float k = u < .22f ? u / .22f : 1 - (u - .22f) / .78f;
        return k * k * (3 - 2 * k);
    }

    // ------------------------------------------------------------------ the styles

    /** An easy, real walk: heel to toe, hips over the standing leg, shoulders against the hips, loose arms. */
    private static void natural(AnimRig r, AnimIn in) {
        float s = in.stride;
        face(r, in, .6f);
        float a = ahead(r, in);
        r.hipX = .75f * cos(s);
        r.drop = .75f - .55f * cos(2 * s - .2f);
        r.bodyRoll = -.035f * cos(s - .15f);
        r.bodyYaw = .13f * a * sin(s - .15f);
        r.bodyPitch = .035f + .045f * a + .02f * sin(2 * s);
        r.headYaw -= .02f * sin(s - .5f);
        r.headPitch += .025f * sin(2 * s - .8f);
        r.headRoll = .025f * cos(s - .5f);
        steps(r, in, .46f, 8.6f, 2.4f, .8f, 2);
        r.torso();
        float right = sin(s - .3f), left = -right;
        r.swingArm(RIGHT_ARM, a * (.46f * right - .08f) - .06f, .07f + .03f * cos(2 * s));
        r.swingArm(LEFT_ARM, a * (.54f * left - .10f) - .06f, .07f + .03f * cos(2 * s));
    }

    /** Big shoulders, chin up, every step rolls from side to side, the arms hang wide and late. */
    private static void swagger(AnimRig r, AnimIn in) {
        float s = in.stride;
        face(r, in, .5f);
        float a = ahead(r, in);
        r.hipX = 1.7f * cos(s);
        r.hipZ = -.5f * a;
        r.drop = 1.1f - .75f * cos(2 * s - .3f);
        r.bodyRoll = .15f * cos(s - .5f);
        r.bodyYaw = .30f * a * sin(s - .35f);
        r.bodyPitch = -.10f + .03f * sin(2 * s - .4f);
        r.headPitch -= .07f - .03f * sin(2 * s - 1.1f);
        r.headRoll = .09f * cos(s - 1.1f);
        r.headYaw += .05f * sin(s - 1);
        steps(r, in, .47f, 8.2f, 1.9f, .85f, 3.1f);
        r.torso();
        float right = sin(s - .75f);
        r.swingArm(RIGHT_ARM, .34f * a * right + .08f, .34f + .08f * cos(s - .9f));
        r.swingArm(LEFT_ARM, -.52f * a * right + .04f, .38f - .10f * cos(s - .9f));
    }

    /** On parade: straight back, high knees, stiff arms up to the shoulder, every move stops sharp. */
    private static void march(AnimRig r, AnimIn in) {
        float s = in.stride;
        face(r, in, .35f);
        float a = ahead(r, in), q = sin(s - .1f), sharp = 1.12f * q / (float) Math.sqrt(q * q + .34f);
        r.drop = .25f + .55f * thump(s);
        r.hipX = .35f * cos(s);
        r.bodyPitch = -.05f;
        r.bodyYaw = .05f * a * sharp;
        r.shrug = .3f;
        r.headPitch -= .05f;
        steps(r, in, .45f, 6.6f, 6.2f, 1.15f, 2);
        r.torso();
        float go = a >= 0 ? a : .55f * a, side = 1 - Math.min(1, Math.abs(a) * 1.4f);
        r.swingArm(RIGHT_ARM, go * (sharp > 0 ? .62f * sharp : .98f * sharp) + .3f * side * sharp, .05f);
        r.swingArm(LEFT_ARM, go * (sharp < 0 ? -.62f * sharp : -1.22f * sharp) - .3f * side * sharp, .05f);
    }

    /** Low and silent: long flat steps, a still head, one hand feeling ahead, the blade kept behind. */
    private static void ninja(AnimRig r, AnimIn in) {
        float s = in.stride;
        face(r, in, .5f);
        float a = ahead(r, in);
        r.drop = 3.5f - .25f * cos(2 * s);
        r.hipX = .7f * cos(s);
        r.hipZ = 2.2f;
        r.bodyPitch = .58f + .02f * sin(2 * s - .4f);
        r.bodyYaw = .30f + .10f * a * sin(s - .3f);
        r.bodyRoll = -.03f * cos(s);
        r.headPitch += .04f;
        steps(r, in, .47f, 9.6f, 1.5f, .9f, 2.7f);
        r.torso();
        float w = sin(s - .5f);
        r.arm(LEFT_ARM, -.22f + .05f * w, -.12f + .06f * cos(2 * s), -1);
        r.arm(RIGHT_ARM, -.50f, .85f + .08f * w, .62f + .10f * w);
    }

    /** A spring in every step: up on the toes, arms flapping, the head bobbing after. */
    private static void bouncy(AnimRig r, AnimIn in) {
        float s = in.stride, up = .5f - .5f * cos(2 * s - .3f * PI + PI), late = .5f - .5f * cos(2 * s - .3f * PI + PI - .9f);
        face(r, in, .5f);
        float a = ahead(r, in);
        r.lift = 2.3f * up;
        r.drop = 1.5f * (1 - up) - .3f;
        r.hipX = .5f * cos(s);
        r.bodyRoll = -.07f * cos(s - .3f);
        r.bodyYaw = .16f * a * sin(s - .2f);
        r.bodyPitch = -.02f + .09f * (1 - late);
        r.shrug = .9f * (late - .4f);
        r.headPitch += .10f * (.5f - late);
        r.headRoll = .11f * cos(s - .5f);
        steps(r, in, .42f, 8, 3.6f, .9f, 2.1f);
        r.torso();
        float w = sin(s - .35f), flap = .14f + .42f * late;
        r.swingArm(RIGHT_ARM, a * (.72f * w - .12f), flap);
        r.swingArm(LEFT_ARM, a * (-.72f * w - .12f), flap);
    }

    /** A giant: wide stomping steps, the whole weight falls onto each foot, arms hang far out. */
    private static void heavy(AnimRig r, AnimIn in) {
        float s = in.stride, hit = thump(s), late = thump(s - .45f);
        face(r, in, .4f);
        float a = ahead(r, in);
        r.drop = 1.5f + 1.7f * hit;
        r.hipX = 1.9f * cos(s - .2f);
        r.bodyRoll = -.13f * cos(s - .35f);
        r.bodyYaw = .15f * a * sin(s - .3f);
        r.bodyPitch = .25f + .09f * late;
        r.shrug = -.7f * late;
        r.headPitch += .05f + .07f * late;
        r.headRoll = .06f * cos(s - .7f);
        steps(r, in, .48f, 7, 4, 1, 4);
        r.torso();
        float w = sin(s - .6f);
        r.swingArm(RIGHT_ARM, .30f * a * w - .34f, .52f - .12f * late);
        r.swingArm(LEFT_ARM, -.30f * a * w - .34f, .52f - .12f * late);
    }

    /** Arms out, head hanging to one side, one leg good and one leg dragging. */
    private static void zombie(AnimRig r, AnimIn in) {
        float s = in.stride, lurch = cos(s - .4f);
        face(r, in, .3f);
        float a = ahead(r, in);
        r.drop = 1.1f + .8f * (.5f - .5f * lurch);
        r.hipX = .3f + 1.2f * cos(s);
        r.bodyRoll = -.05f - .12f * lurch;
        r.bodyYaw = .10f + .14f * sin(s - .3f);
        r.bodyPitch = .17f + .06f * sin(s - 1);
        r.headRoll = .24f + .07f * cos(s - 1.1f);
        r.headPitch += .05f + .05f * sin(s - 1.3f);
        step(r, in, 1, .44f, 8.2f, 2.8f, .9f, 2.4f, 0);
        step(r, in, 0, .52f, 5.6f, .5f, 1, 3, 1.8f * a);                    // the bad leg stays behind and scrapes along
        r.torso();
        float w = sin(s - .8f), v = sin(2 * s - .5f);
        r.arm(RIGHT_ARM, .05f + .06f * w, .20f + .08f * v, -1);
        r.arm(LEFT_ARM, -.12f + .06f * w, -.06f - .10f * v + .05f * w, -1);
        r.twist(LEFT_ARM, .25f);
    }
}
