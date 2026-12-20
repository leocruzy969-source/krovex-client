package com.krovex.client.gui.kx.screens.title;

import java.util.function.BooleanSupplier;
import java.util.stream.IntStream;

import static com.krovex.client.gui.kx.screens.title.SceneBlocks.*;

/**
 * Takes a picture of a {@link SceneWorld}: one ray per pixel through the blocks, with the real block textures, shadows
 * from the sun or moon, soft corner shading, light that gets lost under trees, clear water (what is under it, what it
 * mirrors, waves) and haze with distance. Runs on the processor, off the game thread, so it looks the same on every
 * graphics card and never clashes with other mods. The sky stays see-through: {@link SceneRenderer} draws it live.
 */
final class SceneTracer {
    private static final int W = SceneWorld.W, H = SceneWorld.H, D = SceneWorld.D;
    /** Water stands a little lower than a full block. */
    static final double WATER_TOP = SceneWorld.SEA + .89;
    /** Ray options: look through water; shadow rays stop at the first thing. */
    private static final int THROUGH_WATER = 1, SHADOW = 2;
    private static final double[] NX = {-1, 1, 0, 0, 0, 0}, NY = {0, 0, -1, 1, 0, 0}, NZ = {0, 0, 0, 0, -1, 1};

    /** Where a ray ended. Faces: 0 west, 1 east, 2 bottom, 3 top, 4 toward the camera, 5 away from it. */
    private static final class Hit { double t, u, v; int block, face, x, y, z; }

    /** Scratch space of one thread. */
    private static final class Work {
        final Hit hit = new Hit(), shadow = new Hit(), second = new Hit(), third = new Hit();
        final float[] tex = new float[4], sky = new float[3], a = new float[3], b = new float[3], c = new float[3], d = new float[3];
        final double[] n = new double[3];
    }

    private final SceneWorld w;
    private final SceneTextures textures;
    private final SceneLight light;
    private final SceneCamera cam;
    private final boolean rain;
    private final float[] grassA = new float[3], grassB = new float[3], leafA = new float[3], leafB = new float[3], birch = new float[3], spruce = new float[3],
            jungle = new float[3], acacia = new float[3], vineA = new float[3], waterCol = new float[3];
    private final float[] absorb = new float[3];
    private final double pixel;        // size of a pixel one block away

    SceneTracer(SceneWorld world, SceneTextures textures, SceneLight light, SceneCamera cam, boolean rain) {
        w = world; this.textures = textures; this.light = light; this.cam = cam; this.rain = rain;
        pixel = cam.pixel();
        lin(w.grassA, grassA); lin(w.grassB, grassB); lin(w.leafA, leafA); lin(w.leafB, leafB);
        lin(0x80A755, birch); lin(0x619961, spruce); lin(0x30BB0B, jungle); lin(0xAEA42A, acacia); lin(0x48B518, vineA); lin(w.water, waterCol);
        // real water swallows red first; its own colour is the land's water colour pulled toward a natural teal
        float[] teal = {.014f, .105f, .165f};
        for (int i = 0; i < 3; i++) waterCol[i] = waterCol[i] * .22f + teal[i] * .78f;
        absorb[0] = .115f * w.murk; absorb[1] = .056f * w.murk; absorb[2] = .040f * w.murk;
    }

    private static void lin(int rgb, float[] o) { for (int i = 0; i < 3; i++) o[i] = SceneTextures.LIN[rgb >> (16 - 8 * i) & 255]; }

    // ------------------------------------------------------------------ the picture

    /** Distance (blocks ahead) where the near picture ends and the one behind it starts. */
    static final float CUT = 26;

    /**
     * The land as two ARGB pictures of the camera's size: what stands before {@link #CUT}, and everything behind it, also
     * where the near things hide it. With 1 / distance of each pixel (0 = nothing there).
     */
    static final class Shot {
        final int[] near, far;
        final float[] nearInv, farInv;
        int nearTop;                    // rows above this one are empty in the near picture
        Shot(int n) { near = new int[n]; far = new int[n]; nearInv = new float[n]; farInv = new float[n]; }
    }

    /**
     * Takes the picture. {@code fine}: edges get extra rays. Returns null when {@code stop} says it is not wanted any more.
     * Uses the threads of the calling pool.
     */
    Shot render(boolean fine, BooleanSupplier stop) {
        int pw = cam.w, ph = cam.h;
        Shot s = new Shot(pw * ph);
        int[] nearId = new int[pw * ph], farId = new int[pw * ph];
        IntStream.range(0, ph).parallel().forEach(y -> {
            if (stop.getAsBoolean()) return;
            Work k = new Work();
            Both b = new Both();
            for (int x = 0; x < pw; x++) {
                both(x + .5, y + .5, b, k);
                int i = y * pw + x;
                s.far[i] = pack(b.far);
                s.near[i] = b.isNear ? pack(b.near) : pack(b.far) & 0xFFFFFF;        // see-through keeps a colour, so soft edges have no rim
                s.farInv[i] = b.farInv; s.nearInv[i] = b.isNear ? b.nearInv : 0;
                farId[i] = b.farId; nearId[i] = b.isNear ? b.nearId : -2;
            }
        });
        if (stop.getAsBoolean()) return null;
        if (fine) {
            int[] near = s.near.clone(), far = s.far.clone();
            double[][] spots = {{.13, .38}, {.62, .13}, {.87, .62}, {.38, .87}};
            IntStream.range(0, ph).parallel().forEach(y -> {
                if (stop.getAsBoolean()) return;
                Work k = new Work();
                Both b = new Both();
                float[] a = new float[4], c = new float[4];
                for (int x = 0; x < pw; x++) {
                    int i = y * pw + x;
                    boolean edge = false;
                    for (int j = 0; j < 4 && !edge; j++) {
                        int nx = x + (j == 0 ? 1 : j == 1 ? -1 : 0), ny = y + (j == 2 ? 1 : j == 3 ? -1 : 0);
                        if (nx < 0 || ny < 0 || nx >= pw || ny >= ph) continue;
                        int o = ny * pw + nx;
                        edge = nearId[o] != nearId[i] || farId[o] != farId[i] || apart(s.nearInv[o], s.nearInv[i]) || apart(s.farInv[o], s.farInv[i]);
                    }
                    if (!edge) continue;
                    java.util.Arrays.fill(a, 0);
                    java.util.Arrays.fill(c, 0);
                    for (double[] p : spots) {
                        both(x + p[0], y + p[1], b, k);
                        if (b.isNear) { for (int q = 0; q < 3; q++) a[q] += SceneLight.display(b.near[q]); a[3]++; }
                        if (b.far[3] > 0) { for (int q = 0; q < 3; q++) c[q] += SceneLight.display(b.far[q]); c[3]++; }
                    }
                    near[i] = soft(a, near[i]);
                    far[i] = soft(c, far[i]);
                }
            });
            if (stop.getAsBoolean()) return null;
            System.arraycopy(near, 0, s.near, 0, near.length);
            System.arraycopy(far, 0, s.far, 0, far.length);
        }
        int top = 0;
        while (top < pw * ph && s.near[top] >>> 24 == 0) top++;
        s.nearTop = Math.clamp(top / pw - 1, 0, ph - 8);
        return s;
    }

