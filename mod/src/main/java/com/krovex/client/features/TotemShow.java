package com.krovex.client.features;

import java.util.Arrays;

/**
 * How the five Totem Effects look: only shapes and numbers, no game state, so tools can draw them without the game.
 * Every point is worked out from the age of the effect, nothing is stored or moved from frame to frame.
 *
 * <p>Three kinds of quads are collected: {@link #sky} (the sky picture), {@link #body} (see-through colour, so the shapes also
 * show against snow and a bright sky) and {@link #light} (added light, the glow). All places are relative to the camera.
 */
final class TotemShow {
    private TotemShow() {}

    static final int RING = 0, FEATHERS = 1, SKY = 2, PHOENIX = 3, SHATTER = 4;
    static final int GOLD = 0xE8A92C;
    /** Seconds each style takes. */
    static final float[] LASTS = {1.6f, 3.3f, 2f, 1.95f, 1.75f};

    /** One popped totem. */
    static final class Pop {
        boolean live, own;
        int style, seed;
        double x, y, z, ground;
        float yaw, tall, age;                               // body yaw in degrees, height of the entity, seconds
    }

    /** What the camera sees: directions of length 1, the lens (1 / tan of half the height) and the shape of the window. */
    static final class Cam {
        double x, y, z;
        float fx, fy, fz, rx, rz, ux, uy, uz, lens = 1.43f, aspect = 16 / 9f;

        void turn(float yaw, float pitch) {
            double a = Math.toRadians(yaw), b = Math.toRadians(pitch);
            float sy = (float) Math.sin(a), cy = (float) Math.cos(a), sp = (float) Math.sin(b), cp = (float) Math.cos(b);
            fx = -sy * cp; fy = -sp; fz = cy * cp;
            rx = -cy; rz = -sy;
            ux = -sy * sp; uy = cp; uz = cy * sp;
        }

        void copy(Cam c) {
            x = c.x; y = c.y; z = c.z; fx = c.fx; fy = c.fy; fz = c.fz; rx = c.rx; rz = c.rz; ux = c.ux; uy = c.uy; uz = c.uz;
            lens = c.lens; aspect = c.aspect;
        }
    }

    /** Collected quads. */
    static final class Quads {
        float[] at = new float[3 * 4 * 1024], uv;
        int[] colour = new int[4 * 1024];
        int n;                                              // corners

        Quads(boolean picture) { if (picture) uv = new float[2 * 4 * 1024]; }

        void room() {
            if (n + 4 <= colour.length) return;
            at = Arrays.copyOf(at, at.length * 2);
            colour = Arrays.copyOf(colour, colour.length * 2);
            if (uv != null) uv = Arrays.copyOf(uv, uv.length * 2);
        }

        void corner(float x, float y, float z, int c) {
            at[n * 3] = x; at[n * 3 + 1] = y; at[n * 3 + 2] = z;
            colour[n++] = c;
        }
    }

    static final Quads sky = new Quads(true), body = new Quads(false), light = new Quads(false);

    // ------------------------------------------------------------------ the pop being drawn

    private static Cam cam;
    private static float ox, oy, oz, floor, veil, scale, strength, t, T;
    private static int rgb, seed;
    private static boolean flashes, coarse;

    static void clear() { sky.n = body.n = light.n = 0; }

    /** Without an {@code ownColour} Shatter is gold. */
    static void draw(Pop p, Cam c, int colour, boolean ownColour, float size, float strong, boolean flash, boolean few) {
        cam = c;
        scale = size; strength = strong; flashes = flash;
        rgb = colour & 0xFFFFFF; seed = p.seed;
        t = p.age; T = p.age / LASTS[p.style];
        if (T >= 1) return;
        ox = (float) (p.x - c.x); oy = (float) (p.y - c.y); oz = (float) (p.z - c.z);
        floor = (float) (p.ground - p.y) + .04f;
        float mid = p.tall * .55f, away = len(ox, oy + mid, oz);
        coarse = few || away > 16;
        // standing in it (your own in first person, or a fight nose to nose): faint in the middle of the view
        veil = p.own ? 1 : 1 - smooth((away - (p.style == SKY ? 2.4f : 1.1f) * size) / (1.3f * size));
        switch (p.style) {
            case RING -> ring(p);
            case FEATHERS -> feathers(p);
            case SKY -> dome(p);
            case PHOENIX -> phoenix(p);
            default -> { if (!ownColour) rgb = GOLD; shatter(p); }
        }
    }

    // ------------------------------------------------------------------ small sums

    static float smooth(float x) { x = Math.clamp(x, 0f, 1f); return x * x * (3 - 2 * x); }
    static float out(float x) { x = 1 - Math.clamp(x, 0f, 1f); return 1 - x * x * x; }
    static float mix(float a, float b, float k) { return a + (b - a) * k; }
    private static float len(float x, float y, float z) { return (float) Math.sqrt(x * x + y * y + z * z); }
    private static float sin(double a) { return (float) Math.sin(a); }
    private static float cos(double a) { return (float) Math.cos(a); }
    private static float ang(float a) { return (float) Math.toRadians(a); }

    /** A fixed random number 0..1 for thing {@code i}, number {@code k} of it. */
    private static float rnd(int i, int k) {
        int h = seed * 0x9E3779B1 ^ i * 0x85EBCA77 ^ k * 0xC2B2AE3D;
        h = (h ^ h >>> 15) * 0x2C1B3C6D;
        h = (h ^ h >>> 12) * 0x297A2D39;
        return ((h ^ h >>> 15) >>> 8) / 16777216f;
    }

    private static final int STEPS = 48;
    private static final float[] SIN = new float[STEPS + 1], COS = new float[STEPS + 1];
    static {
        for (int i = 0; i <= STEPS; i++) { SIN[i] = sin(i % STEPS * Math.PI * 2 / STEPS); COS[i] = cos(i % STEPS * Math.PI * 2 / STEPS); }
    }

    /** How much of a point may show: not right in front of your eyes, faint in the middle while the veil is on. */
    private static float seen(float x, float y, float z) {
        float d = Math.max(len(x, y, z), 1e-4f), near = smooth((d - .45f) / 1.5f);
        if (veil <= 0) return near;
        float ahead = (x * cam.fx + y * cam.fy + z * cam.fz) / d;
        return near * mix(1, .07f + .93f * smooth((.95f - ahead) / .33f), veil);
    }

    /** ARGB of a corner. {@code white} as in CleanExplosions.colour. Camera-relative place. */
    private static int c(boolean fog, float x, float y, float z, int rgb, float white, float alpha) {
        if (alpha <= .002f) return CleanExplosions.colour(rgb, white, 0);     // keeps its colour: a black corner would darken the soft edge
        alpha *= seen(x, y, z);
        if (fog) alpha *= CleanExplosions.clear(x, y, z);
        return CleanExplosions.colour(rgb, white, alpha);
    }

