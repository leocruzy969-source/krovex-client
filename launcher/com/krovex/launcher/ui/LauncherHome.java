package com.krovex.launcher.ui;

import com.krovex.launcher.model.Installation;
import com.krovex.theme.KrovexTheme;

import javax.swing.*;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.*;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/** Home (the design's Launchpad): heading, the launch banner, recently played and the instance library. */
final class LauncherHome extends JScrollPane {
    private final JPanel library = new JPanel(new GridLayout(0, 2, 12, 12));
    private JPanel libraryHeader;
    private final JTextField search = new JTextField(12) {
        @Override protected void paintComponent(Graphics graphics) {
            Graphics2D g = Glass.aa(graphics);
            Glass.input(g, 0, 0, getWidth(), getHeight(), 12, isFocusOwner());
            MockupChrome.icon("search", 15).paintIcon(this, g, 12, (getHeight() - 15) / 2);
            if (getText().isEmpty() && !isFocusOwner()) {
                g.setFont(getFont());
                g.setColor(Glass.muted());
                FontMetrics m = g.getFontMetrics();
                g.drawString("Search", 34, (getHeight() - m.getHeight()) / 2 + m.getAscent());
            }
            g.dispose();
            super.paintComponent(graphics);
        }
    };
    private final JComboBox<String> loader = new JComboBox<>(
            new String[]{"All loaders", "Vanilla", "Fabric", "Quilt", "Forge", "NeoForge"});
    private final JComboBox<String> sort = new JComboBox<>(new String[]{"Name", "Last played"});

    LauncherHome(List<Installation> instances, KrovexTheme theme, Consumer<Installation> open,
                 Consumer<Installation> play, Runnable create, Installation primary, boolean compact) {
        this(instances, theme, open, play, create, primary, compact, null);
    }

