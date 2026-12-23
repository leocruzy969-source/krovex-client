package com.krovex.client.mixin;

import com.krovex.client.features.DimensionFog;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.RenderTickCounter;
import net.minecraft.client.render.fog.AtmosphericFogModifier;
import net.minecraft.client.render.fog.FogData;
import net.minecraft.client.world.ClientWorld;
import org.spongepowered.asm.mixin.Mixin;

/** Dimension Fog: scales the normal air fog (the only fog this modifier makes). */
@Mixin(AtmosphericFogModifier.class)
abstract class KrovexAtmosphericFogMixin {
    // AtmosphericFogModifier.applyStartEndModifier(FogData, Camera, ClientWorld, float, RenderTickCounter)
    //   = method_42591 (Lnet/minecraft/class_7285;Lnet/minecraft/class_4184;Lnet/minecraft/class_638;FLnet/minecraft/class_9779;)V
    // Wrapped from the outside: a mod that removes the fog (No Fog) cancels this method at its start.
    @WrapMethod(method = "method_42591(Lnet/minecraft/class_7285;Lnet/minecraft/class_4184;Lnet/minecraft/class_638;FLnet/minecraft/class_9779;)V",
            remap = false, require = 0)
    private void krovexDimensionFog(FogData fog, Camera camera, ClientWorld world, float viewDistance, RenderTickCounter ticks, Operation<Void> original) {
        original.call(fog, camera, world, viewDistance, ticks);
        DimensionFog.applyAtmospheric(fog, camera, world, viewDistance, ticks.getTickProgress(false));
    }
}
