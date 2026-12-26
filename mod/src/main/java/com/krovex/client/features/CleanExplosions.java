package com.krovex.client.features;

import com.krovex.client.gui.kx.menu.ModuleSpecs;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.RenderLayers;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.network.packet.s2c.play.ExplosionS2CPacket;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;

import java.util.List;

/**
 * Clean Explosions: a short soft flash and one ring running outward instead of the grey smoke of an explosion, and a flat
 * ring over the ground instead of the dust pillars of a mace smash. Picture only: sound, knockback and damage stay.
 *
 * <p>It starts where the client reads the explosion packet and the smash event (KrovexCleanExplosionsMixin, KrovexCleanSmashMixin),
 * so wind charges (their own particle), Kill Effects and every other explosion particle stay as they are. The ring follows
 * the power the server sends, so a crystal still looks bigger than a creeper.
 *
 * <p>The shapes are plain see-through quads in the world (the game's debug quads layer, as Block Overlay uses), drawn after
 * water and glass like particles: depth tested, so walls hide them, and faded with the game's fog, so they never show
 * further than the smoke would have. A fixed pool, nothing is made anew per frame.
 */
public final class CleanExplosions {
    private CleanExplosions() {}

    public static final String ID = "clean-explosions";

    /** The line under the module's preview. */
    public static final String NOTE = "Only what you see changes: sound, knockback and damage stay the same. The stronger the explosion, the wider the ring. "
            + "Wind charges keep their own look. With Hide Lightning Flashes on there is no flash, only the ring.";

    private static final int POOL = 24, STEPS = 64;
    private static final float[] COS = new float[STEPS + 1], SIN = new float[STEPS + 1], SEEN = new float[STEPS + 1];
    static {
        for (int i = 0; i <= STEPS; i++) {
            double a = i % STEPS * Math.PI * 2 / STEPS;
            COS[i] = (float) Math.cos(a);
            SIN[i] = (float) Math.sin(a);
        }
    }

    /** One explosion or smash. {@code ground} = height of the ring, {@code y} = height of the explosion itself. */
    private static final class Blast {
        boolean live, smash;
        double x, y, z, ground;
        float reach, age, lasts, speed, flash;     // blocks, seconds, seconds, clock speed, strength of the flash 0..1
    }

    private static final Blast[] BLASTS = new Blast[POOL];
    static { for (int i = 0; i < POOL; i++) BLASTS[i] = new Blast(); }

    private static int living;
    private static ClientWorld world;
    private static long lastFrame, lastFlash;
    private static boolean failed;

    /** The game's fog of this frame (KrovexBlastFogMixin). */
    private static float airStart = Float.MAX_VALUE, airEnd = Float.MAX_VALUE, farStart = Float.MAX_VALUE, farEnd = Float.MAX_VALUE;

    /** The module's settings, in order. */
    public static void controls(List<ModuleSpecs.Control> l) {
        l.add(new ModuleSpecs.Flag("Explosions", "explosions", true));
        l.add(new ModuleSpecs.Flag("Mace smashes", "smashes", true));
        l.add(new ModuleSpecs.Pick("Colour", "colour", HitColour.NAMES));
        l.add(ModuleSpecs.pickerFor("colour", HitColour.NAMES));
        l.add(new ModuleSpecs.Slider("Size", "size", .5, 1.5, 1, .05, ModuleSpecs::pct));
        l.add(new ModuleSpecs.Slider("Strength", "strength", .2, 1, .8, .05, ModuleSpecs::pct));
        l.add(new ModuleSpecs.Flag("Keep a little smoke", "smoke", false));
        l.add(new ModuleSpecs.Buttons(new String[] {"Test effect (closes the menu)"}, new Runnable[] {() -> {
            MinecraftClient mc = MinecraftClient.getInstance();
            if (mc.world == null) return;
            mc.setScreen(null);
            test(mc);
        }}));
    }

    /** Once at start. */
    public static void register() {
        try {
            WorldRenderEvents.END_MAIN.register(context -> {
                if (living > 0) frame(context.worldState().cameraRenderState.pos, context.consumers());
            });
        } catch (Throwable t) {                   // a Fabric API without this event: Minecraft's own smoke stays
            fail(t);
        }
    }

