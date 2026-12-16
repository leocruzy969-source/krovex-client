package com.krovex.client.hud;

import com.krovex.client.features.Features;
import com.krovex.client.gui.kx.Kx;
import com.krovex.client.gui.kx.KxPaint;
import com.krovex.client.gui.kx.KxPaint.Gradient;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.util.Identifier;

/**
 * Custom Hotbar module: the grey hotbar picture, the selected-slot frame and the off-hand slot are replaced by Krovex
 * glass (same look as the HUD modules). Items, counts, durability bars and the attack indicator are still vanilla's:
 * only those background pictures are swapped (see KrovexHotbarMixin), at the exact places vanilla draws them.
 */
public final class HotbarSkin {
    private HotbarSkin() {}

    public static final String ID = "custom-hotbar";
    private static final Identifier BAR = Identifier.ofVanilla("hud/hotbar");
    private static final Identifier SELECTION = Identifier.ofVanilla("hud/hotbar_selection");
    private static final Identifier OFF_LEFT = Identifier.ofVanilla("hud/hotbar_offhand_left");
    private static final Identifier OFF_RIGHT = Identifier.ofVanilla("hud/hotbar_offhand_right");

    /** Draws the Krovex version of one hotbar picture. False = not ours (or the module is off): vanilla draws it. */
    public static boolean draw(DrawContext c, Identifier sprite, int x, int y, int w, int h) {
        if (sprite == null || !Features.on(ID)) return false;
        int kind = sprite.equals(BAR) ? 0 : sprite.equals(SELECTION) ? 1 : sprite.equals(OFF_LEFT) ? 2 : sprite.equals(OFF_RIGHT) ? 3 : -1;
        if (kind < 0) return false;
        float gs = (float) MinecraftClient.getInstance().getWindow().getScaleFactor();
        Kx.beginHud(c, gs);                    // one unit = one GUI pixel; KxPaint itself works in screen pixels
        try {
            float k = (float) Math.clamp(Features.value(ID, "opacity", .6), 0, 1);
            boolean themed = Features.flag(ID, "accent", true);
            int accent = com.krovex.client.features.ModuleColour.accent(ID, Features.accent()) | 0xFF000000;
            switch (kind) {
                case 0 -> slab(c, gs, x, y, w, h, k);
                case 1 -> {
                    // vanilla's frame is 24 x 23 around the slot; ours sits exactly on the bar (22 x 22)
                    int line = themed ? alpha(accent, .95f) : 0xD9FFFFFF;
                    int fill = themed ? alpha(accent, .26f) : 0x2EFFFFFF;
                    // two single-colour shapes (fill, then outline): KxPaint tints one cached mask for each, so an
                    // RGB-wave accent makes no new textures
                    KxPaint.rrect(c, (x + 1) * gs, (y + 1) * gs, 22 * gs, 22 * gs, 5 * gs, Gradient.of(180, fill, fill), null, 0, 0, 0, 0);
                    KxPaint.rrect(c, (x + 1) * gs, (y + 1) * gs, 22 * gs, 22 * gs, 5 * gs, null, null, Math.max(1.5f, gs * .75f), line, 0, 0);
                }
                case 2 -> slab(c, gs, x, y + 1, 22, 22, k);
                default -> slab(c, gs, x + 7, y + 1, 22, 22, k);
            }
        } finally {
            Kx.endOverlay();
        }
        return true;
    }

    /** The glass panel of the HUD modules; at 0% only a light outline is left. */
    private static void slab(DrawContext c, float gs, float x, float y, float w, float h, float k) {
        float r = 5 * gs, line = Math.max(1f, gs * .5f);
        if (k <= 0f) {
            KxPaint.rrect(c, x * gs, y * gs, w * gs, h * gs, r, null, null, line, 0x80FFFFFF, 0, 0);
            return;
        }
        KxPaint.rrect(c, x * gs, y * gs, w * gs, h * gs, r,
                Gradient.of(180, com.krovex.client.gui.kx.Kx.themed(alpha(0xFF3A3548, .9f * k)), com.krovex.client.gui.kx.Kx.themed(alpha(0xFF1F1A2C, .9f * k))), null,
                line, alpha(0xFFFFFFFF, .22f * Math.max(k, .5f)), alpha(0xFFFFFFFF, .18f * k), 0);
    }

    private static int alpha(int argb, float a) {
        int v = Math.round(Math.clamp(a, 0f, 1f) * (argb >>> 24));
        return v << 24 | argb & 0xFFFFFF;
    }
}
