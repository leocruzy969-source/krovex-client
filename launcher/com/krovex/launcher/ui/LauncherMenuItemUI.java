package com.krovex.launcher.ui;

import java.awt.*;
import javax.swing.*;
import javax.swing.plaf.ComponentUI;
import javax.swing.plaf.basic.BasicMenuItemUI;

/** Context-menu rows: roomy, rounded hover, red for destructive "Delete ..." items. */
public final class LauncherMenuItemUI extends BasicMenuItemUI {
    public static ComponentUI createUI(JComponent component) { return new LauncherMenuItemUI(); }

    @Override protected void installDefaults() {
        super.installDefaults();
        menuItem.setOpaque(false);
        menuItem.setBorder(BorderFactory.createEmptyBorder(10, 18, 10, 32));
        menuItem.setFont(com.krovex.launcher.ui.deck.Deck.sans(500, 14));
        menuItem.setIconTextGap(12);
    }

    private static boolean destructive(JMenuItem item) {
        return item.getText() != null && item.getText().toLowerCase(java.util.Locale.ROOT).startsWith("delete");
    }

    @Override protected void paintBackground(Graphics graphics, JMenuItem item, Color background) {
        Graphics2D g = Glass.aa(graphics);
        if ((item.getModel().isArmed() || item.isSelected()) && item.isEnabled()) {
            // a full pill (bubbly): violet glass, or red for the delete row
            float x = 1, y = 1, w = item.getWidth() - 2, h = item.getHeight() - 2;
            var shape = com.krovex.launcher.ui.deck.Deck.round(x, y, w, h, h / 2f);
            boolean red = destructive(item);
            g.setColor(red ? new Color(255, 90, 120, 56) : com.krovex.launcher.ui.deck.Deck.c(0x59A78BFA));
            g.fill(shape);
            g.setColor(red ? new Color(242, 154, 134, 140) : com.krovex.launcher.ui.deck.Deck.c(0x8CC4B5FD));
            g.draw(com.krovex.launcher.ui.deck.Deck.round(x + .5f, y + .5f, w - 1, h - 1, h / 2f - .5f));
        }
        g.dispose();
    }

    @Override protected void paintText(Graphics graphics, JMenuItem item, Rectangle rect, String text) {
        Graphics2D g = (Graphics2D) graphics.create();
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setFont(item.getFont());
        g.setColor(!item.isEnabled() ? Glass.muted() : destructive(item) ? Glass.c(Glass.DANGER) : Glass.ink());
        FontMetrics metrics = g.getFontMetrics();
        g.drawString(text, rect.x, rect.y + metrics.getAscent());
        g.dispose();
    }
}
