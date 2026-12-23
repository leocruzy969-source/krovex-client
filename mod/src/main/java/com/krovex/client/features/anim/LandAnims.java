package com.krovex.client.features.anim;

import static com.krovex.client.features.anim.AnimPose.*;
import static com.krovex.client.features.anim.AnimRig.*;
import static com.krovex.client.features.anim.JumpAnims.*;

/**
 * Styles for slot LAND. Saved by index: only ever append. A normal jump (landHard 0.2) only gives a little in 0.35 s, a deep fall
 * uses the whole move, up to about 0.85 s. The mixer brings the next pose back in at the end.
 */
public final class LandAnims {
    private LandAnims() {}

    public static final String[] NAMES = {"Vanilla", "Soft knees", "Superhero", "Roll through", "Heavy stomp"};

    static void pose(AnimRig r, int style, AnimIn in) {
        float t = in.landTime, h = in.landHard, big = ease(h, .3f, .72f), slow = 1 + 1.1f * h;
        switch (style) {
            case 1 -> {                                                     // hips sink, chest follows, arms float up and come down last
                float a = .5f + .5f * sat(h * 1.4f), k = hold(t, 0, .13f, .09f * slow, .46f * slow) * a, late = hold(t, .03f, .19f, .14f * slow, .52f * slow) * a;
                r.drop = 4.3f * k;
                r.hipZ = 1.8f * k;
                r.bodyPitch = .5f * k;
                r.headPitch += .12f * k;
                r.feet(2.5f + .6f * k, -.4f - .6f * k, 0, 2.5f + .6f * k, .4f - .6f * k, 0);
                r.torso();
                for (int i = 0; i < 2; i++) swing(r, RIGHT_ARM + i, -.1f - .55f * late, .12f + .75f * late);
            }
            case 2 -> {                                                     // hard: down on one fist, the other arm swept up behind. Light: one knee gives
                float k = hold(t, 0, .1f, .22f * slow, .46f * slow), d = k * (.42f + .58f * big), s = k * big;
                r.drop = 4.6f * d;
                r.hipZ = 1.2f * d + 1.6f * s;
                r.bodyPitch = .3f * d + .92f * s;
                r.bodyYaw = -.26f * d;
                r.bodyRoll = .1f * s;
                r.headPitch += .1f * d - .1f * s;
                r.feet(2.3f + 2.4f * d, 1 + 6.6f * d, 0, 2.3f + 1.4f * d, -3.6f * d, 0);
                r.torso();
                swing(r, RIGHT_ARM, .1f + .55f * d + .75f * s, .15f + .5f * d);
                swing(r, LEFT_ARM, -.35f * d, .1f + .2f * d);
                reach(r, LEFT_ARM, r.onBody(0, 0, 0).set(3.4f, 23.4f, -8.6f), s);
            }
            case 3 -> {                                                     // folds up over one shoulder and rolls through to standing
                float a = .4f + .6f * big, k = hold(t, 0, .13f, .17f * slow, .38f * slow) * a, over = hold(t, .05f, .22f * slow, .24f * slow, .48f * slow) * a;
                r.drop = 4.6f * k;
                r.hipZ = 3.4f * k - 6.5f * dip(t, .3f * slow, .22f * slow) * a * big;
                r.bodyPitch = 1.5f * over;
                r.bodyRoll = .3f * over;
                r.bodyYaw = .42f * over;
                r.headPitch += .95f * over;
                r.headRoll = .2f * over;
                r.feet(2.4f + .6f * k, 1.6f * k, 0, 2.4f + .6f * k, -3.2f * k, 0);
                r.torso();
                swing(r, RIGHT_ARM, -.15f + .35f * over, .12f + .25f * k);
                swing(r, LEFT_ARM, -.15f - 1.75f * over, .12f + .1f * k);
            }
            case 4 -> {                                                     // both feet slam down wide, the body shakes, arms brace
                float a = .55f + .45f * big, k = hold(t, 0, .07f, .17f * slow, .45f * slow) * a, rest = Math.max(0, t - .06f);
                float shake = (float) Math.exp(-9 * rest) * sin(58 * rest) * a * sat(rest * 40);
                r.drop = 5.2f * k + 1.1f * shake;
                r.hipZ = .4f * k;
                r.hipX = .35f * shake;
                r.bodyPitch = -.1f * k + .1f * shake;
                r.bodyRoll = .05f * shake;
                r.headPitch += .3f * k + .1f * shake;
                r.shrug = 1.3f * k;
                r.feet(2.3f + 5 * k, .8f * k, 0, 2.3f + 5 * k, -.8f * k, 0);
                r.torso();
                for (int i = 0; i < 2; i++) swing(r, RIGHT_ARM + i, .3f * k + .16f * shake, .1f + 1.05f * k + .1f * shake);
            }
            default -> r.torso();
        }
    }
}
