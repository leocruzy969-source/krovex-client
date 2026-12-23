package com.krovex.client.lobby.place;

import com.krovex.client.lobby.LobbyMesh;
import com.krovex.client.lobby.LobbyScene;
import com.krovex.client.lobby.place.SpawnSolid.Lamp;
import com.krovex.client.lobby.place.SpawnSolid.Ray;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntConsumer;
import java.util.stream.IntStream;
import org.joml.Vector3f;

/**
 * Bakes light into the blocks of a spawn, in the same three layers as the built-in places: how much of the sky a corner sees,
 * the sun, and the lamps (all with one bounce off the blocks around). A corner shared by several quads is worked out once, so
 * there are no seams between blocks. Worker thread.
 */
public final class SpawnLight {
    private SpawnLight() {}

    private static final int RAYS = 28, LAMPS = 8;
    /** With more corners than this only half of the rays are followed. */
    private static final int MANY = 250_000;
    private static final float FAR = 36, LAMP_FAR = 14, BOUNCE = .5f;
    /** Even light over the upper half of a ball, more of it straight up (what a flat surface feels). */
    private static final float[] DOME = new float[RAYS * 3];
    static {
        for (int i = 0; i < RAYS; i++) {
            double out = Math.sqrt((i + .5) / RAYS), turn = i * Math.PI * (3 - Math.sqrt(5));
            DOME[i * 3] = (float) (out * Math.cos(turn));
            DOME[i * 3 + 1] = (float) (out * Math.sin(turn));
            DOME[i * 3 + 2] = (float) Math.sqrt(1 - out * out);
        }
    }

    /** Fills {@code mesh.light}: per corner sky, sun, fire as {@link LobbyMesh} describes them, from the scene's sun and fires. */
    public static void bake(SpawnSnap s, LobbyScene scene, LobbyMesh mesh) {
        SpawnSolid solid = new SpawnSolid(s);
        Baker b = new Baker(solid, scene);
        // equal corners (same point, same side) get the same number
        long[] keys = new long[Math.max(64, Integer.highestOneBit(Math.max(1, mesh.quads) * 4 - 1) * 4)];
        int[] numbers = new int[keys.length], of = new int[mesh.quads * 4];
        float[] points = new float[Math.max(16, mesh.quads) * 9];
        int n = 0;
        for (int q = 0; q < mesh.quads; q++) {
            float[] c = mesh.corners;
            int at = q * 20;
            float ax = c[at + 5] - c[at], ay = c[at + 6] - c[at + 1], az = c[at + 7] - c[at + 2], bx = c[at + 10] - c[at], by = c[at + 11] - c[at + 1], bz = c[at + 12] - c[at + 2];
            float nx = ay * bz - az * by, ny = az * bx - ax * bz, nz = ax * by - ay * bx, l = Math.max(1e-9f, (float) Math.sqrt(nx * nx + ny * ny + nz * nz));
            int kx = Math.round(nx / l * 4), ky = Math.round(ny / l * 4), kz = Math.round(nz / l * 4);
            float mx = 0, my = 0, mz = 0;
            for (int k = 0; k < 4; k++) { mx += c[at + k * 5] / 4; my += c[at + k * 5 + 1] / 4; mz += c[at + k * 5 + 2] / 4; }
            // both sides of a plant are equally bright: it lets light through
            boolean plant = mesh.surface[q] == LobbyMesh.SWAY && !mesh.textures[mesh.texture[q]].contains("leaves") || Math.abs(kx) + Math.abs(ky) + Math.abs(kz) != 4 && ky == 0;
            if (plant) kx = ky = kz = 0;
            for (int k = 0; k < 4; k++) {
                float x = c[at + k * 5] + s.originX(), y = c[at + k * 5 + 1] + s.originY(), z = c[at + k * 5 + 2] + s.originZ();
                if (plant) { x = (float) Math.floor(mx) + .5f + s.originX(); z = (float) Math.floor(mz) + .5f + s.originZ(); }
                long key = ((((long) (Math.round(x * 32) & 0x1FFF) << 13 | Math.round(y * 32) & 0x1FFF) << 13 | Math.round(z * 32) & 0x1FFF) << 12 | (kx + 4) << 8 | (ky + 4) << 4 | kz + 4) + 1;
                int slot = (int) (key * 0x9E3779B97F4A7C15L >>> 40) & keys.length - 1;
                while (keys[slot] != 0 && keys[slot] != key) slot = slot + 1 & keys.length - 1;
                if (keys[slot] == 0) {
                    keys[slot] = key;
                    numbers[slot] = n;
                    float len = Math.max(1, (float) Math.sqrt(kx * kx + ky * ky + kz * kz));
                    float[] p = {x, y, z, kx / len, ky / len, kz / len, mx + s.originX(), my + s.originY(), mz + s.originZ()};
                    if (n * 9 == points.length) points = Arrays.copyOf(points, points.length * 2);
                    System.arraycopy(p, 0, points, n++ * 9, 9);
                }
                of[q * 4 + k] = numbers[slot];
            }
        }
        byte[] light = new byte[n * 3];
        int part = 2048, all = n;
        float[] from = points;
        spread((n + part - 1) / part, i -> b.corners(from, light, all > MANY ? 2 : 1, i * part, Math.min(all, (i + 1) * part)));
        for (int i = 0; i < of.length; i++) System.arraycopy(light, of[i] * 3, mesh.light, i * 3, 3);
    }

