package com.krovex.client.lobby.place;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.krovex.client.lobby.LobbyFiles;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * Reads blockstates and block models of the packs in use, the way the game does: variants, multipart, weights, parents,
 * element rotation, uvlock. No game objects, so it also runs outside the game. A model that is missing or broken gives nothing.
 */
final class SpawnModels {
    static final int DOWN = 0, UP = 1, NORTH = 2, SOUTH = 3, WEST = 4, EAST = 5;     // the other side is always n ^ 1
    static final int[][] STEP = {{0, -1, 0}, {0, 1, 0}, {0, 0, -1}, {0, 0, 1}, {-1, 0, 0}, {1, 0, 0}};
    private static final List<String> SIDES = List.of("down", "up", "north", "south", "west", "east");
    /** Which ends (x, y, z: 0 = from, 1 = to) the four corners of a side have, counter-clockwise from the front. */
    private static final int[][][] CORNERS = {
            {{0, 0, 1}, {0, 0, 0}, {1, 0, 0}, {1, 0, 1}}, {{0, 1, 0}, {0, 1, 1}, {1, 1, 1}, {1, 1, 0}},
            {{1, 1, 0}, {1, 0, 0}, {0, 0, 0}, {0, 1, 0}}, {{0, 1, 1}, {0, 0, 1}, {1, 0, 1}, {1, 1, 1}},
            {{0, 1, 0}, {0, 0, 0}, {0, 0, 1}, {0, 1, 1}}, {{1, 1, 1}, {1, 0, 1}, {1, 0, 0}, {1, 1, 0}}};

    /** One face of a block model, in blocks inside its own block. */
    static final class Face {
        /** x, y, z of the four corners, counter-clockwise from the front; u, v in 0..1 of the picture. */
        final float[] at = new float[12], uv = new float[8];
        /** Name like "minecraft:block/stone". */
        String picture;
        /** The model's tint index, -1 = none. */
        int tint = -1;
        /** Hidden when a full block is on this side, -1 = never. */
        int cull = -1;
        /** Shines by itself (the model says so). */
        boolean shines;

        Vector3f normal() {
            Vector3f a = new Vector3f(at[3] - at[0], at[4] - at[1], at[5] - at[2]), b = new Vector3f(at[9] - at[0], at[10] - at[1], at[11] - at[2]);
            Vector3f n = a.cross(b);
            return n.lengthSquared() < 1e-12f ? n.zero() : n.normalize();
        }
    }

    /** One of these is shown, by its weight. A block is made of one or more such parts. */
    record Part(Face[][] looks, int[] weights, int total) {}

    private record Side(int side, float[] uv, int turn, String picture, int cull, int tint) {}
    private record Element(float[] from, float[] to, float[] middle, Matrix3f turn, boolean shines, List<Side> sides) {}
    private record Model(Map<String, String> pictures, List<Element> elements) {}

    private static final Model NOTHING = new Model(Map.of(), List.of());

    private final LobbyFiles files;
    private final Map<String, JsonObject> states = new ConcurrentHashMap<>();
    private final Map<String, Model> models = new ConcurrentHashMap<>();
    private final Map<String, Face[]> baked = new ConcurrentHashMap<>();

    SpawnModels(LobbyFiles files) { this.files = files; }

    /** The parts of a block; {@code id} = "minecraft:oak_stairs", {@code props} = its state. Empty when it has no model. */
    List<Part> parts(String id, Map<String, String> props) {
        List<Part> out = new ArrayList<>();
        try {
            JsonObject file = states.computeIfAbsent(id, k -> json(space(k), "blockstates/" + path(k) + ".json"));
            if (file.has("variants")) {
                JsonElement best = null;
                int most = -1;
                for (var e : file.getAsJsonObject("variants").entrySet()) {
                    int fits = fits(e.getKey(), props);
                    if (fits > most) { most = fits; best = e.getValue(); }
                }
                if (best != null) add(out, best);
            }
            if (file.has("multipart")) for (JsonElement e : file.getAsJsonArray("multipart")) {
                JsonObject o = e.getAsJsonObject();
                if (!o.has("when") || when(o.getAsJsonObject("when"), props)) add(out, o.get("apply"));
            }
        } catch (RuntimeException e) {
            out.clear();                                   // a broken file in some pack
        }
        return out;
    }

