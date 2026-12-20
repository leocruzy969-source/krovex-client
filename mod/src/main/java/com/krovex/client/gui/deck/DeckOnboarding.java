package com.krovex.client.gui.deck;

import com.krovex.client.gui.deck.DeckHits.Cursor;
import com.krovex.client.gui.deck.DeckType.Style;
import net.minecraft.client.gui.DrawContext;

import java.awt.Font;

/**
 * The game's very first page ("Welcome to Minecraft": narrator, accessibility settings, language) in the new menu's look.
 * The same family as {@link DeckWelcome}, which comes right after it, but with larger text and targets: this is the page
 * for people who need them. The screen itself owns the input events, the narrator's speech and the saving.
 */
public final class DeckOnboarding {
    public interface Data {
        /** 0 Off, 1 All, 2 Chat, 3 System. */
        int narrator();
        boolean narratorUsable();
        void setNarrator(int mode);
        /** The current language's own name; may be in any script. */
        String language();
        void openLanguage();
        void openAccessibility();
        void next();
    }

    public static final int ROWS = 4;   // 0 narrator, 1 accessibility, 2 language, 3 continue

    private static final String[][] MODES = {{"Off", "Stays quiet"}, {"All", "Menus and chat"}, {"Chat", "Only chat messages"}, {"System", "Only menus"}};
    private static final String SPEAKER = "M4 9v6h4l5 4V5L8 9ZM16 9a4 4 0 0 1 0 6M18.5 6.5a8 8 0 0 1 0 11";
    private static final String PERSON = "M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18ZM12 7.5h.01M8 10.5l4 1 4-1M12 11.5V14M12 14l-2 3.5M12 14l2 3.5";
    private static final String GLOBE = "M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18ZM3 12h18M12 3c5 5 5 13 0 18M12 3c-5 5-5 13 0 18";
    private static final String KEY = System.getProperty("os.name", "").startsWith("Mac") ? "Cmd + B" : "Ctrl + B";

    private static final float X0 = DeckMenuScreen.LOGO_X, X1 = DeckMenuScreen.RIGHT, W = X1 - X0, GAP = 16, PAD = 24;
    private static final float TOP = DeckMenuScreen.BODY_T + 18, VOICE_H = 208, LOW_Y = TOP + VOICE_H + GAP, BOTTOM = 658, LOW_H = BOTTOM - 18 - LOW_Y;
    /** Text sizes of this page, as a multiple of the menu's styles. */
    private static final float TITLE = 1.5f, BODY = 1.35f, SMALL = 1.25f;

    private final Data data;
    private String langRaw, lang;

    public DeckOnboarding(Data data) {
        this.data = data;
        DeckState.resetForOpen();
    }

    // ------------------------------------------------------------------ input

    public void press() { DeckHits.press(); }

    /** Enter or Space on a row; on the narrator it picks the next mode. */
    public void activate(int row) {
        switch (row) {
            case 0 -> { if (data.narratorUsable()) data.setNarrator((data.narrator() + 1) % MODES.length); }
            case 1 -> data.openAccessibility();
            case 2 -> data.openLanguage();
            case 3 -> data.next();
            default -> { }
        }
    }

    // ------------------------------------------------------------------ frame

    /** One frame; {@code shown} = seconds since the screen appeared, {@code focus} = the row with keyboard focus or -1. */
    public void draw(DrawContext ctx, double mouseX, double mouseY, float shown, int focus) {
        DeckTheme.refresh();
        DeckGfx.setFrameExtraLeft(0);
        DeckGfx.begin(ctx, mouseX, mouseY);
        try {
            DeckHits.begin();
            DeckWelcome.backdrop();
            float rise = DeckAnim.reduced() ? 1 : DeckAnim.out(Math.clamp(shown / 1.1f, 0f, 1f));
            DeckGfx.pushAlpha(rise);
            DeckGfx.pushOffset(0, DeckMenuScreen.RISE_PX * (1 - rise));
            try {
                DeckMenuScreen.panelAt(DeckMenuScreen.RING_X, DeckMenuScreen.RING_Y, DeckMenuScreen.RING_W, DeckMenuScreen.RING_H);
                header();
                voice(focus == 0);
                float w = (W - GAP) / 2;
                open(1, PERSON, "Accessibility settings", "Text size, contrast, subtitles and more.", X0, w, focus == 1, data::openAccessibility);
                open(2, GLOBE, "Language", language(), X0 + w + GAP, w, focus == 2, data::openLanguage);
                footer(focus == 3);
            } finally {
                DeckGfx.popOffset();
                DeckGfx.popAlpha();
            }
            DeckHits.applyCursor();
        } finally {
            DeckGfx.end();
        }
    }

