package com.krovex.client.gui.kx.screens;

import com.krovex.client.gui.kx.Kx;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.Element;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.AlwaysSelectedEntryListWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.client.input.MouseInput;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.Util;
import net.minecraft.world.gen.FlatLevelGeneratorPreset;
import net.minecraft.world.gen.chunk.FlatChunkGeneratorLayer;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * The menus behind "Customize" next to World Type: the biome of a Single Biome world, the layers of a Superflat world
 * and the Superflat presets. Choosing, removing, Done and Cancel all go through vanilla's own lists and buttons.
 */
public final class KxCustomizeWorld {
    private KxCustomizeWorld() {}

    /** One choice in a list: a biome or a preset. */
    record Choice(String id, String name, String tip, KxWorldForms.Icon icon, boolean chosen, Runnable pick) {}

    /** One Superflat layer, top first. */
    record Layer(String name, int blocks, KxWorldForms.Icon icon, Runnable remove) {}

    // ------------------------------------------------------------------ Single Biome

    private record Biome(RegistryEntry<?> entry, String id, String name) {}

    private static final Map<Object, Biome> BIOMES = new WeakHashMap<>();       // by vanilla's list entry (new ones on every search)
    private static String lastSearch = "";

    @SuppressWarnings({"unchecked", "rawtypes"})
    public static void biome(Screen s, float age) {
        AlwaysSelectedEntryListWidget list = KxHost.field(s, AlwaysSelectedEntryListWidget.class);
        List<TextFieldWidget> fields = KxHost.fields(KxHost.widgets(s));
        if (list == null || fields.isEmpty()) throw new IllegalStateException("not the vanilla screen Krovex knows");   // KxPaintOver then shows vanilla's
        TextFieldWidget search = fields.get(0);
        RegistryEntry<?> chosen = KxHost.field(s, RegistryEntry.class);
        List<Choice> out = new ArrayList<>();
        for (Object e : list.children()) {
            Biome b = BIOMES.computeIfAbsent(e, k -> {
                RegistryEntry<?> r = KxHost.field(k, RegistryEntry.class);
                Text name = KxHost.field(k, Text.class);
                return new Biome(r, r == null ? "" : r.getIdAsString(), name == null ? "?" : name.getString());
            });
            out.add(new Choice(b.id(), b.name(), b.id().startsWith("minecraft:") ? "" : b.id(), null,   // a mod's biome: say whose
                     b.entry() != null && b.entry().equals(chosen),
                    () -> list.setSelected((AlwaysSelectedEntryListWidget.Entry) e)));        // also tells the screen which biome
        }
        String q = search.getText();
        if (!q.equals(lastSearch)) { lastSearch = q; Kx.scrollTo("cb-list", 0); }
        String now = chosen == null ? "" : Text.translatable(Util.createTranslationKey("biome", Identifier.tryParse(chosen.getIdAsString()))).getString();
        finish(s, paintBiomes(out, KxWorldForms.box(s, search), now, KxHost.active(s, "gui.done"), age), "gui.done");
    }

    static int paintBiomes(List<Choice> list, KxWorldForms.Box search, String now, boolean canFinish, float age) {
        float sw = Math.clamp(Kx.W * .25f, 150f, 280f);
        KxWorldForms.Frame f = KxWorldForms.open("Single Biome", now.isEmpty() ? "Pick the biome for the whole world" : "The whole world is: " + now, 960, 732, sw + 16, age);
        KxWorldForms.input(search, "cb-search", "Search biomes", f.x() + f.w() - sw, f.y() - 66, sw, 44, 22, false);
        if (list.isEmpty()) Kx.textC("No biomes match \u201c" + Kx.fit(search.text().trim(), 240, 14, 500) + "\u201d", f.x() + f.w() / 2, f.y() + 40, 14, 500, KxWorldForms.SUB, Kx.Font.BODY);
        choices("cb", list, f.x(), f.y(), f.w(), f.bottom() - f.y(), 230);
        return buttons("cb", "Done", canFinish, f);
    }

