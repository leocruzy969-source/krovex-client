package com.krovex.client.features;

import net.minecraft.client.gui.DrawContext;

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

    /** {@code top} and {@code right} as InGameHud.renderFood gets them; icon i sits at x = right - i*8 - 9. */
    public static void draw(DrawContext c, float saturation, int top, int right) {
        int sat = (int) Math.ceil(saturation);
        int colour = HeartColours.saturationOutline(0xFFFFD21F);     // yellow, or matching Heart and Hunger Colours
        for (int i = 0; i < 10 && sat > i * 2; i++) {
            boolean half = sat == i * 2 + 1;
            int ix = right - i * 8 - 9;
            for (int[] p : EDGE) {
                if (half && p[0] < 4) continue;
                c.fill(ix + p[0], top + p[1], ix + p[0] + 1, top + p[1] + 1, colour);
            }
        }
    }
}
