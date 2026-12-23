package com.krovex.client.lobby;

import com.krovex.client.lobby.LobbyScene.Spot;
import java.util.Arrays;
import java.util.concurrent.Executor;
import java.util.stream.IntStream;

/**
 * The turning player of a menu as a plain picture: the figure of the lobby ({@link LobbyFigure}) drawn by the CPU, with its
 * own depth and smooth edges. It needs no world, no entity and none of the game's entity renderers, so no other mod can make
 * it disappear. {@link MenuFigureSkins} says what it wears, {@code DeckFigure} puts the picture on the screen.
 * The picture is made on a worker thread; everything here is called from the render thread.
 */
public final class MenuFigure {
    /** What the picture covers, in blocks: this far to each side of the middle, above the ground and below it. */
    public static final float SIDE = 1.16f, UP = 2.36f, DOWN = .2f;

    private static final float SPIN = 22.5f, TILT = (float) Math.toRadians(7);
    /** Drawn bigger than this (4K) the picture is stretched a little instead. */
    private static final float SHARPEST = 560;
    /** Standing still it only breathes and turns slowly: 60 pictures a second look the same as more. */
    private static final long EVERY = 1_000_000_000L / 60, FASTEST = 1_000_000_000L / 240;
    /** Far away from every lamp of the scene whose light is borrowed. */
    private static final float AWAY = 300;
    private static final int TEX = FigureMesh.TEX;

    final LobbyFigure body = new LobbyFigure();
    private final LobbyPose pose = new LobbyPose();
    private final Spot spot = new Spot(AWAY, 0, AWAY, 0, false, 1, 0);
    private final Executor worker;
    private volatile LobbyScene scene;
    private volatile boolean working, ready, broken;

    private float yaw = 25, speed = SPIN;
    private double age;
    private long turnedAt, madeAt;
    private boolean dragged;

    public MenuFigure(Executor worker, Executor files) {
        this.worker = worker;
        files.execute(() -> {
            for (String key : LobbyScene.KEYS) {
                LobbyScene s = LobbyScene.get(key);
                if (s == null) continue;
                scene = s;
                return;
            }
            broken = true;
        });
    }

    /** It cannot be drawn (files are missing); the caller shows something else. */
    public boolean broken() { return broken; }

    // ------------------------------------------------------------------ turning

    /** Degrees: 0 = looking at you, more = turned to the right. */
    public void face(float degrees) { yaw = degrees; }

    /**
     * Once per frame. {@code drag} = it is held with the mouse, which moved it by {@code degrees} since the last frame; let go,
     * the slow turning comes back softly. {@code still} = reduce animations: it only moves when it is dragged.
     */
    public void turn(boolean drag, float degrees, boolean still) {
        long now = System.nanoTime();
        float dt = turnedAt == 0 ? 0 : Math.min(.1f, (now - turnedAt) / 1e9f);     // a hitch is no jump
        turnedAt = now;
        dragged = drag;
        if (!still) age += dt;
        if (drag) {
            yaw += degrees;
            speed = 0;
        } else {
            speed += ((still ? 0 : SPIN) - speed) * (1 - (float) Math.exp(-dt / .55f));
            if (still) speed = 0;
            yaw += speed * dt;
        }
        yaw = (yaw % 360 + 360) % 360;
    }

    // ------------------------------------------------------------------ the picture

    /** Premultiplied, as bytes R, G, B, A in memory (little-endian ints); {@link #width} x {@link #height}. */
    public int[] pixels = new int[0];
    public int width, height;
    /** The part of the picture somebody is in (x0, y0, x1, y1); outside of it everything is clear. */
    public final int[] used = new int[4];

    /** Clothes may be changed and a new picture asked for: the worker is not busy and its last picture was taken. */
    boolean free() { return !working && !ready; }

    /** True once for every new picture: {@link #pixels} may be read until {@link #taken}. */
    public boolean ready() { return ready; }

    public void taken() { ready = false; }

