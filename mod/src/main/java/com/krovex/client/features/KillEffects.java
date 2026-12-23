package com.krovex.client.features;

import it.unimi.dsi.fastutil.ints.IntList;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.component.type.FireworkExplosionComponent;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.LightningEntity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.particle.DustParticleEffect;
import net.minecraft.particle.ParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayList;
import java.util.List;

/**
 * Kill Effects module: when a player you fought dies (the same rule as the Profile kill count: you hit them in the last
 * 5 seconds), an effect plays where they stood. Everything is made on this client only: a lightning bolt entity that
 * exists only in the client world (negative id, cosmetic), a firework burst or plain particles. Nothing is sent.
 * Each effect is a short show of several steps (rings, spirals, a final burst) played over about a second by {@link #tick}.
 */
public final class KillEffects {
    private KillEffects() {}

    public static final String ID = "kill-effects";
    /** Saved by index: only ever add names at the end. */
    public static final String[] NAMES = {"Lightning", "Firework", "Explosion", "Flames", "Hearts", "Souls", "Theme burst", "Frost"};
    private static int nextId = -2_000_000;
    private static boolean warned;

    private record Step(long at, ClientWorld world, Runnable run) {}
    private static final List<Step> STEPS = new ArrayList<>();
    private static long now;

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

    /** Every client tick: runs the later steps of the effects that are playing. */
    public static void tick(MinecraftClient mc) {
        now++;
        if (STEPS.isEmpty()) return;
        if (mc.world == null) { STEPS.clear(); return; }
        if (mc.isPaused()) { for (int i = 0; i < STEPS.size(); i++) { Step s = STEPS.get(i); STEPS.set(i, new Step(s.at + 1, s.world, s.run)); } return; }
        List<Step> due = null;
        for (int i = STEPS.size() - 1; i >= 0; i--) {
            Step s = STEPS.get(i);
            if (s.world != mc.world) { STEPS.remove(i); continue; }
            if (s.at <= now) { STEPS.remove(i); if (due == null) due = new ArrayList<>(); due.add(s); }
        }
        if (due == null) return;
        for (int i = due.size() - 1; i >= 0; i--) run(due.get(i).run);
    }

    private static void run(Runnable r) {
        try {
            r.run();
        } catch (RuntimeException e) {
            if (!warned) {
                warned = true;
                org.slf4j.LoggerFactory.getLogger("krovex-client").warn("Kill effect failed: {}", e.toString());
            }
        }
    }

    private static void later(ClientWorld w, int ticks, Runnable r) {
        if (STEPS.size() < 400) STEPS.add(new Step(now + ticks, w, r));
    }

    /** The settings preview plays the chosen effect on the preview player. */
    static void preview(MinecraftClient mc, double x, double y, double z, float height) { play(mc, x, y, z, height); }

    private static void play(MinecraftClient mc, double x, double y, double z, float height) {
        ClientWorld w = mc.world;
        int kind = (int) Math.clamp(Math.round(Features.value(ID, "effect", 0)), 0, NAMES.length - 1);
        boolean sound = Features.flag(ID, "sound", true);
        double s = Math.clamp(Features.value(ID, "size", 1.25), .5, 2.5);
        double cy = y + height / 2.0;
        double top = y + height + 1.1 * s;
        run(() -> {
            switch (kind) {
                case 0 -> lightning(w, x, y, z, cy, s);
                case 1 -> firework(w, x, y, z, cy, s);
                case 2 -> explosion(w, x, y, z, cy, s, sound);
                case 3 -> flames(w, x, y, z, top, s, sound);
                case 4 -> hearts(w, x, y, z, top, s, sound);
                case 5 -> souls(w, x, y, z, top, s, sound);
                case 6 -> themeBurst(w, x, y, z, cy, top, s, sound);
                default -> frost(w, x, y, z, cy, s, sound);
            }
        });
    }

