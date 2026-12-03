package com.krovex.client.mixin;

import com.krovex.client.features.Zoom;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Zoom module: divides the world FOV by the zoom factor (the hand keeps its normal FOV). */
@Mixin(GameRenderer.class)
abstract class KrovexZoomMixin {
    // method_3196 = GameRenderer.getFov(Camera, float tickProgress, boolean changingFov)
    @Inject(method = "method_3196", at = @At("RETURN"), cancellable = true, remap = false, require = 0)
    private void krovexZoom(Camera camera, float tickProgress, boolean changingFov, CallbackInfoReturnable<Float> cir) {
        if (!changingFov) return;
        float z = Zoom.factor();
        if (z > 1.001f) cir.setReturnValue(cir.getReturnValue() / z);
    }
}
