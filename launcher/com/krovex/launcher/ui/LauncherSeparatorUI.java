package com.krovex.launcher.ui;

import com.krovex.launcher.ui.deck.Deck;

import javax.swing.*;
import javax.swing.plaf.ComponentUI;
import javax.swing.plaf.basic.BasicPopupMenuSeparatorUI;
import java.awt.*;

/** The line between groups of menu rows: a soft hairline with room at both ends (the old one was a hard white bar). */
public final class LauncherSeparatorUI extends BasicPopupMenuSeparatorUI {
    public static ComponentUI createUI(JComponent c) { return new LauncherSeparatorUI(); }

    @Override public void paint(Graphics graphics, JComponent c) {
        Graphics2D g = Glass.aa(graphics);
        g.setColor(Deck.line2());
        g.fill(new java.awt.geom.RoundRectangle2D.Float(16, c.getHeight() / 2f - .5f, c.getWidth() - 32, 1f, 1f, 1f));
        g.dispose();
    }

    @Override public Dimension getPreferredSize(JComponent c) { return new Dimension(0, 11); }
}
