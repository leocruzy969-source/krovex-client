package com.krovex.launcher.ui;

import com.krovex.launcher.model.Installation;
import com.krovex.launcher.model.MicrosoftAccount;
import com.krovex.launcher.ui.deck.*;
import com.krovex.theme.KrovexTheme;

import javax.swing.*;
import java.awt.*;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * Home in the deck panel (design/launcher-deck/shots/home.png): page head, the hero for the primary (else last played)
 * instance with the landscape picture, What's new (returning players only, see {@link #showNews()}) or a Get going
 * card, and an aside with the Friends card and Recently played. The instance library lives on the Instances tab
 * ({@link LauncherInstances}).
 */
final class LauncherHome extends JPanel implements DeckPage {
    private final String hint;

    LauncherHome(List<Installation> instances, KrovexTheme theme, Consumer<Installation> open,
                 Consumer<Installation> play, Runnable create, Installation primary, boolean compact) {
        this(instances, theme, open, play, create, primary, compact, null, null, null);
    }

    /**
     * @param friends makes Home's Friends card for the instance Join should start (may be null: no card)
     * @param go      opens a header tab ("instances", "explore", "settings"); may be null
     * @param account the active account (footer hint), may be null
     */
    LauncherHome(List<Installation> instances, KrovexTheme theme, Consumer<Installation> open,
                 Consumer<Installation> play, Runnable create, Installation primary, boolean compact,
                 Function<Installation, JComponent> friends, Consumer<String> go, MicrosoftAccount account) {
        super(new BorderLayout());
        setOpaque(false);
        Consumer<String> nav = go == null ? key -> { } : go;
        hint = account == null ? "Add an account in the top right, then pick an instance and press Play."
                : "Signed in as " + account.minecraftUsername() + " · "
                + (account.isOffline() ? "Offline account" : "Microsoft account") + ". Pick an instance and press Play.";

        Installation featured = primary != null ? primary : instances.stream()
                .filter(i -> i.lastPlayedEpochMs() > 0)
                .max(Comparator.comparingLong(Installation::lastPlayedEpochMs))
                .orElse(instances.isEmpty() ? null : instances.get(0));

        add(new PageHead("Launcher", "Home", "ready when you are."), BorderLayout.NORTH);

        JComponent hero = new Hero(featured, primary != null && featured == primary, open, play, create);
        JComponent news = newsCard();
        JComponent second = news != null ? news : getGoing(nav, create, featured != null);
        JComponent friendCard = friends == null ? null : friends.apply(featured);
        JComponent recent = recentCard(instances, primary, open, play, create, nav);

        DeckScroll.Body body = new DeckScroll.Body(new HomeLayout(hero, second, friendCard, recent));
        body.add(hero);
        body.add(second);
        if (friendCard != null) body.add(friendCard);
        body.add(recent);
        add(DeckScroll.of(body), BorderLayout.CENTER);
    }

    @Override public String footerHint() { return hint; }

    /** Kept for callers of the old Home (the library moved to the Instances tab). */
    void showInstances() { }

    // ------------------------------------------------------------------ layout

    /**
     * Main column (hero, then What's new) and the 272 px aside (Friends, Recently played). The lower card of each column
     * stretches so both columns end on the same line, like the design.
     */
    private static final class HomeLayout implements LayoutManager {
        private final Component hero, second, friends, recent;
        private static final int TOP = 18, BOTTOM = 20, HERO_H = 228, FRIENDS_MIN = 228;

        HomeLayout(Component hero, Component second, Component friends, Component recent) {
            this.hero = hero;
            this.second = second;
            this.friends = friends;
            this.recent = recent;
        }

        private int mainWidth(Container p) { return p.getWidth() - Deck.PAD * 2 - Deck.ASIDE - 20; }

