package com.krovex.client.lobby;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.krovex.client.lobby.things.Thing;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.joml.Vector3f;

/**
 * One place the lobby can be in. The built-in ones are read from {@code assets/krovex-client/lobby/<key>/scene.json} (spots,
 * cameras, light) next to {@code mesh.bin} (blocks with their baked light), both made by tools/lobby (Blender); the spawn of a
 * server is made by {@code lobby.place}. The sky above is always the player's own Krovex sky. See {@link LobbyPlaces}.
 */
public final class LobbyScene {
    /** Every built-in scene, in the order of the chooser. Saved by key. */
    public static final String[] KEYS = {"campfire", "cherry", "village", "cave", "arena"};
    public static final String[] LABELS = {"Campfire", "Cherry Grove", "Snowy Village", "Lush Cave", "Arena"};
    public static final String[] LINES = {"A camp by the lake at night", "Pink trees over a small shrine", "Lit windows in the snow",
            "Glow berries under an open sky", "The spawn of a duel arena"};

    /** Where somebody stands (or sits); yaw in degrees, 0 = looking south (+z), 90 = west, like the game. */
    public record Spot(float x, float y, float z, float yaw, boolean sit, float sky, float sun) {}
    /** A fire or lamp that lights people: place and strength (1 = campfire). */
    public record Fire(float x, float y, float z, float strength) {}

    public final String key;
    /** Direction TO the sun or moon (unit); the baked light uses the same. */
    public final Vector3f sun;
    /** Your place, and the places of friends (closest first; at least 7). */
    public final Spot you;
    public final List<Spot> spots;
    /** The way you walk in when the scene opens (points on the ground; the last is your place). */
    public final List<float[]> walk;
    public final List<Fire> fires;
    /** How bright each of {@link #fires} is now: 1 = as baked, 0 = switched off, above 1 = stirred. Things change it, people and the renderer read it (render thread). */
    public final float[] fireLevel;
    /** What one can use here. */
    public final List<Thing> things;
    /** Play = the normal view; far = zoomed out with the wheel; wardrobe = you fill the height; intro = high above, where the camera comes from. */
    public final LobbyCam play, far, wardrobe, intro;
    /** What drifts in the air: embers, petals, snow, fireflies, dust. */
    public final String air;
    /** Haze per block (0 = none) toward the sky's horizon colour. */
    public final float haze;
    /** Floors nobody sees but one stands on (the barrier blocks of a server spawn): each {x0, z0, x1, z1, y} in scene blocks, y = its top. */
    public final List<float[]> floors;

    /** Without invisible floors. */
    public LobbyScene(String key, Vector3f sun, Spot you, List<Spot> spots, List<float[]> walk, List<Fire> fires, List<Thing> things,
                      LobbyCam play, LobbyCam far, LobbyCam wardrobe, LobbyCam intro, String air, float haze) {
        this(key, sun, you, spots, walk, fires, things, play, far, wardrobe, intro, air, haze, List.of());
    }

    /** From numbers. {@code spots} at least 7, best 8; {@code sun} is made a unit vector. */
    public LobbyScene(String key, Vector3f sun, Spot you, List<Spot> spots, List<float[]> walk, List<Fire> fires, List<Thing> things,
                      LobbyCam play, LobbyCam far, LobbyCam wardrobe, LobbyCam intro, String air, float haze, List<float[]> floors) {
        this.key = key;
        this.sun = new Vector3f(sun).normalize();
        this.you = you;
        this.spots = List.copyOf(spots);
        this.walk = List.copyOf(walk);
        this.fires = List.copyOf(fires);
        fireLevel = new float[fires.size()];
        java.util.Arrays.fill(fireLevel, 1);
        this.things = List.copyOf(things);
        this.play = play;
        this.far = far;
        this.wardrobe = wardrobe;
        this.intro = intro;
        this.air = air;
        this.haze = haze;
        this.floors = List.copyOf(floors);
    }

    /** Does something at this spot stand on a floor nobody sees? */
    public boolean unseen(float x, float y, float z) {
        for (float[] f : floors) if (Math.abs(f[4] - y) < .1f && x >= f[0] && x <= f[2] && z >= f[1] && z <= f[3]) return true;
        return false;
    }

