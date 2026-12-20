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
 * <p>
 * Every card turns toward the mouse with everything on it, as one sheet (see {@link Tilt}). A card on another card that
 * turns is simply a part of it.
 */
public class DeckCard extends JPanel {
    private boolean ring, well, hoverable;
    private int radius = Deck.CARD_R;
    private float hover;
    private final Timer fade;
    private boolean inside;
    private Press press;
    private final Tilt tilt;
    private boolean noTilt;

    public DeckCard(LayoutManager layout) {
        super(layout);
        setOpaque(false);
        fade = new FrameTimer(e -> {
            float target = inside ? 1f : 0f;
            hover += (target - hover) * FrameTimer.ease(.055);
            if (Math.abs(target - hover) < .02f) { hover = target; ((Timer) e.getSource()).stop(); }
            repaint();
        });
        tilt = new Tilt(this).sheet();
        watch();
    }

    public DeckCard pad(int top, int left, int bottom, int right) {
        setBorder(BorderFactory.createEmptyBorder(top, left, bottom, right));
        return this;
    }

    public DeckCard pad(int all) { return pad(all, all, all, all); }
    public DeckCard ring(boolean on) { ring = on; repaint(); return this; }
    public DeckCard well() { well = true; return this; }
    public DeckCard radius(int r) { radius = r; return this; }

    /**
     * Every card tilts toward the mouse (see {@link Tilt}); very big ones only get the light patch.
     * Call this to keep one completely flat.
     */
    public DeckCard noTilt() { noTilt = true; tilt.steady(); return this; }

    /** Light hover fade and a click squeeze while the mouse is anywhere over the card (children included). */
    public DeckCard hoverable() {
        if (hoverable) return this;
        hoverable = true;
        press = new Press(this).amount(.34f);
        return this;
    }

    /** Watches the mouse over the card and every part inside it (tilt for all cards, hover fade and squeeze if hoverable). */
    private void watch() {
        MouseAdapter watch = new MouseAdapter() {
            @Override public void mousePressed(MouseEvent e) {
                // pressing a button inside the card is that button's own click, not the card's
                if (press != null && SwingUtilities.isLeftMouseButton(e) && !(e.getComponent() instanceof AbstractButton)) press.pressed(true);
            }
            @Override public void mouseReleased(MouseEvent e) { if (press != null) press.pressed(false); }
            @Override public void mouseEntered(MouseEvent e) {
                inside = true;
                if (hoverable) fade.start();
                follow(e);
            }
            @Override public void mouseMoved(MouseEvent e) { follow(e); }
            @Override public void mouseDragged(MouseEvent e) { follow(e); }
            @Override public void mouseExited(MouseEvent e) {
                Point p = SwingUtilities.convertPoint(e.getComponent(), e.getPoint(), DeckCard.this);
                if (!contains(p)) {
                    inside = false;
                    if (hoverable) fade.start();
                    tilt.left();
                }
            }
            private void follow(MouseEvent e) {
                if (!noTilt) tilt.moved(SwingUtilities.convertPoint(e.getComponent(), e.getPoint(), DeckCard.this));
            }
        };
        addMouseListener(watch);
        addMouseMotionListener(watch);
        addContainerListener(new java.awt.event.ContainerAdapter() {
            @Override public void componentAdded(java.awt.event.ContainerEvent e) { listen(e.getChild(), watch); }
        });
        for (Component c : getComponents()) listen(c, watch);
    }

    private static void listen(Component c, MouseAdapter watch) {
        c.addMouseListener(watch);
        c.addMouseMotionListener(watch);
        if (c instanceof Container k) for (Component child : k.getComponents()) listen(child, watch);
    }

    Tilt tilt() { return tilt; }

    // While the card is turned, nothing on it may paint by itself (it would land flat on top of the turned card): repaints
    // of the card and of its parts all end up here and redraw the whole sheet.

    @Override protected boolean isPaintingOrigin() { return tilt != null && tilt.turned(); }

    @Override public void repaint(long tm, int x, int y, int width, int height) {
        if (tilt == null || !EventQueue.isDispatchThread() || !tilt.changed(x, y, width, height)) super.repaint(tm, x, y, width, height);
    }

    @Override public void paintImmediately(int x, int y, int w, int h) {
        if (tilt == null || !tilt.changed(x, y, w, h)) super.paintImmediately(x, y, w, h);
    }

    /**
     * Turned: the whole card goes through the 3D picture as one sheet, the click squeeze included. Flat: the normal paint;
     * a click then squeezes only the card's face by a few px and leaves the words where they are.
     */
    @Override public void paint(Graphics graphics) {
        boolean squeezing = press != null && press.active();
        int mode = tilt.mode(Tilt.scaleOf(graphics));
        if (!squeezing && mode == Tilt.OFF) { super.paint(graphics); return; }
        Graphics2D g = (Graphics2D) graphics.create();
        if (mode == Tilt.FULL) {
            tilt.paintSheet(g, radius, squeezing ? Math.min(1, press.scale()) : 1, f -> { paintFace(f); paintChildren(f); });
        } else {
            Graphics2D f = (Graphics2D) g.create();
            if (squeezing) {
                double most = 6.0 / Math.max(1, Math.max(getWidth(), getHeight()));   // at most 3 px on each side
                Press.squeeze(f, getWidth(), getHeight(), (float) (1 + Math.max(-most, Math.min(0, press.scale() - 1))));
            }
            paintFace(f);
            if (mode == Tilt.LIGHT) tilt.light(f, getWidth(), getHeight(), radius);
            f.dispose();
            paintChildren(g);
        }
        g.dispose();
    }

    /** The card itself (background, border, click flash) without what is inside it. */
    private void paintFace(Graphics2D g) {
        Graphics2D f = (Graphics2D) g.create();
        paintComponent(f);
        paintBorder(f);
        if (press != null && press.flash() > .02f) {
            f.setColor(new Color(255, 255, 255, Math.round(22 * press.flash())));
            f.fill(Deck.round(0, 0, getWidth(), getHeight(), radius));
        }
        f.dispose();
    }

    /** Words, icons and lines a card draws itself: painted over the face (and its light patch) and under the children. */
    protected void paintOver(Graphics2D g) { }

    @Override protected void paintChildren(Graphics graphics) {
        Graphics2D g = (Graphics2D) graphics.create();
        paintOver(g);
        g.dispose();
        super.paintChildren(graphics);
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
