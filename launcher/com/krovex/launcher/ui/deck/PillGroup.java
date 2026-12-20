package com.krovex.launcher.ui.deck;

import javax.swing.*;
import java.awt.*;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * A row of pills in one dark rounded group, one of them active (the design's .tabs and .group): header tabs, page
 * sub-tabs, filters, view toggles. {@code new PillGroup(40, key -> ...)}, then {@link #add} items and {@link #select}.
 * Clicking an item selects it and calls the listener (also when it is already selected: the listener decides).
 * {@link #setCompact(boolean)} hides the item icons (for narrow windows).
 */
public class PillGroup extends JPanel {
    private final int height;
    private final Consumer<String> listener;
    private final List<DeckButton> items = new ArrayList<>();
    private final List<String> keys = new ArrayList<>();
    private final List<String> icons = new ArrayList<>();
    private String selected;
    private boolean compact;
    private final Tilt tilt = new Tilt(this).install();

    /** @param height 40 for groups, 42 for the header tab bar (items are height - 10 tall) */
    public PillGroup(int height, Consumer<String> listener) {
        this.height = height;
        this.listener = listener;
        setOpaque(false);
        setLayout(null);
    }

    /** Adds an item; {@code icon} and {@code count} may be null. Returns its button (for tooltips etc.). */
    public DeckButton add(String key, String label, String icon, String count) {
        DeckButton b = new DeckButton(label, Deck.Look.PLAIN, null).height(height - 10).fontSize(13.5f).padX(label.isEmpty() ? 10 : 14);
        if (icon != null) b.icon(icon);
        if (count != null) b.count(count);
        b.getAccessibleContext().setAccessibleName(label.isEmpty() && icon != null ? key : label);
        b.addActionListener(e -> {
            select(key);
            if (listener != null) listener.accept(key);
        });
        items.add(b);
        keys.add(key);
        icons.add(icon);
        add(b);
        restyle();
        return b;
    }

    public void select(String key) {
        selected = key;
        restyle();
    }

    public String selected() { return selected; }

    /** Changes an item's count text (e.g. after a refresh). */
    public void setCount(String key, String count) {
        int i = keys.indexOf(key);
        if (i >= 0) items.get(i).count(count);
        revalidate();
    }

    public void setCompact(boolean compact) {
        if (this.compact == compact) return;
        this.compact = compact;
        for (int i = 0; i < items.size(); i++) {
            DeckButton b = items.get(i);
            boolean hasText = b.getText() != null && !b.getText().isEmpty();
            b.icon(compact && hasText ? null : icons.get(i));
            b.padX(compact ? 11 : (hasText ? 14 : 10));
        }
        revalidate();
        repaint();
    }

    private void restyle() {
        for (int i = 0; i < items.size(); i++) {
            boolean on = keys.get(i).equals(selected);
            items.get(i).look(on ? Deck.Look.ACTIVE : Deck.Look.PLAIN);
            items.get(i).setForeground(on ? Color.WHITE : Deck.text2());
        }
        repaint();
    }

    @Override public Dimension getPreferredSize() {
        int w = 12;
        for (DeckButton b : items) w += b.getPreferredSize().width + 3;
        return new Dimension(w - 3, height);
    }

    @Override public Dimension getMinimumSize() { return getPreferredSize(); }
    @Override public Dimension getMaximumSize() { return getPreferredSize(); }

    @Override public void doLayout() {
        int x = 6, ih = height - 10, y = (getHeight() - ih) / 2;
        for (DeckButton b : items) {
            int w = b.getPreferredSize().width;
            b.setBounds(x, y, w, ih);
            x += w + 3;
        }
    }

    @Override public void paint(Graphics graphics) { tilt.render(graphics, height / 2, super::paint); }

    @Override protected void paintComponent(Graphics graphics) {
        Graphics2D g = Deck.aa(graphics);
        float h = height, y = (getHeight() - h) / 2f;
        g.setColor(Deck.c(Deck.CHIP));
        g.fill(Deck.round(0, y, getWidth(), h, h / 2f));
        g.setColor(Deck.line());
        g.draw(Deck.round(.5f, y + .5f, getWidth() - 1, h - 1, h / 2f - .5f));
        g.dispose();
    }
}
