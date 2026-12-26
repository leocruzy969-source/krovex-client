package com.krovex.launcher.ui;

import com.krovex.launcher.model.MicrosoftAccount;
import com.krovex.launcher.ui.deck.Deck;
import com.krovex.launcher.ui.deck.DeckButton;
import com.krovex.launcher.ui.deck.DeckCard;
import com.krovex.launcher.ui.deck.DeckChip;
import com.krovex.launcher.ui.deck.DeckField;
import com.krovex.launcher.ui.deck.DeckIcons;
import com.krovex.launcher.ui.deck.DeckPage;
import com.krovex.launcher.ui.deck.DeckScroll;
import com.krovex.launcher.ui.deck.DeckStepper;
import com.krovex.launcher.ui.deck.DeckSwitch;
import com.krovex.launcher.ui.deck.DeckText;
import com.krovex.launcher.ui.deck.DeckTile;
import com.krovex.launcher.ui.deck.PageHead;
import java.awt.*;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.*;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.Supplier;
import javax.swing.*;

/**
 * Launcher settings in the deck look (design/launcher-deck shots/settings.png): page head ("Settings \u00b7 Display",
 * section title, Back), a nav card on the left (DISPLAY / ACCOUNT / INSTANCE DEFAULTS) and the section's cards on the
 * right (icon tile, title, description, hairline, then the controls). Every setting saves to launcher-settings.properties
 * through {@link LauncherPreferences}; theme and font apply to the window at once.
 */
final class LauncherSettings extends JPanel implements DeckPage {
    private final LauncherPreferences prefs;
    private final Path home;
    private final Map<String, Color> accents;
    private final Consumer<String> setAccent;
    /** Font setter (Settings > Appearance > Font); the theme setter is {@link #setAccent}. */
    private final Consumer<String> setFont;
    private String current = "Appearance";
    /** Saved switch for the card tilt ({@link com.krovex.launcher.ui.deck.Tilt}); on unless the player turns it off. */
    static final String TILT = "appearance.tilt";
    private final Supplier<MicrosoftAccount> account;
    private final Runnable changed;
    private final Runnable openSkins;
    private final Map<String, Runnable> sections = new LinkedHashMap<>();
    private final PageHead head;
    private final JPanel navList = new JPanel();
    private final DeckScroll.Body stack = new DeckScroll.Body(null);
    private final JScrollPane stackScroll;

    private static final String[][] SECTIONS = {
            // name, group, nav icon, accent words
            {"Appearance", "Display", "palette", "make it yours."},
            {"Features", "Display", "spark", "pick your tabs."},
            {"Behavior", "Display", "sliders", "how it acts."},
            {"Language", "Display", "globe", "your words."},
            {"Profile", "Account", "user", "that's you."},
            {"Social", "Account", "friends", "play together."},
            {"Privacy", "Account", "lock", "your data stays yours."},
            {"Java and memory", "Instance defaults", "cpu", "for new instances."},
            {"Game window", "Instance defaults", "window", "for new instances."},
            {"Launch hooks", "Instance defaults", "hook", "run things around play."},
    };

    /**
     * @param accents  theme name -> swatch colour (Glass.THEMES), shown as the Theme picker
     * @param setAccent saves and applies a theme
     * @param setFont  saves and applies a font (Glass.FONTS)
     * @param openSkins shows the Skins page (Features > Skins)
     * @param start    section to open (null = Appearance); the window reopens the same section after a live restyle
     */
    LauncherSettings(LauncherPreferences prefs, Path home, Map<String, Color> accents,
                     Consumer<String> setAccent, Consumer<String> setFont, Supplier<MicrosoftAccount> account,
                     Runnable changed, Runnable back, Runnable openSkins, String start) {
        super(new BorderLayout());
        this.prefs = prefs;
        this.home = home;
        this.accents = accents;
        this.setAccent = setAccent;
        this.setFont = setFont;
        this.account = account;
        this.changed = changed;
        this.openSkins = openSkins;
        setOpaque(false);

        section("Appearance", this::appearance);
        section("Features", this::features);
        section("Behavior", this::behavior);
        section("Language", this::language);
        section("Profile", this::profile);
        section("Social", this::social);
        section("Privacy", this::privacy);
        section("Java and memory", this::javaSettings);
        section("Game window", this::gameWindow);
        section("Launch hooks", this::launchHooks);

        head = new PageHead("Settings", "Appearance", "make it yours.");
        head.right().add(new DeckButton("Back", Deck.Look.NORMAL, back).icon("arrowLeft").height(34).padX(15));
        add(head, BorderLayout.NORTH);

        // left: the nav card
        navList.setOpaque(false);
        navList.setLayout(new BoxLayout(navList, BoxLayout.Y_AXIS));
        JScrollPane navScroll = DeckScroll.of(navList);
        DeckCard nav = new DeckCard(new BorderLayout()) {
            @Override public Dimension getPreferredSize() {
                int page = LauncherSettings.this.getWidth();
                return new Dimension(page > 0 && page < 1060 ? 196 : 230, 200);
            }
        }.well().pad(4, 8, 8, 8);
        nav.add(navScroll, BorderLayout.CENTER);

        // right: the section cards
        stack.setLayout(new Stack(14));
        stack.setBorder(BorderFactory.createEmptyBorder(2, 2, 18, 10));
        stackScroll = DeckScroll.of(stack);

        JPanel body = new JPanel(new BorderLayout(18, 0));
        body.setOpaque(false);
        body.setBorder(BorderFactory.createEmptyBorder(18, Deck.PAD, 16, Deck.PAD - 8));
        body.add(nav, BorderLayout.WEST);
        body.add(stackScroll, BorderLayout.CENTER);
        add(body, BorderLayout.CENTER);
        showSection(start != null && sections.containsKey(start) ? start : "Appearance");
    }

