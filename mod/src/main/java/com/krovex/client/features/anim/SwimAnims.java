package com.krovex.client.features.anim;

import org.joml.Quaternionf;
import org.joml.Vector3f;

import static com.krovex.client.features.anim.AnimPose.*;
import static com.krovex.client.features.anim.AnimRig.*;
import static com.krovex.client.features.anim.JumpAnims.*;

/**
 * Styles for slot SWIM. Saved by index: only ever append. Posed as if standing: when lying flat overhead is ahead, forward is
 * down into the water. Runs on time, not on steps: swimming straight up or down has no steps.
 */
public final class SwimAnims {
    private SwimAnims() {}

    public static final String[] NAMES = {"Vanilla", "Crawl", "Breaststroke", "Dolphin", "Diver"};

    static void pose(AnimRig r, int style, AnimIn in) {
        float sum = in.swim + in.tread, flat = sum <= 0 ? 1 : ease(in.swim / sum, .05f, .95f);
        float[] legs = {0, .05f, 1, 0, .05f, 1};                            // right forward, out, length; left the same
        if (flat > 0) swim(r, style, in, legs); else tread(r, style, in, legs);
        if (flat > 0 && flat < 1) {                                         // the short moment between floating and swimming
            AnimRig up = new AnimRig();
            float[] other = legs.clone();
            up.clear();
            up.headPitch = in.lookPitch;
            up.headYaw = in.lookYaw;
            tread(up, style, in, other);
            float w = 1 - flat;
            r.leanForward = mix(r.leanForward, up.leanForward, w);
            r.leanSide = mix(r.leanSide, up.leanSide, w);
            r.lift = mix(r.lift, up.lift, w);
            r.hipZ = mix(r.hipZ, up.hipZ, w);
            r.bodyPitch = mix(r.bodyPitch, up.bodyPitch, w);
            r.bodyYaw = mix(r.bodyYaw, up.bodyYaw, w);
            r.bodyRoll = mix(r.bodyRoll, up.bodyRoll, w);
            r.headPitch = mix(r.headPitch, up.headPitch, w);
            r.headYaw = mix(r.headYaw, up.headYaw, w);
            Quaternionf right = new Quaternionf(r.turn[RIGHT_ARM]), left = new Quaternionf(r.turn[LEFT_ARM]);
            r.torso();
            between(r, RIGHT_ARM, right, up.turn[RIGHT_ARM], w);
            between(r, LEFT_ARM, left, up.turn[LEFT_ARM], w);
            for (int i = 0; i < 6; i++) legs[i] = mix(legs[i], other[i], w);
        }
        for (int i = 0; i < 2; i++) JumpAnims.leg(r, i, legs[i * 3], legs[i * 3 + 1], legs[i * 3 + 2]);
    }

    /**
     * An arm on its way from one move to the other. The two may point opposite ways (and the crawl arm goes round and round), where
     * a plain slerp would jump to the other side: the direction is mixed by itself and passes on the outside of the body.
     */
    private static void between(AnimRig r, int part, Quaternionf a, Quaternionf b, float w) {
        Vector3f d = a.transform(new Vector3f(0, 1 - w, 0)).add(b.transform(new Vector3f(0, w, 0)));
        d.x += (part == RIGHT_ARM ? -3.6f : 3.6f) * w * (1 - w);
        d.normalize();
        Quaternionf q = r.turn[part].set(a).slerp(b, w).normalize();
        Vector3f is = q.transform(new Vector3f(0, 1, 0));
        if (is.dot(d) < -.5f) {                                             // turning one direction into its opposite is not exact: half a turn first
            Quaternionf half = Math.abs(d.z) < .7f ? new Quaternionf().rotationZ(PI) : new Quaternionf().rotationX(PI);
            q.premul(half);
            half.transform(is);
        }
        q.premul(new Quaternionf().rotationTo(is, d));
    }

    private static void leg(float[] legs, int side, float forward, float out, float len) {
        legs[side * 3] = forward; legs[side * 3 + 1] = out; legs[side * 3 + 2] = len;
    }