    /** Asks for the next picture with {@code perBlock} pixels per block, if it is time for one. */
    void ask(float perBlock) {
        long now = System.nanoTime();
        if (scene == null || broken || !free() || now - madeAt < (dragged ? FASTEST : EVERY)) return;
        madeAt = now;
        build();
        working = true;
        float k = Math.min(perBlock, SHARPEST);
        worker.execute(() -> {
            try {
                draw(k);
                ready = true;
            } catch (RuntimeException e) {
                broken = true;
                org.slf4j.LoggerFactory.getLogger("krovex-client").warn("Menu player cannot be drawn", e);
            } finally {
                working = false;
            }
        });
    }

    private void build() {
        float t = (float) (age % 3600);
        pose.set(t, 0, 0, 0, 0, 0, 0);
        body.build(scene, spot, AWAY, 0, AWAY, -yaw, pose, t, 0, true);
    }

    // ------------------------------------------------------------------ drawing (worker thread)

    /** The picture is made in this many strips at the same time. */
    private static final int STRIPS = 6;

    private int fine;                                        // samples per pixel, in both directions
    private int w, h;                                        // the used part, in samples
    private float block;                                     // samples per block
    private int[] colour = new int[0];
    private float[] depth = new float[0];
    private float[] seen = new float[0];                     // per corner: x, y (samples), depth (blocks), u, v (pixels), light
    private boolean[] hidden = new boolean[0];               // per quad
    private int[] sheen = new int[0];                        // per quad: a little light of its own, so that black clothes keep their shape

    private void draw(float perBlock) {
        int wide = Math.max(1, Math.round(2 * SIDE * perBlock)), high = Math.max(1, Math.round((UP + DOWN) * perBlock));
        if (pixels.length != wide * high) pixels = new int[wide * high];
        else for (int y = used[1]; y < used[3]; y++) Arrays.fill(pixels, y * width + used[0], y * width + used[2], 0);
        width = wide;
        height = high;
        fine = perBlock < 240 ? 3 : 2;
        block = perBlock * fine;
        corners();
        w = (used[2] - used[0]) * fine;
        h = (used[3] - used[1]) * fine;
        if (colour.length < w * h) {
            colour = new int[w * h];
            depth = new float[w * h];
        }
        int lines = h / fine;
        IntStream.range(0, STRIPS).parallel().forEach(i -> strip(lines * i / STRIPS, lines * (i + 1) / STRIPS));
    }

    /** Where every corner is on the screen, seen from a little above and without perspective, and its light. */
    private void corners() {
        FigureMesh m = body.mesh;
        int n = m.count & ~3;
        if (seen.length < n * 6) {
            seen = new float[n * 6];
            hidden = new boolean[n / 4];
            sheen = new int[n / 4];
        }
        float cos = (float) Math.cos(TILT), sin = (float) Math.sin(TILT);
        float minX = 1e9f, minY = 1e9f, maxX = -1e9f, maxY = -1e9f;
        for (int i = 0; i < n; i++) {
            int from = i * 5, to = i * 6;
            float y = m.vertices[from + 1], z = m.vertices[from + 2] - AWAY;
            float sx = (SIDE + m.vertices[from] - AWAY) * block, sy = (UP - y * cos + z * sin) * block;
            seen[to] = sx;
            seen[to + 1] = sy;
            seen[to + 2] = y * sin + z * cos;
            seen[to + 3] = m.vertices[from + 3] * TEX;
            seen[to + 4] = m.vertices[from + 4] * TEX;
            minX = Math.min(minX, sx);
            maxX = Math.max(maxX, sx);
            minY = Math.min(minY, sy);
            maxY = Math.max(maxY, sy);
        }
        used[0] = Math.clamp((int) Math.floor(minX / fine), 0, width);
        used[1] = Math.clamp((int) Math.floor(minY / fine), 0, height);
        used[2] = Math.clamp((int) Math.ceil(maxX / fine), used[0], width);
        used[3] = Math.clamp((int) Math.ceil(maxY / fine), used[1], height);
        for (int q = 0; q < n; q += 4) {
            shade(m, q);
            hidden[q / 4] = false;
        }
        // wings, hats and pets are plain boxes, six sides each, two opposite ones after each other: the farther one is never seen
        for (int q = 0; q + 7 < n; q += 4) {
            if (!plain(q) || !plain(q + 4)) continue;
            boolean second = seen[(q + 4) * 6 + 2] + seen[(q + 6) * 6 + 2] > seen[q * 6 + 2] + seen[(q + 2) * 6 + 2];
            hidden[second ? q / 4 : q / 4 + 1] = true;
            q += 4;
        }
    }

