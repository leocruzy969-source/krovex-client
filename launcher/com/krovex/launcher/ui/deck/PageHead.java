package com.krovex.launcher.ui.deck;

import javax.swing.*;
import java.awt.*;
import java.util.Locale;

/**
 * The page head under the header (the design's .head + .divider): a mono caps eyebrow ("LIBRARY"), the title in Inter
 * 30 followed by Instrument Serif Italic accent words ("Instances <i>all your setups.</i>"), an optional slot on the
 * right for pills (Back, sub-tabs) and a full-width hairline below. Fixed height {@link #HEIGHT}; the page puts its
 * body 18 px below it. {@code new PageHead("Library", "Instances", "all your setups.")}, {@link #right()} to add parts.
 */
public class PageHead extends JPanel {
    /** Height including the divider line (the body starts 18 px below). */
    public static final int HEIGHT = 91;
    private String eyebrow, title, accent;
    private final JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 0));

    public PageHead(String eyebrow, String title, String accent) {
        super(null);
        this.eyebrow = eyebrow;
        this.title = title;
        this.accent = accent;
        setOpaque(false);
        right.setOpaque(false);
        add(right);
        getAccessibleContext().setAccessibleName(title);
    }

    /** The slot on the right (FlowLayout RIGHT, gap 10): add pills, pill groups or buttons here. */
    public JPanel right() { return right; }

    public void setTexts(String eyebrow, String title, String accent) {
        this.eyebrow = eyebrow;
        this.title = title;
        this.accent = accent;
        repaint();
    }

    @Override public Dimension getPreferredSize() { return new Dimension(400, HEIGHT); }
    @Override public Dimension getMinimumSize() { return new Dimension(0, HEIGHT); }
    @Override public Dimension getMaximumSize() { return new Dimension(Integer.MAX_VALUE, HEIGHT); }

    @Override public void doLayout() {
        Dimension r = right.getPreferredSize();
        right.setBounds(getWidth() - Deck.PAD - r.width, 14, r.width, Math.max(r.height, 40));
    }

    @Override protected void paintComponent(Graphics graphics) {
        Graphics2D g = Deck.aa(graphics);
        int x = Deck.PAD;
        if (eyebrow != null && !eyebrow.isEmpty()) {
            g.setFont(Deck.eyebrow());
            g.setColor(Deck.muted());
            g.drawString(eyebrow.toUpperCase(Locale.ROOT), x, 2 + g.getFontMetrics().getAscent());
        }
        Font tf = Deck.sans(500, 30, -.04f);
        g.setFont(tf);
        g.setColor(Color.WHITE);
        FontMetrics m = g.getFontMetrics();
        int base = 24 + m.getAscent();
        g.drawString(title, x, base);
        int limit = right.getComponentCount() > 0 ? right.getX() - 16 : getWidth() - Deck.PAD;
        if (accent != null && !accent.isEmpty()) {
            Font sf = Deck.serif(31);
            int ax = x + m.stringWidth(title) + 10;
            if (ax + g.getFontMetrics(sf).stringWidth(accent) <= limit) {
                g.setFont(sf);
                g.setColor(Deck.muted());
                g.drawString(accent, ax, base);
            }
        }
        Deck.divider(g, 0, HEIGHT - 1, getWidth());
        g.dispose();
    }
}