    private static void lightning(ClientWorld w, double x, double y, double z, double cy, double s) {
        if (Features.noFlashing()) {              // Hide Lightning Flashes: no bolt and no lit sky, only its sound and the sparks
            w.playSoundClient(x, y, z, SoundEvents.ENTITY_LIGHTNING_BOLT_THUNDER, SoundCategory.WEATHER, 10000f, .8f + w.random.nextFloat() * .2f, false);
            w.playSoundClient(x, y, z, SoundEvents.ENTITY_LIGHTNING_BOLT_IMPACT, SoundCategory.WEATHER, 2f, .5f + w.random.nextFloat() * .2f, false);
        } else {
            LightningEntity bolt = new LightningEntity(EntityType.LIGHTNING_BOLT, w);
            bolt.setCosmetic(true);
            bolt.setId(nextId--);
            if (nextId < -2_900_000) nextId = -2_000_000;
            bolt.refreshPositionAndAngles(x, y, z, 0f, 0f);
            w.addEntity(bolt);                   // it thunders and removes itself, like a real one
        }
        ring(w, ParticleTypes.ELECTRIC_SPARK, 40, x, y + .15, z, .3 * s, .42 * s, .02);
        burst(w, ParticleTypes.ELECTRIC_SPARK, 50, x, cy, z, .4 * s, .32 * s);
        later(w, 2, () -> ring(w, ParticleTypes.END_ROD, 28, x, y + .1, z, .5 * s, .2 * s, 0));
        for (int k = 1; k <= 4; k++) {
            int kk = k;
            later(w, k * 2, () -> column(w, ParticleTypes.ELECTRIC_SPARK, 10, x, y, z, .35 * s, 2.6 * s, .22 + kk * .04));
        }
        later(w, 6, () -> ring(w, ParticleTypes.CLOUD, 24, x, y + .1, z, .6 * s, .16 * s, .01));
        later(w, 9, () -> burst(w, ParticleTypes.LARGE_SMOKE, 14, x, y + .4, z, .5 * s, .04));
    }

    private static void firework(ClientWorld w, double x, double y, double z, double cy, double s) {
        int c = themeColour();
        column(w, ParticleTypes.FIREWORK, 22, x, y, z, .12, 1.2, .3 * s);
        ring(w, ParticleTypes.END_ROD, 24, x, y + .1, z, .3 * s, .16 * s, .01);
        double h = cy + .8 * s;
        if (Features.noFlashing()) {              // a real firework lights up white with every burst: coloured sparks instead
            DustParticleEffect dust = new DustParticleEffect(c, (float) (1.4 * s));
            later(w, 5, () -> {
                sphere(w, dust, 60, x, h, z, 1.1 * s);
                burst(w, ParticleTypes.FIREWORK, 50, x, h, z, .2 * s, .2 * s);
                sound(w, x, h, z, SoundEvents.ENTITY_FIREWORK_ROCKET_LARGE_BLAST, 1f, 1f);
            });
            if (big()) later(w, 12, () -> {
                sphere(w, dust, 60, x, h + .7 * s, z, 1.5 * s);
                burst(w, ParticleTypes.FIREWORK, 40, x, h + .7 * s, z, .2 * s, .24 * s);
            });
            return;
        }
        later(w, 5, () -> w.addFireworkParticle(x, h, z, 0, 0, 0, List.of(
                new FireworkExplosionComponent(FireworkExplosionComponent.Type.LARGE_BALL, IntList.of(c), IntList.of(0xFFFFFF), true, true))));
        if (big()) later(w, 10, () -> w.addFireworkParticle(x, h + 1.1 * s, z, 0, 0, 0, List.of(
                new FireworkExplosionComponent(FireworkExplosionComponent.Type.STAR, IntList.of(0xFFFFFF, c), IntList.of(c), true, true))));
        if (big()) later(w, 15, () -> w.addFireworkParticle(x, h + .4 * s, z, 0, 0, 0, List.of(
                new FireworkExplosionComponent(FireworkExplosionComponent.Type.BURST, IntList.of(c), IntList.of(0xFFFFFF), true, false))));
    }

