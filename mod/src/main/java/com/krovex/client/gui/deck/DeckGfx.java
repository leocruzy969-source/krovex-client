package com.krovex.client.gui.deck;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.textures.TextureFormat;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.GpuSampler;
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
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

/**
 * Drawing core of the new Krovex menu (design/deck/PROMPT.md, sections 2, 3.4-3.6, 9.4, 11).
 * Every coordinate is in DESIGN px of the fixed 1280 x 800 frame; this class maps them to physical framebuffer pixels
 * (s = min(W / 1280, H / 800), centred), snaps axis-aligned shapes to whole physical pixels, and draws CPU-rasterised
 * pictures as textured quads on the standard GUI pipeline (no custom shaders).
 *
 * CONTRACT FILE: the public signatures below are fixed (other classes are written against them in parallel).
 * Bodies are filled in by the gfx agent; more public methods may be added, none removed or changed.
 *
 * How it draws: every picture is a premultiplied-alpha texture (one per key + physical size, cached, freed after 240
 * unused frames) emitted as a custom {@link SimpleGuiElementRenderState} on {@code GUI_TEXTURED_PREMULTIPLIED_ALPHA}
 * with float vertex positions in physical px (pose = scale 1 / guiScale) and a premultiplied per-vertex colour. The
 * element reports exact GUI-unit bounds, so vanilla's layering keeps draw order, and it takes the current scissor.
 * Single-colour shapes (rings, masks, shadows, glows, icons, solid boxes) are WHITE masks tinted at draw time, so
 * animated colour / alpha never creates new textures.
 *
 * Offsets ({@link #pushOffset}) move pictures, rects, clips and tilt centres alike; {@link DeckHits} applies the same
 * offset to its rects, so callers pass the same numbers they draw with.
 */
public final class DeckGfx {
    private DeckGfx() {}

    /** Pixel source of a cached picture: ARGB (not premultiplied) for every pixel of a w x h physical-pixel canvas. */
    public interface Pixels { int[] make(int w, int h); }

    /** A CSS-like linear gradient: angle in CSS degrees (180 = top to bottom), ARGB colours, stops 0..1. */
    public record Grad(double angle, int[] colors, double[] stops) {
        public static Grad solid(int argb) { return new Grad(180, new int[] {argb, argb}, new double[] {0, 1}); }
        public static Grad of(double angle, int... colors) {
            double[] st = new double[colors.length];
            for (int i = 0; i < st.length; i++) st[i] = colors.length == 1 ? 0 : (double) i / (colors.length - 1);
            return new Grad(angle, colors, st);
        }
        public static Grad stops(double angle, int[] colors, double[] stops) { return new Grad(angle, colors, stops); }
    }

    /** Which corners of a box are square (radius 0). */
    public enum Square { NONE, LEFT, TOP }

    // ------------------------------------------------------------------ frame state

    private static DrawContext ctx;
    private static int depth;
    private static long frame;
    private static long lastNanos;
    private static float dt;
    private static long now;
    private static int W = 1280, H = 800;
    private static int guiScale = 1;
    private static float s = 1, ox, oy, mx, my;
    private static Matrix3x2f pose = new Matrix3x2f();
    private static int poseScale = -1;

    // ------------------------------------------------------------------ frame

    /** Starts a frame: reads the framebuffer size, works out s / ox / oy, escapes the GUI scale. rawMouse = GUI coords (double). */
    public static void begin(DrawContext ctx, double guiMouseX, double guiMouseY) {
        MinecraftClient mc = MinecraftClient.getInstance();
        var win = mc.getWindow();
        if (ctx != DeckGfx.ctx || depth == 0 && frame == 0) newFrame();
        DeckGfx.ctx = ctx;
        W = Math.max(1, win.getFramebufferWidth());
        H = Math.max(1, win.getFramebufferHeight());
        guiScale = Math.max(1, win.getScaleFactor());
        computeFrame(W, H);
        double px, py;
        if (mc.mouse != null && win.getWidth() > 0 && win.getHeight() > 0) {
            px = mc.mouse.getX() * W / win.getWidth();
            py = mc.mouse.getY() * H / win.getHeight();
        } else {
            px = guiMouseX * guiScale;
            py = guiMouseY * guiScale;
        }
        mx = (float) ((px - ox) / s);
        my = (float) ((py - oy) / s);
        if (poseScale != guiScale) {
            pose = new Matrix3x2f().scale(1f / guiScale, 1f / guiScale);
            poseScale = guiScale;
        }
        var m = ctx.getMatrices();
        m.pushMatrix();
        m.identity();
        m.scale(1f / guiScale, 1f / guiScale);
        depth++;
    }

    public static void end() {
        if (depth <= 0 || ctx == null) return;
        depth--;
        ctx.getMatrices().popMatrix();
    }

    /** s / ox / oy for a framebuffer of w x h (pure maths, used by begin and by tests). */
    static void computeFrame(int w, int h) {
        W = w;
        H = h;
        float fw = 1280 + extraLeft;
        s = Math.min(w / fw, h / 800f);
        // the widened frame (extraLeft .. 1280) is centred; design x 0 stays the left edge of the classic 1280 frame
        ox = (w - fw * s) / 2f + extraLeft * s;
        oy = (h - 800 * s) / 2f;
    }

    private static float extraLeft;

    /**
     * Widens the design frame on the LEFT by {@code designPx} (default 0): the frame becomes (1280 + extra) x 800,
     * centred, with the extra strip at negative design x. Every existing coordinate keeps its meaning. Takes effect at
     * the next {@link #begin} (set it before the frame starts); 0 gives exactly the classic frame.
     */
    public static void setFrameExtraLeft(float designPx) {
        extraLeft = designPx > 0 ? designPx : 0;
    }

    /** The current extra frame width on the left (design px). */
    public static float frameExtraLeft() { return extraLeft; }

    private static void newFrame() {
        frame++;
        long n = System.nanoTime();
        dt = lastNanos == 0 ? 16.7f : Math.min(100f, (n - lastNanos) / 1_000_000f);
        lastNanos = n;
        now = System.currentTimeMillis();
        depth = 0;          // a frame that threw half-way must not leak its nesting into this one
        alphaTop = 0; alpha = 1;
        offTop = 0; offX = 0; offY = 0;
        tiltOn = false;
        clipDepth = 0;
        Cache.maintain();
    }

    /** Physical px per design px. */
    public static float s() { return s; }
    /** Mouse in design px (from the raw cursor position scaled to the framebuffer). */
    public static float mouseX() { if (depth == 0) liveMouse(); return mx; }
    public static float mouseY() { if (depth == 0) liveMouse(); return my; }
    /** The whole window as a design rect {x, y, w, h} (x = -ox/s, y = -oy/s, w = W/s, h = H/s). */
    public static float[] window() { return new float[] {-ox / s, -oy / s, W / s, H / s}; }
    /** Milliseconds since the last frame, capped at 100. */
    public static float dtMs() { return dt; }
    /** Wall clock of this frame in ms. */
    public static long nowMs() { return now == 0 ? System.currentTimeMillis() : now; }

    /** Counter of frames (a new DrawContext = a new frame); used so per-frame work runs once. */
    public static long frame() { return frame; }
    /** True between {@link #begin} and the matching {@link #end}. */
    public static boolean inFrame() { return depth > 0; }
    /** The DrawContext of the current (or last) frame, or null. */
    public static DrawContext ctx() { return ctx; }
    /** Physical framebuffer size and the GUI scale of the current frame. */
    public static int physW() { return W; }
    public static int physH() { return H; }
    public static int guiScale() { return guiScale; }
    /** Design x / y (with the current offset) to physical px, unsnapped. */
    public static float physX(float x) { return ox + (x + offX) * s; }
    public static float physY(float y) { return oy + (y + offY) * s; }
    /** Current multiplied alpha and offset. */
    public static float alpha() { return alpha; }
    public static float offsetX() { return offX; }
    public static float offsetY() { return offY; }

    private static void liveMouse() {
        MinecraftClient mc = MinecraftClient.getInstance();
        var win = mc.getWindow();
        if (mc.mouse == null || win.getWidth() <= 0 || win.getHeight() <= 0) return;
        int w = Math.max(1, win.getFramebufferWidth()), h = Math.max(1, win.getFramebufferHeight());
        if (w != W || h != H) { W = w; H = h; computeFrame(w, h); }
        mx = (float) ((mc.mouse.getX() * W / win.getWidth() - ox) / s);
        my = (float) ((mc.mouse.getY() * H / win.getHeight() - oy) / s);
    }

    // ------------------------------------------------------------------ state stacks

    private static final float[] alphaStack = new float[64];
    private static int alphaTop;
    private static float alpha = 1;
    private static final float[] offStack = new float[128];
    private static int offTop;
    private static float offX, offY;
    private static int clipDepth;

