package com.krovex.client.visuals;

/**
 * The colouring of Mace Colours, on plain ARGB pixels (no game classes, so it can be drawn offline). The metal gets the
 * colour and keeps its shading: dark pixels stay dark, highlights stay light. A coloured handle on a grey mace is left as
 * the pack made it; a mace that is coloured all over is recoloured as a whole.
 */
public final class MacePaint {
    private MacePaint() {}

    /** Which pixels take the colour, and how much the picture is brightened first so dark and white packs both show it. */
    public record Plan(boolean[][] metal, float gain) {}

    /** {@code frames}: the pictures of one mace (animation frames, or the parts of a 3D model), all {@code widths[i]} wide. */
    public static Plan plan(int[][] frames, int[] widths) {
        long grey = 0, all = 0;
        int[] bright = new int[256];
        for (int[] f : frames) for (int p : f) {
            if (p >>> 24 < 16) continue;
            all++;
            if (grey(p)) grey++;
        }
        boolean whole = grey < all * .76;                     // hardly any plain metal: the whole mace is the metal
        boolean[][] metal = new boolean[frames.length][];
        long marked = 0;
        for (int i = 0; i < frames.length; i++) {
            int[] f = frames[i];
            int w = widths[i], h = f.length / w;
            boolean[] m = metal[i] = new boolean[f.length];
            for (int k = 0; k < f.length; k++) {
                if (f[k] >>> 24 < 16) continue;
                m[k] = whole || grey(f[k]) && !inHandle(f, w, h, k);
                if (m[k]) { marked++; bright[light(f[k])]++; }
            }
        }
        long left = marked / 20;                              // the lightness only the top 5% goes over
        int top = 255;
        while (top > 1 && (left -= bright[top]) >= 0) top--;
        return new Plan(metal, Math.clamp(.8f * 255 / top, .7f, 2.2f));
    }

    /** The coloured copy of one frame. {@code strength} 0 = untouched, 1 = fully coloured. */
    public static int[] paint(int[] frame, boolean[] metal, float gain, int rgb, float strength) {
        int[] out = frame.clone();
        int r = rgb >> 16 & 255, g = rgb >> 8 & 255, b = rgb & 255;
        for (int i = 0; i < out.length; i++) {
            if (!metal[i]) continue;
            int p = out[i];
            float l = Math.min(1, light(p) / 255f * gain);
            out[i] = p & 0xFF000000 | mix(p >> 16 & 255, shade(r, l), strength) << 16
                    | mix(p >> 8 & 255, shade(g, l), strength) << 8 | mix(p & 255, shade(b, l), strength);
        }
        return out;
    }

    /** Black at 0, the colour itself just above the middle, on toward white for the highlights. */
    private static float shade(int c, float l) {
        return l < .55f ? c * l / .55f : c + (255 - c) * (l - .55f) / .45f * .75f;
    }

    private static int mix(int from, float to, float k) { return Math.clamp(Math.round(from + (to - from) * k), 0, 255); }

    private static int light(int p) {
        int r = p >> 16 & 255, g = p >> 8 & 255, b = p & 255;
        return (Math.max(r, Math.max(g, b)) + Math.min(r, Math.min(g, b))) / 2;
    }

    private static boolean grey(int p) {
        int r = p >> 16 & 255, g = p >> 8 & 255, b = p & 255, max = Math.max(r, Math.max(g, b));
        return max < 30 || (max - Math.min(r, Math.min(g, b))) < max * .32f;
    }

    /** A pale pixel with more coloured than grey ones round it is a highlight on the handle. */
    private static boolean inHandle(int[] f, int w, int h, int at) {
        int x = at % w, y = at / w, coloured = 0, plain = 0;
        for (int dy = -1; dy <= 1; dy++) for (int dx = -1; dx <= 1; dx++) {
            int nx = x + dx, ny = y + dy;
            if (dx == 0 && dy == 0 || nx < 0 || ny < 0 || nx >= w || ny >= h) continue;
            int p = f[ny * w + nx];
            if (p >>> 24 < 16) continue;
            if (grey(p)) plain++; else coloured++;
        }
        return coloured > plain;
    }
}
