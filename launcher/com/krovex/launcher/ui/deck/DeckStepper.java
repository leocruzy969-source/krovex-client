package com.krovex.launcher.ui.deck;

import javax.swing.*;
import java.awt.*;

/** A number box with - and + pills (memory and window sizes). Typed numbers are kept inside the range. */
public final class DeckStepper extends JPanel {
    private final int minimum, maximum, step;
    private final DeckField field = new DeckField("", false).width(96).height(34);
    private int value;

    public DeckStepper(int start, int minimum, int maximum, int step, String name) {
        super(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        this.minimum = minimum;
        this.maximum = maximum;
        this.step = step;
        setOpaque(false);
        field.setHorizontalAlignment(SwingConstants.CENTER);
        field.setBorder(BorderFactory.createEmptyBorder(0, 10, 0, 10));
        field.getAccessibleContext().setAccessibleName(name);
        set(start);
        field.addActionListener(e -> commit());
        field.addFocusListener(new java.awt.event.FocusAdapter() {
            @Override public void focusLost(java.awt.event.FocusEvent e) { commit(); }
        });
        DeckButton less = DeckButton.iconButton("min", "Less", () -> { commit(); set(value - step); }).height(34);
        DeckButton more = DeckButton.iconButton("plus", "More", () -> { commit(); set(value + step); }).height(34);
        add(less);
        add(field);
        add(more);
    }

    private void commit() {
        try {
            set(Integer.parseInt(field.getText().strip()));
        } catch (NumberFormatException error) {
            set(value);
        }
    }

    private void set(int v) {
        value = Math.max(minimum, Math.min(maximum, v));
        field.setText(Integer.toString(value));
    }

    public int value() {
        commit();
        return value;
    }
}