    /** Multiplies the alpha of everything drawn until {@link #popAlpha()}. */
    public static void pushAlpha(float a) {
        if (alphaTop < alphaStack.length) alphaStack[alphaTop++] = alpha;
        alpha *= Math.max(0f, Math.min(1f, a));
    }
    public static void popAlpha() {
        alpha = alphaTop > 0 ? alphaStack[--alphaTop] : 1f;
    }
    /** Moves everything drawn until {@link #popOffset()} by (dx, dy) design px (the "rise"). */
    public static void pushOffset(float dx, float dy) {
        if (offTop + 2 <= offStack.length) { offStack[offTop++] = offX; offStack[offTop++] = offY; }
        offX += dx; offY += dy;
    }
    public static void popOffset() {
        if (offTop >= 2) { offY = offStack[--offTop]; offX = offStack[--offTop]; } else { offX = 0; offY = 0; }
    }
    /** Scissor in design px, rounded outward to whole GUI units; nests. */
    public static void clip(float x, float y, float w, float h) {
        if (ctx == null) return;
        float px0 = physX(x), py0 = physY(y), px1 = physX(x + w), py1 = physY(y + h);
        int g = guiScale;
        int gx0 = (int) Math.floor(px0 / g), gy0 = (int) Math.floor(py0 / g);
        int gx1 = (int) Math.ceil(px1 / g), gy1 = (int) Math.ceil(py1 / g);
        ctx.scissorStack.push(new ScreenRect(gx0, gy0, Math.max(0, gx1 - gx0), Math.max(0, gy1 - gy0)));
        clipDepth++;
    }
    public static void unclip() {
        if (ctx == null || clipDepth <= 0) return;
        clipDepth--;
        ctx.scissorStack.pop();
    }

    // ------------------------------------------------------------------ tilt

    private static boolean tiltOn;
    private static float tcx, tcy, cosX, sinX, cosY, sinY;
    static final float PERSPECTIVE = 1400f;

    /**
     * CSS 3D tilt about (cx, cy): rotateY then rotateX (degrees) then perspective 1400 design px (PROMPT 9.4).
     * Until {@link #endTilt()} every picture / shape / text is drawn as a subdivided (at least 6 x 6) perspective quad.
     * Shadows drawn before beginTilt are not tilted.
     */
    public static void beginTilt(float cx, float cy, float rotXDeg, float rotYDeg) {
        if (Math.abs(rotXDeg) < 1e-4f && Math.abs(rotYDeg) < 1e-4f) { tiltOn = false; return; }
        tiltOn = true;
        tcx = physX(cx);
        tcy = physY(cy);
        double rx = Math.toRadians(rotXDeg), ry = Math.toRadians(rotYDeg);
        cosX = (float) Math.cos(rx); sinX = (float) Math.sin(rx);
        cosY = (float) Math.cos(ry); sinY = (float) Math.sin(ry);
    }
    public static void endTilt() { tiltOn = false; }

    /** The tilt of PROMPT 9.4 for a point relative to the centre, in design px: returns {x, y} relative to the centre. */
    static float[] tiltPoint(float lx, float ly, float cosX, float sinX, float cosY, float sinY) {
        float x1 = lx * cosY, z1 = -lx * sinY;
        float y2 = ly * cosX - z1 * sinX, z2 = ly * sinX + z1 * cosX;
        float k = PERSPECTIVE / (PERSPECTIVE - z2);
        return new float[] {x1 * k, y2 * k};
    }

    // ------------------------------------------------------------------ texture cache

    /** One uploaded picture (premultiplied RGBA8). */
    static final class Tex {
        final GpuTexture tex;
        final GpuTextureView view;
        final int w, h;
        long used;
        TextureSetup lin, near;
        long usedAt;
        boolean slow;                                           // see again()
        Tex(GpuTexture tex, GpuTextureView view, int w, int h) { this.tex = tex; this.view = view; this.w = w; this.h = h; }
        TextureSetup setup(boolean nearest) {
            if (nearest) {
                if (near == null) near = TextureSetup.of(view, RenderSystem.getSamplerCache().get(FilterMode.NEAREST));
                return near;
            }
            if (lin == null) lin = TextureSetup.of(view, RenderSystem.getSamplerCache().get(FilterMode.LINEAR));
            return lin;
        }
        void destroy() {
            try { view.close(); } catch (RuntimeException ignored) {}
            try { tex.close(); } catch (RuntimeException ignored) {}
        }
    }

    /** Premultiplied pixel source (internal shapes produce premultiplied ARGB directly). */
    interface PixelsPM { int[] make(int w, int h); }

    static final class Cache {
        static final int MAX_ENTRIES = 6000;
        static final long MAX_PIXELS = 16_000_000L;             // 64 MB
        static final int UNUSED_FRAMES = 240;
        private static final LinkedHashMap<String, Tex> MAP = new LinkedHashMap<>(1024, .75f, true);
        private static final ArrayDeque<Object[]> DOOMED = new ArrayDeque<>();
        private static long pixels;
        private static int counter;
        private static Tex white;

        static void maintain() {
            while (!DOOMED.isEmpty() && frame - (long) DOOMED.peekFirst()[1] > 4) ((Tex) DOOMED.pollFirst()[0]).destroy();
            if (frame % 30 != 0) return;
            LobbyPics.sweep();
            for (Iterator<Map.Entry<String, Tex>> it = MAP.entrySet().iterator(); it.hasNext(); ) {
                Tex t = it.next().getValue();
                long frames = frame - t.used, time = lastNanos - t.usedAt;
                if (!t.slow && frames > UNUSED_FRAMES || frames > 60 && time > (t.slow ? 20_000_000_000L : 4_000_000_000L)) { doom(t); it.remove(); }
            }
        }

        /** {@link #maintain} may not run for a long time now, so they go by themselves: after this frame, when the graphics card is done with it. */
        static void release() {
            java.util.List<Tex> all = new java.util.ArrayList<>(MAP.values());
            for (Object[] d : DOOMED) all.add((Tex) d[0]);
            MAP.clear();
            DOOMED.clear();
            pixels = 0;
            MinecraftClient.getInstance().send(() -> RenderSystem.queueFencedTask(() -> all.forEach(Tex::destroy)));
        }

        private static void doom(Tex t) {
            pixels -= (long) t.w * t.h;
            DOOMED.add(new Object[] {t, frame});
        }

        static Tex white() {
            if (white == null) white = upload(1, 1, new int[] {0xFFFFFFFF});
            return white;
        }

        static Tex get(String key, int w, int h, PixelsPM maker) {
            String k = key + '@' + w + 'x' + h;
            Tex t = MAP.get(k);
            if (t == null) {
                int[] px;
                try {
                    px = maker.make(w, h);
                } catch (RuntimeException e) {
                    return null;
                }
                if (px == null || px.length < w * h) return null;
                t = upload(w, h, px);
                if (t == null) return null;
                MAP.put(k, t);
                pixels += (long) w * h;
                // cap: drop least recently used (destroyed a few frames later, so a draw already queued stays valid)
                Iterator<Map.Entry<String, Tex>> it = MAP.entrySet().iterator();
                while ((MAP.size() > MAX_ENTRIES || pixels > MAX_PIXELS) && it.hasNext()) {
                    Map.Entry<String, Tex> e = it.next();
                    if (e.getValue() == t || e.getValue().used >= frame - 1) break;      // the rest is on the screen
                    doom(e.getValue());
                    it.remove();
                }
            }
            t.used = frame;
            t.usedAt = lastNanos;
            return t;
        }

        static Tex upload(int w, int h, int[] pm) {
            ByteBuffer buf = MemoryUtil.memAlloc(w * h * 4);
            try {
                // bytes in memory must be R, G, B, A: a big-endian int view takes RGBA ints in that byte order
                var ib = buf.order(java.nio.ByteOrder.BIG_ENDIAN).asIntBuffer();
                int n = w * h;
                for (int i = 0; i < n; i++) {
                    int c = pm[i];
                    ib.put(i, (c << 8) | (c >>> 24));
                }
                return keep(w, h, buf);
            } catch (RuntimeException e) {
                return null;
            } finally {
                MemoryUtil.memFree(buf);
            }
        }
    }

    // ------------------------------------------------------------------ the render state

    /** Any number of textured quads with float positions (physical px) and premultiplied per-vertex colours. */
    static final class Quads implements SimpleGuiElementRenderState {
        private final RenderPipeline pipeline;
        private final TextureSetup setup;
        private final Matrix3x2f pose;
        private final float[] v;     // x, y, u, v per vertex
        private final int[] c;       // premultiplied ARGB per vertex
        private final int n;         // vertex count (multiple of 4, order TL, BL, BR, TR per quad)
        private final ScreenRect scissor, bounds;

        Quads(RenderPipeline pipeline, TextureSetup setup, Matrix3x2f pose, float[] v, int[] c, int n, ScreenRect scissor, ScreenRect bounds) {
            this.pipeline = pipeline; this.setup = setup; this.pose = pose; this.v = v; this.c = c; this.n = n;
            this.scissor = scissor; this.bounds = bounds;
        }

        @Override public void setupVertices(VertexConsumer vc) {
            for (int i = 0; i < n; i++) vc.vertex(pose, v[i * 4], v[i * 4 + 1]).texture(v[i * 4 + 2], v[i * 4 + 3]).color(c[i]);
        }
        @Override public RenderPipeline pipeline() { return pipeline; }
        @Override public TextureSetup textureSetup() { return setup; }
        @Override public ScreenRect scissorArea() { return scissor; }
        @Override public ScreenRect bounds() { return bounds; }
    }

