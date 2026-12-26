package com.krovex.client.mixin;
import com.krovex.client.hud.KrovexHudOverlay;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import com.krovex.client.features.CombatVisuals;
import net.minecraft.entity.Entity;
import net.minecraft.particle.ParticleEffect;

@Mixin(ParticleManager.class)
abstract class KrovexParticleMixin {
    @Unique private long krovexParticleWindow;
    @Unique private int krovexParticleCount;

    @Inject(method="method_3058", at=@At("HEAD"), cancellable=true, remap=false)
    private void limitKrovexParticleBurst(Particle particle, CallbackInfo ci) {
        if (!KrovexHudOverlay.enabled("particle-controls")) return;
        long now = System.nanoTime();
        if (now - krovexParticleWindow >= 50_000_000L || krovexParticleWindow == 0) {
            krovexParticleWindow = now;
            krovexParticleCount = 0;
        }
        if (++krovexParticleCount > Math.clamp(KrovexHudOverlay.setting("particle-controls", 128), 32, 256)) ci.cancel();
    }

    /** Particle Controls switches: method_3056 = addParticle(ParticleEffect, x, y, z, vx, vy, vz) (world, packets, emitters). */
    @Inject(method="method_3056", at=@At("HEAD"), cancellable=true, remap=false, require=0)
    private void krovexHideParticleKind(ParticleEffect effect, double x, double y, double z, double vx, double vy, double vz,
                                        CallbackInfoReturnable<Particle> cir) {
        if (!CombatVisuals.particleAllowed(effect)) cir.setReturnValue(null);
    }

    /** method_3061 / method_3051 = addEmitter(Entity, ParticleEffect[, int]): the totem burst around a player. */
    @Inject(method="method_3061", at=@At("HEAD"), cancellable=true, remap=false, require=0)
    private void krovexHideEmitter(Entity entity, ParticleEffect effect, CallbackInfo ci) {
        if (effect == net.minecraft.particle.ParticleTypes.TOTEM_OF_UNDYING) com.krovex.client.features.CombatHud.totemPop(entity);
        if (!CombatVisuals.particleAllowed(effect) || effect == net.minecraft.particle.ParticleTypes.TOTEM_OF_UNDYING
                && com.krovex.client.features.TotemEffects.hides(entity)) ci.cancel();
    }

    @Inject(method="method_3051", at=@At("HEAD"), cancellable=true, remap=false, require=0)
    private void krovexHideEmitterAged(Entity entity, ParticleEffect effect, int maxAge, CallbackInfo ci) {
        if (effect == net.minecraft.particle.ParticleTypes.TOTEM_OF_UNDYING) com.krovex.client.features.CombatHud.totemPop(entity);
        if (!CombatVisuals.particleAllowed(effect) || effect == net.minecraft.particle.ParticleTypes.TOTEM_OF_UNDYING
                && com.krovex.client.features.TotemEffects.hides(entity)) ci.cancel();
    }
}
