package com.krovex.client.features.anim;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.slf4j.LoggerFactory;

import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;

/**
 * An animation made in Blender (assets/krovex-client/player_anims, one JSON per style): keys for some of the six parts, as the
 * angles and origins of Minecraft's own player model looking straight ahead, right-handed. Eating, drinking, holding a map,
 * boats and riding use them. All files are read once, away from the drawing; a missing or broken one counts as Vanilla.
 */
public final class AnimClip {
    /** File names and style names of the five kinds, in the order of the mixer's slots from EAT on. Saved by index: only append. */
    static final String[] KINDS = {"eat", "drink", "map", "boat", "ride"};
    public static final String[] EAT = {"Vanilla", "Natural bites", "Big bites", "Two hands"};
    public static final String[] DRINK = {"Vanilla", "Sip", "Head back", "Bottoms up"};
    public static final String[] MAP = {"Vanilla", "Both hands", "Reading", "One hand"};
    public static final String[] BOAT = {"Vanilla", "Rowing", "Strong strokes", "Relaxed"};
    public static final String[] RIDE = {"Vanilla", "Reins", "Jockey", "One hand"};
    private static final int[] STYLES = {EAT.length, DRINK.length, MAP.length, BOAT.length, RIDE.length};

    private static final String[] PARTS = {"body", "head", "right_arm", "left_arm", "right_leg", "left_leg"};
    static final Vector3f[] PIVOT = {new Vector3f(), new Vector3f(), new Vector3f(-5, 2, 0), new Vector3f(5, 2, 0), new Vector3f(-1.9f, 12, 0), new Vector3f(1.9f, 12, 0)};

    private static final AnimClip[][] CLIPS = new AnimClip[KINDS.length][];
    private static volatile boolean ready;
    private static boolean asked;

    /** Starts reading the files, once; until they are there the new kinds look like Minecraft. */
    public static synchronized void prepare() {
        if (asked) return;
        asked = true;
        Thread t = new Thread(AnimClip::readAll, "Krovex player animations");
        t.setDaemon(true);
        t.start();
    }

    static void readAll() {
        for (int k = 0; k < KINDS.length; k++) {
            AnimClip[] row = new AnimClip[STYLES[k]];
            for (int s = 1; s < row.length; s++) {
                String file = "/assets/krovex-client/player_anims/" + KINDS[k] + "_" + s + ".json";
                try (var in = AnimClip.class.getResourceAsStream(file)) {
                    if (in == null) throw new IllegalArgumentException("not there");
                    row[s] = new AnimClip(new InputStreamReader(in, StandardCharsets.UTF_8));
                } catch (Exception e) {
                    LoggerFactory.getLogger("krovex-client").warn("Player animation {} is not used: {}", file, e.toString());
                }
            }
            CLIPS[k] = row;
        }
        ready = true;
    }

    /** The clip of a slot's style, or null for Vanilla. */
    static AnimClip of(int slot, int style) {
        int k = slot - AnimMixer.EAT;
        return !ready || k < 0 || k >= CLIPS.length || style <= 0 || style >= CLIPS[k].length ? null : CLIPS[k][style];
    }

    /** Seconds this style takes to come in and go out again. */
    public static float fade(int slot, int style) {
        AnimClip c = of(slot, style);
        return c == null ? .15f : c.in;
    }

    /** This style is there and is not Vanilla. */
    public static boolean there(int slot, int style) { return of(slot, style) != null; }

    // ------------------------------------------------------------------ one clip

    final float length, in;
    private final boolean loop;
    /** Which parts this clip moves. */
    final boolean[] has = new boolean[6];
    /** The other hand is held up in front too (two hands on the food or the map), not just hanging or on the back. */
    final boolean helps;
    private final float[][] turnAt = new float[6][], posAt = new float[6][];
    private final Quaternionf[][] turns = new Quaternionf[6][];
    private final Vector3f[][] spots = new Vector3f[6][];

