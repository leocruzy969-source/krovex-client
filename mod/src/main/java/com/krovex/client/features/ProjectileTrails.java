package com.krovex.client.features;

import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.Entity;
import net.minecraft.entity.projectile.FishingBobberEntity;
import net.minecraft.entity.projectile.ProjectileEntity;
import net.minecraft.particle.DustParticleEffect;
import net.minecraft.particle.ParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.util.math.Vec3d;

import java.util.HashMap;
import java.util.Map;

/**
 * Projectile Trails module: particles along the path of thrown and shot things (pearls, arrows, tridents, wind
 * charges, snowballs, potions). Made on this client only from where each projectile was last tick and is now; no
 * mixin, nothing sent. "Only mine" uses the owner the server already tells every client.
 */
public final class ProjectileTrails {
    private ProjectileTrails() {}

    public static final String ID = "projectile-trails";
    /** Saved as an index: never reorder. 7 = "Custom colour" (dust in the module's ModuleColour custom colour). */
    public static final String[] NAMES = {"Theme colour", "Flame", "Sparkle", "Soul fire", "Snow", "Hearts", "Notes", "Custom colour"};
    public static final int CUSTOM_STYLE = 7;
    private static Map<Integer, Vec3d> last = new HashMap<>();

    public static void tick(MinecraftClient mc) {
        if (mc.world == null || mc.player == null || !Features.on(ID)) {
            if (!last.isEmpty()) last.clear();
            return;
        }
        if (mc.isPaused()) return;
        boolean mine = Features.flag(ID, "mine", true);
        double amount = Math.clamp(Features.value(ID, "amount", 1), .1, 1);
        int style = (int) Math.clamp(Math.round(Features.value(ID, "style", 0)), 0, NAMES.length - 1);
        Map<Integer, Vec3d> seen = new HashMap<>();
        ParticleEffect effect = null;
        var random = mc.world.random;
        for (Entity e : mc.world.getEntities()) {
            if (!(e instanceof ProjectileEntity projectile) || e instanceof FishingBobberEntity) continue;
            if (mine && projectile.getOwner() != mc.player) continue;
            Vec3d now = new Vec3d(e.getX(), e.getY() + e.getHeight() / 2.0, e.getZ());
            Vec3d before = last.get(e.getId());
            seen.put(e.getId(), now);
            if (before == null) continue;
            double moved = before.distanceTo(now);
            if (moved < .06 || moved > 16) continue;                  // stuck in a block, or teleported
            if (effect == null) effect = effect(style);
            double want = Math.min(8, moved / .45) * amount;               // fewer when the Amount slider is low
            if (style == 5) want = amount;                                 // hearts are big: at most one per tick
            int steps = (int) want;
            if (random.nextDouble() < want - steps) steps++;
            for (int i = 1; i <= steps; i++) {
                double t = i / (double) steps;
                double x = before.x + (now.x - before.x) * t, y = before.y + (now.y - before.y) * t, z = before.z + (now.z - before.z) * t;
                double vx = (random.nextDouble() - .5) * .02, vy = (random.nextDouble() - .5) * .02, vz = (random.nextDouble() - .5) * .02;
                if (style == 6) vx = random.nextInt(25) / 24.0;       // a note's colour comes from its x speed
                mc.world.addParticleClient(effect, true, true, x, y, z, vx, vy, vz);
            }
        }
        last = seen;
    }

    private static ParticleEffect effect(int style) {
        return switch (style) {
            case 1 -> ParticleTypes.FLAME;
            case 2 -> ParticleTypes.END_ROD;
            case 3 -> ParticleTypes.SOUL_FIRE_FLAME;
            case 4 -> ParticleTypes.SNOWFLAKE;
            case 5 -> ParticleTypes.HEART;
            case 6 -> ParticleTypes.NOTE;
            case CUSTOM_STYLE -> new DustParticleEffect(ModuleColour.custom(ID), 1f);
            default -> new DustParticleEffect(Features.accentBright() & 0xFFFFFF, 1f);
        };
    }
}
