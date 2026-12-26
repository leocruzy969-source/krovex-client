package com.krovex.client.mixin;

import com.krovex.client.features.DynamicLights;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.world.LightType;
import net.minecraft.world.chunk.light.ChunkLightingView;
import net.minecraft.world.chunk.light.LightingProvider;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Dynamic Lights: everything that draws (chunks, entities, particles, your hand) asks the world's light through here. Only
 * the client world's block light gets the extra layer; the stored light and a singleplayer server's light stay as they are.
 */
@Mixin(value = LightingProvider.class, priority = 1500)
abstract class KrovexDynamicLightMixin {
    // LightingProvider.get(LightType) = method_15562 (Lnet/minecraft/class_1944;)Lnet/minecraft/class_3562;
    @ModifyReturnValue(method = "method_15562(Lnet/minecraft/class_1944;)Lnet/minecraft/class_3562;", at = @At("RETURN"), remap = false, require = 0)
    private ChunkLightingView krovexHeldLight(ChunkLightingView real, LightType type) {
        return DynamicLights.view((LightingProvider) (Object) this, type, real);
    }
}
