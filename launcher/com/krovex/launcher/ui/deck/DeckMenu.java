package com.krovex.launcher.ui.deck;

import com.krovex.launcher.ui.FrameTimer;

import javax.swing.*;
import java.awt.*;

/**
 * The launcher's popup menu: a rounded glass card with a soft shadow, pill-shaped rows (see LauncherMenuItemUI), a quick
 * bubbly pop-in when it opens, and the same tilt toward the mouse as the cards. It replaces plain JPopupMenu everywhere.
 * The card sits {@link #M} px inside the popup's edges (room for the shadow), so {@link #show} moves the popup by that
 * much and the card still lands exactly where the caller asked.
 */
public class DeckMenu extends JPopupMenu {
    /** Transparent room around the card for its shadow. */
    public static final int M = 14;
    private static final int PAD = 6, RADIUS = 20;
    private static final double POP = .2;                   // seconds

    private final Tilt tilt = new Tilt(this).install().shape(M);
    private long shownAt;
    private final Timer pop = new FrameTimer(e -> {
        repaint();
        if (progress() >= 1) ((Timer) e.getSource()).stop();
    });

    public DeckMenu() {
        setOpaque(false);
        setBorder(BorderFactory.createEmptyBorder(M + PAD, M + PAD, M + PAD, M + PAD));
        setLightWeightPopupEnabled(true);
    }

    @Override public void show(Component invoker, int x, int y) {
        shownAt = System.nanoTime();
        super.show(invoker, x - M, y - M);
        Window w = SwingUtilities.getWindowAncestor(this);
        if (w instanceof JWindow window && !(w instanceof RootPaneContainer && w.getOwner() == null)) {
            // a popup that leaves the launcher window is its own window: make its corners see-through
            try {
                window.setBackground(new Color(0, 0, 0, 0));
                if (window.getContentPane() instanceof JComponent c) c.setOpaque(false);
            } catch (RuntimeException ignored) { }
        }
        pop.start();
    }

    private float progress() {
        return (float) Math.min(1, (System.nanoTime() - shownAt) / 1e9 / POP);
    }

    /** Ease-out with a small overshoot: the bubble. */
    private static float back(float t) {
        float c1 = 1.9f, c3 = c1 + 1, u = t - 1;
        return 1 + c3 * u * u * u + c1 * u * u;
    }

    @Override public void paint(Graphics graphics) {
        float t = progress();
        if (t >= 1) { tilt.render(graphics, RADIUS, super::paint); return; }
        Graphics2D g = (Graphics2D) graphics.create();
        float s = .9f + .1f * back(t);
        g.translate(getWidth() / 2f, M + 4f);                 // grows from the top edge, where it opened
        g.scale(s, s);
        g.translate(-getWidth() / 2f, -(M + 4f));
        g.setComposite(AlphaComposite.SrcOver.derive(Math.min(1f, t * 2.2f)));
        tilt.render(g, RADIUS, super::paint);
        g.dispose();
    }

    @Override protected void paintComponent(Graphics graphics) {
        Graphics2D g = Deck.aa(graphics);
        Deck.card(g, M, M, getWidth() - 2 * M, getHeight() - 2 * M, RADIUS, false);
        g.dispose();
    }
}
