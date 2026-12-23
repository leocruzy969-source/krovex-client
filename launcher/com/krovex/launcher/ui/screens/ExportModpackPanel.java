package com.krovex.launcher.ui.screens;

import com.krovex.launcher.model.Installation;
import com.krovex.launcher.model.InstalledContentScanner;
import com.krovex.launcher.modpack.ContentCategory;
import com.krovex.launcher.modpack.KrovexPackExporter;
import com.krovex.launcher.ui.ExplorerDoneBar;
import com.krovex.launcher.ui.FolderPicker;
import com.krovex.launcher.ui.Glass;
import com.krovex.launcher.ui.LauncherStyle;
import com.krovex.launcher.ui.MockupChrome;
import com.krovex.launcher.ui.deck.Deck;
import com.krovex.launcher.ui.deck.DeckButton;
import com.krovex.launcher.ui.deck.PageHead;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.RoundRectangle2D;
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
public final class ExportModpackPanel extends JPanel implements com.krovex.launcher.ui.deck.DeckPage {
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
    /** The estimated size, in the heading font next to "Estimated size" (empty while a message is shown). */
    private final JLabel totalValue = new JLabel("");
    private final JButton export;
    private boolean measured;
    /** The Krovex mod (and Fabric API when needed) that every pack carries, whatever is switched on. */
    private long alwaysBytes;
    private boolean updating;


