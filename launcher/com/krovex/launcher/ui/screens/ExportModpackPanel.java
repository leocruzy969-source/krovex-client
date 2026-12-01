package com.krovex.launcher.ui.screens;

import com.krovex.launcher.model.Installation;
import com.krovex.launcher.model.InstalledContentScanner;
import com.krovex.launcher.modpack.ContentCategory;
import com.krovex.launcher.modpack.KrovexPackExporter;
import com.krovex.launcher.ui.ExplorerDoneBar;
import com.krovex.launcher.ui.FolderPicker;
import com.krovex.launcher.ui.LauncherStyle;
import com.krovex.launcher.ui.MockupChrome;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.swing.*;

/**
 * The "Export modpack" page, shown inside the launcher window (no separate window). Every item has the SAME on/off switch
 * as the instance's Content tab (grey off, accent on, white knob that slides). Mods, texture packs and shaders can be opened
 * to switch single files on or off, exactly like enabling and disabling a file in the instance: files that are disabled
 * in the instance start switched off here. Export then opens the Windows save dialog; the export itself is started by the caller.
 */
public final class ExportModpackPanel extends JPanel {
    /** Called when the player has chosen what to include and where to save. */
    public interface Starter { void start(Set<ContentCategory> selected, Set<String> excluded, Path destination); }

    /** One file or pack folder of the instance that can be left out. */
    private static final class Item {
        final String key;           // "mods/Name.jar": the path inside the instance
        final Path path;
        final String fileName;
        final boolean enabledInInstance;
        long size;
        ContentSwitch toggle;
        JLabel sizeLabel;

        Item(String key, Path path, String fileName, boolean enabledInInstance, long size) {
            this.key = key;
            this.path = path;
            this.fileName = fileName;
            this.enabledInInstance = enabledInInstance;
            this.size = size;
        }
    }

    private final Installation installation;
    private final Starter starter;
    private final KrovexPackExporter exporter = new KrovexPackExporter();
    private final Map<ContentCategory, ContentSwitch> switches = new EnumMap<>(ContentCategory.class);
    private final Map<ContentCategory, JLabel> sizeLabels = new EnumMap<>(ContentCategory.class);
    private final Map<ContentCategory, Long> sizes = new EnumMap<>(ContentCategory.class);
    private final Map<ContentCategory, List<Item>> items = new EnumMap<>(ContentCategory.class);
    private final JLabel total = new JLabel(" ");
    private final JButton export;
    private boolean measured;
    private boolean updating;