    /** @param friends makes Home's Friends card for the instance Join should start (may be null: no card) */
    LauncherHome(List<Installation> instances, KrovexTheme theme, Consumer<Installation> open,
                 Consumer<Installation> play, Runnable create, Installation primary, boolean compact,
                 java.util.function.Function<Installation, JComponent> friends) {
        int columns = compact ? 1 : 2;
        library.setLayout(new GridLayout(0, columns, 12, 12));
        JPanel page = new Page();
        page.setLayout(new BoxLayout(page, BoxLayout.Y_AXIS));
        page.setOpaque(false);
        page.setBorder(BorderFactory.createEmptyBorder(14, 6, 24, 10));
        setViewportView(page);
        setBorder(null);
        setOpaque(false);
        getViewport().setOpaque(false);
        setHorizontalScrollBarPolicy(HORIZONTAL_SCROLLBAR_NEVER);
        getVerticalScrollBar().setUnitIncrement(20);

        Installation featured = primary != null ? primary : instances.stream()
                .max(Comparator.comparingLong(Installation::lastPlayedEpochMs)).orElse(null);

        // heading
        JPanel heading = new JPanel();
        heading.setLayout(new BoxLayout(heading, BoxLayout.Y_AXIS));
        heading.setOpaque(false);
        heading.setAlignmentX(LEFT_ALIGNMENT);
        JLabel title = LauncherStyle.heading("Launchpad", 30);
        title.setAlignmentX(LEFT_ALIGNMENT);
        JLabel tagline = LauncherStyle.text("Your Minecraft hub on KROVEX", 14, false, Glass.sub());
        tagline.setAlignmentX(LEFT_ALIGNMENT);
        heading.add(title);
        heading.add(Box.createVerticalStrut(4));
        heading.add(tagline);
        heading.setMaximumSize(new Dimension(Integer.MAX_VALUE, heading.getPreferredSize().height));
        page.add(heading);
        page.add(Box.createVerticalStrut(16));

        // banner
        JPanel welcome = new LaunchBanner(262, .88f);
        welcome.setBorder(BorderFactory.createEmptyBorder(30, 34, 26, 34));
        JPanel heroText = new JPanel();
        heroText.setOpaque(false);
        heroText.setLayout(new BoxLayout(heroText, BoxLayout.Y_AXIS));
        JLabel hero = new JLabel("<html>Minecraft<br>on KROVEX</html>");
        hero.setFont(Glass.head(false, 34));
        hero.setForeground(Glass.ink());
        hero.setAlignmentX(LEFT_ALIGNMENT);
        heroText.add(hero);
        heroText.add(Box.createVerticalStrut(14));
        JPanel chips = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        chips.setOpaque(false);
        chips.setAlignmentX(LEFT_ALIGNMENT);
        if (featured == null) {
            chips.add(LauncherStyle.text("Create your first Minecraft instance", 14, false, Glass.sub()));
        } else {
            if (primary != null) chips.add(LauncherStyle.chip("Primary"));
            JLabel name = LauncherStyle.chip(featured.name());
            name.setToolTipText(featured.name());
            name.setMaximumSize(new Dimension(220, 30));
            chips.add(name);
            chips.add(LauncherStyle.chip(featured.loaderDisplayLabel()));
            chips.add(LauncherStyle.chip(featured.minecraftVersion()));
        }
        chips.setMaximumSize(new Dimension(Integer.MAX_VALUE, chips.getPreferredSize().height));
        heroText.add(chips);
        heroText.add(Box.createVerticalStrut(22));
        JButton heroButton = LauncherStyle.button(featured == null ? "+   New instance" : "Launch game",
                true, featured == null ? create : () -> play.accept(featured));
        if (featured != null) heroButton.setIcon(MockupChrome.icon("play", 16));
        heroButton.setIconTextGap(10);
        if (featured != null) {
            // greyed out like the instance page's Play button while this instance is launching or running
            heroButton.setDisabledIcon(heroButton.getIcon());
            heroButton.setEnabled(!com.krovex.launcher.ui.screens.InstancePage.launchActive(featured.id()));
            boolean[] shown = {false};
            Timer launchWatch = new Timer(250, null);
            launchWatch.addActionListener(e -> {
                if (!heroButton.isDisplayable()) { if (shown[0]) launchWatch.stop(); return; }
                shown[0] = true;
                boolean free = !com.krovex.launcher.ui.screens.InstancePage.launchActive(featured.id());
                if (heroButton.isEnabled() != free) heroButton.setEnabled(free);
            });
            launchWatch.start();
        }
        heroButton.setFont(Glass.body(true, 16));
        heroButton.setPreferredSize(new Dimension(Math.max(190, heroButton.getPreferredSize().width), 54));
        JPanel launchActions = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        launchActions.setOpaque(false);
        launchActions.setAlignmentX(LEFT_ALIGNMENT);
        launchActions.add(heroButton);
        if (featured != null) {
            JButton details = LauncherStyle.button("Instance details", false, () -> open.accept(featured));
            details.setPreferredSize(new Dimension(Math.max(170, details.getPreferredSize().width), 54));
            launchActions.add(Box.createHorizontalStrut(12));
            launchActions.add(details);
        }
        heroText.add(launchActions);
        welcome.add(heroText, BorderLayout.CENTER);
        page.add(welcome);
        page.add(Box.createVerticalStrut(18));

        // what's new: the update notes of the bundled Krovex build (the same list the game shows after an update)
        JPanel news = newsCard(compact);
        if (news != null) {
            page.add(news);
            page.add(Box.createVerticalStrut(18));
        }

        // friends: Krovex friends who are online (off until the player turns it on)
        if (friends != null) {
            page.add(friends.apply(featured));
            page.add(Box.createVerticalStrut(18));
        }

        // recently played
        List<Installation> recent = instances.stream().filter(i -> i.lastPlayedEpochMs() > 0)
                .sorted(Comparator.comparingLong(Installation::lastPlayedEpochMs).reversed())
                .limit(2).toList();
        if (!recent.isEmpty()) {
            JLabel recentTitle = LauncherStyle.text("Recently played", 16, true, Glass.ink());
            recentTitle.setAlignmentX(LEFT_ALIGNMENT);
            page.add(recentTitle);
            page.add(Box.createVerticalStrut(10));
            JPanel recentRow = new JPanel(new GridLayout(0, compact ? 1 : 2, 12, 12));
            recentRow.setOpaque(false);
            recentRow.setAlignmentX(LEFT_ALIGNMENT);
            recent.forEach(instance -> recentRow.add(recentCard(instance, theme, open, play)));
            int rows = compact ? recent.size() : (recent.size() + 1) / 2;
            recentRow.setMaximumSize(new Dimension(Integer.MAX_VALUE, rows * 66 + (rows - 1) * 12));
            page.add(recentRow);
            page.add(Box.createVerticalStrut(18));
        }

        // library header: title left, search / filters / New instance right
        libraryHeader = new JPanel(new BorderLayout(12, 0));
        libraryHeader.setOpaque(false);
        libraryHeader.setAlignmentX(LEFT_ALIGNMENT);
        JLabel libraryTitle = LauncherStyle.text("Instance library", 16, true, Glass.ink());
        libraryHeader.add(libraryTitle, BorderLayout.WEST);
        JPanel tools = new JPanel(new ShrinkRow(10));
        tools.setOpaque(false);
        search.setOpaque(false);
        search.setBorder(BorderFactory.createEmptyBorder(0, 34, 0, 12));
        search.setFont(Glass.body(false, 13));
        search.setForeground(Glass.ink());
        search.setCaretColor(Glass.ink());
        search.setPreferredSize(new Dimension(200, 38));
        search.getAccessibleContext().setAccessibleName("Search instances");
        search.setToolTipText("Search instances");
        for (JComboBox<String> box : List.of(loader, sort)) {
            box.setFont(Glass.body(true, 13));
            box.setPreferredSize(new Dimension(box == loader ? 136 : 124, 38));
        }
        loader.getAccessibleContext().setAccessibleName("Loader filter");
        sort.getAccessibleContext().setAccessibleName("Sort instances");
        tools.add(search);
        tools.add(loader);
        tools.add(sort);
        if (featured != null) {
            JButton newInstance = LauncherStyle.button("+   New instance", true, create);
            newInstance.setFont(Glass.body(true, 13));
            newInstance.setPreferredSize(new Dimension(Math.max(166, newInstance.getPreferredSize().width), 38));
            tools.add(newInstance);
        }
        libraryHeader.add(tools, BorderLayout.CENTER);
        libraryHeader.setMaximumSize(new Dimension(Integer.MAX_VALUE, 40));
        page.add(libraryHeader);
        page.add(Box.createVerticalStrut(10));
        library.setOpaque(false);
        library.setAlignmentX(LEFT_ALIGNMENT);
        page.add(library);
        page.add(Box.createVerticalGlue());

        Runnable refresh = () -> {
            library.removeAll();
            String query = search.getText().strip().toLowerCase(Locale.ROOT);
            String selected = (String) loader.getSelectedItem();
            Comparator<Installation> order = sort.getSelectedIndex() == 0
                    ? Comparator.comparing(Installation::name, String.CASE_INSENSITIVE_ORDER)
                    : Comparator.comparingLong(Installation::lastPlayedEpochMs).reversed();
            instances.stream().filter(i -> i.name().toLowerCase(Locale.ROOT).contains(query))
                    .filter(i -> loader.getSelectedIndex() == 0 || i.loader().name().equalsIgnoreCase(selected))
                    .sorted(order).forEach(i -> library.add(libraryCard(i, theme, open, play, compact)));
            if (library.getComponentCount() == 0) {
                library.add(LauncherStyle.text(instances.isEmpty() ? "Create an instance to get started." : "No matching instances.",
                        14, false, Glass.sub()));
            }
            int rows = (library.getComponentCount() + columns - 1) / columns;
            library.setMaximumSize(new Dimension(Integer.MAX_VALUE, rows * 120 + Math.max(0, rows - 1) * 12));
            library.revalidate();
            library.repaint();
        };
        search.getDocument().addDocumentListener(new DocumentListener() {
            public void insertUpdate(DocumentEvent event) { refresh.run(); }
            public void removeUpdate(DocumentEvent event) { refresh.run(); }
            public void changedUpdate(DocumentEvent event) { refresh.run(); }
        });
        search.addFocusListener(new java.awt.event.FocusAdapter() {
            @Override public void focusGained(java.awt.event.FocusEvent e) { search.repaint(); }
            @Override public void focusLost(java.awt.event.FocusEvent e) { search.repaint(); }
        });
        loader.addActionListener(event -> refresh.run());
        sort.addActionListener(event -> refresh.run());
        refresh.run();
    }

