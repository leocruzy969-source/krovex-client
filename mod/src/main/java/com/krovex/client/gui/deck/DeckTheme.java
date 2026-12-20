package com.krovex.client.gui.deck;

import com.krovex.client.gui.kx.Kx;
import com.krovex.client.gui.kx.KxPrefs;

/**
 * Colour tokens, accent palettes and radii of the new Krovex menu (design/deck/PROMPT.md 3.1, 3.2, 3.4).
 *
 * <p>ROUNDING RULE: a design colour rgba(r, g, b, a) with a in 0..1 becomes ARGB {@code round(a * 255) << 24 | rgb}
 * with Java's {@link Math#round(double)} (half up: .10 -> 26, .45 -> 115, .70 -> 179). {@link #rgba} does exactly this,
 * and every token below is written with it, so the source reads like the design table. Opaque hex colours are
 * {@code 0xFF......}.
 *
 * <p>TWO LOOKS: the colour tokens are NOT constants. {@link #refresh()} (called at the start of every menu frame) sets
 * them all from {@code KxPrefs.deckStrongGlass}: {@link #setNormal()} = the two-tone look (purple + the design's
 * near-black), {@link #setStrong()} = the classic Krovex menu's bright see-through purple glass. Never copy a token into
 * a {@code static final} field elsewhere: it would keep the value of the look that was active when the class loaded.
 */
public final class DeckTheme {
    private DeckTheme() {}

    /** rgba(r, g, b, a) -> ARGB, alpha = round(a * 255). */
    public static int rgba(int r, int g, int b, double a) {
        return alphaByte(a) << 24 | (r & 0xFF) << 16 | (g & 0xFF) << 8 | (b & 0xFF);
    }

    /** RGB (0xRRGGBB, any alpha bits ignored) with an alpha 0..1 -> ARGB, alpha = round(a * 255). */
    public static int a(int rgb, double alpha) {
        return alphaByte(alpha) << 24 | (rgb & 0xFFFFFF);
    }

    /** Multiplies the alpha already in an ARGB colour by {@code f} (0..1), same rounding. */
    public static int fade(int argb, double f) {
        double al = ((argb >>> 24) & 0xFF) / 255.0 * f;
        return alphaByte(al) << 24 | (argb & 0xFFFFFF);
    }

    /** Linear blend of two ARGB colours per channel (alpha included), t 0..1. */
    public static int lerp(int from, int to, double t) {
        if (t <= 0) return from;
        if (t >= 1) return to;
        int r = 0;
        for (int sh = 0; sh <= 24; sh += 8) {
            int x = (from >>> sh) & 0xFF, y = (to >>> sh) & 0xFF;
            r |= ((int) Math.round(x + (y - x) * t) & 0xFF) << sh;
        }
        return r;
    }

    private static int alphaByte(double a) {
        if (!(a > 0)) return 0;
        if (a >= 1) return 255;
        return (int) Math.round(a * 255.0);
    }

    // ------------------------------------------------------------------ the classic Krovex purples (never switched)

    /** Kx.L1 / L2 / ACC / ACC3: gradient stops of the strong look's active pills, tiles, switches and Save. */
    public static final int L1 = 0xFFC4B5FD, L2 = 0xFFA78BFA, ACC = 0xFF7C3AED, ACC3 = 0xFF5B21B6;

    // ------------------------------------------------------------------ 3.1 neutral colours (switchable)

    public static int BG, TEXT, TEXT_2, MUTED, LINE, LINE_2, CHIP_BG, INPUT_BG, ACTIVE_BG, HIGHLIGHT, WARN, LIVE;
    public static int COST_LOW, COST_MED, COST_HIGH;
    /** Shadow ink: every dark shadow, combine with {@link #a(int, double)}. */
    public static int INK;

    /** Cost label colour by name ("LOW" / "MED" / "HIGH", case ignored); MUTED for anything else. */
    public static int cost(String name) {
        if (name == null) return MUTED;
        switch (name.toUpperCase(java.util.Locale.ROOT)) {
            case "LOW": return COST_LOW;
            case "MED": case "MEDIUM": return COST_MED;
            case "HIGH": return COST_HIGH;
            default: return MUTED;
        }
    }