    /** A wheel-scrolled grid of choices, as many columns as fit ({@code minW} each). */
    private static void choices(String id, List<Choice> list, float x, float y, float w, float h, float minW) {
        float gap = 10, rowH = 46;
        int cols = Math.max(1, (int) ((w - 12 + gap) / (minW + gap)));
        float total = Math.max(0, (list.size() + cols - 1) / cols * (rowH + gap) - gap);
        boolean scrolls = total > h + 1;
        float rw = scrolls ? w - 12 : w, cw = (rw - gap * (cols - 1)) / cols;
        float off = Kx.beginScroll(id + "-list", x, y, w, h, scrolls ? total : h);
        for (int i = 0; i < list.size(); i++) {
            float cx = x + i % cols * (cw + gap), cy = y + i / cols * (rowH + gap) - off;
            if (cy + rowH < y || cy > y + h) continue;
            Choice c = list.get(i);
            String cid = id + "-" + c.id();
            KxWorldForms.row(cid, cx, cy, cw, rowH, c.chosen(), true);
            if (Kx.area(cid, cx, cy, cw, rowH)) c.pick().run();
            float tx = cx + 16, right = cx + cw - 14;
            if (c.icon() != null) { KxWorldForms.tile(c.icon(), cx + 8, cy + 7, 32); tx = cx + 52; }
            if (c.chosen()) { Kx.icon("M4 12l5 5L20 6", right - 18, cy + 14, 18, 0xFFFFFFFF); right -= 18 + 10; }
            KxWorldForms.line(c.name(), tx, cy + 16, right - tx, 14, 700, 0xFFFFFFFF);
            if (Kx.hover(cid, cx, cy, cw, rowH)) Kx.tip(c.tip(), cx + 14, cy, false);
        }
        Kx.endScroll();
    }

    // ------------------------------------------------------------------ Superflat layers

    @SuppressWarnings({"unchecked", "rawtypes"})
    public static void flat(Screen s, float age) {
        AlwaysSelectedEntryListWidget list = KxHost.field(s, AlwaysSelectedEntryListWidget.class);
        if (list == null) throw new IllegalStateException("not the vanilla screen Krovex knows");
        List<Layer> layers = new ArrayList<>();
        for (Object e : list.children()) {                      // a heading first, then the layers from the top down
            FlatChunkGeneratorLayer l = KxHost.field(e, FlatChunkGeneratorLayer.class);
            if (l == null) continue;
            BlockState b = l.getBlockState();
            layers.add(new Layer(b.getBlock().getName().getString(), l.getThickness(), KxWorldForms.icon(itemOf(b)), () -> {
                list.setSelected((AlwaysSelectedEntryListWidget.Entry) e);    // vanilla removes the selected layer
                KxHost.press(s, "createWorld.customize.flat.removeLayer");
            }));
        }
        int press = paintLayers(layers, age);
        if (press == 3) KxHost.press(s, "createWorld.customize.presets");
        finish(s, press, "gui.done");
    }

    /** The item vanilla shows for a block (buckets for water and lava). */
    private static ItemStack itemOf(BlockState b) {
        if (b.isOf(Blocks.WATER)) return new ItemStack(Items.WATER_BUCKET);
        if (b.isOf(Blocks.LAVA)) return new ItemStack(Items.LAVA_BUCKET);
        return new ItemStack(b.getBlock());
    }

    /** Returns 1 = Done, 2 = Cancel, 3 = Presets. */
    static int paintLayers(List<Layer> layers, float age) {
        int blocks = 0;
        for (Layer l : layers) blocks += l.blocks();
        float rowH = 56, gap = 8, total = layers.size() * (rowH + gap) - gap;
        KxWorldForms.Frame f = KxWorldForms.open("Superflat Layers", layers.isEmpty() ? "Nothing to stand on" : "Top to bottom, " + count(blocks) + " high", 760,
                26 + 68 + Math.max(184, total) + 14 + 52 + 26, 136, age);
        float x = f.x(), w = f.w(), y = f.y(), h = f.bottom() - y;
        int press = KxHost.btn("cf-presets", "Presets", x + w - 120, y - 67, 120, 46, false, true) ? 3 : 0;
        if (layers.isEmpty()) {
            Kx.textC("No layers left, so the world would be empty", x + w / 2, y + h / 2 - 22, 14, 700, 0xFFFFFFFF, Kx.Font.BODY);
            Kx.textC("Pick a preset to start again", x + w / 2, y + h / 2 + 2, 13, 500, KxWorldForms.SUB, Kx.Font.BODY);
        }
        boolean scrolls = total > h + 1;
        float ry = y - Kx.beginScroll("cf-list", x, y, w, h, scrolls ? total : h), rw = scrolls ? w - 12 : w;
        for (int i = 0; i < layers.size(); i++, ry += rowH + gap) {
            if (ry + rowH < y || ry > y + h) continue;
            Layer l = layers.get(i);
            KxWorldForms.row("cf-" + i, x, ry, rw, rowH, false, false);
            KxWorldForms.tile(l.icon(), x + 10, ry + 9, 38);
            float right = x + rw - 10, bw = rw < 420 ? 78 : 96;
            if (KxHost.btn("cf-x-" + i, "Remove", right - bw, ry + 10, bw, rowH - 20, false, true)) l.remove().run();
            String c = count(l.blocks());
            right -= bw + 12 + Kx.chipW(c, 12);
            Kx.chip(c, right, ry + (rowH - 22) / 2, 0x4DA78BFA, 12);
            String where = layers.size() == 1 ? "Only layer" : i == 0 ? "Top" : i == layers.size() - 1 ? "Bottom" : "";
            float tx = x + 60;
            KxWorldForms.line(l.name(), tx, ry + (where.isEmpty() ? 21 : 12), right - 12 - tx, 14, 700, 0xFFFFFFFF);
            if (!where.isEmpty()) Kx.textBox(where, tx, ry + 32, 12, 500, KxWorldForms.SUB);
        }
        Kx.endScroll();
        int b = buttons("cf", "Done", true, f);
        return b != 0 ? b : press;
    }

