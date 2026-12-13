package com.krovex.client.mixin;

import com.krovex.client.hud.HotbarSkin;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.hud.InGameHud;
import net.minecraft.util.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Custom Hotbar: InGameHud.renderHotbar(DrawContext, RenderTickCounter) = method_1759 draws its background pictures
 * with DrawContext.drawGuiTexture(RenderPipeline, Identifier, int, int, int, int) = class_332.method_52706. Each of
 * those calls is wrapped: the hotbar, selection and off-hand pictures are drawn by HotbarSkin while the module is on,
 * every other picture (and everything when the module is off) goes to vanilla untouched.
 */
@Mixin(InGameHud.class)
abstract class KrovexHotbarMixin {
    @WrapOperation(method = "method_1759", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/class_332;method_52706(Lcom/mojang/blaze3d/pipeline/RenderPipeline;Lnet/minecraft/class_2960;IIII)V"),
            remap = false, require = 0)
    private void krovexHotbarPicture(DrawContext context, RenderPipeline pipeline, Identifier sprite, int x, int y, int width, int height,
                                     Operation<Void> original) {
        boolean ours = false;
        try {
            ours = HotbarSkin.draw(context, sprite, x, y, width, height);
        } catch (RuntimeException ignored) { }
        if (!ours) original.call(context, pipeline, sprite, x, y, width, height);
    }
}
