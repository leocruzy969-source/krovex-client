package com.krovex.client.lobby;

import java.util.Arrays;

/**
 * Faces of a place that lie in the same spot (both sides of a flat leaf, the green edge on the side of a grass block, snow on
 * leaves) are equally far away for the graphics card: which one it shows changes from pixel to pixel and with every small move
 * of the camera, so they flicker. This finds them. The two sides of something straight and flat are each only drawn from their
 * own side; the others are pushed out along the way they face: a hair up close, a little more far away, where depth is
 * coarser. Plain maths without the game, any thread.
 *
 * @param push three numbers for every quad: what to add to its corners (the first one NaN = leave it out: another one with the
 *             same picture is in its place already); null = nothing moves
 * @param side the quads that are only drawn from the side they face, because another one is at their back; null = none.
 *             All others are seen from both sides: a thin bar may be a single quad
 */
record LobbyLayers(float[] push, boolean[] side) {

    /** Faces this close to each other count as one spot, in 1/256 block; and how much they must cover each other. */
    private static final int CLOSE = 3, COVER = 3;
    /** How big the squares are that faces are sorted into, in 1/256 block (4 blocks). */
    private static final int CELL = 1024;
    /** The most layers on top of each other, and the most one layer is pushed. */
    private static final int MOST = 3;
    private static final float STEP = 1 / 40f;
    /** No face moves further than this. */
    static final float FURTHEST = MOST * STEP;

    /**
     * Looks through a place; {@code skip} = the quads that do not count (water and glass), {@code seen} = the usual camera.
     */
    static LobbyLayers of(LobbyMesh m, boolean[] skip, LobbyCam seen) {
        int n = m.quads;
        float[] low = {Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE};
        for (int i = 0; i < m.corners.length; i += 5) for (int j = 0; j < 3; j++) low[j] = Math.min(low[j], m.corners[i + j]);
        int[] box = new int[n * 5];                         // place on its axis, then the rectangle on the two others
        byte[] way = new byte[n];                           // 0 = slanted; 1, 2, 3 = it faces +x, +y, +z; negative = the other way
        long[] keys = new long[n * 5 / 4 + 16];
        int count = 0;
        for (int q = 0; q < n; q++) {
            if (skip[q] || (way[q] = way(m.corners, q * 20)) == 0) continue;
            int axis = Math.abs(way[q]) - 1, a = axis == 0 ? 1 : 0, b = axis == 2 ? 1 : 2, at = q * 5;
            box[at] = Math.round((m.corners[q * 20 + axis] - low[axis]) * 256);
            box[at + 1] = box[at + 2] = Integer.MAX_VALUE;
            for (int k = 0; k < 4; k++) {
                int u = Math.round((m.corners[q * 20 + k * 5 + a] - low[a]) * 256), v = Math.round((m.corners[q * 20 + k * 5 + b] - low[b]) * 256);
                box[at + 1] = Math.min(box[at + 1], u);
                box[at + 2] = Math.min(box[at + 2], v);
                box[at + 3] = Math.max(box[at + 3], u);
                box[at + 4] = Math.max(box[at + 4], v);
            }
            for (int u = box[at + 1] / CELL; u <= (box[at + 3] - 1) / CELL; u++) for (int v = box[at + 2] / CELL; v <= (box[at + 4] - 1) / CELL; v++) {
                if (count == keys.length) keys = Arrays.copyOf(keys, count * 2);
                keys[count++] = ((((long) axis << 9 | u & 511) << 9 | v & 511) << 18 | box[at] & 0x3FFFF) << 20 | q;
            }
        }
        Arrays.sort(keys, 0, count);

        // {lower, upper, whether that order matters} for two that face the same way; those that face away from each other only have to come off the spot
        int[] pairs = new int[256];
        int found = 0;
        byte[] layer = new byte[n];
        boolean[] gone = twins(m, skip, way);
        boolean any = gone != null;
        boolean[] side = null;
        for (int i = 0; i < count; i++) for (int j = i + 1; j < count && keys[j] >> 38 == keys[i] >> 38; j++) {
            int q = (int) keys[i] & 0xFFFFF, r = (int) keys[j] & 0xFFFFF, a = q * 5, b = r * 5;
            if (box[b] - box[a] > CLOSE) break;
            if (gone != null && (gone[q] || gone[r])) continue;
            if (Math.min(box[a + 3], box[b + 3]) - Math.max(box[a + 1], box[b + 1]) < COVER || Math.min(box[a + 4], box[b + 4]) - Math.max(box[a + 2], box[b + 2]) < COVER) continue;
            if (way[q] != way[r]) {
                if (backs(m, box, q, r)) {
                    if (side == null) side = new boolean[n];
                    side[q] = side[r] = true;
                    continue;
                }
                layer[q] = layer[r] = 1;
                any = true;
                continue;
            }
            any = true;
            if (found + 3 > pairs.length) pairs = Arrays.copyOf(pairs, found * 2);
            int first = above(m, box, way[q], q, r);
            pairs[found++] = first >= 0 ? r : q;
            pairs[found++] = first >= 0 ? q : r;
            pairs[found++] = first == 0 ? 0 : 1;
        }
        float[] normals = new float[n * 3];                  // of the slanted ones
        int[] slant = slanted(m, skip, way, gone, normals);
        for (int i = 0; i < slant.length; i += 3) {
            any = true;
            int q = slant[i], r = slant[i + 1];
            if (slant[i + 2] == 0) { layer[q] = (byte) Math.max(1, layer[q]); layer[r] = (byte) Math.max(1, layer[r]); continue; }
            if (found + 3 > pairs.length) pairs = Arrays.copyOf(pairs, found * 2);
            pairs[found++] = q;
            pairs[found++] = r;
            pairs[found++] = slant[i + 2] - 1;
        }
        if (!any) return new LobbyLayers(null, side);
        order(pairs, found, layer);

        float[] push = new float[n * 3];
        for (int q = 0; q < n; q++) {
            if (gone != null && gone[q]) { push[q * 3] = Float.NaN; continue; }
            if (layer[q] == 0) continue;
            int c = q * 20;
            float dx = m.corners[c] - seen.ex(), dy = m.corners[c + 1] - seen.ey(), dz = m.corners[c + 2] - seen.ez();
            double far = Math.sqrt(dx * dx + dy * dy + dz * dz) + 15;                // one can walk away from the usual place
            float step = (float) Math.clamp(1e-5 * far * far, 1 / 128., STEP);
            if (way[q] != 0) push[q * 3 + Math.abs(way[q]) - 1] = Math.signum(way[q]) * layer[q] * step;
            else for (int j = 0; j < 3; j++) push[q * 3 + j] = normals[q * 3 + j] * layer[q] * step;
        }
        return new LobbyLayers(push, side);
    }

