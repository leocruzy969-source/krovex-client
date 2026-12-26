package com.krovex.client.features.skin3d;

import java.util.Arrays;

/**
 * Turns the outer pixels of one skin part into quads. Only arithmetic: no game classes, safe on any thread.
 * <p>
 * The pixels lie on the part's box as in Minecraft. Every corner is kept as its place on the body plus how far it moves
 * when the layer gets thicker: place + move * thickness, where move is (corner - middle) / half size on each axis. At
 * Minecraft's own swell that is exactly the flat layer, at 0 exactly the body, and walls at the edges of the box are
 * slanted and shared by both sides, so nothing gapes and nothing doubles.
 * <p>
 * Made are the outer faces, joined to rectangles, and walls towards empty neighbours. Nothing lies on the body itself.
 */
final class SkinShape {
    /** One corner: x, y, z on the body, x, y, z of the move (both in blocks), u, v. */
    static final int CORNER = 8, QUAD = CORNER * 4;
    /** Minecraft's skin shader leaves out everything under a tenth. */
    private static final int SEEN = 26;
    /** Joined faces reach this far (pixels) over their neighbours, so no gap can flicker where their corners do not meet. */
    private static final float OVER = 1 / 256f;

    private static final int EMPTY = 0, CLEAR = 1, SOLID = 2;
    // the six sides: axis * 2 + (1 at the high end); y points down, the front of a player is -z
    private static final int UP = 2, DOWN = 3, FRONT = 4, BACK = 5, RIGHT = 0;

    private final int[] pixels;
    private final int u, v;
    private final int[] size, from;
    private final int max;

    float[] corners = new float[QUAD * 64];
    byte[] sides = new byte[64];
    int count;

    private SkinShape(int[] pixels, int u, int v, int[] size, int[] from, int max) {
        this.pixels = pixels;
        this.u = u;
        this.v = v;
        this.size = size;
        this.from = from;
        this.max = max;
    }

    /** The quads of a box with its skin origin (u, v), its size and its low corner in pixels; null when there would be more than max. */
    static SkinShape of(int[] pixels, int u, int v, int[] size, int[] from, int max) {
        SkinShape s = new SkinShape(pixels, u, v, size, from, max);
        // see-through pixels last: what is behind them has to be there already
        for (int side = 0; side < 6; side++) if (!s.faces(side, SOLID) || !s.walls(side, SOLID)) return null;
        for (int side = 0; side < 6; side++) if (!s.faces(side, CLEAR) || !s.walls(side, CLEAR)) return null;
        s.corners = Arrays.copyOf(s.corners, s.count * QUAD);
        s.sides = Arrays.copyOf(s.sides, s.count);
        return s;
    }

    /** Skin column of a point on a side, x, y, z from the low corner of the box. */
    private float column(int side, float x, float z) {
        int w = size[0], d = size[2];
        return switch (side) {
            case RIGHT -> u + d - z;
            case UP, FRONT -> u + d + x;
            case DOWN -> u + d + w + x;
            case BACK -> u + 2 * d + 2 * w - x;
            default -> u + d + w + z;
        };
    }

    private float row(int side, float y, float z) {
        return side == UP || side == DOWN ? v + size[2] - z : v + size[2] + y;
    }

    private int pixel(int side, int[] at) {
        return pixels[(int) row(side, at[1] + .5f, at[2] + .5f) * 64 + (int) column(side, at[0] + .5f, at[2] + .5f)];
    }

    private int kind(int side, int[] at) {
        int a = pixel(side, at) >>> 24;
        return a < SEEN ? EMPTY : a == 255 ? SOLID : CLEAR;
    }

    private boolean faces(int side, int kind) {
        int n = side >> 1, a = n == 0 ? 2 : 0, b = n == 1 ? 2 : 1;
        int wide = size[a], high = size[b];
        boolean[] open = new boolean[wide * high];
        int[] at = new int[3];
        at[n] = (side & 1) == 0 ? 0 : size[n] - 1;
        for (int j = 0; j < high; j++) for (int i = 0; i < wide; i++) {
            at[a] = i;
            at[b] = j;
            open[j * wide + i] = kind(side, at) == kind;
        }
        float over = kind == SOLID ? OVER : 0;
        float[] lo = new float[3], hi = new float[3];
        lo[n] = hi[n] = (side & 1) == 0 ? 0 : size[n];
        for (int j = 0; j < high; j++) for (int i = 0; i < wide; i++) {
            if (!open[j * wide + i]) continue;
            int i1 = i + 1, j1 = j + 1;
            while (i1 < wide && open[j * wide + i1]) i1++;
            while (j1 < high && full(open, j1 * wide, i, i1)) j1++;
            for (int y = j; y < j1; y++) Arrays.fill(open, y * wide + i, y * wide + i1, false);
            lo[a] = i == 0 ? 0 : i - over;
            hi[a] = i1 == wide ? wide : i1 + over;
            lo[b] = j == 0 ? 0 : j - over;
            hi[b] = j1 == high ? high : j1 + over;
            if (!start(side)) return false;
            for (int k = 0; k < 4; k++) {
                float[] p = lo.clone();
                if (k == 1 || k == 2) p[a] = hi[a];
                if (k >= 2) p[b] = hi[b];
                corner(k, p, 1, column(side, p[0], p[2]), row(side, p[1], p[2]));
            }
            finish(side);
        }
        return true;
    }

