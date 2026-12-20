package com.krovex.client.gui.kx.menu;

import com.krovex.client.features.Features;
import com.krovex.client.features.HudAlpha;
import com.krovex.client.features.ShulkerPreview;
import com.krovex.client.hud.KrovexHudOverlay;
import com.krovex.client.features.Waypoints;
import com.krovex.client.gui.kx.Kx;
import com.krovex.client.gui.MenuStyle;
import com.krovex.client.mixin.KrovexBossBarsAccess;
import com.krovex.client.mixin.KrovexLatencyAccess;
import com.krovex.client.mixin.KrovexPreviewAccess;
import com.krovex.client.modules.ModuleState;
import com.krovex.client.visuals.GameView;
import com.mojang.authlib.GameProfile;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.hud.BossBarHud;
import net.minecraft.client.gui.hud.ChatHud;
import net.minecraft.client.gui.hud.ClientBossBar;
import net.minecraft.client.gui.hud.PlayerListHud;
import net.minecraft.block.ShulkerBoxBlock;
import net.minecraft.client.gui.screen.ingame.InventoryScreen;
import net.minecraft.client.gui.tooltip.HoveredTooltipPositioner;
import net.minecraft.client.gui.tooltip.TooltipComponent;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.ContainerComponent;
import net.minecraft.item.BlockItem;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.screen.slot.Slot;
import org.joml.Vector2f;
import net.minecraft.client.network.PlayerListEntry;
import net.minecraft.entity.boss.BossBar;
import net.minecraft.scoreboard.ScoreHolder;
import net.minecraft.scoreboard.Scoreboard;
import net.minecraft.scoreboard.ScoreboardCriterion;
import net.minecraft.scoreboard.ScoreboardObjective;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Identifier;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Previews of things on the screen (chat, Tab list, scoreboard, boss bar...): the player's real view with the game's own
 * piece of HUD drawn over it where it really sits, filled with sample content.
 */
public final class HudScenes {
    private HudScenes() {}

    static final java.util.Set<String> IDS = java.util.Set.of("chat-plus", "chat-heads", "better-tab", "scoreboard",
            "boss-titles", "clear-inventory", "dynamic-hud", "clear-view", "waypoints", "shulker-preview");

    private static ChatHud chat;
    private static int chatStep;
    private static long chatStart;
    private static PlayerListHud tab;
    private static List<PlayerListEntry> players;
    private static Scoreboard scores;
    private static ScoreboardObjective objective;
    private static BossBarHud bossBars;
    private static Object world;

    public static boolean isPreviewChat(Object hud) { return chat != null && hud == chat; }
    public static List<PlayerListEntry> samplePlayers(PlayerListHud hud) { return hud == tab ? players : null; }

