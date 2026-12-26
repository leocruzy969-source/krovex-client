package com.krovex.client.gui.kx.screens.title;

import com.krovex.client.gui.kx.Kx;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.util.Identifier;

import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The Scene title's background in the Screenshot style: real Minecraft screenshots, one per land, tree kind, time and weather
 * ({@code assets/krovex-client/scene/<land>_<tree>_<time>_<weather>.jpg}, taken in game with the trees planted by hand).
 * A picture is decoded off the render thread and fades in over the last one; "Cycle" goes sunrise, day, sunset, night
 * and round again, leaving out the times there is no picture of. While a picture is missing or still loading, {@link #draw}
 * returns false and the caller draws the block world ({@link SceneRenderer}) instead, so the screen is never empty;
 * {@link #missing} tells the two apart.
 */
public final class ScenePhoto {
    private ScenePhoto() {}

    private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger("krovex-client");
    private static final String[] CYCLE = {"sunrise", "day", "sunset", "night"};
    /** Seconds each time of day stays up in "Cycle", and of a fade. */
    private static final float CYCLE_S = 20f, FADE_S = 1.2f;

    private record Pic(Identifier id, int w, int h) {}

    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "Krovex scene photo");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY);
        return t;
    });
    /** Loaded pictures by key. Only a few are kept (8 MB each on the GPU). */
    private static final Map<String, Pic> LOADED = new HashMap<>();
    private static final Map<String, CompletableFuture<NativeImage>> LOADING = new HashMap<>();
    private static final java.util.ArrayDeque<String> ORDER = new java.util.ArrayDeque<>();
    private static final int KEEP = 4;
    /** Keys without a usable picture, and when (nanoTime) to look again: soon if there is no file, in an hour if it is broken. */
    private static final Map<String, Long> MISSING = new HashMap<>();

    private static String shownKey, oldKey;
    private static long shownAt;
    private static float mouse;

    /** The file name (no folder, no extension) of a land / tree / time / weather. */
    public static String key(String land, String tree, String time, String weather) {
        return land + "_" + tree + "_" + time + "_" + weather;
    }

    /** The key on screen now for {@code spec} ("Cycle" moves through the times there are pictures of). */
    public static String keyFor(SceneSpec spec) { return keyFor(spec, 0); }

    private static String keyFor(SceneSpec spec, int ahead) { return key(spec.land(), spec.tree(), time(spec, ahead), spec.weather()); }

    /** The time of day to show: the chosen one, or the cycle's ({@code ahead} steps from now); a time without a picture gives way to the next. */
    private static String time(SceneSpec spec, int ahead) {
        if (!"cycle".equals(spec.time())) return spec.time();
        int now = (int) ((System.currentTimeMillis() / (long) (CYCLE_S * 1000) + ahead) % CYCLE.length);
        for (int i = 0; i < CYCLE.length; i++) {
            String t = CYCLE[(now + i) % CYCLE.length];
            if (!missing(key(spec.land(), spec.tree(), t, spec.weather()))) return t;
        }
        return CYCLE[now];
    }

    private static String anyFor;
    private static boolean any;

    /** True when there are screenshots at all, in this build or in a resource pack (looked up again when the packs change). */
    static boolean any() {
        if (!SceneRenderer.packs().equals(anyFor)) {
            anyFor = SceneRenderer.packs();
            any = !MinecraftClient.getInstance().getResourceManager()
                    .findResources("scene", id -> id.getNamespace().equals("krovex-client") && id.getPath().endsWith(".jpg")).isEmpty();
        }
        return any;
    }

    /** True when there is no picture for {@code spec} (Cycle: of no time of day); false while one is still loading. */
    public static boolean missing(SceneSpec spec) { return missing(keyFor(spec)); }

    private static boolean missing(String key) {
        if (LOADED.containsKey(key) || LOADING.containsKey(key)) return false;
        long now = System.nanoTime();
        Long again = MISSING.get(key);
        if (again != null && now - again < 0) return true;
        if (MinecraftClient.getInstance().getResourceManager().getResource(file(key)).isPresent()) { MISSING.remove(key); return false; }
        MISSING.put(key, now + 2_000_000_000L);
        return true;
    }

    private static Identifier file(String key) { return Identifier.of("krovex-client", "scene/" + key + ".jpg"); }

    /**
     * Colours that go with a scene, for the Scene loading screen: {light, accent, deep}. The time of day sets the base
     * (gold sunrise, sky-blue day, rose sunset, deep-blue night), the tree kinds tint it, rain greys it, snow cools it.
     */
    public static int[] palette(SceneSpec spec) {
        String time = spec.time();
        if ("cycle".equals(time)) time = SceneSpec.photoStyle() && !missing(spec) ? time(spec, 0) : SceneRenderer.cycleTime();
        int light, accent, deep;
        switch (time) {
            case "sunrise" -> { light = 0xFFFFE0A8; accent = 0xFFF59E3B; deep = 0xFF3A1E12; }
            case "sunset" -> { light = 0xFFFFC2B3; accent = 0xFFE8577A; deep = 0xFF2E0F24; }
            case "night" -> { light = 0xFFB9C6FF; accent = 0xFF5468E8; deep = 0xFF0A0F2A; }
            default -> { light = 0xFFC8ECFF; accent = 0xFF3B9BE8; deep = 0xFF0D2236; }
        }
        if (!spec.noTrees()) {
            int tree = SceneSpec.treeColour(spec.trees().getFirst());
            for (int i = 1; i < spec.trees().size(); i++) tree = mix(tree, SceneSpec.treeColour(spec.trees().get(i)), 1f / (i + 1));   // the average
            accent = mix(accent, tree, .35f);
            light = mix(light, tree, .15f);
        }
        if ("rain".equals(spec.weather())) { accent = mix(accent, 0xFF7A8794, .4f); light = mix(light, 0xFFD5DCE3, .4f); deep = mix(deep, 0xFF151A20, .4f); }
        else if ("snow".equals(spec.weather())) { accent = mix(accent, 0xFF9FD3F5, .35f); light = mix(light, 0xFFFFFFFF, .45f); }
        return new int[] {light, accent, deep};
    }

    /** "Hills · Cherry · Sunset · Rain": the scene in words ("Oak + Birch" for two tree kinds, "3 tree kinds" for more). */
    public static String label(SceneSpec spec) {
        String trees = "";
        if (!spec.noTrees()) {
            int n = spec.trees().size();
            trees = " · " + (n > 2 ? n + " tree kinds" : SceneSpec.treeLabel(spec.trees().getFirst()) + (n == 2 ? " + " + SceneSpec.treeLabel(spec.trees().get(1)) : ""));
        }
        return SceneSpec.landLabel(spec.land()) + trees + " · "
                + SceneSpec.TIME_LABELS[Math.max(0, SceneSpec.index(SceneSpec.TIMES, spec.time()))] + " · "
                + SceneSpec.WEATHER_LABELS[Math.max(0, SceneSpec.index(SceneSpec.WEATHERS, spec.weather()))];
    }

    private static int mix(int a, int b, float t) {
        int r = Math.round((a >> 16 & 255) * (1 - t) + (b >> 16 & 255) * t), g = Math.round((a >> 8 & 255) * (1 - t) + (b >> 8 & 255) * t),
                bl = Math.round((a & 255) * (1 - t) + (b & 255) * t);
        return 0xFF000000 | r << 16 | g << 8 | bl;
    }

    /** The picture for {@code spec} once it is loaded (for the loading screen), else null. */
    public static Identifier picture(SceneSpec spec) {
        Pic p = get(keyFor(spec));
        return p == null ? null : p.id;
    }

    /** The block world took over the screen: the next picture does not start from the last one. */
    static void forget() { shownKey = oldKey = null; }

    /** True when {@link #draw} fills the screen by itself; false while the first picture is loading or fading in. */
    static boolean covers() {
        return shownKey != null && LOADED.containsKey(shownKey) && (oldKey != null && LOADED.containsKey(oldKey) || fade() >= 1);
    }

    /** How far the picture has faded in, 0..1. */
    static float fade() { return Kx.reduced() ? 1 : Math.clamp((System.nanoTime() - shownAt) / 1e9f / FADE_S, 0f, 1f); }

    /**
     * Draws the picture for the current settings over the whole frame (cover, a slow drift with the mouse). Returns
     * false when no picture can be shown yet (the caller draws something else).
     */
    public static boolean draw(DrawContext ctx, float fw, float fh, float mouseX, float alpha) {
        SceneSpec spec = SceneSpec.current();
        String want = keyFor(spec);
        Pic now = get(want);
        if (now == null) {
            if (missing(want)) { forget(); return false; }
            // keep what is shown until the new one is ready
            Pic shown = shownKey == null ? null : LOADED.get(shownKey);
            if (shown == null) return false;
            paint(ctx, shown, fw, fh, alpha, mouseX);
            return true;
        }
        if (!want.equals(shownKey)) { oldKey = shownKey; shownKey = want; shownAt = System.nanoTime(); }
        float f = fade();
        Pic old = oldKey == null ? null : LOADED.get(oldKey);
        if (old != null && f < 1) paint(ctx, old, fw, fh, alpha, mouseX);
        paint(ctx, now, fw, fh, alpha * f * f * (3 - 2 * f), mouseX);
        // the next picture of the cycle loads before it is due
        if ("cycle".equals(spec.time())) get(keyFor(spec, 1));
        return true;
    }

    private static void paint(DrawContext ctx, Pic p, float fw, float fh, float alpha, float mouseX) {
        if (alpha <= .002f) return;
        float target = Kx.reduced() ? 0 : Math.clamp(mouseX / Math.max(1, fw) * 2 - 1, -1f, 1f);
        mouse += (target - mouse) * (1 - (float) Math.exp(-Kx.dt * 2.5f));
        float s = Math.max(fw / p.w, fh / p.h) * 1.04f;          // a little bigger than the frame, room to drift
        float w = p.w * s, h = p.h * s;
        float x = (fw - w) / 2 - mouse * (w - fw) / 2 * .8f, y = (fh - h) / 2;
        var m = ctx.getMatrices();
        m.pushMatrix();
        m.translate(x, y);
        m.scale(s, s);
        int a = Math.round(Math.clamp(alpha, 0f, 1f) * 255);
        ctx.drawTexture(RenderPipelines.GUI_TEXTURED, p.id, 0, 0, 0, 0, p.w, p.h, p.w, p.h, p.w, p.h, a << 24 | 0xFFFFFF);
        m.popMatrix();
    }

    /** The loaded picture for {@code key}, starting its load the first time; null while loading or when it is missing. */
    private static Pic get(String key) {
        if (LOADED.containsKey(key)) return LOADED.get(key);
        if (missing(key)) return null;
        CompletableFuture<NativeImage> f = LOADING.get(key);
        if (f == null) {
            LOADING.put(key, CompletableFuture.supplyAsync(() -> read(key), WORKER));
            return null;
        }
        if (!f.isDone()) return null;
        LOADING.remove(key);
        NativeImage img = f.getNow(null);
        if (img == null) { MISSING.put(key, System.nanoTime() + 3_600_000_000_000L); return null; }
        Identifier id = Identifier.of("krovex-client", "scene-photo/" + key);
        MinecraftClient.getInstance().getTextureManager().registerTexture(id, new NativeImageBackedTexture(() -> "krovex_scene_photo", img));
        Pic p = new Pic(id, img.getWidth(), img.getHeight());
        LOADED.put(key, p);
        ORDER.addLast(key);
        while (ORDER.size() > KEEP) {
            String gone = ORDER.pollFirst();
            if (gone.equals(shownKey) || gone.equals(oldKey)) { ORDER.addLast(gone); continue; }
            Pic g = LOADED.remove(gone);
            if (g != null) MinecraftClient.getInstance().getTextureManager().destroyTexture(g.id);
        }
        return p;
    }

    /** Reads and decodes one picture (worker thread). Null when it is not in the jar or cannot be read. */
    private static NativeImage read(String key) {
        try {
            Optional<net.minecraft.resource.Resource> res = MinecraftClient.getInstance().getResourceManager()
                    .getResource(file(key));
            if (res.isEmpty()) return null;
            BufferedImage b;
            try (InputStream in = res.get().getInputStream()) { b = javax.imageio.ImageIO.read(in); }
            if (b == null) return null;
            int w = b.getWidth(), h = b.getHeight();
            int[] px = b.getRGB(0, 0, w, h, null, 0, w);
            NativeImage img = new NativeImage(w, h, false);
            for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) img.setColorArgb(x, y, 0xFF000000 | px[y * w + x]);
            return img;
        } catch (Throwable e) {
            LOG.warn("Krovex: scene picture {} could not be read", key, e);
            return null;
        }
    }
}
