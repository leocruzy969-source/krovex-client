package com.krovex.client.features;

import it.unimi.dsi.fastutil.ints.IntList;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.component.type.FireworkExplosionComponent;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.LightningEntity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.particle.ParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.math.Vec3d;

import java.util.List;

/**
 * Kill Effects module: when a player you fought dies (the same rule as the Profile kill count: you hit them in the last
 * 5 seconds), an effect plays where they stood. Everything is made on this client only: a lightning bolt entity that
 * exists only in the client world (negative id, cosmetic), a firework burst or plain particles. Nothing is sent.
 */
public final class KillEffects {
    private KillEffects() {}

    public static final String ID = "kill-effects";
    public static final String[] NAMES = {"Lightning", "Firework", "Explosion", "Flames", "Hearts", "Souls"};
    private static int nextId = -2_000_000;
    private static boolean warned;

    /** A player you fought just died. */
    public static void onKill(MinecraftClient mc, LivingEntity victim) {
        if (!Features.on(ID) || mc.world == null) return;
        play(mc, victim.getX(), victim.getY(), victim.getZ(), victim.getHeight());
    }

    /** The "Test effect" button: plays the chosen effect four blocks in front of you. */
    public static void test(MinecraftClient mc) {
        if (mc.world == null || mc.player == null) return;
        Vec3d look = mc.player.getRotationVec(1f);
        double len = Math.max(1e-3, Math.hypot(look.x, look.z));
        play(mc, mc.player.getX() + look.x / len * 4, mc.player.getY(), mc.player.getZ() + look.z / len * 4, 1.8f);
    }

    private static void play(MinecraftClient mc, double x, double y, double z, float height) {
        try {
            ClientWorld w = mc.world;
            var r = w.random;
            int kind = (int) Math.clamp(Math.round(Features.value(ID, "effect", 0)), 0, NAMES.length - 1);
            boolean sound = Features.flag(ID, "sound", true);
            double cy = y + height / 2.0;
            switch (kind) {
                case 0 -> {
                    LightningEntity bolt = new LightningEntity(EntityType.LIGHTNING_BOLT, w);
                    bolt.setCosmetic(true);
                    bolt.setId(nextId--);
                    if (nextId < -2_900_000) nextId = -2_000_000;
                    bolt.refreshPositionAndAngles(x, y, z, 0f, 0f);
                    w.addEntity(bolt);                       // it thunders and removes itself, like a real one
                }
                case 1 -> {
                    int c = Features.accentBright() & 0xFFFFFF;
                    var boom = new FireworkExplosionComponent(FireworkExplosionComponent.Type.LARGE_BALL, IntList.of(c), IntList.of(0xFFFFFF), true, true);
                    w.addFireworkParticle(x, cy + .6, z, 0, 0, 0, List.of(boom));
                }
                case 2 -> {
                    w.addParticleClient(ParticleTypes.EXPLOSION_EMITTER, true, true, x, cy, z, 0, 0, 0);
                    if (sound) sound(w, x, cy, z, SoundEvents.ENTITY_GENERIC_EXPLODE.value(), 1.2f, 1f);
                }
                case 3 -> {
                    burst(w, ParticleTypes.FLAME, 70, x, cy, z, .6, .16);
                    burst(w, ParticleTypes.LAVA, 14, x, cy, z, .4, .1);
                    burst(w, ParticleTypes.LARGE_SMOKE, 16, x, cy, z, .5, .05);
                    if (sound) sound(w, x, cy, z, SoundEvents.ENTITY_BLAZE_SHOOT, 1f, .8f);
                }
                case 4 -> {
                    for (int i = 0; i < 16; i++)
                        w.addParticleClient(ParticleTypes.HEART, true, true, x + (r.nextDouble() - .5) * 1.6, y + r.nextDouble() * (height + .6),
                                z + (r.nextDouble() - .5) * 1.6, 0, .05, 0);
                    if (sound) sound(w, x, cy, z, SoundEvents.ENTITY_PLAYER_LEVELUP, .7f, 1.4f);
                }
                default -> {
                    burst(w, ParticleTypes.SOUL, 40, x, cy, z, .7, .06);
                    burst(w, ParticleTypes.SOUL_FIRE_FLAME, 50, x, cy, z, .6, .1);
                    if (sound) sound(w, x, cy, z, SoundEvents.PARTICLE_SOUL_ESCAPE.value(), 2f, .9f);
                }
            }
        } catch (RuntimeException e) {
            if (!warned) {
                warned = true;
                org.slf4j.LoggerFactory.getLogger("krovex-client").warn("Kill effect failed: {}", e.toString());
            }
        }
    }

    /** {@code count} particles from random points near the centre, flying outward (a little upward). */
    private static void burst(ClientWorld w, ParticleEffect effect, int count, double x, double y, double z, double spread, double speed) {
        var r = w.random;
        for (int i = 0; i < count; i++) {
            double dx = r.nextDouble() * 2 - 1, dy = r.nextDouble() * 2 - 1, dz = r.nextDouble() * 2 - 1;
            double len = Math.max(.2, Math.sqrt(dx * dx + dy * dy + dz * dz));
            dx /= len; dy /= len; dz /= len;
            double v = speed * (.4 + r.nextDouble());
            w.addParticleClient(effect, true, true, x + dx * spread, y + dy * spread, z + dz * spread, dx * v, dy * v + speed * .5, dz * v);
        }
    }

    private static void sound(ClientWorld w, double x, double y, double z, SoundEvent event, float volume, float pitch) {
        w.playSoundClient(x, y, z, event, SoundCategory.PLAYERS, volume, pitch, false);
    }
}