    /** From a scene.json. */
    public static LobbyScene read(String key, InputStream in) throws IOException {
        JsonObject o = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
        float[] s = floats(o.get("sun"));
        List<Spot> spots = new ArrayList<>();
        for (JsonElement e : o.getAsJsonArray("spots")) spots.add(spot(e.getAsJsonObject()));
        List<float[]> walk = new ArrayList<>();
        for (JsonElement e : o.getAsJsonArray("walk")) walk.add(floats(e));
        List<Fire> fires = new ArrayList<>();
        for (JsonElement e : o.getAsJsonArray("fires")) { float[] f = floats(e); fires.add(new Fire(f[0], f[1], f[2], f[3])); }
        List<Thing> things = new ArrayList<>();
        if (o.has("things")) for (JsonElement e : o.getAsJsonArray("things")) {
            Thing t = thing(things.size(), e.getAsJsonObject());
            if (t != null) things.add(t);
        }
        return new LobbyScene(key, new Vector3f(s[0], s[1], s[2]), spot(o.getAsJsonObject("you")), spots, walk, fires, things,
                cam(o.getAsJsonObject("play")), cam(o.getAsJsonObject("far")), cam(o.getAsJsonObject("wardrobe")), cam(o.getAsJsonObject("intro")), o.get("air").getAsString(), o.get("haze").getAsFloat());
    }

    private static final Map<String, LobbyScene> LOADED = new HashMap<>();

    public static int index(String key) {
        for (int i = 0; i < KEYS.length; i++) if (KEYS[i].equals(key)) return i;
        return 0;
    }

    /** The scene's data; null when its file is missing or broken. */
    public static synchronized LobbyScene get(String key) {
        if (LOADED.containsKey(key)) return LOADED.get(key);
        LobbyScene s = null;
        try (InputStream in = LobbyScene.class.getResourceAsStream("/assets/krovex-client/lobby/" + key + "/scene.json")) {
            if (in != null) s = read(key, in);
        } catch (IOException | RuntimeException e) {
            org.slf4j.LoggerFactory.getLogger("krovex-client").warn("Lobby scene {} cannot be read", key, e);
        }
        LOADED.put(key, s);
        return s;
    }

    /**
     * Light on a surface of a person, as the same three layers the blocks carry: {sky, sun, fire}, each 0..1 (fire up to 2).
     * {@code at} gives how much sky and sun reach that place.
     */
    public float[] light(Spot at, float x, float y, float z, float nx, float ny, float nz) {
        float sky = at.sky() * (.62f + .38f * ny * (ny > 0 ? 1 : .55f));
        float d = nx * sun.x + ny * sun.y + nz * sun.z, warm = 0;
        for (int i = 0; i < fires.size(); i++) {
            Fire f = fires.get(i);
            float dx = f.x() - x, dy = f.y() - y, dz = f.z() - z, d2 = dx * dx + dy * dy + dz * dz;
            if (d2 > 200) continue;
            float len = (float) Math.sqrt(d2) + 1e-3f, face = (nx * dx + ny * dy + nz * dz) / len;
            warm += fireLevel[i] * f.strength() * (.18f + .82f * Math.max(0, face)) * 2.2f / (1 + .55f * d2);
        }
        return new float[] {sky, at.sun() * Math.max(0, d), Math.min(2, warm)};
    }

    private static float[] floats(JsonElement e) {
        JsonArray a = e.getAsJsonArray();
        float[] f = new float[a.size()];
        for (int i = 0; i < f.length; i++) f[i] = a.get(i).getAsFloat();
        return f;
    }

    private static Spot spot(JsonObject o) {
        float[] p = floats(o.get("pos"));
        return new Spot(p[0], p[1], p[2], o.get("yaw").getAsFloat(), o.has("sit") && o.get("sit").getAsBoolean(),
                o.has("sky") ? o.get("sky").getAsFloat() : 1, o.has("sun") ? o.get("sun").getAsFloat() : 1);
    }

    /** {"kind": "bell", "pos": [x, y, z], "size": [w, h, d], "yaw": 0, "at": [x, z]}; null for a kind this version does not know. */
    private static Thing thing(int number, JsonObject o) {
        Thing.Kind kind = Thing.Kind.of(o.get("kind").getAsString());
        if (kind == null) return null;
        float[] p = floats(o.get("pos")), s = floats(o.get("size")), at = floats(o.get("at"));
        return new Thing(o.get("kind").getAsString() + number, kind, p[0], p[1], p[2], s[0], s[1], s[2], o.has("yaw") ? o.get("yaw").getAsFloat() : 0, at[0], at[1]);
    }

    private static LobbyCam cam(JsonObject o) {
        float[] e = floats(o.get("eye")), t = floats(o.get("target"));
        float[] s = o.has("shift") ? floats(o.get("shift")) : new float[2];
        return new LobbyCam(e[0], e[1], e[2], t[0], t[1], t[2], o.get("fov").getAsFloat(), s[0], s[1], o.get("focus").getAsFloat(), o.get("blur").getAsFloat());
    }
}