    void showInstances() {
        SwingUtilities.invokeLater(() -> {
            if (libraryHeader != null) ((JComponent) getViewport().getView()).scrollRectToVisible(
                    new Rectangle(libraryHeader.getX(), libraryHeader.getY(), libraryHeader.getWidth(),
                            getViewport().getHeight()));
            search.requestFocusInWindow();
        });
    }

    private static java.util.Map<String, Object> changelog;
    private static boolean changelogRead;

    /** "What's new in Krovex X": the bundled mod's changelog.json (New / Improved / Fixed), or null when it has none. */
    @SuppressWarnings("unchecked")
    private static JPanel newsCard(boolean compact) {
        if (!changelogRead) { changelog = com.krovex.launcher.launch.ManagedClientMod.bundledChangelog(); changelogRead = true; }
        if (changelog == null) return null;
        JPanel card = new JPanel() {
            @Override protected void paintComponent(Graphics graphics) {
                Graphics2D g = Glass.aa(graphics);
                Glass.glass(g, 0, 0, getWidth(), getHeight(), 22, false, false);
                g.dispose();
            }
        };
        card.setOpaque(false);
        card.setLayout(new BoxLayout(card, BoxLayout.Y_AXIS));
        card.setBorder(BorderFactory.createEmptyBorder(16, 20, 16, 20));
        card.setAlignmentX(LEFT_ALIGNMENT);
        JPanel head = new JPanel(new BorderLayout(12, 0));
        head.setOpaque(false);
        head.setAlignmentX(LEFT_ALIGNMENT);
        head.add(LauncherStyle.text("What's new in Krovex " + (changelog.get("label") instanceof String label && !label.isBlank() ? label.trim() : com.krovex.launcher.launch.ManagedClientMod.bundledModVersion()), 16, true, Glass.ink()), BorderLayout.WEST);
        if (changelog.get("date") instanceof String d) head.add(LauncherStyle.text(d, 12, false, Glass.sub()), BorderLayout.EAST);
        head.setMaximumSize(new Dimension(Integer.MAX_VALUE, 26));
        card.add(head);
        String[][] sections = {{"new", "New"}, {"improved", "Improved"}, {"fixed", "Fixed"}};
        JPanel cols = new JPanel(new GridLayout(1, 0, 18, 0));
        if (compact) cols.setLayout(new GridLayout(0, 1, 0, 10));
        cols.setOpaque(false);
        cols.setAlignmentX(LEFT_ALIGNMENT);
        int lines = 0;
        for (String[] s : sections) {
            if (!(changelog.get(s[0]) instanceof List<?> items) || items.isEmpty()) continue;
            StringBuilder html = new StringBuilder("<html><div style='width:100%'>");
            for (Object o : items) html.append("<p style='margin-top:5px'>&bull;&nbsp;").append(escape(String.valueOf(o))).append("</p>");
            html.append("</div></html>");
            JPanel col = new JPanel(new BorderLayout(0, 4));
            col.setOpaque(false);
            col.add(LauncherStyle.text(s[1].toUpperCase(Locale.ROOT), 11, true, Glass.c(Glass.ACCENT_PALE)), BorderLayout.NORTH);
            JLabel body = LauncherStyle.text(html.toString(), 12, false, Glass.sub());
            body.setVerticalAlignment(SwingConstants.TOP);
            col.add(body, BorderLayout.CENTER);
            cols.add(col);
            lines = compact ? lines + items.size() + 1 : Math.max(lines, items.size());
        }
        if (cols.getComponentCount() == 0) return null;
        card.add(Box.createVerticalStrut(10));
        card.add(cols);
        // HTML labels report a one-line height, so the card gets a fixed height for about two wrapped lines per item
        int height = 66 + lines * (compact ? 36 : 52);
        card.setPreferredSize(new Dimension(400, height));
        card.setMaximumSize(new Dimension(Integer.MAX_VALUE, height));
        return card;
    }