    /**
     * The second of two quads with the same picture between the same four corners: plants are made of both sides of a leaf, and
     * from either side one of them is enough. Straight blocks keep both (see {@link #backs}). Null when there are none.
     */
    private static boolean[] twins(LobbyMesh m, boolean[] skip, byte[] way) {
        long[] keys = new long[m.quads];
        int count = 0;
        for (int q = 0; q < m.quads; q++) if (!skip[q] && (way[q] == 0 || !plain(m, q))) {
            long sum = m.texture[q];
            for (int k = 0; k < 4; k++) {                   // the same for every order of the corners
                long c = 0;
                for (int j = 0; j < 3; j++) c = c * 1_000_003 + Math.round(m.corners[q * 20 + k * 5 + j] * 256);
                sum += (c ^ c >>> 29) * 0x9E3779B97F4A7C15L;
            }
            keys[count++] = (sum ^ sum >>> 31) << 20 | q;
        }
        Arrays.sort(keys, 0, count);
        boolean[] gone = null;
        for (int i = 1; i < count; i++) {
            if (keys[i] >> 20 != keys[i - 1] >> 20) continue;
            int q = (int) keys[i] & 0xFFFFF, r = (int) keys[i - 1] & 0xFFFFF;
            if (m.texture[q] != m.texture[r] || m.surface[q] != m.surface[r] || !same(m.corners, q * 20, r * 20)) continue;
            if (gone == null) gone = new boolean[m.quads];
            gone[q] = true;
        }
        return gone;
    }

    /** Whether every corner of one quad is a corner of the other. */
    private static boolean same(float[] c, int a, int b) {
        for (int k = 0; k < 4; k++) {
            boolean there = false;
            for (int l = 0; l < 4; l++) {
                there |= Math.abs(c[a + k * 5] - c[b + l * 5]) + Math.abs(c[a + k * 5 + 1] - c[b + l * 5 + 1]) + Math.abs(c[a + k * 5 + 2] - c[b + l * 5 + 2]) < .003f;
            }
            if (!there) return false;
        }
        return true;
    }

