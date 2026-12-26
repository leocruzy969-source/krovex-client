package com.krovex.client.features;

import com.krovex.client.features.TotemShow.Cam;
import com.krovex.client.features.TotemShow.Pop;
import com.krovex.client.features.TotemShow.Quads;
import com.krovex.client.gui.kx.menu.ModuleSpecs;
import com.krovex.client.sky.SkyPreset;
import com.krovex.client.sky.SkyPreviews;
import com.krovex.client.sky.SkyRenderer;
import com.krovex.client.sky.SkyWindow;
import com.krovex.client.visuals.Puddles;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.textures.TextureFormat;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.RenderLayers;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.texture.AbstractTexture;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

import java.util.List;

/**
 * Totem Effects: a show around whoever's totem pops, instead of (or with) Minecraft's yellow and green particles. Picture
 * only, on your screen only. It starts where the client starts those particles, so it never shows a pop you would not have
 * seen anyway, and only as far away (32 blocks).
 *
 * <p>The shapes are made in {@link TotemShow} and drawn after the world like Clean Explosions: depth tested, so walls hide
 * them, and faded with the game's fog. Only Minecraft's own render layers are used. At most {@link #POOL} at once.
 */
public final class TotemEffects {
    private TotemEffects() {}

    public static final String ID = "totem-effects";
    /** Saved by number: only ever add names at the end. */
    public static final String[] STYLES = {"Ring", "Feathers", "Your sky", "Phoenix", "Shatter"};
    public static final String[] SHOW = {"Everyone", "Only me", "Only others"};
    public static final String NOTE = "Only you see it. The totem itself works as always. Your own effect stays faint in the middle of your view. "
            + "Shatter is gold unless you pick a custom colour. Your sky shows the Krovex sky you use. "
            + "With Minecraft's Hide Lightning Flashes on, the short flash at the start is left out.";

    private static final int POOL = 6, FEW = 3;
    private static final double SEEN = 32 * 32;

    private static final Pop[] POPS = new Pop[POOL];
    private static final Entity[] WHO = new Entity[POOL];           // whom the wings follow
    static { for (int i = 0; i < POOL; i++) POPS[i] = new Pop(); }

    private static int living, count, lastEntity = -1;
    private static long lastPop, lastFrame;
    private static ClientWorld world;
    private static boolean failed;

    /** The module's settings, in order (ModuleSpecs adds the colour at the end). */
    public static void controls(List<ModuleSpecs.Control> l) {
        l.add(new ModuleSpecs.Pick("Style", "style", STYLES));
        l.add(new ModuleSpecs.Pick("Show on", "show", SHOW));
        l.add(new ModuleSpecs.Slider("Size", "size", .5, 1.5, 1, .05, ModuleSpecs::pct));
        l.add(new ModuleSpecs.Slider("Strength", "strength", .2, 1, .8, .05, ModuleSpecs::pct));
        l.add(new ModuleSpecs.Flag("Hide Minecraft's totem particles", "hide", true));
        l.add(new ModuleSpecs.Buttons(new String[] {"Test effect (closes the menu)", "Test on yourself"}, new Runnable[] {() -> closeAnd(false), () -> closeAnd(true)}));
    }

