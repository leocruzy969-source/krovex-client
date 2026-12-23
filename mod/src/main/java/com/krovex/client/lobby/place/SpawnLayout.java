package com.krovex.client.lobby.place;

import com.krovex.client.lobby.LobbyCam;
import com.krovex.client.lobby.LobbyMesh;
import com.krovex.client.lobby.LobbyScene;
import com.krovex.client.lobby.LobbyScene.Fire;
import com.krovex.client.lobby.LobbyScene.Spot;
import com.krovex.client.lobby.place.SpawnSolid.Ray;
import com.krovex.client.lobby.things.Thing;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import org.joml.Vector3f;

/** Finds the places for you and your friends, the cameras, the fires, the things and the air of a spawn. Worker thread. */
public final class SpawnLayout {
    /** The PLAY camera like in the built-in places: this far away, this high, looking at this height. */
    private static final float AWAY = 8.4f, HIGH = 2.6f, LOOK = 2.2f, FOV = 46, WIDE = .7546f;
    private static final float STEP = .6f, DEG = (float) (Math.PI / 180);
    private static final int TURNS = 24;

    /** Where friends stand, seen from the camera: {to the right of you, behind you}; the closest ones first. */
    private static final float[][] FRIENDS = {{1.65f, 1.2f}, {-1.8f, 1}, {-3.7f, 3.2f}, {3.8f, 3.4f}, {-1.1f, 5.2f}, {1.3f, 5.9f}, {-4.9f, 6.4f}, {5.1f, 6.9f}};
    private record Want(Thing.Kind kind, float side, float back, float w, float h, float d) {}
    /** The things, the most useful ones first: they get the best room. */
    private static final Want[] THINGS = {
            new Want(Thing.Kind.MIRROR, -5.5f, 5.1f, 1.1f, 2.1f, .4f), new Want(Thing.Kind.BOARD, 5.5f, 5.1f, 1.6f, 1.9f, .4f), new Want(Thing.Kind.JUKEBOX, -3.6f, .4f, 1, 1, 1),
            new Want(Thing.Kind.SEAT, 3.7f, .7f, 2, .9f, .8f), new Want(Thing.Kind.LAMP, -2.75f, 2.4f, .5f, 2.3f, .5f), new Want(Thing.Kind.BELL, 2.8f, 2.9f, 1, 1.5f, .6f)};

    private final SpawnSnap s;
    private final SpawnSolid solid;
    private final Ray ray = new Ray();
    /** Ground one can stand on: cell column, height, the part of the place it is joined to, and whether it is a stair. */
    private int nodes;
    private int[] nx = new int[4096], nz = new int[4096], part;
    private float[] ny = new float[4096];
    private boolean[] stair = new boolean[4096];
    /** The first node of every column (they lie one after the other, from below). */
    private final int[] column;
    private int[] size;

    /** The chosen place, in cells; f = the way the camera looks, r = to the right of the picture. */
    private float x, y, z, fx, fz, rx, rz, away, high;
    private int home;
    private LobbyCam play;
    /** How closed the place around you is, and how much brighter its lamps shine ({@link SpawnLight#indoors}). */
    private float[] indoors;

    private SpawnLayout(SpawnSnap s) {
        this.s = s;
        solid = new SpawnSolid(s);
        column = new int[s.sizeX * s.sizeZ + 1];
    }

    /** Scene blocks as in {@link SpawnMesher#mesh}; {@code key} = the scene's key. Null when nobody could stand there. */
    public static LobbyScene scene(String key, SpawnSnap s, LobbyMesh mesh) { return new SpawnLayout(s).make(key); }

    private LobbyScene make(String key) {
        ground();
        if (nodes == 0) {
            solid.loosen();
            ground();
        }
        if (nodes == 0) return null;
        choose();
        indoors = SpawnLight.indoors(solid, SpawnLight.lamps(solid), x - s.originX(), y - s.originY(), z - s.originZ());
        List<float[]> taken = new ArrayList<>();
        taken.add(mark(x, y, z, .38f, 1.9f));
        List<Thing> things = things(taken);
        List<float[]> places = friends(taken);
        Vector3f sun = sun(places);
        Fire lantern = null;
        for (Thing t : things) if (t.kind() == Thing.Kind.LAMP) lantern = new Fire(t.x(), t.y() + t.h() - .4f, t.z(), .62f);
        List<Fire> fires = fires(lantern);
        List<Spot> spots = new ArrayList<>();
        for (float[] p : places) spots.add(spot(p[0], p[1], p[2], p[3], sun));
        boolean open = SpawnLight.reach(solid, sun, x - s.originX(), y - s.originY(), z - s.originZ())[0] > .55f && above(x, y + 1, z);
        LobbyCam far = far(), wardrobe = wardrobe();
        return new LobbyScene(key, sun, spot(x, y, z, yaw(-fx, -fz) - 7, sun), spots, walk(), fires, things, play, far, wardrobe, open ? intro(far) : out(far), air(open), haze(open), floors());
    }

