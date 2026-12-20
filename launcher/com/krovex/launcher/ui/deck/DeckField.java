package com.krovex.launcher.ui.deck;

import javax.swing.*;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.*;

/**
 * A deck text field (the design's .input / .search): a pill with a dark fill, hairline border (lavender when focused),
 * an optional search icon and a placeholder. {@code new DeckField("Search instances", true)}. {@link #onChange} runs on
 * every edit. Height is 38 by default ({@link #height(int)}); the width comes from the layout or {@link #width(int)}.
 */
public class DeckField extends JTextField {
    private final String placeholder;
    private final boolean searchIcon;
    private int height = 38;
    private int width = 210;
    private final Tilt tilt = new Tilt(this).install();

    public DeckField(String placeholder, boolean searchIcon) {
        this.placeholder = placeholder;
        this.searchIcon = searchIcon;
        setOpaque(false);
        setBorder(BorderFactory.createEmptyBorder(0, searchIcon ? 38 : 15, 0, 15));
        setForeground(Color.WHITE);
        setCaretColor(Color.WHITE);
        setSelectionColor(Deck.c(0xFF6D28D9));
        setSelectedTextColor(Color.WHITE);
        getAccessibleContext().setAccessibleName(placeholder);
        addFocusListener(new java.awt.event.FocusAdapter() {
            @Override public void focusGained(java.awt.event.FocusEvent e) { repaint(); }
            @Override public void focusLost(java.awt.event.FocusEvent e) { repaint(); }
        });
    }

    public DeckField height(int h) { height = h; revalidate(); return this; }
    public DeckField width(int w) { width = w; revalidate(); return this; }

    @Override public Font getFont() { return Deck.sans(400, 13.5f); }

    public DeckField onChange(Runnable r) {
        getDocument().addDocumentListener(new DocumentListener() {
            public void insertUpdate(DocumentEvent e) { r.run(); }
            public void removeUpdate(DocumentEvent e) { r.run(); }
            public void changedUpdate(DocumentEvent e) { r.run(); }
        });
        return this;
    }

    @Override public Dimension getPreferredSize() { return new Dimension(width, height); }
    @Override public Dimension getMinimumSize() { return new Dimension(Math.min(width, 120), height); }

    @Override public void paint(Graphics graphics) { tilt.render(graphics, getHeight() / 2, super::paint); }

    @Override protected void paintComponent(Graphics graphics) {
        Graphics2D g = Deck.aa(graphics);
        int w = getWidth(), h = getHeight();
        float r = h / 2f;
        g.setColor(Deck.c(Deck.INPUT));
        g.fill(Deck.round(0, 0, w, h, r));
        g.setColor(isFocusOwner() ? Deck.c(0xCCC4B5FD) : Deck.line2());
        g.draw(Deck.round(.5f, .5f, w - 1, h - 1, r - .5f));
        if (searchIcon) DeckIcons.paint(g, "search", 15, (h - 14) / 2f, 14, Deck.c(0xFFB3A6DD), 1.6f);
        if (getText().isEmpty()) {
            Insets in = getInsets();
            String hint = Deck.textW(this, getFont(), placeholder) > w - in.left - in.right + 4 ? placeholder.split(" ")[0] : placeholder;
            Deck.centredText(g, hint, getFont(), Deck.c(0xFFB3A6DD), in.left, 0, h);
        }
        g.dispose();
        super.paintComponent(graphics);
    }
}
