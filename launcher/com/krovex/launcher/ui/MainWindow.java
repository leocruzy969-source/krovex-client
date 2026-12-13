package com.krovex.launcher.ui;

import com.krovex.launcher.auth.AccountManager;
import com.krovex.launcher.model.AccountStore;
import com.krovex.launcher.model.Installation;
import com.krovex.launcher.model.InstallationStore;
import com.krovex.launcher.network.LoaderCatalog;
import com.krovex.launcher.network.VersionCatalogService;
import com.krovex.launcher.ui.SwingThemeUtil;
import com.krovex.launcher.ui.components.AccountSidebarPanel;
import com.krovex.launcher.ui.screens.CreateInstanceDialog;
import com.krovex.launcher.ui.screens.InstancePage;
import com.krovex.theme.KrovexTheme;
import com.krovex.theme.ThemeStore;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.nio.file.Path;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;

public final class MainWindow
extends JFrame {
    private final Path krovexHome;
    private final InstallationStore installationStore;
    private final AccountStore accountStore;
    private final ThemeStore themeStore;
    private final AccountManager accountManager;
    private final VersionCatalogService versionCatalog = new VersionCatalogService();
    private final LoaderCatalog loaderCatalog = new LoaderCatalog();
    private JPanel centerContainer;
    private AccountSidebarPanel accountSidebar;
    private JPanel rail;
    private float veil;
    private javax.swing.Timer veilTimer;
    private final LauncherPreferences preferences;
    private Installation activeInstallation;
    private String primaryInstanceId;
    private InstancePage activeInstancePage;

    public MainWindow(Path krovexHome, InstallationStore installationStore, AccountStore accountStore, ThemeStore themeStore) {
        super("Krovex Client");
        this.krovexHome = krovexHome;
        this.preferences = new LauncherPreferences(krovexHome);
        this.installationStore = installationStore;
        this.accountStore = accountStore;
        this.themeStore = themeStore;
        this.accountManager = new AccountManager(krovexHome, com.krovex.launcher.auth.MicrosoftRegistration.clientId(krovexHome));
        // Closing the window must not cancel a launch that is still downloading/preparing: hide and finish it first.
        this.setDefaultCloseOperation(javax.swing.WindowConstants.DO_NOTHING_ON_CLOSE);
        this.addWindowListener(new java.awt.event.WindowAdapter() {
            @Override public void windowClosing(java.awt.event.WindowEvent event) { closeLauncher(); }
        });
        try {
            primaryInstanceId = java.nio.file.Files.readString(krovexHome.resolve("primary-instance.txt")).strip();
        } catch (java.io.IOException ignored) { }
        loadAppearance();
        LauncherStyle.install();
        // the window backdrop of the designs (radial colour blobs over deep purple) behind everything
        setContentPane(new JPanel(new BorderLayout()) {
            @Override protected void paintComponent(java.awt.Graphics graphics) {
                var g = Glass.aa(graphics);
                Glass.backdrop(g, getWidth(), getHeight());
                g.dispose();
            }
        });
        Glass.onChange(this::appearanceChanged);
        setIconImages(java.util.stream.IntStream.of(16, 24, 32, 48, 64, 128, 256)
                .mapToObj(size -> {
                    var image = new java.awt.image.BufferedImage(size, size,
                            java.awt.image.BufferedImage.TYPE_INT_ARGB);
                    var graphics = image.createGraphics();
                    MockupChrome.icon("brandPurple", size).paintIcon(this, graphics, 0, 0);   // window / taskbar icon: always purple
                    graphics.dispose();
                    return (java.awt.Image) image;
                }).toList());
        // every other window the launcher opens (dialogs, pickers, message boxes) gets the K too, never Java's default icon
        java.util.List<java.awt.Image> brandIcons = getIconImages();
        java.awt.Toolkit.getDefaultToolkit().addAWTEventListener(event -> {
            if (event.getID() == java.awt.event.WindowEvent.WINDOW_OPENED && event.getSource() instanceof java.awt.Window window
                    && window != this) window.setIconImages(brandIcons);
        }, java.awt.AWTEvent.WINDOW_EVENT_MASK);
        this.setSize(1380, 865);
        this.setMinimumSize(new Dimension(960, 640));
        this.setLocationRelativeTo(null);
        KrovexTheme theme = themeStore.getActiveTheme();
        this.setLayout(new BorderLayout());
        JComponent chrome = WindowChrome.install(this, accountsButton());
        this.add((Component)chrome, "North");
        this.centerContainer = new JPanel(new BorderLayout()) {
            @Override protected void paintChildren(java.awt.Graphics graphics) {
                super.paintChildren(graphics);
                if (veil > 0.01f) {
                    java.awt.Color bg = Glass.c(Glass.BG);
                    graphics.setColor(new java.awt.Color(bg.getRed(), bg.getGreen(), bg.getBlue(), Math.round(200 * veil)));
                    graphics.fillRect(0, 0, getWidth(), getHeight());
                }
            }
        };
        this.centerContainer.setOpaque(false);
        this.centerContainer.setBorder(BorderFactory.createEmptyBorder(8, 0, 16, 16));
        this.add((Component)this.centerContainer, "Center");
        this.accountSidebar = new AccountSidebarPanel(theme, this.accountManager, this::onAccountChanged);
        this.add((Component)this.accountSidebar, "East");
        refreshNavigation();
        this.showLibrary();
    }

    /** Theme name -> its swatch colour (Settings > Appearance). */
    private static java.util.Map<String, java.awt.Color> themes() {
        java.util.Map<String, java.awt.Color> out = new java.util.LinkedHashMap<>();
        for (String name : Glass.THEMES.keySet()) out.put(name, new java.awt.Color(Glass.THEME_DOTS.get(name), true));
        return out;
    }

    private Path appearanceFile() {
        return krovexHome.resolve("launcher-theme.txt");   // new file: the old accent picker's choice (often Lime) is not carried over
    }

    private Path fontFile() {
        return krovexHome.resolve("launcher-font.txt");
    }

    /**
     * Theme (Krovex Purple, Krovex Green, Black) and font, from launcher-theme.txt / launcher-font.txt. The old accent
     * file (launcher-accent.txt) is ignored on purpose; no file = Krovex Purple.
     */
    private void loadAppearance() {
        String name = "Krovex Purple", font = "Manrope";
        try { name = java.nio.file.Files.readString(appearanceFile()).strip(); } catch (java.io.IOException ignored) { }
        try { font = java.nio.file.Files.readString(fontFile()).strip(); } catch (java.io.IOException ignored) { }
        Glass.setTheme(name);
        Glass.setFont(font);
    }

    /** The Accounts button in the title bar (the design): shows / hides the accounts panel, as before. */
    private JComponent accountsButton() {
        JButton accounts = LauncherStyle.button("Accounts  ▾", false, () -> {
            accountSidebar.setVisible(!accountSidebar.isVisible());
            revalidate();
        });
        accounts.setFont(Glass.body(true, 13));
        accounts.setBorder(BorderFactory.createEmptyBorder(6, 14, 6, 14));
        return accounts;
    }

    /** Which rail entry is highlighted: home, instances, settings or instance:&lt;id&gt; (sidebar shortcuts). */
    private String activeNav = "home";

    private JPanel navigation() {
        // the design's glass aside: brand, Home / Instances / Settings, New instance, then the account card
        JPanel rail = new JPanel() {
            @Override protected void paintComponent(java.awt.Graphics graphics) {
                var g = Glass.aa(graphics);
                Glass.glass(g, 16, 8, getWidth() - 32, getHeight() - 24, 28, true, true);
                g.dispose();
            }
        };
        rail.setOpaque(false);
        rail.setPreferredSize(new Dimension(256, 0));
        rail.setBorder(BorderFactory.createEmptyBorder(26, 30, 34, 30));
        rail.setLayout(new javax.swing.BoxLayout(rail, javax.swing.BoxLayout.Y_AXIS));
        JButton home = navItem("Home", MockupChrome.icon("home", 19), "home", this::showLibrary);
        JButton settings = navItem("Settings", MockupChrome.icon("gear", 19), "settings", this::showAppearance);
        settings.setToolTipText("Launcher settings");
        settings.getAccessibleContext().setAccessibleName("Launcher settings");
        JButton create = LauncherStyle.button("+   New instance", true, this::openCreateInstanceDialog);
        create.setToolTipText("Create an instance");
        for (JButton button : new JButton[]{home, settings, create}) {
            button.setMaximumSize(new Dimension(196, button == create ? 48 : 46));
            button.setPreferredSize(new Dimension(196, button == create ? 48 : 46));
            button.setHorizontalAlignment(button == create ? javax.swing.SwingConstants.CENTER : javax.swing.SwingConstants.LEFT);
            button.setAlignmentX(CENTER_ALIGNMENT);
        }
        identityForRail(rail);
        rail.add(home);
        rail.add(javax.swing.Box.createVerticalStrut(6));
        rail.add(settings);
        rail.add(javax.swing.Box.createVerticalStrut(16));
        rail.add(create);
        int limit = Math.max(0, Math.min(20, preferences.integer("sidebar.quick", 0)));
        if (limit > 0) {
            JPanel shortcuts = new JPanel();
            shortcuts.setOpaque(false);
            shortcuts.setLayout(new javax.swing.BoxLayout(shortcuts, javax.swing.BoxLayout.Y_AXIS));
            for (Installation instance : installationStore.recent(limit)) {
                JButton shortcut = navItem(instance.name(), null, "instance:" + instance.id(), () -> openInstance(instance));
                shortcut.setToolTipText(instance.name());
                shortcut.setMaximumSize(new Dimension(196, 38));
                shortcut.setFont(Glass.body(true, 13));
                shortcuts.add(shortcut);
                shortcuts.add(javax.swing.Box.createVerticalStrut(4));
            }
            javax.swing.JScrollPane quick = new javax.swing.JScrollPane(shortcuts);
            quick.setBorder(null);
            quick.setOpaque(false);
            quick.getViewport().setOpaque(false);
            quick.setHorizontalScrollBarPolicy(javax.swing.ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
            quick.setMaximumSize(new Dimension(196, 300));
            quick.setAlignmentX(CENTER_ALIGNMENT);
            rail.add(javax.swing.Box.createVerticalStrut(12));
            rail.add(quick);
        }
        rail.add(javax.swing.Box.createVerticalGlue());
        if (preferences.flag("sidebar.screenshots", false)) {
            JButton shots = LauncherStyle.button("Screenshots", false, this::showScreenshots);
            shots.setFont(Glass.body(true, 12));
            shots.setAlignmentX(CENTER_ALIGNMENT);
            shots.setMaximumSize(new Dimension(196, 40));
            rail.add(shots);
            rail.add(javax.swing.Box.createVerticalStrut(10));
        }
        // the account lives behind the Accounts button in the title bar (no card in the rail)
        return rail;
    }

    /** A rail entry: the design's .navi, with the selected (.navi.on) face for the current page. */
    private JButton navItem(String text, javax.swing.Icon icon, String key, Runnable action) {
        boolean on = key.equals(activeNav);
        float[] hover = {0};
        JButton button = new JButton(text, icon) {
            @Override protected void paintComponent(java.awt.Graphics graphics) {
                var g = Glass.aa(graphics);
                if (on) Glass.selected(g, 0, 0, getWidth(), getHeight(), 14);
                else Glass.hover(g, 0, 0, getWidth(), getHeight(), 14, hover[0]);
                g.dispose();
                super.paintComponent(graphics);
            }
        };
        javax.swing.Timer fade = new FrameTimer(null);
        fade.addActionListener(e -> {
            float target = button.getModel().isRollover() ? 1f : 0f;
            hover[0] += (target - hover[0]) * FrameTimer.ease(.055);
            if (Math.abs(target - hover[0]) < .02f) { hover[0] = target; fade.stop(); }
            button.repaint();
        });
        button.getModel().addChangeListener(e -> { if (button.isShowing()) fade.start(); });
        button.setContentAreaFilled(false);
        button.setBorderPainted(false);
        button.setFocusPainted(false);
        button.setRolloverEnabled(true);
        button.setOpaque(false);
        button.setForeground(on ? Glass.ink() : Glass.text());
        button.setFont(Glass.body(true, 14));
        button.setIconTextGap(12);
        button.setBorder(BorderFactory.createEmptyBorder(0, 14, 0, 14));
        button.setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
        button.addActionListener(event -> action.run());
        return button;
    }

    /** The account card at the bottom of the rail: the active account (real name and kind); opens the accounts panel. */
    private JComponent accountCard() {
        var account = accountManager.activeAccount().orElse(null);
        JButton card = new JButton() {
            @Override protected void paintComponent(java.awt.Graphics graphics) {
                var g = Glass.aa(graphics);
                Glass.glass(g, 0, 0, getWidth(), getHeight(), 18, false, false);
                if (getModel().isRollover()) Glass.hover(g, 0, 0, getWidth(), getHeight(), 18, 1f);
                g.dispose();
                super.paintComponent(graphics);
            }
        };
        card.setLayout(new BorderLayout(10, 0));
        card.setContentAreaFilled(false);
        card.setBorderPainted(false);
        card.setFocusPainted(false);
        card.setRolloverEnabled(true);
        card.setOpaque(false);
        card.setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));
        card.setMaximumSize(new Dimension(196, 60));
        card.setPreferredSize(new Dimension(196, 60));
        card.setAlignmentX(CENTER_ALIGNMENT);
        card.setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
        JPanel text = new JPanel(new java.awt.GridLayout(2, 1));
        text.setOpaque(false);
        String name = account == null ? "No account" : account.minecraftUsername();
        text.add(LauncherStyle.text(name, 13, true, Glass.ink()));
        text.add(LauncherStyle.text(account == null ? "Add one to play" : account.isOffline() ? "Offline account" : "Microsoft account",
                11, false, Glass.sub()));
        card.add(text, BorderLayout.CENTER);
        card.setToolTipText("Accounts");
        card.getAccessibleContext().setAccessibleName("Accounts: " + name);
        if (account != null && !account.isOffline()) com.krovex.launcher.ui.components.AccountSidebarPanel.loadFace(account, card);
        card.addActionListener(event -> {
            accountSidebar.setVisible(!accountSidebar.isVisible());
            revalidate();
        });
        return card;
    }

    private void identityForRail(JPanel rail) {
        JLabel identity = new JLabel("KROVEX", MockupChrome.icon("brand", 34), JLabel.LEFT);
        identity.setFont(Glass.head(false, 20));
        identity.setForeground(Glass.ink());
        identity.setIconTextGap(10);
        identity.setAlignmentX(CENTER_ALIGNMENT);
        identity.setMaximumSize(new Dimension(196, 56));
        identity.setPreferredSize(new Dimension(196, 56));
        identity.setBorder(BorderFactory.createEmptyBorder(0, 8, 16, 0));
        rail.add(identity);
    }

    private void showAppearance() {
        if (centerContainer.getComponentCount() == 0
                || centerContainer.getComponent(0) instanceof LauncherSettings) return;
        settingsPrevious = (JComponent) centerContainer.getComponent(0);
        openSettings(null);
    }

    private JComponent settingsPrevious;
    private boolean settingsChanged;

    private void openSettings(String section) {
        activeNav = "settings";
        refreshNavigation();
        setCenter(new LauncherSettings(preferences, krovexHome, themes(), this::setTheme, this::setFont,
                () -> accountManager.activeAccount().orElse(null), () -> {
                    settingsChanged = true;
                    refreshNavigation();
                }, () -> {
                    boolean changed = settingsChanged;
                    settingsChanged = false;
                    if (!changed && settingsPrevious != null) {
                        activeNav = activeInstallation == null ? "home" : "home";
                        refreshNavigation();
                        setCenter(settingsPrevious);
                    } else if (activeInstallation == null) showLibrary();
                    else openInstance(activeInstallation);
                }, section));
    }

    /** Theme or font changed: restyle everything live and keep the user where they were. */
    private void appearanceChanged() {
        LauncherStyle.install();
        settingsChanged = true;
        getRootPane().setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(Glass.c(0xFF2A1658)),
                BorderFactory.createEmptyBorder(5, 5, 5, 5)));
        accountSidebar.rebuild();
        String section = centerContainer.getComponentCount() > 0 && centerContainer.getComponent(0) instanceof LauncherSettings ls
                ? ls.currentSection() : null;
        if (section != null) openSettings(section);
        else if (activeInstallation != null) openInstance(activeInstallation);
        else showLibrary();
        refreshNavigation();
        repaint();
    }


    private void setTheme(String name) {
        try {
            java.nio.file.Files.createDirectories(krovexHome);
            java.nio.file.Files.writeString(appearanceFile(), name);
        } catch (java.io.IOException error) {
            javax.swing.JOptionPane.showMessageDialog(this, error.getMessage(), "Appearance", javax.swing.JOptionPane.ERROR_MESSAGE);
        }
        Glass.setTheme(name);
        Glass.changed();
    }

    private void setFont(String name) {
        try {
            java.nio.file.Files.createDirectories(krovexHome);
            java.nio.file.Files.writeString(fontFile(), name);
        } catch (java.io.IOException error) {
            javax.swing.JOptionPane.showMessageDialog(this, error.getMessage(), "Appearance", javax.swing.JOptionPane.ERROR_MESSAGE);
        }
        Glass.setFont(name);
        Glass.changed();
    }

    private void refreshNavigation() {
        if (rail != null) remove(rail);
        rail = navigation();
        add(rail, BorderLayout.WEST);
        accountSidebar.setVisible(!preferences.flag("sidebar.hide", true));
        revalidate();
        repaint();
    }

    private void showScreenshots() {
        JPanel list = new JPanel(new java.awt.GridLayout(0, 1, 0, 8));
        list.setOpaque(false);
        list.setBorder(BorderFactory.createEmptyBorder(18, 18, 18, 18));
        list.add(LauncherStyle.heading("Instance screenshots", 26));
        for (Installation instance : installationStore.all()) {
            list.add(LauncherStyle.button(instance.name(), false, () -> {
                Path folder = instance.gameDirectory().resolve("screenshots");
                try {
                    java.nio.file.Files.createDirectories(folder);
                    java.awt.Desktop.getDesktop().open(folder.toFile());
                } catch (java.io.IOException | UnsupportedOperationException error) {
                    javax.swing.JOptionPane.showMessageDialog(this, error.getMessage());
                }
            }));
        }
        JPanel page = new JPanel(new BorderLayout());
        page.add(list, BorderLayout.NORTH);
        setCenter(new javax.swing.JScrollPane(page));
    }

    /** Exit now, or (while a launch is preparing) hide the window and exit once the game has started. */
    private void closeLauncher() {
        if (!InstancePage.anyLaunchPreparing()) { System.exit(0); return; }
        setVisible(false);
        new javax.swing.Timer(400, event -> {
            if (!InstancePage.anyLaunchPreparing()) System.exit(0);
        }).start();
    }

    private void onAccountChanged() {
    }

    private void showLibrary() {
        this.activeInstallation = null;
        if (!"home".equals(activeNav)) { activeNav = "home"; refreshNavigation(); }
        this.activeInstancePage = null;
        KrovexTheme theme = this.themeStore.getActiveTheme();
        LauncherHome library = new LauncherHome(this.installationStore.all(), theme, this::openInstance, this::playInstanceFromLibrary, this::openCreateInstanceDialog,
                primaryInstanceId == null ? null : installationStore.findById(primaryInstanceId).orElse(null),
                preferences.flag("home.compact", false),
                featured -> new FriendsCard(preferences, () -> this.accountManager.activeAccount().orElse(null),
                        this::freshMinecraftToken, featured, this::playInstanceFromLibrary));
        this.setCenter(library);
    }

    /**
     * The account with a valid Minecraft access token, refreshed the way a game launch does it (GameLauncher makes the
     * same call). Blocking; used by the Friends card off the event thread. Throws when the session can't be refreshed.
     */
    private com.krovex.launcher.model.MicrosoftAccount freshMinecraftToken(com.krovex.launcher.model.MicrosoftAccount account) {
        try {
            return new AccountManager(krovexHome, com.krovex.launcher.auth.MicrosoftRegistration.clientId(krovexHome))
                    .ensureFreshToken(account);
        } catch (com.krovex.launcher.auth.MicrosoftAuthFlow.AuthException error) {
            throw new IllegalStateException("session refresh failed");
        }
    }

    /** Play from Home starts the game and stays on Home; only a launch that can't start (or fails) opens the instance. */
    private void playInstanceFromLibrary(Installation installation) {
        KrovexTheme theme = this.themeStore.getActiveTheme();
        InstancePage hidden = new InstancePage(installation, theme, this.installationStore, this.themeStore, this.krovexHome,
                () -> this.accountManager.activeAccount().orElse(null), this::refreshLibraryIfShown, deleted -> { }, preferences);
        boolean started = hidden.playInBackground(this, message -> {
            openInstance(installation);
            if (activeInstancePage != null) activeInstancePage.showStatus(message);
        });
        if (!started) {
            this.openInstance(installation);
            if (this.activeInstancePage != null) this.activeInstancePage.triggerPlay();
        }
    }

    private void openInstance(Installation installation) {
        InstancePage page;
        this.activeInstallation = installation;
        activeNav = preferences.integer("sidebar.quick", 0) > 0 ? "instance:" + installation.id() : "home";
        refreshNavigation();
        KrovexTheme theme = this.themeStore.getActiveTheme();
        this.activeInstancePage = page = new InstancePage(installation, theme, this.installationStore, this.themeStore, this.krovexHome, () -> this.accountManager.activeAccount().orElse(null), this::refreshLibraryIfShown, deleted -> {
            this.activeInstallation = null;
            this.showLibrary();
        }, preferences);
        page.setBackAction(this::showLibrary);
        page.setPrimaryAction(() -> installation.id().equals(primaryInstanceId), () -> togglePrimary(installation));
        this.setCenter(page);
    }

    private void togglePrimary(Installation instance) {
        String next = instance.id().equals(primaryInstanceId) ? "" : instance.id();
        try {
            java.nio.file.Files.createDirectories(krovexHome);
            java.nio.file.Files.writeString(krovexHome.resolve("primary-instance.txt"), next);
            primaryInstanceId = next.isEmpty() ? null : next;
        } catch (java.io.IOException error) {
            javax.swing.JOptionPane.showMessageDialog(this, error.getMessage(), "Primary instance",
                    javax.swing.JOptionPane.ERROR_MESSAGE);
        }
    }

    private void refreshLibraryIfShown() {
        if (this.activeInstallation == null) {
            this.showLibrary();
        }
    }

    private void setCenter(JComponent component) {
        LauncherStyle.seeThrough(component);
        this.centerContainer.removeAll();
        this.centerContainer.add((Component)component, "Center");
        this.centerContainer.revalidate();
        this.centerContainer.repaint();
        veil = 0.85f;
        if (veilTimer != null) veilTimer.stop();
        veilTimer = new FrameTimer(event -> {
            veil *= 1 - FrameTimer.ease(.055);
            if (veil < 0.02f) { veil = 0; ((javax.swing.Timer) event.getSource()).stop(); }
            centerContainer.repaint();
        });
        veilTimer.start();
    }

    private void openCreateInstanceDialog() {
        KrovexTheme theme = this.themeStore.getActiveTheme();
        CreateInstanceDialog dialog = new CreateInstanceDialog(this, theme, this.installationStore, this.versionCatalog, this.loaderCatalog, created -> {
            this.openInstance(created);
        });
        dialog.setDefaults(preferences::applyDefaults);
        dialog.setVisible(true);
    }
}




