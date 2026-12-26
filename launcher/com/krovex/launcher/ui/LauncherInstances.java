package com.krovex.launcher.ui;

import com.krovex.launcher.model.Installation;
import com.krovex.launcher.ui.deck.*;

import javax.swing.*;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The Instances tab (design/launcher-deck/shots/instances.png): search, loader filter pills with counts, sort, grid /
 * list view, Import modpack, New instance, and one equal card per instance (Play / Open / star / menu). The primary
 * instance is pinned first with a ring. Right-click or the ••• button gives Open, Play, Settings, Export, Duplicate, Explore,
 * primary, folder and Delete. Sort and view are remembered (launcher-settings: instances.sort / instances.view).
 */
final class LauncherInstances extends JPanel implements DeckPage {
    /** What the page asks MainWindow to do. */
    interface Actions {
        void open(Installation instance);
        void play(Installation instance);
        void create();
        void importPack();
        void togglePrimary(Installation instance);
        /** An instance page tool: "settings", "export", "duplicate", "delete", "explore" (see InstancePage.runAction). */
        void action(Installation instance, String action);
    }

    private static final String[] SORTS = {"Last played", "Name", "Most played"};
    private static final Map<String, Integer> CONTENT = new ConcurrentHashMap<>();

    private final List<Installation> instances;
    private final String primaryId;
    private final LauncherPreferences prefs;
    private final Actions actions;
    private final DeckField search = new DeckField("Search instances", true);
    private final PillGroup loaders;
    private final PillGroup view;
    private final DeckButton sortButton;
    private final DeckButton importButton;
    private final DeckButton createButton;
    private final JPanel toolbar;
    private final DeckScroll.Body list = new DeckScroll.Body(new CardsLayout());
    private String loader = "all";
    private int sort;
    private boolean listView;
    private final List<JComponent> cards = new ArrayList<>();

    LauncherInstances(List<Installation> instances, String primaryId, LauncherPreferences prefs, Actions actions) {
        super(new BorderLayout());
        setOpaque(false);
        this.instances = instances;
        this.primaryId = primaryId;
        this.prefs = prefs;
        this.actions = actions;
        sort = Math.max(0, Arrays.asList(SORTS).indexOf(prefs.text("instances.sort", SORTS[0])));
        listView = "list".equals(prefs.text("instances.view", "grid"));

        add(new PageHead("Library", "Instances", "all your setups."), BorderLayout.NORTH);

        loaders = new PillGroup(40, key -> { loader = key; refresh(); });
        loaders.add("all", "All", null, Integer.toString(instances.size()));
        Arrays.stream(Installation.Loader.values())
                .filter(l -> instances.stream().anyMatch(i -> i.loader() == l))
                .sorted(Comparator.comparingLong((Installation.Loader l) -> instances.stream().filter(i -> i.loader() == l).count()).reversed())
                .forEach(l -> loaders.add(l.name(), loaderName(l), null,
                        Long.toString(instances.stream().filter(i -> i.loader() == l).count())));
        loaders.select("all");
        loaders.getAccessibleContext().setAccessibleName("Loader filter");
        view = new PillGroup(40, key -> { listView = "list".equals(key); remember("instances.view", key); refresh(); });
        view.add("grid", "", "grid", null).setToolTipText("Grid");
        view.add("list", "", "list", null).setToolTipText("List");
        view.select(listView ? "list" : "grid");
        view.getAccessibleContext().setAccessibleName("View");
        sortButton = new DeckButton("", Deck.Look.NORMAL, null).height(40).fontSize(13);
        sortButton.addActionListener(e -> sortMenu());
        sortButton.getAccessibleContext().setAccessibleName("Sort instances");
        importButton = new DeckButton("Import modpack", Deck.Look.NORMAL, actions::importPack).icon("down").height(40).fontSize(13);
        importButton.setToolTipText("Import a .mrpack or .krovexpack file");
        createButton = new DeckButton("New instance", Deck.Look.PRIMARY, actions::create).icon("plus").height(40).fontSize(13);
        search.width(300).height(40).onChange(this::refresh);
        search.setToolTipText("Search instances by name");
        toolbar = new JPanel(new ToolbarLayout());
        toolbar.setOpaque(false);
        for (JComponent c : new JComponent[] {search, loaders, sortButton, view, importButton, createButton}) toolbar.add(c);

        JPanel body = new JPanel(new BorderLayout(0, 16));
        body.setOpaque(false);
        body.setBorder(BorderFactory.createEmptyBorder(18, 0, 0, 0));
        JPanel bar = new JPanel(new BorderLayout());
        bar.setOpaque(false);
        bar.setBorder(BorderFactory.createEmptyBorder(0, Deck.PAD, 0, Deck.PAD));
        bar.add(toolbar);
        body.add(bar, BorderLayout.NORTH);
        body.add(DeckScroll.of(list), BorderLayout.CENTER);
        add(body, BorderLayout.CENTER);

        updateSortLabel();
        refresh();
        countContent();
        // Play buttons grey out while that instance is launching or running (same rule as Home's Launch game)
        boolean[] shown = {false};
        javax.swing.Timer watch = new javax.swing.Timer(400, null);
        watch.addActionListener(e -> {
            if (!isDisplayable()) { if (shown[0]) watch.stop(); return; }
            shown[0] = true;
            for (JComponent c : cards) if (c instanceof Card card) card.updatePlay();
        });
        watch.start();
    }