    private static void swim(AnimRig r, int style, AnimIn in, float[] legs) {
        float s = in.time;
        r.headPitch = mix(-.72f, r.headPitch, .15f);                        // looks ahead, like Minecraft does
        switch (style) {
            case 1 -> {                                                     // front crawl: long reaches, the body rolls into them, quick flutter kick
                float p = s * 6.2f, kick = s * 18.6f, roll = sin(p);
                r.bodyYaw = .42f * roll;
                r.bodyRoll = .05f * cos(p);
                r.headYaw += .15f * roll;
                r.torso();
                stroke(r, RIGHT_ARM, p);
                stroke(r, LEFT_ARM, p + PI);
                leg(legs, 0, .3f * sin(kick), .05f, 1);
                leg(legs, 1, -.3f * sin(kick), .05f, 1);
            }
            case 2 -> {                                                     // both arms sweep out and shoot forward, then the frog kick
                float p = (s * .86f) % 1, pull = hold(p, .02f, .34f, .36f, .56f), in2 = hold(p, .2f, .4f, .42f, .62f), knees = hold(p, .3f, .52f, .54f, .7f), snap = hold(p, .54f, .66f, .68f, .84f);
                r.bodyPitch = -.2f * in2 + .06f * snap;
                r.headPitch -= .16f * in2 - .2f * snap;
                r.torso();
                for (int i = 0; i < 2; i++) {
                    swing(r, RIGHT_ARM + i, -3.02f + .5f * pull + 1.15f * in2, .02f);
                    r.turn[RIGHT_ARM + i].premul(new Quaternionf().rotationAxis((i == 0 ? -1 : 1) * 1.25f * pull * (1 - .75f * in2), 0, 0, 1));
                    leg(legs, i, .95f * knees * (1 - snap) - .05f, .05f + .62f * knees + .5f * snap * (1 - knees), 1 - .28f * knees);
                }
            }
            case 3 -> {                                                     // hands locked ahead, a wave runs from the chest to the feet
                float p = s * 6.6f;
                r.hipZ = 1.8f * sin(p - 1.1f);
                r.bodyPitch = .24f * sin(p);
                r.headPitch += .12f * sin(p + .5f);
                r.torso();
                for (int i = 0; i < 2; i++) {
                    swing(r, RIGHT_ARM + i, -3.02f - .16f * sin(p + .7f), -.1f);
                    leg(legs, i, -.08f - .52f * sin(p - 1.9f), .01f, 1);
                }
            }
            case 4 -> {                                                     // like with fins: arms trail along the body, long slow kicks
                float p = s * 4.6f, k = sin(p);
                r.bodyYaw = .14f * k;
                r.bodyRoll = .04f * cos(p);
                r.torso();
                swing(r, RIGHT_ARM, .3f + .07f * sin(p - .8f), .2f);
                swing(r, LEFT_ARM, .3f - .07f * sin(p - .8f), .2f);
                leg(legs, 0, .62f * k, .07f, 1.03f);
                leg(legs, 1, -.62f * k, .07f, 1.03f);
            }
            default -> r.torso();
        }
    }

    /** Floating upright; leans a little into the way it goes. */
    private static void tread(AnimRig r, int style, AnimIn in, float[] legs) {
        float s = in.time, go = in.move * in.forward, side = in.move * in.strafe;
        switch (style) {
            case 1 -> {                                                     // dog paddle
                float p = s * 6.2f;
                about(r, .1f + .3f * go, 14);
                r.leanSide = .12f * side;
                r.lift += .7f * sin(p * .5f);
                r.bodyYaw = .12f * sin(p);
                r.headPitch -= .1f + .25f * go;
                r.torso();
                swing(r, RIGHT_ARM, -1.25f + .55f * sin(p), .18f + .16f * cos(p));
                swing(r, LEFT_ARM, -1.25f - .55f * sin(p), .18f - .16f * cos(p));
                leg(legs, 0, .1f - .5f * sin(p + .4f), .08f, .95f);
                leg(legs, 1, .1f + .5f * sin(p + .4f), .08f, .95f);
            }
            case 2 -> {                                                     // hands scull out and in, frog legs
                float p = s * 4.4f, out = .5f + .5f * sin(p), kick = .5f + .5f * sin(p - 1.2f);
                about(r, .08f + .28f * go, 14);
                r.leanSide = .12f * side;
                r.lift += 1.1f * sin(p - 2.2f);
                r.headPitch -= .06f + .22f * go;
                r.torso();
                for (int i = 0; i < 2; i++) {
                    r.arm(RIGHT_ARM + i, (i == 0 ? -1 : 1) * mix(.12f, 1.1f, out), .45f, mix(-1, -.55f, out));
                    leg(legs, i, .3f + .55f * (1 - kick), .12f + .5f * kick, .78f + .2f * kick);
                }
            }
            case 3 -> {                                                     // stands on its tail: arms at the sides, a wave through the body
                float p = s * 5.6f;
                about(r, .05f + .26f * go + .05f * sin(p), 14);
                r.leanSide = .12f * side;
                r.lift += .9f * sin(p * 2 + 1);
                r.hipZ += 1.5f * sin(p - 1.1f);
                r.bodyPitch = .15f * sin(p);
                r.headPitch -= .04f + .2f * go;
                r.torso();
                for (int i = 0; i < 2; i++) {
                    swing(r, RIGHT_ARM + i, .12f + .22f * sin(p - 1), .42f + .14f * sin(p - .5f));
                    leg(legs, i, .02f - .42f * sin(p - 1.9f), .01f, 1);
                }
            }
            case 4 -> {                                                     // hanging still like a scuba diver, arms wide, slow fins
                float p = s * 2.6f, k = sin(p), b = sin(s * 1.5f);
                about(r, .12f + .3f * go, 14);
                r.leanSide = .06f * b + .12f * side;
                r.lift += .9f * b;
                r.headPitch -= .08f + .24f * go;
                r.torso();
                swing(r, RIGHT_ARM, -.35f + .14f * sin(p + 1), 1.1f + .14f * sin(p));
                swing(r, LEFT_ARM, -.35f - .14f * sin(p + 1), 1.1f + .14f * sin(p + .6f));
                leg(legs, 0, .16f + .4f * k, .1f, 1.02f);
                leg(legs, 1, .16f - .4f * k, .1f, 1.02f);
            }
            default -> r.torso();
        }
    }

    /** One arm of the crawl: reaches ahead, pulls down under the body to the hip, comes back over the water. */
    private static void stroke(AnimRig r, int part, float p) {
        float a = (p - .35f * sin(p)) % (2 * PI);
        r.swingArm(part, -PI + a, .12f * cos(-PI + a) + .3f * Math.max(0, -sin(a)));
    }
}
