package com.krovex.client.features;

import com.krovex.client.gui.kx.menu.ModuleSpecs;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.RenderLayers;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.entity.Entity;
import net.minecraft.entity.ItemEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.text.Text;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * Loot Beams: a soft beam of light over dropped items, in the colour of their rarity. Drawn like Clean Explosions as plain
 * see-through quads in the world: walls hide them and the game's fog fades them. They hang on the item itself, not on the
 * item renderer, so mods that draw dropped items their own way make no difference.
 */
public final class LootBeams {
    private LootBeams() {}

    public static final String ID = "loot-beams";
    public static final String[] SHOW = {"All items", "Uncommon and up", "Rare and up", "Only epic"};
    public static final String[] COLOURS = {"Rarity", "Theme", "Custom"};

    /** The line under the module's preview. */
    public static final String NOTE = "Uncommon is yellow, rare blue and epic purple. Enchanted items count as rare. Walls hide the beams, so they never tell you about items behind something.";

    /** Another mod already does this: then this module does nothing (see OtherMods). */
    private static final boolean TAKEN = FabricLoader.getInstance().isModLoaded("lootbeams") || FabricLoader.getInstance().isModLoaded("loot_beams");

    public static boolean taken() { return TAKEN; }

    private static final int MAX = 64;

    /** The module's settings, in order. */
    public static void controls(List<ModuleSpecs.Control> l) {
        l.add(new ModuleSpecs.Pick("Show for", "show", SHOW, 1));
        l.add(new ModuleSpecs.Flag("Diamonds and netherite too", "ores", true));
        l.add(new ModuleSpecs.Pick("Colour", "colour", COLOURS));
        l.add(ModuleSpecs.pickerFor("colour", COLOURS));
        l.add(new ModuleSpecs.Slider("Height", "height", .5, 5, 2, .25, v -> (v == Math.rint(v) ? String.valueOf(Math.round(v)) : String.valueOf(v)) + (v == 1 ? " block" : " blocks")));
        l.add(new ModuleSpecs.Slider("Strength", "strength", .2, 1, .8, .05, ModuleSpecs::pct));
        l.add(new ModuleSpecs.Slider("Show up to", "range", 8, 48, 32, 4, v -> Math.round(v) + " blocks"));
        l.add(new ModuleSpecs.Flag("Glow on the ground", "ground", true));
        l.add(new ModuleSpecs.Flag("Small sparks", "sparks", true));
    }

    /** A dropped item with a beam. {@code grown} = seconds since it came to rest. */
    static final class Beam {
        final ItemEntity item;
        int rgb, tier;
        float grown;
        boolean hidden;                                    // another beam stands on the same spot
        double x, y, z;
        Beam(ItemEntity item) { this.item = item; }
    }

    private static final Int2ObjectOpenHashMap<Beam> known = new Int2ObjectOpenHashMap<>();
    private static List<Beam> shown = List.of();
    private static ClientWorld world;
    private static long lastFrame;
    private static int ticks;
    private static boolean failed;

    /** Once at start. */
    public static void register() {
        if (TAKEN) return;
        try {
            WorldRenderEvents.END_MAIN.register(context -> {
                if (!shown.isEmpty()) frame(context.worldState().cameraRenderState.pos, context.consumers());
            });
        } catch (Throwable t) {
            fail(t);
        }
    }

    private static void fail(Throwable t) {
        clear();
        if (failed) return;
        failed = true;
        org.slf4j.LoggerFactory.getLogger("krovex-client").warn("Loot Beams is off until the next start: {}", t.toString());
    }

    private static void clear() {
        known.clear();
        shown = List.of();
    }

    // ------------------------------------------------------------------ which items

    /** 0 common, 1 uncommon, 2 rare, 3 epic. */
    static int tier(ItemStack stack, boolean ores) {
        int tier = stack.getRarity().ordinal();
        return tier < 2 && ores && precious(stack) ? 2 : tier;
    }