    // other colours (switchable)
    /** Panel body gradient: TOP at 0, MID at PANEL_MID_AT, BOTTOM at 1, angle PANEL_ANGLE. */
    public static int PANEL_TOP, PANEL_MID, PANEL_BOTTOM;
    public static double PANEL_MID_AT, PANEL_ANGLE;
    /** Card fill: TOP -> (MID, strong look only) -> BOTTOM. */
    public static int CARD_TOP, CARD_MID, CARD_BOTTOM;
    public static int CARD_INSET;
    /** Icon tile gradient (normal: FROM -> TO at 160 degrees; strong: FROM -> MID -> TO at 145 degrees). */
    public static int TILE_FROM, TILE_MID, TILE_TO;
    public static int SWITCH_TRACK_OFF;
    public static int KNOB_OFF, KNOB_ON;
    public static int SLIDER_TRACK;
    public static int SLIDER_BORDER;
    public static int SETTINGS_FILL;
    public static int SWATCH_RING_INNER, SWATCH_RING_OUTER;
    /** Default swatches after the accent (the first swatch is {@code palette().accent()}). */
    public static final int[] SWATCHES_AFTER_ACCENT = {0xFFFFFFFF, 0xFFFF7A8A, 0xFFFFD27A, 0xFF7FD9A8};
    public static int SEARCH_BORDER_ACTIVE;
    public static int SEARCH_PLACEHOLDER;
    public static int PREVIEW_TOP, PREVIEW_BOTTOM;
    public static int GROUND_TOP, GROUND;
    public static int LIVE_CHIP_FILL, LIVE_CHIP_TEXT;
    /** Save button gradient stops (normal: TOP 0, MID .5, BOTTOM 1 at 180 degrees; strong: TOP -> BOTTOM at 145). */
    public static int SAVE_TOP, SAVE_MID, SAVE_BOTTOM;
    public static int SAVE_BORDER, SAVE_TEXT;
    /** Grid bottom fade colour (RGB) from alpha 0 to GRID_FADE_A. */
    public static int GRID_FADE;
    public static double GRID_FADE_A;
    /** Panel ring gradient (160 degrees): these three stops (0, .35, .65), then panelRingEnd at .30 (stop 1). */
    public static int RING_0, RING_1, RING_2;
    public static int STAR_BLUE, STAR_WHITE;
    /** Strength of the switch-on glow (alpha of palette().switchGlow()). */
    public static double SWITCH_GLOW_A;

    // edition tags
    public static int TAG_MONO_TEXT, TAG_MONO_FILL, TAG_MONO_BORDER, TAG_MONO_GLOW;
    public static int TAG_SERIF_TEXT, TAG_SERIF_FILL, TAG_SERIF_BORDER, TAG_SERIF_GLOW;

    // ------------------------------------------------------------------ the two looks

    private static boolean strong, ready;
    private static int version;
    /** What the tokens were last built for: look + menu theme + hue + accent palette. */
    private static String builtFor = "";
    /** The menu theme the tokens follow (base + accent, Kx.look()) and the hue rotation of this frame (RGB wave). */
    private static Kx.Look look = Kx.themeLook(0), tintLook = look;
    private static float hue;
    /** How the base treats surfaces this frame (Kx.GLASS / NIGHT / OLED / GREY / TINT). */
    private static int kind = Kx.GLASS;
    private static boolean blueAccent;

    static { setNormal(); ready = true; }

    /** True while the strong-glass look is applied. */
    public static boolean strong() { return strong; }
    /** Goes up every time the tokens change (caches of derived gradients compare it). */
    public static int version() { return version; }

