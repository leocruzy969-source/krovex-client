package com.krovex.client.mixin;

import com.krovex.client.features.PauseCam;
import net.minecraft.client.render.GameRenderer;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** No first-person hand while the Spotlight pause camera shows your player. method_3172 = GameRenderer.renderHand. */
@Mixin(GameRenderer.class)
abstract class KrovexPauseHandMixin {
    @Inject(method = "method_3172", remap = false, require = 0, at = @At("HEAD"), cancellable = true)
    private void krovexNoHand(float tickProgress, boolean sleeping, Matrix4f matrix, CallbackInfo ci) {
        if (PauseCam.showingPlayer() || com.krovex.client.features.Stage.hidesHand()) ci.cancel();
    }
}
