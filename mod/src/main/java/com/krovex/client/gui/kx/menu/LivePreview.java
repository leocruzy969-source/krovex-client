package com.krovex.client.gui.kx.menu;

import com.krovex.client.features.Features;
import com.krovex.client.features.Stage;
import com.krovex.client.gui.kx.Kx;
import com.krovex.client.hud.HotbarSkin;
import com.krovex.client.modules.ModuleState;
import com.krovex.client.visuals.GameView;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.item.ItemStack;
import net.minecraft.util.Identifier;

/**
 * Module previews made of the real game. The box is a window on the live game picture: {@link Stage} acts the module out
 * in the world (a preview player, a block, an item in your hand) and the game draws it; screen elements come from
 * {@link HudScenes}. Only in a world.
 */
final class LivePreview {
    private LivePreview() {}

    /** Modules with no preview at all: what they do can't be shown in a small box. */
    private static final java.util.Set<String> NONE = java.util.Set.of("weather-changer", "puddles", "motion-blur",
            "motion-controls", "background-fps", "particle-controls", "screenshot-tools", "weather-audio",
            "discord-rpc", "borderless-fullscreen", "auto-update", "capes");

    /** Draws a module's preview box itself (Kx units, already clipped to the box). Needs no stage. */
    public interface Painter { void draw(ModuleState s, float x, float y, float w, float h); }
    private static final java.util.Map<String, Painter> PAINTERS = java.util.Map.ofEntries(
            java.util.Map.entry("attack-indicator", com.krovex.client.features.AttackIndicator::preview),
            java.util.Map.entry("mace-colours", com.krovex.client.features.MaceColours::preview),
            java.util.Map.entry("weapon-skins", com.krovex.client.features.WeaponSkins::preview),
            java.util.Map.entry("shield-skins", com.krovex.client.features.ShieldSkins::preview),
            java.util.Map.entry("transparent-shield", com.krovex.client.features.ClearShield::preview),
            java.util.Map.entry("skin-totem", com.krovex.client.features.SkinTotem::preview),
            java.util.Map.entry("tier-tagger", com.krovex.client.features.TierTagger::preview),
            java.util.Map.entry("inventory-tools", com.krovex.client.features.InventoryTools::preview),
            java.util.Map.entry("heart-hunger", com.krovex.client.features.HeartColours::preview),
            java.util.Map.entry("tnt-timer", com.krovex.client.features.TntTimer::preview),
            java.util.Map.entry("cobweb-outline", com.krovex.client.features.CobwebOutline::preview),
            java.util.Map.entry("clear-glass", com.krovex.client.features.ClearGlass::preview),
            java.util.Map.entry("better-grass", com.krovex.client.features.GrassMenu::preview),
            java.util.Map.entry("streamer-mode", com.krovex.client.features.StreamerMode::preview),
            java.util.Map.entry("player-animations", AnimPreview::draw),
            java.util.Map.entry("3d-skin", SkinPreview::draw),
            java.util.Map.entry("sheathed", SheathedPreview::draw),
            java.util.Map.entry("screen-animations", com.krovex.client.features.ScreenAnims::preview),
            java.util.Map.entry("stretched-res", com.krovex.client.features.StretchedRes::preview));

    /** Modules shown as your whole screen, in its own shape. */
    private static final java.util.Set<String> WHOLE = java.util.Set.of("low-fire", "zoom", "stretched-res");

    static boolean none(String id) { return NONE.contains(id); }

    /** Modules that get the "See it in game" button. */
    private static final java.util.Set<String> LIVE = java.util.Set.of("saturation", "custom-hotbar", "skin-totem", "block-outline",
            "player-outline", "hitboxes", "own-nametag", "hit-colour", "glint-colour", "mace-colours", "weapon-skins", "shield-skins", "transparent-shield", "small-held-items", "hand-animations",
            "time-changer", "clear-view", "kill-effects", "totem-effects", "clean-explosions", "projectile-trails", "hit-particles", "item-physics", "block-overlay", "3d-skin", "better-grass", "dynamic-lights", "loot-beams", "sheathed");

