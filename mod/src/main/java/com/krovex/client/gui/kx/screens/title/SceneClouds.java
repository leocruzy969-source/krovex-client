package com.krovex.client.gui.kx.screens.title;

/**
 * Minecraft's clouds over the Scene title: the game's own cloud map as flat boxes in the sky, seen through the same
 * camera as the landscape, so they get smaller toward the horizon and show their undersides, fronts and ends. Worked
 * out again every frame (they drift), as plain four-cornered shapes in picture coordinates.
 */
final class SceneClouds {
    /** Size of a cloud cell and box height in blocks, how high they float over the eye, how far they are drawn (cells). */
    private static final double CELL = 12, THICK = 4.5, UP = 92;
    private static final int FAR = 82, MAP = 256;

    /** Corners: 8 numbers (x, y four times) per shape; one ARGB colour each. */
    float[] xy = new float[8 * 1024];
    int[] col = new int[1024];
    int n;

    private final double[] p = new double[3];
    private final float[] sky = new float[3];
    private SceneCamera cam;
    private int pw, ph;

    /**
     * @param map 256 x 256 cells, true = cloud
     * @param t   seconds (how far they have drifted)
     */
    void build(boolean[] map, SceneCamera camera, SceneLight light, double t, float alpha) {
        cam = camera;
        pw = cam.w; ph = cam.h;
        n = 0;
        double drift = t * .55 + 40 * CELL;                       // blocks to the side
        double off = drift / CELL - Math.floor(drift / CELL);
        int first = (int) Math.floor(drift / CELL);
        for (int r = FAR; r >= 2; r--) {
            double z0 = r * CELL, z1 = z0 + CELL;
            int half = (int) Math.ceil(z1 * 1.35 / CELL) + 2;
            double dist = z0 / (FAR * CELL);
            float fade = (float) Math.pow(1 - dist, .8);
            float a = light.cloudA * Math.min(1, fade * 1.6f) * alpha;
            if (a < .02f) continue;
            light.sky(0, .06, 1, sky);
            int haze = SceneLight.rgb(sky);
            float lost = (float) Math.pow(dist, 1.1) * .62f;
            int under = shade(light.cloud, .84f, haze, lost, a), front = shade(light.cloud, .93f, haze, lost, a), end = shade(light.cloud, .89f, haze, lost, a);
            int run = Integer.MIN_VALUE;
            for (int i = -half; i <= half + 1; i++) {
                boolean on = i <= half && cell(map, first + i, r);
                if (on && run == Integer.MIN_VALUE) run = i;
                if (on || run == Integer.MIN_VALUE) continue;
                double x0 = (run - off) * CELL, x1 = (i - off) * CELL;
                shape(x0, UP, z0, x0, UP, z1, x1, UP, z1, x1, UP, z0, under);
                if (x0 > 0) shape(x0, UP, z0, x0, UP + THICK, z0, x0, UP + THICK, z1, x0, UP, z1, end);
                if (x1 < 0) shape(x1, UP, z0, x1, UP + THICK, z0, x1, UP + THICK, z1, x1, UP, z1, end);
                // the front, only where no cloud stands before it
                int s = Integer.MIN_VALUE;
                for (int j = run; j <= i; j++) {
                    boolean open = j < i && !cell(map, first + j, r - 1);
                    if (open && s == Integer.MIN_VALUE) s = j;
                    if (!open && s != Integer.MIN_VALUE) {
                        double a0 = (s - off) * CELL, a1 = (j - off) * CELL;
                        shape(a0, UP, z0, a0, UP + THICK, z0, a1, UP + THICK, z0, a1, UP, z0, front);
                        s = Integer.MIN_VALUE;
                    }
                }
                run = Integer.MIN_VALUE;
            }
        }
    }

    private static boolean cell(boolean[] map, int x, int z) { return map[Math.floorMod(z, MAP) * MAP + Math.floorMod(x, MAP)]; }

    private static int shade(int rgb, float k, int haze, float lost, float a) {
        int c = SceneLight.mix(rgb, 0, 1 - k);
        return Math.round(Math.clamp(a, 0f, 1f) * 255) << 24 | SceneLight.mix(c, haze, lost) & 0xFFFFFF;
    }

    private void shape(double x0, double y0, double z0, double x1, double y1, double z1, double x2, double y2, double z2, double x3, double y3, double z3, int argb) {
        if (n * 8 + 8 > xy.length) { xy = java.util.Arrays.copyOf(xy, xy.length * 2); col = java.util.Arrays.copyOf(col, col.length * 2); }
        int o = n * 8;
        if (!corner(x0, y0, z0, o) | !corner(x1, y1, z1, o + 2) | !corner(x2, y2, z2, o + 4) | !corner(x3, y3, z3, o + 6)) return;
        float minX = Math.min(Math.min(xy[o], xy[o + 2]), Math.min(xy[o + 4], xy[o + 6])), maxX = Math.max(Math.max(xy[o], xy[o + 2]), Math.max(xy[o + 4], xy[o + 6]));
        float maxY = Math.max(Math.max(xy[o + 1], xy[o + 3]), Math.max(xy[o + 5], xy[o + 7]));
        if (maxX < 0 || minX > pw || maxY < 0) return;
        col[n++] = argb;
    }

    private boolean corner(double x, double y, double z, int o) {
        cam.project(x, y, z, p);
        if (p[2] < 1) return false;
        xy[o] = (float) p[0];
        xy[o + 1] = (float) p[1];
        return true;
    }
}