    private static void explosion(ClientWorld w, double x, double y, double z, double cy, double s, boolean sound) {
        boolean big = big();
        w.addParticleClient(big ? ParticleTypes.EXPLOSION_EMITTER : ParticleTypes.EXPLOSION, true, true, x, cy, z, 0, 0, 0);
        ring(w, ParticleTypes.CLOUD, 44, x, y + .15, z, .4 * s, (big ? .5 : .28) * s, .02);
        burst(w, ParticleTypes.FLAME, big ? 60 : 24, x, cy, z, .3 * s, (big ? .34 : .16) * s);
        if (big) burst(w, ParticleTypes.LAVA, 14, x, cy, z, .4 * s, .1);
        if (sound) sound(w, x, cy, z, SoundEvents.ENTITY_GENERIC_EXPLODE.value(), big ? 1.2f : .5f, big ? .9f : 1.3f);
        later(w, 3, () -> ring(w, ParticleTypes.LARGE_SMOKE, 30, x, y + .3, z, .8 * s, .2 * s, .03));
        later(w, 5, () -> burst(w, ParticleTypes.SMALL_FLAME, 36, x, cy, z, .9 * s, .12 * s));
        for (int k = 0; k < 4; k++)
            later(w, 6 + k * 3, () -> column(w, ParticleTypes.CAMPFIRE_COSY_SMOKE, 4, x, y + .4, z, .5 * s, 1.2 * s, .06));
    }

    private static void flames(ClientWorld w, double x, double y, double z, double top, double s, boolean sound) {
        ring(w, ParticleTypes.SMALL_FLAME, 30, x, y + .1, z, .9 * s, .05, .02);
        if (sound) sound(w, x, y + 1, z, SoundEvents.ENTITY_BLAZE_SHOOT, 1f, .8f);
        int span = 14;
        for (int t = 0; t < span; t++) {
            int tt = t;
            later(w, t, () -> {
                double f = tt / (double) span, rad = (1.0 - .75 * f) * s, yy = y + .1 + (top - y) * f;
                for (int arm = 0; arm < 3; arm++)
                    for (int sub = 0; sub < 3; sub++) {
                        double a = f * Math.PI * 4 + arm * Math.PI * 2 / 3 + sub * .12;
                        w.addParticleClient(ParticleTypes.FLAME, true, true, x + Math.cos(a) * rad, yy + sub * .04, z + Math.sin(a) * rad, 0, .03, 0);
                    }
                if (tt % 3 == 0) burst(w, ParticleTypes.LAVA, 2, x, yy, z, .3 * s, .05);
            });
        }
        if (big()) later(w, span, () -> {
            burst(w, ParticleTypes.FLAME, 80, x, top, z, .15 * s, .26 * s);
            burst(w, ParticleTypes.LAVA, 12, x, top, z, .3 * s, .1);
            burst(w, ParticleTypes.LARGE_SMOKE, 18, x, top, z, .5 * s, .05);
            if (sound) sound(w, x, top, z, SoundEvents.ITEM_FIRECHARGE_USE, 1f, .7f);
        });
    }

    private static void hearts(ClientWorld w, double x, double y, double z, double top, double s, boolean sound) {
        DustParticleEffect pink = new DustParticleEffect(0xFF6FA8, (float) (1.3 * s));
        if (sound) sound(w, x, y + 1, z, SoundEvents.ENTITY_PLAYER_LEVELUP, .7f, 1.4f);
        int span = 12;
        for (int t = 0; t < span; t++) {
            int tt = t;
            later(w, t, () -> {
                double f = tt / (double) span, a = f * Math.PI * 3, rad = .8 * s, yy = y + .2 + (top - y) * f;
                w.addParticleClient(ParticleTypes.HEART, true, true, x + Math.cos(a) * rad, yy, z + Math.sin(a) * rad, 0, .04, 0);
                w.addParticleClient(ParticleTypes.HEART, true, true, x - Math.cos(a) * rad, yy, z - Math.sin(a) * rad, 0, .04, 0);
                circle(w, pink, 18, x, y + .12, z, (.3 + 1.3 * f) * s);
            });
        }
        if (big()) later(w, span, () -> {
            sphere(w, ParticleTypes.HEART, 16, x, top, z, 1.1 * s);
            sphere(w, pink, 40, x, top, z, .9 * s);
            burst(w, ParticleTypes.END_ROD, 24, x, top, z, .1, .14 * s);
            if (sound) sound(w, x, top, z, SoundEvents.BLOCK_AMETHYST_BLOCK_CHIME, 1.4f, 1.3f);
        });
    }

