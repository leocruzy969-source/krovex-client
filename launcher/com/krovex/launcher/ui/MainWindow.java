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
    private DeckShell shell;
    private AccountPill accountPill;
    /** The accounts panel's floating holder (a solid deck card under the title bar's pill). */
    private AccountsPopup accountsPopup;
    private float veil;
    private javax.swing.Timer veilTimer;
    private final LauncherPreferences preferences;
    private Installation activeInstallation;
    private String primaryInstanceId;
    private InstancePage activeInstancePage;
    /** The header tab that is lit: home, instances, explore, settings. */
    private String activeTab = "home";
    /** Where an instance page's Back goes: "home" or "instances". */
    private String instanceReturn = "home";
    private LauncherInstances instancesPage;

    public MainWindow(Path krovexHome, InstallationStore installationStore, AccountStore accountStore, ThemeStore themeStore) {
        super("Krovex Launcher");
        this.krovexHome = krovexHome;
        this.preferences = new LauncherPreferences(krovexHome);
        com.krovex.launcher.ui.deck.Tilt.setEnabled(preferences.flag(LauncherSettings.TILT, true));
        this.installationStore = installationStore;
        this.accountStore = accountStore;
        this.themeStore = themeStore;
        this.accountManager = new AccountManager(krovexHome, com.krovex.launcher.auth.MicrosoftRegistration.clientId(krovexHome));
        // The running game adds, switches and removes accounts in the same files: look once a second.
        new javax.swing.Timer(1000, event -> { if (accountManager.reloadIfChanged()) accountsChangedOutside(); }).start();
        try { java.nio.file.Files.deleteIfExists(krovexHome.resolve("game-link.json")); }   // from 0.1.263-0.1.269
        catch (java.io.IOException ignored) { }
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
        // the deck backdrop (#07060E with violet glows) behind the title bar and the deck panel
        setContentPane(new JPanel(new BorderLayout()) {
            @Override protected void paintComponent(java.awt.Graphics graphics) {
                var g = Glass.aa(graphics);
                com.krovex.launcher.ui.deck.Deck.backdrop(g, getWidth(), getHeight());
                g.dispose();
            }
        });
        Glass.onChange(this::appearanceChanged);
        setIconImages(java.util.stream.IntStream.of(16, 20, 24, 28, 30, 32, 36, 40, 42, 48, 60, 64, 72, 96, 128, 256)
                .mapToObj(size -> {
                    var image = new java.awt.image.BufferedImage(size, size,
                            java.awt.image.BufferedImage.TYPE_INT_ARGB);
                    var graphics = image.createGraphics();
                    com.krovex.launcher.ui.deck.DeckIcons.appIcon(graphics, size);   // window / taskbar icon: same in every theme
                    graphics.dispose();
                    return (java.awt.Image) image;
                }).toList());
        // every other window the launcher opens (dialogs, pickers, message boxes) gets the K too, never Java's default icon
        java.util.List<java.awt.Image> brandIcons = getIconImages();
        java.awt.Toolkit.getDefaultToolkit().addAWTEventListener(event -> {
            if (event.getID() == java.awt.event.WindowEvent.WINDOW_OPENED && event.getSource() instanceof java.awt.Window window
                    && window != this) {
                window.setIconImages(brandIcons);
                WindowChrome.windowColours(window);         // dialogs with a Windows caption: dark, not white
            }
        }, java.awt.AWTEvent.WINDOW_EVENT_MASK);
        this.setSize(1380, 865);
        this.setMinimumSize(new Dimension(960, 640));
        this.setLocationRelativeTo(null);
        KrovexTheme theme = themeStore.getActiveTheme();
        this.setLayout(new BorderLayout());
        this.accountSidebar = new AccountSidebarPanel(theme, this.accountManager, this::onAccountChanged);
        this.accountPill = new AccountPill(() -> accountManager.activeAccount().orElse(null), this::toggleAccounts);
        JComponent chrome = WindowChrome.install(this, accountPill, preferences.flag("window.themedTitleBar", true));
        this.add((Component)chrome, "North");
        this.centerContainer = new JPanel(new BorderLayout()) {
            @Override protected void paintChildren(java.awt.Graphics graphics) {
                super.paintChildren(graphics);
                if (veil > 0.01f) {
                    // the page fade-in: the panel's own colour over the new page, easing away
                    java.awt.Color bg = Glass.c(0xFF140B2A);
                    graphics.setColor(new java.awt.Color(bg.getRed(), bg.getGreen(), bg.getBlue(), Math.round(200 * veil)));
                    graphics.fillRect(0, 0, getWidth(), getHeight());
                }
            }
        };
        this.centerContainer.setOpaque(false);
        this.shell = new DeckShell(centerContainer, versionLine(), this::tabChosen, this::openCreateInstanceDialog,
                query -> showInstances(query));
        this.add((Component)this.shell, "Center");
        installAccountsPopup();
        com.krovex.launcher.ui.screens.PackInstalls.setHost(new com.krovex.launcher.ui.screens.PackInstalls.Host() {
            @Override public InstallationStore store() { return installationStore; }
            @Override public JFrame frame() { return MainWindow.this; }
            @Override public void open(Installation installation) {
                if ("explore".equals(activeTab)) instanceReturn = "explore";
                openInstance(installation);
            }
            @Override public void changed() {
                refreshLibraryIfShown();                       // the Explore tab's list of instances has a new one too
                if (activeInstallation == null && "explore".equals(activeTab) && !"MODPACK".equals(exploreType)) showExplore();
            }
        });
        this.showLibrary();
    }

    /** The native window now exists (not shown yet): the themed caption goes on before the first frame is drawn. */
    @Override public void addNotify() {
        super.addNotify();
        WindowChrome.attached(this);
        AppIdentity.attached(this);             // the current logo for older installs (shortcuts, taskbar)
    }

    /** "beta 1.0 · v0.1.x": the bundled build's label and version (the launcher ships with the same number). */
    private static String versionLine() {
        String label = "beta";
        try {
            var log = com.krovex.launcher.launch.ManagedClientMod.bundledChangelog();
            if (log != null && log.get("label") instanceof String l && !l.isBlank()) label = l.trim().toLowerCase(java.util.Locale.ROOT);
        } catch (RuntimeException ignored) { }
        String version = null;
        try { version = com.krovex.launcher.launch.ManagedClientMod.bundledModVersion(); } catch (RuntimeException ignored) { }
        return version == null || version.isBlank() ? label : label + " \u00b7 v" + version;
    }

    /** A header tab was clicked. */
    private void tabChosen(String tab) {
        switch (tab) {
            case "home" -> showLibrary();
            case "instances" -> showInstances(null);
            case "explore" -> showExplore();
            case "skins" -> showSkins();
            case "settings" -> showAppearance();
            default -> { }
        }
    }

    private void selectTab(String tab) {
        activeTab = tab;
        shell.selectTab(tab);
        shell.setTools(!"instances".equals(tab) && !"skins".equals(tab));
    }

    // ------------------------------------------------------------------ accounts panel (floats under the pill)

    private void toggleAccounts() {
        javax.swing.JLayeredPane layers = getLayeredPane();
        if (accountsPopup.getParent() == layers && accountsPopup.isOpen()) { hideAccounts(); return; }
        accountSidebar.rebuild();
        if (accountsPopup.getParent() != layers) layers.add(accountsPopup, javax.swing.JLayeredPane.POPUP_LAYER);
        placeAccounts();
        accountsPopup.open();
        accountPill.setOpen(true);
        if (com.krovex.launcher.ui.deck.Focus.keyboard()) accountSidebar.focusActive();
    }

    private void hideAccounts() {
        boolean inside = javax.swing.SwingUtilities.findFocusOwner(accountsPopup) != null;
        accountsPopup.close();
        accountPill.setOpen(false);
        if (inside) accountPill.requestFocusInWindow();
    }

    private void placeAccounts() {
        javax.swing.JLayeredPane layers = getLayeredPane();
        accountSidebar.setPreferredSize(null);
        Dimension wanted = accountSidebar.getPreferredSize();
        int width = 300, height = Math.min(wanted.height + 4, layers.getHeight() - WindowChrome.BAR - 20);
        java.awt.Point pill = javax.swing.SwingUtilities.convertPoint(accountPill, 0, 0, layers);
        int x = Math.min(layers.getWidth() - width - 8, pill.x + accountPill.getWidth() - width + 8);
        accountsPopup.setBounds(Math.max(8, x), WindowChrome.BAR + 2, width, height);
        accountsPopup.validate();
    }

    /** A click outside the accounts panel (and outside the pill), Esc and moving the window close it. */
    private void installAccountsPopup() {
        accountsPopup = new AccountsPopup(accountSidebar);
        java.awt.Toolkit.getDefaultToolkit().addAWTEventListener(event -> {
            if (event.getID() != java.awt.event.MouseEvent.MOUSE_PRESSED || !accountsPopup.isShowing()) return;
            if (getGlassPane().isVisible()) return;                 // the "Remove account?" question is on top of it
            if (!(event.getSource() instanceof Component source)) return;
            if (javax.swing.SwingUtilities.getWindowAncestor(source) != this) return;
            if (javax.swing.SwingUtilities.isDescendingFrom(source, accountsPopup)
                    || javax.swing.SwingUtilities.isDescendingFrom(source, accountPill)) return;
            hideAccounts();
        }, java.awt.AWTEvent.MOUSE_EVENT_MASK);
        java.awt.KeyboardFocusManager.getCurrentKeyboardFocusManager().addKeyEventDispatcher(event -> {
            if (event.getID() != java.awt.event.KeyEvent.KEY_PRESSED || event.getKeyCode() != java.awt.event.KeyEvent.VK_ESCAPE
                    || !accountsPopup.isOpen() || !isFocused() || getGlassPane().isVisible()) return false;
            hideAccounts();
            return true;
        });
        addComponentListener(new java.awt.event.ComponentAdapter() {
            @Override public void componentResized(java.awt.event.ComponentEvent e) {
                if (accountsPopup.isShowing()) placeAccounts();
            }
            @Override public void componentMoved(java.awt.event.ComponentEvent e) {
                if (accountsPopup.isOpen()) hideAccounts();
            }
        });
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
     * Theme (one of Glass.LOOKS: Nightfall, Krovex Purple, Midnight, Ocean, ...) and font, from launcher-theme.txt / launcher-font.txt. The old accent
     * file (launcher-accent.txt) is ignored on purpose; no file = Nightfall.
     */
    private void loadAppearance() {
        String name = "Nightfall", font = "Inter";   // the deck design is set in Inter (Deck.sans uses its own cuts for it)
        try { name = java.nio.file.Files.readString(appearanceFile()).strip(); } catch (java.io.IOException ignored) { }
        try { font = java.nio.file.Files.readString(fontFile()).strip(); } catch (java.io.IOException ignored) { }
        Glass.setTheme(name);
        Glass.setFont(font);
    }

    private void showAppearance() {
        if (centerContainer.getComponentCount() > 0 && centerContainer.getComponent(0) instanceof LauncherSettings) return;
        settingsPrevious = centerContainer.getComponentCount() == 0 ? null : (JComponent) centerContainer.getComponent(0);
        settingsPreviousTab = activeTab;
        openSettings(null);
    }

    private JComponent settingsPrevious;
    private String settingsPreviousTab = "home";
    private boolean settingsChanged;

    private void openSettings(String section) {
        selectTab("settings");
        setCenter(new LauncherSettings(preferences, krovexHome, themes(), this::setTheme, this::setFont,
                () -> accountManager.activeAccount().orElse(null), () -> settingsChanged = true, () -> {
                    boolean changed = settingsChanged;
                    settingsChanged = false;
                    if (!changed && settingsPrevious != null) {
                        selectTab(settingsPreviousTab);
                        setCenter(settingsPrevious);
                    } else if (activeInstallation != null) openInstance(activeInstallation);
                    else if ("instances".equals(settingsPreviousTab)) showInstances(null);
                    else showLibrary();
                }, this::showSkins, section));
    }

    /** Theme or font changed: restyle everything live and keep the user where they were. */
    private void appearanceChanged() {
        LauncherStyle.install();
        WindowChrome.themeChanged(this);
        settingsChanged = true;
        if (!WindowChrome.NATIVE && !WindowChrome.maximized(this)) getRootPane().setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(Glass.c(0xFF2A1658)), BorderFactory.createEmptyBorder(5, 5, 5, 5)));
        accountSidebar.rebuild();
        accountPill.refresh();
        String section = centerContainer.getComponentCount() > 0 && centerContainer.getComponent(0) instanceof LauncherSettings ls
                ? ls.currentSection() : null;
        if (section != null) openSettings(section);
        else if (activeInstallation != null) openInstance(activeInstallation);
        else if ("instances".equals(activeTab)) showInstances(null);
        else showLibrary();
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

    /** Exit now, or (while a launch is preparing) hide the window and exit once the game has started. */
    private void closeLauncher() {
        if (com.krovex.launcher.ui.screens.PackInstalls.running()) {        // a modpack is being installed or updated
            boolean copying = InstancePage.anyCopying();
            DeckAlert.confirm(this, copying ? "An instance is still being copied" : "A modpack is not finished yet",
                    (copying ? "The copy is not finished yet." : "It is still being installed or updated.") + " Closing the launcher now cancels that. Nothing half finished stays behind.",
                    "Cancel and close", "Keep going", false, () -> {
                        com.krovex.launcher.ui.screens.PackInstalls.cancelAll();
                        setVisible(false);
                        long until = System.currentTimeMillis() + 20_000;      // it tidies up first
                        exitLater(200, () -> {
                            if (com.krovex.launcher.ui.screens.PackInstalls.running() && System.currentTimeMillis() < until) return;
                            if (!InstancePage.anyLaunchPreparing()) System.exit(0);
                        });
                    });
            return;
        }
        if (!InstancePage.anyLaunchPreparing()) { System.exit(0); return; }
        setVisible(false);
        exitLater(400, () -> {
            if (!InstancePage.anyLaunchPreparing()) System.exit(0);
        });
    }

    /** Runs while the closed window waits for its launches; {@link #comeBack} ends that. */
    private javax.swing.Timer exitTimer;

    private void exitLater(int every, Runnable check) {
        if (exitTimer != null) exitTimer.stop();
        exitTimer = new javax.swing.Timer(every, event -> check.run());
        exitTimer.start();
    }

    /** To the front, also when it was minimized (maximized or not) or already closed and only waiting for a launch. */
    private void comeBack() {
        if (exitTimer != null) { exitTimer.stop(); exitTimer = null; }
        setExtendedState(getExtendedState() & ~ICONIFIED);
        setVisible(true);
        toFront();
        requestFocus();
    }

    /** Another account was chosen, added or removed: new name in the pill, and the page (Home's hint, Friends) again. */
    private void onAccountChanged() {
        accountPill.refresh();
        if (accountsPopup != null && accountsPopup.isShowing()) placeAccounts();
        if (activeInstallation == null && centerContainer.getComponentCount() > 0
                && !(centerContainer.getComponent(0) instanceof LauncherSettings)) {
            if ("instances".equals(activeTab)) showInstances(null); else if ("skins".equals(activeTab)) showSkins(); else showLibrary();
        }
    }

    /** The game changed the accounts: pill, accounts panel and the page that shows them, without leaving the page. */
    private void accountsChangedOutside() {
        accountPill.refresh();
        if (accountsPopup.isShowing()) { accountSidebar.rebuild(); placeAccounts(); }
        refreshLibraryIfShown();
    }

    private com.krovex.launcher.model.MicrosoftAccount account() { return this.accountManager.activeAccount().orElse(null); }

    private Installation primary() {
        return primaryInstanceId == null || primaryInstanceId.isEmpty() ? null : installationStore.findById(primaryInstanceId).orElse(null);
    }

    /** Home: hero for the primary (or last played) instance, What's new, Friends and Recently played. */
    private void showLibrary() {
        this.activeInstallation = null;
        this.activeInstancePage = null;
        selectTab("home");
        KrovexTheme theme = this.themeStore.getActiveTheme();
        LauncherHome library = new LauncherHome(this.installationStore.all(), theme, this::openInstance, this::playInstanceFromLibrary, this::openCreateInstanceDialog,
                primary(), preferences.flag("home.compact", false),
                featured -> new FriendsCard(preferences, this::account, this::freshMinecraftToken, featured, this::playInstanceFromLibrary),
                this::tabChosen, account());
        this.setCenter(library);
    }

    /** The Instances tab: the whole instance library (search, loader filter, sort, grid / list). */
    private void showInstances(String query) {
        this.activeInstallation = null;
        this.activeInstancePage = null;
        selectTab("instances");
        instancesPage = new LauncherInstances(installationStore.all(), primaryInstanceId, preferences, new LauncherInstances.Actions() {
            @Override public void open(Installation i) { instanceReturn = "instances"; openInstance(i); }
            @Override public void play(Installation i) { playInstanceFromLibrary(i); }
            @Override public void create() { openCreateInstanceDialog(); }
            @Override public void importPack() { openImportDialog(); }
            @Override public void togglePrimary(Installation i) { MainWindow.this.togglePrimary(i); showInstances(instancesPage == null ? null : instancesPage.query()); }
            @Override public void action(Installation i, String action) { instanceReturn = "instances"; openInstanceAction(i, action); }
        });
        this.setCenter(instancesPage);
        if (query != null) instancesPage.search(query);
    }

    /** What the Explore tab looks for: "MOD", "RESOURCE", "SHADER" (these need an instance) or "MODPACK" (makes one). */
    private String exploreType = "MOD";

    private void exploreTypePicked(String type) {
        exploreType = type;
        showExplore();
    }

    /**
     * The Explore tab: asks which instance to install into (or to make a new one); inside an instance, Explore is direct.
     * Modpacks opens right away: every pack becomes a new instance.
     */
    private void showExplore() {
        this.activeInstallation = null;
        this.activeInstancePage = null;
        selectTab("explore");
        if ("MODPACK".equals(exploreType)) {
            setCenter(com.krovex.launcher.ui.screens.PackInstalls.browse(this::exploreTypePicked, this::showLibrary));
            return;
        }
        JComponent types = com.krovex.launcher.ui.screens.PackInstalls.typePills(exploreType, this::exploreTypePicked);
        if (installationStore.all().isEmpty()) {
            setCenter(LauncherInstances.emptyExplore(this::openCreateInstanceDialog, types));
            return;
        }
        setCenter(LauncherInstances.explorePicker(installationStore.all(), primaryInstanceId,
                i -> { instanceReturn = "explore"; openInstanceAction(i, "explore:" + exploreType); selectTab("explore"); },
                this::openCreateInstanceDialog, types));
    }

    /** The Skins tab: change the active account's skin and cape. */
    private String skinsFor;          // the account the Skins tab was opened for
    private void showSkins() {
        this.activeInstallation = null;
        this.activeInstancePage = null;
        selectTab("skins");
        skinsFor = account() == null ? null : account().accountId();
        this.setCenter(new SkinPage(krovexHome, this::account, this::freshMinecraftToken, account -> {
            accountManager.update(account);
            accountPill.refresh();
        }));
    }

    /** Opens an instance page and then one of its tools (settings, export, delete, explore). */
    private void openInstanceAction(Installation installation, String action) {
        openInstance(installation);
        InstancePage page = activeInstancePage;
        if (page != null) javax.swing.SwingUtilities.invokeLater(() -> page.runAction(action));
    }

    /**
     * The account with a valid Minecraft access token, refreshed the way a game launch does it (GameLauncher makes the
     * same call). Blocking; used by the Friends card off the event thread. Throws when the session can't be refreshed.
     */
    private com.krovex.launcher.model.MicrosoftAccount freshMinecraftToken(com.krovex.launcher.model.MicrosoftAccount account) {
        try {
            // the launcher's own account list, so a refreshed login is kept for the account pill and the next launch too
            com.krovex.launcher.model.MicrosoftAccount fresh = accountManager.ensureFreshToken(account);
            javax.swing.SwingUtilities.invokeLater(accountPill::refresh);
            return fresh;
        } catch (com.krovex.launcher.auth.MicrosoftAuthFlow.AuthException error) {
            noteSignInProblem(error);
            throw new IllegalStateException(error.getMessage(), error);
        }
    }

    /**
     * Keeps the reason a sign-in refresh failed in {@code <home>/launcher-errors.log} (the message only: Microsoft's
     * answers never carry the login in it), so "it says my session ran out" can be looked into. At most 64 KB.
     */
    private void noteSignInProblem(Exception error) {
        try {
            java.nio.file.Path log = krovexHome.resolve("launcher-errors.log");
            if (java.nio.file.Files.exists(log) && java.nio.file.Files.size(log) > 64 * 1024) java.nio.file.Files.delete(log);
            String line = java.time.LocalDateTime.now().withNano(0) + "  sign-in refresh failed: " + error.getMessage()
                    + (error.getCause() == null ? "" : " [" + error.getCause().getClass().getSimpleName() + "]") + System.lineSeparator();
            java.nio.file.Files.writeString(log, line, java.nio.charset.StandardCharsets.UTF_8,
                    java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.APPEND);
        } catch (java.io.IOException | RuntimeException ignored) {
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

    /** Opens an instance page. Kept private with this exact signature: ExportInstanceDialog calls it by reflection. */
    private void openInstance(Installation installation) {
        InstancePage page;
        this.activeInstallation = installation;
        selectTab("instances");
        KrovexTheme theme = this.themeStore.getActiveTheme();
        this.activeInstancePage = page = new InstancePage(installation, theme, this.installationStore, this.themeStore, this.krovexHome, () -> this.accountManager.activeAccount().orElse(null), this::refreshLibraryIfShown, deleted -> {
            this.activeInstallation = null;
            backFromInstance();
        }, preferences);
        page.setBackAction(this::backFromInstance);
        page.setPrimaryAction(() -> installation.id().equals(primaryInstanceId), () -> togglePrimary(installation));
        this.setCenter(page);
    }

    private void backFromInstance() {
        if ("instances".equals(instanceReturn)) showInstances(null); else if ("explore".equals(instanceReturn)) showExplore(); else showLibrary();
        instanceReturn = "home";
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
            if ("instances".equals(activeTab)) showInstances(instancesPage == null ? null : instancesPage.query());
            else if ("home".equals(activeTab)) this.showLibrary();
            else if ("skins".equals(activeTab) && !java.util.Objects.equals(skinsFor, account() == null ? null : account().accountId())) showSkins();
        }
    }

    /**
     * Shows a page in the deck panel. Deck pages ({@link com.krovex.launcher.ui.deck.DeckPage}) go edge to edge and set
     * the footer hint; other pages get the panel's side margins. Kept private with this exact signature:
     * ExportInstanceDialog calls it by reflection.
     */
    private void setCenter(JComponent component) {
        LauncherStyle.seeThrough(component);
        boolean deck = component instanceof com.krovex.launcher.ui.deck.DeckPage;
        this.centerContainer.setBorder(deck ? BorderFactory.createEmptyBorder()
                : BorderFactory.createEmptyBorder(4, com.krovex.launcher.ui.deck.Deck.PAD - 6, 6, com.krovex.launcher.ui.deck.Deck.PAD - 6));
        String hint = deck ? ((com.krovex.launcher.ui.deck.DeckPage) component).footerHint() : null;
        shell.setHint(hint != null ? hint : defaultHint());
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

    private String defaultHint() {
        var a = account();
        if (a == null) return "Add an account in the top right to play.";
        return "Signed in as " + a.minecraftUsername() + " \u00b7 " + (a.isOffline() ? "Offline account" : "Microsoft account") + ".";
    }

    private CreateInstanceDialog createDialog() {
        KrovexTheme theme = this.themeStore.getActiveTheme();
        CreateInstanceDialog dialog = new CreateInstanceDialog(this, theme, this.installationStore, this.versionCatalog, this.loaderCatalog, created -> {
            this.openInstance(created);
        });
        dialog.setDefaults(preferences::applyDefaults);
        return dialog;
    }

    private void openCreateInstanceDialog() {
        createDialog().setVisible(true);
    }

    /**
     * Opens the import screen for a modpack file (double-click on a .mrpack, see {@link MrpackOpen}): brings the
     * window to the front and shows Create instance on the file's import preview.
     */
    public void openImportFile(java.nio.file.Path file) {
        if (file == null) return;
        comeBack();
        // a Create instance / Import window that is open but idle makes way for the new file (no stacked windows)
        for (java.awt.Window owned : getOwnedWindows())
            if (owned instanceof CreateInstanceDialog open && open.isShowing() && !open.importing()) open.dispose();
        CreateInstanceDialog dialog = createDialog();
        dialog.openImport(file);
        dialog.setVisible(true);
    }

    /**
     * A desktop icon was double-clicked (see {@link QuickPlay}): opens the instance's page and starts it there, straight
     * into the server when the icon has one.
     */
    public void playFromOutside(QuickPlay.Play play) {
        comeBack();
        Installation installation = installationStore.findById(play.instance()).orElse(null);
        if (installation == null) {
            DeckAlert.show(this, "This instance is gone", "The desktop icon belongs to an instance that is no longer in Krovex. You can delete the icon.", true);
            return;
        }
        if (InstancePage.launchActive(installation.id())) {
            if (!InstancePage.justLaunched(installation.id()))                     // else the icon was simply clicked twice
                InstancePage.sayRunning(this, installation.name(), play.server());
            return;
        }
        // a game that a launcher before this one started: this one only sees it at the files it keeps open
        Thread.ofVirtual().name("krovex-icon-start").start(() -> {
            boolean open = false;
            try { open = InstanceCopy.busy(installation.gameDirectory()); }
            catch (InterruptedException | RuntimeException ignored) { }
            boolean running = open;
            javax.swing.SwingUtilities.invokeLater(() -> {
                if (!running) startFromOutside(installation, play);
                else DeckAlert.confirm(this, "Is Minecraft still open?", "Files of " + installation.name() + " are open in another program, usually Minecraft itself."
                        + " Starting it twice can damage its worlds and settings.", "Start anyway", "Cancel", true, () -> startFromOutside(installation, play));
            });
        });
    }

    private void startFromOutside(Installation installation, QuickPlay.Play play) {
        if (InstancePage.launchActive(installation.id()) || installationStore.findById(installation.id()).isEmpty()) return;
        if (activeInstancePage == null || activeInstallation != installation || !activeInstancePage.isShowing()) openInstance(installation);
        if (play.server() == null) activeInstancePage.triggerPlay(); else activeInstancePage.playServer(play.server());
    }

    /** Create instance, opened on its Import modpack step. */
    private void openImportDialog() {
        CreateInstanceDialog dialog = createDialog();
        dialog.openImport();
        dialog.setVisible(true);
    }
}
