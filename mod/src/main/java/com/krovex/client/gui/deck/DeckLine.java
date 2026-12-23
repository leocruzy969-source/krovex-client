package com.krovex.client.gui.deck;

import com.krovex.client.gui.deck.DeckType.Style;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.input.KeyInput;

/** One line of typed text with the caret at its end, for small search boxes; plus the box itself in the menu's look. */
public final class DeckLine {
    private static final Style[] SIZES = {Style.KEY_HINT, Style.FOOT, Style.DESC, Style.NOTE, Style.NAME, Style.PV_TITLE};

    private final int max;
    private String text = "";
    /** Ctrl+A: the next key replaces everything. */
    private boolean all;

    public DeckLine(int max) { this.max = max; }

    public String text() { return text; }
    public boolean all() { return all && !text.isEmpty(); }
    public void set(String s) { text = s; all = false; }

    /** Editing keys. True when the key was used (the text may be the same as before). */
    public boolean key(KeyInput input) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (input.key() == 259) {                             // Backspace
            if (text.isEmpty()) return true;
            if (all) set("");
            else if (input.hasCtrl()) set(text.substring(0, text.stripTrailing().lastIndexOf(' ') + 1));
            else set(text.substring(0, text.offsetByCodePoints(text.length(), -1)));
            return true;
        }
        if (input.key() == 261 && all()) { set(""); return true; }   // Delete
        if (input.isSelectAll()) { all = true; return true; }
        if (input.isPaste()) { type(mc.keyboard.getClipboard()); return true; }
        if (input.isCopy() || input.isCut()) {
            if (!all()) return true;
            mc.keyboard.setClipboard(text);
            if (input.isCut()) set("");
            return true;
        }
        return false;
    }

    public void type(String s) {
        if (s == null) return;
        StringBuilder b = new StringBuilder(all ? "" : text);
        for (int i = 0; i < s.length() && b.length() < max; i++) {
            char c = s.charAt(i);
            if (Character.isISOControl(c) || c == '\u00a7' || c == ' ' && b.isEmpty()) continue;
            b.append(c);
        }
        set(b.toString());
    }

    /** Is the blinking caret shown now? */
    static boolean caretOn() { return System.currentTimeMillis() / DeckMenuScreen.CARET_MS % 2 == 0; }

    /**
     * A small search box at real screen pixels (not design px), so it can sit on the game's own screens.
     * {@code right} = a short note at its right end, e.g. the number of matches.
     */
    public void field(DrawContext ctx, float px, float py, float pw, float ph, boolean focused, boolean hovered, String hint, String right) {
        DeckTheme.refresh();
        DeckGfx.setFrameExtraLeft(0);
        DeckGfx.begin(ctx, 0, 0);
        try {
            float s = DeckGfx.s();
            float x = (px - DeckGfx.physX(0)) / s, y = (py - DeckGfx.physY(0)) / s, w = pw / s, h = ph / s, cy = y + h / 2, r = h * .42f;
            Style st = SIZES[0];
            for (Style c : SIZES) if (c.size <= h * .56f) st = c;
            DeckTheme.Palette pal = DeckTheme.palette();
            DeckGfx.shadow(x, y, w, h, r, 0, 6, 18, DeckTheme.a(DeckTheme.INK, .45));
            if (focused) DeckGfx.shadow(x, y, w, h, r, 0, 0, 18, DeckTheme.a(pal.panelGlow(), .35));
            DeckGfx.box(x, y, w, h, r, DeckFx.panelFill(), 0, 0);
            DeckGfx.box(x, y, w, h, r, DeckControls.solid(DeckTheme.INPUT_BG),
                    focused ? DeckTheme.SEARCH_BORDER_ACTIVE : hovered ? DeckTheme.a(pal.hoverBorder(), .5) : DeckTheme.LINE_2, 0);
            float is = h * .5f, pad = h * .32f, tx = x + pad + is + pad * .7f, end = x + w - pad;
            DeckGfx.icon(DeckIcons.SEARCH, x + pad, cy - is / 2, is, 2, focused ? DeckTheme.TEXT : DeckTheme.MUTED);
            if (right != null && !right.isEmpty()) {
                DeckType.drawRight(Style.KEY_HINT, right, end, cy, DeckTheme.MUTED);
                end -= DeckType.width(Style.KEY_HINT, right) + pad * .6f;
            }
            if (text.isEmpty() && !focused) {
                DeckType.draw(st, DeckControls.ellipsize(st, hint, end - tx), tx, cy, DeckTheme.SEARCH_PLACEHOLDER);
                return;
            }
            String shown = text;                                  // the end of a long text stays in view
            while (!shown.isEmpty() && DeckType.width(st, shown) > end - tx - 3) shown = shown.substring(shown.offsetByCodePoints(0, 1));
            float tw = DeckType.width(st, shown);
            if (all()) DeckGfx.box(tx - 2, cy - h * .32f, tw + 4, h * .64f, 3, DeckControls.solid(DeckTheme.a(pal.accent(), .35)), 0, 0);
            DeckType.draw(st, shown, tx, cy, DeckTheme.TEXT);
            if (focused && caretOn()) DeckGfx.rect(tx + tw + 1, cy - h * .28f, 1.4f, h * .56f, DeckTheme.TEXT);
        } finally {
            DeckGfx.end();
        }
    }
}
