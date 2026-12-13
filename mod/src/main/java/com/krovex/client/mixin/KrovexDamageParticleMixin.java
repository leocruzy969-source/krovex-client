package com.krovex.client.mixin;

import com.krovex.client.features.HitParticles;
import net.minecraft.client.particle.BillboardParticle;
import net.minecraft.client.particle.DamageParticle;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Hit Particles: a crit / sharpness particle that was given a colour keeps it (vanilla fades green and blue every tick,
 * which would turn any colour red).
 */
@Mixin(DamageParticle.class)
abstract class KrovexDamageParticleMixin implements HitParticles.Tinted {
    @Unique private boolean krovexTinted;
    @Unique private float krovexR, krovexG, krovexB;

    @Override
    public void krovex$tint(int rgb) {
        float k = .78f + (float) Math.random() * .22f;         // a little sparkle, like vanilla's random brightness
        krovexR = (rgb >> 16 & 255) / 255f * k;
        krovexG = (rgb >> 8 & 255) / 255f * k;
        krovexB = (rgb & 255) / 255f * k;
        krovexTinted = true;
        ((BillboardParticle) (Object) this).setColor(krovexR, krovexG, krovexB);
    }

    // DamageParticle.tick = method_3070 ()V
    @Inject(method = "method_3070", at = @At("TAIL"), remap = false, require = 0)
    private void krovexKeepTint(CallbackInfo ci) {
        if (krovexTinted) ((BillboardParticle) (Object) this).setColor(krovexR, krovexG, krovexB);
    }
}
