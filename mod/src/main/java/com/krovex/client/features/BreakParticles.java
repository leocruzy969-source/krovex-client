package com.krovex.client.features;

import net.minecraft.client.particle.BlockDustParticle;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;

import java.util.concurrent.ThreadLocalRandom;

/**
 * Break Particles: the block pieces that fly when a block breaks (ClientWorld.addBlockBreakParticles) and the small
 * cracks while you mine one (ClientWorld.spawnBlockBreakingParticle). Amount, colour and size. Picture only.
 *
 * <p>While one of those two methods runs ({@link #begin}/{@link #end}, from KrovexBreakParticlesMixin) every
 * BlockDustParticle that reaches ParticleManager.addParticle(Particle) goes through {@link #onAdd}: it is dropped
 * (amount below 100%), or recoloured / resized. Above 100% the method is simply run again (whole extra rounds, then a
 * last round that keeps only the fraction).
 */
public final class BreakParticles {
    private BreakParticles() {}

    public static final String ID = "break-particles";
    public static final String[] COLOURS = ModuleColour.withCustom("Block's own", "Theme colour", "White", "Black", "Red",
            "Orange", "Yellow", "Green", "Cyan", "Blue", "Purple", "Pink");
    /** RGB of the plain colours, from index 2 (White) on. */
    private static final int[] RGB = {0xFFFFFF, 0x202020, 0xFF3B3B, 0xFF7A1A, 0xFFE03B, 0x3BFF6E, 0x3BE8FF, 0x3B6BFF,
            0x9B4FFF, 0xFF4FC3};

    /** Nesting of the two vanilla methods (client thread only). */
    private static int depth;
    /** Chance each particle of the round running now is kept. */
    private static double keep = 1;
    /** True while this class re-runs a vanilla method for amounts above 100%. */
    private static boolean repeating;

    private static boolean on() {
        return Features.on(ID);
    }

    /** Amount 0..3 (1 = vanilla). */
    private static double amount() {
        return Math.clamp(Features.value(ID, "amount", 1), 0, 3);
    }

    private static boolean miningToo() {
        return Features.flag(ID, "mining", true);
    }

    /** A vanilla break / mining particle method starts. */
    public static void begin(boolean mining) {
        depth++;
        if (repeating) return;
        if (!on() || mining && !miningToo()) {
            keep = 1;
            return;
        }
        keep = Math.min(1, amount());
    }

    /** That method is over. Must follow every {@link #begin}: until then all block dust in the world counts as break pieces. */
    public static void end() {
        depth = Math.max(0, depth - 1);
    }

    /** After a vanilla break particle method: run the extra rounds when the amount is above 100%. */
    public static void moreBreak(ClientWorld world, BlockPos pos, net.minecraft.block.BlockState state) {
        if (depth > 0 || repeating || world == null || !on()) return;
        repeat(() -> world.addBlockBreakParticles(pos, state));
    }

    /** After a vanilla mining particle call: same, for the one crack particle it makes. */
    public static void moreMining(ClientWorld world, BlockPos pos, Direction side) {
        if (depth > 0 || repeating || world == null || !on() || !miningToo()) return;
        repeat(() -> world.spawnBlockBreakingParticle(pos, side));
    }

    private static void repeat(Runnable round) {
        double a = amount();
        if (a <= 1) return;
        int whole = (int) Math.floor(a - 1);
        double frac = a - 1 - whole;
        repeating = true;
        try {
            keep = 1;
            for (int i = 0; i < whole; i++) round.run();
            if (frac > .01) {
                keep = frac;
                round.run();
            }
        } finally {
            repeating = false;
            keep = 1;
        }
    }

    /** True = drop this particle. Called for every particle added while one of the two methods runs. */
    public static boolean onAdd(Particle particle) {
        if (depth <= 0 || !(particle instanceof BlockDustParticle dust) || !on()) return false;
        if (keep < 1 && ThreadLocalRandom.current().nextDouble() >= keep) return true;
        int rgb = colour();
        if (rgb >= 0) dust.setColor((rgb >> 16 & 255) / 255f, (rgb >> 8 & 255) / 255f, (rgb & 255) / 255f);
        double size = Math.clamp(Features.value(ID, "size", 1), .5, 2.5);
        if (Math.abs(size - 1) > .01) dust.scale((float) size);
        return false;
    }

    /** -1 = the block's own colour. */
    private static int colour() {
        int i = (int) Math.clamp(Math.round(Features.value(ID, "colour", 0)), 0, COLOURS.length - 1);
        if (i == 0) return -1;
        if (i == 1) return Features.accentBright() & 0xFFFFFF;
        if (ModuleColour.isCustom(COLOURS, i)) return ModuleColour.custom(ID);
        return RGB[Math.min(i - 2, RGB.length - 1)];
    }
}
