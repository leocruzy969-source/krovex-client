package com.krovex.client.mixin;

import com.krovex.client.features.HitParticles;
import net.minecraft.client.particle.EmitterParticle;
import net.minecraft.particle.ParticleEffect;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Hit Particles: amount and colour of a burst. EmitterParticle.tick() = method_3070 ()V makes up to 16 particles per
 * step (the int constant 16 is the loop limit) with ClientWorld.addParticleClient; field_3893 = parameters.
 */
@Mixin(EmitterParticle.class)
abstract class KrovexEmitterMixin {
    @Shadow(remap = false) @Final private ParticleEffect field_3893;

    // EmitterParticle.tick = method_3070 ()V
    @Inject(method = "method_3070", at = @At("HEAD"), remap = false, require = 0)
    private void krovexBurstBegin(CallbackInfo ci) {
        HitParticles.begin(field_3893);
    }

    @Inject(method = "method_3070", at = @At("RETURN"), remap = false, require = 0)
    private void krovexBurstEnd(CallbackInfo ci) {
        HitParticles.end();
    }

    @ModifyConstant(method = "method_3070", constant = @Constant(intValue = 16), remap = false, require = 0)
    private int krovexBurstAmount(int vanilla) {
        return HitParticles.count(field_3893, vanilla);
    }
}
