package com.krovex.client.gui.deck;

import com.krovex.client.gui.deck.DeckGfx.Grad;
import com.krovex.client.gui.deck.DeckHits.Cursor;
import com.krovex.client.gui.deck.DeckType.Style;

/**
 * Public drawing parts of the new menu ("deck") for the new pause screen
 * ({@code gui.kx.screens.pause.PauseNew}), which lives in another package. Every part is drawn exactly like its
 * counterpart in the deck menu (same tokens from {@link DeckTheme}, same fills from {@link DeckFx}), so the pause
 * screen follows the menu theme (Purple Glass, Monochrome, Custom hue, Black, strong glass) by itself. Coordinates are
 * design px of the deck frame; call only between {@link DeckGfx#begin} and {@link DeckGfx#end}. Nothing here changes
 * how the deck menu itself looks.
 */
public final class DeckPauseKit {
    private DeckPauseKit() {}

    /** The one colour that does not follow the theme: the exit button's red. */
    public static final int RED_LINE = 0xD9F87171, RED_ICON = 0xFFF87171, RED_TEXT = 0xFFFCA5A5, RED_FILL = 0xEF4444;

    // ------------------------------------------------------------------ surfaces

    /** The deck glass panel (shadows, gradient ring, body), as the menu's main panel and the quick popup use it. */
    public static void panel(float x, float y, float w, float h) {
        DeckMenuScreen.panelAt(x, y, w, h);
    }

    /** A deck card (the quick popup's favourite card at rest): soft shadow, card gradient, hairline, inset top light. */
    public static void card(float x, float y, float w, float h, float radius) {
        DeckGfx.shadow(x, y, w, h, radius, 0, 12, 30, DeckTheme.a(DeckTheme.INK, .45));
        DeckGfx.box(x, y, w, h, radius, DeckFx.cardFill(), DeckTheme.LINE, DeckTheme.CARD_INSET);
    }

    /** A small floating card (name card above the model): the card look with a slightly stronger shadow. */
    public static void floatCard(float x, float y, float w, float h, float radius) {
        DeckGfx.shadow(x, y, w, h, radius, 0, 14, 36, DeckTheme.a(DeckTheme.INK, .55));
        DeckGfx.box(x, y, w, h, radius, DeckFx.cardFill(), DeckTheme.LINE_2, DeckTheme.CARD_INSET);
    }

    /** The music placeholder tile (no cover): the module icon tile fill. */
    public static void tile(float x, float y, float w, float h, float radius) {
        DeckGfx.box(x, y, w, h, radius, DeckFx.tileFill(), DeckTheme.LINE_2, 0);
    }

    /** 1px divider line in the panel hairline colour. */
    public static void divider(float x, float y, float w) {
        DeckGfx.rect(x, y, w, 1, DeckTheme.LINE);
    }

    // ------------------------------------------------------------------ Dock pause screen

    /** The deck panel glass at any corner radius ({@code drop} = strength of the dark shadow, 1 = the menu panel's). */
    public static void glassPanel(float x, float y, float w, float h, float r, double drop) {
        DeckGfx.shadow(x, y, w, h, r, 0, 26, 70, DeckTheme.a(DeckTheme.INK, .66 * drop));
        DeckGfx.box(x, y, w, h, r, DeckFx.panelFill(), DeckTheme.LINE_2, DeckTheme.HIGHLIGHT);
    }

