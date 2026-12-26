package com.krovex.client.mixin;

import com.krovex.client.features.DynamicLights;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.gui.hud.debug.LightLevelsDebugHudEntry;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.LightType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Dynamic Lights: the F3 screen keeps the real light level, because people read there where mobs can spawn. */
@Mixin(LightLevelsDebugHudEntry.class)
abstract class KrovexLightDebugMixin {
    // LightLevelsDebugHudEntry.render = method_72751, ClientWorld.getLightLevel(LightType, BlockPos) = method_8314
    @WrapOperation(method = "method_72751", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/class_638;method_8314(Lnet/minecraft/class_1944;Lnet/minecraft/class_2338;)I"), remap = false, require = 0)
    private int krovexRealLight(ClientWorld world, LightType type, BlockPos pos, Operation<Integer> original) {
        return DynamicLights.stored(original.call(world, type, pos), type, pos);
    }
}
