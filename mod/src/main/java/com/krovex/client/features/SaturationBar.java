package com.krovex.client.features;

import com.krovex.client.visuals.SpritePaint;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.Sprite;
import net.minecraft.client.texture.SpriteAtlasTexture;
import net.minecraft.util.Identifier;

/**
 * The saturation outline on the hunger bar: one icon per 2 saturation points (half an outline for an odd point),
 * filling from the right like the hunger bar. Used by the HUD (KrovexSaturationBarMixin) and by the menu preview.
 */
public final class SaturationBar {
    private SaturationBar() {}

    // The black edge of vanilla's food icon (food_empty minus food_full), as {x, y} pairs on its 9x9 grid
    private static final int[][] EDGE = edge();

    private static int[][] edge() {
        String[] empty = {"..##.....", ".####....", "######...", "#######..", ".######..", "..#####..", "...######", "......###", "......##."};
        String[] full = {".........", "..##.....", ".####....", ".#####...", "..####...", "...###...", "......#..", ".......#.", "........."};
        java.util.List<int[]> out = new java.util.ArrayList<>();
        for (int y = 0; y < 9; y++) for (int x = 0; x < 9; x++)
            if (empty[y].charAt(x) == '#' && full[y].charAt(x) != '#') out.add(new int[] {x, y});
        return out.toArray(new int[0][]);
    }

    // A resource pack's own food icon (Pack Maker or any other pack): its edge pixels and a colour a little apart from it
    private static Object packStamp;
    private static int[][] packEdge;          // null = vanilla shape (use EDGE + yellow)
    private static int packSize = 9, packColour;

    /** Reads the loaded hud/food_full once per atlas build. A 9x9 picture with vanilla's shape keeps the vanilla look. */
    private static void readPack() {
        SpriteAtlasTexture atlas = SpritePaint.atlas(SpritePaint.GUI);
        if (atlas == null) return;
        Object stamp = SpritePaint.stamp(atlas);
        if (stamp == packStamp) return;
        packStamp = stamp;
        packEdge = null;
        try {
            Sprite s = SpritePaint.sprite(atlas, Identifier.ofVanilla("hud/food_full"));
            if (s == null) return;
            NativeImage img = SpritePaint.original(s);
            int w = img.getWidth(), h = img.getHeight();
            if (w != h || w < 9) return;
            boolean[] on = new boolean[w * h];
            long r = 0, g = 0, b = 0, n = 0;
            for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
                int p = img.getColorArgb(x, y);
                if ((p >>> 24) < 40) continue;
                on[y * w + x] = true;
                r += p >> 16 & 255; g += p >> 8 & 255; b += p & 255; n++;
            }
            if (n == 0) return;
            if (w == 9 && vanillaShape(on)) return;
            java.util.List<int[]> edge = new java.util.ArrayList<>();
            for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
                if (!on[y * w + x]) continue;
                boolean border = x == 0 || y == 0 || x == w - 1 || y == h - 1
                        || !on[y * w + x - 1] || !on[y * w + x + 1] || !on[(y - 1) * w + x] || !on[(y + 1) * w + x];
                if (border) edge.add(new int[] {x, y});
            }
            int avg = (int) (r / n) << 16 | (int) (g / n) << 8 | (int) (b / n);
            float light = ((avg >> 16 & 255) * .3f + (avg >> 8 & 255) * .59f + (avg & 255) * .11f) / 255f;
            // a touch apart from the icons: lighter on normal colours, darker on very light ones
            packColour = 0xFF000000 | (light < .7f ? PreviewKit.mix(avg, 0xFFFFFF, .45f) : PreviewKit.mix(avg, 0x000000, .4f));
            packSize = w;
            packEdge = edge.toArray(new int[0][]);
        } catch (ReflectiveOperationException | RuntimeException e) {
            packEdge = null;
        }
    }

    private static boolean vanillaShape(boolean[] on) {
        String[] empty = {"..##.....", ".####....", "######...", "#######..", ".######..", "..#####..", "...######", "......###", "......##."};
        for (int y = 0; y < 9; y++) for (int x = 0; x < 9; x++) if (on[y * 9 + x] != (empty[y].charAt(x) == '#')) return false;
        return true;
    }

    /** {@code top} and {@code right} as InGameHud.renderFood gets them; icon i sits at x = right - i*8 - 9. */
    public static void draw(DrawContext c, float saturation, int top, int right) {
        int sat = (int) Math.ceil(saturation);
        readPack();
        int[][] edge = packEdge != null ? packEdge : EDGE;
        int size = packEdge != null ? packSize : 9;
        int colour = packEdge != null ? HeartColours.saturationOutline(packColour)
                : HeartColours.saturationOutline(0xFFFFD21F);     // yellow, or matching Heart and Hunger Colours
        float k = 9f / size;
        for (int i = 0; i < 10 && sat > i * 2; i++) {
            boolean half = sat == i * 2 + 1;
            int ix = right - i * 8 - 9;
            var m = c.getMatrices();
            m.pushMatrix();
            m.translate(ix, top);
            m.scale(k, k);
            for (int[] p : edge) {
                if (half && p[0] * 9 < size * 4) continue;           // half a point: only the right part
                c.fill(p[0], p[1], p[0] + 1, p[1] + 1, colour);
            }
            m.popMatrix();
        }
    }
}
