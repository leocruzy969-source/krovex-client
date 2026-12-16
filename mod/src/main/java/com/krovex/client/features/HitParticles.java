package com.krovex.client.features;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.particle.Particle;
import net.minecraft.entity.Entity;
import net.minecraft.particle.ParticleEffect;
import net.minecraft.particle.ParticleType;
import net.minecraft.particle.ParticleTypes;

/**
 * Hit Particles: style of the crit and sharpness (enchanted hit) bursts that appear on an entity when it is hit.
 * Only the bursts from hits are touched (ParticleManager.addEmitter); crit trails of arrows and the like stay vanilla.
 * Everything here is picture only. Particle Controls still has the last word: it removes particles after this.
 */
public final class HitParticles {
    private HitParticles() {}

    public static final String ID = "hit-particles";
    public static final String[] MODES = {"Vanilla", "Theme colour", "Own colour", "Off"};
    public static final String[] COLOURS = ModuleColour.withCustom("Red", "Orange", "Yellow", "Green", "Cyan", "Blue", "Pink", "White");
    private static final int[] RGB = {0xFF3B3B, 0xFF7A1A, 0xFFE03B, 0x3BFF6E, 0x3BE8FF, 0x3B6BFF, 0xFF4FC3, 0xFFFFFF};

    /** Implemented by the crit / sharpness particle (mixin): keeps the given colour for its whole life. */
    public interface Tinted {
        void krovex$tint(int rgb);
    }

    /** The colour the particles being spawned right now get (0 = leave them alone). Client thread only. */
    private static int tint;

    /** The setting key for this particle kind, or null when it is not a hit particle. */
    private static String key(ParticleEffect effect) {
        if (effect == null) return null;
        ParticleType<?> t = effect.getType();
        if (t == ParticleTypes.CRIT) return "crit";
        if (t == ParticleTypes.ENCHANTED_HIT) return "sharp";
        return null;
    }

    /** 0 Vanilla, 1 Theme colour, 2 Own colour, 3 Off; -1 = not ours (module off or another particle). */
    private static int mode(ParticleEffect effect) {
        String key = key(effect);
        if (key == null || !Features.on(ID)) return -1;
        return (int) Math.clamp(Math.round(Features.value(ID, key, 0)), 0, MODES.length - 1);
    }

    /** True = this burst is switched off. */
    public static boolean hidden(ParticleEffect effect) {
        return mode(effect) == 3;
    }

    /** How many particles one burst step makes (vanilla tries 16). */
    public static int count(ParticleEffect effect, int vanilla) {
        if (mode(effect) < 0) return vanilla;
        double amount = Math.clamp(Features.value(ID, "amount", 1), .5, 5);
        return Math.max(1, (int) Math.round(vanilla * amount));
    }

    /** A burst step starts: remember which colour its particles get. */
    public static void begin(ParticleEffect effect) {
        int m = mode(effect);
        if (m == 1) tint = 0xFF000000 | Features.accentBright() & 0xFFFFFF;
        else if (m == 2) {
            int i = (int) Math.clamp(Math.round(Features.value(ID, "colour", 0)), 0, COLOURS.length - 1);
            tint = 0xFF000000 | (ModuleColour.isCustom(COLOURS, i) ? ModuleColour.custom(ID) : RGB[Math.min(i, RGB.length - 1)]);
        }
        else tint = 0;
    }

    public static void end() {
        tint = 0;
    }

    /** Called for every particle made while a burst step runs. */
    public static void apply(Particle particle) {
        if (tint != 0 && particle instanceof Tinted t) t.krovex$tint(tint);
    }

    /**
     * "Always show sharpness particles": your own landed hit gets the sharpness burst even without the enchantment.
     * Called at the end of the vanilla "hit landed" particle code, which already made the burst when enchantDamage > 0.
     */
    public static void alwaysSharp(Object attacker, Entity target, float enchantDamage) {
        if (enchantDamage > 0f || target == null) return;
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc == null || attacker != mc.player || mc.particleManager == null) return;
        if (!Features.on(ID) || !Features.flag(ID, "always", false)) return;
        mc.particleManager.addEmitter(target, ParticleTypes.ENCHANTED_HIT);
    }
}