    public ExportModpackPanel(Installation installation, Runnable back, Starter starter) {
        super(new BorderLayout(0, 16));
        this.installation = installation;
        this.starter = starter;
        setOpaque(false);                                   // the window's purple backdrop shows through
        setBorder(BorderFactory.createEmptyBorder(0, 0, 14, 0));
        loadItems();

        // header: back button, title, what is being exported
        String loader = installation.loader().name().charAt(0) + installation.loader().name().substring(1).toLowerCase(java.util.Locale.ROOT);
        PageHead header = new PageHead("Export  \u00b7  " + installation.name() + "  \u00b7  " + installation.minecraftVersion()
                + "  \u00b7  " + loader, "Export", "share this instance.");
        header.right().add(new DeckButton("Back", Deck.Look.NORMAL, back).icon("arrowLeft").height(34).padX(15));
        add(header, BorderLayout.NORTH);

        // what to include
        JPanel rows = new RowsPanel();
        rows.setOpaque(false);
        rows.setLayout(new BoxLayout(rows, BoxLayout.Y_AXIS));
        rows.add(text("What should this pack include?", 16, true, LEFT_ALIGNMENT));
        rows.add(spacer(4));
        rows.add(wrapped("Press Export: File Explorer opens, go to the folder for the .mrpack file and press Done at the bottom of it. The Krovex Launcher and the Modrinth App can import it.", 12.5f));
        rows.add(spacer(14));
        for (ContentCategory category : ContentCategory.values()) {
            rows.add(row(category));
            rows.add(spacer(8));
        }
        rows.add(privacyNote());
        rows.add(spacer(4));
        JScrollPane scroll = new JScrollPane(rows);
        scroll.setBorder(null);
        scroll.setOpaque(false);
        scroll.getViewport().setOpaque(false);
        scroll.getVerticalScrollBar().setUnitIncrement(16);
        scroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        JPanel scrollHolder = new JPanel(new BorderLayout());     // padding outside the scroll pane (setCenter clears scroll borders)
        scrollHolder.setOpaque(false);
        scrollHolder.setBorder(BorderFactory.createEmptyBorder(18, Deck.PAD, 0, Deck.PAD));
        scrollHolder.add(scroll);
        add(scrollHolder);

        // footer: total size, cancel, export
        total.setForeground(Deck.text2());
        total.setFont(Deck.sans(400, 13.5f));
        totalValue.setForeground(java.awt.Color.WHITE);
        totalValue.setFont(Deck.mono(500, 12.5f, 0));
        export = new DeckButton("Export", Deck.Look.PRIMARY, this::exportPressed).icon("download").height(40).padX(20);
        JButton cancelButton = new DeckButton("Cancel", Deck.Look.NORMAL, back).height(40).padX(18);
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 0));
        buttons.setOpaque(false);
        buttons.add(cancelButton);
        buttons.add(export);
        JPanel totals = new JPanel(new BorderLayout(8, 0));
        totals.setOpaque(false);
        totals.add(total);
        totals.add(totalValue, BorderLayout.EAST);
        JPanel totalsHolder = new JPanel(new BorderLayout());    // the size stays right after the label, a long message gets an ellipsis
        totalsHolder.setOpaque(false);
        totalsHolder.add(totals, BorderLayout.WEST);
        totalsHolder.addComponentListener(new java.awt.event.ComponentAdapter() {
            @Override public void componentResized(java.awt.event.ComponentEvent event) { fitTotals(totals, totalsHolder); }
        });
        JPanel footer = new JPanel(new BorderLayout(12, 0));
        footer.setOpaque(false);
        footer.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createEmptyBorder(12, Deck.PAD, 0, Deck.PAD),
                BorderFactory.createCompoundBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, Deck.line()),
                        BorderFactory.createEmptyBorder(12, 0, 0, 0))));
        footer.add(totalsHolder);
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
        // worlds: one entry per saves/<world> folder (exported whole, without the game's session.lock)
        List<Item> worlds = new ArrayList<>();
        items.put(ContentCategory.WORLDS, worlds);
        Path saves = installation.savesDirectory();
        if (Files.isDirectory(saves)) {
            try (var children = Files.list(saves)) {
                for (Path world : children.filter(Files::isDirectory).toList()) {
                    String name = world.getFileName().toString();
                    worlds.add(new Item("saves/" + name, world, name, true, 0));
                }
            } catch (java.io.IOException ignored) { }
        }
        // disabled pack FOLDERS live in a hidden folder (the Content tab lists them too)
        for (ContentCategory category : new ContentCategory[] {ContentCategory.MODS, ContentCategory.TEXTURE_PACKS, ContentCategory.SHADERS}) {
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
            case WORLDS -> installation.savesDirectory();
            default -> installation.shaderPacksDirectory();
        };
    }

    private static String dirName(ContentCategory category) {
        return switch (category) {
            case MODS -> "mods";
            case TEXTURE_PACKS -> "resourcepacks";
            case WORLDS -> "saves";
            default -> "shaderpacks";
        };
    }

    private boolean listed(ContentCategory category) { return items.containsKey(category); }

    // ------------------------------------------------------------------ rows

    private JComponent row(ContentCategory category) {
        // the card is a vertical stack: the header row, then (for files) the list of files that opens under it
        JPanel card = new CardPanel();
        card.setAlignmentX(LEFT_ALIGNMENT);

        JPanel header = new JPanel(new BorderLayout(14, 0)) {
            @Override public Dimension getPreferredSize() { return new Dimension(super.getPreferredSize().width, 46); }
            @Override public Dimension getMaximumSize() { return new Dimension(Integer.MAX_VALUE, 46); }
        };
        header.setOpaque(false);
        JPanel tileHolder = new JPanel(new GridBagLayout());
        tileHolder.setOpaque(false);
        tileHolder.add(tile(category));
        header.add(tileHolder, BorderLayout.WEST);
        JPanel labels = new JPanel(new GridLayout(2, 1, 0, 1));
        labels.setOpaque(false);
        labels.add(text(title(category), 15, true));
        labels.add(text(description(category), 12, false));
        header.add(labels);

        ContentSwitch toggle = new ContentSwitch(category.preselected);
        toggle.addActionListener(event -> {
            if (listed(category)) setAll(category, toggle.isSelected());
            refreshTotal();
        });
        switches.put(category, toggle);
        JLabel size = text("\u2026", 12.5f, false);
        sizeLabels.put(category, size);
        JPanel east = new JPanel(new GridBagLayout());
        east.setOpaque(false);
        GridBagConstraints at = new GridBagConstraints();
        at.insets = new Insets(0, 0, 0, 14);
        east.add(size, at);
        if (listed(category) && !items.get(category).isEmpty()) {
            JPanel list = fileList(category);
            list.setVisible(false);
            DeckButton open = new DeckButton("Choose files", Deck.Look.NORMAL, null).icon("list").height(34).fontSize(12.5f).padX(14);
            open.minWidth(130);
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
                group.setForeground(Deck.muted());
                group.setToolTipText(group.getText());
                group.setAlignmentX(LEFT_ALIGNMENT);
                group.setBorder(BorderFactory.createEmptyBorder(10, 58, 4, 0));
                group.setMaximumSize(new Dimension(Integer.MAX_VALUE, group.getPreferredSize().height));
                list.add(group);
            }
            JPanel line = new JPanel(new BorderLayout(12, 0));
            line.setOpaque(false);
            line.setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createMatteBorder(1, 0, 0, 0, Deck.line()),
                    BorderFactory.createEmptyBorder(6, 58, 6, 0)));
            JPanel names = new JPanel(new GridLayout(2, 1, 0, 1));
            names.setOpaque(false);
            names.add(text(category == ContentCategory.WORLDS ? item.fileName : displayName(item.fileName), 13.5f, true));
            JLabel fileName = text(item.fileName, 12, false);
            fileName.setToolTipText(item.fileName);
            names.add(fileName);
            line.add(names);

            item.toggle = new ContentSwitch(category.preselected);     // a category that starts off starts with all its files off; disabled files are exported too, as disabled
            item.toggle.addActionListener(event -> { syncCategory(category); refreshTotal(); });
            item.sizeLabel = text("\u2026", 12, false);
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
        JPanel card = new JPanel(new BorderLayout(14, 0)) {
            @Override protected void paintComponent(Graphics graphics) {
                Graphics2D g = Glass.aa(graphics);
                int w = getWidth(), h = getHeight();
                Deck.well(g, 0, 0, w, h, 14);
                g.dispose();
            }
        };
        card.setOpaque(false);
        card.setBorder(BorderFactory.createEmptyBorder(12, 16, 12, 16));
        card.setAlignmentX(LEFT_ALIGNMENT);
        JComponent badge = new JComponent() {
            @Override protected void paintComponent(Graphics graphics) {
                Graphics2D g = Glass.aa(graphics);
                int d = Math.min(getWidth(), getHeight()) - 1;
                g.setColor(new java.awt.Color(Deck.live().getRed(), Deck.live().getGreen(), Deck.live().getBlue(), 46));
                g.fillOval(0, 0, d, d);
                g.setColor(Deck.live());
                g.setStroke(new BasicStroke(2.4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                float k = d / 34f;
                g.draw(new java.awt.geom.Path2D.Float() {{ moveTo(10.5f * k, 17.5f * k); lineTo(15f * k, 22f * k); lineTo(24f * k, 12.5f * k); }});
                g.dispose();
            }
        };
        badge.setPreferredSize(new Dimension(34, 34));
        JPanel badgeHolder = new JPanel(new GridBagLayout());
        badgeHolder.setOpaque(false);
        badgeHolder.add(badge);
        card.add(badgeHolder, BorderLayout.WEST);
        JPanel labels = new JPanel(new GridLayout(2, 1, 0, 2));
        labels.setOpaque(false);
        labels.add(text("Your sign-ins stay with you", 14, true));
        labels.add(text("Microsoft and Spotify logins and launcher accounts are never put in a pack.", 12, false));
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
            case WORLDS -> "W";
        };
        final boolean logo = category == ContentCategory.KROVEX_SETTINGS;
        JComponent tile = new JComponent() {
            @Override protected void paintComponent(Graphics graphics) {
                Graphics2D g = Glass.aa(graphics);
                int w = getWidth(), h = getHeight();
                Deck.tile(g, 0, 0, Math.min(w, h), 11, 0, 0);
                if (logo) {
                    Icon brand = MockupChrome.icon("brand", 26);
                    brand.paintIcon(this, g, (w - 26) / 2, (h - 26) / 2);
                    g.dispose();
                    return;
                }
                g.setColor(java.awt.Color.WHITE);
                g.setFont(Deck.sans(600, 17));
                FontMetrics metrics = g.getFontMetrics();
                g.drawString(letter, (w - metrics.stringWidth(letter)) / 2f, (h + metrics.getAscent() - metrics.getDescent()) / 2f);
                g.dispose();
            }
        };
        tile.setPreferredSize(new Dimension(40, 40));
        tile.setMinimumSize(new Dimension(40, 40));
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
            case WORLDS -> "Worlds";
        };
    }

    private static String description(ContentCategory category) {
        return switch (category) {
            case MODS -> "Every mod in the instance's mods folder (the Krovex mod is always included)";
            case TEXTURE_PACKS -> "Resource packs";
            case SHADERS -> "Shader packs";
            case MOD_CONFIGS -> "Settings files of your mods (sign-in data is left out)";
            case GAME_OPTIONS -> "Video, sound, controls layout and other game options";
            case KEYBINDS -> "Your key bindings only";
            case KROVEX_SETTINGS -> "Krovex modules, HUD layout, theme and sky";
            case WORLDS -> "Your worlds with all their data";
        };
    }

    // ------------------------------------------------------------------ sizes

    private void measure() {
        new SwingWorker<Void, Void>() {
            private final Map<ContentCategory, Long> measuredSizes = new EnumMap<>(ContentCategory.class);
            private long always;

            @Override protected Void doInBackground() {
                for (var entry : items.entrySet()) {
                    for (Item item : entry.getValue()) item.size = sizeOf(item.path);
                }
                always = exporter.bundledSizeBytes(installation, EnumSet.of(ContentCategory.MODS), Set.of());
                for (ContentCategory category : ContentCategory.values()) {
                    if (listed(category)) continue;
                    measuredSizes.put(category, exporter.estimateSizeBytes(installation, EnumSet.of(category)));
                }
                return null;
            }

            @Override protected void done() {
                sizes.putAll(measuredSizes);
                alwaysBytes = always;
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
                if (label != null && measured) label.setText(count + " of " + items.get(category).size() + (category == ContentCategory.WORLDS ? " worlds" : " files") + "  \u00b7  " + size(categoryBytes));
                if (selected.contains(category)) { bytes += categoryBytes; files += count; }
            } else {
                long categoryBytes = sizes.getOrDefault(category, 0L);
                if (label != null && measured) label.setText(size(categoryBytes));
                if (selected.contains(category)) bytes += categoryBytes;
            }
        }
        if (!measured || selected.isEmpty()) status(!measured ? "Measuring\u2026" : "Nothing selected");
        else { total.setText("Estimated size"); totalValue.setText(size(bytes + alwaysBytes)); refitTotals(); }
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
        status("File Explorer opened: go to where you want to save your modpack, then press Done!");
        Path downloads = Path.of(System.getProperty("user.home"), "Downloads");
        Path begin = Files.isDirectory(downloads) ? downloads : Path.of(System.getProperty("user.home"));
        ExplorerDoneBar.start(begin, new ExplorerDoneBar.Listener() {
            @Override public void done(Path folder) { startExport(selected, folder); }
            @Override public void cancelled() { refreshTotal(); }
            @Override public void unavailable() { folderWindow(selected, begin); }
        });
    }

    private void folderWindow(Set<ContentCategory> selected, Path begin) {
        status("Choose the folder in File Explorer and press Done\u2026");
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

    /** A footer message instead of the size (long ones end in an ellipsis). */
    private void status(String message) {
        total.setText(message);
        total.setToolTipText(message);
        totalValue.setText("");
        refitTotals();
    }

    private void refitTotals() {
        Container totals = total.getParent();
        if (totals != null && totals.getParent() != null) fitTotals((JPanel) totals, (JPanel) totals.getParent());
    }

    /** Keeps "Estimated size  X" together on the left, but never wider than the room the footer has. */
    private static void fitTotals(JPanel totals, JPanel holder) {
        int room = holder.getWidth();
        if (room <= 0) return;
        totals.setPreferredSize(null);
        Dimension wanted = totals.getPreferredSize();
        if (wanted.width > room) totals.setPreferredSize(new Dimension(room, wanted.height));
        holder.revalidate();
        holder.repaint();
    }

    /** The scrolling list: always as wide as the page, so long text gets an ellipsis instead of running off the side. */
    private static final class RowsPanel extends JPanel implements Scrollable {
        @Override public Dimension getPreferredScrollableViewportSize() { return getPreferredSize(); }
        @Override public int getScrollableUnitIncrement(Rectangle visible, int orientation, int direction) { return 16; }
        @Override public int getScrollableBlockIncrement(Rectangle visible, int orientation, int direction) {
            return Math.max(16, visible.height - 40);
        }
        @Override public boolean getScrollableTracksViewportWidth() { return true; }
        @Override public boolean getScrollableTracksViewportHeight() { return false; }
    }

    /** A glass card (the design's 18px-radius .glass row) whose height follows its content (the file list opens inside it). */
    private static final class CardPanel extends com.krovex.launcher.ui.deck.DeckCard {
        CardPanel() {
            super(null);
            setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
            setBorder(BorderFactory.createEmptyBorder(12, 16, 12, 16));
        }

        @Override public Dimension getMaximumSize() { return new Dimension(Integer.MAX_VALUE, getPreferredSize().height); }
    }

    /**
     * The Content tab's switch, in the design's look: dark glass track when off, the accent gradient (with a soft glow) when
     * on, white knob that slides over 160 ms.
     */
    private static final class ContentSwitch extends JToggleButton {
        private static final int TRACK_W = 56, TRACK_H = 30, PAD = 4;
        private double position;
        private final Timer slide = new com.krovex.launcher.ui.FrameTimer(null);
        private long started;
        private double from;

        ContentSwitch(boolean on) {
            setSelected(on);
            position = on ? 1 : 0;
            Dimension size = new Dimension(TRACK_W + PAD * 2, TRACK_H + PAD * 2);
            setPreferredSize(size);
            setMinimumSize(size);
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setOpaque(false);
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
            Graphics2D g = Glass.aa(graphics);
            float x = (getWidth() - TRACK_W) / 2f, y = (getHeight() - TRACK_H) / 2f, r = TRACK_H / 2f;
            float on = (float) Math.max(0, Math.min(1, position));
            // glow when on (box-shadow 0 0 14px rgba(196,181,253,.95))
            if (on > 0) {
                Color glow = Glass.c(0xFFA78BFA);
                for (int i = PAD; i >= 1; i--) {
                    g.setColor(new Color(glow.getRed(), glow.getGreen(), glow.getBlue(), Math.round(on * 46f / i)));
                    g.fill(new RoundRectangle2D.Float(x - i, y - i, TRACK_W + 2 * i, TRACK_H + 2 * i, TRACK_H + 2 * i, TRACK_H + 2 * i));
                }
            }
            RoundRectangle2D track = new RoundRectangle2D.Float(x, y, TRACK_W, TRACK_H, TRACK_H, TRACK_H);
            g.setColor(Deck.c(Deck.CHIP));                                      // off: the deck chip colour
            g.fill(track);
            if (on > 0) {
                Composite old = g.getComposite();
                g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, on));
                g.setPaint(new GradientPaint(x, y, Glass.c(0xFFA78BFA), x + TRACK_W * .55f, y + TRACK_H, Glass.c(0xFF6D28D9)));
                g.fill(track);
                g.setComposite(old);
            }
            g.setColor(Deck.line2());                                           // hairline border
            g.draw(new RoundRectangle2D.Float(x + .5f, y + .5f, TRACK_W - 1, TRACK_H - 1, TRACK_H - 1, TRACK_H - 1));
            Shape clip = g.getClip();
            g.clip(track);
            g.setColor(Glass.c(0x66FFFFFF));                                    // inset top light
            g.drawLine(Math.round(x + r), Math.round(y + 1), Math.round(x + TRACK_W - r), Math.round(y + 1));
            g.setClip(clip);
            float knob = 22, kx = x + 4 + 26 * on, ky = y + (TRACK_H - knob) / 2f;
            g.setColor(Glass.c(0x660A021E));                                    // knob shadow
            g.fill(new java.awt.geom.Ellipse2D.Float(kx, ky + 1.5f, knob, knob));
            g.setColor(Glass.raw(0xFFFFFFFF));
            g.fill(new java.awt.geom.Ellipse2D.Float(kx, ky, knob, knob));
            g.dispose();
        }
    }

    /** The design's small "back" arrow, drawn in the theme's ink colour. */
    private static final Icon BACK_ICON = new Icon() {
        @Override public int getIconWidth() { return 16; }
        @Override public int getIconHeight() { return 16; }
        @Override public void paintIcon(Component c, Graphics graphics, int x, int y) {
            Graphics2D g = Glass.aa(graphics);
            g.translate(x, y);
            g.setColor(Glass.ink());
            g.setStroke(new BasicStroke(2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.drawLine(3, 8, 13, 8);
            g.drawPolyline(new int[] {8, 3, 8}, new int[] {3, 8, 13}, 3);
            g.dispose();
        }
    };

    @Override public String footerHint() {
        return "Exports a .mrpack that the Krovex Launcher and the Modrinth App can import. Sign-ins never go in a pack.";
    }

    private static Component spacer(int height) { return Box.createVerticalStrut(height); }

    /** Body text in the theme font: bold = white, regular = the design's soft lavender (.sub). Long text ends in an ellipsis. */
    private static JLabel text(String value, float size, boolean bold) {
        JLabel label = new JLabel(value) {
            // a little slack: Swing measures text for the size slightly differently than it paints it on scaled screens
            @Override public Dimension getPreferredSize() {
                Dimension d = super.getPreferredSize();
                return isPreferredSizeSet() ? d : new Dimension(d.width + 4, d.height);
            }
        };
        label.putClientProperty("html.disable", true);
        label.setFont(Deck.sans(bold ? 500 : 400, size));
        label.setForeground(bold ? java.awt.Color.WHITE : Deck.text2());
        label.setMinimumSize(new Dimension(0, label.getPreferredSize().height));
        return label;
    }

    private static JLabel text(String value, float size, boolean bold, float alignment) {
        JLabel label = text(value, size, bold);
        label.setAlignmentX(alignment);
        label.setMaximumSize(new Dimension(Integer.MAX_VALUE, label.getPreferredSize().height));
        return label;
    }

    /** A paragraph that wraps to the page width (the explanation under the heading). */
    private static JComponent wrapped(String value, float size) {
        JTextArea area = new JTextArea(value) {
            @Override public Dimension getMaximumSize() { return new Dimension(Integer.MAX_VALUE, getPreferredSize().height); }
        };
        area.setLineWrap(true);
        area.setWrapStyleWord(true);
        area.setEditable(false);
        area.setFocusable(false);
        area.setOpaque(false);
        area.setBorder(null);
        area.setFont(Deck.sans(400, size));
        area.setForeground(Deck.text2());
        area.setAlignmentX(LEFT_ALIGNMENT);
        return area;
    }
}
