package com.krovex.client.lobby;

import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.List;
import org.joml.FrustumIntersection;
import org.joml.Matrix4f;
import org.lwjgl.system.MemoryUtil;

/**
 * Turns blocks and people into vertices for the graphics card: x, y, z, u, v as floats and four light bytes (24 bytes, the
 * game's POSITION_TEXTURE_COLOR), four per quad. Plain maths without the game.
 */
final class LobbyGeometry {
    static final int VERTEX = 24;

    /** Side of the pieces a place is cut into, in blocks: pieces that are not in the picture are not drawn. */
    private static final int PIECE = 16;
    /** How far corners get out of their place: plants sway a little, and see {@link LobbyLayers}. */
    private static final float ROOM = .06f + LobbyLayers.FURTHEST;

    /**
     * The vertices of a scene: first {@code solid} quads of blocks, then {@code clear} quads of water and glass (far ones first).
     * Piece i of the solid ones = the quads {@code from[i]} to {@code from[i + 1]}, inside the box {@code boxes[i * 6 ...]}
     * (lowest x, y, z, highest x, y, z). Pieces that follow each other are neighbours. {@code data} is outside the Java heap:
     * {@link #free} it on every way out.
     */
    record Blocks(ByteBuffer data, int solid, int clear, float water, int[] from, float[] boxes) {
        /** The same without the vertices, when the graphics card has them. */
        Blocks sent() { return new Blocks(null, solid, clear, water, from, boxes); }
        void free() { MemoryUtil.memFree(data); }
    }

    private LobbyGeometry() {}

    static Blocks blocks(LobbyMesh m, LobbyAtlas atlas, LobbyCam seen) {
        long[] solid = new long[m.quads], clear = new long[m.quads];        // what they are sorted by, and in the low 24 bits the quad
        int solids = 0, clears = 0;
        double level = 0, area = 0;
        float x0 = Float.MAX_VALUE, y0 = x0, z0 = x0;
        for (int i = 0; i < m.corners.length; i += 5) {
            x0 = Math.min(x0, m.corners[i]);
            y0 = Math.min(y0, m.corners[i + 1]);
            z0 = Math.min(z0, m.corners[i + 2]);
        }
        boolean[] flat = new boolean[m.quads];
        for (int q = 0; q < m.quads; q++) flat[q] = clear(m.surface[q]);
        LobbyLayers layers = LobbyLayers.of(m, flat, seen);     // so that faces in the same spot do not flicker
        for (int q = 0; q < m.quads; q++) {
            if (layers.push() != null && Float.isNaN(layers.push()[q * 3])) continue;
            int c = q * 20;
            float x = (m.corners[c] + m.corners[c + 10]) / 2, y = (m.corners[c + 1] + m.corners[c + 11]) / 2, z = (m.corners[c + 2] + m.corners[c + 12]) / 2;
            if (!clear(m.surface[q])) {
                solid[solids++] = (spread((int) (x - x0) / PIECE) << 2 | spread((int) (y - y0) / PIECE) << 1 | spread((int) (z - z0) / PIECE)) << 24 | q;
                continue;
            }
            float dx = x - seen.ex(), dy = y - seen.ey(), dz = z - seen.ez();
            clear[clears++] = (long) (1e6f - Math.min(1e6f, (dx * dx + dy * dy + dz * dz) * 4)) << 24 | q;
            if (m.surface[q] != LobbyMesh.WATER || Math.abs(m.corners[c + 1] - m.corners[c + 11]) > .01f || Math.abs(m.corners[c + 1] - m.corners[c + 6]) > .01f) continue;
            double a = Math.abs((m.corners[c + 10] - m.corners[c]) * (m.corners[c + 12] - m.corners[c + 2]));
            level += m.corners[c + 1] * a;
            area += a;
        }
        Arrays.sort(solid, 0, solids);
        Arrays.sort(clear, 0, clears);
        int[] from = new int[solids + 1];
        float[] boxes = new float[solids * 6];
        ByteBuffer out = MemoryUtil.memAlloc(Math.max(1, m.quads) * 4 * VERTEX);
        try {
            int pieces = solid(out, m, atlas, layers, solid, solids, from, boxes);
            for (int i = 0; i < clears; i++) quad(out, m, atlas, null, (int) (clear[i] & 0xFFFFFF));
            return new Blocks(out.flip(), solids, clears, area > 0 ? (float) (level / area) : Float.NaN, Arrays.copyOf(from, pieces + 1), Arrays.copyOf(boxes, pieces * 6));
        } catch (Throwable e) {
            MemoryUtil.memFree(out);
            throw e;
        }
    }