    AnimClip(Reader json) {
        JsonObject o = JsonParser.parseReader(json).getAsJsonObject();
        length = good(o.get("length").getAsFloat());
        if (length < .05f || length > 60) throw new IllegalArgumentException("length " + length);
        loop = !o.has("loop") || o.get("loop").getAsBoolean();
        in = o.has("in") ? Math.clamp(good(o.get("in").getAsFloat()), .05f, 1) : .15f;
        JsonObject tracks = o.getAsJsonObject("tracks");
        for (int i = 0; i < 6; i++) {
            JsonObject part = tracks.getAsJsonObject(PARTS[i]);
            if (part == null) continue;
            float[][] rot = keys(part.getAsJsonArray("rot")), pos = keys(part.getAsJsonArray("pos"));
            if (rot != null) {
                turnAt[i] = new float[rot.length];
                turns[i] = new Quaternionf[rot.length];
                for (int k = 0; k < rot.length; k++) {
                    turnAt[i][k] = rot[k][0];
                    turns[i][k] = new Quaternionf().rotationZYX(rot[k][3], rot[k][2], rot[k][1]);
                }
            }
            if (pos != null) {
                posAt[i] = new float[pos.length];
                spots[i] = new Vector3f[pos.length];
                for (int k = 0; k < pos.length; k++) {
                    posAt[i][k] = pos[k][0];
                    spots[i][k] = new Vector3f(pos[k][1], pos[k][2], pos[k][3]);
                }
            }
            has[i] = rot != null || pos != null;
        }
        helps = turns[AnimPose.LEFT_ARM] != null && turns[AnimPose.LEFT_ARM][0].transform(new Vector3f(1, 9, 0)).z < -5;
    }

    private static float[][] keys(JsonArray a) {
        if (a == null || a.isEmpty()) return null;
        float[][] out = new float[a.size()][4];
        for (int k = 0; k < out.length; k++) {
            JsonArray q = a.get(k).getAsJsonArray();
            for (int c = 0; c < 4; c++) out[k][c] = good(q.get(c).getAsFloat());
            if (k > 0 && out[k][0] <= out[k - 1][0]) throw new IllegalArgumentException("keys out of order");
        }
        return out;
    }

    private static float good(float v) {
        if (!Float.isFinite(v)) throw new IllegalArgumentException("not a number");
        return v;
    }

    /** The whole figure {@code t} seconds in; parts the clip leaves alone hang straight, moved along by the torso. */
    void pose(AnimPose p, float t) {
        t = loop ? t - (float) Math.floor(t / length) * length : Math.clamp(t, 0, length);
        for (int i = 0; i < 6; i++) {
            p.length[i] = 1;
            p.at[i].set(PIVOT[i]);
            p.turn[i].identity();
            if (turns[i] != null) {
                int k = before(turnAt[i], t);
                p.turn[i].set(turns[i][k]);
                if (k + 1 < turns[i].length) p.turn[i].slerp(turns[i][k + 1], part(turnAt[i], k, t)).normalize();
            }
            if (spots[i] != null) {
                int k = before(posAt[i], t);
                Vector3f a = spots[i][k], b = k + 1 < spots[i].length ? spots[i][k + 1] : a;
                float u = part(posAt[i], k, t);
                p.at[i].add(a.x + (b.x - a.x) * u, a.y + (b.y - a.y) * u, a.z + (b.z - a.z) * u);
            } else if (i <= AnimPose.LEFT_ARM && turns[AnimPose.BODY] != null) {        // no origin given: the torso turns about the hips and takes it along
                Quaternionf q = p.turn[AnimPose.BODY];
                Vector3f v = p.at[i].sub(0, 12, 0);
                if (i > 0 && spots[AnimPose.BODY] != null) q.transform(v.add(0, 12, 0)).add(p.at[AnimPose.BODY]);
                else q.transform(v).add(0, 12, 0);
            }
        }
    }

    private static int before(float[] at, float t) {
        int lo = 0, hi = at.length - 1;
        while (lo < hi) { int m = (lo + hi + 1) >>> 1; if (at[m] <= t) lo = m; else hi = m - 1; }
        return lo;
    }

    private static float part(float[] at, int k, float t) {
        return k + 1 >= at.length ? 0 : Math.clamp((t - at[k]) / (at[k + 1] - at[k]), 0, 1);
    }
}