    /** One quad of corners given as x, y, z relative to the pop, with a whiteness and an alpha each. */
    private static void quad(Quads to, float ax, float ay, float az, float aw, float aa, float bx, float by, float bz, float bw, float ba,
                             float cx, float cy, float cz, float cw, float ca, float dx, float dy, float dz, float dw, float da) {
        quad(to, rgb, ax, ay, az, aw, aa, bx, by, bz, bw, ba, cx, cy, cz, cw, ca, dx, dy, dz, dw, da);
    }

    private static void quad(Quads to, int rgb, float ax, float ay, float az, float aw, float aa, float bx, float by, float bz, float bw, float ba,
                             float cx, float cy, float cz, float cw, float ca, float dx, float dy, float dz, float dw, float da) {
        boolean fog = to == body;
        int a = c(fog, ax += ox, ay += oy, az += oz, rgb, aw, aa), b = c(fog, bx += ox, by += oy, bz += oz, rgb, bw, ba),
                c = c(fog, cx += ox, cy += oy, cz += oz, rgb, cw, ca), d = c(fog, dx += ox, dy += oy, dz += oz, rgb, dw, da);
        if ((a >>> 24 | b >>> 24 | c >>> 24 | d >>> 24) == 0) return;
        to.room();
        to.corner(ax, ay, az, a); to.corner(bx, by, bz, b); to.corner(cx, cy, cz, c); to.corner(dx, dy, dz, d);
    }

    /** A round soft light facing you. */
    private static void glow(Quads to, float x, float y, float z, float r, float white, float alpha) { glow(to, rgb, x, y, z, r, white, alpha); }

    private static final float[] GLOW_AT = {0, .22f, .5f, 1}, GLOW = {1, .62f, .2f, 0};

    private static void glow(Quads to, int rgb, float x, float y, float z, float r, float white, float alpha) {
        if (alpha < .008f) return;
        boolean small = r < .12f;
        int step = small ? STEPS / (r * 40 > len(x + ox, y + oy, z + oz) ? 12 : 6) : coarse ? STEPS / 8 : STEPS / 16;
        for (int k = small ? 3 : 1; k < 4; k++) {
            float r0 = small ? 0 : GLOW_AT[k - 1] * r, r1 = GLOW_AT[k] * r, a0 = small ? alpha : alpha * GLOW[k - 1], a1 = alpha * GLOW[k];
            float w0 = small ? white : white * GLOW[k - 1], w1 = white * GLOW[k];
            for (int i = step; i <= STEPS; i += step) {
                float c0 = COS[i - step], s0 = SIN[i - step], c1 = COS[i], s1 = SIN[i];
                quad(to, rgb, x + face(cam.rx, cam.ux, c0, s0) * r0, y + cam.uy * s0 * r0, z + face(cam.rz, cam.uz, c0, s0) * r0, w0, a0,
                        x + face(cam.rx, cam.ux, c1, s1) * r0, y + cam.uy * s1 * r0, z + face(cam.rz, cam.uz, c1, s1) * r0, w0, a0,
                        x + face(cam.rx, cam.ux, c1, s1) * r1, y + cam.uy * s1 * r1, z + face(cam.rz, cam.uz, c1, s1) * r1, w1, a1,
                        x + face(cam.rx, cam.ux, c0, s0) * r1, y + cam.uy * s0 * r1, z + face(cam.rz, cam.uz, c0, s0) * r1, w1, a1);
            }
        }
    }

    private static float face(float right, float up, float c, float s) { return right * c + up * s; }

    /** A flat band around the middle between two radii at heights y0 and y1. */
    private static void band(Quads to, float y0, float r0, float w0, float a0, float y1, float r1, float w1, float a1) {
        if (a0 < .004f && a1 < .004f) return;
        int step = coarse ? 2 : 1;
        for (int i = step; i <= STEPS; i += step) {
            float c0 = COS[i - step], s0 = SIN[i - step], c = COS[i], s = SIN[i];
            quad(to, c0 * r0, y0, s0 * r0, w0, a0, c * r0, y0, s * r0, w0, a0, c * r1, y1, s * r1, w1, a1, c0 * r1, y1, s0 * r1, w1, a1);
        }
    }

    /** A soft light on the ground. */
    private static void pool(float r, float white, float alpha) {
        for (int k = 1; k < 4; k++) band(light, floor, GLOW_AT[k - 1] * r, white * GLOW[k - 1], alpha * GLOW[k - 1], floor, GLOW_AT[k] * r, white * GLOW[k], alpha * GLOW[k]);
    }

    /** A clean ring on the ground: a fine bright line, a soft tail inside and a low glow standing on it. */
    private static void wave(float r, float width, float alpha) {
        if (alpha < .01f || r < .02f) return;
        float in = Math.max(0, r - width), line = Math.max(0, r - width * .16f), edge = r - width * .05f;
        band(body, floor, in, -.25f, 0, floor, line, -.1f, alpha * .55f);
        band(body, floor, line, .12f, alpha, floor, edge, .3f, alpha);
        band(body, floor, edge, .3f, alpha, floor, r + width * .06f, 0, 0);
        band(light, floor, in, 0, 0, floor, edge, 0, alpha * .22f);
        band(light, floor, edge, 0, alpha * .22f, floor, r + width * .6f, 0, 0);
        band(body, floor, edge, .1f, alpha * .3f, floor + width * .9f, edge, 0, 0);
        band(light, floor, edge, 0, alpha * .25f, floor + width * .9f, edge, 0, 0);
    }

    /** The soft burst of light every style starts with (not with Hide Lightning Flashes). */
    private static void bloom(float y, float r, float lasts, float alpha) {
        if (!flashes || t >= lasts) return;
        float k = t / lasts;
        glow(light, 0, y, 0, r * (.55f + .45f * out(k)), .55f, alpha * strength * Math.min(1, k * 7 + .25f) * (1 - k) * (1 - k));
    }

    // ------------------------------------------------------------------ Ring