    /** The floors of barrier blocks in scene blocks, {x0, z0, x1, z1, height}: rows of cells, equal rows behind each other in one. */
    private List<float[]> floors() {
        List<float[]> out = new ArrayList<>();
        boolean any = false;
        for (boolean u : solid.unseen) any |= u;
        if (!any) return out;
        int ox = s.originX(), oy = s.originY(), oz = s.originZ();
        for (int cy = 0; cy < s.sizeY; cy++) {
            List<float[]> before = new ArrayList<>();
            for (int cz = 0; cz < s.sizeZ; cz++) {
                List<float[]> now = new ArrayList<>();
                for (int cx = 0; cx < s.sizeX; cx++) {
                    if (!solid.unseen[s.block(cx, cy, cz)]) continue;
                    int from = cx;
                    while (cx + 1 < s.sizeX && solid.unseen[s.block(cx + 1, cy, cz)]) cx++;
                    float x0 = from - ox, x1 = cx + 1 - ox;
                    float[] row = null;
                    for (float[] b : before) if (b[0] == x0 && b[2] == x1) row = b;
                    if (row == null) out.add(row = new float[] {x0, cz - oz, x1, 0, cy + 1 - oy});
                    row[3] = cz + 1 - oz;
                    now.add(row);
                }
                before = now;
            }
        }
        return out;
    }

    /** Does one stand on nothing there, for the eye? Then real ground close by is a bit better. */
    private boolean unseen(int n) { return solid.unseen[s.block(nx[n], (int) Math.ceil(ny[n]) - 1, nz[n])]; }

    // ------------------------------------------------------------------ the ground

    /** Every surface with room for a person above it, and which of them belong together (steps up to {@link #STEP}). */
    private void ground() {
        for (int cz = 0, c = 0; cz < s.sizeZ; cz++) for (int cx = 0; cx < s.sizeX; cx++, c++) {
            column[c] = nodes;
            for (int cy = 0; cy < s.sizeY - 2; cy++) {
                int p = s.block(cx, cy, cz);
                byte f = solid.feet[p];
                if (f != SpawnSolid.GROUND && f != SpawnSolid.STAIR) continue;
                float top = cy + solid.top[p];
                if (!room(cx, cy + 1, cz, top) || !room(cx, cy + 2, cz, top)) continue;
                if (nodes == nx.length) {
                    nx = Arrays.copyOf(nx, nodes * 2);
                    ny = Arrays.copyOf(ny, nodes * 2);
                    nz = Arrays.copyOf(nz, nodes * 2);
                    stair = Arrays.copyOf(stair, nodes * 2);
                }
                nx[nodes] = cx;
                ny[nodes] = top;
                nz[nodes] = cz;
                stair[nodes++] = f == SpawnSolid.STAIR;
            }
        }
        column[column.length - 1] = nodes;
        part = new int[nodes];
        Arrays.fill(part, -1);
        size = new int[nodes];
        int[] queue = new int[nodes];
        for (int n = 0, parts = 0; n < nodes; n++) {
            if (part[n] >= 0) continue;
            int from = 0, to = 0;
            part[queue[to++] = n] = parts;
            while (from < to) {
                int a = queue[from++];
                for (int d = 0; d < 4; d++) {
                    int b = beside(a, d);
                    if (b >= 0 && part[b] < 0) part[queue[to++] = b] = parts;
                }
            }
            size[parts++] = to;
        }
    }

    /** Is a cell above the ground free for a body: no block, no water, no fire? */
    private boolean room(int cx, int cy, int cz, float ground) {
        int p = s.block(cx, cy, cz);
        if (solid.liquid[p]) return false;
        return switch (solid.feet[p]) {
            case SpawnSolid.OPEN -> true;
            // a carpet or a bit of snow lies on the ground: then that is the ground, one cell higher
            case SpawnSolid.GROUND, SpawnSolid.STAIR -> cy - ground > 1.7f;
            default -> false;
        };
    }

    /** The node one step from {@code n} (0 east, 1 west, 2 south, 3 north), or -1. */
    private int beside(int n, int d) { return at(nx[n] + (d == 0 ? 1 : d == 1 ? -1 : 0), nz[n] + (d == 2 ? 1 : d == 3 ? -1 : 0), ny[n]); }

    /** The node of a column within one step of this height, or -1. */
    private int at(int cx, int cz, float height) {
        if (cx < 0 || cz < 0 || cx >= s.sizeX || cz >= s.sizeZ) return -1;
        int best = -1;
        for (int n = column[cz * s.sizeX + cx]; n < column[cz * s.sizeX + cx + 1]; n++) if (Math.abs(ny[n] - height) <= STEP && (best < 0 || Math.abs(ny[n] - height) < Math.abs(ny[best] - height))) best = n;
        return best;
    }

    private int at(float px, float pz, float height) { return at((int) Math.floor(px), (int) Math.floor(pz), height); }

