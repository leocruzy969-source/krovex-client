package com.krovex.client.gui.kx.screens.intro;

import com.krovex.client.gui.kx.Kx;
import com.krovex.client.gui.kx.KxBigText;
import com.krovex.client.gui.kx.KxPrefs;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.textures.TextureFormat;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.ScreenRect;
import net.minecraft.client.gui.render.state.SimpleGuiElementRenderState;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.TextureSetup;
import org.joml.Matrix3x2f;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Plays a loading screen film (assets/krovex-client/intro/KEY) with Minecraft's own quads: {@link FilmClock} says what is on
 * screen, {@link FilmLight} how the loop is lit, {@link FilmFrames} reads the pictures. Only two of the game's pipelines are
 * used, GUI_TEXTURED for pictures and MOJANG_LOGO to add light: vanilla's own loading screen draws with them, so they work
 * before any resource pack is loaded and with every renderer. Render thread only.
 */
public final class FilmPlayer {
    private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger("krovex-client");

    // ------------------------------------------------------------------ the launch intro (KxIntro asks here first)

    /** Answers of {@link #intro}: no film (the drawn ring plays), a film is on, it fades over to the title, it is over. */
    public static final int NONE = 0, PLAYING = 1, FADING = 2, OVER = 3;

    private static FilmPlayer launch;
    private static boolean gone;                    // the film ended without KxIntro: the ring must not start after it

    /** Client init: starts reading, long before the first frame is needed. Does nothing when no film will play. */
    public static void prepare() {
        try {
            KxPrefs p = KxPrefs.get();
            if (!p.playIntro || !p.customMenu || IntroStyle.CLASSIC.equals(p.introStyle)) return;
            launch = open(p.introStyle, p.reduceAnimations);
            if (launch == null) return;
            // started straight into a world: nobody will draw it, so nothing of it stays in memory
            ClientTickEvents.END_CLIENT_TICK.register(mc -> { if (launch != null && mc.world != null) { gone = true; finished(); } });
        } catch (RuntimeException | LinkageError | OutOfMemoryError e) {
            LOG.warn("Loading screen film not used, the classic one plays: {}", e.toString());
            finished();
        }
    }

    /**
     * One frame of the launch intro. {@code loading} 0..1, {@code ready} = the title may come now, {@code skip} = a key was
     * pressed. NONE at any time = there is no film or it cannot go on; the drawn ring then plays from its start.
     */
    public static int intro(DrawContext ctx, float seconds, float loading, boolean ready, boolean skip) {
        if (launch == null) return gone ? OVER : NONE;
        boolean fading = launch.clock.handoff();
        try {
            if (skip && ready && !fading) launch.clock.skip();
            if (launch.draw(ctx, seconds, loading, ready)) {
                if (launch.clock.done()) return OVER;
                return launch.clock.handoff() ? FADING : PLAYING;
            }
        } catch (RuntimeException | LinkageError | OutOfMemoryError e) {
            LOG.warn("Loading screen film stopped: {}", e.toString());
        }
        gone = fading;                              // the title is showing through already: no ring from the start now
        finished();
        return gone ? OVER : NONE;
    }

    /** The intro is over: everything of the film goes. */
    public static void finished() {
        FilmPlayer f = launch;
        launch = null;
        if (f != null) f.close();
    }

    // ------------------------------------------------------------------ one film

    private static final int GROUND = 0xFF070A14;
    private static final int GRAIN = 256;

    private final String key;
    private final FilmSpec spec;
    private final FilmClock clock;
    private final FilmLight light;
    private final FilmFrames frames;
    private final int[] layerTint, dotTint;
    private final int lineTint;

    private final Pic[] turn = new Pic[3];          // the film's frames go into these in turn
    private int turnAt = -1, shown = -1;            // the one on screen and its frame number (OUT goes on after IN)
    private final Map<String, Pic> stills = new HashMap<>();
    private final List<String> waiting;             // stills that are not on the graphics card yet
    private Pic white, disc, grain;
    private boolean ready, closed, told, inDone;
    private DrawContext last;