        private int[] heights(Container p) {
            int mw = Math.max(300, mainWidth(p));
            second.setSize(mw, second.getHeight());
            int secondH = second.getPreferredSize().height;
            int friendsH = friends == null ? 0 : Math.max(FRIENDS_MIN, friends.getPreferredSize().height);
            int recentH = recent.getPreferredSize().height;
            int main = HERO_H + Deck.GAP + secondH;
            int aside = (friends == null ? 0 : friendsH + Deck.GAP) + recentH;
            int total = Math.max(main, aside);
            return new int[] {secondH + (total - main), friendsH, recentH + (total - aside), total};
        }

        @Override public void addLayoutComponent(String name, Component comp) { }
        @Override public void removeLayoutComponent(Component comp) { }

        @Override public Dimension preferredLayoutSize(Container p) {
            return new Dimension(600, TOP + heights(p)[3] + BOTTOM);
        }

        @Override public Dimension minimumLayoutSize(Container p) { return preferredLayoutSize(p); }

        @Override public void layoutContainer(Container p) {
            int[] h = heights(p);
            int x = Deck.PAD, mw = mainWidth(p), ax = x + mw + 20, y = TOP;
            hero.setBounds(x, y, mw, HERO_H);
            second.setBounds(x, y + HERO_H + Deck.GAP, mw, h[0]);
            int ay = y;
            if (friends != null) {
                friends.setBounds(ax, ay, Deck.ASIDE, h[1]);
                ay += h[1] + Deck.GAP;
            }
            recent.setBounds(ax, ay, Deck.ASIDE, h[2]);
        }
    }

    // ------------------------------------------------------------------ hero

    /** The violet hero card: eyebrow, "Minecraft on Krovex", chips, Launch game / Instance details, status, picture. */
    private static final class Hero extends com.krovex.launcher.ui.deck.TiltPanel {
        private final Installation featured;
        private final JComponent eyebrow, title, chips, status, art;
        private final DeckButton launch, details;

        Hero(Installation featured, boolean isPrimary, Consumer<Installation> open, Consumer<Installation> play, Runnable create) {
            super(null);
            this.featured = featured;
            setOpaque(false);
            eyebrow = new DeckText(featured == null ? "GET STARTED" : isPrimary ? "PRIMARY INSTANCE" : "LAST PLAYED",
                    Deck.eyebrow(), new Color(255, 255, 255, 200));
            title = new TitleLine("Minecraft", " on Krovex", 34);
            chips = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
            chips.setOpaque(false);
            if (featured == null) {
                chips.add(new DeckChip("No instances yet").onColour());
            } else {
                if (isPrimary) chips.add(new DeckChip("Primary").caps().onColour().icon("starFilled"));
                chips.add(new DeckChip(featured.name()).onColour());
                chips.add(new DeckChip(featured.loaderDisplayLabel()).onColour());
                chips.add(new DeckChip(featured.minecraftVersion()).onColour());
            }
            launch = new DeckButton(featured == null ? "New instance" : "Launch game", Deck.Look.WHITE,
                    featured == null ? create : () -> play.accept(featured)).icon(featured == null ? "plus" : "play").height(44).fontSize(14.5f).padX(24);
            details = new DeckButton("Instance details", Deck.Look.GHOST, featured == null ? null : () -> open.accept(featured))
                    .height(44).fontSize(14.5f).padX(22);
            details.setVisible(featured != null);
            status = new StatusLine(featured);
            Icon picture = LaunchBanner.thumbnail(330, 180, 2, 16);
            art = new JComponent() {
                @Override protected void paintComponent(Graphics graphics) {
                    Icon icon = LaunchBanner.thumbnail(getWidth(), getHeight(), 2, 32);
                    if (icon == null) return;
                    Graphics2D g = Deck.aa(graphics);
                    icon.paintIcon(this, g, 0, 0);
                    g.dispose();
                }
            };
            art.setVisible(picture != null);
            for (JComponent c : new JComponent[] {eyebrow, title, chips, launch, details, status, art}) add(c);
            if (featured != null) {
                // greyed out like the instance page's Play button while this instance is launching or running
                launch.setEnabled(!com.krovex.launcher.ui.screens.InstancePage.launchActive(featured.id()));
                boolean[] shown = {false};
                Timer launchWatch = new Timer(250, null);
                launchWatch.addActionListener(e -> {
                    if (!launch.isDisplayable()) { if (shown[0]) launchWatch.stop(); return; }
                    shown[0] = true;
                    boolean free = !com.krovex.launcher.ui.screens.InstancePage.launchActive(featured.id());
                    if (launch.isEnabled() != free) { launch.setEnabled(free); status.repaint(); }
                });
                launchWatch.start();
            }
        }