    /** Is all the ground within {@code r} of a point at the same height (no edge, no wall, no stair)? */
    private boolean flat(float px, float pz, float height, float r) {
        for (int cx = (int) Math.floor(px - r); cx <= Math.floor(px + r); cx++) for (int cz = (int) Math.floor(pz - r); cz <= Math.floor(pz + r); cz++) {
            int n = at(cx, cz, height);
            if (n < 0 || stair[n] || Math.abs(ny[n] - height) > .07f) return false;
        }
        return true;
    }

    // ------------------------------------------------------------------ where you stand and from where it is seen

    /** Tries the ground around the spawn and every direction, and keeps the best view. */
    private void choose() {
        List<Integer> near = new ArrayList<>();
        float[] cost = new float[nodes];
        for (int n = 0; n < nodes; n++) {
            float dx = nx[n] + .5f - s.x, dz = nz[n] + .5f - s.z, dy = ny[n] - s.y;
            cost[n] = (float) Math.sqrt(dx * dx + dz * dz) + Math.abs(dy) * 1.5f + (stair[n] ? 6 : 0) + (unseen(n) ? 3 : 0) + (size[part[n]] < 12 ? 8 : size[part[n]] < 40 ? 3 : 0);
            near.add(n);
        }
        int start = 0;
        for (int n = 1; n < nodes; n++) if (cost[n] < cost[start]) start = n;
        // another floor below the spawn is fine, but not what is behind its walls: nobody may ever get there, and the mesh may leave it out
        for (int n = 0; n < nodes; n++) {
            if (part[n] == part[start]) continue;
            cost[n] += cost[n] < 24 && solid.sees(ray, s.x, s.y + 1.5f, s.z, nx[n] + .5f, ny[n] + 1.5f, nz[n] + .5f) ? 8 : 30;
        }
        near.sort(Comparator.comparingDouble(n -> cost[n]));
        float best = -1e9f;
        int seen = 0;
        for (int i = 0; i < near.size() && seen < 90; i++) {
            int n = near.get(i);
            // close to the spawn every block, further away only some
            if (i >= 40 && (nx[n] * 7 + nz[n] * 13) % 9 != 0) continue;
            if (seen > 0 && cost[n] > cost[near.getFirst()] + 16) break;
            seen++;
            float room = 0;
            for (int k = 0; k < 24; k++) {
                float a = k * 45 * DEG, d = 1 + k / 8 * 1.5f;
                int m = at(nx[n] + .5f + (float) Math.cos(a) * d, nz[n] + .5f + (float) Math.sin(a) * d, ny[n]);
                if (m >= 0) room += 1 / 24f;
            }
            for (int t = 0; t < TURNS; t++) {
                double a = t * 2 * Math.PI / TURNS;
                aim(n, (float) Math.cos(a), (float) Math.sin(a));
                float score = room * 3 - (cost[n] - cost[near.getFirst()]) * .22f + view();
                if (score > best) {
                    best = score;
                    home = n;
                    play = camera();
                }
            }
        }
        float dx = play.tx() - play.ex(), dz = play.tz() - play.ez(), l = (float) Math.hypot(dx, dz);
        aim(home, dx / l, dz / l);
    }

    private void aim(int node, float fx, float fz) {
        x = nx[node] + .5f;
        y = ny[node];
        z = nz[node] + .5f;
        this.fx = fx;
        this.fz = fz;
        rx = -fz;
        rz = fx;
        away = 0;
        float best = HIGH;
        // under a low ceiling the camera is as high as your eyes, when that gets it further away
        for (float h : new float[] {HIGH, 2.05f, 1.6f}) {
            high = h;
            for (float d = AWAY; d >= Math.max(2.6f, away + 1.2f); d -= .4f) if (free(eyeX(d), eyeY(d), eyeZ(d), .45f) && person(eyeX(d), eyeY(d), eyeZ(d), x, y, z)) { away = d; best = h; break; }
        }
        high = best;
    }

    private float eyeX(float d) { return x - fx * d; }
    private float eyeZ(float d) { return z - fz * d; }
    private float eyeY(float d) { return y + 1.5f + (high - 1.5f) * d / AWAY; }

    /** The PLAY camera in scene blocks. In a small room it is closer and sees wider. */
    private LobbyCam camera() {
        float d = away > 0 ? away : 2.6f, close = 1 - Math.min(1, d / AWAY);
        return cam(eyeX(d), eyeY(d), eyeZ(d), x, y + LOOK - .75f * close - .8f * (HIGH - high), z, FOV + 22 * close, .04f, .04f, d, .45f);
    }

    private LobbyCam cam(float ex, float ey, float ez, float tx, float ty, float tz, float fov, float shiftX, float shiftY, float focus, float blur) {
        return new LobbyCam(ex - s.originX(), ey - s.originY(), ez - s.originZ(), tx - s.originX(), ty - s.originY(), tz - s.originZ(), fov, shiftX, shiftY, focus, blur);
    }

