package com.krovex.client.gui.kx;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.GpuSampler;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.util.Identifier;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Rasterises the shapes of the glass GUI (rounded rectangles with CSS-like gradients, borders and inner highlights,
 * soft shadows, glows, rings, SVG-path icons) into small textures, once per distinct shape, and draws each as one quad
 * at screen-pixel resolution with smooth filtering. All coordinates here are SCREEN pixels; {@link Kx} converts.
 */
public final class KxPaint {
    private KxPaint() {}

    private record Doomed(Identifier id, long frame) {}
    private record Entry(Identifier id, int tw, int th) {}

    private static final int LIMIT = 3000;      // pictures stay cached across tabs and reopenings (each one is small)
    private static final long MAX_PIXELS = 1_600_000L;
    private static final Map<String, Entry> CACHE = new LinkedHashMap<>(1024, .75f, true);
    private static final ArrayDeque<Doomed> DOOMED = new ArrayDeque<>();
    private static long frame;
    private static int counter;
    /** How much smaller than screen size the next NEW picture may be rasterised (smooth shapes only; reset after use). */
    private static double smoothDown = 1;
    /** While {@link #rrectGui} draws: screen pixels per GUI pixel. Otherwise 0. */
    private static float guiPixel;

    /** A texture that is sampled with linear filtering, so shapes cached below screen size scale up smoothly. */
    private static final class SmoothTexture extends NativeImageBackedTexture {
        SmoothTexture(NativeImage image) { super(() -> "krovex_kx", image); }
        @Override public GpuSampler getSampler() { return RenderSystem.getSamplerCache().get(FilterMode.LINEAR); }
    }

    /** Once per frame: frees textures evicted a few frames ago (never mid-frame). */
    public static void nextFrame() {
        frame++;
        var textures = MinecraftClient.getInstance().getTextureManager();
        while (!DOOMED.isEmpty() && frame - DOOMED.peekFirst().frame() > 4) textures.destroyTexture(DOOMED.pollFirst().id());
    }

    /** Drops every cached picture (freed a few frames later, never mid-frame): used when the menu theme changes. */
    public static void clearAll() {
        for (Entry e : CACHE.values()) DOOMED.add(new Doomed(e.id(), frame));
        CACHE.clear();
    }

    /** Pixel function of a shape: ARGB at pixel centre (x+.5, y+.5) of a w x h canvas. */
    public interface Raster { int argb(double x, double y); }

    /** Draws the cached raster for {@code key} into the screen-pixel rectangle (x, y, w, h). */
    static void draw(DrawContext c, String key, float x, float y, float w, float h, int tint, RasterFactory factory) {
        int pw = Math.max(1, Math.round(w)), ph = Math.max(1, Math.round(h));
        if (w < .5f || h < .5f) { smoothDown = 1; return; }
        Entry e = get(key + "@" + pw + "x" + ph, pw, ph, factory);
        if (e == null) return;
        if (guiPixel > 0) {
            c.drawTexture(RenderPipelines.GUI_TEXTURED, e.id(), Math.round(x / guiPixel), Math.round(y / guiPixel), 0f, 0f,
                    Math.round(w / guiPixel), Math.round(h / guiPixel), e.tw(), e.th(), e.tw(), e.th(), Kx.a(tint));
            return;
        }
        var m = c.getMatrices();
        m.pushMatrix();
        m.translate(x, y);
        m.scale(w / e.tw(), h / e.th());
        c.drawTexture(RenderPipelines.GUI_TEXTURED, e.id(), 0, 0, 0f, 0f, e.tw(), e.th(), e.tw(), e.th(), Kx.a(tint));
        m.popMatrix();
    }

    /** Splits a colour into an opaque version (for the cache key / picture) and its alpha (for the draw tint). */
    private static int opaque(int argb) { return argb | 0xFF000000; }
    private static int alphaTint(int argb) { return (argb & 0xFF000000) | 0xFFFFFF; }

    public interface RasterFactory { Raster make(int w, int h); }