    /** The section on screen (kept when the window rebuilds this page after a theme / font change). */
    String currentSection() { return current; }

    @Override public String footerHint() { return "Changes save at once and apply to this window right away."; }

    private void section(String name, Runnable render) { sections.put(name, render); }

    private static String[] info(String name) {
        for (String[] s : SECTIONS) if (s[0].equals(name)) return s;
        return new String[] {name, "Display", "gear", ""};
    }

    private void showSection(String selected) {
        current = selected;
        String[] info = info(selected);
        head.setTexts("Settings  \u00b7  " + info[1], selected, info[3]);
        navList.removeAll();
        String group = null;
        for (String[] s : SECTIONS) {
            if (!s[1].equals(group)) {
                group = s[1];
                navList.add(navGroup(group));
            }
            navList.add(new NavItem(s[0], s[2], s[0].equals(selected)));
            navList.add(Box.createVerticalStrut(2));
        }
        navList.add(Box.createVerticalGlue());
        navList.revalidate();
        navList.repaint();

        stack.removeAll();
        sections.get(selected).run();
        stack.revalidate();
        stack.repaint();
        SwingUtilities.invokeLater(() -> stackScroll.getVerticalScrollBar().setValue(0));
    }

    private static JComponent navGroup(String text) {
        DeckText label = new DeckText(text.toUpperCase(java.util.Locale.ROOT), Deck.mono(400, 10, .2f), Deck.muted());
        JPanel holder = new JPanel(new BorderLayout());
        holder.setOpaque(false);
        holder.setBorder(BorderFactory.createEmptyBorder(12, 12, 6, 12));
        holder.add(label);
        holder.setAlignmentX(LEFT_ALIGNMENT);
        holder.setMaximumSize(new Dimension(Integer.MAX_VALUE, holder.getPreferredSize().height));
        return holder;
    }

    /** A nav entry (.nav item): 32 high, round; the active one gets the lit violet face. */
    private final class NavItem extends JButton {
        private final String icon;
        private final boolean active;
        private final Hover hover;

        NavItem(String name, String icon, boolean active) {
            super(name);
            this.icon = icon;
            this.active = active;
            hover = new Hover(this);
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setOpaque(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setAlignmentX(LEFT_ALIGNMENT);
            addActionListener(e -> showSection(name));
            getAccessibleContext().setAccessibleName(name);
        }

        @Override public Font getFont() { return Deck.sans(active ? 500 : 400, 13.5f); }
        @Override public Dimension getPreferredSize() { return new Dimension(120, 34); }
        @Override public Dimension getMaximumSize() { return new Dimension(Integer.MAX_VALUE, 34); }
        @Override public Dimension getMinimumSize() { return new Dimension(40, 34); }

        @Override protected void paintComponent(Graphics graphics) {
            Graphics2D g = Deck.aa(graphics);
            int w = getWidth(), h = getHeight();
            float y = 1, bh = h - 2;
            Deck.pill(g, 0, y, w, bh, -1, active ? Deck.Look.ACTIVE : Deck.Look.PLAIN, hover.amount(), true);
            Color ink = active ? Color.WHITE : Deck.text2();
            DeckIcons.paint(g, icon, 13, (h - 15) / 2f, 15, ink, 1.6f);
            Font f = getFont();
            FontMetrics m = g.getFontMetrics(f);
            String t = getText();
            int room = w - 37 - 10;
            if (m.stringWidth(t) > room) {
                while (t.length() > 1 && m.stringWidth(t + "\u2026") > room) t = t.substring(0, t.length() - 1);
                t += "\u2026";
            }
            Deck.centredText(g, t, f, ink, 37, 0, h);
            if (com.krovex.launcher.ui.deck.Focus.ring(this)) {
                g.setColor(Deck.c(0xB3C4B5FD));
                g.draw(Deck.round(.5f, y + .5f, w - 1, bh - 1, bh / 2f));
            }
            g.dispose();
        }
    }

    // ------------------------------------------------------------------ sections

    private void appearance() {
        Card theme = card("palette", "Theme", "The colour of buttons, glow, panels and the title bar. Pick one and watch this window change.");
        JPanel themes = new JPanel(new GridLayout(0, 4, 12, 12));
        themes.setOpaque(false);
        List<String> names = new ArrayList<>(accents.isEmpty() ? Glass.THEMES.keySet() : accents.keySet());
        for (String name : names) themes.add(new ThemeCard(name, name.equals(Glass.theme())));
        theme.body(themes);

        Card font = card("type", "Font", "The text style used across the whole launcher.");
        Flow fonts = new Flow(7);
        for (String name : Glass.FONTS) fonts.add(new FontPill(name, name.equals(Glass.font())));
        font.body(fonts);

        card("grid", "Card tilt", "Cards turn toward your mouse and light up under it. Off keeps every card flat.")
                .control(toggle("Card tilt", TILT, true));

        Card same = card("link", "Match the game", "The launcher and the game each have their own theme and font. Pick matching ones if you like.");
        JPanel grid = new JPanel(new GridLayout(1, 0, 24, 0));
        grid.setOpaque(false);
        grid.add(labelled("Launcher theme now", new DeckChip(Glass.theme()).live()));
        grid.add(labelled("Cross-device sync", new DeckChip("This device only")));
        grid.add(labelled("Font now", new DeckChip(Glass.font())));
        same.body(grid);
    }