    /** On the threads of {@link SpawnPlace#build}. */
    private static void spread(int parts, IntConsumer work) { IntStream.range(0, parts).parallel().forEach(work); }

    /** How much sky (0) and sun (1) reach a person's middle at this scene point, for a sun straight above. */
    public static float[] reach(SpawnSnap s, float x, float y, float z) { return reach(new SpawnSolid(s), new Vector3f(0, 1, 0), x, y, z); }

    /** The same for the sun of a scene: for the spots. */
    static float[] reach(SpawnSolid solid, Vector3f sun, float x, float y, float z) {
        SpawnSnap s = solid.s;
        Ray r = new Ray();
        float px = x + s.originX(), pz = z + s.originZ(), sky = 0, lit = 0;
        for (int i = 0; i < RAYS; i++) sky += solid.arrive(r, px, y + s.originY() + 1.1f, pz, DOME[i * 3], DOME[i * 3 + 2], DOME[i * 3 + 1], FAR) / RAYS;
        for (int i = 0; i < 5; i++) lit += solid.arrive(r, px, y + s.originY() + .3f + i * .35f, pz, sun.x, sun.y, sun.z, 200) / 5;
        // the blocks around give some of it back
        return new float[] {Math.min(1, sky + (1 - sky) * .25f * sky), lit};
    }

    /**
     * How closed the place around you is (0 = outside, 1 = under a roof), and how much brighter its lamps shine here than in the
     * game, where the eye gets used to a dark hall: {closed, gain}.
     */
    static float[] indoors(SpawnSolid solid, List<float[]> lamps, float x, float y, float z) {
        SpawnSnap s = solid.s;
        Ray r = new Ray();
        float sky = 0, warm = 0;
        int n = 0;
        for (int i = 0; i < 9; i++) {
            double a = i * Math.PI / 4;
            float px = x + s.originX() + (i == 8 ? 0 : 4 * (float) Math.cos(a)), py = y + s.originY() + 1, pz = z + s.originZ() + (i == 8 ? 0 : 4 * (float) Math.sin(a));
            if (!solid.open(px, py, pz)) continue;
            n++;
            for (int k = 0; k < RAYS; k++) sky += solid.arrive(r, px, py, pz, DOME[k * 3], DOME[k * 3 + 2], DOME[k * 3 + 1], FAR) / RAYS;
            for (float[] l : lamps) {
                float dx = l[0] - px, dy = l[1] - py, dz = l[2] - pz, d2 = dx * dx + dy * dy + dz * dz;
                if (d2 > LAMP_FAR * LAMP_FAR || dy <= 0) continue;
                float d = (float) Math.sqrt(d2) + 1e-3f, k = l[3] * 2.2f / (1 + .55f * d2) * (.25f + .75f * dy / d);
                if (k > .004f) warm += k * solid.through(r, px, py, pz, dx / d, dy / d, dz / d, d, (int) l[5]);
            }
        }
        float closed = Math.clamp(1.25f - 2.5f * sky / Math.max(1, n), 0f, 1f);
        return new float[] {closed, 1 + closed * (Math.clamp(.45f / Math.max(.01f, warm / Math.max(1, n)), 1f, 3f) - 1)};
    }

