package com.krovex.launcher.ui.deck;

import javax.swing.*;
import java.awt.*;

/**
 * The footer line at the bottom of the deck panel (the design's .foot): hairline on top, a hint on the left and
 * "beta 1.0 · v0.1.x" in mono on the right. 54 px high. {@link #setHint(String)} changes the hint (MainWindow does it
 * from {@link DeckPage#footerHint()} when a page is shown). A hint wider than the room is shortened with "...".
 */
public class DeckFooter extends DeckComponent {
    private String hint = "";
    private String version;

    public DeckFooter(String version) {
        this.version = version;
        setOpaque(false);
    }

    public void setHint(String hint) { this.hint = hint == null ? "" : hint; setToolTipText(this.hint.isEmpty() ? null : this.hint); repaint(); }
    public void setVersion(String version) { this.version = version; repaint(); }

    @Override public Dimension getPreferredSize() { return new Dimension(400, 54); }

    @Override protected void paintComponent(Graphics graphics) {
        Graphics2D g = Deck.aa(graphics);
        int w = getWidth(), h = getHeight();
        Deck.divider(g, 0, 0, w);
        int vw = 0;
        if (version != null && !version.isEmpty()) {
            Font vf = Deck.mono(400, 11.5f, 0);
            vw = g.getFontMetrics(vf).stringWidth(version);
            Deck.centredText(g, version, vf, Deck.text2(), w - Deck.PAD - vw, 1, h - 1);
        }
        Font hf = Deck.sans(400, 12);
        FontMetrics m = g.getFontMetrics(hf);
        String shown = hint;
        int room = w - Deck.PAD * 2 - vw - 24;
        if (m.stringWidth(shown) > room) {
            while (shown.length() > 1 && m.stringWidth(shown + "…") > room) shown = shown.substring(0, shown.length() - 1);
            shown += "…";
        }
        Deck.centredText(g, shown, hf, Deck.muted(), Deck.PAD, 1, h - 1);
        g.dispose();
    }
}
