package com.krovex.client.mixin;

import com.krovex.client.features.CleanExplosions;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.client.network.ClientPlayNetworkHandler;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.network.packet.s2c.play.ExplosionS2CPacket;
import net.minecraft.particle.BlockParticleEffect;
import net.minecraft.particle.ParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.util.collection.WeightedPool;
import net.minecraft.util.math.Vec3d;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Clean Explosions: the two calls that make the smoke of an explosion the server told us about.
 * ClientPlayNetworkHandler.onExplosion(ExplosionS2CPacket) = method_11124 (Lnet/minecraft/class_2664;)V
 */
@Mixin(ClientPlayNetworkHandler.class)
abstract class KrovexCleanExplosionsMixin {
    // ClientWorld.addParticleClient(ParticleEffect, x, y, z, vx, vy, vz) = method_8406: the big puffs
    @WrapOperation(method = "method_11124(Lnet/minecraft/class_2664;)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/class_638;method_8406(Lnet/minecraft/class_2394;DDDDDD)V"),
            remap = false, require = 0)
    private void krovexCleanExplosion(ClientWorld world, ParticleEffect effect, double x, double y, double z, double vx, double vy, double vz,
                                      Operation<Void> original, @Local(argsOnly = true) ExplosionS2CPacket packet) {
        if (!CleanExplosions.replaces(packet)) {
            original.call(world, effect, x, y, z, vx, vy, vz);
            return;
        }
        CleanExplosions.explosion(world, packet.center(), packet.radius());
        if (CleanExplosions.smoke()) original.call(world, ParticleTypes.EXPLOSION, x, y, z, vx, vy, vz);       // one puff
    }

    // ClientWorld.addBlockParticleEffects(Vec3d, float, int, WeightedPool) = method_73228: the small smoke of the broken blocks
    @WrapOperation(method = "method_11124(Lnet/minecraft/class_2664;)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/class_638;method_73228(Lnet/minecraft/class_243;FILnet/minecraft/class_6012;)V"),
            remap = false, require = 0)
    private void krovexCleanSmoke(ClientWorld world, Vec3d center, float radius, int blocks, WeightedPool<BlockParticleEffect> particles,
                                  Operation<Void> original, @Local(argsOnly = true) ExplosionS2CPacket packet) {
        if (!CleanExplosions.replaces(packet)) original.call(world, center, radius, blocks, particles);
        else if (CleanExplosions.smoke() && blocks > 0) original.call(world, center, radius, Math.max(1, blocks / 8), particles);
    }
}
