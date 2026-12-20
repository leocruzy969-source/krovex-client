package com.krovex.client.mixin;

import com.krovex.client.features.Stage;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Block Outline preview: the preview block counts as the one you look at. method_3190 = updateCrosshairTarget. */
@Mixin(GameRenderer.class)
abstract class KrovexStageTargetMixin {
    @Inject(method = "method_3190", at = @At("RETURN"), remap = false, require = 0)
    private void krovexStageTarget(float tickProgress, CallbackInfo ci) {
        var target = Stage.target();
        if (target == null) return;
        MinecraftClient mc = MinecraftClient.getInstance();
        mc.crosshairTarget = target;
        mc.targetedEntity = null;
    }
}