    /** A film that is ready to play, already reading its first frames, or null when its files are missing or broken. */
    static FilmPlayer open(String key, boolean reduced) {
        FilmSpec spec = null;
        String why = "film.json cannot be used";
        try { spec = FilmSpec.parse(new String(FilmFrames.read(FilmFrames.path(key, "film.json")), StandardCharsets.UTF_8)); }
        catch (java.io.IOException e) { why = e.getMessage(); }
        if (spec == null) {
            LOG.warn("Loading screen film '{}' not used, the classic one plays: {}", key, why);
            return null;
        }
        return new FilmPlayer(key, spec, reduced);
    }

    private FilmPlayer(String key, FilmSpec spec, boolean reduced) {
        this.key = key;
        this.spec = spec;
        clock = new FilmClock(spec, reduced);
        light = new FilmLight(spec);
        // the accent of this moment for the whole film: pictures and lights must stay the same colour (also with the RGB wave)
        Kx.Look look = Kx.look();
        FilmFrames.Accent accent = new FilmFrames.Accent(Kx.hue(), look.sat(), look.bright());
        layerTint = new int[spec.layers.size()];
        LinkedHashSet<String> files = new LinkedHashSet<>();
        for (int i = 0; i < layerTint.length; i++) {
            FilmSpec.Layer l = spec.layers.get(i);
            layerTint[i] = tint(l.tint(), accent);
            files.add(l.file());
            if (l.order() == null) continue;
            int[] size = new int[2];
            byte[] grey = FilmFrames.grey(key, l.order(), size);
            if (grey != null) light.order(i, size[0], size[1], grey);
        }
        dotTint = new int[light.dotTint.length];
        for (int i = 0; i < dotTint.length; i++) dotTint[i] = tint(light.dotTint[i], accent);
        lineTint = tint(0xC4B5FD, accent);
        if (dotTint.length > 0 && FilmFrames.class.getResource(FilmFrames.path(key, "dot.png")) != null) files.add("dot.png");
        waiting = new ArrayList<>(files);
        frames = new FilmFrames(key, reduced ? 0 : spec.in, reduced ? 0 : spec.out, waiting, accent);
        frames.start();
    }

    private static int tint(int rgb, FilmFrames.Accent a) {
        return a.none() ? rgb : Kx.accentMap(0xFF000000 | rgb, a.hue(), a.sat(), a.bright()) & 0xFFFFFF;
    }

    FilmClock clock() { return clock; }

    /** Frees everything: the reader's memory now, the pictures on the graphics card once this frame is drawn. */
    void close() {
        if (closed) return;
        closed = true;
        last = null;
        frames.close();
        List<Pic> all = new ArrayList<>(stills.values());
        for (Pic p : turn) if (p != null) all.add(p);
        for (Pic p : new Pic[] {white, disc, grain}) if (p != null) all.add(p);
        stills.clear();
        Arrays.fill(turn, null);
        white = disc = grain = null;
        if (!all.isEmpty()) later(() -> all.forEach(Pic::destroy));
    }

    /** After the current frame, when the graphics card is done with it. */
    private static void later(Runnable r) { MinecraftClient.getInstance().send(() -> RenderSystem.queueFencedTask(r)); }

    // ------------------------------------------------------------------ frame

    private float winW, winH, picX, picY, picW, picH;       // physical pixels: the window, and the 16:9 picture that covers it

