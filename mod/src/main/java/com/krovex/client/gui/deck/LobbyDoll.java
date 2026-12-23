package com.krovex.client.gui.deck;

import com.krovex.client.gui.deck.LobbyPics.Px;

/** A small standing player figure made from a skin, for a friend's profile card: turned a little, one light, kept as one picture. */
final class LobbyDoll {
    private LobbyDoll() {}

    /** Whole figure with the outer layer: 32.5 px tall, 16 wide (17 turned). */
    private static final double TALL = 34.5, YAW = Math.toRadians(-24), PITCH = Math.toRadians(8);

    /** x0 y0 z0 (feet = 0, +x = the figure's left, +z = its front), size w h d, texture u v, how much the outer layer sticks out. */
    private record Box(double x, double y, double z, int w, int h, int d, int u, int v, double out) {}

    private static Box[] boxes(boolean slim) {
        int a = slim ? 3 : 4;
        return new Box[] {
                new Box(-4, 24, -4, 8, 8, 8, 32, 0, .5), new Box(-4, 12, -2, 8, 12, 4, 16, 32, .25), new Box(-4 - a, 12, -2, a, 12, 4, 40, 32, .25), new Box(4, 12, -2, a, 12, 4, 48, 48, .25),
                new Box(-4, 0, -2, 4, 12, 4, 0, 32, .25), new Box(0, 0, -2, 4, 12, 4, 0, 48, .25),
                new Box(-4, 24, -4, 8, 8, 8, 0, 0, 0), new Box(-4, 12, -2, 8, 12, 4, 16, 16, 0), new Box(-4 - a, 12, -2, a, 12, 4, 40, 16, 0), new Box(4, 12, -2, a, 12, 4, 32, 48, 0),
                new Box(-4, 0, -2, 4, 12, 4, 0, 16, 0), new Box(0, 0, -2, 4, 12, 4, 16, 48, 0)};
    }

    /** Draws the figure with its feet at the bottom centre of the box, as tall as the box. */
    static void draw(String key, Px skin, boolean slim, float cx, float bottom, float h) {
        if (skin.w() < 64 || skin.h() < 64) return;
        float w = h * .62f;
        int pw = Math.round(w * DeckGfx.s()), ph = Math.round(h * DeckGfx.s());
        String id = "doll|" + key + slim + pw + "x" + ph;
        LobbyPics.draw(id, () -> new Px(pw, ph, raster(skin, boxes(slim), pw, ph)), cx - w / 2, bottom - h, w, h, 0);        // some 20 ms of work
    }

    private static int[] raster(Px skin, Box[] boxes, int w, int h) {
        int[] out = new int[w * h];
        double k = TALL / h;
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            double a = 0, r = 0, g = 0, b = 0;
            for (int s = 0; s < 4; s++) {
                int c = ray(skin, boxes, (x + .25 + .5 * (s & 1) - w / 2.0) * k, (h - y - .25 - .5 * (s >> 1)) * k - 1.2);
                double ca = c >>> 24;
                a += ca; r += (c >> 16 & 255) * ca; g += (c >> 8 & 255) * ca; b += (c & 255) * ca;
            }
            if (a > 0) out[y * w + x] = (int) (a / 4) << 24 | (int) (r / a) << 16 | (int) (g / a) << 8 | (int) (b / a);
        }
        return out;
    }

    /** What is seen at the point (sx right, sy up) of the picture plane: the nearest pixel of any box that is not empty. */
    private static int ray(Px skin, Box[] boxes, double sx, double sy) {
        double cy = Math.cos(YAW), siny = Math.sin(YAW), cp = Math.cos(PITCH), sp = Math.sin(PITCH), mid = 16;
        // camera axes in the figure's space: right, up, and the way it looks
        double rx = cy, rz = -siny, ux = -siny * sp, uy = cp, uz = -cy * sp, dx = -siny * cp, dy = -sp, dz = -cy * cp, v = sy - mid;
        double ox = rx * sx + ux * v - dx * 60, oy = mid + uy * v - dy * 60, oz = rz * sx + uz * v - dz * 60, best = 1e9;
        int colour = 0;
        for (Box b : boxes) {
            double t0 = -1e9, t1 = 1e9;
            int axis = 0;
            double[] o = {ox, oy, oz}, d = {dx, dy, dz}, lo = {b.x - b.out, b.y - b.out, b.z - b.out}, hi = {b.x + b.w + b.out, b.y + b.h + b.out, b.z + b.d + b.out};
            for (int i = 0; i < 3; i++) {
                double p = (lo[i] - o[i]) / d[i], q = (hi[i] - o[i]) / d[i];
                if (Math.min(p, q) > t0) { t0 = Math.min(p, q); axis = i; }
                t1 = Math.min(t1, Math.max(p, q));
            }
            if (t0 >= t1 || t0 >= best) continue;
            double fx = (ox + dx * t0 - lo[0]) / (hi[0] - lo[0]), fy = (oy + dy * t0 - lo[1]) / (hi[1] - lo[1]), fz = (oz + dz * t0 - lo[2]) / (hi[2] - lo[2]), light;
            int u, tv;
            if (axis == 2) { u = b.u + b.d + cell(fx, b.w); tv = b.v + b.d + cell(1 - fy, b.h); light = 1; }                                       // front
            else if (axis == 0) { u = dx > 0 ? b.u + cell(fz, b.d) : b.u + b.d + b.w + cell(1 - fz, b.d); tv = b.v + b.d + cell(1 - fy, b.h); light = .74; }
            else { u = b.u + b.d + cell(fx, b.w); tv = b.v + cell(fz, b.d); light = 1.08; }                                                              // from above
            int hd = skin.w() / 64, c = skin.argb()[(tv * hd) * skin.w() + u * hd];
            if (b.out == 0) c |= 0xFF000000;
            if (c >>> 24 < 40) continue;
            best = t0;
            colour = c & 0xFF000000 | shade(c >> 16 & 255, light) << 16 | shade(c >> 8 & 255, light) << 8 | shade(c & 255, light);
        }
        return colour;
    }

    private static int cell(double f, int n) { return Math.clamp((int) (f * n), 0, n - 1); }
    private static int shade(int v, double k) { return (int) Math.min(255, v * k); }
}