    private static final class Baker {
        final SpawnSolid solid;
        final SpawnSnap s;
        final Vector3f sun;
        /** How much sun reaches the middle of every cell: for what the blocks give back. */
        final float[] sunny;
        /** Where the lamps are (cells), how strong, and in which cell; sorted into cubes of 8 blocks. */
        final float[] lamps;
        final int[] lampCell;
        final int[][] near;
        final int nx, ny, nz;
        final float closed;

        Baker(SpawnSolid solid, LobbyScene scene) {
            this.solid = solid;
            s = solid.s;
            sun = scene.sun;
            sunny = sunny();
            List<float[]> all = lamps(solid);
            float[] in = indoors(solid, all, scene.you.x(), scene.you.y(), scene.you.z());
            closed = in[0];
            for (float[] l : all) l[3] *= in[1];
            // a lamp of the scene that no block gives (the lantern next to you)
            for (LobbyScene.Fire f : scene.fires) {
                float x = f.x() + s.originX(), y = f.y() + s.originY(), z = f.z() + s.originZ();
                if (all.stream().noneMatch(l -> Math.abs(l[0] - x) + Math.abs(l[1] - y) + Math.abs(l[2] - z) < 2.5f)) all.add(new float[] {x, y, z, f.strength(), 0, -1});
            }
            lamps = new float[all.size() * 5];
            lampCell = new int[all.size()];
            nx = s.sizeX / 8 + 1;
            ny = s.sizeY / 8 + 1;
            nz = s.sizeZ / 8 + 1;
            List<List<Integer>> cubes = new ArrayList<>();
            for (int i = 0; i < nx * ny * nz; i++) cubes.add(new ArrayList<>());
            for (int i = 0; i < all.size(); i++) {
                float[] l = all.get(i);
                System.arraycopy(l, 0, lamps, i * 5, 5);
                lampCell[i] = (int) l[5];
                int cx = (int) l[0] / 8, cy = (int) l[1] / 8, cz = (int) l[2] / 8;
                for (int y = cy - 2; y <= cy + 2; y++) for (int z = cz - 2; z <= cz + 2; z++) for (int x = cx - 2; x <= cx + 2; x++) {
                    if (x < 0 || y < 0 || z < 0 || x >= nx || y >= ny || z >= nz) continue;
                    float dx = Math.max(0, Math.abs(x * 8 + 4 - l[0]) - 4), dy = Math.max(0, Math.abs(y * 8 + 4 - l[1]) - 4), dz = Math.max(0, Math.abs(z * 8 + 4 - l[2]) - 4);
                    if (dx * dx + dy * dy + dz * dz < LAMP_FAR * LAMP_FAR) cubes.get((y * nz + z) * nx + x).add(i);
                }
            }
            near = cubes.stream().map(l -> l.stream().mapToInt(Integer::intValue).toArray()).toArray(int[][]::new);
        }

