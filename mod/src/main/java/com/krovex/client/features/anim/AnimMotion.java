package com.krovex.client.features.anim;

import net.minecraft.component.DataComponentTypes;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.decoration.ArmorStandEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.vehicle.AbstractBoatEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.consume.UseAction;
import net.minecraft.util.Arm;
import net.minecraft.util.Hand;

/**
 * Follows one player from tick to tick (position, ground, water, ladder) and turns it into the smooth values of
 * {@link AnimIn}. Only reads the entity as this game already knows it; nothing is changed or sent.
 */
public final class AnimMotion {
    /** Step length: 45 model pixels for one step with each foot, so planted feet stay on their spot. */
    private static final float STRIDE = 2 * AnimRig.PI / (45f / 16f);

    private static final int MOVE = 0, RUN = 1, FORWARD = 2, STRAFE = 3, SNEAK = 4, AIR = 5, VY = 6, TREAD = 7, CLIMB = 8, OFF = 9, WET = 10,
            RIDE_SPEED = 11, PULL_RIGHT = 12, PULL_LEFT = 13, BOTH = 14, USE_RIGHT = 17, USE_LEFT = 18, N = 19;
    private final float[] was = new float[N], now = new float[N];
    private double stride, lastStride, climb, lastClimb;
    private int airTicks, ground = 40, still, jumps, swings, aloft;
    /** struck = went up because of a hit (no jump); hover = another player who flies: the server never says so, it only shows. */
    private boolean jumped, struck, hover, first = true;
    private float airTime, hard, fastest, lastSwing;
    /** Eating, drinking, map, boat, riding (the mixer's slots from EAT on): how far in, for how long, and which hand. */
    private static final int HELD = 5;
    private final float[] in = new float[HELD], wasIn = new float[HELD], time = new float[HELD], wasTime = new float[HELD];
    private final boolean[] left = new boolean[3];
    private final float[] paddle = new float[2], wasPaddle = new float[2];
    /** Seconds each of the five takes to come in and to go out; belongs to the chosen style. */
    public final float[] fade = {.15f, .15f, .15f, .15f, .15f};
    /** Eating and drinking have a style of ours, so the arm does not go back to Minecraft's pose first. */
    public final boolean[] styled = new boolean[2];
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
        boolean up = !onGround && !climbing && !water && !riding && !p.isGliding();
        aloft = up ? aloft + 1 : 0;
        if (!up || dy < -.6) hover = false;                                             // down again, or really falling
        else if (!p.isMainPlayer() && aloft > 12 && dy > -.1) hover = true;             // no jump stays up this long without falling
        boolean flying = p.getAbilities().flying || hover;
        boolean air = up && !flying;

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
            if (airTicks == 0) { jumped = false; fastest = 0; struck = p.hurtTime > 0; }
            if (!jumped && !struck && airTicks < 3 && dy > .2) { jumped = true; jumps++; }     // other players rise a tick or two late
            airTicks++;
            fastest = Math.max(fastest, (float) -dy * 20);
            ground = 0;
        } else {
            if (airTicks > 0) {
                airTime = airTicks / 20f;
                hard = Math.clamp((fastest - 4) / 22f, 0, 1);
                if (climbing || water || riding || flying || airTicks < (struck ? 15 : 3)) hard = -1;         // no landing: grabbed a ladder, fell into water, a stair
            }
            airTicks = 0;
            ground = Math.min(ground + 1, 200);
        }
        // a step down a stair or slab is not a jump: the pose only starts to change after two ticks in the air, unless it is a jump. A hit
        // that lifts a player off the ground is none either: they keep their stance, only a long fall afterwards counts
        step(AIR, air && (jumped || airTicks > (struck ? 14 : 2)) ? 1 : 0, air ? .6f : .5f);
        if (air) now[VY] = (float) dy * 20;                                 // kept after landing, while the pose settles
        held(p, gap ? 0 : speed, gap);
        if (gap) { System.arraycopy(now, 0, was, 0, N); lastStride = stride; lastClimb = climb; }
        first = false;
    }

    /** What the hands and the seat are busy with. */
    private void held(PlayerEntity p, float speed, boolean gap) {
        System.arraycopy(in, 0, wasIn, 0, HELD);
        System.arraycopy(time, 0, wasTime, 0, HELD);
        boolean mainLeft = p.getMainArm() == Arm.LEFT;
        ItemStack main = p.getMainHandStack(), off = p.getOffHandStack();
        UseAction use = p.isUsingItem() ? p.getActiveItem().getUseAction() : UseAction.NONE;
        boolean useLeft = p.getActiveHand() == Hand.MAIN_HAND == mainLeft, free = (p.getActiveHand() == Hand.MAIN_HAND ? off : main).isEmpty();
        hand(0, use == UseAction.EAT, useLeft, free);
        hand(1, use == UseAction.DRINK, useLeft, free);
        boolean keeps = p.isUsingItem() && !(use == UseAction.EAT && styled[0]) && !(use == UseAction.DRINK && styled[1]);
        step(USE_RIGHT, keeps && !useLeft ? 1 : 0, .6f);
        step(USE_LEFT, keeps && useLeft ? 1 : 0, .6f);
        // like Minecraft in first person: a map in the main hand is held with both when the other one is empty
        boolean inMain = main.contains(DataComponentTypes.MAP_ID);
        hand(2, inMain || off.contains(DataComponentTypes.MAP_ID), inMain == mainLeft, inMain && off.isEmpty());

        var seat = p.getVehicle();
        AbstractBoatEntity boat = seat instanceof AbstractBoatEntity b && b.getControllingPassenger() == p ? b : null;
        ramp(3, boat != null, 1);
        for (int i = 0; i < 2; i++) {                                       // 0 = left, 1 = right, as in the game
            boolean moves = boat != null && boat.isPaddleMoving(i);
            if (moves) {
                paddle[i] = boat.lerpPaddlePhase(i, 1);
                wasPaddle[i] = boat.lerpPaddlePhase(i, 0);
            } else wasPaddle[i] = paddle[i];
            step(i == 0 ? PULL_LEFT : PULL_RIGHT, moves ? 1 : 0, .5f);
        }
        boolean rides = seat instanceof LivingEntity v && !(v instanceof ArmorStandEntity) && !(v instanceof PlayerEntity) && !v.isInvisible() && v.getFirstPassenger() == p;
        step(RIDE_SPEED, rides ? Math.min(1, speed / 8) : 0, .2f);
        ramp(4, rides, .35f + .65f * now[RIDE_SPEED]);
        if (gap) {
            for (int i = 0; i < HELD; i++) in[i] = in[i] > 0 ? 1 : 0;
            System.arraycopy(in, 0, wasIn, 0, HELD);
            System.arraycopy(time, 0, wasTime, 0, HELD);
        }
    }

    /** One of the kinds with an item: when it changes hands, the old arm goes down first. */
    private void hand(int i, boolean on, boolean inLeft, boolean both) {
        if (on && in[i] <= 0) { left[i] = inLeft; now[BOTH + i] = was[BOTH + i] = both ? 1 : 0; }
        on &= left[i] == inLeft;
        ramp(i, on, 1);
        if (on) step(BOTH + i, both ? 1 : 0, .4f);
    }

    /** In or out by one tick; the clock runs until it is out completely, then starts anew. */
    private void ramp(int i, boolean on, float rate) {
        float by = 1 / (20 * Math.max(.05f, fade[i]));
        in[i] = Math.clamp(in[i] + (on ? by : -by), 0, 1);
        if (wasIn[i] <= 0) time[i] = wasTime[i] = 0;
        if (wasIn[i] > 0 || in[i] > 0) time[i] += rate / 20;
    }

    private float in(int i, float d) { return AnimRig.ease(wasIn[i] + (in[i] - wasIn[i]) * d, 0, 1); }

    private float time(int i, float d) { return wasTime[i] + (time[i] - wasTime[i]) * d; }

    private float paddle(int i, float d) { return (float) ((wasPaddle[i] + (paddle[i] - wasPaddle[i]) * d) % (2 * Math.PI)); }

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
        in.eat = in(0, delta);
        in.drink = in(1, delta);
        in.map = in(2, delta);
        in.boat = in(3, delta);
        in.ride = in(4, delta);
        in.eatTime = time(0, delta);
        in.drinkTime = time(1, delta);
        in.mapTime = time(2, delta);
        in.rideTime = time(4, delta);
        in.eatLeft = left[0];
        in.drinkLeft = left[1];
        in.mapLeft = left[2];
        in.eatBoth = at(BOTH, delta);
        in.drinkBoth = at(BOTH + 1, delta);
        in.mapBoth = at(BOTH + 2, delta);
        in.rowLeft = paddle(0, delta);
        in.rowRight = paddle(1, delta);
        in.pullLeft = at(PULL_LEFT, delta);
        in.pullRight = at(PULL_RIGHT, delta);
        in.rideSpeed = at(RIDE_SPEED, delta);
    }

    /** How far the player is in water, 0..1: lying flat on dry land is crawling, not swimming. */
    public float wet(float delta) { return at(WET, delta); }

    /** 0..1: this arm uses an item in Minecraft's own way. */
    public float using(boolean left, float delta) { return at(left ? USE_LEFT : USE_RIGHT, delta); }

    /** The drawn swing progress; a new swing is counted when it starts over. */
    public void swing(AnimIn in, float progress, boolean left) {
        if (progress > 0 && progress < lastSwing - .2f || progress > 0 && lastSwing <= 0) swings++;
        lastSwing = progress;
        in.swing = progress >= 1 ? 0 : progress;
        in.swingLeft = left;
        in.swings = swings;
    }
}