    private void features() {
        Card tabs = card("grid", "Instance tabs", "Choose which extra tabs an instance page shows.");
        tabs.rows(toggleRow("Files tab", "Browse the instance directory.", "tabs.files", true),
                toggleRow("Worlds tab", "Open the instance\u2019s saves folder.", "tabs.worlds", true),
                toggleRow("Servers tab", "Play straight on one of the instance\u2019s servers.", "tabs.servers", true),
                toggleRow("Screenshots tab", "Open the instance\u2019s screenshots folder.", "tabs.screenshots", false));
        card("user", "Skins", "Keep your skins, wear one and pick your cape. It is all on the Skins page.")
                .control(new DeckButton("Open Skins", Deck.Look.NORMAL, openSkins).height(34).padX(15));
    }

    private void behavior() {
        Card play = card("play", "While you play", "What the launcher does when Minecraft starts and stops.");
        play.rows(toggleRow("Minimize when Minecraft starts", "Keep the launcher out of the way while playing.", "behavior.minimize", false),
                toggleRow("Refocus when Minecraft closes", "Restore the launcher after a session ends.", "behavior.refocus", false));
        Card library = card("list", "Library", "How instances are listed.");
        library.rows(toggleRow("Compact library", "Use a single-column instance list.", "home.compact", false),
                toggleRow("Show play time", "Display total play time in the instance header.", "instance.playtime", true));
        Card window = card("window", "Window", "How the launcher window looks.");
        window.rows(toggleRow("Themed title bar", "The top bar follows the launcher theme. Off: the plain Windows title bar. Applies after a restart.",
                "window.themedTitleBar", true));
        mrpackCard();
    }

    /**
     * "Open .mrpack files with Krovex": registers the file type for this Windows user only (see MrpackOpen). The switch
     * shows what the registry really says (read off the event thread), not only the saved setting.
     */
    private void mrpackCard() {
        Card files = card("download", "Open .mrpack files with Krovex",
                "Double-click a modpack file in File Explorer and Krovex opens on its import screen. Only for your Windows account. "
                        + "Off puts back the app that opened these files before.");
        DeckText status = DeckText.wrap("", Deck.sans(400, 12.5f), Deck.text2(), 0);
        boolean[] quiet = {false};
        DeckSwitch[] holder = new DeckSwitch[1];
        holder[0] = new DeckSwitch(prefs.flag(MrpackOpen.KEY, false), on -> {
            if (quiet[0]) return;
            holder[0].setEnabled(false);
            status.setColour(Deck.text2());
            status.setText(on ? "Setting up..." : "Putting the old app back...");
            Thread worker = new Thread(() -> {
                String problem = on ? MrpackOpen.register(home) : MrpackOpen.unregister();
                String choice = problem == null && on ? MrpackOpen.userChoice() : null;
                SwingUtilities.invokeLater(() -> {
                    holder[0].setEnabled(true);
                    if (problem != null) {
                        quiet[0] = true;
                        holder[0].setSelected(!on);
                        quiet[0] = false;
                        problem(status, problem);
                        return;
                    }
                    save(MrpackOpen.KEY, Boolean.toString(on));
                    showMrpackState(status, on, choice);
                });
            }, "Krovex file type");
            worker.setDaemon(true);
            worker.start();
        });
        holder[0].getAccessibleContext().setAccessibleName("Open .mrpack files with Krovex");
        files.control(holder[0]);
        files.body(status);
        Thread check = new Thread(() -> {
            boolean on = MrpackOpen.registered();
            String choice = on ? MrpackOpen.userChoice() : null;
            SwingUtilities.invokeLater(() -> {
                if (holder[0].isSelected() != on) {
                    quiet[0] = true;
                    holder[0].setSelected(on);
                    quiet[0] = false;
                }
                showMrpackState(status, on, choice);
            });
        }, "Krovex file type check");
        check.setDaemon(true);
        check.start();
    }

    private static void showMrpackState(DeckText status, boolean on, String userChoice) {
        if (!on) {
            status.setColour(Deck.text2());
            status.setText("Off. .mrpack files open with whatever app Windows has for them.");
        } else if (userChoice != null) {
            problem(status, "Windows still opens .mrpack files with the app you picked before (\"" + userChoice + "\"). "
                    + "Right-click a .mrpack file, choose Open with > Choose another app, pick Krovex Launcher and tick Always.");
        } else {
            status.setColour(Deck.live());
            status.setText("On. Double-clicking a .mrpack opens it in Krovex.");
        }
    }

    private void language() {
        card("globe", "English (United States)", "Krovex currently ships with English launcher text.")
                .control(new DeckChip("Selected").icon("check").accent());
    }

    private void social() {
        card("friends", "Social services",
                "Friends works with the switch under Privacy. Shared-instance invites and blocking are not available yet.")
                .control(new DeckChip("Friends only"));
    }

    private void privacy() {
        Card never = card("lock", "What Krovex never collects", "No analytics, no ads, no advertising preferences.");
        never.rows(row("Telemetry", "Krovex does not collect launcher analytics.", new DeckChip("Disabled").caps()),
                row("Advertising", "Krovex does not serve ads or store advertising preferences.", new DeckChip("Disabled").caps()));
        // read by the game (Krovex Client mod, DiscordPresence) from launcher-settings.properties
        card("spark", "Discord Rich Presence", "Shows Krovex Client with the purple K logo on your Discord profile while you play.")
                .control(toggle("Discord Rich Presence", "discord.presence", true));
        // read by InstancePage (Content tab): at most one automatic check per instance every 30 minutes
        card("refresh", "Check Modrinth for mod updates automatically",
                "When you open an instance's Content tab, the launcher asks Modrinth if newer versions of your mods and packs exist. "
                        + "Only file hashes, the Minecraft version and the loader are sent. "
                        + "Off: nothing is sent until you press Check for updates.")
                .control(toggle("Check Modrinth for mod updates automatically", "updates.modrinth.auto", true));
        // read by FriendsCard (Home): no sign-in and no request happens while this is off
        card("friends", "Friends on the Home page",
                "Shows which of your Krovex friends are online and lets you join them. "
                        + "The launcher signs in to the Krovex server with your Minecraft account (checked by Mojang, your password and "
                        + "access token are never sent to Krovex) and reads your friends list about once a minute while Home is open.")
                .control(toggle("Friends on the Home page", FriendsCard.KEY, false));
    }

