package com.krovex.client.gui.kx.screens.title;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;

import static com.krovex.client.gui.kx.screens.title.SceneBlocks.*;

/**
 * A small real block world for the Scene title: terrain, water, trees and plants in a W x H x D grid, grown from the
 * scene settings. The camera stands near the front edge (column OX, OZ) and looks along +z; {@link SceneTracer} takes
 * the picture. Built off the game thread; the same settings always give the same world.
 */
final class SceneWorld {
    static final int W = 736, H = 112, D = 376, OX = W / 2, OZ = 20, SEA = 40;
    private static final int BW = W / 8, BH = H / 8, BD = D / 8;

    final byte[] v = new byte[W * H * D];
    /** True where an 8 x 8 x 8 group of cells holds anything (rays jump over the empty ones). */
    final boolean[] brick = new boolean[BW * BH * BD];
    /** First free row above the highest solid or leafy block of each column. */
    final short[] cover = new short[W * D];
    /** How much of the second place's colours (grass, leaves) a column has, 0..1. */
    final float[] blend = new float[W * D];
    /** Firefly bushes {x, y, z} near the camera. */
    final List<int[]> bushes = new ArrayList<>();

    // the camera
    double eyeY, pitch, yaw, fov = 62;
    /** Grass and leaf colours of the two places, and how murky the water is. */
    int grassA = 0x79C05A, grassB = 0x79C05A, leafA = 0x59AE30, leafB = 0x59AE30;
    int water = 0x3F76E4;
    float murk = 1;
    /** What lies beyond the grid: water to the horizon (else the land just fades into the haze). */
    boolean sea;

    private final SceneSpec spec;
    private final String land;
    private final int seed;
    private final boolean wet, snow, puddles;
    /** Left and right swapped, and three numbers 0..1 that move shores and hills: so every seed is a different place. */
    private final boolean flip;
    private final double va, vb, vc;
    private final short[] ground = new short[W * D];       // row of the top ground block, before trees

    static int at(int x, int y, int z) { return (y * D + z) * W + x; }

    private SceneWorld(SceneSpec s) {
        spec = s;
        land = s.land();
        seed = s.seed() * 7919 + land.hashCode();
        wet = s.water();
        puddles = s.puddles();
        snow = "snow".equals(s.weather()) || "snowy".equals(land);
        flip = hash(1, 4, seed) < .4;
        va = hash(2, 4, seed); vb = hash(3, 4, seed); vc = hash(4, 4, seed);
    }

    static SceneWorld build(SceneSpec s) {
        SceneWorld w = new SceneWorld(s);
        w.colours();
        if ("hills".equals(w.land)) w.placeHills();
        IntStream.range(0, D).parallel().forEach(w::terrainRow);
        if ("island".equals(w.land)) w.islands();
        w.camera();
        if (!s.noTrees()) w.trees();
        w.extras();
        for (int z = 0; z < D; z++) w.plantsRow(z);
        if (w.snow) IntStream.range(0, D).parallel().forEach(w::snowRow);
        w.finish();
        return w;
    }

    private void colours() {
        switch (land) {
            case "plains" -> { grassA = grassB = 0x91BD59; leafA = leafB = 0x77AB2F; }
            case "mountains" -> { grassA = 0x86B783; grassB = 0x8AB689; leafA = leafB = 0x68A55F; }
            case "snowy" -> { grassA = grassB = 0x80B497; leafA = leafB = 0x60A17B; }
            case "desert" -> { grassA = grassB = 0xBFB755; leafA = leafB = 0xAEA42A; }
            case "beach" -> { grassA = 0x8EB971; grassB = 0x79C05A; leafA = leafB = 0x71A74D; }
            case "lagoon" -> { grassA = 0x59C93C; grassB = 0x90814D; leafA = 0x30BB0B; leafB = 0x9E814D; }
            case "badlands" -> { grassA = grassB = 0x90814D; leafA = leafB = 0x9E814D; }
            case "swamp" -> { grassA = 0x6A7039; grassB = 0x4C763C; leafA = leafB = 0x6A7039; water = 0x617B64; murk = 3f; }
            default -> { }
        }
    }

    // ------------------------------------------------------------------ land shapes

    /** Height of the ground (a row, not yet rounded) at {@code x} right of and {@code z} ahead of the camera. */
    private double height(double x, double z) {
        if (flip) x = -x;
        return wet ? shape(x, z) : dry(shape(x, z), x, z);
    }

    /** Water is off: the land grows its own hills, dunes and rocks, so nothing looks like a drained lake. */
    private double dry(double h, double x, double z) {
        double a = fbm(x / 46, z / 46, seed + 501, 3), b = fbm(x / 17, z / 17, seed + 517, 2), grow = smooth(12, 52, z), knoll = smooth(-.08, .42, a);
        return h + switch (land) {
            case "plains" -> grow * (11 * knoll + 1.4 * b);
            case "mountains" -> grow * (12 * knoll + 2 * b + 9 * smooth(.30, .38, b));                  // foothills with bare rocks
            case "beach" -> grow * (15 * knoll + 1.6 * b);
            case "lagoon" -> grow * (13 * knoll + 2 * b);
            case "snowy" -> grow * (13 * knoll + 2 * b);
            case "desert" -> grow * 4 * knoll + smooth(34, 80, z + Math.abs(x) * .6) * (7 * smooth(.10, .15, a) + 8 * smooth(.24, .28, a + .12 * b));   // sandstone rocks in steps
            case "badlands" -> smooth(58, 120, z + Math.abs(x) * .7) * (12 * smooth(.04, .09, a) + 10 * smooth(.18, .22, a + .15 * b));  // more buttes
            case "swamp" -> grow * (8 * knoll + 1.5 * b);
            case "island" -> 12 * knoll + 1.5 * b;                                                        // green hills far below
            default -> 0;                                                                                 // hills: see hillLand
        };
    }

