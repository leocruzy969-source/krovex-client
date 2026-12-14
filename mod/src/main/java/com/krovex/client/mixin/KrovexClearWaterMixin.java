package com.krovex.client.mixin;

import com.krovex.client.features.Features;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.hud.InGameOverlayRenderer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.util.math.MatrixStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Clear View: the water picture over the screen while your head is under water (method_23069, static). The water fog stays. */
@Mixin(InGameOverlayRenderer.class)
abstract class KrovexClearWaterMixin {
    @Inject(method = "method_23069", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private static void krovexClearWater(MinecraftClient client, MatrixStack matrices, VertexConsumerProvider vertexConsumers, CallbackInfo ci) {
        if (Features.on("clear-view") && Features.flag("clear-view", "water", false)) ci.cancel();
    }
}