    /** The Dock's big primary button (the theme's Save fill) with an optional key chip after the label. */
    public static void dockBack(String id, String label, String key, float x, float y, float w, float h, float r,
                                boolean enabled, boolean down, Runnable press) {
        boolean st = DeckFx.strong(), over = enabled && DeckHits.isTop(id);
        float hv = DeckAnim.smooth(id + ":h", 0).to(over ? 1 : 0, 240);
        float kw = key == null ? 0 : DeckType.width(Style.VALUE, key) + 14, gap = 10, room = w - 28;
        boolean chip = key != null && DeckType.width(Style.D_BACK, label) + gap + kw <= room;
        Style ts = chip || DeckType.width(Style.D_BACK, label) <= room ? Style.D_BACK : Style.D_LABEL;
        String shown = fit(ts, label, room);
        if (!enabled) DeckGfx.pushAlpha(.5f);
        if (over && down) DeckGfx.pushOffset(0, 1.5f);
        try {
            DeckGfx.shadow(x, y, w, h, r, 0, 7, 25, DeckTheme.a(DeckTheme.INK, .42));
            if (hv > 0) DeckGfx.shadow(x, y, w, h, r, 0, 0, 26, DeckTheme.a(DeckTheme.palette().buttonGlow(), .40 * hv));
            DeckGfx.box(x, y, w, h, r, DeckFx.saveFill(), DeckTheme.SAVE_BORDER, DeckTheme.SAVE_BORDER);
            if (st) DeckFx.gloss(x, y, w, h, r);
            if (hv > 0) DeckGfx.box(x, y, w, h, r, DeckControls.solid(DeckTheme.a(0xFFFFFF, .28 * hv)), 0, 0);
            float lw = DeckType.width(ts, shown), tx = x + (w - lw - (chip ? gap + kw : 0)) / 2, cy = y + h / 2;
            DeckType.draw(ts, shown, tx, cy, DeckTheme.SAVE_TEXT);
            if (chip) {
                DeckGfx.box(tx + lw + gap, cy - 10.5f, kw, 21, 5.5f, null, DeckTheme.a(DeckTheme.SAVE_TEXT, .28), 0);
                DeckType.draw(Style.VALUE, key, tx + lw + gap + 7, cy, DeckTheme.SAVE_TEXT);
            }
        } finally {
            if (over && down) DeckGfx.popOffset();
            if (!enabled) DeckGfx.popAlpha();
        }
        DeckHits.add(id, x, y, w, h, enabled ? Cursor.HAND : Cursor.ARROW, enabled ? press : null);
    }

    /** One entry of the Dock: icon tile with the label under it; hover (or {@code selected}) fills the cell. */
    public static void dockCell(String id, String label, Style ts, String icon, float stroke, float x, float y, float w, float h, float r,
                                boolean enabled, boolean selected, boolean down, Runnable press) {
        boolean over = enabled && DeckHits.isTop(id);
        float hv = DeckAnim.smooth(id + ":h", 0).to(over || selected ? 1 : 0, 240);
        if (!enabled) DeckGfx.pushAlpha(.45f);
        if (over && down) DeckGfx.pushOffset(0, 1.5f);
        try {
            if (hv > 0) {
                DeckGfx.pushAlpha(hv);
                DeckGfx.box(x, y, w, h, r, DeckFx.activeSolid(), DeckTheme.LINE_2, DeckTheme.HIGHLIGHT);
                DeckGfx.popAlpha();
            }
            float tile = 34, is = 18, th = ts.size * 1.2f, gap = 8, ty = y + (h - tile - gap - th) / 2, tx = x + (w - tile) / 2;
            DeckGfx.box(tx, ty, tile, tile, 10, DeckFx.tileFill(), DeckTheme.LINE_2, 0);
            int ic = DeckFx.strong() ? 0xFFFFFFFF : DeckTheme.lerp(DeckTheme.TEXT_2, 0xFF000000 | DeckTheme.palette().hoverBorder(), hv);
            DeckGfx.icon(icon, tx + (tile - is) / 2, ty + (tile - is) / 2, is, stroke, ic);
            DeckType.drawCentre(ts, fit(ts, label, w - 4), x + w / 2, ty + tile + gap + th / 2, DeckTheme.lerp(DeckTheme.TEXT_2, DeckTheme.TEXT, hv));
        } finally {
            if (over && down) DeckGfx.popOffset();
            if (!enabled) DeckGfx.popAlpha();
        }
        DeckHits.add(id, x, y, w, h, enabled ? Cursor.HAND : Cursor.ARROW, enabled ? press : null);
    }

