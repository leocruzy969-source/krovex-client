package com.krovex.client.mixin;

import com.krovex.client.features.Features;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.hud.BossBarHud;
import net.minecraft.client.gui.hud.InGameHud;
import net.minecraft.client.render.RenderTickCounter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Boss Bar and Titles (module "boss-titles"): size / position / hide for the boss bar, size / hide for the big title
 * and subtitle servers show. Both are wrapped from the outside (push, transform, draw, pop in a finally), so another
 * mod cancelling inside can never leave the matrix stack unbalanced.
 * InGameHud.renderBossBarHud(DrawContext, RenderTickCounter) = method_70837, its one call is
 * BossBarHud.render(DrawContext) = class_337.method_1796(Lnet/minecraft/class_332;)V.
 * InGameHud.renderTitleAndSubtitle(DrawContext, RenderTickCounter) = method_55801 (title drawn around the screen centre).
 * Names and descriptors checked with kxmap -Javap.
 */
@Mixin(InGameHud.class)
abstract class KrovexBossTitleMixin {
    private static final String ID = "boss-titles";

    @WrapOperation(method = "method_70837", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/class_337;method_1796(Lnet/minecraft/class_332;)V"), remap = false, require = 0)
    private void krovexBossBar(BossBarHud hud, DrawContext context, Operation<Void> original) {
        if (!Features.on(ID)) { original.call(hud, context); return; }
        if (Features.flag(ID, "hidebar", false)) return;
        float s = (float) Math.clamp(Features.value(ID, "barsize", 1), .5, 1.5);
        float dy = (float) Math.clamp(Features.value(ID, "bary", 0), 0, 200);
        if (s == 1f && dy == 0f) { original.call(hud, context); return; }
        var m = context.getMatrices();
        float cx = context.getScaledWindowWidth() / 2f;
        m.pushMatrix();
        m.translate(cx, dy);
        m.scale(s, s);
        m.translate(-cx, 0f);
        try {
            original.call(hud, context);
        } finally {
            m.popMatrix();
        }
    }

    @WrapMethod(method = "method_55801", remap = false, require = 0)
    private void krovexTitle(DrawContext context, RenderTickCounter tickCounter, Operation<Void> original) {
        if (!Features.on(ID)) { original.call(context, tickCounter); return; }
        if (Features.flag(ID, "hidetitle", false)) return;
        float s = (float) Math.clamp(Features.value(ID, "titlesize", .6), .25, 1);
        if (s == 1f) { original.call(context, tickCounter); return; }
        var m = context.getMatrices();
        float cx = context.getScaledWindowWidth() / 2f, cy = context.getScaledWindowHeight() / 2f;
        m.pushMatrix();
        m.translate(cx, cy);
        m.scale(s, s);
        m.translate(-cx, -cy);
        try {
            original.call(context, tickCounter);
        } finally {
            m.popMatrix();
        }
    }
}