    private static void souls(ClientWorld w, double x, double y, double z, double top, double s, boolean sound) {
        ring(w, ParticleTypes.SOUL_FIRE_FLAME, 36, x, y + .1, z, .5 * s, .13 * s, .01);
        if (sound) sound(w, x, y + 1, z, SoundEvents.PARTICLE_SOUL_ESCAPE.value(), 2f, .9f);
        int span = 16;
        for (int t = 0; t < span; t++) {
            int tt = t;
            later(w, t, () -> {
                double f = tt / (double) span, rad = (.9 - .5 * f) * s, yy = y + .1 + (top - y) * f;
                for (int arm = 0; arm < 2; arm++) {
                    double a = f * Math.PI * 4 + arm * Math.PI;
                    w.addParticleClient(ParticleTypes.SOUL_FIRE_FLAME, true, true, x + Math.cos(a) * rad, yy, z + Math.sin(a) * rad, 0, .02, 0);
                    w.addParticleClient(ParticleTypes.SOUL_FIRE_FLAME, true, true, x + Math.cos(a + .15) * rad, yy + .05, z + Math.sin(a + .15) * rad, 0, .02, 0);
                }
                if (tt % 2 == 0) column(w, ParticleTypes.SOUL, 3, x, y + .3, z, .6 * s, 1.2, .07);
                if (tt % 4 == 0) column(w, ParticleTypes.SCULK_SOUL, 2, x, y + .3, z, .5 * s, 1.0, .09);
            });
        }
        if (big()) later(w, span, () -> {
            burst(w, ParticleTypes.SOUL, 34, x, top, z, .2 * s, .1 * s);
            burst(w, ParticleTypes.SOUL_FIRE_FLAME, 50, x, top, z, .15 * s, .18 * s);
            if (sound) sound(w, x, top, z, SoundEvents.PARTICLE_SOUL_ESCAPE.value(), 2f, .6f);
        });
    }

    /** Colour of the theme-coloured effects (Firework, Theme burst): the theme, or the module's own colour (ModuleColour). */
    private static int themeColour() {
        return ModuleColour.accent(ID, Features.accentBright()) & 0xFFFFFF;
    }

    private static void themeBurst(ClientWorld w, double x, double y, double z, double cy, double top, double s, boolean sound) {
        DustParticleEffect dust = new DustParticleEffect(themeColour(), (float) (1.4 * s));
        if (sound) sound(w, x, cy, z, SoundEvents.BLOCK_AMETHYST_BLOCK_CHIME, 1.6f, .8f);
        int span = 10;
        for (int t = 0; t < span; t++) {
            int tt = t;
            later(w, t, () -> {
                double f = tt / (double) span;
                circle(w, dust, 22, x, y + .12, z, (.3 + 1.5 * f) * s);
                circle(w, dust, 16, x, cy, z, (.2 + 1.0 * f) * s);
                for (int arm = 0; arm < 2; arm++) {
                    double a = f * Math.PI * 4 + arm * Math.PI, rad = .7 * s, yy = y + (top - y) * f;
                    w.addParticleClient(ParticleTypes.END_ROD, true, true, x + Math.cos(a) * rad, yy, z + Math.sin(a) * rad, 0, .02, 0);
                    w.addParticleClient(dust, true, true, x + Math.cos(a) * rad, yy + .1, z + Math.sin(a) * rad, 0, 0, 0);
                }
            });
        }
        if (big()) later(w, span, () -> {
            sphere(w, dust, 70, x, top, z, 1.2 * s);
            burst(w, ParticleTypes.END_ROD, 50, x, top, z, .1, .2 * s);
            burst(w, ParticleTypes.FIREWORK, 30, x, top, z, .1, .22 * s);
            if (sound) sound(w, x, top, z, SoundEvents.ENTITY_EXPERIENCE_ORB_PICKUP, .9f, .7f);
        });
    }

