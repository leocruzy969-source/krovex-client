package com.krovex.launcher.ui;

import com.krovex.launcher.model.MicrosoftAccount;
import java.awt.*;
import java.awt.font.TextAttribute;
import java.awt.geom.RoundRectangle2D;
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
 * Launcher settings in the purple glass look (design/launcher-redesign/LauncherSettingsNew.dc.html): a dark glass section
 * list on the left (DISPLAY / ACCOUNT / INSTANCE DEFAULTS), a big dark glass panel on the right with the
 * "LAUNCHER SETTINGS" eyebrow, the section title in the heading font, Back, and glass rows (title, wrapped sub line,
 * control on the right, or below the text when the window is too narrow).
 */
final class LauncherSettings extends JPanel {
    private final LauncherPreferences prefs;
    private final Path home;
    private final Map<String, Color> accents;
    private final Consumer<String> setAccent;
    /** Font setter (Settings > Appearance > Font); the theme setter is {@link #setAccent}. */
    private final Consumer<String> setFont;
    private String current = "Appearance";
    private final Supplier<MicrosoftAccount> account;
    private final Runnable changed;
    private final Runnable back;
    private final JPanel navigation = new Track();
    private final JPanel body;
    private final Map<String, Runnable> sections = new LinkedHashMap<>();
    private JPanel form;
    private JPanel header;