    /** Collects quads (TL, BL, BR, TR) and submits them as one element. */
    private static final class Batch {
        float[] v = new float[64];
        int[] c = new int[16];
        int n;
        float minX, minY, maxX, maxY;
        void reset() { n = 0; minX = minY = Float.POSITIVE_INFINITY; maxX = maxY = Float.NEGATIVE_INFINITY; }
        void vert(float x, float y, float u, float vv, int col) {
            if (n * 4 + 4 > v.length) { v = java.util.Arrays.copyOf(v, v.length * 2); c = java.util.Arrays.copyOf(c, c.length * 2); }
            v[n * 4] = x; v[n * 4 + 1] = y; v[n * 4 + 2] = u; v[n * 4 + 3] = vv; c[n] = col; n++;
            if (x < minX) minX = x; if (x > maxX) maxX = x;
            if (y < minY) minY = y; if (y > maxY) maxY = y;
        }
    }
    private static final Batch B = new Batch();

    private static void submit(Tex t, boolean nearest) {
        if (ctx == null || B.n == 0 || t == null) return;
        int g = guiScale;
        int bx0 = (int) Math.floor(B.minX / g), by0 = (int) Math.floor(B.minY / g);
        int bx1 = (int) Math.ceil(B.maxX / g), by1 = (int) Math.ceil(B.maxY / g);
        if (bx1 <= bx0) bx1 = bx0 + 1;
        if (by1 <= by0) by1 = by0 + 1;
        ScreenRect bounds = new ScreenRect(bx0, by0, bx1 - bx0, by1 - by0);
        ScreenRect sc = ctx.scissorStack.peekLast();
        if (sc != null) {
            bounds = sc.intersection(bounds);
            if (bounds == null) return;
        }
        float[] v = java.util.Arrays.copyOf(B.v, B.n * 4);
        int[] c = java.util.Arrays.copyOf(B.c, B.n);
        ctx.state.addSimpleElement(new Quads(RenderPipelines.GUI_TEXTURED_PREMULTIPLIED_ALPHA, t.setup(nearest), pose, v, c, B.n, sc, bounds));
    }

    /** ARGB (straight) times the alpha stack, premultiplied for the premultiplied pipeline. */
    static int pmColour(int argb, float extraAlpha) {
        float a = ((argb >>> 24) / 255f) * extraAlpha;
        if (a <= 0) return 0;
        if (a > 1) a = 1;
        int r = Math.round((argb >> 16 & 255) * a), gg = Math.round((argb >> 8 & 255) * a), b = Math.round((argb & 255) * a);
        return Math.round(a * 255) << 24 | r << 16 | gg << 8 | b;
    }

    private static final float[] TP = new float[2];

    /** Applies the tilt (when on) to a physical point, result in TP. */
    private static void tilt(float x, float y) {
        if (!tiltOn) { TP[0] = x; TP[1] = y; return; }
        float lx = (x - tcx) / s, ly = (y - tcy) / s;
        float x1 = lx * cosY, z1 = -lx * sinY;
        float y2 = ly * cosX - z1 * sinX, z2 = ly * sinX + z1 * cosX;
        float k = PERSPECTIVE / (PERSPECTIVE - z2);
        TP[0] = tcx + x1 * k * s;
        TP[1] = tcy + y2 * k * s;
    }

    /**
     * Emits a general quad: corners p (TL, TR, BR, BL as x,y pairs, physical px), uv rectangle (u0, v0) - (u1, v1),
     * corner colours c (TL, TR, BR, BL, premultiplied). Bilinearly subdivided n x n (n >= 6 under tilt).
     */
    private static void quad(float[] p, float u0, float v0, float u1, float v1, int[] col, int n) {
        if (tiltOn && n < 6) n = 6;
        if (n <= 1) {
            vtx(p[0], p[1], u0, v0, col[0]);
            vtx(p[6], p[7], u0, v1, col[3]);
            vtx(p[4], p[5], u1, v1, col[2]);
            vtx(p[2], p[3], u1, v0, col[1]);
            return;
        }
        boolean sameCol = col[0] == col[1] && col[1] == col[2] && col[2] == col[3];
        for (int j = 0; j < n; j++) {
            float b0 = (float) j / n, b1 = (float) (j + 1) / n;
            for (int i = 0; i < n; i++) {
                float a0 = (float) i / n, a1 = (float) (i + 1) / n;
                gv(p, a0, b0, u0, v0, u1, v1, col, sameCol);
                gv(p, a0, b1, u0, v0, u1, v1, col, sameCol);
                gv(p, a1, b1, u0, v0, u1, v1, col, sameCol);
                gv(p, a1, b0, u0, v0, u1, v1, col, sameCol);
            }
        }
    }

    private static void gv(float[] p, float a, float b, float u0, float v0, float u1, float v1, int[] col, boolean sameCol) {
        float tx = p[0] + (p[2] - p[0]) * a, ty = p[1] + (p[3] - p[1]) * a;
        float bx = p[6] + (p[4] - p[6]) * a, by = p[7] + (p[5] - p[7]) * a;
        float x = tx + (bx - tx) * b, y = ty + (by - ty) * b;
        int cc = sameCol ? col[0] : bilerp(col[0], col[1], col[2], col[3], a, b);
        vtx(x, y, u0 + (u1 - u0) * a, v0 + (v1 - v0) * b, cc);
    }

    private static void vtx(float x, float y, float u, float v, int col) {
        tilt(x, y);
        B.vert(TP[0], TP[1], u, v, col);
    }

    static int bilerp(int tl, int tr, int br, int bl, float a, float b) {
        int out = 0;
        for (int sh = 24; sh >= 0; sh -= 8) {
            float t = (tl >>> sh & 255) + ((tr >>> sh & 255) - (tl >>> sh & 255)) * a;
            float bo = (bl >>> sh & 255) + ((br >>> sh & 255) - (bl >>> sh & 255)) * a;
            out |= Math.min(255, Math.max(0, Math.round(t + (bo - t) * b))) << sh;
        }
        return out;
    }

    private static final float[] P8 = new float[8];
    private static final int[] C4 = new int[4];

    /** Axis-aligned physical rect with one colour. */
    private static void drawRect(Tex t, boolean nearest, float x0, float y0, float x1, float y1, float u0, float v0, float u1, float v1, int pm, int n) {
        if (pm == 0 || x1 <= x0 || y1 <= y0) return;
        B.reset();
        P8[0] = x0; P8[1] = y0; P8[2] = x1; P8[3] = y0; P8[4] = x1; P8[5] = y1; P8[6] = x0; P8[7] = y1;
        C4[0] = C4[1] = C4[2] = C4[3] = pm;
        quad(P8, u0, v0, u1, v1, C4, n);
        submit(t, nearest);
    }

    private static int snapX(float x) { return Math.round(physX(x)); }
    private static int snapY(float y) { return Math.round(physY(y)); }

    // ------------------------------------------------------------------ pictures and shapes

    /**
     * Draws a cached CPU picture into the design rect (x, y, w, h): rasterised once per key at its rounded physical
     * size (max(1, round(w*s)) x max(1, round(h*s))), top-left snapped to a whole physical pixel, linear filtering
     * (nearest when {@code nearest}). {@code tint} multiplies it (ARGB). Respects the alpha / offset / clip / tilt state.
     * Text (DeckType) goes through this.
     */
    public static void image(String key, float x, float y, float w, float h, int tint, boolean nearest, Pixels maker) {
        if (w <= 0 || h <= 0) return;
        int pm = pmColour(tint, alpha);
        if (pm == 0) return;
        int pw = Math.max(1, Math.round(w * s)), ph = Math.max(1, Math.round(h * s));
        Tex t = Cache.get("i|" + key, pw, ph, (ww, hh) -> premultiply(maker.make(ww, hh)));
        if (t == null) return;
        int x0 = snapX(x), y0 = snapY(y);
        drawRect(t, nearest, x0, y0, x0 + pw, y0 + ph, 0, 0, 1, 1, pm, 1);
    }

    /**
     * Draws the picture called {@code key} once more if the graphics card still has it, so its owner need not keep the pixels:
     * the one made for this size, or with {@code pw} > 0 the one of pw x ph px, stretched. Such a picture stays there twenty
     * seconds after it was drawn last. False = it is gone, and nothing was drawn.
     */
    static boolean again(String key, float x, float y, float w, float h, int pw, int ph) {
        if (w <= 0 || h <= 0) return false;
        int sw = Math.max(1, Math.round(w * s)), sh = Math.max(1, Math.round(h * s));
        Tex t = Cache.MAP.get("i|" + key + '@' + (pw > 0 ? pw : sw) + 'x' + (pw > 0 ? ph : sh));
        if (t == null) return false;
        t.used = frame;
        t.usedAt = lastNanos;
        t.slow = true;
        int x0 = snapX(x), y0 = snapY(y), pm = pmColour(0xFFFFFFFF, alpha);
        if (pm != 0) drawRect(t, false, x0, y0, x0 + sw, y0 + sh, 0, 0, 1, 1, pm, 1);
        return true;
    }

    /** Whether {@link #imageQuads} still has this picture. */
    static boolean has(String key, int texW, int texH) { return Cache.MAP.containsKey("q|" + key + '@' + texW + 'x' + texH); }

    /** Gives back every picture, when no menu is drawn for a while (a world was joined). The next menu makes its own again. */
    static void release() { Cache.release(); }