    private static void frost(ClientWorld w, double x, double y, double z, double cy, double s, boolean sound) {
        DustParticleEffect ice = new DustParticleEffect(0xBFEFFF, (float) (1.2 * s));
        ring(w, ParticleTypes.SNOWFLAKE, 44, x, y + .12, z, .3 * s, .3 * s, .01);
        burst(w, ParticleTypes.SNOWFLAKE, 70, x, cy, z, .3 * s, .22 * s);
        burst(w, ParticleTypes.END_ROD, 26, x, cy, z, .2 * s, .16 * s);
        if (sound) sound(w, x, cy, z, SoundEvents.BLOCK_GLASS_BREAK, 1.1f, 1.3f);
        for (int t = 1; t <= 8; t++) {
            int tt = t;
            later(w, t, () -> {
                circle(w, ice, 20, x, y + .12, z, (.4 + .2 * tt) * s);
                column(w, ParticleTypes.SNOWFLAKE, 4, x, y + 2.4 * s, z, 1.1 * s, .4, -.05);
            });
        }
        if (big()) later(w, 9, () -> {
            sphere(w, ice, 40, x, cy + .4, z, 1.3 * s);
            burst(w, ParticleTypes.CLOUD, 14, x, y + .3, z, .7 * s, .04);
        });
    }

    /** Particle count after the "Particles" slider (never below 1). */
    private static int n(int count) {
        return Math.max(1, (int) Math.round(count * Math.clamp(Features.value(ID, "amount", 1), .1, 1)));
    }

    /** False = the calm look: no explosion or big burst at the end. */
    private static boolean big() {
        return Features.flag(ID, "burst", true);
    }

    /** {@code count} particles from random points near the centre, flying outward (a little upward). */
    private static void burst(ClientWorld w, ParticleEffect effect, int count0, double x, double y, double z, double spread, double speed) {
        int count = n(count0);
        var r = w.random;
        for (int i = 0; i < count; i++) {
            double dx = r.nextDouble() * 2 - 1, dy = r.nextDouble() * 2 - 1, dz = r.nextDouble() * 2 - 1;
            double len = Math.max(.2, Math.sqrt(dx * dx + dy * dy + dz * dz));
            dx /= len; dy /= len; dz /= len;
            double v = speed * (.4 + r.nextDouble());
            w.addParticleClient(effect, true, true, x + dx * spread, y + dy * spread, z + dz * spread, dx * v, dy * v + speed * .5, dz * v);
        }
    }

    /** A flat ring of particles that fly outward: a shockwave along the ground. */
    private static void ring(ClientWorld w, ParticleEffect effect, int count0, double x, double y, double z, double radius, double out, double up) {
        int count = n(count0);
        double off = w.random.nextDouble() * Math.PI;
        for (int i = 0; i < count; i++) {
            double a = off + i * Math.PI * 2 / count, cx = Math.cos(a), sz = Math.sin(a);
            w.addParticleClient(effect, true, true, x + cx * radius, y, z + sz * radius, cx * out, up, sz * out);
        }
    }

    /** A still ring (for particles that ignore speed, such as coloured dust). */
    private static void circle(ClientWorld w, ParticleEffect effect, int count0, double x, double y, double z, double radius) {
        ring(w, effect, count0, x, y, z, radius, 0, 0);
    }

    /** Still particles on a ball's surface. */
    private static void sphere(ClientWorld w, ParticleEffect effect, int count0, double x, double y, double z, double radius) {
        int count = n(count0);
        var r = w.random;
        for (int i = 0; i < count; i++) {
            double u = r.nextDouble() * 2 - 1, a = r.nextDouble() * Math.PI * 2, q = Math.sqrt(1 - u * u);
            w.addParticleClient(effect, true, true, x + q * Math.cos(a) * radius, y + u * radius, z + q * Math.sin(a) * radius, 0, 0, 0);
        }
    }

    /** Particles at random spots in an upright cylinder, moving up (or down with a negative speed). */
    private static void column(ClientWorld w, ParticleEffect effect, int count0, double x, double y, double z, double radius, double height, double up) {
        int count = n(count0);
        var r = w.random;
        for (int i = 0; i < count; i++) {
            double a = r.nextDouble() * Math.PI * 2, d = Math.sqrt(r.nextDouble()) * radius;
            w.addParticleClient(effect, true, true, x + Math.cos(a) * d, y + r.nextDouble() * height, z + Math.sin(a) * d, 0, up * (.7 + r.nextDouble() * .6), 0);
        }
    }

    private static void sound(ClientWorld w, double x, double y, double z, SoundEvent event, float volume, float pitch) {
        w.playSoundClient(x, y, z, event, SoundCategory.PLAYERS, volume, pitch, false);
    }
}