    /** One colour all over: a side of a coloured box. */
    private boolean plain(int q) {
        int i = q * 6;
        return seen[i + 3] == seen[i + 15] && seen[i + 4] == seen[i + 16];
    }

    /**
     * The light of a side, from the way it faces on the screen: a soft main light from the upper left in front, a weak one from
     * the right, and the soft shadows of the figure itself (its sky light: 1 on top .. .4 below, darker where parts touch).
     */
    private void shade(FigureMesh m, int q) {
        int a = q * 6, b = a + 6, d = a + 18;
        float ax = seen[b] - seen[a], ay = seen[a + 1] - seen[b + 1], az = (seen[b + 2] - seen[a + 2]) * block;
        float bx = seen[d] - seen[a], by = seen[a + 1] - seen[d + 1], bz = (seen[d + 2] - seen[a + 2]) * block;
        float nx = ay * bz - az * by, ny = az * bx - ax * bz, nz = ax * by - ay * bx;
        float len = Math.max(1e-6f, (float) Math.sqrt(nx * nx + ny * ny + nz * nz));
        if (nz < 0) len = -len;                              // the side that is seen faces the viewer
        nx /= len;
        ny /= len;
        nz /= len;
        float main = Math.max(0, -.46f * nx + .5f * ny + .73f * nz), side = Math.max(0, .9f * nx + .1f * ny + .42f * nz);
        float light = .38f + .77f * main + .2f * side;
        sheen[q / 4] = m.lights[q] >>> 24 == 0 ? 0 : Math.round(5 + 16 * side + 8 * Math.max(0, ny));
        for (int i = 0; i < 4; i++) {
            int l = m.lights[q + i];
            float sky = (l & 255) / 255f;
            seen[a + i * 6 + 5] = l >>> 24 == 0 ? 1.1f : light * (.45f + .8f * sky * sky);   // 0 = it glows by itself
        }
    }

    /** Draws lines {@code from} to {@code to} of the used part. */
    private void strip(int from, int to) {
        int y0 = from * fine, y1 = to * fine;
        Arrays.fill(colour, y0 * w, y1 * w, 0);
        Arrays.fill(depth, y0 * w, y1 * w, -1e9f);
        for (int q = 0, n = body.mesh.count / 4; q < n; q++) {
            if (hidden[q]) continue;
            triangle(q * 24, q * 24 + 6, q * 24 + 12, y0, y1, sheen[q]);
            triangle(q * 24, q * 24 + 12, q * 24 + 18, y0, y1, sheen[q]);
        }
        shrink(from, to);
    }

