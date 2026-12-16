package com.krovex.launcher.ui.deck;

import com.krovex.launcher.ui.FrameTimer;

import javax.swing.*;
import java.awt.*;

/**
 * A deck pill button: {@code new DeckButton("Open", Deck.Look.NORMAL, action)}. Optional line icon left of the text
 * ({@link #icon(String)}), height ({@link #height(int)}, default 32), font size ({@link #fontSize(float)}). Sizes itself
 * from its text when asked (never fixed at build time). An empty text makes a round icon button ({@link #iconButton}).
 * Hover brightens with an eased fade; pressed shrinks it slightly; disabled dims it.
 */
public class DeckButton extends JButton {
    private Deck.Look look;
    private String iconName;
    private int height = 32;
    private float fontSize = 13;
    private int weight = 400;
    private int padX = 14;
    private float hover;
    private boolean fixedWidth;
    private String count;
    private Integer minWidth;
    private final Press press = new Press(this);
    private final Timer fade = new FrameTimer(event -> {
        float target = getModel().isRollover() && isEnabled() ? 1f : 0f;
        hover += (target - hover) * FrameTimer.ease(.055);
        if (Math.abs(target - hover) < .02f) { hover = target; ((Timer) event.getSource()).stop(); }
        repaint();
    });

    public DeckButton(String text, Deck.Look look, Runnable action) {
        super(text);
        this.look = look;
        if (look == Deck.Look.PRIMARY || look == Deck.Look.WHITE || look == Deck.Look.DANGER) weight = 500;
        if (look == Deck.Look.WHITE) weight = 600;
        setContentAreaFilled(false);
        setBorderPainted(false);
        setFocusPainted(false);
        setRolloverEnabled(true);
        setOpaque(false);
        setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        getModel().addChangeListener(e -> { press.pressed(getModel().isPressed() && getModel().isArmed()); if (isShowing()) fade.start(); });
        if (action != null) addActionListener(e -> action.run());
        setHorizontalAlignment(CENTER);
    }

    /** A round icon-only button (32 x 32 by default, the design's .icob). */
    public static DeckButton iconButton(String icon, String tooltip, Runnable action) {
        DeckButton b = new DeckButton("", Deck.Look.NORMAL, action).icon(icon);
        b.setToolTipText(tooltip);
        b.getAccessibleContext().setAccessibleName(tooltip);
        return b;
    }

    public DeckButton icon(String name) { this.iconName = name; repaint(); revalidate(); return this; }
    public DeckButton height(int h) { this.height = h; revalidate(); return this; }
    public DeckButton fontSize(float size) { this.fontSize = size; revalidate(); return this; }
    public DeckButton weight(int w) { this.weight = w; revalidate(); return this; }
    public DeckButton padX(int p) { this.padX = p; revalidate(); return this; }
    public DeckButton look(Deck.Look l) { this.look = l; repaint(); return this; }
    /** Keeps the width the layout gives it (e.g. a full-width button), instead of sizing to the text. */
    public DeckButton stretch() { this.fixedWidth = true; return this; }
    public DeckButton minWidth(int w) { this.minWidth = w; revalidate(); return this; }
    /** A small mono number after the text (filter counts: "Fabric 4"); null for none. */
    public DeckButton count(String c) { this.count = c; revalidate(); repaint(); return this; }
    private Font countFont() { return Deck.mono(400, 10.5f, 0); }
    public Deck.Look look() { return look; }

    @Override public Font getFont() { return Deck.sans(weight, fontSize); }

    private int iconSize() { return Math.round(Math.max(12, Math.min(16, fontSize + 1))); }

    @Override public Dimension getPreferredSize() {
        String t = getText();
        boolean iconOnly = t == null || t.isEmpty();
        if (iconOnly) return new Dimension(height, height);
        int w = Deck.textW(this, getFont(), t) + padX * 2;
        if (iconName != null) w += iconSize() + 7;
        if (count != null) w += Deck.textW(this, countFont(), count) + 5;
        if (minWidth != null) w = Math.max(w, minWidth);
        return new Dimension(w, height);
    }

    @Override public Dimension getMinimumSize() { return fixedWidth ? new Dimension(height, height) : getPreferredSize(); }
    @Override public Dimension getMaximumSize() { return fixedWidth ? new Dimension(Integer.MAX_VALUE, height) : getPreferredSize(); }

    @Override protected void paintComponent(Graphics graphics) {
        Graphics2D g = Deck.aa(graphics);
        int w = getWidth(), h = getHeight();
        float bh = Math.min(h, height), by = (h - bh) / 2f;
        // the shape squeezes on a click, the text and icon stay unscaled (scaled text is what makes letters blurry)
        Graphics2D shape = (Graphics2D) g.create();
        press.apply(shape, w, h);
        Deck.pill(shape, 0, by, w, bh, -1, look, hover, isEnabled());
        if (press.flash() > .02f) {
            shape.setColor(new Color(255, 255, 255, Math.round(70 * press.flash())));
            shape.fill(Deck.round(0, by, w, bh, bh / 2f));
        }
        shape.dispose();
        Color ink = Deck.ink(look);
        if (!isEnabled()) ink = Deck.muted();
        String t = getText();
        boolean iconOnly = t == null || t.isEmpty();
        int is = iconSize();
        if (iconOnly) {
            if (iconName != null) DeckIcons.paint(g, iconName, (w - is) / 2f, (h - is) / 2f, is, ink, 1.6f);
        } else {
            Font f = getFont();
            FontMetrics m = g.getFontMetrics(f);
            int cw = count == null ? 0 : g.getFontMetrics(countFont()).stringWidth(count) + 5;
            int tw = m.stringWidth(t), total = tw + (iconName != null ? is + 7 : 0) + cw;
            float x = Math.max(padX, (w - total) / 2f);
            if (iconName != null) {
                DeckIcons.paint(g, iconName, x, (h - is) / 2f, is, ink, look == Deck.Look.PRIMARY ? 2f : 1.6f);
                x += is + 7;
            }
            String shown = t;
            int room = (int) (w - x - padX / 2f) - cw;
            if (tw > room && room > 10) {
                while (shown.length() > 1 && m.stringWidth(shown + "…") > room) shown = shown.substring(0, shown.length() - 1);
                shown += "…";
            }
            Deck.centredText(g, shown, f, ink, x, 0, h);
            if (count != null) {
                Color ci = new Color(ink.getRed(), ink.getGreen(), ink.getBlue(), look == Deck.Look.ACTIVE ? 215 : 165);
                FontMetrics fm = g.getFontMetrics(f);
                g.setFont(countFont());
                g.setColor(ci);
                g.drawString(count, x + m.stringWidth(shown) + 5, (h - fm.getHeight()) / 2f + fm.getAscent());
            }
        }
        if (isFocusOwner() && isFocusPainted()) {
            g.setColor(Deck.c(0xB3C4B5FD));
            g.draw(Deck.round(.5f, by + .5f, w - 1, bh - 1, bh / 2f));
        }
        g.dispose();
    }
}
