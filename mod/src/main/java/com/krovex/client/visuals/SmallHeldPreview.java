package com.krovex.client.visuals;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.util.Identifier;
import org.joml.Quaternionf;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/**
 * The Small Held Items settings preview: draws the item in your hand the way the pack would, without loading the pack.
 * It reads the item's first-person display settings twice, from the game and from the pack files inside the mod, and
 * replaces the one with the other around the item's drawing. Picture only, on your screen.
 */
public final class SmallHeldPreview {
    private SmallHeldPreview() {}

    /** One display entry of a model: rotation in degrees, translation in blocks, scale. */
    private record Display(float[] rotation, float[] translation, float[] scale) {}
    private record Pair(Display game, Display pack) {}

    private static final Map<String, Pair> CACHE = new HashMap<>();

    public static void apply(MatrixStack matrices, ItemStack stack, boolean leftHanded) {
        Identifier item = Registries.ITEM.getId(stack.getItem());
        Pair p = CACHE.computeIfAbsent(item + (leftHanded ? "#l" : "#r"), k -> read(item, leftHanded));
        if (p.game() == null || p.pack() == null) return;
        Display g = p.game(), s = p.pack();
        float side = leftHanded ? -1 : 1;
        // the game will apply its own settings after this: undo them, then apply the pack's
        matrices.translate(side * s.translation()[0], s.translation()[1], s.translation()[2]);
        matrices.multiply(rotation(s, side));
        matrices.scale(s.scale()[0] / safe(g.scale()[0]), s.scale()[1] / safe(g.scale()[1]), s.scale()[2] / safe(g.scale()[2]));
        matrices.multiply(rotation(g, side).conjugate());
        matrices.translate(-side * g.translation()[0], -g.translation()[1], -g.translation()[2]);
    }

    private static float safe(float v) { return Math.abs(v) < 1e-4f ? 1 : v; }

    private static Quaternionf rotation(Display d, float side) {
        float rad = (float) (Math.PI / 180);
        return new Quaternionf().rotationXYZ(d.rotation()[0] * rad, side * d.rotation()[1] * rad, side * d.rotation()[2] * rad);
    }

    private static Pair read(Identifier item, boolean left) {
        try {
            Identifier model = model(item);
            return new Pair(display(model, left, false, 0), display(model, left, true, 0));
        } catch (RuntimeException e) {
            return new Pair(null, null);
        }
    }

    /** The model an item is held as. */
    private static Identifier model(Identifier item) {
        Identifier inHand = Identifier.of(item.getNamespace(), "item/" + item.getPath() + "_in_hand");
        if (json(inHand, false) != null) return inHand;                          // trident, spyglass, spears
        JsonObject def = object(resource(Identifier.of(item.getNamespace(), "items/" + item.getPath() + ".json")));
        if (def != null && def.get("model") instanceof JsonObject m) {
            for (String key : new String[] {"model", "base"})
                if (m.get(key) != null && m.get(key).isJsonPrimitive()) return Identifier.of(m.get(key).getAsString());
        }
        return Identifier.of(item.getNamespace(), "item/" + item.getPath());     // shields, bows and other switching items
    }

    private static Display display(Identifier model, boolean left, boolean pack, int depth) {
        if (depth > 16) return null;
        JsonObject json = json(model, pack);
        if (json == null) return null;
        if (json.get("display") instanceof JsonObject d) {
            JsonElement e = left ? d.get("firstperson_lefthand") : null;
            if (e == null) e = d.get("firstperson_righthand");
            if (e instanceof JsonObject o)
                return new Display(vector(o, "rotation", 0, 1), vector(o, "translation", 0, 1 / 16f), vector(o, "scale", 1, 1));
        }
        JsonElement parent = json.get("parent");
        return parent == null ? null : display(Identifier.of(parent.getAsString()), left, pack, depth + 1);
    }

    private static float[] vector(JsonObject o, String key, float fallback, float factor) {
        float[] v = {fallback, fallback, fallback};
        if (o.get(key) instanceof JsonArray a) for (int i = 0; i < 3 && i < a.size(); i++) v[i] = a.get(i).getAsFloat() * factor;
        return v;
    }

    /** A model file; with {@code pack} the pack's own file wins over the game's. */
    private static JsonObject json(Identifier model, boolean pack) {
        String path = "models/" + model.getPath() + ".json";
        if (pack) {
            InputStream in = SmallHeldPreview.class.getResourceAsStream(
                    "/resourcepacks/small_held_items/assets/" + model.getNamespace() + "/" + path);
            if (in != null) return object(in);
        }
        return object(resource(Identifier.of(model.getNamespace(), path)));
    }

    private static InputStream resource(Identifier id) {
        try {
            var found = MinecraftClient.getInstance().getResourceManager().getResource(id);
            return found.isPresent() ? found.get().getInputStream() : null;
        } catch (java.io.IOException e) {
            return null;
        }
    }

    private static JsonObject object(InputStream in) {
        if (in == null) return null;
        try (Reader r = new InputStreamReader(in, StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(r).getAsJsonObject();
        } catch (java.io.IOException | RuntimeException e) {
            return null;
        }
    }
}