    /** The Dock's exit button: fixed red outline, icon over the label (one or two lines). */
    public static void dockExit(String id, java.util.List<String> lines, Style ts, String icon, float x, float y, float w, float h, float r,
                                boolean enabled, boolean down, Runnable press) {
        boolean over = enabled && DeckHits.isTop(id);
        float hv = DeckAnim.smooth(id + ":h", 0).to(over ? 1 : 0, 240);
        if (!enabled) DeckGfx.pushAlpha(.5f);
        if (over && down) DeckGfx.pushOffset(0, 1.5f);
        try {
            DeckGfx.box(x, y, w, h, r, DeckControls.solid(DeckTheme.a(RED_FILL, .07 + .17 * hv)), DeckTheme.a(RED_ICON, .34 + .36 * hv), 0);
            float is = 18, gap = 9, lh = ts.size * 1.25f, top = y + (h - is - gap - lh * lines.size()) / 2;
            DeckGfx.icon(icon, x + (w - is) / 2, top, is, 1.8f, RED_TEXT);
            for (int i = 0; i < lines.size(); i++)
                DeckType.drawCentre(ts, fit(ts, lines.get(i), w - 10), x + w / 2, top + is + gap + lh * (i + .5f), RED_TEXT);
        } finally {
            if (over && down) DeckGfx.popOffset();
            if (!enabled) DeckGfx.popAlpha();
        }
        DeckHits.add(id, x, y, w, h, enabled ? Cursor.HAND : Cursor.ARROW, enabled ? press : null);
    }

    /** The menu header's K logo with its glow, the 30 x 28 mark centred on cy, left edge x. */
    public static void logo(float x, float cy) {
        DeckGfx.glow(x + 17, cy, DeckMenuScreen.LOGO_GLOW_D, DeckTheme.a(DeckTheme.palette().logoGlow(), .22));
        DeckGfx.image("deck-k-logo", x, cy - DeckMenuScreen.LOGO_H / 2, DeckMenuScreen.LOGO_W, DeckMenuScreen.LOGO_H, 0xFFFFFFFF,
                false, DeckMenuScreen::kLogo);
    }

    /** Width of {@link #logo} plus its gap to the wordmark (the menu header's NAME_X - LOGO_X). */
    public static float logoAdvance() { return DeckMenuScreen.NAME_X - DeckMenuScreen.LOGO_X; }

    /** A thin ring (on top of a picture drawn between deck passes, like the quick popup's sky picture). */
    public static void pictureRing(float x, float y, float w, float h, float radius) {
        DeckGfx.ring(x, y, w, h, radius, DeckTheme.LINE_2);
    }

    // ------------------------------------------------------------------ text

    /** {@code text} shortened with an ellipsis to fit maxW (design px). */
    public static String fit(Style st, String text, float maxW) {
        return DeckControls.ellipsize(st, text == null ? "" : text, maxW);
    }

    /** Width of a mono tag ("beta" / "you" look of the menu header). */
    public static float tagWidth(String text) {
        return DeckType.width(Style.TAG_MONO, text) + 2 * DeckMenuScreen.TAG_MONO_PAD;
    }

    /** The menu header's mono tag (accent glow, pill), left edge x, centred on cy. Returns its width. */
    public static float tag(String text, float x, float cy) {
        float w = tagWidth(text), h = DeckMenuScreen.TAG_MONO_H, r = DeckTheme.pill(h), y = cy - h / 2;
        DeckGfx.shadow(x, y, w, h, r, 0, 0, 14, DeckTheme.TAG_MONO_GLOW);
        DeckGfx.box(x, y, w, h, r, Grad.solid(DeckTheme.TAG_MONO_FILL), DeckTheme.TAG_MONO_BORDER, 0);
        DeckType.draw(Style.TAG_MONO, text, x + DeckMenuScreen.TAG_MONO_PAD, cy, DeckTheme.TAG_MONO_TEXT);
        return w;
    }

    // ------------------------------------------------------------------ tabs