    private static void header() {
        float cy = DeckMenuScreen.HEADER_CY, nx = DeckMenuScreen.NAME_X, hy = DeckMenuScreen.HEADING_CY;
        DeckPauseKit.logo(X0, cy);
        DeckType.draw(Style.WORD_B, "Krovex", nx, cy, DeckTheme.TEXT);
        DeckType.draw(Style.WORD, "Client", nx + DeckType.width(Style.WORD_B, "Krovex") + DeckType.space(Style.WORD_B), cy, DeckTheme.MUTED);
        DeckType.draw(Style.EYEBROW, "Before you play", X0, DeckMenuScreen.EYEBROW_CY, DeckTheme.MUTED);
        String h = "Welcome to Minecraft,";
        DeckType.draw(Style.HEADING, h, X0, hy, DeckTheme.TEXT);
        DeckType.draw(Style.HEADING_EM, "let\u2019s get you set up.", X0 + DeckType.width(Style.HEADING, h) + DeckType.space(Style.HEADING), hy, DeckTheme.MUTED);
        DeckGfx.rect(DeckMenuScreen.IN_X, DeckMenuScreen.DIVIDER_Y, DeckMenuScreen.IN_R - DeckMenuScreen.IN_X, 1, DeckTheme.LINE);
    }

    /** The narrator: what it does, and its four modes as large buttons. */
    private void voice(boolean focused) {
        boolean usable = data.narratorUsable();
        DeckPauseKit.card(X0, TOP, W, VOICE_H, 18);
        if (focused) focusRing(X0, TOP, W, VOICE_H, 18);
        icon(SPEAKER, X0 + PAD, TOP + 22);
        float tx = X0 + PAD + 72;
        text(Style.PV_TITLE, "Narrator", tx, TOP + 35, TITLE, DeckTheme.TEXT);
        text(Style.NOTE, usable ? "Reads menus and chat out loud." : "Not available on this computer", tx, TOP + 66, BODY, DeckTheme.TEXT_2);
        if (usable) {
            String s = KEY + " switches it at any time";
            text(Style.NOTE, s, X1 - PAD - width(Style.NOTE, s, BODY), TOP + 50, BODY, DeckTheme.TEXT_2);
        }
        float w = (W - 2 * PAD - 3 * 12) / 4, h = 84, y = TOP + VOICE_H - PAD - h;
        if (!usable) DeckGfx.pushAlpha(.4f);
        for (int i = 0; i < MODES.length; i++) {
            int mode = i;
            String id = "first:voice:" + i;
            boolean on = usable && i == data.narrator();
            float x = X0 + PAD + i * (w + 12), hv = usable ? hover(id) : 0;
            DeckTheme.Palette pal = DeckTheme.palette();
            DeckGfx.box(x, y, w, h, 14, DeckControls.solid(on ? DeckTheme.a(pal.accent(), .22) : DeckTheme.CHIP_BG), DeckTheme.LINE_2, 0);
            if (hv > 0 && !on) DeckGfx.box(x, y, w, h, 14, DeckControls.solid(DeckTheme.a(0xFFFFFF, .06 * hv)), DeckTheme.a(pal.hoverBorder(), .70 * hv), 0);
            if (on) {
                thickRing(x, y, w, h, 14, 0, 2);
                DeckGfx.box(x + w - 42, y + 14, 26, 26, 13, DeckControls.solid(pal.accentArgb()), 0, 0);
                DeckGfx.icon("M5 12l4 4 10-10", x + w - 36.5f, y + 19.5f, 15, 3, DeckPauseKit.onAccent());
            }
            text(Style.PV_TITLE, MODES[i][0], x + 18, y + 29, SMALL, DeckTheme.TEXT);
            text(Style.NOTE, MODES[i][1], x + 18, y + 58, SMALL, DeckTheme.TEXT_2);
            DeckHits.add(id, x, y, w, h, usable ? Cursor.HAND : Cursor.ARROW, usable ? () -> data.setNarrator(mode) : null);
        }
        if (!usable) DeckGfx.popAlpha();
    }