    /** Internal: a premultiplied picture at the snapped physical size of (x, y, w, h). */
    private static void imagePM(String key, float x, float y, float w, float h, int pmTint, PixelsPM maker) {
        if (w <= 0 || h <= 0 || pmTint == 0) return;
        int pw = Math.max(1, Math.round(w * s)), ph = Math.max(1, Math.round(h * s));
        Tex t = Cache.get(key, pw, ph, maker);
        if (t == null) return;
        int x0 = snapX(x), y0 = snapY(y);
        drawRect(t, false, x0, y0, x0 + pw, y0 + ph, 0, 0, 1, 1, pmTint, 1);
    }

    /** Uploads premultiplied R, G, B, A bytes (a direct buffer) as a picture that its owner keeps and frees ({@code destroy}) itself. Render thread. */
    static Tex keep(int w, int h, ByteBuffer rgba) {
        var dev = RenderSystem.getDevice();
        int id = Cache.counter++;
        GpuTexture tex = dev.createTexture(() -> "krovex_deck_" + id, GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING,
                TextureFormat.RGBA8, w, h, 1, 1);
        GpuTextureView view = dev.createTextureView(tex);
        dev.createCommandEncoder().writeToTexture(tex, rgba, NativeImage.Format.RGBA, 0, 0, 0, 0, w, h);
        return new Tex(tex, view, w, h);
    }

    /** Done with such a picture. It goes some frames later: this frame may still have to draw it. */
    static void drop(Tex t) {
        if (t != null) Cache.DOOMED.add(new Object[] {t, frame});
    }

    /** Draws such a picture 1:1 with its top left corner at a window pixel; the frame's scale and offset do not count. */
    static void picture(Tex t, int px, int py, float opacity) {
        if (t == null) return;
        drawRect(t, false, px, py, px + t.w, py + t.h, 0, 0, 1, 1, pmColour(0xFFFFFFFF, alpha * opacity), 1);
    }

    static int[] premultiply(int[] argb) {
        if (argb == null) return null;
        int[] out = new int[argb.length];
        for (int i = 0; i < argb.length; i++) out[i] = R.pm(argb[i]);
        return out;
    }

    /** Plain rect, snapped; a 1 design px line is at least 1 physical px. */
    public static void rect(float x, float y, float w, float h, int argb) {
        if (w <= 0 || h <= 0) return;
        int pm = pmColour(argb, alpha);
        if (pm == 0) return;
        int[] r = snapRect(x, y, w, h);
        drawRect(Cache.white(), true, r[0], r[1], r[2], r[3], .5f, .5f, .5f, .5f, pm, 1);
    }

    private static int[] snapRect(float x, float y, float w, float h) {
        int x0 = snapX(x), y0 = snapY(y), x1 = snapX(x + w), y1 = snapY(y + h);
        if (x1 <= x0) x1 = x0 + 1;
        if (y1 <= y0) y1 = y0 + 1;
        return new int[] {x0, y0, x1, y1};
    }

    /** Rect with a vertical or horizontal 2-colour gradient (angle 180 or 90). */
    public static void rectGrad(float x, float y, float w, float h, Grad fill) {
        if (w <= 0 || h <= 0 || fill == null) return;
        double a = ((fill.angle() % 360) + 360) % 360;
        boolean vert = Math.abs(a - 180) < .01 || Math.abs(a) < .01;
        boolean horiz = Math.abs(a - 90) < .01 || Math.abs(a - 270) < .01;
        if (!vert && !horiz) { box(x, y, w, h, 0, Square.NONE, fill, 0, 0); return; }
        boolean reverse = Math.abs(a) < .01 || Math.abs(a - 270) < .01;
        int[] r = snapRect(x, y, w, h);
        int[] cols = fill.colors();
        double[] st = fill.stops();
        Tex white = Cache.white();
        B.reset();
        // one band per stop interval (plus flat ends), colours interpolated by the GPU in premultiplied space
        int n = cols.length;
        double prevT = 0;
        int prevC = cols[0];
        for (int i = 0; i <= n; i++) {
            double t = i < n ? Math.max(0, Math.min(1, st[i])) : 1;
            int c = i < n ? cols[i] : cols[n - 1];
            if (t > prevT) band(r, vert, reverse, prevT, t, prevC, c);
            prevT = Math.max(prevT, t);
            prevC = c;
        }
        submit(white, true);
    }

    private static void band(int[] r, boolean vert, boolean reverse, double t0, double t1, int c0, int c1) {
        int p0 = pmColour(c0, alpha), p1 = pmColour(c1, alpha);
        if (reverse) { double a = 1 - t1, b = 1 - t0; t0 = a; t1 = b; int tmp = p0; p0 = p1; p1 = tmp; }
        if (vert) {
            float ya = (float) (r[1] + (r[3] - r[1]) * t0), yb = (float) (r[1] + (r[3] - r[1]) * t1);
            P8[0] = r[0]; P8[1] = ya; P8[2] = r[2]; P8[3] = ya; P8[4] = r[2]; P8[5] = yb; P8[6] = r[0]; P8[7] = yb;
            C4[0] = p0; C4[1] = p0; C4[2] = p1; C4[3] = p1;
        } else {
            float xa = (float) (r[0] + (r[2] - r[0]) * t0), xb = (float) (r[0] + (r[2] - r[0]) * t1);
            P8[0] = xa; P8[1] = r[1]; P8[2] = xb; P8[3] = r[1]; P8[4] = xb; P8[5] = r[3]; P8[6] = xa; P8[7] = r[3];
            C4[0] = p0; C4[1] = p1; C4[2] = p1; C4[3] = p0;
        }
        quad(P8, .5f, .5f, .5f, .5f, C4, 1);
    }

    /**
     * Rounded box (PROMPT 11): signed-distance rounded rect, layers fill -> 1px inset top highlight -> 1px border ring
     * (border inside the box), premultiplied compositing. Pass 0 for no border / no inset. {@code fill} may be null.
     */
    public static void box(float x, float y, float w, float h, float radius, Square square, Grad fill, int border, int insetTop) {
        if (w <= 0 || h <= 0) return;
        if (square == null) square = Square.NONE;
        boolean noFill = fill == null || allTransparent(fill);
        if (noFill && (border >>> 24) == 0 && (insetTop >>> 24) == 0) return;
        final double rr = radius;
        final Square sq = square;
        final double bw = Math.max(1, s);
        // single-colour cases are white masks tinted at draw time (no colour in the key)
        if (!noFill && solid(fill) && (border >>> 24) == 0 && (insetTop >>> 24) == 0) {
            int c = fill.colors()[0];
            boxPM("bm|" + kr(rr) + sq + "|" + kr(s), x, y, w, h, rr, true, true, pmColour(c, alpha),
                    (pw, ph) -> R.boxMask(pw, ph, rr * s, sq, 0));
            return;
        }
        if (noFill && (insetTop >>> 24) == 0) {
            boxPM("br|" + kr(rr) + sq + "|" + kr(bw) + "|" + kr(s), x, y, w, h, rr, true, true, pmColour(border, alpha),
                    (pw, ph) -> R.ringMask(pw, ph, rr * s, sq, bw));
            return;
        }
        final Grad f = noFill ? null : fill;
        String key = "bx|" + kr(rr) + sq + "|" + (f == null ? "-" : gradKey(f)) + "|" + Integer.toHexString(border) + "|"
                + Integer.toHexString(insetTop) + "|" + kr(bw) + "|" + kr(s);
        boolean plain = noFill || solid(fill);
        boxPM(key, x, y, w, h, rr, plain || fill.angle() % 180 == 0, plain || fill.angle() % 180 == 90, pmColour(0xFFFFFFFF, alpha), (pw, ph) -> R.box(pw, ph, rr * s, sq, f, border, insetTop, bw));
    }

    /**
     * Like {@link #imagePM} for a rounded box whose columns ({@code wide}) or rows ({@code high}) between the corners are all the
     * same: the picture is only made with two of them, which are stretched. A big panel then takes some KB instead of some MB.
     */
    private static void boxPM(String key, float x, float y, float w, float h, double radius, boolean wide, boolean high, int pmTint, PixelsPM maker) {
        int pw = Math.max(1, Math.round(w * s)), ph = Math.max(1, Math.round(h * s));
        int edge = (int) (Math.ceil(Math.min(radius * s, Math.min(pw, ph) / 2.0)) + Math.ceil(Math.max(1, s))) + 2, small = 2 * edge + 2;
        wide &= pw > small + 8;
        high &= ph > small + 8;
        if (pmTint == 0 || tiltOn || !wide && !high) { imagePM(key, x, y, w, h, pmTint, maker); return; }
        int tw = wide ? small : pw, th = high ? small : ph, x0 = snapX(x), y0 = snapY(y);
        Tex t = Cache.get(key, tw, th, maker);
        if (t == null) return;
        int[] xs = wide ? new int[] {0, edge, pw - edge, pw} : new int[] {0, pw}, ys = high ? new int[] {0, edge, ph - edge, ph} : new int[] {0, ph};
        C4[0] = C4[1] = C4[2] = C4[3] = pmTint;
        B.reset();
        for (int j = 1; j < ys.length; j++) for (int i = 1; i < xs.length; i++) {
            boolean midX = wide && i == 2, midY = high && j == 2;                  // read between the two, where they are equal
            float u0 = midX ? .5f : i == 1 ? 0 : (tw - edge) / (float) tw, u1 = midX ? .5f : i == 1 && wide ? edge / (float) tw : 1;
            float v0 = midY ? .5f : j == 1 ? 0 : (th - edge) / (float) th, v1 = midY ? .5f : j == 1 && high ? edge / (float) th : 1;
            P8[0] = P8[6] = x0 + xs[i - 1]; P8[1] = P8[3] = y0 + ys[j - 1]; P8[2] = P8[4] = x0 + xs[i]; P8[5] = P8[7] = y0 + ys[j];
            quad(P8, u0, v0, u1, v1, C4, 1);
        }
        submit(t, false);
    }
    public static void box(float x, float y, float w, float h, float radius, Grad fill, int border, int insetTop) { box(x, y, w, h, radius, Square.NONE, fill, border, insetTop); }
    /** 1px ring only (hover ring, selected rings use {@link #box}). */
    public static void ring(float x, float y, float w, float h, float radius, int argb) {
        box(x, y, w, h, radius, Square.NONE, null, argb, 0);
    }