    /**
     * The menu header's tab group: a pill group with the active tab as the deck active pill. Draws {@code labels}
     * centred on cx (clamped into [minX, maxX]); {@code active} = index of the selected tab (no action),
     * {@code actions[i]} runs on a press. Returns the group width.
     */
    public static float tabs(String idPrefix, String[] labels, int active, Runnable[] actions, float cx, float cy, float minX, float maxX) {
        float pad = DeckMenuScreen.TAB_PAD + 7, gap = DeckMenuScreen.TAB_GAP, h = DeckMenuScreen.TAB_H, gh = DeckMenuScreen.TAB_GROUP_H;
        float[] tw = new float[labels.length];
        float groupW = 12;
        for (int i = 0; i < labels.length; i++) {
            tw[i] = DeckType.width(Style.NAV, labels[i]) + 2 * pad;
            groupW += tw[i] + (i > 0 ? gap : 0);
        }
        float gx = cx - groupW / 2;
        if (gx + groupW > maxX) gx = maxX - groupW;
        if (gx < minX) gx = minX;
        DeckGfx.box(gx, cy - gh / 2, groupW, gh, DeckTheme.R_TAB_GROUP, Grad.solid(DeckTheme.CHIP_BG), DeckTheme.LINE, 0);
        DeckHits.add(idPrefix + "group", gx, cy - gh / 2, groupW, gh, Cursor.ARROW, null);
        float ix = gx + 6;
        for (int i = 0; i < labels.length; i++) {
            String id = idPrefix + i;
            boolean on = i == active;
            boolean over = !on && DeckHits.isTop(id);
            if (on) DeckFx.activePill(ix, cy - h / 2, tw[i], h, DeckTheme.R_TAB);
            else if (over) DeckGfx.box(ix, cy - h / 2, tw[i], h, DeckTheme.R_TAB, DeckControls.solid(DeckTheme.a(0xFFFFFF, .06)), 0, 0);
            DeckType.drawCentre(Style.NAV, labels[i], ix + tw[i] / 2, cy, on || over ? DeckTheme.TEXT : DeckTheme.TEXT_2);
            if (!on) DeckHits.add(id, ix, cy - h / 2, tw[i], h, Cursor.HAND, actions[i]);
            ix += tw[i] + gap;
        }
        return groupW;
    }

    // ------------------------------------------------------------------ buttons

    /** The deck primary button (the menu's Save / the quick popup's "Open full menu" look). */
    public static void primary(String id, String label, float x, float y, float w, float h, boolean enabled, Runnable press) {
        DeckTheme.Palette pal = DeckTheme.palette();
        boolean st = DeckFx.strong();
        boolean over = enabled && DeckHits.isTop(id);
        float r = DeckTheme.pill(h);
        if (!enabled) DeckGfx.pushAlpha(.5f);
        try {
            DeckGfx.shadow(x, y, w, h, r, 0, st ? 8 : 0, 28,
                    DeckTheme.a(pal.buttonGlow(), st ? (over ? .62 : .45) : (over ? .38 : .25)));
            DeckGfx.box(x, y, w, h, r, DeckFx.saveFill(), DeckTheme.SAVE_BORDER, DeckTheme.SAVE_BORDER);
            if (st) DeckFx.gloss(x, y, w, h, r);
            if (over && !st) DeckGfx.box(x, y, w, h, r, DeckControls.solid(DeckTheme.a(0xFFFFFF, .08)), 0, 0);
            DeckType.drawCentre(Style.BUTTON, fit(Style.BUTTON, label, w - 24), x + w / 2, y + h / 2, DeckTheme.SAVE_TEXT);
        } finally {
            if (!enabled) DeckGfx.popAlpha();
        }
        DeckHits.add(id, x, y, w, h, enabled ? Cursor.HAND : Cursor.ARROW, enabled ? press : null);
    }

    /**
     * A menu list row (the sidebar row look): icon + label, hover fill, the active pill when {@code selected}, an
     * optional chevron on the right. Disabled rows are dimmed and take no press.
     */
    public static void row(String id, String label, String icon, float x, float y, float w, float h, boolean enabled,
                           boolean selected, boolean chevron, Runnable press) {
        boolean over = enabled && DeckHits.isTop(id);
        float hv = DeckAnim.smooth(id + ":h", 0).to(over ? 1 : 0, 300);
        if (!enabled) DeckGfx.pushAlpha(.45f);
        try {
            float r = Math.min(DeckTheme.R_PILL, h / 2);
            if (selected) DeckFx.activePill(x, y, w, h, r);
            else if (hv > 0) {
                DeckGfx.box(x, y, w, h, r, DeckControls.solid(DeckTheme.a(0xFFFFFF, .07 * hv)), 0, 0);
                DeckGfx.ring(x, y, w, h, r, DeckTheme.a(DeckTheme.palette().hoverBorder(), .22 * hv));
            }
            int col = selected || hv > .5f ? DeckTheme.TEXT : DeckTheme.TEXT_2;
            float is = Math.min(18, h * .42f);
            if (icon != null) DeckGfx.icon(icon, x + 14, y + (h - is) / 2, is, 2, col);
            float tx = x + 14 + is + 14;
            float right = chevron ? x + w - 34 : x + w - 12;
            DeckType.draw(Style.BUTTON, fit(Style.BUTTON, label, right - tx), tx, y + h / 2, DeckTheme.TEXT);
            if (chevron) DeckGfx.icon("M9 6l6 6-6 6", x + w - 30, y + (h - 16) / 2, 16, 2, DeckTheme.MUTED);
        } finally {
            if (!enabled) DeckGfx.popAlpha();
        }
        DeckHits.add(id, x, y, w, h, enabled ? Cursor.HAND : Cursor.ARROW, enabled ? press : null);
    }