    private static boolean apart(float a, float b) { return a > 0 && b > 0 && Math.abs(a - b) > .06f * Math.max(a, b) + .1f * a * b; }

    private static int soft(float[] s, int was) {
        if (s[3] == 0) return was & 0xFFFFFF;
        return Math.round(s[3] / 4 * 255) << 24 | to8(s[0] / s[3]) << 16 | to8(s[1] / s[3]) << 8 | to8(s[2] / s[3]);
    }

    /** What one point of the picture shows in the near and in the far picture. */
    private static final class Both {
        final float[] near = new float[4], far = new float[4];
        float nearInv, farInv;
        int nearId, farId;
        boolean isNear;
    }

    private void both(double sx, double sy, Both b, Work k) {
        sample(sx, sy, 0, b.far, k);
        double x = (sx - cam.w / 2.0) * pixel, y = (sy - cam.h / 2.0) * pixel, l = Math.sqrt(x * x + y * y + 1);   // ray length per block ahead
        b.farInv = b.far[3] == 0 ? 0 : (float) (l / k.hit.t);
        b.farId = b.far[3] == 0 ? -1 : k.hit.block << 3 | k.hit.face;
        b.isNear = b.farInv > 1 / CUT;
        if (!b.isNear) return;
        System.arraycopy(b.far, 0, b.near, 0, 4);
        b.nearInv = b.farInv; b.nearId = b.farId;
        // behind it: start again at the cut. Inside the ground or water there is nothing to see: the far picture keeps the near colour
        double from = CUT * l;
        double[] r = k.n;
        cam.ray(sx, sy, r);
        int cx = (int) Math.floor(SceneWorld.OX + .5 + r[0] * from), cy = (int) Math.floor(w.eyeY + r[1] * from), cz = (int) Math.floor(SceneWorld.OZ + .5 + r[2] * from);
        if (cy < 0 || w.sea && cy <= SceneWorld.SEA) return;
        if (cx >= 0 && cz >= 0 && cx < W && cy < H && cz < D) { byte shape = SHAPE[w.v[SceneWorld.at(cx, cy, cz)]]; if (shape == CUBE || shape == LIQUID) return; }
        sample(sx, sy, from, b.far, k);
        b.farInv = b.far[3] == 0 ? 0 : (float) (l / k.hit.t);
        b.farId = b.far[3] == 0 ? -1 : k.hit.block << 3 | k.hit.face;
    }

    /** Points of open water and puddles in the picture {x, y, distance, how steep it is seen 0..1}: the renderer lets light glint there. */
    java.util.List<float[]> waterSpots(int count) { return spots(count, false); }

    /** Points of dry land under the open sky near the camera, same numbers: rain drops burst there. */
    java.util.List<float[]> groundSpots(int count) { return spots(count, true); }

    private java.util.List<float[]> spots(int count, boolean dry) {
        java.util.List<float[]> out = new java.util.ArrayList<>();
        java.util.Random r = new java.util.Random(5);
        double[] d = new double[3];
        Hit h = new Hit();
        for (int i = 0; i < count * 8 && out.size() < count; i++) {
            float x = r.nextFloat() * cam.w, y = r.nextFloat() * cam.h;
            cam.ray(x, y, d);
            if (d[1] > 0) continue;
            boolean hit = trace(SceneWorld.OX + .5, w.eyeY, SceneWorld.OZ + .5, d[0], d[1], d[2], 260, 0, h);
            boolean wet = hit ? h.face == 3 && (h.block == WATER || w.puddle(SceneWorld.OX + .5 + d[0] * h.t, SceneWorld.OZ + .5 + d[2] * h.t, h.y) > .05) : w.sea;
            if (dry ? hit && !wet && h.face == 3 && h.t < 34 && SHAPE[h.block] != CROSS && w.cover[h.z * W + h.x] <= h.y + 1 : wet) out.add(new float[] {x, y, (float) (hit ? h.t : Math.min(260, (WATER_TOP - w.eyeY) / d[1])), (float) -d[1]});
        }
        return out;
    }

    private static int to8(float v) { return Math.clamp(Math.round(v * 255), 0, 255); }

    private static int pack(float[] c) { return (c[3] == 0 ? 0 : 0xFF000000) | SceneLight.rgb(c); }

