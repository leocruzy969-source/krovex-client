package com.krovex.client.packmaker;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * "Your skin as your totem": the small 3D figure with a player's skin, as an item model. The one source for both places
 * that use it: the Pack Maker writes {@link #model} into a pack, the Skin Totem module has the same model in the mod
 * jar (assets/krovex-client/models/item/skin_totem*.json, written by tools/SkinTotemModels.java from this class).
 * The skin itself is the model's texture, 64 x 64, in the layout every player skin has. No Minecraft classes.
 */
public final class TotemFigure {
    private TotemFigure() {}

    /** A skin made ready by {@link #skin}: 64 x 64 pixels (ARGB) and whether its arms are slim. */
    public record Skin(int[] px, boolean slim) {}

    /** Size of one skin pixel, in sixteenths of a block: the head a little bigger than life, so a small icon still shows who it is. */
    private static final double HEAD = .74, REST = .41;
    /** The arms are lifted this much, like the totem's. A step every version since 1.21.4 can load. */
    private static final double LIFT = 22.5;

    /**
     * A cuboid with one part of the skin on it: corners in model units, (u, v) = its place on the skin, w h d = its size
     * in skin pixels, turned by {@code angle} round the z axis at (ox, oy). {@code outer} = the second layer.
     */
    record Box(double x0, double y0, double z0, double x1, double y1, double z1, int u, int v, int w, int h, int d,
               double angle, double ox, double oy, boolean outer) {
        /** Skin pixels {u0, v0, u1, v1} of a side, the way a model file wants them (left to right and top to bottom seen from outside). */
        int[] uv(int side) {
            return switch (side) {
                case SOUTH -> new int[] {u + d, v + d, u + d + w, v + d + h};
                case WEST -> new int[] {u, v + d, u + d, v + d + h};
                case EAST -> new int[] {u + d + w, v + d, u + 2 * d + w, v + d + h};
                case NORTH -> new int[] {u + 2 * d + w, v + d, u + 2 * d + 2 * w, v + d + h};
                case UP -> new int[] {u + d, v, u + d + w, v + d};
                default -> new int[] {u + d + w, v + d, u + d + 2 * w, v};
            };
        }
    }

    static final int NORTH = 0, SOUTH = 1, WEST = 2, EAST = 3, UP = 4, DOWN = 5;
    private static final String[] SIDES = {"north", "south", "west", "east", "up", "down"};

    /** The figure, looking south (the side an item shows in a slot and in the middle of the pop). */
    static List<Box> boxes(boolean slim) {
        List<Box> l = new ArrayList<>();
        double body = 12 * REST, legs = 12 * REST, bottom = (16 - legs - body - 8 * HEAD) / 2;
        double hip = bottom + legs, neck = hip + body, edge = 4 * REST, arm = (slim ? 3 : 4) * REST;
        // every second layer stands out by its own amount: two of them in one plane would flicker where they meet
        add(l, 8 - 4 * HEAD, neck, 8 * HEAD, HEAD, 0, 0, 32, 0, 8, 8, 8, .5, 0, 0, 0);
        add(l, 8 - edge, hip, 8 * REST, REST, 16, 16, 16, 32, 8, 12, 4, .28, 0, 0, 0);
        double turn = neck - .4 * REST;
        add(l, 8 - edge - arm, turn - 12 * REST, arm, REST, 40, 16, 40, 32, slim ? 3 : 4, 12, 4, .22, -LIFT, 8 - edge, turn);
        add(l, 8 + edge, turn - 12 * REST, arm, REST, 32, 48, 48, 48, slim ? 3 : 4, 12, 4, .22, LIFT, 8 + edge, turn);
        add(l, 8 - edge, bottom, 4 * REST, REST, 0, 16, 0, 32, 4, 12, 4, .25, 0, 0, 0);
        add(l, 8, bottom, 4 * REST, REST, 16, 48, 0, 48, 4, 12, 4, .19, 0, 0, 0);
        return l;
    }

    /** One body part and its second layer, {@code grow} skin pixels bigger on every side. */
    private static void add(List<Box> l, double x, double y, double width, double px, int u, int v, int u2, int v2, int w, int h, int d,
                            double grow, double angle, double ox, double oy) {
        double z = 8 - d * px / 2, g = grow * px;
        l.add(new Box(x, y, z, x + width, y + h * px, z + d * px, u, v, w, h, d, angle, ox, oy, false));
        l.add(new Box(x - g, y - g, z - g, x + width + g, y + h * px + g, z + d * px + g, u2, v2, w, h, d, angle, ox, oy, true));
    }

    // ------------------------------------------------------------------ model files

    /** Where the figure sits in each place an item can be: rotation, translation, scale. Left hands mirror the right ones. */
    static final Map<String, double[]> PLACES = places(
            "gui", new double[] {8, -24, 0, 0, 0, 0, .94},
            "ground", new double[] {0, 0, 0, 0, 2, 0, .5},
            "fixed", new double[] {0, 180, 0, 0, 0, 0, 1},
            "head", new double[] {0, 180, 0, 0, 13, 7, 1},
            "thirdperson_righthand", new double[] {72, 180, 0, 0, 2, 4.5, .55},
            "firstperson_righthand", new double[] {0, -20, 0, 0, 4, 0, .6});

    private static Map<String, double[]> places(Object... kv) {
        Map<String, double[]> m = new java.util.LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) m.put((String) kv[i], (double[]) kv[i + 1]);
        return m;
    }

    /** The item model. {@code texture}: the skin's name, {@code fp} / {@code tp}: held size in first and third person (1 = normal). */
    public static Map<String, Object> model(boolean slim, String texture, double fp, double tp) {
        List<Object> elements = new ArrayList<>();
        for (Box b : boxes(slim)) {
            Map<String, Object> faces = Recipe.obj();
            for (int s = 0; s < 6; s++) {
                int[] uv = b.uv(s);
                faces.put(SIDES[s], Recipe.obj("uv", nums(uv[0] / 4.0, uv[1] / 4.0, uv[2] / 4.0, uv[3] / 4.0), "texture", "#skin"));
            }
            Map<String, Object> e = Recipe.obj("from", nums(b.x0, b.y0, b.z0), "to", nums(b.x1, b.y1, b.z1));
            if (b.angle != 0) e.put("rotation", Recipe.obj("origin", nums(b.ox, b.oy, 8), "axis", "z", "angle", b.angle));
            e.put("faces", faces);
            elements.add(e);
        }
        Map<String, Object> display = Recipe.obj();
        PLACES.forEach((place, p) -> {
            double s = p[6] * (place.startsWith("first") ? fp : place.startsWith("third") ? tp : 1);
            display.put(place, Recipe.obj("rotation", nums(p[0], p[1], p[2]), "translation", nums(p[3], p[4], p[5]), "scale", nums(s, s, s)));
        });
        return Recipe.obj("gui_light", "front", "textures", Recipe.obj("skin", texture, "particle", texture), "display", display, "elements", elements);
    }

    /** The item definition (assets/.../items/...) that shows a model. */
    public static Map<String, Object> item(String model) {
        return Recipe.obj("model", Recipe.obj("type", "minecraft:model", "model", model));
    }

    static final String PICTURE = "totem_of_undying_skin";

    /** Everything a pack needs for it: the model, the item that shows it and the skin. {@code root}: "" or the pack's folder in its zip. */
    static List<PackBuilder.PackFile> files(String root, Skin skin, double fp, double tp) {
        String a = root + "assets/minecraft/";
        Img img = new Img(64, 64);
        System.arraycopy(skin.px(), 0, img.px, 0, img.px.length);
        return List.of(json(a + "models/item/totem_of_undying.json", model(skin.slim(), "minecraft:item/" + PICTURE, fp, tp)),
                json(a + "items/totem_of_undying.json", item("minecraft:item/totem_of_undying")),
                new PackBuilder.PackFile(a + "textures/item/" + PICTURE + ".png", null, img));
    }

    private static PackBuilder.PackFile json(String path, Object o) {
        return new PackBuilder.PackFile(path, Recipe.jsonPretty(o).getBytes(java.nio.charset.StandardCharsets.UTF_8), null);
    }

    private static List<Object> nums(double... v) {
        List<Object> o = new ArrayList<>();
        for (double x : v) o.add(Recipe.fixed(x, 4));
        return o;
    }

    // ------------------------------------------------------------------ the skin

    /**
     * A skin of any size as the 64 x 64 picture the model uses, or null when it is none: HD skins are scaled down, old
     * 64 x 32 ones get their left arm and leg, the first layer never has holes. {@code outer} false = without the second layer.
     */
    public static int[] skin(int[] px, int w, int h, boolean outer) {
        int k = w / 64;
        if (k < 1 || w != k * 64 || h != k * 64 && h != k * 32 || px.length < w * h) return null;
        boolean old = h == k * 32;
        int[] o = new int[64 * 64];
        for (int y = 0; y < (old ? 32 : 64); y++)
            for (int x = 0; x < 64; x++) o[y * 64 + x] = px[(y * k + k / 2) * w + x * k + k / 2];
        if (old) { mirror(o, 40, 16, 32, 48); mirror(o, 0, 16, 16, 48); }
        boolean hat = false;                                 // old skins without a hat have it filled with one solid colour
        for (int y = 0; y < 16; y++) for (int x = 32; x < 64; x++) hat |= o[y * 64 + x] >>> 24 < 128;
        for (int y = 0; y < 64; y++)
            for (int x = 0; x < 64; x++) {
                boolean second = y < 16 ? x >= 32 : y >= 32 && y < 48 || y >= 48 && (x < 16 || x >= 48);
                int i = y * 64 + x;
                if (!second) o[i] |= 0xFF000000;
                else if (!outer || y < 16 && old && !hat || o[i] >>> 24 < 26) o[i] = 0;
            }
        return o;
    }

    /** An arm or leg of an old skin, mirrored to the place of the other one: sides swapped, every side turned round. */
    private static void mirror(int[] o, int u, int v, int tu, int tv) {
        int[][] parts = {{4, 0, 4, 4, 4}, {8, 0, 4, 4, 8}, {0, 4, 4, 12, 8}, {4, 4, 4, 12, 4}, {8, 4, 4, 12, 0}, {12, 4, 4, 12, 12}};
        for (int[] p : parts)
            for (int y = 0; y < p[3]; y++)
                for (int x = 0; x < p[2]; x++) o[(tv + p[1] + y) * 64 + tu + p[4] + p[2] - 1 - x] = o[(v + p[1] + y) * 64 + u + p[0] + x];
    }

    // ------------------------------------------------------------------ a picture of it

    /** The figure as it looks in an inventory slot, {@code size} x {@code size}, for the Pack Maker's preview and cover. */
    public static Img picture(Skin of, int size) {
        int[] skin = of.px();
        Img out = new Img(size, size);
        double[] at = PLACES.get("gui");
        List<Box> boxes = boxes(of.slim());
        int ss = 4;
        for (int y = 0; y < size; y++)
            for (int x = 0; x < size; x++) {
                double r = 0, g = 0, b = 0;
                int n = 0;
                for (int s = 0; s < ss * ss; s++) {
                    double[] from = {(x + (s % ss + .5) / ss) * 16 / size - 8, 8 - (y + (s / ss + .5) / ss) * 16 / size, 40}, dir = {0, 0, -1};
                    place(at, from, dir);
                    int c = trace(skin, boxes, from, dir);
                    if (c == 0) continue;
                    n++;
                    r += c >> 16 & 255;
                    g += c >> 8 & 255;
                    b += c & 255;
                }
                if (n > 0) out.set(x, y, n * 255 / (ss * ss) << 24 | (int) (r / n) << 16 | (int) (g / n) << 8 | (int) (b / n));
            }
        return out;
    }

    /** Takes a ray from the view into the model: the opposite of a display transform. */
    static void place(double[] p, double[] from, double[] dir) {
        for (int i = 0; i < 3; i++) from[i] = from[i] - p[3 + i];
        for (double[] v : new double[][] {from, dir}) {
            turn(v, 1, 2, -p[0]);
            turn(v, 2, 0, -p[1]);
            turn(v, 0, 1, -p[2]);
            for (int i = 0; i < 3; i++) v[i] /= p[6];
        }
        for (int i = 0; i < 3; i++) from[i] += 8;
    }

    static void turn(double[] v, int a, int b, double degrees) {
        double c = Math.cos(Math.toRadians(degrees)), s = Math.sin(Math.toRadians(degrees)), x = v[a], y = v[b];
        v[a] = x * c - y * s;
        v[b] = x * s + y * c;
    }

    /** What a ray hits first, shaded by side, or 0. */
    static int trace(int[] skin, List<Box> boxes, double[] from, double[] dir) {
        double best = Double.MAX_VALUE;
        int found = 0;
        for (Box b : boxes) {
            double[] o = {from[0] - b.ox, from[1] - b.oy, from[2]}, d = dir.clone();
            if (b.angle != 0) { turn(o, 0, 1, -b.angle); turn(d, 0, 1, -b.angle); }
            double[] lo = {b.x0 - b.ox, b.y0 - b.oy, b.z0}, hi = {b.x1 - b.ox, b.y1 - b.oy, b.z1};
            for (int s = 0; s < 6; s++) {
                int axis = s < 2 ? 2 : s < 4 ? 0 : 1;
                boolean high = s == SOUTH || s == EAST || s == UP;
                if (high ? d[axis] >= 0 : d[axis] <= 0) continue;          // seen from behind
                double t = ((high ? hi : lo)[axis] - o[axis]) / d[axis];
                if (t <= 0 || t >= best) continue;
                double x = (o[0] + d[0] * t - lo[0]) / (hi[0] - lo[0]), y = (o[1] + d[1] * t - lo[1]) / (hi[1] - lo[1]),
                        z = (o[2] + d[2] * t - lo[2]) / (hi[2] - lo[2]);
                double across = switch (s) { case NORTH -> 1 - x; case WEST -> z; case EAST -> 1 - z; default -> x; };
                double down = switch (s) { case UP -> z; case DOWN -> 1 - z; default -> 1 - y; };
                if (across < 0 || across >= 1 || down < 0 || down >= 1) continue;
                int[] uv = b.uv(s);
                int c = skin[texel(uv[1], uv[3], down) * 64 + texel(uv[0], uv[2], across)];
                if (c >>> 24 < 26) continue;
                best = t;
                double light = switch (s) { case UP -> 1; case SOUTH, NORTH -> .96; case DOWN -> .55; default -> .74; };
                found = 0xFF000000 | (int) ((c >> 16 & 255) * light) << 16 | (int) ((c >> 8 & 255) * light) << 8 | (int) ((c & 255) * light);
            }
        }
        return found;
    }

    private static int texel(int from, int to, double k) { return to > from ? from + (int) ((to - from) * k) : from - 1 - (int) ((from - to) * k); }
}