    private void profile() {
        MicrosoftAccount current = account.get();
        card("user", "Minecraft account", current == null ? "No active Minecraft account." : "Signed in as " + current.minecraftUsername() + ".")
                .control(current == null ? new DeckChip("None") : new DeckChip(current.minecraftUsername()).live());

        Path avatar = home.resolve("launcher-profile.png");
        Card picture = card("user", "Profile picture", "Visible in your local profile. Drop a PNG or JPEG on this card, or choose one.");
        JPanel row = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 0));
        row.setOpaque(false);
        JComponent image = new JComponent() {
            private final Image picture = Files.isRegularFile(avatar) ? new ImageIcon(avatar.toString()).getImage() : null;
            @Override public Dimension getPreferredSize() { return new Dimension(48, 48); }
            @Override protected void paintComponent(Graphics graphics) {
                Graphics2D g = Deck.aa(graphics);
                Shape clip = Deck.round(0, 0, 48, 48, 12);
                g.setColor(Deck.c(Deck.INPUT));
                g.fill(clip);
                if (picture != null) {
                    g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                    g.clip(clip);
                    g.drawImage(picture, 0, 0, 48, 48, null);
                    g.setClip(null);
                } else {
                    DeckIcons.paint(g, "user", 14, 14, 20, Deck.muted(), 1.6f);
                }
                g.setColor(Deck.line2());
                g.draw(Deck.round(.5f, .5f, 47, 47, 11.5f));
                g.dispose();
            }
        };
        DeckText imageDrop = new DeckText("Drop a PNG or JPEG here", Deck.sans(400, 12.5f), Deck.text2());
        row.add(image);
        row.add(imageDrop);
        row.add(new DeckButton("Choose image", Deck.Look.NORMAL,
                () -> com.krovex.launcher.ui.screens.ExplorerFiles.open(imageDrop::setText)).height(34));
        TransferHandler drop = com.krovex.launcher.ui.screens.ExplorerFiles.drop(files -> {
            if (files.size() != 1) {
                imageDrop.setText("Drop one PNG or JPEG.");
                return;
            }
            try {
                if (Files.size(files.getFirst().toPath()) > 5 * 1024 * 1024) throw new IOException("Choose an image under 5 MB.");
                try (var input = javax.imageio.ImageIO.createImageInputStream(files.getFirst())) {
                    var readers = javax.imageio.ImageIO.getImageReaders(input);
                    if (!readers.hasNext()) throw new IOException("Choose a PNG or JPEG image.");
                    var reader = readers.next();
                    try {
                        reader.setInput(input);
                        if (reader.getWidth(0) > 4096 || reader.getHeight(0) > 4096) {
                            throw new IOException("Image dimensions must be 4096 pixels or smaller.");
                        }
                        java.awt.image.BufferedImage original = reader.read(0);
                        var thumbnail = new java.awt.image.BufferedImage(48, 48, java.awt.image.BufferedImage.TYPE_INT_ARGB);
                        Graphics2D graphics = thumbnail.createGraphics();
                        double scale = 48.0 / Math.max(original.getWidth(), original.getHeight());
                        int width = Math.max(1, (int) (original.getWidth() * scale));
                        int height = Math.max(1, (int) (original.getHeight() * scale));
                        graphics.drawImage(original, (48 - width) / 2, (48 - height) / 2, width, height, null);
                        graphics.dispose();
                        Files.createDirectories(home);
                        javax.imageio.ImageIO.write(thumbnail, "png", avatar.toFile());
                    } finally {
                        reader.dispose();
                    }
                }
                showSection("Profile");
            } catch (IOException error) {
                DeckAlert.show(this, "Profile picture", error.getMessage(), true);
            }
        });
        picture.setTransferHandler(drop);
        row.setTransferHandler(drop);
        imageDrop.setTransferHandler(drop);
        image.setTransferHandler(drop);
        if (Files.isRegularFile(avatar)) row.add(new DeckButton("Remove image", Deck.Look.NORMAL, () -> {
            try {
                Files.deleteIfExists(avatar);
                showSection("Profile");
            } catch (IOException error) {
                DeckAlert.show(this, "Profile picture", error.getMessage(), true);
            }
        }).height(34));
        picture.body(row);