    private static void fail(Throwable t) {
        clear();
        if (failed) return;
        failed = true;
        org.slf4j.LoggerFactory.getLogger("krovex-client").warn("Clean Explosions is off until the next start: {}", t.toString());
    }

    private static void clear() {
        for (Blast b : BLASTS) b.live = false;
        living = 0;
    }

    /** Every client tick: another world (or none) has none of these. */
    public static void tick(MinecraftClient mc) {
        if (mc.world == world) return;
        world = mc.world;
        clear();
    }

    // ------------------------------------------------------------------ what happens in the game

    /** True when this explosion gets the ring. Told by its particle: wind charges and special server effects have their own. */
    public static boolean replaces(ExplosionS2CPacket packet) {
        if (failed || !Features.on(ID) || !Features.flag(ID, "explosions", true)) return false;
        var kind = packet.explosionParticle().getType();
        return kind == ParticleTypes.EXPLOSION || kind == ParticleTypes.EXPLOSION_EMITTER;
    }

    public static boolean replacesSmash() {
        return !failed && Features.on(ID) && Features.flag(ID, "smashes", true);
    }

    public static boolean smoke() { return Features.flag(ID, "smoke", false); }

    public static void explosion(ClientWorld w, Vec3d at, float power) {
        try {                                     // this runs while a packet is read: an exception here would end the connection
            add(w, at.x, at.y, at.z, ground(w, at.x, at.y, at.z, 2), power >= 1 ? Math.min(power, 16f) : 1, false, 0);
        } catch (RuntimeException e) {
            fail(e);
        }
    }

    /** {@code on} = the block that was hit. As far as the dust would have been seen (32 blocks), 3.5 blocks wide like its push. */
    public static void smash(ClientWorld w, BlockPos on) {
        try {
            double x = on.getX() + .5, z = on.getZ() + .5;
            var shape = w.getBlockState(on).getCollisionShape(w, on);
            double y = on.getY() + (shape.isEmpty() ? 1 : shape.getMax(Direction.Axis.Y));
            if (MinecraftClient.getInstance().gameRenderer.getCamera().getCameraPos().squaredDistanceTo(x, y, z) > 1024) return;
            add(w, x, y, z, y, 3.5f, true, 0);
        } catch (RuntimeException e) {
            fail(e);
        }
    }

    /** The top of the ground up to {@code depth} blocks below, or the height itself when it happens in the air. */
    static double ground(ClientWorld w, double x, double y, double z, int depth) {
        BlockPos.Mutable at = new BlockPos.Mutable();
        int from = (int) Math.floor(y + .05);
        for (int i = 0; i <= depth; i++) {
            at.set(Math.floor(x), from - i, Math.floor(z));
            var shape = w.getBlockState(at).getCollisionShape(w, at);
            if (shape.isEmpty()) continue;
            double top = at.getY() + shape.getMax(Direction.Axis.Y);
            if (top <= y + .3) return top;        // else the block that is exploding, such as the respawn anchor
        }
        return y;
    }

    private static void add(ClientWorld w, double x, double y, double z, double ground, float reach, boolean smash, float wait) {
        if (w != world) { world = w; clear(); }
        Blast free = null;
        for (Blast b : BLASTS) {
            if (!b.live) { if (free == null || free.live) free = b; continue; }
            if (b.smash == smash) {
                double dx = b.x - x, dy = b.y - y, dz = b.z - z, near = dx * dx + dy * dy + dz * dz;
                if (near < .5 && wait == 0 && b.age >= 0 && b.age < .06f) { b.reach = Math.max(b.reach, reach); return; }
                if (near < 16) b.speed = 1.8f;    // crystal after crystal on one spot: the older ring makes room
            }
            if (free == null || free.live && b.age / b.lasts > free.age / free.lasts) free = b;
        }
        long now = System.nanoTime();
        if (living == 0) lastFrame = now;
        if (!free.live) living++;
        free.live = true;
        free.smash = smash;
        free.x = x; free.y = y; free.z = z; free.ground = ground;
        free.reach = reach;
        free.age = -wait;
        free.speed = 1;
        free.lasts = smash ? .5f : .36f + .03f * Math.min(reach, 8f);
        // many in a row must not blink: a flash soon after another one is much weaker
        free.flash = smash ? 0 : Math.clamp((now - lastFlash) / 6e8f, .2f, 1f);
        if (!smash) lastFlash = now;
    }