        @Override public void doLayout() {
            int w = getWidth(), h = getHeight(), pad = 28;
            boolean showArt = art.isVisible() && w >= 640;
            int artW = showArt ? Math.min(330, Math.round(w * .36f)) : 0;
            int artH = Math.min(180, h - 48);
            if (showArt) art.setBounds(w - pad + 4 - artW, (h - artH) / 2, artW, artH);
            else art.setBounds(0, 0, 0, 0);
            int tw = w - pad * 2 - (showArt ? artW + 20 : 0);
            eyebrow.setBounds(pad, 26, tw, 16);
            title.setBounds(pad, 46, tw, 44);
            chips.setBounds(pad - 0, 100, tw, 22);
            int bw = launch.getPreferredSize().width, dw = details.getPreferredSize().width;
            launch.setBounds(pad, 138, bw, 44);
            if (pad + bw + 12 + dw <= pad + tw) details.setBounds(pad + bw + 12, 138, dw, 44);
            else details.setBounds(0, 0, 0, 0);
            status.setBounds(pad, 190, tw, 20);
        }

        @Override protected void paintComponent(Graphics graphics) {
            Graphics2D g = Deck.aa(graphics);
            int w = getWidth(), h = getHeight();
            if (Glass.roomAround(g, 0, 0, w, h)) Glass.shadow(g, 0, 0, w, h, 18, 12, 34, Glass.night() ? 0x66000000 : 0x597C3AED);
            Glass.piece(g, "deck-hero", 0, 0, w, h, 1, p -> {
                double a = Math.toRadians(120 - 90);
                float cx = w / 2f, cy = h / 2f, len = (float) (Math.abs(w * Math.cos(a)) + Math.abs(h * Math.sin(a))) / 2;
                float dx = (float) Math.cos(a) * len, dy = (float) Math.sin(a) * len;
                p.setPaint(new LinearGradientPaint(cx - dx, cy - dy, cx + dx, cy + dy, new float[] {0f, .35f, .7f, 1f},
                        Glass.night() ? new Color[] {Glass.raw(0xFF1B1E2E), Glass.raw(0xFF191C2B), Glass.raw(0xFF151826), Glass.raw(0xFF12141F)}
                                : new Color[] {Deck.c(0xFFB9A3FF), Deck.c(0xFF9A72F7), Deck.c(0xFF7C3AED), Deck.c(0xFF5B21B6)}));
                p.fill(Deck.round(0, 0, w, h, 18));
                p.setPaint(new RadialGradientPaint(new java.awt.geom.Point2D.Float(w * .15f, 0), w * .5f,
                        new float[] {0f, 1f}, new Color[] {new Color(255, 255, 255, Glass.night() ? 10 : 56), new Color(255, 255, 255, 0)}));
                p.fill(Deck.round(0, 0, w, h, 18));
                java.awt.geom.Area ring = new java.awt.geom.Area(Deck.round(0, 0, w, h, 18));
                ring.subtract(new java.awt.geom.Area(Deck.round(1, 1, w - 2, h - 2, 17)));
                p.setColor(Glass.night() ? new Color(167, 139, 250, 60) : new Color(255, 255, 255, 90));
                p.fill(ring);
            });
            g.dispose();
        }

        /** "Ready · Krovex Beta 1.0 · 33h 3m played" with a live dot (amber "Running" while the game runs). */
        private static final class StatusLine extends JComponent {
            private final Installation instance;

            StatusLine(Installation instance) { this.instance = instance; }

