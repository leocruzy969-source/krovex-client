package com.krovex.launcher.ui.deck;

import javax.swing.*;
import java.awt.*;

/**
 * A panel that tilts toward the mouse like a {@link DeckCard} (see {@link Tilt}), for cards that paint their own face
 * (the Home hero, popups, choice rows). {@link #tiltShape} tells it where the card sits inside the panel when the panel
 * keeps transparent room around it for a shadow.
 */
public class TiltPanel extends JPanel {
    private final Tilt tilt;
    private int inset, radius = Deck.CARD_R;

    public TiltPanel(LayoutManager layout) {
        super(layout);
        tilt = new Tilt(this).sheet().install();
    }

    /** The card starts {@code inset} px inside every edge and has corner radius {@code radius}. */
    public TiltPanel tiltShape(int inset, int radius) {
        this.inset = inset;
        this.radius = radius;
        tilt.shape(inset);
        return this;
    }

    /**
     * Never turns on its own: for rows inside a card. They turn with the card as a part of its sheet; on a card too big to
     * turn they only get the light patch that follows the cursor.
     */
    public TiltPanel steady() { tilt.steady(); return this; }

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

    @Override public void paint(Graphics graphics) {
        int mode = tilt.mode(Tilt.scaleOf(graphics));
        if (mode == Tilt.OFF) { super.paint(graphics); return; }
        Graphics2D g = (Graphics2D) graphics.create();
        if (mode == Tilt.FULL) tilt.paintSheet(g, radius, 1, f -> { paintFace(f); paintChildren(f); });
        else {
            paintFace(g);
            tilt.light(g, getWidth(), getHeight(), radius);
            paintChildren(g);
        }
        g.dispose();
    }

    /** The panel itself without what is inside it. */
    private void paintFace(Graphics2D g) {
        Graphics2D f = (Graphics2D) g.create();
        paintComponent(f);
        paintBorder(f);
        f.dispose();
    }
}
