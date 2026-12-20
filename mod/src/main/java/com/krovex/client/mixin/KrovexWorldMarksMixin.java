package com.krovex.client.mixin;

import com.krovex.client.features.CobwebOutline;
import com.krovex.client.features.TntTimer;
import net.minecraft.client.render.Frustum;
import net.minecraft.client.render.debug.DebugRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * TNT Timer and Cobweb Outline, drawn as the game's own gizmos: depth tested, so walls hide them.
 * method_23099 = DebugRenderer.render(Frustum, double, double, double, float), once a frame inside the gizmo scope.
 */
@Mixin(DebugRenderer.class)
abstract class KrovexWorldMarksMixin {
    @Inject(method = "method_23099", at = @At("TAIL"), remap = false, require = 0)
    private void krovexWorldMarks(Frustum frustum, double x, double y, double z, float tickProgress, CallbackInfo ci) {
        TntTimer.draw(tickProgress);
        CobwebOutline.draw();
    }
}
