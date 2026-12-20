package com.krovex.launcher.ui;

import java.awt.*;
import java.awt.geom.RoundRectangle2D;
import javax.swing.*;
import javax.swing.border.AbstractBorder;
import javax.swing.plaf.FontUIResource;

/**
 * Shared launcher style, now the Krovex purple glass look (see {@link Glass}). Same API as before (colours, card,
 * outline, button, install), so every page that used it follows the new look and the active theme. The colour fields
 * are refreshed by {@link #install()} whenever the theme changes.
 */
public final class LauncherStyle {
    /** Page background (solid, for components that must paint one; most pages are see-through over the backdrop). */
    public static Color BASE = Glass.c(Glass.BG);
    /** Raised surface (cards, tiles, fields that paint a solid colour). */
    public static Color SURFACE = Glass.c(0xFF1E0E48);
    /** Hairline borders. */
    public static Color EDGE = Glass.c(0x40FFFFFF);
    public static Color INK = Glass.c(0xFFFFFFFF);
    public static Color MUTED = Glass.c(Glass.SUB);
    /** The theme accent (focus rings, selected text, progress). */
    public static Color ACCENT = Glass.c(Glass.ACCENT_PALE);
    private LauncherStyle() {}

    public static void install() {
        BASE = Glass.c(Glass.BG);
        SURFACE = Glass.c(0xFF1E0E48);
        EDGE = Glass.c(0x40FFFFFF);
        INK = Glass.c(0xFFFFFFFF);
        MUTED = Glass.c(Glass.SUB);
        ACCENT = Glass.c(Glass.ACCENT_PALE);
        var defaults = UIManager.getDefaults();
        defaults.put("ComboBoxUI", LauncherComboBoxUI.class.getName());
        defaults.put(LauncherComboBoxUI.class.getName(), LauncherComboBoxUI.class);
        defaults.put("PopupMenu.border", new AbstractBorder() {
            @Override public void paintBorder(Component c, Graphics graphics, int x, int y, int w, int h) {
                Graphics2D g = Glass.aa(graphics);
                g.setColor(Glass.c(0x4DFFFFFF));
                g.drawRect(x, y, w - 1, h - 1);
                g.dispose();
            }
            @Override public Insets getBorderInsets(Component c) { return new Insets(6, 4, 6, 4); }
        });
        defaults.put("PopupMenu.background", Glass.c(0xFF1F0D4A));
        defaults.put("PopupMenuSeparatorUI", LauncherSeparatorUI.class.getName());
        defaults.put(LauncherSeparatorUI.class.getName(), LauncherSeparatorUI.class);
        defaults.put("MenuItemUI", LauncherMenuItemUI.class.getName());
        defaults.put(LauncherMenuItemUI.class.getName(), LauncherMenuItemUI.class);
        defaults.put("MenuItem.selectionBackground", Glass.c(0xFF4C2A9A));
        defaults.put("MenuItem.selectionForeground", INK);
        defaults.put("ScrollBarUI", PillScrollBarUI.class.getName());
        defaults.put(PillScrollBarUI.class.getName(), PillScrollBarUI.class);
        defaults.put("ScrollPaneUI", SmoothScrollPaneUI.class.getName());
        defaults.put(SmoothScrollPaneUI.class.getName(), SmoothScrollPaneUI.class);
        defaults.put("ScrollBar.width", 12);
        // a JTable gives a scroll pane without a border Metal's square "Table.scrollPaneBorder": that was the hard-edged
        // light frame inside the rounded content panel
        javax.swing.border.Border none = new javax.swing.plaf.BorderUIResource(BorderFactory.createEmptyBorder());
        defaults.put("Table.scrollPaneBorder", none);
        defaults.put("ScrollPane.border", none);
        defaults.put("ScrollBar.background", BASE);
        // the square focus marks of the plain Swing look: lists, tables and buttons show none (see deck.Focus)
        for (String kind : new String[] {"Table", "List"}) {
            defaults.put(kind + ".focusCellHighlightBorder", none);
            defaults.put(kind + ".focusSelectedCellHighlightBorder", none);
        }
        for (String kind : new String[] {"Button", "ToggleButton", "CheckBox", "RadioButton", "Slider"}) {
            defaults.put(kind + ".focus", new javax.swing.plaf.ColorUIResource(new Color(0, 0, 0, 0)));
        }
        FontUIResource body = new FontUIResource(Glass.body(false, 14));
        for (String kind : new String[]{"Panel", "Button", "ToggleButton", "TextField", "TextArea", "PasswordField", "Spinner",
                "FormattedTextField", "ComboBox", "Table", "TableHeader", "List", "Viewport", "ScrollPane", "MenuItem", "Menu",
                "PopupMenu", "OptionPane", "Label", "CheckBox", "RadioButton", "TabbedPane", "ToolTip", "ProgressBar", "Tree"}) {
            UIManager.put(kind + ".background", SURFACE);
            UIManager.put(kind + ".foreground", INK);
            UIManager.put(kind + ".font", body);
        }
        UIManager.put("Label.foreground", INK);
        UIManager.put("Panel.background", BASE);
        UIManager.put("Viewport.background", BASE);
        UIManager.put("ScrollPane.background", BASE);
        UIManager.put("OptionPane.background", Glass.c(0xFF1F0D4A));
        UIManager.put("OptionPane.messageForeground", INK);
        UIManager.put("OptionPane.messageFont", body);
        UIManager.put("OptionPane.buttonFont", new FontUIResource(Glass.body(true, 14)));
        UIManager.put("TextField.background", Glass.c(0xFF160832));
        UIManager.put("TextArea.background", Glass.c(0xFF160832));
        UIManager.put("PasswordField.background", Glass.c(0xFF160832));
        UIManager.put("FormattedTextField.background", Glass.c(0xFF160832));
        UIManager.put("TextField.caretForeground", INK);
        UIManager.put("TextArea.caretForeground", INK);
        UIManager.put("TextField.selectionBackground", Glass.c(0xFF6D28D9));
        UIManager.put("TextField.selectionForeground", INK);
        UIManager.put("TextArea.selectionBackground", Glass.c(0xFF6D28D9));
        UIManager.put("TextField.inactiveForeground", MUTED);
        UIManager.put("TextField.border", BorderFactory.createCompoundBorder(outline(12),
                BorderFactory.createEmptyBorder(7, 12, 7, 12)));
        UIManager.put("Table.selectionBackground", Glass.c(0xFF3B1E7A));
        UIManager.put("Table.selectionForeground", INK);
        UIManager.put("Table.gridColor", Glass.c(0x1FFFFFFF));
        UIManager.put("TableHeader.background", Glass.c(0xFF1A0B3D));
        UIManager.put("TableHeader.foreground", MUTED);
        UIManager.put("TableHeader.cellBorder", BorderFactory.createMatteBorder(0, 0, 1, 0, EDGE));
        UIManager.put("List.selectionBackground", Glass.c(0xFF3B1E7A));
        UIManager.put("List.selectionForeground", INK);
        UIManager.put("TabbedPane.selected", SURFACE);
        UIManager.put("TabbedPane.contentAreaColor", BASE);
        UIManager.put("TabbedPane.focus", EDGE);
        UIManager.put("TabbedPane.borderHightlightColor", EDGE);
        UIManager.put("TabbedPane.darkShadow", EDGE);
        UIManager.put("TabbedPane.shadow", EDGE);
        UIManager.put("TabbedPane.light", EDGE);
        UIManager.put("TabbedPane.highlight", EDGE);
        UIManager.put("ToggleButton.select", Glass.c(0xFF3B1E7A));
        UIManager.put("ToolTip.background", Glass.c(0xFF1A0B3D));
        UIManager.put("ToolTip.foreground", INK);
        UIManager.put("ToolTip.border", BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(Glass.c(0x59FFFFFF)),
                BorderFactory.createEmptyBorder(6, 10, 6, 10)));
        UIManager.put("ProgressBar.foreground", Glass.c(Glass.ACCENT_LIGHT));
        UIManager.put("ProgressBar.background", Glass.c(0xFF1A0B3D));
        UIManager.put("ProgressBar.selectionForeground", INK);
        UIManager.put("ProgressBar.selectionBackground", INK);
        UIManager.put("CheckBox.background", BASE);
        UIManager.put("RadioButton.background", BASE);
        UIManager.put("Separator.foreground", EDGE);
        UIManager.put("SplitPane.background", BASE);
    }

    /** A glass card (the design's .glass .card): translucent light glass, light border, inset top light. */
    public static JPanel card(LayoutManager layout, int padding) {
        JPanel panel = new JPanel(layout) {
            @Override protected void paintComponent(Graphics graphics) {
                Graphics2D g = Glass.aa(graphics);
                Glass.glass(g, 0, 0, getWidth(), getHeight(), Math.min(20, getHeight() / 2f), false, false);
                g.dispose();
            }
        };
        panel.setOpaque(false);
        panel.setBorder(BorderFactory.createEmptyBorder(padding, padding, padding, padding));
        return panel;
    }

    /** A dark glass panel (the designs' big panels: linear-gradient(160deg, rgba(40,18,90,.6), rgba(22,9,52,.7))). */
    public static JPanel panel(LayoutManager layout, int padding, int radius) {
        JPanel panel = new JPanel(layout) {
            @Override protected void paintComponent(Graphics graphics) {
                Graphics2D g = Glass.aa(graphics);
                Glass.glass(g, 0, 0, getWidth(), getHeight(), radius, true, false);
                g.dispose();
            }
        };
        panel.setOpaque(false);
        panel.setBorder(BorderFactory.createEmptyBorder(padding, padding, padding, padding));
        return panel;
    }

    /** A thin rounded glass border; the accent while typing in it, or while it is reached with the keyboard. */
    public static AbstractBorder outline(int radius) {
        return new AbstractBorder() {
            @Override public void paintBorder(Component component, Graphics graphics, int x, int y, int w, int h) {
                Graphics2D g = Glass.aa(graphics);
                g.setColor((component instanceof javax.swing.text.JTextComponent ? component.isFocusOwner()
                        : com.krovex.launcher.ui.deck.Focus.ring(component)) ? Glass.c(0xCCC4B5FD) : Glass.c(0x38FFFFFF));
                g.draw(new RoundRectangle2D.Float(x + .5f, y + .5f, w - 1, h - 1, radius, radius));
                g.dispose();
            }
        };
    }

    /**
     * A button: primary = the accent gradient with glow and gloss (.btn.pri), otherwise a glass button (.btn.glass).
     * Hover brightens with an eased fade; disabled is dimmed.
     */
    public static JButton button(String text, boolean primary, Runnable action) {
        JButton button = new JButton(text) {
            private float hover;
            private final Timer fade = new FrameTimer(event -> {
                float target = getModel().isRollover() && isEnabled() ? 1f : 0f;
                hover += (target - hover) * FrameTimer.ease(.055);
                if (Math.abs(target - hover) < .02f) { hover = target; ((Timer) event.getSource()).stop(); }
                repaint();
            });
            { getModel().addChangeListener(e -> { if (isShowing()) fade.start(); }); }
            @Override protected void paintComponent(Graphics graphics) {
                Graphics2D g = Glass.aa(graphics);
                int w = getWidth(), h = getHeight();
                float r = Math.min(14, h / 2f);
                float press = getModel().isPressed() ? .97f : 1f;
                if (press < 1f) com.krovex.launcher.ui.deck.Press.squeeze(g, w, h, press);
                if (primary) Glass.primary(g, 0, 0, w, h, r, hover, isEnabled());
                else {
                    Glass.glass(g, 0, 0, w, h, r, false, false);
                    Glass.hover(g, 0, 0, w, h, r, hover);
                }
                com.krovex.launcher.ui.deck.Focus.paint(this, g, 0, 0, w, h, r);
                g.dispose();
                setForeground(isEnabled() ? INK : MUTED);
                super.paintComponent(graphics);
            }
        };
        button.setContentAreaFilled(false);
        button.setFocusPainted(false);
        button.setRolloverEnabled(true);
        button.setOpaque(false);
        button.setForeground(INK);
        button.setFont(Glass.body(true, 14));
        button.setBorder(BorderFactory.createEmptyBorder(10, 18, 10, 18));
        button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        button.addActionListener(event -> action.run());
        return button;
    }

    /** A small label chip (.chip). */
    public static JLabel chip(String text) {
        JLabel label = new JLabel(text) {
            @Override protected void paintComponent(Graphics graphics) {
                Graphics2D g = Glass.aa(graphics);
                Glass.chip(g, 0, 0, getWidth(), getHeight());
                g.dispose();
                super.paintComponent(graphics);
            }
        };
        label.setFont(Glass.body(true, 11));
        label.setForeground(INK);
        label.setBorder(BorderFactory.createEmptyBorder(4, 9, 4, 9));
        return label;
    }

    /** A heading in the client's heading font (Unbounded). */
    public static JLabel heading(String text, float size) {
        JLabel label = new JLabel(text);
        label.setFont(Glass.head(false, size));
        label.setForeground(INK);
        return label;
    }

    /** Body text in the theme font. */
    public static JLabel text(String text, float size, boolean bold, Color colour) {
        JLabel label = new JLabel(text);
        label.setFont(Glass.body(bold, size));
        label.setForeground(colour);
        return label;
    }

    /** Makes every plain panel / viewport under {@code root} see-through, so the window backdrop shows behind pages. */
    public static void seeThrough(Component root) {
        if (root instanceof JPanel p && p.getClass() == JPanel.class) p.setOpaque(false);
        if (root instanceof JViewport v) v.setOpaque(false);
        if (root instanceof JScrollPane s) { s.setOpaque(false); s.getViewport().setOpaque(false); s.setBorder(BorderFactory.createEmptyBorder()); }
        if (root instanceof JLabel l && l.getForeground() != null && l.getForeground().equals(UIManager.getColor("Label.foreground"))) l.setForeground(INK);
        if (root instanceof Container c) for (Component child : c.getComponents()) seeThrough(child);
    }
}
