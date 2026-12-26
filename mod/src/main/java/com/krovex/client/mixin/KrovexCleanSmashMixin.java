package com.krovex.client.mixin;

import com.krovex.client.features.CleanExplosions;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.client.world.WorldEventHandler;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.WorldAccess;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Clean Explosions: the dust pillars of a mace smash (world event 2013). */
@Mixin(WorldEventHandler.class)
abstract class KrovexCleanSmashMixin {
    // WorldEventHandler.processWorldEvent(int, BlockPos, int) = method_62194 (ILnet/minecraft/class_2338;I)V
    // ParticleUtil.spawnSmashAttackParticles(WorldAccess, BlockPos, int) = class_5945.method_58595
    @WrapOperation(method = "method_62194(ILnet/minecraft/class_2338;I)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/class_5945;method_58595(Lnet/minecraft/class_1936;Lnet/minecraft/class_2338;I)V"),
            remap = false, require = 0)
    private void krovexCleanSmash(WorldAccess world, BlockPos pos, int count, Operation<Void> original) {
        if (!CleanExplosions.replacesSmash() || !(world instanceof ClientWorld client)) {
            original.call(world, pos, count);
            return;
        }
        CleanExplosions.smash(client, pos);
        if (CleanExplosions.smoke()) original.call(world, pos, count / 10);
    }
}
