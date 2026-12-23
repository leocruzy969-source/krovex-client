package com.krovex.client.mixin;

import com.krovex.client.features.BreakParticles;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Break Particles: drops / recolours / resizes the block pieces while a break or mining particle method runs. */
@Mixin(ParticleManager.class)
abstract class KrovexBreakParticleAddMixin {
    // ParticleManager.addParticle(Particle) = method_3058 (Lnet/minecraft/class_703;)V
    @Inject(method = "method_3058(Lnet/minecraft/class_703;)V", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void krovexBreakParticle(Particle particle, CallbackInfo ci) {
        if (BreakParticles.onAdd(particle)) ci.cancel();
    }
}
