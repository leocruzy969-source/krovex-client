package com.krovex.client.gui.kx.menu;

import com.krovex.client.KrovexClientMod;
import com.krovex.client.gui.kx.Kx;
import com.krovex.client.hud.HudElementLayout;
import com.krovex.client.hud.HudLayout;
import com.krovex.client.hud.HudLayouts;
import com.krovex.client.hud.HudPreview;
import com.krovex.client.visuals.GameView;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.util.Identifier;

import java.util.ArrayList;
import java.util.List;

/**
 * Your screen in small, as a HUD layout leaves it: your game (or your sky outside a world), Minecraft's own hotbar, hearts
 * and crosshair, and the real widgets with the layout's places and sizes. Only what that layout really shows is drawn.
 * Looked at only; nothing here can be dragged. Runs inside a Kx frame, box in Kx units with the shape of the window.
 */
public final class HudStage {
    private HudStage() {}

    /** Every element there is, in drawing order (keystrokes before CPS, which docks beside them). */
    public static final List<String> IDS;
    static {
        List<String> all = new ArrayList<>(HudLayout.MODULES);
        all.addAll(List.of(HudLayout.SPRINT, HudLayout.MUSIC_PILL, HudLayout.MUSIC_CARD));
        IDS = List.copyOf(all);
    }

    /** How many widgets {@link #draw} shows for this layout. */
    public static int count(HudLayout layout) {
        int n = 0;
        for (String id : IDS) if (HudLayouts.shown(layout, id) && HudPreview.size(id, layout.element(id)) != null) n++;
        return n;
    }

    public static void draw(HudLayout layout, float x, float y, float w, float h) {
        var skies = KrovexClientMod.skyPresetStore();
        Kx.rectRaw(x, y, w, h, 0, SkyCards.gradient(skies == null || !skies.enabled() ? null : skies.active()));
        Kx.clip(x, y, w, h);
        try {
            GameView.fill(x, y, w, h, 1f);
            vanilla(x, y, w, h);
            widgets(layout, x, y, w, h);
        } finally {
            Kx.unclip();
        }
    }

    private static void widgets(HudLayout layout, float x, float y, float w, float h) {
        int sw = Math.round(w), sh = Math.round(h);
        int[] keys = null;
        for (String id : IDS) {
            if (!HudLayouts.shown(layout, id)) continue;
            HudElementLayout l = layout.element(id);
            float[] real = HudPreview.size(id, l);
            if (real == null || real[0] <= 0 || real[1] <= 0) continue;           // nothing on the HUD
            float k = HudPreview.stageScale(w, l.scale());
            k = Math.min(k, Math.min(w / real[0], h / real[1]));
            int ew = Math.round(real[0] * k), eh = Math.round(real[1] * k);
            int[] at = l.resolvePixelPosition(sw, sh, ew, eh, HudPreview.stageUnit(w));
            at = new int[] {Math.clamp(at[0], 0, Math.max(0, sw - ew)), Math.clamp(at[1], 0, Math.max(0, sh - eh))};
            if (id.equals("keystrokes")) keys = new int[] {at[0], at[1], ew, eh};
            if (id.equals("cps-counter") && keys != null) {                       // the real HUD docks it beside the keystrokes
                int guiW = Math.max(1, MinecraftClient.getInstance().getWindow().getScaledWidth());
                int[] bar = HudElementLayout.hotbarArea(guiW, 0, w / guiW);
                bar[1] = sh - bar[3];
                int[] dock = HudElementLayout.dockBeside(new int[] {at[0], at[1], ew, eh}, keys, sw, sh, Math.max(2, Math.round(14 * k)), bar);
                if (dock != null) at = dock;
            }
            HudPreview.draw(id, x + at[0], y + at[1], k, l);
        }
    }

    /** Hotbar with your items, experience bar, hearts, food and crosshair, where Minecraft puts them. */
    private static void vanilla(float x, float y, float w, float h) {
        MinecraftClient mc = MinecraftClient.getInstance();
        int gw = mc.getWindow().getScaledWidth(), gh = mc.getWindow().getScaledHeight(), mid = gw / 2;
        var m = Kx.c.getMatrices();
        m.pushMatrix();
        try {
            m.translate(Kx.px(x), Kx.px(y));
            m.scale(Kx.px(w) / Math.max(1, gw), Kx.px(h) / Math.max(1, gh));
            sprite("hud/crosshair", (gw - 15) / 2, (gh - 15) / 2, 15, 15);
            sprite("hud/hotbar", mid - 91, gh - 22, 182, 22);
            int slot = mc.player == null ? 0 : mc.player.getInventory().getSelectedSlot();
            sprite("hud/hotbar_selection", mid - 92 + slot * 20, gh - 23, 24, 23);
            if (mc.player != null) for (int i = 0; i < 9; i++) {
                var stack = mc.player.getInventory().getStack(i);
                if (stack.isEmpty()) continue;
                Kx.c.drawItem(stack, mid - 88 + i * 20, gh - 19);
                Kx.c.drawStackOverlay(mc.textRenderer, stack, mid - 88 + i * 20, gh - 19);
            }
            sprite("hud/experience_bar_background", mid - 91, gh - 29, 182, 5);
            for (int i = 0; i < 10; i++) {
                sprite("hud/heart/container", mid - 91 + i * 8, gh - 39, 9, 9);
                sprite("hud/heart/full", mid - 91 + i * 8, gh - 39, 9, 9);
                sprite("hud/food_empty", mid + 91 - i * 8 - 9, gh - 39, 9, 9);
                sprite("hud/food_full", mid + 91 - i * 8 - 9, gh - 39, 9, 9);
            }
        } finally {
            m.popMatrix();
        }
    }

    private static void sprite(String path, int x, int y, int w, int h) {
        Kx.c.drawGuiTexture(RenderPipelines.GUI_TEXTURED, Identifier.ofVanilla(path), x, y, w, h);
    }
}
