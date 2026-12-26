package com.krovex.launcher.ui.screens;

import com.krovex.launcher.launch.GameLauncher;
import com.krovex.launcher.launch.LaunchSession;
import com.krovex.launcher.model.Installation;
import com.krovex.launcher.model.InstallationStore;
import com.krovex.launcher.model.InstalledContentScanner;
import com.krovex.launcher.model.MicrosoftAccount;
import com.krovex.launcher.ui.Glass;
import com.krovex.launcher.ui.LauncherPreferences;
import com.krovex.launcher.ui.LauncherStyle;
import com.krovex.launcher.ui.LauncherVariant;
import com.krovex.launcher.ui.QuickPlay;
import com.krovex.launcher.ui.ServerList;
import com.krovex.launcher.ui.components.InstanceLogo;
import com.krovex.launcher.ui.deck.Deck;
import com.krovex.launcher.ui.deck.DeckButton;
import com.krovex.launcher.ui.deck.DeckCard;
import com.krovex.launcher.ui.deck.DeckChip;
import com.krovex.launcher.ui.deck.DeckComponent;
import com.krovex.launcher.ui.deck.DeckField;
import com.krovex.launcher.ui.deck.DeckIcons;
import com.krovex.launcher.ui.deck.DeckPage;
import com.krovex.launcher.ui.deck.DeckScroll;
import com.krovex.launcher.ui.deck.DeckText;
import com.krovex.launcher.ui.deck.DeckTile;
import com.krovex.launcher.ui.deck.PillGroup;
import com.krovex.theme.KrovexTheme;
import com.krovex.theme.ThemeStore;

import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Composite;
import java.awt.Container;
import java.awt.Cursor;
import java.awt.Desktop;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Frame;
import java.awt.GradientPaint;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.KeyboardFocusManager;
import java.awt.LayoutManager;
import java.awt.LayoutManager2;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.datatransfer.DataFlavor;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.DataInputStream;
import java.io.File;
import java.io.IOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.swing.AbstractCellEditor;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.ButtonGroup;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JRootPane;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JToggleButton;
import javax.swing.KeyStroke;
import javax.swing.RowSorter;
import javax.swing.SortOrder;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.Icon;
import javax.swing.TransferHandler;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.TableCellEditor;
import javax.swing.table.TableCellRenderer;
import javax.swing.table.TableColumn;

/**
 * One instance in the deck look (design/launcher-deck shots/instance.png and worlds.png): a full-width header card
 * (tile, "<- Instances", name, chips, stats, Settings, More, Play), a sub-tab row (Content / Files / Worlds / Logs /
 * Share, disk size, Open folder) and the tab body. Content = toolbar (search, type filters, Add files, Explore), the
 * Modpack content and updates strips and the full-width table. The same source serves the public build (Microsoft
 * account required to play) and the offline test build ("Play offline"), told apart by {@link LauncherVariant}.
 */
public final class InstancePage extends JPanel implements DeckPage {
    private final KrovexTheme theme;
    private final Installation installation;
    private final LauncherPreferences preferences;
    private final InstallationStore installationStore;
    private final ThemeStore themeStore;
    private final InstalledContentScanner scanner = new InstalledContentScanner();
    private final Supplier<MicrosoftAccount> activeAccountSupplier;
    private final Path krovexHome;
    private final Runnable onInstanceChanged;
    private final Consumer<Installation> onDeleted;
    private record ActiveLaunch(LaunchSession session, String status) {}
    private MicrosoftAccount launchAccount;
    private boolean launchRetried;
    /** The server this launch joins at once (Servers tab, desktop icon), or null. */
    private String launchServer;
    private static final Map<String, ActiveLaunch> ACTIVE_LAUNCHES = new HashMap<>();
    /** When each instance's current launch began: crash files newer than this belong to it. */
    private static final Map<String, Long> LAUNCH_STARTED = new HashMap<>();
    /**
     * Content changes waiting for the game to close (per instance): Minecraft keeps every mod file open while it runs,
     * so Windows refuses to move, rename or recycle them until it closes. Each returns true when it worked.
     */
    private static final Map<String, List<java.util.function.BooleanSupplier>> AFTER_GAME = new HashMap<>();
    /** Disk use per instance (measured in the background, kept a minute so reopening the page is instant). */
    private static final Map<String, long[]> DISK = new java.util.concurrent.ConcurrentHashMap<>();
    private final javax.swing.Timer launchUiTimer = new javax.swing.Timer(400, event -> {
        if (isShowing()) refreshLaunchButtons();
    });
    private boolean showingLaunchStatus;
    private java.awt.Frame launcherWindow;
    // header card
    private JPanel headerCard;
    private DeckTile tile;
    private DeckText nameText;
    private JPanel chipRow;
    private Stats stats;
    private DeckButton playButton, stopButton, settingsButton, moreButton;
    private Runnable backAction = () -> { };
    private java.util.function.BooleanSupplier isPrimary;
    private Runnable togglePrimary;
    private final StatusLine statusLabel = new StatusLine();
    // sub tabs
    private PillGroup subTabs;
    private final java.awt.CardLayout tabCards = new java.awt.CardLayout();
    private final JPanel tabBody = new JPanel(tabCards);
    private String currentTab = "content";
    private DeckText diskText;
    // content tab
    private JTable contentTable;
    private List<InstalledContentScanner.ContentEntry> scannedContent = List.of();
    private final Map<InstalledContentScanner.ContentEntry, Path> contentPaths = new HashMap<>();
    private final Map<String, String> displayNames = new HashMap<>();
    private ContentTableModel tableModel;
    private final java.awt.CardLayout contentLayout = new java.awt.CardLayout();
    private final JPanel contentBody = new JPanel(contentLayout);
    private final java.awt.CardLayout screens = new java.awt.CardLayout();
    private final JPanel workspace = new JPanel(screens);
    private ExplorePanel explore;
    private JPanel north;

    /**
     * Switches the workspace card. Explore has its own page head, so the instance header hides while it shows
     * (it gets the space edge to edge) and the footer takes Explore's hint.
     */
    private void showCard(String name) {
        screens.show(workspace, name);
        boolean exploring = "explore".equals(name);
        if (north != null) north.setVisible(!exploring);
        com.krovex.launcher.ui.DeckShell shell = (com.krovex.launcher.ui.DeckShell) SwingUtilities.getAncestorOfClass(com.krovex.launcher.ui.DeckShell.class, this);
        if (shell != null) shell.setHint(exploring && explore != null ? explore.footerHint() : footerHint());
        revalidate();
        repaint();
    }
    private JPanel instanceSettings;
    private InstalledContentScanner.Category activeFilter;
    private DeckField searchField;
    private PillGroup filters;
    private JPanel filterHolder;
    private boolean filtersHaveOther;
    // mod update checker (Content tab): the results live in ModUpdates.State so a rebuilt page keeps them
    private final ModUpdates.State updateState;
    private final Runnable updatesListener = this::updatesChanged;
    private DeckButton checkUpdatesButton, updateAllButton, undoUpdateButton;
    private Strip updatesStrip;
    // imported modpack: its files and the player's own additions are listed one half at a time
    private ModpackRecord.Pack modpack;
    private boolean viewingModpack;
    private Strip modpackStrip;
    private DeckButton viewModpackButton, updatePackButton;
    // a pack from Modrinth: its newer version, asked at most every 30 minutes and kept while the launcher runs
    private static final Map<String, PackCheck> PACK_CHECKS = new java.util.concurrent.ConcurrentHashMap<>();
    // the pack was updated or put back since the last look at its files: nothing says they are up to date
    private static final java.util.Set<String> PACK_CHANGED = java.util.concurrent.ConcurrentHashMap.newKeySet();
    private record PackCheck(long time, ModrinthPacks.PackUpdate update) { }
    // worlds tab
    private List<World> worlds = List.of();
    private ListCard worldsList;
    private DeckField worldSearch;
    private PillGroup worldModes;
    private JPanel worldModeHolder;
    private String worldMode = "all";
    private Strip storageStrip;
    private final java.awt.CardLayout worldsLayout = new java.awt.CardLayout();
    private final JPanel worldsBody = new JPanel(worldsLayout);
    // servers tab
    private ListCard serversList;
    private DeckField serverAddress;
    private DeckText serverNote;
    private final java.awt.CardLayout serversLayout = new java.awt.CardLayout();
    private final JPanel serversBody = new JPanel(serversLayout);
    private ListCard filesList, logsList;
    private final TransferHandler fileDrop = new FileDrop();

    public InstancePage(Installation installation, KrovexTheme theme, InstallationStore installationStore, ThemeStore themeStore, Path krovexHome, Supplier<MicrosoftAccount> activeAccountSupplier, Runnable onInstanceChanged, Consumer<Installation> onDeleted, LauncherPreferences preferences) {
        this.installation = installation;
        this.updateState = ModUpdates.state(installation.id());
        this.preferences = preferences;
        this.theme = theme;
        this.installationStore = installationStore;
        this.themeStore = themeStore;
        this.krovexHome = krovexHome;
        this.activeAccountSupplier = activeAccountSupplier;
        this.onInstanceChanged = onInstanceChanged;
        this.onDeleted = onDeleted;
        setLayout(new BorderLayout());
        setOpaque(false);
        setBorder(BorderFactory.createEmptyBorder(0, Deck.PAD, 14, Deck.PAD));
        north = clear(new JPanel(new BorderLayout()));
        north.setBorder(BorderFactory.createEmptyBorder(0, 0, 16, 0));
        north.add(header());
        add(north, BorderLayout.NORTH);

        subTabs = new PillGroup(40, this::showTab);
        subTabs.getAccessibleContext().setAccessibleName("Instance pages");
        tabBody.setOpaque(false);
        subTabs.add("content", "Content", "box", null);
        tabBody.add(contentArea(), "content");
        if (preferences.flag("tabs.files", true)) {
            subTabs.add("files", "Files", "folder", null);
            tabBody.add(filesArea(), "files");
        }
        if (preferences.flag("tabs.worlds", true)) {
            subTabs.add("worlds", "Worlds", "globe", null);
            tabBody.add(worldsArea(), "worlds");
        }
        if (preferences.flag("tabs.servers", true)) {
            subTabs.add("servers", "Servers", "friends", null);
            tabBody.add(serversArea(), "servers");
        }
        if (preferences.flag("tabs.screenshots", false)) {
            subTabs.add("screenshots", "Screenshots", "window", null);
            tabBody.add(screenshotsArea(), "screenshots");
        }
        subTabs.add("logs", "Logs", "type", null);
        tabBody.add(logsArea(), "logs");
        subTabs.add("share", "Share", "link", null);
        tabBody.add(emptyCard("link", "Share this instance",
                "Export a modpack that others can import into Krovex or the Modrinth App.",
                new DeckButton("Export modpack", Deck.Look.PRIMARY, this::showExportDialog).icon("download").height(40).fontSize(13.5f)), "share");
        subTabs.select("content");

        JPanel instanceView = clear(new JPanel(new BorderLayout(0, 16)));
        instanceView.add(subTabRow(), BorderLayout.NORTH);
        instanceView.add(tabBody, BorderLayout.CENTER);
        workspace.setOpaque(false);
        contentBody.setOpaque(false);
        workspace.add(instanceView, "instance");
        add(workspace, BorderLayout.CENTER);
        setTransferHandler(fileDrop);
        refreshTable();
        measureDisk();
        if (worldsList != null) loadWorlds();
        if (serversList != null) loadServers();
    }

    @Override public String footerHint() {
        return "Drop mods, resource packs or shaders anywhere on this page to add them to the instance.";
    }

    // ------------------------------------------------------------------ header card