            @Override protected void paintComponent(Graphics graphics) {
                if (instance == null) return;
                Graphics2D g = Deck.aa(graphics);
                boolean running = com.krovex.launcher.ui.screens.InstancePage.launchActive(instance.id());
                Deck.dot(g, 4, getHeight() / 2f, 7, running ? Deck.warn() : Deck.live());
                String played = instance.playtimeSeconds() > 0 ? " · " + instance.formattedPlaytime() : "";
                String text = (running ? "Running" : "Ready") + " · Krovex " + label() + played;
                Deck.centredText(g, text, Deck.sans(400, 12.5f), new Color(255, 255, 255, 215), 14, 0, getHeight());
                g.dispose();
            }
        }
    }

    /** A title in Inter followed by Instrument Serif Italic accent words ("Minecraft <i>on Krovex</i>"). */
    static final class TitleLine extends DeckComponent {
        private final String plain, accent;
        private final float size;
        private final Color accentColour;

        TitleLine(String plain, String accent, float size) { this(plain, accent, size, new Color(255, 255, 255, 220)); }

        TitleLine(String plain, String accent, float size, Color accentColour) {
            this.plain = plain;
            this.accent = accent;
            this.size = size;
            this.accentColour = accentColour;
            getAccessibleContext().setAccessibleName(plain + accent);
        }

        @Override public Dimension getPreferredSize() {
            FontMetrics a = getFontMetrics(Deck.sans(500, size, -.035f)), b = getFontMetrics(Deck.serif(size + 1));
            return new Dimension(a.stringWidth(plain) + b.stringWidth(accent), a.getHeight());
        }

        @Override protected void paintComponent(Graphics graphics) {
            Graphics2D g = Deck.aa(graphics);
            Font a = Deck.sans(500, size, -.035f), b = Deck.serif(size + 1);
            FontMetrics m = g.getFontMetrics(a);
            int base = (getHeight() - m.getHeight()) / 2 + m.getAscent();
            g.setFont(a);
            g.setColor(Color.WHITE);
            g.drawString(plain, 0, base);
            int x = m.stringWidth(plain);
            if (x + g.getFontMetrics(b).stringWidth(accent) <= getWidth()) {
                g.setFont(b);
                g.setColor(accentColour);
                g.drawString(accent, x, base);
            }
            g.dispose();
        }
    }

    // ------------------------------------------------------------------ what's new

    private static java.util.Map<String, Object> changelog;
    private static boolean changelogRead;

    private static Boolean newsDecided;

    /** The changelog's label ("Beta 1.0"), else the bundled version. */
    static String label() {
        if (!changelogRead) { changelog = com.krovex.launcher.launch.ManagedClientMod.bundledChangelog(); changelogRead = true; }
        if (changelog != null && changelog.get("label") instanceof String l && !l.isBlank()) return l.trim();
        String v = com.krovex.launcher.launch.ManagedClientMod.bundledModVersion();
        return v == null ? "" : v;
    }

    /**
     * Whether the "What's new" card shows in this launcher run. Never for someone who has not played Krovex yet (the
     * game writes update-notes-seen.txt into the Krovex home on its first start); for a returning player only once per
     * set of notes (launcher-notes-seen.txt keeps the notes this launcher has already shown). Decided once per run, so
     * the card does not vanish while the player moves between pages.
     */
    private static boolean showNews() {
        if (newsDecided != null) return newsDecided;
        boolean show = false;
        try {
            String override = System.getenv("KROVEX_HOME");
            java.nio.file.Path home = override != null && !override.isBlank() ? java.nio.file.Path.of(override) : java.nio.file.Path.of(System.getProperty("user.home"), ".krovex");
            java.nio.file.Path played = home.resolve("update-notes-seen.txt"), mine = home.resolve("launcher-notes-seen.txt");
            StringBuilder b = new StringBuilder();
            for (String k : new String[] {"new", "improved", "fixed"}) b.append(k).append('=').append(changelog.get(k)).append('\n');
            String id = Integer.toHexString(b.toString().hashCode()) + "-" + b.length();
            String seen = java.nio.file.Files.isRegularFile(mine) ? java.nio.file.Files.readString(mine).trim() : "";
            show = java.nio.file.Files.isRegularFile(played) && !seen.equals(id);
            if (!seen.equals(id)) {   // first launch ever, or new notes: remember them either way
                java.nio.file.Files.createDirectories(home);
                java.nio.file.Files.writeString(mine, id);
            }
        } catch (java.io.IOException | RuntimeException ignored) { }
        newsDecided = show;
        return show;
    }

