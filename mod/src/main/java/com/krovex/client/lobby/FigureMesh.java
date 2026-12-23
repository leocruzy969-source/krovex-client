package com.krovex.client.lobby;

/**
 * One person (with cape, wings, hat, pet) ready to draw: quads in scene blocks with their light, and one small picture
 * that holds everything they wear. Built by {@link LobbyPeople}, drawn by the renderer with the same shader as the blocks.
 */
public final class FigureMesh {
    /** The picture is TEX x TEX: skin (0,0) 64x64, cape (64,0) 64x32, plain colours from (64,32) on, the outside of a fine cape (128,0) 120x192; HD skins are shrunk to fit. */
    public static final int TEX = 256;

    /** Straight ARGB, TEX x TEX. {@link #pixelsVersion} goes up when it changes (then, and only then, upload it again). */
    public final int[] pixels = new int[TEX * TEX];
    public int pixelsVersion;

    /** Vertices, 4 per quad, both sides drawn: x, y, z (scene blocks), u, v (0..1 of the picture). */
    public float[] vertices = new float[5 * 4 * 512];
    /** Light per vertex: sky, sun, fire (0..1, fire up to 2) as {@link #light} packs them. */
    public int[] lights = new int[4 * 512];
    public int count;                                    // vertices in use

    /** The soft round shadow on the ground: centre and radius in blocks; radius 0 = none. */
    public float shadowX, shadowY, shadowZ, shadowR;
    /** 0..1, for people who come and go. */
    public float alpha = 1;

    public void clear() { count = 0; }

    public void vertex(float x, float y, float z, float u, float v, int light) {
        if (count == lights.length) {
            vertices = java.util.Arrays.copyOf(vertices, vertices.length * 2);
            lights = java.util.Arrays.copyOf(lights, lights.length * 2);
        }
        int i = count * 5;
        vertices[i] = x;
        vertices[i + 1] = y;
        vertices[i + 2] = z;
        vertices[i + 3] = u;
        vertices[i + 4] = v;
        lights[count++] = light;
    }

    /**
     * The four bytes of a vertex colour, the same for blocks and people: R = sqrt(sky), G = sqrt(sun), B = sqrt(fire / 2),
     * A = 255 (or a special surface, see lobby.fsh: 0 = glows by itself, 1 = water). Packed as 0xAABBGGRR (little-endian RGBA8).
     */
    public static int light(float sky, float sun, float fire, int a) {
        return a << 24 | b(fire / 2) << 16 | b(sun) << 8 | b(sky);
    }

    private static int b(float v) { return Math.round(255 * (float) Math.sqrt(Math.clamp(v, 0f, 1f))); }
}
