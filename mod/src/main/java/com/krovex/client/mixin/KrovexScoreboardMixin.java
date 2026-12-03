package com.krovex.client.mixin;

import com.krovex.client.features.Features;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.hud.InGameHud;
import net.minecraft.scoreboard.ScoreboardObjective;
import net.minecraft.scoreboard.number.BlankNumberFormat;
import net.minecraft.scoreboard.number.NumberFormat;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Scoreboard module: size, side, vertical offset, red numbers and background of the sidebar.
 * method_1757 = InGameHud.renderScoreboardSidebar(DrawContext, ScoreboardObjective) (the one that draws);
 * method_55380 = ScoreboardObjective.getNumberFormatOr; the 0.3 / 0.4 constants are the two background opacities.
 */
@Mixin(InGameHud.class)
abstract class KrovexScoreboardMixin {
    private static boolean krovex$on() { return Features.on("scoreboard"); }

    @Inject(method = "method_1757", at = @At("HEAD"), remap = false, require = 0)
    private void krovexSidebarStart(DrawContext ctx, ScoreboardObjective objective, CallbackInfo ci) {
        if (!krovex$on()) return;
        float s = (float) Math.clamp(Features.value("scoreboard", "scale", 1), .5, 1.5);
        float off = (float) Features.value("scoreboard", "offset", 0);
        int sw = ctx.getScaledWindowWidth(), sh = ctx.getScaledWindowHeight();
        var m = ctx.getMatrices();
        m.pushMatrix();
        m.translate(sw, sh / 2f + off);                    // scale around the right edge, middle of the screen
        m.scale(s, s);
        m.translate(-sw, -sh / 2f);
    }

    @Inject(method = "method_1757", at = @At("RETURN"), remap = false, require = 0)
    private void krovexSidebarEnd(DrawContext ctx, ScoreboardObjective objective, CallbackInfo ci) {
        if (krovex$on()) ctx.getMatrices().popMatrix();
    }

    @Redirect(method = "method_1757", remap = false, require = 0, at = @At(value = "INVOKE", remap = false,
            target = "Lnet/minecraft/class_266;method_55380(Lnet/minecraft/class_9022;)Lnet/minecraft/class_9022;"))
    private NumberFormat krovexSidebarNumbers(ScoreboardObjective objective, NumberFormat fallback) {
        if (krovex$on() && Features.flag("scoreboard", "hidenums", true)) return BlankNumberFormat.INSTANCE;
        return objective.getNumberFormatOr(fallback);
    }

    @ModifyConstant(method = "method_1757", constant = {@Constant(floatValue = 0.3f), @Constant(floatValue = 0.4f)}, remap = false, require = 0)
    private float krovexSidebarBackground(float opacity) {
        return krovex$on() ? opacity * (float) Math.clamp(Features.value("scoreboard", "bg", 1), 0, 1) : opacity;
    }
}