    /** Whether only normal light falls on it: then the shader knows which way it faces, see LobbyGeometry.quad. */
    private static boolean plain(LobbyMesh m, int q) { return m.surface[q] == LobbyMesh.NORMAL; }

    /** Whether these two, which face away from each other, are the two sides of one thing: each has the other one at its whole back. */
    private static boolean backs(LobbyMesh m, int[] box, int q, int r) {
        if (!plain(m, q) || !plain(m, r)) return false;
        for (int k = 1; k < 5; k++) if (Math.abs(box[q * 5 + k] - box[r * 5 + k]) > COVER) return false;
        return true;
    }

    /** More slanted quads than this are left as they are: looking at them would take too long. */
    private static final int MOST_SLANTED = 20_000;

    /**
     * The same search for blocks that stand at an angle: three numbers for each pair that covers each other in one plane, {lower,
     * upper, 1 or 2} when both face the same way (2 = that order matters), {one, other, 0} when they face away from each other. Fills in which way they face.
     */
    private static int[] slanted(LobbyMesh m, boolean[] skip, byte[] way, boolean[] gone, float[] normals) {
        int count = 0, found = 0;
        long[] keys = new long[MOST_SLANTED];
        float[] c = m.corners;
        for (int q = 0; q < m.quads; q++) {
            if (skip[q] || way[q] != 0 || m.surface[q] == LobbyMesh.SWAY || gone != null && gone[q] || !normal(c, q * 20, normals, q * 3)) continue;
            if (count == MOST_SLANTED) return new int[0];
            float low = Math.min(Math.min(c[q * 20], c[q * 20 + 5]), Math.min(c[q * 20 + 10], c[q * 20 + 15]));
            keys[count++] = (long) ((low + 4096) * 256) << 20 | q;               // from west to east
        }
        Arrays.sort(keys, 0, count);
        int[] out = new int[96];
        for (int i = 0; i < count; i++) {
            int q = (int) keys[i] & 0xFFFFF, a = q * 20;
            long end = (long) ((Math.max(Math.max(c[a], c[a + 5]), Math.max(c[a + 10], c[a + 15])) + 4096) * 256);
            for (int j = i + 1; j < count && keys[j] >> 20 <= end; j++) {
                int r = (int) keys[j] & 0xFFFFF, b = r * 20;
                float same = normals[q * 3] * normals[r * 3] + normals[q * 3 + 1] * normals[r * 3 + 1] + normals[q * 3 + 2] * normals[r * 3 + 2];
                if (Math.abs(same) < .9998f) continue;
                float off = 0;                              // how far the second one is in front of the first
                for (int k = 0; k < 3; k++) off += ((c[b + k] + c[b + 10 + k]) - (c[a + k] + c[a + 10 + k])) / 2 * normals[q * 3 + k];
                if (Math.abs(off) > CLOSE / 256f || !cover(c, a, b, normals, q * 3) || !cover(c, b, a, normals, r * 3)) continue;
                if (found + 3 > out.length) out = Arrays.copyOf(out, found * 2);
                float s = area(c, a), t = area(c, b);
                int first = Math.abs(off) > .0005f ? off < 0 ? 1 : -1 : s < t * MUCH ? 1 : t < s * MUCH ? -1 : 0;
                out[found++] = first >= 0 ? r : q;
                out[found++] = first >= 0 ? q : r;
                out[found++] = same < 0 ? 0 : first == 0 ? 1 : 2;
            }
        }
        return Arrays.copyOf(out, found);
    }

    /** Whether no edge of quad {@code a} has all of {@code b} on its outside (both lie in one plane). */
    private static boolean cover(float[] c, int a, int b, float[] n, int at) {
        for (int k = 0; k < 4; k++) {
            int p = a + k * 5, r = a + (k + 1) % 4 * 5;
            float ex = c[r] - c[p], ey = c[r + 1] - c[p + 1], ez = c[r + 2] - c[p + 2], len = (float) Math.sqrt(ex * ex + ey * ey + ez * ez);
            if (len < 1e-4f) continue;
            float ix = (n[at + 1] * ez - n[at + 2] * ey) / len, iy = (n[at + 2] * ex - n[at] * ez) / len, iz = (n[at] * ey - n[at + 1] * ex) / len;       // to the inside
            float most = -Float.MAX_VALUE;
            for (int l = 0; l < 4; l++) most = Math.max(most, (c[b + l * 5] - c[p]) * ix + (c[b + l * 5 + 1] - c[p + 1]) * iy + (c[b + l * 5 + 2] - c[p + 2]) * iz);
            if (most < COVER / 256f) return false;
        }
        return true;
    }