    /** A card that opens one of the game's own pages. */
    private static void open(int row, String icon, String title, String line, float x, float w, boolean focused, Runnable press) {
        String id = "first:open:" + row;
        float hv = hover(id);
        DeckPauseKit.card(x, LOW_Y, w, LOW_H, 18);
        if (hv > 0) DeckGfx.box(x, LOW_Y, w, LOW_H, 18, DeckControls.solid(DeckTheme.a(0xFFFFFF, .05 * hv)), DeckTheme.a(DeckTheme.palette().hoverBorder(), .70 * hv), 0);
        if (focused) focusRing(x, LOW_Y, w, LOW_H, 18);
        icon(icon, x + PAD, LOW_Y + 22);
        DeckGfx.icon("M9 6l6 6-6 6", x + w - PAD - 24, LOW_Y + 38, 24, 2.2f, DeckTheme.lerp(DeckTheme.TEXT_2, DeckTheme.TEXT, hv));
        text(Style.PV_TITLE, title, x + PAD, LOW_Y + LOW_H - 66, TITLE, DeckTheme.TEXT);
        text(Style.NOTE, DeckPauseKit.fit(Style.NOTE, line, (w - 2 * PAD) / BODY), x + PAD, LOW_Y + LOW_H - 34, BODY, DeckTheme.TEXT_2);
        DeckHits.add(id, x, LOW_Y, w, LOW_H, Cursor.HAND, press);
    }

    private void footer(boolean focused) {
        DeckGfx.rect(DeckMenuScreen.IN_X, BOTTOM, DeckMenuScreen.IN_R - DeckMenuScreen.IN_X, 1, DeckTheme.LINE);
        float w = 240, h = 54, x = X1 - w, y = BOTTOM + (DeckMenuScreen.IN_B - BOTTOM - h) / 2;
        text(Style.NOTE, "No mouse? Move with Tab or the arrow keys, choose with Enter.", X0, y + h / 2, BODY, DeckTheme.TEXT_2);
        DeckPauseKit.primary("first:next", "", x, y, w, h, true, data::next);
        text(Style.BUTTON, "Continue", x + (w - width(Style.BUTTON, "Continue", TITLE)) / 2, y + h / 2, TITLE, DeckTheme.SAVE_TEXT);
        if (focused) focusRing(x, y, w, h, DeckTheme.pill(h));
    }

    // ------------------------------------------------------------------ parts

    private static float hover(String id) { return DeckAnim.smooth(id + ":h", 0).to(DeckHits.isTop(id) ? 1 : 0, 300); }

    private static void icon(String path, float x, float y) {
        DeckPauseKit.tile(x, y, 56, 56, 15);
        DeckGfx.icon(path, x + 14, y + 14, 28, 1.8f, DeckTheme.TEXT);
    }

    /** Keyboard focus: a thick accent ring just outside the part, so it never looks like "chosen" or "hovered". */
    private static void focusRing(float x, float y, float w, float h, float r) { thickRing(x, y, w, h, r, 5, 3.5f); }

    /** An accent ring {@code thick} wide whose outer edge lies {@code out} outside the box; half-pixel steps leave no gaps. */
    private static void thickRing(float x, float y, float w, float h, float r, float out, float thick) {
        int c = DeckTheme.palette().accentArgb();
        float step = .5f / DeckGfx.s();
        for (float o = out; o > out - thick; o -= step) DeckGfx.ring(x - o, y - o, w + 2 * o, h + 2 * o, r + o, c);
    }

    private static float width(Style st, String t, float k) { return DeckType.width(st, t) * k; }

    /** {@link DeckType#draw} at {@code k} times the style's size, made at that size so it stays sharp. */
    private static void text(Style st, String t, float x, float cy, float k, int argb) {
        float s = DeckGfx.s(), sq = DeckType.quantise(s * k);
        String key = DeckType.imageKey(st, t, sq);
        DeckType.Raster r = DeckType.raster(key, st, t, sq);
        if (r.w() <= 0 || r.h() <= 0) return;
        float base = cy + (DeckType.ascent(st) - DeckType.descent(st)) * k / 2;
        DeckGfx.image(key, x - r.originX() / s, base - r.baseRow() / s, r.w() / s, r.h() / s, argb, false, (w, h) -> DeckType.rasterise(r, w, h));
    }

    /** The language's name. DeckType borrows the computer's fonts for other scripts; a name they lack too becomes plain words. */
    private String language() {
        String l = data.language();
        if (lang == null || !java.util.Objects.equals(l, langRaw)) {
            langRaw = l;
            lang = l == null || l.isBlank() ? "Choose your language." : drawable(l) ? l : "Your language is set. Open to change it.";
        }
        return lang;
    }

    private static boolean drawable(String s) {
        Font own = DeckType.font(Style.NOTE, 14), other = new Font(Font.DIALOG, Font.PLAIN, 14);
        return s.codePoints().allMatch(c -> Character.isWhitespace(c) || own.canDisplay(c) || other.canDisplay(c));
    }
}
