package com.krovex.client.features.anim;

import org.joml.Quaternionf;
import org.joml.Vector3f;

import static com.krovex.client.features.anim.AnimPose.*;
import static com.krovex.client.features.anim.AnimRig.*;

/**
 * Styles for slot JUMP. Saved by index: only ever append. A normal jump lasts about 0.6 s (0.4 s up a block), so every style is
 * driven by the time in the air, does its trick between 0.05 and 0.47 s and then waits for the ground with the legs under it.
 */
public final class JumpAnims {
    private JumpAnims() {}

    public static final String[] NAMES = {"Vanilla", "Athletic", "Tuck", "Front flip", "Back flip", "Star jump", "Superhero", "Twist 360", "Bunny hop"};

    /** Styles with a whole turn of the body in them. */
    static boolean turns(int style) { return style == 3 || style == 4 || style == 7; }

    static void pose(AnimRig r, int style, AnimIn in) {
        float t = in.airTime, go = in.move * (.6f + .4f * in.run), sway = sin(in.time * 5) * ease(t, .5f, 1);
        int lead = in.jumps & 1;                                            // the knee that comes up changes with every jump
        switch (style) {
            case 1 -> {                                                     // long step in the air: one knee up, the other leg pushes off
                float k = hold(t, 0, .13f, .36f, .6f);
                r.bodyPitch = .1f + .14f * go * k;
                r.bodyYaw = (lead == 0 ? .28f : -.28f) * k;
                r.bodyRoll = (lead == 0 ? .05f : -.05f) * k;
                r.headPitch += .04f;
                r.torso();
                leg(r, lead, mix(.32f, 1.3f, k), .06f, mix(1, .8f, k));
                leg(r, 1 - lead, mix(.02f, -.35f - .4f * go, k), .06f, mix(1, .96f, k));
                swing(r, LEFT_ARM - lead, mix(-.35f, -2.15f, k), mix(.45f, .22f, k));
                swing(r, RIGHT_ARM + lead, mix(-.15f, .95f, k), mix(.45f, .3f, k) + .06f * sway);
            }
            case 2 -> {                                                     // both knees to the chest, hands on the shins
                float k = hold(t, .04f, .2f, .34f, .54f), up = dip(t, .07f, .13f);
                r.bodyPitch = .08f + .42f * k;
                r.headPitch += .1f * k;
                r.torso();
                for (int i = 0; i < 2; i++) {
                    leg(r, i, mix(.16f, 1.85f, k), .07f, mix(1, .74f, k));
                    swing(r, RIGHT_ARM + i, mix(-.4f, -1.2f, k) - 1.4f * up, .4f + .05f * sway);
                    reach(r, RIGHT_ARM + i, r.onBody(i == 0 ? -4.4f : 4.4f, 9, -7.6f), k);
                }
            }
            case 3 -> flip(r, in, 1, sway);
            case 4 -> flip(r, in, -1, sway);
            case 5 -> {                                                     // arms and legs thrown out to a star
                float k = hold(t, .05f, .19f, .38f, .56f), small = dip(t, .03f, .09f);
                r.bodyPitch = .06f + .14f * small - .1f * k;
                r.headPitch -= .12f * k;
                r.shrug = .8f * k;
                r.torso();
                for (int i = 0; i < 2; i++) {
                    leg(r, i, .14f + .3f * small - .1f * k, mix(.06f, .72f, k), 1 + .04f * k);
                    swing(r, RIGHT_ARM + i, -.3f * (1 - k), mix(.4f, 2.25f, k) + .06f * sway);
                }
            }
            case 6 -> {                                                     // one fist to the sky, the other arm swept back, one knee up
                float k = ease(t, 0, .17f) * (1 - .8f * ease(t, .42f, .66f)) * (.3f + .7f * room(in)), fly = k * (.1f + .32f * go);
                r.bodyPitch = -.06f * k;
                r.bodyYaw = .2f * k;
                r.bodyRoll = .19f * k;
                r.shrug = 1.4f * k;
                r.headPitch -= .22f * k + .5f * fly;
                about(r, fly, 13);
                r.torso();
                swing(r, RIGHT_ARM, mix(-.3f, -2.9f, k), mix(.35f, .24f, k));
                r.length[RIGHT_ARM] = 1 + .14f * k;
                swing(r, LEFT_ARM, mix(-.2f, .6f, k), mix(.4f, .38f, k) + .05f * sway);
                leg(r, 1, mix(.2f, 1.12f, k), .06f, mix(1, .8f, k));
                leg(r, 0, mix(.05f, -.22f, k), .04f, 1);
            }
            case 7 -> {                                                     // a full turn like a skater: arms in, legs together
                float k = hold(t, .02f, .15f, .34f, .5f), open = 1 - k;
                r.spin = (lead == 0 ? -1 : 1) * 2 * PI * turn(t, .05f, .47f) * room(in);
                r.bodyPitch = .05f;
                r.bodyRoll = (lead == 0 ? -.06f : .06f) * k;
                r.torso();
                swing(r, RIGHT_ARM, -.25f, .75f * open + .08f * sway);
                swing(r, LEFT_ARM, -.25f, .75f * open + .08f * sway);
                reach(r, RIGHT_ARM, r.onBody(2.6f, 5.2f, -4.4f), k);
                reach(r, LEFT_ARM, r.onBody(-2.6f, 3.8f, -3.6f), k);
                leg(r, 0, .1f + .1f * k, mix(.06f, -.07f, k), 1);
                leg(r, 1, .1f - .12f * k, mix(.06f, -.07f, k), 1);
            }
            case 8 -> {                                                     // light hop: both feet together, back and then forward
                float k = hold(t, 0, .14f, .26f, .5f), front = ease(t, .28f, .52f);
                r.bodyPitch = .1f + .1f * k;
                r.headPitch -= .03f;
                r.torso();
                for (int i = 0; i < 2; i++) {
                    leg(r, i, .3f * front - .72f * k, .02f, 1 - .16f * k);
                    swing(r, RIGHT_ARM + i, -.35f - .6f * k + .25f * front, .1f + .22f * front + .04f * sway);
                }
            }
            default -> r.torso();
        }
    }

