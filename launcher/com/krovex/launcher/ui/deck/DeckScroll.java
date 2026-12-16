package com.krovex.launcher.ui.deck;

import com.krovex.launcher.ui.LauncherStyle;

import javax.swing.*;
import java.awt.*;

/**
 * Scrolling for deck pages. {@link Body} is a see-through panel that always takes the viewport's width (so rows shrink
 * with the window instead of running out to the right) and fills the height when shorter. {@link #of(JComponent)} puts
 * any component in a see-through scroll pane with the launcher's scroll bar and a 22 px wheel step.
 * Typical page: {@code BorderLayout} with a {@link PageHead} NORTH and {@code DeckScroll.of(body)} CENTER.
 */
public final class DeckScroll {
    private DeckScroll() {}

    public static JScrollPane of(JComponent view) {
        JScrollPane scroll = new JScrollPane(view);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.setViewportBorder(null);
        scroll.setOpaque(false);
        scroll.getViewport().setOpaque(false);
        scroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.getVerticalScrollBar().setUnitIncrement(22);
        LauncherStyle.seeThrough(scroll);
        return scroll;
    }

    /** A Scrollable panel that tracks the viewport width (and its height when shorter). */
    public static class Body extends JPanel implements Scrollable {
        public Body(LayoutManager layout) {
            super(layout);
            setOpaque(false);
        }

        @Override public Dimension getPreferredScrollableViewportSize() { return getPreferredSize(); }
        @Override public int getScrollableUnitIncrement(Rectangle visible, int orientation, int direction) { return 22; }
        @Override public int getScrollableBlockIncrement(Rectangle visible, int orientation, int direction) {
            return Math.max(22, (orientation == SwingConstants.VERTICAL ? visible.height : visible.width) - 44);
        }
        @Override public boolean getScrollableTracksViewportWidth() { return true; }
        @Override public boolean getScrollableTracksViewportHeight() {
            return getParent() instanceof JViewport port && port.getHeight() > getPreferredSize().height;
        }
    }
}