    /**
     * Applies the look chosen in Settings AND the menu theme (Theme page: base + accent, e.g. Purple Glass, Nightfall,
     * Monochrome, Arctic or a Custom mix); cheap when nothing changed (call it at the start of every frame).
     *
     * <p>THE ONE RECOLOUR PLACE: setNormal() / setStrong() fill the purple tokens, Black darkens the panel / card
     * tokens, then {@link #recolourAll()} sends every token (and the palette) through {@link #tint(int)} = the classic
     * menu's own theme transform ({@code Kx.themed}: greyscale for Monochrome, hue rotation for Custom and the RGB wave;
     * identity for Purple Glass), so both menus always match.
     */
    public static void refresh() {
        boolean want = false, blue = false, rgb = false;
        Kx.Look l = Kx.themeLook(0);
        float h = 0;
        try {
            KxPrefs p = KxPrefs.get();
            want = p.deckStrongGlass;
            l = Kx.look();
            // the blue accent palette belongs to the plain Purple Glass look only (other themes colour the accents)
            blue = "blue".equals(p.deckAccent) && KxPrefs.PURPLE.equals(p.theme);
            h = Kx.hue();
            rgb = com.krovex.client.gui.kx.KxTheme.rainbow();
        } catch (RuntimeException | LinkageError e) {
            // keep the defaults (offline tools, prefs not loaded)
        }
        String key = want + "|" + l.key() + "|" + h + "|" + blue + "|" + rgb;
        if (ready && key.equals(builtFor)) return;
        build(l, h, l.kind() == Kx.NIGHT && rgb ? Kx.OLED : l.kind(), want, blue);
        builtFor = key;
        version++;
    }

    /** Fills every token for a look (refresh() for the active one, {@link #mini} for Theme page previews). */
    private static void build(Kx.Look l, float h, int k, boolean want, boolean blue) {
        look = l;
        hue = h;
        kind = k;
        tintLook = new Kx.Look(l.base(), Math.round(h), l.sat(), l.bright());
        blueAccent = blue;
        if (want) setStrong(); else setNormal();
        // black-surface bases have their own hand-tuned tokens; Graphite and the tinted bases recolour the normal look
        if (k == Kx.OLED || k == Kx.NIGHT) setBlack(want);
        if (k == Kx.NIGHT) setNightfall(want);
        strong = want;
        recolourAll();
        ready = true;
        palette = null;
    }

    /**
     * The menu theme's colour transform for one ARGB colour (alpha kept), the same as the classic menu's
     * ({@code Kx.col}) so both menus always match: Glass = the accent (hue rotation, saturation, brightness; Purple
     * Glass unchanged), Graphite and tinted bases = the classic transform (tone surfaces + accent), OLED Black = only
     * the accent (its dark tokens are set by {@link #setBlack}), Nightfall = the accent on accent-like colours only
     * (its navy tokens are set by {@link #setNightfall}). Use it for any purple a deck file hard-codes.
     */
    public static int tint(int argb) {
        try {
            switch (kind) {
                case Kx.OLED: return Kx.accentMap(argb, hue, look.sat(), look.bright());
                case Kx.NIGHT: return accentLike(argb) ? Kx.accentMap(argb, hue, look.sat(), look.bright()) : argb;
                case Kx.GLASS: return identity() ? argb : Kx.accentMap(argb, hue, look.sat(), look.bright());
                default: return Kx.colFor(tintLook, argb);
            }
        } catch (RuntimeException | LinkageError e) {
            return argb;
        }
    }

    /** A bright, clearly coloured token (Nightfall's violets), not one of its navy / slate neutrals. */
    private static boolean accentLike(int argb) {
        int r = argb >> 16 & 255, g = argb >> 8 & 255, b = argb & 255;
        int mx = Math.max(r, Math.max(g, b)), mn = Math.min(r, Math.min(g, b));
        return mx >= 0x90 && (mx - mn) / (float) mx >= .25f;
    }

    /** {@link #tint} for an RGB value (no alpha bits). */
    private static int tintRgb(int rgb) { return tint(0xFF000000 | rgb) & 0xFFFFFF; }

    private static boolean identity() { return kind == Kx.GLASS && hue == 0 && look.sat() == 100 && look.bright() == 100; }

