package com.krovex.client.gui.kx.menu;

import com.krovex.client.gui.deck.DeckGfx;
import com.krovex.client.gui.deck.DeckHits;
import com.krovex.client.gui.deck.DeckMods;
import com.krovex.client.gui.deck.DeckTheme;
import com.krovex.client.gui.kx.Kx;

/**
 * The Mod Menu page inside the classic menu: the same page as in the new menu ({@link DeckMods}), drawn with the deck engine
 * into the classic page area. {@link KxMenuScreen} passes the input on.
 */
final class ModsPage implements Page {
    /** Room for the bar with the buttons under the page. */
    private static final float BAR = 40;

    @Override
    public void draw(KxMenuScreen menu, float x, float y, float w, float h, float t) {
        float px = x * Kx.u, py = y * Kx.u, pw = w * Kx.u, ph = h * Kx.u;          // Kx units to screen pixels
        DeckTheme.refresh();
        DeckGfx.setFrameExtraLeft(0);
        DeckGfx.begin(Kx.c, 0, 0);
        try {
            DeckHits.begin();
            DeckGfx.pushAlpha(Kx.alpha());
            float s = DeckGfx.s(), dx = (px - DeckGfx.physX(0)) / s, dy = (py - DeckGfx.physY(0)) / s, dw = pw / s, dh = ph / s;
            DeckMods.draw(dx, dy, dw, dh - BAR, dy + dh - 15, dw);
            DeckGfx.popAlpha();
            if (DeckHits.top() != null) DeckHits.applyCursor();
        } finally {
            DeckGfx.end();
        }
    }

    @Override public boolean escape() { return DeckMods.escape(); }
}
