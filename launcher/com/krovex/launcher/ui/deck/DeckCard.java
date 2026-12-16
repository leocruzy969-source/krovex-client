package com.krovex.launcher.ui.deck;

import com.krovex.launcher.ui.FrameTimer;

import javax.swing.*;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;

/**
 * A deck card panel (the design's .card): dark gradient, hairline border, inset light, soft shadow, radius 16.
 * Use it like a JPanel ({@code new DeckCard(new BorderLayout())}, padding with {@link #pad}). Options:
 * {@link #ring(boolean)} = selected / primary ring; {@link #hoverable()} = a light hover fade (cards that open
 * something on click); {@link #well()} = the flatter nav / strip face; {@link #radius(int)}.
 * The shadow needs a few px of room around the card (put cards in a panel with gaps, not flush to an edge).
 */
public class DeckCard extends JPanel {
    private boolean ring, well, hoverable;
    private int radius = Deck.CARD_R;
    private float hover;
    private final Timer fade;
    private boolean inside;
    private Press press;

    public DeckCard(LayoutManager layout) {
        super(layout);
        setOpaque(false);
        fade = new FrameTimer(e -> {
            float target = inside ? 1f : 0f;
            hover += (target - hover) * FrameTimer.ease(.055);
            if (Math.abs(target - hover) < .02f) { hover = target; ((Timer) e.getSource()).stop(); }
            repaint();
        });
    }

    public DeckCard pad(int top, int left, int bottom, int right) {
        setBorder(BorderFactory.createEmptyBorder(top, left, bottom, right));
        return this;
    }

    public DeckCard pad(int all) { return pad(all, all, all, all); }
    public DeckCard ring(boolean on) { ring = on; repaint(); return this; }
    public DeckCard well() { well = true; return this; }
    public DeckCard radius(int r) { radius = r; return this; }

    /** Light hover fade while the mouse is anywhere over the card (children included). */
    public DeckCard hoverable() {
        if (hoverable) return this;
        hoverable = true;
        press = new Press(this).amount(.34f);
        MouseAdapter watch = new MouseAdapter() {
            @Override public void mousePressed(MouseEvent e) {
                // pressing a button inside the card is that button's own click, not the card's
                if (SwingUtilities.isLeftMouseButton(e) && !(e.getComponent() instanceof AbstractButton)) press.pressed(true);
            }
            @Override public void mouseReleased(MouseEvent e) { press.pressed(false); }
            @Override public void mouseEntered(MouseEvent e) { inside = true; fade.start(); }
            @Override public void mouseExited(MouseEvent e) {
                Point p = SwingUtilities.convertPoint(e.getComponent(), e.getPoint(), DeckCard.this);
                if (!contains(p)) { inside = false; fade.start(); }
            }
        };
        addMouseListener(watch);
        addContainerListener(new java.awt.event.ContainerAdapter() {
            @Override public void componentAdded(java.awt.event.ContainerEvent e) { listen(e.getChild(), watch); }
        });
        for (Component c : getComponents()) listen(c, watch);
        return this;
    }

    private static void listen(Component c, MouseAdapter watch) {
        c.addMouseListener(watch);
        if (c instanceof Container k) for (Component child : k.getComponents()) listen(child, watch);
    }

    /** A hoverable card squeezes a little while it is clicked, together with everything inside it. */
    @Override public void paint(Graphics graphics) {
        if (press == null || !press.active()) { super.paint(graphics); return; }
        Graphics2D g = (Graphics2D) graphics.create();
        press.apply(g, getWidth(), getHeight());
        super.paint(g);
        if (press.flash() > .02f) {
            g.setColor(new Color(255, 255, 255, Math.round(22 * press.flash())));
            g.fill(Deck.round(0, 0, getWidth(), getHeight(), radius));
        }
        g.dispose();
    }

    @Override protected void paintComponent(Graphics graphics) {
        Graphics2D g = Deck.aa(graphics);
        int w = getWidth(), h = getHeight();
        if (well) Deck.well(g, 0, 0, w, h, radius);
        else Deck.card(g, 0, 0, w, h, radius, ring);
        if (hover > .01f) {
            g.setColor(new Color(255, 255, 255, Math.round(12 * hover)));
            g.fill(Deck.round(0, 0, w, h, radius));
        }
        g.dispose();
    }
}