    private double shape(double x, double z) {
        double n1 = fbm(x / 70, z / 70, seed, 4), n2 = fbm(x / 26, z / 26, seed + 50, 3), n3 = fbm(x / 160, z / 160, seed + 90, 3);
        switch (land) {
            case "plains" -> {
                double h = SEA + 4 + 2.6 * n1 + 1.2 * n2 + 22 * smooth(170, 340, z) * Math.max(0, n3 + .25);
                return pond(h, x, z, 30 - 30 * va + 10 * noise(z / 50, 3, seed + 7), 54 + 26 * vc, 22 + 24 * vb, 16 + 16 * vb, 5);
            }
            case "mountains" -> {
                double far = smooth(60, 210, z + 46 * n3 + Math.abs(x) * .42);
                double ridge = ridge(x / 105, z / 105, seed + 11);
                double h = SEA + 3.5 + 3 * n1 + 1.6 * n2 + far * (10 + 62 * ridge * ridge + 9 * n2);
                if (!wet) return h;
                double lake = 1 - Math.hypot((x - 34 + 48 * va) / (44 + 40 * vb + 14 * n2), (z - 50 - 24 * vc) / (34 + 24 * vb + 10 * n2));
                return h + (SEA - 7 - h) * smooth(-.18, .5, lake);
            }
            case "beach" -> {
                // the shore runs away to the left; open sea ahead and right; green hills behind the sand
                double shore = -6 - 10 * vb - z * (.18 + .34 * vc) + 18 * noise(z / 60, 1, seed + 3) + 6 * n2 - x;
                double h = SEA + .4 + Math.clamp(shore * .16, -13, 2.6) + Math.max(0, n2) * .8;
                h += smooth(18, 60, shore) * (9 + 11 * n1 + 12 * Math.max(0, n3)) + smooth(70, 150, shore) * 14;
                double isle = 1 - Math.hypot((x - 40 - 110 * va) / (40 + 40 * vb), (z - 150 - 120 * vc) / (28 + 30 * vb)) + .25 * n2;
                h += smooth(0, .7, isle) * 30;
                return wet ? h : Math.max(h, SEA + 3.2 + 2.6 * n1 + 1.8 * n2 + 14 * smooth(190, 340, z) * Math.max(0, n3 + .35));      // no water: dunes and meadow
            }
            case "snowy" -> {
                double far = smooth(110, 260, z + Math.abs(x) * .3 + 30 * n3), r = ridge(x / 90, z / 90, seed + 11);
                double h = SEA + 5 + 6 * n1 + 2 * n2 + far * (12 + 40 * r * r);
                return pond(h, x, z, 30 - 30 * va, 60 + 12 * vc, 38 + 36 * vb, 28 + 24 * vb, 5);
            }
            case "desert" -> {
                double dune = n1 + .5 * Math.sin((x * .6 + z) / 15 + 3 * n1);
                double h = SEA + 5 + (2 + 3.5 * smooth(24, 110, z + Math.abs(x))) * dune + .7 * n2 + 24 * smooth(190, 330, z) * Math.max(0, n3 + .2);
                return pond(h, x, z, 22, 44, 27, 17, 4);
            }
            case "lagoon" -> {
                double floor = SEA - 5.5 + 2.6 * n1 + 2 * n2 - 2.5 * smooth(40, 110, z);
                double right = smooth(0, 26, x - (8 + 40 * va) - 18 * noise(z / 42, 5, seed + 4) + smooth(90, 190, z) * 40) * smooth(30 + 34 * vb, 56 + 42 * vb, z + 10 * n2);
                double left = smooth(0, 34, -x - (26 + 46 * vc) - 22 * noise(z / 50, 8, seed + 5) + smooth(120, 210, z) * 60) * smooth(62 + 40 * va, 96 + 50 * va, z + 12 * n2);
                double back = smooth(205, 245, z + 22 * n1);
                double h = floor + right * (9 + 5 * n1 + 13 * smooth(120, 260, x + z * .5)) + left * (9.5 + 4 * n1 + 9 * smooth(60, 160, -x));
                h = Math.max(h, floor + back * (14 + 22 * Math.max(0, n3 + .3) + 5 * n1));
                if (vb > .35) {      // an islet in the open water
                    double islet = 1 - Math.hypot((x + 24 - 60 * vc) / (12 + 16 * va), (z - 70 - 60 * vb) / (9 + 12 * va)) + .25 * n2;
                    h = Math.max(h, floor + smooth(-.1, .55, islet) * 10.5);
                }
                // the ledge the camera stands on
                double ledge = 1 - Math.hypot((x - 4 - 3 * n2) / 12, (z + 3) / 12.5);
                h = Math.max(h, SEA + 2.2 - 8 * smooth(.42, -.1, ledge) + .6 * n2);
                return wet ? h : Math.max(h, SEA + 2.4 + 2.4 * n1 + 1.8 * n2);                 // no water: a dry valley
            }
            case "badlands" -> {
                double far = smooth(36, 120, z + 34 * n1 + Math.abs(x - 8) * .5);
                double at = fbm(x / 62, z / 62, seed + 21, 3) + .05 * n2 + .22 * smooth(150, 300, z);
                double mesa = .45 * smooth(-.10, -.05, at) + .55 * smooth(.05, .10, at);           // cliffs with a ledge halfway
                double top = smooth(.16, .22, fbm(x / 40, z / 40, seed + 22, 2));
                double h = SEA + 3 + 2.2 * n1 + 1.6 * n2 + far * (3 + mesa * (26 + 13 * n3) + 11 * top * mesa);
                return river(h, x - 22 + 24 * va, z, 7 + 5 * vb, 5);
            }
            case "swamp" -> {
                double h = SEA - .4 + 2.5 * n2 + 1.8 * fbm(x / 13, z / 13, seed + 33, 2) + 6 * smooth(180, 320, z) * (n3 + .6);
                return Math.max(h, SEA - 4) + (wet ? 0 : 2.5);
            }
            case "island" -> { return wet ? SEA - 14 + 5 * n1 : SEA - 20 + 7 * n1 + 3 * n2; }
            default -> { return hillLand(x, z, n1, n2); }
        }
    }

    // ------------------------------------------------------------------ the Hills land

    /**
     * The hills: {x, z, half width, half depth, height}. Placed like a picture, not left to noise: a knoll under the
     * camera, a slope close by that frames one side, big round hills in the middle distance, and two long rows behind
     * them that overlap and turn blue in the haze. Every seed moves and resizes them.
     */
    private static final double[][] HILLS = {
            {0, -10, 40, 36, 12}, {-50, 30, 46, 48, 20}, {70, 46, 50, 42, 15},
            {-66, 108, 70, 54, 30}, {22, 136, 72, 50, 27}, {112, 112, 66, 58, 32},
            {-160, 196, 96, 66, 38}, {-44, 222, 92, 58, 37}, {76, 218, 94, 62, 40}, {190, 200, 94, 70, 38},
            {-260, 300, 116, 70, 43}, {-120, 316, 112, 62, 44}, {6, 322, 106, 58, 45}, {132, 312, 112, 64, 44}, {270, 300, 116, 70, 43},
            {-2, 78, 40, 32, 13}};        // the last one only without water, where the river would run
    private final double[][] hills = new double[HILLS.length][];

    private void placeHills() {
        for (int i = 0; i < HILLS.length; i++) {
            double[] h = HILLS[i].clone();
            double loose = i == 0 ? 0 : i < 3 ? 12 : 34;
            h[0] += loose * (hash(i, 1, seed + 300) - .5); h[1] += loose * .7 * (hash(i, 2, seed + 300) - .5);
            h[2] *= .9 + .25 * hash(i, 3, seed + 300); h[3] *= .9 + .25 * hash(i, 4, seed + 300);
            if (i > 0) h[4] *= .84 + .3 * hash(i, 5, seed + 300);
            hills[i] = h;
        }
    }

    /** Round hills that grow out of each other, with a valley floor between them. */
    private double hillLand(double x, double z, double n1, double n2) {
        double wx = x + 11 * fbm(x / 40, z / 40, seed + 301, 2), wz = z + 11 * fbm(x / 40, z / 40, seed + 302, 2), sum = 0;
        for (int i = 0; i < hills.length - (wet ? 1 : 0); i++) {
            double[] h = hills[i];
            double dx = (wx - h[0]) / h[2], dz = (wz - h[1]) / h[3], d = dx * dx + dz * dz;
            if (d >= 1) continue;
            double e = h[4] * smooth(1, 0, Math.sqrt(d));                  // flat foot, steepest halfway, round top
            e *= e;
            sum += e * e;                                                  // the 4th root of the sum: hills melt into each other
        }
        double hill = Math.sqrt(Math.sqrt(sum)) * (1 + .34 * fbm(x / 30, z / 30, seed + 303, 3));          // shoulders and dips, no perfect domes
        double h = SEA + 4.5 + 2 * n1 + 1.3 * n2 + 1.5 * fbm(x / 10, z / 10, seed + 304, 2);
        if (wet) {
            // a small river winds through the valley; the hills step back from it and close the view behind it
            double bend = riverBend(z), side = Math.abs(x - 14 + 24 * va - bend), wide = 4.5 + 3 * vb, open = smooth(225, 175, z);
            hill *= 1 - open * smooth(wide + 34, wide + 2, side) * smooth(4, 34, z);
            h += hill;
            h += (SEA - 4 - h) * smooth(2.5, .6, side / (wide + Math.max(0, z) * .02)) * open * smooth(8, 26, z);
        } else h += hill;
        return h > 78 ? 78 + 10 * (1 - Math.exp((78 - h) / 10)) : h;       // the grid ends at 90: round off, never cut flat
    }

