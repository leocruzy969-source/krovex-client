package com.krovex.launcher.ui;

import java.awt.*;
import java.awt.geom.Point2D;
import java.awt.geom.RoundRectangle2D;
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

    /** Theme name -> hue rotation in degrees (Monochrome = greyscale). Order = the order in Settings. */
    public static final Map<String, Integer> THEMES = new LinkedHashMap<>();
    static {
        THEMES.put("Krovex Purple", 0);
        THEMES.put("Krovex Green", -182);
        THEMES.put("Black", 0);
    }
    /** The dot colour shown for each theme in the picker (the design's swatches, raw). */
    public static final Map<String, Integer> THEME_DOTS = Map.of("Krovex Purple", 0xFF7C3AED, "Krovex Green", 0xFF6FCB2E,
            "Black", 0xFF1A1A1A);

    private static String theme = "Krovex Purple";
    private static boolean mono;
    private static float[] matrix = identity();
    private static final List<Runnable> LISTENERS = new ArrayList<>();

    public static String theme() { return theme; }

    public static void setTheme(String name) {
        if (!THEMES.containsKey(name)) name = "Krovex Purple";
        theme = name;
        mono = name.equals("Black");
        int deg = THEMES.get(name);
        matrix = deg == 0 ? identity() : hueRotate(deg);
        COLOR_CACHE.clear();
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
        float[] m = matrix;
        int nr = clamp(Math.round(m[0] * r + m[1] * g + m[2] * b)), ng = clamp(Math.round(m[3] * r + m[4] * g + m[5] * b)),
                nb = clamp(Math.round(m[6] * r + m[7] * g + m[8] * b));
        return a << 24 | nr << 16 | ng << 8 | nb;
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

    // ------------------------------------------------------------------ painters

    public static Graphics2D aa(Graphics g0) {
        Graphics2D g = (Graphics2D) g0.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        return g;
    }

    /** The window backdrop: three soft radial colour blobs over #12072b, then the rgba(10,2,30,.35) veil. */
    public static void backdrop(Graphics2D g, int w, int h) {
        g.setColor(mono ? new Color(0xFF07070A, true) : c(BG));
        g.fillRect(0, 0, w, h);
        blob(g, w * .18f, h * .12f, 900, 600, 0xFF7C3AED, w, h);
        blob(g, w * .88f, h * .20f, 800, 600, 0xFFC026D3, w, h);
        blob(g, w * .60f, h * 1.0f, 900, 700, 0xFF4338CA, w, h);
        g.setColor(c(0x590A021E));
        g.fillRect(0, 0, w, h);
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

    /** A soft drop shadow under a rounded rectangle (layers of translucent shapes). */
    public static void shadow(Graphics2D g, float x, float y, float w, float h, float r, float dy, float blur, int argb) {
        int layers = 8;
        int a = argb >>> 24;
        for (int i = layers; i >= 1; i--) {
            float grow = blur * i / layers;
            int la = Math.max(1, Math.round(a * .22f / layers * (layers - i + 1)));
            g.setColor(new Color(themed(argb) & 0xFFFFFF | la << 24, true));
            g.fill(new RoundRectangle2D.Float(x - grow / 2, y + dy - grow / 2 + blur / 4, w + grow, h + grow, (r + grow) * 2, (r + grow) * 2));
        }
    }

    /** The .glass panel: diagonal light gradient, 1px light border, inset top light, drop shadow. {@code tint} 0 = default. */
    public static void glass(Graphics2D g, float x, float y, float w, float h, float r, boolean dark, boolean shadow) {
        if (shadow) shadow(g, x, y, w, h, r, 12, 30, 0x730A021E);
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
        Shape old = g.getClip();
        g.clip(shape);
        g.setColor(c(0x59FFFFFF));
        g.draw(new RoundRectangle2D.Float(x + .5f, y + 1.5f, w - 1, h - 2, r * 2 - 1, r * 2 - 1));
        g.setClip(old);
    }

    /** The .gloss highlight: the top 48% fades from white .22 to clear, inside the rounded shape. */
    public static void gloss(Graphics2D g, float x, float y, float w, float h, float r) {
        Shape old = g.getClip();
        g.clip(new RoundRectangle2D.Float(x, y, w, h, r * 2, r * 2));
        g.setPaint(new GradientPaint(x, y, new Color(255, 255, 255, 56), x, y + h * .48f, new Color(255, 255, 255, 0)));
        g.fillRect((int) x, (int) y, (int) Math.ceil(w), (int) Math.ceil(h * .48f) + 1);
        g.setClip(old);
    }

    /** The .pri button face: 145deg #a78bfa -> #7c3aed, light border, glow, gloss. */
    public static void primary(Graphics2D g, float x, float y, float w, float h, float r, float hover, boolean enabled) {
        if (enabled) shadow(g, x, y, w, h, r, 6, 22, 0x8C7C3AED);
        g.setPaint(new GradientPaint(x, y, c(0xFFA78BFA), x + w * .55f, y + h, c(0xFF7C3AED)));
        g.fill(new RoundRectangle2D.Float(x, y, w, h, r * 2, r * 2));
        gloss(g, x, y, w, h, r);
        g.setColor(c(0x66FFFFFF));
        g.draw(new RoundRectangle2D.Float(x + .5f, y + .5f, w - 1, h - 1, r * 2 - 1, r * 2 - 1));
        if (hover > 0) {
            g.setColor(new Color(255, 255, 255, Math.round(38 * hover)));
            g.fill(new RoundRectangle2D.Float(x, y, w, h, r * 2, r * 2));
        }
        if (!enabled) {
            g.setColor(c(0x8C12072B));
            g.fill(new RoundRectangle2D.Float(x, y, w, h, r * 2, r * 2));
        }
    }

    /** A selected item (nav entry, tab, settings section): the design's .navi.on / .tab.on face. */
    public static void selected(Graphics2D g, float x, float y, float w, float h, float r) {
        g.setPaint(new GradientPaint(x, y, c(0x66A78BFA), x + w * .35f, y + h, c(0x407C3AED)));
        g.fill(new RoundRectangle2D.Float(x, y, w, h, r * 2, r * 2));
        g.setColor(c(0x4DFFFFFF));
        g.draw(new RoundRectangle2D.Float(x + .5f, y + .5f, w - 1, h - 1, r * 2 - 1, r * 2 - 1));
        Shape old = g.getClip();
        g.clip(new RoundRectangle2D.Float(x, y, w, h, r * 2, r * 2));
        g.setColor(c(0x59FFFFFF));
        g.drawLine((int) (x + r), (int) y + 1, (int) (x + w - r), (int) y + 1);
        g.setClip(old);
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