    private static void ring(Pop p) {
        float s = scale, full = 3.1f * s;
        pool(1.7f * s, .3f, .5f * strength * smooth(t / .12f) * (1 - smooth((t - .3f) / .9f)));
        for (int i = 0; i < 2; i++) {
            float a = (t - i * .16f) / (1f + i * .1f);
            if (a <= 0 || a >= 1) continue;
            float r = full * (i == 0 ? 1 : .68f) * (.06f + .94f * out(a));
            wave(r, s * (i == 0 ? .55f - .25f * a : .3f), strength * (i == 0 ? 1 : .6f) * (1 - a * a * a));
        }
        // the pillar: rises, stands for a moment, gets thinner and lifts off
        float up = out(t / .5f), high = 5.2f * s * up, foot = floor + 4.2f * s * smooth((t - .75f) / .8f) * smooth((t - .75f) / .8f);
        float wide = s * mix(1.15f, .42f, smooth((t - .15f) / 1.2f)), a = strength * smooth(t / .08f) * (1 - smooth((t - .7f) / .85f));
        pillar(foot, floor + high, wide, a);
        for (int i = 0; i < 4; i++) {                       // thin rings that climb it
            float b = (t - .1f - i * .15f) / .95f;
            if (b <= 0 || b >= 1) continue;
            float y = floor + high * (.04f + .86f * (1 - (1 - b) * (1 - b))), r = s * mix(.95f, .5f, b), alpha = strength * smooth(b * 6) * (1 - b * b);
            band(body, y, r * .84f, 0, 0, y, r, .25f, alpha);
            band(body, y, r, .25f, alpha, y, r * 1.04f, 0, 0);
            band(body, y - .16f * s, r, 0, 0, y, r, .2f, alpha * .4f);
            band(light, y - .16f * s, r, 0, 0, y, r, .1f, alpha * .35f);
            band(light, y, r, .1f, alpha * .3f, y + .02f, r * 1.25f, 0, 0);
        }
        int n = coarse ? 10 : 26;
        for (int i = 0; i < n; i++) {                       // small lights drifting up
            float b = (t - rnd(i, 0) * .55f) / (.6f + .4f * rnd(i, 1));
            if (b <= 0 || b >= 1) continue;
            float turn = rnd(i, 2) * 6.283f + t * 1.6f, r = s * (.45f + .9f * rnd(i, 3)) * (1 - .3f * b);
            glow(light, cos(turn) * r, floor + s * (.1f + (1.2f + 2.6f * rnd(i, 4)) * b), sin(turn) * r, s * (.045f + .03f * rnd(i, 5)), .7f,
                    strength * 1.2f * sin(b * Math.PI));
        }
        bloom(p.tall * .55f, 1.9f * s, .32f, .7f);
    }

    private static final float[] ACROSS = {-1, -.6f, -.3f, -.11f, 0, .11f, .3f, .6f, 1}, FULL = {0, .16f, .46f, .85f, 1, .85f, .46f, .16f, 0},
            PALE = {0, 0, 0, .3f, .75f, .3f, 0, 0, 0};
    private static final float[] UP = {0, .05f, .15f, .3f, .5f, .7f, .87f, 1}, FADE = {.25f, .85f, 1, .9f, .7f, .42f, .16f, 0};

    /** A beam of light standing upright and turned to you. */
    private static void pillar(float y0, float y1, float wide, float alpha) {
        float flat = (float) Math.sqrt(ox * ox + oz * oz);
        if (alpha < .01f || y1 - y0 < .05f || flat < .05f) return;
        float rx = -oz / flat, rz = ox / flat, high = y1 - y0;
        alpha *= Math.min(1, flat / Math.max(.01f, len(ox, oy + 1, oz)) * 2);
        for (int k = 1; k < UP.length; k++) {
            float a = y0 + UP[k - 1] * high, b = y0 + UP[k] * high, w0 = wide * (1 - .25f * UP[k - 1]), w1 = wide * (1 - .25f * UP[k]);
            for (int i = 1; i < ACROSS.length; i++) {
                float l = ACROSS[i - 1], r = ACROSS[i], fl = FULL[i - 1], fr = FULL[i];
                for (int pass = 0; pass < 2; pass++) {
                    float m = alpha * (pass == 0 ? .72f : .3f);
                    quad(pass == 0 ? body : light, rx * l * w0, a, rz * l * w0, PALE[i - 1], m * fl * FADE[k - 1], rx * r * w0, a, rz * r * w0, PALE[i], m * fr * FADE[k - 1],
                            rx * r * w1, b, rz * r * w1, PALE[i], m * fr * FADE[k], rx * l * w1, b, rz * l * w1, PALE[i - 1], m * fl * FADE[k]);
                }
            }
        }
    }

    // ------------------------------------------------------------------ Feathers

    private static final float[] O = new float[3], L = new float[3], S = new float[3], N = new float[3];
    private static final int[] ORDER = new int[32];
    private static final float[] FAR = new float[32];

    private static void feathers(Pop p) {
        float s = scale;
        int n = coarse ? 12 : 24;
        for (int i = 0; i < n; i++) {
            place(p, i, n);
            ORDER[i] = i;
            FAR[i] = len(O[0] + ox, O[1] + oy, O[2] + oz);
            for (int j = i; j > 0 && FAR[ORDER[j]] > FAR[ORDER[j - 1]]; j--) { int o = ORDER[j]; ORDER[j] = ORDER[j - 1]; ORDER[j - 1] = o; }
        }
        if (t < .9f) wave(2.4f * s * (.08f + .92f * out(t / .9f)), .4f * s, strength * .55f * (1 - (t / .9f) * (t / .9f)));
        pool(1.9f * s, .2f, .35f * strength * smooth(t / .1f) * (1 - smooth((t - .2f) / .8f)));
        for (int k = 0; k < n; k++) { place(p, ORDER[k], n); feather(ORDER[k], p); }
        int fluff = coarse ? 8 : 26;
        for (int i = 0; i < fluff; i++) {                   // down
            int id = 100 + i;
            float turn = rnd(id, 0) * 6.283f, reach = s * (.6f + 1.7f * rnd(id, 1)) * (1 - (float) Math.exp(-3.4f * t)), a = 1 - smooth((T - .45f - .35f * rnd(id, 2)) / .2f);
            float y = p.tall * .6f + s * (1.5f * rnd(id, 3) - .2f) * (1 - (float) Math.exp(-3.4f * t)) - .22f * t * t / (1 + t * .5f);
            glow(body, 0xFFFFFF, cos(turn) * reach + .12f * sin(t * 2 + i), Math.max(floor + .02f, y), sin(turn) * reach, .035f + .03f * rnd(id, 4), 0, a * Math.min(1, t * 12) * strength);
        }
        bloom(p.tall * .55f, 2f * s, .34f, .75f);
    }