        /** From the top down: a cell gets the sun of the point above it the light comes from. */
        private float[] sunny() {
            float[] out = new float[s.blocks.length];
            int layer = s.sizeX * s.sizeZ;
            float up = Math.max(.25f, sun.y), sx = sun.x / up, sz = sun.z / up;
            for (int y = s.sizeY - 1; y >= 0; y--) for (int z = 0; z < s.sizeZ; z++) for (int x = 0; x < s.sizeX; x++) {
                int i = y * layer + z * s.sizeX + x;
                if (y == s.sizeY - 1) { out[i] = solid.outside(i); continue; }
                float px = x + sx, pz = z + sz;
                int x0 = (int) Math.floor(px), z0 = (int) Math.floor(pz);
                float kx = px - x0, kz = pz - z0;
                out[i] = (from(out, x0, y + 1, z0) * (1 - kx) + from(out, x0 + 1, y + 1, z0) * kx) * (1 - kz) + (from(out, x0, y + 1, z0 + 1) * (1 - kx) + from(out, x0 + 1, y + 1, z0 + 1) * kx) * kz;
            }
            return out;
        }

        private float from(float[] sunny, int x, int y, int z) {
            if (x < 0 || z < 0 || x >= s.sizeX || z >= s.sizeZ) return solid.outside(s.at(Math.clamp(x, 0, s.sizeX - 1), y, Math.clamp(z, 0, s.sizeZ - 1)));
            int i = s.at(x, y, z);
            return switch (solid.meets[i]) {
                case SpawnSolid.FULL -> 0;
                case SpawnSolid.BOXES -> .5f * sunny[i];
                case SpawnSolid.VEIL -> solid.pass[s.blocks[i]] * sunny[i];
                default -> sunny[i];
            };
        }

        void corners(float[] p, byte[] out, int step, int from, int to) {
            Ray r = new Ray();
            float[] at = new float[12], best = new float[LAMPS];
            int[] which = new int[LAMPS];
            for (int i = from; i < to; i++) corner(p, i * 9, out, i * 3, step, r, at, best, which);
        }