    /** A picture ({@code argb}, tw x th) cover-fitted into a rounded box, smoothly sampled; never themed. */
    public static void picture(DrawContext c, String key, int[] argb, int tw, int th, float x, float y, float w, float h, float r) {
        draw(c, "pic" + Math.round(r * 4) + "|" + key, x, y, w, h, 0xFFFFFFFF, (pw, ph) -> {
            double s = Math.max(pw / (double) tw, ph / (double) th), ox = (pw - tw * s) / 2, oy = (ph - th * s) / 2;
            int n = Math.max(1, Math.min(4, (int) Math.ceil(1 / s)));                 // samples per pixel and side when it is made smaller
            return (px, py) -> {
                double cover = Math.max(0, Math.min(1, .5 - sdRound(px, py, pw, ph, Math.min(r, Math.min(pw, ph) / 2f))));
                if (cover <= 0) return 0;
                double rr = 0, gg = 0, bb = 0;
                for (int j = 0; j < n; j++) for (int i = 0; i < n; i++) {
                    double u = (px + (i + .5) / n - .5 - ox) / s - .5, v = (py + (j + .5) / n - .5 - oy) / s - .5;
                    int u0 = (int) Math.floor(u), v0 = (int) Math.floor(v);
                    double fu = u - u0, fv = v - v0;
                    for (int q = 0; q < 4; q++) {
                        int p = argb[Math.clamp(v0 + (q >> 1), 0, th - 1) * tw + Math.clamp(u0 + (q & 1), 0, tw - 1)];
                        double k = ((q & 1) == 0 ? 1 - fu : fu) * (q < 2 ? 1 - fv : fv);
                        rr += (p >> 16 & 255) * k; gg += (p >> 8 & 255) * k; bb += (p & 255) * k;
                    }
                }
                double m = 1d / (n * n);
                return (int) Math.round(255 * cover) << 24 | (int) Math.round(rr * m) << 16 | (int) Math.round(gg * m) << 8 | (int) Math.round(bb * m);
            };
        });
    }

    /** Any custom shape: {@code factory} gives the ARGB of each pixel of a w x h canvas; cached under {@code key}. */
    public static void raster(DrawContext c, String key, float x, float y, float w, float h, int tint, RasterFactory factory) {
        draw(c, key, x, y, w, h, tint, factory);
    }

    private static Entry get(String key, int w, int h, RasterFactory factory) {
        Entry e = CACHE.get(key);
        if (e != null) { smoothDown = 1; return e; }
        // very large shapes are rasterised smaller and scaled up (they are smooth gradients, so this is invisible)
        double down = Math.max(1, smoothDown);
        smoothDown = 1;
        while ((long) (w / down) * (long) (h / down) > MAX_PIXELS) down *= 1.5;
        int tw = Math.max(1, (int) Math.ceil(w / down)), th = Math.max(1, (int) Math.ceil(h / down));
        long perf0 = System.nanoTime();
        try {
            Raster raster = factory.make(w, h);
            NativeImage image = new NativeImage(tw, th, false);
            double sx = (double) w / tw, sy = (double) h / th;
            // every pixel is independent: big pictures (panels, shadows) are filled on all cores, rows in parallel
            final int ftw = tw;
            java.util.function.IntConsumer row = py -> {
                for (int px = 0; px < ftw; px++) image.setColorArgb(px, py, raster.argb((px + .5) * sx, (py + .5) * sy));
            };
            if ((long) tw * th >= 40_000) java.util.stream.IntStream.range(0, th).parallel().forEach(row);
            else for (int py = 0; py < th; py++) row.accept(py);
            Identifier id = Identifier.of("krovex-client", "kx/" + (counter++));
            MinecraftClient.getInstance().getTextureManager().registerTexture(id, new SmoothTexture(image));
            e = new Entry(id, tw, th);
        } catch (RuntimeException ex) {
            return null;
        } finally {
            Kx.Perf.raster += System.nanoTime() - perf0;
            Kx.Perf.rasters++;
        }
        CACHE.put(key, e);
        if (Kx.Perf.keysLogged < 600 && Kx.Perf.logKeys) { Kx.Perf.keysLogged++; org.slf4j.LoggerFactory.getLogger("krovex-client").info("Krovex new picture {}x{}: {}", w, h, key.length() > 160 ? key.substring(0, 160) : key); }
        while (CACHE.size() > LIMIT) {
            var eldest = CACHE.entrySet().iterator().next();
            DOOMED.add(new Doomed(eldest.getValue().id(), frame));
            CACHE.remove(eldest.getKey());
        }
        return e;
    }