    /** Where feather {@code i} is now and how it lies: middle O, along L, across S, up N. */
    private static void place(Pop p, int i, int n) {
        float s = scale, turn = i * 2.39996f + .5f * rnd(i, 0), lift = mix(-.15f, 1.15f, rnd(i, 1));
        float go = 1 - (float) Math.exp(-3.1f * t), reach = s * (.7f + 1.75f * (float) Math.sqrt(rnd(i, 2)));
        float fall = Math.max(0, t - .32f), fell = s * (.55f + .25f * rnd(i, 3)) * (fall - (1 - (float) Math.exp(-2.2f * fall)) / 2.2f) * 1.35f;
        float calm = smooth((t - .25f) / .7f), beat = 2.6f + 1.1f * rnd(i, 4), ph = rnd(i, 5) * 6.283f, sway = sin(t * beat + ph) * calm;
        float way = turn + 1.2f + rnd(i, 6) * 2;                                                    // which way it rocks
        O[0] = cos(turn) * reach * go + cos(way) * sway * .26f * s;
        O[2] = sin(turn) * reach * go + sin(way) * sway * .26f * s;
        O[1] = p.tall * .6f + (lift * 1.85f + .3f) * s * go - fell - Math.abs(sway) * .07f * s;
        float lies = floor + .05f, down = smooth((lies + .25f - O[1]) / .25f);                      // close to the ground it settles
        if (O[1] < lies + .02f * (i % 5)) O[1] = lies + .02f * (i % 5);
        // flying off it points where it goes and turns around itself, later it lies on the air and rocks
        float yaw = mix(turn, way, calm) + t * .35f * (i % 2 == 0 ? 1 : -1), pitch = mix(.35f + lift * .9f, -cos(t * beat + ph) * .5f - .25f + .5f * rnd(i, 16), calm) * (1 - down);
        float roll = (mix((rnd(i, 7) * 2 - 1) * 9, 0, out(t / 1.1f)) + (rnd(i, 8) < .5f ? -1 : 1) * (.45f + .55f * rnd(i, 17))) * (1 - .8f * down) + sway * .35f * (1 - down);
        L[0] = cos(yaw) * cos(pitch); L[1] = sin(pitch); L[2] = sin(yaw) * cos(pitch);
        float ax = -sin(yaw), az = cos(yaw), bx = -cos(yaw) * sin(pitch), by = cos(pitch), bz = -sin(yaw) * sin(pitch), cr = cos(roll), sr = sin(roll);
        S[0] = ax * cr + bx * sr; S[1] = by * sr; S[2] = az * cr + bz * sr;
        N[0] = bx * cr - ax * sr; N[1] = by * cr; N[2] = bz * cr - az * sr;
    }

    private static void feather(int i, Pop p) {
        float grow = out(t / .22f), a = Math.min(1, strength * 1.2f) * Math.min(1, t * 14) * (1 - smooth((T - .62f - .2f * rnd(i, 9)) / .18f));
        if (a < .01f) return;
        float big = scale * (.8f + .55f * rnd(i, 10)) * grow, wide = big * (.135f + .03f * rnd(i, 11));
        float bend = big * (.12f + .14f * rnd(i, 12)), side = big * .07f * (rnd(i, 13) * 2 - 1);
        int m = coarse ? 6 : 13;
        float gap1 = .3f + .2f * rnd(i, 14), gap2 = .6f + .2f * rnd(i, 15);
        float shine = Math.abs(N[0] * .35f + N[1] * .87f + N[2] * .35f);                            // light from above
        float px = 0, py = 0, pz = 0, pl = 0, pr = 0, pw = 0, ps = 0;
        for (int k = 0; k <= m; k++) {
            float u = k / (float) m, v = Math.clamp((u - .13f) / .87f, 0, 1);
            float x = (u - .5f) * big, h = bend * (.25f - (u - .5f) * (u - .5f) * 1.6f), q = side * u * u;
            float cx = O[0] + L[0] * x + N[0] * h + S[0] * q, cy = Math.max(floor, O[1] + L[1] * x + N[1] * h + S[1] * q), cz = O[2] + L[2] * x + N[2] * h + S[2] * q;
            float w = v <= 0 ? 0 : wide * (float) Math.pow(Math.sin(Math.PI * Math.pow(v, .62)), .62) * (v > .97f ? .55f : 1);
            float l = w, r = w * .74f;
            if (!coarse && Math.abs(v - gap1) < .045f) l *= .45f;
            if (!coarse && Math.abs(v - gap2) < .045f) r *= .4f;
            float lit = mix(.86f, 1, shine) - (k % 2 == 0 ? .035f : 0) - .07f * (1 - v);
            if (k > 0) {
                vane(px, py, pz, pl, ps, cx, cy, cz, l, lit, 1, a);
                vane(px, py, pz, pr, ps, cx, cy, cz, r, lit, -1, a);
                float q0 = big * .011f * (1 - .8f * (u - 1f / m)), q1 = big * .011f * (1 - .8f * u);
                quad(body, 0xFFFFFF, px - S[0] * q0, py - S[1] * q0 + .003f, pz - S[2] * q0, 0, a, px + S[0] * q0, py + S[1] * q0 + .003f, pz + S[2] * q0, 0, a,
                        cx + S[0] * q1, cy + S[1] * q1 + .003f, cz + S[2] * q1, 0, a, cx - S[0] * q1, cy - S[1] * q1 + .003f, cz - S[2] * q1, 0, a);
            }
            px = cx; py = cy; pz = cz; pl = l; pr = r; ps = lit;
        }
        glow(light, O[0], O[1], O[2], big * .7f, 0, a * .07f);
    }

    /** One side of a feather between two places of its middle line: nearly white, your colour in the soft edge. */
    private static void vane(float x0, float y0, float z0, float w0, float lit0, float x1, float y1, float z1, float w1, float lit1, float way, float a) {
        float s0 = w0 * way, s1 = w1 * way, d0 = w0 * .22f, d1 = w1 * .22f, back = Math.abs(w0) * .45f, back1 = Math.abs(w1) * .45f;
        // the outer edge lies a little further back along the feather, like real barbs, and hangs a little
        float ax = x0 + S[0] * s0 + L[0] * back - N[0] * d0, ay = Math.max(floor, y0 + S[1] * s0 + L[1] * back - N[1] * d0), az = z0 + S[2] * s0 + L[2] * back - N[2] * d0;
        float bx = x1 + S[0] * s1 + L[0] * back1 - N[0] * d1, by = Math.max(floor, y1 + S[1] * s1 + L[1] * back1 - N[1] * d1), bz = z1 + S[2] * s1 + L[2] * back1 - N[2] * d1;
        int in0 = tone(lit0, .05f), in1 = tone(lit1, .05f), edge0 = tone(lit0, .5f), edge1 = tone(lit1, .5f);
        x0 += ox; y0 += oy; z0 += oz; x1 += ox; y1 += oy; z1 += oz; ax += ox; ay += oy; az += oz; bx += ox; by += oy; bz += oz;
        body.room();
        body.corner(x0, y0, z0, c(true, x0, y0, z0, in0, 0, a)); body.corner(ax, ay, az, c(true, ax, ay, az, edge0, 0, a * .8f));
        body.corner(bx, by, bz, c(true, bx, by, bz, edge1, 0, a * .8f)); body.corner(x1, y1, z1, c(true, x1, y1, z1, in1, 0, a));
    }