    private static boolean solid(Grad g) {
        int c0 = g.colors()[0];
        for (int c : g.colors()) if (c != c0) return false;
        return true;
    }
    private static boolean allTransparent(Grad g) {
        for (int c : g.colors()) if ((c >>> 24) != 0) return false;
        return true;
    }
    static String kr(double v) { return Long.toString(Math.round(v * 1000)); }
    static String gradKey(Grad g) {
        StringBuilder b = new StringBuilder().append(kr(g.angle()));
        for (int i = 0; i < g.colors().length; i++) b.append(',').append(Integer.toHexString(g.colors()[i])).append(':').append(kr(g.stops()[i]));
        return b.toString();
    }

    /** CSS box-shadow: offset, blur (sigma = blur / 2), following the rounded box. Colour includes the alpha. */
    public static void shadow(float x, float y, float w, float h, float radius, float dx, float dy, float blur, int argb) {
        if (w <= 0 || h <= 0) return;
        // a coloured glow (accent around a button) is fainter and wider than asked, so it reads as soft light; dark shadows
        // are drawn as asked. Same rule and numbers as Kx.shadow.
        if (Math.max(argb >> 16 & 255, Math.max(argb >> 8 & 255, argb & 255)) >= 0x60) {
            argb = Math.round((argb >>> 24) * .6f) << 24 | argb & 0xFFFFFF;
            blur *= 1.35f;
        }
        int pm = pmColour(argb, alpha);
        if (pm == 0) return;
        double sigmaP = Math.max(.01, blur / 2.0 * s);
        double padP = Math.ceil(3 * sigmaP + 1);
        int bwP = Math.max(1, Math.round(w * s)), bhP = Math.max(1, Math.round(h * s));
        double rP = Math.min(radius * s, Math.min(bwP, bhP) / 2.0);
        double div = Math.max(1, Math.min(3, sigmaP / 2));
        double cw = bwP + 2 * padP, ch = bhP + 2 * padP;
        int tw = Math.max(1, (int) Math.ceil(cw / div)), th = Math.max(1, (int) Math.ceil(ch / div));
        final double fdiv = div, fpad = padP, fr = rP, fs = sigmaP;
        final int fbw = bwP, fbh = bhP;
        Tex t = Cache.get("sh|" + bwP + "x" + bhP + "|" + kr(rP) + "|" + kr(sigmaP) + "|" + kr(div), tw, th,
                (ww, hh) -> R.shadow(ww, hh, fdiv, fpad, fbw, fbh, fr, fs));
        if (t == null) return;
        float x0 = (float) (physX(x + dx) - padP), y0 = (float) (physY(y + dy) - padP);
        drawRect(t, false, x0, y0, (float) (x0 + tw * div), (float) (y0 + th * div), 0, 0, 1, 1, pm, 1);
    }

    /** Round glow sprite (alpha stops 1 @0, .69 @.35, .19 @.70, 0 @1), full diameter, tinted. */
    public static void glow(float cx, float cy, float diameter, int argb) {
        if (diameter <= 0) return;
        int pm = pmColour(argb, alpha);
        if (pm == 0) return;
        // texture near the drawn size (no mipmaps: a big texture shrunk a lot would alias)
        float dp = diameter * s;
        int n = dp > 160 ? 256 : dp > 48 ? 128 : 32;
        Tex t = Cache.get("glow", n, n, R::glow);
        if (t == null) return;
        float r = diameter * s / 2, px = physX(cx), py = physY(cy);
        drawRect(t, false, px - r, py - r, px + r, py + r, 0, 0, 1, 1, pm, 1);
    }

    /** Elliptical radial gradient filling box (boxW x boxH centred at cx, cy), drawn clipped to the window. */
    public static void radial(float cx, float cy, float boxW, float boxH, int[] colors, double[] stops) {
        if (boxW <= 0 || boxH <= 0 || colors == null || colors.length == 0) return;
        int pmA = pmColour(0xFFFFFFFF, alpha);
        if (pmA == 0) return;
        // visible part of the box in physical px
        float bx0 = physX(cx - boxW / 2), by0 = physY(cy - boxH / 2), bx1 = physX(cx + boxW / 2), by1 = physY(cy + boxH / 2);
        float vx0 = Math.max(bx0, 0), vy0 = Math.max(by0, 0), vx1 = Math.min(bx1, W), vy1 = Math.min(by1, H);
        if (vx1 <= vx0 || vy1 <= vy0) return;
        double area = (double) (vx1 - vx0) * (vy1 - vy0);
        double f = Math.min(.5, Math.sqrt(1_000_000 / area));
        int tw = Math.max(2, (int) Math.ceil((vx1 - vx0) * f)), th = Math.max(2, (int) Math.ceil((vy1 - vy0) * f));
        // texture pixel centres map onto the visible rect; the gradient is evaluated in box-relative units
        final double ex = (bx1 - bx0) / 2.0, ey = (by1 - by0) / 2.0, ccx = (bx0 + bx1) / 2.0, ccy = (by0 + by1) / 2.0;
        final double fx0 = vx0, fy0 = vy0, fsx = (vx1 - vx0) / (double) tw, fsy = (vy1 - vy0) / (double) th;
        StringBuilder key = new StringBuilder("rad|");
        for (int i = 0; i < colors.length; i++) key.append(Integer.toHexString(colors[i])).append(':').append(kr(stops[i])).append(',');
        key.append(kr((fx0 - ccx) / ex)).append(',').append(kr((fy0 - ccy) / ey)).append(',')
                .append(kr((vx1 - ccx) / ex)).append(',').append(kr((vy1 - ccy) / ey));
        Tex t = Cache.get(key.toString(), tw, th, (ww, hh) -> R.radial(ww, hh, fx0, fy0, fsx, fsy, ccx, ccy, ex, ey, colors, stops));
        if (t == null) return;
        drawRect(t, false, vx0, vy0, vx1, vy1, 0, 0, 1, 1, pmA, 1);
    }

    /** Line from (x1, y1) with a length / angle and a 2-colour gradient along it (opening streaks). */
    public static void streak(float x1, float y1, float angleDeg, float length, float thickness, int fromArgb, int toArgb) {
        if (length <= 0 || thickness <= 0) return;
        int p0 = pmColour(fromArgb, alpha), p1 = pmColour(toArgb, alpha);
        if (p0 == 0 && p1 == 0) return;
        double tp = thickness * s;
        int th = (int) Math.ceil(tp) + 2;
        final double ftp = tp;
        Tex t = Cache.get("streak|" + kr(tp), 2, th, (ww, hh) -> R.streakProfile(ww, hh, ftp));
        if (t == null) return;
        double a = Math.toRadians(angleDeg);
        float dx = (float) Math.cos(a), dy = (float) Math.sin(a);
        float sx = physX(x1), sy = physY(y1);
        float ex = sx + dx * length * s, ey = sy + dy * length * s;
        float nx = -dy * th / 2f, ny = dx * th / 2f;
        // TL = start - n, TR = end - n, BR = end + n, BL = start + n
        P8[0] = sx - nx; P8[1] = sy - ny; P8[2] = ex - nx; P8[3] = ey - ny; P8[4] = ex + nx; P8[5] = ey + ny; P8[6] = sx + nx; P8[7] = sy + ny;
        C4[0] = p0; C4[1] = p1; C4[2] = p1; C4[3] = p0;
        B.reset();
        emitAnyWinding(P8, 0, 0, 1, 1, C4);
        submit(t, false);
    }

    /** Emits a quad in vanilla's winding whatever the given corner orientation (mirrored corners are re-ordered). */
    private static void emitAnyWinding(float[] p, float u0, float v0, float u1, float v1, int[] col) {
        // vanilla quad TL(0,0) -> BL(0,1) -> BR(1,1) has cross < 0 in y-down screen space
        float cross = (p[6] - p[0]) * (p[5] - p[1]) - (p[7] - p[1]) * (p[4] - p[0]);
        if (cross <= 0) { quad(p, u0, v0, u1, v1, col, 1); return; }
        // mirrored: swap left / right (TL <-> TR, BL <-> BR) and the u range
        float[] q = {p[2], p[3], p[0], p[1], p[6], p[7], p[4], p[5]};
        int[] c = {col[1], col[0], col[3], col[2]};
        quad(q, u1, v0, u0, v1, c, 1);
    }