    /** Does the camera have room around it, and no water or leaves on the lens? */
    private boolean free(float ex, float ey, float ez, float r) {
        for (int i = 0; i < 7; i++) {
            float px = ex + (i == 1 ? r : i == 2 ? -r : 0), py = ey + (i == 3 ? r : i == 4 ? -r : 0), pz = ez + (i == 5 ? r : i == 6 ? -r : 0);
            if (!solid.open(px, py, pz)) return false;
            int cx = (int) Math.floor(px), cy = (int) Math.floor(py), cz = (int) Math.floor(pz);
            if (s.inside(cx, cy, cz) && solid.meets[s.at(cx, cy, cz)] != SpawnSolid.CLEAR && solid.meets[s.at(cx, cy, cz)] != SpawnSolid.BOXES) return false;
        }
        return true;
    }

    /** Is a person there seen from this point: head, shoulders and feet? */
    private boolean person(float ex, float ey, float ez, float px, float py, float pz) {
        return solid.sees(ray, ex, ey, ez, px, py + 1.65f, pz) && solid.sees(ray, ex, ey, ez, px, py + .25f, pz)
                && solid.sees(ray, ex, ey, ez, px + rx * .3f, py + 1.1f, pz + rz * .3f) && solid.sees(ray, ex, ey, ez, px - rx * .3f, py + 1.1f, pz - rz * .3f);
    }

    private final int[] kinds = new int[64];

    /** How good the picture is from here: nothing in front of you, places for friends, something to look at, some sky. */
    private float view() {
        if (away == 0) return -40;
        float ex = eyeX(away), ey = eyeY(away), ez = eyeZ(away), score = (away / AWAY - 1) * 7, look = s.yaw * DEG;
        // what you look at when you arrive is what the owner of the server wants you to see
        score += 1.3f * (-(float) Math.sin(look) * fx + (float) Math.cos(look) * fz);
        int places = 0;
        for (float[] f : FRIENDS) {
            int n = at(x + rx * f[0] + fx * f[1], z + rz * f[0] + fz * f[1], y);
            if (n >= 0 && !stair[n] && person(ex, ey, ez, nx[n] + .5f, ny[n], nz[n] + .5f)) places++;
        }
        score += places * .55f;
        int front = 0, wall = 0, free = 0, all = 0, found = 0;
        float lamps = 0;
        for (int j = 0; j < 8; j++) for (int i = 0; i < 14; i++) {
            float u = ((i + .5f) / 7 - 1) * WIDE, v = (1 - (j + .5f) / 4) * WIDE * 9 / 16 - .02f, dx = fx + rx * u, dz = fz + rz * u, l = (float) Math.sqrt(dx * dx + dz * dz + v * v);
            float left = solid.through(ray, ex, ey, ez, dx / l, v / l, dz / l, 60, -1);
            all++;
            if (left > .5f) { free++; continue; }
            // between the camera and you, not a wall along the way
            float hit = ey + v / l * ray.at - y;
            if (ray.at < away * .8f && Math.abs(u) * ray.at / l < 1.25f && hit > .3f && hit < 2.4f) front++;
            if (ray.at < away + 5 && j < 6 && hit > .3f) wall++;
            float hx = ex + dx / l * (ray.at + .01f), hy = ey + v / l * (ray.at + .01f), hz = ez + dz / l * (ray.at + .01f);
            int cx = (int) Math.floor(hx), cy = (int) Math.floor(hy), cz = (int) Math.floor(hz);
            if (!s.inside(cx, cy, cz)) continue;
            int p = s.blocks[s.at(cx, cy, cz)];
            if (solid.lamps[p] != null) lamps += .15f;
            boolean known = false;
            for (int k = 0; k < found; k++) if (kinds[k] == p) { known = true; break; }
            if (!known && found < kinds.length) kinds[found++] = p;
        }
        float sky = free / (float) all;
        return score - 14f * front / all - 5f * wall / all + 2.2f * Math.min(1, found / 9f) + Math.min(.6f, lamps) - 3 * Math.max(0, sky - .5f) + 1.2f * Math.min(sky, .25f) / .25f;
    }

    // ------------------------------------------------------------------ friends and things

    /** Cells to scene blocks, for a place on the ground. */
    private Spot spot(float px, float py, float pz, float yaw, Vector3f sun) {
        float bx = px - s.originX(), by = py - s.originY(), bz = pz - s.originZ();
        float[] light = SpawnLight.reach(solid, sun, bx, by, bz);
        return new Spot(bx, by, bz, yaw, false, Math.min(1, light[0] + .4f * indoors[0]), light[1]);
    }

    private static float yaw(float dx, float dz) { return (float) Math.atan2(-dx, dz) / DEG; }

    /** Where a point is in the picture: {how far to the side as a part of its distance, distance}. */
    private float[] seen(float px, float pz) {
        float dx = px - eyeX(away), dz = pz - eyeZ(away), deep = dx * fx + dz * fz;
        return new float[] {(dx * rx + dz * rz) / Math.max(.1f, deep), deep};
    }

