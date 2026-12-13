package com.krovex.launcher.ui.screens;

import com.krovex.launcher.launch.GameLauncher;
import com.krovex.launcher.launch.LaunchSession;
import com.krovex.launcher.model.Installation;
import com.krovex.launcher.model.InstallationStore;
import com.krovex.launcher.model.InstalledContentScanner;
import com.krovex.launcher.model.MicrosoftAccount;
import com.krovex.launcher.ui.Glass;
import com.krovex.launcher.ui.LauncherVariant;
import com.krovex.launcher.ui.components.InstanceLogo;
import com.krovex.launcher.ui.screens.ExportInstanceDialog;
import com.krovex.theme.KrovexTheme;
import com.krovex.theme.ThemeStore;
import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Frame;
import java.awt.GradientPaint;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.LayoutManager;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.geom.Arc2D;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import com.krovex.launcher.ui.LauncherStyle;
import com.krovex.launcher.ui.LauncherPreferences;
import java.awt.Desktop;
import java.awt.KeyboardFocusManager;
import javax.swing.JRootPane;
import javax.swing.JTextArea;
import javax.swing.KeyStroke;
import java.awt.datatransfer.DataFlavor;
import java.io.File;
import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.util.Locale;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.JTabbedPane;
import javax.swing.TransferHandler;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Supplier;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.ButtonGroup;
import javax.swing.Icon;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.JToggleButton;
import javax.swing.RowSorter;
import javax.swing.SortOrder;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.TableCellRenderer;

/**
 * One instance: header (art, name, chips, Play / Settings / More), tabs Content / Files / Worlds / Logs / Share, the
 * instance settings page and the delete prompt, in the Krovex purple glass look
 * (design/launcher-redesign/LauncherInstanceNew.dc.html). The same source serves the public build (Microsoft account
 * required to play) and the offline test build ("Play offline"), told apart by {@link LauncherVariant}.
 */