    /** The exit button: deck pill shape and type, red outline + red text (the one colour that ignores the theme). */
    public static void danger(String id, String label, String icon, float x, float y, float w, float h, boolean enabled, Runnable press) {
        boolean over = enabled && DeckHits.isTop(id);
        float hv = DeckAnim.smooth(id + ":h", 0).to(over ? 1 : 0, 300);
        float r = DeckTheme.pill(h);
        if (!enabled) DeckGfx.pushAlpha(.5f);
        try {
            if (hv > 0) DeckGfx.shadow(x, y, w, h, r, 0, 0, 24, DeckTheme.a(RED_FILL, .25 * hv));
            DeckGfx.box(x, y, w, h, r, DeckControls.solid(DeckTheme.a(RED_FILL, .07 + .13 * hv)), RED_LINE, 0);
            if (DeckFx.strong()) DeckFx.gloss(x, y, w, h, r);
            float lw = DeckType.width(Style.BUTTON, label), is = 18, gap = 9;
            float lx = x + (w - lw - is - gap) / 2;
            if (icon != null) DeckGfx.icon(icon, lx, y + (h - is) / 2, is, 2, RED_ICON);
            DeckType.draw(Style.BUTTON, fit(Style.BUTTON, label, w - is - gap - 24), lx + is + gap, y + h / 2, RED_TEXT);
        } finally {
            if (!enabled) DeckGfx.popAlpha();
        }
        DeckHits.add(id, x, y, w, h, enabled ? Cursor.HAND : Cursor.ARROW, enabled ? press : null);
    }

    /** A square / round outline icon button (the quick popup's step button look). {@code round} = circle. */
    public static void iconButton(String id, String path, float x, float y, float size, boolean round, float iconSize,
                                  float stroke, Runnable press) {
        boolean over = DeckHits.isTop(id);
        float r = round ? size / 2 : 10;
        boolean glossy = DeckFx.strong() && over;
        DeckGfx.box(x, y, size, size, r, DeckControls.solid(over ? DeckTheme.a(0xFFFFFF, .08) : DeckTheme.CHIP_BG), 0, 0);
        int border = over ? DeckTheme.a(DeckTheme.palette().hoverBorder(), .70) : DeckTheme.LINE_2;
        DeckGfx.box(x, y, size, size, r, null, border, 0);
        if (glossy) DeckFx.gloss(x, y, size, size, r);
        float io = (size - iconSize) / 2;
        DeckGfx.icon(path, x + io, y + io, iconSize, stroke, over ? DeckTheme.TEXT : DeckTheme.TEXT_2);
        DeckHits.add(id, x, y, size, size, Cursor.HAND, press);
    }

    /** The round accent button (media play / pause): the primary button fill in a circle. */
    public static void roundPrimary(String id, String path, float x, float y, float size, float iconSize, Runnable press) {
        DeckTheme.Palette pal = DeckTheme.palette();
        boolean st = DeckFx.strong();
        boolean over = DeckHits.isTop(id);
        float r = size / 2;
        DeckGfx.shadow(x, y, size, size, r, 0, st ? 4 : 0, 18, DeckTheme.a(pal.buttonGlow(), over ? .55 : .35));
        DeckGfx.box(x, y, size, size, r, DeckFx.saveFill(), DeckTheme.SAVE_BORDER, 0);
        if (st) DeckFx.gloss(x, y, size, size, r);
        if (over && !st) DeckGfx.box(x, y, size, size, r, DeckControls.solid(DeckTheme.a(0xFFFFFF, .10)), 0, 0);
        float io = (size - iconSize) / 2;
        DeckGfx.icon(path, x + io, y + io, iconSize, 2.4f, DeckTheme.SAVE_TEXT);
        DeckHits.add(id, x, y, size, size, Cursor.HAND, press);
    }

