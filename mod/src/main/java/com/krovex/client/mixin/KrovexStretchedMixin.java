package com.krovex.client.mixin;

import com.krovex.client.features.StretchedRes;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.GameRenderer;
import net.minecraft.client.render.ProjectionMatrix3;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Stretched Resolution: the shape the world is drawn for, and the hand's when the player wants that stretched too. */
@Mixin(GameRenderer.class)
abstract class KrovexStretchedMixin {
    @Shadow(remap = false) public abstract boolean method_35765();   // isRenderingPanorama: always square pictures

    // method_22973 = GameRenderer.getBasicProjectionMatrix(float): a new matrix each call, for drawing, culling and project()
    @Inject(method = "method_22973", at = @At("RETURN"), remap = false, require = 0)
    private void krovexStretch(float fov, CallbackInfoReturnable<Matrix4f> cir) {
        if (method_35765()) return;
        var window = MinecraftClient.getInstance().getWindow();
        StretchedRes.apply(cir.getReturnValue(), window.getFramebufferWidth(), window.getFramebufferHeight());
    }

    // method_3188 = renderWorld; class_11279.method_71095 = ProjectionMatrix3.set(width, height, fov), the hand's own projection
    @WrapOperation(method = "method_3188", at = @At(value = "INVOKE", target = "Lnet/minecraft/class_11279;method_71095(IIF)Lcom/mojang/blaze3d/buffers/GpuBufferSlice;"), remap = false, require = 0)
    private GpuBufferSlice krovexStretchHand(ProjectionMatrix3 self, int width, int height, float fov, Operation<GpuBufferSlice> original) {
        return original.call(self, method_35765() ? width : StretchedRes.handWidth(width, height), height, fov);
    }
}