    /** Draws a frame over the whole window. False = this film cannot be shown (nothing of it is on screen in this frame). */
    boolean draw(DrawContext ctx, float seconds, float loading, boolean nowReady) {
        if (closed) return false;
        if (frames.baseBroken()) {
            LOG.warn("Loading screen film '{}' stopped, the classic one plays: {}", key, frames.problem());
            return false;
        }
        boolean again = ctx == last && seconds < .002f;     // two screens draw the intro in one frame: the same picture once more
        last = ctx;
        ready |= nowReady;                                  // one slow frame later on does not take it back
        if (!again) {
            uploadStill();
            clock.tick(seconds, loading, ready, frames.newest(clock.wantsOut()), waiting.isEmpty());
            if (clock.done()) return true;
            if (clock.wantsOut() && !inDone) {              // IN is over, also when it was given up: make room for the first OUT frames
                inDone = true;
                FilmFrames.Pic p = spec.in > 0 ? frames.take(spec.in - 1) : null;
                if (p != null) p.free();
            }
            uploadFrame();
            if (!told && frames.problem() != null) {
                told = true;
                LOG.warn("Loading screen film '{}': a picture is missing: {}", key, frames.problem());
            }
        }

        var win = MinecraftClient.getInstance().getWindow();
        begin(ctx, win.getFramebufferWidth(), win.getFramebufferHeight(), Math.max(1, win.getScaleFactor()));
        float unit = Math.max(winW / 16, winH / 9) * clock.grow();
        picW = unit * 16;
        picH = unit * 9;
        picX = (winW - picW) / 2;
        picY = (winH - picH) / 2;

        float keep = 1 - clock.fade(), over = 0;
        Pic top = null;                                     // the film's frame, over the stills or alone
        if (turnAt >= 0) {
            boolean outFrame = shown >= spec.in;
            over = clock.outAlpha() > 0 && outFrame ? clock.outAlpha() : clock.inAlpha() > 0 && !outFrame ? clock.inAlpha() : 0;
            if (over > 0) top = turn[turnAt];
        }
        // two pictures over each other fade like one: the lower one is weaker by what the upper one covers
        float under = over >= 1 ? 0 : keep * (1 - over) / Math.max(.001f, 1 - keep * over);
        float loop = stills.containsKey(spec.layers.get(0).file()) ? clock.loopAlpha() : 0;
        if (under > 0 && loop < 1) fill(0, 0, winW, winH, GROUND, under);
        if (under > 0 && loop > 0) loop(loop * under);
        if (top != null) {
            quad(picX, picY, picX + picW, picY + picH, 0, 0, 1, 1, alpha(0xFFFFFF, over * keep));
            submit(top.setup, RenderPipelines.GUI_TEXTURED);
        }
        grain(keep);
        line(clock.lineAlpha() * keep);
        if (spec.word) word(ctx, wordAlpha() * keep);
        return true;
    }

    private void loop(float strength) {
        light.frame(clock);
        for (int i = 0; i < layerTint.length; i++) {
            FilmSpec.Layer l = spec.layers.get(i);
            Pic p = stills.get(l.file());
            if (p == null || !light.place(i)) continue;
            boolean base = l.role() == FilmSpec.Role.BASE;
            // the fine grid only where neighbours differ: the front of the progress, ripples
            int step = l.role() == FilmSpec.Role.PROG && clock.progress() < 1 || !spec.warps.isEmpty() && clock.wake() > 0 ? 1 : 6;
            for (int y = 0; y < FilmLight.ROWS; y += step) {
                float y0 = picY + picH * light.cornerY(i, y), y1 = picY + picH * light.cornerY(i, y + step);
                if (y1 < 0 || y0 > winH) continue;
                for (int x = 0; x < FilmLight.COLS; x += step) {
                    int a = y * (FilmLight.COLS + 1) + x, b = a + step * (FilmLight.COLS + 1), c = b + step, d = a + step;
                    if (light.strength[a] + light.strength[b] + light.strength[c] + light.strength[d] < .002f) continue;
                    float x0 = picX + picW * light.cornerX(i, x), x1 = picX + picW * light.cornerX(i, x + step);
                    if (x1 < 0 || x0 > winW) continue;
                    corner(x0, y0, a, i, base, strength);
                    corner(x0, y1, b, i, base, strength);
                    corner(x1, y1, c, i, base, strength);
                    corner(x1, y0, d, i, base, strength);
                }
            }
            submit(p.setup, base ? RenderPipelines.GUI_TEXTURED : RenderPipelines.MOJANG_LOGO);
        }
        Pic dot = stills.get("dot.png");
        if (dot == null) dot = disc();
        for (int i = 0; i < dotTint.length; i++) {
            float a = light.dotAlpha[i] * strength;
            if (a < .004f) continue;
            float x = picX + picW * light.dotX[i], y = picY + picH * light.dotY[i], r = picW * light.dotSize[i] / 2;
            quad(x - r, y - r, x + r, y + r, 0, 0, 1, 1, FilmLight.colour(dotTint[i], a));
        }
        submit(dot.setup, RenderPipelines.MOJANG_LOGO);
    }

