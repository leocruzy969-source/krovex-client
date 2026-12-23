package com.krovex.client.mixin;

import com.krovex.client.features.BreakParticles;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.block.BlockState;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import org.spongepowered.asm.mixin.Mixin;

/**
 * Break Particles: marks the two client methods that make block break / mining particles (see {@link BreakParticles}).
 * Wrapped from the outside, so the mark is always taken off again: other mods (Sodium Extra) cancel these methods.
 */
@Mixin(ClientWorld.class)
abstract class KrovexBreakParticlesMixin {
    // ClientWorld.addBlockBreakParticles(BlockPos, BlockState) = method_31595 (Lnet/minecraft/class_2338;Lnet/minecraft/class_2680;)V
    @WrapMethod(method = "method_31595(Lnet/minecraft/class_2338;Lnet/minecraft/class_2680;)V", remap = false, require = 0)
    private void krovexBreak(BlockPos pos, BlockState state, Operation<Void> original) {
        BreakParticles.begin(false);
        try {
            original.call(pos, state);
        } finally {
            BreakParticles.end();
        }
        BreakParticles.moreBreak((ClientWorld) (Object) this, pos, state);
    }

    // ClientWorld.spawnBlockBreakingParticle(BlockPos, Direction) = method_74254 (Lnet/minecraft/class_2338;Lnet/minecraft/class_2350;)V
    @WrapMethod(method = "method_74254(Lnet/minecraft/class_2338;Lnet/minecraft/class_2350;)V", remap = false, require = 0)
    private void krovexMining(BlockPos pos, Direction side, Operation<Void> original) {
        BreakParticles.begin(true);
        try {
            original.call(pos, side);
        } finally {
            BreakParticles.end();
        }
        BreakParticles.moreMining((ClientWorld) (Object) this, pos, side);
    }
}