        Card details = card("type", "Profile details", "A local launcher name and bio, stored on this device.");
        DeckField name = new DeckField("Display name", false).width(240).height(36);
        name.setText(prefs.text("profile.name", ""));
        DeckField bio = new DeckField("Up to 160 characters", false).width(240).height(36);
        bio.setText(prefs.text("profile.bio", ""));
        DeckText status = new DeckText("", Deck.sans(400, 12.5f), Deck.text2());
        details.rows(row("Display name", "A local launcher profile name.", name),
                row("Bio", "A local launcher bio of up to 160 characters.", bio),
                actions(status,
                        new DeckButton("Refresh", Deck.Look.NORMAL, () -> showSection("Profile")).height(34),
                        new DeckButton("Save profile", Deck.Look.PRIMARY, () -> {
                            if (bio.getText().length() > 160) {
                                problem(status, "Bio must be 160 characters or fewer.");
                                return;
                            }
                            if (save(Map.of("profile.name", name.getText().strip(), "profile.bio", bio.getText()))) saved(status);
                        }).height(34).padX(18)));
    }

    private void javaSettings() {
        Card java = card("cpu", "Java and memory", "Defaults for newly created instances. Leave the Java path blank to detect Java automatically.");
        DeckField path = new DeckField("Detect automatically", false).width(320).height(36);
        path.setText(prefs.text("java.path", ""));
        DeckStepper minimum = new DeckStepper(prefs.integer("memory.min", 512), 256, 65536, 256, "Minimum memory");
        DeckStepper maximum = new DeckStepper(prefs.integer("memory.max", 4096), 256, 65536, 256, "Maximum memory");
        DeckText status = new DeckText("", Deck.sans(400, 12.5f), Deck.text2());
        java.rows(row("Java executable", "An absolute path to java.exe or javaw.exe.", path),
                row("Minimum memory (MB)", "For newly created instances.", minimum),
                row("Maximum memory (MB)", "For newly created instances.", maximum),
                actions(status, new DeckButton("Save defaults", Deck.Look.PRIMARY, () -> {
                    String executable = path.getText().strip();
                    try {
                        if (!executable.isEmpty() && (!Path.of(executable).isAbsolute() || !Files.isRegularFile(Path.of(executable)))) {
                            problem(status, "Enter an absolute path to the Java executable.");
                            return;
                        }
                    } catch (InvalidPathException error) {
                        problem(status, "The Java path is invalid.");
                        return;
                    }
                    if (minimum.value() > maximum.value()) {
                        problem(status, "Minimum memory must be at most the maximum.");
                        return;
                    }
                    if (save(Map.of("java.path", executable, "memory.min", Integer.toString(minimum.value()),
                            "memory.max", Integer.toString(maximum.value())))) saved(status);
                }).height(34).padX(18)));
    }

    private void gameWindow() {
        Card window = card("window", "Game window", "The window size new instances start with.");
        DeckStepper width = new DeckStepper(prefs.integer("window.width", 1280), 320, 8192, 16, "Default width");
        DeckStepper height = new DeckStepper(prefs.integer("window.height", 720), 240, 8192, 16, "Default height");
        DeckSwitch full = new DeckSwitch(prefs.flag("window.fullscreen", false), null);
        full.getAccessibleContext().setAccessibleName("Full screen");
        DeckText status = new DeckText("", Deck.sans(400, 12.5f), Deck.text2());
        window.rows(row("Default width", "In pixels.", width),
                row("Default height", "In pixels.", height),
                row("Full screen", "Start new instances in full screen.", full),
                actions(status, new DeckButton("Save defaults", Deck.Look.PRIMARY, () -> {
                    if (save(Map.of("window.width", Integer.toString(width.value()), "window.height", Integer.toString(height.value()),
                            "window.fullscreen", Boolean.toString(full.isSelected())))) saved(status);
                }).height(34).padX(18)));
    }

    private void launchHooks() {
        Card hooks = card("hook", "Launch hooks", "Use absolute executable paths. Leave blank to disable a hook.");
        DeckField before = new DeckField("No hook", false).width(320).height(36);
        before.setText(prefs.text("hook.before", ""));
        DeckField after = new DeckField("No hook", false).width(320).height(36);
        after.setText(prefs.text("hook.after", ""));
        DeckText status = new DeckText("", Deck.sans(400, 12.5f), Deck.text2());
        hooks.rows(row("Before launch", "Waits for this executable before starting Minecraft.", before),
                row("After exit", "Starts this executable when Minecraft closes.", after),
                actions(status, new DeckButton("Save hooks", Deck.Look.PRIMARY, () -> {
                    String pre = before.getText().strip();
                    String post = after.getText().strip();
                    try {
                        for (String value : List.of(pre, post)) {
                            if (value.isBlank()) continue;
                            Path executable = Path.of(value);
                            if (!executable.isAbsolute() || !Files.isRegularFile(executable)) {
                                throw new IOException("Enter an absolute path to an existing executable.");
                            }
                        }
                        if (save(Map.of("hook.before", pre, "hook.after", post))) saved(status);
                    } catch (IOException | InvalidPathException error) {
                        problem(status, error.getMessage());
                    }
                }).height(34).padX(18)));
    }

    // ------------------------------------------------------------------ saving

    private DeckSwitch toggle(String title, String key, boolean fallback) {
        boolean[] reverting = {false};
        DeckSwitch[] holder = new DeckSwitch[1];
        holder[0] = new DeckSwitch(prefs.flag(key, fallback), on -> {
            if (reverting[0]) return;
            if (!save(key, Boolean.toString(on))) {
                reverting[0] = true;
                holder[0].setSelected(!on);
                reverting[0] = false;
            } else if (key.equals(TILT)) {                       // takes effect at once, on this page too
                com.krovex.launcher.ui.deck.Tilt.setEnabled(on);
                repaint();
            }
        });
        holder[0].getAccessibleContext().setAccessibleName(title);
        return holder[0];
    }

    private JComponent toggleRow(String title, String description, String key, boolean fallback) {
        return row(title, description, toggle(title, key, fallback));
    }

    private boolean save(String key, String value) { return save(Map.of(key, value)); }
    private boolean save(Map<String, String> values) {
        Properties changes = new Properties();
        changes.putAll(values);
        try {
            prefs.save(changes);
            changed.run();
            return true;
        } catch (IOException error) {
            DeckAlert.show(this, "Settings could not be saved", error.getMessage(), true);
            return false;
        }
    }

    private static void problem(DeckText status, String message) {
        status.setColour(Deck.warn());
        status.setText(message);
    }

    private static void saved(DeckText status) {
        status.setColour(Deck.live());
        status.setText("Saved.");
    }

    // ------------------------------------------------------------------ cards and rows

    private Card card(String icon, String title, String description) {
        Card card = new Card(icon, title, description);
        stack.add(card);
        return card;
    }

    /** A section card (More > Menus style): tile, title, description; optional control on the right, optional body. */
    private static final class Card extends DeckCard {
        private final JPanel header = new JPanel(new BorderLayout(14, 0));

        Card(String icon, String title, String description) {
            super(new BorderLayout());
            pad(18, 20, 18, 20);
            header.setOpaque(false);
            JPanel tile = new JPanel(new BorderLayout());
            tile.setOpaque(false);
            tile.add(new DeckTile(38, 10, icon), BorderLayout.NORTH);
            header.add(tile, BorderLayout.WEST);
            JPanel text = new JPanel();
            text.setOpaque(false);
            text.setLayout(new BoxLayout(text, BoxLayout.Y_AXIS));
            text.setBorder(BorderFactory.createEmptyBorder(0, 0, 0, 0));
            DeckText name = DeckText.wrap(title, Deck.sans(500, 16, -.025f), Color.WHITE, 2);
            name.setAlignmentX(LEFT_ALIGNMENT);
            text.add(name);
            if (description != null && !description.isBlank()) {
                text.add(Box.createVerticalStrut(2));
                DeckText sub = DeckText.wrap(description, Deck.sans(400, 13), Deck.text2(), 0).lineGap(1.5f);
                sub.setAlignmentX(LEFT_ALIGNMENT);
                text.add(sub);
            }
            header.add(text, BorderLayout.CENTER);
            add(header, BorderLayout.NORTH);
        }

        Card control(JComponent control) {
            JPanel holder = new JPanel(new GridBagLayout());
            holder.setOpaque(false);
            holder.add(control);
            header.add(holder, BorderLayout.EAST);
            return this;
        }

        /** The content under the hairline. */
        Card body(JComponent content) {
            JPanel holder = new JPanel(new BorderLayout()) {
                @Override protected void paintComponent(Graphics graphics) {
                    Graphics2D g = Deck.aa(graphics);
                    Deck.divider(g, 0, 16, getWidth());
                    g.dispose();
                }
            };
            holder.setOpaque(false);
            holder.setBorder(BorderFactory.createEmptyBorder(31, 0, 0, 0));
            holder.add(content);
            add(holder, BorderLayout.CENTER);
            return this;
        }

        /** Rows under the hairline, with hairlines between them. */
        Card rows(JComponent... rows) {
            JPanel list = new JPanel(new Stack(0));
            list.setOpaque(false);
            for (int i = 0; i < rows.length; i++) {
                if (i > 0 && rows[i] instanceof Row row) row.line = true;
                list.add(rows[i]);
            }
            return body(list);
        }

        @Override public Dimension getMaximumSize() { return new Dimension(Integer.MAX_VALUE, getPreferredSize().height); }
    }

    private static JComponent row(String title, String description, JComponent control) {
        return new Row(title, description, control);
    }

    /** Status text on the left, buttons on the right (the save line of a card). */
    private static JComponent actions(DeckText status, JComponent... buttons) {
        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        right.setOpaque(false);
        for (JComponent b : buttons) right.add(b);
        Row row = new Row("", "", right);
        row.status(status);
        return row;
    }

    /** A labelled cell (the design's .lbl over a value). */
    private static JComponent labelled(String label, JComponent value) {
        JPanel cell = new JPanel(new BorderLayout(0, 8));
        cell.setOpaque(false);
        cell.add(new DeckText(label, Deck.sans(400, 12.5f), Deck.text2()), BorderLayout.NORTH);
        JPanel holder = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        holder.setOpaque(false);
        holder.add(value);
        cell.add(holder, BorderLayout.CENTER);
        return cell;
    }

    /**
     * A settings row: title + wrapped description on the left, the control on the right (under the text when the card is
     * too narrow for both). {@code line} draws the hairline above it.
     */
    private static final class Row extends com.krovex.launcher.ui.deck.TiltPanel {
        private static final int GAP = 16, TEXT_MIN = 180, PAD = 12;
        private final DeckText title, sub;
        private DeckText status;
        private final JComponent control;
        boolean line;

        Row(String titleText, String description, JComponent control) {
            super(null);
            steady();
            setOpaque(false);
            title = titleText.isBlank() ? null : DeckText.wrap(titleText, Deck.sans(500, 13.5f), Color.WHITE, 2);
            sub = description.isBlank() ? null : DeckText.wrap(description, Deck.sans(400, 12.5f), Deck.text2(), 0).lineGap(1.45f);
            this.control = control;
            if (title != null) add(title);
            if (sub != null) add(sub);
            if (control != null) add(control);
        }

        void status(DeckText status) {
            this.status = status;
            add(status);
        }

        private boolean hasText() { return title != null || sub != null || status != null; }

        private int textHeight(int width) {
            int h = 0;
            if (title != null) h += wrapHeight(title, width);
            if (sub != null) h += (title != null ? 3 : 0) + wrapHeight(sub, width);
            if (status != null) h = Math.max(h, status.getPreferredSize().height);
            return h;
        }

        private static int wrapHeight(DeckText text, int width) {
            if (text.getWidth() != width) text.setSize(width, Math.max(1, text.getHeight()));
            return text.getPreferredSize().height;
        }

        private boolean side(int width) {
            if (control == null || !hasText()) return true;
            return width - control.getPreferredSize().width - GAP >= TEXT_MIN || status != null;
        }

        private int heightFor(int width) {
            Dimension c = control == null ? new Dimension(0, 0) : control.getPreferredSize();
            if (side(width)) {
                int textW = Math.max(40, width - (control == null ? 0 : c.width + GAP));
                return Math.max(c.height, hasText() ? textHeight(textW) : 0) + PAD * 2;
            }
            return textHeight(width) + 8 + c.height + PAD * 2;
        }

        @Override public Dimension getPreferredSize() {
            int w = getWidth() > 0 ? getWidth() : 520;
            return new Dimension(w, heightFor(w));
        }

        @Override public void doLayout() {
            int w = getWidth(), h = getHeight();
            Dimension c = control == null ? new Dimension(0, 0) : control.getPreferredSize();
            boolean side = side(w);
            int textW = side ? Math.max(40, w - (control == null ? 0 : c.width + GAP)) : w;
            int textH = textHeight(textW);
            int y = side ? (h - textH) / 2 : PAD;
            if (title != null) {
                int th = wrapHeight(title, textW);
                title.setBounds(0, y, textW, th);
                y += th + 3;
            }
            if (sub != null) {
                int sh = wrapHeight(sub, textW);
                sub.setBounds(0, y, textW, sh);
                y += sh;
            }
            if (status != null) {
                int sh = status.getPreferredSize().height;
                status.setBounds(0, (h - sh) / 2, textW, sh);
            }
            if (control != null) {
                if (side) control.setBounds(w - c.width, (h - c.height) / 2, c.width, c.height);
                else control.setBounds(0, h - PAD - c.height, Math.min(c.width, w), c.height);
            }
        }

        @Override protected void paintComponent(Graphics graphics) {
            if (!line) return;
            Graphics2D g = Deck.aa(graphics);
            Deck.divider(g, 0, 0, getWidth());
            g.dispose();
        }
    }

    // ------------------------------------------------------------------ pickers

    /** A theme card (.theme): swatch strip, name, check when selected; lavender border + ring when on. */
    private final class ThemeCard extends JButton {
        private final String name;
        private final boolean active;
        private final Hover hover;

        ThemeCard(String name, boolean active) {
            super(name);
            this.name = name;
            this.active = active;
            hover = new Hover(this);
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setOpaque(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            addActionListener(e -> { if (!name.equals(Glass.theme())) setAccent.accept(name); });
            getAccessibleContext().setAccessibleName("Theme " + name);
        }

        @Override public Dimension getPreferredSize() { return new Dimension(150, 88); }

        private int[] swatch() {
            return switch (name) {
                case "Krovex Purple" -> new int[] {0xFFC4B5FD, 0xFF7C3AED};
                case "Krovex Green" -> new int[] {0xFFBEF264, 0xFF4D7C0F};
                case "Black" -> new int[] {0xFF3A3A44, 0xFF0A0A0F};
                case "Nightfall" -> new int[] {0xFFA78BFA, 0xFF0D0E19};
                default -> {
                    Glass.Look look = Glass.LOOKS.get(name);
                    if (look != null) yield new int[] {look.light(), look.dark()};
                    Color c = accents.getOrDefault(name, Glass.raw(Glass.THEME_DOTS.getOrDefault(name, Glass.ACCENT)));
                    yield new int[] {c.brighter().getRGB(), c.getRGB()};
                }
            };
        }

        @Override protected void paintComponent(Graphics graphics) {
            Graphics2D g = Deck.aa(graphics);
            float x = 3, y = 3, w = getWidth() - 6, h = getHeight() - 6, r = 14;
            if (active) {
                g.setColor(Deck.c(0x597C3AED));
                g.setStroke(new BasicStroke(3f));
                g.draw(Deck.round(x - 1.5f, y - 1.5f, w + 3, h + 3, r + 1.5f));
                g.setStroke(new BasicStroke(1f));
            }
            g.setColor(Deck.c(0x6B090812));
            g.fill(Deck.round(x, y, w, h, r));
            if (hover.amount() > .01f) {
                g.setColor(new Color(255, 255, 255, Math.round(14 * hover.amount())));
                g.fill(Deck.round(x, y, w, h, r));
            }
            g.setColor(active ? Deck.c(0xBFC4B5FD) : Deck.line2());
            g.draw(Deck.round(x + .5f, y + .5f, w - 1, h - 1, r - .5f));
            int[] s = swatch();
            g.setPaint(new GradientPaint(x + 12, 0, Glass.raw(s[0]), x + w - 12, 0, Glass.raw(s[1])));
            g.fill(Deck.round(x + 12, y + 12, w - 24, 30, 9));
            g.setColor(new Color(255, 255, 255, 36));
            g.draw(Deck.round(x + 12.5f, y + 12.5f, w - 25, 29, 8.5f));
            Font f = Deck.sans(500, 13);
            FontMetrics m = g.getFontMetrics(f);
            String shown = name;
            int room = (int) w - 24 - (active ? 22 : 0);
            if (m.stringWidth(shown) > room) {
                while (shown.length() > 1 && m.stringWidth(shown + "\u2026") > room) shown = shown.substring(0, shown.length() - 1);
                shown += "\u2026";
            }
            Deck.centredText(g, shown, f, Color.WHITE, x + 12, y + 48, h - 54);
            if (active) DeckIcons.paint(g, "check", x + w - 12 - 14, y + 48 + (h - 54 - 14) / 2f, 14, Deck.c(Deck.L1), 1.8f);
            if (com.krovex.launcher.ui.deck.Focus.ring(this)) {
                g.setColor(Deck.c(0xB3C4B5FD));
                g.draw(Deck.round(x + 1.5f, y + 1.5f, w - 3, h - 3, r - 1.5f));
            }
            g.dispose();
        }
    }

    /** A font pill (.pill / .pill.on), its name written in its own font. */
    private final class FontPill extends JButton {
        private final boolean active;
        private final Hover hover;
        private final Font own;

        FontPill(String name, boolean active) {
            super(name);
            this.active = active;
            own = ownFont(name);
            hover = new Hover(this);
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setOpaque(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            addActionListener(e -> { if (!name.equals(Glass.font())) setFont.accept(name); });
            getAccessibleContext().setAccessibleName("Font " + name);
        }

        @Override public Dimension getPreferredSize() {
            return new Dimension(getFontMetrics(own).stringWidth(getText()) + 26, 30);
        }

        @Override protected void paintComponent(Graphics graphics) {
            Graphics2D g = Deck.aa(graphics);
            float h = 28, y = (getHeight() - h) / 2f;
            Deck.pill(g, 0, y, getWidth(), h, -1, active ? Deck.Look.ACTIVE : Deck.Look.NORMAL, hover.amount(), true);
            g.setFont(own);
            FontMetrics m = g.getFontMetrics();
            g.setColor(active ? Color.WHITE : Deck.text2());
            g.drawString(getText(), (getWidth() - m.stringWidth(getText())) / 2f, y + (h - m.getHeight()) / 2f + m.getAscent());
            if (com.krovex.launcher.ui.deck.Focus.ring(this)) {
                g.setColor(Deck.c(0xB3C4B5FD));
                g.draw(Deck.round(.5f, y + .5f, getWidth() - 1, h - 1, h / 2f));
            }
            g.dispose();
        }
    }

    private static final Map<String, Font> OWN_FONTS = new ConcurrentHashMap<>();

    /**
     * The regular cut of {@code family} at 12.5 px, loaded straight from the bundled file for the picker label only (not
     * registered, so the launcher's own font is untouched). Falls back to the current body font.
     */
    private static Font ownFont(String family) {
        return OWN_FONTS.computeIfAbsent(family, name -> {
            String key = switch (name) {
                case "Baloo" -> "baloo2";
                case "Press Start 2P" -> "pressstart2p";
                default -> name.toLowerCase(java.util.Locale.ROOT).replace(' ', '_');
            };
            for (String cut : new String[] {"_regular", "_bold"}) {
                try (InputStream in = LauncherSettings.class.getResourceAsStream("/assets/fonts/" + key + cut + ".ttf")) {
                    if (in != null) {
                        float size = name.equals("Press Start 2P") ? 9f : 12.5f;
                        return Font.createFont(Font.TRUETYPE_FONT, in).deriveFont(Font.PLAIN, size);
                    }
                } catch (Exception ignored) { }
            }
            return Glass.body(false, 12.5f);
        });
    }

    // ------------------------------------------------------------------ layout pieces

    /** Vertical stack with a gap; each child gets the full width and its preferred height at that width. */
    private static final class Stack implements LayoutManager {
        private final int gap;
        Stack(int gap) { this.gap = gap; }

        private static int width(Container target) {
            int w = target.getWidth();
            if (w <= 0 && target.getParent() instanceof JViewport viewport) w = viewport.getWidth();
            if (w <= 0) w = 640;
            Insets in = target.getInsets();
            return Math.max(1, w - in.left - in.right);
        }

        private static int height(Component child, int width) {
            if (child.getWidth() != width) child.setSize(width, Math.max(1, child.getHeight()));
            for (int pass = 0; pass < 2; pass++) if (child instanceof Container c) layoutTree(c);
            return child.getPreferredSize().height;
        }

        /** Lays a subtree out at its current widths, so wrapped text inside knows how wide it is. */
        private static void layoutTree(Container c) {
            c.doLayout();
            for (Component k : c.getComponents()) if (k instanceof Container kc && !(k instanceof JScrollPane)) layoutTree(kc);
        }

        @Override public Dimension preferredLayoutSize(Container target) {
            int w = width(target), h = 0, n = 0;
            for (Component child : target.getComponents()) {
                if (!child.isVisible()) continue;
                h += height(child, w) + (n++ > 0 ? gap : 0);
            }
            Insets in = target.getInsets();
            return new Dimension(w + in.left + in.right, h + in.top + in.bottom);
        }

        @Override public Dimension minimumLayoutSize(Container target) { return new Dimension(1, preferredLayoutSize(target).height); }

        @Override public void layoutContainer(Container target) {
            Insets in = target.getInsets();
            int w = Math.max(1, target.getWidth() - in.left - in.right), y = in.top;
            for (Component child : target.getComponents()) {
                if (!child.isVisible()) continue;
                int h = height(child, w);
                child.setBounds(in.left, y, w, h);
                y += h + gap;
            }
        }

        @Override public void addLayoutComponent(String name, Component comp) { }
        @Override public void removeLayoutComponent(Component comp) { }
    }

    /** Children left to right, wrapping onto new lines (the font pills). */
    private static final class Flow extends JPanel {
        private final int gap;

        Flow(int gap) {
            super(null);
            this.gap = gap;
            setOpaque(false);
        }

        private int flow(int width, boolean place) {
            int inner = Math.max(1, width);
            int x = 0, y = 0, lineH = 0;
            for (Component child : getComponents()) {
                Dimension d = child.getPreferredSize();
                int w = Math.min(d.width, inner);
                if (x > 0 && x + w > inner) {
                    y += lineH + gap;
                    x = 0;
                    lineH = 0;
                }
                if (place) child.setBounds(x, y, w, d.height);
                x += w + gap;
                lineH = Math.max(lineH, d.height);
            }
            return y + lineH;
        }

        @Override public Dimension getPreferredSize() {
            int w = getWidth() > 0 ? getWidth() : 600;
            return new Dimension(w, flow(w, false));
        }

        @Override public Dimension getMinimumSize() { return new Dimension(1, 1); }
        @Override public void doLayout() { flow(getWidth(), true); }
    }
}
