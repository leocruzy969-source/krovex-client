package com.krovex.launcher.ui.deck;

import javax.swing.*;
import java.awt.*;
import java.awt.font.FontRenderContext;
import java.util.ArrayList;
import java.util.List;

/**
 * A text component: one line (shortened with "..." when too narrow) or a wrapping paragraph whose height follows its
 * width (no HTML labels). {@code new DeckText("Friends", Deck.sans(600, 16), Color.WHITE)} or
 * {@code DeckText.wrap("See which...", Deck.sans(400, 12.5f), Deck.text2(), 3)} (max lines, 0 = no limit).
 * {@link #bullet()} draws the design's small lavender bullet dot before a wrapped paragraph (list items).
 */
public class DeckText extends DeckComponent {
    private String text;
    private Font font;
    private Color colour;
    private final boolean wrap;
    private final int maxLines;
    private boolean bullet;
    private float lineGap = 1.35f;
    private int lastWidth = -1;

    public DeckText(String text, Font font, Color colour) { this(text, font, colour, false, 1); }

    private DeckText(String text, Font font, Color colour, boolean wrap, int maxLines) {
        this.text = text == null ? "" : text;
        this.font = font;
        this.colour = colour;
        this.wrap = wrap;
        this.maxLines = maxLines;
        setOpaque(false);
        getAccessibleContext().setAccessibleName(this.text);
    }

    public static DeckText wrap(String text, Font font, Color colour, int maxLines) {
        return new DeckText(text, font, colour, true, maxLines);
    }

    public DeckText bullet() { bullet = true; return this; }
    public DeckText lineGap(float factor) { lineGap = factor; return this; }

    public void setText(String text) {
        this.text = text == null ? "" : text;
        getAccessibleContext().setAccessibleName(this.text);
        revalidate();
        repaint();
    }

    public String getText() { return text; }
    public void setColour(Color c) { colour = c; repaint(); }
    public void setTextFont(Font f) { font = f; revalidate(); repaint(); }

    private int indent() { return bullet ? 14 : 0; }

    private List<String> lines(int width) {
        List<String> out = new ArrayList<>();
        FontMetrics m = getFontMetrics(font);
        int room = Math.max(20, width - indent());
        for (String para : text.split("\n", -1)) {
            StringBuilder line = new StringBuilder();
            for (String word : para.split(" ")) {
                String trial = line.isEmpty() ? word : line + " " + word;
                if (Deck.textW(this, font, trial) <= room || line.isEmpty()) line = new StringBuilder(trial);
                else { out.add(line.toString()); line = new StringBuilder(word); }
            }
            out.add(line.toString());
        }
        if (maxLines > 0 && out.size() > maxLines) {
            List<String> cut = new ArrayList<>(out.subList(0, maxLines));
            String last = cut.get(maxLines - 1);
            while (last.length() > 1 && Deck.textW(this, font, last + "…") > room) last = last.substring(0, last.length() - 1);
            cut.set(maxLines - 1, last + "…");
            return cut;
        }
        return out;
    }

    private int lineHeight() { return Math.round(font.getSize2D() * lineGap); }

    @Override public Dimension getPreferredSize() {
        FontMetrics m = getFontMetrics(font);
        if (!wrap) return new Dimension(Deck.textW(this, font, text), Math.max(m.getHeight(), lineHeight()));
        int w = getWidth() > 0 ? getWidth() : 260;
        int n = lines(w).size();
        return new Dimension(w, n * lineHeight() + (m.getHeight() - lineHeight() > 0 ? 2 : 0));
    }

    @Override public Dimension getMinimumSize() {
        Dimension p = getPreferredSize();
        return new Dimension(wrap ? 40 : Math.min(p.width, 40), p.height);
    }

    @Override public Dimension getMaximumSize() {
        return new Dimension(wrap ? Integer.MAX_VALUE : getPreferredSize().width, getPreferredSize().height);
    }

    @Override public void setBounds(int x, int y, int width, int height) {
        super.setBounds(x, y, width, height);
        if (wrap && width != lastWidth) {
            lastWidth = width;
            SwingUtilities.invokeLater(() -> { if (getPreferredSize().height != getHeight()) revalidate(); });
        }
    }

    @Override protected void paintComponent(Graphics graphics) {
        Graphics2D g = Deck.aa(graphics);
        g.setFont(font);
        g.setColor(colour);
        FontMetrics m = g.getFontMetrics();
        if (!wrap) {
            String shown = text;
            if (Deck.textW(this, font, shown) > getWidth()) {
                while (shown.length() > 1 && Deck.textW(this, font, shown + "…") > getWidth()) shown = shown.substring(0, shown.length() - 1);
                shown += "…";
            }
            g.drawString(shown, 0, (getHeight() - m.getHeight()) / 2f + m.getAscent());
        } else {
            int lh = lineHeight();
            float y = (lh - m.getHeight()) / 2f + m.getAscent();
            if (bullet) Deck.dot(g, 4, lh / 2f, 5, Deck.c(Deck.L2));
            g.setColor(colour);
            for (String line : lines(getWidth())) {
                g.drawString(line, indent(), y);
                y += lh;
            }
        }
        g.dispose();
    }

    static FontRenderContext frc() { return new FontRenderContext(null, true, true); }
}