    /** White with a share of your colour, at a brightness. */
    private static int tone(float lit, float tint) {
        int r = Math.round((255 + ((rgb >> 16 & 255) - 255) * tint) * lit), g = Math.round((255 + ((rgb >> 8 & 255) - 255) * tint) * lit),
                b = Math.round((255 + ((rgb & 255) - 255) * tint) * lit);
        return r << 16 | g << 8 | b;
    }

    // ------------------------------------------------------------------ Your sky

    /** The camera the sky picture was painted for (or now, for a still picture) and how much wider than the window it is. */
    static final Cam skyCam = new Cam();
    static boolean skyThere, skyFlipped;
    static final float WIDER = 1.3f;

    private static float skyR;

    private static void dome(Pop p) {
        float s = scale, full = 2.75f * s, r = full * (.12f + .88f * out(t / .42f)) * (1 + .05f * smooth(T));
        float mid = p.tall * .5f, gone = mix(-.25f, 1.05f, smooth((t - .5f) / 1.1f));
        float a = strength * smooth(t / .07f);
        skyR = r;
        int rows = coarse ? 12 : 28, cols = coarse ? 24 : 48, half = STEPS / cols;
        float low = Math.clamp((floor - mid) / r, -1f, 0f), from = (float) Math.asin(low);
        // two rows of corners at a time: place, strength of the sky, strength of the burning edge
        float[][] now = ROW_A, last = ROW_B;
        for (int i = 0; i <= rows; i++) {
            float e = mix(from, 1.5707f, i / (float) rows), y = sin(e), q = cos(e);
            for (int j = 0; j <= cols; j++) corner(now, j, COS[j * half] * q, y, SIN[j * half] * q, mid, gone, a);
            if (i > 0) for (int j = 1; j <= cols; j++) {
                skyQuad(last, j - 1, j, now);
                float e0 = last[4][j - 1], e1 = last[4][j], e2 = now[4][j], e3 = now[4][j - 1];
                if (e0 + e1 + e2 + e3 > .03f) for (int k = 0; k < 2; k++) {
                    float m = k == 0 ? .75f : .35f;
                    quad(k == 0 ? body : light, last[0][j - 1], last[1][j - 1], last[2][j - 1], .25f, e0 * m, last[0][j], last[1][j], last[2][j], .25f, e1 * m,
                            now[0][j], now[1][j], now[2][j], .25f, e2 * m, now[0][j - 1], now[1][j - 1], now[2][j - 1], .25f, e3 * m);
                }
            }
            float[][] x = now; now = last; last = x;
        }
        float foot = r * (float) Math.sqrt(Math.max(0, 1 - low * low));
        wave(foot, .5f * s, strength * (1 - smooth((t - .5f) / .9f)));
        pool(foot * .9f, .1f, .28f * strength * (1 - smooth((t - .3f) / .9f)));
        int n = coarse ? 12 : 34;
        for (int i = 0; i < n; i++) {                       // where it dissolves small stars float away
            float b = (t - .44f - .6f * rnd(i, 0)) / (.45f + .3f * rnd(i, 1));
            if (b <= 0 || b >= 1) continue;
            float turn = rnd(i, 2) * 6.283f, e = rnd(i, 3) * 1.3f, k = r * (1 + .22f * b);
            glow(light, cos(turn) * cos(e) * k, mid + sin(e) * k + .35f * b * s, sin(turn) * cos(e) * k, s * (.05f + .05f * rnd(i, 4)), .75f, strength * 1.3f * sin(b * Math.PI));
        }
        bloom(mid, 2.1f * s, .3f, .7f);
    }

    private static final float[][] ROW_A = new float[5][STEPS + 1], ROW_B = new float[5][STEPS + 1];

    private static void corner(float[][] row, int j, float nx, float ny, float nz, float mid, float gone, float a) {
        float x = nx * skyR, y = mid + ny * skyR, z = nz * skyR;
        row[0][j] = x; row[1][j] = y; row[2][j] = z;
        float vx = x + ox, vy = y + oy, vz = z + oz, d = Math.max(.01f, len(vx, vy, vz)), to = -(vx * nx + vy * ny + vz * nz) / d;
        // the far inside shows the sky, the near side only a thin edge like a bubble: you still see who stands in it, and
        // never more solid than this: nobody may vanish behind it in a fight
        float rim = 1 - Math.abs(to), show = to < 0 ? .5f + .5f * smooth(-to * 2.2f) : 0;
        float hold = mix(noise(nx * 2.9f + 7, ny * 2.9f + 3, nz * 2.9f + seed % 50), 1 - Math.max(0, ny), .22f) - gone;
        float keep = smooth(hold / .13f), burn = Math.max(0, 1 - Math.abs(hold - .05f) / .11f) * (gone > -.2f ? 1 : 0);
        float edge = rim * rim * rim * rim;
        row[3][j] = a * keep * mix(1, .45f, veil) * Math.max(show * .66f, to < 0 ? 0 : .05f + .5f * rim * rim * rim);
        row[4][j] = a * Math.max(burn * (to < 0 ? .8f : .3f), keep * edge * .8f) * mix(1, .6f, veil);
    }

    private static float noise(float x, float y, float z) {
        return .74f * value(x, y, z) + .26f * value(x * 2.1f + 5, y * 2.1f, z * 2.1f + 9);
    }

    private static float value(float x, float y, float z) {
        int i = (int) Math.floor(x), j = (int) Math.floor(y), k = (int) Math.floor(z);
        float a = smooth(x - i), b = smooth(y - j), c = smooth(z - k);
        return mix(mix(mix(cell(i, j, k), cell(i + 1, j, k), a), mix(cell(i, j + 1, k), cell(i + 1, j + 1, k), a), b),
                mix(mix(cell(i, j, k + 1), cell(i + 1, j, k + 1), a), mix(cell(i, j + 1, k + 1), cell(i + 1, j + 1, k + 1), a), b), c);
    }

    private static float cell(int i, int j, int k) { return rnd(i * 7919 + j * 104729, k); }

    private static void skyQuad(float[][] low, int j0, int j1, float[][] high) {
        if (!skyThere || low[3][j0] + low[3][j1] + high[3][j0] + high[3][j1] < .012f) return;
        sky.room();
        skyCorner(low, j0); skyCorner(low, j1); skyCorner(high, j1); skyCorner(high, j0);
    }

