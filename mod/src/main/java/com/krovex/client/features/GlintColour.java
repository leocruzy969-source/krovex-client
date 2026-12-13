package com.krovex.client.features;

import com.mojang.blaze3d.textures.GpuTextureView;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.item.ItemRenderer;
import net.minecraft.client.texture.AbstractTexture;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.ReloadableTexture;
import net.minecraft.client.texture.TextureContents;
import net.minecraft.util.Identifier;

/**
 * Enchant Glint Colour module. The shine on enchanted items and armor is two small pictures (the purple pattern);
 * this repaints them in the chosen colour. It reloads the game's OWN texture objects in place (ReloadableTexture.reload,
 * the call a resource reload makes), so nothing else has to know: no mixin, and every render layer keeps working.
 * The pattern comes from the active resource pack, so pack glints keep their shape and only change colour.
 * A resource reload puts the pack's picture back; the next tick notices (the texture view changed) and repaints.
 * Module off = the original picture is loaded again.
 */
public final class GlintColour {
    private GlintColour() {}

    public static final String ID = "glint-colour";
    private static final Identifier[] IDS = {ItemRenderer.ITEM_ENCHANTMENT_GLINT, ItemRenderer.ENTITY_ENCHANTMENT_GLINT};
    private static final GpuTextureView[] PAINTED = new GpuTextureView[IDS.length];
    private static final int VANILLA = -1;
    private static int applied = VANILLA;
    private static long changedAt;
    private static boolean warned;

    public static void tick(MinecraftClient mc) {
        if (mc.getOverlay() != null || mc.getTextureManager() == null) return;      // a resource reload is running
        int want = VANILLA;
        if (Features.on(ID)) {
            int i = (int) Math.clamp(Math.round(Features.value(ID, "colour", 0)), 0, HitColour.NAMES.length - 1);
            int rgb = i == 0 ? Features.accentBright() & 0xFFFFFF : HitColour.rgb(i);
            int k = (int) Math.round(Math.clamp(Features.value(ID, "strength", 1), .3, 2) * 20);
            want = k << 24 | quant(rgb);
        }
        boolean stale = false;
        if (applied != VANILLA)
            for (int i = 0; i < IDS.length; i++)
                if (mc.getTextureManager().getTexture(IDS[i]).getGlTextureView() != PAINTED[i]) stale = true;
        if (want == applied && !stale) return;
        if (want == VANILLA && stale) { applied = VANILLA; return; }                 // a reload already put the originals back
        long now = System.currentTimeMillis();
        if (!stale && applied != VANILLA && want != VANILLA && now - changedAt < 120) return;   // RGB wave: a few repaints a second
        changedAt = now;
        paint(mc, want);
    }

    /** RGB wave changes the colour every frame: round it so the pictures are repainted in steps, not constantly. */
    private static int quant(int rgb) {
        return rgb & 0xF8F8F8;
    }

    private static void paint(MinecraftClient mc, int want) {
        for (int i = 0; i < IDS.length; i++) {
            try {
                AbstractTexture texture = mc.getTextureManager().getTexture(IDS[i]);
                if (!(texture instanceof ReloadableTexture reloadable)) continue;
                TextureContents contents = TextureContents.load(mc.getResourceManager(), IDS[i]);
                if (want != VANILLA) tint(contents.image(), want & 0xFFFFFF, (want >>> 24) / 20f);
                reloadable.reload(contents);                 // uploads and closes the picture
                PAINTED[i] = reloadable.getGlTextureView();
            } catch (java.io.IOException | RuntimeException e) {
                if (!warned) {
                    warned = true;
                    org.slf4j.LoggerFactory.getLogger("krovex-client").warn("Enchant glint colour failed for {}: {}", IDS[i], e.toString());
                }
            }
        }
        applied = want;
    }

    /** Keeps each pixel's brightness (its strongest channel) and alpha, swaps the purple for the chosen colour. */
    private static void tint(NativeImage image, int rgb, float strength) {
        float r = (rgb >> 16 & 255) / 255f, g = (rgb >> 8 & 255) / 255f, b = (rgb & 255) / 255f;
        float max = Math.max(r, Math.max(g, b));
        if (max < .02f) { r = g = b = 1; max = 1; }
        r /= max; g /= max; b /= max;
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                int p = image.getColorArgb(x, y);
                float lum = Math.max(p >> 16 & 255, Math.max(p >> 8 & 255, p & 255)) * strength;
                int nr = Math.min(255, Math.round(lum * r)), ng = Math.min(255, Math.round(lum * g)), nb = Math.min(255, Math.round(lum * b));
                image.setColorArgb(x, y, p & 0xFF000000 | nr << 16 | ng << 8 | nb);
            }
        }
    }
}
