package com.krovex.client.features;

import com.krovex.client.gui.kx.Kx;
import com.krovex.client.gui.kx.menu.ModuleSpecs;
import com.krovex.client.modules.ModuleState;
import com.krovex.client.visuals.GameView;
import com.krovex.client.visuals.SpritePaint;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.texture.MipmapHelper;
import net.minecraft.client.texture.MipmapStrategy;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.Sprite;
import net.minecraft.client.texture.SpriteAtlasTexture;
import net.minecraft.util.DyeColor;
import net.minecraft.util.Identifier;

import java.util.List;

/**
 * Clear Glass. The glass pictures are repainted inside the block atlas ({@link SpritePaint}): no streaks, one flat colour,
 * with or without the thin edge. Takes effect at once, needs no resource reload and no chunk rebuild, and works the same
 * with Sodium, which draws from that atlas too. Connected glass (Continuity) uses pictures of its own and keeps them.
 */
public final class ClearGlass {
    private ClearGlass() {}

    public static final String ID = "clear-glass";

    /** The line under the module's preview. */
    public static final String NOTE = "Changes at once, no loading screen. With Edges on None, normal glass can't be seen at all. "
            + "If a resource pack gives you connected glass, that glass keeps the pack's look.";

    private static final String[] EDGES = {"Thin", "None"};
    private static final int OFF = -1;
    private static int applied = OFF;
    private static Object stamp;
    private static boolean failed;

    /** The module's settings, in order. */
    public static void controls(List<ModuleSpecs.Control> l) {
        l.add(new ModuleSpecs.Choice("Edges", "edges", EDGES));
        l.add(new ModuleSpecs.Flag("Stained glass too", "stained", true));
    }

    /** Once at start (after the keys of the modules). */
    public static void register() {
    }

    /** Every client tick, also in menus. */
    public static void tick(MinecraftClient client) {
        if (failed) return;
        boolean on = Features.on(ID);
        if (!on && applied == OFF) return;
        try {
            SpriteAtlasTexture atlas = SpritePaint.atlas(SpritePaint.BLOCKS);
            if (atlas == null) return;
            Object now = SpritePaint.stamp(atlas);
            if (now != stamp) { stamp = now; applied = OFF; }      // the atlas was rebuilt: the originals are back
            int want = !on ? OFF : (Features.value(ID, "edges", 0) >= .5 ? 1 : 0) | (Features.flag(ID, "stained", true) ? 2 : 0);
            if (want == applied) return;
            boolean none = on && (want & 1) != 0, stained = on && (want & 2) != 0;
            paint(atlas, "glass", on, none, true);
            paint(atlas, "tinted_glass", on, none, false);
            paintTop(atlas, "glass_pane_top", none, true);
            for (DyeColor dye : DyeColor.values()) {
                String name = dye.getId() + "_stained_glass";
                paint(atlas, name, stained, none, false);
                paintTop(atlas, name + "_pane_top", stained && none, false);
            }
            applied = want;
        } catch (ReflectiveOperationException | RuntimeException e) {
            failed = true;
            org.slf4j.LoggerFactory.getLogger("krovex-client").warn("Clear Glass disabled", e);
        }
    }

    private static Sprite find(SpriteAtlasTexture atlas, String name) {
        return SpritePaint.sprite(atlas, Identifier.ofVanilla("block/" + name));
    }

