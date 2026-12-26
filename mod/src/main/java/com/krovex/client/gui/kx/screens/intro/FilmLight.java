package com.krovex.client.gui.kx.screens.intro;

import java.util.Random;

/**
 * The light and the movement of a film's loop: for every corner of a 96 x 54 grid how strong a picture is there and which place
 * of the picture it shows, and where the particles are. Everything starts and ends at rest ({@link FilmClock#wake} 0), so the
 * loop meets the pictures before and after it exactly. No Minecraft classes, no garbage while it runs.
 */
public final class FilmLight {
    public static final int COLS = 96, ROWS = 54, CORNERS = (COLS + 1) * (ROWS + 1);
    private static final float EDGE = .1f;          // how soft the front of the progress light is
    private static final double TAU = Math.PI * 2;

    /** Result of {@link #place}, corner = row * (COLS + 1) + column: strength 0..2, picture place 0..1. */
    public final float[] strength = new float[CORNERS], u = new float[CORNERS], v = new float[CORNERS];
    /** Particles after {@link #frame}: middle and size (share of the picture's width) and strength, {@link #dotTint} their colour. */
    public final float[] dotX, dotY, dotSize, dotAlpha;
    public final int[] dotTint;

    private final FilmSpec spec;
    private final float[][] order;                  // per layer, null = lights up all at once
    private final float[] seed;                     // 6 per particle
    private float time, wake, progress, sway, zoom = 1;

    public FilmLight(FilmSpec spec) {
        this.spec = spec;
        order = new float[spec.layers.size()][];
        int n = spec.dotCount, i = 0;
        dotX = new float[n];
        dotY = new float[n];
        dotSize = new float[n];
        dotAlpha = new float[n];
        dotTint = new int[n];
        seed = new float[n * 6];
        Random r = new Random(7);
        for (int k = 0; k < seed.length; k++) seed[k] = r.nextFloat();
        for (FilmSpec.Dots d : spec.dots) for (int k = 0; k < d.n(); k++) dotTint[i++] = d.tint();
    }

    /** The order picture of a progress layer: grey 0..255, any size. */
    public void order(int layer, int w, int h, byte[] grey) {
        if (w < 1 || h < 1 || grey.length < w * h) return;
        float[] o = new float[CORNERS];
        for (int y = 0, i = 0; y <= ROWS; y++) for (int x = 0; x <= COLS; x++, i++) {
            float gx = (w - 1f) * x / COLS, gy = (h - 1f) * y / ROWS;
            int x0 = (int) gx, y0 = (int) gy, x1 = Math.min(w - 1, x0 + 1), y1 = Math.min(h - 1, y0 + 1);
            float fx = gx - x0, fy = gy - y0;
            float a = (grey[y0 * w + x0] & 255) * (1 - fx) + (grey[y0 * w + x1] & 255) * fx;
            float b = (grey[y1 * w + x0] & 255) * (1 - fx) + (grey[y1 * w + x1] & 255) * fx;
            o[i] = (a * (1 - fy) + b * fy) / 255;
        }
        order[layer] = o;
    }

    /** Once per screen frame, before the layers. */
    public void frame(FilmClock clock) { frame(clock.loopTime(), clock.wake(), clock.progress()); }

    public void frame(float time, float wake, float progress) {
        this.time = time;
        this.wake = wake;
        this.progress = progress;
        sway = spec.driftX * wave(time / 17f) * wake;
        zoom = 1 + spec.driftPush * (.5f - .5f * (float) Math.cos(TAU * time / 23)) * wake;
        moveDots();
    }

