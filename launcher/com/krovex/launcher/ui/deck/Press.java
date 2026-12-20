package com.krovex.launcher.ui.deck;

import com.krovex.launcher.ui.FrameTimer;

import javax.swing.*;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;

/**
 * The quick "click" animation every deck control shares, like the in-game menu: while the mouse is down the control
 * squeezes a little (fast), when it is let go it pops back with a small overshoot, and a soft light flash fades out
 * over it. Time based (FrameTimer), so it looks the same at any frame rate. A control owns one Press, calls
 * {@link #pressed(boolean)} from its own press / release events, and asks {@link #scale()} / {@link #flash()} when it
 * paints; {@link #apply} squeezes the shape around its centre.
 */
public final class Press {
    private final JComponent owner;
    private boolean down;
    private float squeeze;            // 0..1, how far the squeeze has got
    private float flash;              // 1..0, the light flash after a click
    private long releasedAt;          // nanos of the last release, 0 = none
    private final Timer timer;
    private float amount = 1f;

    public Press(JComponent owner) {
        this.owner = owner;
        timer = new FrameTimer(e -> {
            float target = down ? 1f : 0f;
            squeeze += (target - squeeze) * FrameTimer.ease(down ? .03 : .06);
            flash += (0f - flash) * FrameTimer.ease(.16);
            boolean popping = releasedAt != 0 && (System.nanoTime() - releasedAt) / 1e9 < POP;
            if (!popping) releasedAt = 0;
            if (!down && !popping && squeeze < .01f && flash < .02f) {
                squeeze = 0;
                flash = 0;
                ((Timer) e.getSource()).stop();
            }
            owner.repaint();
        });
    }

    private static final double POP = .24;

    /** How strong the squeeze is: 1 for buttons, less for big cards (a card squeezes only about 2 %). */
    public Press amount(float a) { amount = a; return this; }

    /** Call with true on mouse press, false on release (or when the mouse leaves while pressed). */
    public void pressed(boolean on) {
        if (on == down) return;
        down = on;
        if (on) {
            flash = 1f;
            releasedAt = 0;
        } else {
            releasedAt = System.nanoTime();
        }
        timer.start();
    }

    /** Attaches itself to a component's own mouse events (for panels and painted parts that are not buttons). */
    public Press listen(JComponent c) {
        c.addMouseListener(new MouseAdapter() {
            @Override public void mousePressed(MouseEvent e) { if (SwingUtilities.isLeftMouseButton(e)) pressed(true); }
            @Override public void mouseReleased(MouseEvent e) { pressed(false); }
            @Override public void mouseExited(MouseEvent e) { if (down && !c.contains(e.getPoint())) pressed(false); }
        });
        return this;
    }

    /** 1 at rest, about .94 while squeezed, a little over 1 for a moment after release. */
    public float scale() {
        float s = 1f - .06f * squeeze;
        if (releasedAt != 0) {
            double t = (System.nanoTime() - releasedAt) / 1e9 / POP;
            if (t < 1) s += (float) (.035 * Math.sin(Math.PI * t) * (1 - t));
        }
        return 1f + (s - 1f) * amount;
    }

    /** 0..1, the strength of the light flash. */
    public float flash() { return flash; }

    public boolean active() { return down || squeeze > .005f || flash > .01f || releasedAt != 0; }

    /**
     * Squeezes {@code g} around the middle of a w x h box (a no-op at rest). See {@link #squeeze}.
     */
    public void apply(Graphics2D g, float w, float h) { squeeze(g, w, h, scale()); }

    /**
     * Sizes {@code g} around the middle of a w x h box and clips it to that box. Without the clip, the little room that
     * opens between the smaller shape and the component's edge made the painters think there is space for the shape's
     * shadow (Glass.roomAround). The shadow was then cut off at the component's edge: a square box around the button for
     * as long as the click lasted. Never bigger than the box, for the same reason (the pill's round ends were cut flat).
     */
    public static void squeeze(Graphics2D g, float w, float h, float scale) {
        float s = Math.min(1f, scale);
        if (Math.abs(s - 1f) < .0005f) return;
        g.translate(w / 2f, h / 2f);
        g.scale(s, s);
        g.translate(-w / 2f, -h / 2f);
        g.clip(new java.awt.geom.Rectangle2D.Float(0, 0, w, h));
    }
}
