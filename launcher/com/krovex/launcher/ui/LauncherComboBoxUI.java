package com.krovex.launcher.ui;

import com.krovex.launcher.model.MinecraftVersion;
import java.awt.*;
import javax.swing.*;
import javax.swing.plaf.ComponentUI;
import javax.swing.plaf.basic.BasicComboBoxUI;
import javax.swing.plaf.basic.BasicComboPopup;
import javax.swing.plaf.basic.ComboPopup;

public final class LauncherComboBoxUI extends BasicComboBoxUI {
    // the deck drop-down: a pill-ish dark field like the search boxes; the list opens as a bubbly glass card (same as
    // DeckMenu) with pill rows, a violet highlight and a tick on the chosen one, and it leans toward the mouse
    private static final int M = com.krovex.launcher.ui.deck.DeckMenu.M, PAD = 6, RADIUS = 20;

    public static ComponentUI createUI(JComponent component) { return new LauncherComboBoxUI(); }

    @Override public void installUI(JComponent component) {
        super.installUI(component);
        comboBox.setOpaque(false);
        comboBox.setBorder(BorderFactory.createEmptyBorder(3, 3, 3, 3));
        comboBox.setRenderer(new Row());
    }

    /** One list row (and the value shown in the field, index -1). */
    private final class Row extends DefaultListCellRenderer {
        private boolean pill, current, hot;

        @Override public Component getListCellRendererComponent(JList<?> list, Object value, int index,
                                                                 boolean selected, boolean focused) {
            String text = value instanceof MinecraftVersion version ? version.id() : java.util.Objects.toString(value, "");
            super.getListCellRendererComponent(list, text, index, false, false);
            pill = index >= 0;
            current = pill && index == comboBox.getSelectedIndex();
            hot = pill && selected;
            putClientProperty("html.disable", true);
            setOpaque(false);
            setForeground(Color.WHITE);
            setFont(com.krovex.launcher.ui.deck.Deck.sans(current ? 600 : 500, 13.5f));
            setBorder(BorderFactory.createEmptyBorder(pill ? 9 : 5, pill ? 18 : 12, pill ? 9 : 5, pill ? 16 : 8));
            setIconTextGap(10);
            setIcon(current ? checkIcon() : null);
            setHorizontalTextPosition(SwingConstants.LEFT);
            return this;
        }

        @Override protected void paintComponent(Graphics graphics) {
            if (pill && (current || hot)) {
                Graphics2D g = com.krovex.launcher.ui.deck.Deck.aa(graphics);
                float w = getWidth() - 2, h = getHeight() - 2;
                g.setColor(com.krovex.launcher.ui.deck.Deck.c(hot ? 0x59A78BFA : 0x33A78BFA));
                g.fill(com.krovex.launcher.ui.deck.Deck.round(1, 1, w, h, h / 2f));
                if (hot) {
                    g.setColor(com.krovex.launcher.ui.deck.Deck.c(0x8CC4B5FD));
                    g.draw(com.krovex.launcher.ui.deck.Deck.round(1.5f, 1.5f, w - 1, h - 1, h / 2f - .5f));
                }
                g.dispose();
            }
            super.paintComponent(graphics);
        }
    }

    @Override protected ComboPopup createPopup() { return new Popup(comboBox); }

    /** The glass card the list opens in: rounded, shadowed, popping in, tilting. */
    private static final class Popup extends BasicComboPopup {
        private final com.krovex.launcher.ui.deck.Tilt tilt = new com.krovex.launcher.ui.deck.Tilt(this).shape(M);
        private long shownAt;
        private final Timer pop = new FrameTimer(e -> {
            repaint();
            if (progress() >= 1) ((Timer) e.getSource()).stop();
        });

        Popup(JComboBox<Object> box) {
            super(box);
            setOpaque(false);
            setBorder(BorderFactory.createEmptyBorder(M + PAD, M + PAD, M + PAD, M + PAD));
            setLightWeightPopupEnabled(true);
            scroller.setOpaque(false);
            scroller.setBorder(BorderFactory.createEmptyBorder());
            scroller.getViewport().setOpaque(false);
            list.setOpaque(false);
            list.setBackground(new Color(0, 0, 0, 0));
            tilt.install();
        }