    /** "What's new in Krovex X": the bundled mod's changelog.json (New / Improved / Fixed), or null when it has none. */
    private static JComponent newsCard() {
        label();
        if (changelog == null || !showNews()) return null;
        DeckCard card = new DeckCard(new BorderLayout(0, 16)).pad(22, 24, 22, 24);
        JPanel head = new JPanel(new BorderLayout(12, 0));
        head.setOpaque(false);
        head.add(new TitleLine("What's new", "  in Krovex " + label(), 18, Deck.muted()), BorderLayout.CENTER);
        if (changelog.get("date") instanceof String d) head.add(new DeckText(d, Deck.mono(400, 12, .04f), Deck.text2()), BorderLayout.EAST);
        head.setPreferredSize(new Dimension(300, 26));
        card.add(head, BorderLayout.NORTH);
        String[][] sections = {{"new", "New"}, {"improved", "Improved"}, {"fixed", "Fixed"}};
        JPanel cols = new JPanel(new GridLayout(1, 0, 26, 0));
        cols.setOpaque(false);
        for (String[] s : sections) {
            if (!(changelog.get(s[0]) instanceof List<?> items) || items.isEmpty()) continue;
            JPanel col = new JPanel();
            col.setOpaque(false);
            col.setLayout(new BoxLayout(col, BoxLayout.Y_AXIS));
            DeckText heading = new DeckText(s[1].toUpperCase(Locale.ROOT), Deck.eyebrow(), Deck.muted());
            heading.setAlignmentX(LEFT_ALIGNMENT);
            col.add(heading);
            col.add(Box.createVerticalStrut(10));
            for (Object o : items) {
                DeckText item = DeckText.wrap(String.valueOf(o), Deck.sans(400, 13), Deck.c(0xFFE4DAFF), 0).bullet().lineGap(1.5f);
                item.setAlignmentX(LEFT_ALIGNMENT);
                col.add(item);
                col.add(Box.createVerticalStrut(8));
            }
            cols.add(col);
        }
        if (cols.getComponentCount() == 0) return null;
        card.add(cols, BorderLayout.CENTER);
        return card;
    }

    /**
     * Shown instead of What's new: what this build brings in one line, then three ways to go on (Explore, Instances,
     * Appearance). The label and version come from the bundled build (changelog.json / the mod jar), never typed here.
     */
    private static JComponent getGoing(Consumer<String> go, Runnable create, boolean hasInstance) {
        DeckCard card = new DeckCard(new BorderLayout(0, 16)).pad(22, 24, 22, 24);
        JPanel head = new JPanel(new BorderLayout(12, 0));
        head.setOpaque(false);
        head.add(new TitleLine("Get going", "  with Krovex " + label(), 18, Deck.muted()), BorderLayout.CENTER);
        String version = com.krovex.launcher.launch.ManagedClientMod.bundledModVersion();
        if (version != null && !version.isBlank()) {
            JPanel chip = new JPanel(new GridBagLayout());
            chip.setOpaque(false);
            chip.add(new DeckChip("v" + version).accent());
            head.add(chip, BorderLayout.EAST);
        }
        head.setPreferredSize(new Dimension(300, 26));
        JPanel top = new JPanel(new BorderLayout(0, 8));
        top.setOpaque(false);
        top.add(head, BorderLayout.NORTH);
        top.add(DeckText.wrap("New in this build: " + Glass.LOOKS.size() + " launcher themes with a top bar that follows them. "
                + "In game: a title screen you build, smoother skies, and themes with a base and an accent colour.",
                Deck.sans(400, 13), Deck.text2(), 2), BorderLayout.CENTER);
        card.add(top, BorderLayout.NORTH);
        JPanel row = new JPanel(new GridLayout(1, 3, 14, 0));
        row.setOpaque(false);
        row.add(goTile("compass", "Explore mods", "Mods, packs and shaders from Modrinth, added in one click.",
                hasInstance ? () -> go.accept("explore") : create));
        row.add(goTile("grid", "All instances", "Search, sort, import a modpack or start a new one.", () -> go.accept("instances")));
        row.add(goTile("palette", "Make it yours", "Pick from " + Glass.LOOKS.size() + " themes and a font in Settings.",
                () -> go.accept("settings")));
        card.add(row, BorderLayout.CENTER);
        return card;
    }

