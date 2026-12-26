package com.krovex.client.gui.kx.screens.intro;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.util.ArrayList;
import java.util.List;

/**
 * film.json of one loading screen film (assets/krovex-client/intro/KEY). Places and sizes are shares of the 16:9 picture
 * (x right, y down), times are seconds. Numbers out of range are clamped, parts that make no sense are left out, and a file
 * that cannot be used at all gives null (the drawn intro plays then). No Minecraft classes: the offline player runs it too.
 */
public final class FilmSpec {
    public enum Role { BASE, PROG, LIGHT }

    /** One LOOP picture. {@code order} is only there for PROG and may be null (everything lights up together). */
    public record Layer(String file, Role role, String order, int tint, float strength, float x, float y, float w, float h,
                        float breathe, float breatheLength, float breathePhase,
                        float moveX, float moveY, float moveLength, float movePhase, float rest) {
        public boolean whole() { return x == 0 && y == 0 && w == 1 && h == 1; }
    }

    /** Ripples of the pictures (water, haze) inside a part of the picture. */
    public record Warp(float x, float y, float w, float h, float ampX, float ampY, float waveX, float waveY, float speed, float soft) {}

    /** A group of particles. {@code size} is a share of the picture's WIDTH, {@code rise} picture heights a second. */
    public record Dots(int n, float x, float y, float w, float h, float sizeMin, float sizeMax, float riseMin, float riseMax,
                       float drift, int tint, float alpha, float twinkle) {}

    public static final int MAX_LAYERS = 9, MAX_DOTS = 120;

    public final float fps, fade;
    /** How many frames in/ and out/ have (0 = that part is not there). */
    public final int in, out;
    /** The thin loading line: middle height and width; {@code lineW} 0 = none. */
    public final float lineY, lineW;
    /** The game draws KROVEX / CLIENT itself, with its middle at {@code wordY}. */
    public final boolean word;
    public final float wordY;
    /** In drawing order; the first one is always the base. */
    public final List<Layer> layers;
    public final List<Warp> warps;
    public final List<Dots> dots;
    /** All particles together. */
    public final int dotCount;
    public final float driftX, driftPush;

    private FilmSpec(JsonObject o) {
        fps = num(o, "fps", 30, 10, 60);
        in = (int) num(o, "in", 0, 0, 120);
        out = (int) num(o, "out", 0, 0, 90);
        fade = num(o, "fade", .35f, .15f, .8f);
        JsonObject line = object(o, "line");
        lineY = line == null ? 0 : num(line, "y", .9f, 0, 1);
        lineW = line == null ? 0 : num(line, "w", .12f, 0, 1);
        word = o.has("word") && o.get("word").isJsonPrimitive() && o.get("word").getAsBoolean();
        wordY = num(o, "wordY", .78f, 0, 1);

        List<Layer> ls = new ArrayList<>();
        for (JsonObject l : objects(o, "layers")) {
            String file = file(l, "file"), role = text(l, "role");
            if (file == null || ls.size() >= MAX_LAYERS) continue;
            Role r = "base".equals(role) ? Role.BASE : "prog".equals(role) ? Role.PROG : Role.LIGHT;
            if ((r == Role.BASE) != ls.isEmpty()) continue;              // exactly one base, and it lies at the bottom
            float[] rect = rect(l), br = nums(l, "breathe", 0, 5, 0), mv = nums(l, "move", 0, 0, 8, 0);
            if (r == Role.BASE) rect = new float[] {0, 0, 1, 1};
            ls.add(new Layer(file, r, r == Role.PROG ? file(l, "order") : null, colour(l, "tint"), num(l, "strength", 1, 0, 2),
                    rect[0], rect[1], rect[2], rect[3],
                    Math.clamp(br[0], 0, 1), Math.clamp(br[1], .5f, 600), br[2],
                    Math.clamp(mv[0], -.2f, .2f), Math.clamp(mv[1], -.2f, .2f), Math.clamp(mv[2], .5f, 600), mv[3],
                    num(l, "rest", 1, 0, 2)));
        }
        layers = List.copyOf(ls);

        List<Warp> ws = new ArrayList<>();
        for (JsonObject w : objects(o, "warps")) {
            if (ws.size() >= 4) break;
            float[] r = rect(w), amp = nums(w, "amp", 0, 0), wave = nums(w, "wave", .3f, .08f);
            ws.add(new Warp(r[0], r[1], r[2], r[3], Math.clamp(amp[0], -.03f, .03f), Math.clamp(amp[1], -.03f, .03f),
                    Math.clamp(wave[0], .03f, 10), Math.clamp(wave[1], .05f, 10), num(w, "speed", .5f, -4, 4), num(w, "soft", .05f, .001f, 1)));
        }
        warps = List.copyOf(ws);

        List<Dots> ds = new ArrayList<>();
        int left = MAX_DOTS;
        for (JsonObject d : objects(o, "dots")) {
            int n = Math.min(left, (int) num(d, "n", 0, 0, MAX_DOTS));
            if (n <= 0) continue;
            left -= n;
            float[] r = rect(d), size = nums(d, "size", .003f, .006f), rise = nums(d, "rise", .01f, .03f);
            ds.add(new Dots(n, r[0], r[1], r[2], r[3], Math.clamp(size[0], .0005f, .2f), Math.clamp(size[1], .0005f, .2f),
                    Math.clamp(rise[0], -.5f, .5f), Math.clamp(rise[1], -.5f, .5f), num(d, "drift", 0, 0, .2f), colour(d, "tint"),
                    num(d, "alpha", .6f, 0, 1), num(d, "twinkle", 0, 0, 60)));
        }
        dots = List.copyOf(ds);
        dotCount = MAX_DOTS - left;

        float[] drift = nums(o, "drift", 0, 0);
        driftX = Math.clamp(drift[0], -.006f, .006f);
        driftPush = Math.clamp(drift[1], 0, .02f);
    }

