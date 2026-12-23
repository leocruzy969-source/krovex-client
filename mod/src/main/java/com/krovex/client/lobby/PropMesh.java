package com.krovex.client.lobby;

import java.util.Arrays;

/**
 * Things that move or change (a swinging bell, a snow pile, a hit dummy): quads with block pictures, written anew every
 * frame into the same arrays. Filled by {@code lobby.things}, drawn by the renderer like blocks. Render thread.
 */
public final class PropMesh {
    /** x, y, z in scene blocks; u, v in 0..1 of the quad's own picture (v down). Four per quad, both sides are drawn. */
    public float[] corners = new float[20 * 256];
    /** Light per corner, packed by {@link FigureMesh#light} (last argument 255 = a normal surface, 0 = glows by itself). */
    public int[] lights = new int[4 * 256];
    /** Per quad: index into {@code LobbyThings.TEXTURES}. */
    public short[] texture = new short[256];
    public int quads;
    private int at;

    public void clear() { quads = at = 0; }

    /** Starts a quad; exactly four {@link #corner} calls follow. */
    public void quad(int picture) {
        if (quads == texture.length) {
            texture = Arrays.copyOf(texture, quads * 2);
            corners = Arrays.copyOf(corners, quads * 40);
            lights = Arrays.copyOf(lights, quads * 8);
        }
        texture[quads++] = (short) picture;
    }

    public void corner(float x, float y, float z, float u, float v, int light) {
        int i = at * 5;
        corners[i] = x;
        corners[i + 1] = y;
        corners[i + 2] = z;
        corners[i + 3] = u;
        corners[i + 4] = v;
        lights[at++] = light;
    }
}