    /** Stroked SVG path icon (24 x 24 viewBox, round caps and joins), top-left at (x, y), size x size, tinted. */
    public static void icon(String path, float x, float y, float size, float stroke, int argb) {
        if (path == null || size <= 0) return;
        int pm = pmColour(argb, alpha);
        if (pm == 0) return;
        final float st = stroke;
        imagePM("ic|" + path + "|" + kr(stroke), x, y, size, size, pm, (pw, ph) -> R.icon(pw, ph, path, st));
    }

    /** Filled SVG path icon (24 x 24 viewBox, shapes inside shapes are holes), top-left at (x, y), size x size, tinted. */
    public static void iconFilled(String path, float x, float y, float size, int argb) {
        image("icf|" + path, x, y, size, size, argb, false, (pw, ph) -> R.iconFilled(pw, ph, path));
    }

    /**
     * Per-vertex coloured layer inside a rounded box shape (card glare) or on its 1px border ring (edge light):
     * a cols x rows grid of quads over (x, y, w, h); {@code colour.at(vx, vy)} gives ARGB at each grid vertex
     * (design px relative to the box top-left), linearly interpolated, multiplied by the mask coverage.
     */
    public interface VertexColour { int at(float vx, float vy); }
    public static void meshFill(float x, float y, float w, float h, float radius, int cols, int rows, VertexColour colour) {
        if (w <= 0 || h <= 0) return;
        final double rr = radius;
        mesh("bm|" + kr(rr) + Square.NONE + "|" + kr(s), x, y, w, h, cols, rows, colour, (pw, ph) -> R.boxMask(pw, ph, rr * s, Square.NONE, 0));
    }
    public static void meshRing(float x, float y, float w, float h, float radius, int cols, int rows, VertexColour colour) {
        if (w <= 0 || h <= 0) return;
        final double rr = radius, bw = Math.max(1, s);
        mesh("br|" + kr(rr) + Square.NONE + "|" + kr(bw) + "|" + kr(s), x, y, w, h, cols, rows, colour, (pw, ph) -> R.ringMask(pw, ph, rr * s, Square.NONE, bw));
    }

    private static void mesh(String key, float x, float y, float w, float h, int cols, int rows, VertexColour colour, PixelsPM maker) {
        if (alpha <= 0 || colour == null) return;
        cols = Math.max(1, cols); rows = Math.max(1, rows);
        if (tiltOn) { cols = Math.max(6, cols); rows = Math.max(6, rows); }
        int pw = Math.max(1, Math.round(w * s)), ph = Math.max(1, Math.round(h * s));
        Tex t = Cache.get(key, pw, ph, maker);
        if (t == null) return;
        int x0 = snapX(x), y0 = snapY(y);
        int[] grid = new int[(cols + 1) * (rows + 1)];
        boolean any = false;
        for (int j = 0; j <= rows; j++) for (int i = 0; i <= cols; i++) {
            int c = pmColour(colour.at(w * i / cols, h * j / rows), alpha);
            grid[j * (cols + 1) + i] = c;
            any |= c != 0;
        }
        if (!any) return;
        B.reset();
        for (int j = 0; j < rows; j++) {
            float ya = y0 + (float) ph * j / rows, yb = y0 + (float) ph * (j + 1) / rows;
            float va = (float) j / rows, vb = (float) (j + 1) / rows;
            for (int i = 0; i < cols; i++) {
                int tl = grid[j * (cols + 1) + i], tr = grid[j * (cols + 1) + i + 1];
                int bl = grid[(j + 1) * (cols + 1) + i], br = grid[(j + 1) * (cols + 1) + i + 1];
                if ((tl | tr | bl | br) == 0) continue;
                float xa = x0 + (float) pw * i / cols, xb = x0 + (float) pw * (i + 1) / cols;
                float ua = (float) i / cols, ub = (float) (i + 1) / cols;
                vtx(xa, ya, ua, va, tl);
                vtx(xa, yb, ua, vb, bl);
                vtx(xb, yb, ub, vb, br);
                vtx(xb, ya, ub, va, tr);
            }
        }
        submit(t, false);
    }

    /** Transformed quad for the preview sword: the picture's 4 corners (design px, order TL, TR, BR, BL), nearest filtering. */
    public static void imageQuad(String key, int texW, int texH, float[] xy8, int tint, boolean nearest, Pixels maker) {
        if (xy8 == null || xy8.length < 8 || texW <= 0 || texH <= 0) return;
        int pm = pmColour(tint, alpha);
        if (pm == 0) return;
        Tex t = Cache.get("q|" + key, texW, texH, (ww, hh) -> premultiply(maker.make(ww, hh)));
        if (t == null) return;
        float[] p = new float[8];
        for (int i = 0; i < 4; i++) { p[i * 2] = physX(xy8[i * 2]); p[i * 2 + 1] = physY(xy8[i * 2 + 1]); }
        C4[0] = C4[1] = C4[2] = C4[3] = pm;
        B.reset();
        emitAnyWinding(p, 0, 0, 1, 1, C4);
        submit(t, nearest);
    }

    /**
     * Many quads cut out of one picture, drawn as one element in the given order (nearest filtering). {@code xyuv} = 4 corners
     * per quad in turn, each x, y (design px), u, v (0..1). Fully lit.
     */
    static void imageQuads(String key, int texW, int texH, float[] xyuv, int count, Pixels maker) {
        Tex t = Cache.get("q|" + key, texW, texH, (ww, hh) -> premultiply(maker.make(ww, hh)));
        int pm = pmColour(0xFFFFFFFF, alpha);
        if (t == null || pm == 0) return;
        B.reset();
        for (int q = 0; q < count; q++) {
            int o = q * 16;
            // the pipeline drops quads that wind the other way
            boolean turned = (xyuv[o + 4] - xyuv[o]) * (xyuv[o + 9] - xyuv[o + 1]) - (xyuv[o + 5] - xyuv[o + 1]) * (xyuv[o + 8] - xyuv[o]) > 0;
            for (int i = 0; i < 4; i++) {
                int k = o + (turned ? 3 - i : i) * 4;
                B.vert(physX(xyuv[k]), physY(xyuv[k + 1]), xyuv[k + 2], xyuv[k + 3], pm);
            }
        }
        submit(t, true);
    }

    // ------------------------------------------------------------------ rasterisers (plain Java, testable offline)

    /** Pure-Java rasterisers: every method returns PREMULTIPLIED ARGB pixels (pixel centre at x + .5, y + .5). */
    static final class R {
        private R() {}

        static int pm(int argb) {
            int a = argb >>> 24;
            if (a == 255) return argb;
            if (a == 0) return 0;
            int r = ((argb >> 16 & 255) * a + 127) / 255, g = ((argb >> 8 & 255) * a + 127) / 255, b = ((argb & 255) * a + 127) / 255;
            return a << 24 | r << 16 | g << 8 | b;
        }
        /** Straight ARGB back from premultiplied (for PNG tests). */
        static int unpm(int p) {
            int a = p >>> 24;
            if (a == 0) return 0;
            if (a == 255) return p;
            int r = Math.min(255, ((p >> 16 & 255) * 255 + a / 2) / a), g = Math.min(255, ((p >> 8 & 255) * 255 + a / 2) / a), b = Math.min(255, ((p & 255) * 255 + a / 2) / a);
            return a << 24 | r << 16 | g << 8 | b;
        }
        static double clamp01(double v) { return v < 0 ? 0 : v > 1 ? 1 : v; }
        static int pack(double a, double r, double g, double b) {
            return (int) Math.round(clamp01(a) * 255) << 24 | (int) Math.round(clamp01(r) * 255) << 16
                    | (int) Math.round(clamp01(g) * 255) << 8 | (int) Math.round(clamp01(b) * 255);
        }

        /** Signed distance to a w x h rounded rect, per-corner radii (negative inside). */
        static double sd(double x, double y, double w, double h, double rtl, double rtr, double rbr, double rbl) {
            double hw = w / 2, hh = h / 2;
            double r = x < hw ? (y < hh ? rtl : rbl) : (y < hh ? rtr : rbr);
            r = Math.min(r, Math.min(hw, hh));
            double qx = Math.abs(x - hw) - (hw - r), qy = Math.abs(y - hh) - (hh - r);
            return Math.hypot(Math.max(qx, 0), Math.max(qy, 0)) + Math.min(Math.max(qx, qy), 0) - r;
        }
        static double sd(double x, double y, double w, double h, double r, Square sq) {
            return switch (sq) {
                case LEFT -> sd(x, y, w, h, 0, r, r, 0);
                case TOP -> sd(x, y, w, h, 0, 0, r, r);
                default -> sd(x, y, w, h, r, r, r, r);
            };
        }

        interface Px { int at(int x, int y); }

        static int[] fill(int w, int h, Px f) {
            int[] out = new int[w * h];
            if ((long) w * h >= 60_000) {
                IntStream.range(0, h).parallel().forEach(y -> { for (int x = 0; x < w; x++) out[y * w + x] = f.at(x, y); });
            } else {
                for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) out[y * w + x] = f.at(x, y);
            }
            return out;
        }

