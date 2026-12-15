package com.krovex.client.mixin;

import com.krovex.client.features.Crosshair;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.hud.InGameHud;
import net.minecraft.util.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Custom Crosshair: swaps only the crosshair picture (the first drawGuiTexture in InGameHud.renderCrosshair =
 * method_1736). Vanilla still decides when it shows and still draws the attack indicator under it.
 */
@Mixin(InGameHud.class)
abstract class KrovexCrosshairMixin {
    @org.spongepowered.asm.mixin.injection.Inject(method = "method_1736", at = @At("HEAD"), remap = false, require = 0)
    private void krovexCrosshairBegin(DrawContext context, net.minecraft.client.render.RenderTickCounter tickCounter,
                                      org.spongepowered.asm.mixin.injection.callback.CallbackInfo ci) {
        Crosshair.crosshairBegin();
    }

    @Redirect(method = "method_1736", remap = false, require = 0,
            at = @At(value = "INVOKE", ordinal = 0, remap = false,
                    target = "Lnet/minecraft/class_332;method_52706(Lcom/mojang/blaze3d/pipeline/RenderPipeline;Lnet/minecraft/class_2960;IIII)V"))
    private void krovexCrosshair(DrawContext context, RenderPipeline pipeline, Identifier texture, int x, int y, int w, int h) {
        if (!Crosshair.draw(context)) context.drawGuiTexture(pipeline, texture, x, y, w, h);
    }
}