    private static String count(int n) { return n == 1 ? "1 block" : n + " blocks"; }

    // ------------------------------------------------------------------ Superflat presets

    @SuppressWarnings("rawtypes")
    public static void presets(Screen s, float age) {
        AlwaysSelectedEntryListWidget list = KxHost.field(s, AlwaysSelectedEntryListWidget.class);
        TextFieldWidget code = KxHost.field(s, TextFieldWidget.class);
        if (list == null || code == null) throw new IllegalStateException("not the vanilla screen Krovex knows");
        List<Choice> out = new ArrayList<>();
        Object chosen = list.getSelectedOrNull();
        for (Object e : list.children()) {
            FlatLevelGeneratorPreset p = KxHost.field(e, FlatLevelGeneratorPreset.class);
            Text name = KxHost.field(e, Text.class);
            out.add(new Choice(String.valueOf(out.size()), name == null ? "?" : name.getString(), "",
                    KxWorldForms.icon(p == null ? ItemStack.EMPTY : new ItemStack(p.displayItem())), e == chosen,
                    () -> ((Element) e).mouseClicked(new Click(0, 0, new MouseInput(0, 0)), false)));   // selects it and fills in the code
        }
        String use = "createWorld.customize.presets.select";
        int press = paintPresets(out, KxWorldForms.box(s, code), KxHost.active(s, use), age);
        if (press == 3) { MinecraftClient.getInstance().keyboard.setClipboard(code.getText()); Kx.toast("Preset code copied"); }
        finish(s, press, use);
    }

    /** Returns 1 = use the preset, 2 = Cancel, 3 = copy the code. */
    static int paintPresets(List<Choice> list, KxWorldForms.Box code, boolean canUse, float age) {
        KxWorldForms.Frame f = KxWorldForms.open("Superflat Presets", "Pick one, or paste a code from someone else", 760, 540, 0, age);
        float x = f.x(), w = f.w(), y = f.y();
        Kx.textBox("Preset code", x, y, 13, 800, 0xFFFFFFFF);
        KxWorldForms.input(code, "cp-code", "Paste a preset code here", x, y + 22, w - 98, 46, 14, false);
        int press = KxHost.btn("cp-copy", "Copy", x + w - 88, y + 22, 88, 46, false, !code.text().isEmpty()) ? 3 : 0;
        y += 68 + 14;
        choices("cp", list, x, y, w, f.bottom() - y, 280);
        int b = buttons("cp", "Use Preset", canUse, f);
        return b != 0 ? b : press;
    }

    // ------------------------------------------------------------------

    private static int buttons(String id, String yes, boolean enabled, KxWorldForms.Frame f) {
        float bw = (f.w() - 10) / 2;
        int press = 0;
        if (KxHost.btn(id + "-done", yes, f.x(), f.by(), bw, 52, true, enabled)) press = 1;
        if (KxHost.btn(id + "-cancel", "Cancel", f.x() + bw + 10, f.by(), bw, 52, false, true)) press = 2;
        Kx.endEnter();
        return press;
    }

    private static void finish(Screen s, int press, String yes) {
        if (press == 1) KxHost.press(s, yes);
        if (press == 2) KxHost.press(s, "gui.cancel");
    }
}
