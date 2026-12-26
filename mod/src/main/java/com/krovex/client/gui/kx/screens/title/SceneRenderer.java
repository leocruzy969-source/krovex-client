package com.krovex.client.gui.kx.screens.title;

import com.krovex.client.gui.kx.Kx;
import com.krovex.client.gui.kx.KxPrefs;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.GpuSampler;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.ScreenRect;
import net.minecraft.client.gui.render.state.SimpleGuiElementRenderState;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.client.texture.TextureSetup;
import net.minecraft.util.Identifier;
import org.joml.Matrix3x2f;

import java.awt.image.BufferedImage;
import java.lang.ref.SoftReference;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.ForkJoinWorkerThread;

/**
 * Draws the Scene title's background in the Block world style (and in the Screenshot style while a picture is missing or
 * loading, see {@link ScenePhoto}): a picture of a real little block world ({@link SceneWorld}, taken by
 * {@link SceneTracer}) with a live sky behind it (sun, moon, stars, Minecraft's clouds) and light on the water, rain,
 * snow and fireflies in front. The view drifts slowly and follows the mouse a little.
 *
 * The picture is made once per setting on background threads (first a rough one, then the sharp one) and fades in. It is
 * two pictures with distances, near and far, drawn as nets of tiles that move by their distance ({@link SceneView}), and
 * rain and snow fall between and in front of them ({@link SceneWeather}): the view has real depth for a few thousand tiles. With the Cycle time the next picture, a
 * little later in the day, is made while the current one is shown, and they melt into each other.
 * All coordinates here are SCREEN pixels (inside a Kx frame).
 */
public final class SceneRenderer {
    private SceneRenderer() {}

