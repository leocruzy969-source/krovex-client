package com.krovex.client.lobby.place;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * The blocks around the spawn of a server, as they were when you arrived: only blocks and their light, no players, no words on
 * signs. A box of {@code sizeX x sizeY x sizeZ} blocks; its cell 0, 0, 0 is the lowest north-west corner. Never changes.
 */
public final class SpawnSnap {
    /** Around the spawn, below it, above it; and the most cells those give. */
    public static final int AROUND = 48, BELOW = 24, ABOVE = 40, MOST = (2 * AROUND + 1) * (2 * AROUND + 1) * (BELOW + ABOVE + 1);
    private static final int MAGIC = 0x4B53504E, VERSION = 1;

    public final int sizeX, sizeY, sizeZ;
    /** Block states like the game writes them: "minecraft:oak_stairs[facing=north,half=bottom]". Number 0 is always "minecraft:air". */
    public final String[] palette;
    /** Palette number of every cell, see {@link #at}. */
    public final short[] blocks;
    /** Light of every cell: sky (0..15) times 16 + block light (0..15). */
    public final byte[] light;
    /** Per column (z * sizeX + x), 0xRRGGBB: the biome's grass, leaves and water colour. */
    public final int[] grass, leaves, water;
    /** Where you stood, in cells (the middle of block 3 is 3.5), and where you looked (degrees like the game). */
    public final float x, y, z, yaw;
    /** Has the world a sky and daylight (false in the Nether and End)? And the time of day there, 0..24000. */
    public final boolean sky;
    public final int time;

    public SpawnSnap(int sizeX, int sizeY, int sizeZ, String[] palette, short[] blocks, byte[] light, int[] grass, int[] leaves, int[] water,
                     float x, float y, float z, float yaw, boolean sky, int time) {
        int cells = sizeX * sizeY * sizeZ, columns = sizeX * sizeZ;
        if (sizeX < 1 || sizeY < 1 || sizeZ < 1 || cells > MOST || palette.length < 1 || palette.length > 32767 || blocks.length != cells || light.length != cells
                || grass.length != columns || leaves.length != columns || water.length != columns
                || !(x >= 0 && x < sizeX && y >= 0 && y <= sizeY && z >= 0 && z < sizeZ) || !Float.isFinite(yaw)) throw new IllegalArgumentException("not a spawn");
        this.sizeX = sizeX;
        this.sizeY = sizeY;
        this.sizeZ = sizeZ;
        this.palette = palette;
        this.blocks = blocks;
        this.light = light;
        this.grass = grass;
        this.leaves = leaves;
        this.water = water;
        this.x = x;
        this.y = y;
        this.z = z;
        this.yaw = yaw;
        this.sky = sky;
        this.time = time;
    }

    /** The number of a cell in {@link #blocks} and {@link #light}. */
    public int at(int x, int y, int z) { return (y * sizeZ + z) * sizeX + x; }

    public boolean inside(int x, int y, int z) { return x >= 0 && y >= 0 && z >= 0 && x < sizeX && y < sizeY && z < sizeZ; }

    /** The palette number there; air outside the box. */
    public int block(int x, int y, int z) { return inside(x, y, z) ? blocks[at(x, y, z)] : 0; }

    /** Scene blocks count from here: a scene point = cell - origin, so you stand near 0, 0, 0. */
    public int originX() { return (int) Math.floor(x); }
    public int originY() { return Math.round(y); }
    public int originZ() { return (int) Math.floor(z); }

    // ------------------------------------------------------------------ the file (gzip, big-endian)

    /** Closes {@code to}. */
    public void write(OutputStream to) throws IOException {
        try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(new GZIPOutputStream(to), 1 << 16))) {
            out.writeInt(MAGIC);
            out.writeInt(VERSION);
            for (int n : new int[] {sizeX, sizeY, sizeZ, time, palette.length}) out.writeInt(n);
            for (float f : new float[] {x, y, z, yaw}) out.writeFloat(f);
            out.writeBoolean(sky);
            for (String s : palette) out.writeUTF(s);
            for (short b : blocks) out.writeShort(b);
            out.write(light);
            for (int[] colours : new int[][] {grass, leaves, water}) for (int c : colours) out.writeInt(c);
        }
    }

    /** Closes {@code from}. A file of another version or a broken one throws. */
    public static SpawnSnap read(InputStream from) throws IOException {
        try (from; DataInputStream in = new DataInputStream(new BufferedInputStream(new GZIPInputStream(from), 1 << 16))) {
            if (in.readInt() != MAGIC || in.readInt() != VERSION) throw new IOException("not a spawn of this version");
            int sx = in.readInt(), sy = in.readInt(), sz = in.readInt(), time = in.readInt(), n = in.readInt();
            if (sx < 1 || sy < 1 || sz < 1 || sx > 1024 || sy > 1024 || sz > 1024 || (long) sx * sy * sz > MOST || n < 1 || n > 32767) throw new IOException("spawn too big");
            float x = in.readFloat(), y = in.readFloat(), z = in.readFloat(), yaw = in.readFloat();
            boolean sky = in.readBoolean();
            String[] palette = new String[n];
            for (int i = 0; i < n; i++) palette[i] = in.readUTF();
            short[] blocks = new short[sx * sy * sz];
            for (int i = 0; i < blocks.length; i++) if ((blocks[i] = in.readShort()) < 0 || blocks[i] >= n) throw new IOException("broken spawn");
            byte[] light = new byte[blocks.length];
            in.readFully(light);
            int[][] colours = new int[3][sx * sz];
            for (int[] c : colours) for (int i = 0; i < c.length; i++) c[i] = in.readInt();
            if (in.read() != -1) throw new IOException("broken spawn");       // also makes gzip compare its checksum
            return new SpawnSnap(sx, sy, sz, palette, blocks, light, colours[0], colours[1], colours[2], x, y, z, yaw, sky, time);
        } catch (IllegalArgumentException e) {
            throw new IOException("broken spawn", e);
        }
    }
}