    private void corner(float x, float y, int at, int layer, boolean base, float strength) {
        vertex(x, y, light.u[at], light.v[at], base ? alpha(0xFFFFFF, strength) : FilmLight.colour(layerTint[layer], light.strength[at] * strength));
    }

    /** Fine moving grain, 0 to 2 of 255: it breaks up the steps of dark, soft gradients. */
    private void grain(float keep) {
        if (grain == null) {
            ByteBuffer b = MemoryUtil.memAlloc(GRAIN * GRAIN * 4);
            try {
                Random r = new Random(5);
                for (int i = 0; i < GRAIN * GRAIN; i++) {
                    byte v = (byte) (r.nextInt(2) + r.nextInt(2));
                    b.put(i * 4, v).put(i * 4 + 1, v).put(i * 4 + 2, v).put(i * 4 + 3, (byte) 255);
                }
                grain = new Pic(GRAIN, GRAIN, FilterMode.NEAREST);
                grain.write(b);
            } finally { MemoryUtil.memFree(b); }
        }
        long t = System.nanoTime() / 40_000_000L;           // another place 25 times a second
        int ox = (int) (t * 97 % GRAIN), oy = (int) (t * 57 % GRAIN);
        for (int y = -oy; y < winH; y += GRAIN) for (int x = -ox; x < winW; x += GRAIN) quad(x, y, x + GRAIN, y + GRAIN, 0, 0, 1, 1, alpha(0xFFFFFF, keep));
        submit(grain.setup, RenderPipelines.MOJANG_LOGO);
    }

    /** How far the loading is: the thin line, always inside the window (a very wide one cuts the picture's lower edge off). */
    private void line(float a) {
        if (a <= .004f || spec.lineW <= 0) return;
        float w = Math.min(picW * spec.lineW, winW * .8f), h = Math.max(2, Math.round(winH / 300f));
        float x = Math.round((winW - w) / 2), y = Math.round(Math.min(picY + picH * spec.lineY, winH * .95f) - h / 2);
        pill(x, y, w, h, alpha(0xFFFFFF, .16f * a));
        pill(x, y, Math.max(h, w * clock.progress()), h, alpha(lineTint, a));
        submit(disc().setup, RenderPipelines.GUI_TEXTURED);
    }

    private void pill(float x, float y, float w, float h, int colour) {
        float r = h / 2;
        quad(x, y, x + r, y + h, 0, 0, .5f, 1, colour);
        quad(x + r, y, x + w - r, y + h, .5f, 0, .5f, 1, colour);
        quad(x + w - r, y, x + w, y + h, .5f, 0, 1, 1, colour);
    }

    /** KROVEX / CLIENT comes up with the last pictures of IN. */
    private float wordAlpha() {
        if (clock.phase() != FilmClock.Phase.IN) return clock.inAlpha() > 0 ? 1 : Math.max(clock.loopAlpha(), clock.outAlpha());
        return FilmClock.smooth(1 - (spec.in - 1 - clock.inFrame()) / (spec.fps * .5f));
    }