    /** How many properties of a variant's name the state has; -1 when one is different. A property the state does not name counts as fitting, but less. */
    private static int fits(String variant, Map<String, String> props) {
        int n = 0;
        for (String pair : variant.split(",")) {
            int eq = pair.indexOf('=');
            if (eq < 0) continue;
            String is = props.get(pair.substring(0, eq));
            if (is == null) continue;
            if (!is.equals(pair.substring(eq + 1))) return -1;
            n++;
        }
        return n;
    }

    private static boolean when(JsonObject o, Map<String, String> props) {
        for (var e : o.entrySet()) {
            if (e.getValue().isJsonArray()) {
                boolean any = e.getKey().equals("OR"), found = !any;
                for (JsonElement x : e.getValue().getAsJsonArray()) if (when(x.getAsJsonObject(), props) == any) { found = any; break; }
                if (!found) return false;
                continue;
            }
            String is = props.get(e.getKey()), wanted = e.getValue().getAsString();
            boolean not = wanted.startsWith("!");
            if (is == null || List.of((not ? wanted.substring(1) : wanted).split("\\|")).contains(is) == not) return false;
        }
        return true;
    }

    private void add(List<Part> out, JsonElement apply) {
        JsonArray list;
        if (apply.isJsonArray()) list = apply.getAsJsonArray();
        else (list = new JsonArray()).add(apply);
        List<Face[]> looks = new ArrayList<>();
        int[] weights = new int[list.size()];
        int total = 0;
        for (int i = 0; i < weights.length; i++) {
            JsonObject o = list.get(i).getAsJsonObject();
            looks.add(baked(o.get("model").getAsString(), number(o, "x", 0), number(o, "y", 0), number(o, "z", 0), o.has("uvlock") && o.get("uvlock").getAsBoolean()));
            total += weights[i] = Math.max(1, number(o, "weight", 1));
        }
        if (total > 0) out.add(new Part(looks.toArray(new Face[0][]), weights, total));
    }

    private static int number(JsonObject o, String key, int otherwise) { return o.has(key) ? o.get(key).getAsInt() : otherwise; }

    private Face[] baked(String name, int x, int y, int z, boolean lock) {
        String key = name + ' ' + x + ' ' + y + ' ' + z + ' ' + lock;
        Face[] done = baked.get(key);
        if (done != null) return done;
        Model m = model(name, 0);
        Matrix3f turn = turn(x, y, z);
        List<Face> out = new ArrayList<>();
        for (Element e : m.elements) for (Side s : e.sides) {
            String picture = picture(m, s.picture);
            if (picture != null) out.add(bake(e, s, picture, turn, lock));
        }
        done = out.toArray(new Face[0]);
        baked.put(key, done);
        return done;
    }

    /** How a blockstate turns a model: clockwise seen from the end of each axis, x first. */
    static Matrix3f turn(int x, int y, int z) {
        return new Matrix3f().rotateZ((float) Math.toRadians(-z)).rotateY((float) Math.toRadians(-y)).rotateX((float) Math.toRadians(-x));
    }