    private static boolean precious(ItemStack s) {
        return s.isOf(Items.DIAMOND) || s.isOf(Items.DIAMOND_BLOCK) || s.isOf(Items.NETHERITE_INGOT) || s.isOf(Items.NETHERITE_SCRAP)
                || s.isOf(Items.NETHERITE_BLOCK) || s.isOf(Items.ANCIENT_DEBRIS)
                || s.isOf(Items.NETHERITE_SWORD) || s.isOf(Items.NETHERITE_AXE) || s.isOf(Items.NETHERITE_PICKAXE) || s.isOf(Items.NETHERITE_SHOVEL)
                || s.isOf(Items.NETHERITE_HOE) || s.isOf(Items.NETHERITE_SPEAR) || s.isOf(Items.NETHERITE_HELMET) || s.isOf(Items.NETHERITE_CHESTPLATE)
                || s.isOf(Items.NETHERITE_LEGGINGS) || s.isOf(Items.NETHERITE_BOOTS);
    }

    /** The colour a server gave the item's name, or -1. Many servers show their own rarities that way. */
    static int nameColour(ItemStack stack) {
        Text name = stack.get(DataComponentTypes.CUSTOM_NAME);
        if (name == null) name = stack.get(DataComponentTypes.ITEM_NAME);
        if (name == null) return -1;
        return name.<Integer>visit((style, text) -> text.isBlank() || style.getColor() == null ? Optional.empty() : Optional.of(style.getColor().getRgb()),
                net.minecraft.text.Style.EMPTY).orElse(-1);
    }

    static int rarityColour(int tier) {
        return switch (tier) { case 1 -> 0xFFE14A; case 2 -> 0x4AD8FF; case 3 -> 0xD65CFF; default -> 0xF2F4FF; };
    }

    /** Every client tick: which items near you have a beam (looked up five times a second). */
    public static void tick(MinecraftClient mc) {
        if (TAKEN || failed) return;
        if (mc.world != world) { world = mc.world; clear(); }
        if (world == null || mc.player == null || !Features.on(ID)) { if (!known.isEmpty()) clear(); return; }
        if (ticks++ % 4 != 0) return;
        double range = Math.clamp(Features.value(ID, "range", 32), 8, 48);
        int least = (int) Math.clamp(Math.round(Features.value(ID, "show", 1)), 0, 3);
        int look = (int) Math.round(Features.value(ID, "colour", 0));
        boolean ores = Features.flag(ID, "ores", true);
        Vec3d eye = mc.gameRenderer.getCamera().getCameraPos();
        record Near(ItemEntity item, int tier, int rgb, double d) {}
        List<Near> near = new ArrayList<>();
        for (Entity e : world.getEntities()) {
            if (!(e instanceof ItemEntity item) || item.isInvisible()) continue;
            double d = item.getEntityPos().squaredDistanceTo(eye);
            if (d > range * range || item.getStack().isEmpty()) continue;
            int named = nameColour(item.getStack()), tier = tier(item.getStack(), ores);
            if (named >= 0 && named != 0xFFFFFF) tier = Math.max(tier, 1);
            if (tier < least) continue;
            near.add(new Near(item, tier, look == 0 && named >= 0 ? named : rarityColour(tier), d));
        }
        near.sort(Comparator.comparingDouble(Near::d));
        if (near.size() > MAX) near = near.subList(0, MAX);
        List<Beam> now = new ArrayList<>(near.size());
        var ids = new it.unimi.dsi.fastutil.ints.IntOpenHashSet();
        for (Near n : near) {
            Beam b = known.get(n.item.getId());
            if (b == null || b.item != n.item) known.put(n.item.getId(), b = new Beam(n.item));
            b.tier = n.tier;
            b.rgb = n.rgb;
            Vec3d at = n.item.getEntityPos();
            b.x = at.x; b.y = at.y; b.z = at.z;
            ids.add(n.item.getId());
            now.add(b);
        }
        known.keySet().removeIf(id -> !ids.contains((int) id));
        thin(now);
        now.sort(Comparator.comparingDouble(b -> -b.item.getEntityPos().squaredDistanceTo(eye)));       // the far ones first
        shown = now;
    }

