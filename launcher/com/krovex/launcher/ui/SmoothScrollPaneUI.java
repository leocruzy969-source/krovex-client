package com.krovex.launcher.ui;

import java.awt.Component;
import java.awt.event.MouseWheelEvent;
import java.awt.event.MouseWheelListener;
import javax.swing.*;
import javax.swing.plaf.ComponentUI;
import javax.swing.plaf.basic.BasicScrollPaneUI;

/**
 * Wheel scrolling that glides: each wheel notch moves the target, and the view eases toward it on the shared
 * {@link FrameTimer} clock (every screen frame, by time, so it moves at the same speed however busy the launcher is).
 * A wheel turn past the end of an inner list is handed to the scroll area around it.
 */
public final class SmoothScrollPaneUI extends BasicScrollPaneUI {
    /** Seconds for the view to cover about 63 % of the remaining way to the target (about 0.2 s to settle). */
    private static final double GLIDE = .065;
    private FrameTimer timer;
    private JScrollBar active;
    private double target;
    private double position;
    private int lastValue;

    public static ComponentUI createUI(JComponent component) { return new SmoothScrollPaneUI(); }

    @Override protected MouseWheelListener createMouseWheelListener() {
        var standard = super.createMouseWheelListener();
        return event -> {
            if (event.isConsumed() || !scrollpane.isWheelScrollingEnabled()) return;
            JScrollBar bar = event.isShiftDown() ? scrollpane.getHorizontalScrollBar() : scrollpane.getVerticalScrollBar();
            if (!bar.isVisible() && !event.isShiftDown()) bar = scrollpane.getHorizontalScrollBar();
            if (!bar.isVisible() || event.getScrollType() != MouseWheelEvent.WHEEL_UNIT_SCROLL) {
                stop();
                standard.mouseWheelMoved(event);
                return;
            }
            double rotation = event.getPreciseWheelRotation();
            if (rotation == 0) return;
            int direction = rotation < 0 ? -1 : 1;
            int current = bar.getValue();
            if (active != bar || current != lastValue) {
                active = bar;
                position = target = lastValue = current;
            }
            int step = Math.max(12, bar.getUnitIncrement(direction));
            double max = bar.getMaximum() - bar.getVisibleAmount();
            double next = Math.max(bar.getMinimum(), Math.min(max, target + rotation * event.getScrollAmount() * step));
            if (Math.abs(next - target) < .01 && target == current) {
                // already at the end: let the scroll area around this one move instead
                for (Component parent = scrollpane.getParent(); parent != null; parent = parent.getParent()) {
                    if (parent instanceof JScrollPane outer) {
                        outer.dispatchEvent(SwingUtilities.convertMouseEvent(scrollpane, event, outer));
                        event.consume();
                        break;
                    }
                }
                return;
            }
            target = next;
            event.consume();
            if (timer == null) timer = new FrameTimer(tick -> advance());
            timer.start();
        };
    }

    private void advance() {
        // stop when the list is gone, or someone else moved it (dragging the thumb, keyboard, code)
        if (active == null || !scrollpane.isShowing() || active.getValue() != lastValue || active.getValueIsAdjusting()) {
            stop();
            return;
        }
        double max = active.getMaximum() - active.getVisibleAmount();
        if (target > max) target = Math.max(active.getMinimum(), max);        // the list got shorter meanwhile
        position += (target - position) * FrameTimer.ease(GLIDE);
        if (Math.abs(target - position) < .5) position = target;
        active.setValue((int) Math.round(position));
        lastValue = active.getValue();
        if (position == target) stop();
    }

    private void stop() {
        if (timer != null) timer.stop();
        active = null;
    }

    @Override public void uninstallUI(JComponent component) {
        stop();
        super.uninstallUI(component);
    }
}
