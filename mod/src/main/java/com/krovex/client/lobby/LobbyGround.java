package com.krovex.client.lobby;

import com.krovex.client.lobby.things.Thing;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Where one can walk in a place, made from its blocks when it is loaded (loader thread); afterwards it never changes and is
 * read on the render thread. Scene blocks, y up.
 *
 * <p>Blocks become columns a quarter of a block wide: what is solid in them, and on which tops one can stand. The mesh of a
 * built-in place has no faces that its cameras never see, so every face also counts for the part of the block behind it.
 * Plants are no obstacle, water is no ground. On top of that lies a net of points half a block apart, only those one can get
 * to from the start; paths run along it.
 *
 * <p>The invisible floors of a place ({@link LobbyScene#floors}) are tops like all others, but nothing solid: one stands and
 * walks on them, and the camera and the eye go through.
 */
public final class LobbyGround {
    /** How high one steps up without a jump, and the most one gets up (with a jump) or down. */
    public static final float STEP = .6f, HOP = 1.1f;
    /** Half as wide as a person, and how tall they are. */
    static final float BODY = .28f, TALL = 1.8f;
    /** Nothing further than this from your place is walked on, in blocks. */
    private static final int REACH = 40;
    private static final int FINE = 4, UNIT = 64, SIDE = REACH * 2 * FINE, BLOCKS = REACH * 2;
    private static final int NET = REACH * 4 + 1, STEPS = 8;
    private static final int[] STEP_X = {1, -1, 0, 0, 1, 1, -1, -1}, STEP_Z = {0, 0, 1, -1, 1, -1, 1, -1};
    /** What the quad list knows of each quad: the axis it faces, or that it is slanted; a plant is in no list. */
    private static final byte SLANTED = 3;
    /** Numbers kept of a quad: straight ones its plane, then the lowest and highest of the other two axes; slanted ones their corners. */
    private static final int FLAT = 5, CORNERS = 12;
    /** The light of an invisible floor among the tops until it is worked out: sun without any sky, which no real top has. */
    private static final int UNSEEN = 255;

    /** The corner of everything here: whole blocks. */
    private final int west, north;
    /** Per column (z * SIDE + x) where its solid parts start; each is bottom, top in 1/64 block, lowest first. */
    private final int[] solidAt;
    private final short[] solid;
    /** Per column the tops one can stand on, lowest first, with the sky and the sun that reach them (stored like the mesh). */
    private final int[] floorAt;
    private final short[] floor;
    private final byte[] floorSky, floorSun;
    /** Which of these tops nobody sees (null when the place has none), and the invisible floors themselves (for the click on them). */
    private final boolean[] floorUnseen;
    private final List<float[]> unseen;
    /** Per block column (z * BLOCKS + x) the quads in it, for rays: where its numbers are in {@link #faces} * 8 + 4 when it looks along its axis (and not against it) + its axis. */
    private final int[] quadAt, quadList;
    private final float[] faces;
    /** All quads of the mesh and what they face; only while this is made. */
    private float[] corners;
    private byte[] axis;
    /** The sun on a flat floor, to get back how much of it arrives. */
    private final float flatSun;

    /** The net: per point its place and height, its eight neighbours (-1 = none), the next one above the same spot. */
    private int points;
    private final int[] first = new int[NET * NET];
    private short[] pointX, pointZ;
    private float[] pointY;
    private int[] next, near;

    public static LobbyGround of(LobbyScene scene, LobbyMesh mesh) { return new LobbyGround(scene, mesh); }

    // ------------------------------------------------------------------ from quads to columns

    private LobbyGround(LobbyScene scene, LobbyMesh m) {
        west = (int) Math.floor(scene.you.x()) - REACH;
        north = (int) Math.floor(scene.you.z()) - REACH;
        corners = m.corners;
        axis = new byte[m.quads];
        flatSun = Math.max(.2f, scene.sun.y);
        unseen = scene.floors;
        Columns spans = new Columns(), tops = new Columns(), water = new Columns();
        int[] count = new int[BLOCKS * BLOCKS + 1];
        // twice the same: first how much there is, then the numbers
        for (int round = 0; round < 2; round++) {
            for (int q = 0; q < m.quads; q++) quad(m, q, spans, tops, water, count, round == 1);
            for (Thing t : scene.things) if (stands(scene, t)) thing(t, spans);
            for (float[] f : unseen) if (Math.abs(f[4]) < 500) cells(f[0] - west, f[2] - west, f[1] - north, f[3] - north, .12f, tops, Math.round(f[4] * UNIT) << 16 | UNSEEN);
            if (round == 0) { spans.ready(); tops.ready(); water.ready(); }
        }
        // rays: every quad in each block column it touches
        int[] at = new int[count.length];
        for (int i = 1; i < count.length; i++) at[i] = at[i - 1] + count[i - 1];
        quadAt = at.clone();
        quadList = new int[at[count.length - 1]];
        int room = 0;
        for (byte a : axis) room += a < 0 ? 0 : a == SLANTED ? CORNERS : FLAT;
        faces = new float[room];
        room = 0;
        for (int q = 0; q < m.quads; q++) if (axis[q] >= 0) {
            int o = q * 20, face = face(o, axis[q], room);
            room += axis[q] == SLANTED ? CORNERS : FLAT;
            int x0 = block(min(o, 0) - west), x1 = block(max(o, 0) - west), z0 = block(min(o, 2) - north), z1 = block(max(o, 2) - north);
            for (int z = Math.max(0, z0); z <= Math.min(BLOCKS - 1, z1); z++) for (int x = Math.max(0, x0); x <= Math.min(BLOCKS - 1, x1); x++)
                quadList[at[z * BLOCKS + x]++] = face;
        }
        axis = null;

        solidAt = new int[SIDE * SIDE + 1];
        solid = merged(spans);
        floorAt = new int[SIDE * SIDE + 1];
        int[] kept = floors(tops, water);
        floor = new short[kept.length];
        floorSky = new byte[kept.length];
        floorSun = new byte[kept.length];
        for (int i = 0; i < kept.length; i++) {
            floor[i] = (short) (tops.what[kept[i]] >> 16);
            floorSky[i] = (byte) (tops.what[kept[i]] >> 8);
            floorSun[i] = (byte) tops.what[kept[i]];
        }
        floorUnseen = unseen.isEmpty() ? null : new boolean[kept.length];
        if (floorUnseen != null) for (int i = 0; i < kept.length; i++) floorUnseen[i] = (tops.what[kept[i]] & 0xFFFF) == UNSEEN;
        corners = null;
        if (!unseen.isEmpty()) shine(scene);
        net(scene.you);
    }

    /** Keeps what rays need of the quad at {@code o}, from {@code at} on; returns its entry for {@link #quadList}. */
    private int face(int o, int a, int at) {
        if (a == SLANTED) {
            for (int k = 0; k < 4; k++) System.arraycopy(corners, o + k * 5, faces, at + k * 3, 3);
            return at * 8 + SLANTED;
        }
        int b = a == 0 ? 1 : 0, c = a == 2 ? 1 : 2;
        faces[at] = corners[o + a];
        faces[at + 1] = min(o, b);
        faces[at + 2] = max(o, b);
        faces[at + 3] = min(o, c);
        faces[at + 4] = max(o, c);
        // the part of its normal along its axis: across its two diagonals
        int u = a == 0 ? 1 : a == 1 ? 2 : 0, v = 3 - a - u;
        float along = (corners[o + 10 + u] - corners[o + u]) * (corners[o + 15 + v] - corners[o + 5 + v]) - (corners[o + 10 + v] - corners[o + v]) * (corners[o + 15 + u] - corners[o + 5 + u]);
        return at * 8 + (along > 0 ? 4 : 0) + a;
    }

    /** Light for the invisible floors, once per block: the open sky and the sun, less of the sky under a roof, no sun in the shadow of something. */
    private void shine(LobbyScene scene) {
        for (int z = 0; z < BLOCKS; z++) for (int x = 0; x < BLOCKS; x++) {
            int was = Integer.MIN_VALUE;
            byte sky = 0, sun = 0;
            for (int c = 0; c < FINE * FINE; c++) {
                int i = (z * FINE + c / FINE) * SIDE + x * FINE + c % FINE;
                for (int k = floorAt[i]; k < floorAt[i + 1]; k++) {
                    if (!floorUnseen[k]) continue;
                    if (floor[k] != was) {
                        was = floor[k];
                        float px = west + x + .5f, py = was / (float) UNIT + 1, pz = north + z + .5f;
                        sky = stored(ray(px, py, pz, 0, 1, 0, 60, false) < 60 ? .55f : .96f);
                        sun = stored(ray(px, py, pz, scene.sun.x, scene.sun.y, scene.sun.z, 60, false) < 60 ? 0 : flatSun);
                    }
                    floorSky[k] = sky;
                    floorSun[k] = sun;
                }
            }
        }
    }

    /** Light 0..1 the way the mesh stores it (its square root). */
    private static byte stored(float v) { return (byte) Math.min(255, Math.round(Math.sqrt(v) * 255)); }

    /** Is this thing set down in the place, and not made of its blocks (those are solid already) or your pet? */
    private static boolean stands(LobbyScene scene, Thing t) {
        return switch (t.kind()) {
            case PET -> false;
            case LAMP, SEAT, CAMPFIRE -> LobbyPlaces.server(scene.key);
            default -> true;
        };
    }

    /** Nobody walks through a thing, or lands on it: its turned box is solid up to where no jump reaches. */
    private static final float NO_JUMP = 1.35f;

    private void thing(Thing t, Columns to) {
        double a = Math.toRadians(t.yaw());
        float c = (float) Math.cos(a), n = (float) Math.sin(a), r = (float) Math.hypot(t.w(), t.d()) / 2, x = t.x() - west, z = t.z() - north;
        for (int j = Math.max(0, cell(z - r)); j <= Math.min(SIDE - 1, cell(z + r)); j++) for (int i = Math.max(0, cell(x - r)); i <= Math.min(SIDE - 1, cell(x + r)); i++) {
            float dx = (i + .5f) / FINE - x, dz = (j + .5f) / FINE - z;
            if (Math.abs(dx * c + dz * n) <= t.w() / 2 && Math.abs(dz * c - dx * n) <= t.d() / 2 + .06f) to.add(j * SIDE + i, span(t.y(), t.y() + Math.max(t.h(), NO_JUMP)));
        }
    }

    /** Numbers per column, in one array: counted first, then written. */
    private static final class Columns {
        final int[] at = new int[SIDE * SIDE + 1];
        int[] end, what;

        void ready() {
            int sum = 0;
            for (int i = 0; i < at.length; i++) { int n = at[i]; at[i] = sum; sum += n; }
            end = at.clone();
            what = new int[sum];
        }

        void add(int column, int v) {
            if (what == null) at[column]++;
            else what[end[column]++] = v;
        }
    }

    private float min(int o, int i) { return Math.min(Math.min(corners[o + i], corners[o + 5 + i]), Math.min(corners[o + 10 + i], corners[o + 15 + i])); }
    private float max(int o, int i) { return Math.max(Math.max(corners[o + i], corners[o + 5 + i]), Math.max(corners[o + 10 + i], corners[o + 15 + i])); }
    private static int block(float v) { return (int) Math.floor(v); }

    /** Things that lie on the ground or on water and never stop anybody. */
    private static boolean loose(String name) {
        return name.endsWith("lily_pad") || name.contains("petals") || name.contains("leaf_litter") || name.contains("wildflowers") || name.endsWith("cobweb")
                || name.contains("vine") || name.contains("fire_") && !name.contains("log") || name.endsWith("campfire_fire") || name.contains("rail") || name.contains("tripwire") || name.contains("redstone_dust");
    }

    private void quad(LobbyMesh m, int q, Columns spans, Columns tops, Columns water, int[] count, boolean write) {
        int o = q * 20;
        float x0 = min(o, 0) - west, x1 = max(o, 0) - west, z0 = min(o, 2) - north, z1 = max(o, 2) - north, y0 = min(o, 1), y1 = max(o, 1);
        if (!write) axis[q] = -1;
        if (x1 < 0 || z1 < 0 || x0 > BLOCKS || z0 > BLOCKS || y0 < -500 || y1 > 500) return;
        String name = m.textures[m.texture[q]];
        int kind = m.surface[q];
        boolean flatX = x1 - x0 < .004f, flatY = y1 - y0 < .004f, flatZ = z1 - z0 < .004f, slanted = !flatX && !flatY && !flatZ, leaves = name.contains("leaves");
        if (kind == LobbyMesh.SWAY && !leaves && (slanted || !flatY)) return;    // grass and flowers
        // which way it looks: across its two diagonals
        float ax = corners[o + 10] - corners[o], ay = corners[o + 11] - corners[o + 1], az = corners[o + 12] - corners[o + 2];
        float bx = corners[o + 15] - corners[o + 5], by = corners[o + 16] - corners[o + 6], bz = corners[o + 17] - corners[o + 7];
        float nx = ay * bz - az * by, ny = az * bx - ax * bz, nz = ax * by - ay * bx;
        if (slanted && Math.abs(ny) < 1e-3f && Math.abs(Math.abs(nx) - Math.abs(nz)) < 1e-3f) return;     // crossed planes: a plant, a flame, a chain
        if (loose(name)) return;
        if (!write) {
            axis[q] = slanted ? SLANTED : (byte) (flatX ? 0 : flatY ? 1 : 2);
            for (int z = Math.max(0, block(z0)); z <= Math.min(BLOCKS - 1, block(z1)); z++) for (int x = Math.max(0, block(x0)); x <= Math.min(BLOCKS - 1, block(x1)); x++)
                count[z * BLOCKS + x]++;
        }
        if (kind == LobbyMesh.WATER || name.contains("lava")) {
            if (flatY || slanted) cells(x0, x1, z0, z1, .12f, water, Math.round(y1 * UNIT));
        } else if (slanted) {
            slab(o, spans);
        } else if (flatY && ny > 0) {
            // the block below a top is solid down to the next whole number
            cells(x0, x1, z0, z1, .06f, spans, span((float) Math.ceil(y1 - .002f) - 1, y1));
            top(m, q, x0, x1, z0, z1, y1, tops);
        } else if (flatY) {
            cells(x0, x1, z0, z1, .06f, spans, span(y0, y0 + .1f));
        } else {
            // the first quarter of a block behind a side
            float in = (flatX ? nx : nz) > 0 ? -.2f : .2f, c = flatX ? x0 : z0, a = Math.min(c, c + in), b = Math.max(c, c + in);
            if (flatX) cells(a, b, z0, z1, .06f, spans, span(y0, y1));
            else cells(x0, x1, a, b, .06f, spans, span(y0, y1));
        }
    }

    /** Bottom and top in one number that sorts by the bottom. */
    private static int span(float lo, float hi) { return Math.round(lo * UNIT) << 16 | Math.round(hi * UNIT) & 0xFFFF; }

    /** Adds v to every column the rectangle covers by at least {@code least} blocks on both axes. */
    private static void cells(float x0, float x1, float z0, float z1, float least, Columns to, int v) {
        int ax = Math.max(0, block(x0 * FINE)), bx = Math.min(SIDE - 1, block(x1 * FINE)), az = Math.max(0, block(z0 * FINE)), bz = Math.min(SIDE - 1, block(z1 * FINE));
        for (int z = az; z <= bz; z++) {
            if (Math.min(z1, (z + 1f) / FINE) - Math.max(z0, z / (float) FINE) < least) continue;
            for (int x = ax; x <= bx; x++)
                if (Math.min(x1, (x + 1f) / FINE) - Math.max(x0, x / (float) FINE) >= least) to.add(z * SIDE + x, v);
        }
    }

    /** A slanted quad (the side of a tent): points on it, close enough for every column it crosses. */
    private void slab(int o, Columns to) {
        float ax = corners[o + 5] - corners[o], ay = corners[o + 6] - corners[o + 1], az = corners[o + 7] - corners[o + 2];
        float bx = corners[o + 15] - corners[o], by = corners[o + 16] - corners[o + 1], bz = corners[o + 17] - corners[o + 2];
        int na = Math.clamp((int) Math.ceil(Math.hypot(Math.hypot(ax, az), ay) * 8), 1, 64), nb = Math.clamp((int) Math.ceil(Math.hypot(Math.hypot(bx, bz), by) * 8), 1, 64);
        for (int i = 0; i < na; i++) for (int j = 0; j < nb; j++) {
            float a = (i + .5f) / na, b = (j + .5f) / nb, y = corners[o + 1] + ay * a + by * b;
            int x = block((corners[o] - west + ax * a + bx * b) * FINE), z = block((corners[o + 2] - north + az * a + bz * b) * FINE);
            if (x >= 0 && z >= 0 && x < SIDE && z < SIDE) to.add(z * SIDE + x, span(y - .12f, y + .12f));
        }
    }

    /** A top with its light: height, sky, sun in one number that sorts by the height. */
    private void top(LobbyMesh m, int q, float x0, float x1, float z0, float z1, float y, Columns to) {
        int ax = Math.max(0, block(x0 * FINE)), bx = Math.min(SIDE - 1, block(x1 * FINE)), az = Math.max(0, block(z0 * FINE)), bz = Math.min(SIDE - 1, block(z1 * FINE));
        float w = Math.max(.01f, x1 - x0), d = Math.max(.01f, z1 - z0);
        for (int z = az; z <= bz; z++) for (int x = ax; x <= bx; x++) {
            if (Math.min(x1, (x + 1f) / FINE) - Math.max(x0, x / (float) FINE) < .12f || Math.min(z1, (z + 1f) / FINE) - Math.max(z0, z / (float) FINE) < .12f) continue;
            if (to.what == null) { to.add(z * SIDE + x, 0); continue; }
            float px = Math.clamp((x + .5f) / FINE, x0, x1), pz = Math.clamp((z + .5f) / FINE, z0, z1), sky = 0, sun = 0;
            for (int k = 0; k < 4; k++) {
                int c = q * 20 + k * 5, l = (q * 4 + k) * 3;
                float f = Math.max(0, 1 - Math.abs(px - corners[c] + west) / w) * Math.max(0, 1 - Math.abs(pz - corners[c + 2] + north) / d);
                sky += f * (m.light[l] & 255);
                sun += f * (m.light[l + 1] & 255);
            }
            to.add(z * SIDE + x, Math.round(y * UNIT) << 16 | Math.min(255, Math.round(sky)) << 8 | Math.min(255, Math.round(sun)));
        }
    }

    /** The solid parts of each column, the ones that touch joined. */
    private short[] merged(Columns c) {
        short[] out = new short[c.what.length * 2];
        int n = 0;
        for (int i = 0; i < SIDE * SIDE; i++) {
            solidAt[i] = n;
            Arrays.sort(c.what, c.at[i], c.end[i]);
            for (int k = c.at[i]; k < c.end[i]; k++) {
                short lo = (short) (c.what[k] >> 16), hi = (short) c.what[k];
                if (n > solidAt[i] && lo <= out[n - 1] + 1) out[n - 1] = (short) Math.max(out[n - 1], hi);
                else { out[n++] = lo; out[n++] = hi; }
            }
        }
        solidAt[SIDE * SIDE] = n;
        return Arrays.copyOf(out, n);
    }

    /** Which tops one can stand on: not under water, not a post or a pole. Fills {@link #floorAt}. */
    private int[] floors(Columns tops, Columns water) {
        int[] out = new int[tops.what.length];
        int n = 0;
        for (int i = 0; i < SIDE * SIDE; i++) Arrays.sort(tops.what, tops.at[i], tops.end[i]);
        for (int z = 0; z < SIDE; z++) for (int x = 0; x < SIDE; x++) {
            int i = z * SIDE + x;
            floorAt[i] = n;
            next:
            for (int k = tops.at[i]; k < tops.end[i]; k++) {
                int h = tops.what[k] >> 16;
                if (k + 1 < tops.end[i] && tops.what[k + 1] >> 16 == h) continue;                         // the same top twice (grass and what lies on it)
                for (int w = water.at[i]; w < water.end[i]; w++) if (water.what[w] > h && water.what[w] < h + 8 * UNIT) continue next;
                int alongX = 1 + same(tops, x, z, 1, 0, h) + same(tops, x, z, -1, 0, h), alongZ = 1 + same(tops, x, z, 0, 1, h) + same(tops, x, z, 0, -1, h);
                if (Math.min(alongX, alongZ) >= 2 && Math.max(alongX, alongZ) >= 3) out[n++] = k;
            }
        }
        floorAt[SIDE * SIDE] = n;
        return Arrays.copyOf(out, n);
    }

    /** How many of the next two columns that way have a top at (nearly) the same height. */
    private static int same(Columns tops, int x, int z, int dx, int dz, int h) {
        for (int s = 1; s <= 2; s++) {
            int xx = x + dx * s, zz = z + dz * s;
            if (xx < 0 || zz < 0 || xx >= SIDE || zz >= SIDE) return s - 1;
            int i = zz * SIDE + xx;
            boolean any = false;
            for (int k = tops.at[i]; k < tops.end[i]; k++) if (Math.abs((tops.what[k] >> 16) - h) <= 4) { any = true; break; }
            if (!any) return s - 1;
        }
        return 2;
    }

    // ------------------------------------------------------------------ standing

    private static int cell(float v) { return (int) Math.floor(v * FINE); }

    /** The highest floor of a column that is not above {@code most}; NaN = none. */
    private float floor(int cx, int cz, float most) {
        if (cx < 0 || cz < 0 || cx >= SIDE || cz >= SIDE) return Float.NaN;
        int i = cz * SIDE + cx, top = (int) Math.floor(most * UNIT + .5f);
        for (int k = floorAt[i + 1] - 1; k >= floorAt[i]; k--) if (floor[k] <= top) return floor[k] / (float) UNIT;
        return Float.NaN;
    }

    /** The ground somebody at height {@code y} stands on there (at most one step up, else what lies below); NaN = nothing. */
    public float height(float x, float y, float z) { return floor(cell(x - west), cell(z - north), y + STEP); }

    /**
     * The height at which a whole body stands here: the highest thing under it that is at most {@code up} above {@code y}.
     * {@code feet} = where its feet are when it is in the air (else {@code y} or less). NaN = no room, or nothing under its middle.
     */
    float stand(float x, float y, float z, float up, float feet) {
        float lx = x - west, lz = z - north;
        int cx = cell(lx), cz = cell(lz);
        float base = floor(cx, cz, y + up);
        if (Float.isNaN(base)) return base;
        float middle = base;
        int ax = cell(lx - BODY), bx = cell(lx + BODY), az = cell(lz - BODY), bz = cell(lz + BODY);
        for (int j = az; j <= bz; j++) for (int i = ax; i <= bx; i++) {
            if (!under(lx, lz, i, j)) continue;
            base = Math.max(base, support(i, j, y + up));
        }
        if (base - middle > HOP * 2) return Float.NaN;                // it would hang over a deep edge
        return room(lx, lz, ax, bx, az, bz, Math.max(base, feet)) ? base : Float.NaN;
    }

    /** The top of the highest solid part (or invisible floor) of a column that is not above {@code most}; very low = none. */
    private float support(int cx, int cz, float most) {
        if (cx < 0 || cz < 0 || cx >= SIDE || cz >= SIDE) return -1e6f;
        int i = cz * SIDE + cx, top = (int) Math.floor(most * UNIT + .5f);
        float best = -1e6f;
        for (int k = solidAt[i + 1] - 1; k > solidAt[i]; k -= 2) if (solid[k] <= top) { best = solid[k] / (float) UNIT; break; }
        if (!unseen.isEmpty()) for (int k = floorAt[i + 1] - 1; k >= floorAt[i]; k--) if (floorUnseen[k] && floor[k] <= top) return Math.max(best, floor[k] / (float) UNIT);
        return best;
    }

    /** Is the ground somebody at height {@code y} stands on there one that nobody sees (so no shadow falls on it)? */
    boolean unseen(float x, float y, float z) {
        int cx = cell(x - west), cz = cell(z - north);
        if (unseen.isEmpty() || cx < 0 || cz < 0 || cx >= SIDE || cz >= SIDE) return false;
        int i = cz * SIDE + cx, top = (int) Math.floor((y + .1f) * UNIT);
        for (int k = floorAt[i + 1] - 1; k >= floorAt[i]; k--) if (floor[k] <= top) return floorUnseen[k];
        return false;
    }

    /**
     * How high the land itself is around a spot (the lowest ground of each column: no roofs, no trees), at most {@code most};
     * very low = nothing known. The highest of nine points {@code r} blocks around it.
     */
    float land(float x, float z, float r, float most) {
        float best = -1e6f;
        for (int k = 0; k < 9; k++) {
            float a = k * (float) Math.PI / 4;
            int cx = cell(x - west + (k == 8 ? 0 : (float) Math.cos(a) * r)), cz = cell(z - north + (k == 8 ? 0 : (float) Math.sin(a) * r));
            if (cx < 0 || cz < 0 || cx >= SIDE || cz >= SIDE) continue;
            int i = cz * SIDE + cx;
            if (floorAt[i] < floorAt[i + 1] && floor[floorAt[i]] <= most * UNIT) best = Math.max(best, floor[floorAt[i]] / (float) UNIT);
        }
        return best;
    }

    private static boolean under(float lx, float lz, int i, int j) {
        float dx = lx - Math.clamp(lx, i / (float) FINE, (i + 1f) / FINE), dz = lz - Math.clamp(lz, j / (float) FINE, (j + 1f) / FINE);
        return dx * dx + dz * dz < BODY * BODY;
    }

    /** Is nothing solid between the feet and the top of the head? */
    private boolean room(float lx, float lz, int ax, int bx, int az, int bz, float feet) {
        int lo = Math.round(feet * UNIT) + 2, hi = Math.round((feet + TALL) * UNIT);
        for (int j = az; j <= bz; j++) for (int i = ax; i <= bx; i++) {
            if (i < 0 || j < 0 || i >= SIDE || j >= SIDE || !under(lx, lz, i, j)) continue;
            int c = j * SIDE + i;
            for (int k = solidAt[c]; k < solidAt[c + 1]; k += 2) if (solid[k] < hi && solid[k + 1] > lo) return false;
        }
        return true;
    }

    /** Does a body with its feet at this height fit here (ground or not)? */
    boolean fits(float x, float y, float z) {
        float lx = x - west, lz = z - north;
        return room(lx, lz, cell(lx - BODY), cell(lx + BODY), cell(lz - BODY), cell(lz + BODY), y);
    }

    /** May a person (.6 wide, 1.8 high) stand at this point: room for the body, ground at most a step below? */
    public boolean free(float x, float y, float z) {
        float h = stand(x, y, z, STEP, -1e6f);
        return !Float.isNaN(h) && y - h <= STEP;
    }

    /** How much sky and sun reach somebody standing there, both 0..1 like a {@link LobbyScene.Spot}; false = no floor there. */
    boolean light(float x, float y, float z, float[] out) {
        float lx = x - west, lz = z - north, sky = 0, sun = 0, all = 0;
        int cx = cell(lx), cz = cell(lz);
        for (int j = cz - 3; j <= cz + 3; j++) for (int i = cx - 3; i <= cx + 3; i++) {
            if (i < 0 || j < 0 || i >= SIDE || j >= SIDE) continue;
            float dx = (i + .5f) / FINE - lx, dz = (j + .5f) / FINE - lz, w = 1 - (dx * dx + dz * dz) / (.75f * .75f);
            if (w <= 0) continue;
            int c = j * SIDE + i;
            for (int k = floorAt[c]; k < floorAt[c + 1]; k++) if (Math.abs(floor[k] / (float) UNIT - y) < .6f) {
                float a = (floorSky[k] & 255) / 255f, b = (floorSun[k] & 255) / 255f;
                sky += w * a * a;
                sun += w * b * b;
                all += w;
                break;
            }
        }
        if (all == 0) return false;
        out[0] = Math.min(1, sky / all * 1.08f);
        out[1] = Math.min(1, sun / all / flatSun);
        return true;
    }

    // ------------------------------------------------------------------ rays

    /** Where a ray (unit direction) first meets something one sees: {x, y, z, distance}; null when it meets nothing within {@code far}. */
    public float[] hit(float ex, float ey, float ez, float dx, float dy, float dz, float far) {
        float t = ray(ex, ey, ez, dx, dy, dz, far, false);
        return t >= far ? null : new float[] {ex + dx * t, ey + dy * t, ez + dz * t, t};
    }

    /** Like {@link #hit}, but an invisible floor counts too when the ray comes from above: where a click wants to walk to. */
    public float[] walk(float ex, float ey, float ez, float dx, float dy, float dz, float far) {
        float t = ray(ex, ey, ez, dx, dy, dz, far, false);
        if (dy < -1e-4f) for (float[] f : unseen) {
            float d = (f[4] - ey) / dy, x = ex + dx * d, z = ez + dz * d;
            if (d > 0 && d < t && x >= f[0] && x <= f[2] && z >= f[1] && z <= f[3]) t = d;
        }
        return t >= far ? null : new float[] {ex + dx * t, ey + dy * t, ez + dz * t, t};
    }

    /** The distance to the first quad, or {@code far}; {@code big} = only to what really stands in the way, not to a post or a lantern. */
    private float ray(float ex, float ey, float ez, float dx, float dy, float dz, float far, boolean big) {
        float ox = ex - west, oz = ez - north, from = 0, to = far;
        // only the part over the known ground
        for (int i = 0; i < 2; i++) {
            float o = i == 0 ? ox : oz, d = i == 0 ? dx : dz;
            if (Math.abs(d) < 1e-6f) { if (o < 0 || o >= BLOCKS) return far; continue; }
            float a = -o / d, b = (BLOCKS - .001f - o) / d;
            from = Math.max(from, Math.min(a, b));
            to = Math.min(to, Math.max(a, b));
        }
        if (from >= to) return far;
        int x = Math.clamp(block(ox + dx * from), 0, BLOCKS - 1), z = Math.clamp(block(oz + dz * from), 0, BLOCKS - 1), sx = dx > 0 ? 1 : -1, sz = dz > 0 ? 1 : -1;
        float perX = Math.abs(dx) < 1e-6f ? 1e9f : 1 / Math.abs(dx), perZ = Math.abs(dz) < 1e-6f ? 1e9f : 1 / Math.abs(dz);
        float atX = perX == 1e9f ? 1e9f : ((dx > 0 ? x + 1 : x) - ox) / dx, atZ = perZ == 1e9f ? 1e9f : ((dz > 0 ? z + 1 : z) - oz) / dz;
        while (true) {
            int c = z * BLOCKS + x;
            float leave = Math.min(atX, atZ) + .002f, best = far;
            int which = -1;
            for (int i = quadAt[c]; i < quadAt[c + 1]; i++) {
                float t = cross(quadList[i], ex, ey, ez, dx, dy, dz);
                if (t < best && t <= leave && t > .0005f && (!big || bulky(ox + dx * t, ey + dy * t, oz + dz * t))) { best = t; which = quadList[i]; }
            }
            if (best < far) {
                behind = away(which, dx, dy, dz);
                return best;
            }
            if (atX < atZ) { x += sx; atX += perX; } else { z += sz; atZ += perZ; }
            if (leave > to || x < 0 || z < 0 || x >= BLOCKS || z >= BLOCKS) return far;
        }
    }

    /** Did the last ray come from behind the quad it met? */
    private boolean behind;

    private boolean away(int face, float dx, float dy, float dz) {
        int o = face >> 3, a = face & 3;
        if (a != SLANTED) return ((face & 4) != 0 ? 1 : -1) * (a == 0 ? dx : a == 1 ? dy : dz) > 0;
        float ax = faces[o + 6] - faces[o], ay = faces[o + 7] - faces[o + 1], az = faces[o + 8] - faces[o + 2];
        float bx = faces[o + 9] - faces[o + 3], by = faces[o + 10] - faces[o + 4], bz = faces[o + 11] - faces[o + 5];
        return (ay * bz - az * by) * dx + (az * bx - ax * bz) * dy + (ax * by - ay * bx) * dz > 0;
    }

    /** Distance along a ray to a quad, or a very big number. */
    private float cross(int face, float ex, float ey, float ez, float dx, float dy, float dz) {
        int o = face >> 3, a = face & 3;
        float none = 1e9f;
        if (a == SLANTED) {
            float t = triangle(o, o + 3, o + 6, ex, ey, ez, dx, dy, dz);
            return t < none ? t : triangle(o, o + 6, o + 9, ex, ey, ez, dx, dy, dz);
        }
        float d = a == 0 ? dx : a == 1 ? dy : dz;
        if (Math.abs(d) < 1e-6f) return none;
        float t = (faces[o] - (a == 0 ? ex : a == 1 ? ey : ez)) / d;
        if (t <= 0) return none;
        float u = a == 0 ? ey + dy * t : ex + dx * t, v = a == 2 ? ey + dy * t : ez + dz * t;
        return u < faces[o + 1] - 1e-4f || u > faces[o + 2] + 1e-4f || v < faces[o + 3] - 1e-4f || v > faces[o + 4] + 1e-4f ? none : t;
    }

    private float triangle(int a, int b, int c, float ex, float ey, float ez, float dx, float dy, float dz) {
        float ux = faces[b] - faces[a], uy = faces[b + 1] - faces[a + 1], uz = faces[b + 2] - faces[a + 2];
        float vx = faces[c] - faces[a], vy = faces[c + 1] - faces[a + 1], vz = faces[c + 2] - faces[a + 2];
        float px = dy * vz - dz * vy, py = dz * vx - dx * vz, pz = dx * vy - dy * vx, det = ux * px + uy * py + uz * pz;
        if (Math.abs(det) < 1e-7f) return 1e9f;
        float sx = ex - faces[a], sy = ey - faces[a + 1], sz = ez - faces[a + 2], u = (sx * px + sy * py + sz * pz) / det;
        if (u < 0 || u > 1) return 1e9f;
        float qx = sy * uz - sz * uy, qy = sz * ux - sx * uz, qz = sx * uy - sy * ux, v = (dx * qx + dy * qy + dz * qz) / det;
        if (v < 0 || u + v > 1) return 1e9f;
        float t = (vx * qx + vy * qy + vz * qz) / det;
        return t > 0 ? t : 1e9f;
    }

    /** Is what is here about as big as a block (and not a post, a chain or a lantern)? */
    private boolean bulky(float lx, float y, float lz) {
        int n = 0, cx = cell(lx), cz = cell(lz);
        for (int j = cz - 2; j <= cz + 2; j++) for (int i = cx - 2; i <= cx + 2; i++) if (filled(i, j, y, .02f)) n++;
        return n >= 9;
    }

    private boolean filled(int i, int j, float y, float more) {
        if (i < 0 || j < 0 || i >= SIDE || j >= SIDE) return false;
        int c = j * SIDE + i, lo = Math.round((y - more) * UNIT), hi = Math.round((y + more) * UNIT);
        for (int k = solidAt[c]; k < solidAt[c + 1]; k += 2) if (solid[k] <= hi && solid[k + 1] >= lo) return true;
        return false;
    }

    /** Does nothing at all (a post and the things of the place count too) stand between an eye and a point, up to {@code before} blocks in front of it? */
    boolean seen(float ex, float ey, float ez, float x, float y, float z, float before) {
        float dx = x - ex, dy = y - ey, dz = z - ez, all = (float) Math.sqrt(dx * dx + dy * dy + dz * dz), far = all - before;
        if (far <= 0) return true;
        dx /= all;
        dy /= all;
        dz /= all;
        for (float t = 0; t < far; t += .1f) if (filled(cell(ex + dx * t - west), cell(ez + dz * t - north), ey + dy * t, .02f)) return false;
        return ray(ex, ey, ez, dx, dy, dz, far, false) >= far;
    }

    /** Is anything solid within {@code r} blocks (a box) of this point? */
    boolean solid(float x, float y, float z, float r) {
        float lx = x - west, lz = z - north;
        for (int j = cell(lz - r); j <= cell(lz + r); j++) for (int i = cell(lx - r); i <= cell(lx + r); i++) if (filled(i, j, y, r)) return true;
        return false;
    }

    /**
     * How far (in blocks) a camera can go from a head at the first point toward the second before something stands between
     * them; at most the whole way. Thin things do not count.
     */
    float view(float px, float py, float pz, float ex, float ey, float ez) {
        float dx = ex - px, dy = ey - py, dz = ez - pz, all = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (all < .01f) return all;
        dx /= all;
        dy /= all;
        dz /= all;
        float flat = Math.max(1e-3f, (float) Math.hypot(dx, dz)), sx = -dz / flat, sz = dx / flat, ux = -dx * dy / flat, uz = -dz * dy / flat, far = all + .35f, most = far;
        for (int i = 0; i < 5; i++) {                       // the middle and the four corners of the lens
            float a = i == 0 ? 0 : i < 3 ? .22f : -.22f, b = i == 0 ? 0 : (i & 1) == 1 ? .16f : -.16f;
            most = Math.min(most, ray(px + sx * a + ux * b, py + flat * b, pz + sz * a + uz * b, dx, dy, dz, most, true));
        }
        return Math.clamp(most - .35f, 0f, all);
    }

    /**
     * From a head at the first point along a unit direction: the longest way up to {@code far} that ends in the open, not in a
     * block nor behind a wall that hides a hollow (the inside of a hill has no blocks of its own).
     */
    float open(float px, float py, float pz, float dx, float dy, float dz, float far) {
        for (int i = 0; i < 24 && far > .1f; i++) {
            float ex = px + dx * far, ey = py + dy * far, ez = pz + dz * far;
            if (solid(ex, ey, ez, .16f)) { far -= .1f; continue; }
            float t = ray(ex, ey, ez, -dx, -dy, -dz, far, false);
            if (t >= far || !behind) return far;
            float u = ray(ex, ey + .07f, ez, -dx, -dy, -dz, far, false);  // a crack between two blocks shows the back of one, but no hollow
            if (u >= far || !behind) return far;
            t = Math.min(t, u);
            far -= t + .3f;
        }
        return Math.max(0, far);
    }

    // ------------------------------------------------------------------ the net and the ways on it

    private void net(LobbyScene.Spot you) {
        Arrays.fill(first, -1);
        pointX = new short[4096];
        pointZ = new short[4096];
        pointY = new float[4096];
        next = new int[4096];
        near = new int[4096 * STEPS];
        // the first point next to your place that can be stood on
        int gx = Math.round((you.x() - west) * 2), gz = Math.round((you.z() - north) * 2);
        for (int r = 0; r < 7 && points == 0; r++) for (int z = gz - r; z <= gz + r; z++) for (int x = gx - r; x <= gx + r; x++) {
            if (points > 0 || Math.max(Math.abs(x - gx), Math.abs(z - gz)) != r) continue;
            float h = stand(x * .5f + west, you.y(), z * .5f + north, STEP, -1e6f);
            if (!Float.isNaN(h) && Math.abs(h - you.y()) <= HOP) point(x, z, h);
        }
        for (int p = 0; p < points; p++) for (int s = 0; s < STEPS; s++) {
            int x = pointX[p] + STEP_X[s], z = pointZ[p] + STEP_Z[s];
            near[p * STEPS + s] = -1;
            if (x < 1 || z < 1 || x >= NET - 1 || z >= NET - 1) continue;
            float h = step(p, x, z);
            if (Float.isNaN(h)) continue;
            int n = first[z * NET + x];
            while (n >= 0 && Math.abs(pointY[n] - h) > .05f) n = next[n];
            near[p * STEPS + s] = n >= 0 ? n : point(x, z, h);
        }
        comeBack();
    }

    /** Leaves only the points one can come back from: nobody is sent into a hole. */
    private void comeBack() {
        int[] from = new int[points + 1], back;
        for (int e = 0; e < points * STEPS; e++) if (near[e] >= 0) from[near[e] + 1]++;
        for (int i = 0; i < points; i++) from[i + 1] += from[i];
        back = new int[from[points]];
        int[] at = from.clone(), queue = new int[points], now = new int[points];
        for (int e = 0; e < points * STEPS; e++) if (near[e] >= 0) back[at[near[e]]++] = e / STEPS;
        Arrays.fill(now, -1);
        int n = 0;
        if (points > 0) { queue[n++] = 0; now[0] = 0; }
        for (int q = 0; q < n; q++) for (int k = from[queue[q]]; k < from[queue[q] + 1]; k++) if (now[back[k]] < 0) { now[back[k]] = 0; queue[n++] = back[k]; }
        n = 0;
        for (int i = 0; i < points; i++) if (now[i] == 0) now[i] = n++;
        Arrays.fill(first, -1);
        next = new int[n];
        for (int i = 0; i < points; i++) {
            int to = now[i];
            if (to < 0) continue;                                       // numbers only get smaller: in place
            pointX[to] = pointX[i];
            pointZ[to] = pointZ[i];
            pointY[to] = pointY[i];
            int cell = pointZ[i] * NET + pointX[i];
            next[to] = first[cell];
            first[cell] = to;
            for (int s = 0; s < STEPS; s++) near[to * STEPS + s] = near[i * STEPS + s] < 0 ? -1 : now[near[i * STEPS + s]];
        }
        points = n;
        pointX = Arrays.copyOf(pointX, n);
        pointZ = Arrays.copyOf(pointZ, n);
        pointY = Arrays.copyOf(pointY, n);
        near = Arrays.copyOf(near, n * STEPS);
    }

    private int point(int x, int z, float y) {
        if (points == pointX.length) {
            pointX = Arrays.copyOf(pointX, points * 2);
            pointZ = Arrays.copyOf(pointZ, points * 2);
            pointY = Arrays.copyOf(pointY, points * 2);
            next = Arrays.copyOf(next, points * 2);
            near = Arrays.copyOf(near, points * 2 * STEPS);
        }
        pointX[points] = (short) x;
        pointZ[points] = (short) z;
        pointY[points] = y;
        next[points] = first[z * NET + x];
        first[z * NET + x] = points;
        return points++;
    }

    /** The height one gets to when going from a point of the net to the spot next to it; NaN = not possible. */
    private float step(int p, int x, int z) {
        float y = pointY[p], ax = pointX[p] * .5f + west, az = pointZ[p] * .5f + north, bx = x * .5f + west, bz = z * .5f + north, mx = (ax + bx) / 2, mz = (az + bz) / 2;
        float h = stand(bx, y, bz, STEP, -1e6f);
        if (!Float.isNaN(h) && y - h <= HOP && (y - h <= STEP || fits(bx, y, bz))) {
            // and at every quarter of the way
            float was = y;
            int k = 1;
            for (; k < 4; k++) {
                float m = stand(ax + (bx - ax) * k / 4, was, az + (bz - az) * k / 4, STEP, -1e6f);
                if (!(was - m <= HOP)) break;                          // also when there is no room
                was = m;
            }
            if (k == 4 && was - h <= HOP && h - was <= STEP) return h;
        }
        h = stand(bx, y, bz, HOP, -1e6f);                              // a jump up, straight only
        return !Float.isNaN(h) && h - y > STEP && (ax == bx || az == bz) && fits(ax, h, az) && fits(mx, h, mz) && y - stand(mx, y, mz, HOP, h) <= HOP ? h : Float.NaN;
    }

    /** How far from the wished spot a way may end. */
    private static final float ABOUT = 1.6f;

    /** A way on foot to somewhere about as high as the start. */
    public List<float[]> path(float x, float y, float z, float toX, float toZ) { return path(x, y, z, toX, y, toZ); }

    /** A way on foot, first point = the start; null = one cannot get there. A point more than a step above the one before needs a jump. */
    public List<float[]> path(float x, float y, float z, float toX, float toY, float toZ) {
        int from = start(x, y, z), to = nearest(toX, toY, toZ, ABOUT, x, z);
        if (from < 0 || to < 0) return null;
        List<float[]> way = new ArrayList<>();
        way.add(new float[] {x, y, z});
        // the wished spot itself when one can stand there, else the point of the net next to it
        float[] end = point(to);
        float h = stand(toX, end[1], toZ, STEP, -1e6f);
        if (!Float.isNaN(h) && Math.hypot(toX - end[0], toZ - end[2]) < .75 && straight(end, new float[] {toX, h, toZ})) end = new float[] {toX, h, toZ};
        if (straight(way.getFirst(), end)) {
            way.add(end);
            return way;
        }
        int[] found = search(from, to);
        if (found == null) return null;
        List<float[]> raw = new ArrayList<>();
        for (int p : found) raw.add(point(p));
        raw.add(end);
        // cut the corners: from each point straight to the last one that can be seen from it
        float[] at = way.getFirst();
        for (int i = 0; i < raw.size(); ) {
            // far quickly, then back to the last one that works
            int best = i, bad = raw.size();
            for (int jump = 1; best + 1 < bad; ) {
                int k = Math.min(best + jump, bad - 1);
                if (straight(at, raw.get(k))) { best = k; jump *= 2; } else { bad = k; jump = Math.max(1, (bad - best) / 2); }
            }
            at = raw.get(best);
            way.add(at);
            i = best + 1;
        }
        return way;
    }

    /** The point of the net a way from here begins with: the closest one that one can walk to. */
    private int start(float x, float y, float z) {
        int cx = Math.round((x - west) * 2), cz = Math.round((z - north) * 2), found = -1;
        float best = Float.MAX_VALUE;
        float[] a = {x, y, z};
        for (int j = Math.max(0, cz - 2); j <= Math.min(NET - 1, cz + 2); j++) for (int i = Math.max(0, cx - 2); i <= Math.min(NET - 1, cx + 2); i++)
            for (int p = first[j * NET + i]; p >= 0; p = next[p]) {
                float[] b = point(p);
                float d = (float) Math.hypot(b[0] - x, b[2] - z);
                if (d < best && straight(a, b)) { best = d; found = p; }
            }
        return found >= 0 ? found : nearest(x, y, z, 1.6f, x, z);
    }

    /** Can one just walk from a to b (no jump, nothing in the way)? */
    boolean straight(float[] a, float[] b) {
        float ax = a[0], ay = a[1], az = a[2], bx = b[0], by = b[1], bz = b[2];
        float far = (float) Math.hypot(bx - ax, bz - az), y = ay;
        int n = Math.max(1, (int) Math.ceil(far / .12f));
        for (int i = 1; i <= n; i++) {
            float h = stand(ax + (bx - ax) * i / n, y, az + (bz - az) * i / n, STEP, -1e6f);
            if (Float.isNaN(h) || y - h > STEP) return false;
            y = h;
        }
        return Math.abs(y - by) < .3f;
    }

    /** The place to stand on that is closest to a spot, at most {@code r} away: {x, y, z}; null = none. */
    float[] around(float x, float y, float z, float r) {
        int p = nearest(x, y, z, r, x, z);
        return p < 0 ? null : point(p);
    }

    /** The point of the net closest to a spot (and, between equal ones, on the side one comes from); -1 = none within {@code r}. */
    private int nearest(float x, float y, float z, float r, float fromX, float fromZ) {
        int cx = Math.round((x - west) * 2), cz = Math.round((z - north) * 2), n = (int) Math.ceil(r * 2), found = -1;
        float best = Float.MAX_VALUE;
        for (int j = Math.max(0, cz - n); j <= Math.min(NET - 1, cz + n); j++) for (int i = Math.max(0, cx - n); i <= Math.min(NET - 1, cx + n); i++) {
            float px = i * .5f + west, pz = j * .5f + north, d = (float) Math.hypot(px - x, pz - z);
            if (d > r) continue;
            d += .02f * (float) Math.hypot(px - fromX, pz - fromZ);
            for (int p = first[j * NET + i]; p >= 0; p = next[p]) {
                float v = d + Math.max(0, Math.abs(pointY[p] - y) - STEP) * .8f;
                if (v < best) { best = v; found = p; }
            }
        }
        return found;
    }

    // the search keeps its arrays: it runs on a click, on the render thread only
    private int[] open, cameFrom, mark;
    private float[] cost, order;
    private int round, waiting;

    /** A*: the points from a to b, both included. Everything in the net is connected, though a drop only leads down. */
    private int[] search(int a, int b) {
        if (open == null) {
            open = new int[points * 2 + 16];
            order = new float[points * 2 + 16];
            cameFrom = new int[points];
            mark = new int[points];
            cost = new float[points];
        }
        round++;
        waiting = 0;
        cost[a] = 0;
        mark[a] = round;
        cameFrom[a] = -1;
        push(a, far(a, b));
        while (waiting > 0) {
            float f = order[0];
            int p = pop();
            if (p == b) {
                int n = 0;
                for (int i = b; i >= 0; i = cameFrom[i]) n++;
                int[] way = new int[n];
                for (int i = b; i >= 0; i = cameFrom[i]) way[--n] = i;
                return way;
            }
            if (f > cost[p] + far(p, b) + 1e-3f) continue;             // an older, longer way to the same point
            for (int s = 0; s < STEPS; s++) {
                int n = near[p * STEPS + s];
                if (n < 0) continue;
                float rise = Math.abs(pointY[n] - pointY[p]), c = cost[p] + (s < 4 ? .5f : .7071f) + (rise > STEP ? 1.5f : rise * .3f);
                if (mark[n] == round && cost[n] <= c + 1e-5f) continue;
                mark[n] = round;
                cost[n] = c;
                cameFrom[n] = p;
                push(n, c + far(n, b));
            }
        }
        return null;
    }

    private float far(int a, int b) {
        int dx = Math.abs(pointX[a] - pointX[b]), dz = Math.abs(pointZ[a] - pointZ[b]);
        return (Math.max(dx, dz) + .4142f * Math.min(dx, dz)) * .5f;
    }

    private void push(int p, float f) {
        if (waiting == open.length) {
            open = Arrays.copyOf(open, waiting * 2);
            order = Arrays.copyOf(order, waiting * 2);
        }
        int i = waiting++;
        while (i > 0 && order[(i - 1) / 2] > f) { open[i] = open[(i - 1) / 2]; order[i] = order[(i - 1) / 2]; i = (i - 1) / 2; }
        open[i] = p;
        order[i] = f;
    }

    private int pop() {
        int top = open[0], p = open[--waiting], i = 0;
        float f = order[waiting];
        while (true) {
            int c = i * 2 + 1;
            if (c >= waiting) break;
            if (c + 1 < waiting && order[c + 1] < order[c]) c++;
            if (order[c] >= f) break;
            open[i] = open[c];
            order[i] = order[c];
            i = c;
        }
        open[i] = p;
        order[i] = f;
        return top;
    }

    /** How many points of the net there are (tests). */
    int points() { return points; }
    /** Point i of the net: {x, y, z}. */
    float[] point(int i) { return new float[] {pointX[i] * .5f + west, pointY[i], pointZ[i] * .5f + north}; }
}