    static void draw(String id, ModuleState s, float x, float y, float w, float h) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (world != mc.world) { world = mc.world; chat = null; tab = null; scores = null; bossBars = null; }
        int sw = mc.getWindow().getScaledWidth(), sh = mc.getWindow().getScaledHeight();
        float aspect = h / w;
        switch (id) {
            case "chat-plus", "chat-heads" -> {
                float srcW = 250, srcH = srcW * aspect;
                over(x, y, w, h, 0, sh - 36 - srcH, srcW, srcH, c -> chat(mc, c));
            }
            case "better-tab" -> {
                float srcW = 230, srcH = srcW * aspect;
                over(x, y, w, h, sw / 2f - srcW / 2, 0, srcW, srcH, c -> tab(mc, c, sw));
            }
            case "scoreboard" -> {
                float srcW = 170, srcH = srcW * aspect;
                over(x, y, w, h, sw - srcW, sh / 2f - srcH / 2, srcW, srcH, c -> scoreboard(mc, c));
            }
            case "boss-titles" -> {
                float srcW = 330, srcH = srcW * aspect;
                float top = Math.max(0, sh / 2f - srcH + 34);
                if (top > 0) { srcH = Math.max(srcH, sh / 2f + 34); srcW = srcH / aspect; top = 0; }   // both the bar and the title
                float width = srcW, height = srcH;
                over(x, y, w, h, sw / 2f - width / 2, 0, width, height, c -> bossAndTitle(mc, c, s, sw, sh));
                if (s.flag("hidebar", false) && s.flag("hidetitle", false)) LivePreview.note("You have both hidden", x, y);
                else if (s.flag("hidebar", false)) LivePreview.note("Boss bar hidden", x, y);
                else if (s.flag("hidetitle", false)) LivePreview.note("Titles hidden", x, y);
            }
            case "clear-view" -> {
                float srcW = sw, srcH = srcW * aspect;
                over(x, y, w, h, 0, (sh - srcH) / 2, srcW, srcH, c -> clearView(c, s, x, y, w, h, sw, sh));
            }
            case "clear-inventory" -> {
                float srcW = Math.max(200, 180 / aspect), srcH = srcW * aspect;
                over(x, y, w, h, sw / 2f - srcW / 2, sh / 2f - srcH / 2, srcW, srcH, c -> inventory(mc, c, sw, sh, true, null));
            }
            case "shulker-preview" -> {
                float srcW = 236, srcH = srcW * aspect;
                int left = (sw - 176) / 2, top = (sh - 166) / 2;
                over(x, y, w, h, left - 4, top + 114 - srcH / 2, srcW, srcH, c -> shulker(mc, c, sw, sh));
                if (Features.flag("shulker-preview", "shift", false)) LivePreview.note("Shown while you hold Shift", x, y);
            }
            case "waypoints" -> {
                float srcW = 150, srcH = srcW * aspect;
                over(x, y, w, h, sw / 2f - srcW / 2, sh / 2f - srcH / 2, srcW, srcH,
                        c -> Waypoints.marker(c, sw / 2, sh / 2, "Waypoint 1  42m", sampleWaypointColour()));
            }
            case "dynamic-hud" -> dynamicHud(mc, x, y, w, h);
            default -> { }
        }
    }

    private static int sampleWaypointColour() {
        return com.krovex.client.features.ModuleColour.accent("waypoints", Features.accent()) & 0xFFFFFF;
    }

    private interface Painter { void paint(DrawContext context); }

    /** The part (left, top, srcW, srcH) of the real screen in the box, then {@code painter} in that screen's own coordinates. */
    private static void over(float x, float y, float w, float h, float left, float top, float srcW, float srcH, Painter painter) {
        GameView.draw(x, y, w, h, left, top, srcW, srcH);
        DrawContext c = Kx.c;
        var m = c.getMatrices();
        m.pushMatrix();
        float k = Kx.px(w) / srcW;
        m.translate(Kx.px(x) - left * k, Kx.px(y) - top * k);
        m.scale(k, k);
        try {
            painter.paint(c);
        } finally {
            m.popMatrix();
        }
    }

    // ------------------------------------------------------------------ chat

    /** A second copy of the game's chat: same font, spacing, background, fade-out and chat modules; about 14 s a loop. */
    private static void chat(MinecraftClient mc, DrawContext c) {
        int ticks = mc.inGameHud.getTicks();
        if (chat == null) { chat = new ChatHud(mc); chatStart = ticks; chatStep = 0; }
        long t = ticks - chatStart;
        if (t >= 280 || t < 0) { chat.clear(false); chatStart = ticks; chatStep = 0; t = 0; }
        String me = mc.getSession().getUsername();
        while (chatStep < 4 && t >= chatStep * 20L) {
            switch (chatStep++) {
                case 0 -> chat.addMessage(Text.translatable("multiplayer.player.joined", "Alex").formatted(Formatting.YELLOW));
                case 1 -> chat.addMessage(Text.literal("<").append(Text.literal(me).formatted(Formatting.AQUA)).append("> anyone up for a duel?"));
                default -> chat.addMessage(Text.literal("[Server] Restarting in 5 minutes").formatted(Formatting.GRAY, Formatting.ITALIC));
            }
        }
        chat.render(c, mc.textRenderer, ticks, 0, 0, false, false);
    }

    // ------------------------------------------------------------------ Tab list

    private static void tab(MinecraftClient mc, DrawContext c, int sw) {
        if (tab == null) {
            tab = new PlayerListHud(mc, mc.inGameHud);
            players = new ArrayList<>();
            String[] names = {mc.getSession().getUsername(), "Alex", "Steve", "Kai", "Sunny", "Noor", "Efe", "Ari"};
            int[] pings = {24, 41, 88, 132, 205, 320, 61, 17};
            Formatting[] colours = {Formatting.WHITE, Formatting.RED, Formatting.BLUE, Formatting.GREEN, Formatting.WHITE,
                    Formatting.GOLD, Formatting.LIGHT_PURPLE, Formatting.WHITE};
            for (int i = 0; i < names.length; i++) {
                GameProfile profile = i == 0 && mc.player != null ? mc.player.getGameProfile()
                        : new GameProfile(UUID.nameUUIDFromBytes(("krovex-preview-" + i).getBytes()), names[i]);
                PlayerListEntry entry = new PlayerListEntry(profile, false);
                ((KrovexLatencyAccess) entry).krovex$latency(pings[i]);
                entry.setDisplayName(Text.literal(names[i]).formatted(colours[i]));
                players.add(entry);
            }
        }
        sample(mc);
        tab.render(c, sw, scores, objective);
    }

    // ------------------------------------------------------------------ scoreboard

    private static void sample(MinecraftClient mc) {
        if (scores != null) return;
        scores = new Scoreboard();
        objective = scores.addObjective("krovex_preview", ScoreboardCriterion.DUMMY,
                Text.literal("SERVER").formatted(Formatting.YELLOW, Formatting.BOLD), ScoreboardCriterion.RenderType.INTEGER, false, null);
        String[] names = {mc.getSession().getUsername(), "Alex", "Steve", "Kai", "Sunny", "Noor"};
        for (int i = 0; i < names.length; i++)
            scores.getOrCreateScore(ScoreHolder.fromName(names[i]), objective).setScore(24 - i * 3);
    }

    private static void scoreboard(MinecraftClient mc, DrawContext c) {
        sample(mc);
        ((KrovexPreviewAccess) mc.inGameHud).krovex$sidebar(c, objective);
    }

    // ------------------------------------------------------------------ boss bar and title

    private static void bossAndTitle(MinecraftClient mc, DrawContext c, ModuleState s, int sw, int sh) {
        if (bossBars == null) {
            bossBars = new BossBarHud(mc);
            UUID id = UUID.randomUUID();
            ((KrovexBossBarsAccess) bossBars).krovex$bars().put(id, new ClientBossBar(id, Text.literal("Ender Dragon"), .7f,
                    BossBar.Color.PINK, BossBar.Style.PROGRESS, false, false, false));
        }
        var m = c.getMatrices();
        if (!s.flag("hidebar", false)) {
            float size = (float) Math.clamp(s.value("barsize", 1), .5, 1.5), down = (float) Math.clamp(s.value("bary", 0), 0, 200);
            m.pushMatrix();
            m.translate(sw / 2f, down);
            m.scale(size, size);
            m.translate(-sw / 2f, 0f);
            bossBars.render(c);
            m.popMatrix();
        }
        if (!s.flag("hidetitle", false)) {
            // the game's own title layout: title 4x at 10 above the middle, subtitle 2x below it
            float size = (float) Math.clamp(s.value("titlesize", .6), .25, 1);
            Text title = Text.literal("Victory!"), sub = Text.literal("Round 3 of 5");
            m.pushMatrix();
            m.translate(sw / 2f, sh / 2f);
            m.scale(size, size);
            m.pushMatrix();
            m.scale(4f, 4f);
            int tw = mc.textRenderer.getWidth(title);
            c.drawTextWithBackground(mc.textRenderer, title, -tw / 2, -10, tw, 0xFFFFFFFF);
            m.popMatrix();
            m.pushMatrix();
            m.scale(2f, 2f);
            int uw = mc.textRenderer.getWidth(sub);
            c.drawTextWithBackground(mc.textRenderer, sub, -uw / 2, 5, uw, 0xFFFFFFFF);
            m.popMatrix();
            m.popMatrix();
        }
    }

    // ------------------------------------------------------------------ clear view

    /** Wearing a carved pumpkin: two seconds without Clear View, two with it. */
    private static void clearView(DrawContext c, ModuleState s, float x, float y, float w, float h, int sw, int sh) {
        boolean without = System.nanoTime() / 1_000_000 % 4000 < 2000;
        boolean hidden = !without && s.flag("pumpkin", true);
        if (!hidden) c.drawTexture(RenderPipelines.GUI_TEXTURED, Identifier.ofVanilla("textures/misc/pumpkinblur.png"),
                0, 0, 0f, 0f, sw, sh, sw, sh);
        String text = "Carved pumpkin: " + (without ? "without Clear View" : "with Clear View");
        int tw = MinecraftClient.getInstance().textRenderer.getWidth(text);
        c.fill(sw / 2 - tw / 2 - 6, sh / 2 + 30, sw / 2 + tw / 2 + 6, sh / 2 + 45, 0xC0000000);
        c.drawText(MinecraftClient.getInstance().textRenderer, text, sw / 2 - tw / 2, sh / 2 + 34, 0xFFFFFFFF, false);
    }

    // ------------------------------------------------------------------ inventory screens

    /**
     * Your own inventory drawn the way the game's screen draws it: the darkened world, the panel (or, with Clear
     * Inventory, a plate under each slot), your player, the slots, "Crafting" and the recipe book button.
     * {@code special} is shown in the first slot of the main inventory instead of what is really there.
     */
    private static void inventory(MinecraftClient mc, DrawContext c, int sw, int sh, boolean clear, ItemStack special) {
        inventory(mc, c, sw, sh, clear, slot -> special != null && slot.id == 9 ? special : slot.getStack(), null, null);
    }

    /** What a module draws in the inventory, in container coordinates (0, 0 = the panel's corner). */
    public interface SlotPainter { void paint(DrawContext context, Slot slot, ItemStack stack); }

    /**
     * Your own inventory screen in a box, with what a module draws under and over its items; {@code last} comes on top, in
     * screen coordinates. The panel's top left corner is at ((sw - 176) / 2, (sh - 166) / 2).
     */
    public static void inventoryWith(float x, float y, float w, float h, float left, float top, float srcW, float srcH,
                                     java.util.function.Function<Slot, ItemStack> items, SlotPainter under, SlotPainter over,
                                     java.util.function.Consumer<DrawContext> last) {
        MinecraftClient mc = MinecraftClient.getInstance();
        int sw = mc.getWindow().getScaledWidth(), sh = mc.getWindow().getScaledHeight();
        over(x, y, w, h, left, top, srcW, srcH, c -> {
            inventory(mc, c, sw, sh, KrovexHudOverlay.enabled("clear-inventory"), items, under, over);
            last.accept(c);
        });
    }

    private static void slots(DrawContext c, int left, int top, java.util.function.Function<Slot, ItemStack> items, SlotPainter painter) {
        if (painter == null) return;
        var m = c.getMatrices();
        m.pushMatrix();
        m.translate(left, top);
        for (Slot slot : MinecraftClient.getInstance().player.playerScreenHandler.slots) {
            if (slot.isEnabled()) painter.paint(c, slot, items.apply(slot));
        }
        m.popMatrix();
    }

    private static void inventory(MinecraftClient mc, DrawContext c, int sw, int sh, boolean clear,
                                  java.util.function.Function<Slot, ItemStack> items, SlotPainter under, SlotPainter over) {
        int left = (sw - 176) / 2, top = (sh - 166) / 2;
        c.fillGradient(0, 0, sw, sh, 0xC0101010, 0xD0101010);
        if (!clear) c.drawTexture(RenderPipelines.GUI_TEXTURED, Identifier.ofVanilla("textures/gui/container/inventory.png"),
                left, top, 0f, 0f, 176, 166, 256, 256);
        var handler = mc.player.playerScreenHandler;
        if (clear) for (Slot slot : handler.slots) {
            if (slot.isEnabled()) MenuStyle.gradientCardRaw(c, left + slot.x - 1, top + slot.y - 1, 18, 18, 3,
                    0x30FFFFFF, 0x66000000, 0x52000000);
        }
        player(mc, c, left, top);
        slots(c, left, top, items, under);
        for (Slot slot : handler.slots) {
            if (!slot.isEnabled()) continue;
            int sx = left + slot.x, sy = top + slot.y;
            ItemStack stack = items.apply(slot);
            if (stack.isEmpty()) {
                Identifier empty = slot.getBackgroundSprite();
                if (empty != null) c.drawGuiTexture(RenderPipelines.GUI_TEXTURED, empty, sx, sy, 16, 16);
                continue;
            }
            c.drawItem(stack, sx, sy);
            c.drawStackOverlay(mc.textRenderer, stack, sx, sy);
        }
        slots(c, left, top, items, over);
        c.drawText(mc.textRenderer, Text.translatable("container.crafting"), left + 97, top + 6, 0xFF404040, false);
        c.drawGuiTexture(RenderPipelines.GUI_TEXTURED, Identifier.ofVanilla("recipe_book/button"), left + 104, sh / 2 - 22, 20, 18);
    }

    /** Your player in the inventory. Entity pictures ignore the matrix, so the box is moved to screen coordinates first. */
    private static void player(MinecraftClient mc, DrawContext c, int left, int top) {
        var m = c.getMatrices();
        Vector2f a = m.transformPosition(left + 26, top + 8, new Vector2f());
        Vector2f b = m.transformPosition(left + 75, top + 78, new Vector2f());
        int size = Math.max(1, Math.round(30 * (b.x - a.x) / 49f));
        m.pushMatrix();
        m.identity();
        InventoryScreen.drawEntity(c, Math.round(a.x), Math.round(a.y), Math.round(b.x), Math.round(b.y), size, .0625f,
                (a.x + b.x) / 2, (a.y + b.y) / 2, mc.player);
        m.popMatrix();
    }

    // ------------------------------------------------------------------ shulker box preview

    private static ItemStack sampleBox;

    /** The box whose inside is shown: one of yours with something in it, otherwise a filled example. */
    private static ItemStack shulkerBox(MinecraftClient mc) {
        var items = mc.player.getInventory();
        for (int i = 0; i < items.size(); i++) {
            ItemStack s = items.getStack(i);
            if (s.getItem() instanceof BlockItem b && b.getBlock() instanceof ShulkerBoxBlock && ShulkerPreview.picture(s) != null) return s;
        }
        if (sampleBox == null) {
            sampleBox = new ItemStack(Items.PURPLE_SHULKER_BOX);
            List<ItemStack> in = new ArrayList<>(List.of(new ItemStack(Items.DIAMOND_SWORD), new ItemStack(Items.ENDER_PEARL, 16),
                    new ItemStack(Items.GOLDEN_APPLE, 24), new ItemStack(Items.TOTEM_OF_UNDYING), new ItemStack(Items.OBSIDIAN, 64),
                    new ItemStack(Items.ARROW, 48), new ItemStack(Items.COOKED_BEEF, 32)));
            sampleBox.set(DataComponentTypes.CONTAINER, ContainerComponent.fromStacks(in));
        }
        return sampleBox;
    }

    /** The inventory with the mouse on a shulker box: the game's own tooltip with the picture in it. */
    private static void shulker(MinecraftClient mc, DrawContext c, int sw, int sh) {
        ItemStack box = shulkerBox(mc);
        int left = (sw - 176) / 2, top = (sh - 166) / 2;
        inventory(mc, c, sw, sh, KrovexHudOverlay.enabled("clear-inventory"), box);
        var slot = mc.player.playerScreenHandler.slots.get(9);
        int sx = left + slot.x, sy = top + slot.y;
        c.drawGuiTexture(RenderPipelines.GUI_TEXTURED, Identifier.ofVanilla("container/slot_highlight_front"), sx - 4, sy - 4, 24, 24);
        var data = ShulkerPreview.picture(box);
        if (data == null) return;
        c.createNewRootLayer();                                      // over the items, as a real tooltip is
        c.drawTooltipImmediately(mc.textRenderer, List.of(TooltipComponent.of(box.getName().asOrderedText()),
                TooltipComponent.of(data)), sx + 8, sy + 8, HoveredTooltipPositioner.INSTANCE, null);
    }

    // ------------------------------------------------------------------ dynamic HUD

    /** The real FPS, ping and coordinates modules going through the module's own timing: still, fade out, change, back. */
    private static void dynamicHud(MinecraftClient mc, float x, float y, float w, float h) {
        GameView.fill(x, y, w, h, 1.6f);
        float timeout = (float) Features.value("dynamic-hud", "timeout", 5), fade = (float) Math.max(.05, Features.value("dynamic-hud", "fade", .6));
        float floor = (float) Features.value("dynamic-hud", "floor", 0);
        float t = System.nanoTime() / 1_000_000 % (long) ((timeout + fade + 2) * 1000) / 1000f;
        float alpha = t < timeout ? Math.min(1f, t / .15f) : Math.max(floor, 1f - (t - timeout) / fade);
        String[] ids = {"fps-counter", "ping", "cps-counter"};
        float cy = y + h * .14f;
        HudAlpha.set(alpha);
        try {
            for (String id : ids) {
                float[] size = com.krovex.client.hud.HudPreview.size(id);
                if (size == null) continue;
                float k = Math.min(1.2f, Math.min(w * .7f / size[0], h * .2f / size[1]));
                com.krovex.client.hud.HudPreview.draw(id, x + (w - size[0] * k) / 2, cy, k);
                cy += size[1] * k + 10;
            }
        } finally {
            HudAlpha.reset();
        }
        LivePreview.note(t < timeout ? "Changing: shown" : "Unchanged for " + Math.round(timeout) + " s: fading", x, y);
    }
}
