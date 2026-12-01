package com.krovex.launcher.ui.screens;

import com.krovex.launcher.model.Installation;
import com.krovex.launcher.model.InstallationStore;
import com.krovex.launcher.model.MinecraftVersion;
import com.krovex.launcher.network.LoaderCatalog;
import com.krovex.launcher.network.VersionCatalogService;
import com.krovex.launcher.ui.Glass;
import com.krovex.launcher.ui.LauncherStyle;
import com.krovex.launcher.ui.components.InstanceLogo;
import com.krovex.theme.KrovexTheme;
import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Frame;
import java.awt.GradientPaint;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GraphicsDevice;
import java.awt.Rectangle;
import java.awt.Shape;
import java.awt.geom.RoundRectangle2D;
import java.util.List;
import java.util.function.Consumer;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.ButtonGroup;
import javax.swing.Icon;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.JToggleButton;
import javax.swing.ListCellRenderer;
import javax.swing.Scrollable;
import javax.swing.SwingWorker;

public final class CreateInstanceDialog
extends JDialog {
    private final KrovexTheme theme;
    private final InstallationStore installationStore;
    private final VersionCatalogService versionCatalog;
    private final LoaderCatalog loaderCatalog;
    private final Consumer<Installation> onCreated;
    private Consumer<Installation> defaults = installation -> {};
    private boolean importing;
    private JLabel dialogTitle;
    private JPanel importCard;
    private JPanel cardPanel;
    private CardLayout cardLayout;
    private String selectedLogoId = InstanceLogo.BUILTIN_LOGO_IDS[0];
    private JTextField nameField;
    private JLabel previewName;
    private JLabel previewMetadata;
    private JPanel previewArt;
    /** The instance's own colours (user data, never themed). */
    private final Color[] swatchColors = {Glass.raw(0xFF911EDE), Glass.raw(0xFF2288F4),
            Glass.raw(0xFFFF3F43), Glass.raw(0xFF10C553), Glass.raw(0xFFFFAE00), Glass.raw(0xFF7E8596)};
    private Installation.Loader selectedLoader = Installation.Loader.FABRIC;
    private JComboBox<MinecraftVersion> versionCombo;
    private JCheckBox showSnapshots;
    private JCheckBox showHistorical;
    private JTextArea compatibilityLabel;
    private JLabel clientSupportWarning;
    private JButton createButton;
    private boolean acknowledgedClientWarning;
    private List<MinecraftVersion> allVersions = List.of();

    public CreateInstanceDialog(Frame owner, KrovexTheme theme, InstallationStore installationStore, VersionCatalogService versionCatalog, LoaderCatalog loaderCatalog, Consumer<Installation> onCreated) {
        super(owner, "Create instance", true);
        this.setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setUndecorated(true);
        glassRoot(this, 32);
        getRootPane().registerKeyboardAction(event -> closeWhenIdle(),
                javax.swing.KeyStroke.getKeyStroke(java.awt.event.KeyEvent.VK_ESCAPE, 0),
                JComponent.WHEN_IN_FOCUSED_WINDOW);
        this.theme = theme;
        this.installationStore = installationStore;
        this.versionCatalog = versionCatalog;
        this.loaderCatalog = loaderCatalog;
        this.onCreated = onCreated;
        this.setLayout(new BorderLayout());
        com.krovex.launcher.ui.MockupChrome.dimOwner(this);
        this.setSize(600, 360);
        this.setLocationRelativeTo(owner);
        this.cardLayout = new CardLayout();
        this.cardPanel = new JPanel(this.cardLayout);
        this.cardPanel.setOpaque(false);
        this.cardPanel.add((Component)this.choicePanel(), "choice");
        this.cardPanel.add((Component)this.customInstancePanel(), "custom");
        this.add((Component)this.cardPanel, "Center");
        JPanel heading = new JPanel(new BorderLayout(14, 0));
        heading.setOpaque(false);
        heading.setBorder(BorderFactory.createEmptyBorder(24, 24, 14, 24));
        JLabel title = dialogTitle = new JLabel("Create instance");
        title.setFont(Glass.head(false, 24));
        title.setForeground(LauncherStyle.INK);
        title.setIcon(com.krovex.launcher.ui.MockupChrome.icon("brand", 34));
        title.setIconTextGap(14);
        heading.add(title, BorderLayout.CENTER);
        JPanel closeHolder = new JPanel(new java.awt.GridBagLayout());
        closeHolder.setOpaque(false);
        closeHolder.add(closeButton(this::closeWhenIdle, "Close create instance"));
        heading.add(closeHolder, BorderLayout.EAST);
        add(heading, BorderLayout.NORTH);
    }

    public void setDefaults(Consumer<Installation> defaults) { this.defaults = defaults; }

    private void showStep(String card, int height) {
        cardLayout.show(cardPanel, card);
        dialogTitle.setText(card.startsWith("import") ? "Import modpack" : "Create instance");
        var screen = getOwner().getGraphicsConfiguration().getBounds();
        setSize(Math.min(card.equals("custom") ? 1158 : card.equals("importPreview") ? 860 : 600, screen.width - 50),
                Math.min(height, screen.height - 60));
        setLocationRelativeTo(getOwner());
    }

    // ------------------------------------------------------------------ shared glass pieces (also used by the import panel and sign-in dialog)

    /**
     * Turns an undecorated dialog into the design's dark glass panel: a rounded, see-through window (when the system
     * supports it) whose content pane paints the window backdrop under the dark glass face.
     */
    static JPanel glassRoot(JDialog dialog, int radius) {
        boolean translucent = false;
        try {
            GraphicsDevice device = dialog.getGraphicsConfiguration() != null ? dialog.getGraphicsConfiguration().getDevice()
                    : java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment().getDefaultScreenDevice();
            if (device.isWindowTranslucencySupported(GraphicsDevice.WindowTranslucency.PERPIXEL_TRANSLUCENT)) {
                dialog.setBackground(Glass.raw(0x00000000));
                translucent = true;
            }
        } catch (RuntimeException ignored) { }
        boolean round = translucent;
        JPanel root = new JPanel(new BorderLayout()) {
            @Override protected void paintComponent(Graphics graphics) {
                Graphics2D g = Glass.aa(graphics);
                int w = getWidth(), h = getHeight();
                float r = round ? radius : 0;
                Shape shape = new RoundRectangle2D.Float(0, 0, w, h, r * 2, r * 2);
                Shape old = g.getClip();
                g.clip(shape);
                Glass.backdrop(g, w, h);
                g.setPaint(new GradientPaint(0, 0, Glass.c(0x8C28125A), w * .35f, h, Glass.c(0xA6160934)));
                g.fill(shape);
                g.setClip(old);
                Glass.glass(g, 0, 0, w, h, r, true, false);
                g.dispose();
            }
        };
        root.setOpaque(false);
        dialog.getRootPane().setOpaque(false);
        dialog.setContentPane(root);
        return root;
    }

    /** The design's 38px glass close button with the ✕ glyph. */
    static JButton closeButton(Runnable action, String accessibleName) {
        JButton close = LauncherStyle.button("✕", false, action);
        close.setFont(Glass.body(true, 14));
        close.setBorder(BorderFactory.createEmptyBorder());
        close.setPreferredSize(new Dimension(38, 38));
        close.setToolTipText("Close");
        close.getAccessibleContext().setAccessibleName(accessibleName);
        return close;
    }

    /** Read-only text that wraps to the width it is given (status lines, hints, warnings). */
    static JTextArea wrapText(String text, float size, boolean bold, Color colour) {
        JTextArea area = new JTextArea(text);
        area.setEditable(false);
        area.setFocusable(false);
        area.setOpaque(false);
        area.setLineWrap(true);
        area.setWrapStyleWord(true);
        area.setBorder(BorderFactory.createEmptyBorder());
        area.setFont(Glass.body(bold, size));
        area.setForeground(colour);
        area.setAlignmentX(LEFT_ALIGNMENT);
        return area;
    }

    /** A plain vertical panel that follows the scroll viewport's width, so its text wraps instead of scrolling sideways. */
    static JPanel widthTrackingPanel() {
        final class Tracking extends JPanel implements Scrollable {
            public Dimension getPreferredScrollableViewportSize() { return getPreferredSize(); }
            public int getScrollableUnitIncrement(Rectangle visible, int orientation, int direction) { return 16; }
            public int getScrollableBlockIncrement(Rectangle visible, int orientation, int direction) {
                return Math.max(16, visible.height - 32);
            }
            public boolean getScrollableTracksViewportWidth() { return true; }
            public boolean getScrollableTracksViewportHeight() { return false; }
        }
        JPanel panel = new Tracking();
        panel.setOpaque(false);
        panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS));
        return panel;
    }

    // ------------------------------------------------------------------ step 1: choose how to create

    private JPanel choicePanel() {
        JPanel outer = new JPanel();
        outer.setOpaque(false);
        outer.setLayout(new BoxLayout(outer, 1));
        outer.setBorder(BorderFactory.createEmptyBorder(0, 18, 18, 18));
        JLabel intro = typography("Choose how to create your Minecraft instance.", 13, false, Glass.c(Glass.SUB));
        intro.setBorder(BorderFactory.createEmptyBorder(0, 6, 0, 6));
        outer.add(intro);
        outer.add(Box.createVerticalStrut(8));
        outer.add(choiceRow("Custom setup", "Choose a Minecraft version, loader, and instance icon.",
                () -> showStep("custom", 810)));
        outer.add(Box.createVerticalStrut(2));
        outer.add(choiceRow("Import a modpack", "Open a .mrpack or .krovexpack archive.",
                this::handleImportModpackClicked));
        outer.add(Box.createVerticalGlue());
        return outer;
    }

    private JPanel choiceRow(String title, String subtitle, Runnable onClick) {
        boolean primary = title.equals("Custom setup");
        boolean[] hover = {false};
        final int inset = 6;
        JPanel row = new JPanel(new BorderLayout(16, 0)) {
            @Override protected void paintComponent(Graphics graphics) {
                Graphics2D g = Glass.aa(graphics);
                float x = inset, y = inset, w = getWidth() - 2 * inset, h = getHeight() - 2 * inset;
                if (primary) Glass.shadow(g, x, y, w, h, 22, 0, 26, 0x73A78BFA);
                Glass.glass(g, x, y, w, h, 22, false, false);
                if (primary) {
                    g.setColor(Glass.c(0xB3C4B5FD));
                    g.draw(new RoundRectangle2D.Float(x + .5f, y + .5f, w - 1, h - 1, 43, 43));
                }
                Glass.hover(g, x, y, w, h, 22, hover[0] ? 1f : 0f);
                g.dispose();
            }
        };
        row.setOpaque(false);
        row.setBorder(BorderFactory.createEmptyBorder(16 + inset, 16 + inset, 16 + inset, 20 + inset));
        row.setAlignmentX(LEFT_ALIGNMENT);
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 62 + 32 + 2 * inset));
        // icon tile: the accent gradient for a fresh setup, a dark chip for an import
        JLabel symbol = new JLabel() {
            @Override protected void paintComponent(Graphics graphics) {
                Graphics2D g = Glass.aa(graphics);
                int w = getWidth(), h = getHeight();
                if (primary) {
                    g.setPaint(new GradientPaint(0, 0, Glass.c(0xFFA78BFA), w * .55f, h, Glass.c(0xFF7C3AED)));
                    g.fill(new RoundRectangle2D.Float(0, 0, w, h, 36, 36));
                    Glass.gloss(g, 0, 0, w, h, 18);
                    g.setColor(Glass.c(0x66FFFFFF));
                } else {
                    g.setColor(Glass.c(0xB31A0B3D));
                    g.fill(new RoundRectangle2D.Float(0, 0, w, h, 36, 36));
                    g.setColor(Glass.c(0x40FFFFFF));
                }
                g.draw(new RoundRectangle2D.Float(.5f, .5f, w - 1, h - 1, 35, 35));
                g.setStroke(new BasicStroke(2.4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g.setColor(Glass.c(Glass.INK));
                int cx = w / 2, cy = h / 2;
                if (primary) {
                    g.drawRoundRect(cx - 10, cy - 10, 20, 20, 7, 7);
                    g.drawLine(cx, cy - 5, cx, cy + 5);
                    g.drawLine(cx - 5, cy, cx + 5, cy);
                } else {
                    g.drawLine(cx, cy - 10, cx, cy + 6);
                    g.drawPolyline(new int[] {cx - 6, cx, cx + 6}, new int[] {cy, cy + 6, cy}, 3);
                    g.drawLine(cx - 10, cy + 11, cx + 10, cy + 11);
                }
                g.dispose();
            }
        };
        symbol.setPreferredSize(new Dimension(62, 62));
        JPanel tile = new JPanel(new java.awt.GridBagLayout());
        tile.setOpaque(false);
        tile.add(symbol);
        row.add(tile, BorderLayout.WEST);
        JPanel words = new JPanel(new java.awt.GridLayout(0, 1, 0, 3));
        words.setOpaque(false);
        JButton button = new JButton(title);
        button.setHorizontalAlignment(javax.swing.SwingConstants.LEFT);
        button.setContentAreaFilled(false);
        button.setBorderPainted(false);
        button.setFocusPainted(false);
        button.setOpaque(false);
        button.setForeground(LauncherStyle.INK);
        button.setMargin(new java.awt.Insets(0, 0, 0, 0));
        button.setBorder(BorderFactory.createEmptyBorder());
        button.setFont(Glass.body(true, 18));
        button.addActionListener(event -> onClick.run());
        button.addFocusListener(new java.awt.event.FocusAdapter() {
            @Override public void focusGained(java.awt.event.FocusEvent event) { hover[0] = true; row.repaint(); }
            @Override public void focusLost(java.awt.event.FocusEvent event) { hover[0] = false; row.repaint(); }
        });
        words.add(button);
        JLabel detail = typography(subtitle, 13, false, Glass.c(Glass.SUB));
        detail.setToolTipText(subtitle);
        words.add(detail);
        JPanel centred = new JPanel(new java.awt.GridBagLayout());
        centred.setOpaque(false);
        java.awt.GridBagConstraints fill = new java.awt.GridBagConstraints();
        fill.weightx = 1; fill.fill = java.awt.GridBagConstraints.HORIZONTAL;
        centred.add(words, fill);
        row.add(centred, BorderLayout.CENTER);
        JLabel arrow = typography("›", 22, false, LauncherStyle.INK);
        row.add(arrow, BorderLayout.EAST);
        var activate = new java.awt.event.MouseAdapter() {
            @Override public void mouseClicked(java.awt.event.MouseEvent event) {
                if (javax.swing.SwingUtilities.isLeftMouseButton(event)) onClick.run();
            }
            @Override public void mouseEntered(java.awt.event.MouseEvent event) { hover[0] = true; row.repaint(); }
            @Override public void mouseExited(java.awt.event.MouseEvent event) {
                java.awt.Point p = javax.swing.SwingUtilities.convertPoint(event.getComponent(), event.getPoint(), row);
                hover[0] = row.contains(p);
                row.repaint();
            }
        };
        for (Component part : new Component[]{row, symbol, tile, words, centred, detail, arrow, button}) part.addMouseListener(activate);
        row.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        return row;
    }

    // ------------------------------------------------------------------ import: drop zone

    private void handleImportModpackClicked() {
        boolean[] dragOver = {false};
        JPanel target = new JPanel(new BorderLayout(0, 14));
        target.setOpaque(false);
        target.setBorder(BorderFactory.createEmptyBorder(0, 24, 24, 24));
        JPanel zone = new JPanel(new BorderLayout(0, 10)) {
            @Override protected void paintComponent(Graphics graphics) {
                Graphics2D g = Glass.aa(graphics);
                int w = getWidth(), h = getHeight();
                g.setColor(Glass.c(dragOver[0] ? 0x8C2A1260 : 0x8C0A031C));
                g.fill(new RoundRectangle2D.Float(0, 0, w, h, 44, 44));
                g.setColor(Glass.c(dragOver[0] ? 0xE6C4B5FD : 0x59FFFFFF));
                g.setStroke(new BasicStroke(1.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND, 10, new float[] {7, 6}, 0));
                g.draw(new RoundRectangle2D.Float(1, 1, w - 2, h - 2, 42, 42));
                g.dispose();
            }
        };
        zone.setOpaque(false);
        zone.setBorder(BorderFactory.createEmptyBorder(18, 20, 18, 20));
        JLabel symbol = new JLabel(com.krovex.launcher.ui.MockupChrome.icon("download", 30));
        symbol.setHorizontalAlignment(JLabel.CENTER);
        zone.add(symbol, BorderLayout.NORTH);
        JLabel hint = new JLabel() {
            @Override public void setText(String text) {
                super.setText(text == null ? null : "<html><div style='text-align:center'>" + text.replace("&", "&amp;")
                        .replace("<", "&lt;").replace(">", "&gt;") + "</div></html>");
            }
        };
        hint.setText("Drag one .mrpack or .krovexpack from File Explorer into this window.");
        hint.setFont(Glass.body(true, 14));
        hint.setForeground(Glass.c(Glass.TEXT));
        hint.setHorizontalAlignment(JLabel.CENTER);
        hint.setVerticalAlignment(JLabel.TOP);
        zone.add(hint, BorderLayout.CENTER);
        target.add(zone, BorderLayout.CENTER);
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 0));
        buttons.setOpaque(false);
        buttons.add(LauncherStyle.button("Back", false, () -> showStep("choice", 360)));
        buttons.add(LauncherStyle.button("Open File Explorer", true, () -> ExplorerFiles.open(hint::setText)));
        target.add(buttons, BorderLayout.SOUTH);
        var drop = ExplorerFiles.drop(files -> {
            if (files.size() != 1 || !files.getFirst().isFile()
                    || !files.getFirst().getName().toLowerCase(java.util.Locale.ROOT).matches(".*\\.(mrpack|krovexpack)")) {
                hint.setText("Drop one .mrpack or .krovexpack file.");
                return;
            }
            setImportCard(new ImportModpackPanel(files.getFirst().toPath(), installationStore,
                    () -> showStep("choice", 360), created -> {
                        onCreated.accept(created);
                        dispose();
                    }, busy -> importing = busy), "importPreview", 690);
        });
        target.setTransferHandler(drop);
        hint.setTransferHandler(drop);
        zone.setTransferHandler(drop);
        try {
            java.awt.dnd.DropTargetListener highlight = new java.awt.dnd.DropTargetAdapter() {
                @Override public void dragEnter(java.awt.dnd.DropTargetDragEvent event) { dragOver[0] = true; zone.repaint(); }
                @Override public void dragExit(java.awt.dnd.DropTargetEvent event) { dragOver[0] = false; zone.repaint(); }
                @Override public void drop(java.awt.dnd.DropTargetDropEvent event) { dragOver[0] = false; zone.repaint(); }
            };
            for (JComponent part : new JComponent[] {target, zone, hint}) {
                if (part.getDropTarget() != null) part.getDropTarget().addDropTargetListener(highlight);
            }
        } catch (java.util.TooManyListenersException ignored) { }
        setImportCard(target, "importFiles", 340);
        ExplorerFiles.open(hint::setText);
    }

    private void setImportCard(JPanel panel, String key, int height) {
        if (importCard != null) cardPanel.remove(importCard);
        importCard = panel;
        cardPanel.add(panel, key);
        showStep(key, height);
    }

    private void closeWhenIdle() {
        if (!importing) dispose();
    }

    // ------------------------------------------------------------------ step 2: custom setup

    private JPanel customInstancePanel() {
        JPanel panel = widthTrackingPanel();
        panel.setBorder(BorderFactory.createEmptyBorder(4, 24, 16, 24));
        panel.add(sectionLabel("Name (optional)"));
        nameField = new JTextField() {
            @Override protected void paintComponent(Graphics graphics) {
                Graphics2D g = Glass.aa(graphics);
                Glass.input(g, 0, 0, getWidth(), getHeight(), 12, isFocusOwner());
                g.dispose();
                super.paintComponent(graphics);
                if (!getText().isEmpty()) return;
                Graphics2D t = Glass.aa(graphics);
                t.setFont(getFont());
                t.setColor(Glass.c(Glass.MUTED));
                var metrics = t.getFontMetrics();
                String hint = defaultName();
                int room = getWidth() - getInsets().left - getInsets().right;
                if (metrics.stringWidth(hint) > room) {
                    while (hint.length() > 1 && metrics.stringWidth(hint + "…") > room) hint = hint.substring(0, hint.length() - 1);
                    hint = hint + "…";
                }
                t.drawString(hint, getInsets().left, (getHeight() - metrics.getHeight()) / 2 + metrics.getAscent());
                t.dispose();
            }
        };
        nameField.setOpaque(false);
        nameField.setFont(Glass.body(false, 14));
        nameField.setForeground(LauncherStyle.INK);
        nameField.setCaretColor(LauncherStyle.INK);
        nameField.setSelectionColor(Glass.c(0xFF6D28D9));
        nameField.setSelectedTextColor(LauncherStyle.INK);
        nameField.setBorder(BorderFactory.createEmptyBorder(0, 14, 0, 14));
        nameField.addFocusListener(new java.awt.event.FocusAdapter() {
            @Override public void focusGained(java.awt.event.FocusEvent event) { nameField.repaint(); }
            @Override public void focusLost(java.awt.event.FocusEvent event) { nameField.repaint(); }
        });
        nameField.setAlignmentX(0.0f);
        nameField.setMaximumSize(new Dimension(Integer.MAX_VALUE, 44));
        nameField.setPreferredSize(new Dimension(200, 44));
        panel.add(Box.createVerticalStrut(8));
        panel.add(nameField);
        addDivider(panel);
        panel.add(sectionLabel("Instance color"));
        panel.add(Box.createVerticalStrut(8));
        panel.add(logoRow());
        addDivider(panel);
        panel.add(this.sectionLabel("Loader"));
        JPanel loaderRow = new JPanel(new java.awt.GridLayout(1, 0, 8, 0));
        loaderRow.setOpaque(false);
        loaderRow.setAlignmentX(LEFT_ALIGNMENT);
        loaderRow.setMaximumSize(new Dimension(Integer.MAX_VALUE, 40));
        ButtonGroup loaderGroup = new ButtonGroup();
        for (Installation.Loader loader : Installation.Loader.values()) {
            JToggleButton button = choiceButton(this.loaderLabel(loader));
            button.setSelected(loader == this.selectedLoader);
            button.setFocusPainted(false);
            button.addActionListener(e -> {
                this.selectedLoader = loader;
                resetClientWarning();
                updatePreview();
                this.refreshVersionFilter();
                this.checkCompatibilityAsync();
            });
            loaderGroup.add(button);
            loaderRow.add(button);
        }
        panel.add(Box.createVerticalStrut(8));
        panel.add(loaderRow);
        addDivider(panel);
        panel.add(this.sectionLabel("Game version"));
        this.versionCombo = new JComboBox<>();
        this.styleField(this.versionCombo);
        panel.add(Box.createVerticalStrut(8));
        panel.add(this.versionCombo);
        panel.add(Box.createVerticalStrut(10));
        JPanel filters = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        filters.setOpaque(false);
        filters.setAlignmentX(LEFT_ALIGNMENT);
        filters.setMaximumSize(new Dimension(Integer.MAX_VALUE, 34));
        this.showSnapshots = this.checkbox("Show snapshots");
        this.showHistorical = this.checkbox("Show historical versions");
        filters.add(this.showSnapshots);
        filters.add(Box.createHorizontalStrut(18));
        filters.add(this.showHistorical);
        panel.add(filters);
        panel.add(Box.createVerticalStrut(12));
        this.compatibilityLabel = wrapText(" ", 13, false, Glass.c(Glass.MUTED));
        this.compatibilityLabel.setAlignmentX(0.0f);
        panel.add(this.compatibilityLabel);
        panel.add(Box.createVerticalStrut(4));
        clientSupportWarning = typography(" ", 13, true, Glass.c(Glass.ACCENT_PALE));
        panel.add(clientSupportWarning);
        panel.add(Box.createVerticalGlue());
        JButton jButton = LauncherStyle.button("←  Back", false, () -> showStep("choice", 360));
        createButton = LauncherStyle.button("Create instance", true, this::handleCreate);
        createButton.setBorder(BorderFactory.createEmptyBorder(13, 22, 13, 22));
        jButton.setBorder(BorderFactory.createEmptyBorder(13, 20, 13, 20));
        JPanel buttonRow = new JPanel(new BorderLayout()) {
            @Override protected void paintComponent(Graphics graphics) {
                graphics.setColor(Glass.c(0x26FFFFFF));
                graphics.fillRect(0, 0, getWidth(), 1);
            }
        };
        buttonRow.setOpaque(false);
        buttonRow.setAlignmentX(0.0f);
        buttonRow.setBorder(BorderFactory.createEmptyBorder(16, 24, 20, 24));
        buttonRow.add(jButton, BorderLayout.WEST);
        buttonRow.add(createButton, BorderLayout.EAST);

        this.showSnapshots.addActionListener(e -> this.refreshVersionFilter());
        this.showHistorical.addActionListener(e -> this.refreshVersionFilter());
        JPanel preview = previewPanel();
        nameField.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
            public void insertUpdate(javax.swing.event.DocumentEvent event) { updatePreview(); }
            public void removeUpdate(javax.swing.event.DocumentEvent event) { updatePreview(); }
            public void changedUpdate(javax.swing.event.DocumentEvent event) { updatePreview(); }
        });
        versionCombo.addActionListener(e -> {
            resetClientWarning();
            updatePreview();
            checkCompatibilityAsync();
        });
        this.allVersions = versionCatalog.knownVersions();
        this.refreshVersionFilter();
        this.loadVersionsAsync();
        updatePreview();
        JPanel layout = new JPanel(new BorderLayout());
        layout.setOpaque(false);
        var form = new javax.swing.JScrollPane(panel);
        form.setBorder(null);
        form.setOpaque(false);
        form.getViewport().setOpaque(false);
        form.setHorizontalScrollBarPolicy(javax.swing.JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        form.getVerticalScrollBar().setUnitIncrement(16);
        layout.add(form, BorderLayout.CENTER);
        layout.add(preview, BorderLayout.EAST);
        layout.add(buttonRow, BorderLayout.SOUTH);
        return layout;
    }

    private void addDivider(JPanel panel) {
        panel.add(Box.createVerticalStrut(15));
        JComponent divider = new JComponent() {
            @Override protected void paintComponent(Graphics graphics) {
                graphics.setColor(Glass.c(0x1FFFFFFF));
                graphics.fillRect(0, 0, getWidth(), 1);
            }
        };
        divider.setAlignmentX(LEFT_ALIGNMENT);
        divider.setPreferredSize(new Dimension(1, 1));
        divider.setMaximumSize(new Dimension(Integer.MAX_VALUE, 1));
        panel.add(divider);
        panel.add(Box.createVerticalStrut(15));
    }

    private String versionName() {
        return versionCombo.getSelectedItem() instanceof MinecraftVersion version ? version.id() : "";
    }

    private String defaultName() {
        String version = versionName();
        return version.isEmpty() ? "Minecraft" : "Minecraft " + version;
    }

    private void updatePreview() {
        if (previewName == null) return;
        String name = nameField.getText().strip();
        previewName.setText(name.isEmpty() ? defaultName() : name);
        previewName.setToolTipText(previewName.getText());
        previewMetadata.setText(defaultName() + "  ·  " + loaderLabel(selectedLoader));
        previewArt.repaint();
        nameField.repaint();
    }

    private JPanel previewPanel() {
        JPanel side = new JPanel() {
            @Override protected void paintComponent(Graphics graphics) {
                graphics.setColor(Glass.c(0x26FFFFFF));
                graphics.fillRect(0, 0, 1, getHeight());
            }
        };
        side.setOpaque(false);
        side.setLayout(new BoxLayout(side, BoxLayout.Y_AXIS));
        side.setPreferredSize(new Dimension(405, 0));
        side.setBorder(BorderFactory.createEmptyBorder(4, 24, 16, 24));
        JLabel heading = typography("Live preview", 18, false, LauncherStyle.INK);
        heading.setFont(Glass.head(false, 18));
        side.add(heading);
        side.add(Box.createVerticalStrut(4));
        side.add(typography("This is how your instance will look in Krovex.", 13, false, Glass.c(Glass.SUB)));
        side.add(Box.createVerticalStrut(18));
        JPanel card = LauncherStyle.card(new BorderLayout(), 0);
        card.setAlignmentX(LEFT_ALIGNMENT);
        card.setMaximumSize(new Dimension(Integer.MAX_VALUE, 335));
        previewArt = new JPanel() {
            @Override protected void paintComponent(Graphics graphics) {
                Graphics2D g = Glass.aa(graphics);
                int width = getWidth(), height = getHeight();
                // rounded top corners, matching the card
                g.clip(new RoundRectangle2D.Float(0, 0, width, height + 40, 40, 40));
                int index = java.util.Arrays.asList(InstanceLogo.BUILTIN_LOGO_IDS).indexOf(selectedLogoId);
                Color color = swatchColors[Math.max(0, index)];
                g.setPaint(new GradientPaint(0, 0, color.darker().darker(), width, height, Glass.c(Glass.DEEP)));
                g.fillRect(0, 0, width, height);
                g.setColor(Glass.raw(0x1AFFFFFF));
                for (int x = 0; x < width; x += 22) g.drawLine(x, 0, x, height);
                for (int y = 0; y < height; y += 22) g.drawLine(0, y, width, y);
                g.setPaint(new GradientPaint(0, height * .55f, Glass.raw(0x00000000), 0, height, Glass.c(0x8C12072B)));
                g.fillRect(0, 0, width, height);
                g.translate(width / 2, height / 2);
                g.scale(1.7, 1.7);
                g.setColor(color.brighter());
                g.fillPolygon(new int[]{-44, 0, 44, 0}, new int[]{-25, -50, -25, 0}, 4);
                g.setColor(color);
                g.fillPolygon(new int[]{-44, 0, 0, -44}, new int[]{-25, 0, 53, 27}, 4);
                g.setColor(color.darker());
                g.fillPolygon(new int[]{0, 44, 44, 0}, new int[]{0, -25, 27, 53}, 4);
                g.setColor(Glass.raw(0xFFFFFFFF));
                g.setFont(Glass.body(true, 32));
                g.shear(0, -.58);
                g.drawString("K", 9, 36);
                g.dispose();
            }
        };
        previewArt.setOpaque(false);
        previewArt.setPreferredSize(new Dimension(0, 220));
        card.add(previewArt, BorderLayout.CENTER);
        JPanel details = new JPanel();
        details.setOpaque(false);
        details.setBorder(BorderFactory.createEmptyBorder(14, 18, 16, 18));
        details.setLayout(new BoxLayout(details, BoxLayout.Y_AXIS));
        previewName = typography("", 17, true, LauncherStyle.INK);
        previewMetadata = typography("", 13, false, Glass.c(Glass.SUB));
        details.add(previewName);
        details.add(Box.createVerticalStrut(6));
        details.add(previewMetadata);
        card.add(details, BorderLayout.SOUTH);
        side.add(card);
        return side;
    }

    private String loaderLabel(Installation.Loader loader) {
        return switch (loader) {
            default -> throw new MatchException(null, null);
            case Installation.Loader.VANILLA -> "Vanilla";
            case Installation.Loader.FABRIC -> "Fabric";
            case Installation.Loader.QUILT -> "Quilt";
            case Installation.Loader.FORGE -> "Forge";
            case Installation.Loader.NEOFORGE -> "NeoForge";
        };
    }

    private JLabel sectionLabel(String text) {
        return typography(text, 15, true, LauncherStyle.INK);
    }

    private JLabel typography(String text, int size, boolean bold, Color color) {
        JLabel label = new JLabel(text);
        label.setFont(Glass.body(bold, size));
        label.setForeground(color);
        label.setAlignmentX(LEFT_ALIGNMENT);
        return label;
    }

    /** A loader choice: the design's .fl filter button (dark glass; accent gradient when picked). */
    private JToggleButton choiceButton(String text) {
        boolean[] hover = {false};
        JToggleButton button = new JToggleButton(text) {
            @Override protected void paintComponent(Graphics graphics) {
                Graphics2D g = Glass.aa(graphics);
                int w = getWidth(), h = getHeight();
                RoundRectangle2D shape = new RoundRectangle2D.Float(0, 0, w, h, 24, 24);
                if (isSelected()) {
                    g.setPaint(new GradientPaint(0, 0, Glass.c(0xFFA78BFA), w * .55f, h, Glass.c(0xFF7C3AED)));
                    g.fill(shape);
                    Glass.gloss(g, 0, 0, w, h, 12);
                    g.setColor(Glass.c(0x73FFFFFF));
                } else {
                    g.setColor(Glass.c(0x991A0B3D));
                    g.fill(shape);
                    g.setColor(Glass.c(0x33FFFFFF));
                }
                g.draw(new RoundRectangle2D.Float(.5f, .5f, w - 1, h - 1, 23, 23));
                if (isFocusOwner()) {
                    g.setColor(Glass.c(0xCCC4B5FD));
                    g.setStroke(new BasicStroke(1.5f));
                    g.draw(new RoundRectangle2D.Float(1, 1, w - 2, h - 2, 22, 22));
                }
                Glass.hover(g, 0, 0, w, h, 12, hover[0] && !isSelected() ? 1f : 0f);
                g.dispose();
                super.paintComponent(graphics);
            }
        };
        button.setContentAreaFilled(false);
        button.setFocusPainted(false);
        button.setOpaque(false);
        button.setForeground(LauncherStyle.INK);
        button.setFont(Glass.body(true, 13));
        button.setBorder(BorderFactory.createEmptyBorder(6, 10, 6, 10));
        button.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override public void mouseEntered(java.awt.event.MouseEvent event) { hover[0] = true; button.repaint(); }
            @Override public void mouseExited(java.awt.event.MouseEvent event) { hover[0] = false; button.repaint(); }
        });
        button.addFocusListener(new java.awt.event.FocusAdapter() {
            @Override public void focusGained(java.awt.event.FocusEvent event) { button.repaint(); }
            @Override public void focusLost(java.awt.event.FocusEvent event) { button.repaint(); }
        });
        if (!text.isEmpty()) {
            Dimension preferred = button.getPreferredSize();
            int textWidth = button.getFontMetrics(button.getFont()).stringWidth(text);
            button.setPreferredSize(new Dimension(Math.max(preferred.width, textWidth + 24), 38));
            button.setToolTipText(text);
        }
        button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        return button;
    }

    /** A check box with the design's rounded glass tick box. */
    private JCheckBox checkbox(String text) {
        JCheckBox box = new JCheckBox(text);
        box.setOpaque(false);
        box.setFocusPainted(false);
        box.setForeground(Glass.c(Glass.TEXT));
        box.setFont(Glass.body(true, 13));
        box.setIconTextGap(9);
        box.setBorder(BorderFactory.createEmptyBorder(4, 0, 4, 0));
        box.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        box.setIcon(tickIcon(false, box));
        box.setSelectedIcon(tickIcon(true, box));
        box.setRolloverIcon(tickIcon(false, box));
        box.setRolloverSelectedIcon(tickIcon(true, box));
        box.addFocusListener(new java.awt.event.FocusAdapter() {
            @Override public void focusGained(java.awt.event.FocusEvent event) { box.repaint(); }
            @Override public void focusLost(java.awt.event.FocusEvent event) { box.repaint(); }
        });
        return box;
    }

    private static Icon tickIcon(boolean on, JCheckBox owner) {
        return new Icon() {
            public int getIconWidth() { return 20; }
            public int getIconHeight() { return 20; }
            public void paintIcon(Component c, Graphics graphics, int x, int y) {
                Graphics2D g = Glass.aa(graphics);
                g.translate(x, y);
                if (on) {
                    g.setPaint(new GradientPaint(0, 0, Glass.c(0xFFC4B5FD), 14, 20, Glass.c(0xFF7C3AED)));
                    g.fill(new RoundRectangle2D.Float(0, 0, 20, 20, 12, 12));
                    g.setColor(Glass.c(0x80FFFFFF));
                    g.draw(new RoundRectangle2D.Float(.5f, .5f, 19, 19, 11, 11));
                    g.setColor(Glass.c(Glass.INK));
                    g.setStroke(new BasicStroke(2.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                    g.drawPolyline(new int[] {5, 9, 15}, new int[] {10, 14, 6}, 3);
                } else {
                    Glass.input(g, 0, 0, 20, 20, 6, owner.isFocusOwner());
                    if (owner.getModel().isRollover()) Glass.hover(g, 0, 0, 20, 20, 6, 1f);
                }
                g.dispose();
            }
        };
    }

    private void styleField(JComponent field) {
        field.setBackground(Glass.c(0xFF160832));
        field.setForeground(LauncherStyle.INK);
        field.setFont(Glass.body(false, 14));
        field.setAlignmentX(0.0f);
        field.setMaximumSize(new Dimension(Integer.MAX_VALUE, 44));
        field.setPreferredSize(new Dimension(200, 44));
    }

    /** The instance colour picker: rounded colour tiles; the picked one gets a white ring, glow and tick. */
    private JPanel logoRow() {
        JPanel row = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 2));
        row.setOpaque(false);
        row.setAlignmentX(LEFT_ALIGNMENT);
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 64));
        ButtonGroup group = new ButtonGroup();
        for (String logoId : InstanceLogo.BUILTIN_LOGO_IDS) {
            int index = java.util.Arrays.asList(InstanceLogo.BUILTIN_LOGO_IDS).indexOf(logoId);
            boolean[] hover = {false};
            JToggleButton swatch = new JToggleButton() {
                @Override protected void paintComponent(Graphics graphics) {
                    Graphics2D g = Glass.aa(graphics);
                    float x = 5, y = 5, s = getWidth() - 10;
                    Color colour = swatchColors[index];
                    if (isSelected()) Glass.shadow(g, x, y, s, s, 14, 0, 12, 0x99C4B5FD);
                    g.setColor(colour);
                    g.fill(new RoundRectangle2D.Float(x, y, s, s, 28, 28));
                    Glass.gloss(g, x, y, s, s, 14);
                    if (isSelected()) {
                        g.setColor(Glass.c(Glass.INK));
                        g.setStroke(new BasicStroke(2.5f));
                        g.draw(new RoundRectangle2D.Float(x - 2, y - 2, s + 4, s + 4, 32, 32));
                        g.setStroke(new BasicStroke(2.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                        int cx = getWidth() / 2, cy = getHeight() / 2;
                        g.drawPolyline(new int[] {cx - 8, cx - 2, cx + 9}, new int[] {cy, cy + 6, cy - 6}, 3);
                    } else {
                        g.setColor(Glass.raw(0x4DFFFFFF));
                        g.setStroke(new BasicStroke(1f));
                        g.draw(new RoundRectangle2D.Float(x + .5f, y + .5f, s - 1, s - 1, 27, 27));
                        Glass.hover(g, x, y, s, s, 14, hover[0] ? 1f : 0f);
                    }
                    if (isFocusOwner()) {
                        g.setColor(Glass.c(0xCCC4B5FD));
                        g.setStroke(new BasicStroke(1.5f));
                        g.draw(new RoundRectangle2D.Float(1, 1, getWidth() - 2, getHeight() - 2, 34, 34));
                    }
                    g.dispose();
                }
            };
            swatch.setContentAreaFilled(false);
            swatch.setBorderPainted(false);
            swatch.setOpaque(false);
            swatch.setPreferredSize(new Dimension(56, 56));
            swatch.setBorder(BorderFactory.createEmptyBorder());
            swatch.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            swatch.getAccessibleContext().setAccessibleName(logoId + " instance color");
            swatch.setSelected(logoId.equals(this.selectedLogoId));
            swatch.setToolTipText("Icon " + logoId);
            swatch.setFocusPainted(false);
            swatch.addMouseListener(new java.awt.event.MouseAdapter() {
                @Override public void mouseEntered(java.awt.event.MouseEvent event) { hover[0] = true; swatch.repaint(); }
                @Override public void mouseExited(java.awt.event.MouseEvent event) { hover[0] = false; swatch.repaint(); }
            });
            swatch.addFocusListener(new java.awt.event.FocusAdapter() {
                @Override public void focusGained(java.awt.event.FocusEvent event) { swatch.repaint(); }
                @Override public void focusLost(java.awt.event.FocusEvent event) { swatch.repaint(); }
            });
            swatch.addActionListener(e -> {
                this.selectedLogoId = logoId;
                updatePreview();
            });
            group.add(swatch);
            row.add(swatch);
        }
        return row;
    }

    private ListCellRenderer<MinecraftVersion> versionRenderer() {
        return (list, value, index, isSelected, cellHasFocus) -> {
            JLabel label = new JLabel(value == null ? "" : value.id());
            label.setOpaque(true);
            label.setFont(Glass.body(false, 14));
            label.setBorder(BorderFactory.createEmptyBorder(4, 8, 4, 8));
            label.setForeground(LauncherStyle.INK);
            label.setBackground(isSelected ? Glass.c(0xFF3B1E7A) : LauncherStyle.SURFACE);
            return label;
        };
    }

    private void loadVersionsAsync() {
        this.compatibilityLabel.setText("Loading Minecraft versions…");
        new SwingWorker<List<MinecraftVersion>, Void>(){

            @Override
            protected List<MinecraftVersion> doInBackground() {
                return CreateInstanceDialog.this.versionCatalog.fetchOrFallback();
            }

            @Override
            protected void done() {
                try {
                    CreateInstanceDialog.this.allVersions = this.get();
                    if (CreateInstanceDialog.this.versionCatalog.isUsingFallback()) {
                        CreateInstanceDialog.this.compatibilityLabel.setText("Offline -- showing a short list of known versions.");
                    } else {
                        CreateInstanceDialog.this.compatibilityLabel.setText(" ");
                    }
                    CreateInstanceDialog.this.refreshVersionFilter();
                }
                catch (Exception ignored) {
                    CreateInstanceDialog.this.compatibilityLabel.setText("Could not load the version list.");
                }
            }
        }.execute();
    }

    private void refreshVersionFilter() {
        MinecraftVersion previouslySelected = (MinecraftVersion)this.versionCombo.getSelectedItem();
        this.versionCombo.removeAllItems();
        for (MinecraftVersion v : this.allVersions) {
            if (!v.isRelease() && (!v.isSnapshot() || !this.showSnapshots.isSelected()) && (!v.isHistorical() || !this.showHistorical.isSelected())) continue;
            this.versionCombo.addItem(v);
        }
        if (previouslySelected != null) {
            for (int i = 0; i < this.versionCombo.getItemCount(); ++i) {
                if (!this.versionCombo.getItemAt(i).id().equals(previouslySelected.id())) continue;
                this.versionCombo.setSelectedIndex(i);
                break;
            }
        }
    }

    private void checkCompatibilityAsync() {
        final MinecraftVersion version = (MinecraftVersion)this.versionCombo.getSelectedItem();
        final Installation.Loader loader = this.selectedLoader;
        if (version == null) {
            return;
        }
        if (loader == Installation.Loader.VANILLA) {
            this.compatibilityLabel.setText(" ");
            return;
        }
        this.compatibilityLabel.setText("Checking " + loader.name() + " compatibility…");
        new SwingWorker<Boolean, Void>(){

            @Override
            protected Boolean doInBackground() throws Exception {
                return CreateInstanceDialog.this.loaderCatalog.isSupported(loader, version.id());
            }

            @Override
            protected void done() {
                try {
                    boolean supported = this.get();
                    if (selectedLoader != loader || !version.equals(versionCombo.getSelectedItem())) return;
                    if (!supported) {
                        CreateInstanceDialog.this.compatibilityLabel.setText(loader.name() + " has no published build for Minecraft " + version.id() + ".");
                    } else if (!CreateInstanceDialog.this.loaderCatalog.isLaunchable(loader)) {
                        CreateInstanceDialog.this.compatibilityLabel.setText(loader.name() + " builds exist for this version, but Krovex can't launch " + loader.name() + " yet (see README) -- the instance can still be created.");
                    } else {
                        CreateInstanceDialog.this.compatibilityLabel.setText(" ");
                    }
                }
                catch (Exception e) {
                    if (selectedLoader != loader || !version.equals(versionCombo.getSelectedItem())) return;
                    CreateInstanceDialog.this.compatibilityLabel.setText("Could not verify compatibility (offline?) -- you can still create this instance.");
                }
            }
        }.execute();
    }

    private void resetClientWarning() {
        acknowledgedClientWarning = false;
        if (clientSupportWarning != null) clientSupportWarning.setText(" ");
        if (createButton != null) createButton.setText("Create instance");
    }

    private void handleCreate() {
        MinecraftVersion version = (MinecraftVersion)this.versionCombo.getSelectedItem();
        if (version == null) {
            JOptionPane.showMessageDialog(this, "Pick a Minecraft version first.");
            return;
        }
        if (!com.krovex.launcher.launch.ManagedClientMod.supports(version.id(), selectedLoader)
                && !acknowledgedClientWarning) {
            clientSupportWarning.setText("<html>Krovex’s in-game features currently require Minecraft 1.21.11 with Fabric."
                    + "<br>You can still create this instance and play without those features.</html>");
            createButton.setText("Create without Krovex features");
            acknowledgedClientWarning = true;
            return;
        }
        String typedName = this.nameField.getText().trim();
        String name = typedName.isEmpty() ? "Minecraft " + version.id() : typedName;
        Installation installation = this.installationStore.create(name, version.id(), this.selectedLoader);
        defaults.accept(installation);
        installation.setLogoId(this.selectedLogoId);
        this.installationStore.save();
        this.onCreated.accept(installation);
        this.dispose();
    }
}