    private double riverBend(double z) { return 46 * noise(z / 88, 2, seed + 61) * smooth(0, 60, z) + 14 * noise(z / 31, 6, seed + 62); }

    /** Carves a rounded pond into {@code h} (nothing when water is off). */
    private double pond(double h, double x, double z, double cx, double cz, double rx, double rz, double deep) {
        if (!wet) return h;
        double k = 1 - Math.hypot((x - cx) / rx, (z - cz) / rz) + .22 * fbm(x / 18, z / 18, seed + 71, 2);
        return h + (SEA - deep - h) * smooth(-.35, .42, k);
    }

    /** Carves a winding river that runs away from the camera. */
    private double river(double h, double x, double z, double wide, double deep) {
        if (!wet) return h;
        double d = Math.abs(x - riverBend(z)) / (wide + Math.max(0, z) * .035);
        return h + (SEA - deep - h) * smooth(2.6, .55, d);
    }

    private void terrainRow(int gz) {
        int z = gz - OZ, n = W + 2;
        // heights of this row and its neighbours (for the steepness)
        int[] hs = new int[n], up = new int[n], dn = new int[n];
        for (int i = 0; i < n; i++) {
            int x = i - 1 - OX;
            if (Math.abs(x) > 1.45 * Math.max(0, z) + 62) continue;                          // never in view
            hs[i] = row(height(x, z)); up[i] = row(height(x, z + 1)); dn[i] = row(height(x, z - 1));
        }
        for (int gx = 0; gx < W; gx++) {
            int x = gx - OX, h = hs[gx + 1];
            if (h == 0 || hs[gx] == 0 || hs[gx + 2] == 0) continue;
            ground[gz * W + gx] = (short) h;
            blend[gz * W + gx] = (float) place(x, z);
            int slope = Math.max(Math.max(Math.abs(hs[gx] - h), Math.abs(hs[gx + 2] - h)), Math.max(Math.abs(up[gx + 1] - h), Math.abs(dn[gx + 1] - h)));
            column(gx, gz, x, z, h, slope);
            if (hasWater()) for (int y = h + 1; y <= SEA; y++) v[at(gx, y, gz)] = (byte) (y == SEA && "snowy".equals(land) && !openIce(x, z) ? ICE : WATER);
        }
    }

    private static int row(double h) { return (int) Math.clamp(Math.round(h), 1, H - 22); }

    private boolean openIce(int x, int z) { return fbm(x / 22.0, z / 22.0, seed + 81, 2) > .12; }

    private boolean hasWater() { return wet; }

    /** Share of the second place's colours. */
    private double place(int right, int z) {
        int x = flip ? -right : right;
        return switch (land) {
            case "lagoon" -> smooth(-18, -46, x + 10 * noise(z / 30.0, 4, seed)) * smooth(60, 90, z);
            case "mountains", "beach", "swamp" -> Math.clamp(.5 + .9 * fbm(x / 60.0, z / 60.0, seed + 17, 2), 0, 1);
            default -> 0;
        };
    }

    private void column(int gx, int gz, int x, int z, int h, int slope) {
        double r = rnd(x, z, 1), patch = fbm(x / 9.0, z / 9.0, seed + 41, 2);
        boolean under = hasWater() && h < SEA, shore = hasWater() && h <= SEA + 1;
        for (int y = Math.max(0, h - 26 - slope); y <= h; y++) {
            int d = h - y, b;
            if (under) b = d > 3 ? STONE : patch > .50 ? CLAY : patch > .30 ? GRAVEL : patch < -.42 ? (d == 0 ? DIRT : STONE)
                    : "badlands".equals(land) ? RED_SAND : "swamp".equals(land) ? (r < .5 ? MUD : DIRT) : "hills".equals(land) && patch < 0 ? DIRT : SAND;
            else b = switch (land) {
                case "desert" -> !wet && slope >= 3 ? (y % 7 == 3 ? TERRA_YELLOW : SANDSTONE) : d < 4 ? SAND : SANDSTONE;
                case "badlands" -> badland(x, y, z, d, slope, h);
                case "beach" -> h <= SEA + 3 ? (d < 4 ? SAND : SANDSTONE) : soil(d, slope, r, patch);
                case "lagoon" -> blend[gz * W + gx] > .5 ? badland(x, y, z, d, slope, h) : h <= SEA + 2 ? (d < 3 ? SAND : SANDSTONE) : soil(d, slope, r, patch);
                case "mountains" -> {
                    double line = SEA + 33 + 5 * patch;
                    if (y > line && slope < 5) yield d < 2 ? SNOW : rock(x, y, z);
                    if (slope >= 3 || h > SEA + 27 + 4 * patch) yield d == 0 && slope < 4 && h < line && patch > .1 ? GRASS : rock(x, y, z);
                    yield shore && patch > 0 ? GRAVEL : soil(d, slope, r, patch);
                }
                case "snowy" -> slope >= 4 && d > 0 ? rock(x, y, z) : h > SEA + 36 ? (d < 2 ? SNOW : rock(x, y, z)) : soil(d, 0, r, 0);
                case "swamp" -> d == 0 ? (shore && patch > .25 ? MUD : GRASS) : d < 4 ? DIRT : STONE;
                default -> shore && patch > -.1 ? (d < 3 ? SAND : STONE) : soil(d, slope, r, patch);
            };
            v[at(gx, y, gz)] = (byte) b;
        }
    }

    private int soil(int d, int slope, double r, double patch) {
        if (slope >= 4 && d > 0) return r < .16 ? ANDESITE : STONE;
        if (d == 0) return slope < 2 && patch > .5 && !snow ? COARSE : GRASS;
        return d < 4 && !(slope >= 2 && "mountains".equals(land)) ? DIRT : STONE;
    }

    private int rock(int x, int y, int z) {
        double n = fbm(x / 11.0 + y * .13, z / 11.0 - y * .09, seed + 55, 2);
        return n > .34 ? ANDESITE : n < -.4 ? DIORITE : n < -.3 ? GRAVEL : STONE;
    }

    /** Badlands: red sand on the flats, banded terracotta on the slopes. */
    private int badland(int x, int y, int z, int d, int slope, int h) {
        if (slope < 3 && d < 2 && h < SEA + 13) return d == 0 ? RED_SAND : TERRA_ORANGE;
        if (slope < 3 && d == 0 && h > SEA + 22) return rnd(x, z, 5) < .55 ? GRASS : COARSE;
        int band = y + (int) Math.round(1.6 * fbm(x / 48.0, z / 48.0, seed + 63, 2));
        double k = hash(band, 7, seed + 64);
        return k < .34 ? TERRA : k < .60 ? TERRA_ORANGE : k < .70 ? TERRA_YELLOW : k < .78 ? TERRA_WHITE : k < .87 ? TERRA_RED : k < .95 ? TERRA_BROWN : TERRA_GREY;
    }

    /** Floating islands over the sea: {x, z, radius, top row}. The last one is under the camera. */
    private int islandX(int[] s) { return s[0] + (s[2] == 13 ? 0 : (int) (22 * noise(s[0] * .37, s[1] * .21, seed))); }