    /**
     * The Home page inside its scroll area. It is always as wide as that area, so its rows shrink with a narrow window
     * instead of running out of it on the right (a plain panel is never made narrower than its widest row).
     */
    private static final class Page extends JPanel implements Scrollable {
        @Override public Dimension getPreferredScrollableViewportSize() { return getPreferredSize(); }
        @Override public int getScrollableUnitIncrement(Rectangle visible, int orientation, int direction) { return 20; }
        @Override public int getScrollableBlockIncrement(Rectangle visible, int orientation, int direction) {
            return Math.max(20, (orientation == SwingConstants.VERTICAL ? visible.height : visible.width) - 40);
        }
        @Override public boolean getScrollableTracksViewportWidth() { return true; }
        /** A page shorter than the window still fills it, as before. */
        @Override public boolean getScrollableTracksViewportHeight() {
            return getParent() instanceof JViewport port && port.getHeight() > getPreferredSize().height;
        }
    }

    /**
     * A right-aligned row that puts its parts where FlowLayout(RIGHT, gap, 0) does at a normal width. When the row is
     * too narrow, text fields give up width first, then the drop-down lists, so nothing is pushed out of the window.
     */
    private static final class ShrinkRow implements LayoutManager {
        private final int gap;

        ShrinkRow(int gap) { this.gap = gap; }