    /** Where something is in the picture: {x, z, its middle to the side, half its width, its foot, its top}. */
    private float[] mark(float px, float py, float pz, float half, float high) {
        float[] in = seen(px, pz);
        float deep = Math.max(1, in[1]), low = py - eyeY(away);
        return new float[] {px, pz, in[0], half / deep, low / deep, (low + high) / deep};
    }

    /** How much {@code m} would cover, or be covered by, what is there already; a lot when they stand in each other. */
    private static float covers(List<float[]> taken, float[] m) {
        float cost = 0;
        for (float[] t : taken) {
            if (Math.hypot(t[0] - m[0], t[1] - m[1]) < 1.15) cost += 40;
            float over = t[3] + m[3] - Math.abs(t[2] - m[2]), high = Math.min(t[5], m[5]) - Math.max(t[4], m[4]);
            if (over > 0 && high > 0) cost += 3.5f * Math.min(1.5f, over / Math.min(t[3], m[3])) * high / Math.min(t[5] - t[4], m[5] - m[4]);
        }
        return cost;
    }

    /** Eight places for friends (x, y, z, yaw), as close as the ground allows to where they look best. */
    private List<float[]> friends(List<float[]> taken) {
        List<float[]> out = new ArrayList<>();
        float ex = eyeX(away), ey = eyeY(away), ez = eyeZ(away), edge = (float) Math.tan(play.fov() * DEG / 2) * 1.16f, scale = Math.max(.45f, away / AWAY);
        for (float[] f : FRIENDS) {
            float wx = x + rx * f[0] * scale + fx * f[1] * scale, wz = z + rz * f[0] * scale + fz * f[1] * scale, best = 60;
            float[] found = null;
            for (int cx = (int) wx - 7; cx <= wx + 7; cx++) for (int cz = (int) wz - 7; cz <= wz + 7; cz++) {
                if (cx < 0 || cz < 0 || cx >= s.sizeX || cz >= s.sizeZ) continue;
                for (int n = column[cz * s.sizeX + cx]; n < column[cz * s.sizeX + cx + 1]; n++) {
                    float dy = ny[n] - y;
                    if (stair[n] || dy < -3 || dy > 3.5f) continue;
                    // not everybody in the middle of a block, where there is room
                    float px = cx + .5f, pz = cz + .5f, mx = Math.clamp(wx, cx + .3f, cx + .7f), mz = Math.clamp(wz, cz + .3f, cz + .7f);
                    if (flat(mx, mz, ny[n], .3f)) { px = mx; pz = mz; }
                    float cost = (float) Math.hypot(px - wx, pz - wz) + Math.abs(dy) * .8f + (part[n] == part[home] ? 0 : 1) + (unseen(n) ? .6f : 0);
                    if (cost >= best) continue;
                    float[] in = seen(px, pz);
                    if (in[1] < 1.5f || Math.abs(in[0]) > edge) cost += 12;
                    cost += 60 * Math.max(0, .74f - in[1] / away);
                    cost += Math.min(30, covers(taken, mark(px, ny[n], pz, .32f, 1.9f)));
                    if (cost < best && !person(ex, ey, ez, px, ny[n], pz)) cost += 9;
                    if (cost < best) { best = cost; found = new float[] {px, ny[n], pz}; }
                }
            }
            // a very small island: close together
            if (found == null) found = new float[] {x + ((out.size() & 1) == 0 ? .25f : -.25f), y, z + (out.size() / 2 & 1) * .4f - .2f};
            taken.add(mark(found[0], found[1], found[2], .32f, 1.9f));
            // half way between looking at you and at the camera
            float tx = (x + eyeX(away)) / 2 - found[0], tz = (z + eyeZ(away)) / 2 - found[2];
            out.add(new float[] {found[0], found[1], found[2], yaw(tx, tz)});
        }
        return out;
    }