    /** Fills the part of a triangle between two lines: nearest pixel of the skin, nearest surface wins. */
    private void triangle(int a, int b, int c, int top, int bottom, int add) {
        float[] s = seen;
        int[] tex = body.mesh.pixels;
        float offX = used[0] * fine, offY = used[1] * fine;
        float xa = s[a] - offX, ya = s[a + 1] - offY, xb = s[b] - offX, yb = s[b + 1] - offY, xc = s[c] - offX, yc = s[c + 1] - offY;
        float area = (xb - xa) * (yc - ya) - (yb - ya) * (xc - xa);
        if (Math.abs(area) < 1e-3f) return;
        int y0 = Math.max(top, (int) Math.ceil(Math.min(ya, Math.min(yb, yc)) - .5f));
        int y1 = Math.min(bottom, (int) Math.ceil(Math.max(ya, Math.max(yb, yc)) - .5f));
        if (y0 >= y1) return;
        // how every value grows per sample to the right and down
        float bx = (yc - ya) / area, by = -(xc - xa) / area, cx = -(yb - ya) / area, cy = (xb - xa) / area;
        float zx = (s[b + 2] - s[a + 2]) * bx + (s[c + 2] - s[a + 2]) * cx, zy = (s[b + 2] - s[a + 2]) * by + (s[c + 2] - s[a + 2]) * cy;
        float ux = (s[b + 3] - s[a + 3]) * bx + (s[c + 3] - s[a + 3]) * cx, uy = (s[b + 3] - s[a + 3]) * by + (s[c + 3] - s[a + 3]) * cy;
        float vx = (s[b + 4] - s[a + 4]) * bx + (s[c + 4] - s[a + 4]) * cx, vy = (s[b + 4] - s[a + 4]) * by + (s[c + 4] - s[a + 4]) * cy;
        float lx = (s[b + 5] - s[a + 5]) * bx + (s[c + 5] - s[a + 5]) * cx, ly = (s[b + 5] - s[a + 5]) * by + (s[c + 5] - s[a + 5]) * cy;
        for (int y = y0; y < y1; y++) {
            float yy = y + .5f, from = Float.POSITIVE_INFINITY, to = Float.NEGATIVE_INFINITY;
            for (int e = 0; e < 3; e++) {                    // where the line crosses the three edges
                float x1 = e == 0 ? xa : e == 1 ? xb : xc, h1 = e == 0 ? ya : e == 1 ? yb : yc, x2 = e == 0 ? xb : e == 1 ? xc : xa, h2 = e == 0 ? yb : e == 1 ? yc : ya;
                if (h1 <= yy == h2 <= yy) continue;
                float x = x1 + (x2 - x1) * ((yy - h1) / (h2 - h1));
                from = Math.min(from, x);
                to = Math.max(to, x);
            }
            int x0 = Math.max(0, (int) Math.ceil(from - .5f)), x1 = Math.min(w, (int) Math.ceil(to - .5f));
            if (x0 >= x1) continue;
            float dx = x0 + .5f - xa, dy = yy - ya;
            float z = s[a + 2] + dx * zx + dy * zy, u = s[a + 3] + dx * ux + dy * uy, v = s[a + 4] + dx * vx + dy * vy, l = s[a + 5] + dx * lx + dy * ly;
            for (int x = x0, at = y * w + x0; x < x1; x++, at++, z += zx) {
                if (z <= depth[at]) continue;
                int i = x - x0;
                int t = tex[Math.clamp((int) (v + i * vx), 0, TEX - 1) * TEX + Math.clamp((int) (u + i * ux), 0, TEX - 1)];
                if (t >>> 24 < 128) continue;
                depth[at] = z;
                int g = (int) ((l + i * lx) * 256);
                int r = ((t >> 16 & 255) * g >> 8) + add, gg = ((t >> 8 & 255) * g >> 8) + add, bb = ((t & 255) * g >> 8) + add;
                colour[at] = 0xFF000000 | Math.min(r, 255) << 16 | Math.min(gg, 255) << 8 | Math.min(bb, 255);
            }
        }
    }

    /** Samples to pixels: the average is what makes the edges smooth. */
    private void shrink(int from, int to) {
        int all = fine * fine;
        for (int y = from; y < to; y++) {
            int out = (used[1] + y) * width + used[0];
            for (int x = 0; x < w / fine; x++) {
                int at = y * fine * w + x * fine, r = 0, g = 0, b = 0, n = 0;
                for (int j = 0; j < fine; j++, at += w) for (int i = 0; i < fine; i++) {
                    int c = colour[at + i];
                    n += c >>> 31;
                    r += c >> 16 & 255;
                    g += c >> 8 & 255;
                    b += c & 255;
                }
                if (n > 0) pixels[out + x] = 255 * n / all << 24 | b / all << 16 | g / all << 8 | r / all;
            }
        }
    }
}
