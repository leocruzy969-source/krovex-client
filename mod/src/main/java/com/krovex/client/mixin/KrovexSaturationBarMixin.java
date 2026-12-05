package com.krovex.client.mixin;

import com.krovex.client.features.Features;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.hud.InGameHud;
import net.minecraft.entity.player.PlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Saturation module, "Hunger bar" look: a yellow outline around the hunger icons, one icon per 2 saturation points
 * (half an outline for an odd point), filling from the right like the hunger bar itself.
 */
@Mixin(InGameHud.class)
abstract class KrovexSaturationBarMixin {
    // The black edge of vanilla's food icon (food_empty minus food_full), as {x, y} pairs on its 9x9 grid
    @Unique private static final int[][] KROVEX_EDGE = edge();

    @Unique
    private static int[][] edge() {
        String[] empty = {"..##.....", ".####....", "######...", "#######..", ".######..", "..#####..", "...######", "......###", "......##."};
        String[] full = {".........", "..##.....", ".####....", ".#####...", "..####...", "...###...", "......#..", ".......#.", "........."};
        java.util.List<int[]> out = new java.util.ArrayList<>();
        for (int y = 0; y < 9; y++) for (int x = 0; x < 9; x++)
            if (empty[y].charAt(x) == '#' && full[y].charAt(x) != '#') out.add(new int[] {x, y});
        return out.toArray(new int[0][]);
    }

    // method_58477 = InGameHud.renderFood(DrawContext, PlayerEntity, int top, int right); icon i sits at x = right - i*8 - 9
    @Inject(method = "method_58477", at = @At("TAIL"), remap = false, require = 0)
    private void krovexSaturationOutline(DrawContext c, PlayerEntity player, int top, int right, CallbackInfo ci) {
        if (!Features.on("saturation") || Features.value("saturation", "style", 0) >= .5 && Features.value("saturation", "style", 0) < 1.5) return;
        int sat = (int) Math.ceil(player.getHungerManager().getSaturationLevel());
        int colour = 0xFFFFD21F;
        for (int i = 0; i < 10 && sat > i * 2; i++) {
            boolean half = sat == i * 2 + 1;
            int ix = right - i * 8 - 9;
            for (int[] p : KROVEX_EDGE) {
                if (half && p[0] < 4) continue;
                c.fill(ix + p[0], top + p[1], ix + p[0] + 1, top + p[1] + 1, colour);
            }
        }
    }
}