    /** A thin progress bar: slider track with the accent fill (frac 0..1). */
    public static void progress(float x, float y, float w, float h, float frac) {
        float r = h / 2;
        DeckGfx.box(x, y, w, h, r, DeckFx.sliderTrack(), 0, 0);
        if (frac > 0) DeckGfx.box(x, y, Math.max(h, w * Math.min(1, frac)), h, r, DeckFx.trackOn(DeckTheme.palette()), 0, 0);
    }

    /** The status dot of a live connection (the menu's LIVE green). */
    public static int live() { return DeckTheme.LIVE; }

    /** The palette accent with alpha (sparkline, glows). */
    public static int accent(double alpha) { return DeckTheme.a(DeckTheme.palette().accent(), alpha); }

    /** The panel glow colour with alpha (glow behind the model). */
    public static int panelGlow(double alpha) { return DeckTheme.a(DeckTheme.palette().panelGlow(), alpha); }

    /** The window veil over the blurred world: the deck backdrop's BG at {@code alpha}. */
    public static int veil(double alpha) { return DeckTheme.a(DeckTheme.BG, alpha); }

    /** True with Reduce animations on (everything jumps to its end state). */
    public static boolean reduced() { return DeckAnim.reduced(); }

    // ------------------------------------------------------------------ reference look (neutral glass, theme accent only)

    /** Neutral colours of the new pause screen's reference look (only the accent follows the theme). */
    public static final int P_TEXT = 0xFFFFFFFF, P_TEXT_2 = 0xFFBCBCC4, P_MUTED = 0xFF9D9DA6, P_ICON = 0xFFE9E9EE,
            P_DARK = 0x0A0A0D, P_EXIT_FILL = 0x733A2226, P_EXIT_LINE = 0x70F87171, P_EXIT_TEXT = 0xFFF59E9E;

    /** The K mark alone (no glow), {@code h} design px high, left edge x, centred on cy. Returns its width. */
    public static float logo(float x, float cy, float h) {
        float w = h * DeckMenuScreen.LOGO_W / DeckMenuScreen.LOGO_H;
        DeckGfx.image("pause-k-logo", x, cy - h / 2, w, h, 0xFFFFFFFF, false, DeckMenuScreen::kLogo);
        return w;
    }

    /** The theme accent (RGB, no alpha): Back to Game, play button, progress, equaliser. */
    public static int accentRgb() { return DeckTheme.palette().accent() & 0xFFFFFF; }

    /** Text colour on an accent fill: white, or near-black when the accent is very light (Monochrome). */
    public static int onAccent() {
        int c = accentRgb();
        double l = .2126 * ((c >> 16) & 255) + .7152 * ((c >> 8) & 255) + .0722 * (c & 255);
        return l > 175 ? 0xFF15151A : 0xFFFFFFFF;
    }

    /**
     * See-through light glass (the reference's cards): soft shadow, white fill at {@code fill}, thin light border at
     * {@code line}, faint inset top light. {@code tint} (RGB, -1 = none) washes the fill toward a colour at {@code tintA}.
     */
    public static void glass(float x, float y, float w, float h, float r, double fill, double line, int tint, double tintA) {
        DeckGfx.shadow(x, y, w, h, r, 0, 6, 22, DeckTheme.a(0x000000, .20));
        // the tint is a separate single-colour layer (a tinted mask), so an animated accent never makes new pictures
        if (tint >= 0) DeckGfx.box(x, y, w, h, r, Grad.solid(DeckTheme.a(tint, tintA)), 0, 0);
        DeckGfx.box(x, y, w, h, r, Grad.solid(DeckTheme.a(0xFFFFFF, fill)), DeckTheme.a(0xFFFFFF, line), DeckTheme.a(0xFFFFFF, .08));
    }
}