    /**
     * Colours of the new menu for any look, for the Theme page's miniature previews: {panel top, panel bottom, card
     * top, card bottom, line, text, muted, chip, switch off, knob off, tile from, tile to, save top, save bottom,
     * save text, accent, track top, track bottom, active tab, bg}. Built with the same code as the live tokens, then
     * the live tokens are restored. Cached per look.
     */
    public static int[] mini(Kx.Look l) {
        boolean want = strong;
        String key = l.key() + "|" + want;
        int[] cached = MINI.get(key);
        if (cached != null) return cached;
        Kx.Look liveLook = look;
        float liveHue = hue;
        int liveKind = kind;
        boolean liveBlue = blueAccent;
        build(l, Math.round(l.hue() / 3f) * 3f, l.kind(), want, false);
        Palette p = palette();
        int[] out = {PANEL_TOP, PANEL_BOTTOM, CARD_TOP, CARD_BOTTOM, LINE, TEXT, MUTED, CHIP_BG, SWITCH_TRACK_OFF, KNOB_OFF,
                TILE_FROM, TILE_TO, SAVE_TOP, SAVE_BOTTOM, SAVE_TEXT, p.accentArgb(), 0xFF000000 | p.trackTop(),
                0xFF000000 | p.trackBottom(), ACTIVE_BG, BG};
        build(liveLook, liveHue, liveKind, want, liveBlue);
        if (MINI.size() > 96) MINI.clear();
        MINI.put(key, out);
        return out;
    }

    private static final java.util.Map<String, int[]> MINI = new java.util.HashMap<>();

    /** Runs every switchable token through {@link #tint}. INK and GRID_FADE are RGB-only tokens. */
    private static void recolourAll() {
        if (identity()) return;
        BG = tint(BG); TEXT = tint(TEXT); TEXT_2 = tint(TEXT_2); MUTED = tint(MUTED); LINE = tint(LINE); LINE_2 = tint(LINE_2);
        CHIP_BG = tint(CHIP_BG); INPUT_BG = tint(INPUT_BG); ACTIVE_BG = tint(ACTIVE_BG); HIGHLIGHT = tint(HIGHLIGHT);
        INK = tintRgb(INK);
        PANEL_TOP = tint(PANEL_TOP); PANEL_MID = tint(PANEL_MID); PANEL_BOTTOM = tint(PANEL_BOTTOM);
        CARD_TOP = tint(CARD_TOP); CARD_MID = tint(CARD_MID); CARD_BOTTOM = tint(CARD_BOTTOM); CARD_INSET = tint(CARD_INSET);
        TILE_FROM = tint(TILE_FROM); TILE_MID = tint(TILE_MID); TILE_TO = tint(TILE_TO);
        SWITCH_TRACK_OFF = tint(SWITCH_TRACK_OFF); KNOB_OFF = tint(KNOB_OFF); KNOB_ON = tint(KNOB_ON);
        SLIDER_TRACK = tint(SLIDER_TRACK); SLIDER_BORDER = tint(SLIDER_BORDER); SETTINGS_FILL = tint(SETTINGS_FILL);
        SWATCH_RING_INNER = tint(SWATCH_RING_INNER); SWATCH_RING_OUTER = tint(SWATCH_RING_OUTER);
        SEARCH_BORDER_ACTIVE = tint(SEARCH_BORDER_ACTIVE); SEARCH_PLACEHOLDER = tint(SEARCH_PLACEHOLDER);
        PREVIEW_TOP = tint(PREVIEW_TOP); PREVIEW_BOTTOM = tint(PREVIEW_BOTTOM);
        GROUND_TOP = tint(GROUND_TOP); GROUND = tint(GROUND);
        LIVE_CHIP_FILL = tint(LIVE_CHIP_FILL); LIVE_CHIP_TEXT = tint(LIVE_CHIP_TEXT);
        SAVE_TOP = tint(SAVE_TOP); SAVE_MID = tint(SAVE_MID); SAVE_BOTTOM = tint(SAVE_BOTTOM);
        SAVE_BORDER = tint(SAVE_BORDER); SAVE_TEXT = tint(SAVE_TEXT);
        GRID_FADE = tintRgb(GRID_FADE);
        RING_0 = tint(RING_0); RING_1 = tint(RING_1); RING_2 = tint(RING_2);
        STAR_BLUE = tint(STAR_BLUE); STAR_WHITE = tint(STAR_WHITE);
        TAG_MONO_TEXT = tint(TAG_MONO_TEXT); TAG_MONO_FILL = tint(TAG_MONO_FILL); TAG_MONO_BORDER = tint(TAG_MONO_BORDER);
        TAG_MONO_GLOW = tint(TAG_MONO_GLOW);
        TAG_SERIF_TEXT = tint(TAG_SERIF_TEXT); TAG_SERIF_FILL = tint(TAG_SERIF_FILL); TAG_SERIF_BORDER = tint(TAG_SERIF_BORDER);
        TAG_SERIF_GLOW = tint(TAG_SERIF_GLOW);
        // WARN, LIVE and the cost colours are status colours (amber / green / red): they keep their meaning in every theme
    }