    /** The sky as seen through this point: its place in the picture is the direction from your eye, so it stands still behind the dome. */
    private static void skyCorner(float[][] row, int j) {
        float x = row[0][j] + ox, y = row[1][j] + oy, z = row[2][j] + oz;
        Cam k = skyCam;
        float deep = Math.max(.08f * len(x, y, z), x * k.fx + y * k.fy + z * k.fz);
        float u = (x * k.rx + z * k.rz) / deep * k.lens / k.aspect / WIDER, v = (x * k.ux + y * k.uy + z * k.uz) / deep * k.lens / WIDER;
        sky.uv[sky.n * 2] = Math.clamp(.5f + .5f * u, .003f, .997f);
        v = Math.clamp(.5f - .5f * v, .003f, .997f);
        sky.uv[sky.n * 2 + 1] = skyFlipped ? 1 - v : v;
        sky.corner(x, y, z, c(true, x, y, z, 0xFFFFFF, 0, row[3][j]));
    }

    /** Axes for SkyWindow: the camera of the picture, looking up a little so the dome shows sky and not the ground under it. */
    static float[] axes(Cam k) {
        double e = Math.asin(Math.clamp(k.fy, -1, 1)), turn = Math.toRadians(26) + .4 * e - e;
        float c = cos(turn), s = sin(turn), h = WIDER / k.lens, w = h * k.aspect;
        return new float[] {k.fx * c + k.ux * s, k.fy * c + k.uy * s, k.fz * c + k.uz * s, 0, k.rx * w, 0, k.rz * w, 0,
                (k.ux * c - k.fx * s) * h, (k.uy * c - k.fy * s) * h, (k.uz * c - k.fz * s) * h, 0};
    }

    // ------------------------------------------------------------------ Phoenix

    private static float fwdX, fwdZ, sideX, sideZ;

    /** The one flap: 0 = open, above 0 raised, below 0 pressed down and to the front. */
    private static float flap(float t) {
        if (t < .4f) return 0;
        if (t < .64f) return .42f * smooth((t - .4f) / .24f);
        if (t < .9f) return mix(.42f, -1, smooth((t - .64f) / .26f));
        return mix(-1, 0, smooth((t - .9f) / .5f));
    }

    private static float opened(float t) {                  // a little past open, then back
        float x = Math.clamp(t / .44f, 0, 1) - 1;
        return 1 + 2.2f * x * x * x + 1.2f * x * x;
    }

    private static void phoenix(Pop p) {
        float s = scale, yaw = ang(p.yaw);
        fwdX = -sin(yaw); fwdZ = cos(yaw);
        float a = strength * smooth(t / .12f);
        if (t < .8f) wave(2.3f * s * (.08f + .92f * out(t / .8f)), .4f * s, strength * .6f * (1 - (t / .8f) * (t / .8f)));
        float press = Math.clamp((t - .74f) / .6f, 0, 1);   // the flap pushes a second one over the ground
        if (press > 0 && press < 1) wave(s * (.6f + 2.4f * out(press)), .5f * s, strength * .5f * (1 - press * press));
        pool(2f * s, .2f, .4f * strength * smooth(t / .1f) * (1 - smooth((t - .6f) / .9f)));
        float y = p.tall * .74f;
        glow(light, -fwdX * .3f, y, -fwdZ * .3f, 1.5f * s, .1f, .3f * a * (1 - smooth((t - .9f) / .7f)));
        for (int side = -1; side <= 1; side += 2) {
            sideX = -fwdZ * side; sideZ = fwdX * side;
            wing(y, s, a);
        }
        int n = coarse ? 14 : 46;
        sideX = -fwdZ; sideZ = fwdX;
        for (int i = 0; i < n; i++) {                       // sparks rising where the wings were
            float b = (t - .7f - .55f * rnd(i, 0)) / (.4f + .29f * rnd(i, 1));
            if (b <= 0 || b >= 1) continue;
            float w = (rnd(i, 2) * 2 - 1) * 2.1f * s, h = y + s * (.2f + .75f * Math.abs(w) / s * (rnd(i, 3) * 1.5f - .45f)) + .75f * b * s, back = -.35f + .3f * sin(b * 4 + i);
            glow(light, sideX * w + fwdX * back, h, sideZ * w + fwdZ * back, s * (.05f + .04f * rnd(i, 4)), .65f, strength * 1.3f * sin(b * Math.PI));
        }
        bloom(p.tall * .6f, 2.1f * s, .34f, .7f);
    }

    /** Wing bones now: shoulder, elbow, wrist as outward / up pairs. */
    private static void wing(float y, float s, float a) {
        float o = opened(t), f = flap(t), th1 = ang(mix(84, 30, o) + f * 20), th2 = ang(mix(-66, 34, o) + f * 28);
        float ex = .1f + .6f * cos(th1), ey = .6f * sin(th1), wx = ex + .74f * cos(th2), wy = ey + .74f * sin(th2);
        int prim = coarse ? 6 : 10, sec = coarse ? 5 : 9;
        // back row first: long secondaries, then primaries, then the short bright ones on top
        for (int i = sec - 1; i >= 0; i--) {
            float g = i / (float) (sec - 1), x = mix(wx, .14f, g), h = armAt(x, ex, ey, wx, wy);
            float turn = mix(-84 - 4 * g, mix(-56, -84, g), opened(t - .03f * g)) + flap(t - .05f) * mix(26, 8, g);
            blade(y, s, x, h, turn, mix(1.2f, .72f, g) * mix(.45f, 1, o), .165f, a, 40 + i, .1f);
        }
        for (int i = prim - 1; i >= 0; i--) {
            float g = i / (float) (prim - 1), lag = .035f + .05f * (1 - g), hand = .3f * (1 - g);
            float turn = mix(-80 - 6 * g, mix(56, -52, (float) Math.pow(g, .9)), opened(t - .06f * (1 - g))) + flap(t - lag) * mix(44, 28, g);
            float l = 1.72f * (1 - .32f * g) * (1 - .12f * (1 - g) * (1 - g)) * mix(.4f, 1, o);
            blade(y, s, wx + hand * cos(ang(mix(-60, 60, o) + f * 34)), wy + hand * sin(ang(mix(-60, 60, o) + f * 34)), turn, l, .155f, a, i, .08f);
        }
        int cov = coarse ? 7 : 13;
        for (int i = cov - 1; i >= 0; i--) {
            float g = i / (float) (cov - 1), x = mix(wx + .16f * o, .1f, g), h = g < .12f ? wy + .14f * o : armAt(x, ex, ey, wx, wy);
            float turn = mix(-80, mix(38, -76, smooth(g * 1.7f)), o) + f * mix(34, 10, g);
            blade(y, s, x, h, turn, mix(.62f, .38f, g) * mix(.5f, 1, o), .105f, a, 80 + i, .32f);
        }
    }