    /** Items in a heap share one beam: the one of the best item. */
    static void thin(List<Beam> beams) {
        List<Beam> best = new ArrayList<>(beams);
        best.sort(Comparator.comparingInt((Beam b) -> -b.tier).thenComparingInt(b -> b.item == null ? 0 : b.item.getId()));
        for (int i = 0; i < best.size(); i++) {
            Beam b = best.get(i);
            b.hidden = false;
            for (int j = 0; j < i && !b.hidden; j++) {
                Beam o = best.get(j);
                double dx = o.x - b.x, dz = o.z - b.z;
                b.hidden = !o.hidden && dx * dx + dz * dz < .64 && Math.abs(o.y - b.y) < 1.5;
            }
        }
    }

    // ------------------------------------------------------------------ drawing

    /** How a beam looks: from the settings. */
    record Look(float height, float strength, float range, boolean ground, boolean sparks) {}

    private static void frame(Vec3d camera, VertexConsumerProvider consumers) {
        MinecraftClient mc = MinecraftClient.getInstance();
        long now = System.nanoTime();
        float dt = mc.isPaused() ? 0 : Math.min((now - lastFrame) / 1e9f, .1f);
        lastFrame = now;
        if (consumers == null) return;
        try {
            int colour = (int) Math.round(Features.value(ID, "colour", 0));
            int own = colour == 1 ? Features.accentBright() & 0xFFFFFF : colour == 2 ? ModuleColour.custom(ID) : -1;
            Look look = new Look((float) Math.clamp(Features.value(ID, "height", 2), .5, 5), (float) Math.clamp(Features.value(ID, "strength", .8), .2, 1),
                    (float) Math.clamp(Features.value(ID, "range", 32), 8, 48), Features.flag(ID, "ground", true), Features.flag(ID, "sparks", true));
            float part = mc.getRenderTickCounter().getTickProgress(false), time = now % 1_000_000_000_000L / 1e9f;
            RenderLayer layer = RenderLayers.debugQuads();
            VertexConsumer vc = consumers.getBuffer(layer);
            for (Beam b : shown) {
                if (b.item.isRemoved()) continue;
                // it grows once the item has come to rest, not while it is still flying
                if (b.grown > 0 || b.item.isOnGround() || b.item.isTouchingWater() || b.item.age > 60) b.grown += dt;
                if (b.hidden || b.grown <= 0) continue;
                Vec3d at = b.item.getLerpedPos(part).subtract(camera);
                beam(vc, (float) at.x, (float) at.y, (float) at.z, own >= 0 ? own : b.rgb, b.tier, b.grown, time + b.item.uniqueOffset * 3, look);
            }
            if (consumers instanceof VertexConsumerProvider.Immediate immediate) immediate.draw(layer);
        } catch (RuntimeException | LinkageError e) {
            fail(e);
        }
    }

    // across the beam: where the columns are (parts of the half width), how strong and how white they are
    private static final float[] ACROSS = {-1, -.62f, -.34f, -.15f, 0, .15f, .34f, .62f, 1}, FULL = {0, .13f, .36f, .8f, 1, .8f, .36f, .13f, 0},
            WHITE = {0, 0, 0, .3f, .6f, .3f, 0, 0, 0};
    private static final float[] UP = {0, .04f, .14f, .28f, .44f, .62f, .8f, 1}, FADE = {.5f, 1, 1, .9f, .7f, .43f, .17f, 0};
    private static final int CORNERS = 24;

