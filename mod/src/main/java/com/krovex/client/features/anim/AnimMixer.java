package com.krovex.client.features.anim;

import org.joml.Quaternionf;

/**
 * Puts one pose together from the chosen styles: standing, walking, running, sneaking, in the air, landing, water, ladder and
 * attack, each eased into the next; {@link HeldAnims} puts eating, drinking, maps, boats and riding on top. A choice of 0 is "Vanilla": that part of the movement keeps Minecraft's own pose.
 */
public final class AnimMixer {
    /** The slots a player can choose a style for, in the order of {@link #choice}. */
    public static final int IDLE = 0, WALK = 1, RUN = 2, SNEAK = 3, JUMP = 4, FALL = 5, LAND = 6, SWIM = 7, CLIMB = 8, ATTACK = 9,
            EAT = 10, DRINK = 11, MAP = 12, BOAT = 13, RIDE = 14, SLOTS = 15;

    /** Style per slot, 0 = Vanilla. */
    public final int[] choice = new int[SLOTS];
    /** An arm that is busy (bow, shield, eating, spyglass ...) keeps Minecraft's pose: 0..1. */
    public float busyRight, busyLeft;
    /** 0..1: how big the custom movement is (the player's Strength setting). */
    public float strength = 1;
    /** Minecraft draws a sneaking player 2 px lower than it stands; the custom poses are lifted by this much to stay on the ground. */
    public float sunk;

    private final AnimRig rig = new AnimRig();
    private final AnimPose out = new AnimPose(), arms = new AnimPose();
    private final HeldAnims held = new HeldAnims();
    private final Quaternionf with = new Quaternionf(), turned = new Quaternionf();

    /** The pose for {@code in}, starting from Minecraft's own {@code vanilla}. The result is reused on the next call. */
    public AnimPose mix(AnimPose vanilla, AnimIn in) {
        out.set(vanilla);
        float water = Math.min(1, in.swim + in.tread), ground = 1 - Math.max(water, Math.max(in.climb, in.glide));
        layer(vanilla, in, IDLE, ground);
        layer(vanilla, in, WALK, ground * AnimRig.sat(in.move * 1.6f));
        layer(vanilla, in, RUN, ground * AnimRig.sat(in.move * 1.6f) * in.run);
        layer(vanilla, in, SNEAK, ground * in.sneak);
        float falling = AnimRig.ease(-in.vy, 2f, 9f);                       // the way down of a normal jump still belongs to the jump
        if (in.jumped) falling *= AnimRig.ease(in.airTime, .55f, .85f);
        layer(vanilla, in, JUMP, ground * in.air * (in.jumped ? 1 : .0f));
        layer(vanilla, in, FALL, ground * in.air * (in.jumped ? falling : 1));
        float landing = in.landTime >= .9f ? 0 : AnimRig.ease(in.landTime, 0, .05f) * (1 - AnimRig.ease(in.landTime, .22f + .3f * in.landHard, .4f + .5f * in.landHard));
        layer(vanilla, in, LAND, ground * landing * (1 - in.air) * (1 - .65f * in.move));
        layer(vanilla, in, SWIM, water);
        layer(vanilla, in, CLIMB, in.climb);
        // Minecraft's own arm poses are meant for an upright body: in the air and in water they turn along with the torso
        with.identity().slerp(turned.set(vanilla.turn[AnimPose.BODY]).conjugate().premul(out.turn[AnimPose.BODY]), Math.max(ground * in.air, water));
        attack(vanilla, in, Math.max(ground * in.air, water));
        busy(vanilla, AnimPose.RIGHT_ARM, busyRight);
        busy(vanilla, AnimPose.LEFT_ARM, busyLeft);
        // a whole turn (flips, twist) cannot be done halfway, so those keep their full size in the air
        boolean turns = JumpAnims.turns(choice[JUMP]);
        float full = turns && in.jumped ? in.air : 0;
        // arms (or the body) that go past half a turn cannot be shown smaller either: they would jump to the other side
        if (choice[ATTACK] == 4 || choice[ATTACK] == 5) full = Math.max(full, AnimRig.ease(in.swing, 0, .12f) * (1 - AnimRig.ease(in.swing, .72f, 1)));
        if (choice[FALL] == 1 || choice[FALL] == 3) full = Math.max(full, ground * in.air * (in.jumped ? falling : 1));
        if (choice[SWIM] != 0) full = Math.max(full, water);
        if (choice[RUN] == 6) full = Math.max(full, ground * AnimRig.sat(in.move * 1.6f) * in.run);
        float size = AnimRig.mix(strength, 1, full);
        AnimPose end = out;
        if (size < 1) { arms.set(vanilla); arms.toward(out, size); end = arms; }
        held.apply(end, in, choice, busyRight, busyLeft);                    // always in full: a hand must reach the mouth, the paddle, the reins
        return end;
    }

    private void layer(AnimPose vanilla, AnimIn in, int slot, float w) {
        if (w <= .001f) return;
        if (choice[slot] == 0) {
            if (slot != LAND) out.toward(vanilla, w);                       // no landing style: whatever comes next, no dip
            return;
        }
        rig.clear();
        rig.headPitch = in.lookPitch;
        rig.headYaw = in.lookYaw;
        int style = choice[slot];
        switch (slot) {
            case IDLE -> IdleAnims.pose(rig, style, in);
            case WALK -> WalkAnims.pose(rig, style, in);
            case RUN -> RunAnims.pose(rig, style, in);
            case SNEAK -> SneakAnims.pose(rig, style, in);
            case JUMP -> JumpAnims.pose(rig, style, in);
            case FALL -> FallAnims.pose(rig, style, in);
            case LAND -> LandAnims.pose(rig, style, in);
            case SWIM -> SwimAnims.pose(rig, style, in);
            case CLIMB -> ClimbAnims.pose(rig, style, in);
            default -> { }
        }
        rig.finish();
        if (sunk != 0) for (int i = 0; i < 6; i++) rig.at[i].y -= sunk;
        out.toward(rig, w);
    }

    /** The swing goes on top of whatever the body does: legs keep walking, torso and arms follow the cut. */
    private void attack(AnimPose vanilla, AnimIn in, float loose) {
        if (in.swing <= 0) return;
        float w = AnimRig.ease(in.swing, 0, .12f) * (1 - AnimRig.ease(in.swing, .72f, 1));
        if (choice[ATTACK] == 0) {
            for (int arm = AnimPose.RIGHT_ARM; arm <= AnimPose.LEFT_ARM; arm++)     // the shoulders stay on the moving torso
                busy(vanilla, arm, w * (arm == AnimPose.LEFT_ARM == in.swingLeft ? 1 : .4f * (1 - loose)));
            return;
        }
        arms.set(out);
        AttackAnims.apply(arms, choice[ATTACK], in);
        out.toward(arms, w);
    }

    private void busy(AnimPose vanilla, int arm, float w) {
        if (w <= 0) return;
        out.turn[arm].slerp(turned.set(with).mul(vanilla.turn[arm]), Math.min(1, w)).normalize(); // the shoulder stays on the moving torso
        out.length[arm] += (1 - out.length[arm]) * Math.min(1, w);
    }
}
