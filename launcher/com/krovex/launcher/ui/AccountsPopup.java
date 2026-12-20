package com.krovex.launcher.ui;

import com.krovex.launcher.ui.deck.Deck;
import com.krovex.launcher.ui.deck.TiltPanel;

import javax.swing.*;
import java.awt.*;
import java.awt.image.BufferedImage;

/**
 * The card that holds the accounts list under the title bar's pill. It unrolls downward out of the pill while it fades
 * in, and rolls back up a little faster. While it moves, one picture of the finished card is drawn (taken once per
 * opening or closing), so every frame costs the same however many accounts there are.
 */
final class AccountsPopup extends TiltPanel {
    static final int RADIUS = 18;
    private static final double OPEN = .18, CLOSE = .11;          // seconds

    private BufferedImage sheet;
    private boolean moving, opening;
    private long startedAt;
    private float from;                                           // how open it was when this move started
    private float open;
    private final Timer timer = new FrameTimer(e -> step());

    AccountsPopup(JComponent content) {
        super(new BorderLayout());
        tiltShape(0, RADIUS);
        setOpaque(false);
        setBorder(BorderFactory.createEmptyBorder(2, 2, 2, 2));
        add(content, BorderLayout.CENTER);
        setVisible(false);
    }

    /** True while it is open or opening (not while it rolls back up). */
    boolean isOpen() { return isVisible() && (!moving || opening); }

    void open() { move(true); }

    void close() { if (isOpen()) move(false); }

    private void move(boolean show) {
        if (!isVisible()) open = 0;
        setVisible(true);
        validate();
        if (!moving) sheet = picture();
        from = open;
        opening = show;
        moving = true;
        startedAt = System.nanoTime();
        timer.start();
        repaint();
    }

    private void step() {
        double t = Math.min(1, (System.nanoTime() - startedAt) / 1e9 / (opening ? OPEN : CLOSE));
        double ease = opening ? 1 - Math.pow(1 - t, 3) : t * t;
        open = (float) (from + ((opening ? 1 : 0) - from) * ease);
        if (t >= 1) {
            timer.stop();
            moving = false;
            sheet = null;
            if (!opening) setVisible(false);
        }
        repaint();
    }

    /** The finished card, at the screen's own pixels. */
    private BufferedImage picture() {
        GraphicsConfiguration screen = getGraphicsConfiguration();
        double s = screen == null ? 1 : screen.getDefaultTransform().getScaleX();
        BufferedImage out = new BufferedImage(Math.max(1, (int) Math.ceil(getWidth() * s)),
                Math.max(1, (int) Math.ceil(getHeight() * s)), BufferedImage.TYPE_INT_ARGB_PRE);
        Graphics2D g = out.createGraphics();
        g.scale(s, s);
        super.paint(g);
        g.dispose();
        return out;
    }

    /** While it moves, a hover or a head that just arrived must not paint itself on top of the moving picture. */
    @Override protected boolean isPaintingOrigin() { return moving || super.isPaintingOrigin(); }

    @Override public void paint(Graphics graphics) {
        if (!moving || sheet == null) { super.paint(graphics); return; }
        paintAt(graphics, open);
    }

    /** One frame: {@code amount} 0 = rolled up, 1 = open. */
    private void paintAt(Graphics graphics, float amount) {
        Graphics2D g = Deck.aa(graphics);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        int w = getWidth(), h = getHeight();
        float shown = h * (.25f + .75f * amount);
        g.setComposite(AlphaComposite.SrcOver.derive(Math.max(0f, Math.min(1f, amount * 1.5f))));
        Shape blind = Deck.round(0, 0, w, shown, RADIUS);
        Shape before = g.getClip();
        g.clip(blind);
        g.drawImage(sheet, 0, Math.round(-18 * (1 - amount)), w, h, null);
        g.setClip(before);
        g.setColor(Deck.line2());
        g.draw(Deck.round(.5f, .5f, w - 1, shown - 1, RADIUS - .5f));
        g.dispose();
    }

    @Override protected void paintComponent(Graphics graphics) {
        Graphics2D g = Glass.aa(graphics);
        g.setColor(Glass.c(0xFF100C1E));
        g.fill(Deck.round(0, 0, getWidth(), getHeight(), RADIUS));
        Deck.card(g, 0, 0, getWidth(), getHeight(), RADIUS, false);
        g.dispose();
    }
}