    // ------------------------------------------------------------------ geometry helpers

    /** Signed distance to a rounded rectangle of size w x h with corner radius r (negative inside). */
    static double sdRound(double x, double y, double w, double h, double r) {
        double hw = w / 2, hh = h / 2;
        double qx = Math.abs(x - hw) - (hw - r), qy = Math.abs(y - hh) - (hh - r);
        return Math.hypot(Math.max(qx, 0), Math.max(qy, 0)) + Math.min(Math.max(qx, qy), 0) - r;
    }

    static int lerp(int a, int b, double t) {
        t = Math.max(0, Math.min(1, t));
        int out = 0;
        for (int s = 24; s >= 0; s -= 8) {
            int ca = a >>> s & 255, cb = b >>> s & 255;
            out |= (int) Math.round(ca + (cb - ca) * t) << s;
        }
        return out;
    }

    /** Source-over composite of colour {@code top} (straight alpha) onto {@code under}. */
    static int over(int under, int top) {
        double ta = (top >>> 24) / 255.0, ua = (under >>> 24) / 255.0;
        double oa = ta + ua * (1 - ta);
        if (oa <= 0) return 0;
        int out = (int) Math.round(oa * 255) << 24;
        for (int s = 16; s >= 0; s -= 8) {
            double c = ((top >>> s & 255) * ta + (under >>> s & 255) * ua * (1 - ta)) / oa;
            out |= (int) Math.round(c) << s;
        }
        return out;
    }

    static int scaleAlpha(int argb, double k) {
        int a = (int) Math.round((argb >>> 24) * Math.max(0, Math.min(1, k)));
        return a << 24 | argb & 0xFFFFFF;
    }

    /** A CSS linear-gradient: angle in degrees (180 = top to bottom), colour stops at positions 0..1. */
    public record Gradient(double angle, int[] colors, double[] stops) {
        public static Gradient solid(int argb) { return new Gradient(180, new int[] {argb, argb}, new double[] {0, 1}); }
        public static Gradient of(double angle, int... colors) {
            double[] s = new double[colors.length];
            for (int i = 0; i < s.length; i++) s[i] = colors.length == 1 ? 0 : (double) i / (colors.length - 1);
            return new Gradient(angle, colors, s);
        }
        public static Gradient stops(double angle, int[] colors, double[] stops) { return new Gradient(angle, colors, stops); }

        int at(double x, double y, double w, double h) {
            double rad = Math.toRadians(angle);
            double dx = Math.sin(rad), dy = -Math.cos(rad);
            double len = Math.abs(w * dx) + Math.abs(h * dy);       // CSS gradient line length
            double t = ((x - w / 2) * dx + (y - h / 2) * dy) / Math.max(1e-6, len) + .5;
            if (t <= stops[0]) return colors[0];
            for (int i = 1; i < stops.length; i++) {
                if (t <= stops[i]) return lerp(colors[i - 1], colors[i], (t - stops[i - 1]) / Math.max(1e-6, stops[i] - stops[i - 1]));
            }
            return colors[colors.length - 1];
        }

        String key() {
            StringBuilder b = new StringBuilder().append(Math.round(angle * 10));
            for (int i = 0; i < colors.length; i++) b.append(',').append(Integer.toHexString(colors[i])).append(':').append(Math.round(stops[i] * 1000));
            return b.toString();
        }
    }

