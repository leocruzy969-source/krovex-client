package com.krovex.client.features;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.krovex.client.KrovexConfigPaths;
import com.krovex.client.config.ConfigFiles;
import com.mojang.serialization.JsonOps;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.TooltipComponentCallback;
import net.minecraft.block.Blocks;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.ingame.GenericContainerScreen;
import net.minecraft.client.gui.tooltip.TooltipComponent;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.inventory.Inventory;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.item.tooltip.TooltipData;
import net.minecraft.registry.RegistryOps;
import net.minecraft.text.Text;
import net.minecraft.text.TranslatableTextContent;
import net.minecraft.util.hit.BlockHitResult;
import org.lwjgl.glfw.GLFW;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Ender Chest Preview module (default off): remembers what is in your ender chest each time you open one (per world /
 * server, config/krovex-client/enderchest.json) and shows it as a grid, like the Shulker Box Preview, when you hover an
 * Ender Chest item in any inventory. Setting "Show" (value "mode"): 0 = while you hold the Ender Chest Preview key
 * (default Z), 1 = always. Nothing remembered yet = one line "Open your ender chest once to see it here".
 * Detection: a 3-row chest screen whose title is the vanilla "container.enderchest", or that opened while you looked
 * at an ender chest block (servers that rename the title).
 */
public final class EnderChestPreview {
    private EnderChestPreview() {}

    public static final String ID = "enderchest-preview";
    /** Ender chest teal. */
    private static final int COLOUR = 0xFF1F5E5A;
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private static KeyBinding key;
    /** world key -> the remembered items as stored (decoded on demand, with the current world's registries). */
    private static final Map<String, JsonArray> STORED = new HashMap<>();
    private static boolean loaded;
    private static String decodedFor;
    private static List<ItemStack> decoded;

    // the ender chest screen being watched
    private static Screen watching;
    private static List<ItemStack> seen;

    public record Empty() implements TooltipData {}

    public static void register(KeyBinding.Category category) {
        key = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.krovex-client.enderchest_preview", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_Z, category));
        TooltipComponentCallback.EVENT.register(data -> data instanceof Empty ? new Hint() : null);
    }

    private static Path file() { return KrovexConfigPaths.configDir().resolve("enderchest.json"); }

