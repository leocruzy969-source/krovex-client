package com.krovex.launcher.ui.deck;

import javax.swing.*;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.JTableHeader;
import java.awt.*;
import java.util.Locale;

/**
 * Deck table styling (the design's .tr): {@link #style(JTable)} gives a see-through table with 46 px rows, hairline
 * row lines, no grid, the selection tint, and a 34 px header with mono caps titles (9.5 px, .18em, muted) on a dark
 * band. {@link #header(int)} is the header renderer alone (SwingConstants.LEFT / CENTER / RIGHT per column).
 * Put the table in a {@link DeckCard} (radius 16) for the framed look.
 */
public final class DeckTable {
    private DeckTable() {}

    public static void style(JTable table) {
        table.setOpaque(false);
        table.setShowGrid(false);
        table.setIntercellSpacing(new Dimension(0, 0));
        table.setRowHeight(46);
        table.setFillsViewportHeight(true);
        table.setFont(Deck.sans(500, 13.5f));
        table.setForeground(Color.WHITE);
        table.setSelectionBackground(Deck.c(0x40A78BFA));
        table.setSelectionForeground(Color.WHITE);
        JTableHeader h = table.getTableHeader();
        if (h != null) {
            h.setOpaque(false);
            h.setReorderingAllowed(false);
            h.setPreferredSize(new Dimension(h.getPreferredSize().width, 34));
            h.setDefaultRenderer(header(SwingConstants.LEFT));
        }
    }

    /** Header cell renderer: mono caps title on the dark header band, hairline under it. */
    public static DefaultTableCellRenderer header(int alignment) {
        DefaultTableCellRenderer r = new DefaultTableCellRenderer() {
            @Override public Component getTableCellRendererComponent(JTable t, Object v, boolean s, boolean f, int row, int col) {
                super.getTableCellRendererComponent(t, v == null ? "" : v.toString().toUpperCase(Locale.ROOT), false, false, row, col);
                setFont(Deck.mono(400, 9.5f, .18f));
                setForeground(Deck.muted());
                setBorder(BorderFactory.createEmptyBorder(0, 18, 0, 18));
                setHorizontalAlignment(alignment);
                setOpaque(false);
                return this;
            }
            @Override protected void paintComponent(Graphics graphics) {
                Graphics2D g = Deck.aa(graphics);
                g.setColor(Deck.c(0x59090812));
                g.fillRect(0, 0, getWidth(), getHeight());
                Deck.divider(g, 0, getHeight() - 1, getWidth());
                g.dispose();
                super.paintComponent(graphics);
            }
        };
        return r;
    }

    /** Paints the hairline under a row (call from a cell renderer's paint or the table's paint). */
    public static void rowLine(Graphics2D g, int width, int y) { Deck.divider(g, 0, y, width); }
}
