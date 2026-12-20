package com.krovex.client.gui.kx.screens.title;

/**
 * Rain and snow that really fall in the Scene's world, made the way the game makes them: upright sheets with the game's own
 * rain or snow picture, one block wide, standing on single columns of the world and turned to the camera. Each ends on
 * whatever stands there (ground, water or a tree's crown), and what is behind a tree or a hill is hidden. Which columns
 * get a sheet never changes; the amount slider changes how many drops the picture holds ({@link #thin}), so less rain or
 * snow is fewer drops spread evenly everywhere. (Leaving whole columns out for less showed lines, leaving single pieces
 * out showed boxes and bands.) Each column looks at its own part of the picture (it is twice as wide), so the empty middle
 * of the game's rain picture does not line up on the screen's centre. Nothing is made closer than 6 blocks: there one
 * texel of the picture was a fat 8 px bar. Which parts can be seen is worked out once with the picture; every frame only
 * moves them. No game classes (see {@link SceneView}).
 */
final class SceneWeather {
    /**
     * Numbers kept per piece of a sheet: four corners (x, y), 1 / distance, height of its top and bottom, strength, phase,
     * speed, sway, and where the column looks in the picture (0-1).
     */
    private static final int N = 16;
    /** The most the amount slider gives: sheets for this much are made, and the picture holds all its drops there. */
    static final float MOST = 2;
    private static final int FAR = 64;
    private static final float TALL = 4;                             // blocks one height of the picture covers

    private float[] seg = new float[N * 2048];
    private int n;
    final boolean snow;

    SceneWeather(SceneWorld w, SceneCamera cam, SceneTracer.Shot shot, boolean snow) {
        this.snow = snow;
        double[] p = new double[3];
        float[] q = new float[8];
        // far to near, so nearer sheets are drawn over the ones behind them
        for (int dz = FAR; dz >= 1; dz--) for (int dx = -FAR; dx <= FAR; dx++) {
            double d = Math.hypot(dx, dz);
            // not closer than 6 blocks: one texel of the 64 texels wide picture was 6-17 px there (more while the camera
            // breathes forward, SceneView.grow), so each drop was a fat pale bar
            if (d < 6 || d > FAR) continue;
            double keep = snow ? .36 * Math.pow(Math.min(1, 8 / d), 1.35) : .42 * Math.min(1, 9 / d);
            // the same columns for every amount, spread evenly (the 2D R2 low-discrepancy sequence), each whole from the sky
            // to the ground: the amount only thins the drops in the picture (thin)
            double spread = (dx + FAR) * .7548776662 + dz * .5698402910;
            if (spread - Math.floor(spread) >= keep * MOST) continue;
            int gx = SceneWorld.OX + dx, gz = SceneWorld.OZ + dz;
            if (gx < 0 || gz < 0 || gx >= SceneWorld.W || gz >= SceneWorld.D) continue;
            // far sheets are fewer but wider
            double half = .5 * (1 + Math.max(0, d - 14) / 22), rx = dz / d * half, rz = -dx / d * half;
            float strength = (float) ((.62 + .38 * SceneWorld.hash(dx, dz, 702)) * Math.min(1, (d - 5) / 4) * (1 - (snow ? .88 : .8) * Math.pow(d / FAR, snow ? .9 : 1.4)));
            // every sheet showed u = .5 on the screen's centre, and the game's rain and snow pictures are empty there: a
            // rainless line straight down the middle. Each column looks at its own part of the (twice as wide) picture
            float look = (float) SceneWorld.hash(dx, dz, 706);
            float phase = (float) SceneWorld.hash(dx, dz, 703), speed = (float) ((snow ? 1.15 : 14) * (.82 + .36 * SceneWorld.hash(dx, dz, 704))), sway = (float) (6.28 * SceneWorld.hash(dx, dz, 705));
            double floor = w.cover[gz * SceneWorld.W + gx], reach = d * .85 + 3, tall = d < 12 ? 1 : d < 28 ? 2 : 3;
            for (double y = Math.max(floor, Math.floor(w.eyeY - reach)); y < w.eyeY + reach; y += tall) {
                boolean ok = true;
                float left = 1e9f, right = -1e9f, up = 1e9f, down = -1e9f;
                double depth = 0;
                for (int k = 0; k < 4 && ok; k++) {
                    double s = k < 2 ? -1 : 1, top = k == 0 || k == 3 ? tall : 0;
                    cam.project(dx + rx * s, y + top - w.eyeY, dz + rz * s, p);
                    if (p[2] < .7) { ok = false; break; }
                    q[k * 2] = (float) p[0]; q[k * 2 + 1] = (float) p[1];
                    left = Math.min(left, q[k * 2]); right = Math.max(right, q[k * 2]); up = Math.min(up, q[k * 2 + 1]); down = Math.max(down, q[k * 2 + 1]);
                    depth += p[2] / 4;
                }
                if (!ok || right < 0 || left > cam.w || down < 0 || up > cam.h) continue;
                float seen = seen(q, (float) depth, cam, shot);
                if (seen < .12f) continue;
                if (n * N + N > seg.length) seg = java.util.Arrays.copyOf(seg, seg.length * 2);
                int o = n++ * N;
                System.arraycopy(q, 0, seg, o, 8);
                seg[o + 8] = (float) (1 / depth);
                seg[o + 9] = (float) (y + tall); seg[o + 10] = (float) y;
                seg[o + 11] = strength * seen; seg[o + 12] = phase; seg[o + 13] = speed; seg[o + 14] = sway; seg[o + 15] = look;
            }
        }
        seg = java.util.Arrays.copyOf(seg, n * N);
    }