    /**
     * A rounded rectangle: gradient fill, a border (one colour), and optional 1px inset highlights along the top and
     * bottom inner edge (the glass look: inset 0 1px 0 rgba(255,255,255,.45)). Extra gradient layers (gloss) are
     * painted over the fill inside the same shape.
     * <p>
     * Soft edges: on a filled box, a light see-through border (the glass and button edges) is not drawn as a 1px line but
     * as a glow just inside the edge that fades out over about fourteen pixels, and the top highlight fades down the same way,
     * like light on glass. Solid or coloured borders (High contrast, selection rings) stay sharp lines.
     */
    public static void rrect(DrawContext c, float x, float y, float w, float h, float r, Gradient fill, List<Gradient> layers,
                             float border, int borderColor, int insetTop, int insetBottom) {
        if (w < 1 || h < 1) return;
        int tint = 0xFFFFFFFF;
        if (fill != null && layers == null && border <= 0 && insetTop == 0 && insetBottom == 0
                && fill.colors().length == 2 && fill.colors()[0] == fill.colors()[1]) {
            int c0 = fill.colors()[0];
            if ((c0 >>> 24) == 0) return;
            tint = alphaTint(c0);
            fill = Gradient.solid(opaque(c0));
        } else if (fill == null && layers == null && border > 0 && insetTop == 0 && insetBottom == 0) {
            if ((borderColor >>> 24) == 0) return;
            tint = alphaTint(borderColor);
            borderColor = opaque(borderColor);
        }
        float rr = Math.min(r, Math.min(w, h) / 2);
        final boolean soft = softEdge(fill, border, borderColor);
        final double reach = Math.max(6, Math.min(border * 14, Math.min(w, h) / 3));
        final Gradient fillF = fill;
        final int borderF = borderColor;
        StringBuilder key = new StringBuilder("rr").append(Math.round(rr * 4)).append('|').append(fill == null ? "-" : fill.key());
        if (layers != null) for (Gradient g : layers) key.append('|').append(g.key());
        key.append('|').append(Math.round(border * 4)).append(':').append(Integer.toHexString(borderF))
                .append('|').append(Integer.toHexString(insetTop)).append('|').append(Integer.toHexString(insetBottom));
        if (soft) key.append("|soft").append(Math.round(reach * 4));
        List<Gradient> extra = layers == null ? List.of() : new ArrayList<>(layers);
        if (rr < .5f && border <= 0 && insetTop == 0 && insetBottom == 0) smoothDown = Math.min(8, Math.min(w, h) / 24);
        draw(c, key.toString(), x, y, w, h, tint, (pw, ph) -> (px, py) -> {
            double d = sdRound(px, py, pw, ph, rr);
            double cover = Math.max(0, Math.min(1, .5 - d));
            if (cover <= 0) return 0;
            int col = fillF == null ? 0 : fillF.at(px, py, pw, ph);
            for (Gradient g : extra) col = over(col, g.at(px, py, pw, ph));
            if (soft) {
                double in = Math.max(0, -d - .5), glow = Math.max(0, 1 - in / reach);
                col = over(col, scaleAlpha(borderF, glow * glow * SOFT_EDGE));
                if (insetTop != 0) { double t = Math.max(0, 1 - py / (reach * 2)); col = over(col, scaleAlpha(insetTop, t * t * SOFT_TOP)); }
                if (insetBottom != 0) { double b = Math.max(0, 1 - (ph - py) / reach); col = over(col, scaleAlpha(insetBottom, b * b * .6)); }
                return scaleAlpha(col, cover);
            }
            if (insetTop != 0 && py < 1.5 + 0 && -d >= .5) col = over(col, scaleAlpha(insetTop, Math.min(1, 1.5 - py)));
            if (insetBottom != 0 && py > ph - 1.5 && -d >= .5) col = over(col, scaleAlpha(insetBottom, Math.min(1, py - (ph - 1.5))));
            if (border > 0 && borderF != 0) {
                double band = Math.max(0, Math.min(1, border + d + .5));       // 1 inside the border band
                col = over(col, scaleAlpha(borderF, band));
            }
            return scaleAlpha(col, cover);
        });
    }

    /**
     * {@link #rrect} for a shape inside Minecraft's own HUD: the place is in whole GUI pixels and in the draw call itself, with the
     * GUI matrix as it is. VanillaHUD turns a hotbar on Top, on Right or reversed over by the numbers of the call, so a place that
     * was only in the matrix ended up somewhere else on the screen. {@code r} and {@code border} stay in screen pixels.
     */
    public static void rrectGui(DrawContext c, float gs, int x, int y, int w, int h, float r, Gradient fill, float border, int borderColor, int insetTop) {
        guiPixel = gs;
        try {
            rrect(c, x * gs, y * gs, w * gs, h * gs, r, fill, null, border, borderColor, insetTop, 0);
        } finally {
            guiPixel = 0;
        }
    }