    /** A somersault about the middle of the body: arms up, tuck, round once, open again before the ground. */
    private static void flip(AnimRig r, AnimIn in, int way, float sway) {
        float t = in.airTime, room = room(in), k = hold(t, .05f, .17f, .33f, .48f) * (.35f + .65f * room), throwUp = dip(t, .06f, .13f) * (.4f + .6f * room), end = ease(t, .36f, .5f);
        boolean back = way < 0;
        r.bodyPitch = back ? .06f + .3f * k - .2f * throwUp : .1f + .62f * k;
        r.headPitch = mix(r.headPitch, back ? -.15f : .75f, k) - (back ? .3f * throwUp : 0);
        about(r, way * 2 * PI * turn(t, .06f, .47f) * room, 18);
        r.torso();
        for (int i = 0; i < 2; i++) {
            leg(r, i, mix(.12f + .1f * end, back ? 1.5f : 1.9f, k), .05f, mix(1, back ? .82f : .74f, k));
            swing(r, RIGHT_ARM + i, -.35f - (back ? 1.7f : 1.5f) * throwUp, .3f + .35f * end + .05f * sway);
            reach(r, RIGHT_ARM + i, r.onBody(i == 0 ? -4.4f : 4.4f, back ? 10.4f : 9, back ? -6.4f : -7.6f), k);
        }
    }

    // ------------------------------------------------------------------ shared by the air styles

    /** 0, up to 1 between a and b, back to 0 between c and d. */
    static float hold(float t, float a, float b, float c, float d) { return ease(t, a, b) * (1 - ease(t, c, d)); }

    /** 0 to 1 for one turn: starts with a push, nearly even in the middle, slows down at the end. */
    static float turn(float t, float a, float b) {
        float k = sat((t - a) / (b - a));
        return k - .6f * sin(2 * PI * k) / (2 * PI);
    }

    /** 1 for a real jump, 0 when a low ceiling (or water, honey) stopped it right away: no half flips in a two high tunnel. */
    private static float room(AnimIn in) {
        float t = in.airTime;
        if (t > .3f) return 1;
        if (in.landTime < 90 && in.air < 1) return ease(t, .24f, .3f);
        return Math.max(1 - ease(8.7f - 31 * t - in.vy, 1.5f, 4.5f), ease(t, .24f, .3f));
    }

    /** Leans the whole figure forward by {@code a} about a point {@code h} above its feet (AnimRig itself leans about the feet). */
    static void about(AnimRig r, float a, float h) {
        r.leanForward = a;
        r.lift += h * (cos(a) - 1);
        r.hipZ += h * sin(a);
    }

    /** A leg seen from the torso: {@code forward} and {@code out} in radians. Only for figures off the ground. */
    static void leg(AnimRig r, int side, float forward, float out, float len) {
        float s = sin(out), c = cos(out);
        r.leg(side, side == 0 ? -s : s, cos(forward) * c, -sin(forward) * c, len);
    }

    /** An arm by its swing: forward is negative, {@code out} stays away from the body even with the arm overhead. */
    static void swing(AnimRig r, int part, float pitch, float out) { r.swingArm(part, pitch, out * cos(pitch)); }

    /** Takes an arm from where it is toward a spot by {@code k}. */
    static void reach(AnimRig r, int part, Vector3f spot, float k) {
        if (k <= .001f) return;
        Quaternionf q = new Quaternionf(r.turn[part]);
        float l = r.length[part];
        r.hand(part, spot);
        r.turn[part].set(q.slerp(r.turn[part], Math.min(1, k)));
        r.length[part] = mix(l, r.length[part], Math.min(1, k));
    }
}