    /** Whether the settings show a preview box for this module. */
    static boolean has(String id) {
        if (NONE.contains(id)) return false;
        if (ModuleSpecs.HUD.contains(id) || id.equals(com.krovex.client.features.Crosshair.ID)
                || id.equals(com.krovex.client.features.Crosshair.INDICATOR) || SkinPreview.anywhere(id)) return true;
        boolean scene = PAINTERS.containsKey(id) || Stage.IDS.contains(id) || HudScenes.IDS.contains(id) || id.equals("custom-hotbar");
        return scene && MinecraftClient.getInstance().world != null;       // scenes are made of the real game
    }

    private static final java.util.Set<String> broken = new java.util.HashSet<>();

    static boolean draw(String id, ModuleState s, float cx, float cy, float maxW, float maxH) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if ((mc.world == null || mc.player == null) && !SkinPreview.anywhere(id) || NONE.contains(id)) return false;
        Painter own = PAINTERS.get(id);
        if (own == null) Stage.request(id);
        boolean bar = id.equals("saturation") && s.value("style", 0) != 1;
        boolean hud = bar || id.equals("custom-hotbar");
        if (own == null && !hud && !Stage.IDS.contains(id) && !HudScenes.IDS.contains(id)) return false;
        float w = maxW, h = Math.min(maxH, maxW * .8f);
        if (WHOLE.contains(id)) {
            float aspect = mc.getWindow().getScaledHeight() / (float) mc.getWindow().getScaledWidth();
            h = Math.min(maxH, maxW * aspect);
            w = h / aspect;
        }
        float x = cx - w / 2, y = cy - h / 2;
        Kx.rect(x, y, w, h, 14, 0xFF101018);
        Kx.clip(x, y, w, h);
        try {
            if (own != null) own.draw(s, x, y, w, h);
            else if (hud) note(hudBottom(mc, id, s, x, y, w, h), x, y);
            else if (HudScenes.IDS.contains(id)) HudScenes.draw(id, s, x, y, w, h);
            else stage(mc, id, x, y, w, h);
        } catch (RuntimeException e) {
            // a preview must never break the menu
            if (broken.add(id)) org.slf4j.LoggerFactory.getLogger("krovex-client").warn("Preview of {} failed", id, e);
        } finally {
            Kx.unclip();
        }
        Kx.outline(x, y, w, h, 14, 1, 0x40FFFFFF);
        button(id, x, y, w, h, id.equals("custom-hotbar"));     // this one reaches the bottom
        return true;
    }

    /** The part of the game picture where the live stage is acting. */
    private static void stage(MinecraftClient mc, String id, float x, float y, float w, float h) {
        var window = mc.getWindow();
        float sw = window.getScaledWidth(), sh = window.getScaledHeight();
        // a left-handed player holds the item on the left of the screen and the shield on the right
        boolean left = mc.options.getMainArm().getValue() == net.minecraft.util.Arm.LEFT;
        switch (id) {
            case "glint-colour", "small-held-items" -> part(x, y, w, h, sw, sh, left ? .18f : .82f, .66f, .68f);       // the main hand
            case "shield-size" -> part(x, y, w, h, sw, sh, left ? .66f : .34f, .68f, .68f);                            // the off hand
            case "totem-size", "low-fire", "hand-animations" -> GameView.fill(x, y, w, h, 1f);
            case "time-changer" -> GameView.fill(x, y, w, h, 1f);
            case "dynamic-lights" -> {
                GameView.fill(x, y, w, h, 1f);
                note(Stage.torchLit() ? "Torch in your hand" : "Empty hand", x, y);
            }
            case "loot-beams" -> GameView.fill(x, y, w, h, 1.3f);
            case "kill-effects" -> GameView.fill(x, y, w, h, 1.45f);
            case "clean-explosions", "totem-effects" -> GameView.fill(x, y, w, h, 1.2f);
            case "projectile-trails" -> GameView.fill(x, y, w, h, 1.7f);
            case "own-nametag" -> GameView.fill(x, y, w, h, 1.5f);
            case "hit-colour", "hit-particles", "hitboxes" -> GameView.fill(x, y, w, h, 1.6f);
            case "player-outline", "freelook" -> part(x, y, w, h, sw, sh, .5f, .6f, .62f);               // you, in F5
            case "zoom" -> GameView.fill(x, y, w, h, 1f);
            default -> GameView.fill(x, y, w, h, 2.2f);                                                  // close: block, item, nametag
        }
        if (id.equals("glint-colour") || id.equals("small-held-items")) heldFallback(mc, id, x, y, w, h);
        if (id.equals("freelook")) note("Freelook: the camera turns, you don't", x, y);
        if (id.equals("block-outline") || id.equals("block-overlay")) {
            if (Stage.blockName() != null) note("Block near you: " + Stage.blockName(), x, y);
        }
    }

    private static final java.util.Set<String> reported = new java.util.HashSet<>();

    /** Another mod can stop the game drawing your hand: then the item is drawn here, so there is always one to see. */
    private static void heldFallback(MinecraftClient mc, String id, float x, float y, float w, float h) {
        if (!Stage.settled(id)) return;
        ItemStack stack = com.krovex.client.features.CombatVisuals.previewStack(net.minecraft.util.Hand.MAIN_HAND,
                mc.player.getMainHandStack());
        if (reported.add(id)) org.slf4j.LoggerFactory.getLogger("krovex-client").info(
                "Held preview {}: hand drawn={}, view={}, hud hidden={}, mode={}, item={}", id, Stage.handDrawn(),
                mc.options.getPerspective(), mc.options.hudHidden,
                mc.interactionManager == null ? null : mc.interactionManager.getCurrentGameMode(), stack);
        if (Stage.handDrawn() || stack.isEmpty()) return;
        float size = h * (id.equals("small-held-items") ? .4f : .65f);
        var m = Kx.c.getMatrices();
        m.pushMatrix();
        float ix = mc.options.getMainArm().getValue() == net.minecraft.util.Arm.LEFT ? x + 10 : x + w - size - 10;   // on your main-hand side
        m.translate(Kx.px(ix), Kx.px(y + h - size - 6));
        m.scale(Kx.px(size) / 16f, Kx.px(size) / 16f);
        Kx.c.drawItem(stack, 0, 0);
        m.popMatrix();
        note("Your hand isn't drawn here: item shown as an icon", x, y);
    }

    /** A box-shaped part of the screen {@code size} of its height tall, centred on the given fractions of the screen. */
    private static void part(float x, float y, float w, float h, float sw, float sh, float centreX, float centreY, float size) {
        float srcH = sh * size, srcW = srcH * w / h;
        float left = Math.clamp(sw * centreX - srcW / 2, 0, Math.max(0, sw - srcW));
        float top = Math.clamp(sh * centreY - srcH / 2, 0, Math.max(0, sh - srcH));
        GameView.draw(x, y, w, h, left, top, srcW, srcH);
    }

    /** "See it in game" along the bottom of a preview box. */
    static void button(String id, float x, float y, float w, float h) { button(id, x, y, w, h, false); }

    static void note(String text, float x, float y) {
        float tw = Kx.textW(text, 10, 700);
        Kx.rect(x + 6, y + 6, tw + 14, 20, 7, 0xD914101F);
        Kx.textBox(text, x + 13, y + 6 + (20 - 10) / 2f, 10, 700, 0xFFFFFFFF);
    }

    /** Small, in the bottom right corner (top right when the thing shown is at the bottom), so it covers nothing. */
    private static void button(String id, float x, float y, float w, float h, boolean top) {
        if (!LIVE.contains(id) || MinecraftClient.getInstance().world == null || h < 110) return;
        if (!com.krovex.client.features.OtherMods.note(id).isEmpty()) return;       // another mod does it: nothing of ours to see
        String label = "See it in game";
        float bw = Kx.textW(label, 10, 700) + 18, bh = 22, bx = x + w - bw - 6, by = top ? y + 6 : y + h - bh - 6;
        boolean over = Kx.hover("lp-live-" + id, bx, by, bw, bh);
        Kx.rect(bx, by, bw, bh, bh / 2, over ? 0xFF2A2140 : 0xE614101F);
        Kx.outline(bx, by, bw, bh, bh / 2, 1, over ? 0xCCFFFFFF : 0x66FFFFFF);
        Kx.textBox(label, bx + 9, by + (bh - 10) / 2, 10, 700, 0xFFFFFFFF);
        if (Kx.clicked("lp-live-" + id, bx, by, bw, bh)) {
            var mc = MinecraftClient.getInstance();
            mc.setScreen(new com.krovex.client.gui.kx.screens.KxLiveViewScreen(mc.currentScreen, id));
        }
    }

    /** The bottom of the screen at its real layout: hotbar, hearts and hunger bar with the module on them. */
    private static String hudBottom(MinecraftClient mc, String id, ModuleState s, float x, float y, float w, float h) {
        var window = mc.getWindow();
        int sw = window.getScaledWidth(), sh = window.getScaledHeight();
        boolean food = id.equals("saturation");                    // saturation: just the hunger bar, close up
        float srcW = food ? 96 : 200, srcH = srcW * h / w;
        float left = food ? sw / 2f + 50.5f - srcW / 2 : sw / 2f - srcW / 2, top = food ? sh - 34.5f - srcH / 2 : sh - srcH;
        GameView.draw(x, y, w, h, left, top, srcW, srcH);
        DrawContext c = Kx.c;
        var m = c.getMatrices();
        m.pushMatrix();
        float k = Kx.px(w) / srcW;
        m.translate(Kx.px(x) - left * k, Kx.px(y) - top * k);
        m.scale(k, k);                                             // from here on: the HUD's own coordinates
        var player = mc.player;
        int barX = sw / 2 - 91, rowTop = sh - 39, right = sw / 2 + 91;
        if (!food) {
            int slot = player.getInventory().getSelectedSlot();
            hotbarSprite(c, "hud/hotbar", barX, sh - 22, 182, 22);
            hotbarSprite(c, "hud/hotbar_selection", barX - 1 + slot * 20, sh - 23, 24, 23);
            for (int i = 0; i < 9; i++) {
                ItemStack stack = player.getInventory().getStack(i);
                if (stack.isEmpty()) continue;
                c.drawItem(stack, barX + 3 + i * 20, sh - 19);
                c.drawStackOverlay(mc.textRenderer, stack, barX + 3 + i * 20, sh - 19);
            }
        }
        int health = (int) Math.ceil(player.getHealth()), hunger = player.getHungerManager().getFoodLevel();
        for (int i = 0; i < 10; i++) {
            if (!food) {
                sprite(c, "hud/heart/container", barX + i * 8, rowTop, 9, 9);
                if (health > i * 2) sprite(c, health == i * 2 + 1 ? "hud/heart/half" : "hud/heart/full", barX + i * 8, rowTop, 9, 9);
            }
            int fx = right - i * 8 - 9;
            sprite(c, "hud/food_empty", fx, rowTop, 9, 9);
            if (hunger > i * 2) sprite(c, hunger == i * 2 + 1 ? "hud/food_half" : "hud/food_full", fx, rowTop, 9, 9);
        }
        float saturation = player.getHungerManager().getSaturationLevel();
        boolean example = saturation <= 0;
        if (Features.on("saturation") && Features.value("saturation", "style", 0) != 1)
            com.krovex.client.features.SaturationBar.draw(c, example ? 7 : saturation, rowTop, right);
        m.popMatrix();
        if (!s.enabled()) return "Module is off";
        if (id.equals("saturation"))
            return example ? "Example: 7 saturation" : "Your saturation: " + (int) Math.ceil(saturation);
        return "Your hotbar right now";
    }

    private static void hotbarSprite(DrawContext c, String path, int x, int y, int w, int h) {
        if (!HotbarSkin.draw(c, Identifier.ofVanilla(path), x, y, w, h)) sprite(c, path, x, y, w, h);
    }

    private static void sprite(DrawContext c, String path, int x, int y, int w, int h) {
        c.drawGuiTexture(RenderPipelines.GUI_TEXTURED, Identifier.ofVanilla(path), x, y, w, h);
    }
}