    /** The "Test effect" button: an explosion as strong as a creeper's four blocks in front of you, then a mace smash. */
    public static void test(MinecraftClient mc) {
        if (mc.world == null || mc.player == null || failed) return;
        Vec3d look = mc.player.getRotationVec(1f);
        double len = Math.max(1e-3, Math.hypot(look.x, look.z));
        show(mc.world, mc.player.getX() + look.x / len * 4, mc.player.getY(), mc.player.getZ() + look.z / len * 4, 3f);
    }

    /** Both effects one after the other (only the ones that are switched on). Also the settings preview. */
    static void show(ClientWorld w, double x, double y, double z, float power) {
        double ground = ground(w, x, y, z, 2);
        boolean first = Features.flag(ID, "explosions", true);
        if (first) add(w, x, y, z, ground, power, false, 0);
        if (Features.flag(ID, "smashes", true)) add(w, x, ground, z, ground, 3.5f, true, first ? 1.1f : 0);
    }

    // ------------------------------------------------------------------ drawing

    /** The numbers the game sends to its shaders: fog by distance (air, water, blindness ...) and by render distance. */
    public static void fog(float environmentalStart, float environmentalEnd, float renderDistanceStart, float renderDistanceEnd) {
        airStart = environmentalStart; airEnd = environmentalEnd;
        farStart = renderDistanceStart; farEnd = renderDistanceEnd;
    }

    private static float into(float d, float start, float end) {
        return d <= start ? 0 : d >= end ? 1 : (d - start) / (end - start);
    }

    /** How much of a point is left in the fog, 0..1 (the same sum as the game's shaders). */
    static float clear(float x, float y, float z) {
        float flat = x * x + z * z;
        float air = into((float) Math.sqrt(flat + y * y), airStart, airEnd);
        return 1 - Math.max(air, into(Math.max((float) Math.sqrt(flat), Math.abs(y)), farStart, farEnd));
    }

    private static void frame(Vec3d camera, VertexConsumerProvider consumers) {
        MinecraftClient mc = MinecraftClient.getInstance();
        long now = System.nanoTime();
        float dt = mc.isPaused() ? 0 : Math.min((now - lastFrame) / 1e9f, .1f);
        lastFrame = now;
        if (consumers == null) return;
        try {
            int rgb = HitColour.colourFor(ID, (int) Math.round(Features.value(ID, "colour", 0))) & 0xFFFFFF;
            float size = (float) Math.clamp(Features.value(ID, "size", 1), .5, 1.5);
            float strength = (float) Math.clamp(Features.value(ID, "strength", .8), .2, 1);
            RenderLayer layer = RenderLayers.debugQuads();
            draw(consumers.getBuffer(layer), camera, dt, rgb, size, strength, !Features.noFlashing());
            if (consumers instanceof VertexConsumerProvider.Immediate immediate) immediate.draw(layer);
        } catch (RuntimeException | LinkageError e) {
            fail(e);
        }
    }

    /** Moves every blast on by {@code dt} seconds and draws it, seen from {@code camera}. */
    static void draw(VertexConsumer vc, Vec3d camera, float dt, int rgb, float size, float strength, boolean flashes) {
        for (Blast b : BLASTS) {
            if (!b.live) continue;
            b.age += dt * b.speed;
            if (b.age >= b.lasts) { b.live = false; living--; continue; }
            if (b.age < 0) continue;
            float x = (float) (b.x - camera.x), y = (float) (b.y - camera.y), z = (float) (b.z - camera.z);
            float floor = (float) (b.ground - camera.y) + .04f;
            float t = b.age / b.lasts, away = (float) Math.sqrt(x * x + y * y + z * z), full = b.reach * size;
            float run = 1 - (1 - t) * (1 - t) * (1 - t), r = full * (.12f + .88f * run);            // fast start, soft stop
            float left = 1 - t * t * t;
            if (flashes && b.flash > 0) flash(vc, x, y, z, floor, away, full, b.age, rgb, strength * b.flash);
            if (!b.smash) shell(vc, x, y, z, away, r, rgb, .34f * strength * left * left);
            ring(vc, x, floor, z, away, r, full * (.34f - .2f * run), rgb, strength * left);
        }
    }

