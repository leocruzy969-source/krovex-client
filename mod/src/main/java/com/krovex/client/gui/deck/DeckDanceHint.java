package com.krovex.client.gui.deck;

import com.krovex.client.gui.deck.DeckType.Style;
import net.minecraft.client.gui.DrawContext;

/** The small note over the hotbar while somebody near you dances ({@link com.krovex.client.features.PartyDance}). */
public final class DeckDanceHint {
    private DeckDanceHint() {}

    /** Two notes with a bar (24 x 24, drawn as lines). */
    private static final String NOTES = "M9 18V5L20 3V16M9 18A3 3 0 1 1 3 18A3 3 0 1 1 9 18M20 16A3 3 0 1 1 14 16A3 3 0 1 1 20 16";

    /** {@code show} 0..1 = how far it has faded in; {@code beat} 1 on the beat, falling to 0 until the next one. */
    public static void draw(DrawContext context, String text, float show, float beat) {
        if (show <= .01f || text.isEmpty()) return;
        boolean calm = DeckAnim.reduced();
        DeckTheme.refresh();
        DeckGfx.setFrameExtraLeft(0);
        DeckGfx.begin(context, 0, 0);
        try {
            float[] win = DeckGfx.window();
            float h = 40, w = 15 + 17 + 10 + DeckType.width(Style.LABEL, text) + 18;
            // under the crosshair, over the action bar and the hotbar
            float x = win[0] + (win[2] - w) / 2, y = win[1] + win[3] * .68f - h / 2, cy = y + h / 2;
            DeckGfx.pushAlpha(show);
            DeckGfx.pushOffset(0, calm ? 0 : (1 - show) * 8);
            try {
                DeckGfx.shadow(x, y, w, h, h / 2, 0, 8, 22, DeckTheme.a(DeckTheme.INK, .45));
                DeckGfx.box(x, y, w, h, h / 2, DeckFx.panelFill(), DeckTheme.LINE_2, DeckTheme.CARD_INSET);
                DeckGfx.icon(NOTES, x + 15, cy - 8.5f - (calm ? 0 : beat * 2.5f), 17, 2, DeckTheme.a(DeckTheme.palette().hoverBorder(), 1));
                DeckType.draw(Style.LABEL, text, x + 42, cy, DeckTheme.TEXT);
            } finally {
                DeckGfx.popOffset();
                DeckGfx.popAlpha();
            }
        } finally {
            DeckGfx.end();
        }
    }
}