    private void islands() {
        int[][] isles = {{26, 58, 34, 66}, {-62, 92, 24, 74}, {96, 128, 30, 78}, {-24, 168, 26, 70}, {-150, 178, 34, 82}, {52, 226, 30, 86},
                {190, 236, 36, 72}, {-96, 280, 32, 76}, {126, 318, 34, 84}, {-230, 300, 36, 72}, {6, -4, 13, 64}};
        for (int[] s : isles) {
            int cx = (flip ? -1 : 1) * islandX(s), cz = s[1], R = s[2], m = R * 3 / 2;
            for (int gz = Math.max(0, cz - m + OZ); gz < Math.min(D, cz + m + OZ); gz++) for (int gx = Math.max(0, cx - m + OX); gx < Math.min(W, cx + m + OX); gx++) {
                int x = gx - OX, z = gz - OZ;
                double k = 1 - Math.hypot(x - cx, z - cz) / R + .3 * fbm(x / 15.0, z / 15.0, seed + 5, 3);
                if (k <= 0) continue;
                int top = s[3] + (int) Math.round(2.5 * fbm(x / 22.0, z / 22.0, seed + 6, 2) + 2.2 * smooth(.1, .8, k));
                double spike = Math.pow(Math.min(1, k), .75) * R * .95 * (.75 + .55 * fbm(x / 8.0, z / 8.0, seed + 8, 3));
                int low = Math.max(SEA + 3, top - 1 - (int) Math.round(spike));
                for (int y = low; y <= top; y++) {
                    int d = top - y;
                    v[at(gx, y, gz)] = (byte) (d == 0 ? GRASS : d < 4 ? DIRT : rock(x, y, z));
                }
                ground[gz * W + gx] = (short) top;
            }
        }
        if (!wet) return;
        // water pouring over the front edge of the first three islands, down to the sea
        for (int i = 0; i < 3; i++) {
            int[] s = isles[i];
            int gx = (flip ? -1 : 1) * islandX(s) + (i == 1 ? 9 : -5) + OX;
            for (int gz = s[1] + OZ; gz > 1; gz--) {
                if (ground[gz * W + gx] > SEA + 6) continue;
                int edge = ground[(gz + 1) * W + gx];
                for (int w = -1; w <= 1; w++) {
                    for (int y = SEA + 1; y <= edge - 1; y++) if (v[at(gx + w, y, gz)] == AIR) v[at(gx + w, y, gz)] = WATER;
                    for (int b = 1; b < 12; b++) {
                        int c = ground[(gz + b) * W + gx + w];
                        if (c > SEA + 6) { v[at(gx + w, c, gz + b)] = WATER; if (c + 1 < H) v[at(gx + w, c + 1, gz + b)] = AIR; }
                    }
                }
                break;
            }
        }
    }

    // ------------------------------------------------------------------ camera

    private void camera() {
        double lift;
        switch (land) {
            case "plains" -> { lift = 6; pitch = -6; }
            case "mountains" -> { lift = 7; pitch = -1; }
            case "beach" -> { lift = 7; pitch = -6; yaw = flip ? 4 : -4; }
            case "snowy" -> { lift = 6.5; pitch = -4; }
            case "desert" -> { lift = 8; pitch = -5; }
            case "lagoon" -> { lift = 4; pitch = -7; }
            case "badlands" -> { lift = 6.5; pitch = -1; }
            case "swamp" -> { lift = 4.5; pitch = -4; }
            case "island" -> { lift = 8; pitch = -5; }
            default -> { lift = 6; pitch = -5; }
        }
        // stand above the highest ground right around the camera, and see over what is just ahead
        double g = SEA;
        for (int z = -3; z <= 3; z++) for (int x = -3; x <= 3; x++) g = Math.max(g, ground[(z + OZ) * W + x + OX]);
        double eye = g + 1 + lift;
        for (int z = 4; z < 46; z++) for (int x = -z / 2; x <= z / 2; x += 2) eye = Math.max(eye, ground[(z + OZ) * W + x + OX] + 4 - z * .03);
        eyeY = Math.min(H - 8, eye);
        sea = wet && ("beach".equals(land) || "lagoon".equals(land) || "island".equals(land));
    }

    // ------------------------------------------------------------------ trees

    /**
     * While trees grow: which tree holds each column (0 = none), the cells the growing tree changed (index, old block) so it
     * can be taken back, and the columns it reached. A tree whose columns touch another tree's (or sit right next to them)
     * is taken back and tried once more elsewhere in its cell, so trees never grow into each other.
     */
    private int[] owner;
    private int[] stamp, undo = new int[4096], reached = new int[1024];
    private int undoN, reachN, growing;
    /** Crown size of the growing tree: 1, smaller for a second try in a crowded spot. */
    private double crown = 1;

    private void trees() {
        owner = new int[W * D];
        stamp = new int[W * D];
        growing = 0;
        boolean many = spec.amount() == 2;
        int cell = many ? 6 : 8;
        // pass 0 = the spots trees always had (3 tries a cell); pass 1 = a grid shifted by half a cell that tries once more
        // only where pass 0 lost a tree to crowding, so a forest stays about as full and open land does not get more trees
        int cw = W / cell, cd = D / cell;
        boolean[] lost = new boolean[cw * cd];
        for (int pass = 0; pass < 2; pass++) {
            int off = pass * cell / 2, salt = pass * 100;
            for (int cz = 0; cz < (D - off) / cell; cz++) for (int cx = 0; cx < (W - off) / cell; cx++) {
                if (pass == 1 && (cx + 1 >= cw || cz + 1 >= cd || !lost[(cz + 1) * cw + cx + 1])) continue;
                double r0 = pass == 1 ? -1 : rnd(cx, cz, 11);
                int kind = SceneSpec.index(SceneSpec.TREES, spec.trees().get((int) (rnd(cx, cz, salt + 14) * spec.trees().size()) % spec.trees().size()));
                int got = tryTree(cx, cz, cell, off, salt, many, r0, kind, 0);
                boolean crowded = got == CROWDED;
                for (int attempt = 1; attempt < 3 && got != PLACED && crowded; attempt++) got = tryTree(cx, cz, cell, off, salt, many, r0, kind, attempt);
                if (pass == 0 && crowded && got != PLACED) lost[cz * cw + cx] = true;
            }
        }
        owner = null;
        stamp = null;
    }

    private static final int PLACED = 0, NO_SPOT = 1, CROWDED = 2;

