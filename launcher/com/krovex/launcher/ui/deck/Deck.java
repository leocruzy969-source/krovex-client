package com.krovex.launcher.ui.deck;

import com.krovex.launcher.ui.Glass;

import java.awt.*;
import java.awt.font.TextAttribute;
import java.awt.geom.Point2D;
import java.awt.geom.RoundRectangle2D;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The launcher's "deck" look (design/launcher-deck): tokens (colours, fonts, sizes) and the painters every deck part
 * uses. Colours are written in the design's purple values and go through {@link Glass#c(int)}, so the Krovex Green and
 * Black themes recolour them; only the state colours (live green, warning amber, danger red) stay as they are.
 * Expensive faces (gradients, glows, the panel) are drawn once per size through {@link Glass#piece}.
 * See README.md in this folder for the parts built on top of this.
 */
public final class Deck {
    private Deck() {}

    // ------------------------------------------------------------------ sizes (design px at 1280 x 800)

    /** Left / right padding inside the deck panel (header, page head, body, footer). */
    public static final int PAD = 26;
    /** Width of the right-hand aside column (Home, Explore). */
    public static final int ASIDE = 272;
    /** Gap between the main column and the aside, and between big cards. */
    public static final int GAP = 16;
    /** Radius of cards. */
    public static final int CARD_R = 16;

    // ------------------------------------------------------------------ colours (#AARRGGBB, purple design values)

    public static final int TEXT = 0xFFFFFFFF, TEXT2 = 0xFFD6CCF7, MUTED = 0xFFA99BD6,
            LINE = 0x24D6CCF7, LINE2 = 0x42D6CCF7, CHIP = 0x8C0A0914, INPUT = 0x9E0A0914, ACTIVE = 0xCC8B5CF6,
            HL = 0x59FFFFFF, L1 = 0xFFC4B5FD, L2 = 0xFFA78BFA, ACC = 0xFF7C3AED, ACC3 = 0xFF5B21B6, BG = 0xFF07060E;
    /** State colours: not theme-tinted (a green "ready" dot must stay green in every theme). */
    public static final int LIVE = 0xFF4DE89A, WARN = 0xFFE6C47A, DANGER = 0xFFF29A86;

    public static Color c(int argb) { return Glass.c(argb); }
    public static Color text() { return c(TEXT); }
    public static Color text2() { return c(TEXT2); }
    public static Color muted() { return c(MUTED); }
    public static Color line() { return c(LINE); }
    public static Color line2() { return c(LINE2); }
    public static Color live() { return Glass.raw(LIVE); }
    public static Color warn() { return Glass.raw(WARN); }
    public static Color danger() { return Glass.raw(DANGER); }

    // ------------------------------------------------------------------ fonts

    private static final Map<String, Font> BASE = new HashMap<>();
    private static final Map<String, Font> SIZED = new ConcurrentHashMap<>();

    private static synchronized Font base(String file) {
        return BASE.computeIfAbsent(file, k -> {
            try (InputStream in = Deck.class.getResourceAsStream("/assets/fonts/" + k + ".ttf")) {
                if (in != null) {
                    Font f = Font.createFont(Font.TRUETYPE_FONT, in);
                    GraphicsEnvironment.getLocalGraphicsEnvironment().registerFont(f);
                    return f;
                }
            } catch (Exception ignored) { }
            return null;
        });
    }

    /**
     * Small text is what looks blurry: a 10-11 px glyph has no room for its curves, so it smears on any screen (and
     * more so on a 125 % screen, where it is drawn at fractional pixel sizes). Every deck font therefore has a floor:
     * mono text never goes below 12 px and sans text never below 13 px, sizes snap to whole half pixels, and wide
     * letter spacing (which puts glyphs at uneven fractions of a pixel) is capped.
     */
    static float crisp(float size, boolean mono) {
        float floor = mono ? 12f : 13f;
        return Math.round(Math.max(size, floor) * 2f) / 2f;
    }

    private static Font sized(String file, float wanted, float wantedTracking, String fallback, int style) {
        boolean small = file.contains("mono");
        final float size = crisp(wanted, small);
        final float tracking = small ? Math.min(wantedTracking, .1f) : wantedTracking;
        return SIZED.computeIfAbsent(file + '|' + size + '|' + tracking + '|' + Glass.font(), k -> {
            Font f = base(file);
            if (f == null) f = new Font(fallback, style, Math.round(size));
            Map<TextAttribute, Object> a = new HashMap<>();
            a.put(TextAttribute.SIZE, size);
            if (tracking != 0) a.put(TextAttribute.TRACKING, tracking);
            a.put(TextAttribute.KERNING, TextAttribute.KERNING_ON);
            return f.deriveFont(a);
        });
    }

    /**
     * The sans text font. With the launcher font set to Inter (the default) these are the deck's own Inter cuts:
     * weight 400 regular, 500 medium, 600+ semibold. Any other font chosen in Settings &gt; Appearance is used as it is
     * (its regular cut below 500, its bold cut from 500), so the font picker keeps working.
     */
    public static Font sans(int weight, float size) { return sans(weight, size, -0.01f); }

    /** {@link #sans(int, float)} with a letter spacing in em (the design uses -.01 for text, -.04 for big titles). */
    public static Font sans(int weight, float size, float tracking) {
        if (!"Inter".equals(Glass.font())) {
            Font f = Glass.body(weight >= 500, size);
            f = f.deriveFont(crisp(f.getSize2D(), false));
            return tracking == 0 ? f : f.deriveFont(Map.of(TextAttribute.TRACKING, tracking));
        }
        String file = weight >= 600 ? "deck-inter-semibold" : weight >= 500 ? "deck-inter-medium" : "deck-inter-regular";
        return sized(file, size, tracking, "Segoe UI", weight >= 600 ? Font.BOLD : Font.PLAIN);
    }

    /** JetBrains Mono: numbers, versions, sizes, chips, eyebrows. Weight 400 or 500. */
    public static Font mono(int weight, float size, float tracking) {
        return sized(weight >= 500 ? "deck-jetbrains-mono-medium" : "deck-jetbrains-mono-regular", size, tracking,
                Font.MONOSPACED, Font.PLAIN);
    }

    public static Font mono(float size) { return mono(400, size, 0); }

    /** Instrument Serif Italic: the accent words of titles ("ready when you are."). */
    public static Font serif(float size) { return sized("deck-instrument-serif-italic", size, -0.015f, Font.SERIF, Font.ITALIC); }

    /** The mono caps eyebrow font (11 px, .20em). Draw the text in upper case. */
    public static Font eyebrow() { return mono(400, 11, .20f); }

    // ------------------------------------------------------------------ helpers

    public static Graphics2D aa(Graphics g) { return Glass.aa(g); }

    public static RoundRectangle2D.Float round(float x, float y, float w, float h, float r) {
        return new RoundRectangle2D.Float(x, y, w, h, r * 2, r * 2);
    }

    /** Draws {@code text} with its baseline centred vertically in a box of height h starting at y. */
    public static void centredText(Graphics2D g, String text, Font font, Color colour, float x, float y, float h) {
        g.setFont(font);
        g.setColor(colour);
        FontMetrics m = g.getFontMetrics();
        g.drawString(text, x, y + (h - m.getHeight()) / 2f + m.getAscent());
    }

    /** Width of {@code text} in {@code font}, measured with the component's own font render context. */
    public static int width(Component c, Font font, String text) {
        return textW(c, font, text);
    }

    /**
     * Width for sizing: text is PAINTED anti-aliased (Glass.aa), which can be a few px wider than the component's
     * plain FontMetrics say, so this takes the larger of the two (+1 px) and labels are never cut off.
     */
    public static int textW(Component c, Font font, String text) {
        if (text == null || text.isEmpty()) return 0;
        FontMetrics fm = c.getFontMetrics(font);
        java.awt.font.FontRenderContext base = fm.getFontRenderContext();
        java.awt.font.FontRenderContext aa = new java.awt.font.FontRenderContext(base.getTransform(), true, true);
        int b = (int) Math.ceil(font.getStringBounds(text, aa).getWidth());
        return Math.max(fm.stringWidth(text), b) + 2;
    }

    private static Color withAlpha(Color c, int alpha) {
        return new Color(c.getRed(), c.getGreen(), c.getBlue(), Math.max(0, Math.min(255, alpha)));
    }

    // ------------------------------------------------------------------ painters

    /** The window backdrop: #07060E with three violet glows and a few stars. Cached per size and theme. */
    public static void backdrop(Graphics2D g, int w, int h) {
        Glass.opaquePiece(g, "deck-backdrop", 0, 0, w, h, p -> {
            p.setColor(c(BG));
            p.fillRect(0, 0, w, h);
            glow(p, w * .18f, h * -.08f, 900, 520, .62f, Glass.night() ? 0x40232842 : 0x4D7C3AED);
            glow(p, w * 1.05f, h * 1.08f, 700, 520, .60f, Glass.night() ? 0x40161A2E : 0x525B21B6);
            glow(p, w * .60f, h * .55f, 500, 360, .70f, 0x592A1460);
            float[][] stars = {{40, 300}, {-45, 120}, {-30, 560}, {9, 690}, {-18, 760}, {25, 140}};
            for (float[] s : stars) {
                float x = s[0] < 0 ? w + s[0] : s[0];
                p.setColor(c(0xCCDFE8FF));
                p.fill(new java.awt.geom.Ellipse2D.Float(x - .7f, s[1] * h / 800f - .7f, 1.4f, 1.4f));
            }
        });
    }

    private static void glow(Graphics2D g, float cx, float cy, float rw, float rh, float reach, int argb) {
        Color full = c(argb), clear = withAlpha(full, 0);
        Graphics2D b = (Graphics2D) g.create();
        b.translate(cx, cy);
        b.scale(1, rh / rw);
        float r = rw * reach;
        b.setPaint(new RadialGradientPaint(new Point2D.Float(0, 0), r, new float[] {0f, 1f}, new Color[] {full, clear}));
        b.fill(new java.awt.geom.Ellipse2D.Float(-r, -r, 2 * r, 2 * r));
        b.dispose();
    }

    /**
     * The big deck panel that fills the window: purple-to-near-black gradient, light ring border, inset top light and
     * a deep shadow. {@code r} = 24 in the design.
     */
    public static void panel(Graphics2D g, float x, float y, float w, float h, float r) {
        Glass.shadow(g, x, y, w, h, r, 22, 60, 0x8C000000);
        Glass.piece(g, "deck-panel|" + r, x, y, w, h, 1, p -> {
            RoundRectangle2D shape = round(0, 0, w, h, r);
            p.setPaint(new LinearGradientPaint(0, 0, 0, h, new float[] {0f, .42f, 1f},
                    new Color[] {c(0xDB2A1460), c(0xE3130B28), c(0xEB0A0B15)}));
            p.fill(shape);
            ring(p, w, h, r);
        });
    }

    /** The panel's 1px light ring: a 160deg gradient from white .50 to violet .30, plus the inset top light. */
    private static void ring(Graphics2D p, float w, float h, float r) {
        java.awt.geom.Area ring = new java.awt.geom.Area(round(0, 0, w, h, r));
        ring.subtract(new java.awt.geom.Area(round(1, 1, w - 2, h - 2, r - 1)));
        double a = Math.toRadians(160 - 90), len = Math.abs(w * Math.cos(a)) + Math.abs(h * Math.sin(a));
        float cx = w / 2f, cy = h / 2f, dx = (float) (Math.cos(a) * len / 2), dy = (float) (Math.sin(a) * len / 2);
        p.setPaint(new LinearGradientPaint(cx - dx, cy - dy, cx + dx, cy + dy, new float[] {0f, .3f, .7f, 1f},
                new Color[] {c(0x80FFFFFF), c(0x24FFFFFF), c(0x14FFFFFF), c(Glass.night() ? 0x14FFFFFF : 0x4D5B21B6)}));
        p.fill(ring);
        java.awt.geom.Area top = new java.awt.geom.Area(round(1, 1, w - 2, h - 2, r - 1));
        top.subtract(new java.awt.geom.Area(round(1, 2, w - 2, h - 2, r - 1)));
        p.setColor(c(0x47FFFFFF));
        p.fill(top);
    }

    /**
     * A deck card: dark gradient (#161426 -> #0D0C18 at .92), hairline border, inset top light, soft shadow.
     * {@code ring} adds the selected / primary ring (violet border + a soft 3px halo).
     */
    public static void card(Graphics2D g, float x, float y, float w, float h, float r, boolean ring) {
        if (Glass.roomAround(g, x, y, w, h)) Glass.shadow(g, x, y, w, h, r, 8, 26, 0x40000000);
        Glass.piece(g, "deck-card|" + r + '|' + ring, x, y, w, h, 4, p -> {
            RoundRectangle2D shape = round(0, 0, w, h, r);
            if (ring) {                                     // a soft halo: three thin rings that fade outward
                int[] alpha = {0x3A, 0x22, 0x0E};
                p.setStroke(new BasicStroke(1f));
                for (int i = 0; i < alpha.length; i++) {
                    float o = i + .5f;
                    p.setColor(c(alpha[i] << 24 | 0x7C3AED));
                    p.draw(round(-o, -o, w + 2 * o, h + 2 * o, r + o));
                }
            }
            p.setPaint(new GradientPaint(0, 0, c(0xEB161426), 0, h, c(0xEB0D0C18)));
            p.fill(shape);
            hairline(p, w, h, r, ring ? c(0xB3C4B5FD) : c(LINE2));
            insetTop(p, w, h, r, c(ring ? 0x33FFFFFF : 0x24FFFFFF));
        });
    }

    /** A flatter card for nav columns and strips (rgba(9,8,18,.42) with a hairline). */
    public static void well(Graphics2D g, float x, float y, float w, float h, float r) {
        Glass.piece(g, "deck-well|" + r, x, y, w, h, 1, p -> {
            p.setColor(c(0x6B090812));
            p.fill(round(0, 0, w, h, r));
            hairline(p, w, h, r, c(LINE2));
        });
    }

    static void hairline(Graphics2D p, float w, float h, float r, Color colour) {
        java.awt.geom.Area a = new java.awt.geom.Area(round(0, 0, w, h, r));
        a.subtract(new java.awt.geom.Area(round(1, 1, w - 2, h - 2, Math.max(0, r - 1))));
        p.setColor(colour);
        p.fill(a);
    }

    static void insetTop(Graphics2D p, float w, float h, float r, Color colour) {
        java.awt.geom.Area a = new java.awt.geom.Area(round(1, 1, w - 2, h - 2, Math.max(0, r - 1)));
        a.subtract(new java.awt.geom.Area(round(1, 2, w - 2, h - 2, Math.max(0, r - 1))));
        p.setColor(colour);
        p.fill(a);
    }

    /**
     * An icon tile: 160deg gradient (default #A78BFA -> #6D28D9), inset top light, coloured glow. Pass raw top/bottom
     * colours for instance colours, or 0 for the theme gradient.
     */
    public static void tile(Graphics2D g, float x, float y, float s, float r, int top, int bottom) {
        boolean plain = Glass.night() && top == 0 && bottom == 0;       // Nightfall: a dark tile with a thin edge
        int t = plain ? 0xFF1B1F2E : top == 0 ? Glass.themed(L2) : top, b = plain ? 0xFF141724 : bottom == 0 ? Glass.themed(0xFF6D28D9) : bottom;
        if (!plain && Glass.roomAround(g, x, y, s, s)) Glass.shadow(g, x, y, s, s, r, 5, 14, (0x59 << 24) | (b & 0xFFFFFF));
        Glass.piece(g, "deck-tile|" + r + '|' + Integer.toHexString(t) + '|' + Integer.toHexString(b), x, y, s, s, 1, p -> {
            p.setPaint(new GradientPaint(s * .2f, 0, new Color(t, true), s * .8f, s, new Color(b, true)));
            p.fill(round(0, 0, s, s, r));
            insetTop(p, s, s, r, new Color(255, 255, 255, plain ? 20 : 90));
            if (plain) hairline(p, s, s, r, new Color(214, 222, 245, 36));
        });
    }

    /** Pill / button looks. */
    public enum Look { NORMAL, ACTIVE, PRIMARY, WHITE, GHOST, DANGER, PLAIN }

    /**
     * A pill face (radius = h / 2 unless {@code r} &gt;= 0). {@code hover} 0..1 brightens it. PLAIN draws nothing but the
     * hover (pills inside a pill group).
     */
    public static void pill(Graphics2D g, float x, float y, float w, float h, float r, Look look, float hover, boolean enabled) {
        float rr = r < 0 ? h / 2f : r;
        switch (look) {
            case ACTIVE -> {
                if (!Glass.night() && Glass.roomAround(g, x, y, w, h)) Glass.shadow(g, x, y, w, h, rr, 5, 18, 0x597C3AED);
                Glass.piece(g, "deck-active|" + rr, x, y, w, h, 1, p -> {
                    p.setColor(Glass.night() ? Glass.raw(0xFF242735) : c(ACTIVE));
                    p.fill(round(0, 0, w, h, rr));
                    insetTop(p, w, h, rr, Glass.night() ? new Color(255, 255, 255, 18) : c(HL));
                });
            }
            case PRIMARY -> {
                if (Glass.night()) {                        // the website's main button: light, with dark text
                    g.setPaint(new GradientPaint(0, y, Glass.raw(0xFFF4F6FB), 0, y + h, Glass.raw(0xFFD8DDEC)));
                    g.fill(round(x, y, w, h, rr));
                    break;
                }
                if (enabled && Glass.roomAround(g, x, y, w, h)) Glass.shadow(g, x, y, w, h, rr, 7, 22, 0x737C3AED);
                Glass.piece(g, "deck-primary|" + rr, x, y, w, h, 1, p -> {
                    p.setPaint(new LinearGradientPaint(0, 0, 0, h, new float[] {0f, .5f, 1f},
                            new Color[] {c(L1), c(L2), c(ACC)}));
                    p.fill(round(0, 0, w, h, rr));
                    hairline(p, w, h, rr, c(0xFFD9CCFF));
                    insetTop(p, w, h, rr, c(0x73FFFFFF));
                });
            }
            case DANGER -> {
                if (enabled && Glass.roomAround(g, x, y, w, h)) Glass.shadow(g, x, y, w, h, rr, 7, 22, 0x66F43F5E);
                Glass.piece(g, "deck-danger|" + rr, x, y, w, h, 1, p -> {
                    p.setPaint(new LinearGradientPaint(0, 0, 0, h, new float[] {0f, .55f, 1f},
                            new Color[] {Glass.raw(0xFFFDA4AF), Glass.raw(0xFFF43F5E), Glass.raw(0xFFBE123C)}));
                    p.fill(round(0, 0, w, h, rr));
                    hairline(p, w, h, rr, Glass.raw(0xFFFECDD3));
                    insetTop(p, w, h, rr, new Color(255, 255, 255, 115));
                });
            }
            case WHITE -> {
                if (Glass.roomAround(g, x, y, w, h)) Glass.shadow(g, x, y, w, h, rr, 7, 22, 0x40000000);
                g.setColor(Color.WHITE);
                g.fill(round(x, y, w, h, rr));
            }
            case GHOST -> {
                g.setColor(new Color(255, 255, 255, 20));
                g.fill(round(x, y, w, h, rr));
                g.setColor(new Color(255, 255, 255, 71));
                g.draw(round(x + .5f, y + .5f, w - 1, h - 1, rr - .5f));
            }
            case NORMAL -> {
                g.setColor(c(CHIP));
                g.fill(round(x, y, w, h, rr));
                g.setColor(c(LINE2));
                g.draw(round(x + .5f, y + .5f, w - 1, h - 1, rr - .5f));
            }
            case PLAIN -> { }
        }
        if (hover > 0.01f && enabled) {
            g.setColor(look == Look.WHITE ? new Color(124, 58, 237, Math.round(28 * hover)) : new Color(255, 255, 255, Math.round(24 * hover)));
            g.fill(round(x, y, w, h, rr));
        }
        if (!enabled) {
            g.setColor(withAlpha(c(0xFF0A0914), 120));
            g.fill(round(x, y, w, h, rr));
        }
    }

    /** The text colour that goes on a pill of this look. */
    public static Color ink(Look look) {
        return switch (look) {
            case WHITE -> c(0xFF2B1466);
            case PRIMARY -> Glass.night() ? Glass.raw(0xFF0B0C15) : Color.WHITE;
            case ACTIVE, DANGER, GHOST -> Color.WHITE;
            default -> text2();
        };
    }

    /** A small status dot with a glow (live green by default). */
    public static void dot(Graphics2D g, float cx, float cy, float size, Color colour) {
        g.setColor(withAlpha(colour, 70));
        g.fill(new java.awt.geom.Ellipse2D.Float(cx - size, cy - size, size * 2, size * 2));
        g.setColor(colour);
        g.fill(new java.awt.geom.Ellipse2D.Float(cx - size / 2, cy - size / 2, size, size));
    }

    /** A 1 px hairline divider. */
    public static void divider(Graphics2D g, float x, float y, float w) {
        g.setColor(line());
        g.fill(new java.awt.geom.Rectangle2D.Float(x, y, w, 1));
    }
}
