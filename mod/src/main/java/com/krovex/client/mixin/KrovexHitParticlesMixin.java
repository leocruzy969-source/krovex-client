package com.krovex.client.mixin;

import com.krovex.client.features.HitParticles;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleManager;
import net.minecraft.entity.Entity;
import net.minecraft.particle.ParticleEffect;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Hit Particles: switches the crit / sharpness bursts off and colours the particles a burst makes. */
@Mixin(ParticleManager.class)
abstract class KrovexHitParticlesMixin {
    // ParticleManager.addEmitter(Entity, ParticleEffect) = method_3061 (Lnet/minecraft/class_1297;Lnet/minecraft/class_2394;)V
    // (the crit / enchanted-hit burst of own hits and of the server's entity animation packet)
    @Inject(method = "method_3061", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void krovexHitBurstOff(Entity entity, ParticleEffect effect, CallbackInfo ci) {
        if (HitParticles.hidden(effect)) ci.cancel();
    }

    // ParticleManager.addParticle(ParticleEffect, double x6) = method_3056 (Lnet/minecraft/class_2394;DDDDDD)Lnet/minecraft/class_703;
    @Inject(method = "method_3056", at = @At("RETURN"), remap = false, require = 0)
    private void krovexHitTint(ParticleEffect effect, double x, double y, double z, double vx, double vy, double vz,
                               CallbackInfoReturnable<Particle> cir) {
        HitParticles.apply(cir.getReturnValue());
    }
}