    private JComponent header() {
        headerCard = new DeckCard(null);
        tile = DeckTile.logo(60, 15).instance(installation);
        tile.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        tile.setToolTipText("Change this instance's icon");
        tile.getAccessibleContext().setAccessibleName("Change instance icon");
        tile.addMouseListener(new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent e) { if (SwingUtilities.isLeftMouseButton(e)) showIconEditor(); }
        });
        BackLink back = new BackLink("Instances", () -> backAction.run());
        nameText = new DeckText(installation.name(), Deck.sans(500, 21, -.025f), Color.WHITE);
        nameText.setToolTipText(installation.name());
        chipRow = clear(new JPanel());
        chipRow.setLayout(new BoxLayout(chipRow, BoxLayout.X_AXIS));
        rebuildChips();
        stats = new Stats();
        settingsButton = new DeckButton("Settings", Deck.Look.NORMAL, this::showInstanceSettings).icon("gear").height(40);
        settingsButton.setToolTipText("Name, colour and memory of this instance");
        moreButton = DeckButton.iconButton("dots", "More: export, duplicate, link modpack, delete", null);
        moreButton.height(40);
        moreButton.addActionListener(event -> showMoreMenu(moreButton));
        playButton = new DeckButton("Play", Deck.Look.PRIMARY, this::handlePlay).icon("play").height(44).fontSize(14).minWidth(148);
        stopButton = new DeckButton("Stop", Deck.Look.NORMAL, this::stopLaunch).icon("close").height(40);
        stopButton.setToolTipText("Stop Minecraft");
        for (JComponent c : new JComponent[] {tile, back, nameText, chipRow, stats, settingsButton, moreButton, stopButton, playButton}) {
            headerCard.add(c);
        }
        headerCard.setLayout(new HeaderLayout(back));
        refreshLaunchButtons();
        return headerCard;
    }

    private void rebuildChips() {
        chipRow.removeAll();
        if (isPrimary != null) {
            boolean primary = isPrimary.getAsBoolean();
            DeckChip star = primary ? new DeckChip("Primary").caps().accent().icon("starFilled")
                    : new DeckChip("Set primary").caps().icon("star");
            star.setToolTipText(primary ? "Remove this instance from Home" : "Use this instance on Home");
            star.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            star.getAccessibleContext().setAccessibleName(primary ? "Primary instance" : "Set as primary instance");
            star.addMouseListener(new MouseAdapter() {
                @Override public void mouseClicked(MouseEvent e) {
                    if (togglePrimary != null) togglePrimary.run();
                    SwingUtilities.invokeLater(() -> { rebuildChips(); headerCard.revalidate(); headerCard.repaint(); });
                }
            });
            chipRow.add(star);
            chipRow.add(Box.createHorizontalStrut(5));
        }
        chipRow.add(new DeckChip(installation.loaderDisplayLabel()));
        chipRow.add(Box.createHorizontalStrut(5));
        chipRow.add(new DeckChip(installation.minecraftVersion()));
        chipRow.revalidate();
        chipRow.repaint();
    }

    /** Lays out the header card: tile, name block, stats (they drop columns when narrow), Settings, More, Stop, Play. */
    private final class HeaderLayout implements LayoutManager {
        private final BackLink back;
        HeaderLayout(BackLink back) { this.back = back; }
        @Override public void addLayoutComponent(String name, Component comp) { }
        @Override public void removeLayoutComponent(Component comp) { }
        @Override public Dimension preferredLayoutSize(Container parent) { return new Dimension(600, 96); }
        @Override public Dimension minimumLayoutSize(Container parent) { return new Dimension(300, 96); }
        @Override public void layoutContainer(Container parent) {
            int w = parent.getWidth(), h = parent.getHeight();
            boolean compact = w < 1020;
            String wantSettings = compact ? "" : "Settings";
            if (!wantSettings.equals(settingsButton.getText())) settingsButton.setText(wantSettings);
            playButton.minWidth(compact ? 116 : 148);
            int x = 18;
            tile.setBounds(x, (h - 60) / 2, 60, 60);
            x += 60 + 18;
            int nameW = compact ? 190 : 250;
            int blockH = 14 + 6 + 26 + 8 + 20, y0 = (h - blockH) / 2;
            Dimension bp = back.getPreferredSize();
            back.setBounds(x, y0, bp.width, 14);
            nameText.setBounds(x, y0 + 20, nameW, 26);
            int chipsW = chipRow.getPreferredSize().width;
            chipRow.setBounds(x, y0 + 54, chipsW, 20);
            int blockW = Math.max(nameW, chipsW);
            int right = w - 18;
            Dimension pp = playButton.getPreferredSize();
            playButton.setBounds(right - pp.width, (h - 44) / 2, pp.width, 44);
            right -= pp.width + 10;
            if (stopButton.isVisible()) {
                Dimension sp = stopButton.getPreferredSize();
                stopButton.setBounds(right - sp.width, (h - 40) / 2, sp.width, 40);
                right -= sp.width + 10;
            }
            moreButton.setBounds(right - 40, (h - 40) / 2, 40, 40);
            right -= 40 + 10;
            Dimension gp = settingsButton.getPreferredSize();
            settingsButton.setBounds(right - gp.width, (h - 40) / 2, gp.width, 40);
            right -= gp.width + 18;
            int sx = x + blockW + 18;
            stats.setBounds(sx, (h - 52) / 2, Math.max(0, right - sx), 52);
        }
    }

    /** The "<- INSTANCES" eyebrow above the name: goes back to where the page was opened from. */
    private static final class BackLink extends DeckComponent {
        private final String label;
        private boolean hover;
        BackLink(String label, Runnable action) {
            this.label = label.toUpperCase(Locale.ROOT);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setToolTipText("Back to " + label.toLowerCase(Locale.ROOT));
            getAccessibleContext().setAccessibleName("Back to " + label.toLowerCase(Locale.ROOT));
            setFocusable(true);
            addMouseListener(new MouseAdapter() {
                @Override public void mouseEntered(MouseEvent e) { hover = true; repaint(); }
                @Override public void mouseExited(MouseEvent e) { hover = false; repaint(); }
                @Override public void mouseClicked(MouseEvent e) { action.run(); }
            });
            registerKeyboardAction(e -> action.run(), KeyStroke.getKeyStroke("ENTER"), WHEN_FOCUSED);
            registerKeyboardAction(e -> action.run(), KeyStroke.getKeyStroke("SPACE"), WHEN_FOCUSED);
        }
        private Font font() { return Deck.mono(400, 10, .20f); }
        @Override public Dimension getPreferredSize() { return new Dimension(getFontMetrics(font()).stringWidth(label) + 16, 14); }
        @Override protected void paintComponent(Graphics graphics) {
            Graphics2D g = Deck.aa(graphics);
            Color ink = hover || com.krovex.launcher.ui.deck.Focus.ring(this) ? Deck.c(Deck.L1) : Deck.muted();
            DeckIcons.paint(g, "arrowLeft", 0, (getHeight() - 10) / 2f, 10, ink, 1.8f);
            Deck.centredText(g, label, font(), ink, 15, 0, getHeight());
            g.dispose();
        }
    }

    /** Played / Last played / Content / Updates in equal columns split by hairlines; columns drop when too narrow. */
    private final class Stats extends DeckComponent {
        Stats() { getAccessibleContext().setAccessibleName("Instance stats"); }

        private List<String[]> cells() {
            List<String[]> out = new ArrayList<>();
            if (preferences.flag("instance.playtime", true)) {
                out.add(new String[] {"Played", installation.playtimeSeconds() > 0
                        ? installation.formattedPlaytime().replace(" played", "") : "\u2014", "played"});
            }
            out.add(new String[] {"Last played", lastPlayed(installation.lastPlayedEpochMs()), "last"});
            int n = scannedContent.size();
            out.add(new String[] {"Content", n == 1 ? "1 item" : n + " items", "content"});
            int updates = updateState.updates.size();
            String u = updateState.checking ? "checking" : updates > 0 ? updates + " ready"
                    : checkedAt() > 0 ? "up to date" : "\u2014";
            out.add(new String[] {"Updates", u, updates > 0 ? "warn" : "updates"});
            return out;
        }

        @Override protected void paintComponent(Graphics graphics) {
            Graphics2D g = Deck.aa(graphics);
            List<String[]> cells = cells();
            Font label = Deck.mono(400, 9.5f, .18f), value = Deck.mono(400, 14, 0);
            FontMetrics lm = g.getFontMetrics(label), vm = g.getFontMetrics(value);
            // drop columns that do not fit: Content first (the Content tab shows the count), then Updates
            String[] dropOrder = {"content", "updates", "warn", "last"};
            int d = 0;
            while (cells.size() > 1 && need(cells, lm, vm) > getWidth()) {
                String key = dropOrder[Math.min(d++, dropOrder.length - 1)];
                if (!cells.removeIf(c -> c[2].equals(key)) && d >= dropOrder.length) cells.remove(cells.size() - 1);
            }
            if (cells.isEmpty() || need(cells, lm, vm) > getWidth()) { g.dispose(); return; }
            float cw = getWidth() / (float) cells.size(), h = getHeight();
            for (int i = 0; i < cells.size(); i++) {
                float x = i * cw;
                g.setColor(Deck.line());
                g.fill(new java.awt.geom.Rectangle2D.Float(x, 0, 1, h));
                String[] c = cells.get(i);
                g.setFont(label);
                g.setColor(Deck.muted());
                g.drawString(c[0].toUpperCase(Locale.ROOT), x + 16, 9 + lm.getAscent());
                g.setFont(value);
                g.setColor("warn".equals(c[2]) ? Deck.warn() : Color.WHITE);
                g.drawString(fit(c[1], vm, (int) cw - 24), x + 16, 9 + lm.getHeight() + 6 + vm.getAscent());
            }
            g.dispose();
        }

        private int need(List<String[]> cells, FontMetrics lm, FontMetrics vm) {
            int widest = 0;
            for (String[] c : cells) widest = Math.max(widest, Math.max(lm.stringWidth(c[0].toUpperCase(Locale.ROOT)), vm.stringWidth(c[1])));
            return cells.size() * (widest + 30);
        }
    }

    /** One line of status text (launch progress, messages) with a small dot; full text in the tooltip. */
    private final class StatusLine extends DeckComponent {
        private String text = " ";
        void setText(String value) {
            text = value == null ? " " : value;
            setToolTipText(text.isBlank() ? null : text);
            getAccessibleContext().setAccessibleName(text);
            repaint();
        }
        String getText() { return text; }
        @Override public Dimension getPreferredSize() { return new Dimension(200, 20); }
        @Override public Dimension getMinimumSize() { return new Dimension(0, 20); }
        @Override public Dimension getMaximumSize() { return new Dimension(Integer.MAX_VALUE, 20); }
        @Override protected void paintComponent(Graphics graphics) {
            if (text.isBlank() || getWidth() < 30) return;
            Graphics2D g = Deck.aa(graphics);
            boolean running = ACTIVE_LAUNCHES.containsKey(installation.id());
            Deck.dot(g, 6, getHeight() / 2f, 6, running ? Deck.live() : Deck.c(Deck.L2));
            Font f = Deck.sans(400, 12.5f);
            Deck.centredText(g, fit(text, g.getFontMetrics(f), getWidth() - 18), f, Deck.text2(), 16, 0, getHeight());
            g.dispose();
        }
    }

    public void setBackAction(Runnable action) {
        backAction = action == null ? () -> { } : action;
    }

    public void setPrimaryAction(java.util.function.BooleanSupplier isPrimary, Runnable toggle) {
        this.isPrimary = isPrimary;
        this.togglePrimary = toggle;
        rebuildChips();
        headerCard.revalidate();
    }

    public void triggerPlay() {
        this.handlePlay();
    }

    /**
     * Opens one of the page's own tools, for the launcher shell (Explore tab, the Instances tab's card menu). Call it
     * after the page is on screen. Actions: "explore" (Modrinth browser), "settings" (rename, colour, memory),
     * "export" (Export modpack), "duplicate" (asks for a name), "delete" (asks first), "link" (Link a modpack file).
     * Unknown names do nothing.
     * Keep this method when restyling the page: MainWindow and LauncherInstances call it.
     */
    public void runAction(String action) {
        if (action != null && action.startsWith("explore:")) {            // Explore on a type ("explore:SHADER")
            browseMods();
            explore.showType(action.substring("explore:".length()));
            return;
        }
        switch (action == null ? "" : action) {
            case "explore" -> browseMods();
            case "settings" -> showInstanceSettings();
            case "export" -> showExportDialog();
            case "duplicate" -> showDuplicate();
            case "delete" -> { if (!ACTIVE_LAUNCHES.containsKey(installation.id())) confirmAndDelete(); }
            case "link" -> { if (ModpackRecord.read(installation.gameDirectory()) == null) linkModpack(); }
            default -> { }
        }
    }

    private Consumer<String> backgroundFailure;

    /**
     * Starts the game while this page is NOT on screen (Play from Home), so the launcher stays where it is.
     * Returns false when nothing started (e.g. no Microsoft account): the caller then opens the page to explain.
     * A launch that fails later calls {@code onFailure} with the message.
     */
    public boolean playInBackground(java.awt.Frame window, Consumer<String> onFailure) {
        launcherWindow = window;
        backgroundFailure = onFailure;
        handlePlay();
        return ACTIVE_LAUNCHES.containsKey(installation.id());
    }

    public void showStatus(String text) {
        statusLabel.setText(text);
    }

    /** True while this instance is launching or running (its Play button is greyed out then). */
    public static boolean launchActive(String installationId) {
        return ACTIVE_LAUNCHES.containsKey(installationId);
    }

    /** Its launch began a moment ago. */
    public static boolean justLaunched(String installationId) {
        Long at = LAUNCH_STARTED.get(installationId);
        return at != null && System.currentTimeMillis() - at < 20_000;
    }

    /** True while any instance is still preparing (downloads, Java, files): closing the launcher then would cancel it. */
    public static boolean anyLaunchPreparing() {
        for (ActiveLaunch launch : ACTIVE_LAUNCHES.values()) {
            if (!launch.session().isStopping() && !launch.status().startsWith("Running")) return true;
        }
        return false;
    }

    @Override public void addNotify() {
        super.addNotify();
        if (SwingUtilities.getWindowAncestor(this) instanceof java.awt.Frame frame) launcherWindow = frame;
        refreshLaunchButtons();
        if (ACTIVE_LAUNCHES.containsKey(installation.id())) launchUiTimer.start();
        if (!updateState.listeners.contains(updatesListener)) updateState.listeners.add(updatesListener);
        updatesChanged();
        maybeAutoCheck();
        // text sizes measured while the page was built (before it had a screen) can differ from the real ones
        SwingUtilities.invokeLater(() -> { forgetSizes(this); revalidate(); repaint(); });
    }

    private static void forgetSizes(Component c) {
        c.invalidate();
        if (c instanceof Container k) for (Component child : k.getComponents()) forgetSizes(child);
    }

    @Override public void removeNotify() {
        updateState.listeners.remove(updatesListener);
        launchUiTimer.stop();
        super.removeNotify();
    }

    private void refreshLaunchButtons() {
        ActiveLaunch launch = ACTIVE_LAUNCHES.get(installation.id());
        MicrosoftAccount shown = activeAccountSupplier.get();
        // The public build always says "Play" (it asks for a Microsoft account when clicked); the offline test build
        // says "Play offline" without one.
        String playText = LauncherVariant.offline() && (shown == null || shown.isOffline()) ? "Play offline" : "Play";
        boolean relayout = false;
        if (!playText.equals(playButton.getText())) { playButton.setText(playText); relayout = true; }
        playButton.setEnabled(launch == null);
        if (stopButton.isVisible() != (launch != null)) { stopButton.setVisible(launch != null); relayout = true; }
        boolean force = launch != null && launch.session().canForceStop();
        String stopText = force ? "Force stop" : "Stop";
        if (!stopText.equals(stopButton.getText())) {
            stopButton.setText(stopText);
            stopButton.setToolTipText(force ? "End Minecraft now, without saving" : "Stop Minecraft");
            relayout = true;
        }
        stopButton.setEnabled(force || launch != null && !launch.session().isStopping());
        if (relayout && headerCard != null) { headerCard.revalidate(); headerCard.repaint(); }
        if (launch == null) launchUiTimer.stop();
        if (launch != null) {
            showingLaunchStatus = true;
            String message = force ? "Still closing. Frozen? Use Force stop"
                    : launch.session().isStopping() ? "Stopping\u2026" : launch.status();
            if (!message.equals(statusLabel.getText())) statusLabel.setText(message);
        } else if (showingLaunchStatus) {
            showingLaunchStatus = false;
            statusLabel.setText("Session ended.");
        }
    }

    private void stopLaunch() {
        ActiveLaunch launch = ACTIVE_LAUNCHES.get(installation.id());
        if (launch == null) return;
        LaunchSession session = launch.session();
        if (session.canForceStop()) {
            popup("Force stop", "close", true, "Force stop Minecraft?",
                    "It was asked to close but is still running. If it is still saving your world, wait: ending it in the middle of a save can damage the world. If it is frozen, this ends it right away, and anything since the last save is lost.",
                    null, null, "Force stop", () -> {
                        launchNote("Force stop pressed");
                        session.forceStop();
                        refreshLaunchButtons();
                    });
            return;
        }
        session.stop();
        refreshLaunchButtons();
    }

    private void handlePlay() { play(null); }

    /** Play did nothing: said in the middle of the window, the line beside the tabs has little room. */
    private void notNow(String why) { if (isShowing()) com.krovex.launcher.ui.DeckAlert.show(this, "Not started", why, false); }

    /** Starts the instance; with a checked {@code server} the game joins it as soon as it is up. */
    private void play(String server) {
        if (ACTIVE_LAUNCHES.containsKey(installation.id())) {
            refreshLaunchButtons();
            return;
        }
        if (packUpdating("playing")) {                                   // the game would lock files the update still has to change
            notNow(statusLabel.getText());
            return;
        }
        if (updateState.working) {
            statusLabel.setText("Mods of this instance are being updated. Wait for it to finish before playing.");
            notNow(statusLabel.getText());
            return;
        }
        MicrosoftAccount account = activeAccountSupplier.get();
        if (!LauncherVariant.offline() && (account == null || account.isOffline())) {
            statusLabel.setText("Sign in with a Microsoft account that owns Minecraft: Java Edition before playing.");
            notNow(statusLabel.getText());
            return;
        }
        launchServer = server;
        startLaunch(account, false);
    }

    /** One launch attempt. A launch that fails on its own is tried once more before the player is told. */
    private void startLaunch(MicrosoftAccount account, boolean retry) {
        LaunchSession session = new LaunchSession();
        launchAccount = account;
        launchRetried = retry;
        launchNote(retry ? "Trying again" : "Launch pressed");
        ACTIVE_LAUNCHES.put(installation.id(), new ActiveLaunch(session, "Preparing to launch\u2026"));
        LAUNCH_STARTED.put(installation.id(), System.currentTimeMillis());
        refreshLaunchButtons();
        launchUiTimer.start();
        GameLauncher launcher = new GameLauncher(krovexHome);
        String server = launchServer;
        new Thread(() -> {
            String raised = LoaderFix.raise(installation);
            if (raised != null) SwingUtilities.invokeLater(() -> {
                installationStore.save();
                launchNote(raised);
                onInstanceChanged.run();
            });
            String javaDropped = JavaFix.drop(installation, krovexHome);
            if (javaDropped != null) SwingUtilities.invokeLater(() -> {
                installationStore.save();
                launchNote(javaDropped);
            });
            QuickPlay.wish(installation.id(), server);
            try {
                launcher.launch(installation, account, session, event -> SwingUtilities.invokeLater(() -> updateLaunch(session, event)));
            } finally {
                QuickPlay.forget(installation.id());             // failed or stopped before it was used: the next start is a normal one
            }
        }, "krovex-launch-" + installation.id()).start();
    }

    private void updateLaunch(LaunchSession session, GameLauncher.LaunchEvent event) {
        String id = installation.id();
        switch (event) {
            case GameLauncher.Status status -> ACTIVE_LAUNCHES.put(id, new ActiveLaunch(session, status.message()));
            case GameLauncher.Progress progress -> ACTIVE_LAUNCHES.put(id, new ActiveLaunch(session,
                    progress.phase() + ": " + progress.completed() + "/" + progress.total()));
            case GameLauncher.Started started -> {
                launchNote("Minecraft process started");
                ACTIVE_LAUNCHES.put(id, new ActiveLaunch(session, "Running\u2026"));
                installationStore.touch(installation);
                if (preferences.flag("behavior.minimize", false) && launcherWindow != null) {
                    launcherWindow.setExtendedState(launcherWindow.getExtendedState() | java.awt.Frame.ICONIFIED);
                }
            }
            case GameLauncher.Failed failure -> {
                ACTIVE_LAUNCHES.remove(id);
                launchNote("Failed: " + failure.readableMessage() + (failure.cause() == null ? "" : " [" + failure.cause() + "]"));
                if (failure.cause() != null && !session.isStopping() && !launchRetried) {
                    retryLaunch();
                    return;
                }
                showingLaunchStatus = false;
                statusLabel.setText(failure.readableMessage());
                if (backgroundFailure != null && !isShowing()) backgroundFailure.accept(failure.readableMessage());
            }
            case GameLauncher.Stopped stopped -> {
                ACTIVE_LAUNCHES.remove(id);
                runAfterGame(id, 0);
                Thread.ofVirtual().start(() -> com.krovex.launcher.launch.CrashLogCleaner.cleanAll(installation.gameDirectory()));
                showingLaunchStatus = false;
                statusLabel.setText(session.isStopping() ? "Session stopped."
                        : "Closed (exit code " + stopped.exitCode() + ").");
                installationStore.recordPlaytime(installation, stopped.secondsPlayed());
                Long began = LAUNCH_STARTED.remove(id);
                launchNote("Game process ended after " + stopped.secondsPlayed() + " s" + (session.isStopping() ? " (Stop pressed)" : ""));
                // Gone without ever writing its own log = it never opened (a player closing it always leaves a log)
                if (began != null && !session.isStopping() && !gameWroteLog(began)) {
                    launchNote("Minecraft closed before it wrote a log");
                    if (!launchRetried) {
                        retryLaunch();
                        return;
                    }
                    statusLabel.setText("Minecraft closed before it opened, twice. Details are in krovex-launcher-logs/launch-history.log.");
                    if (launcherWindow != null) {
                        launcherWindow.setExtendedState(launcherWindow.getExtendedState() & ~java.awt.Frame.ICONIFIED);
                        launcherWindow.toFront();
                    }
                    if (backgroundFailure != null && !isShowing()) backgroundFailure.accept(statusLabel.getText());
                }
                if (serversList != null) loadServers();            // servers added or renamed in the game
                if (began != null && !session.isStopping()) checkForCrash(installation.gameDirectory(), began);
                if (preferences.flag("behavior.refocus", false) && launcherWindow != null) {
                    launcherWindow.setExtendedState(launcherWindow.getExtendedState() & ~java.awt.Frame.ICONIFIED);
                    launcherWindow.toFront();
                }
                onInstanceChanged.run();
            }
        }
        refreshLaunchButtons();
        stats.repaint();
    }

    private void retryLaunch() {
        startLaunch(launchAccount, true);
        statusLabel.setText("Minecraft did not start. Trying again\u2026");
        refreshLaunchButtons();
    }

    /** True when the game itself wrote logs/latest.log after this launch began. */
    private boolean gameWroteLog(long began) {
        try {
            var log = installation.gameDirectory().resolve("logs").resolve("latest.log");
            return Files.isRegularFile(log) && Files.getLastModifiedTime(log).toMillis() >= began - 2000;
        } catch (IOException e) {
            return true;   // unreadable: never start a second copy on a guess
        }
    }

    /** One dated line per launch step, kept across launches so a failed start can be looked up later. */
    private void launchNote(String text) {
        try {
            var file = installation.gameDirectory().resolve("krovex-launcher-logs").resolve("launch-history.log");
            Files.createDirectories(file.getParent());
            if (Files.exists(file) && Files.size(file) > 200_000) Files.delete(file);
            Files.writeString(file, java.time.LocalDateTime.now().withNano(0) + "  " + text + System.lineSeparator(),
                    java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.APPEND);
        } catch (IOException | RuntimeException ignored) { }
    }

    private void showMoreMenu(Component anchor) {
        JPopupMenu menu = new com.krovex.launcher.ui.deck.DeckMenu();
        JMenuItem settings = new JMenuItem("Settings");
        settings.addActionListener(e -> this.showInstanceSettings());
        menu.add(settings);
        JMenuItem export = new JMenuItem("Export modpack");
        export.addActionListener(e -> this.showExportDialog());
        menu.add(export);
        JMenuItem duplicate = new JMenuItem("Duplicate");
        duplicate.setToolTipText("Make a second instance with the same files and settings");
        duplicate.addActionListener(e -> this.showDuplicate());
        duplicate.setEnabled(!ACTIVE_LAUNCHES.containsKey(installation.id()) && !copying(installation.id()));
        menu.add(duplicate);
        JMenuItem folder = new JMenuItem("Open folder");
        folder.addActionListener(e -> openFolder(installation.gameDirectory()));
        menu.add(folder);
        JMenuItem desktop = new JMenuItem("Put on desktop");
        desktop.setToolTipText("A desktop icon that starts this instance");
        desktop.addActionListener(e -> this.putOnDesktop(null));
        menu.add(desktop);
        if (ModpackRecord.read(installation.gameDirectory()) == null) {
            JMenuItem link = new JMenuItem("Link a modpack file");
            link.setToolTipText("Pick the .mrpack this instance came from: its files are then shown as Modpack content");
            link.addActionListener(e -> this.linkModpack());
            menu.add(link);
        } else {
            JMenuItem unlink = new JMenuItem("Unlink modpack");
            unlink.addActionListener(e -> this.unlinkModpack());
            menu.add(unlink);
        }
        menu.addSeparator();
        JMenuItem delete = new JMenuItem("Delete instance");
        delete.setForeground(Glass.c(Glass.DANGER));
        delete.addActionListener(e -> this.confirmAndDelete());
        delete.setEnabled(!ACTIVE_LAUNCHES.containsKey(installation.id()));
        menu.add(delete);
        menu.show(anchor, 0, anchor.getHeight() + 6);
    }

    // ------------------------------------------------------------------ instance settings (rename, colour, memory)

    private void showInstanceSettings() {
        if (instanceSettings != null) return;
        String previous = explore != null && explore.isVisible() ? "explore" : "instance";
        DeckField name = new DeckField("Instance name", false).height(40).width(420);
        name.setText(installation.name());
        JPanel colors = clear(new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0)));
        ButtonGroup group = new ButtonGroup();
        String current = installation.logoId() == null ? InstanceLogo.BUILTIN_LOGO_IDS[0] : installation.logoId();
        for (String logoId : InstanceLogo.BUILTIN_LOGO_IDS) {
            JToggleButton color = new JToggleButton() {
                @Override public Dimension getPreferredSize() { return new Dimension(58, 58); }
                @Override protected void paintComponent(Graphics graphics) {
                    Graphics2D g = Deck.aa(graphics);
                    int w = getWidth(), h = getHeight();
                    DeckTile.paint(g, (w - 40) / 2f, (h - 40) / 2f, 40, 11, logoId);
                    if (isSelected()) {
                        g.setColor(Deck.c(0x597C3AED));
                        g.setStroke(new BasicStroke(3f));
                        g.draw(Deck.round(3.5f, 3.5f, w - 7, h - 7, 14));
                        g.setColor(Deck.c(0xFFC4B5FD));
                        g.setStroke(new BasicStroke(1.5f));
                        g.draw(Deck.round(5, 5, w - 10, h - 10, 13));
                    } else if (getModel().isRollover()) {
                        g.setColor(new Color(255, 255, 255, 70));
                        g.draw(Deck.round(5.5f, 5.5f, w - 11, h - 11, 13));
                    }
                    if (com.krovex.launcher.ui.deck.Focus.ring(this)) {
                        g.setColor(new Color(255, 255, 255, 200));
                        g.setStroke(new BasicStroke(1f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND, 1f, new float[] {2f, 2f}, 0));
                        g.draw(Deck.round(1.5f, 1.5f, w - 3, h - 3, 16));
                    }
                    g.dispose();
                }
            };
            color.setContentAreaFilled(false);
            color.setBorderPainted(false);
            color.setFocusPainted(false);
            color.setOpaque(false);
            color.setRolloverEnabled(true);
            color.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            color.addChangeListener(event -> color.repaint());
            color.setActionCommand(logoId);
            color.setToolTipText(logoId);
            color.getAccessibleContext().setAccessibleName(logoId + " instance color");
            group.add(color);
            color.setSelected(logoId.equals(current));
            colors.add(color);
        }

        instanceSettings = clear(new JPanel(new BorderLayout()));
        DeckCard card = new DeckCard(new BorderLayout()).pad(22, 24, 22, 24);
        JPanel form = clear(new JPanel());
        form.setLayout(new BoxLayout(form, BoxLayout.Y_AXIS));
        form.add(left(new DeckText("INSTANCE SETTINGS", Deck.eyebrow(), Deck.muted())));
        form.add(Box.createVerticalStrut(8));
        form.add(left(titleWithAccent("Instance settings", "make it yours.")));
        form.add(Box.createVerticalStrut(6));
        form.add(left(new DeckText("Rename this instance, pick its colour or change its memory.", Deck.sans(400, 13), Deck.muted())));
        form.add(Box.createVerticalStrut(20));
        JPanel look = clear(new JPanel());                       // left: name and colour, right: memory
        look.setLayout(new BoxLayout(look, BoxLayout.Y_AXIS));
        look.add(left(new DeckText("Instance name", Deck.sans(400, 12.5f), Deck.text2())));
        look.add(Box.createVerticalStrut(8));
        JPanel nameRow = clear(new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0)));
        nameRow.add(name);
        look.add(left(nameRow));
        look.add(Box.createVerticalStrut(18));
        look.add(left(new DeckText("Instance colour", Deck.sans(400, 12.5f), Deck.text2())));
        look.add(Box.createVerticalStrut(6));
        look.add(left(colors));
        JPanel power = clear(new JPanel());
        power.setLayout(new BoxLayout(power, BoxLayout.Y_AXIS));
        power.add(left(new DeckText("Maximum memory (MB)", Deck.sans(400, 12.5f), Deck.text2())));
        power.add(Box.createVerticalStrut(8));
        int savedMemory = installation.memoryMaxMb();
        int least = Math.min(1024, savedMemory), most = Math.max(memoryLimitMb(), savedMemory);
        com.krovex.launcher.ui.deck.DeckStepper memory =
                new com.krovex.launcher.ui.deck.DeckStepper(savedMemory, least, most, 512, "Maximum memory");
        JPanel memoryRow = clear(new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0)));
        memoryRow.setBorder(BorderFactory.createEmptyBorder(0, -6, 0, 0));       // the stepper has a 6 px gap of its own
        memoryRow.add(memory);
        power.add(left(memoryRow));
        power.add(Box.createVerticalStrut(8));
        power.add(left(new DeckText("From " + least + " to " + most + " on this PC.", Deck.sans(400, 12.5f), Deck.muted())));
        power.add(Box.createVerticalStrut(4));
        power.add(left(new DeckText("Applies the next time this instance starts.", Deck.sans(400, 12.5f), Deck.muted())));
        JPanel powerTop = clear(new JPanel(new BorderLayout()));
        powerTop.add(power, BorderLayout.NORTH);
        JPanel columns = clear(new JPanel(new BorderLayout(40, 0)));
        columns.add(look, BorderLayout.WEST);
        columns.add(powerTop, BorderLayout.CENTER);
        form.add(left(columns));
        Runnable close = () -> {
            workspace.remove(instanceSettings);
            instanceSettings = null;
            showCard(previous);
            workspace.revalidate();
            workspace.repaint();
        };
        JPanel controls = clear(new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 0)));
        controls.add(new DeckButton("Cancel", Deck.Look.NORMAL, close).height(40).fontSize(13.5f));
        controls.add(new DeckButton("Save changes", Deck.Look.PRIMARY, () -> {
            String updated = name.getText().strip();
            if (!updated.isEmpty()) installation.setName(updated);
            if (group.getSelection() != null) installation.setLogoId(group.getSelection().getActionCommand());
            installation.setMemoryMaxMb(memory.value());
            if (installation.memoryMinMb() > installation.memoryMaxMb()) installation.setMemoryMinMb(installation.memoryMaxMb());
            installationStore.save();
            nameText.setText(installation.name());
            nameText.setToolTipText(installation.name());
            tile.instance(installation);
            close.run();
            onInstanceChanged.run();
        }).icon("check").height(40).fontSize(13.5f));
        form.add(Box.createVerticalStrut(22));
        form.add(left(controls));
        card.add(form, BorderLayout.CENTER);
        instanceSettings.add(card, BorderLayout.NORTH);
        workspace.add(instanceSettings, "settings");
        showCard("settings");
        name.requestFocusInWindow();
    }

    /** The most memory worth giving one game: about 80 percent of this PC's memory, in steps of 512 MB. */
    private static int memoryLimitMb() {
        long total = 0;
        try {
            if (java.lang.management.ManagementFactory.getOperatingSystemMXBean() instanceof com.sun.management.OperatingSystemMXBean os) {
                total = os.getTotalMemorySize() / (1024 * 1024);
            }
        } catch (RuntimeException | LinkageError ignored) {
            // unknown: the fallback below
        }
        if (total <= 0) return 16384;
        return (int) Math.max(1024, Math.min(65536, Math.round(total * .8 / 512) * 512));
    }

    // ------------------------------------------------------------------ instance icon (built-in icon, letter tile or picture)

    /** The icon editor popup: opened by clicking the instance's tile in the header. Stores into the instance folder. */
    private void showIconEditor() {
        java.nio.file.Path dir = installation.gameDirectory();
        PopupCard card = new PopupCard(520, "palette", false, "Instance icon", "Pick an icon");
        InstanceIconEditor editor = new InstanceIconEditor(installation, null);
        card.body().add(Box.createVerticalStrut(14));
        card.body().add(editor);
        FocusButton cancel = new FocusButton("Cancel", Deck.Look.NORMAL);
        DeckButton save = new DeckButton("Save icon", Deck.Look.PRIMARY, null).icon("check").height(40).fontSize(14).padX(20);
        DeckButton reset = new DeckButton("Reset to default", Deck.Look.GHOST, null).icon("undo").height(40).fontSize(13.5f).padX(16);
        reset.setToolTipText("Remove the custom icon: the K tile in the instance colour shows again");
        reset.setVisible(com.krovex.launcher.ui.InstanceIcons.read(dir) != null);
        JPanel actions = clear(new JPanel(new BorderLayout(10, 0)));
        actions.setAlignmentX(LEFT_ALIGNMENT);
        JPanel leftSide = clear(new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0)));
        leftSide.add(reset);
        JPanel rightSide = clear(new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 0)));
        rightSide.add(cancel);
        rightSide.add(save);
        actions.add(leftSide, BorderLayout.WEST);
        actions.add(rightSide, BorderLayout.EAST);
        card.body().add(Box.createVerticalStrut(18));
        card.body().add(actions);
        card.body().add(Box.createVerticalStrut(12));
        card.body().add(left(DeckText.wrap("Esc or a click outside cancels.", Deck.sans(400, 11.5f), Deck.muted(), 0)));
        Runnable close = openOverlay(card, cancel, true);
        cancel.addActionListener(e -> close.run());
        save.addActionListener(e -> {
            if (!editor.changed() && com.krovex.launcher.ui.InstanceIcons.read(dir) != null) { close.run(); return; }
            String error = editor.save();
            if (error != null) { editor.showError(error); return; }
            close.run();
            iconChanged();
        });
        reset.addActionListener(e -> {
            try {
                com.krovex.launcher.ui.InstanceIcons.reset(dir);
            } catch (IOException | RuntimeException error) {
                editor.showError("Could not remove the icon: " + error.getMessage());
                return;
            }
            close.run();
            iconChanged();
        });
    }

    private void iconChanged() {
        tile.repaint();
        statusLabel.setText("Instance icon updated.");
        onInstanceChanged.run();
    }

    private void showExportDialog() {
        Frame owner = (Frame) SwingUtilities.getWindowAncestor(this);
        new ExportInstanceDialog(owner, this.theme, this.installation, this.themeStore).setVisible(true);
    }

    private void confirmAndDelete() {
        Integer content = scannedContent.isEmpty() ? null : scannedContent.size();
        String sub = installation.loaderDisplayLabel() + "  \u00b7  " + installation.minecraftVersion()
                + (content == null ? "" : "  \u00b7  " + (content == 1 ? "1 item" : content + " items"));
        DeckTile preview = DeckTile.logo(34, 9).instance(installation);
        popup("Delete instance", "trash", true, "Delete " + installation.name() + "?",
                linked(installation.gameDirectory())
                        ? "This instance is a link to another folder. Only the link goes: everything in that folder stays where it is."
                        : "Its whole folder is moved to the Recycle Bin, so you can still get your worlds and files back from there. If the bin is turned off or the folder is too big for it, Windows deletes it for good." + worldsInside(),
                null, previewRow(preview, installation.name(), sub), "Yes, delete", this::deleteInstance);
    }

    /** What would hurt most to lose, by name. */
    private String worldsInside() {
        List<String> names = new ArrayList<>();
        boolean savesLinked = linked(installation.savesDirectory()), anyLinked = savesLinked;
        try (var saves = Files.list(installation.savesDirectory())) {
            for (Path world : saves.filter(w -> Files.isRegularFile(w.resolve("level.dat"))).toList()) {
                if (savesLinked || linked(world)) { anyLinked = true; continue; }
                String folder = world.getFileName().toString();
                names.add(worlds.stream().filter(w -> w.folder().equals(folder)).map(World::name).findFirst().orElse(folder));
            }
        } catch (IOException | RuntimeException none) {
            // no worlds folder yet
        }
        String kept = anyLinked ? " Worlds that are linked from another folder are not deleted: they stay where they are." : "";
        if (names.isEmpty()) return kept;
        String shown = String.join(", ", names.subList(0, Math.min(4, names.size())));
        return " It has " + (names.size() == 1 ? "1 world in it: " : names.size() + " worlds in it: ") + shown
                + (names.size() > 4 ? " and " + (names.size() - 4) + " more." : ".") + kept;
    }

    /**
     * True for a folder that is only a link (junction or symlink) to a folder somewhere else. Windows deletes just the link
     * then, never what is behind it: checked with the Recycle Bin, with deleting for good and with emptying the bin.
     * A cloud folder (OneDrive) is marked like a junction too, but leads to itself.
     */
    static boolean linked(Path folder) {
        try {
            var info = Files.readAttributes(folder, java.nio.file.attribute.BasicFileAttributes.class, java.nio.file.LinkOption.NOFOLLOW_LINKS);
            if (info.isSymbolicLink()) return true;
            return info.isOther() && !folder.toRealPath().equals(folder.toAbsolutePath().getParent().toRealPath().resolve(folder.getFileName()));
        } catch (IOException | RuntimeException none) {
            return false;
        }
    }

    private void deleteInstance() {
        if (ACTIVE_LAUNCHES.containsKey(installation.id())) {
            statusLabel.setText("Stop Minecraft before deleting this instance.");
            return;
        }
        if (packUpdating("deleting this instance")) return;
        statusLabel.setText("Moving " + installation.name() + " to the Recycle Bin\u2026");
        Path folder = installation.gameDirectory();
        Thread.ofPlatform().name("krovex-delete-" + installation.id()).start(() -> {
            boolean busy = inUse(folder), gone = !busy && trashFile(folder);
            SwingUtilities.invokeLater(() -> {
                if (!gone) {
                    statusLabel.setText(busy ? "Another program has a file of this instance open. Close it, then try again. Nothing was deleted."
                            : "Windows could not move this instance to the Recycle Bin.");
                    return;
                }
                installationStore.remove(installation);
                PackInstalls.refreshInstalled();
                onDeleted.accept(installation);
            });
        });
    }

    // ------------------------------------------------------------------ duplicate (InstanceCopy does the file work)

    /** Instances that are being duplicated right now: nothing here changes their files meanwhile. */
    private static final java.util.Set<String> COPYING = java.util.concurrent.ConcurrentHashMap.newKeySet();

    /** True while this instance is being duplicated. */
    public static boolean copying(String installationId) { return COPYING.contains(installationId); }

    /** True while any instance is being duplicated. */
    public static boolean anyCopying() { return !COPYING.isEmpty(); }

    /** Says so and returns true while this instance is being duplicated. */
    private boolean beingCopied(String before) {
        if (!copying(installation.id())) return false;
        statusLabel.setText("This instance is being copied. Wait for it to finish before " + before + ".");
        return true;
    }

    /** Says why this instance cannot be duplicated right now and returns true, or returns false when it can. */
    private boolean cannotDuplicate() {
        if (ACTIVE_LAUNCHES.containsKey(installation.id())) {
            statusLabel.setText("Close Minecraft before duplicating this instance: the game still writes to its files.");
            return true;
        }
        if (packUpdating("duplicating it")) return true;
        List<java.util.function.BooleanSupplier> waiting = AFTER_GAME.get(installation.id());
        if (updateState.working || waiting != null && !waiting.isEmpty()) {
            statusLabel.setText("Files of this instance are being changed. Try again when that is done.");
            return true;
        }
        return false;
    }

    /** Asks for the name and whether the worlds come along; shows how much there is to copy as soon as that is known. */
    private void showDuplicate() {
        if (cannotDuplicate()) return;
        PopupCard card = new PopupCard(470, "plus", false, "Duplicate instance", "Duplicate " + installation.name() + "?");
        JPanel body = card.body();
        body.add(Box.createVerticalStrut(16));
        body.add(left(DeckText.wrap("Makes a second instance with the same mods, packs and settings. This one stays as it is.",
                Deck.sans(400, 13.5f), Deck.text2(), 0).lineGap(1.5f)));
        body.add(Box.createVerticalStrut(16));
        body.add(left(new DeckText("Name of the copy", Deck.sans(400, 12.5f), Deck.text2())));
        body.add(Box.createVerticalStrut(8));
        DeckField name = new DeckField("Instance name", false).height(40);
        name.setText(com.krovex.launcher.ui.InstanceCopy.suggest(installationStore, installation.name()));
        name.setMaximumSize(new Dimension(Integer.MAX_VALUE, 40));
        body.add(left(name));
        body.add(Box.createVerticalStrut(16));

        DeckText worldsLine = new DeckText("Measuring\u2026", Deck.mono(400, 11, 0), Deck.muted());
        DeckText sizeLine = new DeckText("Measuring\u2026", Deck.mono(400, 11, 0), Deck.muted());
        DeckText warning = DeckText.wrap("", Deck.sans(400, 12.5f), Deck.warn(), 3);
        warning.setVisible(false);
        FocusButton cancel = new FocusButton("Cancel", Deck.Look.NORMAL);
        DeckButton make = new DeckButton("Duplicate", Deck.Look.PRIMARY, null).icon("plus").height(40).fontSize(14).padX(20);
        com.krovex.launcher.ui.InstanceCopy.Size[] size = {null};
        long[] free = {-1};
        com.krovex.launcher.ui.deck.DeckSwitch[] worldsToo = {null};
        Runnable update = () -> {
            boolean named = !com.krovex.launcher.ui.InstanceCopy.cleanName(name.getText()).isEmpty();
            make.setEnabled(named);
            if (size[0] == null) return;
            boolean with = worldsToo[0].isSelected();
            long needed = size[0].total(with);
            int count = size[0].worlds();
            String inside = count == 0 ? "" : count == 1 ? "1 world" : count + " worlds";
            if (size[0].backups()) inside = inside.isEmpty() ? "world backups" : inside + " and backups";
            worldsLine.setText(inside.isEmpty() ? "No worlds in here" : inside + "  \u00b7  " + com.krovex.launcher.ui.InstanceCopy.human(size[0].worldBytes()));
            sizeLine.setText(com.krovex.launcher.ui.InstanceCopy.human(needed) + " to copy"
                    + (free[0] < 0 ? "" : "  \u00b7  " + com.krovex.launcher.ui.InstanceCopy.human(free[0]) + " free"));
            String full = com.krovex.launcher.ui.InstanceCopy.noRoom(needed, free[0]);
            String text = full != null ? full : com.krovex.launcher.ui.InstanceCopy.leftOut(size[0].left(with));
            warning.setText(text);
            warning.setVisible(!text.isEmpty());
            make.setEnabled(named && full == null);
            card.revalidate();
            card.repaint();
        };
        worldsToo[0] = new com.krovex.launcher.ui.deck.DeckSwitch(true, on -> update.run());
        worldsToo[0].getAccessibleContext().setAccessibleName("Copy the worlds");
        JPanel worldsRow = clear(new JPanel(new BorderLayout(12, 0)));
        JPanel words = clear(new JPanel());
        words.setLayout(new BoxLayout(words, BoxLayout.Y_AXIS));
        words.add(left(new DeckText("Copy the worlds", Deck.sans(500, 13), Color.WHITE)));
        words.add(Box.createVerticalStrut(3));
        words.add(left(worldsLine));
        worldsRow.add(words, BorderLayout.CENTER);
        JPanel switchHolder = clear(new JPanel(new GridBagLayout()));
        switchHolder.add(worldsToo[0]);
        worldsRow.add(switchHolder, BorderLayout.EAST);
        body.add(left(fixedHeight(worldsRow, 38)));
        body.add(Box.createVerticalStrut(12));
        body.add(left(sizeLine));
        body.add(Box.createVerticalStrut(6));
        body.add(left(warning));

        JPanel actions = clear(new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 0)));
        actions.setAlignmentX(LEFT_ALIGNMENT);
        actions.add(cancel);
        actions.add(make);
        body.add(Box.createVerticalStrut(16));
        body.add(actions);
        body.add(Box.createVerticalStrut(12));
        body.add(left(DeckText.wrap("Logs and crash reports stay out. Esc or a click outside cancels.",
                Deck.sans(400, 11.5f), Deck.muted(), 0)));

        java.util.concurrent.atomic.AtomicBoolean closed = new java.util.concurrent.atomic.AtomicBoolean();
        Runnable hide = openOverlay(card, name, true, () -> closed.set(true));
        name.selectAll();
        cancel.addActionListener(e -> hide.run());
        Runnable start = () -> {
            if (closed.get() || !make.isEnabled()) return;
            String wanted = com.krovex.launcher.ui.InstanceCopy.cleanName(name.getText());
            boolean with = worldsToo[0].isSelected();
            hide.run();
            duplicate(wanted, with);
        };
        make.addActionListener(e -> start.run());
        name.addActionListener(e -> start.run());
        name.onChange(update);
        Thread.ofVirtual().name("krovex-measure-" + installation.id()).start(() -> {
            try {
                var measured = com.krovex.launcher.ui.InstanceCopy.measure(installation, closed::get);
                long room = com.krovex.launcher.ui.InstanceCopy.free(installationStore);
                SwingUtilities.invokeLater(() -> { size[0] = measured; free[0] = room; update.run(); });
            } catch (InterruptedException cancelled) {
                // the question was closed
            } catch (IOException | RuntimeException unreadable) {
                SwingUtilities.invokeLater(() -> { worldsLine.setText("Size not known"); sizeLine.setText("Size not known"); });
            }
        });
    }

    /** Copies in the background with a progress card. It goes on when this page is closed; Cancel leaves nothing behind. */
    private void duplicate(String name, boolean worldsToo) {
        if (cannotDuplicate()) return;
        String id = installation.id(), original = installation.name();
        ModUpdates.State state = updateState;
        COPYING.add(id);
        state.working = true;                                            // no content updates meanwhile
        PackInstalls.start(id, "Duplicating instance", name, job -> com.krovex.launcher.ui.InstanceCopy.run(installationStore, installation, name, worldsToo,
                new com.krovex.launcher.ui.InstanceCopy.Progress() {
                    @Override public void at(String what, long done, long total) { job.at(what, done, total); }
                    @Override public boolean cancelled() { return job.cancelled(); }
                }), (job, copy) -> {
            String left = com.krovex.launcher.ui.InstanceCopy.leftOut(copy.left());
            endDuplicate(state, id, name + " is ready to play." + (left.isEmpty() ? "" : " " + left));
            PackInstalls.card(job, name).finished("Instance duplicated", left.isEmpty() ? "Ready to play." : left,
                    "Open instance", "arrowRight", () -> PackInstalls.open(copy.made()));
            PackInstalls.refreshInstalled();
            PackInstalls.listChanged();
        }, (job, problem) -> {
            endDuplicate(state, id, problem == null ? "Copying " + original + " was cancelled. Nothing was kept." : "Could not duplicate " + original + ": " + problem);
            if (problem == null) PackInstalls.card(job, name).stopped("Duplicate cancelled", "Nothing was kept.");
            else PackInstalls.card(job, name).failed("Duplicate failed", problem);
        });
        state.changed();
    }

    /** Runs on the event thread; the page may be closed by then (another page of this instance hears it through the state). */
    private static void endDuplicate(ModUpdates.State state, String id, String message) {
        COPYING.remove(id);
        state.working = false;
        state.message = message;
        state.announce = true;
        state.changed();
    }

    // ------------------------------------------------------------------ popups (deck look, centred over a blurred page)

    /** A small row inside a popup showing what the question is about: a tile, a name and a mono line. */
    private static JComponent previewRow(JComponent icon, String title, String sub) {
        JPanel row = new JPanel(new BorderLayout(10, 0)) {
            @Override protected void paintComponent(Graphics graphics) {
                Graphics2D g = Deck.aa(graphics);
                g.setColor(Deck.c(0x6B090812));
                g.fill(Deck.round(0, 0, getWidth(), getHeight(), 12));
                g.setColor(Deck.line());
                g.draw(Deck.round(.5f, .5f, getWidth() - 1, getHeight() - 1, 11.5f));
                g.dispose();
            }
            @Override public Dimension getMaximumSize() { return new Dimension(Integer.MAX_VALUE, getPreferredSize().height); }
        };
        row.setOpaque(false);
        row.setBorder(BorderFactory.createEmptyBorder(10, 12, 10, 12));
        JPanel iconHolder = clear(new JPanel(new GridBagLayout()));
        iconHolder.add(icon);
        row.add(iconHolder, BorderLayout.WEST);
        JPanel words = clear(new JPanel());
        words.setLayout(new BoxLayout(words, BoxLayout.Y_AXIS));
        DeckText t = new DeckText(title, Deck.sans(500, 13), Color.WHITE);
        DeckText s = new DeckText(sub, Deck.mono(400, 10.5f, 0), Deck.muted());
        t.setAlignmentX(LEFT_ALIGNMENT);
        s.setAlignmentX(LEFT_ALIGNMENT);
        words.add(t);
        words.add(Box.createVerticalStrut(2));
        words.add(s);
        JPanel wordsHolder = clear(new JPanel(new BorderLayout()));
        wordsHolder.add(words, BorderLayout.CENTER);
        row.add(wordsHolder, BorderLayout.CENTER);
        row.setAlignmentX(LEFT_ALIGNMENT);
        return row;
    }

    /** {@link #popup} with a red trash tile and a red confirm button. */
    private void showCentredConfirm(String eyebrow, String title, String message, String tip, JComponent preview,
                                    String confirmLabel, Runnable onYes) {
        popup(eyebrow, "trash", true, title, message, tip, preview, confirmLabel, onYes);
    }

    /**
     * A question in the middle of the window over a dimmed, blurred launcher: eyebrow, title (a trailing "?" in the
     * serif), message, optional preview row and tip, Cancel (focused, so Enter never confirms by accident) and the
     * confirm button (red when {@code danger}). Esc or a click outside cancels.
     */
    private void popup(String eyebrow, String icon, boolean danger, String title, String message, String tip,
                       JComponent preview, String confirmLabel, Runnable onYes) {
        PopupCard card = new PopupCard(470, icon, danger, eyebrow, title);
        card.body().add(Box.createVerticalStrut(16));
        card.body().add(left(DeckText.wrap(message, Deck.sans(400, 13.5f), Deck.text2(), 0).lineGap(1.5f)));
        if (preview != null) {
            card.body().add(Box.createVerticalStrut(14));
            card.body().add(preview);
        }
        JPanel actions = clear(new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 0)));
        actions.setAlignmentX(LEFT_ALIGNMENT);
        FocusButton cancel = new FocusButton("Cancel", Deck.Look.NORMAL);
        DeckButton confirm = new DeckButton(confirmLabel, danger ? Deck.Look.DANGER : Deck.Look.PRIMARY, null)
                .icon(icon).height(40).fontSize(14).padX(20);
        actions.add(cancel);
        actions.add(confirm);
        card.body().add(Box.createVerticalStrut(20));
        card.body().add(actions);
        card.body().add(Box.createVerticalStrut(12));
        String hint = (tip == null ? "" : tip + "  ") + "Esc or a click outside cancels.";
        DeckText foot = DeckText.wrap(hint, Deck.sans(400, 11.5f), Deck.muted(), 0);
        card.body().add(left(foot));
        Runnable close = openOverlay(card, cancel, true);
        cancel.addActionListener(e -> close.run());
        confirm.addActionListener(e -> {
            close.run();
            onYes.run();
        });
    }

    /** A deck button that shows a clear ring while it has the keyboard focus (the popup's focused Cancel). */
    private static final class FocusButton extends DeckButton {
        FocusButton(String text, Deck.Look look) {
            super(text, look, null);
            height(40).fontSize(14).padX(20);
            addFocusListener(new java.awt.event.FocusAdapter() {
                @Override public void focusGained(java.awt.event.FocusEvent e) { repaint(); }
                @Override public void focusLost(java.awt.event.FocusEvent e) { repaint(); }
            });
        }
        @Override protected void paintComponent(Graphics graphics) {
            super.paintComponent(graphics);
            if (!com.krovex.launcher.ui.deck.Focus.ring(this)) return;
            Graphics2D g = Deck.aa(graphics);
            float h = Math.min(getHeight(), 40), y = (getHeight() - h) / 2f;
            g.setColor(Deck.c(0x99C4B5FD));
            g.setStroke(new BasicStroke(2.5f));
            g.draw(Deck.round(1.25f, y + 1.25f, getWidth() - 2.5f, h - 2.5f, h / 2f - 1.25f));
            g.dispose();
        }
    }

    /** The small deck panel of a popup: tile, eyebrow and title on top, then {@link #body()}. */
    private static final class PopupCard extends com.krovex.launcher.ui.deck.TiltPanel {
        private static final int M = 44;          // room around the panel for its shadow
        private final int width;
        private final JPanel body;

        PopupCard(int width, String icon, boolean danger, String eyebrow, String title) {
            super(new BorderLayout());
            tiltShape(M, 22);
            this.width = width;
            setOpaque(false);
            setBorder(BorderFactory.createEmptyBorder(M + 26, M + 26, M + 22, M + 26));
            body = clear(new JPanel());
            body.setLayout(new BoxLayout(body, BoxLayout.Y_AXIS));
            JPanel top = clear(new JPanel(new BorderLayout(14, 0)));
            DeckTile t = new DeckTile(38, 10, icon);
            if (danger) t.colours(0xFFFDA4AF, 0xFFBE123C);
            JPanel tileHolder = clear(new JPanel(new GridBagLayout()));
            tileHolder.add(t);
            top.add(tileHolder, BorderLayout.WEST);
            JPanel words = clear(new JPanel());
            words.setLayout(new BoxLayout(words, BoxLayout.Y_AXIS));
            words.add(left(new DeckText(eyebrow.toUpperCase(Locale.ROOT), Deck.eyebrow(), Deck.muted())));
            words.add(Box.createVerticalStrut(5));
            words.add(left(titleWithAccent(title.endsWith("?") ? title.substring(0, title.length() - 1) : title,
                    title.endsWith("?") ? "?" : null, 24)));
            top.add(words, BorderLayout.CENTER);
            top.setAlignmentX(LEFT_ALIGNMENT);
            body.add(top);
            add(body, BorderLayout.CENTER);
        }

        JPanel body() { return body; }

        @Override public Dimension getPreferredSize() {
            Dimension d = super.getPreferredSize();
            Container parent = getParent();
            int room = parent == null || parent.getWidth() <= 0 ? width : Math.min(width, parent.getWidth() - 40);
            return new Dimension(room + 2 * M, d.height);
        }

        @Override protected void paintComponent(Graphics graphics) {
            Graphics2D g = Deck.aa(graphics);
            Deck.panel(g, M, M, getWidth() - 2 * M, getHeight() - 2 * M, 22);
            g.dispose();
        }
    }

    /**
     * Shows {@code card} centred on the window's glass pane over a blurred, dimmed picture of the launcher and returns
     * the action that closes it again. Esc closes it; {@code clickOutside} also closes it on a click beside the card.
     */
    private Runnable openOverlay(JComponent card, Component focus, boolean clickOutside) {
        return openOverlay(card, focus, clickOutside, () -> { });
    }

    /** {@code closed} runs when the card goes away, whichever way it is closed. */
    private Runnable openOverlay(JComponent card, Component focus, boolean clickOutside, Runnable closed) {
        JRootPane root = SwingUtilities.getRootPane(this);
        if (root == null && launcherWindow instanceof javax.swing.JFrame frame) root = frame.getRootPane();
        if (root == null) return () -> { };
        JRootPane rootPane = root;
        Component previous = root.getGlassPane();
        boolean wasVisible = previous.isVisible();
        Component focusBefore = KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner();
        BufferedImage behind = blurredSnapshot(root);
        JPanel overlay = new JPanel(new GridBagLayout()) {
            @Override protected void paintComponent(Graphics graphics) {
                Graphics2D g = (Graphics2D) graphics.create();
                if (behind != null) {
                    g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                    g.drawImage(behind, 0, 0, getWidth(), getHeight(), null);
                }
                g.setColor(new Color(4, 3, 10, 158));
                g.fillRect(0, 0, getWidth(), getHeight());
                g.dispose();
            }
        };
        overlay.setOpaque(false);
        Runnable close = () -> {
            overlay.setVisible(false);
            rootPane.setGlassPane(previous);
            previous.setVisible(wasVisible);
            if (focusBefore != null) focusBefore.requestFocusInWindow();
            closed.run();
        };
        overlay.add(card);
        overlay.addMouseListener(new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent e) {
                if (!clickOutside) return;
                Rectangle panel = card.getBounds();
                panel.grow(-PopupCard.M, -PopupCard.M);
                if (!panel.contains(e.getPoint())) close.run();
            }
        });
        overlay.addMouseMotionListener(new MouseAdapter() { });
        overlay.registerKeyboardAction(event -> close.run(), KeyStroke.getKeyStroke("ESCAPE"), WHEN_IN_FOCUSED_WINDOW);
        overlay.setFocusCycleRoot(true);
        root.setGlassPane(overlay);
        overlay.setVisible(true);
        if (focus != null) SwingUtilities.invokeLater(focus::requestFocusInWindow);
        return close;
    }

    /** The launcher as it looks right now, softly blurred (painted small and scaled back up). */
    private static BufferedImage blurredSnapshot(JRootPane root) {
        Container content = root.getLayeredPane();
        int w = content.getWidth(), h = content.getHeight();
        if (w <= 0 || h <= 0) return null;
        try {
            int sw = Math.max(1, w / 4), sh = Math.max(1, h / 4);
            BufferedImage small = new BufferedImage(sw, sh, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = small.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_SPEED);
            g.scale(sw / (double) w, sh / (double) h);
            content.paint(g);
            g.dispose();
            float[] k = new float[9];
            java.util.Arrays.fill(k, 1f / 9f);
            java.awt.image.ConvolveOp blur = new java.awt.image.ConvolveOp(new java.awt.image.Kernel(3, 3, k),
                    java.awt.image.ConvolveOp.EDGE_NO_OP, null);
            BufferedImage once = blur.filter(small, null);
            return blur.filter(once, null);
        } catch (RuntimeException error) {
            return null;
        }
    }

    /** After the game closes: if it left a new crash report, bring the launcher back and explain it right away. */
    private void checkForCrash(Path gameDir, long began) {
        Thread.ofVirtual().start(() -> {
            com.krovex.launcher.launch.CrashReader.Crash crash = com.krovex.launcher.launch.CrashReader.find(gameDir, began);
            if (crash == null) return;
            com.krovex.launcher.launch.CrashReader.markShown(gameDir, crash.file());
            boolean twice = CrashMods.sameAsLast(gameDir, crash.file(), crash.mod());
            CrashMods.Target target = crash.mod() == null ? null : CrashMods.find(gameDir, crash.mod());
            SwingUtilities.invokeLater(() -> showCrashPopup(crash, target, twice));
        });
    }

    private void showCrashPopup(com.krovex.launcher.launch.CrashReader.Crash crash) {
        showCrashPopup(crash, null, false);
    }

    /** Crash popup for the Drive harness / tests: reads the crash file and looks up the mod like a real crash does. */
    public void showCrashPopupFor(Path crashFile) {
        long since = 0;
        try { since = Files.getLastModifiedTime(crashFile).toMillis(); } catch (IOException ignored) { }
        Path gameDir = installation.gameDirectory();
        com.krovex.launcher.launch.CrashReader.Crash crash = com.krovex.launcher.launch.CrashReader.find(gameDir, since);
        if (crash == null) return;
        boolean twice = CrashMods.sameAsLast(gameDir, crash.file(), crash.mod());
        showCrashPopup(crash, crash.mod() == null ? null : CrashMods.find(gameDir, crash.mod()), twice);
    }

    /** The "turn this mod off" block of the crash popup: one question, then a line that says how to undo it. */
    private JComponent crashModBlock(CrashMods.Target target, Runnable closePopup) {
        JPanel block = clear(new JPanel());
        block.setLayout(new BoxLayout(block, BoxLayout.Y_AXIS));
        block.setAlignmentX(LEFT_ALIGNMENT);
        String name = target.name().length() > 28 ? target.name().substring(0, 27) + "\u2026" : target.name();
        String ask = target.bundledIn()
                ? "Turn off " + target.name() + " (the crash came from a mod packed inside it)? Nothing is deleted."
                : "Turn off " + target.name() + "? Nothing is deleted. You can turn it back on any time.";
        DeckText text = DeckText.wrap(ask, Deck.sans(400, 13), Deck.text2(), 0).lineGap(1.45f);
        block.add(left(text));
        block.add(Box.createVerticalStrut(10));
        JPanel row = clear(new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0)));   // no leading gap: lines up with the text
        row.setAlignmentX(LEFT_ALIGNMENT);
        Path[] off = {null};
        DeckButton playAgain = new DeckButton("Turn off and play again", Deck.Look.PRIMARY, null)
                .icon("play").height(38).fontSize(13);
        DeckButton turnOff = new DeckButton("Turn off " + name, Deck.Look.NORMAL, null).icon("close").height(38).fontSize(13);
        DeckButton undo = new DeckButton("Turn back on", Deck.Look.NORMAL, null).icon("undo").height(38).fontSize(13);
        Runnable doOff = () -> {
            if (ACTIVE_LAUNCHES.containsKey(installation.id())) {
                text.setText("Close the game first, then turn " + target.name() + " off.");
                return;
            }
            try {
                off[0] = CrashMods.disable(target.file());
            } catch (IOException | RuntimeException error) {
                text.setText("Could not turn it off: " + error.getMessage());
                return;
            }
            try { refreshTable(); } catch (RuntimeException ignored) { }
            statusLabel.setText(target.name() + " is turned off. Turn it back on in the Content tab.");
            text.setText(target.name() + " is turned off. Turn it back on in the Content tab, or here.");
            row.removeAll();
            DeckButton play = new DeckButton("Play again", Deck.Look.PRIMARY, () -> { closePopup.run(); handlePlay(); })
                    .icon("play").height(38).fontSize(13);
            row.add(play);
            row.add(Box.createHorizontalStrut(10));
            row.add(undo);
            row.revalidate();
            row.repaint();
            block.revalidate();
        };
        turnOff.addActionListener(e -> doOff.run());
        playAgain.addActionListener(e -> {
            doOff.run();
            if (off[0] != null) { closePopup.run(); handlePlay(); }
        });
        undo.addActionListener(e -> {
            if (off[0] == null) return;
            try {
                CrashMods.enable(off[0]);
                off[0] = null;
            } catch (IOException | RuntimeException error) {
                text.setText("Could not turn it back on: " + error.getMessage());
                return;
            }
            try { refreshTable(); } catch (RuntimeException ignored) { }
            statusLabel.setText(target.name() + " is turned on again.");
            text.setText(target.name() + " is turned on again.");
            row.removeAll();
            row.add(playAgain);                        // offer it again, in case the player changes their mind
            row.add(Box.createHorizontalStrut(10));
            row.add(turnOff);
            row.revalidate();
            row.repaint();
        });
        row.add(playAgain);
        row.add(Box.createHorizontalStrut(10));
        row.add(turnOff);
        block.add(row);
        return block;
    }

    private void showCrashPopup(com.krovex.launcher.launch.CrashReader.Crash crash, CrashMods.Target target, boolean twice) {
        java.awt.Frame frame = launcherWindow;
        if (frame == null && SwingUtilities.getWindowAncestor(this) instanceof java.awt.Frame f) frame = f;
        if (!(frame instanceof javax.swing.JFrame window) || !window.isDisplayable()) return;
        if (!window.isVisible()) return;                         // the launcher is closing: nothing to show on
        window.setExtendedState(window.getExtendedState() & ~java.awt.Frame.ICONIFIED);
        window.toFront();
        launcherWindow = window;
        PopupCard card = new PopupCard(560, "warn", true, "Game crashed", installation.name() + " crashed");
        card.body().add(Box.createVerticalStrut(16));
        card.body().add(left(new DeckText("LIKELY CAUSE", Deck.mono(400, 9.5f, .18f), Deck.muted())));
        card.body().add(Box.createVerticalStrut(6));
        card.body().add(left(DeckText.wrap(crash.cause(), Deck.sans(500, 14.5f), Color.WHITE, 0).lineGap(1.45f)));
        if (twice) {
            String who = target != null ? target.name() : crash.mod();
            card.body().add(Box.createVerticalStrut(8));
            card.body().add(left(DeckText.wrap(who + " also caused the crash before this one.", Deck.sans(500, 13),
                    Deck.c(0xFFFCD34D), 0)));
        }
        Runnable[] closeHolder = {() -> { }};
        if (target != null) {
            card.body().add(Box.createVerticalStrut(14));
            card.body().add(crashModBlock(target, () -> closeHolder[0].run()));
        }
        if (!crash.error().isBlank()) {
            card.body().add(Box.createVerticalStrut(12));
            card.body().add(left(DeckText.wrap(crash.error(), Deck.mono(400, 11, 0), Deck.text2(), 4).lineGap(1.5f)));
        }
        card.body().add(Box.createVerticalStrut(10));
        card.body().add(left(DeckText.wrap(crash.sendable() ? "Report: " + gameDirRelative(crash.file())
                : "Use Copy report. Do not send " + crash.file().getFileName() + " itself: it may still hold your login.",
                Deck.mono(400, 10.5f, 0), Deck.muted(), 2)));
        JPanel actions = clear(new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 0)));
        actions.setAlignmentX(LEFT_ALIGNMENT);
        DeckButton copy = new DeckButton("Copy report", Deck.Look.PRIMARY, () -> java.awt.Toolkit.getDefaultToolkit()
                .getSystemClipboard().setContents(new java.awt.datatransfer.StringSelection(crash.report()), null))
                .icon("check").height(40).fontSize(13.5f);
        DeckButton folder = new DeckButton("Open folder", Deck.Look.NORMAL, () -> {
            try {
                new ProcessBuilder("explorer.exe", "/select," + crash.file().toAbsolutePath()).start();
            } catch (IOException ignored) { }
        }).icon("folder").height(40).fontSize(13.5f);
        DeckButton discord = new DeckButton("Discord", Deck.Look.NORMAL, () -> {
            try { Desktop.getDesktop().browse(java.net.URI.create("https://discord.gg/HZk2wXyQRu")); }
            catch (Exception ignored) { }
        }).icon("friends").height(40).fontSize(13.5f);
        FocusButton ok = new FocusButton("Close", Deck.Look.NORMAL);
        actions.add(copy);
        actions.add(folder);
        actions.add(discord);
        actions.add(ok);
        card.body().add(Box.createVerticalStrut(20));
        card.body().add(actions);
        Runnable close = openOverlay(card, ok, false);
        closeHolder[0] = close;
        ok.addActionListener(e -> close.run());
    }

    private String gameDirRelative(Path file) {
        try { return installation.gameDirectory().relativize(file).toString(); }
        catch (RuntimeException error) { return file.getFileName().toString(); }
    }

    // ------------------------------------------------------------------ sub-tab row

    private JComponent subTabRow() {
        JPanel row = clear(new JPanel(new RowLayout(12)));
        diskText = new DeckText("", Deck.mono(400, 11, 0), Deck.muted());
        DeckButton open = new DeckButton("Open folder", Deck.Look.NORMAL, () -> openFolder(installation.gameDirectory()))
                .icon("folder").height(34);
        open.setToolTipText("Open the instance folder");
        row.add(subTabs, RowLayout.LEFT);
        row.add(statusLabel, RowLayout.flex(0, 2000));
        row.add(diskText, RowLayout.RIGHT);
        row.add(open, RowLayout.RIGHT);
        ((RowLayout) row.getLayout()).compactable(open, "Open folder").giveWay(diskText, statusLabel);
        row.setPreferredSize(null);
        return fixedHeight(row, 40);
    }

    private void showTab(String key) {
        currentTab = key;
        tabCards.show(tabBody, key);
        if ("files".equals(key) && filesList != null) loadFiles();
        if ("logs".equals(key) && logsList != null) loadLogs();
        if ("worlds".equals(key)) loadWorlds();
        if ("servers".equals(key)) loadServers();
        maybeAutoCheck();
    }

    /** Measures how much disk space the instance folder takes (in the background, kept a minute). */
    private void measureDisk() {
        long[] known = DISK.get(installation.id());
        if (known != null) diskText.setText(human(known[0]) + " on disk");
        if (known != null && System.currentTimeMillis() - known[1] < 60_000) return;
        Path dir = installation.gameDirectory();
        Thread.ofVirtual().name("krovex-disk-" + installation.id()).start(() -> {
            long size = folderSize(dir);
            DISK.put(installation.id(), new long[] {size, System.currentTimeMillis()});
            SwingUtilities.invokeLater(() -> {
                diskText.setText(human(size) + " on disk");
                diskText.getParent().revalidate();
            });
        });
    }

    private static long folderSize(Path dir) {
        long[] total = {0};
        if (!Files.isDirectory(dir)) return 0;
        try {
            Files.walkFileTree(dir, new SimpleFileVisitor<>() {
                @Override public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) {
                    total[0] += attrs.size();
                    return FileVisitResult.CONTINUE;
                }
                @Override public FileVisitResult visitFileFailed(Path file, IOException exc) { return FileVisitResult.CONTINUE; }
            });
        } catch (IOException ignored) { }
        return total[0];
    }

    /** Said when a folder is opened while a log in it could not be cleaned (mostly: an old version is still running). */
    public static final String UNCHECKED_LOG = "Close the game before you send a log: one of them may still hold your login.";

    /** Opens a folder in Explorer; logs and crash files in it lose the player's login first (in the background). */
    private void openFolder(Path directory) {
        Thread.ofVirtual().start(() -> {
            boolean safe = com.krovex.launcher.launch.CrashLogCleaner.cleanAll(directory);
            String problem = safe ? null : UNCHECKED_LOG;
            try {
                Files.createDirectories(directory);
                Desktop.getDesktop().open(directory.toFile());
            } catch (IOException | UnsupportedOperationException | IllegalArgumentException error) {
                problem = "Could not open the folder: " + error.getMessage();
            }
            String message = problem;
            if (message != null) SwingUtilities.invokeLater(() -> statusLabel.setText(message));
        });
    }

    // ------------------------------------------------------------------ Content tab

    private JPanel contentArea() {
        JPanel area = clear(new JPanel(new BorderLayout(0, 16)));
        JPanel top = clear(new JPanel());
        top.setLayout(new BoxLayout(top, BoxLayout.Y_AXIS));

        searchField = new DeckField("Search this instance...", true).height(40).width(300);
        searchField.onChange(this::filterContent);
        searchField.setToolTipText("Search content");
        filterHolder = clear(new JPanel(new BorderLayout()));
        buildFilters(false);
        DeckButton addFiles = new DeckButton("Add files", Deck.Look.NORMAL, this::chooseFiles).icon("plus").height(40);
        addFiles.setToolTipText("Add mods, resource packs or shaders from your PC");
        DeckButton exploreButton = new DeckButton("Explore", Deck.Look.NORMAL, this::browseMods).icon("compass").height(40);
        exploreButton.setToolTipText("Find mods, resource packs and shaders on Modrinth");
        JPanel toolbar = clear(new JPanel(new RowLayout(12)));
        toolbar.add(searchField, RowLayout.flex(150, 300));
        toolbar.add(filterHolder, RowLayout.LEFT);
        toolbar.add(addFiles, RowLayout.RIGHT);
        toolbar.add(exploreButton, RowLayout.RIGHT);
        ((RowLayout) toolbar.getLayout()).compactable(addFiles, "Add files").compactable(exploreButton, "Explore");
        top.add(fixedHeight(toolbar, 40));
        top.add(Box.createVerticalStrut(16));

        // the two status strips: Modpack content (only for a linked pack) and the update checker
        modpackStrip = new Strip("box", 0, 0);
        viewModpackButton = new DeckButton("View content", Deck.Look.NORMAL, () -> {
            viewingModpack = !viewingModpack;
            refreshModpackSection();
            filterContent();
        }).height(32).fontSize(12.5f);
        DeckButton unlink = new DeckButton("Unlink", Deck.Look.NORMAL, this::unlinkModpack).icon("link").height(32).fontSize(12.5f);
        unlink.setToolTipText("Unlink modpack: list every file in one list again");
        updatePackButton = new DeckButton("Update", Deck.Look.PRIMARY, this::updateModpack).icon("down").height(32).fontSize(12.5f);
        updatePackButton.setVisible(false);
        modpackStrip.add(viewModpackButton, null).add(unlink, "Unlink").add(updatePackButton, null);
        updatesStrip = new Strip("down", 0xFFF5D99A, 0xFFB7862A);
        DeckButton rescan = DeckButton.iconButton("refresh", "Rescan the folder", () -> {
            ContentIcons.refreshLocal(installation.gameDirectory());
            refreshTable();
        });
        checkUpdatesButton = new DeckButton("Check for updates", Deck.Look.NORMAL, () -> checkForUpdates(true))
                .icon("spark").height(32).fontSize(12.5f);
        checkUpdatesButton.setToolTipText("Ask Modrinth if newer versions of your mods and packs exist");
        undoUpdateButton = new DeckButton("Undo last update", Deck.Look.NORMAL, this::undoLastUpdate).icon("undo").height(32).fontSize(12.5f);
        updateAllButton = new DeckButton("Update all", Deck.Look.PRIMARY, this::updateAll).icon("down").height(32).fontSize(12.5f);
        updatesStrip.add(rescan, null).add(checkUpdatesButton, "Check for updates").add(undoUpdateButton, "Undo last update")
                .add(updateAllButton, null);
        JPanel strips = clear(new JPanel(new StripsLayout()));
        strips.add(modpackStrip);
        strips.add(updatesStrip);
        top.add(fixedHeight(strips, 52));
        area.add(top, BorderLayout.NORTH);

        this.tableModel = new ContentTableModel(this::versionOf);
        JTable table = new JTable(this.tableModel) {
            @Override protected void processMouseEvent(MouseEvent event) {
                if (event.getID() == MouseEvent.MOUSE_PRESSED) {
                    putClientProperty("content.keyboardFocus", false);
                    repaint();
                }
                super.processMouseEvent(event);
            }

            @Override protected void processKeyEvent(java.awt.event.KeyEvent event) {
                putClientProperty("content.keyboardFocus", true);
                super.processKeyEvent(event);
                repaint();
            }

            @Override protected void paintComponent(Graphics graphics) {
                // deck rows: a hairline above every row, a darker band under disabled rows and a light one under the hovered row
                Graphics2D g = Deck.aa(graphics);
                Rectangle clip = graphics.getClipBounds();
                if (clip == null) clip = new Rectangle(0, 0, getWidth(), getHeight());
                int first = rowAtPoint(clip.getLocation());
                int last = rowAtPoint(new java.awt.Point(clip.x, clip.y + clip.height));
                if (first < 0) first = 0;
                if (last < 0) last = getRowCount() - 1;
                Object hovered = getClientProperty("content.hoverRow");
                for (int row = first; row <= last; row++) {
                    Rectangle cell = getCellRect(row, 0, true);
                    int model = convertRowIndexToModel(row);
                    if (model >= 0 && model < tableModel.entries.size() && !tableModel.entries.get(model).enabled()) {
                        g.setColor(Deck.c(0x4D090812));
                        g.fillRect(0, cell.y, getWidth(), cell.height);
                    }
                    if (hovered instanceof Integer h && h == row) {
                        g.setColor(new Color(255, 255, 255, 14));
                        g.fillRect(0, cell.y, getWidth(), cell.height);
                    }
                    if (row > 0) Deck.divider(g, 0, cell.y, getWidth());
                }
                g.dispose();
                super.paintComponent(graphics);
                boolean keyboardLead = isFocusOwner() && getClientProperty("content.keyboardFocus") == Boolean.TRUE;
                int lead = getSelectionModel().getLeadSelectionIndex();
                int leadColumn = getColumnModel().getSelectionModel().getLeadSelectionIndex();
                if (keyboardLead && lead >= 0 && lead < getRowCount() && leadColumn >= 0) {
                    Rectangle cell = getCellRect(lead, leadColumn, true);
                    Graphics2D u = (Graphics2D) graphics.create();
                    u.setColor(Deck.c(Deck.L1));
                    u.fillRect(cell.x + 4, cell.y + cell.height - 3, cell.width - 8, 2);
                    u.dispose();
                }
            }

            @Override public int getScrollableUnitIncrement(Rectangle visible, int orientation, int direction) {
                return orientation == SwingConstants.VERTICAL ? 22 : super.getScrollableUnitIncrement(visible, orientation, direction);
            }

            @Override protected void configureEnclosingScrollPane() {
                super.configureEnclosingScrollPane();
                if (SwingUtilities.getAncestorOfClass(JScrollPane.class, this) instanceof JScrollPane pane
                        && pane.getColumnHeader() != null) {
                    pane.getColumnHeader().setOpaque(false);
                }
            }

            @Override public String getToolTipText(MouseEvent event) {
                int column = columnAtPoint(event.getPoint());
                int row = rowAtPoint(event.getPoint());
                if (row >= 0 && column >= 0) {
                    int modelColumn = convertColumnIndexToModel(column);
                    var entry = tableModel.entries.get(convertRowIndexToModel(row));
                    if (modelColumn == COL_UPDATE) {
                        ModUpdates.Update update = updateFor(entry);
                        if (update == null) return null;
                        return update.currentVersion().isBlank() ? update.label()
                                : update.currentVersion() + " \u2192 " + update.newVersion();
                    }
                    if (modelColumn == COL_DELETE) return "Delete content (Shift-click: no question)";
                    if (modelColumn == COL_ENABLED) return entry.enabled() ? "Disable content" : "Enable content";
                    if (modelColumn == COL_NAME) return entry.fileName();
                }
                return null;
            }
        };
        com.krovex.launcher.ui.deck.DeckTable.style(table);
        table.setUI(new javax.swing.plaf.basic.BasicTableUI());
        table.setOpaque(false);
        table.setShowGrid(false);
        table.setIntercellSpacing(new Dimension(0, 0));
        table.setRowHeight(46);
        table.setForeground(Color.WHITE);
        table.setSelectionBackground(new Color(0, 0, 0, 0));
        table.setSelectionForeground(Color.WHITE);
        table.addFocusListener(new java.awt.event.FocusAdapter() {
            @Override public void focusGained(java.awt.event.FocusEvent event) {
                // Swing also hands focus over by itself after a click (cause TRAVERSAL_FORWARD), so ask deck.Focus
                if (com.krovex.launcher.ui.deck.Focus.keyboard()) table.putClientProperty("content.keyboardFocus", true);
                table.repaint();
            }
            @Override public void focusLost(java.awt.event.FocusEvent event) { table.repaint(); }
        });
        MouseAdapter hover = new MouseAdapter() {
            private void set(Integer row) {
                if (!Objects.equals(row, table.getClientProperty("content.hoverRow"))) {
                    table.putClientProperty("content.hoverRow", row);
                    table.repaint();
                }
            }
            @Override public void mouseMoved(MouseEvent event) {
                int row = table.rowAtPoint(event.getPoint());
                set(row < 0 ? null : row);
            }
            @Override public void mouseExited(MouseEvent event) { set(null); }
        };
        table.addMouseMotionListener(hover);
        table.addMouseListener(hover);
        hoverOnScroll = () -> {
            java.awt.PointerInfo pointer = java.awt.MouseInfo.getPointerInfo();
            if (pointer == null || !table.isShowing()) return;
            java.awt.Point at = pointer.getLocation();
            SwingUtilities.convertPointFromScreen(at, table);
            int row = table.getVisibleRect().contains(at) ? table.rowAtPoint(at) : -1;
            Integer now = row < 0 ? null : row;
            if (!Objects.equals(now, table.getClientProperty("content.hoverRow"))) {
                table.putClientProperty("content.hoverRow", now);
                table.repaint();
            }
        };
        contentTable = table;
        table.setToolTipText("");
        table.getTableHeader().setReorderingAllowed(false);
        table.getTableHeader().setResizingAllowed(false);
        table.getTableHeader().setDefaultRenderer(new HeadCell());
        table.getTableHeader().setPreferredSize(new Dimension(1, 34));
        CellView cells = new CellView();
        for (int c : new int[] {COL_NAME, COL_TYPE, COL_VERSION, COL_SIZE}) table.getColumnModel().getColumn(c).setCellRenderer(cells);
        var toggle = new ContentAction(false, this::toggleContent);
        var trash = new ContentAction(true, this::deleteContent);
        table.getColumnModel().getColumn(COL_ENABLED).setCellRenderer(toggle);
        table.getColumnModel().getColumn(COL_ENABLED).setCellEditor(toggle);
        table.getColumnModel().getColumn(COL_DELETE).setCellRenderer(trash);
        table.getColumnModel().getColumn(COL_DELETE).setCellEditor(trash);
        UpdateCell update = new UpdateCell();
        table.getColumnModel().getColumn(COL_UPDATE).setCellRenderer(update);
        table.getColumnModel().getColumn(COL_UPDATE).setCellEditor(update);
        tableModel.updatable = entry -> {
            ModUpdates.Update u = updateFor(entry);
            return u != null && !updateState.applying.contains(u.file());
        };
        table.setAutoCreateRowSorter(true);
        table.setTransferHandler(fileDrop);
        JScrollPane scroll = DeckScroll.of(table);
        scroll.getViewport().addChangeListener(event -> hoverOnScroll.run());
        scroll.setColumnHeaderView(table.getTableHeader());
        scroll.getColumnHeader().setOpaque(false);
        scroll.setVerticalScrollBarPolicy(JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED);
        scroll.getViewport().addComponentListener(new java.awt.event.ComponentAdapter() {
            @Override public void componentResized(java.awt.event.ComponentEvent e) { sizeColumns(scroll.getViewport().getWidth()); }
        });
        JPanel tableCard = new ClipCard(new BorderLayout());
        tableCard.add(scroll);
        contentBody.add(tableCard, "table");
        contentBody.add(emptyCard("box", "No content added yet",
                "Drop mods, packs or shaders on this page, or find some on Modrinth.",
                new DeckButton("Add files", Deck.Look.PRIMARY, this::chooseFiles).icon("plus").height(40).fontSize(13.5f),
                new DeckButton("Explore", Deck.Look.NORMAL, this::browseMods).icon("compass").height(40).fontSize(13.5f)), "empty");
        area.add(contentBody, BorderLayout.CENTER);
        return area;
    }

    /** The type filter pills with counts; "Other" only when there is something of that kind. */
    private void buildFilters(boolean withOther) {
        filtersHaveOther = withOther;
        String selected = activeFilter == null ? "all" : activeFilter.name();
        if (!withOther && "OTHER".equals(selected)) { selected = "all"; activeFilter = null; }
        filters = new PillGroup(40, key -> {
            activeFilter = "all".equals(key) ? null : InstalledContentScanner.Category.valueOf(key);
            filterContent();
        });
        filters.getAccessibleContext().setAccessibleName("Content type");
        filters.add("all", "All", null, "0");
        filters.add("MOD", "Mods", null, "0");
        filters.add("TEXTURE_PACK", "Texture packs", null, "0");
        filters.add("SHADER", "Shaders", null, "0");
        if (withOther) filters.add("OTHER", "Other", null, "0");
        for (Component c : filters.getComponents()) if (c instanceof DeckButton b) b.padX(14).fontSize(13f);
        filters.select(selected);
        filterHolder.removeAll();
        filterHolder.add(filters);
        filterHolder.revalidate();
        filterHolder.repaint();
    }

    /** Column widths: Name takes the rest; the others shrink a little on narrow windows. */
    private void sizeColumns(int width) {
        if (contentTable == null || width <= 0) return;
        boolean narrow = width < 1000;
        int[] fixed = narrow ? new int[] {0, 118, 92, 84, 76, 140, 46} : new int[] {0, 140, 112, 100, 88, 156, 46};
        int name = Math.max(160, width - java.util.Arrays.stream(fixed).sum());
        fixed[COL_NAME] = name;
        var columns = contentTable.getColumnModel();
        for (int view = 0; view < columns.getColumnCount(); view++) {
            TableColumn column = columns.getColumn(view);
            int w = fixed[column.getModelIndex()];
            if (column.getPreferredWidth() == w && column.getMinWidth() <= w && column.getMaxWidth() >= w) continue;
            column.setMinWidth(0);
            column.setMaxWidth(Integer.MAX_VALUE);
            column.setPreferredWidth(w);
            if (column.getModelIndex() != COL_NAME) { column.setMinWidth(w); column.setMaxWidth(w); }
        }
    }

    private void browseMods() {
        if (explore == null) {
            explore = new ExplorePanel(installation, this::refreshTable, () -> showCard("instance"));
            workspace.add(explore, "explore");
        } else {
            explore.refreshInstalled();
        }
        showCard("explore");
    }

    private void chooseFiles() {
        statusLabel.setText("Drag files from File Explorer onto this page.");
        ExplorerFiles.open(statusLabel::setText);
    }

    /** Files dropped anywhere on the page: added as content (and the Content tab comes to the front). */
    private final class FileDrop extends TransferHandler {
        @Override public boolean canImport(TransferSupport support) {
            return support.isDrop() && support.isDataFlavorSupported(DataFlavor.javaFileListFlavor);
        }

        @Override public boolean importData(TransferSupport support) {
            if (!canImport(support)) return false;
            try {
                Object payload = support.getTransferable().getTransferData(DataFlavor.javaFileListFlavor);
                if (payload instanceof List<?> files && files.stream().allMatch(File.class::isInstance)) {
                    if (!"content".equals(currentTab)) { subTabs.select("content"); showTab("content"); }
                    return addFiles(files.stream().map(File.class::cast).toList());
                }
            } catch (java.awt.datatransfer.UnsupportedFlavorException | IOException error) {
                JOptionPane.showMessageDialog(InstancePage.this, error.getMessage());
            }
            return false;
        }
    }

    private boolean addFiles(List<File> files) {
        if (beingCopied("adding files")) return false;
        boolean added = false;
        StringBuilder errors = new StringBuilder();
        for (File file : files) {
            try {
                Path destination = contentDestination(file);
                Files.createDirectories(destination.getParent());
                String filename = destination.getFileName().toString();
                int extension = filename.lastIndexOf('.');
                for (int copy = 1; ; copy++) {
                    Path candidate = copy == 1 ? destination : destination.resolveSibling(
                            filename.substring(0, extension) + " (" + copy + ")" + filename.substring(extension));
                    if (Files.exists(candidate.resolveSibling(candidate.getFileName() + ".disabled"))) continue;
                    try {
                        Files.copy(file.toPath(), candidate);
                        break;
                    } catch (java.nio.file.FileAlreadyExistsException ignored) {
                        // A manual upload keeps both archives.
                    }
                }
                added = true;
            } catch (IOException error) {
                errors.append(file.getName()).append(" \u2014 ").append(error.getMessage()).append('\n');
            }
        }
        refreshTable();
        if (!errors.isEmpty()) {
            JOptionPane.showMessageDialog(this, errors.toString(), "Some files could not be added",
                    JOptionPane.WARNING_MESSAGE);
        }
        return added;
    }

    private Path contentDestination(File file) throws IOException {
        String lower = file.getName().toLowerCase(Locale.ROOT);
        if (!file.isFile() || (!lower.endsWith(".jar") && !lower.endsWith(".zip"))) {
            throw new IOException("Choose a mod JAR or a resource pack or shader ZIP.");
        }
        try (var archive = new java.util.zip.ZipFile(file)) {
            if (lower.endsWith(".jar")) {
                if (java.util.stream.Stream.of("fabric.mod.json", "quilt.mod.json",
                        "META-INF/mods.toml", "META-INF/neoforge.mods.toml", "mcmod.info")
                        .noneMatch(name -> archive.getEntry(name) != null)) {
                    throw new IOException("No supported mod metadata was found in the JAR.");
                }
                return installation.modsDirectory().resolve(file.getName());
            }
            if (archive.stream().anyMatch(entry -> entry.getName().startsWith("shaders/"))) {
                return installation.shaderPacksDirectory().resolve(file.getName());
            }
            if (archive.getEntry("pack.mcmeta") != null &&
                    archive.stream().anyMatch(entry -> entry.getName().startsWith("assets/"))) {
                return installation.resourcePacksDirectory().resolve(file.getName());
            }
            throw new IOException("The ZIP does not appear to be a resource pack or shader pack.");
        }
    }

    private Path contentFolder(InstalledContentScanner.Category category) {
        return switch (category) {
            case MOD -> installation.modsDirectory();
            case TEXTURE_PACK -> installation.resourcePacksDirectory();
            case SHADER -> installation.shaderPacksDirectory();
            case OTHER -> null;
        };
    }

    private Path contentPath(Path folder, InstalledContentScanner.ContentEntry entry) {
        Path normal = folder.resolve(entry.fileName());
        if (entry.enabled() || Files.exists(normal)) return normal;
        return folder.resolve(".krovex-disabled").resolve(entry.fileName());
    }

    private void toggleContent(int row) {
        var entry = tableModel.entries.get(row);
        Path folder = contentFolder(entry.category());
        if (folder == null) return;
        if (beingCopied("changing its files")) { refreshTable(); return; }
        String name = entry.fileName();
        String suffix = ".disabled";
        String newName = entry.enabled() ? name + suffix : name.substring(0, name.length() - suffix.length());
        try {
            Path source = contentPath(folder, entry);
            Path target = folder.resolve(newName);
            if (entry.enabled() && Files.isDirectory(source)) {
                if (Files.exists(target)) throw new IOException("An item with that disabled name already exists.");
                Path hidden = folder.resolve(".krovex-disabled");
                Files.createDirectories(hidden);
                target = hidden.resolve(newName);
            }
            try {
                Files.move(source, target);
            } catch (java.nio.file.FileSystemException busy) {
                if (Files.exists(target) || !Files.exists(source)) throw busy;
                Path from = source, to = target;
                fileInUse(entry, entry.enabled() ? "disable" : "enable", () -> {
                    if (!Files.exists(from) || Files.exists(to)) return false;
                    try { Files.move(from, to); return true; } catch (IOException again) { return false; }
                });
                return;
            }
            ContentAction.animate(contentTable, newName, !entry.enabled());
            refreshTable();
        } catch (IOException error) {
            JOptionPane.showMessageDialog(this, error.getMessage(), "Could not change content state",
                    JOptionPane.ERROR_MESSAGE);
        }
    }

    private void deleteContent(int row) {
        var entry = tableModel.entries.get(row);
        Path folder = contentFolder(entry.category());
        if (folder == null) return;
        Path file = contentPath(folder, entry);
        Runnable delete = () -> {
            if (beingCopied("deleting its files")) return;
            try {
                if (inUse(file)) {                                   // asked first, so Windows never shows a Recycling box that does nothing
                    fileInUse(entry, "delete", () -> trashFile(file));
                    return;
                }
                if (!trashFile(file)) {
                    if (Files.exists(file)) fileInUse(entry, "delete", () -> trashFile(file));
                    else refreshTable();
                    return;
                }
                if (explore != null) explore.contentDeleted(file);
                ContentIcons.refreshLocal(folder);
                refreshTable();
            } catch (RuntimeException error) {
                statusLabel.setText("Could not delete content: " + error.getMessage());
            }
        };
        if (ContentAction.shiftClick()) { delete.run(); return; }      // Shift-click: delete at once, no popup
        JComponent icon = new IconBox(iconFor(entry, 34), 34);
        showCentredConfirm("Delete file", "Delete " + displayNames.getOrDefault(entry.fileName(), entry.fileName()) + "?",
                "It is moved to the Recycle Bin, so you can still get it back from there.",
                "Tip: Shift-click the delete button to delete without this popup.",
                previewRow(icon, displayNames.getOrDefault(entry.fileName(), entry.fileName()), entry.fileName()),
                "Yes, delete", delete);
    }

    /** The Recycle Bin; true only when the file is really gone from its folder afterwards. */
    private static boolean trashFile(Path file) {
        try {
            if (!Files.exists(file)) return true;
            boolean moved = Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.MOVE_TO_TRASH)
                    && Desktop.getDesktop().moveToTrash(file.toFile());
            return moved && !Files.exists(file);
        } catch (RuntimeException error) {
            return false;
        }
    }

    /**
     * True when another program has this file (or a file in this folder) open, so Windows would refuse to move it.
     * Checked by renaming it next to itself and straight back; a name change that fails changes nothing.
     */
    static boolean inUse(Path file) {
        if (file == null || !Files.exists(file)) return false;
        Path probe = file.resolveSibling(file.getFileName() + ".krovex-check");
        if (Files.exists(probe)) return false;
        try {
            Files.move(file, probe);
        } catch (IOException busy) {
            return true;
        }
        for (int i = 0; i < 20; i++) {                                 // put it back; try hard, it must never stay renamed
            try {
                Files.move(probe, file);
                return false;
            } catch (IOException e) {
                try { Thread.sleep(25); } catch (InterruptedException stop) { Thread.currentThread().interrupt(); break; }
            }
        }
        return false;
    }

    /**
     * The file is open in another program. When this launcher started the instance's game, offer to do it the moment
     * the game closes; otherwise say what to close and offer Try again.
     */
    private void fileInUse(InstalledContentScanner.ContentEntry entry, String verb, java.util.function.BooleanSupplier action) {
        String shown = displayNames.getOrDefault(entry.fileName(), entry.fileName());
        boolean gameOpen = ACTIVE_LAUNCHES.containsKey(installation.id());
        JComponent preview = previewRow(new IconBox(iconFor(entry, 34), 34), shown, entry.fileName());
        if (gameOpen) {
            popup("File in use", "lock", false, "Minecraft is using this file",
                    "The game keeps its mods open while it runs, so Windows won't let anything " + verb + " " + shown
                            + " right now. Krovex can do it the moment you close the game.",
                    null, preview, "Do it when the game closes", () -> {
                        AFTER_GAME.computeIfAbsent(installation.id(), k -> new ArrayList<>()).add(action);
                        statusLabel.setText("Will " + verb + " " + shown + " when Minecraft closes.");
                    });
        } else {
            popup("File in use", "lock", false, "Another program is using this file",
                    "Windows won't let anything " + verb + " " + shown + " while it is open. Usually that is Minecraft "
                            + "(also one started outside Krovex). Close it, then try again.",
                    null, preview, "Try again", () -> {
                        if (inUse(contentFolder(entry.category()) == null ? null : contentPath(contentFolder(entry.category()), entry))) {
                            fileInUse(entry, verb, action);
                        } else if (action.getAsBoolean()) {
                            refreshTable();
                            statusLabel.setText("Done: " + verb + " " + shown + ".");
                        } else {
                            refreshTable();
                        }
                    });
        }
        refreshTable();
    }

    /**
     * Runs the changes waiting for this instance's game. Windows can take a moment to let go of the files after the
     * game ends, so anything that still fails is tried again a few times, a second apart.
     */
    private void runAfterGame(String id, int round) {
        List<java.util.function.BooleanSupplier> waiting = AFTER_GAME.get(id);
        if (waiting == null || waiting.isEmpty()) return;
        javax.swing.Timer later = new javax.swing.Timer(round == 0 ? 1500 : 1000, e -> {
            int before = waiting.size();
            waiting.removeIf(java.util.function.BooleanSupplier::getAsBoolean);
            int done = before - waiting.size();
            if (!waiting.isEmpty() && round < 5 && !ACTIVE_LAUNCHES.containsKey(id)) { runAfterGame(id, round + 1); return; }
            if (done > 0) statusLabel.setText(done == 1 ? "Done: the change waiting for the game to close." : "Done: " + done + " changes waiting for the game to close.");
            if (!waiting.isEmpty()) statusLabel.setText(waiting.size() + (waiting.size() == 1 ? " change" : " changes") + " could not be made: a file is still in use.");
            if (waiting.isEmpty()) AFTER_GAME.remove(id);
            if (installation.id().equals(id)) refreshTable();
        });
        later.setRepeats(false);
        later.start();
    }

    // ------------------------------------------------------------------ imported modpack (Content tab)

    private boolean inModpack(InstalledContentScanner.ContentEntry entry) {
        return modpack != null && modpack.has(contentPaths.get(entry));
    }

    /** Counts, pack name and button text of the Modpack content strip, from what is in the instance right now. */
    private void refreshModpackSection() {
        if (modpackStrip == null) return;
        modpackStrip.setVisible(modpack != null);
        modpackStrip.getParent().revalidate();
        if (modpack == null) {
            viewingModpack = false;
            return;
        }
        int inPack = 0, extra = 0;
        for (var entry : scannedContent) {
            if (inModpack(entry)) inPack++; else extra++;
        }
        modpackStrip.setTexts(viewingModpack ? "Modpack files" : "Modpack content", null,
                modpack.name() + "  \u00b7  " + inPack + (inPack == 1 ? " file" : " files")
                        + (viewingModpack ? "" : "  \u00b7  showing your " + extra + (extra == 1 ? " addition" : " additions")));
        modpackStrip.setToolTipText("Provided by " + modpack.name());
        viewModpackButton.setText(viewingModpack ? "Your additions" : "View content");
        viewModpackButton.icon(viewingModpack ? "arrowLeft" : null);
        viewModpackButton.setToolTipText(viewingModpack ? "Back to what you added on top of the modpack"
                : "Show the files that came with the modpack");
        modpackStrip.revalidate();
        modpackStrip.repaint();
    }

    // ---- the pack itself has a newer version on Modrinth

    /** When Modrinth was last asked about the files that are here now, 0 = not yet. */
    private long checkedAt() {
        return PACK_CHANGED.contains(installation.id()) ? 0 : ModUpdates.lastCheck(krovexHome, installation.id());
    }

    private ModrinthPacks.PackUpdate packUpdate() {
        PackCheck check = PACK_CHECKS.get(installation.id());
        return modpack == null || check == null ? null : check.update();
    }

    private void refreshPackUpdate() {
        if (updatePackButton == null) return;
        ModrinthPacks.PackUpdate update = packUpdate();
        boolean working = PackInstalls.installing(installation.id()) && !copying(installation.id());
        updatePackButton.setVisible(update != null || working);
        updatePackButton.setText(working ? "Updating\u2026" : update == null ? "Update" : "Update to " + packNumber(update.to().number()));
        updatePackButton.setEnabled(!working && !updateState.working && !updateState.checking);
        if (update != null) updatePackButton.setToolTipText(modpack.name() + " " + update.from().number() + " \u2192 " + update.to().number());
        if (modpackStrip.getParent() != null) modpackStrip.getParent().revalidate();
        modpackStrip.revalidate();
        modpackStrip.repaint();
    }

    /** Pack versions can be long ("26.7.0+mc1.21.11.fabric"): the button shows the short part, the tooltip all of it. */
    private static String packNumber(String number) {
        String part = number.indexOf('+') > 0 ? number.substring(0, number.indexOf('+')) : number;
        return part.length() <= 16 ? part : part.substring(0, 15) + "\u2026";
    }

    /** Asks Modrinth for a newer version of the pack, off the event thread. {@code now}: also when it was asked just before. */
    private void checkModpack(boolean now) {
        if (modpack == null || PackInstalls.installing(installation.id())) return;
        PackCheck before = PACK_CHECKS.get(installation.id());
        if (!now && before != null && System.currentTimeMillis() - before.time() < ModUpdates.AUTO_INTERVAL_MS) return;
        String id = installation.id();
        PACK_CHECKS.put(id, new PackCheck(System.currentTimeMillis(), before == null ? null : before.update()));
        Thread.ofVirtual().name("krovex-pack-check-" + id).start(() -> {
            try {
                ModrinthPacks.PackUpdate found = ModrinthPacks.origin(installation) == null ? null : ModrinthPacks.check(installation);
                PACK_CHECKS.put(id, new PackCheck(System.currentTimeMillis(), found));
            } catch (IOException | RuntimeException offline) {
                PACK_CHECKS.computeIfPresent(id, (key, check) -> new PackCheck(0, check.update()));   // nothing to say: the next look asks again
                return;
            }
            SwingUtilities.invokeLater(this::refreshPackUpdate);
        });
    }

    /** True (and says so) while this instance's modpack is being updated: {@code before} has to wait. */
    private boolean packUpdating(String before) {
        if (beingCopied(before)) return true;
        if (!PackInstalls.installing(installation.id())) return false;
        statusLabel.setText("The modpack is being updated. Wait for it to finish before " + before + ".");
        return true;
    }

    private void updateModpack() {
        ModrinthPacks.PackUpdate update = packUpdate();
        if (update == null || updateState.working || updateState.checking) return;
        if (ACTIVE_LAUNCHES.containsKey(installation.id())) {
            statusLabel.setText("Close Minecraft before updating the modpack: the game keeps its files locked.");
            return;
        }
        String warning = ModrinthPacks.warning(installation, update);
        popup("Update modpack", "down", false, "Update to " + packNumber(update.to().number()) + "?",
                "The files of " + modpack.name() + " change from " + update.from().number() + " to " + update.to().number()
                        + ". What you added yourself, your worlds, your options and what you switched off stay as they are."
                        + (warning == null ? "" : " " + warning),
                "Undo last update puts the old version back.", null, "Update", () -> runPackUpdate(update));
    }

    private void runPackUpdate(ModrinthPacks.PackUpdate update) {
        ModUpdates.State state = updateState;
        if (state.working || state.checking || PackInstalls.installing(installation.id())) return;
        if (ACTIVE_LAUNCHES.containsKey(installation.id())) {
            statusLabel.setText("Close Minecraft before updating the modpack: the game keeps its files locked.");
            return;
        }
        String name = (modpack == null ? installation.name() : modpack.name()) + " " + update.to().number();
        state.working = true;
        PackInstalls.start(installation.id(), "Updating modpack", name, job -> ModrinthPacks.update(installation, update, job),
                (job, changed) -> {
                    PACK_CHECKS.put(installation.id(), new PackCheck(System.currentTimeMillis(), null));
                    state.updates.clear();                               // the files changed: the old check no longer fits
                    PACK_CHANGED.add(installation.id());
                    endPackUpdate(changed);
                    PackInstalls.card(job, name).finished("Modpack updated", "Undo last update puts the old version back.", null, null, null);
                }, (job, problem) -> {
                    endPackUpdate(problem == null ? "Update cancelled. The modpack is as it was." : "Could not update the modpack: " + problem);
                    if (problem == null) PackInstalls.card(job, name).stopped("Update cancelled", "Nothing was changed.");
                    else PackInstalls.card(job, name).failed("Update failed", problem);
                });
        state.changed();
        refreshPackUpdate();
    }

    /** Runs on the event thread; the page may be closed by then (another page of this instance hears it through the state). */
    private void endPackUpdate(String message) {
        ModUpdates.State state = updateState;
        Path game = installation.gameDirectory();
        saveInstallations();                                             // Minecraft or the loader may be a newer one now
        state.undo = ModUpdates.lastUndo(game);
        state.undoLoaded = true;
        state.working = false;
        state.message = message == null || message.isBlank() ? "The modpack was updated." : message;
        state.announce = true;
        ContentIcons.refreshLocal(game);
        if (explore != null) explore.refreshInstalled();
        PackInstalls.refreshInstalled();
        state.changed();
    }

    private void saveInstallations() {
        try {
            installationStore.save();
        } catch (RuntimeException error) {
            statusLabel.setText("Could not save the instance: " + error.getMessage());
        }
    }

    /** For an instance imported before the record existed: pick its pack file, its files become "Modpack content". */
    private void linkModpack() {
        java.awt.Window window = SwingUtilities.getWindowAncestor(this);
        statusLabel.setText("Choose the modpack file this instance came from\u2026");
        Thread.ofVirtual().start(() -> {
            String message;
            try {
                List<File> picked = NativeFilePicker.open(window, "Choose the modpack this instance came from", false,
                        "mrpack", "krovexpack", "zip");
                if (picked == null || picked.isEmpty()) {
                    message = " ";
                } else {
                    ModpackRecord.Linked linked = ModpackRecord.link(installation, picked.getFirst().toPath());
                    message = "Linked \"" + linked.name() + "\": " + linked.matched()
                            + (linked.matched() == 1 ? " file is" : " files are") + " now shown as Modpack content.";
                }
            } catch (IOException | RuntimeException error) {
                message = "Could not link that file: " + error.getMessage();
            }
            String shown = message;
            SwingUtilities.invokeLater(() -> {
                statusLabel.setText(shown);
                viewingModpack = false;
                refreshTable();
            });
        });
    }

    private void unlinkModpack() {
        if (modpack == null || packUpdating("unlinking it")) return;
        popup("Unlink modpack", "link", false, "Unlink \"" + modpack.name() + "\"?",
                "The files stay in the instance. They are just shown as one normal list again, without the Modpack content strip.",
                "You can link it again with More > Link a modpack file.", null, "Unlink", () -> {
                    if (packUpdating("unlinking it")) return;
                    ModpackRecord.unlink(installation.gameDirectory());
                    PACK_CHECKS.remove(installation.id());                // no longer from Modrinth: nothing to update to
                    PackInstalls.refreshInstalled();
                    viewingModpack = false;
                    refreshTable();
                });
    }

    private void refreshTable() {
        List<InstalledContentScanner.ContentEntry> all = new ArrayList<>(scanner.scan(installation));
        for (var category : InstalledContentScanner.Category.values()) {
            Path folder = contentFolder(category);
            if (folder == null) continue;
            Path disabled = folder.resolve(".krovex-disabled");
            if (!Files.isDirectory(disabled)) continue;
            try (var children = Files.list(disabled)) {
                children.filter(Files::isDirectory).forEach(path -> {
                    String name = path.getFileName().toString();
                    if (name.endsWith(".disabled") && !Files.exists(folder.resolve(name))) {
                        all.add(new InstalledContentScanner.ContentEntry(name, category, 0, false));
                    }
                });
            } catch (IOException ignored) {
                // The rest of the instance remains available if this directory cannot be read.
            }
        }
        all.sort(java.util.Comparator.comparing(InstalledContentScanner.ContentEntry::fileName,
                String.CASE_INSENSITIVE_ORDER));
        scannedContent = List.copyOf(all);
        contentPaths.clear();
        displayNames.clear();
        for (var entry : scannedContent) {
            Path folder = contentFolder(entry.category());
            if (folder != null) contentPaths.put(entry, contentPath(folder, entry));
            String name = entry.fileName();
            // Minecraft colour codes in a pack's name (the section sign and the character after it) are not text
            String title = name.replaceAll("\u00a7.?", "").replaceFirst("(?i)\\.(jar|zip)(\\.disabled)?$", "")
                    .replaceFirst("[-_ ]v?\\d.*$", "").replaceAll("[-_]+", " ").replaceAll("\\s+", " ").strip();
            displayNames.put(name, title.isEmpty() ? name : title);
        }
        // an update whose file was renamed, disabled, deleted or replaced is no longer valid
        if (!updateState.working) updateState.updates.keySet().removeIf(path -> !contentPaths.containsValue(path));
        modpack = ModpackRecord.read(installation.gameDirectory());
        boolean other = scannedContent.stream().anyMatch(e -> e.category() == InstalledContentScanner.Category.OTHER);
        if (other != filtersHaveOther) buildFilters(other);
        refreshModpackSection();
        filterContent();
        refreshUpdateControls();
        if (chipRow != null && headerCard != null) rebuildChips();         // a pack update can move Minecraft or the loader on
        if (subTabs != null) subTabs.setCount("content", Integer.toString(scannedContent.size()));
        if (stats != null) stats.repaint();
    }

    // ------------------------------------------------------------------ mod update checker (Modrinth)

    private ModUpdates.Update updateFor(InstalledContentScanner.ContentEntry entry) {
        Path path = contentPaths.get(entry);
        return path == null ? null : updateState.updates.get(path);
    }

    /** Texts and buttons of the updates strip, from the shared state. */
    private void refreshUpdateControls() {
        if (checkUpdatesButton == null || updateAllButton == null) return;
        boolean checking = updateState.checking, copying = copying(installation.id()), working = updateState.working && !copying;
        int count = updateState.updates.size();
        checkUpdatesButton.setText(checking ? "Checking\u2026" : "Check for updates");
        updatesStrip.setFull(checkUpdatesButton, checking ? "Checking\u2026" : "Check for updates");
        checkUpdatesButton.setEnabled(!checking && !working && !copying);
        updateAllButton.setText(working ? "Updating\u2026" : "Update all");
        updateAllButton.setVisible(count > 0 || working);
        updateAllButton.setEnabled(!working && !checking && !copying && count > 0);
        if (!updateState.undoLoaded) {                    // once per launcher start: a small folder listing
            updateState.undo = ModUpdates.lastUndo(installation.gameDirectory());
            updateState.undoLoaded = true;
        }
        refreshPackUpdate();
        ModUpdates.UndoInfo undo = updateState.undo;
        undoUpdateButton.setVisible(undo != null);
        undoUpdateButton.setEnabled(!working && !checking && !copying);
        if (undo != null) {
            undoUpdateButton.setToolTipText("Put back the " + (undo.files() == 1 ? "file" : undo.files() + " files")
                    + " from before the update of " + undoTime(undo.time()));
        }
        long checked = checkedAt();
        String main, muted;
        if (copying) { main = "Copying"; muted = "this instance"; }
        else if (working) { main = "Updating"; muted = "content"; }
        else if (checking) { main = "Checking"; muted = "Modrinth"; }
        else if (count > 0) { main = count == 1 ? "1 update" : count + " updates"; muted = "waiting"; }
        else if (checked > 0) { main = "Everything"; muted = "up to date"; }
        else { main = "Updates"; muted = "not checked yet"; }
        updatesStrip.setTexts(main, muted, checked > 0 ? "checked " + ago(checked) : "Modrinth is asked about every file here");
        updatesStrip.revalidate();
        updatesStrip.repaint();
        if (contentTable != null) contentTable.repaint();
        if (stats != null) stats.repaint();
    }

    /** Runs on the event thread whenever a check or an update of this instance made progress (any page showing it). */
    private void updatesChanged() {
        if (tableModel == null) return;
        if (contentTable != null && contentTable.isEditing()) contentTable.getCellEditor().cancelCellEditing();
        refreshTable();
        tableModel.fireTableDataChanged();
        if (updateState.announce && !updateState.message.isBlank()) {
            updateState.announce = false;
            statusLabel.setText(updateState.message);
        }
    }

    /** The automatic check: Content tab on screen, switch on (Settings > Privacy), at most once per 30 minutes per instance. */
    private void maybeAutoCheck() {
        if (!isDisplayable() || !"content".equals(currentTab)) return;
        if (!preferences.flag("updates.modrinth.auto", true)) return;
        checkModpack(false);
        if (updateState.checking || updateState.working) return;
        if (System.currentTimeMillis() - ModUpdates.lastCheck(krovexHome, installation.id()) < ModUpdates.AUTO_INTERVAL_MS) return;
        checkForUpdates(false);
    }

    /** Hashes the instance's files and asks Modrinth, off the event thread. {@code manual}: always say what was found. */
    private void checkForUpdates(boolean manual) {
        ModUpdates.State state = updateState;
        if (state.checking || state.working) return;
        refreshTable();
        checkModpack(manual);
        List<ModUpdates.Candidate> candidates = new ArrayList<>();
        for (var entry : scannedContent) {
            Path path = contentPaths.get(entry);
            if (path != null) candidates.add(new ModUpdates.Candidate(path, entry.category(), entry.enabled()));
        }
        String minecraft = installation.minecraftVersion();
        String loader = installation.loader().name().toLowerCase(Locale.ROOT);
        String id = installation.id();
        Path home = krovexHome;
        state.checking = true;
        if (manual) statusLabel.setText("Checking Modrinth for updates\u2026");
        refreshUpdateControls();
        Thread.ofVirtual().name("krovex-mod-updates-" + id).start(() -> {
            try {
                ModUpdates.Result result = ModUpdates.check(minecraft, loader, candidates);
                state.updates.clear();
                state.updates.putAll(result.updates());
                PACK_CHANGED.remove(id);
                int count = result.updates().size();
                state.message = count > 0 ? (count == 1 ? "1 update is available." : count + " updates are available.")
                        : result.known() == 0 ? "None of these files are from Modrinth, so there is nothing to update."
                        : "Everything from Modrinth is up to date.";
                state.announce = manual || count > 0;
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            } catch (IOException | RuntimeException error) {
                state.message = "Could not check for updates: " + ModUpdates.describe(error);
                state.announce = manual;
            } finally {
                ModUpdates.markChecked(home, id);
                state.checking = false;
                state.changed();
            }
        });
    }

    private void updateRow(int modelRow) {
        if (modelRow < 0 || modelRow >= tableModel.entries.size()) return;
        ModUpdates.Update update = updateFor(tableModel.entries.get(modelRow));
        if (update == null) return;
        // a mod's update goes together with the waiting updates of the mods it needs
        List<ModUpdates.Update> group = new ArrayList<>(List.of(update));
        for (ModUpdates.Update other : updateState.updates.values()) {
            if (other != update && update.requires().contains(other.projectId())) group.add(other);
        }
        int needy = needingMods(group);
        if (needy == 0) {
            runUpdates(group);
            return;
        }
        // nothing is added to an instance without saying so first
        popup("Update content", "down", false, "Update and add needed mods?",
                update.newFileName() + " needs a mod this instance may not have. If it is missing, it is downloaded "
                        + "from Modrinth and added too, with anything it needs.",
                "Undo last update removes it again and puts the old file back.", null, "Update", () -> runUpdates(group));
    }

    /** How many of these updates need a mod that looks missing in the instance (those mods get added). */
    private static int needingMods(List<ModUpdates.Update> updates) {
        int count = 0;
        for (ModUpdates.Update update : updates) {
            if (update.enabled() && !update.missing().isEmpty()) count++;
        }
        return count;
    }

    private void updateAll() {
        List<ModUpdates.Update> all = new ArrayList<>(updateState.updates.values());
        if (all.isEmpty() || updateState.working) return;
        all.sort(java.util.Comparator.comparing(update -> update.file().getFileName().toString(), String.CASE_INSENSITIVE_ORDER));
        int needy = needingMods(all);
        String adds = needy == 0 ? "None of them needs a mod you do not have."
                : (needy == 1 ? "1 of them needs" : needy + " of them need") + " mods this instance may not have: missing ones are added too.";
        popup("Update content", "down", false, all.size() == 1 ? "Update 1 file?" : "Update " + all.size() + " files?",
                "The newest versions for Minecraft " + installation.minecraftVersion() + " are downloaded from Modrinth and checked. "
                        + adds + " If the game stops working afterwards, Undo last update puts everything back.",
                "The old files also go to the Recycle Bin. Nothing else is touched.", null, "Update all", () -> runUpdates(all));
    }

    private static String undoTime(long time) {
        return DateTimeFormatter.ofPattern("MMM d, HH:mm", Locale.ENGLISH)
                .format(Instant.ofEpochMilli(time).atZone(ZoneId.systemDefault()));
    }

    /** Puts the files of the last update run back (after a question), off the event thread. */
    private void undoLastUpdate() {
        ModUpdates.State state = updateState;
        ModUpdates.UndoInfo undo = state.undo;
        if (undo == null || state.working || state.checking) return;
        if (ACTIVE_LAUNCHES.containsKey(installation.id())) {
            statusLabel.setText("Close Minecraft before undoing the update: the game keeps its files locked.");
            return;
        }
        String count = undo.files() == 1 ? "1 file" : undo.files() + " files";
        popup("Undo update", "undo", false, "Undo the last update?",
                count + " from the update of " + undoTime(undo.time())
                        + (undo.files() == 1 ? " goes back to the version it had before. The newer file is moved to the Recycle Bin."
                        : " go back to the version they had before. The newer files are moved to the Recycle Bin."),
                "Use this when the game stopped working after an update.", null, "Undo update", () -> {
                    if (state.working || state.checking) return;
                    state.working = true;
                    state.changed();
                    Path game = installation.gameDirectory();
                    Thread.ofVirtual().name("krovex-mod-undo-" + installation.id()).start(() -> {
                        String message;
                        try {
                            ModUpdates.UndoResult result = ModUpdates.undo(game);
                            message = (result.restored() == 1 ? "1 file put back" : result.restored() + " files put back")
                                    + (result.problems().isEmpty() ? (result.restored() == 1 ? ". The newer file is in the Recycle Bin." : ". The newer files are in the Recycle Bin.")
                                    : ". " + result.problems().size() + " could not be put back: " + result.problems().get(0));
                        } catch (IOException | RuntimeException error) {
                            message = "Could not undo the update: " + ModUpdates.describe(error);
                        }
                        boolean packBack = ModrinthPacks.afterUndo(installation);   // it was a modpack update
                        PACK_CHECKS.remove(installation.id());
                        if (packBack) PACK_CHANGED.add(installation.id());
                        state.undo = ModUpdates.lastUndo(game);
                        state.updates.clear();                 // the files changed: the old check no longer fits
                        state.working = false;
                        state.message = message;
                        state.announce = true;
                        SwingUtilities.invokeLater(() -> {
                            if (packBack) saveInstallations();
                            PackInstalls.refreshInstalled();
                            checkModpack(true);
                            ContentIcons.refreshLocal(game);
                            if (explore != null) explore.refreshInstalled();
                            state.changed();
                        });
                    });
                });
    }

    /** Downloads, verifies and swaps the given files one after another, with the progress card in the corner. */
    private void runUpdates(List<ModUpdates.Update> updates) {
        ModUpdates.State state = updateState;
        if (updates.isEmpty() || state.working || state.checking) return;
        if (ACTIVE_LAUNCHES.containsKey(installation.id())) {
            statusLabel.setText("Close Minecraft before updating: the game keeps its files locked.");
            return;
        }
        state.working = true;
        for (ModUpdates.Update update : updates) state.applying.add(update.file());
        state.changed();
        java.awt.Window window = launcherWindow != null ? launcherWindow : SwingUtilities.getWindowAncestor(this);
        String heading = updates.size() == 1 ? updates.get(0).newFileName() : updates.size() + " files";
        com.krovex.launcher.ui.ExportToast toast = window instanceof javax.swing.JFrame frame
                ? com.krovex.launcher.ui.ExportToast.show(frame, "Updating content", heading) : null;
        ModUpdates.Batch batch = ModUpdates.beginBatch(installation.gameDirectory());
        Thread.ofVirtual().name("krovex-mod-update-" + installation.id()).start(() -> {
            int done = 0;
            List<String> failures = new ArrayList<>();
            List<String> addedMods = new ArrayList<>();
            java.util.Set<Path> folders = new java.util.LinkedHashSet<>();
            for (int index = 0; index < updates.size(); index++) {
                ModUpdates.Update update = updates.get(index);
                if (toast != null) {
                    toast.step("Downloading " + update.newFileName() + (updates.size() > 1
                            ? "  (" + (index + 1) + " of " + updates.size() + ")" : ""), (double) index / updates.size());
                }
                try {
                    ModUpdates.apply(update, batch);
                    state.updates.remove(update.file());
                    if (update.file().getParent() != null) folders.add(update.file().getParent());
                    done++;
                    if (update.enabled() && !update.missing().isEmpty()) {
                        try {                               // mods the new version needs and the instance lacks
                            addedMods.addAll(ModUpdates.addMissing(update, update.file().getParent(),
                                    installation.minecraftVersion(), installation.loader().name().toLowerCase(Locale.ROOT), batch));
                        } catch (IOException | RuntimeException error) {
                            failures.add("a mod needed by " + update.newFileName() + ": " + ModUpdates.describe(error));
                        } catch (InterruptedException stopped) {
                            Thread.currentThread().interrupt();
                        }
                    }
                } catch (IOException | RuntimeException error) {
                    failures.add(update.file().getFileName() + ": " + ModUpdates.describe(error));
                } finally {
                    state.applying.remove(update.file());
                }
                state.changed();
            }
            int updated = done;
            state.undo = batch.finish();
            state.undoLoaded = true;
            state.working = false;
            state.applying.clear();
            SwingUtilities.invokeLater(() -> {
                for (Path folder : folders) ContentIcons.refreshLocal(folder);
                if (explore != null) explore.refreshInstalled();
                String summary = (updated == 1 ? "1 file updated" : updated + " files updated")
                        + (addedMods.isEmpty() ? "" : addedMods.size() == 1 ? ", added " + addedMods.get(0)
                        : ", added " + addedMods.size() + " needed mods");
                if (failures.isEmpty()) {
                    if (toast != null) toast.done("Update complete", summary + (updated == 1 ? "  \u00b7  Undo last update puts the old file back" : "  \u00b7  Undo last update puts the old files back"));
                    state.message = summary + ".";
                } else {
                    String problem = (failures.size() == 1 ? "" : failures.size() + " failed. ") + failures.get(0);
                    if (toast != null) toast.failed(updated > 0 ? "Some updates failed" : "Update failed",
                            (updated > 0 ? summary + ". " : "") + problem);
                    state.message = "Update failed for " + failures.get(0);
                }
                state.announce = true;
                state.changed();
            });
        });
    }

    private void filterContent() {
        if (tableModel == null) return;
        List<InstalledContentScanner.ContentEntry> shown = scannedContent;
        if (modpack != null) {                               // a pack instance lists one half at a time
            boolean pack = viewingModpack;
            shown = scannedContent.stream().filter(entry -> inModpack(entry) == pack).toList();
        }
        // the filter counts follow the half on screen and the search text
        var searched = scanner.filter(shown, null, searchField.getText());
        filters.setCount("all", Integer.toString(searched.size()));
        for (var category : InstalledContentScanner.Category.values()) {
            long n = searched.stream().filter(e -> e.category() == category).count();
            filters.setCount(category.name(), Long.toString(n));
        }
        var filtered = scanner.filter(shown, activeFilter, searchField.getText());
        if (!tableModel.entries.equals(filtered)) tableModel.setEntries(filtered);
        contentLayout.show(contentBody, scannedContent.isEmpty() ? "empty" : "table");
    }

    /** "Update \u00b7 19.0.2" (or Updating...) on rows Modrinth has a newer file for; "up to date" after a check. */
    private final class UpdateCell extends AbstractCellEditor implements TableCellRenderer, TableCellEditor {
        private final CellView view = new CellView();

        @Override public Component getTableCellRendererComponent(JTable table, Object value, boolean selected,
                                                                 boolean focused, int row, int column) {
            return view.getTableCellRendererComponent(table, value, selected, focused, row, column);
        }

        @Override public Component getTableCellEditorComponent(JTable table, Object value, boolean selected, int row, int column) {
            int modelRow = table.convertRowIndexToModel(row);
            ModUpdates.Update update = updateFor(tableModel.entries.get(modelRow));
            JPanel holder = clear(new JPanel(null));
            if (update == null) return holder;
            DeckButton pill = new DeckButton("Update \u00b7 " + shortVersion(update.newVersion()), Deck.Look.PRIMARY, () -> {
                cancelCellEditing();
                updateRow(modelRow);
            }).icon("down").height(28).fontSize(12).padX(11);
            pill.setToolTipText(update.currentVersion().isBlank() ? update.label() : update.currentVersion() + " \u2192 " + update.newVersion());
            pill.getAccessibleContext().setAccessibleName(update.label());
            holder.add(pill);
            holder.setLayout(new LayoutManager() {
                @Override public void addLayoutComponent(String n, Component c) { }
                @Override public void removeLayoutComponent(Component c) { }
                @Override public Dimension preferredLayoutSize(Container p) { return new Dimension(124, 46); }
                @Override public Dimension minimumLayoutSize(Container p) { return preferredLayoutSize(p); }
                @Override public void layoutContainer(Container p) {
                    int w = Math.min(124, p.getWidth() - 16);
                    pill.setBounds(p.getWidth() - 16 - w, (p.getHeight() - 28) / 2, w, 28);
                }
            });
            return holder;
        }

        @Override public Object getCellEditorValue() { return null; }
    }

    // ------------------------------------------------------------------ table cells (painted)

    private static final int COL_NAME = 0, COL_TYPE = 1, COL_VERSION = 2, COL_SIZE = 3, COL_ENABLED = 4, COL_UPDATE = 5, COL_DELETE = 6;

    /** The icon of a row: the file's own icon, a letter tile while it has none, an empty tile while it loads. */
    private Icon iconFor(InstalledContentScanner.ContentEntry entry, int size) {
        Icon found = ContentIcons.local(contentPaths.get(entry), contentTable);
        String name = displayNames.get(entry.fileName());
        return ContentIcons.missing(found) ? new LetterTile(name, size, size / 4)
                : ContentIcons.loading(found) ? new LetterTile(null, size, size / 4) : new RoundIcon(found, size, size / 4);
    }

    /** Name, type chip, version and size cells, and the update pill, painted in the deck look. */
    private final class CellView extends DeckComponent implements TableCellRenderer {
        private int kind;
        private InstalledContentScanner.ContentEntry entry;
        private Icon icon;

        @Override public Component getTableCellRendererComponent(JTable table, Object value, boolean selected,
                                                                 boolean focused, int row, int column) {
            entry = tableModel.entries.get(table.convertRowIndexToModel(row));
            kind = table.convertColumnIndexToModel(column);
            icon = kind == COL_NAME ? iconFor(entry, 30) : null;
            return this;
        }

        @Override protected void paintComponent(Graphics graphics) {
            if (entry == null) return;
            Graphics2D g = Deck.aa(graphics);
            int w = getWidth(), h = getHeight();
            boolean dim = !entry.enabled();
            Composite normal = g.getComposite();
            Composite faded = AlphaComposite.SrcOver.derive(.5f);
            switch (kind) {
                case COL_NAME -> {
                    if (dim) g.setComposite(faded);
                    icon.paintIcon(this, g, 18, (h - 30) / 2);
                    g.setComposite(normal);
                    String title = displayNames.getOrDefault(entry.fileName(), entry.fileName());
                    Font tf = Deck.sans(500, 13.5f), ff = Deck.mono(400, 10.5f, 0), cf = Deck.mono(500, 9, .16f);
                    FontMetrics tm = g.getFontMetrics(tf), fm = g.getFontMetrics(ff), cm = g.getFontMetrics(cf);
                    int x = 60, room = w - x - 10;
                    int chipW = dim ? cm.stringWidth("DISABLED") + 14 : 0;
                    String shown = fit(title, tm, room - (dim ? chipW + 8 : 0));
                    int block = tm.getHeight() + 2 + fm.getHeight(), top = (h - block) / 2;
                    g.setFont(tf);
                    g.setColor(dim ? Deck.muted() : Color.WHITE);
                    g.drawString(shown, x, top + tm.getAscent());
                    if (dim) {
                        float cx = x + tm.stringWidth(shown) + 8, cy = top + (tm.getHeight() - 18) / 2f;
                        g.setColor(Deck.c(Deck.CHIP));
                        g.fill(Deck.round(cx, cy, chipW, 18, 9));
                        g.setColor(Deck.line2());
                        g.draw(Deck.round(cx + .5f, cy + .5f, chipW - 1, 17, 8.5f));
                        Deck.centredText(g, "DISABLED", cf, Deck.text2(), cx + 7, cy, 18);
                    }
                    if (dim) g.setComposite(faded);
                    g.setFont(ff);
                    g.setColor(Deck.muted());
                    g.drawString(fit(entry.fileName(), fm, room), x, top + tm.getHeight() + 2 + fm.getAscent());
                }
                case COL_TYPE -> {
                    if (dim) g.setComposite(faded);
                    String t = ContentTableModel.labelFor(entry.category()).toUpperCase(Locale.ROOT);
                    Font cf = Deck.mono(400, 10, .1f);
                    FontMetrics cm = g.getFontMetrics(cf);
                    String shown = fit(t, cm, w - 16 - 16);
                    float cw = cm.stringWidth(shown) + 16, cy = (h - 20) / 2f;
                    g.setColor(Deck.c(Deck.CHIP));
                    g.fill(Deck.round(0, cy, cw, 20, 10));
                    g.setColor(Deck.line2());
                    g.draw(Deck.round(.5f, cy + .5f, cw - 1, 19, 9.5f));
                    Deck.centredText(g, shown, cf, Deck.text2(), 8, cy, 20);
                }
                case COL_VERSION -> {
                    if (dim) g.setComposite(faded);
                    Font f = Deck.mono(400, 11.5f, 0);
                    Deck.centredText(g, fit(versionOf(entry), g.getFontMetrics(f), w - 16), f, Deck.text2(), 0, 0, h);
                }
                case COL_SIZE -> {
                    if (dim) g.setComposite(faded);
                    Font f = Deck.mono(400, 11.5f, 0);
                    String s = entry.sizeBytes() <= 0 ? "\u2014" : human(entry.sizeBytes());
                    Deck.centredText(g, s, f, Deck.text2(), w - 16 - g.getFontMetrics(f).stringWidth(s), 0, h);
                }
                case COL_UPDATE -> {
                    ModUpdates.Update update = updateFor(entry);
                    if (update != null) {
                        boolean busy = updateState.applying.contains(update.file());
                        float pw = Math.min(124, w - 16), px = w - 16 - pw, py = (h - 28) / 2f;
                        Deck.pill(g, px, py, pw, 28, -1, Deck.Look.PRIMARY, 0, !busy);
                        String label = busy ? "Updating\u2026" : "Update \u00b7 " + shortVersion(update.newVersion());
                        Font f = Deck.sans(500, 12);
                        FontMetrics m = g.getFontMetrics(f);
                        String shown = fit(label, m, (int) pw - 22 - 19);
                        float tw = m.stringWidth(shown) + 19, tx = px + (pw - tw) / 2f;
                        DeckIcons.paint(g, "down", tx, py + 8, 12, busy ? Deck.muted() : Color.WHITE, 2f);
                        Deck.centredText(g, shown, f, busy ? Deck.muted() : Color.WHITE, tx + 19, py, 28);
                    } else if (checkedAt() > 0 && !updateState.checking) {
                        Font f = Deck.mono(400, 11, 0);
                        String s = "up to date";
                        Deck.centredText(g, s, f, Deck.muted(), w - 16 - g.getFontMetrics(f).stringWidth(s), 0, h);
                    }
                }
                default -> { }
            }
            g.dispose();
        }
    }

    /** Column headers: mono caps on the dark band, aligned like their cells, with an arrow on the sorted column. */
    private static final class HeadCell extends DeckComponent implements TableCellRenderer {
        private String text = "";
        private int model;
        private SortOrder sort;

        @Override public Component getTableCellRendererComponent(JTable table, Object value, boolean selected,
                                                                 boolean focused, int row, int column) {
            model = table.convertColumnIndexToModel(column);
            text = value == null ? "" : value.toString().toUpperCase(Locale.ROOT);
            sort = null;
            RowSorter<?> sorter = table.getRowSorter();
            if (sorter != null && !sorter.getSortKeys().isEmpty()) {
                RowSorter.SortKey key = sorter.getSortKeys().get(0);
                if (key.getColumn() == model && key.getSortOrder() != SortOrder.UNSORTED) sort = key.getSortOrder();
            }
            return this;
        }

        @Override protected void paintComponent(Graphics graphics) {
            Graphics2D g = Deck.aa(graphics);
            int w = getWidth(), h = getHeight();
            g.setColor(Deck.c(0x59090812));
            g.fillRect(0, 0, w, h);
            Deck.divider(g, 0, h - 1, w);
            if (!text.isEmpty()) {
                Font f = Deck.mono(400, 9.5f, .18f);
                int tw = g.getFontMetrics(f).stringWidth(text) + (sort != null ? 12 : 0);
                float x = switch (model) {
                    case COL_NAME -> 18;
                    case COL_SIZE, COL_UPDATE -> w - 16 - tw;
                    case COL_ENABLED -> (w - tw) / 2f;
                    default -> 0;
                };
                Deck.centredText(g, text, f, Deck.muted(), x, 0, h);
                if (sort != null) {
                    DeckIcons.paint(g, sort == SortOrder.ASCENDING ? "up" : "down", x + tw - 9, (h - 9) / 2f, 9, Deck.muted(), 1.8f);
                }
            }
            g.dispose();
        }
    }

    /** The version of a file: the one Modrinth reported, else read from the file name ("animatica-0.6.1+1.21.8" -> 0.6.1). */
    private String versionOf(InstalledContentScanner.ContentEntry entry) {
        ModUpdates.Update update = updateFor(entry);
        if (update != null && !update.currentVersion().isBlank()) return shortVersion(update.currentVersion());
        if (entry.category() != InstalledContentScanner.Category.MOD) return "\u2014";
        String name = entry.fileName().replaceFirst("(?i)\\.(jar|zip)(\\.disabled)?$", "");
        String found = firstVersion(name, installation.minecraftVersion());
        return found == null ? "\u2014" : found;
    }

    private static final Pattern VERSION = Pattern.compile("(?:^|[-_ +])v?(\\d+(?:\\.\\d+)+(?:-(?:alpha|beta|pre|rc)[\\w.]*)?)");

    /** The first dotted number in {@code text} that is not the Minecraft version. */
    private static String firstVersion(String text, String minecraft) {
        Matcher m = VERSION.matcher(text);
        String fallback = null;
        while (m.find()) {
            String v = m.group(1);
            if (v.equals(minecraft)) { if (fallback == null) fallback = v; continue; }
            return v;
        }
        return fallback;
    }

    private String shortVersion(String version) {
        if (version == null || version.isBlank()) return "";
        String found = firstVersion(version, installation.minecraftVersion());
        return found != null && version.length() > 12 ? found : version;
    }

    // ------------------------------------------------------------------ Worlds tab

    private record World(Path dir, String folder, String name, String mode, String version, long lastPlayed, long size, Path icon) {}

    private JPanel worldsArea() {
        JPanel area = clear(new JPanel(new BorderLayout(0, 16)));
        JPanel top = clear(new JPanel());
        top.setLayout(new BoxLayout(top, BoxLayout.Y_AXIS));
        worldSearch = new DeckField("Search worlds...", true).height(40).width(300);
        worldSearch.onChange(this::showWorlds);
        worldModeHolder = clear(new JPanel(new BorderLayout()));
        DeckButton saves = new DeckButton("Open saves folder", Deck.Look.NORMAL, () -> openFolder(installation.savesDirectory()))
                .icon("folder").height(40);
        JPanel toolbar = clear(new JPanel(new RowLayout(12)));
        toolbar.add(worldSearch, RowLayout.flex(150, 300));
        toolbar.add(worldModeHolder, RowLayout.LEFT);
        toolbar.add(saves, RowLayout.RIGHT);
        ((RowLayout) toolbar.getLayout()).compactable(saves, "Open saves folder");
        top.add(fixedHeight(toolbar, 40));
        top.add(Box.createVerticalStrut(16));
        storageStrip = new Strip("box", 0, 0);
        storageStrip.add(new StorageBar(), null);
        top.add(fixedHeight(storageStrip, 52));
        area.add(top, BorderLayout.NORTH);
        worldsList = new ListCard(new Col[] {new Col("World", 0, SwingConstants.LEFT), new Col("Mode", 110, SwingConstants.LEFT),
                new Col("Version", 86, SwingConstants.LEFT), new Col("Last played", 120, SwingConstants.LEFT),
                new Col("Size", 76, SwingConstants.RIGHT), new Col("", 116, SwingConstants.RIGHT)}, 52);
        worldsBody.setOpaque(false);
        worldsBody.add(worldsList, "list");
        worldsBody.add(emptyCard("globe", "No worlds yet", "Worlds you make in this instance show up here.",
                new DeckButton("Open saves folder", Deck.Look.NORMAL, () -> openFolder(installation.savesDirectory())).icon("folder").height(40).fontSize(13.5f)),
                "empty");
        worldsLayout.show(worldsBody, "list");
        area.add(worldsBody, BorderLayout.CENTER);
        buildWorldModes();
        return area;
    }

    private void buildWorldModes() {
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (World w : worlds) if (!w.mode().isEmpty()) counts.merge(w.mode(), 1, Integer::sum);
        if (!"all".equals(worldMode) && !counts.containsKey(worldMode)) worldMode = "all";
        worldModes = new PillGroup(40, key -> { worldMode = key; showWorlds(); });
        worldModes.getAccessibleContext().setAccessibleName("World mode");
        worldModes.add("all", "All", null, Integer.toString(worlds.size()));
        for (String mode : new String[] {"Survival", "Creative", "Hardcore", "Adventure", "Spectator"}) {
            if (counts.containsKey(mode)) worldModes.add(mode, mode, null, Integer.toString(counts.get(mode)));
        }
        worldModes.select(worldMode);
        worldModeHolder.removeAll();
        worldModeHolder.add(worldModes);
        worldModeHolder.revalidate();
        worldModeHolder.repaint();
    }

    private volatile boolean worldsLoading;

    /** Reads saves/* in the background: level.dat (name, mode, version, last played), icon.png and folder size. */
    private void loadWorlds() {
        if (worldsLoading) return;
        worldsLoading = true;
        Path saves = installation.savesDirectory();
        Thread.ofVirtual().name("krovex-worlds-" + installation.id()).start(() -> {
            List<World> found = new ArrayList<>();
            if (Files.isDirectory(saves)) {
                try (var dirs = Files.list(saves)) {
                    for (Path dir : dirs.filter(Files::isDirectory).toList()) {
                        Path level = dir.resolve("level.dat");
                        if (!Files.isRegularFile(level)) continue;
                        Map<String, Object> info = readLevel(level);
                        String folder = dir.getFileName().toString();
                        String levelName = info.get("Data.LevelName") instanceof String s ? s.replaceAll("\u00a7.?", "").strip() : "";
                        String name = levelName.isEmpty() ? folder : levelName;
                        String mode = "";
                        if (info.get("Data.hardcore") instanceof Number n && n.intValue() != 0) mode = "Hardcore";
                        else if (info.get("Data.GameType") instanceof Number n) {
                            mode = switch (n.intValue()) {
                                case 0 -> "Survival";
                                case 1 -> "Creative";
                                case 2 -> "Adventure";
                                case 3 -> "Spectator";
                                default -> "";
                            };
                        }
                        String version = info.get("Data.Version.Name") instanceof String v ? v : "";
                        long last = info.get("Data.LastPlayed") instanceof Number n ? n.longValue() : 0;
                        if (last <= 0) {
                            try { last = Files.getLastModifiedTime(level).toMillis(); } catch (IOException ignored) { }
                        }
                        Path icon = dir.resolve("icon.png");
                        found.add(new World(dir, folder, name, mode, version, last, folderSize(dir), Files.isRegularFile(icon) ? icon : null));
                    }
                } catch (IOException ignored) { }
            }
            found.sort(java.util.Comparator.comparingLong(World::lastPlayed).reversed());
            SwingUtilities.invokeLater(() -> {
                worldsLoading = false;
                worlds = List.copyOf(found);
                if (subTabs != null) subTabs.setCount("worlds", worlds.isEmpty() ? null : Integer.toString(worlds.size()));
                buildWorldModes();
                showWorlds();
            });
        });
    }

    private void showWorlds() {
        if (worldsList == null) return;
        String query = worldSearch.getText().strip().toLowerCase(Locale.ROOT);
        List<JComponent> rows = new ArrayList<>();
        long total = 0;
        World biggest = null;
        for (World w : worlds) {
            total += w.size();
            if (biggest == null || w.size() > biggest.size()) biggest = w;
        }
        for (World w : worlds) {
            if (!"all".equals(worldMode) && !worldMode.equals(w.mode())) continue;
            if (!query.isEmpty() && !w.name().toLowerCase(Locale.ROOT).contains(query)
                    && !w.folder().toLowerCase(Locale.ROOT).contains(query)) continue;
            rows.add(worldRow(w));
        }
        worldsList.setRows(rows);
        worldsLayout.show(worldsBody, worlds.isEmpty() ? "empty" : "list");
        storageStrip.setVisible(!worlds.isEmpty());
        if (!worlds.isEmpty()) {
            storageStrip.setTexts("Storage", null, worlds.size() + (worlds.size() == 1 ? " world" : " worlds") + "  \u00b7  "
                    + human(total) + (worlds.size() > 1 && biggest != null ? "  \u00b7  " + biggest.name() + " is the biggest" : ""));
            List<Long> sizes = worlds.stream().map(World::size).sorted(java.util.Comparator.reverseOrder()).toList();
            for (Component c : storageStrip.getComponents()) if (c instanceof StorageBar bar) bar.set(sizes, total);
        }
        storageStrip.getParent().revalidate();
        storageStrip.repaint();
    }

    private JComponent worldRow(World w) {
        ListRow row = worldsList.row();
        Image64 icon = new Image64(w.icon(), 34);
        row.cell(new NameCell(icon, w.name(), "saves/" + w.folder(), false));
        String mode = w.mode().isEmpty() ? "\u2014" : w.mode();
        row.cell(new ChipCell(mode, "Hardcore".equals(w.mode())));
        row.cell(new TextCell(w.version().isEmpty() ? "\u2014" : w.version(), SwingConstants.LEFT));
        row.cell(new TextCell(worldTime(w.lastPlayed()), SwingConstants.LEFT));
        row.cell(new TextCell(human(w.size()), SwingConstants.RIGHT));
        JPanel actions = clear(new JPanel());
        actions.setLayout(new BoxLayout(actions, BoxLayout.X_AXIS));
        DeckButton open = new DeckButton("Open", Deck.Look.NORMAL, () -> openFolder(w.dir())).icon("folder").height(28).fontSize(12).padX(11);
        open.setToolTipText("Open the world folder");
        DeckButton more = DeckButton.iconButton("dots", "More: open folder, delete", null);
        more.height(28);
        more.addActionListener(e -> {
            JPopupMenu menu = new com.krovex.launcher.ui.deck.DeckMenu();
            JMenuItem folder = new JMenuItem("Open folder");
            folder.addActionListener(a -> openFolder(w.dir()));
            menu.add(folder);
            JMenuItem copy = new JMenuItem("Copy folder name");
            copy.addActionListener(a -> java.awt.Toolkit.getDefaultToolkit().getSystemClipboard()
                    .setContents(new java.awt.datatransfer.StringSelection(w.folder()), null));
            menu.add(copy);
            menu.addSeparator();
            JMenuItem delete = new JMenuItem("Delete world");
            delete.setForeground(Glass.c(Glass.DANGER));
            delete.addActionListener(a -> deleteWorld(w));
            menu.add(delete);
            menu.show(more, 0, more.getHeight() + 6);
        });
        actions.add(open);
        actions.add(Box.createHorizontalStrut(8));
        actions.add(more);
        row.cell(centreVertically(actions));
        return row;
    }

    private void deleteWorld(World w) {
        if (ACTIVE_LAUNCHES.containsKey(installation.id())) {
            statusLabel.setText("Close Minecraft before deleting a world: the game keeps its files open.");
            return;
        }
        if (beingCopied("deleting a world")) return;
        boolean link = linked(w.dir());
        showCentredConfirm("Delete world", "Delete " + w.name() + "?",
                link ? "This world is linked from another folder. Only the link is removed, the world itself stays where it is."
                        : "The world folder is moved to the Recycle Bin, so you can still get it back from there. If the bin is turned off or the world is too big for it, Windows deletes it for good.", null,
                previewRow(new Image64(w.icon(), 34), w.name(), "saves/" + w.folder() + "  \u00b7  " + human(w.size())),
                "Yes, delete", () -> {
                    try {
                        if (!Desktop.isDesktopSupported() || !Desktop.getDesktop().isSupported(Desktop.Action.MOVE_TO_TRASH)
                                || !Desktop.getDesktop().moveToTrash(w.dir().toFile())) {
                            statusLabel.setText("Windows could not move this world to the Recycle Bin.");
                            return;
                        }
                        statusLabel.setText(link ? "The link to " + w.name() + " was removed. The world itself is still where it was."
                                : w.name() + " was moved to the Recycle Bin.");
                    } catch (RuntimeException error) {
                        statusLabel.setText("Could not delete the world: " + error.getMessage());
                    }
                    DISK.remove(installation.id());
                    measureDisk();
                    loadWorlds();
                });
    }

    private static String worldTime(long epochMs) {
        if (epochMs <= 0) return "\u2014";
        var at = Instant.ofEpochMilli(epochMs).atZone(ZoneId.systemDefault());
        long days = ChronoUnit.DAYS.between(at.toLocalDate(), LocalDate.now());
        if (days <= 0) return "Today, " + DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH).format(at);
        if (days == 1) return "Yesterday";
        if (at.getYear() != LocalDate.now().getYear()) return DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.ENGLISH).format(at);
        return DateTimeFormatter.ofPattern("MMM d", Locale.ENGLISH).format(at);
    }

    /** A thin bar of how the worlds share the space (the biggest three, then the rest). */
    private static final class StorageBar extends DeckComponent {
        private List<Long> sizes = List.of();
        private long total;
        StorageBar() { getAccessibleContext().setAccessibleName("World sizes"); }
        void set(List<Long> sizes, long total) { this.sizes = sizes; this.total = total; repaint(); }
        @Override public Dimension getPreferredSize() { return new Dimension(200, 32); }
        @Override public Dimension getMinimumSize() { return new Dimension(80, 32); }
        @Override protected void paintComponent(Graphics graphics) {
            Graphics2D g = Deck.aa(graphics);
            float w = getWidth() - 10, h = 8, y = (getHeight() - h) / 2f;
            RoundRectangle2D track = Deck.round(0, y, w, h, 4);
            g.setColor(Deck.c(0x99090812));
            g.fill(track);
            if (total > 0) {
                Graphics2D clip = (Graphics2D) g.create();
                clip.clip(track);
                int[] colours = {Deck.L2, Deck.ACC, 0x59C4B5FD};
                float x = 0;
                for (int i = 0; i < Math.min(3, sizes.size()); i++) {
                    long part = i == 2 ? sizes.stream().skip(2).mapToLong(Long::longValue).sum() : sizes.get(i);
                    float pw = w * part / (float) total;
                    clip.setColor(Deck.c(colours[i]));
                    clip.fill(new java.awt.geom.Rectangle2D.Float(x, y, pw, h));
                    x += pw;
                }
                clip.dispose();
            }
            g.setColor(Deck.line());
            g.draw(Deck.round(.5f, y + .5f, w - 1, h - 1, 3.5f));
            g.dispose();
        }
    }

    /** Reads the few level.dat values the list shows (gzip NBT): name, mode, hardcore, version and last played. */
    private static Map<String, Object> readLevel(Path level) {
        Map<String, Object> out = new HashMap<>();
        try (DataInputStream in = new DataInputStream(new java.io.BufferedInputStream(
                new java.util.zip.GZIPInputStream(Files.newInputStream(level))))) {
            int type = in.readUnsignedByte();
            if (type != 10) return out;
            in.readUTF();
            readCompound(in, "", out, 0);
        } catch (IOException | RuntimeException ignored) {
            // a world with an unreadable level.dat still shows with its folder name
        }
        return out;
    }

    private static final java.util.Set<String> LEVEL_KEYS = java.util.Set.of(
            "Data.LevelName", "Data.GameType", "Data.hardcore", "Data.LastPlayed", "Data.Version.Name");

    private static void readCompound(DataInputStream in, String path, Map<String, Object> out, int depth) throws IOException {
        if (depth > 64) throw new IOException("too deep");
        while (true) {
            int type = in.readUnsignedByte();
            if (type == 0) return;
            String name = in.readUTF();
            String key = path.isEmpty() ? name : path + "." + name;
            Object value = readTag(in, type, key, out, depth);
            if (value != null && LEVEL_KEYS.contains(key)) out.put(key, value);
        }
    }

    private static Object readTag(DataInputStream in, int type, String key, Map<String, Object> out, int depth) throws IOException {
        switch (type) {
            case 1: return in.readByte();
            case 2: return in.readShort();
            case 3: return in.readInt();
            case 4: return in.readLong();
            case 5: return in.readFloat();
            case 6: return in.readDouble();
            case 7: in.skipNBytes(Math.max(0, in.readInt())); return null;
            case 8: return in.readUTF();
            case 9: {
                int inner = in.readUnsignedByte(), length = in.readInt();
                for (int i = 0; i < length; i++) readTag(in, inner, key + "[]", out, depth + 1);
                return null;
            }
            case 10: readCompound(in, key.startsWith("Data") || key.isEmpty() ? key : key, out, depth + 1); return null;
            case 11: in.skipNBytes(4L * Math.max(0, in.readInt())); return null;
            case 12: in.skipNBytes(8L * Math.max(0, in.readInt())); return null;
            default: throw new IOException("bad tag " + type);
        }
    }

    // ------------------------------------------------------------------ Servers tab

    private JPanel serversArea() {
        JPanel area = clear(new JPanel(new BorderLayout(0, 16)));
        JPanel toolbar = clear(new JPanel(new RowLayout(12)));
        serverAddress = new DeckField("Type a server address...", false).height(40).width(340);
        serverAddress.addActionListener(e -> playServer(serverAddress.getText()));
        DeckButton join = new DeckButton("Play", Deck.Look.NORMAL, () -> playServer(serverAddress.getText())).icon("play").height(40);
        join.setToolTipText("Start this instance and join the address you typed");
        toolbar.add(serverAddress, RowLayout.flex(150, 340));
        toolbar.add(join, RowLayout.LEFT);
        serverNote = new DeckText("", Deck.sans(400, 13), Deck.text2());
        toolbar.add(serverNote, RowLayout.LEFT);
        area.add(fixedHeight(toolbar, 40), BorderLayout.NORTH);
        serversList = new ListCard(new Col[] {new Col("Server", 0, SwingConstants.LEFT), new Col("", 124, SwingConstants.RIGHT)}, 52);
        serversBody.setOpaque(false);
        serversBody.add(serversList, "list");
        serversBody.add(emptyCard("friends", "No servers yet", "Servers you add in the Multiplayer menu of this instance show up here."), "empty");
        serversBody.add(emptyCard("warn", "The server list can't be read", "Its file servers.dat is damaged. You can still type an address above."), "damaged");
        area.add(serversBody, BorderLayout.CENTER);
        return area;
    }

    private boolean serversLoading;

    /** Reads the instance's servers.dat in the background (only reads it: the file belongs to the game). */
    private void loadServers() {
        if (serversLoading) return;
        serversLoading = true;
        Path game = installation.gameDirectory();
        Thread.ofVirtual().name("krovex-servers-" + installation.id()).start(() -> {
            ServerList.Result found = ServerList.read(game);
            SwingUtilities.invokeLater(() -> {
                serversLoading = false;
                List<ServerList.Server> servers = found.servers();
                if (subTabs != null) subTabs.setCount("servers", servers.isEmpty() ? null : Integer.toString(servers.size()));
                List<JComponent> rows = new ArrayList<>();
                for (ServerList.Server s : servers) rows.add(serverRow(s));
                serversList.setRows(rows);
                serversLayout.show(serversBody, found.damaged() ? "damaged" : servers.isEmpty() ? "empty" : "list");
            });
        });
    }

    private JComponent serverRow(ServerList.Server s) {
        ListRow row = serversList.row();
        boolean usable = s.address() != null;
        String letter = usable && !s.name().isEmpty() && s.name().charAt(0) > 0x24F ? s.address() : s.name();      // the tile's font is Latin only
        Icon icon = s.icon() == null ? new LetterTile(letter, 34, 9) : new RoundIcon(new javax.swing.ImageIcon(s.icon()), 34, 9);
        row.cell(new NameCell(icon, s.name(), usable ? s.address() : "Its address can't be used here", !usable));
        JPanel actions = clear(new JPanel());
        actions.setLayout(new BoxLayout(actions, BoxLayout.X_AXIS));
        DeckButton play = new DeckButton("Play", Deck.Look.NORMAL, () -> playServer(s.address())).icon("play").height(28).fontSize(12).padX(11);
        play.setToolTipText("Start this instance and join this server");
        play.setEnabled(usable);
        DeckButton more = DeckButton.iconButton("dots", "More: put on desktop, copy address", null);
        more.height(28);
        more.setEnabled(usable);
        more.addActionListener(e -> {
            JPopupMenu menu = new com.krovex.launcher.ui.deck.DeckMenu();
            JMenuItem desktop = new JMenuItem("Put on desktop");
            desktop.setToolTipText("A desktop icon that starts this instance and joins this server");
            desktop.addActionListener(a -> putOnDesktop(s));
            menu.add(desktop);
            JMenuItem copy = new JMenuItem("Copy address");
            copy.addActionListener(a -> java.awt.Toolkit.getDefaultToolkit().getSystemClipboard()
                    .setContents(new java.awt.datatransfer.StringSelection(s.address()), null));
            menu.add(copy);
            menu.show(more, 0, more.getHeight() + 6);
        });
        actions.add(play);
        actions.add(Box.createHorizontalStrut(8));
        actions.add(more);
        row.cell(centreVertically(actions));
        return row;
    }

    /** Starts this instance straight into a server (a typed or saved address, or a desktop icon's). */
    public void playServer(String typed) {
        String address = QuickPlay.address(typed);
        if (address == null) {
            serverSay(typed == null || typed.isBlank() ? "Type a server address first."
                    : "That is not a server address. It looks like play.example.com");
            return;
        }
        serverSay("");
        if (launchActive(installation.id())) {
            sayRunning(this, installation.name(), address);
            return;
        }
        play(address);
    }

    /** Next to the address box while the Servers tab is open (the line above has little room there), else in that line. */
    private void serverSay(String text) {
        boolean here = serverNote != null && subTabs != null && "servers".equals(subTabs.selected());
        if (serverNote != null) serverNote.setText(here ? text : "");
        if (!here) statusLabel.setText(text);
    }

    /** Why a second start does nothing: the instance is open already. */
    public static void sayRunning(Component near, String instance, String server) {
        com.krovex.launcher.ui.DeckAlert.show(near, "Minecraft is already open", instance + " is starting or running already."
                + (server == null ? "" : " Join " + server + " from its Multiplayer menu, or close the game and try again."), false);
    }

    /** A desktop icon for this instance, or for one of its servers. */
    private void putOnDesktop(ServerList.Server server) {
        QuickPlay.Play play = new QuickPlay.Play(installation.id(), server == null ? null : server.address());
        String name = server == null ? installation.name() : "Minecraft Server".equals(server.name()) ? server.address() : server.name();
        List<BufferedImage> art = com.krovex.launcher.ui.DesktopIcon.art(installation, server == null ? null : server.icon());
        serverSay("Making the desktop icon\u2026");
        Thread.ofVirtual().name("krovex-desktop-icon").start(() -> {
            String made = null, problem = null;
            try {
                made = com.krovex.launcher.ui.DesktopIcon.create(krovexHome, name, play, art);
            } catch (IOException | RuntimeException error) {
                problem = error instanceof IOException && error.getMessage() != null ? error.getMessage() : "The desktop icon could not be made.";
            }
            String done = made, failed = problem;
            SwingUtilities.invokeLater(() -> {
                serverSay(done == null ? "" : done + " is on your desktop now.");
                if (failed != null) com.krovex.launcher.ui.DeckAlert.show(this, "No desktop icon", failed, true);
            });
        });
    }

    // ------------------------------------------------------------------ Files, Logs, Screenshots tabs

    private JPanel filesArea() {
        JPanel area = clear(new JPanel(new BorderLayout(0, 16)));
        filesList = new ListCard(new Col[] {new Col("Folder", 0, SwingConstants.LEFT), new Col("Items", 90, SwingConstants.RIGHT),
                new Col("Size", 90, SwingConstants.RIGHT), new Col("", 100, SwingConstants.RIGHT)}, 52);
        area.add(filesList, BorderLayout.CENTER);
        return area;
    }

    private volatile boolean filesLoading;

    private void loadFiles() {
        if (filesLoading) return;
        filesLoading = true;
        Path game = installation.gameDirectory();
        String[][] folders = {{"", "Instance folder", "Everything this instance keeps"}, {"mods", "Mods", null},
                {"resourcepacks", "Resource packs", null}, {"shaderpacks", "Shader packs", null}, {"config", "Config", null},
                {"saves", "Worlds", null}, {"screenshots", "Screenshots", null}, {"logs", "Logs", null},
                {"crash-reports", "Crash reports", null}};
        Thread.ofVirtual().name("krovex-files-" + installation.id()).start(() -> {
            List<Object[]> found = new ArrayList<>();
            for (String[] f : folders) {
                Path dir = f[0].isEmpty() ? game : game.resolve(f[0]);
                if (!Files.isDirectory(dir)) continue;
                long items = 0;
                try (var list = Files.list(dir)) { items = list.count(); } catch (IOException ignored) { }
                found.add(new Object[] {dir, f[1], f[2] == null ? f[0] + "/" : f[2], items, folderSize(dir)});
            }
            SwingUtilities.invokeLater(() -> {
                filesLoading = false;
                List<JComponent> rows = new ArrayList<>();
                for (Object[] f : found) {
                    Path dir = (Path) f[0];
                    ListRow row = filesList.row();
                    row.cell(new NameCell(new TileIcon("folder", 34), (String) f[1], (String) f[2], false));
                    long items = (Long) f[3];
                    row.cell(new TextCell(items == 1 ? "1 item" : items + " items", SwingConstants.RIGHT));
                    row.cell(new TextCell(human((Long) f[4]), SwingConstants.RIGHT));
                    JPanel actions = clear(new JPanel());
                    actions.setLayout(new BoxLayout(actions, BoxLayout.X_AXIS));
                    actions.add(new DeckButton("Open", Deck.Look.NORMAL, () -> openFolder(dir)).icon("folder").height(28).fontSize(12).padX(11));
                    row.cell(centreVertically(actions));
                    rows.add(row);
                }
                filesList.setRows(rows);
            });
        });
    }

    private JPanel logsArea() {
        JPanel area = clear(new JPanel(new BorderLayout(0, 16)));
        JPanel toolbar = clear(new JPanel(new RowLayout(12)));
        DeckText hint = new DeckText("The latest game log and crash reports of this instance. Send them to someone who is helping you: your login is taken out.",
                Deck.sans(400, 13), Deck.muted());
        DeckButton folder = new DeckButton("Open logs folder", Deck.Look.NORMAL,
                () -> openFolder(installation.gameDirectory().resolve("logs"))).icon("folder").height(40);
        toolbar.add(hint, RowLayout.flex(0, 2000));
        toolbar.add(folder, RowLayout.RIGHT);
        ((RowLayout) toolbar.getLayout()).compactable(folder, "Open logs folder");
        area.add(fixedHeight(toolbar, 40), BorderLayout.NORTH);
        logsList = new ListCard(new Col[] {new Col("File", 0, SwingConstants.LEFT), new Col("Changed", 130, SwingConstants.LEFT),
                new Col("Size", 80, SwingConstants.RIGHT), new Col("", 150, SwingConstants.RIGHT)}, 52);
        area.add(logsList, BorderLayout.CENTER);
        return area;
    }

    private volatile boolean logsLoading;

    private void loadLogs() {
        if (logsLoading) return;
        logsLoading = true;
        Path game = installation.gameDirectory();
        Thread.ofVirtual().name("krovex-logs-" + installation.id()).start(() -> {
            List<Path> files = new ArrayList<>();
            for (String name : new String[] {"logs/latest.log", "logs/debug.log"}) {
                Path p = game.resolve(name);
                if (Files.isRegularFile(p)) files.add(p);
            }
            for (String dirName : new String[] {"crash-reports", "logs"}) {
                Path dir = game.resolve(dirName);
                if (!Files.isDirectory(dir)) continue;
                try (var list = Files.list(dir)) {
                    list.filter(Files::isRegularFile)
                            .filter(p -> dirName.equals("crash-reports") || p.getFileName().toString().endsWith(".log.gz"))
                            .sorted(java.util.Comparator.comparingLong(InstancePage::modified).reversed())
                            .limit(dirName.equals("crash-reports") ? 8 : 5).forEach(files::add);
                } catch (IOException ignored) { }
            }
            try (var list = Files.list(game)) {
                list.filter(p -> p.getFileName().toString().startsWith("hs_err_pid"))
                        .sorted(java.util.Comparator.comparingLong(InstancePage::modified).reversed()).limit(3).forEach(files::add);
            } catch (IOException ignored) { }
            java.util.Set<Path> unchecked = new java.util.HashSet<>();
            for (Path p : files) if (!com.krovex.launcher.launch.CrashLogCleaner.clean(p)) unchecked.add(p);
            SwingUtilities.invokeLater(() -> {
                logsLoading = false;
                List<JComponent> rows = new ArrayList<>();
                for (Path p : files) {
                    String rel = gameDirRelative(p).replace('\\', '/');
                    boolean crash = rel.startsWith("crash-reports") || rel.startsWith("hs_err");
                    ListRow row = logsList.row();
                    row.cell(new NameCell(new TileIcon(crash ? "warn" : "type", 34), p.getFileName().toString(),
                            unchecked.contains(p) ? "Do not send: could not check it for your login" : rel, false));
                    row.cell(new TextCell(worldTime(modified(p)), SwingConstants.LEFT));
                    long size = 0;
                    try { size = Files.size(p); } catch (IOException ignored) { }
                    row.cell(new TextCell(human(size), SwingConstants.RIGHT));
                    JPanel actions = clear(new JPanel());
                    actions.setLayout(new BoxLayout(actions, BoxLayout.X_AXIS));
                    DeckButton open = new DeckButton("Open", Deck.Look.NORMAL, () -> {
                        try { Desktop.getDesktop().open(p.toFile()); }
                        catch (IOException | RuntimeException error) { statusLabel.setText("Could not open " + p.getFileName() + ": " + error.getMessage()); }
                    }).icon("type").height(28).fontSize(12).padX(11);
                    DeckButton show = DeckButton.iconButton("folder", "Show in folder", () -> {
                        try { new ProcessBuilder("explorer.exe", "/select," + p.toAbsolutePath()).start(); }
                        catch (IOException ignored) { }
                    });
                    show.height(28);
                    actions.add(open);
                    actions.add(Box.createHorizontalStrut(8));
                    actions.add(show);
                    row.cell(centreVertically(actions));
                    rows.add(row);
                }
                logsList.setRows(rows);
                logsList.setEmptyText(rows.isEmpty() ? "No logs yet. They appear here after the game has run once." : null);
            });
        });
    }

    private static long modified(Path p) {
        try { return Files.getLastModifiedTime(p).toMillis(); } catch (IOException e) { return 0; }
    }

    private JPanel screenshotsArea() {
        Path dir = installation.gameDirectory().resolve("screenshots");
        long count = 0;
        if (Files.isDirectory(dir)) {
            try (var list = Files.list(dir)) { count = list.filter(p -> p.toString().toLowerCase(Locale.ROOT).endsWith(".png")).count(); }
            catch (IOException ignored) { }
        }
        return emptyCard("window", count == 0 ? "No screenshots yet" : count == 1 ? "1 screenshot" : count + " screenshots",
                "Press F2 in the game to take one. They are saved in this instance.",
                new DeckButton("Open screenshots folder", Deck.Look.PRIMARY, () -> openFolder(dir)).icon("folder").height(40).fontSize(13.5f));
    }

    // ------------------------------------------------------------------ deck parts used on this page

    private static <T extends JComponent> T clear(T component) {
        component.setOpaque(false);
        return component;
    }

    private static <T extends JComponent> T left(T component) {
        component.setAlignmentX(LEFT_ALIGNMENT);
        return component;
    }

    private static JComponent fixedHeight(JComponent component, int height) {
        JPanel holder = new JPanel(new BorderLayout()) {
            @Override public Dimension getPreferredSize() { return new Dimension(super.getPreferredSize().width, height); }
            @Override public Dimension getMinimumSize() { return new Dimension(0, height); }
            @Override public Dimension getMaximumSize() { return new Dimension(Integer.MAX_VALUE, height); }
        };
        holder.setOpaque(false);
        holder.add(component);
        holder.setAlignmentX(LEFT_ALIGNMENT);
        return holder;
    }

    private static JComponent centreVertically(JComponent component) {
        JPanel holder = clear(new JPanel(new GridBagLayout()));
        java.awt.GridBagConstraints at = new java.awt.GridBagConstraints();
        at.weightx = 1;
        at.anchor = java.awt.GridBagConstraints.EAST;
        holder.add(component, at);
        return holder;
    }

    /** "Title accent" in one line: Inter title + Instrument Serif italic accent (the deck page-head look). */
    private static JComponent titleWithAccent(String title, String accent) { return titleWithAccent(title, accent, 26); }

    private static JComponent titleWithAccent(String title, String accent, float size) {
        return new DeckComponent() {
            {
                getAccessibleContext().setAccessibleName(title + (accent == null ? "" : " " + accent));
                setToolTipText(title + (accent == null ? "" : accent.equals("?") ? "?" : " " + accent));
            }
            private Font tf() { return Deck.sans(500, size, -.035f); }
            private Font af() { return Deck.serif(size + 1); }
            @Override public Dimension getPreferredSize() {
                int w = getFontMetrics(tf()).stringWidth(title) + (accent == null ? 0 : getFontMetrics(af()).stringWidth(accent) + 8);
                return new Dimension(w, Math.round(size * 1.35f));
            }
            @Override public Dimension getMaximumSize() { return new Dimension(Integer.MAX_VALUE, getPreferredSize().height); }
            @Override protected void paintComponent(Graphics graphics) {
                Graphics2D g = Deck.aa(graphics);
                FontMetrics tm = g.getFontMetrics(tf());
                int accentW = accent == null ? 0 : g.getFontMetrics(af()).stringWidth(accent) + ("?".equals(accent) ? 1 : 8);
                String shown = fit(title, tm, getWidth() - accentW);
                float base = (getHeight() - tm.getHeight()) / 2f + tm.getAscent();
                g.setFont(tf());
                g.setColor(Color.WHITE);
                g.drawString(shown, 0, base);
                if (accent != null) {
                    g.setFont(af());
                    g.setColor(Deck.muted());
                    g.drawString(accent, tm.stringWidth(shown) + ("?".equals(accent) ? 1 : 8), base);
                }
                g.dispose();
            }
        };
    }

    /** An empty-state card: tile, title, text and the real buttons, centred in a deck card. */
    private static JPanel emptyCard(String icon, String title, String body, JComponent... actions) {
        DeckCard card = new DeckCard(new GridBagLayout());
        JPanel box = clear(new JPanel());
        box.setLayout(new BoxLayout(box, BoxLayout.Y_AXIS));
        DeckTile t = new DeckTile(56, 15, icon);
        t.setAlignmentX(CENTER_ALIGNMENT);
        box.add(t);
        box.add(Box.createVerticalStrut(16));
        DeckText heading = new DeckText(title, Deck.sans(500, 20, -.03f), Color.WHITE);
        heading.setAlignmentX(CENTER_ALIGNMENT);
        box.add(heading);
        box.add(Box.createVerticalStrut(8));
        DeckText text = new DeckText(body, Deck.sans(400, 13), Deck.muted());
        text.setAlignmentX(CENTER_ALIGNMENT);
        box.add(text);
        JPanel buttons = clear(new JPanel(new FlowLayout(FlowLayout.CENTER, 10, 0)));
        buttons.setAlignmentX(CENTER_ALIGNMENT);
        for (JComponent action : actions) buttons.add(action);
        buttons.setMaximumSize(new Dimension(Integer.MAX_VALUE, 44));
        box.add(Box.createVerticalStrut(18));
        box.add(buttons);
        card.add(box);
        return card;
    }

    /** A deck card that clips its children to its rounded shape (tables with a header band). */
    private static class ClipCard extends DeckCard {
        ClipCard(LayoutManager layout) {
            super(layout);
            setBorder(BorderFactory.createEmptyBorder(1, 1, 1, 1));
        }
        @Override protected void paintChildren(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.clip(Deck.round(1, 1, getWidth() - 2, getHeight() - 2, Deck.CARD_R - 1));
            super.paintChildren(g);
            g.dispose();
        }
    }

    /**
     * A row of controls: LEFT items in order (one of them may be the {@link #flex} item that takes the free room
     * between min and max), RIGHT items at the right end. Buttons marked {@link #compactable} turn into round icon
     * buttons when there is no room for their text.
     */
    private static final class RowLayout implements LayoutManager2 {
        static final String LEFT = "left", RIGHT = "right";
        private final int gap;
        private final Map<Component, Object> where = new LinkedHashMap<>();
        private final Map<DeckButton, String> labels = new LinkedHashMap<>();

        RowLayout(int gap) { this.gap = gap; }

        static int[] flex(int min, int max) { return new int[] {min, max}; }

        private Component least, message;

        /** {@code c} is left out while the row is too narrow, or while {@code message} has more to say than fits beside it. */
        RowLayout giveWay(Component c, Component message) { least = c; this.message = message; return this; }

        RowLayout compactable(DeckButton button, String label) { labels.put(button, label); return this; }

        @Override public void addLayoutComponent(Component comp, Object constraints) { where.put(comp, constraints == null ? LEFT : constraints); }
        @Override public void addLayoutComponent(String name, Component comp) { where.put(comp, name == null ? LEFT : name); }
        @Override public void removeLayoutComponent(Component comp) { where.remove(comp); }
        @Override public Dimension maximumLayoutSize(Container target) { return new Dimension(Integer.MAX_VALUE, Integer.MAX_VALUE); }
        @Override public float getLayoutAlignmentX(Container target) { return 0; }
        @Override public float getLayoutAlignmentY(Container target) { return .5f; }
        @Override public void invalidateLayout(Container target) { }
        @Override public Dimension preferredLayoutSize(Container parent) {
            int w = 0, h = 0;
            for (Component c : parent.getComponents()) {
                if (!c.isVisible()) continue;
                Dimension d = c.getPreferredSize();
                w += d.width + gap;
                h = Math.max(h, d.height);
            }
            return new Dimension(w, h);
        }
        @Override public Dimension minimumLayoutSize(Container parent) { return new Dimension(0, preferredLayoutSize(parent).height); }

        private int fullWidth(DeckButton b, String label) {
            return b.getFontMetrics(b.getFont()).stringWidth(label) + 28 + 23;
        }

        @Override public void layoutContainer(Container parent) {
            int width = parent.getWidth(), height = parent.getHeight();
            int fixed = 0, flexMin = 0, count = 0;
            int[] flex = null;
            for (Component c : parent.getComponents()) {
                if (!c.isVisible()) continue;
                count++;
                Object w = where.get(c);
                if (w instanceof int[] f) { flex = f; flexMin = f[0]; continue; }
                if (c instanceof DeckButton b && labels.containsKey(b)) fixed += fullWidth(b, labels.get(b));
                else fixed += c.getPreferredSize().width;
            }
            fixed += Math.max(0, count - 1) * gap;
            boolean compact = width < fixed + flexMin;
            for (var e : labels.entrySet()) {
                String want = compact ? "" : e.getValue();
                if (!want.equals(e.getKey().getText())) {
                    e.getKey().setText(want);
                    e.getKey().setToolTipText(compact ? e.getValue() : null);
                }
            }
            int used = 0;
            for (Component c : parent.getComponents()) {
                if (!c.isVisible() || where.get(c) instanceof int[]) continue;
                used += c.getPreferredSize().width;
            }
            used += Math.max(0, count - 1) * gap;
            boolean drop = least != null && least.isVisible() && (used > width || message.getPreferredSize().width > width - used);
            if (drop) used -= least.getPreferredSize().width + gap;
            int flexWidth = flex == null ? 0 : Math.max(flex[0] > 0 ? Math.min(flex[0], Math.max(0, width - used)) : 0,
                    Math.min(flex[1], width - used));
            int x = 0;
            List<Component> rights = new ArrayList<>();
            for (Component c : parent.getComponents()) {
                if (!c.isVisible()) continue;
                Object w = where.get(c);
                if (RIGHT.equals(w)) { rights.add(c); continue; }
                int cw = w instanceof int[] ? Math.max(0, flexWidth) : c.getPreferredSize().width;
                int ch = Math.min(height, c.getPreferredSize().height);
                c.setBounds(x, (height - ch) / 2, cw, ch);
                x += cw + gap;
            }
            int rx = width;
            for (int i = rights.size() - 1; i >= 0; i--) {
                Component c = rights.get(i);
                if (drop && c == least) { c.setBounds(0, 0, 0, 0); continue; }
                Dimension d = c.getPreferredSize();
                int ch = Math.min(height, d.height);
                rx -= d.width;
                c.setBounds(rx, (height - ch) / 2, d.width, ch);
                rx -= gap;
            }
        }
    }

    /**
     * A status strip (the design's .strip): tile, a title (with a muted word after it) over a mono line, and buttons on
     * the right. Buttons added with a label turn into round icon buttons when the strip gets too narrow; below that the
     * tile goes too.
     */
    private static final class Strip extends DeckCard {
        private final DeckTile tile;
        private String main = "", muted, line = "";
        private final List<JComponent> right = new ArrayList<>();
        private final Map<DeckButton, String> labels = new HashMap<>();

        Strip(String icon, int top, int bottom) {
            super(null);
            radius(14);
            tile = new DeckTile(32, 9, icon);
            if (top != 0) tile.colours(top, bottom);
            add(tile);
            getAccessibleContext().setAccessibleName("Status");
        }

        Strip add(JComponent c, String compactLabel) {
            right.add(c);
            super.add(c);
            if (compactLabel != null && c instanceof DeckButton b) labels.put(b, compactLabel);
            return this;
        }

        /** True while the last part (the pack's update button) shows. */
        boolean wide() { return right.getLast().isVisible(); }

        void setFull(DeckButton button, String label) { if (labels.containsKey(button)) labels.put(button, label); }

        void setTexts(String main, String muted, String line) {
            this.main = main == null ? "" : main;
            this.muted = muted;
            this.line = line == null ? "" : line;
            getAccessibleContext().setAccessibleName(this.main + (muted == null ? "" : " " + muted));
            repaint();
        }

        private int textLeft() { return tile.isVisible() ? 10 + 32 + 12 : 14; }

        @Override public void doLayout() {
            int w = getWidth(), h = getHeight();
            int full = 0, compact = 0, shown = 0;
            for (JComponent c : right) {
                if (!c.isVisible()) continue;
                shown++;
                int pw = c instanceof DeckButton b && labels.containsKey(b) ? b.getFontMetrics(b.getFont()).stringWidth(labels.get(b)) + 28 + (b.getIcon() == null ? 21 : 21)
                        : c.getPreferredSize().width;
                full += pw;
                compact += c instanceof DeckButton b && labels.containsKey(b) ? 32 : pw;
            }
            int gaps = Math.max(0, shown - 1) * 10 + 12 + 10;
            boolean small = w - (10 + 32 + 12) - full - gaps < 150;
            boolean noTile = small && w - 14 - compact - gaps < 120;
            tile.setVisible(!noTile);
            for (var e : labels.entrySet()) {
                String want = small ? "" : e.getValue();
                if (!want.equals(e.getKey().getText())) {
                    e.getKey().setText(want);
                    e.getKey().setToolTipText(small ? e.getValue() : e.getKey().getToolTipText());
                }
            }
            tile.setBounds(10, (h - 32) / 2, 32, 32);
            int x = w - 10;
            for (int i = right.size() - 1; i >= 0; i--) {
                JComponent c = right.get(i);
                if (!c.isVisible()) continue;
                Dimension d = c.getPreferredSize();
                int ch = Math.min(h, d.height);
                x -= d.width;
                c.setBounds(x, (h - ch) / 2, d.width, ch);
                x -= 10;
            }
            putClientProperty("strip.textRight", x - 2);
        }

        @Override protected void paintOver(Graphics2D graphics) {
            Graphics2D g = Deck.aa(graphics);
            int x = textLeft();
            int room = (getClientProperty("strip.textRight") instanceof Integer r ? r : getWidth() - 10) - x;
            if (room < 20) { g.dispose(); return; }
            Font tf = Deck.sans(500, 13.5f), mf = Deck.sans(400, 13.5f), lf = Deck.mono(400, 10.5f, 0);
            FontMetrics tm = g.getFontMetrics(tf), lm = g.getFontMetrics(lf);
            int block = tm.getHeight() + 3 + lm.getHeight(), top = (getHeight() - block) / 2;
            String a = fit(main, tm, room);
            g.setFont(tf);
            g.setColor(Color.WHITE);
            g.drawString(a, x, top + tm.getAscent());
            if (muted != null && a.equals(main)) {
                int mx = x + tm.stringWidth(a) + 5;
                g.setFont(mf);
                g.setColor(Deck.muted());
                g.drawString(fit(muted, g.getFontMetrics(mf), x + room - mx), mx, top + tm.getAscent());
            }
            g.setFont(lf);
            g.setColor(Deck.muted());
            g.drawString(fit(line, lm, room), x, top + tm.getHeight() + 3 + lm.getAscent());
            g.dispose();
        }
    }

    /** The modpack strip (when there is one) and the updates strip side by side; the updates strip takes the rest. */
    private static final class StripsLayout implements LayoutManager {
        @Override public void addLayoutComponent(String name, Component comp) { }
        @Override public void removeLayoutComponent(Component comp) { }
        @Override public Dimension preferredLayoutSize(Container parent) { return new Dimension(600, 52); }
        @Override public Dimension minimumLayoutSize(Container parent) { return new Dimension(0, 52); }
        @Override public void layoutContainer(Container parent) {
            Component pack = parent.getComponent(0), updates = parent.getComponent(1);
            int w = parent.getWidth(), h = parent.getHeight();
            if (pack.isVisible()) {
                boolean update = ((Strip) pack).wide();                    // "Update to X" needs its room
                int pw = update ? Math.max(380, Math.min(700, Math.round(w * .55f))) : Math.max(300, Math.min(460, Math.round(w * .383f)));
                pack.setBounds(0, 0, pw, h);
                updates.setBounds(pw + 16, 0, w - pw - 16, h);
            } else {
                updates.setBounds(0, 0, w, h);
            }
        }
    }

    // ------------------------------------------------------------------ list cards (Worlds, Files, Logs)

    private record Col(String title, int width, int align) {}

    /** A deck table made of row panels (rows with real buttons): header band, hairline rows, wheel scrolling. */
    private static final class ListCard extends ClipCard {
        private final Col[] cols;
        private final int rowHeight;
        private final DeckScroll.Body body = new DeckScroll.Body(null);
        private String emptyText;

        ListCard(Col[] cols, int rowHeight) {
            super(new BorderLayout());
            this.cols = cols;
            this.rowHeight = rowHeight;
            body.setLayout(new BoxLayout(body, BoxLayout.Y_AXIS));
            JComponent head = new DeckComponent() {
                @Override public Dimension getPreferredSize() { return new Dimension(100, 34); }
                @Override protected void paintComponent(Graphics graphics) {
                    Graphics2D g = Deck.aa(graphics);
                    g.setColor(Deck.c(0x59090812));
                    g.fillRect(0, 0, getWidth(), getHeight());
                    Deck.divider(g, 0, getHeight() - 1, getWidth());
                    int[] xs = positions(getWidth());
                    Font f = Deck.mono(400, 9.5f, .18f);
                    for (int i = 0; i < cols.length; i++) {
                        String t = cols[i].title().toUpperCase(Locale.ROOT);
                        if (t.isEmpty()) continue;
                        int tw = g.getFontMetrics(f).stringWidth(t);
                        float x = cols[i].align() == SwingConstants.RIGHT ? xs[i * 2] + xs[i * 2 + 1] - tw : xs[i * 2];
                        Deck.centredText(g, t, f, Deck.muted(), x, 0, getHeight());
                    }
                    g.dispose();
                }
            };
            head.getAccessibleContext().setAccessibleName("Columns");
            add(head, BorderLayout.NORTH);
            JComponent scroll = DeckScroll.of(body);
            add(scroll, BorderLayout.CENTER);
        }

        /** x and width of every column (pairs) for a row of this width. */
        int[] positions(int width) {
            int fixed = 0;
            for (Col c : cols) fixed += c.width();
            int flex = Math.max(80, width - 18 - 18 - fixed - 16 * (cols.length - 1));
            int[] out = new int[cols.length * 2];
            int x = 18;
            for (int i = 0; i < cols.length; i++) {
                int cw = cols[i].width() == 0 ? flex : cols[i].width();
                out[i * 2] = x;
                out[i * 2 + 1] = cw;
                x += cw + 16;
            }
            return out;
        }

        ListRow row() { return new ListRow(this); }

        void setRows(List<JComponent> rows) {
            body.removeAll();
            for (JComponent r : rows) body.add(r);
            body.revalidate();
            body.repaint();
        }

        void setEmptyText(String text) { emptyText = text; repaint(); }

        @Override protected void paintChildren(Graphics graphics) {
            super.paintChildren(graphics);
            if (emptyText != null && body.getComponentCount() == 0) {
                Graphics2D g = Deck.aa(graphics);
                Font f = Deck.sans(400, 13);
                int tw = g.getFontMetrics(f).stringWidth(emptyText);
                Deck.centredText(g, emptyText, f, Deck.muted(), (getWidth() - tw) / 2f, 34, getHeight() - 34);
                g.dispose();
            }
        }
    }

    /** One row of a {@link ListCard}: cells placed on the card's columns, hairline on top, light band while hovered. */
    private static final class ListRow extends com.krovex.launcher.ui.deck.TiltPanel {
        private final ListCard card;
        private final List<JComponent> cells = new ArrayList<>();
        private boolean hover;

        ListRow(ListCard card) {
            super(null);
            this.card = card;
            steady();
            setOpaque(false);
            setAlignmentX(LEFT_ALIGNMENT);
            MouseAdapter watch = new MouseAdapter() {
                @Override public void mouseEntered(MouseEvent e) { hover = true; repaint(); }
                @Override public void mouseExited(MouseEvent e) {
                    java.awt.Point p = SwingUtilities.convertPoint(e.getComponent(), e.getPoint(), ListRow.this);
                    if (!contains(p)) { hover = false; repaint(); }
                }
            };
            addMouseListener(watch);
            addContainerListener(new java.awt.event.ContainerAdapter() {
                @Override public void componentAdded(java.awt.event.ContainerEvent e) { listen(e.getChild(), watch); }
            });
        }

        private static void listen(Component c, MouseAdapter watch) {
            c.addMouseListener(watch);
            if (c instanceof Container k) for (Component child : k.getComponents()) listen(child, watch);
        }

        ListRow cell(JComponent c) { cells.add(c); add(c); return this; }

        @Override public Dimension getPreferredSize() { return new Dimension(100, card.rowHeight); }
        @Override public Dimension getMaximumSize() { return new Dimension(Integer.MAX_VALUE, card.rowHeight); }
        @Override public Dimension getMinimumSize() { return new Dimension(0, card.rowHeight); }

        @Override public void doLayout() {
            int[] xs = card.positions(getWidth());
            for (int i = 0; i < cells.size() && i < card.cols.length; i++) {
                cells.get(i).setBounds(i == 0 ? 0 : xs[i * 2], 0, i == 0 ? xs[1] + 18 : xs[i * 2 + 1], getHeight());
            }
        }

        @Override protected void paintComponent(Graphics graphics) {
            Graphics2D g = Deck.aa(graphics);
            if (hover) {
                g.setColor(new Color(255, 255, 255, 14));
                g.fillRect(0, 0, getWidth(), getHeight());
            }
            if (getParent() != null && getParent().getComponentZOrder(this) > 0) Deck.divider(g, 0, 0, getWidth());
            g.dispose();
        }
    }

    /** First cell of a list row: icon at x 18, a name over a mono line. */
    private static final class NameCell extends DeckComponent {
        private final Icon icon;
        private final String title, sub;
        private final boolean dim;
        NameCell(Icon icon, String title, String sub, boolean dim) {
            this.icon = icon;
            this.title = title;
            this.sub = sub;
            this.dim = dim;
            setToolTipText(title.equals(sub) ? title : title + "  \u00b7  " + sub);
            getAccessibleContext().setAccessibleName(title);
        }
        NameCell(JComponent iconComponent, String title, String sub, boolean dim) {
            this(new ComponentIcon(iconComponent), title, sub, dim);
        }
        @Override protected void paintComponent(Graphics graphics) {
            Graphics2D g = Deck.aa(graphics);
            int h = getHeight(), is = icon.getIconHeight();
            if (dim) g.setComposite(AlphaComposite.SrcOver.derive(.5f));
            icon.paintIcon(this, g, 18, (h - is) / 2);
            Font tf = Deck.sans(500, 13.5f), sf = Deck.mono(400, 10.5f, 0);
            FontMetrics tm = g.getFontMetrics(tf), sm = g.getFontMetrics(sf);
            int x = 18 + is + 12, room = getWidth() - x - 6;
            int block = tm.getHeight() + 2 + sm.getHeight(), top = (h - block) / 2;
            g.setFont(tf);
            g.setColor(Color.WHITE);
            g.drawString(fit(title, tm, room), x, top + tm.getAscent());
            g.setFont(sf);
            g.setColor(Deck.muted());
            g.drawString(fit(sub, sm, room), x, top + tm.getHeight() + 2 + sm.getAscent());
            g.dispose();
        }
    }

    /** Lets a painted component (an Image64, a tile) be used where an Icon is wanted. */
    private static final class ComponentIcon implements Icon {
        private final JComponent c;
        ComponentIcon(JComponent c) { this.c = c; }
        @Override public int getIconWidth() { return c.getPreferredSize().width; }
        @Override public int getIconHeight() { return c.getPreferredSize().height; }
        @Override public void paintIcon(Component owner, Graphics g, int x, int y) {
            c.setSize(getIconWidth(), getIconHeight());
            Graphics2D t = (Graphics2D) g.create();
            t.translate(x, y);
            c.paint(t);
            t.dispose();
        }
    }

    /** A mono value in a list row. */
    private static final class TextCell extends DeckComponent {
        private final String text;
        private final int align;
        TextCell(String text, int align) { this.text = text; this.align = align; getAccessibleContext().setAccessibleName(text); }
        @Override protected void paintComponent(Graphics graphics) {
            Graphics2D g = Deck.aa(graphics);
            Font f = Deck.mono(400, 11.5f, 0);
            String shown = fit(text, g.getFontMetrics(f), getWidth());
            float x = align == SwingConstants.RIGHT ? getWidth() - g.getFontMetrics(f).stringWidth(shown) : 0;
            Deck.centredText(g, shown, f, Deck.text2(), x, 0, getHeight());
            g.dispose();
        }
    }

    /** A mono caps chip in a list row (the world's mode); {@code danger} = red (Hardcore). */
    private static final class ChipCell extends DeckComponent {
        private final String text;
        private final boolean danger;
        ChipCell(String text, boolean danger) { this.text = text.toUpperCase(Locale.ROOT); this.danger = danger; getAccessibleContext().setAccessibleName(text); }
        @Override protected void paintComponent(Graphics graphics) {
            if (text.equals("\u2014")) {
                Graphics2D g = Deck.aa(graphics);
                Deck.centredText(g, text, Deck.mono(400, 11.5f, 0), Deck.muted(), 0, 0, getHeight());
                g.dispose();
                return;
            }
            Graphics2D g = Deck.aa(graphics);
            Font f = Deck.mono(400, 10, .1f);
            FontMetrics m = g.getFontMetrics(f);
            float w = Math.min(getWidth(), m.stringWidth(text) + 16), y = (getHeight() - 20) / 2f;
            g.setColor(Deck.c(Deck.CHIP));
            g.fill(Deck.round(0, y, w, 20, 10));
            g.setColor(danger ? new Color(242, 154, 134, 115) : Deck.line2());
            g.draw(Deck.round(.5f, y + .5f, w - 1, 19, 9.5f));
            Deck.centredText(g, fit(text, m, (int) w - 16), f, danger ? Deck.danger() : Deck.text2(), 8, y, 20);
            g.dispose();
        }
    }

    /** A world icon (icon.png) at {@code size}, rounded; a grass block look when the world has none. */
    private static final class Image64 extends DeckComponent {
        private final int size;
        private BufferedImage image;
        Image64(Path file, int size) {
            this.size = size;
            if (file != null) {
                try { image = javax.imageio.ImageIO.read(file.toFile()); } catch (IOException | RuntimeException ignored) { }
            }
        }
        @Override public Dimension getPreferredSize() { return new Dimension(size, size); }
        @Override protected void paintComponent(Graphics graphics) {
            Graphics2D g = Deck.aa(graphics);
            RoundRectangle2D shape = Deck.round(0, 0, size, size, 8);
            Graphics2D clip = (Graphics2D) g.create();
            clip.clip(shape);
            if (image != null) {
                clip.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                clip.drawImage(image, 0, 0, size, size, null);
            } else {
                clip.setColor(new Color(0x5FBF4A));
                clip.fillRect(0, 0, size, Math.round(size * .34f));
                clip.setColor(new Color(0x6B4A2F));
                clip.fillRect(0, Math.round(size * .34f), size, size);
            }
            clip.dispose();
            g.setColor(new Color(255, 255, 255, 60));
            g.draw(Deck.round(.5f, .5f, size - 1, size - 1, 7.5f));
            g.dispose();
        }
    }

    /** A gradient deck tile with a line icon, as an Icon (Files / Logs rows). */
    private static final class TileIcon implements Icon {
        private final String name;
        private final int size;
        TileIcon(String name, int size) { this.name = name; this.size = size; }
        @Override public int getIconWidth() { return size; }
        @Override public int getIconHeight() { return size; }
        @Override public void paintIcon(Component c, Graphics graphics, int x, int y) {
            Graphics2D g = Deck.aa(graphics);
            Deck.tile(g, x, y, size, 9, 0, 0);
            float is = Math.round(size * .45f);
            DeckIcons.paint(g, name, x + (size - is) / 2f, y + (size - is) / 2f, is, Color.WHITE, 1.8f);
            g.dispose();
        }
    }

    /** An Icon shown as a component (popup preview rows). */
    private static final class IconBox extends DeckComponent {
        private final Icon icon;
        private final int size;
        IconBox(Icon icon, int size) { this.icon = icon; this.size = size; }
        @Override public Dimension getPreferredSize() { return new Dimension(size, size); }
        @Override protected void paintComponent(Graphics g) { icon.paintIcon(this, g, 0, 0); }
    }

    /** Runs while the content list scrolls: moves the row highlight to the row now under the mouse. */
    private Runnable hoverOnScroll = () -> { };

    /**
     * The icon of a file that has none of its own: a soft tile with the name's first letter (the colour comes from the
     * name, so it stays the same). With no name (the real icon is still loading) it is an empty tile.
     */
    private static final class LetterTile implements Icon {
        private static final int[][] TINTS = {{0xFFA78BFA, 0xFF6D28D9}, {0xFFF0ABFC, 0xFF86198F}, {0xFF7DD3FC, 0xFF1E5AA0},
                {0xFF5EEAD4, 0xFF0F766E}, {0xFFFDA4AF, 0xFF9F1239}, {0xFF86EFAC, 0xFF15803D}, {0xFFCBD5E1, 0xFF475569}};
        private final String letter;
        private final int[] tint;
        private final int size;
        private final int radius;

        LetterTile(String name, int size, int radius) {
            String clean = name == null ? "" : name.replaceAll("[^\\p{L}\\p{N} ]", " ").strip();
            String first = clean.isEmpty() ? "" : clean.codePoints().limit(1)
                    .collect(StringBuilder::new, StringBuilder::appendCodePoint, StringBuilder::append).toString();
            this.letter = first.toUpperCase(Locale.ROOT);
            this.tint = TINTS[Math.floorMod(name == null ? 0 : name.toLowerCase(Locale.ROOT).hashCode(), TINTS.length)];
            this.size = size;
            this.radius = radius;
        }

        @Override public int getIconWidth() { return size; }
        @Override public int getIconHeight() { return size; }

        @Override public void paintIcon(Component component, Graphics graphics, int x, int y) {
            Graphics2D g = Deck.aa(graphics);
            g.translate(x, y);
            RoundRectangle2D shape = Deck.round(0, 0, size, size, radius);
            if (letter.isEmpty()) {
                g.setColor(new Color(255, 255, 255, 20));
                g.fill(shape);
            } else {
                g.setPaint(new GradientPaint(0, 0, new Color(tint[0], true), size, size, new Color(tint[1], true)));
                g.fill(shape);
                Font f = Deck.mono(500, size * .34f, 0);
                g.setFont(f);
                FontMetrics m = g.getFontMetrics();
                g.setColor(Color.WHITE);
                g.drawString(letter, (size - m.stringWidth(letter)) / 2f, (size - m.getHeight()) / 2f + m.getAscent());
            }
            g.setColor(new Color(255, 255, 255, 70));
            g.draw(Deck.round(.5f, .5f, size - 1, size - 1, radius - .5f));
            g.dispose();
        }
    }

    /** A content icon shown at {@code size} px with rounded corners and a light edge. */
    private static final class RoundIcon implements Icon {
        private final Icon inner;
        private final int size;
        private final int radius;

        RoundIcon(Icon inner, int size, int radius) {
            this.inner = inner;
            this.size = size;
            this.radius = radius;
        }

        @Override public int getIconWidth() { return size; }
        @Override public int getIconHeight() { return size; }

        @Override public void paintIcon(Component component, Graphics graphics, int x, int y) {
            Graphics2D g = Deck.aa(graphics);
            g.translate(x, y);
            RoundRectangle2D shape = Deck.round(0, 0, size, size, radius);
            if (inner != null && inner.getIconWidth() > 0) {
                Graphics2D clip = (Graphics2D) g.create();
                clip.clip(shape);
                clip.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                double scale = (double) size / Math.max(inner.getIconWidth(), inner.getIconHeight());
                clip.scale(scale, scale);
                inner.paintIcon(component, clip, 0, 0);
                clip.dispose();
            }
            g.setColor(new Color(255, 255, 255, 70));
            g.draw(Deck.round(.5f, .5f, size - 1, size - 1, radius - .5f));
            g.dispose();
        }
    }

    // ------------------------------------------------------------------ text helpers

    /** {@code text} shortened with "..." to fit {@code room} px. */
    private static String fit(String text, FontMetrics m, int room) {
        if (text == null) return "";
        if (m.stringWidth(text) <= room) return text;
        String shown = text;
        while (shown.length() > 1 && m.stringWidth(shown + "\u2026") > room) shown = shown.substring(0, shown.length() - 1);
        return shown.length() <= 1 ? "" : shown + "\u2026";
    }

    private static String human(long bytes) {
        if (bytes <= 0L) return "0 B";
        if (bytes < 1024L) return bytes + " B";
        if (bytes < 0x100000L) return bytes / 1024L + " KB";
        if (bytes < 0x40000000L) return bytes / 0x100000L + " MB";
        return String.format(Locale.ENGLISH, "%.2f GB", bytes / (double) 0x40000000L);
    }

    private static String lastPlayed(long epochMs) {
        if (epochMs <= 0) return "Never";
        LocalDate day = Instant.ofEpochMilli(epochMs).atZone(ZoneId.systemDefault()).toLocalDate();
        long days = ChronoUnit.DAYS.between(day, LocalDate.now());
        if (days <= 0) return "Today";
        if (days == 1) return "Yesterday";
        if (days < 7) return days + " days ago";
        return DateTimeFormatter.ofPattern("MMM d", Locale.ENGLISH).format(day);
    }

    private static String ago(long epochMs) {
        long minutes = Math.max(0, (System.currentTimeMillis() - epochMs) / 60_000);
        if (minutes < 1) return "just now";
        if (minutes < 60) return minutes + " min ago";
        long hours = minutes / 60;
        if (hours < 24) return hours + (hours == 1 ? " hour ago" : " hours ago");
        long days = hours / 24;
        return days == 1 ? "yesterday" : days + " days ago";
    }

    // ------------------------------------------------------------------ the content table model

    private static final class ContentTableModel extends AbstractTableModel {
        private List<InstalledContentScanner.ContentEntry> entries = List.of();
        private static final String[] COLUMNS = new String[] {"Name", "Type", "Version", "Size", "Enabled", "Update", ""};
        private final Function<InstalledContentScanner.ContentEntry, String> version;
        /** Rows whose Update button can be pressed (set by the page). */
        private java.util.function.Predicate<InstalledContentScanner.ContentEntry> updatable = entry -> false;

        ContentTableModel(Function<InstalledContentScanner.ContentEntry, String> version) { this.version = version; }

        void setEntries(List<InstalledContentScanner.ContentEntry> entries) {
            this.entries = entries;
            this.fireTableDataChanged();
        }

        @Override public int getRowCount() { return entries.size(); }
        @Override public int getColumnCount() { return COLUMNS.length; }
        @Override public String getColumnName(int column) { return COLUMNS[column]; }

        @Override public Class<?> getColumnClass(int column) {
            return switch (column) {
                case COL_SIZE -> Long.class;
                case COL_ENABLED -> Boolean.class;
                default -> String.class;
            };
        }

        @Override public boolean isCellEditable(int row, int column) {
            if (column == COL_UPDATE) return updatable.test(entries.get(row));
            return (column == COL_ENABLED || column == COL_DELETE) && entries.get(row).category() != InstalledContentScanner.Category.OTHER;
        }

        @Override public Object getValueAt(int rowIndex, int columnIndex) {
            InstalledContentScanner.ContentEntry entry = entries.get(rowIndex);
            return switch (columnIndex) {
                case COL_NAME -> entry.fileName();
                case COL_TYPE -> labelFor(entry.category());
                case COL_VERSION -> version.apply(entry);
                case COL_SIZE -> entry.sizeBytes();
                case COL_ENABLED -> entry.enabled();
                default -> "";
            };
        }

        static String labelFor(InstalledContentScanner.Category c) {
            return switch (c) {
                case MOD -> "Mod";
                case TEXTURE_PACK -> "Texture pack";
                case SHADER -> "Shader";
                case OTHER -> "Other";
            };
        }
    }
}
