package com.krovex.launcher.ui.deck;

import com.krovex.launcher.ui.FrameTimer;

import javax.swing.*;
import java.awt.*;
import java.util.function.Consumer;

/**
 * A deck switch (the design's .sw): 44 x 24, violet gradient track with glow when on, the knob slides (eased).
 * {@code new DeckSwitch(on, value -> ...)}; it is a JToggleButton, so keyboard (space) and accessibility work.
 */
public class DeckSwitch extends JToggleButton {
    private float at;

    public DeckSwitch(boolean on, Consumer<Boolean> changed) {
        setSelected(on);
        at = on ? 1 : 0;
        setOpaque(false);
        setContentAreaFilled(false);
        setBorderPainted(false);
        setFocusPainted(false);
        setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        Timer slide = new FrameTimer(null);
        slide.addActionListener(e -> {
            float target = isSelected() ? 1 : 0;
            at += (target - at) * FrameTimer.ease(.05);
            if (Math.abs(target - at) < .02f) { at = target; slide.stop(); }
            repaint();
        });
        addItemListener(e -> {
            if (isShowing()) slide.start(); else { at = isSelected() ? 1 : 0; repaint(); }
            if (changed != null) changed.accept(isSelected());
        });
    }

    @Override public Dimension getPreferredSize() { return new Dimension(46, 26); }
    @Override public Dimension getMinimumSize() { return getPreferredSize(); }
    @Override public Dimension getMaximumSize() { return getPreferredSize(); }

    @Override protected void paintComponent(Graphics graphics) {
        Graphics2D g = Deck.aa(graphics);
        float w = 44, h = 24, x = (getWidth() - w) / 2f, y = (getHeight() - h) / 2f;
        g.setColor(Deck.c(0xFF1C1A2C));
        g.fill(Deck.round(x, y, w, h, h / 2));
        if (at > .01f) {
            Composite old = g.getComposite();
            g.setComposite(AlphaComposite.SrcOver.derive(Math.min(1f, at)));
            g.setPaint(new GradientPaint(0, y, Deck.c(Deck.L2), 0, y + h, Deck.c(Deck.ACC)));
            g.fill(Deck.round(x, y, w, h, h / 2));
            g.setComposite(old);
        }
        g.setColor(at > .5f ? new Color(255, 255, 255, 64) : Deck.line2());
        g.draw(Deck.round(x + .5f, y + .5f, w - 1, h - 1, h / 2 - .5f));
        float kx = x + 3 + 20 * at;
        g.setColor(at > .5f ? Color.WHITE : Deck.c(0xFFC9BCF2));
        g.fill(new java.awt.geom.Ellipse2D.Float(kx, y + 4, 16, 16));
        if (!isEnabled()) {
            g.setColor(new Color(10, 9, 20, 130));
            g.fill(Deck.round(x, y, w, h, h / 2));
        }
        Focus.paint(this, g, x, y, w, h, h / 2);
        g.dispose();
    }
}
