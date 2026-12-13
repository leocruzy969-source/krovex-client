package com.krovex.launcher.ui.screens;

import com.krovex.launcher.ui.Glass;
import com.krovex.launcher.ui.LauncherStyle;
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
            public int getIconWidth() { return trash ? 40 : 66; }
            public int getIconHeight() { return 40; }
            public void paintIcon(Component component, Graphics graphics, int x, int y) {
                Graphics2D g = Glass.aa(graphics);
                g.translate(x, y);
                double thumb = ((Number) ((JButton) component).getClientProperty("switch.position")).doubleValue();
                if (trash) {
                    // the design's red trash glyph
                    g.setColor(Glass.c(0xFFFF9BB0));
                    g.setStroke(new BasicStroke(1.8f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                    g.drawLine(11, 13, 29, 13);
                    g.drawLine(17, 10, 23, 10);
                    g.draw(new RoundRectangle2D.Float(13.5f, 15, 13, 14, 4, 4));
                    g.drawLine(18, 19, 18, 25);
                    g.drawLine(22, 19, 22, 25);
                } else {
                    // the design's .tk switch: 56x30 track, accent gradient + glow when on, white knob
                    float tx = 5, ty = 5, tw = 56, th = 30, p = (float) thumb;
                    if (p > .01f) {
                        Glass.shadow(g, tx, ty, tw, th, th / 2, 0, 9,
                                Glass.themed(0xF2C4B5FD) & 0x00FFFFFF | Math.round(110 * p) << 24);
                    }
                    RoundRectangle2D track = new RoundRectangle2D.Float(tx, ty, tw, th, th, th);
                    g.setColor(Glass.c(0x8C1A0B3D));
                    g.fill(track);
                    if (p > .01f) {
                        Composite old = g.getComposite();
                        g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, Math.min(1f, p)));
                        g.setPaint(new GradientPaint(tx, ty, Glass.c(0xFFC4B5FD), tx + tw, ty + th, Glass.c(0xFF7C3AED)));
                        g.fill(track);
                        g.setComposite(old);
                    }
                    g.setColor(Glass.c(0x59FFFFFF));
                    g.draw(new RoundRectangle2D.Float(tx + .5f, ty + .5f, tw - 1, th - 1, th - 1, th - 1));
                    float knob = 22, kx = tx + 4 + (tw - knob - 8) * p, ky = ty + 4;
                    g.setColor(Glass.c(0x800A021E));
                    g.fill(new Ellipse2D.Float(kx, ky + 1.5f, knob, knob));
                    g.setColor(Color.WHITE);
                    g.fill(new Ellipse2D.Float(kx, ky, knob, knob));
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
        button.setRolloverEnabled(false);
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