    /** Writes the sorted quads and fills in the pieces they are in; returns how many pieces. */
    private static int solid(ByteBuffer out, LobbyMesh m, LobbyAtlas atlas, LobbyLayers layers, long[] solid, int solids, int[] from, float[] boxes) {
        int pieces = 0;
        for (int i = 0; i < solids; i++) {
            if (i == 0 || solid[i] >> 24 != solid[i - 1] >> 24) {
                Arrays.fill(boxes, pieces * 6, pieces * 6 + 3, Float.MAX_VALUE);
                Arrays.fill(boxes, pieces * 6 + 3, pieces * 6 + 6, -Float.MAX_VALUE);
                from[pieces++] = i;
            }
            int q = (int) (solid[i] & 0xFFFFFF), b = pieces * 6 - 6;
            quad(out, m, atlas, layers, q);
            for (int k = 0; k < 4; k++) for (int j = 0; j < 3; j++) {
                float v = m.corners[q * 20 + k * 5 + j];
                boxes[b + j] = Math.min(boxes[b + j], v - ROOM);
                boxes[b + 3 + j] = Math.max(boxes[b + 3 + j], v + ROOM);
            }
        }
        from[pieces] = solids;
        return pieces;
    }

    /** The low 12 bits with two empty bits after each: x, y and z put together like this keep neighbours close in the row. */
    private static long spread(int v) {
        long out = 0;
        for (int i = 0; i < 12; i++) out |= (long) (v >> i & 1) << i * 3;
        return out;
    }

    /**
     * The pieces a camera sees, as {first quad, quads} runs in {@code runs}; returns how many. {@code seen} = its matrix;
     * nothing that is wholly below {@code above} is asked for (the mirror picture of the water).
     */
    static int runs(Blocks b, Matrix4f seen, float above, int[] runs) {
        FrustumIntersection view = new FrustumIntersection(seen, false);
        int n = 0;
        for (int i = 0, k = 0; i < b.from.length - 1; i++, k += 6) {
            if (b.boxes[k + 4] < above || !view.testAab(b.boxes[k], b.boxes[k + 1], b.boxes[k + 2], b.boxes[k + 3], b.boxes[k + 4], b.boxes[k + 5])) continue;
            int first = b.from[i], quads = b.from[i + 1] - first;
            if (n > 0 && runs[n * 2 - 2] + runs[n * 2 - 1] == first) runs[n * 2 - 1] += quads;
            else { runs[n * 2] = first; runs[n * 2 + 1] = quads; n++; }
        }
        return n;
    }

    private static boolean clear(byte surface) { return surface == LobbyMesh.WATER || surface == LobbyMesh.GLASS; }

    private static void quad(ByteBuffer out, LobbyMesh m, LobbyAtlas atlas, LobbyLayers layers, int q) {
        int t = m.texture[q], c = q * 20, l = q * 12;
        float u0 = atlas.uv[t * 4], v0 = atlas.uv[t * 4 + 1], du = atlas.uv[t * 4 + 2], dv = atlas.uv[t * 4 + 3];
        float low = Float.MAX_VALUE, high = -Float.MAX_VALUE;
        for (int k = 0; k < 4; k++) { low = Math.min(low, m.corners[c + k * 5 + 1]); high = Math.max(high, m.corners[c + k * 5 + 1]); }
        float[] push = layers == null ? null : layers.push();
        float px = push == null ? 0 : push[q * 3], py = push == null ? 0 : push[q * 3 + 1], pz = push == null ? 0 : push[q * 3 + 2];
        String name = m.surface[q] == LobbyMesh.SWAY || m.surface[q] == LobbyMesh.GLOW ? m.textures[t] : "";
        int plain = m.surface[q] == LobbyMesh.GLOW ? name.endsWith("_fire") || name.endsWith("fire_0") || name.endsWith("fire_1") ? FLAME : 0 : facing(m.corners, c, layers != null && layers.side() != null && layers.side()[q]);
        // leaves and the upper half of tall plants move as a whole, things that hang move at the bottom, plants at the top
        boolean all = name.contains("leaves") || name.endsWith("_top"), hangs = name.contains("vine") || name.contains("roots");
        for (int k = 0; k < 4; k++, c += 5, l += 3) {
            float y = m.corners[c + 1];
            int kind = switch (m.surface[q]) {
                case LobbyMesh.WATER -> 1;
                case LobbyMesh.SWAY -> all || (hangs ? y < high - .01f : y > low + .01f) ? 3 : 2;
                default -> plain;
            };
            out.putFloat(m.corners[c] + px).putFloat(y + py).putFloat(m.corners[c + 2] + pz)
                    .putFloat(u0 + du * m.corners[c + 3]).putFloat(v0 + dv * m.corners[c + 4])
                    .put(m.light[l]).put(m.light[l + 1]).put(m.light[l + 2]).put((byte) kind);
        }
    }