        /** Premultiplied colour of a CSS linear gradient at (x, y) of a w x h box (interpolated in premultiplied alpha). */
        static void grad(Grad g, double x, double y, double w, double h, double[] out) {
            double rad = Math.toRadians(g.angle());
            double dx = Math.sin(rad), dy = -Math.cos(rad);
            double len = Math.abs(w * dx) + Math.abs(h * dy);
            double t = ((x - w / 2) * dx + (y - h / 2) * dy) / Math.max(1e-9, len) + .5;
            int[] c = g.colors();
            double[] st = g.stops();
            int i0, i1;
            double f;
            if (t <= st[0]) { i0 = i1 = 0; f = 0; }
            else if (t >= st[st.length - 1]) { i0 = i1 = c.length - 1; f = 0; }
            else {
                int i = 1;
                while (i < st.length - 1 && t > st[i]) i++;
                i0 = i - 1; i1 = i;
                f = (t - st[i0]) / Math.max(1e-9, st[i1] - st[i0]);
            }
            double a0 = (c[i0] >>> 24) / 255.0, a1 = (c[i1] >>> 24) / 255.0;
            out[0] = a0 + (a1 - a0) * f;
            for (int k = 0; k < 3; k++) {
                int sh = 16 - 8 * k;
                double p0 = (c[i0] >> sh & 255) / 255.0 * a0, p1 = (c[i1] >> sh & 255) / 255.0 * a1;
                out[k + 1] = p0 + (p1 - p0) * f;
            }
        }

        /** Rounded box: fill -> inset top line -> border ring, premultiplied, times the shape coverage. */
        static int[] box(int w, int h, double r, Square sq, Grad fill, int border, int insetTop, double bw) {
            double ia = (insetTop >>> 24) / 255.0, ba = (border >>> 24) / 255.0;
            double ir = (insetTop >> 16 & 255) / 255.0, ig = (insetTop >> 8 & 255) / 255.0, ib = (insetTop & 255) / 255.0;
            double br = (border >> 16 & 255) / 255.0, bg = (border >> 8 & 255) / 255.0, bb = (border & 255) / 255.0;
            return fill(w, h, (x, y) -> {
                double px = x + .5, py = y + .5;
                double d = sd(px, py, w, h, r, sq);
                double cover = clamp01(.5 - d);
                if (cover <= 0) return 0;
                double[] c = new double[4];
                if (fill != null) grad(fill, px, py, w, h, c);
                if (ia > 0) {
                    double ds = sd(px, py - bw, w, h, r, sq);
                    double k = ia * (1 - clamp01(.5 - ds));
                    if (k > 0) over(c, k, ir, ig, ib);
                }
                if (ba > 0) {
                    double k = ba * clamp01(d + bw + .5);
                    if (k > 0) over(c, k, br, bg, bb);
                }
                return pack(c[0] * cover, c[1] * cover, c[2] * cover, c[3] * cover);
            });
        }

        /** Source-over of a straight colour (alpha k) onto premultiplied c. */
        private static void over(double[] c, double k, double r, double g, double b) {
            double inv = 1 - k;
            c[0] = k + c[0] * inv;
            c[1] = r * k + c[1] * inv;
            c[2] = g * k + c[2] * inv;
            c[3] = b * k + c[3] * inv;
        }

        /** White coverage mask of the box (inset by {@code inset} px). */
        static int[] boxMask(int w, int h, double r, Square sq, double inset) {
            return fill(w, h, (x, y) -> {
                double a = clamp01(.5 - sd(x + .5, y + .5, w, h, r, sq) - inset);
                return pack(a, a, a, a);
            });
        }

        /** White mask of the 1px border ring inside the box. */
        static int[] ringMask(int w, int h, double r, Square sq, double bw) {
            return fill(w, h, (x, y) -> {
                double d = sd(x + .5, y + .5, w, h, r, sq);
                double a = clamp01(.5 - d) * clamp01(d + bw + .5);
                return pack(a, a, a, a);
            });
        }

        /** Gaussian shadow mask; canvas pixel = div physical px, box of bw x bh at (pad, pad). */
        static int[] shadow(int w, int h, double div, double pad, int bw, int bh, double r, double sigma) {
            double k = 1 / (sigma * Math.sqrt(2));
            return fill(w, h, (x, y) -> {
                double d = sd((x + .5) * div - pad, (y + .5) * div - pad, bw, bh, r, r, r, r);
                double a = .5 * erfc(d * k);
                return pack(a, a, a, a);
            });
        }

        static double erfc(double x) {
            double z = Math.abs(x), t = 1 / (1 + .5 * z);
            double r = t * Math.exp(-z * z - 1.26551223 + t * (1.00002368 + t * (.37409196 + t * (.09678418 + t * (-.18628806
                    + t * (.27886807 + t * (-1.13520398 + t * (1.48851587 + t * (-.82215223 + t * .17087277)))))))));
            return x >= 0 ? r : 2 - r;
        }

        static final double[] GLOW_T = {0, .35, .70, 1};
        static final double[] GLOW_A = {1, .69, .19, 0};

        static double glowAlpha(double d) {
            if (d >= 1) return 0;
            for (int i = 1; i < GLOW_T.length; i++) {
                if (d <= GLOW_T[i]) return GLOW_A[i - 1] + (GLOW_A[i] - GLOW_A[i - 1]) * (d - GLOW_T[i - 1]) / (GLOW_T[i] - GLOW_T[i - 1]);
            }
            return 0;
        }

        static int[] glow(int w, int h) {
            return fill(w, h, (x, y) -> {
                double d = Math.hypot((x + .5) / w * 2 - 1, (y + .5) / h * 2 - 1);
                double a = glowAlpha(d);
                return pack(a, a, a, a);
            });
        }

        /** Elliptical radial gradient sampled at texture pixel centres mapped to physical (x0 + (i+.5)*sx, ...). */
        static int[] radial(int w, int h, double x0, double y0, double sx, double sy, double cx, double cy, double ex, double ey,
                            int[] colors, double[] stops) {
            return fill(w, h, (x, y) -> {
                double px = x0 + (x + .5) * sx, py = y0 + (y + .5) * sy;
                double t = Math.hypot((px - cx) / ex, (py - cy) / ey);
                return gradPM(colors, stops, t);
            });
        }

        /** Premultiplied colour at t along colour stops. */
        static int gradPM(int[] c, double[] st, double t) {
            int i0, i1;
            double f;
            if (t <= st[0]) { i0 = i1 = 0; f = 0; }
            else if (t >= st[st.length - 1]) { i0 = i1 = c.length - 1; f = 0; }
            else {
                int i = 1;
                while (i < st.length - 1 && t > st[i]) i++;
                i0 = i - 1; i1 = i;
                f = (t - st[i0]) / Math.max(1e-9, st[i1] - st[i0]);
            }
            double a0 = (c[i0] >>> 24) / 255.0, a1 = (c[i1] >>> 24) / 255.0;
            double a = a0 + (a1 - a0) * f;
            double[] o = new double[3];
            for (int k = 0; k < 3; k++) {
                int sh = 16 - 8 * k;
                double p0 = (c[i0] >> sh & 255) / 255.0 * a0, p1 = (c[i1] >> sh & 255) / 255.0 * a1;
                o[k] = p0 + (p1 - p0) * f;
            }
            return pack(a, o[0], o[1], o[2]);
        }

        /** Cross-section of a line tp px thick centred in an h px tall strip (white mask). */
        static int[] streakProfile(int w, int h, double tp) {
            double c0 = h / 2.0 - tp / 2, c1 = h / 2.0 + tp / 2;
            return fill(w, h, (x, y) -> {
                double a = clamp01(Math.min(y + 1, c1) - Math.max(y, c0));
                return pack(a, a, a, a);
            });
        }

        // ---------------------------------------------------------- SVG path icons

        private static final Map<String, double[][]> PATHS = new java.util.concurrent.ConcurrentHashMap<>();

        /** White stroke mask of a 24 x 24 viewBox path at w x h px (stroke in viewBox units, round caps and joins). */
        static int[] icon(int w, int h, String path, double stroke) {
            double[][] segs = PATHS.computeIfAbsent(path, R::parse);
            double half = stroke / 2;
            double scale = w / 24.0;
            return fill(w, h, (x, y) -> {
                double ux = (x + .5) / w * 24, uy = (y + .5) / h * 24, best = 1e9;
                for (double[] sg : segs) {
                    double d = segDist(ux, uy, sg[0], sg[1], sg[2], sg[3]);
                    if (d < best) best = d;
                }
                double a = clamp01(.5 - (best - half) * scale);
                return pack(a, a, a, a);
            });
        }

        static int[] iconFilled(int w, int h, String path) {
            var shape = new java.awt.geom.Path2D.Double(java.awt.geom.Path2D.WIND_EVEN_ODD);
            double lx = Double.NaN, ly = 0;
            for (double[] sg : PATHS.computeIfAbsent(path, R::parse)) {
                if (sg[0] != lx || sg[1] != ly) shape.moveTo(sg[0], sg[1]);
                shape.lineTo(lx = sg[2], ly = sg[3]);
            }
            var img = new java.awt.image.BufferedImage(w, h, java.awt.image.BufferedImage.TYPE_INT_ARGB);
            var g = img.createGraphics();
            g.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(java.awt.RenderingHints.KEY_STROKE_CONTROL, java.awt.RenderingHints.VALUE_STROKE_PURE);
            g.scale(w / 24.0, h / 24.0);
            g.setColor(java.awt.Color.WHITE);
            g.fill(shape);
            g.dispose();
            return ((java.awt.image.DataBufferInt) img.getRaster().getDataBuffer()).getData();
        }