    private void word(DrawContext ctx, float a) {
        if (a <= .004f) return;
        Kx.beginOverlay(ctx, 900f);
        try {
            Kx.pushAlpha(a);
            // the same words as in the drawn intro, 92 units high, middle at wordY and never below the window
            float unit = Kx.H / winH, y = Math.min((picY + picH * spec.wordY) * unit, Kx.H * .9f) - 46;
            KxBigText.drawCentered("KROVEX", Kx.W / 2 + 64 * .09f, y, 64, .18f, true, 0xFFFFFFFF);
            KxBigText.drawCentered("CLIENT", Kx.W / 2 + 20 * .35f, y + 72, 20, .7f, false, 0xFFC4B5FD);
            Kx.popAlpha();
        } finally { Kx.endOverlay(); }
    }

    // ------------------------------------------------------------------ pictures on the graphics card

    /** One still a frame. */
    private void uploadStill() {
        for (int i = 0; i < waiting.size(); i++) {
            String file = waiting.get(i);
            FilmFrames.Pic p = frames.still(file);
            if (p == null) continue;
            try {
                Pic t = new Pic(p.w, p.h, FilterMode.LINEAR);
                stills.put(file, t);
                t.write(p.pixels());
            } finally { p.free(); }
            waiting.remove(i);
            return;
        }
        if (frames.stillsDone()) waiting.removeIf(f -> !frames.has(f));         // one that cannot be read is left out
    }

    /** At most one frame of the film a frame of the game. */
    private void uploadFrame() {
        boolean out = clock.phase() == FilmClock.Phase.OUT;
        if (!out && clock.phase() != FilmClock.Phase.IN) return;
        int index = out ? spec.in + clock.outFrame() : clock.inFrame();
        if (index <= shown) return;
        FilmFrames.Pic p = frames.take(index);
        if (p == null) return;
        try {
            if (out && p.index < spec.in) return;
            int at = (turnAt + 1) % turn.length;
            Pic t = turn[at];
            if (t != null && (t.w != p.w || t.h != p.h)) {
                later(t::destroy);
                t = null;
            }
            if (t == null) turn[at] = t = new Pic(p.w, p.h, FilterMode.LINEAR);
            t.write(p.pixels());
            turnAt = at;
            shown = p.index;
        } finally { p.free(); }
    }

    /** A white disc with a soft edge pixel: the line's round ends, and the particles of a film without a dot.png. */
    private Pic disc() {
        if (disc != null) return disc;
        int n = 32;
        ByteBuffer b = MemoryUtil.memAlloc(n * n * 4);
        try {
            for (int y = 0; y < n; y++) for (int x = 0; x < n; x++) {
                double cover = Math.clamp((n / 2.0 - Math.hypot(x + .5 - n / 2.0, y + .5 - n / 2.0)) / 4, 0, 1);
                b.putInt((y * n + x) * 4, 0);
                for (int k = 0; k < 3; k++) b.put((y * n + x) * 4 + k, (byte) 255);
                b.put((y * n + x) * 4 + 3, (byte) Math.round(cover * 255));
            }
            disc = new Pic(n, n, FilterMode.LINEAR);
            disc.write(b);
        } finally { MemoryUtil.memFree(b); }
        return disc;
    }

    /** A picture on the graphics card that is written once (stills) or again and again (frames). */
    private static final class Pic {
        final int w, h;
        final GpuTexture tex;
        final GpuTextureView view;
        final TextureSetup setup;

        Pic(int w, int h, FilterMode filter) {
            this.w = w;
            this.h = h;
            var dev = RenderSystem.getDevice();
            tex = dev.createTexture(() -> "krovex_intro_film", GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING, TextureFormat.RGBA8, w, h, 1, 1);
            view = dev.createTextureView(tex);
            setup = TextureSetup.of(view, RenderSystem.getSamplerCache().get(filter));
        }

        void write(ByteBuffer rgba) {
            RenderSystem.getDevice().createCommandEncoder().writeToTexture(tex, rgba, NativeImage.Format.RGBA, 0, 0, 0, 0, w, h);
        }

        void destroy() {
            try { view.close(); } catch (RuntimeException ignored) { }
            try { tex.close(); } catch (RuntimeException ignored) { }
        }
    }

