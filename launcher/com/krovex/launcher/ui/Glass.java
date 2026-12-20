package com.krovex.launcher.ui;

import java.awt.*;
import java.awt.geom.AffineTransform;
import java.awt.geom.Point2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The Krovex client's purple glass look for the launcher (design/launcher-redesign/*.dc.html): one base palette (Purple
 * Glass), themes as a CSS-style hue rotation of it (Violet, Rose, Ice, Mint, Lime) or greyscale (Monochrome), the client's
 * fonts bundled in assets/fonts, and painters for the shared pieces (window backdrop, glass panels, primary buttons with
 * glow, chips, inputs, selected items). Photos and instance art are never recoloured: only colours passed through
 * {@link #c(int)} follow the theme.
 */
public final class Glass {
    private Glass() {}

    // ------------------------------------------------------------------ themes

    /**
     * A launcher theme: how the design's purple palette is recoloured. {@code rotate} turns the hue of every colour (the
     * accent: buttons, glow, selected items); {@code base}, when not 0, is the theme's surface colour (the client theme's
     * panel colour of the same name): every dark colour is pulled to that colour at its own brightness, so panels, the
     * backdrop and chips take the theme's tint while light text stays light. {@code light} / {@code dark} are the
     * picker swatch.
     */
    public record Look(int rotate, int base, int light, int dark) {}

    /** Theme name -> its look. Order = the order in Settings (the four originals first, then the client's names). */
    public static final Map<String, Look> LOOKS = new LinkedHashMap<>();
    /** Theme name -> hue rotation in degrees (kept for older callers). */
    public static final Map<String, Integer> THEMES = new LinkedHashMap<>();
    /** The dot colour shown for each theme in the picker (the design's swatches, raw). */
    public static final Map<String, Integer> THEME_DOTS = new LinkedHashMap<>();
    static {
        look("Krovex Purple", 0, 0, 0xFFC4B5FD, 0xFF7C3AED, 0xFF7C3AED);
        look("Nightfall", 0, 0, 0xFFA78BFA, 0xFF0D0E19, 0xFF1B1D32);
        look("Krovex Green", -182, 0, 0xFFBEF264, 0xFF4D7C0F, 0xFF6FCB2E);
        look("Black", 0, 0, 0xFF3A3A44, 0xFF0A0A0F, 0xFF1A1A1A);
        // the client's theme names and colours (shared-theme ThemePresets): accent hue + panel tint
        look("Midnight", -41, 0xFF161D2E, 0xFF7AA2FF, 0xFF0D1220, 0xFF3E7BFA);
        look("Ocean", -77, 0xFF0F1F24, 0xFF6EE7F0, 0xFF091417, 0xFF22C7D6);
        look("Arctic", -63, 0xFF142030, 0xFFD2F3FF, 0xFF0B1420, 0xFFA8E6FF);
        look("Mint", -97, 0xFF11201E, 0xFF9CF2DC, 0xFF0A1413, 0xFF59E3C0);
        look("Emerald", -112, 0xFF12201B, 0xFF7CF0B8, 0xFF0B1512, 0xFF2EDC8A);
        look("Neon", -122, 0xFF0C1A12, 0xFF8BFFB8, 0xFF08120C, 0xFF39FF88);
        look("Gold", 142, 0xFF211C10, 0xFFFFDC85, 0xFF15120A, 0xFFFFC53D);
        look("Sunset", 118, 0xFF241812, 0xFFFFA77D, 0xFF17100C, 0xFFFF7A3D);
        look("Crimson", 92, 0xFF221317, 0xFFF0828F, 0xFF160D0F, 0xFFE23D52);
        look("Obsidian Red", 100, 0xFF161314, 0xFFFF6B61, 0xFF0B0909, 0xFFFF3B30);
        look("Rose", 72, 0xFF24141D, 0xFFFF9CC5, 0xFF170D13, 0xFFFF5FA2);
        look("Sakura", 80, 0xFF2A1825, 0xFFFFC7DD, 0xFF1A0F17, 0xFFFF9EC4);
    }

    private static void look(String name, int rotate, int base, int light, int dark, int dot) {
        LOOKS.put(name, new Look(rotate, base, light, dark));
        THEMES.put(name, rotate);
        THEME_DOTS.put(name, dot);
    }

    private static String theme = "Nightfall";
    private static boolean mono;
    private static boolean night = true;
    private static int base;
    private static float[] matrix = identity();
    private static final List<Runnable> LISTENERS = new ArrayList<>();

    public static String theme() { return theme; }

    /**
     * Nightfall = the website's look: navy surfaces, grey pills and icon tiles, light main buttons. Violet stays only on
     * what is switched on, so the painters with a hard-coded violet fill ask this.
     */
    public static boolean night() { return night; }

    public static void setTheme(String name) {
        if (name == null || !LOOKS.containsKey(name)) name = "Nightfall";
        theme = name;
        mono = name.equals("Black");
        night = name.equals("Nightfall");
        Look look = LOOKS.get(name);
        base = look.base();
        matrix = look.rotate() == 0 ? identity() : hueRotate(look.rotate());
        COLOR_CACHE.clear();
        synchronized (CACHE) {
            CACHE.clear();
            cachedPixels = 0;
        }
    }

    /** Called after the theme or font changed (the main window rebuilds its pages). */
    public static void onChange(Runnable r) { LISTENERS.add(r); }
    public static void changed() { for (Runnable r : new ArrayList<>(LISTENERS)) r.run(); }

    private static final Map<Integer, Color> COLOR_CACHE = new java.util.concurrent.ConcurrentHashMap<>();

    /** A design colour (#AARRGGBB, purple palette) after the theme. */
    public static Color c(int argb) {
        return COLOR_CACHE.computeIfAbsent(argb, k -> new Color(themed(k), true));
    }

    public static int themed(int argb) {
        int a = argb >>> 24, r = argb >> 16 & 255, g = argb >> 8 & 255, b = argb & 255;
        if (mono) {
            int y = (int) Math.round(.2126 * r + .7152 * g + .0722 * b);
            return a << 24 | y << 16 | y << 8 | y;
        }
        if (night) return nightfall(a, r, g, b);
        float[] m = matrix;
        int nr = clamp(Math.round(m[0] * r + m[1] * g + m[2] * b)), ng = clamp(Math.round(m[3] * r + m[4] * g + m[5] * b)),
                nb = clamp(Math.round(m[6] * r + m[7] * g + m[8] * b));
        if (base != 0) return tinted(a, r, g, b, nr, ng, nb);
        return a << 24 | nr << 16 | ng << 8 | nb;
    }

    /**
     * A theme with a surface colour (Midnight, Ocean, ...): like Nightfall, the darker a colour is the more it becomes
     * the theme's surface colour at the same brightness (the design's main surface #1E0E48 becomes exactly the surface
     * colour); light colours keep the accent (the hue-turned original).
     */
    private static int tinted(int a, int r, int g, int b, int nr, int ng, int nb) {
        int mx = Math.max(r, Math.max(g, b));
        if (mx >= 0xB4) return a << 24 | nr << 16 | ng << 8 | nb;
        float t = mx <= 0x78 ? 1f : (0xB4 - mx) / (float) (0xB4 - 0x78);
        float f = (.2126f * r + .7152f * g + .0722f * b) / 21.6f;           // 21.6 = brightness of #1E0E48
        float tr = (base >> 16 & 255) * f, tg = (base >> 8 & 255) * f, tb = (base & 255) * f;
        return a << 24 | clamp(Math.round(nr + (tr - nr) * t)) << 16 | clamp(Math.round(ng + (tg - ng) * t)) << 8
                | clamp(Math.round(nb + (tb - nb) * t));
    }

    /**
     * Nightfall (the website's colours, same step as the game's theme): the darker a purple is, the more it is pulled to
     * a deep navy; bright violet accents and light text are untouched.
     */
    private static int nightfall(int a, int r, int g, int b) {
        int mx = Math.max(r, Math.max(g, b));
        if (mx >= 0xB4) return a << 24 | r << 16 | g << 8 | b;
        float t = mx <= 0x78 ? 1f : (0xB4 - mx) / (float) (0xB4 - 0x78);
        float y = .2126f * r + .7152f * g + .0722f * b, k = .42f;
        float nr = (y + (r - y) * .30f) * k, ng = (y + (g - y) * .30f) * k + 2, nb = (y + (b - y) * .30f) * k + 12;
        return a << 24 | clamp(Math.round(r + (nr - r) * t)) << 16 | clamp(Math.round(g + (ng - g) * t)) << 8
                | clamp(Math.round(b + (nb - b) * t));
    }

    /** A colour that must NOT follow the theme (pictures, the user's own colours). */
    public static Color raw(int argb) { return new Color(argb, true); }

    private static int clamp(int v) { return Math.max(0, Math.min(255, v)); }
    private static float[] identity() { return new float[] {1, 0, 0, 0, 1, 0, 0, 0, 1}; }

    /** The CSS filter hue-rotate() matrix (same as the client). */
    static float[] hueRotate(float deg) {
        double a = Math.toRadians(deg), cos = Math.cos(a), sin = Math.sin(a);
        return new float[] {
                (float) (.213 + cos * .787 - sin * .213), (float) (.715 - cos * .715 - sin * .715), (float) (.072 - cos * .072 + sin * .928),
                (float) (.213 - cos * .213 + sin * .143), (float) (.715 + cos * .285 + sin * .140), (float) (.072 - cos * .072 - sin * .283),
                (float) (.213 - cos * .213 - sin * .787), (float) (.715 - cos * .715 + sin * .715), (float) (.072 + cos * .928 + sin * .072)};
    }

    // ------------------------------------------------------------------ palette (design CSS, purple base)

    public static final int BG = 0xFF12072B, INK = 0xFFFFFFFF, TEXT = 0xFFE6DEFB, SUB = 0xFFD6CCF7, MUTED = 0xFFB9A8F5,
            ACCENT = 0xFF7C3AED, ACCENT_LIGHT = 0xFFA78BFA, ACCENT_PALE = 0xFFC4B5FD, DEEP = 0xFF1A0B3D, CHIP = 0xB81A0B3D,
            INPUT = 0x8C0A031C, BORDER = 0x33FFFFFF, DANGER = 0xFFFF8AA0;

    public static Color ink() { return c(INK); }
    public static Color text() { return c(TEXT); }
    public static Color sub() { return c(SUB); }
    public static Color muted() { return c(MUTED); }
    public static Color accent() { return c(ACCENT); }
    public static Color accentLight() { return c(ACCENT_LIGHT); }

    // ------------------------------------------------------------------ fonts

    /** Font choices: the client's families (heading font = Unbounded, always). Default Manrope (the designs). */
    public static final List<String> FONTS = List.of("Manrope", "Inter", "Inter Display", "Montserrat", "Poppins", "Roboto",
            "Roboto Condensed", "JetBrains Mono", "Fredoka", "Baloo", "Nunito", "Quicksand", "Comfortaa", "Rubik", "Orbitron",
            "Righteous", "Bangers", "Pacifico", "Press Start 2P");
    private static final Map<String, String> FILES = Map.ofEntries(Map.entry("Manrope", "manrope"), Map.entry("Inter", "inter"),
            Map.entry("Inter Display", "inter_display"), Map.entry("Montserrat", "montserrat"), Map.entry("Poppins", "poppins"),
            Map.entry("Roboto", "roboto"), Map.entry("Roboto Condensed", "roboto_condensed"), Map.entry("JetBrains Mono", "jetbrains_mono"),
            Map.entry("Fredoka", "fredoka"), Map.entry("Baloo", "baloo2"), Map.entry("Nunito", "nunito"), Map.entry("Quicksand", "quicksand"),
            Map.entry("Comfortaa", "comfortaa"), Map.entry("Rubik", "rubik"), Map.entry("Orbitron", "orbitron"),
            Map.entry("Righteous", "righteous"), Map.entry("Bangers", "bangers"), Map.entry("Pacifico", "pacifico"),
            Map.entry("Press Start 2P", "pressstart2p"), Map.entry("Unbounded", "unbounded"));

    private static String font = "Manrope";
    private static final Map<String, String[]> FAMILY = new java.util.HashMap<>();   // choice -> {regular family, bold family}
    private static final Map<String, Font> DERIVED = new java.util.concurrent.ConcurrentHashMap<>();

    public static String font() { return font; }
    public static void setFont(String name) { font = FONTS.contains(name) ? name : "Manrope"; DERIVED.clear(); }

    /** Registers the bundled font files once; returns {regular, bold} family names (null when missing). */
    private static String[] families(String choice) {
        return FAMILY.computeIfAbsent(choice, k -> {
            String key = FILES.get(k);
            String[] out = new String[2];
            if (key == null) return out;
            for (int i = 0; i < 2; i++) {
                try (InputStream in = Glass.class.getResourceAsStream("/assets/fonts/" + key + (i == 0 ? "_regular" : "_bold") + ".ttf")) {
                    if (in == null) continue;
                    Font f = Font.createFont(Font.TRUETYPE_FONT, in);
                    GraphicsEnvironment.getLocalGraphicsEnvironment().registerFont(f);
                    out[i] = f.getFamily();
                } catch (Exception ignored) { }
            }
            return out;
        });
    }

    /**
     * The body font at {@code size} px, bold when {@code bold}. Made through Swing's style context, so characters the
     * bundled (Latin) cut does not have fall back to a system font instead of boxes.
     */
    public static Font body(boolean bold, float size) { return make(font, bold, size); }

    /** The heading font (Unbounded, the client's heading font). */
    public static Font head(boolean bold, float size) { return make("Unbounded", bold, size); }

    private static Font make(String choice, boolean bold, float size) {
        return DERIVED.computeIfAbsent(choice + (bold ? "#b" : "#r") + size, k -> {
            String[] fam = families(choice);
            String name = bold && fam[1] != null ? fam[1] : fam[0];
            Font f;
            if (name == null) f = new Font("Segoe UI", bold ? Font.BOLD : Font.PLAIN, Math.round(size));
            else f = javax.swing.text.StyleContext.getDefaultStyleContext().getFont(name, Font.PLAIN, Math.round(size));
            return f.deriveFont(size);
        });
    }

    // ------------------------------------------------------------------ helpers

    public static Graphics2D aa(Graphics g0) {
        Graphics2D g = (Graphics2D) g0.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        // even letter spacing (whole-pixel rounding of every advance made some letters touch and others drift apart)
        g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        return g;
    }

    // ------------------------------------------------------------------ picture cache
    //
    // The look is built from gradients, soft shadows and anti-aliased shapes. The launcher draws with Java's software
    // renderer (-Dsun.java2d.d3d=false), which recomputes those pixel by pixel on every repaint: the window backdrop alone
    // took 20 ms a frame (measured 2026-12-12), so scrolling and hover fades could not keep up. Each piece is now drawn ONCE
    // per size, at the screen's real pixel scale, into a picture that later frames only copy. Theme changes clear it.
    // Making a picture for a NEW size must be quick too (a window that is maximized or resized meets new sizes): shadows are
    // built from one small picture stretched in the middle, highlights are cut with shapes instead of full-size layers.

    private interface Painter { void paint(Graphics2D g, BufferedImage image); }

    private static final long CACHE_LIMIT = 16_000_000L;                  // pixels kept (about 64 MB)
    private static final LinkedHashMap<String, BufferedImage> CACHE = new LinkedHashMap<>(128, .75f, true);
    private static long cachedPixels;
    private static boolean live;

    /**
     * Live mode, while a window edge is being dragged: every mouse move is a new size, and drawing plus keeping a big
     * picture for each passing size cost more than it saved and pushed the useful pictures out. In live mode big pieces
     * are painted the quick way and not kept; when it is turned off the caller repaints once at the final size.
     */
    public static void setLive(boolean on) { live = on; }

    /**
     * Draws a w x h piece at (x, y), with {@code pad} extra room around it, from a cached picture. When this size is not
     * cached yet, {@code painter} draws the piece at (0, 0) in user units into a new picture first. Returns false (nothing
     * drawn) when a picture cannot stand in (rotated or sheared graphics, printing, very large, or a big new size in live
     * mode): the caller paints directly.
     */
    private static boolean cached(Graphics2D g, String key, float x, float y, float w, float h, float pad, boolean opaque,
                                  Painter painter) {
        long[] at = device(g, x, y, w, h, pad);
        if (at == null) return false;
        long left = at[0], top = at[1];
        int dw = (int) at[2], dh = (int) at[3];
        if (dw <= 0 || dh <= 0) return true;
        if ((long) dw * dh > 6_000_000L) return false;
        String full = key + '|' + dw + 'x' + dh + '|' + Math.round(w * 4) + ',' + Math.round(h * 4) + '|' + theme;
        BufferedImage image = kept(full);
        if (image == null) {
            if (live && (long) dw * dh > 250_000L) return false;
            image = picture(full, dw, dh, w, h, pad, opaque, painter);
        }
        Graphics2D d = (Graphics2D) g.create();
        d.setTransform(AffineTransform.getTranslateInstance(left, top));     // whole screen pixels: copied 1:1, never resampled
        d.drawImage(image, 0, 0, null);
        d.dispose();
        return true;
    }

    /** Paints one piece at (0, 0) in user units (see {@link #piece}). */
    public interface Piece { void paint(Graphics2D g); }

    /**
     * Public door to the picture cache for other packages (the deck toolkit): draws a w x h piece at (x, y), with
     * {@code pad} extra room around it for glows, from a picture kept per size and theme. {@code key} must name
     * everything that changes the look (colours, radius, state). When a picture cannot stand in, the piece is painted
     * directly, so the call always draws.
     */
    public static void piece(Graphics2D g, String key, float x, float y, float w, float h, float pad, Piece piece) {
        if (cached(g, key, x, y, w, h, pad, false, (p, image) -> piece.paint(p))) return;
        Graphics2D d = (Graphics2D) g.create();
        d.translate(x, y);
        piece.paint(d);
        d.dispose();
    }

    /** Same as {@link #piece} for a piece that fills its whole box (no transparency): a little faster to copy. */
    public static void opaquePiece(Graphics2D g, String key, float x, float y, float w, float h, Piece piece) {
        if (cached(g, key, x, y, w, h, 0, true, (p, image) -> { piece.paint(p); dither(image); })) return;
        Graphics2D d = (Graphics2D) g.create();
        d.translate(x, y);
        piece.paint(d);
        d.dispose();
    }

    /**
     * Where the piece (x, y, w, h) plus {@code pad} lands in screen pixels: {left, top, width, height}, or null when the
     * graphics are rotated, sheared, flipped or a printer.
     */
    private static long[] device(Graphics2D g, float x, float y, float w, float h, float pad) {
        AffineTransform t = g.getTransform();
        if ((t.getType() & ~(AffineTransform.TYPE_TRANSLATION | AffineTransform.TYPE_UNIFORM_SCALE
                | AffineTransform.TYPE_GENERAL_SCALE)) != 0 || t.getScaleX() <= 0 || t.getScaleY() <= 0) return null;
        GraphicsConfiguration config = g.getDeviceConfiguration();
        if (config != null && config.getDevice().getType() == GraphicsDevice.TYPE_PRINTER) return null;
        double sx = t.getScaleX(), sy = t.getScaleY();
        long left = Math.round(t.getTranslateX() + (x - pad) * sx), top = Math.round(t.getTranslateY() + (y - pad) * sy);
        long dw = Math.round(t.getTranslateX() + (x + w + pad) * sx) - left;
        long dh = Math.round(t.getTranslateY() + (y + h + pad) * sy) - top;
        return new long[] {left, top, dw, dh};
    }

    private static BufferedImage kept(String full) {
        synchronized (CACHE) { return CACHE.get(full); }
    }

    /** Draws a new picture of dw x dh screen pixels for a w x h piece (plus pad) and keeps it. */
    private static BufferedImage picture(String full, int dw, int dh, float w, float h, float pad, boolean opaque,
                                         Painter painter) {
        BufferedImage image = new BufferedImage(dw, dh, opaque ? BufferedImage.TYPE_INT_RGB : BufferedImage.TYPE_INT_ARGB_PRE);
        Graphics2D p = image.createGraphics();
        quality(p);
        p.scale(dw / (double) (w + 2 * pad), dh / (double) (h + 2 * pad));
        p.translate(pad, pad);
        painter.paint(p, image);
        p.dispose();
        synchronized (CACHE) {
            if (CACHE.put(full, image) == null) cachedPixels += (long) dw * dh;
            var oldest = CACHE.entrySet().iterator();
            while (cachedPixels > CACHE_LIMIT && oldest.hasNext()) {
                BufferedImage old = oldest.next().getValue();
                if (old == image) continue;
                cachedPixels -= (long) old.getWidth() * old.getHeight();
                oldest.remove();
            }
        }
        return image;
    }

    private static void quality(Graphics2D g) {
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g.setRenderingHint(RenderingHints.KEY_COLOR_RENDERING, RenderingHints.VALUE_COLOR_RENDER_QUALITY);
    }

    /**
     * Draws {@code stroke} (1 px wide) in {@code colour}, cut to {@code inside}. The cut is made on the shapes themselves,
     * so its edge is anti-aliased like any other edge. (Graphics.clip() cuts with a hard edge, which left jagged steps where
     * the highlights meet the rounded corners; 0.1.176 cut with a full-size layer instead, which was slow for big panels.)
     */
    private static void strokeInside(Graphics2D g, Shape stroke, Color colour, Shape inside) {
        java.awt.geom.Area area = new java.awt.geom.Area(new BasicStroke(1f).createStrokedShape(stroke));
        area.intersect(new java.awt.geom.Area(inside));
        g.setColor(colour);
        g.fill(area);
    }

    /** Like {@link #strokeInside} for a filled area (the gloss). */
    private static void fillInside(Graphics2D g, Shape area, Paint paint, Shape inside) {
        java.awt.geom.Area cut = new java.awt.geom.Area(area);
        cut.intersect(new java.awt.geom.Area(inside));
        g.setPaint(paint);
        g.fill(cut);
    }

    // ------------------------------------------------------------------ painters

    /** The window backdrop: three soft radial colour blobs over #12072b, then the rgba(10,2,30,.35) veil. */
    public static void backdrop(Graphics2D g, int w, int h) {
        if (cached(g, "backdrop", 0, 0, w, h, 0, true, (p, image) -> {
            // the blobs are soft, so they are drawn at a quarter size and scaled up (much faster), then +-1/255 of noise
            // hides the bands 8-bit colour leaves in dark gradients
            // (smoothly to half size, then pixel-doubled: the noise hides the 2 x 2 steps and it is 3x faster)
            int iw = image.getWidth(), ih = image.getHeight();
            BufferedImage half = new BufferedImage(Math.max(1, iw / 2), Math.max(1, ih / 2), BufferedImage.TYPE_INT_RGB);
            Graphics2D s = half.createGraphics();
            s.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            s.drawImage(quarter(w, h, iw, ih), 0, 0, half.getWidth(), half.getHeight(), null);
            s.dispose();
            Graphics2D d = image.createGraphics();
            d.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
            d.drawImage(half, 0, 0, iw, ih, null);
            d.dispose();
            dither(image);
        })) return;
        long[] at = live ? device(g, 0, 0, w, h, 0) : null;
        if (at == null || at[2] <= 0 || at[3] <= 0) {
            paintBackdrop(g, w, h);
            return;
        }
        // live resizing: the quarter-size picture stretched straight onto the window, not kept (about 5 ms instead of 40)
        Graphics2D d = (Graphics2D) g.create();
        d.setTransform(AffineTransform.getTranslateInstance(at[0], at[1]));
        d.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
        d.drawImage(quarter(w, h, (int) at[2], (int) at[3]), 0, 0, (int) at[2], (int) at[3], null);
        d.dispose();
    }

    /** The backdrop of a w x h window drawn at a quarter of {@code iw} x {@code ih} screen pixels. */
    private static BufferedImage quarter(int w, int h, int iw, int ih) {
        BufferedImage small = new BufferedImage(Math.max(1, iw / 4), Math.max(1, ih / 4), BufferedImage.TYPE_INT_RGB);
        Graphics2D s = small.createGraphics();
        quality(s);
        s.scale(small.getWidth() / (double) w, small.getHeight() / (double) h);
        paintBackdrop(s, w, h);
        s.dispose();
        return small;
    }

    private static void paintBackdrop(Graphics2D g, int w, int h) {
        g.setColor(mono ? new Color(0xFF07070A, true) : c(BG));
        g.fillRect(0, 0, w, h);
        blob(g, w * .18f, h * .12f, 900, 600, 0xFF7C3AED, w, h);
        blob(g, w * .88f, h * .20f, 800, 600, 0xFFC026D3, w, h);
        blob(g, w * .60f, h * 1.0f, 900, 700, 0xFF4338CA, w, h);
        g.setColor(c(0x590A021E));
        g.fillRect(0, 0, w, h);
    }

    /** -1, 0 or +1 per pixel, the same pattern every time. */
    private static final byte[] NOISE = new byte[1 << 16];
    static {
        int seed = 0x2545F491;
        for (int i = 0; i < NOISE.length; i++) {
            seed ^= seed << 13;
            seed ^= seed >>> 17;
            seed ^= seed << 5;
            NOISE[i] = (byte) ((seed & 1) - (seed >>> 1 & 1));
        }
    }

    /** Adds -1, 0 or +1 to every pixel's brightness, which breaks up colour banding. */
    private static void dither(BufferedImage image) {
        if (!(image.getRaster().getDataBuffer() instanceof java.awt.image.DataBufferInt buffer)) return;
        int[] data = buffer.getData();
        for (int i = 0; i < data.length; i++) {
            int n = NOISE[i & 0xFFFF];
            if (n == 0) continue;
            int p = data[i];
            int r = (p >> 16 & 255) + n, gr = (p >> 8 & 255) + n, b = (p & 255) + n;
            if (((r | gr | b) & ~255) != 0) {
                r = Math.max(0, Math.min(255, r));
                gr = Math.max(0, Math.min(255, gr));
                b = Math.max(0, Math.min(255, b));
            }
            data[i] = p & 0xFF000000 | r << 16 | gr << 8 | b;
        }
    }

    private static void blob(Graphics2D g, float cx, float cy, float rw, float rh, int argb, int w, int h) {
        if (mono) argb = (argb & 0xFFFFFF) | 0x30 << 24;   // Black: the glow blobs stay faint, so the window reads black
        Color full = c(argb), clear = new Color(full.getRed(), full.getGreen(), full.getBlue(), 0);
        Graphics2D b = (Graphics2D) g.create();
        b.translate(cx, cy);
        b.scale(1, rh / rw);
        b.setPaint(new RadialGradientPaint(new Point2D.Float(0, 0), rw * .6f, new float[] {0f, 1f}, new Color[] {full, clear}));
        b.fillOval((int) -rw, (int) -rw, (int) (2 * rw), (int) (2 * rw));
        b.dispose();
    }

    /** A soft drop shadow under a rounded rectangle: a real (blurred) shadow, drawn once per size. */
    public static void shadow(Graphics2D g, float x, float y, float w, float h, float r, float dy, float blur, int argb) {
        // a coloured glow (the violet around a button, a selected tile) is drawn fainter than asked, so it reads as soft
        // light; dark shadows are drawn as asked. Its reach stays the same: a button's glow must fit the room around it.
        if (Math.max(argb >> 16 & 255, Math.max(argb >> 8 & 255, argb & 255)) >= 0x60) {
            argb = Math.round((argb >>> 24) * .55f) << 24 | argb & 0xFFFFFF;
        }
        // animated glows change their strength every frame: 32 steps are plenty and keep the cache small
        int a = argb >>> 24;
        if (a == 0) return;
        argb = Math.max(8, Math.min(255, Math.round(a / 8f) * 8)) << 24 | argb & 0xFFFFFF;
        int colour = argb;
        float pad = blur + Math.abs(dy) + 2;
        String key = "shadow|" + Math.round(r * 4) + '|' + Math.round(dy * 4) + '|' + Math.round(blur * 4) + '|'
                + Integer.toHexString(argb);
        if (stretched(g, key, x, y, w, h, r, dy, blur, pad, colour)) return;
        if (!cached(g, key, x, y, w, h, pad, false, (p, image) -> softShadow(p, image, w, h, r, dy, blur, colour))) {
            layeredShadow(g, x, y, w, h, r, dy, blur, colour);
        }
    }

    /**
     * Big shadows: away from the rounded corners every row (and every column) of a blurred rectangle's shadow is the same.
     * So one small shadow is drawn (a square just big enough for the corners) and its middle row and column are stretched
     * to the real size. Costs the same for a window-sized panel as for a button, at any new size.
     */
    private static boolean stretched(Graphics2D g, String key, float x, float y, float w, float h, float r, float dy,
                                     float blur, float pad, int colour) {
        float corner = r + blur * .16f + blur / 2f + 4;       // corner curve + grow + blur reach, with room to spare
        float side = 2 * corner + 8;                          // template shape: corners plus a short straight middle
        if (w < side + 4 || h < side + 4) return false;
        long[] at = device(g, x, y, w, h, pad), small = device(g, 0, 0, side, side, pad);
        if (at == null || small == null || at[2] <= 0 || at[3] <= 0) return at != null;
        int tw = (int) small[2], th = (int) small[3];
        String full = key + "|tpl|" + tw + 'x' + th + '|' + Math.round(side * 4) + '|' + theme;
        BufferedImage tpl = kept(full);
        if (tpl == null) tpl = picture(full, tw, th, side, side, pad, false, (p, image) -> softShadow(p, image, side, side, r, dy, blur, colour));
        double sx = tw / (double) (side + 2 * pad), sy = th / (double) (side + 2 * pad);
        int mx = (int) Math.round((pad + side / 2) * sx);
        int my = (int) Math.round((pad + dy + blur / 4 + side / 2) * sy);
        int dw = (int) at[2], dh = (int) at[3];
        if (mx <= 0 || my <= 0 || mx >= tw - 1 || my >= th - 1 || dw < tw || dh < th) return false;
        int[] dx = {0, mx, dw - (tw - mx - 1), dw}, sxs = {0, mx, mx + 1, tw};
        int[] dyy = {0, my, dh - (th - my - 1), dh}, sys = {0, my, my + 1, th};
        Graphics2D d = (Graphics2D) g.create();
        d.setTransform(AffineTransform.getTranslateInstance(at[0], at[1]));
        d.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
        for (int i = 0; i < 3; i++) {
            for (int j = 0; j < 3; j++) {
                if (dx[i + 1] > dx[i] && dyy[j + 1] > dyy[j]) {
                    d.drawImage(tpl, dx[i], dyy[j], dx[i + 1], dyy[j + 1], sxs[i], sys[j], sxs[i + 1], sys[j + 1], null);
                }
            }
        }
        d.dispose();
        return true;
    }

    /**
     * True when the area being painted reaches outside the box (x, y, w, h), so a glow around the box can be seen. A
     * button that paints its own glow inside its own bounds has no room for it: the glow then only tints the four corner
     * gaps, which showed as light square corners, so it is left out.
     */
    public static boolean roomAround(Graphics2D g, float x, float y, float w, float h) {
        Rectangle clip = g.getClipBounds();
        return clip == null || clip.x < x - 1 || clip.y < y - 1 || clip.x + clip.width > x + w + 1
                || clip.y + clip.height > y + h + 1;
    }

    /** The old shadow (8 stacked translucent shapes): only used where a cached picture cannot be drawn. */
    private static void layeredShadow(Graphics2D g, float x, float y, float w, float h, float r, float dy, float blur, int argb) {
        int layers = 8;
        int a = argb >>> 24;
        for (int i = layers; i >= 1; i--) {
            float grow = blur * i / layers;
            int la = Math.max(1, Math.round(a * .22f / layers * (layers - i + 1)));
            g.setColor(new Color(themed(argb) & 0xFFFFFF | la << 24, true));
            g.fill(new RoundRectangle2D.Float(x - grow / 2, y + dy - grow / 2 + blur / 4, w + grow, h + grow, (r + grow) * 2, (r + grow) * 2));
        }
    }

    /**
     * Same strength and reach as {@link #layeredShadow} (the darkest part is what its 8 layers add up to, it ends about
     * blur/2 outside the shape, moved down by dy + blur/4), but as one smooth Gaussian-like fade instead of 8 steps.
     */
    private static void softShadow(Graphics2D p, BufferedImage image, float w, float h, float r, float dy, float blur, int argb) {
        int a = argb >>> 24;
        double keep = 1;
        for (int i = 1; i <= 8; i++) keep *= 1 - Math.max(1, Math.round(a * .22f / 8 * i)) / 255.0;
        double peak = 1 - keep;
        int iw = image.getWidth(), ih = image.getHeight();
        BufferedImage mask = new BufferedImage(iw, ih, BufferedImage.TYPE_INT_ARGB);
        Graphics2D m = mask.createGraphics();
        quality(m);
        m.setTransform(p.getTransform());
        float grow = blur * .16f;
        m.setColor(Color.WHITE);
        m.fill(new RoundRectangle2D.Float(-grow, dy + blur / 4 - grow, w + 2 * grow, h + 2 * grow, (r + grow) * 2, (r + grow) * 2));
        m.dispose();
        int[] alpha = new int[iw * ih];
        int[] pixels = mask.getRaster().getPixels(0, 0, iw, ih, (int[]) null);
        for (int i = 0; i < alpha.length; i++) alpha[i] = pixels[i * 4 + 3];
        double sigma = Math.max(.5, blur / 6.0 * p.getTransform().getScaleX());
        int radius = (int) Math.max(1, Math.round((Math.sqrt(4 * sigma * sigma + 1) - 1) / 2));
        int[] tmp = new int[alpha.length];
        for (int pass = 0; pass < 3; pass++) {
            boxBlur(alpha, tmp, iw, ih, radius, true);
            boxBlur(tmp, alpha, iw, ih, radius, false);
        }
        int rgb = themed(argb) & 0xFFFFFF, cr = rgb >> 16 & 255, cg = rgb >> 8 & 255, cb = rgb & 255;
        int[] out = new int[alpha.length];
        for (int i = 0; i < out.length; i++) {
            int al = (int) Math.round(alpha[i] * peak);
            if (al <= 0) continue;
            out[i] = al << 24 | (cr * al / 255) << 16 | (cg * al / 255) << 8 | cb * al / 255;
        }
        image.getRaster().setDataElements(0, 0, iw, ih, out);
    }

    /** One pass of a box blur along rows (horizontal) or columns, values outside the picture count as 0. */
    private static void boxBlur(int[] in, int[] out, int w, int h, int r, boolean horizontal) {
        int size = 2 * r + 1;
        int lines = horizontal ? h : w, length = horizontal ? w : h;
        for (int line = 0; line < lines; line++) {
            int base = horizontal ? line * w : line, step = horizontal ? 1 : w;
            int sum = 0;
            for (int i = 0; i <= r && i < length; i++) sum += in[base + i * step];
            for (int i = 0; i < length; i++) {
                out[base + i * step] = sum / size;
                int add = i + r + 1, drop = i - r;
                if (add < length) sum += in[base + add * step];
                if (drop >= 0) sum -= in[base + drop * step];
            }
        }
    }

    /** The .glass panel: diagonal light gradient, 1px light border, inset top light, drop shadow. {@code tint} 0 = default. */
    public static void glass(Graphics2D g, float x, float y, float w, float h, float r, boolean dark, boolean shadow) {
        if (shadow) shadow(g, x, y, w, h, r, 12, 30, 0x730A021E);
        if (!cached(g, "glass|" + dark + '|' + Math.round(r * 4), x, y, w, h, 1, false,
                (p, image) -> glassFace(p, 0, 0, w, h, r, dark))) {
            glassFace(g, x, y, w, h, r, dark);
        }
    }

    private static void glassFace(Graphics2D g, float x, float y, float w, float h, float r, boolean dark) {
        RoundRectangle2D shape = new RoundRectangle2D.Float(x, y, w, h, r * 2, r * 2);
        if (dark) {
            g.setPaint(new GradientPaint(x, y, c(0x9928125A), x + w * .35f, y + h, c(0xB3160934)));
        } else {
            g.setPaint(new LinearGradientPaint(new Point2D.Float(x, y), new Point2D.Float(x + w * .35f, y + h),
                    new float[] {0f, .45f, 1f}, new Color[] {c(0x29FFFFFF), c(0x0DFFFFFF), c(0x14A078FF)}));
        }
        g.fill(shape);
        g.setColor(c(0x33FFFFFF));
        g.setStroke(new BasicStroke(1f));
        g.draw(new RoundRectangle2D.Float(x + .5f, y + .5f, w - 1, h - 1, r * 2 - 1, r * 2 - 1));
        // inset 0 1px 0 rgba(255,255,255,.45): a light line just inside the top edge
        Shape light = new RoundRectangle2D.Float(x + .5f, y + 1.5f, w - 1, h - 2, r * 2 - 1, r * 2 - 1);
        strokeInside(g, light, c(0x59FFFFFF), shape);
    }

    /** The .gloss highlight: the top 48% fades from white .22 to clear, inside the rounded shape. */
    public static void gloss(Graphics2D g, float x, float y, float w, float h, float r) {
        if (!cached(g, "gloss|" + Math.round(r * 4), x, y, w, h, 1, false, (p, image) -> glossFace(p, 0, 0, w, h, r))) {
            glossFace(g, x, y, w, h, r);
        }
    }

    private static void glossFace(Graphics2D g, float x, float y, float w, float h, float r) {
        Shape shape = new RoundRectangle2D.Float(x, y, w, h, r * 2, r * 2);
        Paint paint = new GradientPaint(x, y, new Color(255, 255, 255, 56), x, y + h * .48f, new Color(255, 255, 255, 0));
        Rectangle area = new Rectangle((int) x, (int) y, (int) Math.ceil(w), (int) Math.ceil(h * .48f) + 1);
        fillInside(g, area, paint, shape);
    }

    /** The .pri button face: 145deg #a78bfa -> #7c3aed, light border, glow, gloss. */
    public static void primary(Graphics2D g, float x, float y, float w, float h, float r, float hover, boolean enabled) {
        if (!night && enabled && roomAround(g, x, y, w, h)) shadow(g, x, y, w, h, r, 6, 22, 0x8C7C3AED);
        if (!cached(g, "primary|" + enabled + '|' + Math.round(r * 4), x, y, w, h, 1, false,
                (p, image) -> primaryFace(p, 0, 0, w, h, r, enabled))) {
            primaryFace(g, x, y, w, h, r, enabled);
        }
        if (hover > 0 && enabled) {
            g.setColor(new Color(255, 255, 255, Math.round(38 * hover)));
            g.fill(new RoundRectangle2D.Float(x, y, w, h, r * 2, r * 2));
        }
    }

    private static void primaryFace(Graphics2D g, float x, float y, float w, float h, float r, boolean enabled) {
        // Nightfall: the labels on these are white, so the face is a raised grey-navy, not the violet
        g.setPaint(night ? new GradientPaint(x, y, raw(0xFF2C3042), x, y + h, raw(0xFF222636))
                : new GradientPaint(x, y, c(0xFFA78BFA), x + w * .55f, y + h, c(0xFF7C3AED)));
        g.fill(new RoundRectangle2D.Float(x, y, w, h, r * 2, r * 2));
        if (!night) glossFace(g, x, y, w, h, r);
        g.setColor(c(0x66FFFFFF));
        g.setStroke(new BasicStroke(1f));
        g.draw(new RoundRectangle2D.Float(x + .5f, y + .5f, w - 1, h - 1, r * 2 - 1, r * 2 - 1));
        if (!enabled) {
            g.setColor(c(0x8C12072B));
            g.fill(new RoundRectangle2D.Float(x, y, w, h, r * 2, r * 2));
        }
    }

    /** A selected item (nav entry, tab, settings section): the design's .navi.on / .tab.on face. */
    public static void selected(Graphics2D g, float x, float y, float w, float h, float r) {
        if (!cached(g, "selected|" + Math.round(r * 4), x, y, w, h, 1, false, (p, image) -> selectedFace(p, 0, 0, w, h, r))) {
            selectedFace(g, x, y, w, h, r);
        }
    }

    private static void selectedFace(Graphics2D g, float x, float y, float w, float h, float r) {
        g.setPaint(night ? raw(0xFF242735) : new GradientPaint(x, y, c(0x66A78BFA), x + w * .35f, y + h, c(0x407C3AED)));
        Shape shape = new RoundRectangle2D.Float(x, y, w, h, r * 2, r * 2);
        g.fill(shape);
        g.setColor(c(0x4DFFFFFF));
        g.setStroke(new BasicStroke(1f));
        g.draw(new RoundRectangle2D.Float(x + .5f, y + .5f, w - 1, h - 1, r * 2 - 1, r * 2 - 1));
        strokeInside(g, new java.awt.geom.Line2D.Float(x + r, y + 1.5f, x + w - r, y + 1.5f), c(0x59FFFFFF), shape);
    }

    /** A chip (.chip): dark rounded label background with a light border. */
    public static void chip(Graphics2D g, float x, float y, float w, float h) {
        g.setColor(c(CHIP));
        g.fill(new RoundRectangle2D.Float(x, y, w, h, 16, 16));
        g.setColor(c(0x33FFFFFF));
        g.draw(new RoundRectangle2D.Float(x + .5f, y + .5f, w - 1, h - 1, 15, 15));
    }

    /** An input field face (.inp): dark translucent fill, light border; accent border when focused. */
    public static void input(Graphics2D g, float x, float y, float w, float h, float r, boolean focused) {
        g.setColor(c(INPUT));
        g.fill(new RoundRectangle2D.Float(x, y, w, h, r * 2, r * 2));
        g.setColor(focused ? c(0xCCC4B5FD) : c(0x33FFFFFF));
        g.setStroke(new BasicStroke(focused ? 1.5f : 1f));
        g.draw(new RoundRectangle2D.Float(x + .5f, y + .5f, w - 1, h - 1, r * 2 - 1, r * 2 - 1));
        g.setStroke(new BasicStroke(1f));
    }

    /** Hover / press overlay for any rounded control. */
    public static void hover(Graphics2D g, float x, float y, float w, float h, float r, float amount) {
        if (amount <= 0) return;
        g.setColor(new Color(255, 255, 255, Math.round(26 * amount)));
        g.fill(new RoundRectangle2D.Float(x, y, w, h, r * 2, r * 2));
    }
}