    /** {@code white} = how far towards white, below 0 towards black. */
    static int colour(int rgb, float white, float alpha) {
        int a = Math.clamp(Math.round(alpha * 255), 0, 255);
        int r = rgb >> 16 & 255, g = rgb >> 8 & 255, b = rgb & 255;
        if (white < 0) return a << 24 | Math.round(r * (1 + white)) << 16 | Math.round(g * (1 + white)) << 8 | Math.round(b * (1 + white));
        return a << 24 | r + Math.round((255 - r) * white) << 16 | g + Math.round((255 - g) * white) << 8 | b + Math.round((255 - b) * white);
    }

    /** Corners per circle: fewer for a small one far away. Always divides STEPS. */
    private static int stride(float r, float away) {
        float seen = r / Math.max(1f, away - r);
        return seen > .35f ? 1 : seen > .1f ? 2 : 4;
    }

    /** The ring on the ground: a bright edge, a soft darker tail behind it (that keeps a light ring readable on snow) and a low glow standing on the edge, so it also shows from the side. */
    private static void ring(VertexConsumer vc, float x, float y, float z, float away, float r, float width, int rgb, float alpha) {
        if (alpha < .01f) return;
        float in = Math.max(0, r - width), mid = Math.max(0, r - width * .4f), line = Math.max(0, r - width * .17f), edge = r - width * .06f;
        float high = y + Math.min(width * .6f, r * .3f);
        int step = stride(r, away), none = colour(rgb, 0, 0), dark = colour(rgb, -.35f, 0);
        for (int i = 0; i <= STEPS; i += step) SEEN[i] = alpha * clear(x + COS[i] * edge, y, z + SIN[i] * edge);
        for (int i = step; i <= STEPS; i += step) {
            float c0 = COS[i - step], s0 = SIN[i - step], c = COS[i], s = SIN[i], f0 = SEEN[i - step], f = SEEN[i];
            if (f < .004f && f0 < .004f) continue;
            int tail0 = colour(rgb, -.35f, f0 * .4f), tail = colour(rgb, -.35f, f * .4f);
            int edge0 = colour(rgb, .3f, f0 * .95f), edge1 = colour(rgb, .3f, f * .95f);
            flat(vc, x, y, z, c0, s0, c, s, in, mid, dark, dark, tail0, tail);
            flat(vc, x, y, z, c0, s0, c, s, mid, line, tail0, tail, edge0, edge1);
            flat(vc, x, y, z, c0, s0, c, s, line, edge, edge0, edge1, edge0, edge1);
            flat(vc, x, y, z, c0, s0, c, s, edge, r, edge0, edge1, none, none);
        }
        // the standing glow after the whole flat ring: mixed piece by piece, seams would show where it covers the ring
        for (int i = step; i <= STEPS; i += step) {
            float c0 = COS[i - step], s0 = SIN[i - step], c = COS[i], s = SIN[i], f0 = SEEN[i - step], f = SEEN[i];
            if (f < .004f && f0 < .004f) continue;
            vc.vertex(x + c0 * edge, y, z + s0 * edge).color(colour(rgb, .12f, f0 * .55f));
            vc.vertex(x + c * edge, y, z + s * edge).color(colour(rgb, .12f, f * .55f));
            vc.vertex(x + c * edge, high, z + s * edge).color(none);
            vc.vertex(x + c0 * edge, high, z + s0 * edge).color(none);
        }
    }

    /** One piece of a flat ring between the radii a and b. */
    private static void flat(VertexConsumer vc, float x, float y, float z, float c0, float s0, float c1, float s1, float a, float b,
                             int a0, int a1, int b0, int b1) {
        vc.vertex(x + c0 * a, y, z + s0 * a).color(a0);
        vc.vertex(x + c1 * a, y, z + s1 * a).color(a1);
        vc.vertex(x + c1 * b, y, z + s1 * b).color(b1);
        vc.vertex(x + c0 * b, y, z + s0 * b).color(b0);
    }

    /** The two directions across the line of sight to a point: set in {@link #right} and {@link #up}. */
    private static final float[] right = new float[3], up = new float[3];