    private static boolean full(boolean[] open, int row, int i, int i1) {
        while (i < i1) if (!open[row + i++]) return false;
        return true;
    }

    /** From the body up to the outer face, wherever a pixel ends. */
    private boolean walls(int side, int kind) {
        int n = side >> 1;
        int[] at = new int[3];
        for (int to = 0; to < 6; to++) {
            int d = to >> 1;
            if (d == n) continue;
            int s = 3 - n - d;                                    // the wall runs along this axis
            at[n] = (side & 1) == 0 ? 0 : size[n] - 1;
            for (int i = 0; i < size[d]; i++) {
                at[d] = i;
                for (int j = 0; j < size[s]; ) {
                    at[s] = j;
                    int first = j++;
                    if (!ends(side, at, to, kind)) continue;
                    int colour = pixel(side, at);
                    // a longer wall only in one colour: on a slanted wall the pixels would not meet those of the face
                    for (; j < size[s]; j++) {
                        at[s] = j;
                        if (!ends(side, at, to, kind) || pixel(side, at) != colour) break;
                    }
                    if (!start(to)) return false;
                    for (int k = 0; k < 4; k++) {
                        float[] p = new float[3];
                        boolean outer = k == 1 || k == 2, end = k >= 2;
                        p[n] = (side & 1) == 0 ? 0 : size[n];
                        p[d] = i + (to & 1);
                        p[s] = end ? j : first;
                        float[] in = p.clone();                   // the picture: well inside the pixel, all of it the same colour
                        in[d] = i + ((to & 1) == 1 == outer ? .9f : .1f);
                        in[s] = end ? j - .1f : first + .1f;
                        corner(k, p, outer ? 1 : 0, column(side, in[0], in[2]), row(side, in[1], in[2]));
                    }
                    finish(to);
                }
            }
        }
        return true;
    }

    /** Is this pixel of that kind, and does the layer end behind it in this direction? Over an edge the next side goes on. */
    private boolean ends(int side, int[] at, int to, int kind) {
        if (kind(side, at) != kind) return false;
        int d = to >> 1, old = at[d], next = old + ((to & 1) == 0 ? -1 : 1);
        int beside;
        if (next < 0 || next >= size[d]) beside = kind(to, at);
        else {
            at[d] = next;
            beside = kind(side, at);
            at[d] = old;
        }
        return kind == SOLID ? beside != SOLID : beside == EMPTY;   // the edge of a solid pixel is seen through clear ones
    }

    private boolean start(int side) {
        if (count >= max) return false;
        if (count == sides.length) {
            corners = Arrays.copyOf(corners, corners.length * 2);
            sides = Arrays.copyOf(sides, sides.length * 2);
        }
        sides[count] = (byte) side;
        return true;
    }

    private void corner(int k, float[] p, int moves, float column, float row) {
        int o = count * QUAD + k * CORNER;
        for (int i = 0; i < 3; i++) {
            corners[o + i] = (from[i] + p[i]) / 16;
            corners[o + 3 + i] = moves * (2 * p[i] / size[i] - 1) / 16;
        }
        corners[o + 6] = column / 64;
        corners[o + 7] = row / 64;
    }

    /** Turns the corners so that they go round as Minecraft's do (the light is picked by it). */
    private void finish(int side) {
        int o = count * QUAD, n = side >> 1, a = (n + 1) % 3, b = (n + 2) % 3;
        float a1 = at(o, 1, a) - at(o, 0, a), b1 = at(o, 1, b) - at(o, 0, b);
        float a2 = at(o, 2, a) - at(o, 0, a), b2 = at(o, 2, b) - at(o, 0, b);
        if (a1 * b2 - b1 * a2 > 0 != ((side & 1) == 1))
            for (int i = 0; i < CORNER; i++) {
                float keep = corners[o + CORNER + i];
                corners[o + CORNER + i] = corners[o + 3 * CORNER + i];
                corners[o + 3 * CORNER + i] = keep;
            }
        count++;
    }

    private float at(int o, int k, int axis) {
        int c = o + k * CORNER + axis;
        return corners[c] + corners[c + 3] * .5f;
    }
}