    /** Colour (scene light) seen through one point of the picture; {@code out[3]} is 0 for open sky (its colour is kept, so soft edges have no dark rim). Things nearer than {@code from} are left out. */
    private void sample(double sx, double sy, double from, float[] out, Work k) {
        double[] r = k.n;
        cam.ray(sx, sy, r);
        double dx = r[0], dy = r[1], dz = r[2], ox = SceneWorld.OX + .5, oy = w.eyeY, oz = SceneWorld.OZ + .5;
        out[3] = 1;
        Hit h = k.hit;
        boolean met = trace(ox + dx * from, oy + dy * from, oz + dz * from, dx, dy, dz, 900, 0, h);
        if (met) {
            h.t += from;
            if (h.block == WATER) water(ox, oy, oz, dx, dy, dz, h, out, k);
            else {
                shade(ox, oy, oz, dx, dy, dz, h, out, k, 0, true);
                if (h.face == 3 && rain) damp(ox, oy, oz, dx, dy, dz, h, out, k);
                if (h.face == 3 && h.t < 230) puddle(ox, oy, oz, dx, dy, dz, h, out, k);
            }
        } else if (dy < 0 && w.sea) {
            h.t = (WATER_TOP - oy) / dy; h.block = WATER; h.face = 3; h.x = -1;
            water(ox, oy, oz, dx, dy, dz, h, out, k);
        } else if (dy < .004) {                     // the edge of the world, lost in the haze
            h.t = 9000; h.block = 0; h.face = 0;
            light.sky(dx, 0, dz, out);
            return;
        } else { light.sky(dx, dy, dz, out); out[3] = 0; return; }
        haze(dx, dy, dz, h.t, oy + dy * h.t, out, k);
    }

    private void haze(double dx, double dy, double dz, double t, double y, float[] out, Work k) {
        double low = 1 + .5 * Math.exp(-Math.max(0, y - SceneWorld.SEA) / 14);          // a little thicker over the water
        float f = (float) (1 - Math.exp(-Math.pow(t * light.fog * low, 1.35)));
        light.sky(dx, Math.max(0, Math.min(dy, .02)), dz, k.sky);
        for (int i = 0; i < 3; i++) out[i] += (k.sky[i] - out[i]) * f;
    }

    // ------------------------------------------------------------------ rays

    private static boolean hit(Hit h, double t, int block, int face, double u, double v, int x, int y, int z) {
        h.t = t; h.block = block; h.face = face; h.u = u; h.v = v; h.x = x; h.y = y; h.z = z;
        return true;
    }

    private static boolean opaque(SceneTextures.Tex t, double u, double v) {
        int n = t.n, x = Math.min(n - 1, (int) (u * n)), y = Math.min(n - 1, (int) (v * n));
        return t.mip[0][(y * n + x) * 4 + 3] > .4f;
    }