    private static float armAt(float x, float ex, float ey, float wx, float wy) {
        if (Math.abs(wx - ex) > .01f && (x - ex) * (wx - ex) > 0) return mix(ey, wy, Math.clamp((x - ex) / (wx - ex), 0, 1));
        return mix(0, ey, Math.clamp((x - .1f) / Math.max(.05f, ex - .1f), 0, 1));
    }

    /** One feather of light from (outward, up) under an angle. It droops and trails a little, and burns away from its tip. */
    private static void blade(float y, float s, float x, float h, float turn, float length, float wide, float a, int id, float white) {
        float gone = smooth((t - 1.08f - .22f * rnd(id, 1)) / .5f);
        a *= 1 - gone;
        if (a < .01f) return;
        float f = flap(t - .04f), sweep = ang(-30 - f * (f > 0 ? 16 : 52)), co = cos(sweep), si = sin(sweep);
        float dx = sideX * co + fwdX * si, dz = sideZ * co + fwdZ * si;
        int m = coarse ? 4 : 8;
        float px = 0, py = 0, pz = 0, pw = 0, pu = 0, qx = 0, qy = 0, qz = 0;
        float at = x, up = h + gone * .3f, bend = 13 - flap(t - .09f) * 16;
        for (int k = 0; k <= m; k++) {
            float u = k / (float) m, w = wide * s * (float) Math.pow(Math.sin(Math.PI * Math.min(1, .1f + .9f * (float) Math.pow(u, .72))), .7) * (1 - .4f * gone);
            float g = ang(turn - bend * u), cg = cos(g), sg = sin(g), trail = -.24f - .13f * u * u * length + flap(t - .1f) * -.1f * u * length;
            if (k > 0) { at += cg * length / m; up += sg * length / m; }
            float cx = dx * at * s + fwdX * trail, cy = y + up * s, cz = dz * at * s + fwdZ * trail;
            float nx = -dx * sg, ny = cg, nz = -dz * sg;    // across the feather, in the wing
            if (k > 0) {
                float a0 = a * tip(pu), a1 = a * tip(u), w0 = white * (1.5f - 1.5f * pu), w1 = white * (1.5f - 1.5f * u);
                for (int e = -1; e <= 1; e += 2) for (int pass = 0; pass < 2; pass++) {
                    float mid = pass == 0 ? .82f : .17f, rim = pass == 0 ? .3f : .03f;
                    quad(pass == 0 ? body : light, px, py, pz, w0, a0 * mid, cx, cy, cz, w1, a1 * mid,
                            cx + nx * w * e, cy + ny * w * e, cz + nz * w * e, w1 * .2f - .28f, a1 * rim, px + qx * pw * e, py + qy * pw * e, pz + qz * pw * e, w0 * .2f - .28f, a0 * rim);
                }
            }
            px = cx; py = cy; pz = cz; pw = w; pu = u; qx = nx; qy = ny; qz = nz;
        }
    }

    private static float tip(float u) { return 1 - .8f * u * u * u; }

    // ------------------------------------------------------------------ Shatter

    private static void shatter(Pop p) {
        float s = scale, mid = p.tall * .55f;
        if (t < .7f) wave(2.6f * s * (.08f + .92f * out(t / .7f)), .36f * s, strength * .7f * (1 - (t / .7f) * (t / .7f)));
        pool(1.9f * s, .3f, .45f * strength * smooth(t / .08f) * (1 - smooth((t - .15f) / .7f)));
        if (t < .34f) for (int i = 0; i < 14; i++) {        // the crack: thin rays
            float k = t / .34f, turn = (i + rnd(i, 60)) / 14 * 6.283f, e = (rnd(i, 61) * 2 - .7f) * 1.1f, l = s * (1.1f + 1.4f * rnd(i, 62)), from = l * k * k * .8f, to = l * out(k * 1.6f);
            streak(cos(turn) * cos(e), sin(e), sin(turn) * cos(e), mid, from, to, .035f * s, strength * (flashes ? .9f : .4f) * (1 - k));
        }
        int n = coarse ? 24 : 76;
        for (int i = 0; i < n; i++) shard(i, i < n / 5 ? 2 : i < n / 2 ? 1 : 0, p, mid);
        int dust = coarse ? 8 : 30;
        for (int i = 0; i < dust; i++) {
            float turn = rnd(i, 70) * 6.283f, e = rnd(i, 71) * 2 - .8f, go = 1 - (float) Math.exp(-4f * t), r = s * (.7f + 2 * rnd(i, 72)) * go;
            float a = Math.min(1, t * 12) * (1 - smooth((T - .3f - .4f * rnd(i, 73)) / .3f)) * (.6f + .4f * sin(t * 21 + i * 2));
            glow(light, cos(turn) * cos(e) * r, Math.max(floor + .03f, mid + sin(e) * r - .5f * t * t), sin(turn) * cos(e) * r, s * .05f, .6f, strength * a);
        }
        bloom(mid, 1.9f * s, .28f, .85f);
    }

    /** A thin ray from the middle outward, turned to you. */
    private static void streak(float dx, float dy, float dz, float mid, float from, float to, float w, float alpha) {
        if (alpha < .01f || to - from < .02f) return;
        float x = ox + dx * to, y = oy + mid + dy * to, z = oz + dz * to, cx = dy * z - dz * y, cy = dz * x - dx * z, cz = dx * y - dy * x, l = Math.max(1e-3f, len(cx, cy, cz)) / w;
        cx /= l; cy /= l; cz /= l;
        float hx = mix(from, to, .4f);
        for (int e = -1; e <= 1; e += 2) quad(light, dx * from, mid + dy * from, dz * from, .5f, 0, dx * hx + cx * e, mid + dy * hx + cy * e, dz * hx + cz * e, .2f, 0,
                dx * to, mid + dy * to, dz * to, .5f, 0, dx * hx, mid + dy * hx, dz * hx, .8f, alpha);
    }

    private static void fly(int i, int kind, float mid, float at, float[] to) {
        float s = scale, turn = rnd(i, 0) * 6.283f, e = (float) Math.asin(mix(-.35f, 1, rnd(i, 1))), go = 1 - (float) Math.exp(-(kind == 0 ? 4.2f : 3.2f) * at);
        float r = s * (.28f + (kind == 0 ? 3f : 2.5f) * (.4f + .6f * rnd(i, 2)) * go), fall = 1.35f * s * at * at * (kind == 2 ? 1.1f : .85f);
        to[0] = cos(turn) * cos(e) * r;
        to[2] = sin(turn) * cos(e) * r;
        to[1] = Math.max(floor + .03f, mid + sin(e) * r * .95f + .5f * s * go - fall);
    }

    private static final float[] WAS = new float[3];
    private static final int DARK = 0x6E3F06, PALE_GOLD = 0xFFF2BE;