public final class InstancePage
extends JPanel {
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
    private static final java.util.Map<String, ActiveLaunch> ACTIVE_LAUNCHES = new java.util.HashMap<>();
    /** When each instance's current launch began: crash files newer than this belong to it. */
    private static final java.util.Map<String, Long> LAUNCH_STARTED = new java.util.HashMap<>();
    private final javax.swing.Timer launchUiTimer = new javax.swing.Timer(400, event -> {
        if (isShowing()) refreshLaunchButtons();
    });
    private boolean showingLaunchStatus;
    private JButton stopButton;
    private java.awt.Frame launcherWindow;
    private JPanel launchActions;
    private JPanel instanceInfo;
    private JTable contentTable;
    private List<InstalledContentScanner.ContentEntry> scannedContent = List.of();
    private final java.util.Map<InstalledContentScanner.ContentEntry, Path> contentPaths = new java.util.HashMap<>();
    private final java.util.Map<String, String> displayNames = new java.util.HashMap<>();
    private JPanel contentDropFooter;
    private JButton backToLibrary;
    private JButton playButton;
    private JLabel nameLabel;
    private JLabel instanceLogo;
    private JLabel statusLabel;
    private final JPanel deletePrompt = new JPanel(new BorderLayout());
    private ContentTableModel tableModel;
    private final java.awt.CardLayout contentLayout = new java.awt.CardLayout();
    private final JPanel contentBody = new JPanel(contentLayout);
    private final java.awt.CardLayout screens = new java.awt.CardLayout();
    private final JPanel workspace = new JPanel(screens);
    private ExplorePanel explore;
    private JPanel instanceSettings;
    private InstalledContentScanner.Category activeFilter;
    private JTextField searchField;
    // mod update checker (Content tab): the results live in ModUpdates.State so a rebuilt page keeps them
    private final ModUpdates.State updateState;
    private final Runnable updatesListener = this::updatesChanged;
    private JButton checkUpdatesButton;
    private JButton updateAllButton;
    private JButton undoUpdateButton;
    // imported modpack: its files show as one "Modpack content" card, the rest as "Additional content"
    private ModpackRecord.Pack modpack;
    private boolean viewingModpack;
    private JPanel modpackSection;
    private JLabel modpackCounts, modpackProvidedBy, contentHeading;
    private JButton viewModpackButton;
    private JTabbedPane pageTabs;
    private boolean compactToolbar;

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
        this.setLayout(new BorderLayout());
        this.setOpaque(false);
        this.setBorder(BorderFactory.createEmptyBorder(4, 16, 16, 16));
        JPanel top = clear(new JPanel());
        top.setLayout(new BoxLayout(top, BoxLayout.Y_AXIS));
        for (JComponent part : header()) {
            part.setAlignmentX(LEFT_ALIGNMENT);
            top.add(part);
        }
        deletePrompt.setOpaque(false);
        deletePrompt.setBorder(BorderFactory.createEmptyBorder(12, 0, 0, 0));
        deletePrompt.setAlignmentX(LEFT_ALIGNMENT);
        top.add(deletePrompt);
        top.add(Box.createVerticalStrut(14));
        deletePrompt.setVisible(false);
        add(top, BorderLayout.NORTH);
        JTabbedPane tabs = new JTabbedPane();
        tabs.setUI(new javax.swing.plaf.basic.BasicTabbedPaneUI() {
            private static final int GAP = 6;
            @Override protected void installDefaults() {
                super.installDefaults();
                tabInsets = new Insets(0, 18, 0, 18);
                selectedTabPadInsets = new Insets(0, 0, 0, 0);
                tabAreaInsets = new Insets(0, 0, 0, 0);
                contentBorderInsets = new Insets(14, 0, 0, 0);
            }
            @Override protected int calculateTabHeight(int placement, int index, int fontHeight) { return 40; }
            @Override protected int calculateTabWidth(int placement, int index, FontMetrics metrics) {
                return super.calculateTabWidth(placement, index, metrics) + GAP;
            }
            @Override protected void paintTabBackground(Graphics graphics, int placement, int index,
                                                        int x, int y, int w, int h, boolean selected) {
                Graphics2D g = Glass.aa(graphics);
                // the design's .tab / .tab.on: transparent, the selected one gets the glass "on" face
                if (selected) Glass.selected(g, x, y, w - GAP, h, 12);
                else if (index == getRolloverTab()) Glass.hover(g, x, y, w - GAP, h, 12, 1f);
                g.dispose();
            }
            @Override protected void paintTabBorder(Graphics g, int placement, int index,
                                                    int x, int y, int w, int h, boolean selected) {}
            @Override protected void paintContentBorder(Graphics g, int placement, int selected) {}
            @Override protected void paintFocusIndicator(Graphics graphics, int placement, Rectangle[] rects, int index,
                                                         Rectangle iconRect, Rectangle textRect, boolean selected) {
                if (!selected || !tabPane.isFocusOwner() || index < 0 || index >= rects.length) return;
                Graphics2D g = Glass.aa(graphics);
                Rectangle r = rects[index];
                g.setColor(Glass.c(0xCCC4B5FD));
                g.setStroke(new BasicStroke(1.5f));
                g.draw(new RoundRectangle2D.Float(r.x + 1, r.y + 1, r.width - GAP - 2, r.height - 2, 22, 22));
                g.dispose();
            }
            @Override protected void paintText(Graphics graphics, int placement, Font font, FontMetrics metrics, int index,
                                               String title, Rectangle textRect, boolean selected) {
                Graphics2D g = Glass.aa(graphics);
                g.setFont(font);
                g.setColor(selected ? Glass.c(Glass.INK) : Glass.c(Glass.SUB));
                g.drawString(title, textRect.x - GAP / 2, textRect.y + metrics.getAscent());
                g.dispose();
            }
            @Override protected int getTabLabelShiftY(int placement, int index, boolean selected) { return 0; }
            @Override protected void setRolloverTab(int index) {
                super.setRolloverTab(index);
                tabPane.repaint();
            }
        });
        tabs.setOpaque(false);
        tabs.setFont(Glass.body(true, 14));
        tabs.setForeground(Glass.c(Glass.SUB));
        tabs.addTab("Content", this.contentArea());
        pageTabs = tabs;
        tabs.addChangeListener(event -> maybeAutoCheck());
        if (preferences.flag("tabs.files", true)) tabs.addTab("Files", folderPanel(Glyph.FOLDER, "Instance files",
                "Open the instance folder to manage its mods, resource packs, config and every other file.",
                "Open instance folder", installation.gameDirectory()));
        if (preferences.flag("tabs.worlds", true)) tabs.addTab("Worlds", folderPanel(Glyph.WORLD,
                "Your worlds live in the saves folder",
                "Open the folder to back up, copy or rename the worlds of this instance.",
                "Open saves folder", installation.savesDirectory()));
        if (preferences.flag("tabs.screenshots", false)) {
            tabs.addTab("Screenshots", folderPanel(Glyph.CAMERA, "Screenshots",
                    "Open the screenshots folder to see the pictures you took in this instance.",
                    "Open screenshots folder", installation.gameDirectory().resolve("screenshots")));
        }
        tabs.addTab("Logs", folderPanel(Glyph.LOG, "Game logs",
                "Open the logs folder to read the latest game log or send it to someone who is helping you.",
                "Open logs folder", installation.gameDirectory().resolve("logs")));
        JPanel share = emptyState(Glyph.SHARE, "Share this instance",
                "Export a modpack others can import into the Krovex Launcher or the Modrinth App.", false,
                wide(button("Export modpack", null, true, this::showExportDialog, 50), 220));
        tabs.addTab("Share", share);
        workspace.setOpaque(false);
        contentBody.setOpaque(false);
        workspace.add(tabs, "instance");
        this.add(workspace, BorderLayout.CENTER);
    }

    private JPanel folderPanel(String glyph, String title, String body, String action, Path directory) {
        return emptyState(glyph, title, body, false, wide(button(action, Glyph.FOLDER, true, () -> {
            try {
                Files.createDirectories(directory);
                Desktop.getDesktop().open(directory.toFile());
            } catch (IOException | UnsupportedOperationException error) {
                JOptionPane.showMessageDialog(this, error.getMessage(), "Could not open folder",
                        JOptionPane.ERROR_MESSAGE);
            }
        }, 50), 220));
    }

    /** Title bar (back, breadcrumb) and the header card. */
    private JComponent[] header() {
        JPanel header = glassPanel(new BorderLayout(18, 0), 26, false, false);
        header.setBorder(BorderFactory.createEmptyBorder(14, 14, 14, 4));
        this.instanceLogo = new ArtTile(new com.krovex.launcher.ui.KrovexArt(installation, 96, 18));   // the Krovex K logo
        JPanel art = clear(new JPanel(new GridBagLayout()));
        art.add(this.instanceLogo);
        header.add(art, BorderLayout.WEST);
        // min width 0: on narrow windows the name and status shrink with an ellipsis instead of sliding under the buttons
        JPanel info = clear(new JPanel() {
            @Override public Dimension getMinimumSize() { return new Dimension(0, getPreferredSize().height); }
        });
        instanceInfo = info;
        info.setLayout(new BoxLayout(info, 1));
        this.nameLabel = new JLabel(this.installation.name());
        nameLabel.putClientProperty("html.disable", true);
        nameLabel.setFont(Glass.head(false, 28));
        nameLabel.setForeground(Glass.c(Glass.INK));
        nameLabel.setAlignmentX(LEFT_ALIGNMENT);
        this.statusLabel = new JLabel(" ");
        this.statusLabel.setFont(Glass.body(true, 13));
        this.statusLabel.setForeground(Glass.c(Glass.ACCENT_PALE));
        this.statusLabel.setAlignmentX(LEFT_ALIGNMENT);
        this.statusLabel.addPropertyChangeListener("text", event -> statusLabel.setToolTipText(
                statusLabel.getText() == null || statusLabel.getText().isBlank() ? null : statusLabel.getText()));
        info.add(nameLabel);
        info.add(Box.createVerticalStrut(10));
        JPanel badges = clear(new JPanel());
        badges.setLayout(new BoxLayout(badges, BoxLayout.X_AXIS));
        badges.setAlignmentX(LEFT_ALIGNMENT);
        for (String value : new String[]{installation.loaderDisplayLabel(), "Minecraft " + installation.minecraftVersion()}) {
            if (badges.getComponentCount() > 0) badges.add(Box.createHorizontalStrut(8));
            badges.add(LauncherStyle.chip(value));
        }
        info.add(badges);
        info.add(Box.createVerticalStrut(8));
        if (preferences.flag("instance.playtime", true)) {
            JLabel playtime = new JLabel(installation.formattedPlaytime());
            playtime.setFont(Glass.body(false, 13));
            playtime.setForeground(Glass.c(Glass.SUB));
            playtime.setAlignmentX(LEFT_ALIGNMENT);
            info.add(playtime);
            info.add(Box.createVerticalStrut(4));
        }
        info.add(this.statusLabel);
        JPanel middle = clear(new JPanel(new GridBagLayout()));
        GridBagConstraints fill = new GridBagConstraints();
        fill.fill = GridBagConstraints.HORIZONTAL;
        fill.weightx = 1;
        fill.anchor = GridBagConstraints.WEST;
        middle.add(info, fill);
        header.add((Component) middle, "Center");
        JPanel actions = clear(new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 0)));
        launchActions = actions;
        this.playButton = button("Play", Glyph.PLAY, true, this::handlePlay, 46);
        JButton moreMenu = button("More", Glyph.CHEVRON, false, () -> {}, 46);
        moreMenu.setHorizontalTextPosition(SwingConstants.LEADING);
        moreMenu.addActionListener(event -> showMoreMenu(moreMenu));
        actions.add(this.playButton);
        this.stopButton = button("Stop", Glyph.STOP, false, this::stopLaunch, 46);
        actions.add(this.stopButton);
        refreshLaunchButtons();
        JButton settings = button("Settings", Glyph.GEAR, false, this::showInstanceSettings, 46);
        actions.add(settings);
        actions.add(moreMenu);
        JPanel east = clear(new JPanel(new BorderLayout()));
        east.add(actions, BorderLayout.NORTH);
        header.add((Component) east, "East");
        // Narrow windows: Settings and More become icon buttons so the name and chips keep their room.
        header.addComponentListener(new java.awt.event.ComponentAdapter() {
            private Boolean compact;
            @Override public void componentResized(java.awt.event.ComponentEvent event) {
                boolean now = header.getWidth() < 820;
                if (compact != null && compact == now) return;
                compact = now;
                iconOnly(settings, now ? "" : "Settings", Glyph.GEAR, "Settings");
                iconOnly(moreMenu, now ? "" : "More", now ? Glyph.DOTS : Glyph.CHEVRON, "More");
                header.revalidate();
            }
        });

        JPanel titleBar = clear(new JPanel(new BorderLayout(12, 0)));
        backToLibrary = LauncherStyle.button("", false, () -> {});
        backToLibrary.setIcon(new Glyph(Glyph.BACK, 18, Glass.INK));
        backToLibrary.setBorder(BorderFactory.createEmptyBorder());
        backToLibrary.setPreferredSize(new Dimension(40, 40));
        backToLibrary.setToolTipText("Back to instances");
        backToLibrary.getAccessibleContext().setAccessibleName("Back to instances");
        JPanel left = clear(new JPanel());
        left.setLayout(new BoxLayout(left, BoxLayout.X_AXIS));
        left.add(backToLibrary);
        left.add(Box.createHorizontalStrut(12));
        JLabel crumb = new JLabel("Instances");
        crumb.setFont(Glass.head(false, 22));
        crumb.setForeground(Glass.c(Glass.INK));
        JLabel slash = new JLabel("/");
        slash.setFont(Glass.head(false, 22));
        slash.setForeground(Glass.c(Glass.MUTED));
        left.add(crumb);
        left.add(Box.createHorizontalStrut(10));
        left.add(slash);
        JLabel heading = new JLabel(installation.name());
        heading.putClientProperty("html.disable", true);
        heading.setFont(Glass.head(false, 22));
        heading.setForeground(Glass.c(Glass.INK));
        heading.setMinimumSize(new Dimension(20, 40));
        titleBar.add(left, BorderLayout.WEST);
        titleBar.add(heading, BorderLayout.CENTER);
        titleBar.setBorder(BorderFactory.createEmptyBorder(0, 0, 16, 0));
        return new JComponent[]{titleBar, header};
    }

    public void setBackAction(Runnable action) {
        for (var listener : backToLibrary.getActionListeners()) backToLibrary.removeActionListener(listener);
        backToLibrary.addActionListener(event -> action.run());
    }

    public void setPrimaryAction(java.util.function.BooleanSupplier isPrimary, Runnable toggle) {
        JButton star = LauncherStyle.button("", false, toggle);
        star.setBorder(BorderFactory.createEmptyBorder(5, 12, 5, 12));
        Runnable update = () -> {
            boolean primary = isPrimary.getAsBoolean();
            star.setText(primary ? "★ Primary" : "☆ Set primary");
            star.setFont(Glass.body(true, 12));
            star.setToolTipText(primary ? "Remove this instance from Launchpad" : "Use this instance for Launchpad");
        };
        star.addActionListener(event -> SwingUtilities.invokeLater(update));
        update.run();
        star.setAlignmentX(LEFT_ALIGNMENT);
        instanceInfo.add(Box.createVerticalStrut(8));
        instanceInfo.add(star);
    }

    public void triggerPlay() {
        this.handlePlay();
    }

    private java.util.function.Consumer<String> backgroundFailure;

    /**
     * Starts the game while this page is NOT on screen (Play from Home), so the launcher stays where it is.
     * Returns false when nothing started (e.g. no Microsoft account): the caller then opens the page to explain.
     * A launch that fails later calls {@code onFailure} with the message.
     */
    public boolean playInBackground(java.awt.Frame window, java.util.function.Consumer<String> onFailure) {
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
        if (!playText.equals(playButton.getText())) playButton.setText(playText);
        playButton.setEnabled(launch == null);
        stopButton.setVisible(launch != null);
        stopButton.setEnabled(launch != null && !launch.session().isStopping());
        if (launch == null) launchUiTimer.stop();
        if (launch != null) {
            showingLaunchStatus = true;
            String message = launch.session().isStopping() ? "Stopping…" : launch.status();
            if (!message.equals(statusLabel.getText())) statusLabel.setText(message);
        } else if (showingLaunchStatus) {
            showingLaunchStatus = false;
            statusLabel.setText("Session ended.");
        }
    }

    private void stopLaunch() {
        ActiveLaunch launch = ACTIVE_LAUNCHES.get(installation.id());
        if (launch != null) {
            launch.session().stop();
            refreshLaunchButtons();
        }
    }

    private void handlePlay() {
        if (ACTIVE_LAUNCHES.containsKey(installation.id())) {
            refreshLaunchButtons();
            return;
        }
        MicrosoftAccount account = activeAccountSupplier.get();
        if (!LauncherVariant.offline() && (account == null || account.isOffline())) {
            statusLabel.setText("Sign in with a Microsoft account that owns Minecraft: Java Edition before playing.");
            return;
        }
        LaunchSession session = new LaunchSession();
        ACTIVE_LAUNCHES.put(installation.id(), new ActiveLaunch(session, "Preparing to launch…"));
        LAUNCH_STARTED.put(installation.id(), System.currentTimeMillis());
        refreshLaunchButtons();
        GameLauncher launcher = new GameLauncher(krovexHome);
        new Thread(() -> launcher.launch(installation, account, session, event ->
                SwingUtilities.invokeLater(() -> updateLaunch(session, event))),
                "krovex-launch-" + installation.id()).start();
    }

    private void updateLaunch(LaunchSession session, GameLauncher.LaunchEvent event) {
        String id = installation.id();
        switch (event) {
            case GameLauncher.Status status -> ACTIVE_LAUNCHES.put(id, new ActiveLaunch(session, status.message()));
            case GameLauncher.Progress progress -> ACTIVE_LAUNCHES.put(id, new ActiveLaunch(session,
                    progress.phase() + ": " + progress.completed() + "/" + progress.total()));
            case GameLauncher.Started started -> {
                ACTIVE_LAUNCHES.put(id, new ActiveLaunch(session, "Running…"));
                installationStore.touch(installation);
                if (preferences.flag("behavior.minimize", true) && launcherWindow != null) {
                    launcherWindow.setExtendedState(launcherWindow.getExtendedState() | java.awt.Frame.ICONIFIED);
                }
            }
            case GameLauncher.Failed failure -> {
                ACTIVE_LAUNCHES.remove(id);
                showingLaunchStatus = false;
                statusLabel.setText(failure.readableMessage());
                if (backgroundFailure != null && !isShowing()) backgroundFailure.accept(failure.readableMessage());
            }
            case GameLauncher.Stopped stopped -> {
                ACTIVE_LAUNCHES.remove(id);
                showingLaunchStatus = false;
                statusLabel.setText(session.isStopping() ? "Session stopped."
                        : "Closed (exit code " + stopped.exitCode() + ").");
                installationStore.recordPlaytime(installation, stopped.secondsPlayed());
                Long began = LAUNCH_STARTED.remove(id);
                if (began != null && !session.isStopping()) checkForCrash(installation.gameDirectory(), began);
                if (preferences.flag("behavior.refocus", false) && launcherWindow != null) {
                    launcherWindow.setExtendedState(launcherWindow.getExtendedState() & ~java.awt.Frame.ICONIFIED);
                    launcherWindow.toFront();
                }
                onInstanceChanged.run();
            }
        }
        refreshLaunchButtons();
    }

    private void showMoreMenu(Component anchor) {
        JPopupMenu menu = new JPopupMenu();
        JMenuItem settings = new JMenuItem("Settings");
        settings.addActionListener(e -> this.showInstanceSettings());
        menu.add(settings);
        JMenuItem export = new JMenuItem("Export modpack");
        export.addActionListener(e -> this.showExportDialog());
        menu.add(export);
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

    private void showInstanceSettings() {
        if (instanceSettings != null) return;
        String previous = explore != null && explore.isVisible() ? "explore" : "instance";
        JTextField name = field(installation.name(), 24, null, false, 42);
        JLabel nameLabel = fieldLabel("Instance name");
        nameLabel.setLabelFor(name);
        JPanel nameRow = clear(new JPanel(new BorderLayout(0, 8)));
        nameRow.add(nameLabel, BorderLayout.NORTH);
        nameRow.add(name, BorderLayout.CENTER);

        JPanel colors = clear(new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0)));
        ButtonGroup group = new ButtonGroup();
        String current = installation.logoId() == null ? InstanceLogo.BUILTIN_LOGO_IDS[0] : installation.logoId();
        for (String logoId : InstanceLogo.BUILTIN_LOGO_IDS) {
            JToggleButton color = new JToggleButton(new com.krovex.launcher.ui.KrovexArt(logoId, 36, 9)) {
                @Override protected void paintComponent(Graphics graphics) {
                    super.paintComponent(graphics);
                    Graphics2D g = Glass.aa(graphics);
                    int w = getWidth(), h = getHeight();
                    if (isSelected()) {
                        // selected swatch: accent ring with a soft glow
                        Glass.shadow(g, 3, 3, w - 6, h - 6, 12, 0, 8, 0xB3C4B5FD);
                        g.setColor(Glass.c(0xFFC4B5FD));
                        g.setStroke(new BasicStroke(2f));
                        g.draw(new RoundRectangle2D.Float(2, 2, w - 4, h - 4, 26, 26));
                    } else if (getModel().isRollover()) {
                        g.setColor(Glass.c(0x59FFFFFF));
                        g.draw(new RoundRectangle2D.Float(2.5f, 2.5f, w - 5, h - 5, 24, 24));
                    }
                    if (isFocusOwner()) {
                        g.setColor(Glass.c(0xCCFFFFFF));
                        g.setStroke(new BasicStroke(1f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND, 1f, new float[]{2f, 2f}, 0));
                        g.draw(new RoundRectangle2D.Float(.5f, .5f, w - 1, h - 1, 28, 28));
                    }
                    g.dispose();
                }
            };
            color.setContentAreaFilled(false);
            color.setFocusPainted(false);
            color.setOpaque(false);
            color.setRolloverEnabled(true);
            color.setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
            color.setBorder(BorderFactory.createEmptyBorder(5, 5, 5, 5));
            color.addChangeListener(event -> color.repaint());
            color.setActionCommand(logoId);
            color.setToolTipText(logoId);
            color.getAccessibleContext().setAccessibleName(logoId + " instance color");
            group.add(color);
            color.setSelected(logoId.equals(current));
            colors.add(color);
        }
        JPanel colorRow = clear(new JPanel(new BorderLayout(0, 8)));
        colorRow.add(fieldLabel("Instance color"), BorderLayout.NORTH);
        colorRow.add(colors, BorderLayout.CENTER);

        instanceSettings = clear(new JPanel(new BorderLayout()));
        JPanel card = glassPanel(new BorderLayout(), 26, false, false);
        card.setBorder(BorderFactory.createEmptyBorder(22, 24, 22, 24));
        JPanel form = clear(new JPanel());
        form.setLayout(new BoxLayout(form, BoxLayout.Y_AXIS));
        JLabel title = LauncherStyle.heading("Instance settings", 22);
        title.setForeground(Glass.c(Glass.INK));
        title.setAlignmentX(LEFT_ALIGNMENT);
        form.add(title);
        JLabel subtitle = new JLabel("Rename this instance or pick its colour.");
        subtitle.setFont(Glass.body(false, 13));
        subtitle.setForeground(Glass.c(Glass.SUB));
        subtitle.setAlignmentX(LEFT_ALIGNMENT);
        form.add(Box.createVerticalStrut(6));
        form.add(subtitle);
        for (JPanel row : new JPanel[]{nameRow, colorRow}) {
            row.setAlignmentX(LEFT_ALIGNMENT);
            row.setMaximumSize(new Dimension(row == nameRow ? 520 : Integer.MAX_VALUE, row.getPreferredSize().height));
            form.add(Box.createVerticalStrut(18));
            form.add(row);
        }
        Runnable close = () -> {
            workspace.remove(instanceSettings);
            instanceSettings = null;
            screens.show(workspace, previous);
            workspace.revalidate();
            workspace.repaint();
        };
        JPanel controls = clear(new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 0)));
        controls.setAlignmentX(LEFT_ALIGNMENT);
        controls.add(button("Cancel", null, false, close, 44));
        controls.add(button("Save changes", null, true, () -> {
            String updated = name.getText().strip();
            if (!updated.isEmpty()) installation.setName(updated);
            if (group.getSelection() != null) installation.setLogoId(group.getSelection().getActionCommand());
            installationStore.save();
            this.nameLabel.setText(installation.name());
            instanceLogo.setIcon(new com.krovex.launcher.ui.KrovexArt(installation, 96, 18));
            close.run();
            onInstanceChanged.run();
        }, 44));
        form.add(Box.createVerticalStrut(22));
        form.add(controls);
        card.add(form, BorderLayout.CENTER);
        instanceSettings.add(card, BorderLayout.NORTH);
        workspace.add(instanceSettings, "settings");
        screens.show(workspace, "settings");
        name.requestFocusInWindow();
    }

    private void showExportDialog() {
        Frame owner = (Frame)SwingUtilities.getWindowAncestor(this);
        new ExportInstanceDialog(owner, this.theme, this.installation, this.themeStore).setVisible(true);
    }

    private void confirmAndDelete() {
        showCentredConfirm("Delete " + installation.name() + "?",
                "Are you sure you'd like to delete this instance? Its worlds, mods and settings will be deleted permanently. This can't be undone.",
                null, "Yes, delete", () -> {
            if (ACTIVE_LAUNCHES.containsKey(installation.id())) {
                statusLabel.setText("Stop Minecraft before deleting this instance.");
                return;
            }
            try {
                installationStore.deleteWithFiles(installation);
                onDeleted.accept(installation);
            } catch (Exception error) {
                statusLabel.setText("Could not delete instance files: " + error.getMessage());
            }
        });
    }

    /**
     * A popup in the middle of the window over a dimmed launcher: title, message, Cancel and a red confirm button.
     * Esc or clicking outside cancels; Cancel has the focus, so Enter never deletes by accident.
     */
    private void showCentredConfirm(String title, String message, String tip, String confirmLabel, Runnable onYes) {
        showCentredConfirm(title, message, tip, confirmLabel, true, onYes);
    }

    /** {@code danger} false: the confirm button is a normal primary button (nothing is deleted for good). */
    private void showCentredConfirm(String title, String message, String tip, String confirmLabel, boolean danger,
                                    Runnable onYes) {
        JRootPane root = SwingUtilities.getRootPane(this);
        if (root == null) return;
        Component previous = root.getGlassPane();
        boolean wasVisible = previous.isVisible();
        Component focus = KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner();
        JPanel overlay = new JPanel(new GridBagLayout()) {
            @Override protected void paintComponent(Graphics graphics) {
                graphics.setColor(Glass.c(0xA60A021E));
                graphics.fillRect(0, 0, getWidth(), getHeight());
            }
        };
        overlay.setOpaque(false);
        Runnable close = () -> {
            overlay.setVisible(false);
            root.setGlassPane(previous);
            previous.setVisible(wasVisible);
            if (focus != null) focus.requestFocusInWindow();
        };
        JPanel card = glassPanel(new BorderLayout(0, 18), 26, true, false);
        card.setBorder(BorderFactory.createEmptyBorder(24, 26, 22, 26));
        card.setPreferredSize(new Dimension(480, tip == null ? 230 : 256));
        JPanel text = clear(new JPanel());
        text.setLayout(new BoxLayout(text, BoxLayout.Y_AXIS));
        JLabel heading = new JLabel(title);
        heading.putClientProperty("html.disable", true);
        heading.setFont(Glass.head(false, 20));
        heading.setForeground(Glass.c(Glass.INK));
        heading.setAlignmentX(LEFT_ALIGNMENT);
        heading.setToolTipText(title);
        text.add(heading);
        text.add(Box.createVerticalStrut(10));
        JTextArea body = new JTextArea(message);
        body.setLineWrap(true);
        body.setWrapStyleWord(true);
        body.setEditable(false);
        body.setFocusable(false);
        body.setOpaque(false);
        body.setBorder(null);
        body.setFont(Glass.body(false, 14));
        body.setForeground(Glass.c(Glass.SUB));
        body.setAlignmentX(LEFT_ALIGNMENT);
        text.add(body);
        if (tip != null) {                                         // small hint under the message
            JLabel hint = new JLabel(tip);
            hint.putClientProperty("html.disable", true);
            hint.setFont(Glass.body(false, 12));
            hint.setForeground(Glass.c(Glass.MUTED));
            hint.setAlignmentX(LEFT_ALIGNMENT);
            hint.setToolTipText(tip);
            text.add(Box.createVerticalStrut(10));
            text.add(hint);
        }
        card.add(text, BorderLayout.CENTER);
        JPanel actions = clear(new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 0)));
        JButton cancel = button("Cancel", null, false, close, 42);
        JButton confirm = button(confirmLabel, danger ? Glyph.TRASH : Glyph.DOWNLOAD, !danger, () -> {
            close.run();
            onYes.run();
        }, 42);
        if (danger) {
            confirm.setIcon(new Glyph(Glyph.TRASH, 16, 0xFFFF9BB0));
            confirm.setForeground(Glass.c(Glass.DANGER));
        }
        actions.add(cancel);
        actions.add(confirm);
        card.add(actions, BorderLayout.SOUTH);
        overlay.add(card);
        overlay.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override public void mouseClicked(java.awt.event.MouseEvent e) {
                if (!card.getBounds().contains(e.getPoint())) close.run();
            }
        });
        overlay.registerKeyboardAction(event -> close.run(), KeyStroke.getKeyStroke("ESCAPE"), WHEN_IN_FOCUSED_WINDOW);
        overlay.setFocusCycleRoot(true);
        root.setGlassPane(overlay);
        overlay.setVisible(true);
        cancel.requestFocusInWindow();
    }

    /** After the game closes: if it left a new crash report, bring the launcher back and explain it right away. */
    private void checkForCrash(java.nio.file.Path gameDir, long began) {
        Thread.ofVirtual().start(() -> {
            com.krovex.launcher.launch.CrashReader.Crash crash = com.krovex.launcher.launch.CrashReader.find(gameDir, began);
            if (crash == null) return;
            com.krovex.launcher.launch.CrashReader.markShown(gameDir, crash.file());
            SwingUtilities.invokeLater(() -> showCrashPopup(crash));
        });
    }

    private void showCrashPopup(com.krovex.launcher.launch.CrashReader.Crash crash) {
        java.awt.Frame frame = launcherWindow;
        if (frame == null && SwingUtilities.getWindowAncestor(this) instanceof java.awt.Frame f) frame = f;
        if (!(frame instanceof javax.swing.JFrame window) || !window.isDisplayable()) return;
        if (!window.isVisible()) return;                         // the launcher is closing: nothing to show on
        window.setExtendedState(window.getExtendedState() & ~java.awt.Frame.ICONIFIED);
        window.toFront();
        JRootPane root = window.getRootPane();
        Component previous = root.getGlassPane();
        boolean wasVisible = previous.isVisible();
        JPanel overlay = new JPanel(new GridBagLayout()) {
            @Override protected void paintComponent(Graphics graphics) {
                graphics.setColor(Glass.c(0xA60A021E));
                graphics.fillRect(0, 0, getWidth(), getHeight());
            }
        };
        overlay.setOpaque(false);
        Runnable close = () -> {
            overlay.setVisible(false);
            root.setGlassPane(previous);
            previous.setVisible(wasVisible);
        };
        JPanel card = glassPanel(new BorderLayout(0, 16), 26, true, false);
        card.setBorder(BorderFactory.createEmptyBorder(24, 26, 22, 26));
        card.setPreferredSize(new Dimension(560, 330));
        JPanel text = clear(new JPanel());
        text.setLayout(new BoxLayout(text, BoxLayout.Y_AXIS));
        JLabel heading = new JLabel(installation.name() + " crashed");
        heading.putClientProperty("html.disable", true);
        heading.setFont(Glass.head(false, 20));
        heading.setForeground(Glass.c(Glass.INK));
        heading.setAlignmentX(LEFT_ALIGNMENT);
        text.add(heading);
        text.add(Box.createVerticalStrut(6));
        JLabel kicker = new JLabel("Likely cause");
        kicker.setFont(Glass.body(true, 12));
        kicker.setForeground(Glass.c(Glass.MUTED));
        kicker.setAlignmentX(LEFT_ALIGNMENT);
        text.add(Box.createVerticalStrut(8));
        text.add(kicker);
        text.add(Box.createVerticalStrut(4));
        text.add(wrapped(crash.cause(), Glass.body(false, 15), Glass.INK));
        if (!crash.error().isBlank()) {
            text.add(Box.createVerticalStrut(12));
            text.add(wrapped(crash.error(), Glass.body(false, 12), Glass.SUB));
        }
        text.add(Box.createVerticalStrut(8));
        text.add(wrapped("Report: " + gameDirRelative(crash.file()), Glass.body(false, 12), Glass.MUTED));
        card.add(text, BorderLayout.CENTER);
        JPanel actions = clear(new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 0)));
        JButton copy = button("Copy report", null, true, () -> {
            java.awt.Toolkit.getDefaultToolkit().getSystemClipboard()
                    .setContents(new java.awt.datatransfer.StringSelection(crash.report()), null);
        }, 42);
        JButton folder = button("Open folder", Glyph.FOLDER, false, () -> {
            try {
                new ProcessBuilder("explorer.exe", "/select," + crash.file().toAbsolutePath()).start();
            } catch (java.io.IOException ignored) { }
        }, 42);
        JButton discord = button("Discord", null, false, () -> {
            try { java.awt.Desktop.getDesktop().browse(java.net.URI.create("https://discord.gg/HZk2wXyQRu")); }
            catch (Exception ignored) { }
        }, 42);
        JButton ok = button("Close", null, false, close, 42);
        actions.add(copy);
        actions.add(folder);
        actions.add(discord);
        actions.add(ok);
        card.add(actions, BorderLayout.SOUTH);
        overlay.add(card);
        overlay.addMouseListener(new java.awt.event.MouseAdapter() { });   // swallow clicks behind the card
        overlay.registerKeyboardAction(event -> close.run(), KeyStroke.getKeyStroke("ESCAPE"), WHEN_IN_FOCUSED_WINDOW);
        overlay.setFocusCycleRoot(true);
        root.setGlassPane(overlay);
        overlay.setVisible(true);
        ok.requestFocusInWindow();
    }

    private String gameDirRelative(java.nio.file.Path file) {
        try { return installation.gameDirectory().relativize(file).toString(); }
        catch (RuntimeException error) { return file.getFileName().toString(); }
    }

    private static JTextArea wrapped(String value, java.awt.Font font, int argb) {
        JTextArea area = new JTextArea(value);
        area.setLineWrap(true);
        area.setWrapStyleWord(true);
        area.setEditable(false);
        area.setFocusable(false);
        area.setOpaque(false);
        area.setBorder(null);
        area.setFont(font);
        area.setForeground(Glass.c(argb));
        area.setAlignmentX(LEFT_ALIGNMENT);
        return area;
    }

    private void showDeletePrompt(String message, JTextField input, Runnable delete) {
        deletePrompt.removeAll();
        JPanel row = glassPanel(new BorderLayout(12, 10), 20, true, false);
        row.setBorder(BorderFactory.createEmptyBorder(12, 16, 12, 12));
        JLabel label = new JLabel(message);
        label.putClientProperty("html.disable", true);
        label.setFont(Glass.body(true, 14));
        label.setForeground(Glass.c(Glass.INK));
        label.setMinimumSize(new Dimension(40, 20));
        label.setToolTipText(message);
        if (input != null) label.setLabelFor(input);
        row.add(label, input == null ? BorderLayout.CENTER : BorderLayout.NORTH);
        if (input != null) row.add(input, BorderLayout.CENTER);
        JPanel actions = clear(new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0)));
        actions.add(button("Cancel", null, false, () -> deletePrompt.setVisible(false), 40));
        JButton confirm = button("Delete", Glyph.TRASH, false, () -> {
            deletePrompt.setVisible(false);
            delete.run();
        }, 40);
        confirm.setIcon(new Glyph(Glyph.TRASH, 16, 0xFFFF9BB0));
        actions.add(confirm);
        row.add(actions, BorderLayout.EAST);
        deletePrompt.add(row);
        deletePrompt.setVisible(true);
        revalidate();
        repaint();
    }

    private JPanel contentArea() {
        JPanel area = clear(new JPanel(new BorderLayout(0, 12)));
        JPanel toolbar = clear(new JPanel());
        toolbar.setLayout(new BoxLayout(toolbar, BoxLayout.Y_AXIS));
        JPanel tabs = clear(new JPanel());
        tabs.setLayout(new BoxLayout(tabs, BoxLayout.X_AXIS));
        ButtonGroup tabGroup = new ButtonGroup();
        tabs.add(this.filterTab("All", null, tabGroup, true));
        tabs.add(Box.createHorizontalStrut(8));
        tabs.add(this.filterTab("Mods", InstalledContentScanner.Category.MOD, tabGroup, false));
        tabs.add(Box.createHorizontalStrut(8));
        tabs.add(this.filterTab("Texture Packs", InstalledContentScanner.Category.TEXTURE_PACK, tabGroup, false));
        tabs.add(Box.createHorizontalStrut(8));
        tabs.add(this.filterTab("Shaders", InstalledContentScanner.Category.SHADER, tabGroup, false));
        tabs.add(Box.createHorizontalStrut(8));
        tabs.add(this.filterTab("Other", InstalledContentScanner.Category.OTHER, tabGroup, false));

        this.searchField = field("", 18, "Search installed content…", true, 44);
        this.searchField.putClientProperty("JTextField.placeholderText", "Search installed content…");
        this.searchField.getDocument().addDocumentListener(new SimpleDocListener(this::filterContent));
        JPanel searchRow = clear(new JPanel(new BorderLayout(10, 0)));
        searchField.getAccessibleContext().setAccessibleName("Search content");
        searchField.setToolTipText("Search content");
        searchField.setMinimumSize(new Dimension(120, 44));
        searchRow.add(this.searchField, BorderLayout.CENTER);
        JPanel actions = clear(new JPanel());
        actions.setLayout(new BoxLayout(actions, BoxLayout.X_AXIS));
        actions.add(button("Add files", Glyph.PLUS, true, this::chooseFiles, 44));
        actions.add(Box.createHorizontalStrut(10));
        actions.add(button("Explore", Glyph.GLOBE, false, this::browseMods, 44));
        actions.add(Box.createHorizontalStrut(10));
        actions.add(button("Refresh", Glyph.REFRESH, false, () -> {
            ContentIcons.refreshLocal(installation.gameDirectory());
            refreshTable();
        }, 44));
        actions.add(Box.createHorizontalStrut(10));
        checkUpdatesButton = button("Check for updates", Glyph.DOWNLOAD, false, () -> checkForUpdates(true), 44);
        checkUpdatesButton.setToolTipText("Ask Modrinth if newer versions of your mods and packs exist");
        actions.add(checkUpdatesButton);
        // "Update all (N)" sits at the right end of the filter row and only shows when something can be updated
        updateAllButton = button("Update all", Glyph.DOWNLOAD, true, this::updateAll, 34);
        updateAllButton.setFont(Glass.body(true, 12));
        pad(updateAllButton, 14);
        updateAllButton.setVisible(false);
        // "Undo last update" only shows while the last update run of this instance can still be put back
        undoUpdateButton = button("Undo last update", Glyph.REFRESH, false, this::undoLastUpdate, 34);
        undoUpdateButton.setFont(Glass.body(true, 12));
        pad(undoUpdateButton, 14);
        undoUpdateButton.setVisible(false);
        tabs.add(Box.createHorizontalGlue());
        tabs.add(Box.createHorizontalStrut(8));
        tabs.add(undoUpdateButton);
        tabs.add(Box.createHorizontalStrut(8));
        tabs.add(updateAllButton);
        // narrow windows: the check button becomes an icon so the search field keeps its room
        area.addComponentListener(new java.awt.event.ComponentAdapter() {
            @Override public void componentResized(java.awt.event.ComponentEvent event) {
                boolean now = area.getWidth() < 900;
                if (now == compactToolbar) return;
                compactToolbar = now;
                refreshUpdateControls();
            }
        });
        searchRow.add(actions, BorderLayout.EAST);
        searchRow.setAlignmentX(LEFT_ALIGNMENT);
        tabs.setAlignmentX(LEFT_ALIGNMENT);
        modpackSection = modpackSection();
        modpackSection.setAlignmentX(LEFT_ALIGNMENT);
        modpackSection.setVisible(false);
        toolbar.add(modpackSection);
        toolbar.add(searchRow);
        toolbar.add(Box.createVerticalStrut(12));
        toolbar.add(tabs);
        area.add((Component)toolbar, "North");
        this.tableModel = new ContentTableModel();
        JTable table = new JTable(this.tableModel) {
            @Override protected void processMouseEvent(java.awt.event.MouseEvent event) {
                if (event.getID() == java.awt.event.MouseEvent.MOUSE_PRESSED) {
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
                // glass rows: a hairline above every row and a soft highlight under the hovered one
                Graphics2D g = Glass.aa(graphics);
                Rectangle clip = graphics.getClipBounds();
                if (clip == null) clip = new Rectangle(0, 0, getWidth(), getHeight());
                int first = rowAtPoint(clip.getLocation());
                int last = rowAtPoint(new java.awt.Point(clip.x, clip.y + clip.height));
                if (first < 0) first = 0;
                if (last < 0) last = getRowCount() - 1;
                Object hovered = getClientProperty("content.hoverRow");
                for (int row = first; row <= last; row++) {
                    Rectangle cell = getCellRect(row, 0, true);
                    if (hovered instanceof Integer h && h == row) {
                        g.setColor(Glass.c(0x14FFFFFF));
                        g.fill(new RoundRectangle2D.Float(4, cell.y + 3, getWidth() - 8, cell.height - 5, 28, 28));
                    }
                    g.setColor(Glass.c(0x17FFFFFF));
                    g.fill(new Rectangle(0, cell.y, getWidth(), 1));
                }
                g.dispose();
                super.paintComponent(graphics);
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

            @Override public Component prepareRenderer(javax.swing.table.TableCellRenderer renderer, int row, int column) {
                Component rendered = super.prepareRenderer(renderer, row, column);
                if (rendered instanceof javax.swing.JComponent cell && !(renderer instanceof ContentAction)
                        && !(renderer instanceof ModUpdates.UpdateAction)) {
                    boolean keyboardLead = isFocusOwner()
                            && getClientProperty("content.keyboardFocus") == Boolean.TRUE
                            && row == getSelectionModel().getLeadSelectionIndex()
                            && column == getColumnModel().getSelectionModel().getLeadSelectionIndex();
                    cell.setOpaque(false);
                    cell.setBackground(getBackground());
                    cell.setForeground(convertColumnIndexToModel(column) == 2 ? Glass.c(Glass.SUB) : getForeground());
                    cell.setBorder(keyboardLead
                            ? BorderFactory.createCompoundBorder(
                                    BorderFactory.createMatteBorder(0, 0, 2, 0, LauncherStyle.ACCENT),
                                    BorderFactory.createEmptyBorder(0, column == 0 ? 8 : 2, 0, 5))
                            : BorderFactory.createEmptyBorder(0, column == 0 ? 8 : 2, 0, 5));
                }
                return rendered;
            }

            @Override public String getToolTipText(java.awt.event.MouseEvent event) {
                int column = columnAtPoint(event.getPoint());
                int row = rowAtPoint(event.getPoint());
                if (row >= 0 && column >= 0) {
                    int modelColumn = convertColumnIndexToModel(column);
                    if (modelColumn == 5) {
                        ModUpdates.Update update = updateFor(tableModel.entries.get(convertRowIndexToModel(row)));
                        if (update == null) return null;
                        return update.currentVersion().isBlank() ? update.label()
                                : update.currentVersion() + " \u2192 " + update.newVersion();
                    }
                    if (modelColumn == 4) return "Delete content";
                    if (modelColumn == 3) return tableModel.entries.get(convertRowIndexToModel(row)).enabled()
                            ? "Disable content" : "Enable content";
                }
                return super.getToolTipText(event);
            }
        };
        table.setUI(new javax.swing.plaf.basic.BasicTableUI());
        table.setOpaque(false);
        table.setForeground(Glass.c(Glass.INK));
        table.addFocusListener(new java.awt.event.FocusAdapter() {
            @Override public void focusGained(java.awt.event.FocusEvent event) {
                var cause = event.getCause();
                if (cause == java.awt.event.FocusEvent.Cause.TRAVERSAL_FORWARD
                        || cause == java.awt.event.FocusEvent.Cause.TRAVERSAL_BACKWARD) {
                    table.putClientProperty("content.keyboardFocus", true);
                }
            }
        });
        java.awt.event.MouseAdapter hover = new java.awt.event.MouseAdapter() {
            private void set(Integer row) {
                if (!Objects.equals(row, table.getClientProperty("content.hoverRow"))) {
                    table.putClientProperty("content.hoverRow", row);
                    table.repaint();
                }
            }
            @Override public void mouseMoved(java.awt.event.MouseEvent event) {
                int row = table.rowAtPoint(event.getPoint());
                set(row < 0 ? null : row);
            }
            @Override public void mouseExited(java.awt.event.MouseEvent event) { set(null); }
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
        table.setSelectionBackground(table.getBackground());
        table.setSelectionForeground(table.getForeground());
        table.getTableHeader().setReorderingAllowed(false);
        for (int col = 3; col <= 4; col++) {
            boolean trash = col == 4;
            var control = new ContentAction(trash, trash ? this::deleteContent : this::toggleContent);
            var column = table.getColumnModel().getColumn(col);
            column.setCellRenderer(control);
            column.setCellEditor(control);
            int width = trash ? 64 : 82;
            column.setMinWidth(width);
            column.setPreferredWidth(width);
            column.setMaxWidth(width);
        }
        // column 5: "Update to <version>" on rows Modrinth has a newer file for; the column is hidden until there is one
        var updateControl = new ModUpdates.UpdateAction(
                row -> row >= 0 && row < tableModel.entries.size() ? updateFor(tableModel.entries.get(row)) : null,
                update -> updateState.applying.contains(update.file()), this::updateRow);
        table.getColumnModel().getColumn(5).setCellRenderer(updateControl);
        table.getColumnModel().getColumn(5).setCellEditor(updateControl);
        tableModel.updatable = entry -> {
            ModUpdates.Update update = updateFor(entry);
            return update != null && !updateState.applying.contains(update.file());
        };
        table.setFillsViewportHeight(true);
        table.setRowHeight(54);
        table.setFont(Glass.body(false, 14));
        table.getColumnModel().getColumn(0).setCellRenderer(new javax.swing.table.TableCellRenderer() {
            private final JPanel cell = new JPanel(new BorderLayout(10, 0));
            private final JLabel icon = new JLabel();
            private final JLabel title = new JLabel();
            private final JLabel filename = new JLabel();
            {
                cell.setOpaque(false);
                JPanel labels = new JPanel(new java.awt.GridLayout(2, 1));
                labels.setOpaque(false);
                labels.setBorder(BorderFactory.createEmptyBorder(7, 0, 7, 0));
                title.putClientProperty("html.disable", true);
                filename.putClientProperty("html.disable", true);
                title.setFont(Glass.body(true, 14));
                filename.setFont(Glass.body(false, 11.5f));
                filename.setForeground(Glass.c(Glass.SUB));
                labels.add(title);
                labels.add(filename);
                cell.add(icon, BorderLayout.WEST);
                cell.add(labels, BorderLayout.CENTER);
            }

            @Override public Component getTableCellRendererComponent(JTable source, Object value, boolean selected,
                                                                      boolean focused, int row, int column) {
                var entry = tableModel.entries.get(source.convertRowIndexToModel(row));
                Icon found = ContentIcons.local(contentPaths.get(entry), source);
                icon.setIcon(ContentIcons.missing(found) ? new LetterTile(displayNames.get(entry.fileName()), 34, 10)
                        : ContentIcons.loading(found) ? new LetterTile(null, 34, 10) : new RoundIcon(found, 34, 10));
                title.setForeground(source.getForeground());
                title.setText(displayNames.get(entry.fileName()));
                ModUpdates.Update update = updateFor(entry);
                filename.setForeground(Glass.c(update == null ? Glass.SUB : Glass.ACCENT_PALE));
                filename.setText(update == null ? entry.fileName()
                        : entry.fileName() + "  \u2192  " + update.newVersion() + " available");
                return cell;
            }
        });
        table.getColumnModel().getColumn(1).setCellRenderer(new ChipCell());
        table.setShowGrid(false);
        table.setIntercellSpacing(new Dimension(0, 0));
        table.getTableHeader().setFont(Glass.body(true, 12));
        table.getTableHeader().setPreferredSize(new Dimension(1, 38));
        table.getTableHeader().setOpaque(false);
        table.getTableHeader().setDefaultRenderer(new HeaderCell());
        table.setAutoCreateRowSorter(true);
        table.getColumnModel().getColumn(0).setMinWidth(160);
        table.getColumnModel().getColumn(0).setPreferredWidth(300);
        table.getColumnModel().getColumn(1).setPreferredWidth(130);
        table.getColumnModel().getColumn(2).setPreferredWidth(90);
        sizeUpdateColumn();
        table.setTransferHandler(new TransferHandler() {
            @Override
            public boolean canImport(TransferSupport support) {
                return support.isDrop() && support.isDataFlavorSupported(DataFlavor.javaFileListFlavor);
            }

            @Override
            public boolean importData(TransferSupport support) {
                if (!canImport(support)) return false;
                try {
                    Object payload = support.getTransferable().getTransferData(DataFlavor.javaFileListFlavor);
                    if (payload instanceof List<?> files && files.stream().allMatch(File.class::isInstance)) {
                        return addFiles(files.stream().map(File.class::cast).toList());
                    }
                } catch (java.awt.datatransfer.UnsupportedFlavorException | IOException error) {
                    JOptionPane.showMessageDialog(InstancePage.this, error.getMessage());
                }
                return false;
            }
        });
        JScrollPane scroll = new JScrollPane(table);
        scroll.getViewport().addChangeListener(event -> hoverOnScroll.run());
        scroll.setColumnHeaderView(table.getTableHeader());
        scroll.getColumnHeader().setOpaque(false);
        scroll.setOpaque(false);
        scroll.getViewport().setOpaque(false);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.setViewportBorder(null);
        JPanel tableInset = glassPanel(new BorderLayout(), 22, false, false);
        tableInset.setBorder(BorderFactory.createEmptyBorder(2, 6, 8, 6));
        tableInset.add(scroll);
        contentBody.add(tableInset, "table");
        contentBody.add(emptyContent(table.getTransferHandler()), "empty");
        area.add(contentBody, BorderLayout.CENTER);
        JPanel footer = contentDropFooter = new JPanel(new GridBagLayout()) {
            @Override protected void paintComponent(Graphics graphics) {
                // the design's dashed drop strip
                Graphics2D g = Glass.aa(graphics);
                g.setColor(Glass.c(0x59FFFFFF));
                g.setStroke(new BasicStroke(1.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND, 1f, new float[]{6f, 5f}, 0));
                g.draw(new RoundRectangle2D.Float(.75f, .75f, getWidth() - 1.5f, getHeight() - 1.5f, 32, 32));
                g.dispose();
            }
        };
        footer.setOpaque(false);
        footer.setPreferredSize(new Dimension(10, 44));
        footer.setTransferHandler(table.getTransferHandler());
        JLabel dropLabel = new JLabel("Drop files to add more content");
        dropLabel.setIcon(new Glyph(Glyph.UPLOAD, 16, Glass.SUB));
        dropLabel.setIconTextGap(10);
        dropLabel.setTransferHandler(table.getTransferHandler());
        dropLabel.setFont(Glass.body(true, 13));
        dropLabel.setForeground(Glass.c(Glass.SUB));
        footer.add(dropLabel);
        area.add(footer, BorderLayout.SOUTH);
        this.refreshTable();
        return area;
    }

    private JPanel emptyContent(TransferHandler dropHandler) {
        JPanel outer = emptyState(Glyph.BOX, "No content added yet", "Drop mods, resource packs, or shaders here", true,
                wide(button("Choose files", Glyph.PLUS, true, this::chooseFiles, 50), 220));
        outer.setTransferHandler(dropHandler);
        for (Component child : outer.getComponents()) {
            if (child instanceof JComponent box) box.setTransferHandler(dropHandler);
        }
        return outer;
    }

    private void browseMods() {
        if (explore == null) {
            explore = new ExplorePanel(installation, this::refreshTable, () -> screens.show(workspace, "instance"));
            workspace.add(explore, "explore");
        } else {
            explore.refreshInstalled();
        }
        screens.show(workspace, "explore");
    }

    private void chooseFiles() {
        statusLabel.setText("Drag files from File Explorer onto the content area.");
        ExplorerFiles.open(statusLabel::setText);
    }

    private boolean addFiles(List<File> files) {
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
                errors.append(file.getName()).append(" — ").append(error.getMessage()).append('\n');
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
            Files.move(source, target);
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
            try {
                if (!Desktop.isDesktopSupported() || !Desktop.getDesktop().isSupported(Desktop.Action.MOVE_TO_TRASH)
                        || !Desktop.getDesktop().moveToTrash(file.toFile())) {
                    statusLabel.setText("Windows could not move this item to the Recycle Bin.");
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
        showCentredConfirm("Delete " + entry.fileName() + "?",
                "Are you sure you'd like to delete this? It will be moved to the Recycle Bin, so you can still get it back from there.",
                "Tip: Shift-click the delete button to delete without this popup.",
                "Yes, delete", delete);
    }

    private JToggleButton filterTab(String label, InstalledContentScanner.Category category, ButtonGroup group, boolean selected) {
        JToggleButton tab = new JToggleButton(label) {
            // Swing measures the text for the size with slightly different maths than when it draws it (Windows scale
            // 125 %), so a chip exactly as wide as its text came out a pixel short and was cut to "Mo..." / "Shade...".
            @Override public Dimension getPreferredSize() {
                return new Dimension(getFontMetrics(getFont()).stringWidth(getText()) + 34, 34);
            }
            @Override public Dimension getMinimumSize() { return getPreferredSize(); }
            @Override public Dimension getMaximumSize() { return getPreferredSize(); }

            @Override protected void paintComponent(Graphics graphics) {
                // the design's .fl filter chips: dark glass, the selected one in the accent gradient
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
                if (getModel().isRollover()) Glass.hover(g, 0, 0, w, h, 12, 1f);
                if (isFocusOwner()) {
                    g.setColor(Glass.c(0xCCC4B5FD));
                    g.draw(new RoundRectangle2D.Float(1.5f, 1.5f, w - 3, h - 3, 21, 21));
                }
                ExplorePanel.centred(g, getText(), getFont(), Glass.c(isSelected() ? Glass.INK : Glass.TEXT), w, h);
                g.dispose();
            }
        };
        tab.setContentAreaFilled(false);
        tab.setOpaque(false);
        tab.setRolloverEnabled(true);
        tab.setFont(Glass.body(true, 12));
        tab.setBorder(BorderFactory.createEmptyBorder());
        tab.setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
        tab.setSelected(selected);
        tab.setFocusPainted(false);
        tab.addChangeListener(e -> tab.repaint());
        tab.addActionListener(e -> {
            this.activeFilter = category;
            filterContent();
        });
        group.add(tab);
        return tab;
    }

    // ------------------------------------------------------------------ imported modpack (Content tab)

    /** The "Modpack content" card and the "Additional content" heading; hidden unless the instance came from a pack. */
    private JPanel modpackSection() {
        JPanel section = clear(new JPanel());
        section.setLayout(new BoxLayout(section, BoxLayout.Y_AXIS));
        JPanel card = glassPanel(new BorderLayout(0, 0), 20, true, false);
        JPanel top = clear(new JPanel(new BorderLayout(16, 0)));
        top.setBorder(BorderFactory.createEmptyBorder(16, 18, 16, 16));
        JLabel tile = new JLabel(new Glyph(Glyph.BOX, 30, Glass.SUB)) {
            @Override protected void paintComponent(Graphics graphics) {
                Graphics2D g = Glass.aa(graphics);
                g.setColor(Glass.c(0xB31A0B3D));
                g.fill(new RoundRectangle2D.Float(0, 0, getWidth(), getHeight(), 18, 18));
                g.setColor(Glass.c(0x40FFFFFF));
                g.draw(new RoundRectangle2D.Float(.5f, .5f, getWidth() - 1, getHeight() - 1, 17, 17));
                g.dispose();
                super.paintComponent(graphics);
            }
        };
        tile.setHorizontalAlignment(SwingConstants.CENTER);
        tile.setPreferredSize(new Dimension(58, 58));
        top.add(tile, BorderLayout.WEST);
        JPanel words = clear(new JPanel(new java.awt.GridLayout(2, 1, 0, 4)));
        JLabel title = new JLabel("Modpack content");
        title.setFont(Glass.body(true, 18));
        title.setForeground(Glass.c(Glass.INK));
        modpackCounts = new JLabel(" ");
        modpackCounts.putClientProperty("html.disable", true);
        modpackCounts.setFont(Glass.body(false, 14));
        modpackCounts.setForeground(Glass.c(Glass.SUB));
        words.add(title);
        words.add(modpackCounts);
        JPanel wordsHolder = clear(new JPanel(new GridBagLayout()));
        GridBagConstraints fill = new GridBagConstraints();
        fill.weightx = 1;
        fill.fill = GridBagConstraints.HORIZONTAL;
        wordsHolder.add(words, fill);
        top.add(wordsHolder, BorderLayout.CENTER);
        JPanel buttons = clear(new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0)));
        viewModpackButton = button("View content", Glyph.SEARCH, false, () -> {
            viewingModpack = !viewingModpack;
            refreshModpackSection();
            filterContent();
        }, 42);
        buttons.add(viewModpackButton);
        JButton manage = button("", Glyph.GEAR, false, () -> { }, 42);
        manage.setToolTipText("Modpack options");
        manage.getAccessibleContext().setAccessibleName("Modpack options");
        manage.addActionListener(event -> {
            JPopupMenu menu = new JPopupMenu();
            JMenuItem unlink = new JMenuItem("Unlink modpack");
            unlink.addActionListener(e -> unlinkModpack());
            menu.add(unlink);
            menu.show(manage, 0, manage.getHeight() + 6);
        });
        buttons.add(manage);
        JPanel buttonsHolder = clear(new JPanel(new GridBagLayout()));
        buttonsHolder.add(buttons);
        top.add(buttonsHolder, BorderLayout.EAST);
        card.add(top, BorderLayout.CENTER);
        JPanel provided = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0)) {
            @Override protected void paintComponent(Graphics graphics) {
                graphics.setColor(Glass.c(0x26FFFFFF));
                graphics.fillRect(0, 0, getWidth(), 1);          // the hairline between the two halves of the card
            }
        };
        provided.setOpaque(false);
        provided.setBorder(BorderFactory.createEmptyBorder(12, 10, 12, 16));
        JLabel lock = new JLabel("Provided by", new LockIcon(14, Glass.MUTED), SwingConstants.LEFT);
        lock.setIconTextGap(8);
        lock.setFont(Glass.body(true, 14));
        lock.setForeground(Glass.c(Glass.MUTED));
        modpackProvidedBy = new JLabel(" ", new Glyph(Glyph.BOX, 16, Glass.SUB), SwingConstants.LEFT);
        modpackProvidedBy.putClientProperty("html.disable", true);
        modpackProvidedBy.setIconTextGap(6);
        modpackProvidedBy.setFont(Glass.body(true, 14));
        modpackProvidedBy.setForeground(Glass.c(Glass.SUB));
        provided.add(lock);
        provided.add(modpackProvidedBy);
        card.add(provided, BorderLayout.SOUTH);
        card.setAlignmentX(LEFT_ALIGNMENT);
        section.add(card);
        section.add(Box.createVerticalStrut(18));
        contentHeading = new JLabel("Additional content");
        contentHeading.setFont(Glass.body(true, 18));
        contentHeading.setForeground(Glass.c(Glass.INK));
        contentHeading.setAlignmentX(LEFT_ALIGNMENT);
        section.add(contentHeading);
        section.add(Box.createVerticalStrut(12));
        return section;
    }

    private boolean inModpack(InstalledContentScanner.ContentEntry entry) {
        return modpack != null && modpack.has(contentPaths.get(entry));
    }

    /** Counts, pack name and button text of the card, from what is in the instance right now. */
    private void refreshModpackSection() {
        if (modpackSection == null) return;
        modpackSection.setVisible(modpack != null);
        if (modpack == null) {
            viewingModpack = false;
            return;
        }
        int mods = 0, packs = 0, shaders = 0, extra = 0;
        for (var entry : scannedContent) {
            if (!inModpack(entry)) { extra++; continue; }
            switch (entry.category()) {
                case MOD -> mods++;
                case TEXTURE_PACK -> packs++;
                case SHADER -> shaders++;
                case OTHER -> { }
            }
        }
        StringBuilder counts = new StringBuilder(mods + (mods == 1 ? " mod" : " mods"));
        if (packs > 0) counts.append("  \u2022  ").append(packs).append(packs == 1 ? " resource pack" : " resource packs");
        if (shaders > 0) counts.append("  \u2022  ").append(shaders).append(shaders == 1 ? " shader" : " shaders");
        modpackCounts.setText(counts.toString());
        modpackProvidedBy.setText(modpack.name());
        modpackProvidedBy.setToolTipText(modpack.name());
        viewModpackButton.setText(viewingModpack ? "Back to additional" : "View content");
        viewModpackButton.setIcon(new Glyph(viewingModpack ? Glyph.BACK : Glyph.SEARCH, 16, Glass.INK));
        contentHeading.setText(viewingModpack ? "Modpack content" : "Additional content  (" + extra + ")");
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
        if (modpack == null) return;
        showCentredConfirm("Unlink \"" + modpack.name() + "\"?",
                "The files stay in the instance. They are just shown as one normal list again, without the Modpack content card.",
                "You can link it again with More > Link a modpack file.", "Unlink", false, () -> {
                    ModpackRecord.unlink(installation.gameDirectory());
                    viewingModpack = false;
                    refreshTable();
                });
    }

    /** A small padlock, for "Provided by". */
    private static final class LockIcon implements Icon {
        private final int size, argb;
        LockIcon(int size, int argb) { this.size = size; this.argb = argb; }
        @Override public int getIconWidth() { return size; }
        @Override public int getIconHeight() { return size; }
        @Override public void paintIcon(Component component, Graphics graphics, int x, int y) {
            Graphics2D g = Glass.aa(graphics);
            g.translate(x, y);
            g.scale(size / 24.0, size / 24.0);
            g.setColor(Glass.c(argb));
            g.setStroke(new BasicStroke(2.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.draw(new RoundRectangle2D.Float(4, 10.5f, 16, 11, 4, 4));
            g.draw(new java.awt.geom.Arc2D.Float(7.5f, 3, 9, 13, 0, 180, java.awt.geom.Arc2D.OPEN));
            g.dispose();
        }
    }

    private void refreshTable() {
        List<InstalledContentScanner.ContentEntry> all = new java.util.ArrayList<>(scanner.scan(installation));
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
        refreshModpackSection();
        filterContent();
        refreshUpdateControls();
    }

    // ------------------------------------------------------------------ mod update checker (Modrinth)

    private ModUpdates.Update updateFor(InstalledContentScanner.ContentEntry entry) {
        Path path = contentPaths.get(entry);
        return path == null ? null : updateState.updates.get(path);
    }

    /** The update column is 0 px wide until at least one row has an update. */
    private void sizeUpdateColumn() {
        if (contentTable == null || contentTable.getColumnModel().getColumnCount() < 6) return;
        var column = contentTable.getColumnModel().getColumn(5);
        int width = updateState.updates.isEmpty() ? 0 : ModUpdates.UpdateAction.WIDTH;
        if (column.getMaxWidth() == width && column.getMinWidth() == width) return;
        column.setMinWidth(0);
        column.setMaxWidth(width);
        column.setPreferredWidth(width);
        column.setMinWidth(width);
        contentTable.revalidate();
    }

    /** Button texts and the update column, from the shared state. */
    private void refreshUpdateControls() {
        if (checkUpdatesButton == null || updateAllButton == null) return;
        boolean checking = updateState.checking, working = updateState.working;
        String text = checking ? "Checking\u2026" : "Check for updates";
        iconOnly(checkUpdatesButton, compactToolbar ? "" : text, Glyph.DOWNLOAD, text);
        if (!compactToolbar) checkUpdatesButton.setToolTipText("Ask Modrinth if newer versions of your mods and packs exist");
        checkUpdatesButton.setEnabled(!checking && !working);
        int count = updateState.updates.size();
        updateAllButton.setText(working ? "Updating\u2026" : "Update all (" + count + ")");
        updateAllButton.setVisible(count > 0);
        updateAllButton.setEnabled(!working && !checking);
        if (undoUpdateButton != null) {
            if (!updateState.undoLoaded) {                    // once per launcher start: a small folder listing
                updateState.undo = ModUpdates.lastUndo(installation.gameDirectory());
                updateState.undoLoaded = true;
            }
            ModUpdates.UndoInfo undo = updateState.undo;
            undoUpdateButton.setVisible(undo != null);
            undoUpdateButton.setEnabled(!working && !checking);
            if (undo != null) {
                undoUpdateButton.setToolTipText("Put back the " + (undo.files() == 1 ? "file" : undo.files() + " files")
                        + " from before the update of " + undoTime(undo.time()));
            }
        }
        sizeUpdateColumn();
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
        if (!isDisplayable() || pageTabs == null || pageTabs.getSelectedIndex() != 0) return;
        if (!preferences.flag("updates.modrinth.auto", true)) return;
        if (updateState.checking || updateState.working) return;
        if (System.currentTimeMillis() - ModUpdates.lastCheck(krovexHome, installation.id()) < ModUpdates.AUTO_INTERVAL_MS) return;
        checkForUpdates(false);
    }

    /** Hashes the instance's files and asks Modrinth, off the event thread. {@code manual}: always say what was found. */
    private void checkForUpdates(boolean manual) {
        ModUpdates.State state = updateState;
        if (state.checking || state.working) return;
        refreshTable();
        List<ModUpdates.Candidate> candidates = new java.util.ArrayList<>();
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
        List<ModUpdates.Update> group = new java.util.ArrayList<>(List.of(update));
        for (ModUpdates.Update other : updateState.updates.values()) {
            if (other != update && update.requires().contains(other.projectId())) group.add(other);
        }
        int needy = needingMods(group);
        if (needy == 0) {
            runUpdates(group);
            return;
        }
        // nothing is added to an instance without saying so first
        showCentredConfirm("Update and add needed mods?",
                update.newFileName() + " needs a mod this instance may not have. If it is missing, it is downloaded "
                        + "from Modrinth and added too, with anything it needs.",
                "Undo last update removes it again and puts the old file back.", "Update", false, () -> runUpdates(group));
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
        List<ModUpdates.Update> all = new java.util.ArrayList<>(updateState.updates.values());
        if (all.isEmpty() || updateState.working) return;
        all.sort(java.util.Comparator.comparing(update -> update.file().getFileName().toString(), String.CASE_INSENSITIVE_ORDER));
        int needy = needingMods(all);
        String adds = needy == 0 ? "None of them needs a mod you do not have."
                : (needy == 1 ? "1 of them needs" : needy + " of them need") + " mods this instance may not have: missing ones are added too.";
        showCentredConfirm(all.size() == 1 ? "Update 1 file?" : "Update " + all.size() + " files?",
                "The newest versions for Minecraft " + installation.minecraftVersion() + " are downloaded from Modrinth and checked. "
                        + adds + " If the game stops working afterwards, Undo last update puts everything back.",
                "The old files also go to the Recycle Bin. Nothing else is touched.", "Update all", false, () -> runUpdates(all));
    }

    private static String undoTime(long time) {
        return java.time.format.DateTimeFormatter.ofPattern("MMM d, HH:mm", Locale.ENGLISH)
                .format(java.time.Instant.ofEpochMilli(time).atZone(java.time.ZoneId.systemDefault()));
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
        showCentredConfirm("Undo the last update?",
                count + " from the update of " + undoTime(undo.time())
                        + (undo.files() == 1 ? " goes back to the version it had before. The newer file is moved to the Recycle Bin."
                        : " go back to the version they had before. The newer files are moved to the Recycle Bin."),
                "Use this when the game stopped working after an update.", "Undo update", false, () -> {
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
                        state.undo = ModUpdates.lastUndo(game);
                        state.updates.clear();                 // the files changed: the old check no longer fits
                        state.working = false;
                        state.message = message;
                        state.announce = true;
                        SwingUtilities.invokeLater(() -> {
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
            List<String> failures = new java.util.ArrayList<>();
            List<String> addedMods = new java.util.ArrayList<>();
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
        var filtered = scanner.filter(shown, activeFilter, searchField.getText());
        if (!tableModel.entries.equals(filtered)) tableModel.setEntries(filtered);
        contentLayout.show(contentBody, scannedContent.isEmpty() ? "empty" : "table");
        if (contentDropFooter != null) contentDropFooter.setVisible(!scannedContent.isEmpty());
    }

    // ------------------------------------------------------------------ look helpers (purple glass)

    private static final String EMPTY_CARD = "krovex.emptyCard";

    private static <T extends JComponent> T clear(T component) {
        component.setOpaque(false);
        return component;
    }

    /** A glass panel: light (.glass) or dark; {@code dashed} adds the drop-zone outline inside it. */
    private static JPanel glassPanel(LayoutManager layout, int radius, boolean dark, boolean dashed) {
        JPanel panel = new JPanel(layout) {
            @Override protected void paintComponent(Graphics graphics) {
                Graphics2D g = Glass.aa(graphics);
                int w = getWidth(), h = getHeight();
                float r = Math.min(radius, h / 2f);
                Glass.glass(g, 0, 0, w, h, r, dark, false);
                if (dashed) {
                    g.setColor(Glass.c(0x40FFFFFF));
                    g.setStroke(new BasicStroke(1.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND, 1f, new float[]{6f, 5f}, 0));
                    float inset = 10, ir = Math.max(4, r - inset);
                    g.draw(new RoundRectangle2D.Float(inset, inset, w - inset * 2, h - inset * 2, ir * 2, ir * 2));
                }
                g.dispose();
            }
        };
        panel.setOpaque(false);
        return panel;
    }

    /** A glass or primary button with an optional glyph, {@code height} px tall. */
    private static JButton button(String text, String glyph, boolean primary, Runnable action, int height) {
        JButton button = LauncherStyle.button(text, primary, action);
        button.setFont(Glass.body(true, 14));
        if (glyph != null) {
            button.setIcon(new Glyph(glyph, 16, Glass.INK));
            button.setIconTextGap(8);
        }
        button.putClientProperty("krovex.height", height);
        pad(button, text.isEmpty() ? 14 : 18);
        return button;
    }

    private static void pad(JButton button, int side) {
        int height = button.getClientProperty("krovex.height") instanceof Integer h ? h : 44;
        int line = Math.max(button.getFontMetrics(button.getFont()).getHeight(), button.getIcon() == null ? 0 : 16);
        int top = Math.max(2, (height - line) / 2);
        button.setBorder(BorderFactory.createEmptyBorder(top, side, Math.max(2, height - line - top), side));
    }

    /** Switches a header button between text + glyph and glyph only (narrow windows). */
    private static void iconOnly(JButton button, String text, String glyph, String name) {
        button.setText(text);
        button.setIcon(new Glyph(glyph, 16, Glass.INK));
        button.setToolTipText(text.isEmpty() ? name : null);
        button.getAccessibleContext().setAccessibleName(name);
        pad(button, text.isEmpty() ? 15 : 18);
    }

    /** Pads a button sideways so it is at least {@code width} wide (the design's fixed-width buttons). */
    private static JButton wide(JButton button, int width) {
        int now = button.getPreferredSize().width;
        if (now < width) {
            Insets in = button.getInsets();
            int extra = (width - now) / 2;
            button.setBorder(BorderFactory.createEmptyBorder(in.top, in.left + extra, in.bottom, in.right + width - now - extra));
        }
        return button;
    }

    private static JLabel fieldLabel(String text) {
        JLabel label = new JLabel(text);
        label.setFont(Glass.body(true, 13));
        label.setForeground(Glass.c(Glass.SUB));
        return label;
    }

    /** A text field with the design's .inp face (dark glass, accent border when focused), optional search glyph. */
    private static JTextField field(String text, int columns, String placeholder, boolean search, int height) {
        JTextField field = new JTextField(text, columns) {
            @Override protected void paintComponent(Graphics graphics) {
                Graphics2D g = Glass.aa(graphics);
                Glass.input(g, 0, 0, getWidth(), getHeight(), 12, isFocusOwner());
                if (search) new Glyph(Glyph.SEARCH, 16, Glass.MUTED).paintIcon(this, g, 14, (getHeight() - 16) / 2);
                g.dispose();
                super.paintComponent(graphics);
                if (placeholder != null && getText().isEmpty()) {
                    Graphics2D t = Glass.aa(graphics);
                    t.setFont(getFont());
                    t.setColor(Glass.c(Glass.MUTED));
                    Insets in = getInsets();
                    FontMetrics fm = t.getFontMetrics();
                    t.clipRect(in.left, 0, Math.max(0, getWidth() - in.left - in.right), getHeight());
                    t.drawString(placeholder, in.left, (getHeight() - fm.getHeight()) / 2 + fm.getAscent());
                    t.dispose();
                }
            }
        };
        field.setOpaque(false);
        field.setFont(Glass.body(false, 13.5f));
        field.setForeground(Glass.c(Glass.TEXT));
        field.setCaretColor(Glass.c(Glass.INK));
        field.setSelectionColor(Glass.c(0xFF6D28D9));
        field.setSelectedTextColor(Glass.c(Glass.INK));
        int line = field.getFontMetrics(field.getFont()).getHeight();
        int top = Math.max(2, (height - line) / 2);
        field.setBorder(BorderFactory.createEmptyBorder(top, search ? 40 : 12, Math.max(2, height - line - top), 12));
        field.addFocusListener(new java.awt.event.FocusAdapter() {
            @Override public void focusGained(java.awt.event.FocusEvent e) { field.repaint(); }
            @Override public void focusLost(java.awt.event.FocusEvent e) { field.repaint(); }
        });
        return field;
    }

    /** The design's empty-state card: glowing icon tile, heading, text and the real buttons, centred in a glass card. */
    private static JPanel emptyState(String glyph, String title, String body, boolean dashed, JComponent... actions) {
        JPanel card = glassPanel(new GridBagLayout(), 26, false, dashed);
        card.putClientProperty(EMPTY_CARD, Boolean.TRUE);
        JPanel box = clear(new JPanel());
        box.setLayout(new BoxLayout(box, BoxLayout.Y_AXIS));
        JComponent tile = new JComponent() {
            @Override protected void paintComponent(Graphics graphics) {
                Graphics2D g = Glass.aa(graphics);
                float x = 20, y = 14, s = 84;
                Glass.shadow(g, x, y, s, s, 26, 0, 34, 0x8CA78BFA);
                RoundRectangle2D shape = new RoundRectangle2D.Float(x, y, s, s, 52, 52);
                g.setPaint(new GradientPaint(x, y, Glass.c(0x80A78BFA), x + s, y + s, Glass.c(0x4D7C3AED)));
                g.fill(shape);
                g.setColor(Glass.c(0x59FFFFFF));
                g.draw(new RoundRectangle2D.Float(x + .5f, y + .5f, s - 1, s - 1, 51, 51));
                new Glyph(glyph, 38, Glass.INK).paintIcon(this, g, (int) (x + (s - 38) / 2), (int) (y + (s - 38) / 2));
                g.dispose();
            }
        };
        Dimension tileSize = new Dimension(124, 112);
        tile.setPreferredSize(tileSize);
        tile.setMaximumSize(tileSize);
        tile.setAlignmentX(CENTER_ALIGNMENT);
        box.add(tile);
        WrapText heading = new WrapText(title, Glass.head(false, 22), Glass.c(Glass.INK), 560);
        WrapText text = new WrapText(body, Glass.body(false, 13), Glass.c(Glass.SUB), 420);
        box.add(heading);
        box.add(Box.createVerticalStrut(10));
        box.add(text);
        JPanel buttons = clear(new JPanel(new FlowLayout(FlowLayout.CENTER, 10, 0)));
        buttons.setAlignmentX(CENTER_ALIGNMENT);
        for (JComponent action : actions) buttons.add(action);
        buttons.setMaximumSize(buttons.getPreferredSize());
        box.add(Box.createVerticalStrut(18));
        box.add(buttons);
        GridBagConstraints at = new GridBagConstraints();
        at.insets = new Insets(20, 24, 24, 24);
        card.add(box, at);
        card.addComponentListener(new java.awt.event.ComponentAdapter() {
            @Override public void componentResized(java.awt.event.ComponentEvent event) {
                heading.invalidate();
                text.invalidate();
                card.revalidate();
            }
        });
        return card;
    }

    /** Centred text that wraps to the width of its empty-state card (at most {@code max} px). */
    private static final class WrapText extends JComponent {
        private final String text;

        @Override public javax.accessibility.AccessibleContext getAccessibleContext() {
            if (accessibleContext == null) accessibleContext = new AccessibleJComponent() {
                @Override public javax.accessibility.AccessibleRole getAccessibleRole() { return javax.accessibility.AccessibleRole.LABEL; }
            };
            return accessibleContext;
        }
        private final int max;

        WrapText(String text, Font font, Color colour, int max) {
            this.text = text;
            this.max = max;
            setFont(font);
            setForeground(colour);
            setAlignmentX(CENTER_ALIGNMENT);
            getAccessibleContext().setAccessibleName(text);
        }

        private int lineWidth() {
            Container card = getParent();
            while (card != null && !(card instanceof JComponent c && c.getClientProperty(EMPTY_CARD) != null)) card = card.getParent();
            int available = card == null || card.getWidth() <= 0 ? max : card.getWidth() - 72;
            return Math.max(80, Math.min(max, available));
        }

        private List<String> lines(int width) {
            FontMetrics fm = getFontMetrics(getFont());
            List<String> out = new java.util.ArrayList<>();
            StringBuilder line = new StringBuilder();
            for (String word : text.split(" ")) {
                String next = line.isEmpty() ? word : line + " " + word;
                if (fm.stringWidth(next) <= width) {
                    line.setLength(0);
                    line.append(next);
                    continue;
                }
                if (!line.isEmpty()) out.add(line.toString());
                line.setLength(0);
                // a single word wider than the line is split by characters
                String rest = word;
                while (fm.stringWidth(rest) > width && rest.length() > 1) {
                    int cut = rest.length() - 1;
                    while (cut > 1 && fm.stringWidth(rest.substring(0, cut)) > width) cut--;
                    out.add(rest.substring(0, cut));
                    rest = rest.substring(cut);
                }
                line.append(rest);
            }
            if (!line.isEmpty()) out.add(line.toString());
            return out;
        }

        @Override public Dimension getPreferredSize() {
            int width = lineWidth();
            FontMetrics fm = getFontMetrics(getFont());
            return new Dimension(width, Math.max(1, lines(width).size()) * fm.getHeight());
        }
        @Override public Dimension getMaximumSize() { return getPreferredSize(); }
        @Override public Dimension getMinimumSize() { return getPreferredSize(); }

        @Override protected void paintComponent(Graphics graphics) {
            Graphics2D g = Glass.aa(graphics);
            g.setFont(getFont());
            g.setColor(getForeground());
            FontMetrics fm = g.getFontMetrics();
            int y = fm.getAscent();
            for (String line : lines(getWidth())) {
                g.drawString(line, (getWidth() - fm.stringWidth(line)) / 2, y);
                y += fm.getHeight();
            }
            g.dispose();
        }
    }

    /** The instance art in the header: 96 px, cover-cropped, rounded, with a light inner edge. */
    private static final class ArtTile extends JLabel {
        private static final int SIZE = 96;
        private Icon cachedFor;
        private BufferedImage cached;

        ArtTile(Icon icon) {
            super(icon);
            setPreferredSize(new Dimension(SIZE, SIZE));
            setMinimumSize(new Dimension(SIZE, SIZE));
        }

        @Override protected void paintComponent(Graphics graphics) {
            Icon icon = getIcon();
            Graphics2D g = Glass.aa(graphics);
            RoundRectangle2D shape = new RoundRectangle2D.Float(0, 0, SIZE, SIZE, 36, 36);
            if (icon != null && icon.getIconWidth() > 0 && icon.getIconHeight() > 0) {
                if (cachedFor != icon || cached == null) {
                    cached = new BufferedImage(icon.getIconWidth(), icon.getIconHeight(), BufferedImage.TYPE_INT_ARGB);
                    Graphics2D paint = cached.createGraphics();
                    icon.paintIcon(this, paint, 0, 0);
                    paint.dispose();
                    cachedFor = icon;
                }
                double scale = Math.max((double) SIZE / cached.getWidth(), (double) SIZE / cached.getHeight());
                int w = (int) Math.round(cached.getWidth() * scale), h = (int) Math.round(cached.getHeight() * scale);
                Graphics2D clip = (Graphics2D) g.create();
                clip.clip(shape);
                clip.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
                clip.drawImage(cached, (SIZE - w) / 2, (SIZE - h) / 2, w, h, null);
                clip.dispose();
            }
            g.setColor(Glass.c(0x40FFFFFF));
            g.draw(new RoundRectangle2D.Float(.5f, .5f, SIZE - 1, SIZE - 1, 35, 35));
            g.dispose();
        }
    }

    /** Runs while the content list scrolls: moves the row highlight to the row now under the mouse. */
    private Runnable hoverOnScroll = () -> { };

    /**
     * The icon of a file that has none of its own: a soft tile with the name's first letter (the colour comes from the
     * name, so it stays the same). With no name (the real icon is still loading) it is an empty tile.
     */
    private static final class LetterTile implements Icon {
        private static final int[] TINTS = {0xFF7C3AED, 0xFFC026D3, 0xFF4338CA, 0xFF2563EB, 0xFF0D9488, 0xFFDB2777};
        private final String letter;
        private final int tint;
        private final int size;
        private final int radius;

        LetterTile(String name, int size, int radius) {
            String first = name == null ? "" : name.codePoints().filter(Character::isLetterOrDigit).limit(1)
                    .collect(StringBuilder::new, StringBuilder::appendCodePoint, StringBuilder::append).toString();
            this.letter = first.toUpperCase(Locale.ROOT);
            this.tint = TINTS[Math.floorMod(name == null ? 0 : name.toLowerCase(Locale.ROOT).hashCode(), TINTS.length)];
            this.size = size;
            this.radius = radius;
        }

        @Override public int getIconWidth() { return size; }
        @Override public int getIconHeight() { return size; }

        @Override public void paintIcon(Component component, Graphics graphics, int x, int y) {
            Graphics2D g = Glass.aa(graphics);
            g.translate(x, y);
            RoundRectangle2D shape = new RoundRectangle2D.Float(0, 0, size, size, radius * 2, radius * 2);
            if (letter.isEmpty()) {
                g.setColor(Glass.c(0x14FFFFFF));
                g.fill(shape);
            } else {
                int rgb = tint & 0xFFFFFF;
                g.setPaint(new GradientPaint(0, 0, Glass.c(0x73000000 | rgb), size, size, Glass.c(0x33000000 | rgb)));
                g.fill(shape);
                g.setFont(Glass.body(true, 15));
                FontMetrics metrics = g.getFontMetrics();
                g.setColor(Glass.c(Glass.INK));
                g.drawString(letter, (size - metrics.stringWidth(letter)) / 2f,
                        (size - metrics.getHeight()) / 2f + metrics.getAscent());
            }
            g.setColor(Glass.c(0x33FFFFFF));
            g.draw(new RoundRectangle2D.Float(.5f, .5f, size - 1, size - 1, radius * 2 - 1, radius * 2 - 1));
            g.dispose();
        }
    }

    /** A content icon shown at {@code size} px with rounded corners and a light edge (the design's row icons). */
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
            Graphics2D g = Glass.aa(graphics);
            g.translate(x, y);
            RoundRectangle2D shape = new RoundRectangle2D.Float(0, 0, size, size, radius * 2, radius * 2);
            if (inner != null && inner.getIconWidth() > 0) {
                Graphics2D clip = (Graphics2D) g.create();
                clip.clip(shape);
                clip.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                double scale = (double) size / Math.max(inner.getIconWidth(), inner.getIconHeight());
                clip.scale(scale, scale);
                inner.paintIcon(component, clip, 0, 0);
                clip.dispose();
            }
            g.setColor(Glass.c(0x4DFFFFFF));
            g.draw(new RoundRectangle2D.Float(.5f, .5f, size - 1, size - 1, radius * 2 - 1, radius * 2 - 1));
            g.dispose();
        }
    }

    /** Type column: the value in a small chip (.chip). */
    private static final class ChipCell extends JLabel implements TableCellRenderer {
        ChipCell() {
            setFont(Glass.body(true, 11));
            setOpaque(false);
        }

        @Override public Component getTableCellRendererComponent(JTable table, Object value, boolean selected,
                                                                 boolean focused, int row, int column) {
            setText(value == null ? "" : value.toString());
            return this;
        }

        @Override protected void paintComponent(Graphics graphics) {
            String value = getText();
            if (value == null || value.isEmpty()) return;
            Graphics2D g = Glass.aa(graphics);
            g.setFont(getFont());
            FontMetrics fm = g.getFontMetrics();
            Insets in = getInsets();
            int available = Math.max(0, getWidth() - in.left - in.right);
            String shown = value;
            while (shown.length() > 1 && fm.stringWidth(shown) + 18 > available) shown = shown.substring(0, shown.length() - 1);
            if (!shown.equals(value)) shown = shown.length() > 1 ? shown.substring(0, shown.length() - 1) + "…" : shown;
            int w = Math.min(available, fm.stringWidth(shown) + 18), h = 22;
            int x = in.left, y = (getHeight() - h) / 2;
            Glass.chip(g, x, y, w, h);
            g.setColor(Glass.c(Glass.INK));
            g.drawString(shown, x + 9, y + (h - fm.getHeight()) / 2 + fm.getAscent());
            g.dispose();
        }
    }

    /** Column headers: small bold capitals in the muted colour, with a chevron on the sorted column. */
    private static final class HeaderCell extends JLabel implements TableCellRenderer {
        HeaderCell() {
            setOpaque(false);
            setForeground(Glass.c(Glass.MUTED));
            setHorizontalTextPosition(SwingConstants.LEADING);
            setIconTextGap(6);
        }

        @Override public Component getTableCellRendererComponent(JTable table, Object value, boolean selected,
                                                                 boolean focused, int row, int column) {
            int model = table.convertColumnIndexToModel(column);
            setText(value == null ? "" : value.toString().toUpperCase(Locale.ROOT));
            setFont(Glass.body(true, 12).deriveFont(java.util.Map.of(java.awt.font.TextAttribute.TRACKING, .06f)));
            setHorizontalAlignment(model >= 3 ? SwingConstants.CENTER : SwingConstants.LEFT);
            setBorder(BorderFactory.createEmptyBorder(0, model == 0 ? 52 : model >= 3 ? 0 : 2, 0, 0));
            Icon sort = null;
            RowSorter<?> sorter = table.getRowSorter();
            if (sorter != null && !sorter.getSortKeys().isEmpty()) {
                RowSorter.SortKey key = sorter.getSortKeys().get(0);
                if (key.getColumn() == model && key.getSortOrder() != SortOrder.UNSORTED) {
                    sort = new Glyph(key.getSortOrder() == SortOrder.ASCENDING ? Glyph.UP : Glyph.CHEVRON, 11, Glass.MUTED);
                }
            }
            setIcon(sort);
            return this;
        }
    }

    /** Small line glyphs drawn in a 24-unit box (the design's icons), in a theme colour. */
    private static final class Glyph implements Icon {
        static final String PLAY = "play", STOP = "stop", GEAR = "gear", CHEVRON = "chevron", UP = "up", DOTS = "dots",
                BACK = "back", PLUS = "plus", REFRESH = "refresh", SEARCH = "search", FOLDER = "folder", WORLD = "world",
                LOG = "log", SHARE = "share", UPLOAD = "upload", CAMERA = "camera", BOX = "box", GLOBE = "globe",
                TRASH = "trash", DOWNLOAD = "download";
        private final String kind;
        private final int size;
        private final int argb;

        Glyph(String kind, int size, int argb) {
            this.kind = kind;
            this.size = size;
            this.argb = argb;
        }

        @Override public int getIconWidth() { return size; }
        @Override public int getIconHeight() { return size; }

        @Override public void paintIcon(Component component, Graphics graphics, int x, int y) {
            Graphics2D g = Glass.aa(graphics);
            g.translate(x, y);
            g.scale(size / 24.0, size / 24.0);
            Color colour = Glass.c(argb);
            if (component != null && !component.isEnabled()) colour = Glass.c(Glass.MUTED);
            g.setColor(colour);
            g.setStroke(new BasicStroke(2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            switch (kind) {
                case PLAY -> {
                    Path2D p = new Path2D.Float();
                    p.moveTo(7, 4.5); p.lineTo(19.5, 12); p.lineTo(7, 19.5); p.closePath();
                    g.fill(p);
                    g.draw(p);
                }
                case STOP -> g.fill(new RoundRectangle2D.Float(6, 6, 12, 12, 4, 4));
                case GEAR -> {
                    g.draw(new Ellipse2D.Float(8.5f, 8.5f, 7, 7));
                    g.draw(new Ellipse2D.Float(4.5f, 4.5f, 15, 15));
                    for (int i = 0; i < 8; i++) {
                        double a = Math.PI / 4 * i;
                        g.draw(new Line2D.Double(12 + Math.cos(a) * 7.5, 12 + Math.sin(a) * 7.5,
                                12 + Math.cos(a) * 10, 12 + Math.sin(a) * 10));
                    }
                }
                case CHEVRON -> polyline(g, 6, 9, 12, 15, 18, 9);
                case UP -> polyline(g, 6, 15, 12, 9, 18, 15);
                case BACK -> polyline(g, 15, 5, 8, 12, 15, 19);
                case DOTS -> {
                    for (int cx : new int[]{5, 12, 19}) g.fill(new Ellipse2D.Float(cx - 2.2f, 9.8f, 4.4f, 4.4f));
                }
                case PLUS -> {
                    g.draw(new Line2D.Float(12, 5, 12, 19));
                    g.draw(new Line2D.Float(5, 12, 19, 12));
                }
                case REFRESH -> {
                    g.draw(new Arc2D.Float(4.5f, 4.5f, 15, 15, 70, 290, Arc2D.OPEN));
                    polyline(g, 13, 2.5f, 15.5f, 5.2f, 12.6f, 7.6f);
                }
                case SEARCH -> {
                    g.draw(new Ellipse2D.Float(4, 4, 12.5f, 12.5f));
                    g.draw(new Line2D.Float(14.8f, 14.8f, 20, 20));
                }
                case FOLDER -> {
                    Path2D p = new Path2D.Float();
                    p.moveTo(3, 18); p.lineTo(3, 6.5); p.quadTo(3, 5, 4.5, 5); p.lineTo(9, 5); p.lineTo(11, 7.5);
                    p.lineTo(19.5, 7.5); p.quadTo(21, 7.5, 21, 9); p.lineTo(21, 18); p.quadTo(21, 19.5, 19.5, 19.5);
                    p.lineTo(4.5, 19.5); p.quadTo(3, 19.5, 3, 18); p.closePath();
                    g.draw(p);
                }
                case WORLD, GLOBE -> {
                    g.draw(new Ellipse2D.Float(3, 3, 18, 18));
                    g.draw(new Ellipse2D.Float(8, 3, 8, 18));
                    g.draw(new Line2D.Float(3.5f, 12, 20.5f, 12));
                }
                case LOG -> {
                    g.draw(new RoundRectangle2D.Float(5, 3, 14, 18, 5, 5));
                    g.draw(new Line2D.Float(8.5f, 8, 15.5f, 8));
                    g.draw(new Line2D.Float(8.5f, 12, 15.5f, 12));
                    g.draw(new Line2D.Float(8.5f, 16, 13, 16));
                }
                case SHARE, UPLOAD -> {
                    g.draw(new Line2D.Float(12, 4, 12, 15));
                    polyline(g, 7.5f, 8.5f, 12, 4, 16.5f, 8.5f);
                    polyline(g, 5, 13, 5, 19.5f, 19, 19.5f, 19, 13);
                }
                case DOWNLOAD -> {
                    g.draw(new Line2D.Float(12, 4, 12, 15));
                    polyline(g, 7.5f, 10.5f, 12, 15, 16.5f, 10.5f);
                    polyline(g, 5, 13, 5, 19.5f, 19, 19.5f, 19, 13);
                }
                case CAMERA -> {
                    g.draw(new RoundRectangle2D.Float(3, 7, 18, 13, 5, 5));
                    g.draw(new Ellipse2D.Float(8.5f, 9.5f, 7, 7));
                    polyline(g, 8, 7, 9.5f, 4.5f, 14.5f, 4.5f, 16, 7);
                }
                case BOX -> {
                    Path2D top = new Path2D.Float();
                    top.moveTo(4, 8.5); top.lineTo(12, 5); top.lineTo(20, 8.5); top.lineTo(12, 12); top.closePath();
                    g.draw(top);
                    polyline(g, 4, 8.5f, 4, 16, 12, 20, 20, 16, 20, 8.5f);
                    g.draw(new Line2D.Float(12, 12, 12, 20));
                }
                case TRASH -> {
                    g.draw(new Line2D.Float(4.5f, 7, 19.5f, 7));
                    g.draw(new Line2D.Float(9.5f, 4, 14.5f, 4));
                    g.draw(new RoundRectangle2D.Float(6.5f, 9, 11, 11.5f, 4, 4));
                }
                default -> { }
            }
            g.dispose();
        }

        private static void polyline(Graphics2D g, float... points) {
            Path2D p = new Path2D.Float();
            p.moveTo(points[0], points[1]);
            for (int i = 2; i + 1 < points.length; i += 2) p.lineTo(points[i], points[i + 1]);
            g.draw(p);
        }
    }

    private static final class SimpleDocListener
    implements DocumentListener {
        private final Runnable onChange;

        SimpleDocListener(Runnable onChange) {
            this.onChange = onChange;
        }

        @Override
        public void insertUpdate(DocumentEvent e) {
            this.onChange.run();
        }

        @Override
        public void removeUpdate(DocumentEvent e) {
            this.onChange.run();
        }

        @Override
        public void changedUpdate(DocumentEvent e) {
            this.onChange.run();
        }
    }

    private static final class ContentTableModel
    extends AbstractTableModel {
        private List<InstalledContentScanner.ContentEntry> entries = List.of();
        private static final String[] COLUMNS = new String[]{"File", "Type", "Size", "Enabled", "Delete", "Update"};
        /** Rows whose Update button can be pressed (set by the page). */
        private java.util.function.Predicate<InstalledContentScanner.ContentEntry> updatable = entry -> false;

        private ContentTableModel() {
        }

        void setEntries(List<InstalledContentScanner.ContentEntry> entries) {
            this.entries = entries;
            this.fireTableDataChanged();
        }

        @Override
        public int getRowCount() {
            return this.entries.size();
        }

        @Override
        public int getColumnCount() {
            return COLUMNS.length;
        }

        @Override
        public String getColumnName(int column) {
            return COLUMNS[column];
        }

        @Override
        public boolean isCellEditable(int row, int column) {
            if (column == 5) return updatable.test(entries.get(row));
            return column >= 3 && entries.get(row).category() != InstalledContentScanner.Category.OTHER;
        }

        @Override
        public Object getValueAt(int rowIndex, int columnIndex) {
            InstalledContentScanner.ContentEntry entry = this.entries.get(rowIndex);
            return switch (columnIndex) {
                case 0 -> entry.fileName();
                case 1 -> this.labelFor(entry.category());
                case 2 -> this.humanSize(entry.sizeBytes());
                case 3 -> entry.enabled();
                default -> "";
            };
        }

        private String labelFor(InstalledContentScanner.Category c) {
            return switch (c) {
                default -> throw new MatchException(null, null);
                case MOD -> "Mod";
                case TEXTURE_PACK -> "Texture Pack";
                case SHADER -> "Shader";
                case OTHER -> "Other";
            };
        }

        private String humanSize(long bytes) {
            if (bytes <= 0L) {
                return "--";
            }
            if (bytes < 1024L) {
                return bytes + " B";
            }
            if (bytes < 0x100000L) {
                return bytes / 1024L + " KB";
            }
            return bytes / 0x100000L + " MB";
        }
    }
}