    /** Follows a ray to the first thing it meets. Cubes in the cell it starts in are ignored, thin plants there are not. */
    private boolean trace(double ox, double oy, double oz, double dx, double dy, double dz, double tMax, int flags, Hit h) {
        int x = (int) Math.floor(ox), y = (int) Math.floor(oy), z = (int) Math.floor(oz);
        int sx = dx > 0 ? 1 : -1, sy = dy > 0 ? 1 : -1, sz = dz > 0 ? 1 : -1;
        double ix = dx == 0 ? 1e30 : 1 / dx, iy = dy == 0 ? 1e30 : 1 / dy, iz = dz == 0 ? 1e30 : 1 / dz;
        double ax = Math.abs(ix), ay = Math.abs(iy), az = Math.abs(iz);
        double tx = ((dx > 0 ? x + 1 : x) - ox) * ix, ty = ((dy > 0 ? y + 1 : y) - oy) * iy, tz = ((dz > 0 ? z + 1 : z) - oz) * iz;
        if (dx == 0) tx = 1e30; if (dy == 0) ty = 1e30; if (dz == 0) tz = 1e30;
        double t = 0;
        int face = -1;
        byte[] cells = w.v;
        while (t < tMax) {
            if (x < 0 || z < 0 || y < 0 || x >= W || z >= D || y >= H) { h.t = t; return false; }
            if (w.empty(x, y, z)) {                  // jump to the far side of the empty group
                double gx = dx == 0 ? 1e30 : ((dx > 0 ? (x | 7) + 1 : x & ~7) - ox) * ix, gy = dy == 0 ? 1e30 : ((dy > 0 ? (y | 7) + 1 : y & ~7) - oy) * iy,
                        gz = dz == 0 ? 1e30 : ((dz > 0 ? (z | 7) + 1 : z & ~7) - oz) * iz;
                int bx = x & ~7, by = y & ~7, bz = z & ~7;
                if (gx <= gy && gx <= gz) { t = gx; face = dx > 0 ? 0 : 1; x = dx > 0 ? bx + 8 : bx - 1; y = Math.clamp((int) Math.floor(oy + dy * t), by, by + 7); z = Math.clamp((int) Math.floor(oz + dz * t), bz, bz + 7); }
                else if (gy <= gz) { t = gy; face = dy > 0 ? 2 : 3; y = dy > 0 ? by + 8 : by - 1; x = Math.clamp((int) Math.floor(ox + dx * t), bx, bx + 7); z = Math.clamp((int) Math.floor(oz + dz * t), bz, bz + 7); }
                else { t = gz; face = dz > 0 ? 4 : 5; z = dz > 0 ? bz + 8 : bz - 1; x = Math.clamp((int) Math.floor(ox + dx * t), bx, bx + 7); y = Math.clamp((int) Math.floor(oy + dy * t), by, by + 7); }
                if (dx != 0) tx = ((dx > 0 ? x + 1 : x) - ox) * ix;
                if (dy != 0) ty = ((dy > 0 ? y + 1 : y) - oy) * iy;
                if (dz != 0) tz = ((dz > 0 ? z + 1 : z) - oz) * iz;
                continue;
            }
            int b = cells[SceneWorld.at(x, y, z)];
            double out = Math.min(tx, Math.min(ty, tz));
            if (b != AIR) switch (SHAPE[b]) {
                case CUBE -> {
                    if (face < 0) break;
                    double px = ox + dx * t, py = oy + dy * t, pz = oz + dz * t;
                    return hit(h, t, b, face, face < 2 ? frac(pz, z) : frac(px, x), face == 2 || face == 3 ? frac(pz, z) : 1 - frac(py, y), x, y, z);
                }
                case LEAF -> {
                    if (face < 0) break;
                    double px = ox + dx * t, py = oy + dy * t, pz = oz + dz * t;
                    double u = face < 2 ? frac(pz, z) : frac(px, x), v = face == 2 || face == 3 ? frac(pz, z) : 1 - frac(py, y);
                    if (flags == 0 && t > 85 || opaque(textures.side[b], u, v)) return hit(h, t, b, face, u, v, x, y, z);
                }
                case LIQUID -> {
                    if ((flags & THROUGH_WATER) != 0 || face < 0) break;
                    boolean surface = y + 1 >= H || SHAPE[cells[SceneWorld.at(x, y + 1, z)]] != LIQUID;
                    double topY = surface ? y + .89 : y + 1, ey = oy + dy * t;
                    if (ey <= topY + 1e-9 && face != 3) { hit(h, t, b, face, 0, 0, x, y, z); return true; }
                    if (dy < 0) { double ts = (topY - oy) / dy; if (ts <= out) return hit(h, ts, b, 3, 0, 0, x, y, z); }
                }
                case CROSS -> { if (cross(ox, oy, oz, dx, dy, dz, b, x, y, z, t, out, flags, h)) return true; }
                case PRICKLY -> {
                    double lo = 1 / 16.0, hi = 15 / 16.0;
                    double x0 = (x + (dx > 0 ? lo : hi) - ox) * ix, z0 = (z + (dz > 0 ? lo : hi) - oz) * iz, y0 = (y + (dy > 0 ? 0 : 1) - oy) * iy;
                    double in = Math.max(x0, Math.max(y0, z0));
                    if (in < Math.max(1e-3, t - 1e-6)) break;
                    double px = ox + dx * in - x, py = oy + dy * in - y, pz = oz + dz * in - z;
                    if (px < lo - 1e-6 || px > hi + 1e-6 || pz < lo - 1e-6 || pz > hi + 1e-6 || py < -1e-6 || py > 1 + 1e-6) break;
                    int f = in == x0 ? (dx > 0 ? 0 : 1) : in == z0 ? (dz > 0 ? 4 : 5) : dy > 0 ? 2 : 3;
                    return hit(h, in, b, f, Math.clamp(f < 2 ? pz : px, 0, .999), Math.clamp(f == 2 || f == 3 ? pz : 1 - py, 0, .999), x, y, z);
                }
                case FLAT, LAYER -> {
                    double up = SHAPE[b] == FLAT ? b == LILY ? -.09 : .04 : .125, tt = (y + up - oy) * iy;
                    if (dy == 0 || tt < Math.max(1e-3, t - .2) || tt > out + .2) {
                        if (SHAPE[b] == LAYER && face >= 0 && face != 3 && face != 2 && oy + dy * t <= y + up) return hit(h, t, b, face, .5, .5, x, y, z);
                        break;
                    }
                    double px = ox + dx * tt - x, pz = oz + dz * tt - z;
                    if (px < 0 || px >= 1 || pz < 0 || pz >= 1) {
                        if (SHAPE[b] == LAYER && face >= 0 && face != 3 && face != 2 && oy + dy * t <= y + up) return hit(h, t, b, face, .5, .5, x, y, z);
                        break;
                    }
                    if (SHAPE[b] == LAYER && face >= 0 && face != 3 && face != 2 && oy + dy * t <= y + up) return hit(h, t, b, face, .5, .5, x, y, z);
                    if (SHAPE[b] == LAYER || opaque(textures.top[b], px, pz)) return hit(h, tt, b, 3, px, pz, x, y, z);
                }
                case VINE -> {
                    boolean ew = b == VINE_W || b == VINE_E;
                    double at = b == VINE_W || b == VINE_N ? .05 : .95, tt = ew ? (x + at - ox) * ix : (z + at - oz) * iz;
                    if (tt < Math.max(1e-3, t - 1e-6) || tt > out + 1e-6) break;
                    double u = ew ? oz + dz * tt - z : ox + dx * tt - x, v = 1 - (oy + dy * tt - y);
                    if (u < 0 || u >= 1 || v < 0 || v >= 1 || !opaque(textures.side[b], u, v)) break;
                    return hit(h, tt, b, ew ? (dx > 0 ? 0 : 1) : dz > 0 ? 4 : 5, u, v, x, y, z);
                }
                default -> { }
            }
            if (tx <= ty && tx <= tz) { t = tx; tx += ax; x += sx; face = sx > 0 ? 0 : 1; }
            else if (ty <= tz) { t = ty; ty += ay; y += sy; face = sy > 0 ? 2 : 3; }
            else { t = tz; tz += az; z += sz; face = sz > 0 ? 4 : 5; }
        }
        h.t = tMax;
        return false;
    }

    private static double frac(double v, int cell) { double f = v - cell; return f < 0 ? 0 : f > .9999 ? .9999 : f; }

