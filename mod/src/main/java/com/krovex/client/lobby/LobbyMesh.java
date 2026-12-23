package com.krovex.client.lobby;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.zip.InflaterInputStream;

/**
 * The blocks of a lobby scene: read from {@code assets/krovex-client/lobby/<key>/mesh.bin} as {@code tools/lobby} (Blender)
 * wrote it, or built from numbers (the spawn of a server).
 *
 * <pre>
 * zlib stream, big-endian:
 *   int   0x4B4C4F31
 *   int   number of textures, each: writeUTF name ("oak_log" = textures/block/oak_log.png of the player's own packs, see {@link LobbyPictures#read}), int tint 0xRRGGBB (0xFFFFFF = none)
 *   int   number of quads, each:
 *         short texture, byte surface,
 *         4 corners (counter-clockwise seen from the front): short x, y, z (1/256 block), short u, v (0..4096 = 0..1 of the texture, v down),
 *         byte sky, sun, fire (light: 255 * sqrt(value); fire: 255 * sqrt(value / 2))
 * </pre>
 *
 * Light values: sky 1 = an open flat roof under the whole sky; sun 1 = full sun on a face turned to it (one bounce included);
 * fire 1 = one block from a campfire.
 */
public final class LobbyMesh {
    /** Surfaces: normal (see-through texture pixels are cut out), glows by itself, water, sways in the wind (also normal light), glass / ice (see-through). */
    public static final int NORMAL = 0, GLOW = 1, WATER = 2, SWAY = 3, GLASS = 4;
    /** What fits: pictures and quads of one place. */
    public static final int MOST_TEXTURES = 512, MOST_QUADS = 400_000;
    private static final int MAGIC = 0x4B4C4F31;

    public final String[] textures;
    public final int[] tints;
    public final int quads;
    /** Per quad. */
    public final short[] texture;
    public final byte[] surface;
    /** Per corner (4 per quad): x, y, z in blocks, u, v in 0..1 of its own texture. */
    public final float[] corners;
    /** Per corner: sky, sun, fire bytes as stored. */
    public final byte[] light;

    /** The arrays are used as they are: {@code light} may still be filled afterwards, before the mesh goes to the renderer. */
    public LobbyMesh(String[] textures, int[] tints, short[] texture, byte[] surface, float[] corners, byte[] light) {
        quads = texture.length;
        if (textures.length > MOST_TEXTURES || quads > MOST_QUADS || surface.length != quads || corners.length != quads * 20 || light.length != quads * 12) throw new IllegalArgumentException("not a lobby mesh");
        this.textures = textures;
        this.tints = tints;
        this.texture = texture;
        this.surface = surface;
        this.corners = corners;
        this.light = light;
    }

    private LobbyMesh(DataInputStream in) throws IOException {
        if (in.readInt() != MAGIC) throw new IOException("not a lobby mesh");
        int n = in.readInt();
        textures = new String[n];
        tints = new int[n];
        for (int i = 0; i < n; i++) { textures[i] = in.readUTF(); tints[i] = in.readInt(); }
        quads = in.readInt();
        if (n > MOST_TEXTURES || quads < 0 || quads > MOST_QUADS) throw new IOException("lobby mesh too big");
        texture = new short[quads];
        surface = new byte[quads];
        corners = new float[quads * 20];
        light = new byte[quads * 12];
        for (int q = 0, c = 0, l = 0; q < quads; q++) {
            texture[q] = in.readShort();
            surface[q] = in.readByte();
            for (int k = 0; k < 4; k++) {
                for (int i = 0; i < 3; i++) corners[c++] = in.readShort() / 256f;
                for (int i = 0; i < 2; i++) corners[c++] = in.readShort() / 4096f;
                in.readFully(light, l, 3);
                l += 3;
            }
        }
    }

    /** Reads a scene's blocks (not on the render thread: a few MB). */
    public static LobbyMesh load(String key) throws IOException {
        InputStream raw = LobbyMesh.class.getResourceAsStream("/assets/krovex-client/lobby/" + key + "/mesh.bin");
        if (raw == null) throw new IOException("no lobby scene " + key);
        return load(raw);
    }

    public static LobbyMesh load(InputStream raw) throws IOException {
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(new InflaterInputStream(raw), 1 << 16))) {
            return new LobbyMesh(in);
        }
    }
}