    /** One beam at a place seen from the camera. {@code time} is its own clock in seconds. */
    static void beam(VertexConsumer vc, float x, float y, float z, int rgb, int tier, float grown, float time, Look look) {
        float flat = (float) Math.sqrt(x * x + z * z), away = (float) Math.sqrt(flat * flat + y * y);
        float grow = Math.min(1, grown / .5f), rise = 1 - (1 - grow) * (1 - grow) * (1 - grow);
        float size = switch (tier) { case 0 -> .7f; case 1 -> .85f; case 2 -> 1; default -> 1.2f; };
        float far = Math.clamp(away / 12, 1f, 2f);        // a little wider far away, or it would be thinner than a pixel
        float high = look.height * size * rise * (.75f + .25f * far), wide = (.24f + .05f * tier) * (.8f + .2f * rise) * far;
        float alpha = look.strength * CleanExplosions.clear(x, y, z) * Math.clamp((look.range - away) / (look.range * .2f), 0f, 1f)
                * Math.clamp((away - .5f) / 2.2f, .12f, 1f) * (.92f + .08f * (float) Math.sin(time * 1.7f));
        if (alpha < .01f) return;
        y += .03f;
        if (look.ground) {
            float r = (.62f + .1f * tier) * rise * (.6f + .4f * far), a = alpha * .8f;
            for (int k = 1; k < 4; k++) {
                float in = (k - 1) / 3f, out = k / 3f;
                int c0 = CleanExplosions.colour(rgb, .25f * (1 - in), a * (1 - in) * (1 - in)), c1 = CleanExplosions.colour(rgb, .25f * (1 - out), a * (1 - out) * (1 - out));
                for (int i = 0; i < CORNERS; i++) {
                    float s0 = sin(i), s1 = sin(i + 1), t0 = sin(i + CORNERS / 4), t1 = sin(i + 1 + CORNERS / 4);
                    vc.vertex(x + t0 * r * in, y, z + s0 * r * in).color(c0);
                    vc.vertex(x + t1 * r * in, y, z + s1 * r * in).color(c0);
                    vc.vertex(x + t1 * r * out, y, z + s1 * r * out).color(c1);
                    vc.vertex(x + t0 * r * out, y, z + s0 * r * out).color(c1);
                }
            }
        }
        // the beam stands upright and turns to you; from straight above only the glow on the ground is left
        float seen = alpha * Math.min(1, flat / Math.max(away, .01f) * 2.2f);
        if (seen < .01f || flat < .05f) return;
        float rx = -z / flat, rz = x / flat;
        for (int k = 1; k < UP.length; k++) {
            float y0 = y + UP[k - 1] * high, y1 = y + UP[k] * high, w0 = wide * (1 - .35f * UP[k - 1]), w1 = wide * (1 - .35f * UP[k]);
            for (int i = 1; i < ACROSS.length; i++) {
                float a = ACROSS[i - 1], b = ACROSS[i];
                vc.vertex(x + rx * a * w0, y0, z + rz * a * w0).color(CleanExplosions.colour(rgb, WHITE[i - 1], seen * FULL[i - 1] * FADE[k - 1]));
                vc.vertex(x + rx * b * w0, y0, z + rz * b * w0).color(CleanExplosions.colour(rgb, WHITE[i], seen * FULL[i] * FADE[k - 1]));
                vc.vertex(x + rx * b * w1, y1, z + rz * b * w1).color(CleanExplosions.colour(rgb, WHITE[i], seen * FULL[i] * FADE[k]));
                vc.vertex(x + rx * a * w1, y1, z + rz * a * w1).color(CleanExplosions.colour(rgb, WHITE[i - 1], seen * FULL[i - 1] * FADE[k]));
            }
        }
        if (!look.sparks || grow < 1 || away > 16) return;
        int n = 2 + tier;
        for (int i = 0; i < n; i++) {                      // small lights that float up around the beam
            float t = (time * (.22f + .05f * (i % 3)) + i / (float) n) % 1, turn = time * .7f + i * 2.4f;
            float r = wide * (1.1f + .5f * (float) Math.sin(i * 1.9f)), a = seen * 1.3f * (float) Math.sin(t * Math.PI), s = .028f * (1 - .4f * t);
            float px = x + (float) Math.cos(turn) * r, pz = z + (float) Math.sin(turn) * r, py = y + .1f + t * high * .8f;
            int c = CleanExplosions.colour(rgb, .45f, a);
            vc.vertex(px - rx * s, py, pz - rz * s).color(c);
            vc.vertex(px, py - s, pz).color(c);
            vc.vertex(px + rx * s, py, pz + rz * s).color(c);
            vc.vertex(px, py + s, pz).color(c);
        }
    }

    private static final float[] SIN = new float[CORNERS * 2];
    static { for (int i = 0; i < SIN.length; i++) SIN[i] = (float) Math.sin(i * Math.PI * 2 / CORNERS); }
    private static float sin(int i) { return SIN[i]; }
}