        static double segDist(double px, double py, double ax, double ay, double bx, double by) {
            double dx = bx - ax, dy = by - ay, l2 = dx * dx + dy * dy;
            double t = l2 == 0 ? 0 : clamp01(((px - ax) * dx + (py - ay) * dy) / l2);
            return Math.hypot(px - (ax + t * dx), py - (ay + t * dy));
        }

        /** SVG path data (M L H V C S Q T A Z, absolute and relative) to line segments {x0, y0, x1, y1}. */
        static double[][] parse(String d) {
            List<double[]> out = new ArrayList<>();
            Tok tk = new Tok(d);
            double cx = 0, cy = 0, sx = 0, sy = 0;
            double lcx = 0, lcy = 0;           // last control point (for S / T)
            char prev = ' ';
            char cmd = ' ';
            while (true) {
                tk.skipSep();
                if (tk.end()) break;
                char ch = tk.peek();
                if (Character.isLetter(ch)) { cmd = ch; tk.i++; }
                else if (cmd == ' ') { tk.i++; continue; }
                boolean rel = Character.isLowerCase(cmd);
                char up = Character.toUpperCase(cmd);
                switch (up) {
                    case 'Z' -> {
                        if (cx != sx || cy != sy) out.add(new double[] {cx, cy, sx, sy});
                        else out.add(new double[] {cx, cy, cx, cy});
                        cx = sx; cy = sy;
                        prev = 'Z';
                        continue;
                    }
                    case 'M' -> {
                        double x = tk.num(), y = tk.num();
                        cx = rel ? cx + x : x; cy = rel ? cy + y : y; sx = cx; sy = cy;
                        cmd = rel ? 'l' : 'L';
                        // a lone moveto still counts for later implicit linetos only
                    }
                    case 'L' -> { double x = tk.num(), y = tk.num(); double nx = rel ? cx + x : x, ny = rel ? cy + y : y; out.add(new double[] {cx, cy, nx, ny}); cx = nx; cy = ny; }
                    case 'H' -> { double x = tk.num(); double nx = rel ? cx + x : x; out.add(new double[] {cx, cy, nx, cy}); cx = nx; }
                    case 'V' -> { double y = tk.num(); double ny = rel ? cy + y : y; out.add(new double[] {cx, cy, cx, ny}); cy = ny; }
                    case 'C', 'S' -> {
                        double x1, y1;
                        if (up == 'C') { x1 = tk.num(); y1 = tk.num(); if (rel) { x1 += cx; y1 += cy; } }
                        else if (prev == 'C' || prev == 'S') { x1 = 2 * cx - lcx; y1 = 2 * cy - lcy; }
                        else { x1 = cx; y1 = cy; }
                        double x2 = tk.num(), y2 = tk.num(), x = tk.num(), y = tk.num();
                        if (rel) { x2 += cx; y2 += cy; x += cx; y += cy; }
                        cubic(out, cx, cy, x1, y1, x2, y2, x, y);
                        lcx = x2; lcy = y2; cx = x; cy = y;
                    }
                    case 'Q', 'T' -> {
                        double x1, y1;
                        if (up == 'Q') { x1 = tk.num(); y1 = tk.num(); if (rel) { x1 += cx; y1 += cy; } }
                        else if (prev == 'Q' || prev == 'T') { x1 = 2 * cx - lcx; y1 = 2 * cy - lcy; }
                        else { x1 = cx; y1 = cy; }
                        double x = tk.num(), y = tk.num();
                        if (rel) { x += cx; y += cy; }
                        int steps = 16;
                        double px = cx, py = cy;
                        for (int k = 1; k <= steps; k++) {
                            double t = k / (double) steps, u = 1 - t;
                            double qx = u * u * cx + 2 * u * t * x1 + t * t * x, qy = u * u * cy + 2 * u * t * y1 + t * t * y;
                            out.add(new double[] {px, py, qx, qy}); px = qx; py = qy;
                        }
                        lcx = x1; lcy = y1; cx = x; cy = y;
                    }
                    case 'A' -> {
                        double rx = tk.num(), ry = tk.num(), rot = tk.num();
                        boolean large = tk.flag(), sweep = tk.flag();
                        double x = tk.num(), y = tk.num();
                        if (rel) { x += cx; y += cy; }
                        arc(out, cx, cy, rx, ry, rot, large, sweep, x, y);
                        cx = x; cy = y;
                    }
                    default -> { tk.i++; continue; }
                }
                prev = up;
                if (tk.bad) break;
            }
            return out.toArray(new double[0][]);
        }

        private static final class Tok {
            final String s;
            int i;
            boolean bad;
            Tok(String s) { this.s = s; }
            boolean end() { return i >= s.length(); }
            char peek() { return s.charAt(i); }
            void skipSep() { while (i < s.length() && (s.charAt(i) == ' ' || s.charAt(i) == ',' || s.charAt(i) == '\n' || s.charAt(i) == '\t' || s.charAt(i) == '\r')) i++; }
            boolean flag() {
                skipSep();
                if (i < s.length() && (s.charAt(i) == '0' || s.charAt(i) == '1')) return s.charAt(i++) == '1';
                bad = true;
                return false;
            }
            double num() {
                skipSep();
                int st = i;
                if (i < s.length() && (s.charAt(i) == '-' || s.charAt(i) == '+')) i++;
                boolean dot = false, digits = false;
                while (i < s.length()) {
                    char c = s.charAt(i);
                    if (c >= '0' && c <= '9') { digits = true; i++; }
                    else if (c == '.' && !dot) { dot = true; i++; }
                    else break;
                }
                if (i < s.length() && (s.charAt(i) == 'e' || s.charAt(i) == 'E') && digits) {
                    int save = i;
                    i++;
                    if (i < s.length() && (s.charAt(i) == '-' || s.charAt(i) == '+')) i++;
                    if (i < s.length() && Character.isDigit(s.charAt(i))) { while (i < s.length() && Character.isDigit(s.charAt(i))) i++; }
                    else i = save;
                }
                if (!digits) { bad = true; return 0; }
                return Double.parseDouble(s.substring(st, i));
            }
        }

        private static void cubic(List<double[]> out, double x0, double y0, double x1, double y1, double x2, double y2, double x, double y) {
            int steps = 20;
            double px = x0, py = y0;
            for (int k = 1; k <= steps; k++) {
                double t = k / (double) steps, u = 1 - t;
                double qx = u * u * u * x0 + 3 * u * u * t * x1 + 3 * u * t * t * x2 + t * t * t * x;
                double qy = u * u * u * y0 + 3 * u * u * t * y1 + 3 * u * t * t * y2 + t * t * t * y;
                out.add(new double[] {px, py, qx, qy}); px = qx; py = qy;
            }
        }

        private static void arc(List<double[]> out, double x1, double y1, double rx, double ry, double phiDeg,
                                boolean large, boolean sweep, double x2, double y2) {
            if (x1 == x2 && y1 == y2) return;
            if (rx == 0 || ry == 0) { out.add(new double[] {x1, y1, x2, y2}); return; }
            double phi = Math.toRadians(phiDeg), cos = Math.cos(phi), sin = Math.sin(phi);
            double dx = (x1 - x2) / 2, dy = (y1 - y2) / 2;
            double xp = cos * dx + sin * dy, yp = -sin * dx + cos * dy;
            rx = Math.abs(rx); ry = Math.abs(ry);
            double lam = xp * xp / (rx * rx) + yp * yp / (ry * ry);
            if (lam > 1) { rx *= Math.sqrt(lam); ry *= Math.sqrt(lam); }
            double num = rx * rx * ry * ry - rx * rx * yp * yp - ry * ry * xp * xp;
            double den = rx * rx * yp * yp + ry * ry * xp * xp;
            double coef = (large != sweep ? 1 : -1) * Math.sqrt(Math.max(0, num / den));
            double cxp = coef * rx * yp / ry, cyp = -coef * ry * xp / rx;
            double cx = cos * cxp - sin * cyp + (x1 + x2) / 2, cy = sin * cxp + cos * cyp + (y1 + y2) / 2;
            double a1 = Math.atan2((yp - cyp) / ry, (xp - cxp) / rx);
            double a2 = Math.atan2((-yp - cyp) / ry, (-xp - cxp) / rx);
            double da = a2 - a1;
            if (sweep && da < 0) da += Math.PI * 2;
            if (!sweep && da > 0) da -= Math.PI * 2;
            int steps = Math.max(6, (int) Math.ceil(Math.abs(da) / (Math.PI / 24)));
            double px = x1, py = y1;
            for (int k = 1; k <= steps; k++) {
                double a = a1 + da * k / steps;
                // the last point is the given one, to the last bit: a filled shape falls apart where its line has a gap
                double qx = k == steps ? x2 : cx + rx * Math.cos(a) * cos - ry * Math.sin(a) * sin;
                double qy = k == steps ? y2 : cy + rx * Math.cos(a) * sin + ry * Math.sin(a) * cos;
                out.add(new double[] {px, py, qx, qy}); px = qx; py = qy;
            }
        }
    }
}
