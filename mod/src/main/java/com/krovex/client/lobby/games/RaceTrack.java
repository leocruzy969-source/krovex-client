package com.krovex.client.lobby.games;

import com.krovex.client.features.Features;
import com.krovex.client.lobby.FigureMesh;
import com.krovex.client.lobby.LobbyFx;
import com.krovex.client.lobby.LobbyGround;
import com.krovex.client.lobby.LobbyScene;
import com.krovex.client.lobby.PropMesh;
import com.krovex.client.lobby.things.LobbyThings;
import com.krovex.client.lobby.things.Thing;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Where the rings of the Lobby race stand, and how they look. The rings are worked out from the ground of the place, always in
 * the same order and without any chance in it, so every PC has the same ones and nothing has to be sent.
 */
public final class RaceTrack {
    /** The fewest and the most rings, and how close two of them (or the start) may be. */
    private static final int LEAST = 6, MOST = 9;
    private static final float APART = 3.4f;
    /** How far from the start they go: on the map, and on foot. */
    private static final int WIDE = 34;                     // half blocks
    private static final float FAR = 26;
    /** The middle of a ring above the ground, and its size. */
    private static final float MIDDLE = 1.2f, RING = 1.0f;

    private RaceTrack() {}

    // ------------------------------------------------------------------ where

    /** The rings in order: x, y (the ground), z, yaw. The same on every PC; empty when the place has no room for a race. Takes a moment: ask once per match. */
    public static List<float[]> gates(LobbyScene scene, LobbyGround ground) {
        if (scene == null || ground == null) return List.of();
        List<float[]> ways = walked(scene.you, ground);
        for (float room : new float[] {1.0f, .6f}) {        // a narrow place gets rings that stand closer to its walls
            List<float[]> good = new ArrayList<>();
            for (float[] p : ways) if (roomy(scene, ground, p, room)) good.add(p);
            List<float[]> picked = spread(scene.you, ground, good);
            if (picked.size() >= LEAST) return tour(scene.you, ground, picked);
        }
        return List.of();
    }

    /** Every spot one gets to on foot from the start (and back), half a block apart, the closest first: x, y, z. */
    private static List<float[]> walked(LobbyScene.Spot you, LobbyGround ground) {
        int gx = Math.round(you.x() * 2), gz = Math.round(you.z() * 2);
        List<float[]> all = new ArrayList<>();
        List<int[]> at = new ArrayList<>();
        Map<Long, Boolean> seen = new HashMap<>();
        for (int r = 0; r < 5 && all.isEmpty(); r++) for (int z = -r; z <= r; z++) for (int x = -r; x <= r; x++) {
            if (all.isEmpty()) reach(ground, gx, gz, x, z, you.y(), 0, all, at, seen);
        }
        for (int i = 0; i < all.size(); i++) {
            float[] p = all.get(i);
            int[] c = at.get(i);
            if (p[3] >= FAR) continue;
            reach(ground, gx, gz, c[0] + 1, c[1], p[1], p[3] + .5f, all, at, seen);
            reach(ground, gx, gz, c[0] - 1, c[1], p[1], p[3] + .5f, all, at, seen);
            reach(ground, gx, gz, c[0], c[1] + 1, p[1], p[3] + .5f, all, at, seen);
            reach(ground, gx, gz, c[0], c[1] - 1, p[1], p[3] + .5f, all, at, seen);
        }
        return all;
    }

    /** Can one step (never jump) to that spot from height {@code y}? Then it is added, once. */
    private static void reach(LobbyGround ground, int gx, int gz, int cx, int cz, float y, float way, List<float[]> all, List<int[]> at, Map<Long, Boolean> seen) {
        if (Math.abs(cx) > WIDE || Math.abs(cz) > WIDE) return;
        float x = (gx + cx) * .5f, z = (gz + cz) * .5f, h = ground.height(x, y, z);
        if (Float.isNaN(h) || Math.abs(h - y) > LobbyGround.STEP) return;
        long key = (cx + 128L) << 40 | (cz + 128L) << 24 | Math.round(h * 4) + 4096L;
        if (seen.putIfAbsent(key, true) != null || !ground.free(x, h, z)) return;
        all.add(new float[] {x, h, z, way});
        at.add(new int[] {cx, cz});
    }