    /** One glass face: a flat middle (nothing at all for clear glass) and, for Thin, a one pixel edge. */
    private static void paint(SpriteAtlasTexture atlas, String name, boolean clear, boolean noEdge, boolean seeThrough)
            throws ReflectiveOperationException {
        Sprite sprite = find(atlas, name);
        if (sprite == null) return;
        if (!clear) { SpritePaint.restore(atlas, sprite); return; }
        NativeImage in = SpritePaint.original(sprite);
        int w = in.getWidth(), h = in.getHeight(), b = Math.max(1, w / 16);
        int edge = average(in, b, true), middle = average(in, b, false);
        if (edge >>> 24 == 0) edge = middle;                       // a pack whose glass has no edge already
        if (seeThrough) middle = edge & 0xFFFFFF;
        if (noEdge) edge = middle;
        NativeImage out = new NativeImage(w, h, false);
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++)
            out.setColorArgb(x, y, x < b || y < b || x >= w - b || y >= h - b ? edge : middle);
        upload(atlas, sprite, out);
    }

    /** The narrow side of a pane: only changed for "None" (gone on clear glass, the light tint on stained glass). */
    private static void paintTop(SpriteAtlasTexture atlas, String name, boolean clear, boolean seeThrough) throws ReflectiveOperationException {
        Sprite sprite = find(atlas, name);
        if (sprite == null) return;
        if (!clear) { SpritePaint.restore(atlas, sprite); return; }
        NativeImage in = SpritePaint.original(sprite);
        NativeImage out = new NativeImage(in.getWidth(), in.getHeight(), false);
        for (int y = 0; y < in.getHeight(); y++) for (int x = 0; x < in.getWidth(); x++) {
            int p = in.getColorArgb(x, y), a = seeThrough ? 0 : Math.min(p >>> 24, 0x66);
            out.setColorArgb(x, y, a << 24 | p & 0xFFFFFF);
        }
        upload(atlas, sprite, out);
    }

    private static void upload(SpriteAtlasTexture atlas, Sprite sprite, NativeImage image) {
        NativeImage[] levels = {image};
        try {
            levels = MipmapHelper.getMipmapLevelsImages(sprite.getContents().getId(), levels, atlas.getGlTexture().getMipLevels() - 1,
                    MipmapStrategy.MEAN, 0f);
            SpritePaint.write(atlas, sprite, levels);
        } finally {
            for (NativeImage level : levels) level.close();
        }
    }

    /** The mean colour and opacity of the picture's edge or middle, over the pixels that are not see-through. */
    private static int average(NativeImage in, int b, boolean edge) {
        long a = 0, r = 0, g = 0, bl = 0;
        int n = 0, w = in.getWidth(), h = in.getHeight();
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            if ((x < b || y < b || x >= w - b || y >= h - b) != edge) continue;
            int p = in.getColorArgb(x, y);
            if (p >>> 24 < 8) continue;
            n++;
            a += p >>> 24; r += p >> 16 & 255; g += p >> 8 & 255; bl += p & 255;
        }
        return n == 0 ? 0 : (int) (a / n) << 24 | (int) (r / n) << 16 | (int) (g / n) << 8 | (int) (bl / n);
    }

    /** The preview box in the module's settings (only in a world; Kx units; clipped). */
    public static void preview(ModuleState s, float x, float y, float w, float h) {
        GameView.fill(x, y, w, h, 1.2f);
        SpriteAtlasTexture atlas = SpritePaint.atlas(SpritePaint.BLOCKS);
        if (atlas != null) {
            // the real block faces straight from the atlas, 2 x 2 blocks of each kind in front of your view
            String[] kinds = {"glass", "light_blue_stained_glass", "tinted_glass"};
            float gap = w * .05f, size = Math.min((w - gap * 4) / 3, h * .62f);
            float left = x + (w - size * 3 - gap * 2) / 2, top = y + (h - size) / 2 + 8;
            for (int i = 0; i < kinds.length; i++) {
                Sprite sprite = atlas.getSprite(Identifier.ofVanilla("block/" + kinds[i]));
                var m = PreviewKit.at(left + i * (size + gap), top, Kx.px(size) / 32f);
                for (int q = 0; q < 4; q++) Kx.c.drawSpriteStretched(RenderPipelines.GUI_TEXTURED, sprite, q % 2 * 16, q / 2 * 16, 16, 16);
                m.popMatrix();
            }
        }
        PreviewKit.note(s.enabled() ? "Glass, stained glass, tinted glass" : "Module is off: normal glass", x, y);
    }
}
