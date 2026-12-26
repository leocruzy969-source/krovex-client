package com.krovex.launcher.ui;

import com.krovex.launcher.ui.components.AccountSidebarPanel;
import com.krovex.launcher.ui.deck.Deck;
import com.krovex.launcher.ui.deck.DeckButton;
import com.krovex.launcher.ui.deck.DeckCard;
import com.krovex.launcher.ui.deck.DeckChip;
import com.krovex.launcher.ui.deck.DeckText;

import javax.swing.*;
import java.awt.*;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.image.BufferedImage;
import java.util.Locale;

/**
 * A friend's profile over the launcher window (opened from a row of Home's Friends card), drawn like {@link DeckAlert}:
 * a dimmed veil in the window's glass pane and a deck card in the middle. It shows the skin face, the name, whether they
 * are online (and where) or when they were last online, whether the friendship is mutual, and what Krovex cosmetics they
 * wear (POST /outfits). Buttons: Remove friend (the card asks first), Close, and Join when they share a server.
 * Esc or a click outside closes it. Face and outfit are read off the event thread and filled in when they arrive.
 */
final class FriendProfile extends JPanel {
    // the cape server's keys and their names (copied from the game: Capes, Outfits, Pets, Trails); unknown = capitalised key
    private static final String[] CAPE_KEYS = {"purple", "theme", "midnight", "aurora", "ember", "mono",
            "sunset", "ocean", "forest", "galaxy", "stripes", "gold", "custom",
            "nightfall", "sakura", "obsidian", "arctic", "neon", "royal",
            "starfall", "flow", "pulse", "plasma", "lavalamp", "voltage", "fire", "cat"};
    private static final String[] CAPE_NAMES = {"Krovex Purple", "Theme colour", "Midnight", "Aurora", "Ember", "Monochrome",
            "Sunset", "Ocean", "Forest", "Galaxy", "Stripes", "Gold", "Custom colour",
            "Nightfall", "Sakura", "Obsidian", "Arctic", "Neon", "Royal",
            "Starfall", "Flow", "Pulse", "Plasma", "Lava Lamp", "Voltage", "Fire Cape", "Cat Cape"};
    private static final String[] WING_KEYS = {"angel", "dragon", "theme", "butterfly"};
    private static final String[] WING_NAMES = {"Angel", "Dragon", "Theme colour", "Butterfly"};
    private static final String[] HAT_KEYS = {"tophat", "crown", "bandana", "halo"};
    private static final String[] HAT_NAMES = {"Top hat", "Crown", "Bandana", "Halo"};
    private static final String[] PET_KEYS = {"slime", "cat", "bird", "ghost", "robot", "minik", "dragon", "bee", "fox", "penguin", "duck"};
    private static final String[] PET_NAMES = {"Slime", "Cat", "Bird", "Ghost", "Robot", "Mini K", "Dragon", "Bee", "Fox", "Penguin", "Duck"};
    private static final String[] TRAIL_KEYS = {"sparks", "hearts", "flames", "notes", "stars", "snow", "bubbles", "petals", "sparkle", "smoke"};
    private static final String[] TRAIL_NAMES = {"Theme sparks", "Hearts", "Flames", "Notes", "Stars", "Snow", "Bubbles", "Cherry petals", "Sparkle", "Smoke"};

    private static final int FACE = 72, FIGURE_W = 220, FIGURE_H = 300;

    private final JRootPane root;
    private final Component previousGlass;
    private final DeckCard card;
    private final JPanel outfitRows = new JPanel();
    private final FriendFigure figure = new FriendFigure();
    private final LauncherFriends.Friend friend;
    private BufferedImage face;
    private boolean open = true;

    /**
     * Opens the profile over {@code near}'s window. {@code join} (null = no Join button) and {@code remove} (null = no
     * Remove button) run after the popup closed; {@code joinTip} is Join's tooltip and {@code joinEnabled} false greys it.
     */
    static void open(Component near, LauncherFriends.Friend f, Runnable join, boolean joinEnabled, String joinTip, Runnable remove) {
        JRootPane root = near == null ? null : SwingUtilities.getRootPane(near);
        if (root == null || !root.isShowing() || f == null) return;
        new FriendProfile(root, f, join, joinEnabled, joinTip, remove);
    }