        @Override public void addLayoutComponent(String name, Component component) { }
        @Override public void removeLayoutComponent(Component component) { }

        /** The narrowest a part may get: a text field 96, a drop-down list 24 less than it wants, anything else stays. */
        private static int least(Component part) {
            int wanted = part.getPreferredSize().width;
            if (part instanceof javax.swing.text.JTextComponent) return Math.min(wanted, 96);
            if (part instanceof JComboBox<?>) return Math.max(60, wanted - 24);
            return wanted;
        }

        private Dimension size(Container parent, boolean smallest) {
            Insets in = parent.getInsets();
            int width = gap, height = 0;
            for (Component part : parent.getComponents()) {
                if (!part.isVisible()) continue;
                Dimension wanted = part.getPreferredSize();
                width += (smallest ? least(part) : wanted.width) + gap;
                height = Math.max(height, wanted.height);
            }
            return new Dimension(width + in.left + in.right, height + in.top + in.bottom);
        }

        @Override public Dimension preferredLayoutSize(Container parent) { return size(parent, false); }
        @Override public Dimension minimumLayoutSize(Container parent) { return size(parent, true); }

        @Override public void layoutContainer(Container parent) {
            Insets in = parent.getInsets();
            List<Component> parts = new java.util.ArrayList<>();
            for (Component part : parent.getComponents()) if (part.isVisible()) parts.add(part);
            if (parts.isEmpty()) return;
            int[] width = new int[parts.size()];
            int total = 0, rowHeight = 0;
            for (int i = 0; i < width.length; i++) {
                Dimension wanted = parts.get(i).getPreferredSize();
                width[i] = wanted.width;
                total += wanted.width;
                rowHeight = Math.max(rowHeight, wanted.height);
            }
            int room = parent.getWidth() - in.left - in.right - gap * (width.length + 1);
            for (int i = 0; i < width.length && total > room; i++) {
                if (!(parts.get(i) instanceof javax.swing.text.JTextComponent)) continue;
                int cut = Math.min(total - room, width[i] - least(parts.get(i)));
                width[i] -= cut;
                total -= cut;
            }
            boolean shrunk = true;
            while (total > room && shrunk) {            // the lists share what is still missing, a pixel at a time
                shrunk = false;
                for (int i = 0; i < width.length && total > room; i++) {
                    if (parts.get(i) instanceof JComboBox<?> && width[i] > least(parts.get(i))) {
                        width[i]--;
                        total--;
                        shrunk = true;
                    }
                }
            }
            int x = parent.getWidth() - in.right - gap - total - gap * (width.length - 1);
            for (int i = 0; i < width.length; i++) {
                Component part = parts.get(i);
                int height = part.getPreferredSize().height;
                part.setBounds(x, in.top + (rowHeight - height) / 2, width[i], height);
                x += width[i] + gap;
            }
        }
    }