    @Override public String footerHint() {
        return "Primary instance is pinned first and starts from Home. Right-click a card for Settings, Export, Duplicate and Delete.";
    }

    String query() { return search.getText(); }

    /** Puts {@code text} in the search box and focuses it (typing in the header search lands here). */
    void search(String text) {
        search.setText(text);
        SwingUtilities.invokeLater(() -> {
            search.requestFocusInWindow();
            search.setCaretPosition(search.getText().length());
        });
    }

    private static String loaderName(Installation.Loader l) {
        return switch (l) {
            case VANILLA -> "Vanilla";
            case FABRIC -> "Fabric";
            case QUILT -> "Quilt";
            case FORGE -> "Forge";
            case NEOFORGE -> "NeoForge";
        };
    }

    private void remember(String key, String value) {
        Properties p = new Properties();
        p.setProperty(key, value);
        try { prefs.save(p); } catch (java.io.IOException ignored) { }
    }

    private void updateSortLabel() {
        sortButton.setText((toolbarTight ? "" : "Sort: ") + SORTS[sort]);
        sortButton.icon("chevron");
    }

    private boolean toolbarTight;

    private void sortMenu() {
        JPopupMenu menu = new com.krovex.launcher.ui.deck.DeckMenu();
        for (int i = 0; i < SORTS.length; i++) {
            int index = i;
            JMenuItem item = new JMenuItem((i == sort ? "✓  " : "     ") + SORTS[i]);
            item.addActionListener(e -> {
                sort = index;
                remember("instances.sort", SORTS[index]);
                updateSortLabel();
                toolbar.revalidate();
                refresh();
            });
            menu.add(item);
        }
        menu.show(sortButton, 0, sortButton.getHeight() + 6);
    }

    private void refresh() {
        String q = search.getText().strip().toLowerCase(Locale.ROOT);
        Comparator<Installation> order = switch (sort) {
            case 1 -> Comparator.comparing(Installation::name, String.CASE_INSENSITIVE_ORDER);
            case 2 -> Comparator.comparingLong(Installation::playtimeSeconds).reversed();
            default -> Comparator.comparingLong(Installation::lastPlayedEpochMs).reversed();
        };
        Comparator<Installation> pinned = Comparator.comparing((Installation i) -> !i.id().equals(primaryId)).thenComparing(order);
        List<Installation> shown = instances.stream()
                .filter(i -> q.isEmpty() || i.name().toLowerCase(Locale.ROOT).contains(q))
                .filter(i -> "all".equals(loader) || i.loader().name().equals(loader))
                .sorted(pinned).toList();
        list.removeAll();
        cards.clear();
        if (shown.isEmpty()) {
            JComponent empty = emptyCard(instances.isEmpty());
            cards.add(empty);
            list.add(empty);
        }
        for (Installation i : shown) {
            Card card = new Card(i, i.id().equals(primaryId), listView);
            cards.add(card);
            list.add(card);
        }
        list.revalidate();
        list.repaint();
    }