    /** How strong the soft edge glow and the soft top highlight are, against the line they replace. */
    private static final double SOFT_EDGE = .5, SOFT_TOP = .45;

    /** A filled box whose border is a light, see-through line (glass, glass buttons, chips): drawn as a soft glow. */
    static boolean softEdge(Gradient fill, float border, int borderColor) {
        if (fill == null || border <= 0 || border > 3) return false;
        int a = borderColor >>> 24, r = borderColor >> 16 & 0xFF, g = borderColor >> 8 & 0xFF, b = borderColor & 0xFF;
        int mx = Math.max(r, Math.max(g, b)), mn = Math.min(r, Math.min(g, b));
        return a > 0 && a < 0xC0 && mx >= 0xA0 && mx - mn <= 0x30;          // light and nearly grey (any look's tint)
    }

    /** A soft drop shadow (CSS box-shadow 0 dy blur colour) of a rounded rectangle; the canvas grows by 2x blur. */
    public static void shadow(DrawContext c, float x, float y, float w, float h, float r, float blur, int color) {
        if (blur <= 0 || (color >>> 24) == 0) return;
        float pad = blur * 1.6f;
        float rr = Math.min(r, Math.min(w, h) / 2);
        int tint = alphaTint(color);
        color = opaque(color);
        final int colorF = color;
        String key = "sh" + Math.round(w) + "x" + Math.round(h) + "r" + Math.round(rr) + "b" + Math.round(blur) + Integer.toHexString(color);
        float sigma = blur / 2f;
        smoothDown = Math.min(8, sigma / 3);
        draw(c, key, x - pad, y - pad, w + 2 * pad, h + 2 * pad, tint, (pw, ph) -> (px, py) -> {
            double d = sdRound(px - pad, py - pad, pw - 2 * pad, ph - 2 * pad, rr);
            double a = .5 * erfc(d / (sigma * Math.sqrt(2)));
            return scaleAlpha(colorF, a);
        });
    }

    private static double erfc(double x) {
        double z = Math.abs(x), t = 1 / (1 + .5 * z);
        double r = t * Math.exp(-z * z - 1.26551223 + t * (1.00002368 + t * (.37409196 + t * (.09678418 + t * (-.18628806
                + t * (.27886807 + t * (-1.13520398 + t * (1.48851587 + t * (-.82215223 + t * .17087277)))))))));
        return x >= 0 ? r : 2 - r;
    }

    /** A soft round glow (a blurred ellipse, like filter: blur() on a circle) filling the rectangle, colour at centre. */
    public static void glow(DrawContext c, float x, float y, float w, float h, int argb) {
        if ((argb >>> 24) == 0) return;
        int color = opaque(argb);
        String key = "gl" + Integer.toHexString(color);
        smoothDown = Math.min(8, Math.min(w, h) / 40);
        draw(c, key, x, y, w, h, alphaTint(argb), (pw, ph) -> (px, py) -> {
            double dx = (px / pw - .5) * 2, dy = (py / ph - .5) * 2;
            double d = Math.sqrt(dx * dx + dy * dy);
            double a = Math.exp(-d * d * 3.2) * (1 - Math.min(1, d) * .15);
            return scaleAlpha(color, d >= 1 ? 0 : a);
        });
    }

