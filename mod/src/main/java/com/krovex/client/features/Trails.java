package com.krovex.client.features;

import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.particle.DustParticleEffect;
import net.minecraft.particle.ParticleEffect;
import net.minecraft.particle.ParticleTypes;

import java.util.Random;

/**
 * Krovex trails: a few client-side particles behind a moving player. Your own trail is the "capes" module value
 * "trail" (index into Outfits.TRAIL_KEYS); other Krovex players' come from the cape server (CapeSync.trailOf).
 * Light on purpose: one particle every few ticks per player, nothing while standing still, nothing for yourself in
 * first person, nothing beyond 48 blocks. The particles exist only on this PC (nothing is sent anywhere).
 */
public final class Trails {
    private Trails() {}

    /** Display names, same order as {@link Outfits#TRAIL_KEYS}. */
    public static final String[] NAMES = {"None", "Theme sparks", "Hearts", "Flames", "Notes", "Stars", "Snow",
            "Bubbles", "Cherry petals", "Sparkle", "Smoke"};

    private static final Random RNG = new Random();
    private static int ticks;

    public static void tick(MinecraftClient mc) {
        if (mc.world == null || mc.player == null || mc.isPaused()) return;
        ticks++;
        boolean firstPerson = mc.options.getPerspective().isFirstPerson();
        for (PlayerEntity p : mc.world.getPlayers()) {
            boolean me = p == mc.player;
            if (me && firstPerson) continue;
            int trail = me ? Outfits.myTrail() : CapeSync.trailOf(p.getUuid());
            if (trail <= 0 || trail >= NAMES.length) continue;
            if (p.isInvisible() || p.isSpectator() || p.isSleeping()) continue;
            if (!me && p.squaredDistanceTo(mc.player) > 48.0 * 48.0) continue;
            int every = trail == 2 ? 6 : trail == 4 ? 5 : 3;              // hearts and notes are big: fewer of them
            if ((ticks + p.getId()) % every != 0) continue;
            double dx = p.getX() - p.lastX, dy = p.getY() - p.lastY, dz = p.getZ() - p.lastZ;
            double speed = Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (speed < .04) continue;                                     // standing still: no trail
            double back = .35 / speed;                                     // a little behind, where the player just was
            double x = p.getX() - dx * back + (RNG.nextDouble() - .5) * .35;
            double y = p.getY() + .12 + RNG.nextDouble() * .55;
            double z = p.getZ() - dz * back + (RNG.nextDouble() - .5) * .35;
            spawn(mc, trail, x, y, z);
        }
    }

    private static void spawn(MinecraftClient mc, int trail, double x, double y, double z) {
        ParticleEffect effect;
        double vx = 0, vy = 0, vz = 0;
        switch (trail) {
            case 1 -> {          // theme sparks: dust in the theme accent
                effect = new DustParticleEffect(Features.accentBright() & 0xFFFFFF, .9f);
            }
            case 2 -> { effect = ParticleTypes.HEART; y += .5; }
            case 3 -> { effect = ParticleTypes.SMALL_FLAME; vy = .01; }
            case 4 -> { effect = ParticleTypes.NOTE; vx = RNG.nextInt(25) / 24.0; y += .6; }   // vx = the note's colour
            case 5 -> {
                effect = RNG.nextInt(3) == 0 ? ParticleTypes.END_ROD : ParticleTypes.WAX_OFF;
                vy = .005;
            }
            case 6 -> {
                effect = ParticleTypes.SNOWFLAKE;
                vx = (RNG.nextDouble() - .5) * .02;
                vy = .01;
                vz = (RNG.nextDouble() - .5) * .02;
                y += .5;
            }
            case 7 -> {          // bubbles: the pop animation (a plain bubble vanishes at once outside water)
                effect = ParticleTypes.BUBBLE_POP;
                vy = .02;
                y += .3;
            }
            case 8 -> { effect = ParticleTypes.CHERRY_LEAVES; y += .9; }
            case 9 -> {          // sparkle: bright glints, now and then a soft glow
                effect = RNG.nextInt(4) == 0 ? ParticleTypes.GLOW : ParticleTypes.ELECTRIC_SPARK;
                vx = (RNG.nextDouble() - .5) * .03;
                vy = .02;
                vz = (RNG.nextDouble() - .5) * .03;
                y += .3;
            }
            default -> { effect = ParticleTypes.SMOKE; vy = .01; }
        }
        try {
            mc.world.addParticleClient(effect, x, y, z, vx, vy, vz);
        } catch (RuntimeException ignored) { }
    }
}
