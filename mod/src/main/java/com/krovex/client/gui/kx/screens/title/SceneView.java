package com.krovex.client.gui.kx.screens.title;

/**
 * Gives the Scene's picture real depth: {@link SceneTracer} takes it as two pictures, what stands near the camera and
 * everything behind it (also the parts the near things hide), both with their distances. Here each becomes a net of small
 * tiles that move like the real things would when the camera moves a little: near ground and trees a lot, far hills
 * hardly. No game classes, so the offline preview draws exactly the same.
 */
final class SceneView {
    private static final int GX = 96, GY = 54, VX = GX + 1;

    private final int w, h;
    private final float focal;
    private final float[] farInv, nearInv;
    private final boolean[] farOn, nearOn;
    /** First row of the near picture that holds anything (the rows above are left out of its texture). */
    final int nearTop;
    /** 1 / distance of the nearest thing in the picture. */
    final float closest;

    SceneView(SceneCamera cam, SceneTracer.Shot s) {
        w = cam.w; h = cam.h;
        focal = (float) (1 / cam.pixel());
        nearTop = s.nearTop;
        farInv = net(s.farInv); nearInv = net(s.nearInv);
        farOn = used(s.far); nearOn = used(s.near);
        float c = .004f;
        for (float f : nearInv) c = Math.max(c, f);
        for (float f : farInv) c = Math.max(c, f);
        closest = c;
    }

    /** The distances at the corners of the tiles: the nearest thing around each corner, smoothed, holes filled from below and beside. */
    private float[] net(float[] inv) {
        float[] a = new float[VX * (GY + 1)];
        int rx = Math.max(1, w / GX / 2), ry = Math.max(1, h / GY / 2);
        for (int j = 0; j <= GY; j++) for (int i = 0; i <= GX; i++) {
            int px = i * w / GX, py = j * h / GY;
            float m = 0;
            for (int y = Math.max(0, py - ry); y <= Math.min(h - 1, py + ry); y += Math.max(1, ry / 4))
                for (int x = Math.max(0, px - rx); x <= Math.min(w - 1, px + rx); x += Math.max(1, rx / 4)) m = Math.max(m, inv[y * w + x]);
            a[j * VX + i] = m;
        }
        for (int pass = 0; pass < 5; pass++) {                       // empty corners next to something move along with it
            float[] b = a.clone();
            for (int j = 0; j <= GY; j++) for (int i = 0; i <= GX; i++) {
                if (a[j * VX + i] > 0) continue;
                float sum = 0; int n = 0;
                for (int dy = -1; dy <= 1; dy++) for (int dx = -1; dx <= 1; dx++) {
                    int x = i + dx, y = j + dy;
                    if (x < 0 || y < 0 || x > GX || y > GY || a[y * VX + x] <= 0) continue;
                    sum += a[y * VX + x]; n++;
                }
                if (n > 0) b[j * VX + i] = sum / n * .9f;
            }
            a = b;
        }
        float[] b = a.clone();
        for (int j = 0; j <= GY; j++) for (int i = 0; i <= GX; i++) {
            float sum = 0, n = 0;
            for (int dy = -1; dy <= 1; dy++) for (int dx = -1; dx <= 1; dx++) {
                int x = Math.clamp(i + dx, 0, GX), y = Math.clamp(j + dy, 0, GY);
                float k = (dx == 0 ? 2 : 1) * (dy == 0 ? 2 : 1);
                sum += a[y * VX + x] * k; n += k;
            }
            b[j * VX + i] = sum / n;
        }
        return b;
    }

    private boolean[] used(int[] px) {
        boolean[] on = new boolean[GX * GY];
        for (int j = 0; j < GY; j++) for (int i = 0; i < GX; i++) {
            int x0 = Math.max(0, i * w / GX - 1), x1 = Math.min(w, (i + 1) * w / GX + 2), y1 = Math.min(h, (j + 1) * h / GY + 2);
            search:
            for (int y = Math.max(0, j * h / GY - 1); y < y1; y++) for (int x = x0; x < x1; x++) if (px[y * w + x] >>> 24 != 0) { on[j * GX + i] = true; break search; }
        }
        return on;
    }

    // ------------------------------------------------------------------ the camera's small moves

    private float side, ahead;

    /** {@code side}: how far the nearest thing moves to the left, in picture pixels; {@code ahead}: blocks forward. */
    void move(float nearestShift, float ahead) {
        side = nearestShift / closest;
        this.ahead = ahead;
    }

    /** Size of things at a distance (1 / blocks) after the camera went forward. */
    float grow(float inv) { return 1 / (1 - Math.min(.5f, ahead * inv)); }
    float x(float x, float inv) { float g = grow(inv); return w / 2f + (x - w / 2f - side * inv) * g; }
    float y(float y, float inv) { return h / 2f + (y - h / 2f) * grow(inv); }
    /** Pixels one block is wide at a distance. */
    float block(float inv) { return focal * inv; }

    /** Used in turn, so a frame that is still being drawn keeps its numbers and nothing is made anew every frame. */
    private final float[][] farBuf = new float[3][], nearBuf = new float[3][];
    private int turn;

    /** The tiles of one of the two pictures: x, y, u, v for four corners each (picture pixels, u and v 0..1). */
    float[] tiles(boolean near) {
        boolean[] on = near ? nearOn : farOn;
        float[] inv = near ? nearInv : farInv;
        int n = 0;
        for (boolean b : on) if (b) n++;
        float[][] bufs = near ? nearBuf : farBuf;
        int b0 = turn++ / 2 % 3;
        if (bufs[b0] == null) bufs[b0] = new float[n * 16];
        float[] v = bufs[b0];
        float top = near ? nearTop : 0, tall = h - top;
        int o = 0;
        for (int j = 0; j < GY; j++) for (int i = 0; i < GX; i++) {
            if (!on[j * GX + i]) continue;
            for (int k = 0; k < 4; k++) {                            // top left, bottom left, bottom right, top right
                int ci = i + (k >= 2 ? 1 : 0), cj = j + (k == 1 || k == 2 ? 1 : 0);
                float px = ci * (float) w / GX, py = Math.max(top, cj * (float) h / GY), d = inv[cj * VX + ci];
                v[o++] = x(px, d); v[o++] = y(py, d); v[o++] = px / w; v[o++] = (py - top) / tall;
            }
        }
        return v;
    }
}