    /** Puts the things on free, even ground where one sees them and can walk up to them; what finds no room is left out. */
    private List<Thing> things(List<float[]> taken) {
        List<Thing> out = new ArrayList<>();
        // the places friends like best stay free
        List<float[]> keep = new ArrayList<>(taken);
        float scale = Math.max(.55f, away / AWAY), ex = eyeX(away), ey = eyeY(away), ez = eyeZ(away), edge = (float) Math.tan(play.fov() * DEG / 2) * 1.6f;
        for (int i = 0; i < 4; i++) {
            keep.add(mark(x + (rx * FRIENDS[i][0] + fx * FRIENDS[i][1]) * scale, y, z + (rz * FRIENDS[i][0] + fz * FRIENDS[i][1]) * scale, .32f, 1.9f));
        }
        for (Want w : THINGS) {
            float wx = x + rx * w.side * scale + fx * w.back * scale, wz = z + rz * w.side * scale + fz * w.back * scale, best = 14, half = Math.max(w.w, w.d) / 2;
            Thing found = null;
            float[] mark = null;
            // on the lines and the middles of the blocks, turned in eighths: like everything else there
            for (int i = (int) (wx * 2) - 15; i <= wx * 2 + 15; i++) for (int j = (int) (wz * 2) - 15; j <= wz * 2 + 15; j++) {
                float px = i / 2f, pz = j / 2f, cost = (float) Math.hypot(px - wx, pz - wz);
                if (cost >= best) continue;
                float[] in = seen(px, pz);
                if (in[1] < 3 || Math.abs(in[0]) + half / in[1] > edge) continue;
                if (in[1] < away - .3f && Math.abs(in[0]) - half / in[1] < 1.3f / away) continue;   // never in front of you
                cost += 12 * Math.max(0, Math.abs(in[0]) + half / in[1] - .5f);   // whole in a narrow window too
                cost += 25 * Math.max(0, 1 - in[1] / away);   // the bar at the bottom covers what is closer than you
                int n = nearest(px, pz);
                if (n < 0 || part[n] != part[home]) continue;
                float[] m = mark(px, ny[n], pz, half, w.h);
                cost += covers(keep, m);
                if (cost >= best) continue;
                float ground = ny[n], turn = Math.round(yaw((x + ex) / 2 - px, (z + ez) / 2 - pz) / 22.5f) * 22.5f, dx = -(float) Math.sin(turn * DEG), dz = (float) Math.cos(turn * DEG);
                cost += Math.abs(ground - y) * 1.5f + (unseen(n) ? 1 : 0);
                float reach = w.d / 2 + (w.kind == Thing.Kind.SEAT ? .6f : .85f), ax = px + dx * reach, az = pz + dz * reach;
                int stand = at(ax, az, ground);
                if (cost >= best || stand < 0 || part[stand] != part[home] || !flat(ax, az, ground, .29f) || !stands(px, ground, pz, w, dx, dz)) continue;
                if (!solid.sees(ray, ex, ey, ez, px + dx * w.d, ground + w.h * .8f, pz + dz * w.d) || !solid.sees(ray, ex, ey, ez, px + dx * w.d, ground + .2f, pz + dz * w.d)) continue;
                best = cost;
                found = new Thing(w.kind.name().toLowerCase(Locale.ROOT) + out.size(), w.kind, px - s.originX(), ground - s.originY(), pz - s.originZ(), w.w, w.h, w.d, turn, ax - s.originX(), az - s.originZ());
                mark = m;
            }
            if (found == null) continue;
            out.add(found);
            keep.add(mark);
            taken.add(mark);
            // whoever uses it needs the room in front of it
            taken.add(new float[] {found.atX() + s.originX(), found.atZ() + s.originZ(), 99, .01f, 0, 1});
        }
        return out;
    }

    /** The ground at a point closest to your height, or -1. */
    private int nearest(float px, float pz) {
        int cx = (int) Math.floor(px), cz = (int) Math.floor(pz), best = -1;
        if (cx < 0 || cz < 0 || cx >= s.sizeX || cz >= s.sizeZ) return -1;
        for (int n = column[cz * s.sizeX + cx]; n < column[cz * s.sizeX + cx + 1]; n++) if (best < 0 || Math.abs(ny[n] - y) < Math.abs(ny[best] - y)) best = n;
        return best;
    }

    /** Even ground below the whole box, and nothing inside it. */
    private boolean stands(float px, float ground, float pz, Want w, float dx, float dz) {
        for (int i = -2; i <= 2; i++) for (int j = -1; j <= 1; j++) {
            float ox = px + dz * i * w.w * .25f + dx * j * w.d * .5f, oz = pz - dx * i * w.w * .25f + dz * j * w.d * .5f;
            int n = at(ox, oz, ground);
            if (n < 0 || stair[n] || Math.abs(ny[n] - ground) > .07f) return false;
            for (float h = .2f; h <= w.h; h += .45f) {
                if (!solid.open(ox, ground + h, oz)) return false;
                int cy = (int) Math.floor(ground + h);
                // flowers and signs inside a bench look broken
                if (s.inside((int) ox, cy, (int) oz) && ground + h > cy + .01f && cy >= ground - .01f && s.block((int) ox, cy, (int) oz) != 0 && solid.meets[s.at((int) ox, cy, (int) oz)] == SpawnSolid.CLEAR && !air((int) ox, cy, (int) oz)) return false;
            }
        }
        return true;
    }

    private boolean air(int cx, int cy, int cz) { return s.palette[s.block(cx, cy, cz)].endsWith("air"); }

    // ------------------------------------------------------------------ the way in

