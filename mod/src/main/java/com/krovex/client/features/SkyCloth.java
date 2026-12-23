package com.krovex.client.features;

import com.krovex.client.KrovexClientMod;
import com.krovex.client.gui.kx.Kx;
import com.krovex.client.sky.SkyPreset;
import com.krovex.client.sky.SkyPresetStore;
import com.krovex.client.sky.SkyPreviews;
import com.krovex.client.sky.SkyRenderer;
import com.krovex.client.sky.SkyWindow;
import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.textures.TextureFormat;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.texture.AbstractTexture;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.client.render.command.OrderedRenderCommandQueue;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Identifier;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The cloth of the "Your sky" cape and wings: one of the 35 Krovex skies ({@link #KINDS}). Every sky somebody wears has
 * <ul>
 * <li>a cape picture ({@link #texture}, painted by {@link SkyPaint} from the sky's still picture, drifting slowly): what
 * the elytra, other cape mods, the flat cape and the menu cards use, with readable pixels like any other cape, and</li>
 * <li>a live picture ({@link #sky}, the sky's own shader): what {@link SkyMesh} shows through the wavy cape and the wings.
 * Only the part of the sky that can be seen through the cloth is painted, about one and a half times as fine as the screen
 * shows it: sharp close up, small and calm far away ({@link Cloth#fit}).</li>
 * </ul>
 * Both are only repainted while somebody wearing them is seen, at most one live picture a tick, and freed after a minute.
 */
public final class SkyCloth {
    private SkyCloth() {}

    /** The skies by the names the cape server knows ("sky-" + name). Append only: settings store the index. */
    public static final String[] KINDS = {"topographic_lines", "thunderclouds", "aurora_ribbons", "starfield", "nebula", "synthwave",
            "galaxy", "dusk", "snowfall", "sakura", "ocean", "inferno", "matrix", "golden_hour", "vortex", "prism", "rainfall",
            "cosmic_rift", "meteors", "black_hole", "lanterns", "tempest", "ribbon_sky", "overcast", "squall", "majestic", "brooding",
            "moonlit_night", "blood_moon", "pastel_dawn", "clear_day", "cotton_candy", "ember_storm", "comet", "polar_night"};
    public static final int DEFAULT = 2;

    private static final boolean VULKAN = FabricLoader.getInstance().isModLoaded("vulkanmod");
    /** One block of cloth in shares of the whole live view (SkyWindow's fixed one, 16:9). */
    static final float ACROSS = .349f, DOWN = .62f;
    /** Pixels per block of cloth the live picture can have (all can be divided by TILES), and the most pixels in one. */
    private static final int[] FINE = {128, 192, 256, 384, 512, 640};
    private static final int TILES = 8, MOST = 1_000_000;
    private static final long HOLD_NS = 700_000_000L;
    private static final long SEEN_NS = 300_000_000L, SHEET_NS = 80_000_000L, FREE_NS = 60_000_000_000L;
    private static final SkyPreset[] PRESETS = new SkyPreset[KINDS.length];
    private static final Map<Integer, Cloth> CLOTHS = new HashMap<>();       // render thread only
    private static final ExecutorService PAINTER = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "Krovex sky capes");
        t.setDaemon(true);
        return t;
    });

    static {
        for (SkyPreset p : SkyPresetStore.builtins()) {
            int i = index(p.kind().name().toLowerCase(Locale.ROOT));
            if (i >= 0) PRESETS[i] = p;
        }
    }

    /** Index of a sky name, -1 = not one of them. */
    public static int index(String kind) {
        if (kind != null) for (int i = 0; i < KINDS.length; i++) if (KINDS[i].equals(kind)) return i;
        return -1;
    }

    /** The shipped sky at {@code kind}. */
    public static SkyPreset preset(int kind) { return PRESETS[kind >= 0 && kind < KINDS.length ? kind : DEFAULT]; }

    public static String name(int kind) { return preset(kind).name(); }

    /** One sky as cloth. {@link #mine} = with the colours you gave this sky on the Sky page. */
    static final class Cloth {
        final int kind;
        final boolean mine;
        final Identifier id;
        Sheet sheet;
        NativeImage[] next;                                     // being painted, or painted and waiting to be shown
        int[] canvas;
        SkyPaint.Still paintedStill;
        int[] paintedElytra;
        int paintedDrift;
        volatile boolean painting, painted;
        volatile SkyPaint.Still still;
        boolean real;                                           // still = the sky's picture (false = only its colours so far)
        boolean asked, noPhoto;                                 // for a photo of the sky; it does not work here
        int photoOf;
        long seenSheet, seenLive, paintedAt, liveAt, usedAt;
        Live live;
        Identifier liveId, stillId;
        double flow = 20;
        boolean broken;                                         // the shader failed here: the still picture stays

        Cloth(int kind, boolean mine) {
            this.kind = kind;
            this.mine = mine;
            id = Identifier.of("krovex-client", "capes/cape_sky_" + KINDS[kind] + (mine ? "_mine" : ""));
            int[] c = SkyRenderer.previewColors(preset(kind).kind());
            still = SkyPaint.still(c[0] & 0xFFFFFF, c[1] & 0xFFFFFF, c[2] & 0xFFFFFF);
        }

        // what was seen of the sky lately: two halves of a second or so, {left, top, right, bottom, pixels per block}
        private float[] seen = nothing(), before = nothing();
        private long seenSince;

        private static float[] nothing() { return new float[] {2, 2, -1, -1, 0}; }

        /** A corner of the cloth shows this place of the whole live view. */
        void shows(float u, float w) {
            u = Math.clamp(u, 0, 1);
            w = Math.clamp(w, 0, 1);
            float[] s = seen;
            if (u < s[0]) s[0] = u;
            if (w < s[1]) s[1] = w;
            if (u > s[2]) s[2] = u;
            if (w > s[3]) s[3] = w;
        }

        /** The cloth is on the screen with this many pixels per block. */
        void shownAt(float pixels) { if (pixels > seen[4]) seen[4] = pixels; }

        /**
         * The part of the sky to paint now and how fine: {left, top, width, height in tiles, pixels per block}, null when
         * nothing was seen. It stays the same as long as it fits, and moves by whole tiles, so the pixels stay where they are.
         */
        int[] fit(long now) {
            if (now - seenSince > HOLD_NS) { before = seen; seen = nothing(); seenSince = now; }
            float[] a = seen, b = before;
            float left = Math.min(a[0], b[0]), top = Math.min(a[1], b[1]), right = Math.max(a[2], b[2]), bottom = Math.max(a[3], b[3]);
            int[] is = live == null ? null : live.part;
            if (right < left) return is;
            return part(left, top, right, bottom, Math.max(a[4], b[4]), is);
        }

        SkyPreset sky() {
            SkyPreset own = mine ? own(kind) : null;
            return own != null ? own : preset(kind);
        }

        double drift() { return Kx.reduced() ? 0 : System.nanoTime() / 1_000_000L % 48_000 / 1000.0; }

        void free() {
            var tm = MinecraftClient.getInstance().getTextureManager();
            if (sheet != null) tm.destroyTexture(id);
            if (live != null) tm.destroyTexture(liveId);
            if (next != null) for (NativeImage n : next) n.close();
        }
    }

    /** The picture a sky shader paints into. */
    static final class Live extends AbstractTexture {
        int[] part;                                             // see Cloth.fit

        Live(String name, int[] part) {
            this.part = part;
            int w = part[2] * part[4] / TILES, h = part[3] * part[4] / TILES;
            var device = RenderSystem.getDevice();
            glTexture = device.createTexture("Krovex " + name, GpuTexture.USAGE_RENDER_ATTACHMENT | GpuTexture.USAGE_TEXTURE_BINDING,
                    TextureFormat.RGBA8, w, h, 1, 1);
            glTextureView = device.createTextureView(glTexture);
            sampler = RenderSystem.getSamplerCache().get(FilterMode.LINEAR);
        }

        GpuTextureView view() { return glTextureView; }
    }

    /** The part of the whole view (0..1) in tiles of 1 / TILES block, with a little room around it; see {@link Cloth#fit}. */
    static int[] part(float left, float top, float right, float bottom, float pixels, int[] is) {
        float x = TILES / ACROSS, y = TILES / DOWN, room = .4f;
        int x0 = Math.max(0, (int) Math.floor(left * x - room)), y0 = Math.max(0, (int) Math.floor(top * y - room));
        int x1 = Math.max(x0 + 1, Math.min((int) Math.ceil(x), (int) Math.ceil(right * x + room)));
        int y1 = Math.max(y0 + 1, Math.min((int) Math.ceil(y), (int) Math.ceil(bottom * y + room)));
        int w = x1 - x0, h = y1 - y0;
        float want = pixels * 1.5f;
        int i = 0;
        while (i < FINE.length - 1 && FINE[i] < want) i++;
        if (is != null && want <= is[4] && want > is[4] * .5f) for (int k = 0; k < FINE.length; k++) if (FINE[k] == is[4]) i = k;
        if (is != null && w <= is[2] && h <= is[3] && w * h * 2 > is[2] * is[3]) {      // it still fits: only moved, when it must
            w = is[2];
            h = is[3];
            x0 = Math.clamp(is[0], x1 - w, x0);
            y0 = Math.clamp(is[1], y1 - h, y0);
        }
        while (i > 0 && w * h * (FINE[i] / TILES) * (FINE[i] / TILES) > MOST) i--;
        return new int[] {x0, y0, w, h, FINE[i]};
    }

    /** The cape picture with smaller versions of itself, so it does not flicker where it is shown small. */
    static final class Sheet extends NativeImageBackedTexture {
        static final int LEVELS = 4;
        private NativeImage[] all;

        Sheet(NativeImage[] all) {
            super(() -> "Krovex sky cape", all[0]);
            var device = RenderSystem.getDevice();
            glTextureView.close();
            glTexture.close();
            glTexture = device.createTexture("Krovex sky cape", GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING,
                    TextureFormat.RGBA8, SkyPaint.W, SkyPaint.H, 1, LEVELS);
            glTextureView = device.createTextureView(glTexture);
            sampler = RenderSystem.getSamplerCache().get(FilterMode.LINEAR, true);
            this.all = all;
            upload();
        }

        /** Takes over what was painted into {@code from}. */
        void show(NativeImage[] from) {
            if (getImage() == null) return;
            for (int l = 0; l < LEVELS; l++) all[l].copyFrom(from[l]);
            upload();
        }

        @Override public void upload() {
            if (all == null) { if (glTexture != null) super.upload(); return; }          // still in the constructor above
            var encoder = RenderSystem.getDevice().createCommandEncoder();
            for (int l = 0; l < LEVELS; l++) encoder.writeToTexture(glTexture, all[l], l, 0, 0, 0, SkyPaint.W >> l, SkyPaint.H >> l, 0, 0);
        }

        @Override public void close() {
            if (all != null) for (int l = 1; l < LEVELS; l++) all[l].close();
            all = null;
            super.close();
        }
    }

    /**
     * What {@link SkyMesh} puts on the cloth: a picture, how its height runs (the live one is stored bottom-up) and which part
     * of the whole view the live one holds (0..1).
     */
    record Picture(Identifier id, boolean live, boolean flipped, Cloth cloth, float left, float top, float width, float height) {}

    /** Your own copy of a sky, when you changed its colours; else null. */
    private static SkyPreset own(int kind) {
        SkyPresetStore store = KrovexClientMod.skyPresetStore();
        SkyPreset shipped = preset(kind), p = store == null ? null : store.findById(shipped.id()).orElse(null);
        return p == null || p.kind() != shipped.kind() || p.primaryColorArgb() == shipped.primaryColorArgb()
                && p.secondaryColorArgb() == shipped.secondaryColorArgb() ? null : p;
    }

    private static Cloth cloth(int kind, boolean mine) {
        boolean own = mine && own(kind) != null;
        Cloth c = CLOTHS.computeIfAbsent(own ? kind + KINDS.length : kind, k -> new Cloth(kind, own));
        c.usedAt = System.nanoTime();
        return c;
    }

    /** The cape picture for this sky (1024 x 512 in the usual cape layout); null off the render thread. */
    static Identifier texture(int kind, boolean mine) {
        if (!RenderSystem.isOnRenderThread() || kind < 0 || kind >= KINDS.length) return null;
        Cloth c = cloth(kind, mine);
        c.seenSheet = c.usedAt;
        if (c.sheet == null) {
            NativeImage[] images = images();
            fill(images, new int[SkyPaint.W * SkyPaint.H], c.still, SkyPaint.drift(c.drift()), Capes.elytraShape());
            c.sheet = new Sheet(images);
            MinecraftClient.getInstance().getTextureManager().registerTexture(c.id, c.sheet);
        }
        return c.id;
    }

    private static NativeImage[] images() {
        NativeImage[] out = new NativeImage[Sheet.LEVELS];
        for (int l = 0; l < out.length; l++) out[l] = new NativeImage(SkyPaint.W >> l, SkyPaint.H >> l, true);
        return out;
    }

    /** Paints the cape picture and its smaller versions; {@code px} (W x H) is only room to work in. */
    private static void fill(NativeImage[] images, int[] px, SkyPaint.Still still, int drift, int[] elytra) {
        SkyPaint.paint(px, still, drift, elytra);
        for (int l = 0; l < images.length; l++) {
            int w = SkyPaint.W >> l, h = SkyPaint.H >> l;
            if (l > 0) SkyPaint.half(px, w, h);
            for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) images[l].setColorArgb(x, y, px[y * w + x]);
        }
    }

    /**
     * Draws the wavy cape with cape picture {@code cape} as a window into its sky; false when it is not a sky cape or the
     * sky is still being loaded (then it is drawn like any other cape). For the rest see {@link SkyMesh#cape}.
     */
    public static boolean drawCape(MatrixStack matrices, OrderedRenderCommandQueue queue, Identifier cape, float[] off, int ov, int tint) {
        if (!cape.getPath().startsWith("capes/cape_sky_")) return false;
        for (Cloth c : CLOTHS.values()) if (c.id.equals(cape)) return SkyMesh.cape(matrices, queue, c, off, ov, tint);
        return false;
    }

    static Cloth worn(int kind, boolean mine) { return kind < 0 || kind >= KINDS.length ? null : cloth(kind, mine); }

    /** The sky behind the cloth: the moving one, else its still picture; null while neither is there. */
    static Picture sky(Cloth c) {
        c.usedAt = c.seenLive = System.nanoTime();
        if (c.live != null && c.liveAt != 0) return new Picture(c.liveId, true, !VULKAN, c, c.live.part[0] * ACROSS / TILES, c.live.part[1] * DOWN / TILES,
                c.live.part[2] * ACROSS / TILES, c.live.part[3] * DOWN / TILES);
        if (c.stillId == null) c.stillId = SkyPreviews.get(preset(c.kind));
        return c.stillId == null ? null : new Picture(c.stillId, false, false, c, 0, 0, 1, 1);
    }

    /** Colour of the still sky at a point of the cape face (10 x 16), for drawings made of plain boxes. */
    static int colourAt(int kind, float x, float y) {
        Cloth c = kind < 0 || kind >= KINDS.length ? null : cloth(kind, false);
        if (c == null) return 0xFFFFFF;
        c.seenSheet = c.usedAt;                                 // so its picture gets loaded
        return SkyPaint.block(c.still, x, y);
    }

    /** The colour of the thin light round this sky's cloth. */
    static int rim(int kind) { return kind < 0 || kind >= KINDS.length ? 0xFFFFFF : cloth(kind, false).still.rim(); }

    /** Once a client tick (outside of drawing the world). */
    static void tick() {
        if (CLOTHS.isEmpty()) return;
        long now = System.nanoTime();
        Cloth live = null;
        for (var it = CLOTHS.values().iterator(); it.hasNext(); ) {
            Cloth c = it.next();
            if (now - c.usedAt > FREE_NS && !c.painting) { c.free(); it.remove(); continue; }
            if (now - c.seenSheet < SEEN_NS || now - c.seenLive < SEEN_NS) picture(c);
            if (now - c.seenSheet < SEEN_NS) sheet(c, now);
            if (now - c.seenLive >= SEEN_NS || c.broken || live != null && c.liveAt >= live.liveAt) continue;
            int[] part = c.fit(now);                            // null = its cloth was not drawn yet
            if (part != null && !(Kx.reduced() && c.liveAt != 0 && java.util.Arrays.equals(part, c.live.part)) && SkyWindow.viewLive(c.sky())) live = c;
        }
        if (live != null) paintLive(live, now);
    }

    /** Gets the still picture: a sharp photo of the sky (once, and again when you change its colours), else its preview. */
    private static void picture(Cloth c) {
        if (c.asked) return;
        SkyPreset sky = c.sky();
        int look = sky.primaryColorArgb() * 31 + sky.secondaryColorArgb();
        if (!VULKAN && !c.noPhoto && SkyWindow.viewLive(sky)) {
            if (c.real && look == c.photoOf || !photo(c, sky)) return;
            c.photoOf = look;
            return;
        }
        if (c.real) return;
        int[] px = SkyPreviews.pixels(preset(c.kind));
        if (px != null) still(c, px, SkyPreviews.W, SkyPreviews.H);
    }

    /** Makes the still from a picture, off the render thread. */
    private static void still(Cloth c, int[] px, int w, int h) {
        c.asked = true;
        PAINTER.execute(() -> {
            try {
                c.still = SkyPaint.still(px, w, h);
                c.real = true;
            } finally { c.asked = false; }
        });
    }

    /** Paints the sky once as the previews show it, bigger, and reads it back a moment later. False when that does not work here. */
    private static boolean photo(Cloth c, SkyPreset sky) {
        int w = SkyPaint.FROM_W, h = SkyPaint.FROM_H;
        GpuTexture texture = null;
        GpuTextureView view = null;
        GpuBuffer buffer = null;
        try {
            var device = RenderSystem.getDevice();
            texture = device.createTexture("Krovex sky photo", GpuTexture.USAGE_RENDER_ATTACHMENT | GpuTexture.USAGE_COPY_SRC, TextureFormat.RGBA8, w, h, 1, 1);
            view = device.createTextureView(texture);
            if (!SkyWindow.draw(sky, view, 20, SkyWindow.previewAxes(), "photo")) throw new IllegalStateException("not drawn");
            buffer = device.createBuffer(() -> "Krovex sky photo", GpuBuffer.USAGE_MAP_READ | GpuBuffer.USAGE_COPY_DST, w * h * 4L);
            var encoder = device.createCommandEncoder();
            GpuTexture from = texture;
            GpuTextureView shown = view;
            GpuBuffer to = buffer;
            c.asked = true;
            encoder.copyTextureToBuffer(from, to, 0L, () -> {
                try (GpuBuffer.MappedView data = encoder.mapBuffer(to, true, false)) {
                    int[] px = new int[w * h];
                    var bytes = data.data();
                    for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
                        int i = ((h - 1 - y) * w + x) * 4;                   // its rows start at the bottom
                        px[y * w + x] = (bytes.get(i) & 255) << 16 | (bytes.get(i + 1) & 255) << 8 | bytes.get(i + 2) & 255;
                    }
                    still(c, px, w, h);
                } catch (RuntimeException e) {
                    c.asked = false;
                    c.noPhoto = true;
                } finally {
                    to.close();
                    shown.close();
                    from.close();
                }
            }, 0);
            return true;
        } catch (RuntimeException e) {
            if (buffer != null) buffer.close();
            if (view != null) view.close();
            if (texture != null) texture.close();
            c.asked = false;
            c.noPhoto = true;
            return false;
        }
    }

    /** Repaints the cape picture off the render thread and shows it on a later tick. */
    private static void sheet(Cloth c, long now) {
        if (c.sheet == null || c.painting) return;
        if (c.painted) {
            c.sheet.show(c.next);
            c.painted = false;
        }
        if (now - c.paintedAt < SHEET_NS) return;
        SkyPaint.Still still = c.still;
        int[] elytra = Capes.elytraShape();
        int drift = SkyPaint.drift(c.drift());
        if (still == c.paintedStill && drift == c.paintedDrift && elytra == c.paintedElytra) return;      // it would look the same
        c.paintedAt = now;
        c.paintedStill = still;
        c.paintedDrift = drift;
        c.paintedElytra = elytra;
        if (c.next == null) {
            c.next = images();
            c.canvas = new int[SkyPaint.W * SkyPaint.H];
        }
        c.painting = true;
        NativeImage[] into = c.next;
        int[] canvas = c.canvas;
        PAINTER.execute(() -> {
            try {
                fill(into, canvas, still, drift, elytra);
                c.painted = true;
            } finally { c.painting = false; }
        });
    }

    private static void paintLive(Cloth c, long now) {
        SkyPreset sky = c.sky();
        int[] part = c.fit(now);
        if (part == null) return;                               // not drawn yet
        try {
            int[] is = c.live == null ? null : c.live.part;
            if (is == null || part[2] != is[2] || part[3] != is[3] || part[4] != is[4]) {
                c.live = new Live("sky cloth", part);           // the one before is closed by the texture manager
                c.liveId = Identifier.of("krovex-client", "capes/live_sky_" + KINDS[c.kind] + (c.mine ? "_mine" : ""));
                MinecraftClient.getInstance().getTextureManager().registerTexture(c.liveId, c.live);
            }
            double dt = c.liveAt == 0 ? 0 : Math.min(.5, (now - c.liveAt) / 1e9);
            if (sky.animationEnabled() && !Kx.reduced()) c.flow += dt * (sky.lowMotion() ? Math.min(.25f, sky.animationSpeed()) : sky.animationSpeed());
            c.live.part = part;
            float[] axes = SkyWindow.part(part[0] * ACROSS / TILES, part[1] * DOWN / TILES, part[2] * ACROSS / TILES, part[3] * DOWN / TILES);
            c.liveAt = SkyWindow.draw(sky, c.live.view(), c.flow, axes, c.id.getPath()) ? now : 0;
        } catch (RuntimeException e) {
            c.broken = true;
            c.liveAt = 0;
        }
    }
}