    private static void closeAnd(boolean yourself) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.world == null || mc.player == null) return;
        mc.setScreen(null);
        if (yourself) add(mc, mc.player);
        else test(mc);
    }

    /** Once at start. */
    public static void register() {
        try {
            WorldRenderEvents.END_MAIN.register(context -> {
                if (living > 0) frame(context.worldState().cameraRenderState.pos, context.consumers());
            });
        } catch (Throwable t) {                                     // a Fabric API without this event: Minecraft's particles stay
            fail(t);
        }
    }

    private static void fail(Throwable t) {
        clear();
        if (failed) return;
        failed = true;
        org.slf4j.LoggerFactory.getLogger("krovex-client").warn("Totem Effects is off until the next start: {}", t.toString());
    }

    private static void clear() {
        for (int i = 0; i < POOL; i++) { POPS[i].live = false; WHO[i] = null; }
        living = 0;
        lastEntity = -1;
    }

    /** Every client tick (outside of drawing the world): another world has none of these, and the sky picture moves on. */
    public static void tick(MinecraftClient mc) {
        if (mc.world != world) {
            world = mc.world;
            clear();
        }
        if (living == 0 && sky == null) return;
        try {
            skyTick(mc);
        } catch (RuntimeException e) {
            fail(e);
        }
    }

    // ------------------------------------------------------------------ what happens in the game

    /** A totem popped around this entity (called once per pop, from CombatHud.totemPop's hook). */
    public static void pop(Entity entity) {
        if (failed || entity == null || !Features.on(ID) || Stage.active()) return;
        try {                                                       // this runs while a packet is read: an exception here would end the connection
            MinecraftClient mc = MinecraftClient.getInstance();
            if (mc.player == null || mc.world == null) return;
            int show = (int) Math.round(Features.value(ID, "show", 0));
            if (show == 1 && entity != mc.player || show == 2 && entity == mc.player) return;
            if (mc.gameRenderer.getCamera().getCameraPos().squaredDistanceTo(entity.getX(), entity.getY(), entity.getZ()) > SEEN) return;
            long now = System.nanoTime();
            if (entity.getId() == lastEntity && now - lastPop < 120_000_000L) return;       // told twice about the same one
            add(mc, entity);
            lastEntity = entity.getId();
            lastPop = now;
        } catch (RuntimeException e) {
            fail(e);
        }
    }

    /** True when Minecraft's own particles for the pop that was just told to {@link #pop} should not show. */
    public static boolean hides(Entity entity) {
        return !failed && entity != null && entity.getId() == lastEntity && System.nanoTime() - lastPop < 120_000_000L
                && Features.on(ID) && Features.flag(ID, "hide", true);
    }

    /** The "Test effect" button: four blocks in front of you, facing you. */
    public static void test(MinecraftClient mc) {
        if (mc.world == null || mc.player == null || failed) return;
        Vec3d look = mc.player.getRotationVec(1f);
        double len = Math.max(1e-3, Math.hypot(look.x, look.z));
        add(mc, null, mc.player.getX() + look.x / len * 4, mc.player.getY(), mc.player.getZ() + look.z / len * 4, mc.player.getYaw() + 180, 1.8f);
    }

    private static int shown = -1;

    /** The settings preview, every tick: on the preview player, again every few seconds and at once after picking another style. */
    static void preview(MinecraftClient mc, Entity on, int age) {
        if (failed || on == null || age < 12) return;
        if (age % 80 != 12 && shown == style()) return;
        clear();
        shown = style();
        add(mc, on);
    }

    private static void add(MinecraftClient mc, Entity e) {
        add(mc, e, e.getX(), e.getY(), e.getZ(), e instanceof LivingEntity l ? l.bodyYaw : e.getYaw(), Math.clamp(e.getHeight(), .6f, 3f));
    }

    private static void add(MinecraftClient mc, Entity e, double x, double y, double z, float yaw, float tall) {
        if (mc.world != world) { world = mc.world; clear(); }
        int free = 0;
        for (int i = 0; i < POOL; i++) {
            Pop p = POPS[i];
            if (!p.live) { free = i; break; }
            if (p.age / TotemShow.LASTS[p.style] > POPS[free].age / TotemShow.LASTS[POPS[free].style]) free = i;    // the oldest makes room
        }
        Pop p = POPS[free];
        if (living == 0) lastFrame = System.nanoTime();
        if (!p.live) living++;
        WHO[free] = e;
        p.style = style();
        p.seed = ++count * 7919;
        p.x = x; p.y = y; p.z = z; p.yaw = yaw; p.tall = tall;
        p.ground = CleanExplosions.ground(mc.world, x, y, z, 2);
        p.age = 0;
        p.live = true;
    }

    private static int style() { return Math.clamp(Math.round(Features.value(ID, "style", 0)), 0, STYLES.length - 1); }

    // ------------------------------------------------------------------ drawing

    private static final Cam CAM = new Cam();
    private static final Pop[] ORDER = new Pop[POOL];

    private static void look(MinecraftClient mc, Vec3d at) {
        Camera camera = mc.gameRenderer.getCamera();
        CAM.x = at.x; CAM.y = at.y; CAM.z = at.z;
        CAM.turn(camera.getYaw(), camera.getPitch());
        CAM.lens = Puddles.lens();
        CAM.aspect = Math.max(.2f, mc.getWindow().getFramebufferWidth() / (float) Math.max(1, mc.getWindow().getFramebufferHeight()));
    }

    private static void frame(Vec3d camera, VertexConsumerProvider consumers) {
        MinecraftClient mc = MinecraftClient.getInstance();
        long now = System.nanoTime();
        float dt = mc.isPaused() ? 0 : Math.min((now - lastFrame) / 1e9f, .1f);
        lastFrame = now;
        if (consumers == null || mc.world != world) return;
        try {
            look(mc, camera);
            boolean own = ModuleColour.own(ID), eyes = !mc.gameRenderer.getCamera().isThirdPerson() && !Stage.active();
            int rgb = ModuleColour.accent(ID, Features.accentBright()) & 0xFFFFFF;
            float size = (float) Math.clamp(Features.value(ID, "size", 1), .5, 1.5), strength = (float) Math.clamp(Features.value(ID, "strength", .8), .2, 1) * 1.2f;
            boolean flash = !Features.noFlashing();
            float part = mc.getRenderTickCounter().getTickProgress(false);
            int n = 0;
            for (int i = 0; i < POOL; i++) {
                Pop p = POPS[i];
                if (!p.live) continue;
                p.age += dt;
                if (p.age >= TotemShow.LASTS[p.style] || WHO[i] instanceof PreviewActor && WHO[i].isRemoved()) { p.live = false; WHO[i] = null; living--; continue; }
                follow(p, WHO[i], part);
                p.own = eyes && WHO[i] == mc.getCameraEntity();
                int k = n++;                                        // far ones first
                while (k > 0 && far(ORDER[k - 1]) < far(p)) { ORDER[k] = ORDER[k - 1]; k--; }
                ORDER[k] = p;
            }
            TotemShow.clear();
            Identifier picture = skyPicture();
            for (int i = 0; i < n; i++) TotemShow.draw(ORDER[i], CAM, rgb, own, size, strength, flash, n > FEW);
            put(consumers, picture);
        } catch (RuntimeException | LinkageError e) {
            fail(e);
        }
    }

    private static double far(Pop p) { return (p.x - CAM.x) * (p.x - CAM.x) + (p.y - CAM.y) * (p.y - CAM.y) + (p.z - CAM.z) * (p.z - CAM.z); }

    /** The wings stay on the back of the one who popped; the other styles stay where it happened. Never after somebody invisible. */
    private static void follow(Pop p, Entity e, float part) {
        if (p.style != TotemShow.PHOENIX || e == null || e.isRemoved() || e.isInvisible() && e != MinecraftClient.getInstance().player) return;
        Vec3d at = e.getLerpedPos(part);
        if (at.squaredDistanceTo(p.x, p.y, p.z) > 64) { p.age = Math.max(p.age, 1.4f); return; }     // teleported away: it ends where it was
        p.x = at.x; p.y = at.y; p.z = at.z;
        if (e instanceof LivingEntity l) p.yaw = MathHelper.lerpAngleDegrees(part, l.lastBodyYaw, l.bodyYaw);
    }

    private static void put(VertexConsumerProvider consumers, Identifier picture) {
        var now = consumers instanceof VertexConsumerProvider.Immediate i ? i : null;
        if (TotemShow.sky.n > 0 && picture != null) {
            var layer = RenderLayers.beaconBeam(picture, true);     // a picture that shines by itself and hides nothing behind it
            picture(consumers.getBuffer(layer), TotemShow.sky);
            if (now != null) now.draw(layer);
        }
        if (TotemShow.body.n > 0) {
            var layer = RenderLayers.debugQuads();
            colours(consumers.getBuffer(layer), TotemShow.body);
            if (now != null) now.draw(layer);
        }
        if (TotemShow.light.n > 0) {
            var layer = RenderLayers.dragonRays();                  // added light, in triangles
            rays(consumers.getBuffer(layer), TotemShow.light);
            if (now != null) now.draw(layer);
        }
    }

    static void colours(VertexConsumer vc, Quads q) {
        for (int i = 0; i < q.n; i++) vc.vertex(q.at[i * 3], q.at[i * 3 + 1], q.at[i * 3 + 2]).color(q.colour[i]);
    }

    /** The two layers below leave out what shows its back, so every piece is wound towards the camera. */
    static void rays(VertexConsumer vc, Quads q) {
        for (int i = 0; i < q.n; i += 4) {
            triangle(vc, q, i, i + 1, i + 2);
            triangle(vc, q, i, i + 2, i + 3);
        }
    }

    private static void triangle(VertexConsumer vc, Quads q, int a, int b, int c) {
        if (away(q, a, b, c)) { int d = b; b = c; c = d; }
        ray(vc, q, a);
        ray(vc, q, b);
        ray(vc, q, c);
    }

    private static void ray(VertexConsumer vc, Quads q, int i) { vc.vertex(q.at[i * 3], q.at[i * 3 + 1], q.at[i * 3 + 2]).color(q.colour[i]); }

    private static boolean away(Quads q, int a, int b, int c) {
        float[] p = q.at;
        a *= 3; b *= 3; c *= 3;
        float ax = p[a], ay = p[a + 1], az = p[a + 2], ux = p[b] - ax, uy = p[b + 1] - ay, uz = p[b + 2] - az, vx = p[c] - ax, vy = p[c + 1] - ay, vz = p[c + 2] - az;
        return ax * (uy * vz - uz * vy) + ay * (uz * vx - ux * vz) + az * (ux * vy - uy * vx) > 0;
    }

    static void picture(VertexConsumer vc, Quads q) {
        for (int i = 0; i < q.n; i += 4) {
            boolean back = away(q, i, i + 1, i + 2);
            for (int k = 0; k < 4; k++) {
                int j = i + (back ? 3 - k : k);
                vc.vertex(q.at[j * 3], q.at[j * 3 + 1], q.at[j * 3 + 2]).color(q.colour[j]).texture(q.uv[j * 2], q.uv[j * 2 + 1]).light(0xF000F0).normal(0, 1, 0);
            }
        }
    }

    // ------------------------------------------------------------------ the sky in the dome

    private static final boolean VULKAN = FabricLoader.getInstance().isModLoaded("vulkanmod");
    private static final Identifier SKY_ID = Identifier.of("krovex-client", "totem/sky");
    private static final int SKY_H = 576;

    private static Painted sky;
    private static Cam paintedFor;
    private static double flow = 20;
    private static long skyAt, skyUsed;
    private static String skyOf;

    /** The picture the sky's own shader paints into. */
    private static final class Painted extends AbstractTexture {
        final int w, h;

        Painted(int w, int h) {
            this.w = w;
            this.h = h;
            var device = RenderSystem.getDevice();
            glTexture = device.createTexture("Krovex totem sky", GpuTexture.USAGE_RENDER_ATTACHMENT | GpuTexture.USAGE_TEXTURE_BINDING, TextureFormat.RGBA8, w, h, 1, 1);
            glTextureView = device.createTextureView(glTexture);
            sampler = RenderSystem.getSamplerCache().get(FilterMode.LINEAR);
        }

        GpuTextureView view() { return glTextureView; }
    }

    /** The Krovex sky you use; with Minecraft's own sky the one of your "Your sky" cape. */
    private static SkyPreset preset() {
        SkyPreset own = SkyRenderer.ownCustom();
        return own != null ? own : SkyCloth.preset(Capes.mySky());
    }

    private static boolean domes() {
        for (Pop p : POPS) if (p.live && p.style == TotemShow.SKY) return true;
        return false;
    }

    /** Paints what the camera sees of the sky, once a tick and only while a dome is there; ten seconds later the picture goes. */
    private static void skyTick(MinecraftClient mc) {
        long now = System.nanoTime();
        if (!domes()) {
            if (sky != null && now - skyUsed > 10_000_000_000L) {
                mc.getTextureManager().destroyTexture(SKY_ID);
                sky = null;
                paintedFor = null;
            }
            return;
        }
        skyUsed = now;
        SkyPreset preset = preset();
        if (!preset.id().equals(skyOf)) { skyOf = preset.id(); paintedFor = null; flow = 20; }
        if (!SkyWindow.viewLive(preset)) { paintedFor = null; return; }     // then its preview picture is shown
        look(mc, mc.gameRenderer.getCamera().getCameraPos());
        int h = Math.min(SKY_H, Math.max(64, mc.getWindow().getFramebufferHeight())), w = Math.clamp(Math.round(h * CAM.aspect), 64, 1536);
        if (sky == null || sky.w != w || sky.h != h) {
            sky = new Painted(w, h);                                // the one before is closed by the texture manager
            mc.getTextureManager().registerTexture(SKY_ID, sky);
            paintedFor = null;
        }
        double dt = Math.min(.1, (now - skyAt) / 1e9);
        skyAt = now;
        if (preset.animationEnabled() && !mc.isPaused()) flow += dt * (preset.lowMotion() ? Math.min(.25f, preset.animationSpeed()) : preset.animationSpeed());
        if (!SkyWindow.draw(preset, sky.view(), flow, TotemShow.axes(CAM), "totem")) { paintedFor = null; return; }
        if (paintedFor == null) paintedFor = new Cam();
        paintedFor.copy(CAM);
    }

    /** The picture for this frame, null when there is none yet (the dome is then only its edge). */
    private static Identifier skyPicture() {
        TotemShow.skyThere = false;
        if (!domes()) return null;
        if (paintedFor != null) {
            TotemShow.skyCam.copy(paintedFor);
            TotemShow.skyFlipped = !VULKAN;
            TotemShow.skyThere = true;
            return SKY_ID;
        }
        Identifier still = SkyPreviews.get(preset());
        TotemShow.skyCam.copy(CAM);
        TotemShow.skyFlipped = false;
        TotemShow.skyThere = still != null;
        return still;
    }
}