    /** The two crossed pictures of grass, flowers and water plants (moved a little off the middle, like in the game). */
    private boolean cross(double ox, double oy, double oz, double dx, double dy, double dz, int b, int x, int y, int z, double in, double out, int flags, Hit h) {
        double mx = 0, mz = 0;
        if (b >= SHORT_GRASS && b != SUGAR_CANE && b != SEAGRASS_LOW && b != SEAGRASS_TOP && b != KELP && b != KELP_TOP && b != HANGING_MOSS) {
            mx = SceneWorld.hash(x, z, 91) * .5 - .25;
            mz = SceneWorld.hash(x, z, 92) * .5 - .25;
        }
        double px = ox - x - mx, py = oy - y, pz = oz - z - mz, best = 1e30, bu = 0, bv = 0;
        SceneTextures.Tex tex = textures.side[b];
        for (int s = 0; s < 2; s++) {
            double den = s == 0 ? dx - dz : dx + dz;
            if (Math.abs(den) < 1e-9) continue;
            double t = s == 0 ? -(px - pz) / den : (1 - px - pz) / den;
            if (t < Math.max(1e-3, in - .3) || t > out + .3 || t >= best) continue;
            double lx = px + dx * t, ly = py + dy * t;
            if (lx < .05 || lx >= .95 || ly < 0 || ly >= 1) continue;
            double u = (lx - .05) / .9, v = Math.min(.9999, 1 - ly);
            if (!opaque(tex, u, v)) continue;
            best = t; bu = u; bv = v;
        }
        return best < 1e30 && hit(h, best, b, 3, bu, bv, x, y, z);
    }

    // ------------------------------------------------------------------ light on blocks

    private static void texel(SceneTextures.Tex t, float[][] mip, double u, double v, double lod, float[] out) {
        if (lod <= 0) { pick(mip[0], t.n, u, v, out); return; }
        int l = (int) lod;
        if (l >= mip.length - 1) { pick(mip[mip.length - 1], 1, u, v, out); return; }
        float f = (float) (lod - l);
        pick(mip[l], t.n >> l, u, v, out);
        float r = out[0], g = out[1], b = out[2], a = out[3];
        pick(mip[l + 1], t.n >> l + 1, u, v, out);
        out[0] = r + (out[0] - r) * f; out[1] = g + (out[1] - g) * f; out[2] = b + (out[2] - b) * f; out[3] = a + (out[3] - a) * f;
    }

    private static void pick(float[] m, int n, double u, double v, float[] out) {
        int i = (Math.min(n - 1, (int) (v * n)) * n + Math.min(n - 1, (int) (u * n))) * 4;
        out[0] = m[i]; out[1] = m[i + 1]; out[2] = m[i + 2]; out[3] = m[i + 3];
    }

    private float tint(float[] a, float[] b, int i, float k) { return a[i] + (b[i] - a[i]) * k; }

    /** Own colour of the block where it was hit. */
    private void colour(Hit h, double dist, double facing, float[] out, Work k) {
        int b = h.block;
        SceneTextures.Tex t = h.face == 3 ? textures.top[b] : h.face == 2 ? textures.bottom[b] : textures.side[b];
        double lod = Math.log(dist * pixel * t.n / Math.max(.12, facing)) / Math.log(2) - .25;
        byte shape = SHAPE[b];
        if (shape == CROSS || shape == VINE || shape == FLAT) lod = Math.min(lod, 0);
        boolean far = shape == LEAF && dist > 85;
        texel(t, far ? t.solid : t.mip, h.u, h.v, shape == LEAF && !far ? Math.min(lod, 0) : lod, k.tex);
        float r = k.tex[0], g = k.tex[1], bl = k.tex[2];
        byte how = COLOUR[b];
        if (how != PLAIN) {
            float mix = w.blend[Math.clamp(h.z, 0, D - 1) * W + Math.clamp(h.x, 0, W - 1)];
            // grass and leaves are never one flat colour over a whole land
            float vary = (float) (1 + .13 * SceneWorld.noise(h.x / 19.0, h.z / 19.0, 5));
            if (how == OVERLAY && h.face != 3) {
                if (h.face == 2) vary = 0;
                else { texel(textures.fringe, textures.fringe.mip, h.u, h.v, lod, k.tex); { float a = Math.min(1, k.tex[3] * 1.25f);
                    r += (k.tex[0] * tint(grassA, grassB, 0, mix) * vary - r) * a; g += (k.tex[1] * tint(grassA, grassB, 1, mix) * vary - g) * a; bl += (k.tex[2] * tint(grassA, grassB, 2, mix) * vary - bl) * a; vary = 0; } }
            }
            if (vary > 0) {
                float[] a = grassA, c = grassB;
                if (how == TINT_LEAF) {
                    a = leafA; c = leafB;
                    switch (b) { case LEAVES + 1 -> a = c = birch; case LEAVES + 2 -> a = c = spruce; case LEAVES + 4 -> a = c = jungle; case LEAVES + 5 -> a = c = acacia;
                        case LILY -> a = c = vineA; case VINE_E, VINE_W, VINE_N, VINE_S -> { a = leafA; c = leafA; } default -> { } }
                    vary = 1 + (vary - 1) * .8f + .10f * ((float) SceneWorld.hash(h.x >> 2, h.z >> 2, 8) - .5f);
                }
                r *= tint(a, c, 0, mix) * vary; g *= tint(a, c, 1, mix) * vary; bl *= tint(a, c, 2, mix) * vary;
            }
        }
        if (b == SNOW || b == SNOW_LAYER || b == SNOWGRASS && h.face == 3) { r *= .74f; g *= .75f; bl *= .77f; }       // keeps the shape of snow visible in full sun
        if (b == ICE || b == PACKED_ICE) { float m = (r + g + bl) / 3; r = (r + m) * .5f; g = (g + m) * .5f; bl = (bl + m) * .5f; }
        out[0] = r; out[1] = g; out[2] = bl;
    }

    private boolean solid(int x, int y, int z) {
        if (x < 0 || y < 0 || z < 0 || x >= W || y >= H || z >= D) return false;
        byte s = SHAPE[w.v[SceneWorld.at(x, y, z)]];
        return s == CUBE || s == LEAF;
    }

