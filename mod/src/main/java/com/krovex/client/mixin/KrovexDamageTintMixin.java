package com.krovex.client.mixin;

import com.krovex.client.features.Features;
import com.krovex.client.features.HitColour;
import net.minecraft.client.render.command.OrderedRenderCommandQueue;
import net.minecraft.client.render.entity.LivingEntityRenderer;
import net.minecraft.client.render.entity.state.LivingEntityRenderState;
import net.minecraft.client.render.state.CameraRenderState;
import net.minecraft.client.util.math.MatrixStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Damage Tint: marks "a hurt player or mob is being drawn" (method_4054 = LivingEntityRenderer.render). */
@Mixin(LivingEntityRenderer.class)
abstract class KrovexDamageTintMixin {
    @Inject(method = "method_4054(Lnet/minecraft/class_10042;Lnet/minecraft/class_4587;Lnet/minecraft/class_11659;Lnet/minecraft/class_12075;)V",
            at = @At("HEAD"), remap = false, require = 0)
    private void krovexTintStart(LivingEntityRenderState state, MatrixStack matrices, OrderedRenderCommandQueue queue,
                                 CameraRenderState camera, CallbackInfo ci) {
        HitColour.tinting = state.hurt && Features.on("hit-colour");
    }

    @Inject(method = "method_4054(Lnet/minecraft/class_10042;Lnet/minecraft/class_4587;Lnet/minecraft/class_11659;Lnet/minecraft/class_12075;)V",
            at = @At("RETURN"), remap = false, require = 0)
    private void krovexTintEnd(LivingEntityRenderState state, MatrixStack matrices, OrderedRenderCommandQueue queue,
                               CameraRenderState camera, CallbackInfo ci) {
        HitColour.tinting = false;
    }
}
