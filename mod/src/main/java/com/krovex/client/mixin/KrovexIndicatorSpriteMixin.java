package com.krovex.client.mixin;

import com.krovex.client.features.Crosshair;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.util.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Crosshair Indicator: while the Krovex module is on, the corner picture of the separate "Crosshair Indicator" mod
 * (sprite namespace crosshairindicator) is not drawn, so the two do not show on top of each other.
 * method_52706 = DrawContext.drawGuiTexture(RenderPipeline, Identifier, int x, int y, int w, int h).
 */
@Mixin(DrawContext.class)
abstract class KrovexIndicatorSpriteMixin {
    @Inject(method = "method_52706(Lcom/mojang/blaze3d/pipeline/RenderPipeline;Lnet/minecraft/class_2960;IIII)V",
            at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void krovexHideOtherIndicator(RenderPipeline pipeline, Identifier sprite, int x, int y, int width, int height, CallbackInfo ci) {
        if (Crosshair.hidesSprite(sprite)) ci.cancel();
    }
}