    /** Is there room for a ring, whichever way it looks, on level ground and away from things, seats and fires? */
    private static boolean roomy(LobbyScene scene, LobbyGround ground, float[] p, float r) {
        for (Thing t : scene.things) if (near(p, t.x(), t.z(), 1.9f)) return false;
        for (LobbyScene.Spot s : scene.spots) if (near(p, s.x(), s.z(), 1.5f)) return false;
        for (LobbyScene.Fire f : scene.fires) if (Math.abs(f.y() - p[1]) < 1.6f && near(p, f.x(), f.z(), 1.7f)) return false;
        for (int k = 0; k < PARTS * 2; k++) {
            float d = k < PARTS ? r + .12f : r * .55f, x = p[0] + d * COS[k % PARTS], z = p[2] + d * SIN[k % PARTS], h = ground.height(x, p[1], z);
            if (Float.isNaN(h) || Math.abs(h - p[1]) > .2f || !ground.free(x, h, z)) return false;
        }
        return true;
    }

    /** Does something hang into the upper half of a ring here (a branch, a lamp), whichever way it looks? */
    private static boolean covered(LobbyGround ground, float[] p) {
        for (int up = 0; up <= 4; up++) for (int k = 0; k < PARTS; k++) {
            float flat = COS[up], high = SIN[up];              // steps of 22.5 degrees, the last one straight up
            if (ground.hit(p[0], p[1] + MIDDLE, p[2], COS[k] * flat, high, SIN[k] * flat, RING + .2f) != null) return true;
        }
        return false;
    }

    private static boolean near(float[] p, float x, float z, float r) { return (p[0] - x) * (p[0] - x) + (p[2] - z) * (p[2] - z) < r * r; }

    /** Always the spot that is furthest from the start and from every ring so far. */
    private static List<float[]> spread(LobbyScene.Spot you, LobbyGround ground, List<float[]> good) {
        float[] free = new float[good.size()];
        for (int i = 0; i < free.length; i++) free[i] = away(good.get(i), you.x(), you.y(), you.z());
        List<float[]> out = new ArrayList<>();
        while (out.size() < MOST) {
            int best = -1;
            for (int i = 0; i < free.length; i++) if (free[i] >= APART * APART && (best < 0 || free[i] > free[best] + 1e-3f)) best = i;
            if (best < 0) break;
            float[] p = good.get(best);
            free[best] = 0;
            if (covered(ground, p) || length(ground.path(you.x(), you.y(), you.z(), p[0], p[1], p[2]), p) < 0) continue;     // the walkers of the Lobby have the last word
            out.add(p);
            for (int i = 0; i < free.length; i++) free[i] = Math.min(free[i], away(good.get(i), p[0], p[1], p[2]));
        }
        return out;
    }

    private static float away(float[] p, float x, float y, float z) { return (p[0] - x) * (p[0] - x) + 2 * (p[1] - y) * (p[1] - y) + (p[2] - z) * (p[2] - z); }

    /** How long a way is; -1 = there is none, or it ends somewhere else. */
    private static float length(List<float[]> way, float[] to) {
        if (way == null || way.isEmpty()) return -1;
        float[] end = way.get(way.size() - 1);
        if (!near(to, end[0], end[2], .8f) || Math.abs(end[1] - to[1]) > .7f) return -1;
        float sum = 0;
        for (int i = 1; i < way.size(); i++) {
            float[] a = way.get(i - 1), b = way.get(i);
            sum += (float) Math.sqrt((a[0] - b[0]) * (a[0] - b[0]) + (a[1] - b[1]) * (a[1] - b[1]) + (a[2] - b[2]) * (a[2] - b[2]));
        }
        return sum;
    }