    // ------------------------------------------------------------------ quads

    private DrawContext ctx;
    private Matrix3x2f pose;
    private int guiScale;
    private float[] xyuv = new float[FilmLight.COLS * FilmLight.ROWS * 16];
    private int[] colour = new int[FilmLight.COLS * FilmLight.ROWS * 4];
    private int n;

    private void begin(DrawContext ctx, int w, int h, int scale) {
        this.ctx = ctx;
        winW = Math.max(1, w);
        winH = Math.max(1, h);
        guiScale = scale;
        pose = new Matrix3x2f().scale(1f / scale, 1f / scale);
        n = 0;
    }

    private static int alpha(int rgb, float a) { return Math.round(Math.clamp(a, 0f, 1f) * 255) << 24 | rgb & 0xFFFFFF; }

    private void fill(float x0, float y0, float x1, float y1, int argb, float a) {
        if (white == null) {
            ByteBuffer b = MemoryUtil.memAlloc(4);
            try {
                b.putInt(0, -1);
                white = new Pic(1, 1, FilterMode.NEAREST);
                white.write(b);
            } finally { MemoryUtil.memFree(b); }
        }
        quad(x0, y0, x1, y1, .5f, .5f, .5f, .5f, alpha(argb, a));
        submit(white.setup, RenderPipelines.GUI_TEXTURED);
    }

    private void quad(float x0, float y0, float x1, float y1, float u0, float v0, float u1, float v1, int c) {
        vertex(x0, y0, u0, v0, c);
        vertex(x0, y1, u0, v1, c);
        vertex(x1, y1, u1, v1, c);
        vertex(x1, y0, u1, v0, c);
    }

    private void vertex(float x, float y, float u, float v, int c) {
        if (n == colour.length) {
            colour = Arrays.copyOf(colour, n * 2);
            xyuv = Arrays.copyOf(xyuv, n * 8);
        }
        int i = n * 4;
        xyuv[i] = x;
        xyuv[i + 1] = y;
        xyuv[i + 2] = u;
        xyuv[i + 3] = v;
        colour[n++] = c;
    }

    /** Hands the collected quads over as one element. Its bounds are the true ones, or Minecraft could change the order. */
    private void submit(TextureSetup setup, RenderPipeline pipeline) {
        int count = n;
        n = 0;
        if (count == 0) return;
        float x0 = winW, y0 = winH, x1 = 0, y1 = 0;
        for (int i = 0; i < count; i++) {
            float x = xyuv[i * 4], y = xyuv[i * 4 + 1];
            if (x < x0) x0 = x;
            if (x > x1) x1 = x;
            if (y < y0) y0 = y;
            if (y > y1) y1 = y;
        }
        int bx = (int) Math.floor(Math.max(0, x0) / guiScale), by = (int) Math.floor(Math.max(0, y0) / guiScale);
        int bw = (int) Math.ceil(Math.min(winW, x1) / guiScale) - bx, bh = (int) Math.ceil(Math.min(winH, y1) / guiScale) - by;
        if (bw <= 0 || bh <= 0) return;                     // outside the window
        ctx.state.addSimpleElement(new Quads(pipeline, setup, pose, Arrays.copyOf(xyuv, count * 4), Arrays.copyOf(colour, count), count,
                new ScreenRect(bx, by, bw, bh)));
    }

    /** Quads in window pixels, corners top left, bottom left, bottom right, top right. */
    private record Quads(RenderPipeline pipeline, TextureSetup textureSetup, Matrix3x2f pose, float[] v, int[] c, int n, ScreenRect bounds)
            implements SimpleGuiElementRenderState {
        @Override public void setupVertices(VertexConsumer vc) {
            for (int i = 0; i < n; i++) vc.vertex(pose, v[i * 4], v[i * 4 + 1]).texture(v[i * 4 + 2], v[i * 4 + 3]).color(c[i]);
        }
        @Override public ScreenRect scissorArea() { return null; }
    }
}