    private FriendProfile(JRootPane root, LauncherFriends.Friend f, Runnable join, boolean joinEnabled, String joinTip, Runnable remove) {
        super(null);
        this.root = root;
        this.previousGlass = root.getGlassPane();
        this.friend = f;
        setOpaque(false);
        addMouseListener(new MouseAdapter() {
            @Override public void mousePressed(java.awt.event.MouseEvent e) {
                if (!card.getBounds().contains(e.getPoint())) close();
            }
        });
        addMouseMotionListener(new MouseAdapter() { });

        card = new DeckCard(new BorderLayout(0, 0)).pad(22, 22, 20, 22).noTilt();
        JPanel column = new JPanel();
        column.setOpaque(false);
        column.setLayout(new BoxLayout(column, BoxLayout.Y_AXIS));

        // head: big face, name, status line, a chip for offline accounts / one-sided friendships
        JPanel head = new JPanel(new BorderLayout(18, 0));
        head.setOpaque(false);
        head.setAlignmentX(LEFT_ALIGNMENT);
        JComponent faceView = new JComponent() {
            @Override protected void paintComponent(Graphics graphics) {
                Graphics2D g = Deck.aa(graphics);
                AccountSidebarPanel.head(g, face, 0, 0, FACE, 14);
                g.setColor(Deck.line2());
                g.setStroke(new BasicStroke(1f));
                g.draw(Deck.round(.5f, .5f, FACE - 1, FACE - 1, 14));
                g.dispose();
            }
        };
        faceView.setPreferredSize(new Dimension(FACE, FACE));
        JPanel faceHolder = new JPanel(new BorderLayout());
        faceHolder.setOpaque(false);
        faceHolder.add(faceView, BorderLayout.NORTH);
        head.add(faceHolder, BorderLayout.WEST);

        JPanel who = new JPanel();
        who.setOpaque(false);
        who.setLayout(new BoxLayout(who, BoxLayout.Y_AXIS));
        who.add(Box.createVerticalStrut(4));
        DeckText name = new DeckText(f.name(), Deck.sans(600, 20, -.02f), Color.WHITE);
        name.setAlignmentX(LEFT_ALIGNMENT);
        who.add(name);
        who.add(Box.createVerticalStrut(8));
        who.add(statusLine(f));
        String chip = !f.mutual() ? "Request sent" : f.offlineAccount() ? "Offline account" : null;
        if (chip != null) {
            who.add(Box.createVerticalStrut(8));
            DeckChip c = new DeckChip(chip).caps().height(20);
            JPanel chipRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
            chipRow.setOpaque(false);
            chipRow.setAlignmentX(LEFT_ALIGNMENT);
            chipRow.add(c);
            who.add(chipRow);
        }
        head.add(who, BorderLayout.CENTER);
        column.add(head);

        column.add(Box.createVerticalStrut(18));
        JComponent rule = new JComponent() {
            @Override protected void paintComponent(Graphics graphics) {
                Graphics2D g = Deck.aa(graphics);
                Deck.divider(g, 0, 0, getWidth());
                g.dispose();
            }
        };
        rule.setAlignmentX(LEFT_ALIGNMENT);
        rule.setPreferredSize(new Dimension(10, 1));
        rule.setMaximumSize(new Dimension(Integer.MAX_VALUE, 1));
        column.add(rule);
        column.add(Box.createVerticalStrut(14));

        DeckText eyebrow = new DeckText("KROVEX OUTFIT", Deck.eyebrow(), Deck.muted());
        eyebrow.setAlignmentX(LEFT_ALIGNMENT);
        column.add(eyebrow);
        column.add(Box.createVerticalStrut(8));
        outfitRows.setOpaque(false);
        outfitRows.setLayout(new BoxLayout(outfitRows, BoxLayout.Y_AXIS));
        outfitRows.setAlignmentX(LEFT_ALIGNMENT);
        column.add(outfitRows);

        // buttons: Remove friend on the left; Close and Join on the right
        column.add(Box.createVerticalStrut(20));
        JPanel buttons = new JPanel(new BorderLayout());
        buttons.setOpaque(false);
        buttons.setAlignmentX(LEFT_ALIGNMENT);
        if (remove != null) {
            DeckButton rm = new DeckButton("Remove friend", Deck.Look.GHOST, () -> { close(); remove.run(); })
                    .icon("trash").height(34).fontSize(12.5f).padX(12);
            rm.getAccessibleContext().setAccessibleName("Remove " + f.name() + " from your friends");
            JPanel left = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
            left.setOpaque(false);
            left.add(rm);
            buttons.add(left, BorderLayout.WEST);
        }
        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        right.setOpaque(false);
        DeckButton closeButton = new DeckButton("Close", Deck.Look.NORMAL, this::close).height(34).padX(16);
        right.add(closeButton);
        DeckButton main = closeButton;
        if (join != null) {
            DeckButton j = new DeckButton("Join", Deck.Look.PRIMARY, () -> { close(); join.run(); }).height(34).padX(18);
            j.getAccessibleContext().setAccessibleName("Join " + f.name());
            j.setEnabled(joinEnabled);
            if (joinTip != null) j.setToolTipText(joinTip);
            right.add(j);
            if (joinEnabled) main = j;
        }
        buttons.add(right, BorderLayout.EAST);
        buttons.setMaximumSize(new Dimension(Integer.MAX_VALUE, 36));
        column.add(buttons);
        card.add(column, BorderLayout.CENTER);
        // their player, turning, with their cosmetics on (left of everything)
        JPanel figureHolder = new JPanel(new BorderLayout());
        figureHolder.setOpaque(false);
        figureHolder.setBorder(BorderFactory.createEmptyBorder(0, 0, 0, 22));
        figure.setPreferredSize(new Dimension(FIGURE_W, FIGURE_H));
        figureHolder.add(figure, BorderLayout.CENTER);
        card.add(figureHolder, BorderLayout.WEST);
        add(card);

        showOutfit(LauncherFriends.knownOutfit(f.uuid()), LauncherFriends.knownOutfit(f.uuid()) != null || f.uuid() == null);
        if (LauncherFriends.faceKnown(f.uuid())) face = LauncherFriends.face(f.uuid());
        if (f.offlineAccount() || f.uuid() == null) figure.look(null);
        else if (LauncherFriends.lookKnown(f.uuid())) figure.look(LauncherFriends.look(f.uuid()));
        load();

        InputMap keys = getInputMap(WHEN_IN_FOCUSED_WINDOW);
        keys.put(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "krovex.profile.close");
        getActionMap().put("krovex.profile.close", new AbstractAction() {
            @Override public void actionPerformed(java.awt.event.ActionEvent e) { close(); }
        });

        root.setGlassPane(this);
        setVisible(true);
        revalidate();
        repaint();
        DeckButton focus = main;
        SwingUtilities.invokeLater(focus::requestFocusInWindow);
    }