    /** A circle ring (stroke) centred in the square, optionally only a fraction of it from the top, clockwise, round caps. */
    public static void ring(DrawContext c, float x, float y, float size, float stroke, double fraction, int argb) {
        if ((argb >>> 24) == 0) return;
        int color = opaque(argb);
        String key = "rg" + Math.round(stroke * 4) + ":" + Math.round(fraction * 2000) + Integer.toHexString(color);
        draw(c, key, x, y, size, size, alphaTint(argb), (pw, ph) -> (px, py) -> {
            double cx = pw / 2.0, cy = ph / 2.0, rad = (Math.min(pw, ph) - stroke) / 2.0 - .5;
            double dx = px - cx, dy = py - cy;
            double dist = Math.abs(Math.hypot(dx, dy) - rad) - stroke / 2.0;
            if (fraction < .9995) {
                double ang = Math.atan2(dx, -dy);           // 0 at top, clockwise
                if (ang < 0) ang += Math.PI * 2;
                double end = fraction * Math.PI * 2;
                if (ang > end) {
                    double ex = cx + rad * Math.sin(end), ey = cy - rad * Math.cos(end);
                    double sx = cx, sy = cy - rad;
                    dist = Math.min(Math.hypot(px - ex, py - ey), Math.hypot(px - sx, py - sy)) - stroke / 2.0;
                }
            }
            return scaleAlpha(color, Math.max(0, Math.min(1, .5 - dist)));
        });
    }

    // ------------------------------------------------------------------ SVG path icons (24x24 viewBox, stroke 2, round)

    private static final Map<String, List<double[]>> PATHS = new java.util.HashMap<>();

    /** Draws an SVG path (stroke only, 24x24 viewBox) into the square at (x, y) of the given size. */
    public static void icon(DrawContext c, String path, float x, float y, float size, float strokeWidth, int argb) {
        if ((argb >>> 24) == 0) return;
        int color = opaque(argb);
        List<double[]> segs = PATHS.computeIfAbsent(path, KxPaint::parse);
        String key = "ic" + path.hashCode() + ":" + Math.round(strokeWidth * 10) + Integer.toHexString(color);
        draw(c, key, x, y, size, size, alphaTint(argb), (pw, ph) -> (px, py) -> {
            double ux = px / pw * 24, uy = py / ph * 24, half = strokeWidth / 2.0, best = 9e9;
            for (double[] s : segs) best = Math.min(best, segDist(ux, uy, s[0], s[1], s[2], s[3]));
            double edge = (best - half) * pw / 24.0;          // distance in pixels
            return scaleAlpha(color, Math.max(0, Math.min(1, .5 - edge)));
        });
    }

    /** Same path, but filled (even-odd), for solid glyphs such as the star when active. */
    public static void iconFilled(DrawContext c, String path, float x, float y, float size, int argb) {
        if ((argb >>> 24) == 0) return;
        int color = opaque(argb);
        List<double[]> segs = PATHS.computeIfAbsent(path, KxPaint::parse);
        String key = "if" + path.hashCode() + Integer.toHexString(color);
        draw(c, key, x, y, size, size, alphaTint(argb), (pw, ph) -> (px, py) -> {
            double ux = px / pw * 24, uy = py / ph * 24;
            int crossings = 0;
            double best = 9e9;
            for (double[] s : segs) {
                if ((s[1] > uy) != (s[3] > uy) && ux < (s[2] - s[0]) * (uy - s[1]) / (s[3] - s[1]) + s[0]) crossings++;
                best = Math.min(best, segDist(ux, uy, s[0], s[1], s[2], s[3]));
            }
            double edge = best * pw / 24.0;
            double cover = (crossings & 1) == 1 ? Math.min(1, .5 + edge) : Math.max(0, .5 - edge);
            return scaleAlpha(color, cover);
        });
    }

    private static double segDist(double px, double py, double ax, double ay, double bx, double by) {
        double dx = bx - ax, dy = by - ay, l2 = dx * dx + dy * dy;
        double t = l2 == 0 ? 0 : Math.max(0, Math.min(1, ((px - ax) * dx + (py - ay) * dy) / l2));
        return Math.hypot(px - (ax + t * dx), py - (ay + t * dy));
    }