    /** Up, down, +x, -x, +z, -z as {@link #facing} counts, and the numbers for the same ways when only that side is drawn. */
    private static final int[] STRAIGHT = {64, 124, 119, 9, 69, 59}, SIDE = {65, 4, 120, 10, 80, 70};

    /** The last light byte of a flame: it glows, and is gone when its fire is out. */
    private static final int FLAME = 127;

    /**
     * Which way a quad faces as a number 4..124 (lobby.vsh reads it): the octahedron around the origin laid flat, 11 x 11 steps.
     * {@code side} = it is exactly straight and only drawn from the side it faces: six numbers of their own say that
     * (the same six as in lobby.vsh); a slanted quad that would get one of them takes the straight one next to it.
     */
    static int facing(float[] c, int at, boolean side) {
        float ax = c[at + 5] - c[at], ay = c[at + 6] - c[at + 1], az = c[at + 7] - c[at + 2], bx = c[at + 15] - c[at], by = c[at + 16] - c[at + 1], bz = c[at + 17] - c[at + 2];
        float x = ay * bz - az * by, y = az * bx - ax * bz, z = ax * by - ay * bx, all = Math.abs(x) + Math.abs(y) + Math.abs(z);
        if (all < 1e-9f) return 4 + 60;                     // no area: up
        x /= all;
        z /= all;
        if (y < 0) {
            float u = (1 - Math.abs(z)) * (x < 0 ? -1 : 1);
            z = (1 - Math.abs(x)) * (z < 0 ? -1 : 1);
            x = u;
        }
        int n = 4 + Math.round((x + 1) * 5) * 11 + Math.round((z + 1) * 5);
        for (int i = 0; i < STRAIGHT.length; i++) if (n == (side ? STRAIGHT : SIDE)[i]) return (side ? SIDE : STRAIGHT)[i];
        return n;
    }

    /** Adds one person; {@code out} must have room for {@code f.count} vertices. */
    static void person(ByteBuffer out, FigureMesh f) {
        int solid = 128 + Math.round(127 * Math.clamp(f.alpha, 0f, 1f));
        for (int i = 0, v = 0; i < f.count; i++, v += 5) {
            int light = f.lights[i];
            out.putFloat(f.vertices[v]).putFloat(f.vertices[v + 1]).putFloat(f.vertices[v + 2]).putFloat(f.vertices[v + 3]).putFloat(f.vertices[v + 4])
                    .put((byte) light).put((byte) (light >> 8)).put((byte) (light >> 16)).put((byte) (light >>> 24 == 255 ? solid : light >>> 24));
        }
    }

    /** Adds the moving parts of things; {@code first} = the atlas number of their first picture. */
    static void props(ByteBuffer out, PropMesh p, LobbyAtlas atlas, int first) {
        for (int i = 0, c = 0; i < p.quads * 4; i++, c += 5) {
            int t = (first + p.texture[i / 4]) * 4, light = p.lights[i];
            out.putFloat(p.corners[c]).putFloat(p.corners[c + 1]).putFloat(p.corners[c + 2])
                    .putFloat(atlas.uv[t] + atlas.uv[t + 2] * p.corners[c + 3]).putFloat(atlas.uv[t + 1] + atlas.uv[t + 3] * p.corners[c + 4])
                    .put((byte) light).put((byte) (light >> 8)).put((byte) (light >> 16)).put((byte) (light >>> 24));
        }
    }

    /** The soft shadows on the ground under people, for the lobby_air shader; returns the quads added. */
    static int shadows(ByteBuffer out, List<FigureMesh> people, float r, float g, float b) {
        int n = 0;
        for (FigureMesh f : people) {
            if (f.shadowR <= 0 || f.alpha <= 0) continue;
            float x = f.shadowX, y = f.shadowY + .012f, z = f.shadowZ, s = f.shadowR * 1.45f;
            int c = LobbyAir.rgba(r, g, b, .85f * f.alpha);
            LobbyAir.vertex(out, x - s, y, z - s, 0, 0, c);
            LobbyAir.vertex(out, x - s, y, z + s, 0, 1, c);
            LobbyAir.vertex(out, x + s, y, z + s, 1, 1, c);
            LobbyAir.vertex(out, x + s, y, z - s, 1, 0, c);
            n++;
        }
        return n;
    }
}