    /**
     * @param accents  theme name -> swatch colour (Glass.THEMES), shown as the Theme picker
     * @param setAccent saves and applies a theme
     * @param setFont  saves and applies a font (Glass.FONTS)
     * @param start    section to open (null = Appearance); the window reopens the same section after a live restyle
     */
    LauncherSettings(LauncherPreferences prefs, Path home, Map<String, Color> accents,
                     Consumer<String> setAccent, Consumer<String> setFont, Supplier<MicrosoftAccount> account,
                     Runnable changed, Runnable back, String start) {
        super(new BorderLayout(16, 0));
        this.prefs = prefs;
        this.home = home;
        this.accents = accents;
        this.setAccent = setAccent;
        this.setFont = setFont;
        this.account = account;
        this.changed = changed;
        this.back = back;
        setOpaque(false);
        setBorder(BorderFactory.createEmptyBorder(4, 4, 16, 16));
        navigation.setLayout(new BoxLayout(navigation, BoxLayout.Y_AXIS));
        navigation.setOpaque(false);
        section("Appearance", this::appearance);
        section("Features", this::features);
        section("Behavior", this::behavior);
        section("Language", () -> row("English (United States)",
                "Krovex currently ships with English launcher text.", LauncherControls.checkBadge()));
        section("Profile", this::profile);
        section("Social", () -> row("Social services",
                "Friends, shared-instance invites, hosting invites, and blocked users need a Krovex account service.",
                softChip("Needs sign-in")));
        section("Privacy", () -> {
            row("Telemetry", "Krovex does not collect launcher analytics.", softChip("Disabled"));
            row("Advertising", "Krovex does not serve ads or store advertising preferences.", softChip("Disabled"));
            // read by the game (Krovex Client mod, DiscordPresence) from launcher-settings.properties
            toggle("Discord Rich Presence", "Shows Krovex Client with the purple K logo on your Discord profile while you play.",
                    "discord.presence", true);
            // read by InstancePage (Content tab): at most one automatic check per instance every 30 minutes
            toggle("Check Modrinth for mod updates automatically",
                    "When you open an instance's Content tab, the launcher asks Modrinth if newer versions of your mods and packs exist. "
                            + "Only file hashes, the Minecraft version and the loader are sent. "
                            + "Off: nothing is sent until you press Check for updates.",
                    "updates.modrinth.auto", true);
            // read by FriendsCard (Home): no sign-in and no request happens while this is off
            toggle("Friends on the Home page",
                    "Shows which of your Krovex friends are online and lets you join them. "
                            + "The launcher signs in to the Krovex server with your Minecraft account (checked by Mojang, your password and "
                            + "access token are never sent to Krovex) and reads your friends list about once a minute while Home is open.",
                    FriendsCard.KEY, false);
        });
        section("Java and memory", this::javaSettings);
        section("Game window", this::gameWindow);
        section("Launch hooks", this::launchHooks);

        // left: the dark glass section list
        JScrollPane railScroll = clearScroll(navigation);
        JPanel rail = new JPanel(new BorderLayout()) {
            @Override protected void paintComponent(Graphics graphics) {
                Graphics2D g = Glass.aa(graphics);
                Glass.glass(g, 0, 0, getWidth(), getHeight(), 26, true, false);
                g.dispose();
            }
            @Override public Dimension getPreferredSize() {
                int parent = LauncherSettings.this.getWidth();
                int w = parent <= 0 ? 250 : Math.max(190, Math.min(250, Math.round(parent * .22f)));
                return new Dimension(w, 300);
            }
        };
        rail.setOpaque(false);
        rail.setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));
        rail.add(railScroll, BorderLayout.CENTER);
        add(rail, BorderLayout.WEST);

        // right: the big dark glass panel
        body = new JPanel(new BorderLayout(0, 14)) {
            @Override protected void paintComponent(Graphics graphics) {
                Graphics2D g = Glass.aa(graphics);
                Glass.glass(g, 0, 0, getWidth(), getHeight(), 30, true, false);
                g.dispose();
            }
        };
        body.setOpaque(false);
        body.setBorder(BorderFactory.createEmptyBorder(24, 26, 20, 20));
        add(body, BorderLayout.CENTER);
        showSection(start != null && sections.containsKey(start) ? start : "Appearance");
    }

    /** The section on screen (kept when the window rebuilds this page after a theme / font change). */
    String currentSection() { return current; }

    private void section(String name, Runnable render) { sections.put(name, render); }

    private void showSection(String selected) {
        current = selected;
        navigation.removeAll();
        for (var section : sections.entrySet()) {
            String name = section.getKey();
            String group = switch (name) { case "Appearance" -> "DISPLAY"; case "Profile" -> "ACCOUNT";
                case "Java and memory" -> "INSTANCE DEFAULTS"; default -> ""; };
            if (!group.isEmpty()) navigation.add(category(group));
            navigation.add(sectionButton(name, name.equals(selected)));
            navigation.add(Box.createVerticalStrut(2));
        }
        navigation.add(Box.createVerticalGlue());

        // header: eyebrow + title (heading font) on the left, Back on the right
        JPanel heading = new JPanel();
        heading.setOpaque(false);
        heading.setLayout(new BoxLayout(heading, BoxLayout.Y_AXIS));
        JLabel eyebrow = label("LAUNCHER SETTINGS", Glass.body(true, 12).deriveFont(Map.of(TextAttribute.TRACKING, .12f)), Glass.sub());
        JLabel title = label(selected, Glass.head(false, 26), Glass.ink());
        title.setBorder(BorderFactory.createEmptyBorder(4, 0, 0, 0));
        heading.add(eyebrow);
        heading.add(title);
        JButton backButton = LauncherStyle.button("← Back", false, back);
        backButton.setFont(Glass.body(true, 14));
        backButton.setBorder(BorderFactory.createEmptyBorder(0, 14, 0, 14));
        backButton.setPreferredSize(new Dimension(Math.max(100, backButton.getPreferredSize().width), 40));
        JPanel backHolder = new JPanel(new GridBagLayout());
        backHolder.setOpaque(false);
        backHolder.add(backButton);
        header = new JPanel(new BorderLayout(12, 0));
        header.setOpaque(false);
        header.add(heading, BorderLayout.CENTER);
        header.add(backHolder, BorderLayout.EAST);

        form = new Track();
        form.setOpaque(false);
        form.setLayout(new Stack(10));
        form.setBorder(BorderFactory.createEmptyBorder(0, 0, 4, 8));
        sections.get(selected).run();
        JScrollPane scroll = clearScroll(form);
        body.removeAll();
        body.add(header, BorderLayout.NORTH);
        body.add(scroll, BorderLayout.CENTER);
        revalidate();
        repaint();
    }

    /** Category label (.cat): 11px, wide letter spacing, muted. */
    private static JComponent category(String text) {
        JLabel label = label(text, Glass.body(true, 11).deriveFont(Map.of(TextAttribute.TRACKING, .14f)), Glass.muted());
        label.setBorder(BorderFactory.createEmptyBorder(10, 12, 4, 12));
        label.setMaximumSize(new Dimension(Integer.MAX_VALUE, label.getPreferredSize().height));
        return label;
    }

    /** A section entry (.sn / .sn.on): 40px, radius 12, the selected face when active, soft hover otherwise. */
    private JButton sectionButton(String name, boolean active) {
        Hover[] hover = new Hover[1];
        JButton button = new JButton(name) {
            @Override protected void paintComponent(Graphics graphics) {
                Graphics2D g = Glass.aa(graphics);
                if (active) Glass.selected(g, 0, 0, getWidth(), getHeight(), 12);
                else if (hover[0] != null && hover[0].amount() > 0.01f) {
                    g.setColor(new Color(255, 255, 255, Math.round(18 * hover[0].amount())));
                    g.fill(new RoundRectangle2D.Float(0, 0, getWidth(), getHeight(), 24, 24));
                }
                g.dispose();
                setForeground(active ? Glass.ink() : Glass.text());
                super.paintComponent(graphics);
            }
        };
        hover[0] = new Hover(button);
        button.setContentAreaFilled(false);
        button.setBorderPainted(false);
        button.setFocusPainted(false);
        button.setOpaque(false);
        button.setRolloverEnabled(true);
        button.setFont(Glass.body(true, 13.5f));
        button.setBorder(BorderFactory.createEmptyBorder(0, 14, 0, 10));
        button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        button.addActionListener(event -> showSection(name));
        button.setAlignmentX(LEFT_ALIGNMENT);
        button.setHorizontalAlignment(SwingConstants.LEFT);
        button.setPreferredSize(new Dimension(120, 40));
        button.setMinimumSize(new Dimension(40, 40));
        button.setMaximumSize(new Dimension(Integer.MAX_VALUE, 40));
        return button;
    }

    // ------------------------------------------------------------------ sections

    private void appearance() {
        row("Theme", "The colour of buttons, glow and selected items. Pick one and watch this window change.", null);
        Flow themes = new Flow(2, true, new Insets(10, 14, 10, 14));
        List<String> names = new ArrayList<>(accents.isEmpty() ? Glass.THEMES.keySet() : accents.keySet());
        for (String name : names) {
            Color dot = accents.getOrDefault(name, Glass.raw(Glass.THEME_DOTS.getOrDefault(name, Glass.ACCENT)));
            themes.add(themeButton(name, dot, name.equals(Glass.theme())));
        }
        put(themes);
        row("Font", "The text style used across the whole launcher.", null);
        Flow fonts = new Flow(10, true, new Insets(14, 18, 14, 18));
        for (String name : Glass.FONTS) fonts.add(fontButton(name, name.equals(Glass.font())));
        put(fonts);
        row("Same as the client", "Krovex Client and the launcher share one look. Pick the same theme and font in the client menu.",
                LauncherStyle.chip("Krovex Purple default"));
        information("Cross-device sync", "Appearance preferences are stored on this device.");
    }

    private void features() {
        toggle("Show Files tab", "Browse the instance directory.", "tabs.files", true);
        toggle("Show Worlds tab", "Open the instance’s saves folder.", "tabs.worlds", true);
        toggle("Show Screenshots tab", "Open the instance’s screenshots folder.", "tabs.screenshots", false);
        toggle("Screenshots shortcut", "Add a sidebar shortcut to screenshot folders for all instances.", "sidebar.screenshots", false);
        JSpinner quick = spinner(prefs.integer("sidebar.quick", 0), 0, 20, 1);
        quick.addChangeListener(event -> save("sidebar.quick", quick.getValue().toString()));
        row("Quick instances", "Maximum number of instance shortcuts in the sidebar.", quick);
        information("Skin selector", "Skin management is currently unavailable.");
    }

    private void behavior() {
        toggle("Minimize when Minecraft starts", "Keep the launcher out of the way while playing.", "behavior.minimize", true);
        toggle("Refocus when Minecraft closes", "Restore the launcher after a session ends.", "behavior.refocus", false);
        toggle("Hide account sidebar", "Use the Accounts button to show or hide the sidebar.", "sidebar.hide", false);
        toggle("Compact library", "Use a single-column instance list.", "home.compact", false);
        toggle("Show play time", "Display total play time in the instance header.", "instance.playtime", true);
    }

    private void profile() {
        MicrosoftAccount current = account.get();
        information("Minecraft account", current == null ? "No active Minecraft account." : current.minecraftUsername());
        Path avatar = home.resolve("launcher-profile.png");
        JLabel image = new JLabel();
        if (Files.isRegularFile(avatar)) image.setIcon(new ImageIcon(avatar.toString()));
        Flow picture = new Flow(8, false, new Insets(0, 0, 0, 0));
        picture.add(image);
        JLabel imageDrop = label("Drop a PNG or JPEG here", Glass.body(false, 12), Glass.sub());
        picture.add(imageDrop);
        picture.add(compact(LauncherStyle.button("Choose image", false,
                () -> com.krovex.launcher.ui.screens.ExplorerFiles.open(imageDrop::setText)), 130));
        picture.setTransferHandler(com.krovex.launcher.ui.screens.ExplorerFiles.drop(files -> {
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
                JOptionPane.showMessageDialog(this, error.getMessage(), "Profile picture", JOptionPane.WARNING_MESSAGE);
            }
        }));
        imageDrop.setTransferHandler(picture.getTransferHandler());
        image.setTransferHandler(picture.getTransferHandler());
        if (Files.isRegularFile(avatar)) picture.add(compact(LauncherStyle.button("Remove image", false, () -> {
            try {
                Files.deleteIfExists(avatar);
                showSection("Profile");
            } catch (IOException error) {
                JOptionPane.showMessageDialog(this, error.getMessage());
            }
        }), 130));
        row("Profile picture", "Visible in your local profile.", picture);
        JTextField name = sized(LauncherControls.field(prefs.text("profile.name", ""), 18), 240);
        JTextField bio = sized(LauncherControls.field(prefs.text("profile.bio", ""), 22), 240);
        row("Display name", "A local launcher profile name.", name);
        row("Bio", "A local launcher bio of up to 160 characters.", bio);
        Flow actions = new Flow(8, false, new Insets(0, 0, 0, 0));
        actions.add(compact(LauncherStyle.button("Save profile", true, () -> {
            if (bio.getText().length() > 160) {
                JOptionPane.showMessageDialog(this, "Bio must be 160 characters or fewer.");
                return;
            }
            save(Map.of("profile.name", name.getText().strip(), "profile.bio", bio.getText()));
        }), 130));
        actions.add(compact(LauncherStyle.button("Refresh profile", false, () -> showSection("Profile")), 140));
        row("Profile details", "Stored on this device.", actions);
    }

    private void javaSettings() {
        JTextField path = sized(LauncherControls.field(prefs.text("java.path", ""), 19), 320);
        JSpinner minimum = spinner(prefs.integer("memory.min", 512), 256, 65536, 256);
        JSpinner maximum = spinner(prefs.integer("memory.max", 4096), 256, 65536, 256);
        row("Java executable", "Leave blank to detect Java automatically.", path);
        row("Minimum memory (MB)", "For newly created instances.", minimum);
        row("Maximum memory (MB)", "For newly created instances.", maximum);
        row("", "", compact(LauncherStyle.button("Save defaults", true, () -> {
            String executable = path.getText().strip();
            try {
                if (!executable.isEmpty() && (!Path.of(executable).isAbsolute() || !Files.isRegularFile(Path.of(executable)))) {
                    JOptionPane.showMessageDialog(this, "Enter an absolute path to the Java executable.");
                    return;
                }
            } catch (InvalidPathException error) {
                JOptionPane.showMessageDialog(this, "The Java path is invalid.");
                return;
            }
            if ((int) minimum.getValue() > (int) maximum.getValue()) {
                JOptionPane.showMessageDialog(this, "Minimum memory must be at most the maximum.");
                return;
            }
            save(Map.of("java.path", executable, "memory.min", minimum.getValue().toString(),
                    "memory.max", maximum.getValue().toString()));
        }), 150));
    }

    private void gameWindow() {
        JSpinner width = spinner(prefs.integer("window.width", 1280), 320, 8192, 16);
        JSpinner height = spinner(prefs.integer("window.height", 720), 240, 8192, 16);
        JCheckBox full = LauncherControls.checkBox("Full screen", prefs.flag("window.fullscreen", false));
        full.setFont(Glass.body(true, 13));
        full.setForeground(Glass.ink());
        row("Default width", "For newly created instances.", width);
        row("Default height", "For newly created instances.", height);
        row("Window mode", "", full);
        row("", "", compact(LauncherStyle.button("Save defaults", true, () -> save(Map.of(
                "window.width", width.getValue().toString(), "window.height", height.getValue().toString(),
                "window.fullscreen", Boolean.toString(full.isSelected())))), 150));
    }

    private void launchHooks() {
        JTextField before = sized(LauncherControls.field(prefs.text("hook.before", ""), 21), 320);
        JTextField after = sized(LauncherControls.field(prefs.text("hook.after", ""), 21), 320);
        row("Before launch", "Waits for this executable before starting Minecraft.", before);
        row("After exit", "Starts this executable when Minecraft closes.", after);
        row("", "Use absolute executable paths. Leave blank to disable a hook.",
                compact(LauncherStyle.button("Save hooks", true, () -> {
                    String pre = before.getText().strip();
                    String post = after.getText().strip();
                    try {
                        for (String value : java.util.List.of(pre, post)) {
                            if (value.isBlank()) continue;
                            Path executable = Path.of(value);
                            if (!executable.isAbsolute() || !Files.isRegularFile(executable)) {
                                throw new IOException("Enter an absolute path to an existing executable.");
                            }
                        }
                        save(Map.of("hook.before", pre, "hook.after", post));
                    } catch (IOException | InvalidPathException error) {
                        JOptionPane.showMessageDialog(this, error.getMessage(), "Launch hooks", JOptionPane.WARNING_MESSAGE);
                    }
                }), 140));
    }

    private void toggle(String title, String description, String key, boolean fallback) {
        JToggleButton toggle = LauncherControls.pillSwitch(prefs.flag(key, fallback));
        toggle.setPreferredSize(new Dimension(56, 30));
        toggle.getAccessibleContext().setAccessibleName(title);
        toggle.addActionListener(event -> {
            boolean selected = toggle.isSelected();
            if (!save(key, Boolean.toString(selected))) toggle.setSelected(!selected);
        });
        row(title, description, toggle);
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
            JOptionPane.showMessageDialog(this, error.getMessage(), "Settings could not be saved", JOptionPane.ERROR_MESSAGE);
            return false;
        }
    }

    private static JSpinner spinner(int value, int minimum, int maximum, int step) {
        JSpinner spinner = LauncherControls.stepper(value, minimum, maximum, step);
        spinner.setFont(Glass.body(true, 13));
        if (spinner.getEditor() instanceof JSpinner.DefaultEditor editor) editor.getTextField().setFont(Glass.body(true, 13));
        spinner.setPreferredSize(new Dimension(120, 38));
        return spinner;
    }

    private void information(String title, String description) { row(title, description, null); }

    private void row(String title, String description, JComponent control) { put(new Row(title, description, control)); }

    /** Adds a piece to the section's form (rows and picker boxes). */
    private void put(JComponent piece) { form.add(piece); }

    // ------------------------------------------------------------------ pickers

    /** A theme button (.sw / .sw.on): colour dot + name; selected = white border and glow. 4px around for the glow. */
    private JButton themeButton(String name, Color dot, boolean active) {
        Hover[] hover = new Hover[1];
        Font font = Glass.body(true, 13);
        JButton button = new JButton(name) {
            @Override protected void paintComponent(Graphics graphics) {
                Graphics2D g = Glass.aa(graphics);
                float x = 4, y = 4, w = getWidth() - 8, h = getHeight() - 8, r = h / 2f;
                if (active) Glass.shadow(g, x, y, w, h, r, 0, 12, 0xD9C4B5FD);
                g.setColor(Glass.c(0x991A0B3D));
                g.fill(new RoundRectangle2D.Float(x, y, w, h, r * 2, r * 2));
                if (hover[0] != null) Glass.hover(g, x, y, w, h, r, hover[0].amount());
                g.setColor(active ? Color.WHITE : Glass.c(0x38FFFFFF));
                g.setStroke(new BasicStroke(active ? 1.5f : 1f));
                g.draw(new RoundRectangle2D.Float(x + .5f, y + .5f, w - 1, h - 1, r * 2 - 1, r * 2 - 1));
                float dx = x + 14, dy = y + (h - 16) / 2f;
                g.setColor(dot);
                g.fill(new java.awt.geom.Ellipse2D.Float(dx, dy, 16, 16));
                g.setStroke(new BasicStroke(1f));
                g.setColor(new Color(255, 255, 255, 128));
                g.draw(new java.awt.geom.Ellipse2D.Float(dx + .5f, dy + .5f, 15, 15));
                g.setFont(font);
                FontMetrics fm = g.getFontMetrics();
                g.setColor(Glass.ink());
                g.drawString(name, dx + 16 + 8, y + (h - fm.getHeight()) / 2f + fm.getAscent());
                g.dispose();
            }
            @Override public Dimension getPreferredSize() {
                return new Dimension(8 + 14 + 16 + 8 + getFontMetrics(font).stringWidth(name) + 14, 48);
            }
        };
        hover[0] = new Hover(button);
        pickerButton(button, font, () -> { if (!name.equals(Glass.theme())) setAccent.accept(name); });
        return button;
    }

    /** A font button (.fl / .fl.on), its name written in its own font; selected = the accent gradient. */
    private JButton fontButton(String name, boolean active) {
        Hover[] hover = new Hover[1];
        Font font = ownFont(name);
        JButton button = new JButton(name) {
            @Override protected void paintComponent(Graphics graphics) {
                Graphics2D g = Glass.aa(graphics);
                float w = getWidth(), h = getHeight(), r = 12;
                RoundRectangle2D face = new RoundRectangle2D.Float(0, 0, w, h, r * 2, r * 2);
                if (active) g.setPaint(new GradientPaint(0, 0, Glass.c(0xFFA78BFA), w * .55f, h, Glass.c(0xFF7C3AED)));
                else g.setColor(Glass.c(0x991A0B3D));
                g.fill(face);
                if (hover[0] != null) Glass.hover(g, 0, 0, w, h, r, hover[0].amount());
                g.setColor(active ? Glass.c(0x73FFFFFF) : Glass.c(0x33FFFFFF));
                g.draw(new RoundRectangle2D.Float(.5f, .5f, w - 1, h - 1, r * 2 - 1, r * 2 - 1));
                g.setFont(font);
                FontMetrics fm = g.getFontMetrics();
                g.setColor(Glass.ink());
                g.drawString(name, (w - fm.stringWidth(name)) / 2f, (h - fm.getHeight()) / 2f + fm.getAscent());
                g.dispose();
            }
            @Override public Dimension getPreferredSize() {
                return new Dimension(getFontMetrics(font).stringWidth(name) + 28, 34);
            }
        };
        hover[0] = new Hover(button);
        pickerButton(button, font, () -> { if (!name.equals(Glass.font())) setFont.accept(name); });
        return button;
    }

    private static void pickerButton(JButton button, Font font, Runnable action) {
        button.setFont(font);
        button.setContentAreaFilled(false);
        button.setBorderPainted(false);
        button.setFocusPainted(false);
        button.setOpaque(false);
        button.setRolloverEnabled(true);
        button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        button.addActionListener(event -> action.run());
    }

    private static final Map<String, Font> OWN_FONTS = new ConcurrentHashMap<>();

    /**
     * The bold cut of {@code family} at 12 px, loaded straight from the bundled file for the picker label only (not
     * registered, so the launcher's own font is untouched). Falls back to the current body font.
     */
    private static Font ownFont(String family) {
        return OWN_FONTS.computeIfAbsent(family, name -> {
            String key = switch (name) {
                case "Baloo" -> "baloo2";
                case "Press Start 2P" -> "pressstart2p";
                default -> name.toLowerCase(java.util.Locale.ROOT).replace(' ', '_');
            };
            try (InputStream in = LauncherSettings.class.getResourceAsStream("/assets/fonts/" + key + "_bold.ttf")) {
                if (in != null) {
                    float size = name.equals("Press Start 2P") ? 9f : 12f;
                    return Font.createFont(Font.TRUETYPE_FONT, in).deriveFont(Font.PLAIN, size);
                }
            } catch (Exception ignored) { }
            return Glass.body(true, 12);
        });
    }

    // ------------------------------------------------------------------ small helpers

    /** A soft accent chip (status like "Disabled" / "Needs sign-in"): themed, no hard-coded status colours. */
    private static JComponent softChip(String text) {
        JLabel label = new JLabel(text, SwingConstants.CENTER) {
            @Override protected void paintComponent(Graphics graphics) {
                Graphics2D g = Glass.aa(graphics);
                g.setColor(Glass.c(0x38A78BFA));
                g.fill(new RoundRectangle2D.Float(0, 0, getWidth(), getHeight(), 16, 16));
                g.setColor(Glass.c(0x4DC4B5FD));
                g.draw(new RoundRectangle2D.Float(.5f, .5f, getWidth() - 1, getHeight() - 1, 15, 15));
                g.dispose();
                super.paintComponent(graphics);
            }
        };
        label.setForeground(Glass.c(Glass.ACCENT_PALE));
        label.setFont(Glass.body(true, 11));
        label.setBorder(BorderFactory.createEmptyBorder(4, 9, 4, 9));
        return label;
    }

    /** The design's small row buttons: 38px high, 13px text, at least {@code width} wide. */
    private static JButton compact(JButton button, int width) {
        button.setFont(Glass.body(true, 13));
        button.setBorder(BorderFactory.createEmptyBorder(0, 16, 0, 16));
        button.setPreferredSize(new Dimension(Math.max(width, button.getPreferredSize().width), 38));
        return button;
    }

    private static JTextField sized(JTextField field, int width) {
        field.setFont(Glass.body(false, 13));
        field.setPreferredSize(new Dimension(width, 38));
        field.setMinimumSize(new Dimension(80, 38));
        return field;
    }

    private static JScrollPane clearScroll(JComponent view) {
        JScrollPane scroll = new JScrollPane(view);
        scroll.setOpaque(false);
        scroll.getViewport().setOpaque(false);
        scroll.setBorder(null);
        scroll.setViewportBorder(null);
        scroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.getVerticalScrollBar().setUnitIncrement(18);
        scroll.getVerticalScrollBar().setOpaque(false);
        return scroll;
    }

    private static JLabel label(String text, Font font, Color color) {
        JLabel label = new JLabel();
        label.putClientProperty("html.disable", true);
        label.setText(text);
        label.setForeground(color);
        label.setFont(font);
        label.setAlignmentX(LEFT_ALIGNMENT);
        return label;
    }

    // ------------------------------------------------------------------ layout pieces

    /** A component whose height depends on the width it gets (wrapped text, wrapping button boxes, rows). */
    private interface Sized { int heightFor(int width); }

    /** A panel that always takes the viewport's width, so the content wraps instead of scrolling sideways. */
    private static final class Track extends JPanel implements Scrollable {
        @Override public Dimension getPreferredScrollableViewportSize() { return getPreferredSize(); }
        @Override public int getScrollableUnitIncrement(Rectangle r, int o, int d) { return 18; }
        @Override public int getScrollableBlockIncrement(Rectangle r, int o, int d) { return Math.max(18, r.height - 36); }
        @Override public boolean getScrollableTracksViewportWidth() { return true; }
        @Override public boolean getScrollableTracksViewportHeight() { return false; }
    }

    /** Vertical stack with a gap; asks {@link Sized} children for their height at the stack's width. */
    private static final class Stack implements LayoutManager {
        private final int gap;
        Stack(int gap) { this.gap = gap; }
        private static int width(Container target) {
            int w = target.getParent() instanceof JViewport viewport ? viewport.getWidth() : target.getWidth();
            if (w <= 0) w = 640;
            Insets in = target.getInsets();
            return Math.max(1, w - in.left - in.right);
        }
        private int height(Component child, int width) {
            return child instanceof Sized sized ? sized.heightFor(width) : child.getPreferredSize().height;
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
        @Override public Dimension minimumLayoutSize(Container target) { return preferredLayoutSize(target); }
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

    /** Word-wrapped text (titles and sub lines never run out of their box). */
    private static final class Wrap extends JComponent implements Sized {
        private final String text;

        @Override public javax.accessibility.AccessibleContext getAccessibleContext() {
            if (accessibleContext == null) accessibleContext = new AccessibleJComponent() {
                @Override public javax.accessibility.AccessibleRole getAccessibleRole() { return javax.accessibility.AccessibleRole.LABEL; }
            };
            return accessibleContext;
        }
        Wrap(String text, Font font, Color color) {
            this.text = text;
            setFont(font);
            setForeground(color);
            getAccessibleContext().setAccessibleName(text);
        }
        private List<String> lines(int width) {
            FontMetrics fm = getFontMetrics(getFont());
            List<String> out = new ArrayList<>();
            StringBuilder line = new StringBuilder();
            for (String word : text.split(" ")) {
                String next = line.isEmpty() ? word : line + " " + word;
                if (fm.stringWidth(next) <= width || line.isEmpty() && fm.stringWidth(word) <= width) {
                    line.setLength(0);
                    line.append(next);
                    continue;
                }
                if (!line.isEmpty()) { out.add(line.toString()); line.setLength(0); }
                // a word longer than the line: break it by characters
                String rest = word;
                while (fm.stringWidth(rest) > width && rest.length() > 1) {
                    int cut = rest.length() - 1;
                    while (cut > 1 && fm.stringWidth(rest.substring(0, cut)) > width) cut--;
                    out.add(rest.substring(0, cut));
                    rest = rest.substring(cut);
                }
                line.append(rest);
            }
            if (!line.isEmpty() || out.isEmpty()) out.add(line.toString());
            return out;
        }
        int naturalWidth() { return getFontMetrics(getFont()).stringWidth(text); }
        @Override public int heightFor(int width) {
            return lines(Math.max(1, width)).size() * getFontMetrics(getFont()).getHeight();
        }
        @Override public Dimension getPreferredSize() {
            int w = getWidth() > 0 ? getWidth() : naturalWidth();
            return new Dimension(naturalWidth(), heightFor(w));
        }
        @Override protected void paintComponent(Graphics graphics) {
            Graphics2D g = Glass.aa(graphics);
            g.setFont(getFont());
            g.setColor(getForeground());
            FontMetrics fm = g.getFontMetrics();
            int y = fm.getAscent();
            for (String line : lines(Math.max(1, getWidth()))) {
                g.drawString(line, 0, y);
                y += fm.getHeight();
            }
            g.dispose();
        }
    }

    /**
     * Children left to right, wrapping onto new lines, each line's children centred vertically. Optionally painted as
     * a glass box (the picker boxes); used bare for button groups inside rows.
     */
    private static final class Flow extends JPanel implements Sized {
        private final int gap;
        private final boolean glass;
        private final Insets pad;
        Flow(int gap, boolean glass, Insets pad) {
            super(null);
            this.gap = gap;
            this.glass = glass;
            this.pad = pad;
            setOpaque(false);
        }
        /** Lays out (when {@code place}) and returns the content height for the given outer width. */
        private int flow(int width, boolean place) {
            int inner = Math.max(1, width - pad.left - pad.right);
            int x = 0, y = 0, lineH = 0;
            List<Component> line = new ArrayList<>();
            for (Component child : getComponents()) {
                if (!child.isVisible()) continue;
                Dimension d = child.getPreferredSize();
                int w = Math.min(d.width, inner);
                if (!line.isEmpty() && x + w > inner) {
                    if (place) placeLine(line, y, lineH);
                    y += lineH + gap;
                    x = 0;
                    lineH = 0;
                    line.clear();
                }
                line.add(child);
                x += w + gap;
                lineH = Math.max(lineH, d.height);
            }
            if (!line.isEmpty() && place) placeLine(line, y, lineH);
            return y + lineH + pad.top + pad.bottom;
        }
        private void placeLine(List<Component> line, int y, int lineH) {
            int inner = Math.max(1, getWidth() - pad.left - pad.right);
            int x = 0;
            for (Component child : line) {
                Dimension d = child.getPreferredSize();
                int w = Math.min(d.width, inner);
                child.setBounds(pad.left + x, pad.top + y + (lineH - d.height) / 2, w, d.height);
                x += w + gap;
            }
        }
        int singleLineWidth() {
            int w = 0, n = 0;
            for (Component child : getComponents()) {
                if (!child.isVisible()) continue;
                w += child.getPreferredSize().width + (n++ > 0 ? gap : 0);
            }
            return w + pad.left + pad.right;
        }
        @Override public int heightFor(int width) { return flow(width, false); }
        @Override public Dimension getPreferredSize() {
            int w = singleLineWidth();
            return new Dimension(w, heightFor(getWidth() > 0 ? getWidth() : w));
        }
        @Override public Dimension getMinimumSize() { return new Dimension(1, 1); }
        @Override public void doLayout() { flow(getWidth(), true); }
        @Override protected void paintComponent(Graphics graphics) {
            if (!glass) return;
            Graphics2D g = Glass.aa(graphics);
            Glass.glass(g, 0, 0, getWidth(), getHeight(), 16, false, false);
            g.dispose();
        }
    }

    /**
     * A settings row (.glass.row): radius 16, min 60 high, padding 8/14/8/18, title 14 bold, sub 12 in the sub colour,
     * control on the right; when the row is too narrow for both, the control moves under the text.
     */
    private static final class Row extends JPanel implements Sized {
        private static final int LEFT = 18, RIGHT = 14, TOP = 8, BOTTOM = 8, GAP = 14, TEXT_MIN = 170;
        private final Wrap title, sub;
        private final JComponent control;
        private final int minHeight;

        Row(String titleText, String description, JComponent control) {
            super(null);
            setOpaque(false);
            title = titleText.isBlank() ? null : new Wrap(titleText, Glass.body(true, 14), Glass.ink());
            sub = description.isBlank() ? null : new Wrap(description, Glass.body(false, 12), Glass.sub());
            this.control = control;
            minHeight = title == null ? 56 : 60;
            if (title != null) add(title);
            if (sub != null) add(sub);
            if (control != null) add(control);
        }
        private boolean hasText() { return title != null || sub != null; }
        private int textHeight(int width) {
            int h = 0;
            if (title != null) h += title.heightFor(width);
            if (title != null && sub != null) h += 2;
            if (sub != null) h += sub.heightFor(width);
            return h;
        }
        private Dimension controlSize(int inner, boolean side) {
            Dimension d = control.getPreferredSize();
            if (side) {
                int w = Math.min(d.width, inner);
                return new Dimension(w, control instanceof Sized sized ? sized.heightFor(w) : d.height);
            }
            int w = control instanceof Sized ? inner : Math.min(d.width, inner);
            int h = control instanceof Sized sized ? sized.heightFor(w) : d.height;
            return new Dimension(w, h);
        }
        private boolean side(int inner) {
            if (control == null || !hasText()) return true;
            return inner - control.getPreferredSize().width - GAP >= TEXT_MIN;
        }
        @Override public int heightFor(int width) {
            int inner = Math.max(1, width - LEFT - RIGHT);
            if (control == null) return Math.max(minHeight, textHeight(inner) + TOP + BOTTOM);
            if (side(inner)) {
                Dimension c = controlSize(inner, true);
                int textW = hasText() ? Math.max(1, inner - c.width - GAP) : 0;
                return Math.max(minHeight, Math.max(hasText() ? textHeight(textW) : 0, c.height) + TOP + BOTTOM);
            }
            Dimension c = controlSize(inner, false);
            return Math.max(minHeight, textHeight(inner) + 8 + c.height + TOP + BOTTOM);
        }
        @Override public Dimension getPreferredSize() {
            int w = getWidth() > 0 ? getWidth() : 600;
            return new Dimension(w, heightFor(w));
        }
        @Override public Dimension getMaximumSize() { return new Dimension(Integer.MAX_VALUE, getPreferredSize().height); }
        @Override public void doLayout() {
            int w = getWidth(), h = getHeight();
            int inner = Math.max(1, w - LEFT - RIGHT);
            boolean side = side(inner);
            int textW = inner;
            Dimension c = null;
            if (control != null) {
                c = controlSize(inner, side);
                if (side && hasText()) textW = Math.max(1, inner - c.width - GAP);
            }
            int textH = textHeight(textW);
            int y;
            if (side) y = (h - textH) / 2;
            else y = TOP + Math.max(0, (h - TOP - BOTTOM - (textH + 8 + (c == null ? 0 : c.height))) / 2);
            if (title != null) {
                int th = title.heightFor(textW);
                title.setBounds(LEFT, y, textW, th);
                y += th + (sub != null ? 2 : 0);
            }
            if (sub != null) sub.setBounds(LEFT, y, textW, sub.heightFor(textW));
            if (control != null) {
                if (side) control.setBounds(w - RIGHT - c.width, (h - c.height) / 2, c.width, c.height);
                else control.setBounds(LEFT, y + (sub != null ? sub.heightFor(textW) : 0) + 8, c.width, c.height);
            }
        }
        @Override protected void paintComponent(Graphics graphics) {
            Graphics2D g = Glass.aa(graphics);
            Glass.glass(g, 0, 0, getWidth(), getHeight(), 16, false, false);
            g.dispose();
        }
    }
}
