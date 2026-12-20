package com.krovex.launcher.ui.deck;

import javax.swing.*;
import java.awt.*;
import java.util.Locale;

/**
 * A small mono chip (the design's .chipm): {@code new DeckChip("1.21.11")}. Styles: {@link #caps()} = upper case with
 * wide letter spacing (labels like "OFF", "PRIMARY"); default = the text as it is (versions, loader names);
 * {@link #live()} adds the green dot; {@link #accent()} = lavender text and border (the Primary chip);
 * {@link #onColour()} = white text on a dark see-through fill (chips on the hero card). Height 20.
 */
public class DeckChip extends DeckComponent {
    private String text;
    private boolean caps, live, accent, onColour;
    private String icon;
    private int height = 20;
    private float size = 10;
    private final Tilt tilt = new Tilt(this).install();

    public DeckChip(String text) {
        this.text = text == null ? "" : text;
        setOpaque(false);
        setToolTipText(null);
    }

    public DeckChip caps() { caps = true; return this; }
    public DeckChip live() { return live(true); }
    public DeckChip live(boolean on) { live = on; revalidate(); repaint(); return this; }
    public DeckChip accent() { accent = true; return this; }
    public DeckChip onColour() { onColour = true; return this; }
    /** A small line icon before the text (e.g. "starFilled" for the Primary chip: the deck fonts have no star glyph). */
    public DeckChip icon(String name) { icon = name; revalidate(); return this; }
    private int padX() { return height <= 18 ? 6 : 8; }
    private int iconSize() { return height <= 18 ? 9 : 10; }
    public DeckChip height(int h) { height = h; size = h <= 18 ? 9 : 10; return this; }
    /** Changes the text; an empty text hides the chip. */
    public void setText(String text) { this.text = text == null ? "" : text; setVisible(!this.text.isEmpty()); revalidate(); repaint(); }
    public String getText() { return text; }

    private String shown() { return caps ? text.toUpperCase(Locale.ROOT) : text; }
    private Font font() { return Deck.mono(caps ? 500 : 400, size, caps ? .16f : height <= 18 ? 0f : .04f); }

    @Override public Dimension getPreferredSize() {
        int w = Deck.textW(this, font(), shown()) + padX() * 2 + (live ? 11 : 0) + (icon != null ? iconSize() + 5 : 0);
        return new Dimension(w, height);
    }
    @Override public Dimension getMinimumSize() { return getPreferredSize(); }
    @Override public Dimension getMaximumSize() { return getPreferredSize(); }

    @Override public void paint(Graphics graphics) { tilt.render(graphics, Math.min(getHeight(), height) / 2, super::paint); }

    @Override protected void paintComponent(Graphics graphics) {
        Graphics2D g = Deck.aa(graphics);
        float w = getWidth(), h = Math.min(getHeight(), height), y = (getHeight() - h) / 2f;
        g.setColor(onColour ? new Color(20, 8, 48, 90) : Deck.c(Deck.CHIP));
        g.fill(Deck.round(0, y, w, h, h / 2f));
        g.setColor(onColour ? new Color(255, 255, 255, 90) : accent ? Deck.c(0x80C4B5FD) : Deck.line2());
        g.draw(Deck.round(.5f, y + .5f, w - 1, h - 1, h / 2f - .5f));
        float x = padX();
        Color ink = onColour ? Color.WHITE : accent ? Deck.c(Deck.L1) : live ? Deck.c(0xFFE4DAFF) : Deck.text2();
        if (icon != null) {
            DeckIcons.paint(g, icon, x, y + (h - iconSize()) / 2f, iconSize(), ink, 1.8f);
            x += iconSize() + 5;
        }
        if (live) {
            Deck.dot(g, x + 3, y + h / 2f, 6, Deck.live());
            x += 11;
        }
        Deck.centredText(g, shown(), font(), ink, x, y, h);
        g.dispose();
    }
}