    /**
     * Black: the two-tone look pushed darker (panel near-black top to bottom, near-black cards and inputs), every purple
     * accent kept. In the strong-glass look the panel stays a little see-through.
     */
    static void setBlack(boolean strongLook) {
        BG = 0xFF040407;
        CHIP_BG = rgba(5, 5, 9, .62);
        INPUT_BG = rgba(5, 5, 9, .72);
        INK = 0x000000;
        if (strongLook) {
            PANEL_TOP = 0xB4100E18;
            PANEL_MID = 0xBC0B0A12;
            PANEL_BOTTOM = 0xC407070C;
        } else {
            PANEL_TOP = 0xEB0F0E17;
            PANEL_MID = 0xEF0A0A10;
            PANEL_BOTTOM = 0xF306060A;
            CARD_TOP = rgba(17, 16, 24, .94);
            CARD_MID = rgba(13, 12, 19, .94);
            CARD_BOTTOM = rgba(9, 9, 14, .94);
        }
        SWITCH_TRACK_OFF = strongLook ? 0x99121118 : 0xFF15141B;
        SLIDER_TRACK = strongLook ? 0x99121118 : 0xFF1A1921;
        SETTINGS_FILL = strongLook ? rgba(255, 255, 255, .04) : rgba(5, 5, 9, .50);
        SWATCH_RING_INNER = 0xFF08080C;
        PREVIEW_TOP = 0xFF0C0B13;
        PREVIEW_BOTTOM = 0xFF040406;
        LIVE_CHIP_FILL = rgba(4, 4, 7, .72);
        GRID_FADE = 0x08080C;
        GRID_FADE_A = strongLook ? .70 : 1;
    }

    /**
     * Nightfall = the website's look: neutral navy surfaces, grey pills and icon tiles, thin cool borders. Violet is only
     * on what is switched on. Every purple token of the normal look is replaced here.
     */
    static void setNightfall(boolean strongLook) {
        BG = 0xFF07080E;
        TEXT = 0xFFEEF1F8;
        TEXT_2 = 0xFFC3C8D8;
        MUTED = 0xFF858BA3;
        LINE = rgba(214, 222, 245, .09);
        LINE_2 = rgba(214, 222, 245, .14);
        CHIP_BG = rgba(17, 19, 29, .72);
        INPUT_BG = rgba(17, 19, 29, .80);
        ACTIVE_BG = 0xFF242735;
        HIGHLIGHT = rgba(255, 255, 255, .07);
        INK = 0x000000;
        PANEL_TOP = strongLook ? 0xC0181B28 : 0xF6141722;
        PANEL_MID = strongLook ? 0xC40F111A : 0xF70E1018;
        PANEL_BOTTOM = strongLook ? 0xC80B0C14 : 0xF80B0C13;
        CARD_TOP = rgba(14, 15, 23, .96);
        CARD_MID = rgba(13, 14, 22, .96);
        CARD_BOTTOM = rgba(12, 13, 20, .96);
        CARD_INSET = rgba(255, 255, 255, .03);
        TILE_FROM = 0xFF171A26;
        TILE_MID = 0xFF141722;
        TILE_TO = 0xFF12141E;
        SWITCH_TRACK_OFF = 0xFF272B3D;
        KNOB_OFF = 0xFF9298AE;
        KNOB_ON = 0xFFFFFFFF;
        SLIDER_TRACK = 0xFF222537;
        SLIDER_BORDER = rgba(214, 222, 245, .14);
        SETTINGS_FILL = rgba(9, 10, 16, .55);
        SWATCH_RING_INNER = 0xFF0B0C15;
        SEARCH_BORDER_ACTIVE = rgba(167, 139, 250, .55);
        SEARCH_PLACEHOLDER = 0xFF858BA3;
        PREVIEW_TOP = 0xFF12141F;
        PREVIEW_BOTTOM = 0xFF08090F;
        GROUND_TOP = 0xFF262A3D;
        GROUND = 0xFF161927;
        LIVE_CHIP_FILL = rgba(8, 9, 14, .72);
        LIVE_CHIP_TEXT = 0xFFC3C8D8;
        SAVE_TOP = 0xFFF4F6FB;
        SAVE_MID = 0xFFE7EAF4;
        SAVE_BOTTOM = 0xFFD8DDEC;
        SAVE_BORDER = 0x66FFFFFF;
        SAVE_TEXT = 0xFF0B0C15;
        GRID_FADE = 0x0C0D14;
        GRID_FADE_A = 1;
        SWITCH_GLOW_A = .35;
        TAG_MONO_TEXT = 0xFFC3C8D8;
        TAG_MONO_FILL = rgba(167, 139, 250, .10);
        TAG_MONO_BORDER = rgba(167, 139, 250, .35);
        TAG_MONO_GLOW = rgba(0, 0, 0, 0);
        TAG_SERIF_TEXT = 0xFFC3C8D8;
        TAG_SERIF_FILL = rgba(214, 222, 245, .05);
        TAG_SERIF_BORDER = rgba(214, 222, 245, .18);
        TAG_SERIF_GLOW = rgba(0, 0, 0, 0);
    }