    private static String escape(String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    /** A glass card with a hover lift that opens the instance on click. */
    private static JPanel glassCard(int radius, Runnable open) {
        float[] hover = {0};
        JPanel card = new JPanel() {
            @Override protected void paintComponent(Graphics graphics) {
                Graphics2D g = Glass.aa(graphics);
                Glass.glass(g, 0, 0, getWidth(), getHeight(), radius, false, false);
                Glass.hover(g, 0, 0, getWidth(), getHeight(), radius, hover[0]);
                g.dispose();
            }
        };
        card.setOpaque(false);
        card.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        Timer fade = new FrameTimer(null);
        boolean[] inside = {false};
        fade.addActionListener(e -> {
            float target = inside[0] ? 1f : 0f;
            hover[0] += (target - hover[0]) * FrameTimer.ease(.055);
            if (Math.abs(target - hover[0]) < .02f) { hover[0] = target; fade.stop(); }
            card.repaint();
        });
        card.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override public void mouseEntered(java.awt.event.MouseEvent e) { inside[0] = true; fade.start(); }
            @Override public void mouseExited(java.awt.event.MouseEvent e) {
                if (!card.contains(SwingUtilities.convertPoint(e.getComponent(), e.getPoint(), card))) { inside[0] = false; fade.start(); }
            }
            @Override public void mouseClicked(java.awt.event.MouseEvent e) {
                if (SwingUtilities.isLeftMouseButton(e)) open.run();
            }
        });
        return card;
    }

    private static void forwardClicks(JComponent card, Component... parts) {
        for (Component part : parts) {
            part.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            for (var listener : card.getMouseListeners()) part.addMouseListener(listener);
        }
    }

    private static JComponent art(Installation instance, KrovexTheme theme, int size, int radius) {
        JLabel icon = new JLabel(new KrovexArt(instance, size, radius));   // the Krovex K logo (tinted with the instance colour)
        icon.setPreferredSize(new Dimension(size, size));
        return icon;
    }

    /** Recently played row: 46px art, name, "loader · version · date", round play button. */
    private static JPanel recentCard(Installation instance, KrovexTheme theme, Consumer<Installation> open,
                                     Consumer<Installation> play) {
        JPanel card = glassCard(18, () -> open.accept(instance));
        card.setLayout(new BorderLayout(12, 0));
        card.setBorder(BorderFactory.createEmptyBorder(10, 12, 10, 12));
        JComponent icon = art(instance, theme, 46, 12);
        card.add(icon, BorderLayout.WEST);
        JPanel text = new JPanel(new GridLayout(2, 1));
        text.setOpaque(false);
        JLabel name = LauncherStyle.text(instance.name(), 14, true, Glass.ink());
        name.setToolTipText("Open " + instance.name());
        String date = DateTimeFormatter.ofPattern("MMM d", Locale.getDefault()).withZone(ZoneId.systemDefault())
                .format(Instant.ofEpochMilli(instance.lastPlayedEpochMs()));
        JLabel detail = LauncherStyle.text(instance.loaderDisplayLabel() + "  ·  " + instance.minecraftVersion()
                + "  ·  " + date, 12, false, Glass.sub());
        text.add(name);
        text.add(detail);
        card.add(text, BorderLayout.CENTER);
        JButton playButton = LauncherStyle.button("", false, () -> play.accept(instance));
        playButton.setIcon(MockupChrome.icon("play", 14));
        playButton.setBorder(BorderFactory.createEmptyBorder());
        playButton.setPreferredSize(new Dimension(36, 36));
        playButton.setToolTipText("Launch " + instance.name());
        playButton.getAccessibleContext().setAccessibleName("Launch " + instance.name());
        JPanel east = new JPanel(new GridBagLayout());
        east.setOpaque(false);
        east.add(playButton);
        card.add(east, BorderLayout.EAST);
        forwardClicks(card, icon, text, name, detail);
        return card;
    }

    /** Library card: 96px art, name, loader / version chips, Launch. */
    private static JPanel libraryCard(Installation instance, KrovexTheme theme, Consumer<Installation> open,
                                      Consumer<Installation> play, boolean compact) {
        JPanel card = glassCard(22, () -> open.accept(instance));
        card.setLayout(new BorderLayout(14, 0));
        card.setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 14));
        JComponent icon = art(instance, theme, 96, 16);
        card.add(icon, BorderLayout.WEST);
        JPanel text = new JPanel(new GridBagLayout());
        text.setOpaque(false);
        JLabel name = LauncherStyle.text(instance.name(), 17, true, Glass.ink());
        name.setToolTipText("Open " + instance.name());
        JPanel chips = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        chips.setOpaque(false);
        chips.add(LauncherStyle.chip(instance.loaderDisplayLabel()));
        chips.add(LauncherStyle.chip(instance.minecraftVersion()));
        var c = new GridBagConstraints();
        c.gridx = 0; c.weightx = 1; c.fill = GridBagConstraints.HORIZONTAL; c.anchor = GridBagConstraints.WEST;
        c.insets = new Insets(0, 0, 8, 0);
        text.add(name, c);
        c.gridy = 1; c.insets = new Insets(0, -6, 0, 0);
        text.add(chips, c);
        card.add(text, BorderLayout.CENTER);
        JButton launch = LauncherStyle.button(compact ? "" : "Launch", true, () -> play.accept(instance));
        launch.setIcon(MockupChrome.icon("play", 14));
        launch.setIconTextGap(8);
        launch.setBorder(BorderFactory.createEmptyBorder(0, 12, 0, 12));
        launch.setPreferredSize(new Dimension(compact ? 52 : 112, 46));
        launch.setToolTipText("Launch " + instance.name());
        launch.getAccessibleContext().setAccessibleName("Launch " + instance.name());
        JPanel east = new JPanel(new GridBagLayout());
        east.setOpaque(false);
        east.add(launch);
        card.add(east, BorderLayout.EAST);
        forwardClicks(card, icon, text, name, chips);
        return card;
    }
}