        private void corner(float[] p, int c, byte[] out, int o, int step, Ray r, float[] at, float[] best, int[] which) {
            float x = p[c], y = p[c + 1], z = p[c + 2], nx = p[c + 3], ny = p[c + 4], nz = p[c + 5];
            boolean plant = nx == 0 && ny == 0 && nz == 0;
            if (plant) ny = 1;
            // two directions along the surface
            float ax, ay, az;
            if (Math.abs(ny) > .9f) { ax = 1; ay = 0; az = 0; } else { ax = nz; ay = 0; az = -nx; }
            float l = (float) Math.sqrt(ax * ax + az * az);
            ax /= l;
            az /= l;
            float bx = ny * az - nz * ay, by = nz * ax - nx * az, bz = nx * ay - ny * ax;
            // the light of a corner is what the four squares around it get; those inside a block do not count
            int n = 0;
            if (plant) { at[0] = x; at[1] = y + .12f; at[2] = z; n = 1; }
            else for (int k = 0; k < 4; k++) {
                float u = (k & 1) == 0 ? -.3f : .3f, v = k < 2 ? -.3f : .3f;
                n = point(at, n, x + nx * .04f + ax * u + bx * v, y + ny * .04f + ay * u + by * v, z + nz * .04f + az * u + bz * v);
            }
            if (n == 0) n = point(at, n, x + nx * .04f + (p[c + 6] - x) * .3f, y + ny * .04f + (p[c + 7] - y) * .3f, z + nz * .04f + (p[c + 8] - z) * .3f);
            if (n == 0) { out[o] = out[o + 1] = out[o + 2] = 0; return; }

            float sky = 0, give = 0, room = 0;
            for (int i = 0; i < RAYS; i += step) {
                float u = DOME[i * 3], v = DOME[i * 3 + 1], w = DOME[i * 3 + 2], dx = ax * u + bx * v + nx * w, dy = ay * u + by * v + ny * w, dz = az * u + bz * v + nz * w;
                int k = i / step % n * 3;
                float open = solid.arrive(r, at[k], at[k + 1], at[k + 2], dx, dy, dz, FAR);
                sky += open;
                room += r.hit ? Math.min(1, r.at / 6) : 1;
                if (!r.hit) continue;
                // one bounce: the light on the block it met
                int cell = s.at(r.x, r.y, r.z);
                float face = r.side == 0 ? (dx > 0 ? -sun.x : sun.x) : r.side == 1 ? (dy > 0 ? -sun.y : sun.y) : dz > 0 ? -sun.z : sun.z;
                float there = solid.sky(cell) / 15f;
                sky += BOUNCE * there * there * (r.side == 1 && dy < 0 ? .95f : .6f);
                if (face > 0) give += BOUNCE * face * sunny[cell];
            }
            int rays = RAYS / step;
            sky /= rays;
            give /= rays;

            float face = plant ? .72f : nx * sun.x + ny * sun.y + nz * sun.z, lit = 0;
            if (face > 0) for (int k = 0; k < 4; k += step) {
                int a = k % n * 3;
                // the sun is a small disc: soft edges
                float jx = sun.x + ((k & 1) == 0 ? .012f : -.012f), jz = sun.z + (k < 2 ? .012f : -.012f), jl = (float) Math.sqrt(jx * jx + sun.y * sun.y + jz * jz);
                lit += solid.arrive(r, at[a], at[a + 1], at[a + 2], jx / jl, sun.y / jl, jz / jl, 200) * step / 4;
            }

            float warm = 0, white = 0;
            Arrays.fill(best, 0);
            int cx = Math.clamp((int) x / 8, 0, this.nx - 1), cy = Math.clamp((int) y / 8, 0, this.ny - 1), cz = Math.clamp((int) z / 8, 0, this.nz - 1);
            for (int i : near[(cy * this.nz + cz) * this.nx + cx]) {
                float k = power(i, x, y, z, nx, ny, nz, plant);
                if (k <= Math.max(.006f, best[LAMPS - 1])) continue;
                int j = LAMPS - 1;
                while (j > 0 && best[j - 1] < k) { best[j] = best[j - 1]; which[j] = which[j - 1]; j--; }
                best[j] = k;
                which[j] = i;
            }
            for (int j = 0; j < LAMPS && best[j] > 0; j++) {
                int lamp = which[j] * 5, tries = best[j] > .08f ? n : 1;
                float seen = 0;
                for (int k = 0; k < tries; k++) {
                    int a = (tries == 1 ? j % n : k) * 3;
                    float dx = lamps[lamp] - at[a], dy = lamps[lamp + 1] - at[a + 1], dz = lamps[lamp + 2] - at[a + 2], len = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
                    seen += len < .1f ? 1 : solid.through(r, at[a], at[a + 1], at[a + 2], dx / len, dy / len, dz / len, len, lampCell[which[j]]) / tries;
                }
                float cool = lamps[lamp + 4];
                warm += best[j] * seen * (1 - .55f * cool);
                white += best[j] * seen * .55f * cool;
            }
            // what the lamps give around corners: the light the game itself worked out for the cells here
            float soft = 0;
            for (int k = 0; k < n; k++) {
                int fx = (int) at[k * 3], fy = (int) at[k * 3 + 1], fz = (int) at[k * 3 + 2];
                if (at[k * 3] < 0 || at[k * 3 + 1] < 0 || at[k * 3 + 2] < 0 || !s.inside(fx, fy, fz)) continue;
                float b = (s.light[s.at(fx, fy, fz)] & 15) / 15f;
                soft += b * b * b * .22f / n;
            }
            out[o] = root(sky + .6f * closed * room / rays + .5f * white + .3f * soft, 1);
            out[o + 1] = root(lit * Math.max(0, face) + give, 1);
            out[o + 2] = root(warm + soft, 2);
        }