    /** "sp:<world>" or "mp:<address>" (like Waypoints), or null outside a world. */
    private static String worldKey() {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.world == null) return null;
        if (mc.isIntegratedServerRunning() && mc.getServer() != null) return "sp:" + mc.getServer().getSaveProperties().getLevelName();
        var entry = mc.getCurrentServerEntry();
        return entry == null ? "mp:unknown" : "mp:" + entry.address.toLowerCase(java.util.Locale.ROOT);
    }

    // ------------------------------------------------------------------------------------------------ remembering

    /** Each client tick: watch an open ender chest screen and remember its contents when it closes. */
    public static void tick(MinecraftClient mc) {
        if (!Features.on(ID)) { watching = null; seen = null; return; }
        Screen s = mc.currentScreen;
        if (s != null && s == watching && s instanceof GenericContainerScreen g) {
            seen = snapshot(g.getScreenHandler().getInventory());
            return;
        }
        if (watching != null) {                         // the ender chest screen closed (or another one replaced it)
            if (seen != null) remember(seen);
            watching = null;
            seen = null;
        }
        if (s instanceof GenericContainerScreen g && isEnderChest(mc, g)) {
            watching = s;
            seen = snapshot(g.getScreenHandler().getInventory());
        }
    }

    private static boolean isEnderChest(MinecraftClient mc, GenericContainerScreen g) {
        try {
            if (g.getScreenHandler().getRows() != 3) return false;
            if (g.getTitle().getContent() instanceof TranslatableTextContent t && "container.enderchest".equals(t.getKey())) return true;
            return mc.world != null && mc.crosshairTarget instanceof BlockHitResult hit
                    && mc.world.getBlockState(hit.getBlockPos()).isOf(Blocks.ENDER_CHEST);
        } catch (RuntimeException e) {
            return false;
        }
    }

    private static List<ItemStack> snapshot(Inventory inv) {
        int n = Math.min(27, inv.size());
        List<ItemStack> out = new ArrayList<>(27);
        for (int i = 0; i < n; i++) out.add(inv.getStack(i).copy());
        while (out.size() < 27) out.add(ItemStack.EMPTY);
        return out;
    }

    private static void remember(List<ItemStack> items) {
        MinecraftClient mc = MinecraftClient.getInstance();
        String world = worldKey();
        if (world == null || mc.world == null) return;
        try {
            load();
            RegistryOps<JsonElement> ops = mc.world.getRegistryManager().getOps(JsonOps.INSTANCE);
            JsonArray arr = new JsonArray();
            for (int i = 0; i < items.size(); i++) {
                ItemStack st = items.get(i);
                if (st.isEmpty()) continue;
                Optional<JsonElement> enc = ItemStack.CODEC.encodeStart(ops, st).result();
                if (enc.isEmpty()) continue;
                JsonObject o = new JsonObject();
                o.addProperty("slot", i);
                o.add("item", enc.get());
                arr.add(o);
            }
            JsonArray old = STORED.get(world);
            if (arr.equals(old)) return;
            STORED.put(world, arr);
            decodedFor = null;
            save();
        } catch (RuntimeException ignored) { }
    }

    private static void load() {
        if (loaded) return;
        loaded = true;
        Path f = file();
        if (!Files.exists(f)) return;
        try {
            JsonElement root = JsonParser.parseString(ConfigFiles.readText(f));
            if (!root.isJsonObject()) throw new IllegalArgumentException("not a JSON object");
            for (var e : root.getAsJsonObject().entrySet())
                if (e.getValue().isJsonArray()) STORED.put(e.getKey(), e.getValue().getAsJsonArray());
        } catch (Exception e) {
            ConfigFiles.keepBroken(f, e);
        }
    }

    private static void save() {
        JsonObject root = new JsonObject();
        for (var e : STORED.entrySet()) root.add(e.getKey(), e.getValue());
        ConfigFiles.save(file(), GSON.toJson(root));
    }

    /** The remembered ender chest of this world / server, or null when none is remembered. */
    private static List<ItemStack> remembered() {
        MinecraftClient mc = MinecraftClient.getInstance();
        String world = worldKey();
        if (world == null || mc.world == null) return null;
        if (world.equals(decodedFor)) return decoded;
        load();
        JsonArray arr = STORED.get(world);
        List<ItemStack> out = null;
        if (arr != null) {
            out = new ArrayList<>(27);
            for (int i = 0; i < 27; i++) out.add(ItemStack.EMPTY);
            RegistryOps<JsonElement> ops = mc.world.getRegistryManager().getOps(JsonOps.INSTANCE);
            for (JsonElement e : arr) {
                try {
                    JsonObject o = e.getAsJsonObject();
                    int slot = o.get("slot").getAsInt();
                    if (slot < 0 || slot >= 27) continue;
                    Optional<ItemStack> st = ItemStack.CODEC.parse(ops, o.get("item")).result();
                    if (st.isPresent()) out.set(slot, st.get());
                } catch (RuntimeException ignored) { }
            }
        }
        decodedFor = world;
        decoded = out;
        return out;
    }

    // ------------------------------------------------------------------------------------------------ tooltip

    /** Key check that also works while a screen is open (key bindings do not update there). */
    private static boolean keyDown() {
        if (key == null) return false;
        try {
            InputUtil.Key bound = KeyBindingHelper.getBoundKeyOf(key);
            if (bound.equals(InputUtil.UNKNOWN_KEY)) return false;
            var window = MinecraftClient.getInstance().getWindow();
            if (bound.getCategory() == InputUtil.Type.MOUSE)
                return GLFW.glfwGetMouseButton(window.getHandle(), bound.getCode()) == GLFW.GLFW_PRESS;
            return InputUtil.isKeyPressed(window, bound.getCode());
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** Called by the ItemStack.getTooltipData mixin (after the shulker / map previews). */
    public static Optional<TooltipData> tooltipData(ItemStack stack, Optional<TooltipData> original) {
        if (stack == null || stack.isEmpty() || !stack.isOf(Items.ENDER_CHEST) || !Features.on(ID)) return original;
        if (original != null && original.isPresent()) return original;
        boolean always = Features.value(ID, "mode", 0) >= .5;
        if (!always && !keyDown()) return original;
        try {
            List<ItemStack> items = remembered();
            if (items == null) return Optional.of(new Empty());
            return Optional.of(new ShulkerPreview.Data(items, 3, COLOUR));
        } catch (RuntimeException e) {
            return original;
        }
    }

    private static final class Hint implements TooltipComponent {
        private static final Text LINE = Text.literal("Open your ender chest once to see it here");
        @Override public int getWidth(TextRenderer tr) { return tr.getWidth(LINE); }
        @Override public int getHeight(TextRenderer tr) { return 10; }
        @Override public void drawText(DrawContext c, TextRenderer tr, int x, int y) {
            c.drawTextWithShadow(tr, LINE, x, y, 0xFFAAAAAA);
        }
    }
}
