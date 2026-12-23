package com.krovex.client.features.anim;

import net.minecraft.entity.player.PlayerEntity;

/**
 * Follows one player from tick to tick (position, ground, water, ladder) and turns it into the smooth values of
 * {@link AnimIn}. Only reads the entity as this game already knows it; nothing is changed or sent.
 */
public final class AnimMotion {
    /** Step length: 45 model pixels for one step with each foot, so planted feet stay on their spot. */
    private static final float STRIDE = 2 * AnimRig.PI / (45f / 16f);

    private static final int MOVE = 0, RUN = 1, FORWARD = 2, STRAFE = 3, SNEAK = 4, AIR = 5, VY = 6, TREAD = 7, CLIMB = 8, OFF = 9, WET = 10, N = 11;
    private final float[] was = new float[N], now = new float[N];
    private double stride, lastStride, climb, lastClimb;
    private int airTicks, ground = 40, still, jumps, swings;
    private boolean jumped, first = true;
    private float airTime, hard, fastest, lastSwing;
    /** The client tick this was last updated in, to forget players who left. */
    public int seen;

    /** Once per client tick. */
    public void tick(PlayerEntity p, int tick) {
        boolean gap = first || tick - seen > 1;
        seen = tick;
        System.arraycopy(now, 0, was, 0, N);
        lastStride = stride;
        lastClimb = climb;
        double dx = p.getX() - p.lastX, dy = p.getY() - p.lastY, dz = p.getZ() - p.lastZ;
        double flat = Math.sqrt(dx * dx + dz * dz);
        if (flat > 3 || Math.abs(dy) > 6 || gap) { dx = dy = dz = flat = 0; }               // teleport, or not seen for a while
        boolean onGround = p.isOnGround(), climbing = p.isClimbing() && !onGround, water = p.isTouchingWater(), riding = p.hasVehicle();
        boolean flying = p.getAbilities().flying;
        boolean air = !onGround && !climbing && !water && !riding && !p.isGliding() && !flying;

        float speed = (float) flat * 20;
        double yaw = Math.toRadians(p.bodyYaw), fx = -Math.sin(yaw), fz = Math.cos(yaw);
        float forward = flat < 1e-3 ? 0 : (float) ((dx * fx + dz * fz) / flat), strafe = flat < 1e-3 ? 0 : (float) ((-dx * fz + dz * fx) / flat);
        float move = speed < .12f ? 0 : Math.min(1, speed / 4.1f);
        step(MOVE, move, .45f);
        step(RUN, p.isSprinting() && move > .5f ? 1 : 0, .3f);
        step(FORWARD, move > 0 ? forward : 0, .45f);
        step(STRAFE, move > 0 ? strafe : 0, .45f);
        step(SNEAK, p.isInSneakingPose() ? 1 : 0, .5f);
        step(TREAD, water && !onGround && !riding && !p.isSwimming() ? 1 : 0, .25f);
        step(WET, water ? 1 : 0, .25f);
        step(CLIMB, climbing ? 1 : 0, .35f);
        step(OFF, riding || p.isGliding() || flying || p.isSleeping() || p.isUsingRiptide() ? 1 : 0, .4f);
        stride += Math.min(flat, 1.2) * STRIDE * (1 + .5 * now[SNEAK]);
        climb += Math.abs(dy) * 2.85;
        still = move > 0 || air ? 0 : still + 1;

        if (air) {
            if (airTicks == 0) { jumped = false; fastest = 0; }
            if (!jumped && airTicks < 3 && dy > .2) { jumped = true; jumps++; }     // other players rise a tick or two late
            airTicks++;
            fastest = Math.max(fastest, (float) -dy * 20);
            ground = 0;
        } else {
            if (airTicks > 0) {
                airTime = airTicks / 20f;
                hard = Math.clamp((fastest - 4) / 22f, 0, 1);
                if (climbing || water || riding || flying || airTicks < 3) hard = -1;         // no landing: grabbed a ladder, fell into water, a stair
            }
            airTicks = 0;
            ground = Math.min(ground + 1, 200);
        }
        // a step down a stair or slab is not a jump: the pose only starts to change after two ticks in the air, unless it is a jump
        step(AIR, air && (jumped || airTicks > 2) ? 1 : 0, air ? .6f : .5f);
        if (air) now[VY] = (float) dy * 20;                                 // kept after landing, while the pose settles
        if (gap) { System.arraycopy(now, 0, was, 0, N); lastStride = stride; lastClimb = climb; }
        first = false;
    }

    private void step(int i, float to, float k) {
        now[i] += (to - now[i]) * k;
        if (Math.abs(to - now[i]) < .004f) now[i] = to;
    }

    private float at(int i, float d) { return was[i] + (now[i] - was[i]) * d; }

    /** The moment {@code delta} (0..1) between the last two ticks. Look, swing and swimming come from the drawn state. */
    public void fill(AnimIn in, float delta) {
        in.stride = (float) ((lastStride + (stride - lastStride) * delta) % (2 * Math.PI));
        in.move = at(MOVE, delta);
        in.run = at(RUN, delta);
        in.forward = at(FORWARD, delta);
        in.strafe = at(STRAFE, delta);
        in.sneak = at(SNEAK, delta);
        in.air = at(AIR, delta);
        in.vy = at(VY, delta);
        in.airTime = airTicks > 0 ? (airTicks - 1 + delta) / 20f : airTime;
        in.jumped = jumped;
        in.jumps = jumps;
        in.landTime = airTicks > 0 || hard < 0 || ground >= 100 ? 99 : (ground - 1 + delta) / 20f;
        in.landHard = Math.max(0, hard);
        in.tread = at(TREAD, delta);
        in.climb = at(CLIMB, delta);
        in.glide = at(OFF, delta);
        in.climbPhase = (float) ((lastClimb + (climb - lastClimb) * delta) % (2 * Math.PI));
        in.idle = still == 0 ? 0 : (still - 1 + delta) / 20f;
    }

    /** How far the player is in water, 0..1: lying flat on dry land is crawling, not swimming. */
    public float wet(float delta) { return at(WET, delta); }

    /** The drawn swing progress; a new swing is counted when it starts over. */
    public void swing(AnimIn in, float progress, boolean left) {
        if (progress > 0 && progress < lastSwing - .2f || progress > 0 && lastSwing <= 0) swings++;
        lastSwing = progress;
        in.swing = progress >= 1 ? 0 : progress;
        in.swingLeft = left;
        in.swings = swings;
    }
}