    /** The shortest way from beside the camera to your place; only your place when there is none. */
    private List<float[]> walk() {
        int[] from = new int[nodes], queue = new int[nodes];
        float[] length = new float[nodes];
        Arrays.fill(from, -1);
        int to = 0, best = home;
        from[queue[to++] = home] = home;
        float top = -3;
        for (int i = 0; i < to; i++) {
            int a = queue[i];
            float dx = nx[a] + .5f - x, dz = nz[a] + .5f - z, back = -(dx * fx + dz * fz), side = dx * rx + dz * rz;
            float good = -Math.abs(back - 8.4f) - Math.abs(Math.abs(side) - 3) * .8f - (side < 0 ? .5f : 0) - length[a] * .15f + 4;
            if (good > top && !stair[a]) { top = good; best = a; }
            if (length[a] > 20) continue;
            for (int d = 0; d < 4; d++) {
                int b = beside(a, d);
                if (b >= 0 && from[b] < 0) { from[b] = a; length[b] = length[a] + 1; queue[to++] = b; }
            }
        }
        List<Integer> way = new ArrayList<>();
        for (int n = best; ; n = from[n]) { way.add(n); if (n == home) break; }
        List<float[]> out = new ArrayList<>();
        for (int i = 0; i < way.size(); ) {
            int a = way.get(i), next = i + 1;
            out.add(new float[] {nx[a] + .5f - s.originX(), ny[a] - s.originY(), nz[a] + .5f - s.originZ()});
            for (int k = way.size() - 1; k > next; k--) if (straight(a, way.get(k))) { next = k; break; }
            i = next;
        }
        return out;
    }

    /** Can one walk from a to b in a straight line on even ground? */
    private boolean straight(int a, int b) {
        float dx = nx[b] - nx[a], dz = nz[b] - nz[a];
        int steps = (int) Math.ceil(Math.hypot(dx, dz) * 4);
        for (int i = 0; i <= steps; i++) if (!flat(nx[a] + .5f + dx * i / steps, nz[a] + .5f + dz * i / steps, ny[a], .3f)) return false;
        return true;
    }

    // ------------------------------------------------------------------ the other cameras

    /** Zoomed out: back and up as far as there is room, always with a free look at you. */
    private LobbyCam far() {
        float gone = 0;
        for (float t = .05f; t <= 1.001f; t += .05f) {
            float d = away + 6.4f * t, h = high + 2 * t, ex = eyeX(d), ez = eyeZ(d), ey = y + 1.5f + (h - 1.5f) * Math.min(1, away / AWAY);
            if (!free(ex, ey, ez, .45f) || !person(ex, ey, ez, x, y, z)) break;
            gone = t;
        }
        float d = away + 6.4f * gone, ey = y + 1.5f + (high + 2 * gone - 1.5f) * Math.min(1, away / AWAY);
        return cam(eyeX(d), ey, eyeZ(d), x, play.ty() + s.originY() + .3f * gone, z, play.fov() + 2 * gone, .02f, .03f, d, .45f - .2f * gone);
    }

    /** Close to you, a bit from the side, where the camera has room. */
    private LobbyCam wardrobe() {
        LobbyCam found = null;
        for (float d = 4.28f; d >= 2; d -= .57f) for (int turn : new int[] {-18, 18, -8, 8, -32, 32, -50, 50}) {
            float c = (float) Math.cos(turn * DEG), n = (float) Math.sin(turn * DEG), dx = -fx * c + rx * n, dz = -fz * c + rz * n, ex = x + dx * d, ez = z + dz * d;
            float fov = 2 * (float) Math.atan(Math.tan(23.5 * DEG) * 4.28 / d) / DEG;
            if (found == null) found = cam(ex, y + 1.35f, ez, x, y + 1.02f, z, fov, 0, .32f, d, .8f);
            if (free(ex, y + 1.35f, ez, .3f) && person(ex, y + 1.35f, ez, x, y, z)) return cam(ex, y + 1.35f, ez, x, y + 1.02f, z, fov, 0, .32f, d, .8f);
        }
        return found;
    }

    /** High above the place, where nothing is between there and your camera. */
    private LobbyCam intro(LobbyCam far) {
        float px = play.ex() + s.originX(), py = play.ey() + s.originY(), pz = play.ez() + s.originZ();
        for (float[] c : new float[][] {{26, 42, 4}, {26, 42, -4}, {18, 42, 10}, {18, 42, -10}, {12, 38, 2}, {4, 34, 0}}) {
            float ex = x - fx * c[0] + rx * c[2], ey = y + c[1], ez = z - fz * c[0] + rz * c[2];
            if (!solid.sees(ray, ex, ey, ez, px, py, pz)) continue;
            float tx = x + fx * 9, tz = z + fz * 9, dx = tx - ex, dy = y - ey, dz = tz - ez;
            return cam(ex, ey, ez, tx, y, tz, 54, 0, 0, (float) Math.sqrt(dx * dx + dy * dy + dz * dz), .5f);
        }
        return out(far);
    }

    /** Under a roof: only a little further away than the zoomed-out view. */
    private static LobbyCam out(LobbyCam far) { return new LobbyCam(far.ex(), far.ey(), far.ez(), far.tx(), far.ty(), far.tz(), Math.min(74, far.fov() + 12), 0, 0, far.focus(), .5f); }

    /** Is there open sky above this point? */
    private boolean above(float px, float py, float pz) { return solid.arrive(ray, px, py, pz, 0, 1, 0, 200) > .6f; }