    /** One spot in a cell (try 0 = where trees always stood, 1 and 2 = other spots of the cell, other shapes). */
    private int tryTree(int cx, int cz, int cell, int off, int salt, boolean many, double r0, int kind, int attempt) {
        int gx = off + cx * cell + (int) (rnd(cx, cz, salt + (attempt == 0 ? 12 : 14 + 2 * attempt)) * cell), gz = off + cz * cell + (int) (rnd(cx, cz, salt + (attempt == 0 ? 13 : 15 + 2 * attempt)) * cell), x = gx - OX, z = gz - OZ;
        if (gx < 8 || gz < 8 || gx > W - 9 || gz > D - 9 || Math.abs(x) > 1.3 * z + 46) return NO_SPOT;
        double forest = fbm(x / 44.0, z / 44.0, seed + 23, 3), want = switch (land) {
            case "plains" -> .05 + .5 * smooth(.2, .45, forest);
            case "desert" -> .5;
            case "beach" -> .45 + .4 * forest;
            case "badlands" -> .16;
            case "swamp" -> .34 + .2 * forest;
            case "lagoon" -> blend[gz * W + gx] > .5 ? .05 : .9;
            case "island" -> .34;
            case "mountains" -> .34 + .9 * forest;
            case "hills" -> .08 + .85 * smooth(.0, .45, forest);         // groves, with open slopes between them
            default -> .38 + .9 * forest;
        } * (many ? "hills".equals(land) ? 1.1 : 1.7 : .72);
        if (r0 > want) return NO_SPOT;
        int g = ground[gz * W + gx];
        if ("hills".equals(land) && rnd(cx, cz, salt + 15) < .7 * smooth(SEA + 12, SEA + 28, g)) return NO_SPOT;        // mostly bare tops: their round outline shows
        int on = g > 0 ? v[at(gx, g, gz)] : 0;
        boolean soil = on == GRASS || on == COARSE && !"badlands".equals(land) || "desert".equals(land) && on == SAND && (wet ? nearWater(gx, gz, 10) : forest > .06);
        if (!soil || g > H - 24) return NO_SPOT;
        int reach = kind == 3 || kind == 4 || kind == 6 || kind == 7 ? 7 : 4;
        // nothing in front of the lens, and a way to look through
        if (z < 9 + reach || z < 46 && Math.abs(x) < reach + 5 + z * ("hills".equals(land) ? .55 : many ? .16 : .26) || Math.hypot(x, z) < 15 + reach) return NO_SPOT;
        // grow it, then take it back if it reached a column of another tree or the one-block gap around one
        int id = ++growing;
        undoN = reachN = 0;
        crown = attempt == 0 && salt == 0 ? 1 : .7;
        tree(kind, gx, g + 1, gz, cx * 7349 + cz + attempt * 104729 + salt * 15485863);
        crown = 1;
        for (int i = 0; i < reachN; i++) {
            int c = reached[i], rx = c % W, rz = c / W;
            for (int dz = -1; dz <= 1; dz++) for (int dx = -1; dx <= 1; dx++) {
                int nx = rx + dx, nz = rz + dz;
                if (nx < 0 || nz < 0 || nx >= W || nz >= D) continue;
                int o = owner[nz * W + nx];
                if (o != 0 && o != id) {
                    for (int j = undoN - 2; j >= 0; j -= 2) v[undo[j]] = (byte) undo[j + 1];
                    undoN = reachN = 0;
                    return CROWDED;
                }
            }
        }
        for (int i = 0; i < reachN; i++) owner[reached[i]] = id;
        undoN = reachN = 0;
        return PLACED;
    }

    /** Notes a cell the growing tree reached, and its old block when it is about to change. */
    private void touch(int i, boolean change) {
        if (owner == null) return;
        int col = i % (W * D);
        if (stamp[col] != growing) {
            stamp[col] = growing;
            if (reachN == reached.length) reached = java.util.Arrays.copyOf(reached, reachN * 2);
            reached[reachN++] = col;
        }
        if (change) {
            if (undoN + 2 > undo.length) undo = java.util.Arrays.copyOf(undo, undo.length * 2);
            undo[undoN++] = i;
            undo[undoN++] = v[i];
        }
    }

    private boolean nearWater(int gx, int gz, int r) {
        if (!hasWater()) return false;
        for (int dz = -r; dz <= r; dz += 2) for (int dx = -r; dx <= r; dx += 2) {
            int x = gx + dx, z = gz + dz;
            if (x >= 0 && z >= 0 && x < W && z < D && ground[z * W + x] > 0 && ground[z * W + x] < SEA) return true;
        }
        return false;
    }

    private int get(int x, int y, int z) { return x < 0 || y < 0 || z < 0 || x >= W || y >= H || z >= D ? AIR : v[at(x, y, z)]; }

    private void set(int x, int y, int z, int b) {
        if (x >= 0 && y >= 0 && z >= 0 && x < W && y < H && z < D) { int i = at(x, y, z); touch(i, true); v[i] = (byte) b; }
    }

    /** Sets a free cell (logs also replace leaves). */
    private void put(int x, int y, int z, int b) {
        if (x < 0 || y < 0 || z < 0 || x >= W || y >= H || z >= D) return;
        int i = at(x, y, z), old = v[i];
        boolean change = old == AIR || b >= LOG && b < LEAVES && SHAPE[old] == LEAF;
        touch(i, change);
        if (change) v[i] = (byte) b;
    }

    /** A rounded clump of leaves with ragged edges. */
    private void blob(double cx, double cy, double cz, double rx, double ry, double rz, int leaf, int salt) {
        rx = Math.max(1.6, rx * crown); rz = Math.max(1.6, rz * crown); ry = Math.max(1.2, ry * (.5 + .5 * crown));
        for (int y = (int) Math.floor(cy - ry); y <= cy + ry; y++) for (int z = (int) Math.floor(cz - rz); z <= cz + rz; z++) for (int x = (int) Math.floor(cx - rx); x <= cx + rx; x++) {
            double a = (x - cx) / rx, b = (y - cy) / ry, c = (z - cz) / rz;
            if (a * a + b * b + c * c < 1 - .42 * hash(x * 31 + y, z * 17 + y * 7, salt)) put(x, y, z, leaf);
        }
    }

    private void log(int x, int y0, int y1, int z, int log, boolean two) {
        for (int y = y0; y <= y1; y++) { put(x, y, z, log); if (two) { put(x + 1, y, z, log); put(x, y, z + 1, log); put(x + 1, y, z + 1, log); } }
    }

    private static int near(double v) { return (int) Math.round(v); }

    /** A branch from the trunk at angle {@code a}, rising by {@code rise} per block. */
    private void branch(double x, double y, double z, double a, double len, double rise, int log) {
        for (double t = 0; t <= len; t += .5) put(near(x + Math.cos(a) * t), near(y + t * rise), near(z + Math.sin(a) * t), log);
    }

