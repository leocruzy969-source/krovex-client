package com.krovex.launcher.ui;

import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javax.imageio.ImageIO;

/**
 * The "Your sky" cape and wings for the launcher's figures: a still window into one of the game's 35 skies. The skies come
 * from /assets/krovex-skies.jpg (7 x 5 pictures in the order of {@link #KINDS}, made from the mod's sky previews);
 * cape and wings are the game's (mod features/SkyPaint and Outfits.skyWing).
 */
final class SkyArt {
    private SkyArt() {}

    /** Like SkyCloth.KINDS in the mod: what follows "sky-" in a cape or wings key. */
    private static final String[] KINDS = {"topographic_lines", "thunderclouds", "aurora_ribbons", "starfield", "nebula", "synthwave",
            "galaxy", "dusk", "snowfall", "sakura", "ocean", "inferno", "matrix", "golden_hour", "vortex", "prism", "rainfall",
            "cosmic_rift", "meteors", "black_hole", "lanterns", "tempest", "ribbon_sky", "overcast", "squall", "majestic", "brooding",
            "moonlit_night", "blood_moon", "pastel_dawn", "clear_day", "cotton_candy", "ember_storm", "comet", "polar_night"};
    private static final String[] NAMES = {"Topographic Lines", "Rolling Thunderclouds", "Aurora Ribbons", "Starfield", "Nebula", "Synthwave",
            "Galaxy", "Dusk", "Winter Snowfall", "Cherry Blossom", "Deep Ocean", "Inferno", "Digital Rain", "Golden Hour", "Vortex", "Prism", "Rainfall",
            "Cosmic Rift", "Meteor Shower", "Black Hole", "Lantern Festival", "Tempest", "Ribbon Sky", "Overcast", "Squall", "Majestic Clouds", "Brooding Grey",
            "Moonlit Night", "Blood Moon", "Pastel Dawn", "Clear Day", "Cotton Candy", "Ember Storm", "Comet", "Polar Night"};
    private static final int COLUMNS = 7, ROWS = 5;
    /** How many times as fine as 64 x 32 the cape of a figure is (the pictures have 13 pixels for one of them). */
    static final int FINE = 12;
    private static final float RIM = .26f, K_Y = 13.5f, K_H = 2.4f;
    /** The Krovex K, 26 units high. */
    private static final float[][] K = {{2, 1}, {9, 1}, {7.5f, 12}, {21, 1}, {29, 1}, {15.5f, 13}, {26, 27}, {17.5f, 27}, {9.8f, 16.8f}, {8.4f, 27}, {1.5f, 27}};

    private static BufferedImage skies;
    private static int tileW, tileH;
    private static boolean missing;
    private static final Map<Integer, int[]> SHEETS = new HashMap<>();

    /** The sky in a key such as "sky-galaxy", -1 = none, or one this launcher does not know. */
    static int of(String key) {
        if (key != null && key.startsWith("sky-")) for (int i = 0; i < KINDS.length; i++) if (key.endsWith(KINDS[i]) && key.length() == KINDS[i].length() + 4) return i;
        return -1;
    }

    /** The name after "sky-" of a sky's number (one that does not exist = the first). */
    static String kind(int sky) { return KINDS[sky >= 0 && sky < KINDS.length ? sky : 0]; }

    static String name(int sky) { return NAMES[sky]; }

    /** The cape sheet of a sky in the usual layout, {@code scale} times 64 x 32 (ARGB); null when the pictures are missing. */
    static int[] cape(int sky, int scale) {
        if (skies() == null) return null;
        return SHEETS.computeIfAbsent(sky * 16 + scale, k -> paint(sky, scale));
    }