    /** A flat broken piece with a raised middle: its sides catch the light one after the other while it turns. */
    private static void shard(int i, int kind, Pop p, float mid) {
        float a = Math.min(1, strength * 1.2f) * (1 - smooth((T - .5f - .3f * rnd(i, 3)) / .2f));
        if (a < .01f) return;
        fly(i, kind, mid, t, O);
        fly(i, kind, mid, Math.max(0, t - .05f), WAS);
        float big = scale * (kind == 2 ? .15f + .06f * rnd(i, 4) : kind == 1 ? .09f + .045f * rnd(i, 4) : .04f + .03f * rnd(i, 4));
        // turned around a fixed slanted axis, fast at first
        float ax = rnd(i, 5) * 2 - 1, ay = rnd(i, 6) * 2 - 1, az = rnd(i, 7) * 2 - 1, l = Math.max(.1f, len(ax, ay, az));
        ax /= l; ay /= l; az /= l;
        boolean lies = O[1] <= floor + .031f;
        float turn = (6 + 7 * rnd(i, 8)) * (1 - (float) Math.exp(-1.6f * t)) * (rnd(i, 9) < .5f ? 1 : -1) + rnd(i, 10) * 6.283f, c = cos(turn), s = sin(turn), k = 1 - c;
        L[0] = c + ax * ax * k; L[1] = ax * ay * k + az * s; L[2] = ax * az * k - ay * s;
        S[0] = ax * ay * k - az * s; S[1] = c + ay * ay * k; S[2] = ay * az * k + ax * s;
        if (lies) { L[1] *= .15f; S[1] *= .15f; }
        N[0] = L[1] * S[2] - L[2] * S[1]; N[1] = L[2] * S[0] - L[0] * S[2]; N[2] = L[0] * S[1] - L[1] * S[0];
        int m = kind == 0 || rnd(i, 11) < .45f ? 3 : 4;
        float peak = big * .3f, long1 = 1.4f + .8f * rnd(i, 12), shine = 0;
        float tx = O[0] + N[0] * peak, ty = O[1] + N[1] * peak, tz = O[2] + N[2] * peak;
        for (int j = 0; j < m; j++) {
            float g0 = (j + .55f * rnd(i, 20 + j)) / m * 6.283f, g1 = (j + 1 + .55f * rnd(i, 20 + (j + 1) % m)) / m * 6.283f;
            float r0 = big * (j == 0 ? 1.35f : .5f + .55f * rnd(i, 30 + j)), r1 = big * (j == m - 1 ? 1.35f : .5f + .55f * rnd(i, 30 + (j + 1) % m));
            float u0 = cos(g0) * r0 * long1, v0 = sin(g0) * r0 * .8f, u1 = cos(g1) * r1 * long1, v1 = sin(g1) * r1 * .8f;
            float x0 = O[0] + L[0] * u0 + S[0] * v0, y0 = Math.max(floor, O[1] + L[1] * u0 + S[1] * v0), z0 = O[2] + L[2] * u0 + S[2] * v0;
            float x1 = O[0] + L[0] * u1 + S[0] * v1, y1 = Math.max(floor, O[1] + L[1] * u1 + S[1] * v1), z1 = O[2] + L[2] * u1 + S[2] * v1;
            float nx = (y0 - ty) * (z1 - tz) - (z0 - tz) * (y1 - ty), ny = (z0 - tz) * (x1 - tx) - (x0 - tx) * (z1 - tz), nz = (x0 - tx) * (y1 - ty) - (y0 - ty) * (x1 - tx);
            float nl = Math.max(1e-6f, len(nx, ny, nz)), lit = Math.abs(nx * .42f + ny * .82f + nz * .39f) / nl;
            float spec = lit * lit; spec *= spec; spec *= spec;                                     // the eighth power: a quick glint
            shine = Math.max(shine, spec);
            int dark = rgb == GOLD ? DARK : CleanExplosions.colour(rgb, -.6f, 0), pale = rgb == GOLD ? PALE_GOLD : CleanExplosions.colour(rgb, .75f, 0);
            int face = lit < .5f ? blend(dark, rgb, lit * 2) : blend(rgb, pale, (lit - .5f) * 1.1f + spec * .45f);
            int rim = blend(face, pale, .45f);
            quad3(tx, ty, tz, face, x0, y0, z0, rim, x1, y1, z1, rim, a);
        }
        float fast = len(O[0] - WAS[0], O[1] - WAS[1], O[2] - WAS[2]);
        if (kind > 0 && fast > .05f) {                      // a short trail of light behind it
            float dx = (O[0] - WAS[0]) / fast, dy = (O[1] - WAS[1]) / fast, dz = (O[2] - WAS[2]) / fast, x = O[0] + ox, y = O[1] + oy, z = O[2] + oz;
            float cx = dy * z - dz * y, cy = dz * x - dx * z, cz = dx * y - dy * x, cl = Math.max(1e-3f, len(cx, cy, cz)) / (big * .5f), b = -Math.min(1.1f * scale, fast * 3.2f);
            cx /= cl; cy /= cl; cz /= cl;
            for (int e = -1; e <= 1; e += 2) quad(light, O[0], O[1], O[2], .4f, a * .5f, O[0] + cx * e, O[1] + cy * e, O[2] + cz * e, 0, 0,
                    O[0] + dx * b, O[1] + dy * b, O[2] + dz * b, 0, 0, O[0] + dx * b * .5f, O[1] + dy * b * .5f, O[2] + dz * b * .5f, .1f, a * .2f);
        }
        if (shine > .55f) glow(light, O[0], O[1], O[2], big * 2.4f, .7f, a * (shine - .55f) * 1.5f);
        else if (kind == 2) glow(light, O[0], O[1], O[2], big * 2.2f, 0, a * .16f);
    }

    private static int blend(int a, int b, float k) {
        k = Math.clamp(k, 0, 1);
        int r = Math.round(mix(a >> 16 & 255, b >> 16 & 255, k)), g = Math.round(mix(a >> 8 & 255, b >> 8 & 255, k)), l = Math.round(mix(a & 255, b & 255, k));
        return r << 16 | g << 8 | l;
    }

    /** A triangle with a colour in each corner (as a quad with a double corner). */
    private static void quad3(float ax, float ay, float az, int ca, float bx, float by, float bz, int cb, float cx, float cy, float cz, int cc, float alpha) {
        ax += ox; ay += oy; az += oz; bx += ox; by += oy; bz += oz; cx += ox; cy += oy; cz += oz;
        body.room();
        int last = c(true, cx, cy, cz, cc, 0, alpha);
        body.corner(ax, ay, az, c(true, ax, ay, az, ca, 0, alpha)); body.corner(bx, by, bz, c(true, bx, by, bz, cb, 0, alpha));
        body.corner(cx, cy, cz, last); body.corner(cx, cy, cz, last);
    }
}