        private float progress() { return (float) Math.min(1, (System.nanoTime() - shownAt) / 1e9 / .2); }

        @Override public void show() {
            shownAt = System.nanoTime();
            super.show();
            pop.start();
        }

        /** The scroll area is as wide as the field; the card (and its shadow room) wraps it. */
        @Override protected Rectangle computePopupBounds(int px, int py, int pw, int ph) {
            return super.computePopupBounds(px - M - PAD, py - M + 6, pw + 2 * (M + PAD), ph);
        }

        @Override public void paint(Graphics graphics) {
            float t = progress();
            if (t >= 1) { tilt.render(graphics, RADIUS, super::paint); return; }
            Graphics2D g = (Graphics2D) graphics.create();
            float u = t - 1, s = .9f + .1f * (1 + 2.9f * u * u * u + 1.9f * u * u);
            g.translate(getWidth() / 2f, M + 4f);
            g.scale(s, s);
            g.translate(-getWidth() / 2f, -(M + 4f));
            g.setComposite(AlphaComposite.SrcOver.derive(Math.min(1f, t * 2.2f)));
            tilt.render(g, RADIUS, super::paint);
            g.dispose();
        }

        @Override protected void paintComponent(Graphics graphics) {
            Graphics2D g = com.krovex.launcher.ui.deck.Deck.aa(graphics);
            com.krovex.launcher.ui.deck.Deck.card(g, M, M, getWidth() - 2 * M, getHeight() - 2 * M, RADIUS, false);
            g.dispose();
        }
    }

    @Override protected JButton createArrowButton() {
        JButton arrow = new JButton(chevron());
        arrow.setContentAreaFilled(false);
        arrow.setOpaque(false);
        arrow.setFocusPainted(false);
        arrow.setBorder(BorderFactory.createEmptyBorder(0, 5, 0, 10));
        arrow.setFocusable(false);
        return arrow;
    }

    @Override public void paint(Graphics graphics, JComponent component) {
        Graphics2D g = Glass.aa(graphics);
        float w = component.getWidth(), h = component.getHeight(), r = Math.min(14f, h / 2f);
        boolean on = comboBox.isPopupVisible() || com.krovex.launcher.ui.deck.Focus.ring(comboBox);
        g.setColor(com.krovex.launcher.ui.deck.Deck.c(com.krovex.launcher.ui.deck.Deck.INPUT));
        g.fill(com.krovex.launcher.ui.deck.Deck.round(0, 0, w, h, r));
        g.setColor(on ? com.krovex.launcher.ui.deck.Deck.c(0xCCC4B5FD) : com.krovex.launcher.ui.deck.Deck.line2());
        g.draw(com.krovex.launcher.ui.deck.Deck.round(.5f, .5f, w - 1, h - 1, r - .5f));
        g.dispose();
        super.paint(graphics, component);
    }

    @Override public void paintCurrentValueBackground(Graphics g, Rectangle bounds, boolean focused) {}

    private static Icon checkIcon() { return lineIcon(true); }
    public static Icon chevron() { return lineIcon(false); }
    private static Icon lineIcon(boolean check) {
        return new Icon() {
            public int getIconWidth() { return 15; }
            public int getIconHeight() { return 13; }
            public void paintIcon(Component component, Graphics graphics, int x, int y) {
                Graphics2D g = (Graphics2D) graphics.create();
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g.setColor(check ? Glass.c(Glass.ACCENT_PALE) : Glass.sub());
                g.setStroke(new BasicStroke(2, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                if (check) g.drawPolyline(new int[]{x + 1, x + 5, x + 13}, new int[]{y + 6, y + 10, y + 2}, 3);
                else g.drawPolyline(new int[]{x + 1, x + 7, x + 13}, new int[]{y + 4, y + 10, y + 4}, 3);
                g.dispose();
            }
        };
    }
}