    /** True while the Nightfall base is applied (Nightfall, Aurora, Twilight or a Custom mix on it). */
    public static boolean nightfall() { return kind == Kx.NIGHT; }

    /** The normal look: purple for everything active, the design's near-black (slightly purple) as the second colour. */
    static void setNormal() {
        BG = 0xFF07060E;
        TEXT = 0xFFFFFFFF;
        TEXT_2 = 0xFFD6CCF7;
        MUTED = 0xFFA99BD6;
        LINE = rgba(214, 204, 247, .14);
        LINE_2 = rgba(214, 204, 247, .26);
        CHIP_BG = rgba(10, 9, 20, .55);
        INPUT_BG = rgba(10, 9, 20, .62);
        ACTIVE_BG = rgba(139, 92, 246, .80);
        HIGHLIGHT = rgba(255, 255, 255, .35);
        WARN = 0xFFE6C47A;
        LIVE = 0xFF4DE89A;
        COST_LOW = 0xFF7FD9A8;
        COST_MED = 0xFFE6C47A;
        COST_HIGH = 0xFFF29A86;
        INK = 0x03050C;

        PANEL_TOP = 0xDB2A1460;
        PANEL_MID = 0xE3130B28;
        PANEL_BOTTOM = 0xEB0A0B15;
        PANEL_MID_AT = .42;
        PANEL_ANGLE = 180;
        CARD_TOP = rgba(22, 20, 38, .92);
        CARD_MID = rgba(17, 16, 31, .92);
        CARD_BOTTOM = rgba(13, 12, 24, .92);
        CARD_INSET = rgba(255, 255, 255, .14);
        TILE_FROM = 0xFFA78BFA;
        TILE_MID = 0xFF8B5CF6;
        TILE_TO = 0xFF6D28D9;
        SWITCH_TRACK_OFF = 0xFF1C1A2C;
        KNOB_OFF = 0xFFC9BCF2;
        KNOB_ON = 0xFFFFFFFF;
        SLIDER_TRACK = 0xFF221F31;
        SLIDER_BORDER = rgba(214, 204, 247, .22);
        SETTINGS_FILL = rgba(9, 8, 18, .42);
        SWATCH_RING_INNER = 0xFF0D0B18;
        SWATCH_RING_OUTER = 0xFFF0F2F8;
        SEARCH_BORDER_ACTIVE = rgba(196, 181, 253, .60);
        SEARCH_PLACEHOLDER = 0xFFB3A6DD;
        PREVIEW_TOP = 0xFF110E26;
        PREVIEW_BOTTOM = 0xFF06050F;
        GROUND_TOP = 0xFF5B2FC7;
        GROUND = 0xFF2A1466;
        LIVE_CHIP_FILL = rgba(8, 7, 16, .65);
        LIVE_CHIP_TEXT = 0xFFE4DAFF;
        SAVE_TOP = 0xFFC4B5FD;
        SAVE_MID = 0xFFA78BFA;
        SAVE_BOTTOM = 0xFF7C3AED;
        SAVE_BORDER = 0xFFD9CCFF;
        SAVE_TEXT = 0xFFFFFFFF;
        GRID_FADE = 0x0B0A16;
        GRID_FADE_A = 1;
        RING_0 = rgba(255, 255, 255, .50);
        RING_1 = rgba(255, 255, 255, .14);
        RING_2 = rgba(255, 255, 255, .08);
        STAR_BLUE = 0xFFDFE8FF;
        STAR_WHITE = 0xFFFFFFFF;
        SWITCH_GLOW_A = .45;

        TAG_MONO_TEXT = 0xFFEADFFF;
        TAG_MONO_FILL = rgba(167, 139, 250, .20);
        TAG_MONO_BORDER = rgba(196, 181, 253, .55);
        TAG_MONO_GLOW = rgba(124, 58, 237, .40);
        TAG_SERIF_TEXT = 0xFFE6DCFF;
        TAG_SERIF_FILL = rgba(183, 156, 255, .10);
        TAG_SERIF_BORDER = rgba(183, 156, 255, .40);
        TAG_SERIF_GLOW = rgba(150, 110, 255, .20);
    }