    private void tree(int k, int x, int y, int z, int salt) {
        int log = LOG + k, leaf = LEAVES + k;
        double r = hash(salt, 1, seed), r2 = hash(salt, 2, seed), r3 = hash(salt, 3, seed);
        boolean thick = k == 6 || k == 7 || k == 4 && r3 >= .45;
        for (int i = 0; i < (thick ? 4 : 1); i++) {      // roots go down to the ground on slopes
            int tx = x + (i & 1), tz = z + (i >> 1);
            for (int yy = y - 1; yy > y - 6 && get(tx, yy, tz) == AIR; yy--) set(tx, yy, tz, log);
        }
        switch (k) {
            case 0, 1 -> {      // oak, birch; now and then a big old oak
                if (k == 0 && r3 < .22) {
                    int h = 8 + (int) (r * 4);
                    log(x, y, y + h, z, log, false);
                    for (int i = 0; i < 5; i++) {
                        double a = i * 1.26 + r * 6, len = 2.5 + 2 * hash(salt, 10 + i, seed), by = y + h - 4 + i * 1.1;
                        branch(x, by, z, a, len, .45, log);
                        blob(x + Math.cos(a) * len, by + len * .45 + .6, z + Math.sin(a) * len, 2.9, 2.1, 2.9, leaf, salt + i);
                    }
                    blob(x, y + h + .6, z, 3, 2.3, 3, leaf, salt + 9);
                    break;
                }
                int h = k == 0 ? 4 + (int) (r * 3) : 5 + (int) (r * 3);
                log(x, y, y + h - 1, z, log, false);
                for (int dy = -3; dy <= 0; dy++) {
                    int w = dy < -1 ? 2 : 1;
                    for (int dz = -w; dz <= w; dz++) for (int dx = -w; dx <= w; dx++) {
                        boolean corner = Math.abs(dx) == w && Math.abs(dz) == w;
                        if (corner && (dy == 0 || hash(x + dx + dy * 5, z + dz, salt) < .5)) continue;
                        put(x + dx, y + h + dy, z + dz, leaf);
                    }
                }
            }
            case 2 -> {         // spruce: narrow rings that get wider downwards
                int h = r3 < .3 ? 13 + (int) (r * 7) : 8 + (int) (r * 4), bare = 1 + (int) (r2 * 3), step = 0;
                log(x, y, y + h - 1, z, log, false);
                put(x, y + h, z, leaf);
                double w = 0;
                for (int yy = y + h - 1; yy >= y + bare; yy--) {
                    double widest = Math.min(4 * crown, 1 + (y + h - yy) * (h > 12 ? .26 : .34));
                    w = step++ % 3 == 0 ? Math.max(1, w - 1) : Math.min(widest, w + 1);
                    int wi = near(w);
                    for (int dz = -wi; dz <= wi; dz++) for (int dx = -wi; dx <= wi; dx++) if (dx * dx + dz * dz <= wi * wi + (wi == 1 ? 0 : .6)) put(x + dx, yy, z + dz, leaf);
                }
            }
            case 3 -> {         // cherry: a wide flat crown on a trunk and a bent arm
                int h = 5 + (int) (r * 3), dir = r2 < .5 ? 1 : -1, ax = x, az = z;
                boolean alongX = r3 < .5;
                log(x, y, y + h, z, log, false);
                for (int i = 1; i <= 3; i++) { if (alongX) ax += dir; else az += dir; put(ax, y + h - 2, az, log); }
                put(ax, y + h - 1, az, log); put(ax, y + h, az, log);
                blob(ax, y + h + 1.2, az, 4.9, 2.4, 4.9, leaf, salt);
                blob(x - (alongX ? dir : 0), y + h + 1.8, z - (alongX ? 0 : dir), 4.4, 2.6, 4.4, leaf, salt + 1);
                for (int dz = -6; dz <= 6; dz++) for (int dx = -6; dx <= 6; dx++) {     // leaves hanging from the rim
                    if (hash(x + dx, z + dz, salt + 4) > .24) continue;
                    int lx = (ax + x) / 2 + dx, lz = (az + z) / 2 + dz, yy = y + h - 2;
                    while (yy < y + h + 3 && get(lx, yy, lz) != leaf) yy++;
                    if (get(lx, yy, lz) == leaf) for (int j = 1; j <= 1 + (int) (hash(lx, lz, salt + 5) * 2.5); j++) put(lx, yy - j, lz, leaf);
                }
            }
            case 4 -> {         // jungle: tall two-wide giants with several crowns and vines, small ones between
                if (!thick) {
                    int h = 5 + (int) (r * 5);
                    log(x, y, y + h, z, log, false);
                    blob(x, y + h, z, 2.9, 2, 2.9, leaf, salt);
                    vines(x, y + h - 3, z, 3, salt, 4);
                    return;
                }
                int h = Math.min(14 + (int) (r * 12), H - 8 - y);
                log(x, y, y + h, z, log, true);
                blob(x + .5, y + h + .5, z + .5, 5.6, 2, 5.6, leaf, salt);
                blob(x + .5, y + h + 2, z + .5, 3.6, 1.6, 3.6, leaf, salt + 1);
                for (int i = 0; i < 3; i++) {
                    double a = r2 * 6.3 + i * 2.3, by = y + h * (.5 + .16 * i), len = 4;
                    branch(x + .5, by, z + .5, a, len, .5, log);
                    blob(x + .5 + Math.cos(a) * len, by + len * .5 + .7, z + .5 + Math.sin(a) * len, 3.1, 1.5, 3.1, leaf, salt + 2 + i);
                }
                vines(x, y + h - 1, z, 6, salt, 9);
                for (int yy = y + 1; yy < y + h; yy++) {        // vines on the trunk
                    if (hash(yy, salt, seed + 1) < .55) put(x - 1, yy, z, VINE_E);
                    if (hash(yy, salt, seed + 2) < .55) put(x, yy, z - 1, VINE_S);
                    if (hash(yy, salt, seed + 3) < .55) put(x + 1, yy, z - 1, VINE_S);
                    if (hash(yy, salt, seed + 4) < .45) put(x + 2, yy, z, VINE_W);
                }
                return;
            }
            case 5 -> {         // acacia: a bent trunk under flat umbrellas
                int h = 4 + (int) (r * 3), tx = x, tz = z, dir = r2 < .5 ? 1 : -1;
                boolean alongX = r3 < .5;
                for (int i = 0; i < h + 3; i++) {
                    put(tx, y + i, tz, log);
                    if (i >= h - 2 && i < h + 1) { if (alongX) tx += dir; else tz += dir; put(tx, y + i, tz, log); }
                }
                flat(tx, y + h + 3, tz, 3.6, leaf, salt);
                flat(tx, y + h + 4, tz, 1.9, leaf, salt + 1);
                if (r > .4) {
                    int bx = x, bz = z;
                    for (int i = 1; i <= 3; i++) { if (alongX) bx -= dir; else bz -= dir; put(bx, y + h - 3 + i, bz, log); }
                    flat(bx, y + h + 1, bz, 2.6, leaf, salt + 2);
                }
            }
            default -> {        // dark oak and pale oak: thick trunk, broad low roof
                int h = k == 6 ? 6 + (int) (r * 3) : 7 + (int) (r * 4);
                log(x, y, y + h, z, log, true);
                blob(x + .5, y + h, z + .5, 5.2, 1.7, 5.2, leaf, salt);
                blob(x + .5, y + h + 1.4, z + .5, 4.2, 1.6, 4.2, leaf, salt + 1);
                for (int i = 0; i < 4; i++) {
                    double a = i * 1.57 + r * 3;
                    int bx = near(x + .5 + Math.cos(a) * 2.3), bz = near(z + .5 + Math.sin(a) * 2.3);
                    for (int j = 1; j < 3 + (int) (hash(salt, i, seed) * 2); j++) put(bx, y + h - j, bz, log);
                }
                if (k == 7) for (int dz = -5; dz <= 6; dz++) for (int dx = -5; dx <= 6; dx++) if (hash(x + dx, z + dz, salt + 5) < .3) {
                    for (int yy = y + h + 1; yy > y + h - 3; yy--) if (get(x + dx, yy, z + dz) == leaf && get(x + dx, yy - 1, z + dz) == AIR) {
                        for (int j = 1; j <= 1 + (int) (hash(x + dx, z + dz, salt + 6) * 3); j++) put(x + dx, yy - j, z + dz, HANGING_MOSS);
                        break;
                    }
                }
            }
        }
        if ("swamp".equals(land) && k != 2) vines(x, y + 3, z, 3, salt, 4);
    }

    private void flat(int cx, int y, int cz, double r, int leaf, int salt) {
        r = Math.max(1.4, r * crown);
        int n = (int) Math.ceil(r);
        for (int dz = -n; dz <= n; dz++) for (int dx = -n; dx <= n; dx++)
            if (dx * dx + dz * dz <= r * r + .5 * hash(dx, dz, salt)) put(cx + dx, y, cz + dz, leaf);
    }