    /** Minecraft's soft corner shading: each corner of a face is darker the more blocks meet there. */
    private float corners(Hit h, double px, double py, double pz) {
        int f = h.face, x = h.x + (int) NX[f], y = h.y + (int) NY[f], z = h.z + (int) NZ[f];
        int axx = f < 2 ? 0 : 1, axy = f < 2 ? 1 : 0, bxy = f >= 4 ? 1 : 0, bxz = f >= 4 ? 0 : 1;     // the two directions along the face: (axx, axy, 0) and (0, bxy, bxz)
        double fa = f < 2 ? py - h.y : px - h.x, fb = f >= 4 ? py - h.y : pz - h.z;
        int near = 0;
        if (solid(x - axx, y - axy, z)) near |= 1;
        if (solid(x + axx, y + axy, z)) near |= 2;
        if (solid(x, y - bxy, z - bxz)) near |= 4;
        if (solid(x, y + bxy, z + bxz)) near |= 8;
        float c00 = corner((near & 1) != 0, (near & 4) != 0, x - axx, y - axy - bxy, z - bxz), c10 = corner((near & 2) != 0, (near & 4) != 0, x + axx, y + axy - bxy, z - bxz),
                c01 = corner((near & 1) != 0, (near & 8) != 0, x - axx, y - axy + bxy, z + bxz), c11 = corner((near & 2) != 0, (near & 8) != 0, x + axx, y + axy + bxy, z + bxz);
        float a = (float) Math.clamp(fa, 0, 1), b = (float) Math.clamp(fb, 0, 1);
        return (c00 * (1 - a) + c10 * a) * (1 - b) + (c01 * (1 - a) + c11 * a) * b;
    }

    private float corner(boolean s1, boolean s2, int x, int y, int z) {
        if (s1 && s2) return .36f;
        int n = (s1 ? 1 : 0) + (s2 ? 1 : 0) + (solid(x, y, z) ? 1 : 0);
        return n == 0 ? 1 : n == 1 ? .76f : .56f;
    }

    private static final int[][] RING = {{0, 0}, {1, 0}, {0, 1}, {-1, 0}, {0, -1}, {2, 2}, {-2, 2}, {2, -2}, {-2, -2}, {5, 1}, {-1, 5}, {-5, -1}, {1, -5}, {8, 7}, {-7, 8}, {-8, -7}, {7, -8}};
    private static final float[] RING_D = new float[RING.length];
    static { for (int i = 0; i < RING.length; i++) RING_D[i] = (float) (1 / (1.1 * Math.hypot(RING[i][0], RING[i][1]) + 1.4)); }

    /** How much of the sky a point sees (from the height of the land and trees around it), smoothly across blocks. */
    private float open(double px, double py, double pz) {
        int x = (int) Math.floor(px - .5), z = (int) Math.floor(pz - .5);
        float a = (float) (px - .5 - x), b = (float) (pz - .5 - z);
        return (openAt(x, py, z) * (1 - a) + openAt(x + 1, py, z) * a) * (1 - b) + (openAt(x, py, z + 1) * (1 - a) + openAt(x + 1, py, z + 1) * a) * b;
    }

    private float openAt(int x, double py, int z) {
        float shut = 0;
        for (int i = 0; i < RING.length; i++) {
            int cx = x + RING[i][0], cz = z + RING[i][1];
            if (cx < 0 || cz < 0 || cx >= W || cz >= D) continue;
            float up = (float) (w.cover[cz * W + cx] - py);
            if (up > 0) shut += Math.min(1, up * RING_D[i]);
        }
        return 1 - .88f * shut / RING.length;
    }

    /** Light of a block at the end of a ray. {@code deep}: how far under the water surface it lies; {@code full}: with all the fine shading. */
    private void shade(double ox, double oy, double oz, double dx, double dy, double dz, Hit h, float[] out, Work k, double deep, boolean full) {
        int f = h.face;
        byte shape = SHAPE[h.block];
        double px = ox + dx * h.t, py = oy + dy * h.t, pz = oz + dz * h.t;
        boolean plant = shape == CROSS || shape == VINE;
        double nx = plant ? 0 : NX[f], ny = plant ? 1 : NY[f], nz = plant ? 0 : NZ[f];
        colour(h, h.t, plant ? 1 : Math.abs(dx * nx + dy * ny + dz * nz), k.d, k);
        double ndl = nx * light.dir[0] + ny * light.dir[1] + nz * light.dir[2];
        float direct = (float) Math.max(0, ndl);
        if (plant) direct = .30f + .55f * (float) Math.max(0, light.dir[1]) + .25f * (float) Math.pow(Math.max(0, dx * light.dir[0] + dz * light.dir[2]), 2);
        // leaves let light through: the side away from the sun glows a little
        else if (shape == LEAF) direct = .22f + .70f * direct + .28f * (float) Math.pow(Math.max(0, dx * light.dir[0] + dy * light.dir[1] + dz * light.dir[2]), 4);
        if (direct > 0) {
            int flags = SHADOW | THROUGH_WATER;
            if (trace(px + nx * 2e-3 + light.dir[0] * (plant ? .12 : 0), py + ny * 2e-3 + light.dir[1] * (plant ? .12 : 0), pz + nz * 2e-3 + light.dir[2] * (plant ? .12 : 0),
                    light.dir[0], light.dir[1], light.dir[2], 190, flags, k.shadow)) {
                // shadows of far-off leaves are softer than those of the block next door
                direct *= SHAPE[k.shadow.block] == LEAF ? .10f + .12f * (float) Math.min(1, k.shadow.t / 30) : SHAPE[k.shadow.block] == CROSS ? .45f : 0;
            }
        }
        float seen = full ? open(px + nx * .4, py + (plant ? .2 : ny * .02), pz + nz * .4) : .85f;
        float ao = full && (shape == CUBE || shape == LEAF) ? corners(h, px, py, pz) : 1;
        if (shape == LEAF) ao = .55f + .45f * ao;
        if (plant) ao = .62f + .38f * (float) (1 - h.v);          // plants are darker at the root
        float up = (float) (.62 + .38 * ny), back = (float) (.5 - .5 * ny) + (ny == 0 ? .25f : 0);
        float fade = deep > 0 ? (float) caustic(px, pz, deep) : 1;
        for (int i = 0; i < 3; i++) {
            float lit = light.key[i] * direct * (.55f + .45f * ao) * fade + light.amb[i] * up * seen * seen * ao
                    + (light.key[i] * .10f * (float) Math.max(.1, light.dir[1]) + light.amb[i] * .12f) * back * ao * seen;
            if (deep > 0) lit *= .74f * (float) Math.exp(-absorb[i] * deep * 1.1);
            out[i] = k.d[i] * lit;
        }
        if (h.block == FIREFLY_BUSH && light.night > .3f) { out[0] += .10f * k.d[0]; out[1] += .12f * k.d[1]; }
    }

