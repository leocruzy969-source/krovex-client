package com.krovex.client.visuals;

import java.util.Arrays;

/**
 * Where falling weather stops: for every column of blocks around the camera how high its highest block (or water) is, how much
 * lamp light is there and whether it is water. Columns are only looked up when something falls in them, kept for about a second,
 * and looked up again at different moments, so there is never one slow frame.
 */
final class StormGround {
    /** Looks up one column; the answer is made with {@link #pack}. */
    interface Source { long column(int x, int z); }

    private static final int SIZE = 128, MASK = SIZE - 1;       // much wider than the farthest drop, so two columns never share a place
    private static final int KEEP = 1000, SPREAD = 512;         // milliseconds
    private static final int NEVER = Integer.MIN_VALUE;

    private final int[] keyX = new int[SIZE * SIZE], keyZ = new int[SIZE * SIZE], until = new int[SIZE * SIZE];
    private final float[] top = new float[SIZE * SIZE];
    private final byte[] light = new byte[SIZE * SIZE];
    private Source source;
    private int now;
    /** How many columns were looked up since {@link #begin} (for tests). */
    int looked;

    StormGround() { Arrays.fill(keyX, NEVER); }

    static long pack(float top, int blockLight, boolean water) {
        return (long) Float.floatToRawIntBits(top) << 32 | (blockLight & 15) << 1 | (water ? 1 : 0);
    }

    /** Start of a frame. Another world (another source) forgets everything. */
    void begin(Source from, long millis) {
        if (from != source) { Arrays.fill(keyX, NEVER); source = from; }
        now = (int) millis;
        looked = 0;
    }

    void forget() { Arrays.fill(keyX, NEVER); source = null; }

    private int at(int x, int z) {
        int i = (z & MASK) * SIZE + (x & MASK);
        if (keyX[i] != x || keyZ[i] != z || now - until[i] >= 0) {
            long c = source.column(x, z);
            keyX[i] = x;
            keyZ[i] = z;
            until[i] = now + KEEP + (i * 37 & SPREAD - 1);
            top[i] = Float.intBitsToFloat((int) (c >>> 32));
            light[i] = (byte) (c & 31);
            looked++;
        }
        return i;
    }

    /** The height where something falling in this column lands. */
    float top(double x, double z) { return top[at(floor(x), floor(z))]; }

    /** Lamp light 0..15 just above that height. */
    int glow(double x, double z) { return light[at(floor(x), floor(z))] >> 1; }

    boolean water(double x, double z) { return (light[at(floor(x), floor(z))] & 1) != 0; }

    private static int floor(double v) { return (int) Math.floor(v); }
}