    /** The share of a piece with nothing standing before it. */
    private static float seen(float[] q, float depth, SceneCamera cam, SceneTracer.Shot shot) {
        float[] map = depth < SceneTracer.CUT ? shot.nearInv : shot.farInv;
        int in = 0, free = 0;
        for (int j = 0; j < 4; j++) for (int i = 0; i < 3; i++) {
            float a = (i + .5f) / 3, b = (j + .5f) / 4;
            int x = (int) ((q[0] * (1 - b) + q[2] * b) * (1 - a) + (q[6] * (1 - b) + q[4] * b) * a), y = (int) ((q[1] * (1 - b) + q[3] * b) * (1 - a) + (q[7] * (1 - b) + q[5] * b) * a);
            if (x < 0 || y < 0 || x >= cam.w || y >= cam.h) continue;
            in++;
            if (map[y * cam.w + x] * (depth - .7f) <= 1) free++;
        }
        return in == 0 ? 0 : free / (float) in;
    }

    /** How many pieces {@link #sheets} filled in; {@link #col} has a colour per corner (all four the same). */
    int count;
    float[] out;
    int[] col;
    private final float[][] outs = new float[6][];        // used in turn, like the tiles of SceneView
    private final int[][] cols = new int[6][];
    private int turn;

    /**
     * The sheets in front of ({@code near}) or behind the near picture at time {@code t}: x, y, u, v per corner in {@link #out}
     * (picture pixels; the weather picture twice side by side and twice on top of itself, so u and v never leave it) and a
     * colour per corner. {@code amount}: below 1 the drops are a little fainter too; how many there are is in the picture
     * ({@link #thin}).
     */
    void sheets(SceneView view, boolean near, double t, int rgb, float alpha, float amount) {
        int b = turn++ % 6;
        if (outs[b] == null) { outs[b] = new float[n * 16]; cols[b] = new int[n * 4]; }
        out = outs[b]; col = cols[b];
        count = 0;
        alpha *= .7f + .3f * Math.min(1, amount);
        for (int i = 0; i < n; i++) {
            int o = i * N;
            float inv = seg[o + 8];
            if (inv > 1 / SceneTracer.CUT != near) continue;
            int a = Math.round(Math.clamp(seg[o + 11] * alpha, 0f, 1f) * 255);
            if (a < 3) continue;
            float drift = snow ? (float) (Math.sin(t * .55 + seg[o + 14]) * .22 + Math.sin(t * .23 + seg[o + 14] * 2) * .3) * view.block(inv) : 0;
            double fall = seg[o + 12] + t * seg[o + 13] / TALL, v0 = -seg[o + 9] / TALL - fall;
            float top = (float) (v0 - Math.floor(v0)), bottom = top + (seg[o + 9] - seg[o + 10]) / TALL;
            int k = count * 16, shown = a << 24 | rgb & 0xFFFFFF;
            for (int c = 0; c < 4; c++) {
                out[k++] = view.x(seg[o + c * 2] + drift, inv);
                out[k++] = view.y(seg[o + c * 2 + 1], inv);
                out[k++] = ((c < 2 ? 0 : 1) + seg[o + 15]) / 2;
                out[k++] = (c == 0 || c == 3 ? top : bottom) / 2;
                col[count * 4 + c] = shown;
            }
            count++;
        }
    }

