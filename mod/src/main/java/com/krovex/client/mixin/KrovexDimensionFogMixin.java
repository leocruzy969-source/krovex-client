package com.krovex.client.mixin;

import com.krovex.client.features.DimensionFog;
import com.krovex.client.sky.SkyRenderer;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.block.enums.CameraSubmersionType;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.RenderTickCounter;
import net.minecraft.client.render.fog.FogData;
import net.minecraft.client.render.fog.FogRenderer;
import net.minecraft.client.world.ClientWorld;
import org.joml.Vector4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Dimension Fog: the render distance fog (set after the fog modifiers) and the fog colour. The environmental fog is
 * scaled in KrovexAtmosphericFogMixin. A Krovex sky keeps its own fog colour (KrovexFogMixin).
 */
@Mixin(FogRenderer.class)
abstract class KrovexDimensionFogMixin {
    // FogRenderer.applyFog(Camera, int, RenderTickCounter, float, ClientWorld)
    //   = method_3211 (Lnet/minecraft/class_4184;ILnet/minecraft/class_9779;FLnet/minecraft/class_638;)Lorg/joml/Vector4f;
    // Its one RenderSystem.getDevice() call is the spot where every number is set and nobody has read one yet. The numbers
    // are changed in the FogData itself: Sodium takes them from there for the blocks, the game for everything else.
    @Inject(method = "method_3211(Lnet/minecraft/class_4184;ILnet/minecraft/class_9779;FLnet/minecraft/class_638;)Lorg/joml/Vector4f;",
            at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/systems/RenderSystem;getDevice()Lcom/mojang/blaze3d/systems/GpuDevice;"),
            remap = false, require = 0)
    private void krovexRenderDistanceFog(Camera camera, int viewDistance, RenderTickCounter ticks, float skyDarkness, ClientWorld world,
                                         CallbackInfoReturnable<Vector4f> cir, @Local FogData fog) {
        DimensionFog.applyRenderDistance(fog, viewDistance);
    }

    // FogRenderer.getFogColor(Camera, float, ClientWorld, int, float) = method_62185
    @Inject(method = "method_62185(Lnet/minecraft/class_4184;FLnet/minecraft/class_638;IF)Lorg/joml/Vector4f;",
            at = @At("RETURN"), cancellable = true, remap = false, require = 0)
    private void krovexDimensionFogColour(Camera camera, float tickDelta, ClientWorld world, int viewDistance, float skyDarkness,
                                          CallbackInfoReturnable<Vector4f> cir) {
        if (SkyRenderer.activeCustom() != null || camera == null || camera.getSubmersionType() != CameraSubmersionType.NONE) return;
        Vector4f c = DimensionFog.colour(camera, world, cir.getReturnValue());
        if (c != null) cir.setReturnValue(c);
    }
}
