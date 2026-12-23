package com.krovex.client.mixin;

import com.krovex.client.features.Features;
import net.minecraft.client.render.GameRenderer;
import net.minecraft.client.util.math.MatrixStack;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Motion Controls: camera bob, hand bob, hurt shake, the sprint FOV stretch and the portal wobble, each switchable on its own. */
@Mixin(GameRenderer.class)
abstract class KrovexMotionMixin {
    @Shadow(remap = false) private float field_4019;   // fovMultiplier
    @Shadow(remap = false) private float field_3999;   // lastFovMultiplier

    // method_3186 = GameRenderer.bobView(MatrixStack, float): called once for the camera (renderWorld, method_3188) and
    // once for the first-person hand (renderHand, method_3172). Each call is switched on its own.
    @WrapOperation(method = "method_3188", at = @At(value = "INVOKE", target = "Lnet/minecraft/class_757;method_3186(Lnet/minecraft/class_4587;F)V"), remap = false, require = 0)
    private void krovexNoCameraBob(GameRenderer self, MatrixStack matrices, float tickDelta, Operation<Void> original) {
        if (!Features.noBob()) original.call(self, matrices, tickDelta);
    }

    @WrapOperation(method = "method_3172", at = @At(value = "INVOKE", target = "Lnet/minecraft/class_757;method_3186(Lnet/minecraft/class_4587;F)V"), remap = false, require = 0)
    private void krovexNoHandBob(GameRenderer self, MatrixStack matrices, float tickDelta, Operation<Void> original) {
        if (!Features.noHandBob()) original.call(self, matrices, tickDelta);
    }

    // method_3198 = GameRenderer.tiltViewWhenHurt(MatrixStack, float)
    @Inject(method = "method_3198", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void krovexNoHurtShake(MatrixStack matrices, float tickDelta, CallbackInfo ci) {
        if (Features.noHurtShake()) ci.cancel();
    }

    // method_3199 = GameRenderer.updateFovMultiplier()
    @Inject(method = "method_3199", at = @At("RETURN"), remap = false, require = 0)
    private void krovexFlatFov(CallbackInfo ci) {
        if (Features.noSprintFov()) { field_4019 = 1f; field_3999 = 1f; }
    }

    // renderWorld bends the view by max(portal, nausea effect) x the Distortion Effects option squared, and only when that is
    // more than 0. This is that max (the only Math.max in there); the green overlay is KrovexPortalMixin.
    @ModifyExpressionValue(method = "method_3188", at = @At(value = "INVOKE", target = "Ljava/lang/Math;max(FF)F"), remap = false, require = 0)
    private float krovexNoPortalBend(float intensity) {
        return Features.noPortalWobble() ? 0f : intensity;
    }
}