    private JComponent emptyCard(boolean none) {
        DeckCard card = new DeckCard(new BorderLayout(0, 14)).pad(26, 26, 26, 26);
        card.add(new LauncherHome.TitleLine(none ? "No instances" : "Nothing found", none ? "  yet." : "  for that search.", 20, Deck.muted()),
                BorderLayout.NORTH);
        card.add(DeckText.wrap(none ? "Make a new instance, or import a modpack you already have (.mrpack or .krovexpack)."
                : "Try another name, or pick All in the loader filter.", Deck.sans(400, 13), Deck.text2(), 3), BorderLayout.CENTER);
        if (none) {
            JPanel row = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 0));
            row.setOpaque(false);
            row.add(new DeckButton("New instance", Deck.Look.PRIMARY, actions::create).icon("plus").height(38));
            row.add(new DeckButton("Import modpack", Deck.Look.NORMAL, actions::importPack).icon("down").height(38));
            card.add(row, BorderLayout.SOUTH);
        }
        card.putClientProperty("deck.empty", true);
        return card;
    }

    /** Counts mods / resource packs / shader packs of every instance once, off the event thread. */
    private void countContent() {
        List<Installation> todo = instances.stream().filter(i -> !CONTENT.containsKey(i.id())).toList();
        if (todo.isEmpty()) return;
        Thread worker = new Thread(() -> {
            for (Installation i : todo) {
                int n = 0;
                for (Path dir : new Path[] {i.modsDirectory(), i.resourcePacksDirectory(), i.shaderPacksDirectory()}) {
                    if (dir == null || !Files.isDirectory(dir)) continue;
                    try (var files = Files.list(dir)) {
                        n += (int) files.filter(p -> !p.getFileName().toString().startsWith(".")).count();
                    } catch (Exception ignored) { }
                }
                CONTENT.put(i.id(), n);
            }
            SwingUtilities.invokeLater(list::repaint);
        }, "krovex-content-count");
        worker.setDaemon(true);
        worker.start();
    }

    static String lastPlayed(long epochMs) {
        if (epochMs <= 0) return "Never";
        LocalDate day = Instant.ofEpochMilli(epochMs).atZone(ZoneId.systemDefault()).toLocalDate();
        long days = ChronoUnit.DAYS.between(day, LocalDate.now());
        if (days <= 0) return "Today";
        if (days == 1) return "Yesterday";
        if (days < 7) return days + " days ago";
        return DateTimeFormatter.ofPattern("MMM d", Locale.ENGLISH).format(day);
    }

    // ------------------------------------------------------------------ the menu

    private void menu(Installation i, boolean primary, Component anchor, int x, int y) {
        JPopupMenu menu = new com.krovex.launcher.ui.deck.DeckMenu();
        item(menu, "Open", () -> actions.open(i));
        JMenuItem play = item(menu, "Play", () -> actions.play(i));
        play.setEnabled(!com.krovex.launcher.ui.screens.InstancePage.launchActive(i.id()));
        menu.addSeparator();
        item(menu, "Settings (name, colour, memory)", () -> actions.action(i, "settings"));
        item(menu, "Export modpack", () -> actions.action(i, "export"));
        JMenuItem duplicate = item(menu, "Duplicate", () -> actions.action(i, "duplicate"));
        duplicate.setEnabled(!com.krovex.launcher.ui.screens.InstancePage.launchActive(i.id())
                && !com.krovex.launcher.ui.screens.InstancePage.copying(i.id()));
        item(menu, "Explore mods", () -> actions.action(i, "explore"));
        item(menu, primary ? "Remove as primary" : "Set as primary", () -> actions.togglePrimary(i));
        item(menu, "Open folder", () -> {
            Thread.ofVirtual().start(() -> {
                boolean safe = com.krovex.launcher.launch.CrashLogCleaner.cleanAll(i.gameDirectory());
                String problem = safe ? null : com.krovex.launcher.ui.screens.InstancePage.UNCHECKED_LOG;
                try {
                    Files.createDirectories(i.gameDirectory());
                    Desktop.getDesktop().open(i.gameDirectory().toFile());
                } catch (Exception error) {
                    problem = "The folder could not be opened.";
                }
                String message = problem;
                if (message != null) SwingUtilities.invokeLater(() ->
                        JOptionPane.showMessageDialog(this, message, "Open folder", JOptionPane.WARNING_MESSAGE));
            });
        });
        menu.addSeparator();
        JMenuItem delete = item(menu, "Delete instance", () -> actions.action(i, "delete"));
        delete.setForeground(Deck.danger());
        delete.setEnabled(!com.krovex.launcher.ui.screens.InstancePage.launchActive(i.id()));
        menu.show(anchor, x, y);
    }

    private static JMenuItem item(JPopupMenu menu, String text, Runnable action) {
        JMenuItem item = new JMenuItem(text);
        item.addActionListener(e -> action.run());
        menu.add(item);
        return item;
    }

    // ------------------------------------------------------------------ one instance

    /** A grid card (or a list row): tile, name, chips, star + menu, stats, Play / Open. */
    private final class Card extends DeckCard {
        private final Installation instance;
        private final boolean primary, row;
        private final DeckTile tile;
        private final DeckText name;
        private final JPanel chips = new JPanel(new FlowLayout(FlowLayout.LEFT, 5, 0));
        private final DeckButton star, dots, play, open;
        private final Stats stats;

        Card(Installation i, boolean primary, boolean row) {
            super(null);
            this.instance = i;
            this.primary = primary;
            this.row = row;
            ring(primary).hoverable();
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            getAccessibleContext().setAccessibleName(i.name());
            tile = new DeckTile(row ? 40 : 48, row ? 11 : 12, null).instance(i);
            name = new DeckText(i.name(), Deck.sans(600, row ? 14.5f : 15.5f), Color.WHITE);
            name.setToolTipText(i.name());
            chips.setOpaque(false);
            chips.add(new DeckChip(i.loaderDisplayLabel()));
            chips.add(new DeckChip(i.minecraftVersion()));
            star = DeckButton.iconButton(primary ? "starFilled" : "star", primary ? "Remove as primary" : "Set as primary",
                    () -> actions.togglePrimary(i)).height(30);
            star.setForeground(primary ? Deck.c(Deck.L1) : Deck.text2());
            dots = DeckButton.iconButton("dots", "More for " + i.name(), null).height(30);
            dots.addActionListener(e -> menu(i, primary, dots, 0, dots.getHeight() + 6));
            play = new DeckButton("Play", primary ? Deck.Look.PRIMARY : Deck.Look.NORMAL, () -> actions.play(i))
                    .icon("play").height(36).fontSize(13).stretch();
            play.getAccessibleContext().setAccessibleName("Play " + i.name());
            open = new DeckButton("Open", Deck.Look.NORMAL, () -> actions.open(i)).height(36).fontSize(13).padX(18);
            open.getAccessibleContext().setAccessibleName("Open " + i.name());
            stats = new Stats(i, row);
            for (JComponent c : new JComponent[] {tile, name, chips, star, dots, stats, play, open}) add(c);
            MouseAdapter mouse = new MouseAdapter() {
                @Override public void mouseClicked(MouseEvent e) {
                    if (SwingUtilities.isLeftMouseButton(e)) actions.open(i);
                }
                @Override public void mouseReleased(MouseEvent e) {
                    if (!SwingUtilities.isRightMouseButton(e) && !e.isPopupTrigger()) return;
                    Point p = SwingUtilities.convertPoint(e.getComponent(), e.getPoint(), Card.this);
                    menu(i, primary, Card.this, p.x, p.y);
                }
            };
            for (Component c : new Component[] {this, tile, name, chips, stats}) c.addMouseListener(mouse);
            for (Component c : chips.getComponents()) c.addMouseListener(mouse);
            updatePlay();
        }

        void updatePlay() {
            boolean free = !com.krovex.launcher.ui.screens.InstancePage.launchActive(instance.id());
            if (play.isEnabled() != free) {
                play.setEnabled(free);
                play.setText(free ? "Play" : "Running");
            }
        }

        @Override public void doLayout() {
            int w = getWidth(), h = getHeight();
            if (!row) {
                tile.setBounds(18, 18, 48, 48);
                dots.setBounds(w - 18 - 30, 20, 30, 30);
                star.setBounds(w - 18 - 30 - 6 - 30, 20, 30, 30);
                int textW = star.getX() - 8 - 78;
                name.setBounds(78, 20, textW, 22);
                chips.setBounds(73, 46, textW + 5, 20);
                stats.setBounds(18, 84, w - 36, 58);
                int ow = open.getPreferredSize().width;
                open.setBounds(w - 18 - ow, h - 18 - 36, ow, 36);
                play.setBounds(18, h - 18 - 36, w - 36 - ow - 8, 36);
            } else {
                tile.setBounds(14, (h - 40) / 2, 40, 40);
                int x = w - 14;
                dots.setBounds(x - 30, (h - 30) / 2, 30, 30); x -= 36;
                int ow = open.getPreferredSize().width;
                open.setBounds(x - ow, (h - 36) / 2, ow, 36); x -= ow + 8;
                play.setBounds(x - 104, (h - 36) / 2, 104, 36); x -= 104 + 10;
                star.setBounds(x - 30, (h - 30) / 2, 30, 30); x -= 30 + 14;
                int statsW = w >= 1100 ? 390 : w >= 900 ? 300 : 0;
                stats.setBounds(x - statsW, 8, statsW, h - 16); x -= statsW + 12;
                stats.setVisible(statsW > 0);
                name.setBounds(66, 13, Math.max(40, x - 66), 22);
                chips.setBounds(61, 37, Math.max(40, x - 61), 20);
            }
        }

        @Override public Dimension getPreferredSize() { return new Dimension(380, row ? 70 : 211); }
    }

    /** Played / Last played / Content, split by hairlines (one line of mono values in the list view). */
    private static final class Stats extends JComponent {
        private final Installation instance;
        private final boolean row;

        Stats(Installation instance, boolean row) {
            this.instance = instance;
            this.row = row;
        }

        @Override protected void paintComponent(Graphics graphics) {
            Graphics2D g = Deck.aa(graphics);
            int w = getWidth(), h = getHeight();
            Integer content = CONTENT.get(instance.id());
            String[][] cells = {
                    {"Played", instance.playtimeSeconds() > 0 ? instance.formattedPlaytime().replace(" played", "") : "\u2014"},
                    {"Last played", lastPlayed(instance.lastPlayedEpochMs())},
                    {"Content", content == null ? "…" : content == 1 ? "1 item" : content + " items"}};
            if (!row) Deck.divider(g, 0, 0, w);
            float cw = w / 3f;
            for (int c = 0; c < 3; c++) {
                float x = c * cw + (c == 0 ? 0 : 14);
                if (c > 0) {
                    g.setColor(Deck.line());
                    g.fill(new java.awt.geom.Rectangle2D.Float(c * cw, row ? 6 : 14, 1, h - (row ? 12 : 16)));
                }
                float top = row ? 6 : 14;
                g.setFont(Deck.mono(400, 9.5f, .16f));
                g.setColor(Deck.muted());
                FontMetrics lm = g.getFontMetrics();
                g.drawString(cells[c][0].toUpperCase(Locale.ROOT), x, top + lm.getAscent());
                g.setFont(Deck.mono(500, 12.5f, 0));
                g.setColor(Color.WHITE);
                FontMetrics vm = g.getFontMetrics();
                String value = cells[c][1];
                float room = cw - (c == 0 ? 8 : 22);
                while (value.length() > 1 && vm.stringWidth(value) > room) value = value.substring(0, value.length() - 1);
                g.drawString(value, x, top + lm.getHeight() + 4 + vm.getAscent());
            }
            g.dispose();
        }
    }

    // ------------------------------------------------------------------ layouts

    /** Grid: as many 340+ px columns as fit (1-5), cards 211 high, gap 16; list: full-width 70 px rows, gap 10. */
    private final class CardsLayout implements LayoutManager {
        @Override public void addLayoutComponent(String name, Component comp) { }
        @Override public void removeLayoutComponent(Component comp) { }

        private int columns(int w) { return listView ? 1 : Math.max(1, Math.min(5, (w + 16) / (360 + 16))); }

        private int itemHeight(Component c) {
            if (c instanceof JComponent j && j.getClientProperty("deck.empty") != null) return Math.max(150, c.getPreferredSize().height);
            return listView ? 70 : 211;
        }

        @Override public Dimension preferredLayoutSize(Container p) {
            int w = Math.max(300, p.getWidth() - Deck.PAD * 2), cols = columns(w), n = p.getComponentCount();
            if (n == 0) return new Dimension(w, 0);
            int rows = (n + cols - 1) / cols, gap = listView ? 10 : 16;
            int h = n == 1 ? itemHeight(p.getComponent(0)) : rows * itemHeight(p.getComponent(0)) + (rows - 1) * gap;
            return new Dimension(w, h + 4 + 22);
        }

        @Override public Dimension minimumLayoutSize(Container p) { return preferredLayoutSize(p); }

        @Override public void layoutContainer(Container p) {
            int w = p.getWidth() - Deck.PAD * 2, cols = columns(w), gap = listView ? 10 : 16;
            float cw = (w - (cols - 1) * gap) / (float) cols;
            for (int i = 0; i < p.getComponentCount(); i++) {
                Component c = p.getComponent(i);
                int r = i / cols, col = i % cols, ih = itemHeight(c);
                int x = Deck.PAD + Math.round(col * (cw + gap));
                int x2 = Deck.PAD + Math.round(col * (cw + gap) + cw);
                c.setBounds(x, 4 + r * (ih + gap), (c instanceof Card) ? x2 - x : w, ih);
            }
        }
    }

    /**
     * Search + loader pills on the left, Sort / view / Import / New instance on the right. When the row is too narrow,
     * the search box narrows, Sort drops its "Sort:" word, Import becomes an icon, and at last the right group moves
     * onto a second row.
     */
    private final class ToolbarLayout implements LayoutManager {
        private boolean twoRows;

        @Override public void addLayoutComponent(String name, Component comp) { }
        @Override public void removeLayoutComponent(Component comp) { }

        private int rightWidth() {
            return sortButton.getPreferredSize().width + 10 + view.getPreferredSize().width + 10
                    + importButton.getPreferredSize().width + 10 + createButton.getPreferredSize().width;
        }

        private void fit(int w) {
            boolean tight = false;
            importButton.setText("Import modpack");
            search.width(300);
            int left = 300 + 10 + loaders.getPreferredSize().width;
            if (left + 24 + rightWidth() > w) {
                tight = true;
                int s = Math.max(170, 300 - (left + 24 + rightWidth() - w));
                search.width(s);
                left = s + 10 + loaders.getPreferredSize().width;
            }
            if (tight != toolbarTight) { toolbarTight = tight; updateSortLabel(); }
            if (left + 24 + rightWidth() > w) {
                importButton.setText("");
                importButton.setToolTipText("Import modpack");
            }
            twoRows = left + 24 + rightWidth() > w;
            if (twoRows) {
                // on its own row the right group has room again: full labels back
                importButton.setText("Import modpack");
                if (toolbarTight) { toolbarTight = false; updateSortLabel(); }
                search.width(Math.max(170, Math.min(300, w - 10 - loaders.getPreferredSize().width)));
            }
        }

        @Override public Dimension preferredLayoutSize(Container p) {
            int w = p.getWidth();
            if (w <= 0 && p.getParent() != null) {
                Insets in = p.getParent().getInsets();
                w = p.getParent().getWidth() - in.left - in.right;
            }
            if (w <= 0) w = 1200;
            fit(w);
            return new Dimension(600, twoRows ? 90 : 40);
        }

        @Override public Dimension minimumLayoutSize(Container p) { return preferredLayoutSize(p); }

        @Override public void layoutContainer(Container p) {
            int w = p.getWidth();
            boolean before = twoRows;
            fit(w);
            if (before != twoRows) SwingUtilities.invokeLater(p::revalidate);
            int sw = search.getPreferredSize().width;
            search.setBounds(0, 0, sw, 40);
            Dimension lp = loaders.getPreferredSize();
            loaders.setBounds(sw + 10, 0, Math.min(lp.width, w - sw - 10), 40);
            int y = twoRows ? 50 : 0, x = w;
            for (JComponent c : new JComponent[] {createButton, importButton, view, sortButton}) {
                int cw = c.getPreferredSize().width;
                c.setBounds(x - cw, y, cw, 40);
                x -= cw + 10;
            }
        }
    }

    /** The Explore tab when there is no instance yet: one card asking for an instance first. */
    static JComponent emptyExplore(Runnable create, JComponent types) {
        final class Page extends JPanel implements DeckPage {
            Page() { super(new BorderLayout()); setOpaque(false); }
            @Override public String footerHint() { return "Explore adds mods, packs and shaders to an instance."; }
        }
        Page page = new Page();
        PageHead head = new PageHead("Modrinth", "Explore", "mods for your instances.");
        head.right().add(types);                                   // Modpacks works without an instance
        page.add(head, BorderLayout.NORTH);
        JPanel holder = new JPanel(new GridBagLayout());
        holder.setOpaque(false);
        DeckCard card = new DeckCard(new BorderLayout(0, 14)).pad(26, 28, 26, 28);
        card.add(new LauncherHome.TitleLine("Make an instance", "  first.", 20, Deck.muted()), BorderLayout.NORTH);
        card.add(DeckText.wrap("Mods, resource packs and shaders go into an instance. Make one, or pick Modpacks above.",
                Deck.sans(400, 13), Deck.text2(), 3), BorderLayout.CENTER);
        JPanel row = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        row.setOpaque(false);
        row.add(new DeckButton("New instance", Deck.Look.PRIMARY, create).icon("plus").height(38));
        card.add(row, BorderLayout.SOUTH);
        card.setPreferredSize(new Dimension(460, 190));
        holder.add(card);
        page.add(holder, BorderLayout.CENTER);
        return page;
    }

    /** The Explore tab: asks which instance the mods go into (or to make a new one) before opening Modrinth. */
    static JComponent explorePicker(List<Installation> all, String primaryId, java.util.function.Consumer<Installation> pick, Runnable create, JComponent types) {
        final class Page extends JPanel implements DeckPage {
            Page() { super(new BorderLayout()); setOpaque(false); }
            @Override public String footerHint() { return "Pick where Explore installs to."; }
        }
        Page page = new Page();
        PageHead head = new PageHead("Modrinth", "Explore", "pick the instance it installs into.");
        head.right().add(types);                                   // Mods / Resource packs / Shaders / Modpacks
        page.add(head, BorderLayout.NORTH);
        JPanel holder = new JPanel(new GridBagLayout());
        holder.setOpaque(false);
        DeckCard card = new DeckCard(new BorderLayout(0, 14)).pad(26, 28, 26, 28);
        card.add(new LauncherHome.TitleLine("Install into", "  which instance?", 20, Deck.muted()), BorderLayout.NORTH);
        JPanel list = new JPanel();
        list.setOpaque(false);
        list.setLayout(new BoxLayout(list, BoxLayout.Y_AXIS));
        List<Installation> sorted = new ArrayList<>(all);
        sorted.sort(Comparator.comparingLong(Installation::lastPlayedEpochMs).reversed());
        for (Installation i : sorted) {
            String line = i.name() + "   " + i.minecraftVersion() + " \u00b7 " + i.loader();
            DeckButton b = new DeckButton(line, Deck.Look.NORMAL, () -> pick.accept(i)).height(40).stretch();
            b.setAlignmentX(Component.LEFT_ALIGNMENT);
            b.setMaximumSize(new Dimension(Integer.MAX_VALUE, 40));
            list.add(b);
            list.add(Box.createVerticalStrut(6));
        }
        JScrollPane scroll = new JScrollPane(list, ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED, ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.setOpaque(false);
        scroll.getViewport().setOpaque(false);
        scroll.getVerticalScrollBar().setUnitIncrement(22);
        card.add(scroll, BorderLayout.CENTER);
        JPanel row = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        row.setOpaque(false);
        row.add(new DeckButton("New instance", Deck.Look.PRIMARY, create).icon("plus").height(38));
        card.add(row, BorderLayout.SOUTH);
        card.setPreferredSize(new Dimension(520, Math.min(430, 150 + 46 * sorted.size())));
        holder.add(card);
        page.add(holder, BorderLayout.CENTER);
        return page;
    }
}
