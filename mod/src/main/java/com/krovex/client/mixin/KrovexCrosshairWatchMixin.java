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
 * Custom Crosshair "step aside": notes every picture drawn while the game draws the crosshair, so a crosshair picture
 * from ANY other mod (an indicator, a hit marker) is noticed, not only the one mod Krovex knows by name.
 * drawGuiTexture: method_52706 (plain), method_52707 (+ colour), method_71501 (+ alpha);
 * drawTexture: method_25290 (plain), method_25293 (the full one the others end in).
 */
@Mixin(DrawContext.class)
abstract class KrovexCrosshairWatchMixin {
    private static final String P = "(Lcom/mojang/blaze3d/pipeline/RenderPipeline;Lnet/minecraft/class_2960;";

    @Inject(method = "method_52706" + P + "IIII)V", at = @At("HEAD"), remap = false, require = 0)
    private void krovexWatchSprite(RenderPipeline pipeline, Identifier id, int x, int y, int w, int h, CallbackInfo ci) {
        if (Crosshair.watching()) Crosshair.sawPicture(id);
    }

    @Inject(method = "method_52707" + P + "IIIII)V", at = @At("HEAD"), remap = false, require = 0)
    private void krovexWatchSpriteColour(RenderPipeline pipeline, Identifier id, int x, int y, int w, int h, int colour, CallbackInfo ci) {
        if (Crosshair.watching()) Crosshair.sawPicture(id);
    }

    @Inject(method = "method_71501" + P + "IIIIF)V", at = @At("HEAD"), remap = false, require = 0)
    private void krovexWatchSpriteAlpha(RenderPipeline pipeline, Identifier id, int x, int y, int w, int h, float alpha, CallbackInfo ci) {
        if (Crosshair.watching()) Crosshair.sawPicture(id);
    }

    @Inject(method = "method_25290" + P + "IIFFIIII)V", at = @At("HEAD"), remap = false, require = 0)
    private void krovexWatchTexture(RenderPipeline pipeline, Identifier id, int x, int y, float u, float v, int w, int h, int tw, int th, CallbackInfo ci) {
        if (Crosshair.watching()) Crosshair.sawPicture(id);
    }

    @Inject(method = "method_25293" + P + "IIFFIIIIIII)V", at = @At("HEAD"), remap = false, require = 0)
    private void krovexWatchTextureFull(RenderPipeline pipeline, Identifier id, int x, int y, float u, float v, int w, int h,
                                        int rw, int rh, int tw, int th, int colour, CallbackInfo ci) {
        if (Crosshair.watching()) Crosshair.sawPicture(id);
    }
}
