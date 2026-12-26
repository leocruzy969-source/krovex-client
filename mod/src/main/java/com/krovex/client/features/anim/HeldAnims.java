package com.krovex.client.features.anim;

import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Eating, drinking, holding a map, rowing a boat and riding: the {@link AnimClip} of the chosen style laid over whatever the body
 * does. Arms are taken as seen from the torso, so they also fit while walking, sneaking or leaning; head movements are added to
 * where the player looks; the legs only join in while standing still or sitting.
 */
final class HeldAnims {
    private final AnimPose clip = new AnimPose(), more = new AnimPose(), rest = new AnimPose();
    private final boolean[] has = new boolean[6];
    private final Quaternionf q = new Quaternionf(), by = new Quaternionf(), body = new Quaternionf(), inv = new Quaternionf(), goal = new Quaternionf(), aim = new Quaternionf();
    private final Vector3f hips = new Vector3f(), clipHips = new Vector3f(), rise = new Vector3f(), v = new Vector3f(), tip = new Vector3f(), spot = new Vector3f();

    /** {@code busyRight / busyLeft}: how much an arm is already in use by the game (0..1). Changes {@code p}. */
    void apply(AnimPose p, AnimIn in, int[] choice, float busyRight, float busyLeft) {
        float hit = in.swing <= 0 ? 0 : AnimRig.ease(in.swing, 0, .12f) * (1 - AnimRig.ease(in.swing, .72f, 1)), side = choice[AnimMixer.ATTACK] != 0 ? .8f : .3f;
        float right = (1 - busyRight) * (1 - hit * (in.swingLeft ? side : 1)), left = (1 - busyLeft) * (1 - hit * (in.swingLeft ? 1 : side));

        AnimClip c = in.boat > 0 ? AnimClip.of(AnimMixer.BOAT, choice[AnimMixer.BOAT]) : null;
        if (c != null) {
            row(c, in);
            lay(p, in.boat, in.boat, in.boat * right, in.boat * left, in.boat, false);
        }
        c = in.ride > 0 ? AnimClip.of(AnimMixer.RIDE, choice[AnimMixer.RIDE]) : null;
        if (c != null) {
            c.pose(rest, 0);
            c.pose(clip, in.rideTime);
            rest.toward(clip, .15f + .85f * in.rideSpeed);                  // hardly a bounce on an animal that stands still
            clip.set(rest);
            System.arraycopy(c.has, 0, has, 0, 6);
            lay(p, in.ride, in.ride, in.ride * right, in.ride * left, in.ride, false);
        }

        float still = (1 - AnimRig.sat(in.move * 3)) * (1 - in.air) * (1 - in.sneak) * (1 - AnimRig.sat(in.swim + in.tread + in.climb + in.glide));
        c = in.map > 0 ? AnimClip.of(AnimMixer.MAP, choice[AnimMixer.MAP]) : null;
        if (c != null) {
            float w = in.map * (1 - AnimRig.sat(in.swim + in.climb + (in.seat > 0 ? 0 : in.glide)));
            float own = w * (1 - (in.mapLeft ? in.pullLeft : in.pullRight)), other = w * in.mapBoth * (c.helps ? 1 : still) * (1 - (in.mapLeft ? in.pullRight : in.pullLeft));
            take(c, in.mapTime, in.mapLeft);
            lay(p, w, w, (in.mapLeft ? other : own) * right, (in.mapLeft ? own : other) * left, w * still, false);
        }
        c = in.eat > 0 ? AnimClip.of(AnimMixer.EAT, choice[AnimMixer.EAT]) : null;
        if (c != null) mouth(p, c, in.eat, in.eatTime, in.eatLeft, in.eatBoth, still, right, left);
        c = in.drink > 0 ? AnimClip.of(AnimMixer.DRINK, choice[AnimMixer.DRINK]) : null;
        if (c != null) mouth(p, c, in.drink, in.drinkTime, in.drinkLeft, in.drinkBoth, still, right, left);
    }

    /** Food or a drink: the arm that uses the item is "busy" for the game, but it is this one's to move. */
    private void mouth(AnimPose p, AnimClip c, float w, float time, boolean left, float both, float still, float freeRight, float freeLeft) {
        take(c, time, left);
        if (!c.helps) both *= still;                                        // a hand that only hangs there swings on while walking
        lay(p, w, w, left ? w * both * freeRight : w, left ? w : w * both * freeLeft, w * still, true);
    }

    private void take(AnimClip c, float time, boolean left) {
        c.pose(clip, time);
        System.arraycopy(c.has, 0, has, 0, 6);
        if (!left) return;
        clip.mirror();
        boolean a = has[2]; has[2] = has[3]; has[3] = a;
        a = has[4]; has[4] = has[5]; has[5] = a;
    }

    /** Each hand goes round with its own paddle and rests while that one is still; torso and head follow the ones that pull. */
    private void row(AnimClip c, AnimIn in) {
        c.pose(rest, 0);
        c.pose(clip, in.rowRight / (2 * AnimRig.PI) * c.length);
        c.pose(more, in.rowLeft / (2 * AnimRig.PI) * c.length);
        float r = in.pullRight, l = in.pullLeft, sum = r + l, most = Math.max(r, l);
        for (int i = 0; i < 6; i++) {
            if (i == AnimPose.LEFT_ARM) { clip.at[i].set(more.at[i]); clip.turn[i].set(more.turn[i]); }
            else if (i != AnimPose.RIGHT_ARM && sum > 0) clip.toward(i, more, l / sum);
            rest.toward(i, clip, i == AnimPose.RIGHT_ARM ? r : i == AnimPose.LEFT_ARM ? l : most);
        }
        clip.set(rest);
        System.arraycopy(c.has, 0, has, 0, 6);
    }