    // ------------------------------------------------------------------ water

    /** Bright wandering lines on the ground under water. */
    private double caustic(double x, double z, double deep) {
        double a = SceneWorld.noise(x * .9, z * .9, 301), b = SceneWorld.noise(x * .8 + 5 + a, z * .8 - 3, 302);
        double l = Math.pow(1 - Math.min(1, Math.abs(a + b) * 1.5), 3);
        return .80 + .75 * l * Math.exp(-deep * .16);
    }

    /** Slope of the waves. */
    private void waves(double x, double z, double dist, double[] n) {
        double gx = 0, gz = 0, amp = rain ? .030 : .020, calm = 1 / (1 + dist * .010);
        for (int o = 0; o < 4; o++) {
            double s = o == 0 ? .16 : o == 1 ? .42 : o == 2 ? 1.05 : 2.3, e = .08 / s;
            if (o >= 2 && dist * pixel * s > .35) break;                      // finer than a pixel
            double h0 = SceneWorld.noise(x * s + o * 7, z * s * 1.35 - o * 3, 310 + o);
            gx += (SceneWorld.noise((x + e) * s + o * 7, z * s * 1.35 - o * 3, 310 + o) - h0) / .08 * amp;
            gz += (SceneWorld.noise(x * s + o * 7, (z + e) * s * 1.35 - o * 3, 310 + o) - h0) / .08 * amp;
        }
        double len = Math.sqrt(1 + (gx * gx + gz * gz) * calm * calm);
        n[0] = -gx * calm / len; n[1] = 1 / len; n[2] = -gz * calm / len;
    }

    /** Rings of rain drops on still water: adds their slope to {@code n}. */
    private static void rings(double x, double z, double[] n) {
        for (int o = 0; o < 2; o++) {
            double s = 1.15 + o * .55, ux = x / s + o * 7.3, uz = z / s - o * 4.1;
            int cx = (int) Math.floor(ux), cz = (int) Math.floor(uz);
            double ax = (ux - cx - .3 - .4 * SceneWorld.hash(cx, cz, 331 + o)) * s, az = (uz - cz - .3 - .4 * SceneWorld.hash(cx, cz, 341 + o)) * s, d = Math.hypot(ax, az);
            double r = .05 + .30 * SceneWorld.hash(cx, cz, 351 + o), q = (d - r) / .07;
            if (d < 1e-4 || Math.abs(q) > 3) continue;
            double slope = Math.sin(q * 2.2) * Math.exp(-q * q * .5) * .10 * (1 - r * 1.6);
            n[0] += ax / d * slope; n[2] += az / d * slope;
        }
    }

    /** Ground the rain falls on: darker, and shiny where you look along it. */
    private void damp(double ox, double oy, double oz, double dx, double dy, double dz, Hit h, float[] out, Work k) {
        byte shape = SHAPE[h.block];
        if (shape != CUBE || h.x < 0 || h.z < 0 || h.x >= W || h.z >= D || w.cover[h.z * W + h.x] > h.y + 1) return;     // a roof of leaves keeps it dry
        double px = ox + dx * h.t, pz = oz + dz * h.t, cos = Math.max(.02, -dy);
        float patch = .65f + .35f * (float) SceneWorld.noise(px * .45, pz * .45, 371), f = (.03f + .34f * (float) Math.pow(1 - cos, 3)) * patch;
        light.sky(dx, Math.max(.03, -dy), dz, k.a);
        for (int i = 0; i < 3; i++) { float g = out[i] * .74f; out[i] = g + (k.a[i] - g) * f; }
    }