    private static Face bake(Element e, Side s, String picture, Matrix3f turn, boolean lock) {
        Face f = new Face();
        f.picture = picture;
        f.tint = s.tint;
        f.cull = s.cull < 0 ? -1 : turned(s.cull, turn);
        f.shines = e.shines;
        Vector3f p = new Vector3f();
        int to = turned(s.side, turn);
        for (int k = 0; k < 4; k++) {
            int[] c = CORNERS[s.side][k];
            p.set(c[0] == 0 ? e.from[0] : e.to[0], c[1] == 0 ? e.from[1] : e.to[1], c[2] == 0 ? e.from[2] : e.to[2]);
            if (e.turn != null) e.turn.transform(p.sub(e.middle[0], e.middle[1], e.middle[2])).add(e.middle[0], e.middle[1], e.middle[2]);
            turn.transform(p.sub(.5f, .5f, .5f)).add(.5f, .5f, .5f);
            f.at[k * 3] = clean(p.x);
            f.at[k * 3 + 1] = clean(p.y);
            f.at[k * 3 + 2] = clean(p.z);
            int i = (k + s.turn) % 4;
            float u = s.uv[i < 2 ? 0 : 2], v = s.uv[i == 0 || i == 3 ? 1 : 3];
            if (lock) {
                // the picture stays upright in the world: back to the point of the block it was for, turn that, look again
                turn.transform(lift(s.side, u, v, p).sub(.5f, .5f, .5f)).add(.5f, .5f, .5f);
                u = across(to, p);
                v = down(to, p);
            }
            f.uv[k * 2] = Math.clamp(clean(u), 0, 1);
            f.uv[k * 2 + 1] = Math.clamp(clean(v), 0, 1);
        }
        return f;
    }

    /** Turning leaves crumbs behind; blocks count in 1/16 and what lies on the edge must lie exactly there. */
    private static float clean(float v) {
        float n = Math.round(v * 64) / 64f;
        return Math.abs(n - v) < 1e-5f ? n : v;
    }

    static int turned(int side, Matrix3f turn) {
        Vector3f n = turn.transform(new Vector3f(STEP[side][0], STEP[side][1], STEP[side][2]));
        return nearest(n);
    }

    static int nearest(Vector3f n) {
        int best = 0;
        float most = -9;
        for (int d = 0; d < 6; d++) {
            float dot = n.x * STEP[d][0] + n.y * STEP[d][1] + n.z * STEP[d][2];
            if (dot > most) { most = dot; best = d; }
        }
        return best;
    }

    /** Where a point of the block lies on the picture of a side, when nothing else is said. */
    static float across(int side, Vector3f p) {
        return switch (side) { case NORTH -> 1 - p.x; case WEST -> p.z; case EAST -> 1 - p.z; default -> p.x; };
    }

    static float down(int side, Vector3f p) {
        return switch (side) { case DOWN -> 1 - p.z; case UP -> p.z; default -> 1 - p.y; };
    }

    static Vector3f lift(int side, float u, float v, Vector3f to) {
        return switch (side) {
            case DOWN -> to.set(u, 0, 1 - v);
            case UP -> to.set(u, 1, v);
            case NORTH -> to.set(1 - u, 1 - v, 0);
            case SOUTH -> to.set(u, 1 - v, 1);
            case WEST -> to.set(0, 1 - v, u);
            default -> to.set(1, 1 - v, 1 - u);
        };
    }

    // ------------------------------------------------------------------ files

    static String space(String id) { int c = id.indexOf(':'); return c < 0 ? "minecraft" : id.substring(0, c); }
    static String path(String id) { return id.substring(id.indexOf(':') + 1); }