    public ExportModpackPanel(Installation installation, Runnable back, Starter starter) {
        super(new BorderLayout(0, 14));
        this.installation = installation;
        this.starter = starter;
        setBackground(LauncherStyle.BASE);
        setBorder(BorderFactory.createEmptyBorder(16, 26, 22, 26));
        loadItems();

        // header: back button, title, what is being exported
        JPanel header = new JPanel(new BorderLayout(16, 0));
        header.setOpaque(false);
        JButton backButton = LauncherStyle.button("←  Back", false, back);
        JPanel backHolder = new JPanel(new GridBagLayout());     // keeps the button its own size instead of stretching to the header
        backHolder.setOpaque(false);
        backHolder.add(backButton);
        JPanel titles = new JPanel(new GridLayout(2, 1, 0, 2));
        titles.setOpaque(false);
        titles.add(text("Export modpack", 28, true));
        String loader = installation.loader().name().charAt(0) + installation.loader().name().substring(1).toLowerCase(java.util.Locale.ROOT);
        titles.add(text(installation.name() + "  ·  Minecraft " + installation.minecraftVersion() + "  ·  " + loader, 15, false));
        header.add(backHolder, BorderLayout.WEST);
        header.add(titles);
        add(header, BorderLayout.NORTH);

        // what to include
        JPanel rows = new JPanel();
        rows.setOpaque(false);
        rows.setLayout(new BoxLayout(rows, BoxLayout.Y_AXIS));
        rows.add(spacer(2));
        rows.add(text("What should this pack include?", 18, true, LEFT_ALIGNMENT));
        rows.add(spacer(3));
        rows.add(text("Press Export: File Explorer opens, go to the folder for the .mrpack file and press Done at the bottom of it. The Krovex Launcher and the Modrinth App can import it.", 13, false, LEFT_ALIGNMENT));
        rows.add(spacer(10));
        for (ContentCategory category : ContentCategory.values()) {
            rows.add(row(category));
            rows.add(spacer(8));
        }
        rows.add(spacer(4));
        rows.add(privacyNote());
        JScrollPane scroll = new JScrollPane(rows);
        scroll.setBorder(null);
        scroll.setOpaque(false);
        scroll.getViewport().setOpaque(false);
        scroll.getVerticalScrollBar().setUnitIncrement(16);
        scroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        add(scroll);

        // footer: total size, cancel, export
        total.setForeground(LauncherStyle.INK);
        total.setFont(total.getFont().deriveFont(Font.BOLD, 15f));
        export = LauncherStyle.button("Export", true, this::exportPressed);
        export.setIcon(MockupChrome.icon("download", 20));
        JButton cancelButton = LauncherStyle.button("Cancel", false, back);
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 0));
        buttons.setOpaque(false);
        buttons.add(cancelButton);
        buttons.add(export);
        JPanel footer = new JPanel(new BorderLayout());
        footer.setOpaque(false);
        footer.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, LauncherStyle.EDGE),
                BorderFactory.createEmptyBorder(14, 0, 0, 0)));
        footer.add(total);
        footer.add(buttons, BorderLayout.EAST);
        add(footer, BorderLayout.SOUTH);

        refreshTotal();
        measure();
    }

    // ------------------------------------------------------------------ the instance's files

    private void loadItems() {
        for (ContentCategory category : new ContentCategory[] {ContentCategory.MODS, ContentCategory.TEXTURE_PACKS, ContentCategory.SHADERS}) {
            items.put(category, new ArrayList<>());
        }
        for (var entry : new InstalledContentScanner().scan(installation)) {
            ContentCategory category = switch (entry.category()) {
                case MOD -> ContentCategory.MODS;
                case TEXTURE_PACK -> ContentCategory.TEXTURE_PACKS;
                case SHADER -> ContentCategory.SHADERS;
                default -> null;
            };
            if (category == null) continue;
            Path folder = folder(category);
            items.get(category).add(new Item(dirName(category) + "/" + entry.fileName(), folder.resolve(entry.fileName()),
                    entry.fileName(), entry.enabled(), entry.sizeBytes()));
        }
        // disabled pack FOLDERS live in a hidden folder (the Content tab lists them too)
        for (ContentCategory category : items.keySet()) {
            Path hidden = folder(category).resolve(".krovex-disabled");
            if (!Files.isDirectory(hidden)) continue;
            try (var children = Files.list(hidden)) {
                for (Path child : children.filter(Files::isDirectory).toList()) {
                    String name = child.getFileName().toString();
                    if (name.endsWith(".disabled") && !Files.exists(folder(category).resolve(name))) {
                        items.get(category).add(new Item(dirName(category) + "/" + name, child, name, false, 0));
                    }
                }
            } catch (java.io.IOException ignored) { }
        }
        // enabled first, then disabled (each A to Z), the way the player thinks of them
        for (List<Item> list : items.values()) {
            list.sort(java.util.Comparator.comparing((Item item) -> !item.enabledInInstance)
                    .thenComparing(item -> item.fileName, String.CASE_INSENSITIVE_ORDER));
        }
    }

    private Path folder(ContentCategory category) {
        return switch (category) {
            case MODS -> installation.modsDirectory();
            case TEXTURE_PACKS -> installation.resourcePacksDirectory();
            default -> installation.shaderPacksDirectory();
        };
    }

    private static String dirName(ContentCategory category) {
        return switch (category) {
            case MODS -> "mods";
            case TEXTURE_PACKS -> "resourcepacks";
            default -> "shaderpacks";
        };
    }

    private boolean listed(ContentCategory category) { return items.containsKey(category); }

    // ------------------------------------------------------------------ rows

    private JComponent row(ContentCategory category) {
        // the card is a vertical stack: the header row, then (for files) the list of files that opens under it
        JPanel card = new CardPanel();
        card.setAlignmentX(LEFT_ALIGNMENT);

        JPanel header = new JPanel(new BorderLayout(14, 0));
        header.setOpaque(false);
        header.add(tile(category), BorderLayout.WEST);
        JPanel labels = new JPanel(new GridLayout(2, 1, 0, 2));
        labels.setOpaque(false);
        labels.add(text(title(category), 17, true));
        labels.add(text(description(category), 13, false));
        header.add(labels);

        ContentSwitch toggle = new ContentSwitch(category.preselected);
        toggle.addActionListener(event -> {
            if (listed(category)) setAll(category, toggle.isSelected());
            refreshTotal();
        });
        switches.put(category, toggle);
        JLabel size = text("…", 13, false);
        sizeLabels.put(category, size);
        JPanel east = new JPanel(new GridBagLayout());
        east.setOpaque(false);
        GridBagConstraints at = new GridBagConstraints();
        at.insets = new Insets(0, 0, 0, 14);
        east.add(size, at);
        if (listed(category) && !items.get(category).isEmpty()) {
            JPanel list = fileList(category);
            list.setVisible(false);
            JButton open = LauncherStyle.button("Choose files", false, () -> { });
            open.setFont(open.getFont().deriveFont(Font.BOLD, 12f));
            open.addActionListener(event -> {
                list.setVisible(!list.isVisible());
                open.setText(list.isVisible() ? "Hide files" : "Choose files");
                card.revalidate();
                card.repaint();
            });
            east.add(open, at);
            header.setAlignmentX(LEFT_ALIGNMENT);
            list.setAlignmentX(LEFT_ALIGNMENT);
            card.add(header);
            card.add(list);
        } else {
            header.setAlignmentX(LEFT_ALIGNMENT);
            card.add(header);
        }
        at.insets = new Insets(0, 0, 0, 0);
        east.add(toggle, at);
        header.add(east, BorderLayout.EAST);

        // the whole header is clickable, not just the switch
        MouseAdapter click = new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent event) { toggle.doClick(); }
        };
        for (JComponent part : new JComponent[] {header, labels, size}) {
            part.addMouseListener(click);
            part.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        }
        for (Component child : labels.getComponents()) child.addMouseListener(click);
        return card;
    }

    /** One row per file or pack folder, each with the same switch the Content tab uses. */
    private JPanel fileList(ContentCategory category) {
        JPanel list = new JPanel();
        list.setOpaque(false);
        list.setLayout(new BoxLayout(list, BoxLayout.Y_AXIS));
        list.setBorder(BorderFactory.createEmptyBorder(8, 0, 0, 0));
        boolean divider = false;
        for (Item item : items.get(category)) {
            if (!item.enabledInInstance && !divider) {
                divider = true;
                JLabel group = text("Disabled in this instance: exported as disabled, so they stay disabled after importing", 12, true);
                group.setAlignmentX(LEFT_ALIGNMENT);
                group.setBorder(BorderFactory.createEmptyBorder(10, 60, 4, 0));
                list.add(group);
            }
            JPanel line = new JPanel(new BorderLayout(12, 0));
            line.setOpaque(false);
            line.setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createMatteBorder(1, 0, 0, 0, new Color(255, 255, 255, 14)),
                    BorderFactory.createEmptyBorder(6, 60, 6, 0)));
            JPanel names = new JPanel(new GridLayout(2, 1, 0, 1));
            names.setOpaque(false);
            names.add(text(displayName(item.fileName), 14, true));
            names.add(text(item.fileName, 12, false));
            line.add(names);

            item.toggle = new ContentSwitch(category.preselected);     // a category that starts off starts with all its files off; disabled files are exported too, as disabled
            item.toggle.addActionListener(event -> { syncCategory(category); refreshTotal(); });
            item.sizeLabel = text("…", 12, false);
            JPanel right = new JPanel(new GridBagLayout());
            right.setOpaque(false);
            GridBagConstraints at = new GridBagConstraints();
            at.insets = new Insets(0, 0, 0, 12);
            right.add(item.sizeLabel, at);
            at.insets = new Insets(0, 0, 0, 0);
            right.add(item.toggle, at);
            line.add(right, BorderLayout.EAST);
            line.setMaximumSize(new Dimension(Integer.MAX_VALUE, line.getPreferredSize().height + 4));
            list.add(line);
        }
        syncCategory(category);
        return list;
    }

    /** The same readable title the Content tab shows for a file. */
    private static String displayName(String fileName) {
        String title = fileName.replaceFirst("(?i)\\.(jar|zip)(\\.disabled)?$", "")
                .replaceFirst("[-_ ]v?\\d.*$", "").replaceAll("[-_]+", " ").strip();
        return title.isEmpty() ? fileName : title;
    }

    /** Switching the whole category on or off switches all its files (disabled ones too: they travel as disabled). */
    private void setAll(ContentCategory category, boolean on) {
        updating = true;
        for (Item item : items.get(category)) if (item.toggle != null) item.toggle.setSelectedAnimated(on);
        updating = false;
    }

    /** The category switch is on while at least one of its files is on. */
    private void syncCategory(ContentCategory category) {
        if (updating) return;
        if (items.get(category).isEmpty()) return;
        boolean any = false;
        for (Item item : items.get(category)) if (item.toggle == null ? category.preselected : item.toggle.isSelected()) any = true;
        ContentSwitch toggle = switches.get(category);
        if (toggle != null && toggle.isSelected() != any) toggle.setSelectedAnimated(any);
    }

    private JComponent privacyNote() {
        JPanel card = LauncherStyle.card(new BorderLayout(12, 0), 12);
        card.setAlignmentX(LEFT_ALIGNMENT);
        JComponent badge = new JComponent() {
            @Override protected void paintComponent(Graphics graphics) {
                Graphics2D g = (Graphics2D) graphics.create();
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g.setColor(LauncherStyle.ACCENT);
                g.fillOval(0, 0, getWidth() - 1, getHeight() - 1);
                g.setColor(new Color(15, 20, 10));
                g.setStroke(new BasicStroke(2.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g.drawPolyline(new int[] {7, 11, 18}, new int[] {13, 17, 8}, 3);
                g.dispose();
            }
        };
        badge.setPreferredSize(new Dimension(25, 25));
        JPanel badgeHolder = new JPanel(new GridBagLayout());
        badgeHolder.setOpaque(false);
        badgeHolder.add(badge);
        card.add(badgeHolder, BorderLayout.WEST);
        JPanel labels = new JPanel(new GridLayout(2, 1, 0, 2));
        labels.setOpaque(false);
        labels.add(text("Your sign-ins stay with you", 15, true));
        labels.add(text("Microsoft and Spotify logins and launcher accounts are never put in a pack.", 13, false));
        card.add(labels);
        card.setMaximumSize(new Dimension(Integer.MAX_VALUE, card.getPreferredSize().height));
        return card;
    }

    private static JComponent tile(ContentCategory category) {
        String letter = switch (category) {
            case MODS -> "M";
            case TEXTURE_PACKS -> "T";
            case SHADERS -> "S";
            case MOD_CONFIGS -> "C";
            case GAME_OPTIONS -> "G";
            case KEYBINDS -> "K";
            case KROVEX_SETTINGS -> "";      // drawn as the Krovex logo
        };
        final boolean logo = category == ContentCategory.KROVEX_SETTINGS;
        JComponent tile = new JComponent() {
            @Override protected void paintComponent(Graphics graphics) {
                Graphics2D g = (Graphics2D) graphics.create();
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                g.setColor(blend(LauncherStyle.SURFACE, LauncherStyle.ACCENT, 0.16f));
                g.fillRoundRect(0, 0, getWidth(), getHeight(), 14, 14);
                if (logo) {
                    Icon brand = MockupChrome.icon("brand", 28);
                    brand.paintIcon(this, g, (getWidth() - 28) / 2, (getHeight() - 28) / 2);
                    g.dispose();
                    return;
                }
                g.setColor(LauncherStyle.ACCENT);
                g.setFont(getFont().deriveFont(Font.BOLD, 20f));
                FontMetrics metrics = g.getFontMetrics();
                g.drawString(letter, (getWidth() - metrics.stringWidth(letter)) / 2, (getHeight() + metrics.getAscent() - metrics.getDescent()) / 2);
                g.dispose();
            }
        };
        tile.setPreferredSize(new Dimension(46, 46));
        return tile;
    }

    private static String title(ContentCategory category) {
        return switch (category) {
            case MODS -> "Mods";
            case TEXTURE_PACKS -> "Texture packs";
            case SHADERS -> "Shaders";
            case MOD_CONFIGS -> "Mod configs and data";
            case GAME_OPTIONS -> "Game options";
            case KEYBINDS -> "Keybinds";
            case KROVEX_SETTINGS -> "Krovex settings";
        };
    }

    private static String description(ContentCategory category) {
        return switch (category) {
            case MODS -> "Every mod in the instance's mods folder";
            case TEXTURE_PACKS -> "Resource packs";
            case SHADERS -> "Shader packs";
            case MOD_CONFIGS -> "Settings files of your mods (sign-in data is left out)";
            case GAME_OPTIONS -> "Video, sound, controls layout and other game options";
            case KEYBINDS -> "Your key bindings only";
            case KROVEX_SETTINGS -> "Krovex modules, HUD layout, theme and sky";
        };
    }

    // ------------------------------------------------------------------ sizes

    private void measure() {
        new SwingWorker<Void, Void>() {
            private final Map<ContentCategory, Long> measuredSizes = new EnumMap<>(ContentCategory.class);

            @Override protected Void doInBackground() {
                for (var entry : items.entrySet()) {
                    for (Item item : entry.getValue()) item.size = sizeOf(item.path);
                }
                for (ContentCategory category : ContentCategory.values()) {
                    if (listed(category)) continue;
                    measuredSizes.put(category, exporter.estimateSizeBytes(installation, EnumSet.of(category)));
                }
                return null;
            }

            @Override protected void done() {
                sizes.putAll(measuredSizes);
                measured = true;
                for (var entry : items.entrySet()) for (Item item : entry.getValue()) if (item.sizeLabel != null) item.sizeLabel.setText(size(item.size));
                refreshTotal();
            }
        }.execute();
    }

    private static long sizeOf(Path path) {
        try {
            if (Files.isDirectory(path)) {
                try (var walk = Files.walk(path)) { return walk.filter(Files::isRegularFile).mapToLong(p -> p.toFile().length()).sum(); }
            }
            return Files.isRegularFile(path) ? Files.size(path) : 0L;
        } catch (Exception error) {
            return 0L;
        }
    }

    private boolean categoryOn(ContentCategory category) {
        ContentSwitch toggle = switches.get(category);
        if (toggle == null) return category.preselected;
        if (!listed(category) || items.get(category).isEmpty()) return toggle.isSelected();
        for (Item item : items.get(category)) if (item.toggle == null ? category.preselected : item.toggle.isSelected()) return true;
        return false;
    }

    private Set<ContentCategory> selected() {
        EnumSet<ContentCategory> selected = EnumSet.noneOf(ContentCategory.class);
        for (ContentCategory category : ContentCategory.values()) if (categoryOn(category)) selected.add(category);
        return selected;
    }

    /** Files and pack folders switched off, as {@code mods/Name.jar}. */
    private Set<String> excluded() {
        Set<String> excluded = new HashSet<>();
        for (var entry : items.entrySet()) {
            for (Item item : entry.getValue()) {
                boolean on = item.toggle == null ? entry.getKey().preselected : item.toggle.isSelected();
                if (!on) excluded.add(item.key);
            }
        }
        return excluded;
    }

    private void refreshTotal() {
        Set<ContentCategory> selected = selected();
        long bytes = 0;
        int files = 0;
        for (ContentCategory category : ContentCategory.values()) {
            JLabel label = sizeLabels.get(category);
            if (listed(category)) {
                long categoryBytes = 0;
                int count = 0;
                for (Item item : items.get(category)) {
                    boolean on = item.toggle == null ? category.preselected : item.toggle.isSelected();
                    if (on) { categoryBytes += item.size; count++; }
                }
                if (label != null && measured) label.setText(count + " of " + items.get(category).size() + " files  ·  " + size(categoryBytes));
                if (selected.contains(category)) { bytes += categoryBytes; files += count; }
            } else {
                long categoryBytes = sizes.getOrDefault(category, 0L);
                if (label != null && measured) label.setText(size(categoryBytes));
                if (selected.contains(category)) bytes += categoryBytes;
            }
        }
        total.setText(!measured ? "Measuring…" : selected.isEmpty() ? "Nothing selected" : "Estimated size  " + size(bytes));
        if (export != null) export.setEnabled(!selected.isEmpty());
    }

    private static String size(long bytes) {
        if (bytes <= 0) return "empty";
        if (bytes < 1024L * 1024L) return Math.max(1, bytes / 1024L) + " KB";
        double mb = bytes / 1048576.0;
        return mb < 1024 ? String.format(java.util.Locale.ROOT, "%.1f MB", mb) : String.format(java.util.Locale.ROOT, "%.2f GB", mb / 1024);
    }

    // ------------------------------------------------------------------ saving

    /**
     * Export: opens the normal File Explorer window; a Done bar sits along its bottom edge, and the folder the window shows
     * when Done is pressed is where the pack is saved. If that window cannot be tracked, the Windows folder window (with its
     * own Done button) is used instead.
     */
    private void exportPressed() {
        Set<ContentCategory> selected = selected();
        if (selected.isEmpty()) return;
        export.setEnabled(false);
        total.setText("File Explorer opened: go to where you want to save your modpack, then press Done!");
        Path downloads = Path.of(System.getProperty("user.home"), "Downloads");
        Path begin = Files.isDirectory(downloads) ? downloads : Path.of(System.getProperty("user.home"));
        ExplorerDoneBar.start(begin, new ExplorerDoneBar.Listener() {
            @Override public void done(Path folder) { startExport(selected, folder); }
            @Override public void cancelled() { refreshTotal(); }
            @Override public void unavailable() { folderWindow(selected, begin); }
        });
    }

    private void folderWindow(Set<ContentCategory> selected, Path begin) {
        total.setText("Choose the folder in File Explorer and press Done…");
        new SwingWorker<Path, Void>() {
            @Override protected Path doInBackground() throws Exception {
                return FolderPicker.pick("Choose where to save the modpack", begin, "Done");
            }

            @Override protected void done() {
                Path folder;
                try {
                    folder = get();
                } catch (Exception windowsFailed) {
                    folder = begin;                 // File Explorer could not be opened: save to Downloads
                }
                if (folder == null) { refreshTotal(); return; }        // closed without pressing Done
                startExport(selected, folder);
            }
        }.execute();
    }

    private void startExport(Set<ContentCategory> selected, Path folder) {
        String name = KrovexPackExporter.suggestedFileName(installation);
        String stem = name.substring(0, name.length() - ".mrpack".length());
        Path destination = folder.resolve(name);
        for (int copy = 2; Files.exists(destination); copy++) destination = folder.resolve(stem + " (" + copy + ").mrpack");
        starter.start(selected, excluded(), destination);
    }
    // ------------------------------------------------------------------ small helpers

    /** A card whose height follows its content (the file list opens inside it). */
    private static final class CardPanel extends JPanel {
        CardPanel() {
            setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
            setOpaque(false);
            setBorder(BorderFactory.createCompoundBorder(LauncherStyle.outline(16), BorderFactory.createEmptyBorder(12, 12, 12, 12)));
        }

        @Override protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setPaint(new GradientPaint(0, 0, new Color(30, 32, 40), 0, Math.max(1, getHeight()), LauncherStyle.SURFACE));
            g.fillRoundRect(0, 0, getWidth(), getHeight(), 16, 16);
            g.dispose();
        }

        @Override public Dimension getMaximumSize() { return new Dimension(Integer.MAX_VALUE, getPreferredSize().height); }
    }

    /** The Content tab's switch: grey track when off, accent when on, white knob that slides over 160 ms. */
    private static final class ContentSwitch extends JToggleButton {
        private double position;
        private final Timer slide = new Timer(16, null);
        private long started;
        private double from;

        ContentSwitch(boolean on) {
            setSelected(on);
            position = on ? 1 : 0;
            setPreferredSize(new Dimension(44, 24));
            setMinimumSize(new Dimension(44, 24));
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            getAccessibleContext().setAccessibleName("Include in the pack");
            slide.addActionListener(event -> {
                double progress = Math.min(1, (System.nanoTime() - started) / 160_000_000.0);
                double ease = progress * progress * (3 - 2 * progress);
                double target = isSelected() ? 1 : 0;
                position = from + (target - from) * ease;
                if (progress >= 1) { position = target; slide.stop(); }
                repaint();
            });
            addItemListener(event -> animate());
        }

        private void animate() {
            from = position;
            started = System.nanoTime();
            if (isShowing()) slide.start(); else position = isSelected() ? 1 : 0;
        }

        /** Used when another control (the category switch, or the files) changes this one. */
        void setSelectedAnimated(boolean on) { setSelected(on); }

        @Override protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            Color on = LauncherStyle.ACCENT;
            g.setColor(new Color(mix(94, on.getRed()), mix(101, on.getGreen()), mix(113, on.getBlue())));
            g.fillRoundRect(3, 3, 38, 18, 18, 18);
            g.setColor(new Color(242, 247, 250));
            g.fillOval(6 + (int) Math.round(17 * position), 5, 14, 14);
            g.dispose();
        }

        private int mix(int off, int onValue) { return (int) Math.round(off + (onValue - off) * position); }
    }

    private static Color blend(Color a, Color b, float t) {
        return new Color(Math.round(a.getRed() + (b.getRed() - a.getRed()) * t), Math.round(a.getGreen() + (b.getGreen() - a.getGreen()) * t),
                Math.round(a.getBlue() + (b.getBlue() - a.getBlue()) * t));
    }

    private static Component spacer(int height) { return Box.createVerticalStrut(height); }

    private static JLabel text(String value, int size, boolean bold) {
        JLabel label = new JLabel(value);
        label.putClientProperty("html.disable", true);
        label.setFont(label.getFont().deriveFont(bold ? Font.BOLD : Font.PLAIN, (float) size));
        label.setForeground(bold ? LauncherStyle.INK : LauncherStyle.MUTED);
        return label;
    }

    private static JLabel text(String value, int size, boolean bold, float alignment) {
        JLabel label = text(value, size, bold);
        label.setAlignmentX(alignment);
        return label;
    }
}