    /** The strong look: the classic Krovex menu's glass (Kx.glass / Kx.gloss / Pill.PRIMARY / toggle), brighter and see-through. */
    static void setStrong() {
        setNormal();                       // shared values (text, warn, live, cost, tags, stars ...), then the glass ones
        BG = 0xFF12072B;
        MUTED = 0xFFC9BCF2;
        LINE = rgba(255, 255, 255, .20);
        LINE_2 = rgba(255, 255, 255, .34);
        CHIP_BG = rgba(255, 255, 255, .10);
        INPUT_BG = rgba(255, 255, 255, .12);
        ACTIVE_BG = 0xE67C3AED;
        HIGHLIGHT = rgba(255, 255, 255, .50);

        PANEL_TOP = 0x8C28125A;
        PANEL_MID = 0x95200E48;
        PANEL_BOTTOM = 0x9E160934;
        PANEL_MID_AT = .5;
        PANEL_ANGLE = 160;
        CARD_TOP = 0x29FFFFFF;
        CARD_MID = 0x0DFFFFFF;
        CARD_BOTTOM = 0x14A078FF;
        CARD_INSET = 0x73FFFFFF;
        TILE_FROM = L1;
        TILE_MID = ACC;
        TILE_TO = ACC3;
        SWITCH_TRACK_OFF = 0x8C1A0B3D;
        KNOB_OFF = 0xFFFFFFFF;
        SLIDER_TRACK = 0x8C1A0B3D;
        SLIDER_BORDER = 0x59FFFFFF;
        SETTINGS_FILL = rgba(255, 255, 255, .05);
        SWATCH_RING_INNER = 0xFF1A0B3D;
        SEARCH_BORDER_ACTIVE = rgba(196, 181, 253, .80);
        SEARCH_PLACEHOLDER = 0xFFC9BCF2;
        PREVIEW_TOP = 0xC822115A;
        PREVIEW_BOTTOM = 0xD20E0626;
        LIVE_CHIP_FILL = 0xB81A0B3D;
        SAVE_TOP = L1;
        SAVE_MID = L2;
        SAVE_BOTTOM = ACC;
        SAVE_BORDER = 0x66FFFFFF;
        GRID_FADE = 0x160934;
        GRID_FADE_A = .62;
        RING_0 = rgba(255, 255, 255, .62);
        RING_1 = rgba(255, 255, 255, .22);
        RING_2 = rgba(255, 255, 255, .12);
        SWITCH_GLOW_A = .70;
    }

    // ------------------------------------------------------------------ 3.2 accent palettes (RGB only)

    /** Every field is 0xRRGGBB; the alpha is given where the colour is used (combine with {@link #a(int, double)}). */
    public record Palette(int accent, int bgGlowTop, int bgGlowBottom, int panelRingEnd, int panelGlow, int logoGlow,
                          int glare, int edgeInner, int edgeOuter, int hoverBorder, int cardGlow,
                          int trackTop, int trackBottom, int switchGlow, int buttonGlow) {
        /** The accent as an opaque ARGB colour. */
        public int accentArgb() { return 0xFF000000 | accent; }
    }

