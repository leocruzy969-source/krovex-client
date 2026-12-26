package com.krovex.client.mixin;

import com.krovex.client.features.CleanExplosions;
import net.minecraft.client.render.fog.FogRenderer;
import org.joml.Vector4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.nio.ByteBuffer;

/** Clean Explosions fades with the fog the game draws with: here are its final numbers, after every fog mod. */
@Mixin(FogRenderer.class)
abstract class KrovexBlastFogMixin {
    // FogRenderer.applyFog(ByteBuffer, int, Vector4f, environmental start / end, render distance start / end, sky end, cloud end)
    //   = method_71110 (Ljava/nio/ByteBuffer;ILorg/joml/Vector4f;FFFFFF)V
    @Inject(method = "method_71110(Ljava/nio/ByteBuffer;ILorg/joml/Vector4f;FFFFFF)V", at = @At("HEAD"), remap = false, require = 0)
    private void krovexBlastFog(ByteBuffer buffer, int offset, Vector4f colour, float airStart, float airEnd, float farStart, float farEnd,
                                float sky, float cloud, CallbackInfo ci) {
        CleanExplosions.fog(airStart, airEnd, farStart, farEnd);
    }
}