    /** Parses the subset of SVG path syntax the design uses (M L H V A C Z, absolute and relative) into line segments. */
    static List<double[]> parse(String d) {
        List<double[]> out = new ArrayList<>();
        var tokens = new ArrayList<String>();
        var m = java.util.regex.Pattern.compile("[MmLlHhVvAaCcSsQqZz]|-?(?:\\d+\\.?\\d*|\\.\\d+)(?:e-?\\d+)?").matcher(d);
        while (m.find()) tokens.add(m.group());
        double cx = 0, cy = 0, sx = 0, sy = 0;
        char cmd = 'M';
        int i = 0;
        while (i < tokens.size()) {
            String t = tokens.get(i);
            if (Character.isLetter(t.charAt(0))) { cmd = t.charAt(0); i++; if (cmd == 'Z' || cmd == 'z') { out.add(new double[] {cx, cy, sx, sy}); cx = sx; cy = sy; } continue; }
            boolean rel = Character.isLowerCase(cmd);
            switch (Character.toUpperCase(cmd)) {
                case 'M' -> { double x = n(tokens, i++), y = n(tokens, i++); cx = rel ? cx + x : x; cy = rel ? cy + y : y; sx = cx; sy = cy; cmd = rel ? 'l' : 'L'; }
                case 'L' -> { double x = n(tokens, i++), y = n(tokens, i++); double nx = rel ? cx + x : x, ny = rel ? cy + y : y; out.add(new double[] {cx, cy, nx, ny}); cx = nx; cy = ny; }
                case 'H' -> { double x = n(tokens, i++); double nx = rel ? cx + x : x; out.add(new double[] {cx, cy, nx, cy}); cx = nx; }
                case 'V' -> { double y = n(tokens, i++); double ny = rel ? cy + y : y; out.add(new double[] {cx, cy, cx, ny}); cy = ny; }
                case 'C' -> {
                    double x1 = n(tokens, i++), y1 = n(tokens, i++), x2 = n(tokens, i++), y2 = n(tokens, i++), x = n(tokens, i++), y = n(tokens, i++);
                    if (rel) { x1 += cx; y1 += cy; x2 += cx; y2 += cy; x += cx; y += cy; }
                    double px = cx, py = cy;
                    for (int k = 1; k <= 16; k++) {
                        double tt = k / 16.0, u = 1 - tt;
                        double qx = u * u * u * cx + 3 * u * u * tt * x1 + 3 * u * tt * tt * x2 + tt * tt * tt * x;
                        double qy = u * u * u * cy + 3 * u * u * tt * y1 + 3 * u * tt * tt * y2 + tt * tt * tt * y;
                        out.add(new double[] {px, py, qx, qy}); px = qx; py = qy;
                    }
                    cx = x; cy = y;
                }
                case 'Q' -> {
                    double x1 = n(tokens, i++), y1 = n(tokens, i++), x = n(tokens, i++), y = n(tokens, i++);
                    if (rel) { x1 += cx; y1 += cy; x += cx; y += cy; }
                    double px = cx, py = cy;
                    for (int k = 1; k <= 12; k++) {
                        double tt = k / 12.0, u = 1 - tt;
                        double qx = u * u * cx + 2 * u * tt * x1 + tt * tt * x, qy = u * u * cy + 2 * u * tt * y1 + tt * tt * y;
                        out.add(new double[] {px, py, qx, qy}); px = qx; py = qy;
                    }
                    cx = x; cy = y;
                }
                case 'A' -> {
                    double rx = n(tokens, i++), ry = n(tokens, i++), rot = n(tokens, i++);
                    boolean large = n(tokens, i++) != 0, sweep = n(tokens, i++) != 0;
                    double x = n(tokens, i++), y = n(tokens, i++);
                    if (rel) { x += cx; y += cy; }
                    arc(out, cx, cy, rx, ry, rot, large, sweep, x, y);
                    cx = x; cy = y;
                }
                default -> i++;
            }
        }
        return out;
    }

    private static double n(List<String> t, int i) { return i < t.size() ? Double.parseDouble(t.get(i)) : 0; }

    private static void arc(List<double[]> out, double x1, double y1, double rx, double ry, double phiDeg,
                            boolean large, boolean sweep, double x2, double y2) {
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
        int steps = Math.max(4, (int) Math.ceil(Math.abs(da) / (Math.PI / 16)));
        double px = x1, py = y1;
        for (int k = 1; k <= steps; k++) {
            double a = a1 + da * k / steps;
            double qx = cx + rx * Math.cos(a) * cos - ry * Math.sin(a) * sin;
            double qy = cy + rx * Math.cos(a) * sin + ry * Math.sin(a) * cos;
            out.add(new double[] {px, py, qx, qy}); px = qx; py = qy;
        }
    }
}
