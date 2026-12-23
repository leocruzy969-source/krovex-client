package com.krovex.client.features;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Paints the "Your sky" cape as an ordinary cape picture (the 64 x 32 cape layout, {@link #S} times as fine) from a still
 * picture of the sky: a window that drifts slowly over it, a thin light rim and a small K. Plain arithmetic on pixel
 * arrays, so it can run on any thread and in tools. The launcher has a copy (ui/OutfitArt).
 */
public final class SkyPaint {
    private SkyPaint() {}

    /** Pixels per cape-layout pixel, and the size of the whole picture. */
    public static final int S = 16, W = 64 * S, H = 32 * S;
    /** The K on the outside face: centre and height in cape pixels (the face is 10 x 16). */
    static final float K_X = 5f, K_Y = 13.5f, K_H = 2.4f;
    static final float RIM = .26f;
    /** The Krovex K, 26 units high, centred on (0, 0). */
    private static final float[][] K = {{2, 1}, {9, 1}, {7.5f, 12}, {21, 1}, {29, 1}, {15.5f, 13}, {26, 27}, {17.5f, 27}, {9.8f, 16.8f}, {8.4f, 27}, {1.5f, 27}};

    /** A still sky shrunk so that one of its pixels is one pixel of the cape face, with the colours that go with it. */
    public record Still(int[] px, int w, int h, int rim, int mark) {}

    /** Size of the still sky, and of a picture that is best to make it from (16:10, seen like the sky previews). */
    static final int STILL_H = (int) Math.round(16 * S / .72), STILL_W = (int) Math.round(STILL_H * 1.6), FROM_W = 2 * STILL_W, FROM_H = 2 * STILL_H;

    /** From a 16:10 picture of the sky (its horizon is at 70% of the height): the face shows the part from the top to just below the horizon. */
    public static Still still(int[] src, int sw, int sh) {
        double k = 16.0 * S / (sh * .72);
        int w = (int) Math.round(sw * k), h = (int) Math.round(sh * k);
        int[] out = resize(src, sw, sh, w, h);
        long r = 0, g = 0, b = 0;
        int low = 0, lows = 0, bottom = Math.min(h, 16 * S);
        for (int y = 0; y < bottom; y++) for (int x = 0; x < w; x++) {
            int c = out[y * w + x];
            r += c >> 16 & 255; g += c >> 8 & 255; b += c & 255;
            if (y > (K_Y - K_H / 2) * S && y < (K_Y + K_H / 2) * S) { low += lum(c); lows++; }
        }
        int n = w * bottom, mean = (int) (r / n) << 16 | (int) (g / n) << 8 | (int) (b / n);
        boolean pale = low / Math.max(1, lows) > 165;
        return new Still(out, w, h, mix(vivid(mean), 0xFFFFFF, lum(mean) > 165 ? .85f : .4f), pale ? 0x241A44 : 0xFFFFFF);
    }

    /** Bigger or smaller without going soft (Catmull-Rom, one axis after the other). */
    private static int[] resize(int[] src, int sw, int sh, int w, int h) {
        float[] rows = new float[w * sh * 3];
        float[][] across = weights(sw, w), down = weights(sh, h);
        for (int x = 0; x < w; x++) {
            float[] k = across[x];
            for (int y = 0; y < sh; y++) {
                float r = 0, g = 0, b = 0;
                for (int i = 1; i < k.length; i++) {
                    int c = src[y * sw + Math.clamp((int) k[0] + i - 1, 0, sw - 1)];
                    r += (c >> 16 & 255) * k[i]; g += (c >> 8 & 255) * k[i]; b += (c & 255) * k[i];
                }
                int o = (y * w + x) * 3;
                rows[o] = r; rows[o + 1] = g; rows[o + 2] = b;
            }
        }
        int[] out = new int[w * h];
        for (int y = 0; y < h; y++) {
            float[] k = down[y];
            for (int x = 0; x < w; x++) {
                float r = 0, g = 0, b = 0;
                for (int i = 1; i < k.length; i++) {
                    int o = (Math.clamp((int) k[0] + i - 1, 0, sh - 1) * w + x) * 3;
                    r += rows[o] * k[i]; g += rows[o + 1] * k[i]; b += rows[o + 2] * k[i];
                }
                out[y * w + x] = Math.clamp(Math.round(r), 0, 255) << 16 | Math.clamp(Math.round(g), 0, 255) << 8 | Math.clamp(Math.round(b), 0, 255);
            }
        }
        return out;
    }

    /** For each of {@code to} pixels: {the first of the {@code from} pixels it is made of, the share of each}. */
    private static float[][] weights(int from, int to) {
        float step = from / (float) to, wide = Math.max(1, step);
        float[][] out = new float[to][];
        for (int i = 0; i < to; i++) {
            float mid = (i + .5f) * step - .5f, sum = 0;
            int first = (int) Math.ceil(mid - 2 * wide), last = (int) Math.floor(mid + 2 * wide);
            float[] k = new float[last - first + 2];
            k[0] = first;
            for (int j = first; j <= last; j++) {
                float d = Math.abs(j - mid) / wide;
                sum += k[j - first + 1] = d < 1 ? 1 + d * d * (1.5f * d - 2.5f) : d < 2 ? 2 + d * (-4 + d * (2.5f - .5f * d)) : 0;
            }
            for (int j = 1; j < k.length; j++) k[j] /= sum;
            out[i] = k;
        }
        return out;
    }

    /** Until the picture is there: the sky's three colours, straight up / middle / horizon. */
    public static Still still(int up, int middle, int horizon) {
        int[] src = new int[4 * 100];
        for (int y = 0; y < 100; y++) {
            float t = Math.min(1, y / 70f);
            Arrays.fill(src, y * 4, y * 4 + 4, t < .5f ? mix(up, middle, t * 2) : mix(middle, horizon, t * 2 - 1));
        }
        return still(src, 4, 100);
    }

    /** How far the window has drifted after {@code t} seconds: whole pixels of the still, so nothing is blended on the way. */
    static int drift(double t) { return (int) Math.round(Math.sin(t * Math.PI / 24) * 5 * S); }

    /** The colour of the still picture where the cape point ({@code fx}, {@code fy}) sees it, {@code drift} = {@link #drift}. */
    public static int at(Still sky, double fx, double fy, int drift) {
        double x = Math.round(sky.w() * .55) + (fx - 5) * S + drift - .5, y = fy * S + Math.round(.2 * S) - .5;
        x = Math.clamp(x, 0, sky.w() - 1.001);
        y = Math.clamp(y, 0, sky.h() - 1.001);
        int x0 = (int) x, y0 = (int) y;
        float u = (float) (x - x0), v = (float) (y - y0);
        int x1 = Math.min(x0 + 1, sky.w() - 1), y1 = Math.min(y0 + 1, sky.h() - 1);
        int[] p = sky.px();
        if (u < .01f && v < .01f) return p[y0 * sky.w() + x0];
        return mix(mix(p[y0 * sky.w() + x0], p[y0 * sky.w() + x1], u), mix(p[y1 * sky.w() + x0], p[y1 * sky.w() + x1], u), v);
    }

    /** The colour of a whole cape pixel around ({@code fx}, {@code fy}), for drawings made of plain boxes. */
    static int block(Still sky, float fx, float fy) {
        int r = 0, g = 0, b = 0;
        for (int i = 0; i < 64; i++) {
            int c = at(sky, fx + (i % 8 - 3.5) / 8, fy + (i / 8 - 3.5) / 8, 0);
            r += c >> 16 & 255; g += c >> 8 & 255; b += c & 255;
        }
        return r / 64 << 16 | g / 64 << 8 | b / 64;
    }

    /**
     * The whole cape picture into {@code out} (W x H, ARGB). {@code elytra} = the 24 x 22 elytra part of the game's own
     * elytra picture (its see-through pixels stay see-through), or null.
     */
    public static void paint(int[] out, Still sky, int drift, int[] elytra) {
        Arrays.fill(out, 0xFF000000 | sky.px()[Math.min(sky.h() - 1, 15 * S) * sky.w()]);
        int left = Math.round(sky.w() * .55f) - 5 * S + drift, lower = (int) Math.round(.2 * S), rim = Math.round(RIM * S);
        int[] columns = new int[10 * S];                                    // of the still, for the ten cape pixels of a face
        for (int x = 0; x < columns.length; x++) columns[x] = Math.clamp(left + x, 0, sky.w() - 1);
        for (int y = 0; y < 17 * S; y++) {
            int fy = Math.max(0, y - S), row = Math.min(sky.h() - 1, fy + lower) * sky.w();
            for (int x = 0; x < 22 * S; x++) {
                int fx = x < S ? 0 : x < 11 * S ? x - S : x < 12 * S ? 10 * S - 1 : x - 12 * S, c = sky.px()[row + columns[fx]];
                if (x >= 12 * S) c = mix(c, 0, .22f);                       // the inside is a little darker
                else if (x >= S && x < 11 * S && y >= S && (Math.min(fx, 10 * S - 1 - fx) < rim || Math.min(fy, 16 * S - 1 - fy) < rim)) c = mix(c, sky.rim(), .8f);
                out[y * W + x] = 0xFF000000 | c;
            }
        }
        float k = K_H * S / 26;
        int r = (int) Math.ceil(16 * k) + 1;
        int kx = Math.round((1 + K_X) * S), ky = Math.round((1 + K_Y) * S);
        for (int y = ky - r; y <= ky + r; y++) for (int x = kx - r; x <= kx + r; x++) {
            int in = 0;
            for (int s = 0; s < 16; s++) if (insideK((x - kx + (s % 4 + .5f) / 4) / k, (y - ky + (s / 4 + .5f) / 4) / k)) in++;
            if (in > 0) out[y * W + x] = 0xFF000000 | mix(out[y * W + x] & 0xFFFFFF, sky.mark(), in / 16f * .95f);
        }
        if (elytra == null) return;
        int brightest = 1;
        for (int p : elytra) if (p >>> 24 > 0) brightest = Math.max(brightest, lum(p));
        for (int y = 0; y < 22 * S; y++) {
            float fy = Math.clamp(Math.max(0, y + .5f - 2 * S) * .8f + lower - .5f, 0, sky.h() - 1.001f), v = fy - (int) fy;
            int above = (int) fy * sky.w(), below = above + sky.w();
            for (int x = 0; x < 24 * S; x++) {
                int p = elytra[y / S * 24 + x / S], at = y * W + 22 * S + x;
                if (p >>> 24 == 0) { out[at] = 0; continue; }
                // the two 10-wide wing faces show the whole window
                int fx = columns[x >= 14 * S ? x - 14 * S : x >= 12 * S ? 10 * S - 1 : Math.max(0, x - 2 * S)];
                out[at] = 0xFF000000 | mix(0, mix(sky.px()[above + fx], sky.px()[below + fx], v), .7f + .3f * lum(p) / brightest);
            }
        }
    }

    /** Halves a picture in place: the first {@code w} x {@code h} numbers are the smaller one ({@code px} held twice the size). See-through pixels do not darken the others. */
    static void half(int[] px, int w, int h) {
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            int i = 4 * y * w + 2 * x, n = 0, r = 0, g = 0, b = 0;
            for (int k = 0; k < 4; k++) {
                int c = px[i + (k & 1) + (k >> 1) * 2 * w];
                if (c >>> 24 == 0) continue;
                r += c >> 16 & 255; g += c >> 8 & 255; b += c & 255; n++;
            }
            px[y * w + x] = n < 2 ? 0 : 0xFF000000 | r / n << 16 | g / n << 8 | b / n;
        }
    }

    private static boolean insideK(float px, float py) {
        float x = px + 15.25f, y = py + 14;
        boolean in = false;
        for (int i = 0, j = K.length - 1; i < K.length; j = i++) {
            float[] a = K[i], b = K[j];
            if (a[1] > y != b[1] > y && x < (b[0] - a[0]) * (y - a[1]) / (b[1] - a[1]) + a[0]) in = !in;
        }
        return in;
    }

    /**
     * The K cut into flat slices, so it can lie on a rippling cape: {y0, y1, left at y0, right at y0, left at y1, right at
     * y1} in cape pixels of the outside face, K_H high.
     */
    static float[][] kSlices() {
        float k = K_H / 26;
        List<float[]> out = new ArrayList<>();
        float[] cuts = {1, 3.2f, 5.4f, 7.6f, 9.8f, 12, 13, 14.9f, 16.8f, 18.8f, 20.8f, 22.8f, 24.9f, 27};
        for (int c = 0; c + 1 < cuts.length; c++) {
            float y0 = cuts[c], y1 = cuts[c + 1], mid = (y0 + y1) / 2;
            List<float[]> edges = new ArrayList<>();                       // {x in the middle, x at y0, x at y1}
            for (int i = 0, j = K.length - 1; i < K.length; j = i++) {
                float[] a = K[i], b = K[j];
                if (a[1] > mid == b[1] > mid) continue;
                float m = (b[0] - a[0]) / (b[1] - a[1]);
                edges.add(new float[] {a[0] + (mid - a[1]) * m, a[0] + (y0 - a[1]) * m, a[0] + (y1 - a[1]) * m});
            }
            edges.sort((a, b) -> Float.compare(a[0], b[0]));
            for (int i = 0; i + 1 < edges.size(); i += 2) {
                float[] l = edges.get(i), r = edges.get(i + 1);
                out.add(new float[] {K_Y + (y0 - 14) * k, K_Y + (y1 - 14) * k, K_X + (l[1] - 15.25f) * k, K_X + (r[1] - 15.25f) * k,
                        K_X + (l[2] - 15.25f) * k, K_X + (r[2] - 15.25f) * k});
            }
        }
        return out.toArray(float[][]::new);
    }

    /** The same colour, stronger: twice as far from grey. */
    private static int vivid(int c) {
        int l = lum(c), r = 2 * (c >> 16 & 255) - l, g = 2 * (c >> 8 & 255) - l, b = 2 * (c & 255) - l;
        return Math.clamp(r, 0, 255) << 16 | Math.clamp(g, 0, 255) << 8 | Math.clamp(b, 0, 255);
    }

    static int mix(int a, int b, float t) {
        int k = Math.round(t * 256), n = 256 - k;                          // red and blue together, green by itself
        return ((a & 0xFF00FF) * n + (b & 0xFF00FF) * k + 0x800080 >>> 8 & 0xFF00FF) | ((a & 0xFF00) * n + (b & 0xFF00) * k + 0x8000 >>> 8 & 0xFF00);
    }

    static int lum(int c) { return ((c >> 16 & 255) * 299 + (c >> 8 & 255) * 587 + (c & 255) * 114) / 1000; }
}
