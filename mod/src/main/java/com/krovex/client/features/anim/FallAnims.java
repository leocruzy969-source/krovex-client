package com.krovex.client.features.anim;

import static com.krovex.client.features.anim.AnimPose.*;
import static com.krovex.client.features.anim.AnimRig.*;
import static com.krovex.client.features.anim.JumpAnims.*;

/**
 * Styles for slot FALL. Saved by index: only ever append. Also shown when stepping off a single block, so every style starts as
 * a small loose pose and only opens up when the fall gets longer.
 */
public final class FallAnims {
    private FallAnims() {}

    public static final String[] NAMES = {"Vanilla", "Windmill arms", "Skydiver", "Diver", "Calm glide", "Panic"};

    static void pose(AnimRig r, int style, AnimIn in) {
        float t = in.airTime, s = in.time;
        switch (style) {
            case 1 -> {                                                     // fighting for balance: arms in big circles, legs pedalling
                float b = in.jumped ? .72f : .12f, k = ease(t, b, b + .4f), spin = 11.5f * Math.max(0, t - b) * ease(t, b, b + .4f), leg = sin(spin * .9f);
                r.bodyPitch = mix(.06f, .12f + .1f * sin(spin), k);
                r.bodyRoll = .1f * k * sin(spin + .6f);
                r.bodyYaw = .1f * k * cos(spin);
                r.headPitch += .12f * k;
                r.torso();
                swing(r, RIGHT_ARM, -.3f - spin, .4f);
                swing(r, LEFT_ARM, -.3f - spin - PI * k, .4f);
                leg(r, 0, .1f + (.12f + .55f * leg) * k, .1f, 1 - .12f * k * Math.max(0, leg));
                leg(r, 1, .1f + (.12f - .55f * leg) * k, .1f, 1 - .12f * k * Math.max(0, -leg));
            }
            case 2 -> {                                                     // belly to the ground, arms and legs spread, riding the wind
                float k = ease(t, .12f, .4f), flat = ease(t, .25f, .8f), rock = sin(s * 2.1f), flap = sin(s * 9) * .05f;
                r.bodyPitch = mix(.08f, -.16f, flat);
                r.headPitch = mix(r.headPitch, r.headPitch * .5f - .75f, flat);
                about(r, 1.36f * flat + .06f * rock * flat, 13);
                r.leanSide = .1f * sin(s * 1.6f + 1) * flat;
                r.torso();
                for (int i = 0; i < 2; i++) {
                    float f = i == 0 ? flap : -flap;
                    swingArm(r, i, mix(-.25f, .28f, flat), mix(mix(.35f, .8f, k), 2.02f + .08f * rock, flat) + f * flat);
                    leg(r, i, mix(.12f, -.42f + 1.5f * f, flat), mix(.08f, .42f, k), 1 - .06f * flat);
                }
            }
            case 3 -> {                                                     // tips over slowly and goes down hands first, like off a cliff
                float k = ease(t, .1f, .42f), over = ease(t, .3f, 1.05f), kick = sin(s * 5) * .05f;
                r.bodyPitch = .06f + .16f * k * (1 - over) - .06f * over;
                r.headPitch = mix(r.headPitch, -.5f, over);
                about(r, 2.35f * over, 19);
                r.torso();
                for (int i = 0; i < 2; i++) {
                    swing(r, RIGHT_ARM + i, mix(-.3f, -2.96f, k), mix(.35f, .02f, k));
                    leg(r, i, mix(.1f, -.08f, k) + (i == 0 ? kick : -kick) * over, mix(.06f, .02f, k), 1);
                }
            }
            case 4 -> {                                                     // leaning into the air, arms as wings, feet together behind
                float k = ease(t, .1f, .55f), rock = sin(s * 1.7f), late = sin(s * 1.7f - .9f);
                r.bodyPitch = mix(.05f, .1f, k);
                about(r, .62f * k, 13);
                r.leanSide = .13f * rock * k;
                r.headPitch -= .42f * k;
                r.headRoll = -.07f * rock * k;
                r.torso();
                swingArm(r, 0, .3f * k, mix(.3f, 1.42f + .14f * late, k));
                swingArm(r, 1, .3f * k, mix(.3f, 1.42f - .14f * late, k));
                leg(r, 0, mix(.08f, -.3f + .05f * late, k), .03f, 1);
                leg(r, 1, mix(.08f, -.12f - .05f * late, k), .03f, .97f);
            }
            case 5 -> {                                                     // everything at once: arms up and waving, legs running on nothing
                float k = ease(t, .06f, .35f), a = s * 19, run = s * 15;
                r.bodyPitch = mix(.06f, -.1f, k);
                r.bodyRoll = .1f * k * sin(s * 7);
                r.bodyYaw = .16f * k * sin(run);
                r.headPitch += .1f * k;
                r.headYaw += .3f * k * sin(s * 11);
                r.headRoll = .1f * k * sin(s * 13);
                r.shrug = k;
                r.torso();
                swing(r, RIGHT_ARM, mix(-.35f, -2.4f + .4f * sin(a), k), mix(.4f, .45f + .3f * cos(a), k));
                swing(r, LEFT_ARM, mix(-.35f, -2.4f - .4f * sin(a + .5f), k), mix(.4f, .45f + .3f * sin(a), k));
                leg(r, 0, .1f + .85f * k * sin(run), .1f, 1 - .14f * k * Math.max(0, cos(run)));
                leg(r, 1, .1f - .85f * k * sin(run), .1f, 1 - .14f * k * Math.max(0, -cos(run)));
            }
            default -> r.torso();
        }
    }

    /** Arms going out sideways (0 = hanging, PI / 2 = straight out, more = up). */
    private static void swingArm(AnimRig r, int side, float pitch, float out) { r.swingArm(RIGHT_ARM + side, pitch, out); }
}