    /** Puts them in the order of the shortest round trip on foot (start, every ring once, start) and turns each along the way. */
    private static List<float[]> tour(LobbyScene.Spot you, LobbyGround ground, List<float[]> rings) {
        int n = rings.size(), sets = 1 << n;
        float[][] from = new float[n + 1][], way = new float[n + 1][n + 1];
        for (int i = 0; i < n; i++) from[i] = rings.get(i);
        from[n] = new float[] {you.x(), you.y(), you.z()};
        for (int a = 0; a <= n; a++) for (int b = 0; b < a; b++) {
            float l = length(ground.path(from[a][0], from[a][1], from[a][2], from[b][0], from[b][1], from[b][2]), from[b]);
            way[a][b] = way[b][a] = l < 0 ? 500 : Math.round(l * 16) / 16f;
        }
        float[][] best = new float[sets][n];
        int[][] before = new int[sets][n];
        for (float[] b : best) java.util.Arrays.fill(b, 1e9f);
        for (int i = 0; i < n; i++) best[1 << i][i] = way[n][i];
        for (int s = 1; s < sets; s++) for (int i = 0; i < n; i++) {
            if ((s >> i & 1) == 0 || best[s][i] > 1e8f) continue;
            for (int k = 0; k < n; k++) {
                if ((s >> k & 1) != 0) continue;
                float l = best[s][i] + way[i][k];
                if (l >= best[s | 1 << k][k]) continue;
                best[s | 1 << k][k] = l;
                before[s | 1 << k][k] = i;
            }
        }
        int last = 0, set = sets - 1;
        for (int i = 1; i < n; i++) if (best[set][i] + way[i][n] < best[set][last] + way[last][n]) last = i;
        List<float[]> out = new ArrayList<>();
        for (int i = last, k = 0; k < n; k++) {
            out.addFirst(from[i]);
            int b = before[set][i];
            set ^= 1 << i;
            i = b;
        }
        List<float[]> turned = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            float[] a = i == 0 ? from[n] : out.get(i - 1), p = out.get(i), b = i == n - 1 ? from[n] : out.get(i + 1);
            float inX = p[0] - a[0], inZ = p[2] - a[2], onX = b[0] - p[0], onZ = b[2] - p[2];
            float in = (float) Math.sqrt(inX * inX + inZ * inZ) + 1e-3f, on = (float) Math.sqrt(onX * onX + onZ * onZ) + 1e-3f;
            float dx = inX / in * 1.2f + onX / on, dz = inZ / in * 1.2f + onZ / on;      // a little more toward where one comes from, so a sharp turn still has a side
            turned.add(new float[] {p[0], p[1], p[2], Math.round(StrictMath.toDegrees(StrictMath.atan2(-dx, dz)))});
        }
        return List.copyOf(turned);
    }

    // ------------------------------------------------------------------ how they look

    private static final int PARTS = 16;
    private static final float[] COS = new float[PARTS], SIN = new float[PARTS];
    static {
        for (int i = 0; i < PARTS; i++) {
            COS[i] = (float) StrictMath.cos(i * 2 * Math.PI / PARTS);
            SIN[i] = (float) StrictMath.sin(i * 2 * Math.PI / PARTS);
        }
    }
    private static final int GOLD = picture("yellow_concrete"), WHITE = picture("white_concrete"), BLUE = picture("light_blue_concrete"), DARK = picture("red_concrete");
    /** Special light values of the Lobby's shader: glows by itself; a pale surface of which only some fine dots are there. */
    private static final int GLOWS = 0;
    private static final int[] PALE = new int[4];
    static { for (int i = 0; i < 4; i++) PALE[i] = FigureMesh.light(.85f, .25f, .3f, 210 - 20 * i); }

    private static int picture(String name) {
        for (int i = 0; i < LobbyThings.TEXTURES.length; i++) if (LobbyThings.TEXTURES[i].equals(name)) return i;
        return 0;
    }

    /**
     * Every frame, after the things of the place began their shapes ({@code out} was cleared): ring {@code next} (from 0) is bright
     * with a thin beam above it, the ones after it are fainter and fainter, the ones before it are gone. {@code next} = the number of rings: nothing.
     */
    public static void draw(LobbyFx fx, PropMesh out, List<float[]> gates, int next, double seconds, boolean reduced) {
        for (int i = Math.max(0, next); i < gates.size(); i++) {
            float[] g = gates.get(i);
            boolean now = i == next;
            float beat = now && !reduced ? .5f + .5f * (float) Math.sin(seconds * 4) : .5f;
            float spin = now && !reduced ? (float) (seconds * .8 % (2 * Math.PI)) : 0;
            ring(out, g, now ? RING + .05f * beat : RING * .94f, now ? .11f : .04f, spin, now ? -1 : Math.min(3, i - next - 1));
            if (!now) continue;
            beam(out, g, seconds, reduced);
            int colour = Features.accentBright() & 0xFFFFFF;
            fx.light(g[0], g[1] + MIDDLE, g[2], 1.7f, colour, .2f + .12f * beat);
            fx.light(g[0], g[1] + .06f, g[2], 1.1f, 0xFFD75A, .16f);
        }
    }

    /** A round hoop with a square edge. The next one is yellow and white in turn, so one sees it turn. */
    private static void ring(PropMesh out, float[] g, float r, float thick, float spin, int late) {
        boolean now = late < 0;
        double yaw = Math.toRadians(g[3]);
        float c = (float) Math.cos(yaw), s = (float) Math.sin(yaw), cs = (float) Math.cos(spin), sn = (float) Math.sin(spin), y = g[1] + MIDDLE;
        for (int k = 0; k < PARTS; k++) {
            int n = (k + 1) % PARTS, light = now ? GLOWS : PALE[late], picture = !now ? BLUE : (k & 2) == 0 ? GOLD : DARK;
            float ax = COS[k] * cs - SIN[k] * sn, ay = COS[k] * sn + SIN[k] * cs, bx = COS[n] * cs - SIN[n] * sn, by = COS[n] * sn + SIN[n] * cs;
            for (int side = 0; side < 4; side++) {
                // round the square edge: out-front, out-back, in-back, in-front
                float r0 = side < 2 ? r + thick : r - thick, r1 = side == 1 || side == 2 ? r - thick : r + thick;
                float z0 = side == 0 || side == 3 ? thick : -thick, z1 = side < 2 ? -thick : thick;
                out.quad(picture);
                put(out, g, c, s, ax * r0, y + ay * r0, z0, 0, 0, light);
                put(out, g, c, s, bx * r0, y + by * r0, z0, .4f, 0, light);
                put(out, g, c, s, bx * r1, y + by * r1, z1, .4f, .2f, light);
                put(out, g, c, s, ax * r1, y + ay * r1, z1, 0, .2f, light);
            }
        }
    }

    /** Short bright strokes that rise above the next ring: one finds it behind a tree or a house. */
    private static void beam(PropMesh out, float[] g, double seconds, boolean reduced) {
        float on = reduced ? .5f : (float) (seconds * .7 % 1), foot = g[1] + MIDDLE + RING + .35f;
        for (int k = 0; k < 6; k++) {
            float at = k + on, w = .11f * Math.min(1, Math.min(at, 6 - at) * 1.5f), y0 = foot + at * .75f, y1 = y0 + .4f;
            if (w < .004f) continue;
            for (int side = 0; side < 2; side++) {
                float dx = side == 0 ? w : 0, dz = side == 0 ? 0 : w;
                out.quad(GOLD);
                out.corner(g[0] - dx, y0, g[2] - dz, 0, 1, GLOWS);
                out.corner(g[0] + dx, y0, g[2] + dz, .1f, 1, GLOWS);
                out.corner(g[0] + dx, y1, g[2] + dz, .1f, 0, GLOWS);
                out.corner(g[0] - dx, y1, g[2] - dz, 0, 0, GLOWS);
            }
        }
    }

    private static void put(PropMesh out, float[] g, float c, float s, float x, float y, float z, float u, float v, int light) {
        out.corner(c * x - s * z + g[0], y, s * x + c * z + g[2], u, v, light);
    }
}