    /** A Get going tile: accent icon tile on the left, title and one or two lines of text beside it, hover lift. */
    private static JComponent goTile(String icon, String title, String text, Runnable action) {
        DeckCard tile = new DeckCard(new BorderLayout(14, 0)).well().radius(14).pad(16, 16, 16, 16).hoverable();
        tile.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        DeckTile badge = new DeckTile(38, 11, icon).colours(Glass.themed(0xFFA78BFA), Glass.themed(0xFF6D28D9));
        JPanel left = new JPanel(new BorderLayout());
        left.setOpaque(false);
        left.add(badge, BorderLayout.NORTH);
        tile.add(left, BorderLayout.WEST);
        JPanel words = new JPanel(new BorderLayout(0, 5));
        words.setOpaque(false);
        words.add(new DeckText(title, Deck.sans(600, 14.5f), Color.WHITE), BorderLayout.NORTH);
        words.add(DeckText.wrap(text, Deck.sans(400, 13), Deck.text2(), 3), BorderLayout.CENTER);
        tile.add(words, BorderLayout.CENTER);
        tile.getAccessibleContext().setAccessibleName(title);
        java.awt.event.MouseAdapter click = new java.awt.event.MouseAdapter() {
            @Override public void mouseClicked(java.awt.event.MouseEvent e) { if (SwingUtilities.isLeftMouseButton(e)) action.run(); }
        };
        forward(tile, click);
        return tile;
    }

    private static void forward(Component c, java.awt.event.MouseListener l) {
        c.addMouseListener(l);
        if (c instanceof Container k) for (Component child : k.getComponents()) forward(child, l);
    }

    // ------------------------------------------------------------------ recently played

    private static JComponent recentCard(List<Installation> instances, Installation primary, Consumer<Installation> open,
                                         Consumer<Installation> play, Runnable create, Consumer<String> go) {
        DeckCard card = new DeckCard(null).pad(18, 18, 14, 18);
        card.setLayout(new BoxLayout(card, BoxLayout.Y_AXIS));
        JPanel head = new JPanel(new BorderLayout(8, 0));
        head.setOpaque(false);
        head.setAlignmentX(LEFT_ALIGNMENT);
        head.add(new DeckText("Recently played", Deck.sans(600, 15), Color.WHITE), BorderLayout.CENTER);
        // short label: "All instances →" left the title no room ("Recently pla...") in the 272 px column
        DeckButton all = new DeckButton("See all →", Deck.Look.NORMAL, () -> go.accept("instances")).height(26).fontSize(12).padX(11);
        all.setToolTipText("All instances");
        JPanel allHolder = new JPanel(new GridBagLayout());
        allHolder.setOpaque(false);
        allHolder.add(all);
        head.add(allHolder, BorderLayout.EAST);
        head.setMaximumSize(new Dimension(Integer.MAX_VALUE, 30));
        card.add(head);
        card.add(Box.createVerticalStrut(10));
        List<Installation> recent = instances.stream()
                .sorted(Comparator.comparingLong(Installation::lastPlayedEpochMs).reversed()
                        .thenComparing(Installation::name, String.CASE_INSENSITIVE_ORDER))
                .limit(3).toList();
        if (recent.isEmpty()) {
            DeckText none = DeckText.wrap("No instances yet. Make one to start playing.", Deck.sans(400, 12.5f), Deck.text2(), 3);
            none.setAlignmentX(LEFT_ALIGNMENT);
            card.add(none);
            card.add(Box.createVerticalStrut(12));
            DeckButton make = new DeckButton("New instance", Deck.Look.PRIMARY, create).icon("plus").height(36).stretch();
            make.setAlignmentX(LEFT_ALIGNMENT);
            card.add(make);
        }
        for (Installation i : recent) {
            card.add(new RecentRow(i, primary != null && primary.id().equals(i.id()), open, play));
        }
        card.add(Box.createVerticalGlue());
        return card;
    }