    /** Puts {@link #clip} over {@code p}, every part by its own weight. */
    private void lay(AnimPose p, float wBody, float wHead, float wRight, float wLeft, float wLegs, boolean toMouth) {
        // torso: turned about the hips on top of what it does already; neck and shoulders go with it
        inv.set(clip.turn[AnimPose.BODY]).conjugate();
        clip.turn[AnimPose.BODY].transform(clipHips.set(0, 12, 0)).add(clip.at[AnimPose.BODY]);
        rise.set(clipHips).sub(0, 12, 0);
        p.turn[AnimPose.BODY].transform(hips.set(0, 12, 0)).add(p.at[AnimPose.BODY]);
        body.set(p.turn[AnimPose.BODY]).mul(q.identity().slerp(clip.turn[AnimPose.BODY], wBody)).normalize();
        by.set(p.turn[AnimPose.BODY]).conjugate().premul(body);
        for (int i = AnimPose.BODY; i <= AnimPose.LEFT_ARM; i++) by.transform(p.at[i].sub(hips)).add(hips).add(rise.x * wBody, rise.y * wBody, rise.z * wBody);
        p.turn[AnimPose.BODY].set(body);

        if (has[AnimPose.HEAD]) {
            Quaternionf head = p.turn[AnimPose.HEAD];
            float yaw = yaw(head), up = pitch(head, yaw), add = pitch(clip.turn[AnimPose.HEAD], yaw(clip.turn[AnimPose.HEAD])) * wHead;
            float over = Math.clamp(up + add, Math.min(-1.45f, up), Math.max(1.45f, up)) - up - add;       // a neck only bends so far
            head.set(q.rotationY(yaw).mul(goal.identity().slerp(clip.turn[AnimPose.HEAD], wHead)).rotateY(-yaw).mul(head)).rotateX(over).normalize();
            extra(AnimPose.HEAD, 0, -12);
            p.at[AnimPose.HEAD].add(v.mul(wHead));
        }
        arm(p, AnimPose.RIGHT_ARM, wRight, toMouth);
        arm(p, AnimPose.LEFT_ARM, wLeft, toMouth);
        for (int i = AnimPose.RIGHT_LEG; i <= AnimPose.LEFT_LEG; i++) {
            if (!has[i] || wLegs <= 0) continue;
            p.turn[i].slerp(clip.turn[i], wLegs).normalize();
            p.length[i] += (1 - p.length[i]) * wLegs;
            p.at[i].add(v.set(clip.at[i]).sub(AnimClip.PIVOT[i]).mul(wLegs));
        }
    }

    /** What the clip moves a neck or shoulder beside the torso's own movement (into {@link #v}, as the new torso sees it). */
    private void extra(int part, float x, float y) {
        inv.transform(v.set(clip.at[part]).sub(clipHips)).sub(x, y, 0);
        body.transform(v);
    }

    private void arm(AnimPose p, int part, float w, boolean toMouth) {
        if (!has[part] || w <= 0) return;
        float s = part == AnimPose.RIGHT_ARM ? -1 : 1, reach = 1;
        extra(part, 5 * s, -10);
        p.at[part].add(v.mul(w));
        goal.set(body).mul(inv).mul(clip.turn[part]);
        if (toMouth) {
            // a hand at the mouth stays there when the head turns or nods (not all the way down: the chest is in the way)
            clip.turn[part].transform(spot.set(s, AnimRig.HAND, 0)).add(clip.at[part]).sub(clip.at[AnimPose.HEAD]);
            q.set(clip.turn[AnimPose.HEAD]).conjugate().transform(spot);
            float near = 1 - AnimRig.ease(v.set(spot).sub(0, -2, -5).length(), 8.5f, 13);
            if (near > 0) {
                Quaternionf look = q.set(body).conjugate().mul(p.turn[AnimPose.HEAD]);
                float yaw = yaw(look), pitch = pitch(look, yaw);
                look.premul(aim.rotationY(Math.clamp(yaw, -.8f, .8f)).rotateX(Math.clamp(pitch, -1.2f, .95f) - pitch).rotateY(-yaw)).premul(body);
                look.transform(spot).add(p.at[AnimPose.HEAD]).sub(p.at[part]);
                goal.transform(tip.set(s, AnimRig.HAND, 0));
                reach = 1 + (Math.clamp(spot.length() / tip.length(), .84f, 1.12f) - 1) * near;
                goal.premul(aim.identity().slerp(q.rotationTo(tip, spot), near));
            }
        }
        p.turn[part].slerp(goal, w).normalize();
        p.length[part] += (reach - p.length[part]) * w;
    }

    private float yaw(Quaternionf head) { head.transform(tip.set(1, 0, 0)); return (float) Math.atan2(-tip.z, tip.x); }

    private float pitch(Quaternionf head, float yaw) { head.transform(tip.set(0, 0, -1)).rotateY(-yaw); return (float) Math.atan2(tip.y, -tip.z); }
}
