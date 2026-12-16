package com.krovex.launcher.ui.screens;

import com.krovex.launcher.ui.Glass;
import com.krovex.launcher.ui.LauncherStyle;
import com.krovex.launcher.ui.deck.Deck;
import com.krovex.launcher.ui.deck.DeckIcons;
import java.awt.*;
import java.awt.geom.Ellipse2D;
import java.awt.geom.RoundRectangle2D;
import java.util.function.IntConsumer;
import javax.swing.*;
import javax.swing.table.TableCellEditor;
import javax.swing.table.TableCellRenderer;

final class ContentAction extends AbstractCellEditor implements TableCellRenderer, TableCellEditor {
    private record Transition(String name, long started, boolean enabled) {}
    private static final String TRANSITION = "krovex.contentTransition";
    private static final long DURATION = 160_000_000L;
    private final boolean trash;
    private JButton rendererButton;

    static void animate(JTable table, String name, boolean enabled) {
        var transition = new Transition(name, System.nanoTime(), enabled);
        table.putClientProperty(TRANSITION, transition);
        Timer timer = new com.krovex.launcher.ui.FrameTimer(null);
        timer.addActionListener(event -> {
            if (table.getClientProperty(TRANSITION) != transition) {
                timer.stop();
                return;
            }
            if (System.nanoTime() - transition.started() >= DURATION) {
                table.putClientProperty(TRANSITION, null);
                timer.stop();
            }
            table.repaint();
        });
        timer.start();
    }
    private final IntConsumer action;

    ContentAction(boolean trash, IntConsumer action) {
        this.trash = trash;
        this.action = action;
    }

    private JButton button(JTable table, Object value, boolean selected, int row) {
        boolean enabled = Boolean.TRUE.equals(value);
        double position = enabled ? 1 : 0;
        if (!trash && table.getClientProperty(TRANSITION) instanceof Transition transition
                && transition.enabled() == enabled && transition.name().equals(table.getValueAt(row, 0))) {
            double progress = Math.min(1, (double) (System.nanoTime() - transition.started()) / DURATION);
            double ease = progress * progress * (3 - 2 * progress);
            position = enabled ? ease : 1 - ease;
        }
        if (rendererButton == null) rendererButton = makeButton(table, enabled, position);
        rendererButton.putClientProperty("switch.position", position);
        return rendererButton;
    }

    private JButton makeButton(JTable table, boolean enabled, double position) {
        JButton button = new JButton(new Icon() {
            public int getIconWidth() { return trash ? 30 : 50; }
            public int getIconHeight() { return 40; }
            public void paintIcon(Component component, Graphics graphics, int x, int y) {
                Graphics2D g = Deck.aa(graphics);
                g.translate(x, y);
                double thumb = ((Number) ((JButton) component).getClientProperty("switch.position")).doubleValue();
                boolean hot = component instanceof JButton b && b.getModel().isRollover();
                if (trash) {
                    // the deck's muted trash; light red while hovered
                    if (hot) {
                        g.setColor(new Color(255, 255, 255, 16));
                        g.fill(Deck.round(1, 6, 28, 28, 8));
                    }
                    DeckIcons.paint(g, "trash", 7, 12, 16, hot ? Deck.danger() : Deck.muted(), 1.6f);
                } else {
                    // the deck switch (.sw): 44x24 track, violet gradient when on, white knob
                    float w = 44, h = 24, tx = 3, ty = 8, p = (float) thumb;
                    g.setColor(Deck.c(0xFF1C1A2C));
                    g.fill(Deck.round(tx, ty, w, h, h / 2));
                    if (p > .01f) {
                        Composite old = g.getComposite();
                        g.setComposite(AlphaComposite.SrcOver.derive(Math.min(1f, p)));
                        g.setPaint(new GradientPaint(0, ty, Deck.c(Deck.L2), 0, ty + h, Deck.c(Deck.ACC)));
                        g.fill(Deck.round(tx, ty, w, h, h / 2));
                        g.setComposite(old);
                    }
                    g.setColor(p > .5f ? new Color(255, 255, 255, 64) : Deck.line2());
                    g.draw(Deck.round(tx + .5f, ty + .5f, w - 1, h - 1, h / 2 - .5f));
                    float kx = tx + 3 + 20 * p;
                    g.setColor(p > .5f ? Color.WHITE : Deck.c(0xFFC9BCF2));
                    g.fill(new Ellipse2D.Float(kx, ty + 4, 16, 16));
                }
                g.dispose();
            }
        });
        button.putClientProperty("switch.position", position);
        String label = trash ? "Delete content" : enabled ? "Disable content" : "Enable content";
        button.getAccessibleContext().setAccessibleName(label);
        button.setToolTipText(label);
        button.setUI(new javax.swing.plaf.basic.BasicButtonUI());
        button.setBorder(BorderFactory.createEmptyBorder());
        button.setOpaque(false);
        button.setContentAreaFilled(false);
        button.setFocusPainted(false);
        button.setRolloverEnabled(trash);
        button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        return button;
    }

    @Override public Component getTableCellRendererComponent(JTable table, Object value, boolean selected,
                                                             boolean focused, int row, int column) {
        return button(table, value, selected, row);
    }

    @Override public Component getTableCellEditorComponent(JTable table, Object value, boolean selected,
                                                           int row, int column) {
        int modelRow = table.convertRowIndexToModel(row);
        boolean enabled = Boolean.TRUE.equals(value);
        JButton control = makeButton(table, enabled, enabled ? 1 : 0);
        control.addFocusListener(new java.awt.event.FocusAdapter() {
            @Override public void focusGained(java.awt.event.FocusEvent event) {
                if (table.getClientProperty("content.keyboardFocus") == Boolean.TRUE) {
                    control.setBorder(LauncherStyle.outline(8));
                }
            }

            @Override public void focusLost(java.awt.event.FocusEvent event) {
                control.setBorder(BorderFactory.createEmptyBorder());
            }
        });
        control.addActionListener(event -> {
            // Shift held on the click (or key) that pressed this button: the trash action skips its "are you sure" popup
            boolean shift = (event.getModifiers() & java.awt.event.ActionEvent.SHIFT_MASK) != 0
                    || java.awt.EventQueue.getCurrentEvent() instanceof java.awt.event.InputEvent input && input.isShiftDown();
            shiftClick = shift;
            cancelCellEditing();
            try { action.accept(modelRow); } finally { shiftClick = false; }
        });
        return control;
    }

    /** True only while a button's action runs after a Shift-click (read by the trash action). */
    private static boolean shiftClick;
    static boolean shiftClick() { return shiftClick; }

    @Override public Object getCellEditorValue() { return null; }
}