    /** The primary instance's name with a small lavender star after it. */
    private static final class NameStar extends DeckComponent {
        private final String name;

        NameStar(String name) { this.name = name; getAccessibleContext().setAccessibleName(name + ", primary"); }

        @Override protected void paintComponent(Graphics graphics) {
            Graphics2D g = Deck.aa(graphics);
            Font f = Deck.sans(600, 13.5f);
            FontMetrics m = g.getFontMetrics(f);
            String shown = name;
            int room = getWidth() - 18;
            if (m.stringWidth(shown) > room) {
                while (shown.length() > 1 && m.stringWidth(shown + "\u2026") > room) shown = shown.substring(0, shown.length() - 1);
                shown += "\u2026";
            }
            Deck.centredText(g, shown, f, Color.WHITE, 0, 0, getHeight());
            DeckIcons.paint(g, "starFilled", m.stringWidth(shown) + 5, (getHeight() - 11) / 2f, 11, Deck.c(Deck.L1), 1.6f);
            g.dispose();
        }
    }

    /** A Recently played row: instance tile, name (+ star for the primary), loader / version chips, round play. */
    private static final class RecentRow extends com.krovex.launcher.ui.deck.TiltPanel {
        RecentRow(Installation i, boolean primary, Consumer<Installation> open, Consumer<Installation> play) {
            super(new BorderLayout(10, 0));
            steady();
            setOpaque(false);
            setAlignmentX(LEFT_ALIGNMENT);
            setBorder(BorderFactory.createEmptyBorder(10, 0, 10, 0));
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setToolTipText("Open " + i.name());
            add(new DeckTile(36, 10, null).instanceColour(i.logoId()), BorderLayout.WEST);
            JPanel text = new JPanel(new GridLayout(2, 1, 0, 2));
            text.setOpaque(false);
            text.add(primary ? new NameStar(i.name()) : new DeckText(i.name(), Deck.sans(600, 13.5f), Color.WHITE));
            JPanel chips = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
            chips.setBorder(BorderFactory.createEmptyBorder(0, -4, 0, 0));
            chips.setOpaque(false);
            chips.add(new DeckChip(i.loaderDisplayLabel()).height(18));
            chips.add(new DeckChip(i.minecraftVersion()).height(18));
            text.add(chips);
            add(text, BorderLayout.CENTER);
            DeckButton go = DeckButton.iconButton("play", "Launch " + i.name(), () -> play.accept(i));
            if (primary) go.look(Deck.Look.ACTIVE);
            go.setForeground(Color.WHITE);
            JPanel east = new JPanel(new GridBagLayout());
            east.setOpaque(false);
            east.add(go);
            add(east, BorderLayout.EAST);
            java.awt.event.MouseAdapter click = new java.awt.event.MouseAdapter() {
                @Override public void mouseClicked(java.awt.event.MouseEvent e) { if (SwingUtilities.isLeftMouseButton(e)) open.accept(i); }
            };
            addMouseListener(click);
            for (Component c : new Component[] {text, chips}) c.addMouseListener(click);
            for (Component c : text.getComponents()) c.addMouseListener(click);
        }

        @Override public Dimension getMaximumSize() { return new Dimension(Integer.MAX_VALUE, getPreferredSize().height); }

        @Override protected void paintComponent(Graphics graphics) {
            Graphics2D g = Deck.aa(graphics);
            Deck.divider(g, 0, 0, getWidth());
            g.dispose();
        }
    }
}
