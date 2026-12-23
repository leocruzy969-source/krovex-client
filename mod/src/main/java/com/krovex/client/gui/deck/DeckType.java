package com.krovex.client.gui.deck;

import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.font.FontRenderContext;
import java.awt.font.LineMetrics;
import java.awt.font.TextAttribute;
import java.awt.font.TextLayout;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.io.InputStream;
import java.text.AttributedString;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Real TTF text for the new Krovex menu (design/deck/PROMPT.md 3.3 "Text rules", section 11).
 *
 * <p>Engine: Java2D {@link TextLayout} on the bundled static cuts (assets/krovex-client/deck/fonts/), with
 * {@link TextAttribute#TRACKING} for the em letter spacing, kerning and ligatures on, and a
 * {@link FontRenderContext} with anti-aliasing and fractional metrics. Works with java.awt.headless=true (only Font,
 * TextLayout and BufferedImage are used; never Toolkit or windows).
 *
 * <p>MEASURING CHOICE: every width / advance is measured at the DESIGN size (style size in design px) with fractional
 * metrics, so layout never moves when the window (and s) changes. With fractional metrics and unhinted fonts the
 * advances are linear in the size, so this equals the physical advance / s to within float rounding. Text is
 * RASTERISED at the physical size (size * s) into a tight white-coverage ARGB picture and drawn through
 * {@link DeckGfx#image}; the colour is a tint, so colour / alpha changes never make new pictures.
 *
 * <p>SHARPNESS: the picture is padded by whole pixels and the glyph origin / baseline sit on integer pixels inside it.
 * DeckGfx snaps a picture's top-left to a whole physical pixel, so the text origin lands on a whole physical pixel
 * (within half a pixel of the exact design position, PROMPT 2 "snap text origins").
 *
 * <p>Vertical centring is the CSS half-leading model: baseline = centreY + (ascent - descent) / 2 with ascent and
 * descent from {@link Font#getLineMetrics} of the style's bundled font (hhea values), descent positive.
 *
 * <p>Characters the bundled font cannot show (CJK player names ...) are laid out with the Java logical font "Dialog"
 * for that run only (same size, weight and tracking), so they never draw as boxes and never crash.
 *
 * <p>Everything except {@link #draw}-family methods is plain Java2D and runs in a plain JVM (offline sheet test).
 */
public final class DeckType {
    private DeckType() {}

    /** The bundled cuts. */
    enum Face {
        INTER_400("inter-regular.ttf", Font.PLAIN),
        INTER_500("inter-medium.ttf", Font.PLAIN),
        INTER_600("inter-semibold.ttf", Font.BOLD),
        MONO_400("jetbrains-mono-regular.ttf", Font.PLAIN),
        MONO_500("jetbrains-mono-medium.ttf", Font.PLAIN),
        SERIF_ITALIC("instrument-serif-italic.ttf", Font.ITALIC),
        /** Poppins (OFL), only used by the new pause screen's P_* styles. */
        POPPINS_500("poppins-medium.ttf", Font.PLAIN),
        POPPINS_700("poppins-bold.ttf", Font.BOLD);

        final String file;
        /** Style of the logical fallback font when the file is missing / for characters it lacks. */
        final int awtStyle;
        final boolean mono;

        Face(String file, int awtStyle) {
            this.file = file;
            this.awtStyle = awtStyle;
            this.mono = file.startsWith("jetbrains");
        }
    }

    /** PROMPT 3.3 type scale. {@code line} = the "Line" column; NaN = "normal" / "n/a" = the font's natural height. */
    public enum Style {
        WORD_B(Face.INTER_600, 15.5f, -.03f, Float.NaN, false),
        WORD(Face.INTER_400, 15.5f, -.03f, Float.NaN, false),
        TAG_MONO(Face.MONO_500, 10f, .14f, 13.2f, true),
        TAG_SERIF(Face.SERIF_ITALIC, 17f, 0f, 17f, false),
        NAV(Face.INTER_400, 13.5f, -.01f, 16.35f, false),
        KEY_HINT(Face.MONO_400, 11f, 0f, 14.52f, false),
        EYEBROW(Face.MONO_400, 11f, .20f, 14.52f, true),
        HEADING(Face.INTER_500, 30f, -.04f, 31.5f, false),
        HEADING_EM(Face.SERIF_ITALIC, 30f, -.015f, 31.5f, false),
        PILL(Face.INTER_400, 13f, -.01f, Float.NaN, false),
        NAME(Face.INTER_500, 15.5f, -.025f, 20.15f, false),
        /** Line 19.5 on cards; the aside uses 20.15 (pass that yourself when stacking aside lines). */
        DESC(Face.INTER_400, 13f, -.01f, 19.5f, false),
        LABEL(Face.INTER_400, 12.5f, -.01f, 15.13f, false),
        VALUE(Face.MONO_400, 11.5f, 0f, 15.18f, false),
        COST(Face.MONO_400, 10f, .10f, 13.2f, true),
        CHIP(Face.MONO_400, 10f, .16f, 13.2f, true),
        PV_TITLE(Face.INTER_500, 17f, -.03f, 20.6f, false),
        WARN_TEXT(Face.INTER_400, 12f, -.01f, 18f, false),
        BUTTON(Face.INTER_500, 14f, -.015f, Float.NaN, false),
        FOOT(Face.INTER_400, 12f, -.01f, Float.NaN, false),
        NOTE(Face.INTER_400, 14f, -.01f, Float.NaN, false),

        // ---- new pause screen only (Poppins, sizes from the reference screen at 2000 x 1094 / 1.3675 design px)
        /** Top bar wordmark "KROVEX CLIENT". */
        P_WORD(Face.POPPINS_700, 16.5f, .13f, Float.NaN, true),
        /** Top bar username. */
        P_TOPNAME(Face.POPPINS_500, 12.5f, 0f, Float.NaN, false),
        /** Column label "SINGLEPLAYER" / "MULTIPLAYER". */
        P_EYEBROW(Face.POPPINS_500, 9.5f, .13f, Float.NaN, true),
        /** Column title (world / server). */
        P_TITLE(Face.POPPINS_500, 23f, -.01f, Float.NaN, false),
        /** Column sub-line ("88 online · 88 ms"). */
        P_SUB(Face.POPPINS_500, 12.5f, 0f, Float.NaN, false),
        /** Status line: bold word and grey word. */
        P_STATUS_B(Face.POPPINS_700, 10.5f, 0f, Float.NaN, false),
        P_STATUS(Face.POPPINS_500, 10.5f, 0f, Float.NaN, false),
        /** "Back to Game". */
        P_BACK(Face.POPPINS_500, 19f, 0f, Float.NaN, false),
        /** Column rows and the exit button. */
        P_ROW(Face.POPPINS_500, 15f, 0f, Float.NaN, false),
        /** Card title (song, FPS, name). */
        P_CARD_T(Face.POPPINS_500, 13f, 0f, Float.NaN, false),
        /** Card sub-line (artist, "You"). */
        P_CARD_S(Face.POPPINS_500, 10.5f, 0f, Float.NaN, false),
        /** Small card text (song times, "CPU"). */
        P_SMALL(Face.POPPINS_500, 9f, 0f, Float.NaN, false),
        /** Name card above the model. */
        P_NC_NAME(Face.POPPINS_700, 12f, 0f, Float.NaN, false),
        P_NC_SUB(Face.POPPINS_500, 10.5f, 0f, Float.NaN, false),

        // ---- Dock pause screen only (design/pause-4/mock.html at 1920 x 1080 / 1.35 design px; _L = small windows)
        /** World / server name; the longest one that fits is used. */
        D_TITLE(Face.INTER_600, 60.5f, -.035f, Float.NaN, false),
        D_TITLE_M(Face.INTER_600, 46f, -.035f, Float.NaN, false),
        D_TITLE_S(Face.INTER_600, 34f, -.03f, Float.NaN, false),
        /** "Creative, day 12." */
        D_SERIF(Face.SERIF_ITALIC, 31f, 0f, Float.NaN, false),
        D_EYEBROW(Face.MONO_500, 11f, .16f, Float.NaN, true),
        D_EYEBROW_L(Face.MONO_500, 14f, .12f, Float.NaN, true),
        D_BACK(Face.INTER_600, 18f, -.01f, Float.NaN, false),
        D_LABEL_L(Face.INTER_500, 16f, -.01f, Float.NaN, false),
        D_LABEL(Face.INTER_500, 13.5f, -.005f, Float.NaN, false),
        D_LABEL_S(Face.INTER_500, 12f, -.01f, Float.NaN, false),
        /** FPS number and its unit. */
        D_FPS(Face.INTER_600, 31f, -.02f, Float.NaN, false),
        D_FPS_UNIT(Face.INTER_500, 15f, 0f, Float.NaN, false),

        // ---- account window only (Poppins, like the new pause screen)
        /** "Accounts". */
        A_TITLE(Face.POPPINS_500, 22f, 0f, Float.NaN, false),
        /** "Minecraft accounts", "Connected", a question. */
        A_HEAD(Face.POPPINS_500, 18f, 0f, Float.NaN, false),
        /** Names and actions. */
        A_ROW(Face.POPPINS_500, 16.5f, 0f, Float.NaN, false),
        /** The line under a name. */
        A_SUB(Face.POPPINS_500, 13.5f, 0f, Float.NaN, false),
        A_BTN(Face.POPPINS_500, 14.5f, 0f, Float.NaN, false),

        // ---- lobby title only (Inter, like the Gateway title)
        /** Tabs in the top bar. */
        L_TAB(Face.INTER_600, 14f, -.01f, Float.NaN, false),
        /** A page's title. */
        L_TITLE(Face.INTER_600, 21f, -.02f, Float.NaN, false),
        /** A panel's or section's head. */
        L_HEAD(Face.INTER_600, 16f, -.015f, Float.NaN, false),
        /** Names in rows and cards. */
        L_ROW(Face.INTER_600, 13.5f, -.01f, Float.NaN, false),
        /** The line under a name; _B = small bold (pills, notes). */
        L_SUB(Face.INTER_500, 12f, 0f, Float.NaN, false),
        L_SUB_B(Face.INTER_600, 12f, 0f, Float.NaN, false),
        L_SMALL(Face.INTER_500, 10.5f, 0f, Float.NaN, false),
        /** Numbers on badges. */
        L_TINY(Face.INTER_600, 9.5f, 0f, Float.NaN, false),
        /** The word under a rail icon. */
        L_RAIL(Face.INTER_600, 10.5f, 0f, Float.NaN, false),
        /** The name over somebody in the scene, and the line below it; drawn without a box, so a bit bigger. */
        L_PLATE(Face.INTER_600, 15f, -.01f, Float.NaN, false),
        /** A small head over a group of rows or cards. */
        L_SECTION(Face.INTER_600, 11.5f, .01f, Float.NaN, false),
        L_BTN(Face.INTER_600, 13f, -.005f, Float.NaN, false),
        /** The big Play button. */
        L_PLAY(Face.INTER_600, 19f, -.015f, Float.NaN, false),
        L_FIELD(Face.INTER_500, 13f, 0f, Float.NaN, false),
        /** Big numbers on Profile. */
        L_NUM(Face.INTER_600, 24f, -.02f, Float.NaN, false),
        L_HUGE(Face.INTER_600, 44f, -.035f, Float.NaN, false);

        final Face face;
        /** Font size in design px. */
        public final float size;
        /** CSS letter-spacing in em. */
        public final float tracking;
        final float line;
        /** True when the text is drawn in upper case. */
        public final boolean upper;

        Style(Face face, float size, float tracking, float line, boolean upper) {
            this.face = face;
            this.size = size;
            this.tracking = tracking;
            this.line = line;
            this.upper = upper;
        }
    }

    // ------------------------------------------------------------------ public API (design px)

    /** Design px advance of {@code text} in this style (upper-cased first when the style says so). Cached. */
    public static float width(Style st, String text) {
        String t = prep(st, text);
        if (t.isEmpty()) return 0f;
        String key = st.ordinal() + "\u0000" + t;
        Float w = WIDTHS.get(key);
        if (w == null) {
            if (WIDTHS.size() > 8192) WIDTHS.clear();
            w = layout(st, t, st.size).getAdvance();
            WIDTHS.put(key, w);
        }
        return w;
    }

    /** Width of one space in this style. */
    public static float space(Style st) {
        return width(st, " ");
    }

    /** The "Line" column of PROMPT 3.3; the font's natural line height (ascent + descent + gap) when "normal" / "n/a". */
    public static float lineHeight(Style st) {
        return Float.isNaN(st.line) ? naturalLineHeight(st) : st.line;
    }

    /** ascent + descent + line gap of the bundled font at the style's size (about 1.21 x size for Inter, 1.32 for Mono). */
    public static float naturalLineHeight(Style st) {
        float[] m = metrics(st);
        return m[0] + m[1] + m[2];
    }

    /** Ascent (hhea, design px) at the style's size. */
    public static float ascent(Style st) { return metrics(st)[0]; }
    /** Descent (hhea, design px, positive) at the style's size. */
    public static float descent(Style st) { return metrics(st)[1]; }

    /** Baseline y for a line centred on {@code centreY} (CSS half-leading). */
    public static float baselineFor(Style st, float centreY) {
        float[] m = metrics(st);
        return centreY + (m[0] - m[1]) / 2f;
    }

    /** Left edge at x, line centred on centreY. */
    public static void draw(Style st, String text, float x, float centreY, int argb) {
        drawBaseline(st, text, x, baselineFor(st, centreY), argb);
    }

    public static void drawRight(Style st, String text, float rightX, float centreY, int argb) {
        draw(st, text, rightX - width(st, text), centreY, argb);
    }

    public static void drawCentre(Style st, String text, float centreX, float centreY, int argb) {
        draw(st, text, centreX - width(st, text) / 2f, centreY, argb);
    }

    /** Left edge at x, baseline at baselineY. The only Minecraft-facing call is {@link DeckGfx#image}. */
    public static void drawBaseline(Style st, String text, float x, float baselineY, int argb) {
        String t = prep(st, text);
        if (t.isEmpty() || (argb >>> 24) == 0) return;
        float s = DeckGfx.s();
        if (!(s > 0)) return;
        float sq = quantise(s);
        String key = imageKey(st, t, sq);
        Raster r = raster(key, st, t, sq);
        if (r.w <= 0 || r.h <= 0) return;
        final Raster fr = r;
        // placed with the exact s (round(w * s) == r.w, so DeckGfx rasterises the picture at exactly the spec size)
        DeckGfx.image(key, x - r.originX / s, baselineY - r.baseRow / s, r.w / s, r.h / s, argb, false,
                (w, h) -> rasterise(fr, w, h));
    }

    /** Greedy word wrap to maxWidth design px. A word longer than the width gets a line of its own (never split). */
    public static List<String> wrap(Style st, String text, float maxWidth) {
        List<String> out = new ArrayList<>();
        if (text == null) return out;
        for (String para : text.split("\n", -1)) {
            String[] words = para.trim().split(" +");
            StringBuilder line = new StringBuilder();
            for (String word : words) {
                if (word.isEmpty()) continue;
                if (line.length() == 0) {
                    line.append(word);
                } else if (width(st, line + " " + word) <= maxWidth) {
                    line.append(' ').append(word);
                } else {
                    out.add(line.toString());
                    line.setLength(0);
                    line.append(word);
                }
            }
            out.add(line.toString());
        }
        return out;
    }

    // ------------------------------------------------------------------ rasteriser core (plain Java2D, no Minecraft)

    /** Tight picture spec: size in physical px, and where the glyph origin / baseline sit inside it (whole px). */
    record Raster(String text, Style style, float scale, int w, int h, int originX, int baseRow) {}

    static final FontRenderContext FRC = new FontRenderContext(null, true, true);
    private static final String FONT_DIR = "/assets/krovex-client/deck/fonts/";
    private static final Map<String, Float> WIDTHS = new HashMap<>();
    /** Also asked by the worker that paints notification cards ({@link ToastPicture}), unlike the other two. */
    private static final Map<String, Font> DERIVED = new ConcurrentHashMap<>();
    private static final Map<Style, float[]> METRICS = new ConcurrentHashMap<>();
    private static final Map<String, Raster> RASTERS = new LinkedHashMap<>(256, .75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, Raster> e) { return size() > 2048; }
    };
    private static volatile Font[] base;
    private static boolean warned;

    static String prep(Style st, String text) {
        if (text == null) return "";
        return st.upper ? text.toUpperCase(Locale.ROOT) : text;
    }

    /** s rounded to 1/1000, so tiny float noise does not make new pictures. */
    static float quantise(float s) {
        return Math.max(0.001f, Math.round(s * 1000f) / 1000f);
    }

    static String imageKey(Style st, String text, float sq) {
        return "deckT|" + st.name() + "|" + Math.round(sq * 1000f) + "|" + text;
    }

    static Raster raster(String key, Style st, String text, float sq) {
        Raster r = RASTERS.get(key);
        if (r == null) {
            r = measureRaster(st, text, sq);
            RASTERS.put(key, r);
        }
        return r;
    }

    /** Lays the text out at the physical size and works out a tight padded picture around its glyph pixels. */
    static Raster measureRaster(Style st, String text, float scale) {
        if (text.isEmpty() || text.isBlank()) return new Raster(text, st, scale, 0, 0, 0, 0);
        TextLayout tl = layout(st, text, st.size * scale);
        Rectangle pb = tl.getPixelBounds(FRC, 0f, 0f);
        if (pb.isEmpty()) return new Raster(text, st, scale, 0, 0, 0, 0);
        int pad = 2;
        int left = pb.x - pad, right = pb.x + pb.width + pad;
        int top = pb.y - pad, bottom = pb.y + pb.height + pad;
        return new Raster(text, st, scale, right - left, bottom - top, -left, -top);
    }

    /** White glyph coverage (ARGB, not premultiplied) of the spec, on a w x h canvas (normally the spec's own size). */
    static int[] rasterise(Raster r, int w, int h) {
        BufferedImage img = new BufferedImage(Math.max(1, w), Math.max(1, h), BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            g.setColor(java.awt.Color.WHITE);
            if (!r.text().isBlank()) layout(r.style(), r.text(), r.style().size * r.scale()).draw(g, r.originX(), r.baseRow());
        } finally {
            g.dispose();
        }
        return ((DataBufferInt) img.getRaster().getDataBuffer()).getData();
    }

    /** TextLayout of (already prepared) text at {@code px} font size; runs the bundled font lacks use "Dialog". */
    static TextLayout layout(Style st, String text, float px) {
        Font f = font(st, px);
        if (f.canDisplayUpTo(text) == -1) return new TextLayout(text, f, FRC);
        Font fb = fallbackFont(st, px);
        AttributedString as = new AttributedString(text);
        int i = 0, n = text.length();
        while (i < n) {
            int cp = text.codePointAt(i);
            boolean ok = f.canDisplay(cp) || Character.isWhitespace(cp);
            int j = i + Character.charCount(cp);
            while (j < n) {
                int c2 = text.codePointAt(j);
                boolean ok2 = f.canDisplay(c2) || (Character.isWhitespace(c2) && ok);
                if (ok2 != ok) break;
                j += Character.charCount(c2);
            }
            as.addAttribute(TextAttribute.FONT, ok ? f : fb, i, j);
            i = j;
        }
        return new TextLayout(as.getIterator(), FRC);
    }

    /** {ascent, descent, leading} in design px at the style's size (from the bundled font's line metrics). */
    static float[] metrics(Style st) {
        float[] m = METRICS.get(st);
        if (m == null) {
            LineMetrics lm = font(st, st.size).getLineMetrics("Hg", FRC);
            m = new float[] {lm.getAscent(), lm.getDescent(), lm.getLeading()};
            METRICS.put(st, m);
        }
        return m;
    }

    static Font font(Style st, float px) {
        String key = st.name() + "@" + px;
        Font f = DERIVED.get(key);
        if (f == null) {
            if (DERIVED.size() > 512) DERIVED.clear();
            f = baseFonts()[st.face.ordinal()].deriveFont(attrs(st, px));
            DERIVED.put(key, f);
        }
        return f;
    }

    private static Font fallbackFont(Style st, float px) {
        String key = "fallback|" + st.name() + "@" + px;
        Font f = DERIVED.get(key);
        if (f == null) {
            f = new Font(st.face.mono ? Font.MONOSPACED : Font.DIALOG, st.face.awtStyle, 12).deriveFont(attrs(st, px));
            DERIVED.put(key, f);
        }
        return f;
    }

    private static Map<TextAttribute, Object> attrs(Style st, float px) {
        Map<TextAttribute, Object> a = new HashMap<>();
        a.put(TextAttribute.SIZE, px);
        a.put(TextAttribute.TRACKING, st.tracking);
        a.put(TextAttribute.KERNING, TextAttribute.KERNING_ON);
        a.put(TextAttribute.LIGATURES, TextAttribute.LIGATURES_ON);
        return a;
    }

    /** Loads the six cuts once (lazily); a missing / broken file falls back to a logical font and logs once. */
    static Font[] baseFonts() {
        Font[] b = base;
        if (b != null) return b;
        synchronized (DeckType.class) {
            if (base != null) return base;
            Face[] faces = Face.values();
            Font[] fonts = new Font[faces.length];
            for (Face face : faces) {
                Font f = null;
                try (InputStream in = DeckType.class.getResourceAsStream(FONT_DIR + face.file)) {
                    if (in != null) f = Font.createFont(Font.TRUETYPE_FONT, in);
                    else warn("Krovex deck font missing: " + face.file + " (using a Java logical font)");
                } catch (Exception | Error e) {
                    warn("Krovex deck font " + face.file + " could not be loaded (" + e + "), using a Java logical font");
                }
                if (f == null) f = new Font(face.mono ? Font.MONOSPACED : Font.DIALOG, face.awtStyle, 12);
                fonts[face.ordinal()] = f;
            }
            base = fonts;
            return fonts;
        }
    }

    private static void warn(String msg) {
        if (warned) return;
        warned = true;
        try {
            org.slf4j.LoggerFactory.getLogger("krovex-client").warn(msg);
        } catch (Throwable t) {
            System.err.println(msg);
        }
    }
}