    public static final Palette BLUE = new Palette(0x8FB6FF, 0x1F317A, 0x1C2654, 0x8FB6FF, 0x4D82FF, 0x9BBEFF,
            0xD0E0FF, 0xC2D6FF, 0x8FB6FF, 0xB4CDFF, 0x4D82FF, 0xA3C2FF, 0x5F8FE8, 0x6699FF, 0x6699FF);
    public static final Palette VIOLET = new Palette(0xA78BFA, 0x5B21B6, 0x4C1D95, 0xC4B5FD, 0x7C3AED, 0xC4B5FD,
            0xEDE4FF, 0xE0D4FF, 0xA78BFA, 0xD4C4FF, 0x7C3AED, 0xC4B5FD, 0x7C3AED, 0x8B5CF6, 0x8B5CF6);
    /** Violet for the strong look: the classic toggle's light glow, brighter card / panel glow. */
    public static final Palette VIOLET_STRONG = new Palette(0xA78BFA, 0x5B21B6, 0x4C1D95, 0xC4B5FD, 0x8B5CF6, 0xC4B5FD,
            0xEDE4FF, 0xE0D4FF, 0xA78BFA, 0xD4C4FF, 0x8B5CF6, 0xC4B5FD, 0x7C3AED, 0xC4B5FD, 0x7C3AED);

    /** Nightfall: navy glows, violet only on switches and the accent. */
    public static final Palette NIGHT = new Palette(0xA78BFA, 0x171A2C, 0x10121F, 0x3A3F58, 0x1C2036, 0xC4B5FD,
            0xDFE4F5, 0xC4B5FD, 0xA78BFA, 0x8B7FD0, 0x2A2F4A, 0xA78BFA, 0xA78BFA, 0x8B5CF6, 0x2A2F4A);

    private static Palette palette;

    /**
     * The palette picked by {@code KxPrefs.get().deckAccent}: "blue" (only in the Purple Glass theme: the other themes
     * colour the accents themselves), otherwise violet (the default; strong variant in the strong look), recoloured by
     * the menu theme ({@link #tint}). Rebuilt when {@link #refresh()} changes the tokens.
     */
    public static Palette palette() {
        Palette p = palette;
        if (p != null) return p;
        Palette base = nightfall() ? NIGHT : blueAccent ? BLUE : strong ? VIOLET_STRONG : VIOLET;
        if (!identity()) {
            base = new Palette(tintRgb(base.accent()), tintRgb(base.bgGlowTop()), tintRgb(base.bgGlowBottom()), tintRgb(base.panelRingEnd()),
                    tintRgb(base.panelGlow()), tintRgb(base.logoGlow()), tintRgb(base.glare()), tintRgb(base.edgeInner()),
                    tintRgb(base.edgeOuter()), tintRgb(base.hoverBorder()), tintRgb(base.cardGlow()), tintRgb(base.trackTop()),
                    tintRgb(base.trackBottom()), tintRgb(base.switchGlow()), tintRgb(base.buttonGlow()));
        }
        palette = base;
        return base;
    }

    /** Classic purples (L1 / L2 / ACC / ACC3) after the menu theme. */
    public static int l1() { return tint(L1); }
    public static int l2() { return tint(L2); }
    public static int acc() { return tint(ACC); }
    public static int acc3() { return tint(ACC3); }

    // ------------------------------------------------------------------ 3.4 radii (design px; border is always 1 px inside)

    public static final float R_PANEL_RING = 22, R_PANEL = 21;
    public static final float R_TAB_GROUP = 21.175f, R_TAB = 15.175f;
    public static final float R_SEARCH = 19, R_KEY_HINT = 6;
    public static final float R_CATEGORY_GROUP = 20, R_PILL = 15;
    public static final float R_CARD = 18, R_SETTINGS = 17, R_ICON_TILE = 10;
    public static final float R_SWITCH = 12, R_KNOB = 9;
    public static final float R_SWATCH = 11, R_SWATCH_RING_OUTER = 14.5f, R_SWATCH_RING_INNER = 13;
    public static final float R_KEYBIND = 6, R_ENUM_PILL = 13;
    public static final float R_SLIDER = 3.5f, R_THUMB = 8, R_THUMB_DRAG = 8.5f;
    public static final float R_PREVIEW = 14, R_GROUND = 13, R_LIVE_CHIP = 6, R_DOT = 3;
    /** Edition tag and Save button: radius = height / 2. */
    public static float pill(float height) { return height / 2f; }
}