    /**
     * Fills {@link #strength}, {@link #u} and {@link #v} for a layer. The corners lie evenly over the layer's rect (see
     * {@link #cornerX}). False = nothing to see of it now.
     */
    public boolean place(int index) {
        FilmSpec.Layer l = spec.layers.get(index);
        float all = 1;
        if (l.role() != FilmSpec.Role.BASE) {
            all = l.strength() * (l.rest() + (1 - l.rest()) * wake);
            if (l.breathe() > 0) all *= 1 + l.breathe() * wave(time / l.breatheLength() + l.breathePhase()) * wake;
            if (l.role() == FilmSpec.Role.PROG && progress <= 0) return false;
            if (all < .003f) return false;
        }
        float mx = 0, my = 0;
        if (l.moveX() != 0 || l.moveY() != 0) {
            float s = wave(time / l.moveLength() + l.movePhase()) * wake;
            mx = l.moveX() * s;
            my = l.moveY() * s;
        }
        float[] ord = l.role() == FilmSpec.Role.PROG ? order[index] : null;
        boolean prog = l.role() == FilmSpec.Role.PROG, ripples = wake > 0 && !spec.warps.isEmpty();
        float front = progress * (1 + EDGE), flat = FilmClock.smooth(progress);
        boolean any = false;
        for (int y = 0, i = 0; y <= ROWS; y++) {
            float gy = l.y() + l.h() * y / ROWS;
            for (int x = 0; x <= COLS; x++, i++) {
                float gx = l.x() + l.w() * x / COLS;
                float px = .5f + (gx - .5f) / zoom + sway - mx, py = .5f + (gy - .5f) / zoom - my;
                if (ripples) for (int k = 0; k < spec.warps.size(); k++) {
                    FilmSpec.Warp w = spec.warps.get(k);
                    float in = inside(w, gx, gy) * wake;
                    if (in <= 0) continue;
                    float t = time * w.speed(), a = gy / w.waveY(), b = gx / w.waveX();
                    px += w.ampX() * in * (.6f * wave(a + t) + .4f * wave(b - a * .6f + t * .73f + .3f));
                    py += w.ampY() * in * wave(b + a * .5f - t * .9f + .2f);
                }
                u[i] = Math.clamp((px - l.x()) / l.w(), 0f, 1f);
                v[i] = Math.clamp((py - l.y()) / l.h(), 0f, 1f);
                float s = !prog ? all : all * (ord == null ? flat : FilmClock.smooth((front - ord[i]) / EDGE));
                strength[i] = s;
                any |= s > .002f;
            }
        }
        return any;
    }

    /** Where a corner lies in the picture, 0..1. */
    public float cornerX(int layer, int col) { FilmSpec.Layer l = spec.layers.get(layer); return l.x() + l.w() * col / COLS; }
    public float cornerY(int layer, int row) { FilmSpec.Layer l = spec.layers.get(layer); return l.y() + l.h() * row / ROWS; }

    /**
     * Colour of a corner for the adding pipeline (picture x colour x alpha is added): the strength is the alpha, and what is
     * above 1 makes the colour itself brighter. {@code tint} is 0xRRGGBB, already themed.
     */
    public static int colour(int tint, float strength) {
        if (strength <= 1) return Math.round(Math.max(0, strength) * 255) << 24 | tint & 0xFFFFFF;
        int r = Math.min(255, Math.round((tint >> 16 & 255) * strength)), g = Math.min(255, Math.round((tint >> 8 & 255) * strength)),
                b = Math.min(255, Math.round((tint & 255) * strength));
        return 0xFF000000 | r << 16 | g << 8 | b;
    }

    /** 1 well inside a ripple field, 0 at its edge (an edge on the border of the picture is not softened). */
    private static float inside(FilmSpec.Warp w, float x, float y) {
        float d = 1;
        if (w.x() > .001f) d = Math.min(d, (x - w.x()) / w.soft());
        if (w.x() + w.w() < .999f) d = Math.min(d, (w.x() + w.w() - x) / w.soft());
        if (w.y() > .001f) d = Math.min(d, (y - w.y()) / w.soft());
        if (w.y() + w.h() < .999f) d = Math.min(d, (w.y() + w.h() - y) / w.soft());
        return FilmClock.smooth(d);
    }

    private void moveDots() {
        int i = 0;
        for (int g = 0; g < spec.dots.size(); g++) {
            FilmSpec.Dots d = spec.dots.get(g);
            for (int k = 0; k < d.n(); k++, i++) {
                int s = i * 6;
                float rise = mix(d.riseMin(), d.riseMax(), seed[s + 2]);
                float way = seed[s + 1] + time * rise / d.h();              // share of the field it has climbed, round and round
                way -= (float) Math.floor(way);
                float x = d.x() + d.w() * seed[s] + d.drift() * wave(time / (5 + 6 * seed[s + 3]) + seed[s + 4]);
                float y = d.y() + d.h() * (1 - way);
                float a = d.alpha() * FilmClock.smooth(Math.min(way, 1 - way) / .2f) * wake;
                if (d.twinkle() > 0) a *= .65f + .35f * wave(time / (d.twinkle() * (.7f + .6f * seed[s + 5])) + seed[s + 3]);
                dotX[i] = .5f + (x - .5f - sway) * zoom;
                dotY[i] = .5f + (y - .5f) * zoom;
                dotSize[i] = mix(d.sizeMin(), d.sizeMax(), seed[s + 5]) * zoom;
                dotAlpha[i] = a;
            }
        }
    }

    private static float mix(float a, float b, float t) { return a + (b - a) * t; }
    private static float wave(float turns) { return (float) Math.sin(TAU * (turns - Math.floor(turns))); }
}
