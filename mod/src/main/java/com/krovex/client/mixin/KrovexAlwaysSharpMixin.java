package com.krovex.client.mixin;

import com.krovex.client.features.HitParticles;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.PlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Hit Particles, "Always show sharpness particles": your own landed hit gets the burst without the enchantment. */
@Mixin(PlayerEntity.class)
abstract class KrovexAlwaysSharpMixin {
    // PlayerEntity.addAttackParticlesAndSounds(Entity target, boolean criticalHit, boolean sweeping, boolean cooldownPassed,
    //   boolean pierce, float enchantDamage) = method_75200 (Lnet/minecraft/class_1297;ZZZZF)V
    // Only called after the hit landed (sidedDamage returned true); vanilla adds the burst itself when enchantDamage > 0.
    @Inject(method = "method_75200", at = @At("TAIL"), remap = false, require = 0)
    private void krovexAlwaysSharp(Entity target, boolean criticalHit, boolean sweeping, boolean cooldownPassed, boolean pierce,
                                   float enchantDamage, CallbackInfo ci) {
        HitParticles.alwaysSharp(this, target, enchantDamage);
    }
}