    private JsonObject json(String space, String path) {
        try (InputStream in = files.open(space, path)) {
            if (in == null) return new JsonObject();
            return JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (IOException | RuntimeException e) {
            return new JsonObject();
        }
    }

    private Model model(String name, int depth) {
        String id = space(name) + ':' + path(name);
        Model done = models.get(id);
        if (done != null) return done;
        Model m = NOTHING;
        try {
            JsonObject o = json(space(id), "models/" + path(id) + ".json");
            Model parent = depth < 24 && o.has("parent") ? model(o.get("parent").getAsString(), depth + 1) : NOTHING;
            Map<String, String> pictures = new HashMap<>(parent.pictures);
            if (o.has("textures")) for (var e : o.getAsJsonObject("textures").entrySet()) {
                JsonElement v = e.getValue();
                if (v.isJsonObject()) v = v.getAsJsonObject().get("sprite");
                if (v != null) pictures.put(e.getKey(), v.getAsString());
            }
            List<Element> elements = parent.elements;
            if (o.has("elements")) {
                elements = new ArrayList<>();
                for (JsonElement e : o.getAsJsonArray("elements")) elements.add(element(e.getAsJsonObject()));
            }
            m = new Model(pictures, elements);
        } catch (RuntimeException e) {
            m = NOTHING;
        }
        models.put(id, m);
        return m;
    }

    /** Follows "#side" to a real name; null when it leads nowhere. */
    private static String picture(Model m, String name) {
        for (int i = 0; name != null && i < 24; i++) {
            if (!name.startsWith("#")) {
                String plain = m.pictures.get(name);       // old packs leave the # out
                if (plain == null || name.indexOf('/') >= 0) return space(name) + ':' + path(name);
                name = plain;
                continue;
            }
            name = m.pictures.get(name.substring(1));
        }
        return null;
    }

    private static Element element(JsonObject o) {
        float[] from = three(o.getAsJsonArray("from")), to = three(o.getAsJsonArray("to")), middle = null;
        Matrix3f turn = null;
        if (o.has("rotation")) {
            JsonObject r = o.getAsJsonObject("rotation");
            middle = r.has("origin") ? three(r.getAsJsonArray("origin")) : new float[] {.5f, .5f, .5f};
            turn = new Matrix3f();
            if (r.has("axis")) {
                float a = (float) Math.toRadians(r.has("angle") ? r.get("angle").getAsFloat() : 0);
                switch (r.get("axis").getAsString()) { case "x" -> turn.rotationX(a); case "y" -> turn.rotationY(a); default -> turn.rotationZ(a); }
            } else {
                turn.rotationZYX(angle(r, "z"), angle(r, "y"), angle(r, "x"));
            }
            if (r.has("rescale") && r.get("rescale").getAsBoolean()) {
                float[] s = new float[3];
                for (int i = 0; i < 3; i++) {
                    Vector3f v = turn.transform(new Vector3f(i == 0 ? 1 : 0, i == 1 ? 1 : 0, i == 2 ? 1 : 0)).absolute();
                    s[i] = 1 / Math.max(v.x, Math.max(v.y, v.z));
                }
                turn.scale(s[0], s[1], s[2]);
            }
        }
        List<Side> sides = new ArrayList<>();
        for (var e : o.getAsJsonObject("faces").entrySet()) {
            int side = SIDES.indexOf(e.getKey());
            JsonObject f = e.getValue().getAsJsonObject();
            if (side < 0 || !f.has("texture")) continue;
            float[] uv;
            if (f.has("uv")) {
                JsonArray a = f.getAsJsonArray("uv");
                uv = new float[] {a.get(0).getAsFloat() / 16, a.get(1).getAsFloat() / 16, a.get(2).getAsFloat() / 16, a.get(3).getAsFloat() / 16};
            } else uv = uv(side, from, to);
            String cull = f.has("cullface") ? f.get("cullface").getAsString() : "";
            sides.add(new Side(side, uv, Math.floorMod(number(f, "rotation", 0) / 90, 4), f.get("texture").getAsString(), cull.equals("bottom") ? DOWN : SIDES.indexOf(cull), number(f, "tintindex", -1)));
        }
        return new Element(from, to, middle, turn, number(o, "light_emission", 0) > 7, sides);
    }

    private static float angle(JsonObject o, String key) { return o.has(key) ? (float) Math.toRadians(o.get(key).getAsFloat()) : 0; }
    private static float[] three(JsonArray a) { return new float[] {a.get(0).getAsFloat() / 16, a.get(1).getAsFloat() / 16, a.get(2).getAsFloat() / 16}; }

    private static float[] uv(int side, float[] from, float[] to) {
        Vector3f a = new Vector3f(from[0], from[1], from[2]), b = new Vector3f(to[0], to[1], to[2]);
        float u0 = across(side, a), u1 = across(side, b), v0 = down(side, a), v1 = down(side, b);
        return new float[] {Math.min(u0, u1), Math.min(v0, v1), Math.max(u0, u1), Math.max(v0, v1)};
    }

    // ------------------------------------------------------------------ boxes like the game's own chest, bed and sign models

    /** A box of a "{@code texW} x {@code texH}" picture that is unfolded from {@code u, v}: {@code b} = x, y, z, w, h, d in 1/16, {@code grow} on every side; {@code m} brings it into the block (in blocks). */
    static void box(List<Face> out, String picture, int texW, int texH, float u, float v, Matrix4f m, float grow, float... b) {
        float x0 = b[0] - grow, y0 = b[1] - grow, z0 = b[2] - grow, x1 = b[0] + b[3] + grow, y1 = b[1] + b[4] + grow, z1 = b[2] + b[5] + grow, w = b[3], h = b[4], d = b[5];
        float[][] c = {{x0, y0, z0}, {x1, y0, z0}, {x1, y1, z0}, {x0, y1, z0}, {x0, y0, z1}, {x1, y0, z1}, {x1, y1, z1}, {x0, y1, z1}};
        float j = u, k = u + d, l = k + w, n = l + d, p = v, q = v + d, r = q + h;
        float[] west = {j, q, k, r}, north = {k, q, l, r}, east = {l, q, n, r}, south = {n, q, n + w, r};
        // of a wide picture only the left square can be used: the far sides look like the near ones
        int side = Math.min(texW, texH);
        if (n > side) east = west;
        if (n + w > side) south = north;
        float[] top = {k, p, l, q}, low = l + w > side ? top : new float[] {l, q, l + w, p};
        int[][] at = {{5, 4, 0, 1}, {2, 3, 7, 6}, {0, 4, 7, 3}, {1, 0, 3, 2}, {5, 1, 2, 6}, {4, 5, 6, 7}};
        float[][] uv = {top, low, west, north, east, south};
        for (int i = 0; i < 6; i++) {
            if (i < 2 ? w * d == 0 : i == 2 || i == 4 ? h * d == 0 : w * h == 0) continue;
            if (d == 0 && i == 5 || w == 0 && i == 4 || h == 0 && i == 1) continue;     // flat: one side is enough
            Face f = new Face();
            f.picture = picture;
            Vector3f t = new Vector3f();
            for (int e = 0; e < 4; e++) {
                float[] a = c[at[i][e]];
                m.transformPosition(a[0] / 16, a[1] / 16, a[2] / 16, t);
                f.at[e * 3] = clean(t.x);
                f.at[e * 3 + 1] = clean(t.y);
                f.at[e * 3 + 2] = clean(t.z);
                f.uv[e * 2] = uv[i][e == 0 || e == 3 ? 2 : 0] / side;
                f.uv[e * 2 + 1] = uv[i][e < 2 ? 1 : 3] / side;
            }
            Vector3f middle = m.transformPosition((x0 + x1) / 32, (y0 + y1) / 32, (z0 + z1) / 32, new Vector3f());
            Vector3f normal = f.normal();
            if (normal.x * (f.at[0] - middle.x) + normal.y * (f.at[1] - middle.y) + normal.z * (f.at[2] - middle.z) < -1e-6f) flip(f);
            out.add(f);
        }
    }

    /** Lets a face look the other way. */
    static void flip(Face f) {
        for (int i = 0; i < 3; i++) { float t = f.at[3 + i]; f.at[3 + i] = f.at[9 + i]; f.at[9 + i] = t; }
        for (int i = 0; i < 2; i++) { float t = f.uv[2 + i]; f.uv[2 + i] = f.uv[6 + i]; f.uv[6 + i] = t; }
    }
}