    private static int[] paint(int sky, int s) {
        int w = 64 * s, h = 32 * s;
        int[] out = new int[w * h];
        int rim = rim(sky);
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            double cx = (x + .5) / s, fy = Math.clamp((y + .5) / s - 1, 0, 16);
            double fx = cx < 1 ? 0 : cx < 11 ? cx - 1 : cx < 12 ? 10 : Math.min(10, cx - 12);
            int c = s < 4 ? around(sky, fx, fy) : at(sky, fx, fy);
            if (cx >= 12) c = mix(c, 0, .22f);                           // the inside is a little darker
            else if (cx > 1 && cx < 11 && y >= s) {
                double edge = Math.min(Math.min(fx, 10 - fx), Math.min(fy, 16 - fy));
                if (s == 1 ? edge < 1 : edge < RIM) c = mix(c, rim, s == 1 ? .3f : .8f);
            }
            out[y * w + x] = 0xFF000000 | c;
        }
        if (s < 4) return out;                                           // too coarse for the K
        float k = K_H * s / 26;
        int r = (int) Math.ceil(16 * k) + 1, kx = 6 * s, ky = Math.round((1 + K_Y) * s);
        int low = around(sky, 5, K_Y), mark = (low >> 16 & 255) * 3 + (low >> 8 & 255) * 6 + (low & 255) > 1650 ? 0x241A44 : 0xFFFFFF;
        for (int y = ky - r; y <= ky + r; y++) for (int x = kx - r; x <= kx + r; x++) {
            int in = 0;
            for (int p = 0; p < 16; p++) if (insideK((x - kx + (p % 4 + .5f) / 4) / k + 15.25f, (y - ky + (p / 4 + .5f) / 4) / k + 14)) in++;
            if (in > 0) out[y * w + x] = 0xFF000000 | mix(out[y * w + x] & 0xFFFFFF, mark, in / 16f * .95f);
        }
        return out;
    }

    /** The light round the edges: the sky's average colour, stronger and lighter. */
    private static int rim(int sky) {
        int r = 0, g = 0, b = 0;
        for (int i = 0; i < 100; i++) {
            int c = around(sky, i % 10 + .5, i / 10 * 1.6 + .8);
            r += c >> 16 & 255; g += c >> 8 & 255; b += c & 255;
        }
        r /= 100; g /= 100; b /= 100;
        int l = (r * 299 + g * 587 + b * 114) / 1000;
        int strong = Math.clamp(2 * r - l, 0, 255) << 16 | Math.clamp(2 * g - l, 0, 255) << 8 | Math.clamp(2 * b - l, 0, 255);
        return mix(strong, 0xFFFFFF, l > 165 ? .85f : .4f);
    }

    private static boolean insideK(float x, float y) {
        boolean in = false;
        for (int i = 0, j = K.length - 1; i < K.length; j = i++) {
            float[] a = K[i], b = K[j];
            if (a[1] > y != b[1] > y && x < (b[0] - a[0]) * (y - a[1]) / (b[1] - a[1]) + a[0]) in = !in;
        }
        return in;
    }

    /** One wing as coloured boxes: stepped feathers of sky with thin rims of light. */
    static void wing(int sky, List<float[]> b) {
        if (skies() == null) return;
        List<float[]> panes = new ArrayList<>();
        int rim = rim(sky), line = mix(rim, 0, .3f);
        OutfitArt.box(panes, 0, -.8f, .1f, 15.2f, .9f, .9f, 0);
        OutfitArt.box(b, 0, -1.05f, .1f, 15.3f, -.75f, .9f, rim);
        OutfitArt.box(b, 15.1f, -1.1f, .15f, 15.3f, 2.4f, .85f, rim);
        float[] feathers = {6.5f, 9.2f, 11.4f, 12.8f, 13f, 11.8f, 9.4f};
        for (int k = 0; k < feathers.length; k++) {
            float x0 = .3f + k * 2.12f, x1 = x0 + 2.12f, y = feathers[k], z = k % 2 == 0 ? .2f : .32f;
            OutfitArt.box(panes, x0, .8f, z, x1, y, z + .5f, 0);
            OutfitArt.box(panes, x0 + .55f, y, z, x1 - .55f, y + 1.3f, z + .5f, 0);
            OutfitArt.box(b, x0 + .45f, y + 1.2f, z - .06f, x1 - .45f, y + 1.42f, z + .56f, rim);
            OutfitArt.box(b, x0, y - .1f, z - .06f, x0 + .6f, y + .12f, z + .56f, rim);
            OutfitArt.box(b, x1 - .6f, y - .1f, z - .06f, x1, y + .12f, z + .56f, rim);
            if (k > 0) OutfitArt.box(b, x0 - .08f, .9f, .12f, x0 + .08f, Math.max(y, feathers[k - 1]), .9f, line);
        }
        for (float[] p : panes) {
            int nx = Math.max(1, Math.round(p[3] - p[0])), ny = Math.max(1, Math.round(p[4] - p[1]));
            float sx = (p[3] - p[0]) / nx, sy = (p[4] - p[1]) / ny;
            for (int i = 0; i < nx; i++) for (int j = 0; j < ny; j++) {
                float x = p[0] + i * sx, y = p[1] + j * sy;
                OutfitArt.box(b, x, y, p[2], x + sx, y + sy, p[5], around(sky, 5 + (x + sx / 2) * .9f, 1.5f + y + sy / 2));
            }
        }
    }

    /** The colour of a whole cape pixel around that point, so one star does not paint all of it. */
    private static int around(int sky, double fx, double fy) {
        int r = 0, g = 0, b = 0;
        for (int i = 0; i < 64; i++) {
            int c = at(sky, fx + (i % 8 - 3.5) / 8, fy + (i / 8 - 3.5) / 8);
            r += c >> 16 & 255; g += c >> 8 & 255; b += c & 255;
        }
        return r / 64 << 16 | g / 64 << 8 | b / 64;
    }

    /** The colour of the sky where the point ({@code fx}, {@code fy}) of a 10 x 16 cape sees it: from the top to just below the horizon. */
    private static int at(int sky, double fx, double fy) {
        double k = tileH * .72 / 16, x = Math.clamp(tileW * .55 + (fx - 5) * k, 0, tileW - 1.001), y = Math.clamp((fy + .2) * k, 0, tileH - 1.001);
        int x0 = (int) x, y0 = (int) y, ox = sky % COLUMNS * tileW, oy = sky / COLUMNS * tileH;
        float u = (float) (x - x0), v = (float) (y - y0);
        BufferedImage p = skies;
        int x1 = Math.min(x0 + 1, tileW - 1), y1 = Math.min(y0 + 1, tileH - 1);
        return mix(mix(p.getRGB(ox + x0, oy + y0), p.getRGB(ox + x1, oy + y0), u), mix(p.getRGB(ox + x0, oy + y1), p.getRGB(ox + x1, oy + y1), u), v);
    }

    private static BufferedImage skies() {
        if (skies == null && !missing) {
            try (InputStream in = SkyArt.class.getResourceAsStream("/assets/krovex-skies.jpg")) {
                if (in != null) skies = ImageIO.read(in);
            } catch (java.io.IOException ignored) {
                // no pictures: the figure goes without this cape
            }
            missing = skies == null || skies.getWidth() < COLUMNS * 40 || skies.getHeight() < ROWS * 25;
            if (missing) skies = null;
            else {
                tileW = skies.getWidth() / COLUMNS;
                tileH = skies.getHeight() / ROWS;
            }
        }
        return skies;
    }

    private static int mix(int a, int b, float t) {
        int r = Math.round((a >> 16 & 255) * (1 - t) + (b >> 16 & 255) * t);
        int g = Math.round((a >> 8 & 255) * (1 - t) + (b >> 8 & 255) * t);
        return r << 16 | g << 8 | Math.round((a & 255) * (1 - t) + (b & 255) * t);
    }
}