    /** Green dot + "Playing on x" / "Online", grey dot + "Last online 3 hours ago" / "Offline", or the waiting line. */
    private static JComponent statusLine(LauncherFriends.Friend f) {
        String text = !f.mutual() ? "Waiting for them to add you back"
                : f.online() ? (f.server() != null && !f.server().isEmpty() ? "Online \u00b7 playing on " + f.server() : "Online now")
                : f.agoMs() >= 0 ? "Last online " + ago(f.agoMs()) : "Offline";
        Color dot = f.online() ? Deck.live() : Deck.muted();
        JPanel row = new JPanel(new BorderLayout(8, 0));
        row.setOpaque(false);
        row.setAlignmentX(LEFT_ALIGNMENT);
        JComponent d = new JComponent() {
            @Override protected void paintComponent(Graphics graphics) {
                Graphics2D g = Deck.aa(graphics);
                Deck.dot(g, getWidth() / 2f, getHeight() / 2f, 9, dot);
                g.dispose();
            }
        };
        d.setPreferredSize(new Dimension(10, 18));
        row.add(d, BorderLayout.WEST);
        DeckText t = new DeckText(text, Deck.sans(500, 13), f.online() ? Color.WHITE : Deck.text2());
        if (f.server() != null) t.setToolTipText(f.server());
        row.add(t, BorderLayout.CENTER);
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 20));
        return row;
    }

    static String ago(long ms) {
        long m = ms / 60_000;
        if (m < 1) return "just now";
        if (m < 60) return m + (m == 1 ? " minute ago" : " minutes ago");
        long hr = m / 60;
        if (hr < 24) return hr + (hr == 1 ? " hour ago" : " hours ago");
        long d = hr / 24;
        return d + (d == 1 ? " day ago" : " days ago");
    }

    /** Face and outfit off the event thread; whatever arrives while the popup is still open is filled in. */
    private void load() {
        String uuid = friend.uuid();
        if (uuid == null) return;
        boolean needOutfit = LauncherFriends.knownOutfit(uuid) == null;
        boolean needFace = !friend.offlineAccount() && !LauncherFriends.faceKnown(uuid);
        if (!needOutfit && !needFace) return;
        Thread worker = new Thread(() -> {
            if (needOutfit) {
                LauncherFriends.Outfit o = LauncherFriends.outfit(uuid);
                SwingUtilities.invokeLater(() -> { if (open) showOutfit(o, true); });
            }
            if (needFace) {
                BufferedImage head = LauncherFriends.face(uuid);
                LauncherFriends.Look look = LauncherFriends.look(uuid);
                SwingUtilities.invokeLater(() -> { if (open) { if (head != null) face = head; figure.look(look); repaint(); } });
            }
        }, "krovex-friend-profile");
        worker.setDaemon(true);
        worker.start();
    }

    /** Fills the outfit list: "Loading..." until asked, then a row per worn piece, or a line when there is none. */
    private void showOutfit(LauncherFriends.Outfit o, boolean answered) {
        outfitRows.removeAll();
        if (answered) figure.outfit(o);
        if (!answered) outfitLine("Loading...");
        else if (o == null) outfitLine("Could not load their outfit right now.");
        else if (!o.any()) outfitLine("Not wearing any Krovex cosmetics right now.");
        else {
            if (o.cape() != null) outfitRow("Cape", capeName(o.cape()));
            if (o.wings() != null) outfitRow("Wings", SkyArt.of(o.wings()) >= 0 ? "Sky: " + SkyArt.name(SkyArt.of(o.wings())) : name(o.wings(), WING_KEYS, WING_NAMES));
            if (o.hat() != null) outfitRow("Hat", name(o.hat(), HAT_KEYS, HAT_NAMES));
            if (o.pet() != null) outfitRow("Pet", name(o.pet(), PET_KEYS, PET_NAMES));
            if (o.trail() != null) outfitRow("Trail", name(o.trail(), TRAIL_KEYS, TRAIL_NAMES));
        }
        outfitRows.revalidate();
        if (card != null) { card.revalidate(); revalidate(); }
        repaint();
    }

    private void outfitLine(String text) {
        DeckText t = DeckText.wrap(text, Deck.sans(400, 13), Deck.text2(), 0);
        t.setAlignmentX(LEFT_ALIGNMENT);
        outfitRows.add(t);
    }

    private void outfitRow(String label, String value) {
        JPanel row = new JPanel(new BorderLayout(12, 0));
        row.setOpaque(false);
        row.setAlignmentX(LEFT_ALIGNMENT);
        DeckText l = new DeckText(label, Deck.sans(500, 13), Deck.text2());
        JPanel labelColumn = new JPanel(new BorderLayout());   // fixed width, so the values line up
        labelColumn.setOpaque(false);
        labelColumn.add(l, BorderLayout.WEST);
        labelColumn.setPreferredSize(new Dimension(64, 24));
        row.add(labelColumn, BorderLayout.WEST);
        row.add(new DeckText(value, Deck.sans(600, 13), Color.WHITE), BorderLayout.CENTER);
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 24));
        outfitRows.add(row);
    }

    static String capeName(String key) {
        if (key.startsWith("custom-") && key.length() == 13) return "Custom colour (#" + key.substring(7).toUpperCase(Locale.ROOT) + ")";
        if (SkyArt.of(key) >= 0) return "Sky: " + SkyArt.name(SkyArt.of(key));
        return name(key, CAPE_KEYS, CAPE_NAMES);
    }

    private static String name(String key, String[] keys, String[] names) {
        for (int i = 0; i < keys.length; i++) if (keys[i].equals(key)) return names[i];
        return key.isEmpty() ? key : Character.toUpperCase(key.charAt(0)) + key.substring(1);
    }

    private void close() {
        if (!open) return;
        open = false;
        setVisible(false);
        if (root.getGlassPane() == this) {
            root.setGlassPane(previousGlass);
            previousGlass.setVisible(false);
        }
        root.repaint();
    }

    @Override public void doLayout() {
        int w = getWidth(), h = getHeight();
        int cw = Math.max(280, Math.min(440 + FIGURE_W + 22, w - 48));
        card.setSize(cw, 10);
        card.doLayout();
        int ch = Math.min(h - 32, card.getPreferredSize().height);
        card.setBounds((w - cw) / 2, Math.max(16, (h - ch) / 2), cw, ch);
        card.validate();
    }

    @Override protected void paintComponent(Graphics graphics) {
        Graphics2D g = Deck.aa(graphics);
        g.setColor(Deck.c(0x8C07060E));
        g.fillRect(0, 0, getWidth(), getHeight());
        g.dispose();
    }
}
