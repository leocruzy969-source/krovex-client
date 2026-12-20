package com.krovex.client.gui.deck;

import com.krovex.client.gui.deck.DeckGfx.Grad;

/**
 * Derived fills of the new menu that depend on the current look ({@link DeckTheme#strong()}), plus the strong look's
 * gloss and active pill. Gradients are rebuilt only when {@link DeckTheme#version()} changes.
 */
final class DeckFx {
    private DeckFx() {}

    /** Kx.gloss: the top 48% of a rounded box fades from white .22 to clear. */
    private static final Grad GLOSS = Grad.stops(180, new int[] {0x38FFFFFF, 0x00FFFFFF, 0x00FFFFFF}, new double[] {0, .48, 1});
    /** Kx.navOn(): the selected sidebar entry of the classic menu (after the menu theme, rebuilt with the tokens). */
    private static Grad NAV_ON;
    /** Glow under an active strong pill (Kx navItem shadow 0x8C7C3AED, 8 down, 22 blur), after the menu theme. */
    private static int ACTIVE_GLOW = 0x8C7C3AED;

    private static int built = -1;
    private static Grad panel, card, tile, settings, fade, trackOff, sliderTrack, active, ringOuter, ringInner, save;

    private static void ensure() {
        if (built == DeckTheme.version()) return;
        built = DeckTheme.version();
        boolean st = DeckTheme.strong();
        NAV_ON = DeckTheme.nightfall() ? Grad.solid(DeckTheme.ACTIVE_BG) : Grad.of(145, DeckTheme.l2(), DeckTheme.acc());
        ACTIVE_GLOW = DeckTheme.nightfall() ? 0x40000000 : DeckTheme.tint(0x8C7C3AED);
        panel = Grad.stops(DeckTheme.PANEL_ANGLE, new int[] {DeckTheme.PANEL_TOP, DeckTheme.PANEL_MID, DeckTheme.PANEL_BOTTOM},
                new double[] {0, DeckTheme.PANEL_MID_AT, 1});
        card = st ? Grad.stops(160, new int[] {DeckTheme.CARD_TOP, DeckTheme.CARD_MID, DeckTheme.CARD_BOTTOM}, new double[] {0, .45, 1})
                : Grad.of(180, DeckTheme.CARD_TOP, DeckTheme.CARD_BOTTOM);
        tile = st ? Grad.stops(145, new int[] {DeckTheme.TILE_FROM, DeckTheme.TILE_MID, DeckTheme.TILE_TO}, new double[] {0, .6, 1})
                : Grad.of(160, DeckTheme.TILE_FROM, DeckTheme.TILE_TO);
        settings = Grad.solid(DeckTheme.SETTINGS_FILL);
        fade = Grad.of(180, DeckTheme.a(DeckTheme.GRID_FADE, 0), DeckTheme.a(DeckTheme.GRID_FADE, DeckTheme.GRID_FADE_A));
        trackOff = Grad.solid(DeckTheme.SWITCH_TRACK_OFF);
        sliderTrack = Grad.solid(DeckTheme.SLIDER_TRACK);
        active = Grad.solid(DeckTheme.ACTIVE_BG);
        ringOuter = Grad.solid(DeckTheme.SWATCH_RING_OUTER);
        ringInner = Grad.solid(DeckTheme.SWATCH_RING_INNER);
        save = st ? Grad.of(145, DeckTheme.SAVE_TOP, DeckTheme.SAVE_BOTTOM)
                : Grad.stops(180, new int[] {DeckTheme.SAVE_TOP, DeckTheme.SAVE_MID, DeckTheme.SAVE_BOTTOM}, new double[] {0, .5, 1});
    }

    private static int kxBuilt = -1;
    private static com.krovex.client.gui.kx.Kx.DeckLook kx;

    /** The card and main button of this menu for the classic pages it shows. */
    static com.krovex.client.gui.kx.Kx.DeckLook kxLook() {
        if (kx == null || kxBuilt != DeckTheme.version()) {
            kxBuilt = DeckTheme.version();
            kx = new com.krovex.client.gui.kx.Kx.DeckLook(
                    com.krovex.client.gui.kx.KxPaint.Gradient.of(180, DeckTheme.CARD_TOP, DeckTheme.CARD_BOTTOM), DeckTheme.LINE, DeckTheme.CARD_INSET,
                    com.krovex.client.gui.kx.KxPaint.Gradient.stops(180, new int[] {DeckTheme.SAVE_TOP, DeckTheme.SAVE_MID, DeckTheme.SAVE_BOTTOM}, new double[] {0, .5, 1}),
                    DeckTheme.SAVE_BORDER, DeckTheme.SAVE_TEXT);
        }
        return kx;
    }

    static boolean strong() { return DeckTheme.strong(); }

    static Grad panelFill() { ensure(); return panel; }
    static Grad cardFill() { ensure(); return card; }
    static Grad tileFill() { ensure(); return tile; }
    static Grad settingsFill() { ensure(); return settings; }
    static Grad gridFade() { ensure(); return fade; }
    static Grad trackOff() { ensure(); return trackOff; }
    static Grad sliderTrack() { ensure(); return sliderTrack; }
    static Grad activeSolid() { ensure(); return active; }
    static Grad ringOuter() { ensure(); return ringOuter; }
    static Grad ringInner() { ensure(); return ringInner; }
    static Grad saveFill() { ensure(); return save; }

    private static DeckTheme.Palette trackPal;
    private static boolean trackStrong;
    private static Grad trackOn;

    /** Switch-on track: normal = trackTop -> trackBottom at 180 degrees; strong = the same stops at 145 (Kx.on()). */
    static Grad trackOn(DeckTheme.Palette p) {
        boolean st = DeckTheme.strong();
        if (p != trackPal || st != trackStrong || trackOn == null) {   // palette() is a new object after every theme change
            trackPal = p;
            trackStrong = st;
            trackOn = Grad.of(st ? 145 : 180, 0xFF000000 | p.trackTop(), 0xFF000000 | p.trackBottom());
        }
        return trackOn;
    }

    /** The strong look's sheen on a rounded box (call only when {@link #strong()}). */
    static void gloss(float x, float y, float w, float h, float radius) {
        DeckGfx.box(x, y, w, h, radius, GLOSS, 0, 0);
    }

    /**
     * The selected tab / category pill / sidebar row. Normal: ACTIVE_BG with the inset top light (the original look).
     * Strong: the classic sidebar's purple gradient pill (L2 -> ACC, 145 degrees) with a purple glow and the gloss.
     */
    static void activePill(float x, float y, float w, float h, float radius) {
        if (!DeckTheme.strong()) {
            DeckGfx.box(x, y, w, h, radius, activeSolid(), 0, DeckTheme.HIGHLIGHT);
            return;
        }
        ensure();
        DeckGfx.shadow(x, y, w, h, radius, 0, 8, 22, ACTIVE_GLOW);
        DeckGfx.box(x, y, w, h, radius, NAV_ON, 0, DeckTheme.HIGHLIGHT);
        gloss(x, y, w, h, radius);
    }
}
