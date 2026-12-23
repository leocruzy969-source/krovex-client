package com.krovex.client.gui.deck;

import com.krovex.client.gui.deck.DeckHits.Cursor;
import com.krovex.client.gui.deck.DeckType.Style;
import com.krovex.client.gui.kx.screens.title.TitleStyle;

/** The "Title: ..." switch in the island, as the other titles have it in their corner, and the panel under it with a picture of every title screen. */
final class LobbyTitles {
    private LobbyTitles() {}

    /** The icon of the switch on the other titles. */
    private static final String ICON = "M3 4h18v16H3zM3 9h18M9 9v11";
    private static final String PICTURES = "/assets/krovex-client/textures/menu_preview/title_";
    private static final float PAD = 18, HEAD = 50, GAP = 8;

    private static String word() { return "Title: " + TitleStyle.LABELS[TitleStyle.choice()]; }

    /** How wide the switch is with its word. */
    static float wordW() { return 12 + 17 + 8 + DeckType.width(Style.L_ROW, word()) + 7 + 12 + 12; }

    /** {@code wide} = with its word, {@link #wordW} wide from {@code x}; else only the icon, 34 wide. */
    static void button(float x, float cy, boolean wide, boolean open, Runnable press) {
        if (!wide) {
            LobbyKit.icon("lb:title", ICON, x + 17, cy, 34, open ? null : "Title screen", open, 0, press);
            return;
        }
        float w = wordW(), hv = LobbyKit.hover("lb:title");
        if (hv > 0 || open) DeckGfx.box(x, cy - 18, w, 36, 18, DeckControls.solid(open ? LobbyKit.accent(.28) : LobbyKit.white(.11 * hv)), 0, 0);
        int ink = open || hv > .5f ? LobbyKit.WHITE : 0xFFE2E4EC;
        DeckGfx.icon(ICON, x + 12, cy - 8.5f, 17, 1.9f, ink);
        DeckType.draw(Style.L_ROW, word(), x + 12 + 17 + 8, cy, LobbyKit.WHITE);
        DeckGfx.icon(open ? "M6 15l6-6 6 6" : "M6 9l6 6 6-6", x + w - 12 - 12, cy - 6, 12, 2.2f, ink);
        DeckHits.add("lb:title", x, cy - 18, w, 36, Cursor.HAND, press);
        if (!open && DeckHits.isTop("lb:title")) LobbyKit.tip("Title screen", x + w / 2, cy + 18);
    }

    /** The panel, as wide as the island above it. {@code close} runs when one is picked. */
    static void draw(float x, float y, float w, Runnable close) {
        int n = TitleStyle.LABELS.length;
        float cw = (w - 2 * PAD - GAP) / 2, ch = Math.round(cw * .5625f), h = HEAD + (n + 1) / 2 * (ch + GAP) + 36;
        LobbyKit.sheet(x, y, w, h, 18);
        DeckHits.add("lb:title:bg", x, y, w, h, Cursor.ARROW, null);
        DeckType.draw(Style.L_HEAD, "Title screen", x + PAD, y + 25, LobbyKit.WHITE);
        for (int i = 0; i < n; i++) {
            int k = i;
            LobbyPlaceCard.picture("lb:title:" + i, TitleStyle.LABELS[i], x + PAD + i % 2 * (cw + GAP), y + HEAD + i / 2 * (ch + GAP), cw, ch, i == TitleStyle.choice(), () -> {
                close.run();
                TitleStyle.setChoice(k);
            }, (px, py, pw, ph, r) -> look(k, px, py, pw, ph, r));
        }
        LobbyKit.text(Style.L_SUB, "The same switch is at the top right of every title screen.", x + PAD, y + h - 20, w - 2 * PAD, LobbyKit.MUTED);
    }

    /** The panel closed: its pictures are not kept. */
    static void drop() { LobbyPics.forgetAll(PICTURES); }

    /** A screenshot of the look (the same ones as in the first-time setup), or a small drawing of it. */
    private static void look(int i, float x, float y, float w, float h, float r) {
        String file = PICTURES + TitleStyle.value(i) + ".png";
        if (!LobbyPics.draw(file, () -> LobbyPics.png(LobbyTitles.class.getResourceAsStream(file)), x, y, w, h, r)) DeckWelcome.menuPicture(true, i, x, y, w, h);
    }
}