    /** Vines hanging from the outer leaves of a crown. */
    private void vines(int x, int y, int z, int r, int salt, int len) {
        for (int dz = -r; dz <= r + 1; dz++) for (int dx = -r; dx <= r + 1; dx++) for (int yy = y; yy < y + 4; yy++) {
            int lx = x + dx, lz = z + dz;
            if (SHAPE[get(lx, yy, lz)] != LEAF) continue;
            for (int s = 0; s < 3; s++) {
                int vx = lx + (s == 0 ? -1 : s == 1 ? 1 : 0), vz = lz + (s == 2 ? -1 : 0), id = s == 0 ? VINE_E : s == 1 ? VINE_W : VINE_S;
                if (get(vx, yy, vz) != AIR || hash(lx * 5 + s, lz, salt + 77) > .26) continue;
                int n = 2 + (int) (hash(vx, vz, salt + 78) * len);
                for (int j = 0; j < n && get(vx, yy - j, vz) == AIR; j++) put(vx, yy - j, vz, id);
            }
        }
    }

    // ------------------------------------------------------------------ small things

    /** One-off features of a land: ice spikes, a far pyramid, boulders. */
    private void extras() {
        if ("snowy".equals(land)) for (int i = 0; i < 9; i++) {
            int x = (int) (-150 + 300 * hash(i, 1, seed + 200)), z = (int) (90 + 150 * hash(i, 2, seed + 200));
            spike(x + OX, z + OZ, 10 + (int) (22 * hash(i, 3, seed + 200)), 2.2 + 2 * hash(i, 4, seed + 200));
        }
        if ("desert".equals(land)) {
            int px = 70 + (int) (40 * hash(1, 1, seed)) + OX, pz = 176 + OZ, g = ground[pz * W + px];
            for (int s = 0; s <= 17; s++) for (int dz = -17 + s; dz <= 17 - s; dz++) for (int dx = -17 + s; dx <= 17 - s; dx++)
                for (int y = s == 0 ? g - 9 : g + s; y <= g + s; y++) set(px + dx, y, pz + dz, s % 6 == 5 ? TERRA_ORANGE : SANDSTONE);
        }
        if ("hills".equals(land) || "mountains".equals(land) || "plains".equals(land)) for (int i = 0; i < (wet ? 14 : 24); i++) {
            int x = (int) (-90 + 180 * hash(i, 1, seed + 210)), z = (int) (24 + 120 * hash(i, 2, seed + 210));
            if (Math.abs(x) > 1.2 * z) continue;
            int g = ground[(z + OZ) * W + x + OX];
            if (g <= SEA) continue;
            double r = 1.3 + 1.3 * hash(i, 3, seed + 210);
            for (int dy = -2; dy <= 2; dy++) for (int dz = -3; dz <= 3; dz++) for (int dx = -3; dx <= 3; dx++)
                if (dx * dx + dy * dy * 1.6 + dz * dz < r * r) set(x + dx + OX, g + dy, z + dz + OZ, hash(x + dx, z + dz + dy, seed) < .35 ? COBBLE : STONE);
        }
    }

    private void spike(int gx, int gz, int h, double r) {
        if (gx < 8 || gz < 8 || gx > W - 9 || gz > D - 9) return;
        int g = ground[gz * W + gx];
        if (g <= SEA - 2) return;
        for (int y = -3; y < h && g + y < H - 2; y++) {
            double w = r * Math.pow(1 - Math.max(0, y) / (double) h, .8);
            for (int dz = -5; dz <= 5; dz++) for (int dx = -5; dx <= 5; dx++)
                if (dx * dx + dz * dz <= w * w + .4 * hash(dx + y, dz, seed)) set(gx + dx, g + y, gz + dz, PACKED_ICE);
        }
    }

    private static final int[] FLOWERS = {POPPY, DANDELION, CORNFLOWER, OXEYE, ALLIUM, AZURE, TULIP_RED, TULIP_PINK};

    private void plantsRow(int gz) {
        int z = gz - OZ;
        if (gz < 1 || gz >= D - 1) return;
        for (int gx = 1; gx < W - 1; gx++) {
            int x = gx - OX;
            if (Math.abs(x) > 1.3 * Math.max(0, z) + 46) continue;
            int g = ground[gz * W + gx];
            if (g <= 0) continue;
            int on = v[at(gx, g, gz)], above = v[at(gx, g + 1, gz)];
            if (above == WATER && SHAPE[on] == CUBE) { waterPlant(gx, g, gz, x, z); continue; }
            if (above != AIR) continue;
            if (puddles && puddle(gx + .5, gz + .5, g) > -.05) continue;             // nothing grows in a puddle
            double r = rnd(x, z, 21), meadow = fbm(x / 12.0, z / 12.0, seed + 31, 2);
            int plant = AIR;
            boolean bank = hasWater() && g == SEA && (v[at(gx - 1, g, gz)] == WATER || v[at(gx + 1, g, gz)] == WATER || v[at(gx, g, gz - 1)] == WATER || v[at(gx, g, gz + 1)] == WATER);
            if (bank && !snow && !"beach".equals(land) && z > 12 && rnd(Math.floorDiv(x, 3), Math.floorDiv(z, 3), 24) < .22) {
                for (int j = 1; j <= 2 + (int) (rnd(x, z, 25) * 2); j++) set(gx, g + j, gz, SUGAR_CANE);
                continue;
            }
            if (on == GRASS) {
                boolean dry = "badlands".equals(land) || blend[gz * W + gx] > .5 && "lagoon".equals(land);
                double grass = .25 * meadow + switch (land) { case "plains" -> .46; case "mountains" -> .22; case "snowy" -> .05; case "hills" -> .44; default -> .34; };
                double flowers = !spec.flowers() || snow ? 0 : "plains".equals(land) ? .10 + .34 * Math.max(0, meadow) : .025 + .12 * Math.max(0, meadow);
                if (spec.fireflies() && z > 7 && z < 44 && rnd(x, z, 26) < .012) { plant = FIREFLY_BUSH; bushes.add(new int[] {gx, g + 1, gz}); }
                else if (r < flowers) plant = "swamp".equals(land) ? ORCHID : FLOWERS[(int) Math.clamp((fbm(x / 8.0, z / 8.0, seed + 35, 1) * .9 + .4 + .2 * rnd(x, z, 27)) * 8, 0, 7)];
                else if (r < flowers + grass) {
                    double q = rnd(x, z, 28);
                    if (dry) plant = q < .5 ? DRY_GRASS : SHORT_GRASS;
                    else if (q < .13 && z > 5 && get(gx, g + 2, gz) == AIR) {
                        boolean fern = "mountains".equals(land) || "lagoon".equals(land);
                        set(gx, g + 1, gz, fern ? LFERN_LOW : TALL_LOW); set(gx, g + 2, gz, fern ? LFERN_TOP : TALL_TOP);
                        continue;
                    }
                    else plant = q < .22 ? FERN : q < .26 ? BUSH : SHORT_GRASS;
                }
                if (plant == AIR && underLeaf(gx, g, gz, LEAVES + 3) && rnd(x, z, 29) < .4) plant = PETALS;
            } else if (on == SAND && "desert".equals(land) || on == RED_SAND || on == COARSE && "badlands".equals(land)) {
                if (r < .0035 && z > 9) { for (int j = 1; j <= 1 + (int) (rnd(x, z, 22) * 3); j++) set(gx, g + j, gz, CACTUS); continue; }
                if (r < .014) plant = DEAD_BUSH; else if (r < .034) plant = DRY_GRASS;
            }
            if (plant != AIR) set(gx, g + 1, gz, plant);
        }
    }

