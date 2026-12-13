package com.krovex.launcher.ui;

import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.RoundRectangle2D;
import javax.swing.*;
import javax.swing.plaf.ComponentUI;
import javax.swing.plaf.basic.BasicScrollBarUI;

/**
 * A slim glass scroll bar: a thin light pill that widens and brightens while the mouse is over the bar or it is being
 * dragged, and a faint track that only fades in then. The bar keeps its 12 px width, so nothing around it moves.
 */
public final class PillScrollBarUI extends BasicScrollBarUI {
    private double highlight;
    private boolean overBar;
    private final FrameTimer fade = new FrameTimer(event -> animate());
    private final MouseAdapter hover = new MouseAdapter() {
        @Override public void mouseEntered(MouseEvent e) { overBar = true; fade.start(); }
        @Override public void mouseExited(MouseEvent e) { overBar = false; fade.start(); }
    };

    public static ComponentUI createUI(JComponent component) { return new PillScrollBarUI(); }

    @Override protected JButton createDecreaseButton(int orientation) { return hiddenButton(); }
    @Override protected JButton createIncreaseButton(int orientation) { return hiddenButton(); }

    private JButton hiddenButton() {
        JButton button = new JButton();
        Dimension zero = new Dimension();
        button.setPreferredSize(zero);
        button.setMinimumSize(zero);
        button.setMaximumSize(zero);
        button.setFocusable(false);
        return button;
    }

    @Override protected void installListeners() {
        super.installListeners();
        scrollbar.addMouseListener(hover);
    }

    @Override protected void uninstallListeners() {
        scrollbar.removeMouseListener(hover);
        super.uninstallListeners();
    }

    @Override protected Dimension getMinimumThumbSize() { return new Dimension(12, 32); }

    @Override protected void setThumbRollover(boolean active) {
        if (active == isThumbRollover()) return;
        super.setThumbRollover(active);
        fade.start();
    }

    private void animate() {
        double target = overBar || isThumbRollover() || isDragging ? 1 : 0;
        highlight += (target - highlight) * FrameTimer.ease(.06);
        if (Math.abs(target - highlight) < .01 || scrollbar == null || !scrollbar.isShowing()) {
            highlight = target;
            if (!isDragging) fade.stop();
        }
        if (scrollbar != null) scrollbar.repaint();
    }

    @Override protected void paintTrack(Graphics graphics, JComponent component, Rectangle bounds) {
        if (highlight < .01) return;
        paintPill(graphics, bounds, 10, Glass.c((int) Math.round(0x22 * highlight) << 24));
    }

    @Override protected void paintThumb(Graphics graphics, JComponent component, Rectangle bounds) {
        if (!component.isEnabled() || bounds.isEmpty()) return;
        if (isDragging && !fade.isRunning()) fade.start();
        double t = Math.max(highlight, isDragging ? 1 : 0);
        int alpha = 0x55 + (int) Math.round(t * 0x50);
        paintPill(graphics, bounds, 5 + 4 * t, Glass.c(alpha << 24 | 0xC4B5FD));
    }

    /** A rounded pill {@code thickness} px across, centred in the bar, with 2 px room at both ends. */
    private void paintPill(Graphics graphics, Rectangle bounds, double thickness, Color color) {
        Graphics2D g = (Graphics2D) graphics.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        g.setColor(color);
        boolean vertical = scrollbar == null || scrollbar.getOrientation() == Adjustable.VERTICAL;
        float th = (float) Math.min(thickness, vertical ? bounds.width : bounds.height);
        if (vertical) {
            g.fill(new RoundRectangle2D.Float(bounds.x + (bounds.width - th) / 2f, bounds.y + 2, th,
                    Math.max(th, bounds.height - 4), th, th));
        } else {
            g.fill(new RoundRectangle2D.Float(bounds.x + 2, bounds.y + (bounds.height - th) / 2f,
                    Math.max(th, bounds.width - 4), th, th, th));
        }
        g.dispose();
    }

    @Override public void uninstallUI(JComponent component) {
        fade.stop();
        super.uninstallUI(component);
    }
}