    private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger("krovex-client");
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "Krovex title scene");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY);
        return t;
    });
    /** Threads that work on one picture: most of the processor when the player waits for it, few for the day cycle. */
    private static ForkJoinPool fast, calm;

    /** Extra picture on each side (share of the screen width) for the drift and the mouse. */
    private static final float MARGIN = .05f;
    /** Pictures are never made bigger than this; a bigger screen shows them enlarged. */
    private static final int MAX_H = 1440, MAX_W = 3440;
    /** Pictures per day and seconds each one lasts (Cycle). */
    private static final int STEPS = 32;
    private static final float STEP_SECONDS = 6;

    /** A finished picture of the landscape and the sky behind it. */
    private static final class Pic {
        String key;
        boolean rough, cycle;
        float time;                     // time of day it shows
        int fw, fh;                     // screen size it was made for
        SceneCamera cam;
        SceneLight light;
        NativeImage landImage, skyImage;
        Identifier land, front, sky;    // far picture, near picture
        NativeImage frontImage;
        SceneView view;
        SceneWeather weather;           // null = clear
        List<float[]> ground = List.of();
        List<float[]> water = List.of();
        List<float[]> bushes = List.of();
    }

    private static Pic shown, previous, next;
    private static long fadeStart;
    private static float fadeSeconds;
    /** What the worker is busy with (null = nothing), and a key that failed (not tried again every frame). */
    private static volatile String job;
    private static String failed;

    private static SoftReference<SceneWorld> world = new SoftReference<>(null);
    private static String worldKey = "";
    private static SceneTextures textures;
    private static String texturesFor = "";
    private static String packs = "";
    private static int counter;
    private static long frame, lastDraw;
    private record Doomed(Identifier id, long frame) {}
    private static final ArrayDeque<Doomed> DOOMED = new ArrayDeque<>();

    // small fixed pictures: soft glow and side shade, sun and moon (from the game); the cloud map
    private static Identifier glow, scrim, sun, moon;
    /** The game's rain and snow pictures, full size and half size for far away, with the share of drops the amount asks for. */
    private static Identifier rainNear, rainFar, snowNear, snowFar;
    /** Their texels before thinning (rain, rain far, snow, snow far; read with the other fixed pictures). */
    private static volatile Fall[] fallTexels;
    /** The share of drops the rain and snow pictures on the GPU were made with (-1 = make them again). */
    private static float rainMade = -1, snowMade = -1;
    private static int fallMade;
    private record Fall(int[] px, int w, int h) {}
    private static boolean fixedTried;
    private static volatile boolean[] cloudMap;
    /** The packs the clouds / sun / moon were read from (null = not read yet). */
    private static String skyFor;
    private static final SceneClouds CLOUDS = new SceneClouds();

    /** Linear filtering, for everything that moves by parts of a pixel. */
    private static final class Smooth extends NativeImageBackedTexture {
        Smooth(NativeImage image) { super(() -> "krovex_title_scene", image); }
        @Override public GpuSampler getSampler() { return RenderSystem.getSamplerCache().get(FilterMode.LINEAR); }
    }

    // ------------------------------------------------------------------ making pictures

    /** Remembers the enabled resource packs (a change rereads the block textures). Call when the title opens. */
    public static void refreshPacks() {
        try { packs = String.join(",", MinecraftClient.getInstance().getResourcePackManager().getEnabledIds()); }
        catch (RuntimeException e) { packs = ""; }
    }

    /** The packs of the last {@link #refreshPacks}. */
    static String packs() { return packs; }

    private static ForkJoinPool pool(boolean quick) {
        ForkJoinPool p = quick ? fast : calm;
        if (p == null) {
            int cores = Runtime.getRuntime().availableProcessors(), n = quick ? Math.clamp(cores - 2, 1, 14) : Math.clamp(cores / 4, 1, 6);
            p = new ForkJoinPool(n, pl -> {
                ForkJoinWorkerThread t = ForkJoinPool.defaultForkJoinWorkerThreadFactory.newThread(pl);
                t.setName("Krovex title scene " + t.getPoolIndex());
                t.setPriority(Thread.MIN_PRIORITY);
                return t;
            }, null, false);
            if (quick) fast = p; else calm = p;
        }
        return p;
    }

    /** Starts making the picture of the current scene if it is not there or on its way (cheap to call every frame). */
    public static void prepare() {
        SceneSpec spec = SceneSpec.current();
        if (SceneSpec.photoStyle() && !ScenePhoto.missing(spec)) { job = null; return; }   // a screenshot shows: nothing to build
        skyPictures();
        var win = MinecraftClient.getInstance().getWindow();
        int fw = win.getFramebufferWidth(), fh = win.getFramebufferHeight();
        if (fw < 16 || fh < 16) return;
        String key = sceneKey(spec) + fw + "x" + fh + "|" + packs;
        boolean cycle = "cycle".equals(spec.time());
        if (shown != null && key.equals(shown.key)) {
            // the day goes on: make the next picture once the last one is fully there
            if (cycle && job == null && next == null && !shown.rough && !key.equals(failed)) start(spec, key, fw, fh, (shown.time + 1f / STEPS) % 1f, true);
            return;
        }
        if (key.equals(job) || key.equals(failed) || next != null && key.equals(next.key)) return;
        start(spec, key, fw, fh, cycle ? .70f : SceneLight.dayTime(spec.time()), false);
    }

    /** True when the finished picture of the current scene can be shown (the rough one that comes first does not count), or none will come. */
    static boolean ready() {
        SceneSpec spec = SceneSpec.current();
        if (SceneSpec.photoStyle() && !ScenePhoto.missing(spec)) return ScenePhoto.picture(spec) != null;
        return failed != null || shown != null && !shown.rough || next != null && !next.rough;
    }

    /** The part of a picture's key that says which scene it shows (after it come the screen size and the packs). */
    private static String sceneKey(SceneSpec spec) { return spec.terrainKey() + "|" + spec.time() + "|" + spec.weather() + "|"; }

    private static void start(SceneSpec spec, String key, int fw, int fh, float time, boolean later) {
        job = key;
        String packsNow = packs;
        WORKER.submit(() -> {
            if (!key.equals(job)) return;                            // a newer request came in: skip this one
            long t0 = System.nanoTime();
            try {
                if (textures == null || !packsNow.equals(texturesFor)) { textures = SceneTextures.load(); texturesFor = packsNow; }
                SceneTextures tex = textures;
                ForkJoinPool pool = pool(!later);
                String wk = spec.terrainKey();
                SceneWorld w = wk.equals(worldKey) ? world.get() : null;
                if (w == null) {
                    w = pool.submit(() -> SceneWorld.build(spec)).get();
                    world = new SoftReference<>(w);
                    worldKey = wk;
                }
                SceneWorld land = w;
                if (!later) {                                        // something to look at right away
                    Pic rough = pool.submit(() -> picture(land, tex, spec, key, fw, fh, time, true)).get();
                    if (rough != null) hand(rough, false);
                }
                Pic p = pool.submit(() -> picture(land, tex, spec, key, fw, fh, time, false)).get();
                if (p == null) return;
                hand(p, true);
                if (!later) LOG.info("Title scene made in {} ms ({}, {}x{})", (System.nanoTime() - t0) / 1_000_000, spec.land(), p.cam.w, p.cam.h);
            } catch (Throwable e) {
                LOG.warn("Title scene could not be made: {}", e.toString());
                MinecraftClient.getInstance().execute(() -> { failed = key; if (key.equals(job)) job = null; });
            }
        });
    }

    /** Makes one picture (inside a pool); null when it is not wanted any more. */
    private static Pic picture(SceneWorld w, SceneTextures tex, SceneSpec spec, String key, int fw, int fh, float time, boolean rough) {
        double k = Math.min(1, Math.min(MAX_H / (double) fh, MAX_W / (fw * (1 + 2.0 * MARGIN))));
        if (rough) k = Math.min(k, 300.0 / fh);
        int ph = Math.max(8, (int) Math.round(fh * k)), pw = Math.max(8, (int) Math.round(fw * (1 + 2 * MARGIN) * k));
        Pic p = new Pic();
        p.key = key; p.rough = rough; p.time = time; p.fw = fw; p.fh = fh;
        p.cycle = "cycle".equals(spec.time());
        p.cam = SceneCamera.of(w, pw, ph);
        p.light = light(spec, time);
        SceneTracer tracer = new SceneTracer(w, tex, p.light, p.cam, "rain".equals(spec.weather()));
        SceneTracer.Shot shot = tracer.render(!rough, () -> !key.equals(job));
        if (shot == null) return null;
        p.view = new SceneView(p.cam, shot);
        p.water = tracer.waterSpots(240);
        if ("rain".equals(spec.weather())) p.ground = tracer.groundSpots(260);
        if (!"clear".equals(spec.weather())) p.weather = new SceneWeather(w, p.cam, shot, "snow".equals(spec.weather()));
        p.bushes = new ArrayList<>();
        double[] at = new double[3];
        for (int[] b : w.bushes) {
            p.cam.project(b[0] - SceneWorld.OX, b[1] + .5 - w.eyeY, b[2] - SceneWorld.OZ, at);
            if (at[2] > 3 && at[0] > 0 && at[0] < pw && at[1] > 0 && at[1] < ph) p.bushes.add(new float[] {(float) at[0], (float) at[1], (float) at[2]});
        }
        p.landImage = new NativeImage(pw, ph, false);
        for (int y = 0; y < ph; y++) for (int x = 0; x < pw; x++) p.landImage.setColorArgb(x, y, shot.far[y * pw + x]);
        int nt = p.view.nearTop;
        p.frontImage = new NativeImage(pw, ph - nt, false);
        for (int y = nt; y < ph; y++) for (int x = 0; x < pw; x++) p.frontImage.setColorArgb(x, y - nt, shot.near[y * pw + x]);
        int sw = 256, sh = 144;
        p.skyImage = new NativeImage(sw, sh, false);
        double[] d = new double[3];
        float[] c = new float[3];
        for (int y = 0; y < sh; y++) for (int x = 0; x < sw; x++) {
            p.cam.ray((x + .5) * pw / sw, (y + .5) * ph / sh, d);
            p.light.sky(d[0], d[1], d[2], c);
            p.skyImage.setColorArgb(x, y, 0xFF000000 | SceneLight.rgb(c));
        }
        return p;
    }

    private static SceneLight light(SceneSpec spec, float time) { return new SceneLight(time, "sunrise".equals(spec.time()), "night".equals(spec.time()), spec.weather()); }

    /** Gives a finished picture to the game thread. */
    private static void hand(Pic p, boolean last) {
        MinecraftClient.getInstance().execute(() -> {
            if (!p.key.equals(job)) { p.landImage.close(); p.frontImage.close(); p.skyImage.close(); return; }     // the settings changed meanwhile
            if (last) job = null;
            var tm = MinecraftClient.getInstance().getTextureManager();
            p.land = Identifier.of("krovex-client", "title-scene/" + counter + "l");
            p.front = Identifier.of("krovex-client", "title-scene/" + counter + "f");
            p.sky = Identifier.of("krovex-client", "title-scene/" + counter++ + "s");
            tm.registerTexture(p.front, new Smooth(p.frontImage));
            tm.registerTexture(p.land, new Smooth(p.landImage));
            tm.registerTexture(p.sky, new Smooth(p.skyImage));
            p.landImage = p.frontImage = p.skyImage = null;                                                 // the textures own them now
            if (next != null) doom(next);
            next = p;
        });
    }

    private static void doom(Pic p) {
        DOOMED.add(new Doomed(p.land, frame));
        DOOMED.add(new Doomed(p.front, frame));
        DOOMED.add(new Doomed(p.sky, frame));
    }

    /** Moves on to the next picture when the last change is done. */
    private static float advance() {
        float f = previous == null ? 1 : fadeSeconds <= 0 ? 1 : Math.clamp((System.nanoTime() - fadeStart) / 1e9f / fadeSeconds, 0f, 1f);
        if (f >= 1 && previous != null) { doom(previous); previous = null; }
        if (next != null && (f >= 1 || !next.key.equals(shown == null ? "" : shown.key))) {
            if (previous != null) doom(previous);
            boolean day = shown != null && next.cycle && !shown.rough && next.key.equals(shown.key);
            previous = shown;
            shown = next;
            next = null;
            fadeStart = System.nanoTime();
            fadeSeconds = Kx.reduced() && !day ? 0 : day ? STEP_SECONDS * (Kx.reduced() ? 4 : 1) : .45f;
            f = previous == null ? 1 : 0;
            if (previous == null) fadeStart = 0;
        }
        return f;
    }

    /** Frees the pictures once a world is open (called every tick; they are made again for the next title screen). */
    public static void tick() {
        frame++;
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.world == null || shown == null && previous == null && next == null && job == null && world.get() == null) { if (mc.world != null) sweep(); return; }
        if (System.nanoTime() - lastDraw < 3_000_000_000L) return;
        job = null;
        if (shown != null) doom(shown);
        if (previous != null) doom(previous);
        if (next != null) doom(next);
        shown = previous = next = null;
        world = new SoftReference<>(null);
        worldKey = "";
        textures = null;
        sweep();
    }

    private static void sweep() {
        var tm = MinecraftClient.getInstance().getTextureManager();
        while (!DOOMED.isEmpty() && frame - DOOMED.peekFirst().frame() > 4) tm.destroyTexture(DOOMED.pollFirst().id());
    }

    // ------------------------------------------------------------------ pictures that stay

    private static void fixedPictures() {
        if (fixedTried) return;
        fixedTried = true;
        var tm = MinecraftClient.getInstance().getTextureManager();
        try {
            NativeImage g = new NativeImage(64, 64, false);
            for (int y = 0; y < 64; y++) for (int x = 0; x < 64; x++) {
                double d = Math.min(1, Math.hypot(x + .5 - 32, y + .5 - 32) / 32);
                g.setColorArgb(x, y, (int) Math.round(Math.pow(1 - d, 2.2) * 255) << 24 | 0xFFFFFF);
            }
            glow = Identifier.of("krovex-client", "title-scene/glow");
            tm.registerTexture(glow, new Smooth(g));
            NativeImage s = new NativeImage(64, 1, false);
            for (int x = 0; x < 64; x++) s.setColorArgb(x, 0, (int) Math.round(Math.pow(1 - x / 63.0, 1.6) * 255) << 24);
            scrim = Identifier.of("krovex-client", "title-scene/scrim");
            tm.registerTexture(scrim, new Smooth(s));
        } catch (RuntimeException e) { LOG.warn("Title scene glow: {}", e.toString()); }
    }

    /** Clouds, sun and moon, read again when the enabled packs change (off the game thread: a pack can bring pictures of any size). */
    private static void skyPictures() {
        String packsNow = packs;
        if (packsNow.equals(skyFor)) return;
        skyFor = packsNow;
        WORKER.submit(() -> {
            BufferedImage c = SceneTextures.image("textures/environment/clouds.png");
            if (c != null) {
                boolean[] map = new boolean[256 * 256];
                for (int i = 0; i < map.length; i++) map[i] = (c.getRGB((i & 255) * c.getWidth() / 256, (i >> 8) * c.getHeight() / 256) >>> 24) > 127;
                cloudMap = map;
            } else cloudMap = null;
            NativeImage s = celestial("textures/environment/celestial/sun.png"), m = celestial("textures/environment/celestial/moon/full_moon.png");
            Fall[] f = {fall("rain", false), fall("rain", true), fall("snow", false), fall("snow", true)};
            MinecraftClient.getInstance().execute(() -> {
                sun = register("sun", s); moon = register("moon", m);
                fallTexels = f;
                rainMade = snowMade = -1;
            });
        });
    }

    /** Hands a picture to the GPU (replacing the one of the same name); null stays null. */
    private static Identifier register(String name, NativeImage img) {
        if (img == null) return null;
        Identifier id = Identifier.of("krovex-client", "title-scene/" + name);
        MinecraftClient.getInstance().getTextureManager().registerTexture(id, new NativeImageBackedTexture(() -> "krovex_title_scene", img));
        return id;
    }

    private static Identifier soft(String name, NativeImage img) {
        if (img == null) return null;
        Identifier id = Identifier.of("krovex-client", "title-scene/" + name);
        MinecraftClient.getInstance().getTextureManager().registerTexture(id, new Smooth(img));
        return id;
    }

    /**
     * The texels of textures/environment/rain.png or snow.png; {@code small}, or a resource pack's picture over 512 wide:
     * each 2 x 2 texels become one.
     */
    private static Fall fall(String name, boolean small) {
        try {
            BufferedImage b = SceneTextures.image("textures/environment/" + name + ".png");
            if (b == null || b.getWidth() > 1024 || b.getHeight() > 4096) return null;
            int k = small || b.getWidth() > 512 ? 2 : 1, w = Math.max(1, b.getWidth() / k), h = Math.max(1, b.getHeight() / k);
            int[] px = new int[w * h];
            for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
                int a = 0, r = 0, g = 0, bl = 0;
                for (int j = 0; j < k; j++) for (int i = 0; i < k; i++) {
                    int c = b.getRGB(Math.min(b.getWidth() - 1, x * k + i), Math.min(b.getHeight() - 1, y * k + j)), q = c >>> 24;
                    a += q; r += (c >> 16 & 255) * q; g += (c >> 8 & 255) * q; bl += (c & 255) * q;
                }
                int c = a == 0 ? 0xFFFFFF : a / (k * k) << 24 | r / a << 16 | g / a << 8 | bl / a;
                if ("rain".equals(name)) c = SceneWeather.clearRain(c);
                px[y * w + x] = c;
            }
            return new Fall(px, w, h);
        } catch (RuntimeException | OutOfMemoryError e) {
            return null;
        }
    }

    /**
     * A weather picture with {@code share} of its drops ({@link SceneWeather#thin}), twice side by side (each sheet starts
     * somewhere else in it, SceneWeather) and twice on top of itself (it scrolls).
     */
    private static NativeImage falling(Fall f, float share) {
        if (f == null) return null;
        int[] px = SceneWeather.thin(f.px(), f.w(), f.h(), share);
        int w = f.w(), h = f.h();
        NativeImage img = new NativeImage(w * 2, h * 2, false);
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            int c = px[y * w + x];
            img.setColorArgb(x, y, c);
            img.setColorArgb(x + w, y, c);
            img.setColorArgb(x, y + h, c);
            img.setColorArgb(x + w, y + h, c);
        }
        return img;
    }

    /**
     * Makes the rain or snow pictures again when the amount asks for another share of drops (the slider moved, or the packs
     * changed). New names each time; the old pictures go a few frames later, as something drawn may still use them.
     */
    private static void thinFor(boolean snow, float amount) {
        Fall[] f = fallTexels;
        float share = SceneWeather.share(amount);
        if (f == null || share == (snow ? snowMade : rainMade)) return;
        Identifier oldNear = snow ? snowNear : rainNear, oldFar = snow ? snowFar : rainFar;
        if (oldNear != null) DOOMED.add(new Doomed(oldNear, frame));
        if (oldFar != null) DOOMED.add(new Doomed(oldFar, frame));
        String name = (snow ? "snow-" : "rain-") + ++fallMade;
        Identifier near = register(name, falling(f[snow ? 2 : 0], share)), far = soft(name + "-far", falling(f[snow ? 3 : 1], share));
        if (snow) { snowNear = near; snowFar = far; snowMade = share; }
        else { rainNear = near; rainFar = far; rainMade = share; }
    }

    /** The sun or moon as a 32 x 32 picture whose black parts are see-through (the game adds it onto the sky). */
    private static NativeImage celestial(String path) {
        try {
            BufferedImage b = SceneTextures.image(path);
            if (b == null) return null;
            NativeImage img = new NativeImage(32, 32, false);
            for (int y = 0; y < 32; y++) for (int x = 0; x < 32; x++) {
                int c = b.getRGB(Math.min(b.getWidth() - 1, (x * 2 + 1) * b.getWidth() / 64), Math.min(b.getHeight() - 1, (y * 2 + 1) * b.getHeight() / 64));
                int m = Math.max(c >> 16 & 255, Math.max(c >> 8 & 255, c & 255)), a = (c >>> 24) * m / 255;
                img.setColorArgb(x, y, m == 0 ? 0 : a << 24 | Math.min(255, (c >> 16 & 255) * 255 / m) << 16 | Math.min(255, (c >> 8 & 255) * 255 / m) << 8 | Math.min(255, (c & 255) * 255 / m));
            }
            return img;
        } catch (RuntimeException | OutOfMemoryError e) {
            return null;
        }
    }

    // ------------------------------------------------------------------ drawing

    private static DrawContext c;
    private static float mouse;         // eased mouse position, -1..1
    private static float zoom, left;    // picture to screen: size and where the picture's left edge is
    private static float[][] stars, flies;
    private static final double[] AT = new double[3];

    /**
     * Draws the whole background over the screen ({@code fw} x {@code fh} screen pixels; call inside a Kx frame).
     * {@code mouseX} is the pointer in screen pixels; {@code alpha} fades everything in.
     */
    public static void draw(DrawContext ctx, float fw, float fh, float mouseX, float alpha) {
        prepare();
        paint(ctx, fw, fh, mouseX, alpha, false);
    }

    /**
     * For the loading screens: the picture of the current scene if it is already there, without clouds and the small moving
     * things. Starts no work, so worlds load as fast as ever. False (nothing drawn) when there is no finished picture.
     */
    public static boolean drawFinished(DrawContext ctx, float fw, float fh, float alpha) {
        advance();
        if (shown == null || shown.rough || !shown.key.startsWith(sceneKey(SceneSpec.current()))) return false;
        paint(ctx, fw, fh, fw / 2, alpha, true);
        return true;
    }

    /** The time of day Cycle shows now, as the fixed time nearest to it. */
    static String cycleTime() {
        float t = shown != null && shown.cycle ? shown.time : .70f;
        return t < .23f || t >= .80f ? "night" : t < .34f ? "sunrise" : t < .66f ? "day" : "sunset";
    }

    private static void paint(DrawContext ctx, float fw, float fh, float mouseX, float alpha, boolean still) {
        c = ctx;
        frame++;
        lastDraw = System.nanoTime();
        sweep();
        fixedPictures();
        SceneSpec spec = SceneSpec.current();
        boolean reduced = Kx.reduced();
        float t = (System.nanoTime() % 3_600_000_000_000L) / 1e9f, anim = reduced ? 0 : t;
        float target = reduced ? 0 : Math.clamp(mouseX / Math.max(1, fw) * 2 - 1, -1f, 1f);
        mouse += (target - mouse) * (1 - (float) Math.exp(-Kx.dt * 2.5f));
        float f = advance();
        Pic now = shown, old = previous;
        if (now == null) {                  // nothing made yet: the sky of the chosen time, so the buttons never stand on black
            SceneLight L = light(spec, "cycle".equals(spec.time()) ? .70f : SceneLight.dayTime(spec.time()));
            gradient(0, 0, fw, fh * .55f, 0xFF000000 | L.zen, 0xFF000000 | L.hor, alpha);
            gradient(0, fh * .55f, fw, fh, 0xFF000000 | L.hor, 0xFF000000 | SceneLight.mix(L.hor, 0, .35f), alpha);
            frameShade(fw, fh, alpha);
            return;
        }
        boolean day = now.cycle && old != null && old.cycle && old.key.equals(now.key) && !old.rough;
        float in = day ? f : f * f * (3 - 2 * f);
        // the light of this very moment (for what is drawn live)
        SceneLight L = now.light;
        if (day) { float d = now.time - old.time; if (d < 0) d += 1; L = light(spec, (old.time + d * f) % 1f); }
        float margin = MARGIN * fw, shift = reduced ? 0 : margin * (.30f * (float) Math.sin(t * Math.PI * 2 / 80) + .16f * mouse);
        // the camera itself moves too: near things slide past the far ones, and it breathes forward and back by a block
        float side = reduced ? 0 : margin * now.cam.h / fh * .46f * (.5f * (float) Math.sin(t * Math.PI * 2 / 46) + .5f * mouse);
        float ahead = reduced ? 0 : .55f - .55f * (float) Math.cos(t * Math.PI * 2 / 62);
        now.view.move(side, ahead);
        if (old != null) old.view.move(side * old.cam.h / now.cam.h, ahead);
        zoom = fh / now.cam.h;
        left = (fw - now.cam.w * zoom) / 2 - shift;

        // ---- sky, stars, sun and moon, clouds
        if (old != null) layer(old.sky, 256, 144, old, fw, fh, shift, alpha);
        layer(now.sky, 256, 144, now, fw, fh, shift, alpha * (old == null ? 1 : in));
        if (L.stars > 0) drawStars(now.cam, L.stars * alpha, anim, fh);
        drawSunMoon(now.cam, L, spec, fh, alpha);
        boolean[] map = cloudMap;
        if (spec.clouds() && map != null && !still) {
            CLOUDS.build(map, now.cam, L, (reduced ? 0 : t) + Math.floorMod(spec.seed(), 97) * 60, alpha);
            MESH.clear();
            for (int i = 0; i < CLOUDS.n; i++) MESH.add(CLOUDS.xy, i * 8, CLOUDS.col[i]);
            MESH.draw(fw, fh);
        }

        // ---- the far land, weather over it, then what stands near
        boolean same = old != null && old.cycle && now.cycle && old.key.equals(now.key) || old != null && old.rough && old.key.equals(now.key);
        if (old != null) land(old, false, fw, fh, alpha);
        land(now, false, fw, fh, alpha * (old == null ? 1 : in));
        boolean falls = now.weather != null && !still;
        if (falls) falling(now, L, false, anim, fw, fh, alpha * in);
        if (old != null) land(old, true, fw, fh, alpha * (same ? 1 : 1 - in));
        land(now, true, fw, fh, alpha * (old == null ? 1 : in));
        if (still) { frameShade(fw, fh, alpha); return; }
        if (!reduced) {
            drawGlints(now, L, spec, t, fh, alpha * in);
            if ("rain".equals(spec.weather())) { drawRings(now, L, t, fh, alpha * in); drawSplashes(now, L, t, fh, alpha * in); }
        }

        // ---- fireflies, weather in front
        if (spec.fireflies() && L.night > .3f && "clear".equals(spec.weather())) drawFireflies(fw, fh, (L.night - .3f) / .7f * alpha, anim, now);
        if (falls) falling(now, L, true, anim, fw, fh, alpha * in);
        frameShade(fw, fh, alpha);
    }

    /** Soft dark edges, and a deeper shade on the left behind the buttons. */
    private static void frameShade(float fw, float fh, float alpha) {
        gradient(0, 0, fw, fh * .14f, 0x26000000, 0x00000000, alpha);
        gradient(0, fh * .78f, fw, fh, 0x00000000, 0x59000000, alpha);
        if (scrim != null) quad(scrim, 0, 0, .42f * fw, fh, 64, 1, argb(.42f * alpha, 0x05030D));
    }

    /** The near or the far picture, each tile where its distance puts it. */
    private static void land(Pic p, boolean near, float fw, float fh, float alpha) {
        int a = Math.round(Math.clamp(alpha, 0f, 1f) * 255);
        if (a == 0) return;
        float[] v = p.view.tiles(near);
        textured(near ? p.front : p.land, v, new int[] {a << 24 | 0xFFFFFF}, v.length / 16, p.cam, fw, fh);
    }

    private static void falling(Pic p, SceneLight L, boolean near, float t, float fw, float fh, float alpha) {
        boolean snow = p.weather.snow;
        float amount = snow ? KxPrefs.get().sceneSnow : KxPrefs.get().sceneRain;
        thinFor(snow, amount);
        Identifier id = snow ? near ? snowNear : snowFar : near ? rainNear : rainFar;
        if (id == null) return;
        p.weather.sheets(p.view, near, t, SceneWeather.tint(L, snow), alpha, amount);
        textured(id, p.weather.out, p.weather.col, p.weather.count, p.cam, fw, fh);
    }

    /** Draws {@code n} four-cornered pieces of a texture (x, y, u, v per corner in {@code cam}'s picture coordinates; changes {@code v}). One colour for all, or one each. */
    private static void textured(Identifier id, float[] v, int[] col, int n, SceneCamera cam, float fw, float fh) {
        if (n == 0 || id == null) return;
        var tex = MinecraftClient.getInstance().getTextureManager().getTexture(id);
        float z = fh / cam.h, x0 = left;
        for (int i = 0; i < n * 16; i += 4) { v[i] = x0 + v[i] * z; v[i + 1] *= z; }
        int g = Math.max(1, MinecraftClient.getInstance().getWindow().getScaleFactor());
        ScreenRect bounds = new ScreenRect(0, 0, (int) Math.ceil(fw / g) + 1, (int) Math.ceil(fh / g) + 1);
        c.state.addSimpleElement(new Pieces(new Matrix3x2f(c.getMatrices()), v, col, n, TextureSetup.of(tex.getGlTextureView(), tex.getSampler()), c.scissorStack.peekLast(), bounds));
    }

    private record Pieces(Matrix3x2f pose, float[] v, int[] col, int n, TextureSetup textureSetup, ScreenRect scissorArea, ScreenRect bounds) implements SimpleGuiElementRenderState {
        @Override public void setupVertices(VertexConsumer vc) {
            // one colour for all, or one per corner
            for (int i = 0; i < n * 4; i++) vc.vertex(pose, v[i * 4], v[i * 4 + 1]).texture(v[i * 4 + 2], v[i * 4 + 3]).color(col.length == 1 ? col[0] : col[i]);
        }
        @Override public RenderPipeline pipeline() { return RenderPipelines.GUI_TEXTURED; }
    }

    private static void layer(Identifier id, int tw, int th, Pic p, float fw, float fh, float shift, float alpha) {
        if (alpha <= .002f) return;
        float z = fh / p.cam.h, w = p.cam.w * z;
        quad(id, (fw - w) / 2 - shift, 0, w, fh, tw, th, argb(alpha, 0xFFFFFF));
    }

    private static void drawSunMoon(SceneCamera cam, SceneLight L, SceneSpec spec, float fh, float alpha) {
        boolean clear = "clear".equals(spec.weather());
        for (int k = 0; k < 2; k++) {
            boolean isSun = k == 0;
            double s = isSun ? 1 : -1;
            float a = alpha * (isSun ? L.sunA : clear ? Math.max(.2f, L.night) : .15f * L.night);
            if (L.sun[1] * s < -.08 || a < .01f) continue;
            cam.project(L.sun[0] * s, L.sun[1] * s, L.sun[2] * s, AT);
            if (AT[2] <= .05) continue;
            float x = left + (float) AT[0] * zoom, y = (float) AT[1] * zoom, size = fh * (isSun ? .44f : .34f);
            float halo = size * (isSun ? 1.5f : 1.1f);
            sprite(glow, x - halo / 2, y - halo / 2, halo, halo, isSun ? SceneLight.mix(L.glowCol, 0xFFF6DC, Math.clamp(L.e / .25f, 0f, 1f)) : 0xB9C8FF, (isSun ? .6f : .32f) * a);
            if (isSun ? sun != null : moon != null) quad(isSun ? sun : moon, x - size / 2, y - size / 2, size, size, 32, 32, argb(a, 0xFFFFFF));
        }
    }

    private static void drawStars(SceneCamera cam, float a, float t, float fh) {
        if (stars == null) {
            Random r = new Random(42);
            stars = new float[1500][];
            for (int i = 0; i < stars.length; i++) {
                double y = r.nextDouble() * .98 + .01, az = r.nextDouble() * Math.PI * 2, q = Math.sqrt(1 - y * y);
                stars[i] = new float[] {(float) (Math.sin(az) * q), (float) y, (float) (Math.cos(az) * q), 1 + (r.nextInt(5) == 0 ? 1 : 0) + r.nextFloat() * .6f, r.nextFloat() * 6.28f, .5f + r.nextFloat() * 1.6f, r.nextInt(5)};
            }
        }
        float unit = Math.max(1, fh / 900f);
        MESH.clear();
        for (float[] s : stars) {
            cam.project(s[0], s[1], s[2], AT);
            if (AT[2] <= .05 || AT[0] < 0 || AT[1] < 0 || AT[0] > cam.w) continue;
            float tw = .62f + .38f * (float) Math.sin(t * s[5] + s[4]), low = Math.clamp(s[1] / .22f, 0f, 1f);
            int col = argb(a * tw * low, s[6] == 0 ? 0xCFE0FF : s[6] == 1 ? 0xFFF1D6 : 0xFFFFFF);
            float q = s[3] * unit / zoom / 2, x = (float) AT[0], y = (float) AT[1];
            MESH.add(new float[] {x - q, y - q, x - q, y + q, x + q, y + q, x + q, y - q}, 0, col);
        }
        MESH.draw(cam.w * zoom, fh);
    }

    /** Light that comes and goes on the waves. */
    private static void drawGlints(Pic p, SceneLight L, SceneSpec spec, float t, float fh, float alpha) {
        if (p.water.isEmpty()) return;
        int col = SceneLight.mix(L.hor, 0xFFFFFF, .5f);
        float strength = ("clear".equals(spec.weather()) ? .34f : .16f) * (1 - .45f * L.night) * alpha;
        MESH.clear();
        for (int i = 0; i < p.water.size(); i++) {
            float[] w = p.water.get(i);
            float phase = i * 2.39996f, life = t * (.16f + (i % 7) * .02f) + phase;
            float s = (float) Math.sin(life);
            if (s <= .35f) continue;
            float near = 1 / Math.max(6, w[2]), wide = p.cam.h * .30f * near * (1 + (i % 3) * .5f), thin = Math.max(1 / zoom, p.cam.h * .016f * near);
            float x = p.view.x(w[0], 1 / w[2]) + (float) Math.sin(t * .22f + phase) * wide * .35f, y = p.view.y(w[1], 1 / w[2]);
            MESH.add(new float[] {x - wide / 2, y, x - wide / 2, y + thin, x + wide / 2, y + thin, x + wide / 2, y}, 0, argb(strength * (s - .35f) / .65f, col));
        }
        MESH.draw(p.cam.w * zoom, fh);
    }

    /** Rain drops landing on water and puddles: small rings that grow and fade. */
    private static void drawRings(Pic p, SceneLight L, float t, float fh, float alpha) {
        int col = SceneLight.mix(L.hor, 0xFFFFFF, .65f), parts = 10;
        float amount = KxPrefs.get().sceneRain, share = Math.min(1, amount), fast = Math.max(1, amount);       // fewer drops, or drops that follow each other faster
        MESH.clear();
        for (int i = 0; i < p.water.size(); i++) {
            float[] w = p.water.get(i);
            if (w[2] > 48 || i * .618f % 1 > share) continue;
            float life = t * fast * (1.1f + (i % 5) * .13f) + i * .618f;
            int drop = (int) life;
            float age = life - drop, block = p.cam.h * .83f / w[2], r = block * (.04f + .34f * age), line = Math.max(1 / zoom, block * .022f), flat = Math.clamp(w[3], .08f, .9f);
            float x = p.view.x(w[0], 1 / w[2]) + ((drop * 7 + i) % 5 - 2) * block * .16f, y = p.view.y(w[1], 1 / w[2]) + ((drop * 3 + i) % 5 - 2) * block * .10f * flat;
            int c = argb(.42f * (1 - age) * (1 - age) * alpha * (1 - w[2] / 60), col);
            for (int j = 0; j < parts; j++) {
                double a = j * Math.PI * 2 / parts, b = (j + 1) * Math.PI * 2 / parts;
                float ca = (float) Math.cos(a), sa = (float) Math.sin(a) * flat, cb = (float) Math.cos(b), sb = (float) Math.sin(b) * flat, q = r + line;
                MESH.add(new float[] {x + ca * r, y + sa * r, x + ca * q, y + sa * q, x + cb * q, y + sb * q, x + cb * r, y + sb * r}, 0, c);
            }
        }
        MESH.draw(p.cam.w * zoom, fh);
    }

    /** Rain drops bursting on the ground: a few small pixels that jump up and fall back, like the game's splashes. */
    private static void drawSplashes(Pic p, SceneLight L, float t, float fh, float alpha) {
        int col = SceneWeather.tint(L, false);
        float amount = KxPrefs.get().sceneRain, share = Math.min(1, amount), fast = Math.max(1, amount);
        MESH.clear();
        for (int i = 0; i < p.ground.size(); i++) {
            float[] w = p.ground.get(i);
            if (i * .618f % 1 > share) continue;
            float life = t * fast * (1.7f + (i % 7) * .17f) + i * .618f;
            int drop = (int) life;
            float age = (life - drop) * 2.2f;                        // then a pause
            if (age >= 1) continue;
            float inv = 1 / w[2], block = p.view.block(inv), flat = Math.clamp(w[3], .08f, .9f), q = Math.max(.6f / zoom, block * .032f);
            float x = p.view.x(w[0], inv) + ((drop * 7 + i) % 5 - 2) * block * .18f, y = p.view.y(w[1], inv) + ((drop * 3 + i) % 5 - 2) * block * .18f * flat;
            int c = argb(.62f * (1 - age * age) * alpha * (1 - w[2] / 44), col);
            for (int j = 0; j < 4; j++) {
                float dir = (j - 1.5f) * .11f + ((drop + j * 3 + i) % 3 - 1) * .03f, up = (.13f + ((drop * 5 + j + i) % 4) * .035f) * 4 * age * (1 - age);
                float px = x + dir * age * block * 1.5f, py = y - up * block;
                MESH.add(new float[] {px - q, py - q, px - q, py + q, px + q, py + q, px + q, py - q}, 0, c);
            }
        }
        MESH.draw(p.cam.w * zoom, fh);
    }

    private static void drawFireflies(float fw, float fh, float a, float t, Pic p) {
        if (flies == null) flies = particles(new Random(5), 44);
        float unit = fh / 1080f;
        for (int i = 0; i < flies.length; i++) {
            float[] f = flies[i];
            float bx = (.3f + .7f * f[0]) * fw, by = (.58f + .36f * f[1]) * fh, size = .7f + .5f * f[1];
            if (i % 2 == 0 && !p.bushes.isEmpty()) {        // many gather around the firefly bushes
                float[] b = p.bushes.get(i / 2 % p.bushes.size());
                float block = p.cam.h * .83f / b[2] * zoom;
                bx = left + p.view.x(b[0], 1 / b[2]) * zoom + (f[0] - .5f) * block * 4; by = p.view.y(b[1], 1 / b[2]) * zoom - f[1] * block * 2.5f; size = Math.clamp(14 / b[2], .45f, 1.3f);
            }
            float x = bx + (float) (Math.sin(t * (.35f + f[2] * .4f) + f[3] * 9) * 26 + Math.sin(t * 1.3f + f[0] * 20) * 8) * unit * size;
            float y = by + (float) (Math.sin(t * (.3f + f[3] * .5f) + f[2] * 7) * 16) * unit * size;
            float blink = Kx.reduced() ? .8f : Math.clamp((float) Math.sin(t * (.8f + f[2]) + f[0] * 30) * 1.4f + .2f, 0f, 1f);
            float g = 30 * unit * size, core = Math.max(2, Math.round(3.4f * unit * size));
            sprite(glow, x - g / 2, y - g / 2, g, g, 0xC9F56A, .6f * blink * a);
            fill(x - core / 2, y - core / 2, x + core / 2, y + core / 2, 0xF4FFB8, blink * a);
        }
    }

    private static float[][] particles(Random r, int n) {
        float[][] p = new float[n][];
        for (int i = 0; i < n; i++) p[i] = new float[] {r.nextFloat(), r.nextFloat(), r.nextFloat(), r.nextFloat()};
        return p;
    }

    // ------------------------------------------------------------------ free shapes (picture coordinates)

    private static final Mesh MESH = new Mesh();

    /** Collects four-cornered shapes given in picture coordinates and draws them as one element. */
    private static final class Mesh {
        float[] v = new float[8 * 1024];
        int[] col = new int[1024];
        int n;

        void clear() { n = 0; }

        void add(float[] xy, int o, int argb) {
            if (argb >>> 24 == 0) return;
            if (n * 8 + 8 > v.length) { v = java.util.Arrays.copyOf(v, v.length * 2); col = java.util.Arrays.copyOf(col, col.length * 2); }
            // the GUI only shows shapes whose corners go round one way (top left, bottom left, bottom right, top right)
            float area = 0;
            for (int i = 0; i < 4; i++) { int j = (i + 1) & 3; area += xy[o + i * 2] * xy[o + j * 2 + 1] - xy[o + j * 2] * xy[o + i * 2 + 1]; }
            for (int i = 0; i < 4; i++) {
                int s = area <= 0 ? i : 3 - i;
                v[n * 8 + i * 2] = left + xy[o + s * 2] * zoom;
                v[n * 8 + i * 2 + 1] = xy[o + s * 2 + 1] * zoom;
            }
            col[n++] = argb;
        }

        void draw(float fw, float fh) {
            if (n == 0) return;
            int g = Math.max(1, MinecraftClient.getInstance().getWindow().getScaleFactor());
            ScreenRect bounds = new ScreenRect(0, 0, (int) Math.ceil(fw / g) + 1, (int) Math.ceil(fh / g) + 1);
            c.state.addSimpleElement(new Shapes(new Matrix3x2f(c.getMatrices()), java.util.Arrays.copyOf(v, n * 8), java.util.Arrays.copyOf(col, n), n, c.scissorStack.peekLast(), bounds));
        }
    }

    private record Shapes(Matrix3x2f pose, float[] v, int[] col, int n, ScreenRect scissorArea, ScreenRect bounds) implements SimpleGuiElementRenderState {
        @Override public void setupVertices(VertexConsumer vc) {
            for (int i = 0; i < n * 4; i++) vc.vertex(pose, v[i * 2], v[i * 2 + 1]).color(col[i >> 2]);
        }
        @Override public RenderPipeline pipeline() { return RenderPipelines.GUI; }
        @Override public TextureSetup textureSetup() { return TextureSetup.empty(); }
    }

    // ------------------------------------------------------------------ primitives (screen px)

    /** A whole picture of {@code tw} x {@code th} texels stretched over a rectangle. */
    private static void quad(Identifier id, float x, float y, float w, float h, int tw, int th, int argb) {
        if (id == null || (argb >>> 24) == 0) return;
        var m = c.getMatrices();
        m.pushMatrix();
        m.translate(x, y);
        m.scale(w / tw, h / th);
        c.drawTexture(RenderPipelines.GUI_TEXTURED, id, 0, 0, 0, 0, tw, th, tw, th, tw, th, argb);
        m.popMatrix();
    }

    private static void sprite(Identifier id, float x, float y, float w, float h, int rgb, float a) {
        if (a > .003f) quad(id, x, y, w, h, 64, 64, argb(a, rgb));
    }

    private static void fill(float x0, float y0, float x1, float y1, int rgb, float a) {
        int al = Math.round(Math.clamp(a, 0f, 1f) * 255);
        if (al == 0) return;
        c.fill(Math.round(x0), Math.round(y0), Math.max(Math.round(x0) + 1, Math.round(x1)), Math.max(Math.round(y0) + 1, Math.round(y1)), al << 24 | rgb & 0xFFFFFF);
    }

    /** Vertical gradient between two ARGB colours, their alpha times {@code a}. */
    private static void gradient(float x0, float y0, float x1, float y1, int top, int bottom, float a) {
        if (a <= .002f || y1 <= y0) return;
        c.fillGradient(Math.round(x0), Math.round(y0), Math.round(x1), Math.round(y1),
                Math.round((top >>> 24) * a) << 24 | top & 0xFFFFFF, Math.round((bottom >>> 24) * a) << 24 | bottom & 0xFFFFFF);
    }

    static int argb(float a, int rgb) { return Math.round(Math.clamp(a, 0f, 1f) * 255) << 24 | rgb & 0xFFFFFF; }
}
