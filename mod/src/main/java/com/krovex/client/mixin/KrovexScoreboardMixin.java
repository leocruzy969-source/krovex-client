package com.krovex.client.mixin;

import com.krovex.client.features.Features;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.hud.InGameHud;
import net.minecraft.scoreboard.ScoreboardObjective;
import net.minecraft.scoreboard.number.BlankNumberFormat;
import net.minecraft.scoreboard.number.NumberFormat;
import net.minecraft.util.math.ColorHelper;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Scoreboard module: size, side, vertical offset, red numbers and background of the sidebar.
 * method_1757 = InGameHud.renderScoreboardSidebar(DrawContext, ScoreboardObjective) (the one that draws);
 * method_55380 = ScoreboardObjective.getNumberFormatOr; method_25294 = DrawContext.fill (the title's box and the list's box).
 * Size and offset wrap the whole method (push, draw, pop in a finally), so another mod cancelling the sidebar can never
 * leave the matrix stack unbalanced.
 * VanillaHUD puts its own number format and its own two box colours in, whatever they were. So ours work on what it chose
 * instead of on Minecraft's values, and priority 900 (applied before other mods' mixins) gives them the last word.
 */
@Mixin(value = InGameHud.class, priority = 900)
abstract class KrovexScoreboardMixin {
    private static boolean krovex$on() { return Features.on("scoreboard"); }

    @WrapMethod(method = "method_1757", remap = false, require = 0)
    private void krovexSidebar(DrawContext ctx, ScoreboardObjective objective, Operation<Void> original) {
        if (!krovex$on()) { original.call(ctx, objective); return; }
        float s = (float) Math.clamp(Features.value("scoreboard", "scale", 1), .5, 1.5);
        float off = (float) Features.value("scoreboard", "offset", 0);
        int sw = ctx.getScaledWindowWidth(), sh = ctx.getScaledWindowHeight();
        var m = ctx.getMatrices();
        m.pushMatrix();
        m.translate(sw, sh / 2f + off);                    // scale around the right edge, middle of the screen
        m.scale(s, s);
        m.translate(-sw, -sh / 2f);
        try {
            original.call(ctx, objective);
        } finally {
            m.popMatrix();
        }
    }

    @ModifyExpressionValue(method = "method_1757", remap = false, require = 0, at = @At(value = "INVOKE", remap = false,
            target = "Lnet/minecraft/class_266;method_55380(Lnet/minecraft/class_9022;)Lnet/minecraft/class_9022;"))
    private NumberFormat krovexSidebarNumbers(NumberFormat format) {
        return krovex$on() && Features.flag("scoreboard", "hidenums", true) ? BlankNumberFormat.INSTANCE : format;
    }

    @WrapOperation(method = "method_1757", remap = false, require = 0, at = @At(value = "INVOKE", remap = false,
            target = "Lnet/minecraft/class_332;method_25294(IIIII)V"))
    private void krovexSidebarBackground(DrawContext ctx, int x1, int y1, int x2, int y2, int colour, Operation<Void> original) {
        if (krovex$on()) colour = ColorHelper.scaleAlpha(colour, (float) Features.value("scoreboard", "bg", 1));
        original.call(ctx, x1, y1, x2, y2, colour);
    }
}