    /**
     * Rain water standing on the ground that {@code out} already holds: damp, darker ground around it, and in it a clear
     * mirror of the trees, the hills and the sky, stronger the flatter you look at it.
     */
    private void puddle(double ox, double oy, double oz, double dx, double dy, double dz, Hit h, float[] out, Work k) {
        double t = h.t, px = ox + dx * t, py = oy + dy * t, pz = oz + dz * t;
        double s = w.puddle(px, pz, h.y);
        if (s <= -.12) return;
        double far = 1 - SceneWorld.smooth(150, 230, t);
        float damp = (float) (SceneWorld.smooth(-.12, -.005, s) * far), wet = (float) (SceneWorld.smooth(0, .022, s) * far), deep = (float) (SceneWorld.smooth(0, .22, s) * far);
        // wet ground is darker and richer; the bottom of a puddle is muddy
        float grey = (out[0] + out[1] + out[2]) / 3;
        float[] mud = {1.04f, .95f, .82f};
        for (int i = 0; i < 3; i++) {
            float g = out[i] * (1 - .42f * damp);
            out[i] = g + (grey * mud[i] * (.42f - .20f * deep) - g) * wet * .85f;
        }
        if (wet <= .01f) return;
        double[] n = k.n;
        double calm = 1 / (1 + t * .03);
        n[0] = .010 * SceneWorld.noise(px * 1.1, pz * 1.1, 361) * calm;
        n[2] = .010 * SceneWorld.noise(px * 1.1 + 9, pz * 1.1 - 4, 362) * calm;
        if (rain && t < 26) { double keep = 1 - t / 26; double a = n[0], b = n[2]; n[0] = n[2] = 0; rings(px, pz, n); n[0] = a + n[0] * keep; n[2] = b + n[2] * keep; }
        double len = Math.sqrt(1 + n[0] * n[0] + n[2] * n[2]), nx = n[0] / len, ny = 1 / len, nz = n[2] / len;
        double cos = Math.max(.02, -(dx * nx + dy * ny + dz * nz)), mirror = .16 + .84 * Math.pow(1 - cos, 2.2);
        double rx = dx + 2 * cos * nx, ry = Math.max(.012, dy + 2 * cos * ny), rz = dz + 2 * cos * nz, rl = Math.sqrt(rx * rx + ry * ry + rz * rz);
        rx /= rl; ry /= rl; rz /= rl;
        float[] m = k.a;
        if (trace(px, py + 2e-3, pz, rx, ry, rz, 420, THROUGH_WATER, k.second)) {
            shade(px, py, pz, rx, ry, rz, k.second, m, k, 0, t < 120);
            haze(rx, 0, rz, t + k.second.t, py + ry * k.second.t, m, k);
        } else light.sky(rx, ry, rz, m);
        float f = (float) mirror * wet;
        for (int i = 0; i < 3; i++) out[i] += (m[i] - out[i]) * f;
        if (light.sunA > .5f) {                                  // the sun in it
            double q = Math.max(0, rx * light.dir[0] + ry * light.dir[1] + rz * light.dir[2]);
            float g = (float) (Math.pow(q, 700) * 3.2 + Math.pow(q, 90) * .10) * wet;
            if (g > .002f && trace(px, py + 2e-3, pz, light.dir[0], light.dir[1], light.dir[2], 200, SHADOW | THROUGH_WATER, k.shadow)) g = 0;
            for (int i = 0; i < 3; i++) out[i] += light.key[i] * g;
        }
    }

    private void water(double ox, double oy, double oz, double dx, double dy, double dz, Hit h, float[] out, Work k) {
        double t = h.t, px = ox + dx * t, py = oy + dy * t, pz = oz + dz * t;
        int face = h.face;
        double nx, ny, nz;
        if (face == 3) { waves(px, pz, t, k.n); nx = k.n[0]; ny = k.n[1]; nz = k.n[2]; }
        else { nx = NX[face]; ny = NY[face]; nz = NZ[face]; }
        double cos = Math.max(.02, -(dx * nx + dy * ny + dz * nz));
        double fresnel = .02 + .98 * Math.pow(1 - cos, 5);
        // ---- what it mirrors
        double rx = dx + 2 * cos * nx, ry = dy + 2 * cos * ny, rz = dz + 2 * cos * nz;
        if (face == 3 && ry < .012) ry = .012;
        double rl = Math.sqrt(rx * rx + ry * ry + rz * rz);
        rx /= rl; ry /= rl; rz /= rl;
        float[] m = k.a;
        if (fresnel > .015 && trace(px, py + 2e-3, pz, rx, ry, rz, 420, THROUGH_WATER, k.second)) {
            shade(px, py, pz, rx, ry, rz, k.second, m, k, 0, t < 120);
            double far = t + k.second.t;
            haze(rx, 0, rz, far, py + ry * k.second.t, m, k);
        } else light.sky(rx, ry, rz, m);
        // ---- what lies under it
        float[] u = k.b;
        double down = .75, bx = dx * down + nx * -.06, by = dy * down - .25 * ny, bz = dz * down + nz * -.06, bl = Math.sqrt(bx * bx + by * by + bz * bz);
        bx /= bl; by /= bl; bz /= bl;
        double path = 60;
        boolean floor = h.x >= 0 && trace(px, py - 2e-3, pz, bx, by, bz, 60, THROUGH_WATER, k.third);
        if (floor) {
            path = k.third.t;
            shade(px, py, pz, bx, by, bz, k.third, u, k, Math.max(0, WATER_TOP - (py + by * path)), false);
        } else java.util.Arrays.fill(u, 0);
        float open = h.x >= 0 ? open(px, py, pz) : 1;
        for (int i = 0; i < 3; i++) {
            float through = (float) Math.exp(-absorb[i] * path);
            // light scattered back by the water itself
            float body = (light.amb[i] * .75f * open + light.key[i] * .16f * (float) Math.max(.15, light.dir[1])) * (.012f + waterCol[i] * .42f);
            u[i] = u[i] * through + body * (1 - through);
            if (face != 3) u[i] += light.amb[i] * .10f;                 // falling water is foamy
            out[i] = (float) (u[i] * (1 - fresnel) + m[i] * fresnel);
        }
        // ---- the path of light toward the sun or moon
        if (light.sunA > .5f) {
            double s = Math.max(0, rx * light.dir[0] + ry * light.dir[1] + rz * light.dir[2]);
            float g = (float) (Math.pow(s, 420) * 2.6 + Math.pow(s, 60) * .10) * (float) Math.min(1, fresnel * 2.5 + .1);
            if (g > .002f && h.x >= 0 && trace(px, py + 2e-3, pz, light.dir[0], light.dir[1], light.dir[2], 200, SHADOW | THROUGH_WATER, k.shadow)) g = 0;
            for (int i = 0; i < 3; i++) out[i] += light.key[i] * g;
        }
    }
}