    // ------------------------------------------------------------------ light and air

    /**
     * Where the sun stands: high at noon, low in the morning and evening, a high moon at night; behind the camera to one side
     * (in the morning rather in the east), where it reaches you and your friends best.
     */
    private Vector3f sun(List<float[]> places) {
        int time = Math.floorMod(s.time, 24000);
        boolean day = time < 13000 || time > 23000;
        float high = day ? 33 + 21 * (float) Math.max(0, Math.sin(Math.PI * time / 12000)) : 46, best = -9;
        Vector3f found = null;
        for (int turn : new int[] {44, -44, 28, -28, 62, -62, 85, -85}) for (int more = 0; more <= 14; more += 14) {
            float c = (float) Math.cos(turn * DEG), n = (float) Math.sin(turn * DEG), dx = -fx * c + rx * n, dz = -fz * c + rz * n, up = (float) Math.sin((high + more) * DEG), flat = (float) Math.cos((high + more) * DEG);
            Vector3f sun = new Vector3f(dx * flat, up, dz * flat);
            float score = -Math.abs(Math.abs(turn) - 44) * .012f - more * .02f;
            if (day && s.sky) score += dx * (time < 6000 || time > 23000 ? .3f : -.3f);
            score += 2.5f * SpawnLight.reach(solid, sun, x - s.originX(), y - s.originY(), z - s.originZ())[1];
            for (float[] p : places) score += .4f * SpawnLight.reach(solid, sun, p[0] - s.originX(), p[1] - s.originY(), p[2] - s.originZ())[1];
            if (score > best) { best = score; found = sun; }
        }
        return found;
    }

    /** The lamps that light people and glow: the strongest and closest ones, the lantern next to you first. */
    private List<Fire> fires(Fire lantern) {
        List<float[]> all = SpawnLight.lamps(solid);
        all.sort(Comparator.comparingDouble(l -> -l[3] / (1 + (sq(l[0] - x) + sq(l[1] - y) + sq(l[2] - z)) / 90)));
        List<Fire> out = new ArrayList<>();
        if (lantern != null) out.add(lantern);
        for (float[] l : all) {
            if (out.size() >= 24) break;
            float fx = l[0] - s.originX(), fy = l[1] - s.originY(), fz = l[2] - s.originZ();
            if (l[3] < .1f || out.stream().anyMatch(f -> sq(f.x() - fx) + sq(f.y() - fy) + sq(f.z() - fz) < 1.2f)) continue;
            // white lamps colour people less than a flame does
            out.add(new Fire(fx, fy, fz, l[3] * indoors[1] * (l[4] > 0 ? .6f : 1)));
        }
        return out;
    }

    private static float sq(float v) { return v * v; }

    /** What drifts around you: what the blocks close by suggest. */
    private String air(boolean open) {
        int snow = 0, cherry = 0, leaves = 0, green = 0, fires = 0, nether = 0, cx = (int) x, cy = (int) y, cz = (int) z;
        for (int j = Math.max(0, cy - 4); j < Math.min(s.sizeY, cy + 14); j++) for (int k = Math.max(0, cz - 16); k < Math.min(s.sizeZ, cz + 16); k++) for (int i = Math.max(0, cx - 16); i < Math.min(s.sizeX, cx + 16); i++) {
            String n = s.palette[s.blocks[s.at(i, j, k)]];
            if (n.endsWith("air")) continue;
            if (n.contains("snow") && !n.contains("snowy=false") && !n.contains("snowy=true")) snow++;
            else if (n.contains("cherry_leaves")) cherry++;
            else if (n.contains("leaves")) leaves++;
            else if (n.contains("grass") || n.contains("fern") || n.contains("moss")) green++;
            else if (n.contains("campfire") && !n.contains("lit=false")) fires++;
            else if (n.contains("netherrack") || n.contains("basalt") || n.contains("blackstone") || n.contains("soul_s") || n.contains("nylium")) nether++;
        }
        int time = Math.floorMod(s.time, 24000);
        if (open && snow > 60) return "snow";
        if (open && cherry > 30) return "petals";
        if (!s.sky && nether > 100) return "ash";
        if (fires > 0) return "embers";
        if (open && green + leaves > 80 && time > 12500 && time < 23500) return "fireflies";
        return open && leaves > 250 ? "leaves" : "dust";
    }

    /** Under a roof hardly any; outside enough to let the edge of what was saved fade into the sky. */
    private float haze(boolean open) {
        if (!open) return .0005f;
        int edge = 0;
        for (int n = 0; n < nodes; n++) {
            int border = Math.min(Math.min(nx[n], nz[n]), Math.min(s.sizeX - 1 - nx[n], s.sizeZ - 1 - nz[n]));
            if (border < 3 && Math.abs(ny[n] - y) < 8 && !unseen(n)) edge++;
        }
        return .003f + .005f * Math.min(1, edge * 1.6f / (6 * (s.sizeX + s.sizeZ)));
    }
}