    private static void face(float x, float y, float z, float away) {
        float d = Math.max(away, 1e-4f), dx = x / d, dy = y / d, dz = z / d, flat = (float) Math.sqrt(dx * dx + dz * dz);
        if (flat < 1e-3f) { right[0] = 1; right[2] = 0; }
        else { right[0] = -dz / flat; right[2] = dx / flat; }
        right[1] = 0;
        up[0] = -right[2] * dy;                   // right x forward
        up[1] = right[2] * dx - right[0] * dz;
        up[2] = right[0] * dy;
    }

    private static VertexConsumer facing(VertexConsumer vc, float x, float y, float z, int i, float r) {
        float a = COS[i] * r, b = SIN[i] * r;
        return vc.vertex(x + right[0] * a + up[0] * b, y + up[1] * b, z + right[2] * a + up[2] * b);
    }

    /** A thin faint edge of the round wave in the air. It goes away when you stand inside it. */
    private static void shell(VertexConsumer vc, float x, float y, float z, float away, float r, int rgb, float alpha) {
        alpha *= Math.clamp((away - r) / (r * .5f), 0f, 1f) * clear(x, y, z);
        if (alpha < .01f) return;
        face(x, y, z, away);
        int none = colour(rgb, 0, 0), line = colour(rgb, .25f, alpha), step = stride(r, away);
        float in = r * .8f, edge = r * .975f;
        for (int i = step; i <= STEPS; i += step) {
            int j = i - step;
            facing(vc, x, y, z, j, in).color(none);
            facing(vc, x, y, z, i, in).color(none);
            facing(vc, x, y, z, i, edge).color(line);
            facing(vc, x, y, z, j, edge).color(line);
            facing(vc, x, y, z, j, edge).color(line);
            facing(vc, x, y, z, i, edge).color(line);
            facing(vc, x, y, z, i, r).color(none);
            facing(vc, x, y, z, j, r).color(none);
        }
    }

    private static final float[] GLOW_AT = {0, .16f, .36f, .62f, 1}, GLOW = {1, .8f, .4f, .12f, 0};

    /** The soft flash: a round glow facing you and its light on the ground. Gone after a quarter of a second. */
    private static void flash(VertexConsumer vc, float x, float y, float z, float floor, float away, float full, float age, int rgb, float alpha) {
        float t = age / .25f;
        if (t >= 1) return;
        float r = full * (.42f + .2f * t);
        // up quickly, down slowly; weaker when it would fill your view
        alpha *= Math.min(1, (t + .12f) * 5) * (1 - t) * (1 - t * .4f) * Math.clamp(away / (r * 2), .3f, 1f) * clear(x, y, z);
        if (alpha < .01f) return;
        int step = stride(r, away) * 2;
        for (int k = 1; k < GLOW.length; k++) {   // on the ground
            int a = colour(rgb, .5f * GLOW[k - 1], alpha * .5f * GLOW[k - 1]), b = colour(rgb, .5f * GLOW[k], alpha * .5f * GLOW[k]);
            for (int i = step; i <= STEPS; i += step)
                flat(vc, x, floor, z, COS[i - step], SIN[i - step], COS[i], SIN[i], r * 1.25f * GLOW_AT[k - 1], r * 1.25f * GLOW_AT[k], a, a, b, b);
        }
        face(x, y, z, away);
        float pull = 1 - Math.min(.45f, away * .3f) / Math.max(away, 1e-3f);                        // a little towards you, so the ground cuts less of it
        x *= pull; y = y * pull + r * .12f; z *= pull;
        for (int k = 1; k < GLOW.length; k++) {
            int a = colour(rgb, .3f + .6f * GLOW[k - 1], alpha * GLOW[k - 1]), b = colour(rgb, .3f + .6f * GLOW[k], alpha * GLOW[k]);
            for (int i = step; i <= STEPS; i += step) {
                facing(vc, x, y, z, i - step, r * GLOW_AT[k - 1]).color(a);
                facing(vc, x, y, z, i, r * GLOW_AT[k - 1]).color(a);
                facing(vc, x, y, z, i, r * GLOW_AT[k]).color(b);
                facing(vc, x, y, z, i - step, r * GLOW_AT[k]).color(b);
            }
        }
    }
}
