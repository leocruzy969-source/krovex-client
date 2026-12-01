package com.krovex.client.packmaker;

/** The web Pack Maker's colour helpers (hexToRgb, rgbToHsl, hslToRgb, shades, mix), ported number for number. */
public final class Px {
    private Px() {}

    public static final int[] WHITE = {255, 255, 255}, BLACK = {0, 0, 0};

    /** JS Math.round. */
    public static long jr(double v) { return (long) Math.floor(v + 0.5); }

    /** A value stored into a Uint8ClampedArray (canvas ImageData): clamp, round half to even. */
    public static int u8(double v) {
        if (Double.isNaN(v)) return 0;
        if (v <= 0) return 0;
        if (v >= 255) return 255;
        return (int) Math.rint(v);
    }

    public static int c8(int v) { return v < 0 ? 0 : Math.min(255, v); }

    public static int[] hexToRgb(String h) {
        h = h.replace("#", "");
        int[] o = new int[3];
        for (int i = 0; i < 3; i++) {
            try { o[i] = Integer.parseInt(h.substring(i * 2, i * 2 + 2), 16); } catch (RuntimeException e) { o[i] = 0; }
        }
        return o;
    }

    public static double[] rgbToHsl(double r, double g, double b) {
        r /= 255; g /= 255; b /= 255;
        double mx = Math.max(r, Math.max(g, b)), mn = Math.min(r, Math.min(g, b)), d = mx - mn, l = (mx + mn) / 2, h = 0, s = 0;
        if (d != 0) {
            s = l > 0.5 ? d / (2 - mx - mn) : d / (mx + mn);
            if (mx == r) h = (g - b) / d + (g < b ? 6 : 0);
            else if (mx == g) h = (b - r) / d + 2;
            else h = (r - g) / d + 4;
            h /= 6;
        }
        return new double[] {h, s, l};
    }

    public static double[] rgbToHsl(int[] c) { return rgbToHsl(c[0], c[1], c[2]); }

    private static double mod1(double t) { return ((t % 1) + 1) % 1; }

    public static int[] hslToRgb(double h, double s, double l) {
        h = mod1(h);
        if (s == 0) { int v = (int) jr(l * 255); return new int[] {v, v, v}; }
        double q = l < 0.5 ? l * (1 + s) : l + s - l * s, p = 2 * l - q;
        return new int[] {(int) jr(hue(p, q, h + 1.0 / 3) * 255), (int) jr(hue(p, q, h) * 255), (int) jr(hue(p, q, h - 1.0 / 3) * 255)};
    }

    private static double hue(double p, double q, double t) {
        t = mod1(t);
        return t < 1.0 / 6 ? p + (q - p) * 6 * t : t < 1.0 / 2 ? q : t < 2.0 / 3 ? p + (q - p) * (2.0 / 3 - t) * 6 : p;
    }

    public static int[] mix(int[] a, int[] b, double t) {
        return new int[] {(int) jr(a[0] + (b[0] - a[0]) * t), (int) jr(a[1] + (b[1] - a[1]) * t), (int) jr(a[2] + (b[2] - a[2]) * t)};
    }

    public static int[] mix(double[] a, double[] b, double t) {
        return new int[] {(int) jr(a[0] + (b[0] - a[0]) * t), (int) jr(a[1] + (b[1] - a[1]) * t), (int) jr(a[2] + (b[2] - a[2]) * t)};
    }

    /** shades(hex): light, accent, dark and outline tones of a colour. */
    public record Shades(int[] L, int[] A, int[] D, int[] o) {}

    public static Shades shades(String hex) {
        double[] hsl = rgbToHsl(hexToRgb(hex));
        double h = hsl[0], s = hsl[1], l = hsl[2];
        return new Shades(hslToRgb(h, s * 0.9, l + (1 - l) * 0.38), hslToRgb(h, s, l), hslToRgb(h, s, l * 0.62),
                hslToRgb(h, s * 0.5, Math.max(0.025, l * 0.16)));
    }

    public static int argb(int[] c) { return 0xFF000000 | (c[0] & 255) << 16 | (c[1] & 255) << 8 | (c[2] & 255); }

    public static int argb(int[] c, double a) { return (int) jr(Math.clamp(a, 0, 1) * 255) << 24 | (c[0] & 255) << 16 | (c[1] & 255) << 8 | (c[2] & 255); }

    public static java.awt.Color awt(int[] c) { return new java.awt.Color(Px.c8(c[0]), Px.c8(c[1]), Px.c8(c[2])); }

    public static java.awt.Color awt(int[] c, double a) { return new java.awt.Color(Px.c8(c[0]), Px.c8(c[1]), Px.c8(c[2]), (int) jr(Math.clamp(a, 0, 1) * 255)); }

    /** CSS css(c): every channel Math.round-ed (colours given as doubles). */
    public static int[] round(double[] c) { return new int[] {(int) jr(c[0]), (int) jr(c[1]), (int) jr(c[2])}; }

    /** "#rrggbb" valid? */
    public static boolean isHex(String s) { return s != null && s.matches("^#[0-9a-fA-F]{6}$"); }

    /** Relative luminance 0..1 used by the design (0.299 r + 0.587 g + 0.114 b). */
    public static double lum(int[] c) { return (0.299 * c[0] + 0.587 * c[1] + 0.114 * c[2]) / 255; }
}