    /** The share of the picture's drops an amount keeps (in 32 steps, so moving the slider makes the picture again only now and then). */
    static float share(float amount) { return Math.max(1, Math.round(Math.clamp(amount / MOST, 0f, 1f) * 32)) / 32f; }

    /**
     * The weather picture ({@code w} x {@code h} ARGB texels) with only {@code share} of its drops or flakes left, the rest
     * see-through. A drop is a patch of texels that touch, also across the picture's edges (it repeats), so it is kept or
     * left out whole and never cut. The drops are numbered from left to right and kept by the golden-ratio sequence, so the
     * ones left are spread evenly over the picture. A picture with fewer than 8 drops (a resource pack's that is one big
     * patch) gets fainter instead.
     */
    static int[] thin(int[] px, int w, int h, float share) {
        int[] out = px.clone();
        if (share >= 1) return out;
        int[] up = new int[w * h];                                         // union-find: -1 = empty texel
        for (int i = 0; i < up.length; i++) up[i] = px[i] >>> 24 == 0 ? -1 : i;
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            if (up[y * w + x] < 0) continue;
            // right, and the three below: with the texels that look here, all eight around
            for (int s = 0; s < 4; s++) {
                int j = Math.floorMod(y + (s == 0 ? 0 : 1), h) * w + Math.floorMod(x + (s == 0 ? 1 : s - 2), w);
                if (up[j] >= 0) { int a = root(up, y * w + x), b = root(up, j); if (a != b) up[Math.max(a, b)] = Math.min(a, b); }
            }
        }
        int[] rank = new int[w * h];
        java.util.Arrays.fill(rank, -1);
        int drops = 0;
        for (int x = 0; x < w; x++) for (int y = 0; y < h; y++) {
            int i = y * w + x;
            if (up[i] >= 0 && rank[root(up, i)] < 0) rank[root(up, i)] = drops++;
        }
        for (int i = 0; i < out.length; i++) {
            if (up[i] < 0) continue;
            if (drops < 8) { out[i] = Math.round((out[i] >>> 24) * share) << 24 | out[i] & 0xFFFFFF; continue; }
            double key = (rank[root(up, i)] + 1) * .6180339887498949;
            if (key - Math.floor(key) >= share) out[i] = 0xFFFFFF;            // see-through, like the picture's empty texels
        }
        return out;
    }

    private static int root(int[] up, int i) {
        while (up[i] != i) { up[i] = up[up[i]]; i = up[i]; }
        return i;
    }

    /** A texel of the game's rain picture, less blue: the water takes its colour from the sky ({@link #tint}). */
    static int clearRain(int argb) { return argb & 0xFF000000 | SceneLight.mix(argb & 0xFFFFFF, 0xD3DEEA, .66f) & 0xFFFFFF; }

    /** The colour weather has in this light: white by day, dim and bluish at night. */
    static int tint(SceneLight L, boolean snow) {
        return snow ? SceneLight.mix(SceneLight.mix(0xFFFFFF, L.hor, .12f), 0x93A2CC, L.night) : SceneLight.mix(SceneLight.mix(0xDCE6F5, L.hor, .25f), 0x6F80AC, L.night);
    }
}
