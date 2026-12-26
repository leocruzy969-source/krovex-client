package com.krovex.client.features.anim;

/**
 * What a player is doing right now, as the animation styles see it. Filled by {@link AnimMotion} in the game and by the
 * preview tool outside it. Every value is already smoothed: a style never has to guard against jumps in it.
 */
public final class AnimIn {
    /** Seconds, always running (goes back to 0 about once an hour). For breathing, swaying and the like. */
    public float time;
    /** Steps in radians, only runs while moving: 2 PI = one step with each foot. sin(stride) > 0 = right leg forward. */
    public float stride;
    /** How fast on the ground: 0 = standing, 1 = walking speed or more. */
    public float move;
    /** 0 = walking, 1 = sprinting. */
    public float run;
    /** Which way, seen from the body: forward 1 / back -1, strafe right 1 / left -1. Length at most 1; both 0 when standing. */
    public float forward, strafe;
    /** 0 = upright, 1 = sneaking. */
    public float sneak;
    /** 0 = on the ground, 1 = in the air (goes there in about 0.08 s, back in about 0.12 s). */
    public float air;
    /** Seconds since leaving the ground; keeps its last value after landing, until the next take-off. */
    public float airTime;
    /** Vertical speed in blocks per second, up is positive (a normal jump starts at about 8.4, and is 0 at the top). */
    public float vy;
    /** This time in the air began with a jump (false = walked off an edge). */
    public boolean jumped;
    /** Counts jumps, to alternate sides. */
    public int jumps;
    /** Seconds since touching the ground again; 99 when that is long ago. */
    public float landTime = 99;
    /** How hard the landing was: 0.25 for a normal jump, 1 for a deep fall. */
    public float landHard;
    /** 0..1: lying flat and swimming, floating upright in water, on a ladder or vine, gliding with an elytra. */
    public float swim, tread, climb, glide;
    /** Runs while climbing up or down (radians, 2 PI = both hands once). */
    public float climbPhase;
    /** Attack or use swing: 0 = none, otherwise runs from 0 to 1. */
    public float swing;
    /** The swing is with the left arm. */
    public boolean swingLeft;
    /** Counts swings, so a style can alternate left to right and right to left cuts. */
    public int swings;
    /** Seconds standing still. */
    public float idle;
    /** 0..1: eating, drinking, holding a map, rowing a boat, riding an animal. */
    public float eat, drink, map, boat, ride;
    /** Seconds since each of them began. The one of riding runs faster with the animal. */
    public float eatTime, drinkTime, mapTime, rideTime;
    /** The item is in the left hand. */
    public boolean eatLeft, drinkLeft, mapLeft;
    /** 0..1: the other hand is free to help (for a map: it is in the main hand and the other hand is empty). */
    public float eatBoth, drinkBoth, mapBoth;
    /** Turn of each paddle in radians (2 PI = one stroke) and 0..1 whether it moves. */
    public float rowRight, rowLeft, pullRight, pullLeft;
    /** How fast the animal goes: 0 = stands, 1 = gallop. */
    public float rideSpeed;
    /** 0 = no, 1 = sitting in or on something. */
    public float seat;
    /** Where the player looks, radians: pitch down is positive, yaw compared to the body. The head must keep showing it. */
    public float lookPitch, lookYaw;
}