    /**
     * How deep in a puddle a point on top of the ground block in row {@code y} is: over 0 there is water, just under 0 the
     * ground is damp. Rain water gathers on level ground, never on an edge it would run off.
     */
    double puddle(double px, double pz, int y) {
        int gx = (int) px, gz = (int) pz;
        if (!puddles || gx < 1 || gz < 1 || gx >= W - 1 || gz >= D - 1 || ground[gz * W + gx] != y) return -1;
        int b = v[at(gx, y, gz)];
        if (SHAPE[b] != CUBE || b == SNOW || b == SNOWGRASS || b == ICE || b == PACKED_ICE || b >= LOG) return -1;
        double s = fbm(px / 10.5, pz / 10.5, seed + 401, 4) - .13, fx = px - gx, fz = pz - gz;
        for (int dz = -1; dz <= 1; dz++) for (int dx = -1; dx <= 1; dx++) {
            if (ground[(gz + dz) * W + gx + dx] >= y) continue;
            double ax = dx < 0 ? fx : dx > 0 ? 1 - fx : 0, az = dz < 0 ? fz : dz > 0 ? 1 - fz : 0, d = Math.min(1, Math.hypot(ax, az) / .9);
            s = Math.min(s, -.16 + .5 * d * d);
        }
        return s;
    }

    private void waterPlant(int gx, int g, int gz, int x, int z) {
        if ("snowy".equals(land) || "island".equals(land)) return;
        int deep = SEA - g;
        double r = rnd(x, z, 21), weed = fbm(x / 10.0, z / 10.0, seed + 37, 2);
        if (deep >= 5 && r < .05 + .25 * Math.max(0, weed - .1) && ("beach".equals(land) || "lagoon".equals(land))) {
            int n = 2 + (int) (rnd(x, z, 22) * (deep - 3));
            for (int j = 1; j <= n; j++) set(gx, g + j, gz, j == n ? KELP_TOP : KELP);
        } else if (deep >= 2 && r < .14 + .6 * Math.max(0, weed)) {
            if (deep >= 4 && rnd(x, z, 22) < .4) { set(gx, g + 1, gz, SEAGRASS_LOW); set(gx, g + 2, gz, SEAGRASS_TOP); }
            else set(gx, g + 1, gz, SEAGRASS);
        }
        if ("swamp".equals(land) && !snow && rnd(x, z, 23) < .10 + .3 * weed && get(gx, SEA + 1, gz) == AIR) set(gx, SEA + 1, gz, LILY);
    }

    private boolean underLeaf(int x, int y, int z, int leaf) {
        for (int yy = y + 3; yy < Math.min(H, y + 12); yy++) if (v[at(x, yy, z)] == leaf) return true;
        return false;
    }

    /** Snow on everything that faces the sky. */
    private void snowRow(int gz) {
        for (int gx = 0; gx < W; gx++) {
            int y = H - 2;
            while (y > 0 && (v[at(gx, y, gz)] == AIR || SHAPE[v[at(gx, y, gz)]] == VINE)) y--;
            int b = v[at(gx, y, gz)];
            if (y <= 0 || b == WATER || b == LILY) continue;
            if (SHAPE[b] == CROSS || b == PETALS) {                                  // plants on the ground: most are snowed in
                int under = v[at(gx, y - 1, gz)];
                if (under == GRASS) set(gx, y - 1, gz, SNOWGRASS);
                if (SHAPE[under] == CUBE && hash(gx, gz, 3) < .7) set(gx, y, gz, SNOW_LAYER);
                continue;
            }
            if (b == ICE) { if (fbm(gx / 14.0, gz / 14.0, seed + 83, 2) > .05) set(gx, y + 1, gz, SNOW_LAYER); continue; }
            if (b == GRASS) set(gx, y, gz, SNOWGRASS);
            if (b != SNOW && b != PACKED_ICE && b != CACTUS) set(gx, y + 1, gz, SNOW_LAYER);
            if (SHAPE[b] == LEAF) {                                                  // the ground under a crown is white too
                int g = ground[gz * W + gx];
                if (g > 0 && v[at(gx, g, gz)] == GRASS) set(gx, g, gz, SNOWGRASS);
            }
        }
    }

    private void finish() {
        IntStream.range(0, D).parallel().forEach(z -> {
            for (int x = 0; x < W; x++) {
                int c = 0;
                for (int y = H - 1; y >= 0; y--) { byte s = SHAPE[v[at(x, y, z)]]; if (s == CUBE || s == LEAF) { c = y + 1; break; } }
                cover[z * W + x] = (short) c;
            }
        });
        IntStream.range(0, BD).parallel().forEach(bz -> {
            for (int y = 0; y < H; y++) for (int z = bz * 8; z < bz * 8 + 8; z++) for (int x = 0; x < W; x++)
                if (v[at(x, y, z)] != AIR) brick[((y >> 3) * BD + bz) * BW + (x >> 3)] = true;
        });
    }

    /** Whether the 8 x 8 x 8 group around this cell is empty. */
    boolean empty(int x, int y, int z) { return !brick[((y >> 3) * BD + (z >> 3)) * BW + (x >> 3)]; }

    // ------------------------------------------------------------------ noise

    private double rnd(int x, int z, int salt) { return hash(x, z, seed + salt * 1013); }

    /** 0..1, always the same for the same numbers. */
    static double hash(int x, int z, int seed) {
        int h = x * 374761393 + z * 668265263 + seed * 1274126177;
        h = (h ^ (h >>> 13)) * 1274126177;
        h = (h ^ (h >>> 16)) * 0x5bd1e995;
        h ^= h >>> 15;
        return (h & 0xFFFFFF) / (double) 0x1000000;
    }

    /** Smooth noise, about -1..1. */
    static double noise(double x, double z, int seed) {
        int ix = (int) Math.floor(x), iz = (int) Math.floor(z);
        double fx = x - ix, fz = z - iz, u = fx * fx * fx * (fx * (fx * 6 - 15) + 10), w = fz * fz * fz * (fz * (fz * 6 - 15) + 10);
        double a = grad(ix, iz, seed, fx, fz), b = grad(ix + 1, iz, seed, fx - 1, fz), c = grad(ix, iz + 1, seed, fx, fz - 1), d = grad(ix + 1, iz + 1, seed, fx - 1, fz - 1);
        return 1.5 * (a + (b - a) * u + (c - a) * w + (a - b - c + d) * u * w);
    }

    private static final double[] COS = new double[256], SIN = new double[256];
    static { for (int i = 0; i < 256; i++) { COS[i] = Math.cos(i * Math.PI / 128); SIN[i] = Math.sin(i * Math.PI / 128); } }

    private static double grad(int x, int z, int seed, double dx, double dz) {
        int a = (int) (hash(x, z, seed) * 256);
        return COS[a] * dx + SIN[a] * dz;
    }

    static double fbm(double x, double z, int seed, int octaves) {
        double sum = 0, amp = 1, norm = 0;
        for (int o = 0; o < octaves; o++) { sum += amp * noise(x, z, seed + o * 131); norm += amp; amp *= .5; x = x * 2.03 + 17.1; z = z * 2.03 - 9.7; }
        return sum / norm;
    }

    /** Sharp ridges, 0..1. */
    private static double ridge(double x, double z, int seed) { return 1 - Math.min(1, Math.abs(fbm(x, z, seed, 4)) * 1.7); }

    /** 0 at {@code a}, 1 at {@code b} (also when b is smaller), eased. */
    static double smooth(double a, double b, double x) {
        double t = Math.clamp((x - a) / (b - a), 0, 1);
        return t * t * (3 - 2 * t);
    }
}