        private int point(float[] at, int n, float x, float y, float z) {
            if (!solid.open(x, y, z)) return n;
            at[n * 3] = x;
            at[n * 3 + 1] = y;
            at[n * 3 + 2] = z;
            return n + 1;
        }

        /** What a lamp gives to a surface when nothing is in between: the falloff of {@link LobbyScene#light}, ending softly at its reach. */
        private float power(int i, float x, float y, float z, float nx, float ny, float nz, boolean plant) {
            float dx = lamps[i * 5] - x, dy = lamps[i * 5 + 1] - y, dz = lamps[i * 5 + 2] - z, d2 = dx * dx + dy * dy + dz * dz;
            if (d2 >= LAMP_FAR * LAMP_FAR) return 0;
            float end = 1 - d2 / (LAMP_FAR * LAMP_FAR), face = plant ? .6f : Math.max(0, (dx * nx + dy * ny + dz * nz) / ((float) Math.sqrt(d2) + 1e-3f));
            return lamps[i * 5 + 3] * 2.2f / (1 + .55f * d2) * face * end * end;
        }

        private static byte root(float v, float most) { return (byte) Math.round(255 * Math.sqrt(Math.clamp(v / most, 0f, 1f))); }
    }

    /**
     * The lamps of a spawn: {x, y, z in cells, strength, 1 = cool light, cell}. Where many stand together (a lake of lava, a wall
     * of glowstone) one stands for its neighbours, so there are at most about 1500.
     */
    static List<float[]> lamps(SpawnSolid solid) {
        SpawnSnap s = solid.s;
        boolean[] any = new boolean[s.palette.length];
        for (int i = 0; i < any.length; i++) any[i] = solid.lamps[i] != null;
        List<int[]> cells = new ArrayList<>();
        for (int y = 0, i = 0; y < s.sizeY; y++) for (int z = 0; z < s.sizeZ; z++) for (int x = 0; x < s.sizeX; x++, i++) {
            if (any[s.blocks[i]] && shows(solid, x, y, z)) cells.add(new int[] {x, y, z, i});
        }
        for (int size = 1; ; size++) {
            Map<Integer, float[]> found = new LinkedHashMap<>();
            for (int[] c : cells) {
                Lamp l = solid.lamps[s.blocks[c[3]]];
                float w = l.strength();
                float[] f = found.computeIfAbsent((c[1] / size * 1024 + c[2] / size) * 1024 + c[0] / size, k -> new float[5]);
                f[0] += w;
                f[1] += l.cool() ? w : 0;
                if (w > f[3]) { f[2] = c[3]; f[3] = w; f[4] = l.y(); }
            }
            if (found.size() > 1500) continue;
            List<float[]> out = new ArrayList<>();
            for (float[] f : found.values()) {
                int i = (int) f[2];                         // it shines from its strongest block, a point that is surely free
                out.add(new float[] {i % s.sizeX + .5f, i / (s.sizeX * s.sizeZ) + f[4], i / s.sizeX % s.sizeZ + .5f, f[3] * (float) Math.min(2.4, Math.sqrt(f[0] / f[3])), Math.round(f[1] / f[0]), i});
            }
            return out;
        }
    }

    private static boolean shows(SpawnSolid solid, int x, int y, int z) {
        SpawnSnap s = solid.s;
        for (int d = 0; d < 6; d++) {
            int nx = x + (d == 0 ? 1 : d == 1 ? -1 : 0), ny = y + (d == 2 ? 1 : d == 3 ? -1 : 0), nz = z + (d == 4 ? 1 : d == 5 ? -1 : 0);
            if (!s.inside(nx, ny, nz)) continue;
            int i = s.at(nx, ny, nz);
            // of a lake only the top gives light
            if (solid.meets[i] != SpawnSolid.FULL && s.blocks[i] != s.blocks[s.at(x, y, z)] && !(solid.liquid[s.blocks[s.at(x, y, z)]] && d != 2)) return true;
        }
        return false;
    }
}