    /** null = not usable. */
    public static FilmSpec parse(String json) {
        try {
            JsonElement e = JsonParser.parseString(json);
            if (!e.isJsonObject()) return null;
            FilmSpec s = new FilmSpec(e.getAsJsonObject());
            return s.layers.isEmpty() ? null : s;
        } catch (RuntimeException e) { return null; }
    }

    public float inSeconds() { return in / fps; }
    public float outSeconds() { return out / fps; }

    /** in/000.jpg, out/017.jpg ... */
    public static String frame(boolean out, int n) { return (out ? "out/" : "in/") + (n < 10 ? "00" : n < 100 ? "0" : "") + n + ".jpg"; }

    // ---------------------------------------------------------------- reading

    private static float num(JsonObject o, String key, float or, float min, float max) { return Math.clamp(value(o.get(key), or), min, max); }

    private static float value(JsonElement e, float or) {
        if (e == null || !e.isJsonPrimitive()) return or;
        try {
            float v = e.getAsFloat();
            return Float.isFinite(v) ? v : or;
        } catch (NumberFormatException x) { return or; }
    }

    private static float[] nums(JsonObject o, String key, float... or) {
        float[] v = or.clone();
        if (o.get(key) instanceof JsonArray a) for (int i = 0; i < v.length && i < a.size(); i++) v[i] = value(a.get(i), or[i]);
        return v;
    }

    private static float[] rect(JsonObject o) {
        float[] r = nums(o, "rect", 0, 0, 1, 1);
        r[0] = Math.clamp(r[0], -1, 2);
        r[1] = Math.clamp(r[1], -1, 2);
        r[2] = Math.clamp(r[2], .005f, 3);
        r[3] = Math.clamp(r[3], .005f, 3);
        return r;
    }

    private static String text(JsonObject o, String key) {
        return o.get(key) != null && o.get(key).isJsonPrimitive() ? o.get(key).getAsString() : null;
    }

    /** A plain file name of this film, nothing that leads anywhere else. */
    private static String file(JsonObject o, String key) {
        String s = text(o, key);
        return s != null && s.matches("[a-z0-9_-]{1,60}\\.(jpg|png)") ? s : null;
    }

    /** "#RRGGBB", white when missing. */
    private static int colour(JsonObject o, String key) {
        String s = text(o, key);
        return s != null && s.matches("#[0-9a-fA-F]{6}") ? Integer.parseInt(s.substring(1), 16) : 0xFFFFFF;
    }

    private static JsonObject object(JsonObject o, String key) { return o.get(key) instanceof JsonObject v ? v : null; }

    private static List<JsonObject> objects(JsonObject o, String key) {
        List<JsonObject> l = new ArrayList<>();
        if (o.get(key) instanceof JsonArray a) for (JsonElement e : a) if (e instanceof JsonObject v) l.add(v);
        return l;
    }
}