    /** The way a quad faces, one long; false when it has no size. */
    private static boolean normal(float[] c, int at, float[] out, int to) {
        float ax = c[at + 10] - c[at], ay = c[at + 11] - c[at + 1], az = c[at + 12] - c[at + 2], bx = c[at + 15] - c[at + 5], by = c[at + 16] - c[at + 6], bz = c[at + 17] - c[at + 7];
        float x = ay * bz - az * by, y = az * bx - ax * bz, z = ax * by - ay * bx, len = (float) Math.sqrt(x * x + y * y + z * z);
        if (len < 1e-6f) return false;
        out[to] = x / len;
        out[to + 1] = y / len;
        out[to + 2] = z / len;
        return true;
    }

    private static float area(float[] c, int at) {
        float x = c[at + 10] - c[at], y = c[at + 11] - c[at + 1], z = c[at + 12] - c[at + 2], u = c[at + 15] - c[at + 5], v = c[at + 16] - c[at + 6], w = c[at + 17] - c[at + 7];
        return Math.round(((x * x + y * y + z * z) * (u * u + v * v + w * w)) * 1000);
    }

    /**
     * Gives every quad its layer: over those it has to be on top of, and never the same one as another that covers it. For most
     * pairs it does not matter who is on top; a ring of pieces that all touch the next one so needs two or three layers, not one each.
     */
    private static void order(int[] pairs, int found, byte[] layer) {
        long[] by = new long[found / 3 * 2];                 // every pair from both sides, sorted by quad
        int n = 0;
        for (int i = 0; i < found; i += 3) {
            by[n++] = (long) pairs[i + 1] << 24 | (long) pairs[i] << 2 | (pairs[i + 2] == 1 ? 1 : 0);
            if (pairs[i + 2] == 0) by[n++] = (long) pairs[i] << 24 | (long) pairs[i + 1] << 2;
        }
        Arrays.sort(by, 0, n);
        byte[] least = layer.clone();
        for (int round = 0; round < 4; round++) for (int i = 0, j; i < n; i = j) {
            int q = (int) (by[i] >> 24), low = least[q], used = 0;
            for (j = i; j < n && by[j] >> 24 == q; j++) {
                int other = (int) by[j] >> 2 & 0x3FFFFF;
                if ((by[j] & 1) == 1) low = Math.max(low, layer[other] + 1);
                else if (other < q) used |= 1 << layer[other];
            }
            while (low < MOST && (used >> low & 1) == 1) low++;
            layer[q] = (byte) Math.min(MOST, low);
        }
    }

    /** Less than this part of the size of the other one = clearly smaller: a detail that is laid over it. */
    private static final float MUCH = .6f;

    /** 1 when {@code q} belongs on top of {@code r}, which faces the same way (it is in front already, is laid over something, or is much smaller), -1 the other way round, 0 when it does not matter. */
    private static int above(LobbyMesh m, int[] box, byte way, int q, int r) {
        int front = (box[q * 5] - box[r * 5]) * way;
        if (front != 0) return front > 0 ? 1 : -1;
        boolean a = m.textures[m.texture[q]].endsWith("_overlay"), b = m.textures[m.texture[r]].endsWith("_overlay");
        if (a != b) return a ? 1 : -1;
        long s = size(box, q * 5), t = size(box, r * 5);
        return s < t * MUCH ? 1 : t < s * MUCH ? -1 : 0;
    }

    private static long size(int[] box, int at) { return (long) (box[at + 3] - box[at + 1]) * (box[at + 4] - box[at + 2]); }

    /** Which way a quad faces: 1, 2, 3 = straight to +x, +y, +z, negative = the other way, 0 = slanted. */
    static byte way(float[] c, int at) {
        for (int j = 0; j < 3; j++) {
            float v = c[at + j];
            if (Math.abs(c[at + 5 + j] - v) > .0005f || Math.abs(c[at + 10 + j] - v) > .0005f || Math.abs(c[at + 15 + j] - v) > .0005f) continue;
            int a = (j + 1) % 3, b = (j + 2) % 3;
            float turn = (c[at + 10 + a] - c[at + a]) * (c[at + 15 + b] - c[at + 5 + b]) - (c[at + 10 + b] - c[at + b]) * (c[at + 15 + a] - c[at + 5 + a]);
            return (byte) (Math.abs(turn) < 1e-7f ? 0 : turn > 0 ? j + 1 : -j - 1);
        }
        return 0;
    }
}
