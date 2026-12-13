package com.krovex.launcher.ui;

import com.krovex.launcher.model.Installation;
import com.krovex.launcher.model.MicrosoftAccount;

import javax.swing.*;
import java.awt.*;
import java.awt.event.HierarchyEvent;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Properties;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;

/**
 * Home's "Friends" card: Krovex friends who are online, with Join for the ones who share their server.
 * Off until the player turns it on (setting "friends.launcher", also in Settings &gt; Privacy); nothing is sent
 * before that. While the card is on screen the list is read again every 60 s; all network runs off the event thread.
 */
final class FriendsCard extends JPanel {
    static final String KEY = "friends.launcher";
    private static final int REFRESH_MS = 60_000, MAX_ROWS = 6, MAX_REQUESTS = 4;

    // shared by every Home rebuild, so coming back to Home shows the last list at once and does not ask again early
    private static LauncherFriends.Result last;
    private static long lastAsked;
    private static boolean busy;
    private static String lastWho = "";

    private final LauncherPreferences prefs;
    private final Supplier<MicrosoftAccount> account;
    private final UnaryOperator<MicrosoftAccount> freshToken;
    private final Installation instance;
    private final Consumer<Installation> play;
    private final Timer timer = new Timer(REFRESH_MS, e -> refresh(false));
    private final JLabel status = LauncherStyle.text("", 12, false, Glass.sub());
    private final JPanel body = new JPanel();
    // the "Add a friend" row lives outside body, so a list refresh never clears what is being typed
    private final JPanel addRow = new JPanel(new BorderLayout(10, 0));
    private final JTextField addField = new JTextField(12) {
        @Override protected void paintComponent(Graphics graphics) {
            Graphics2D g = Glass.aa(graphics);
            Glass.input(g, 0, 0, getWidth(), getHeight(), 12, isFocusOwner());
            if (getText().isEmpty() && !isFocusOwner()) {
                g.setFont(getFont());
                g.setColor(Glass.muted());
                FontMetrics m = g.getFontMetrics();
                g.drawString("Minecraft name", 12, (getHeight() - m.getHeight()) / 2 + m.getAscent());
            }
            g.dispose();
            super.paintComponent(graphics);
        }
    };
    private JButton addButton;
    private boolean adding;
    private String note = "";

    /**
     * @param instance   the instance Join starts (Home's featured one: the primary, else the last played), may be null
     * @param play       starts an instance the way Home's "Launch game" does
     * @param freshToken gives the account a valid Minecraft access token (the launcher's own session refresh)
     */
    FriendsCard(LauncherPreferences prefs, Supplier<MicrosoftAccount> account, UnaryOperator<MicrosoftAccount> freshToken,
                Installation instance, Consumer<Installation> play) {
        this.prefs = prefs;
        this.account = account;
        this.freshToken = freshToken;
        this.instance = instance;
        this.play = play;
        setOpaque(false);
        setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
        setBorder(BorderFactory.createEmptyBorder(16, 20, 16, 20));
        setAlignmentX(LEFT_ALIGNMENT);

        JPanel head = new JPanel(new BorderLayout(12, 0));
        head.setOpaque(false);
        head.setAlignmentX(LEFT_ALIGNMENT);
        head.add(LauncherStyle.text("Friends", 16, true, Glass.ink()), BorderLayout.WEST);
        head.add(status, BorderLayout.EAST);
        head.setMaximumSize(new Dimension(Integer.MAX_VALUE, 26));
        add(head);
        add(Box.createVerticalStrut(10));
        body.setOpaque(false);
        body.setLayout(new BoxLayout(body, BoxLayout.Y_AXIS));
        body.setAlignmentX(LEFT_ALIGNMENT);
        add(body);

        addRow.setOpaque(false);
        addRow.setAlignmentX(LEFT_ALIGNMENT);
        addRow.setBorder(BorderFactory.createEmptyBorder(8, 0, 0, 0));
        addRow.add(LauncherStyle.text("Add a friend", 12, true, Glass.ink()), BorderLayout.WEST);
        addField.setOpaque(false);
        addField.setBorder(BorderFactory.createEmptyBorder(0, 12, 0, 12));
        addField.setFont(Glass.body(false, 13));
        addField.setForeground(Glass.ink());
        addField.setCaretColor(Glass.ink());
        addField.getAccessibleContext().setAccessibleName("Minecraft name of the friend to add");
        addField.addFocusListener(new java.awt.event.FocusAdapter() {
            @Override public void focusGained(java.awt.event.FocusEvent e) { addField.repaint(); }
            @Override public void focusLost(java.awt.event.FocusEvent e) { addField.repaint(); }
        });
        addField.addActionListener(e -> addByName());
        addRow.add(addField, BorderLayout.CENTER);
        addButton = LauncherStyle.button("Add", true, this::addByName);
        addButton.setFont(Glass.body(true, 12));
        addButton.setBorder(BorderFactory.createEmptyBorder(0, 12, 0, 12));
        addButton.setPreferredSize(new Dimension(70, 34));
        addRow.add(addButton, BorderLayout.EAST);
        addRow.setPreferredSize(new Dimension(400, 42));
        addRow.setMaximumSize(new Dimension(Integer.MAX_VALUE, 42));
        addRow.setVisible(false);
        add(addRow);

        timer.setInitialDelay(REFRESH_MS);
        addHierarchyListener(e -> {
            if ((e.getChangeFlags() & HierarchyEvent.SHOWING_CHANGED) == 0) return;
            if (isShowing()) {
                rebuild();
                if (on()) { timer.restart(); refresh(false); }
            } else timer.stop();
        });
        rebuild();
    }

    private boolean on() { return prefs.flag(KEY, false); }

    @Override public Dimension getMaximumSize() { return new Dimension(Integer.MAX_VALUE, getPreferredSize().height); }

    @Override protected void paintComponent(Graphics graphics) {
        Graphics2D g = Glass.aa(graphics);
        Glass.glass(g, 0, 0, getWidth(), getHeight(), 22, false, false);
        g.dispose();
    }

    /** Asks the server (off the event thread) unless a request is running or the last one is younger than a minute. */
    private void refresh(boolean force) {
        if (!on()) { timer.stop(); return; }
        if (!isShowing()) { timer.stop(); return; }
        long now = System.currentTimeMillis();
        MicrosoftAccount who = account.get();
        String whoKey = who == null ? "" : who.accountId() + ":" + who.minecraftUsername();
        if (!busy && !whoKey.equals(lastWho)) { lastWho = whoKey; last = null; force = true; }   // another account: never show the old list
        if (busy || (!force && last != null && now - lastAsked < REFRESH_MS - 5_000)) return;
        busy = true;
        lastAsked = now;
        if (last == null) rebuild();
        Thread worker = new Thread(() -> {
            LauncherFriends.Result result;
            try {
                result = LauncherFriends.fetch(who, freshToken);
            } catch (Throwable t) {
                result = LauncherFriends.Result.of(LauncherFriends.State.UNREACHABLE);
            }
            LauncherFriends.Result shown = result;
            SwingUtilities.invokeLater(() -> {
                busy = false;
                if (!prefs.flag(KEY, false)) { last = null; LauncherFriends.forget(); }
                else last = shown;
                rebuild();
            });
        }, "krovex-friends");
        worker.setDaemon(true);
        worker.start();
    }

    private void turnOn() {
        Properties changes = new Properties();
        changes.setProperty(KEY, "true");
        try {
            prefs.save(changes);
        } catch (java.io.IOException error) {
            note = "The setting could not be saved.";
            rebuild();
            return;
        }
        note = "";
        rebuild();
        timer.restart();
        refresh(true);
    }

    private void addByName() {
        String name = addField.getText().strip();
        if (name.isEmpty()) return;
        if (!name.matches("[A-Za-z0-9_]{1,16}")) {
            note = "A Minecraft name is 1 to 16 letters, numbers or _.";
            rebuild();
            return;
        }
        addFriend("name", name, name);
    }

    /** POST /friends off the event thread (key "name" or "uuid"), then a status line and a fresh list. */
    private void addFriend(String key, String value, String shownName) {
        if (adding || !on()) return;
        MicrosoftAccount who = account.get();
        // decided from the list on screen: somebody who already added you becomes a friend at once
        boolean wasRequest = false, wasFriend = false;
        if (last != null) {
            for (LauncherFriends.Request q : last.requests())
                if (q.uuid().equals(value) || q.name().equalsIgnoreCase(value)) wasRequest = true;
            for (LauncherFriends.Friend f : last.friends()) if (f.name().equalsIgnoreCase(value)) wasFriend = true;
        }
        boolean request = wasRequest, friend = wasFriend;
        adding = true;
        note = "Adding " + shownName + "...";
        rebuild();
        Thread worker = new Thread(() -> {
            LauncherFriends.AddResult result;
            try {
                result = LauncherFriends.add(who, freshToken, key, value);
            } catch (Throwable t) {
                result = new LauncherFriends.AddResult(LauncherFriends.Added.FAILED, null);
            }
            LauncherFriends.AddResult got = result;
            SwingUtilities.invokeLater(() -> {
                adding = false;
                String name = got.name() != null ? got.name() : shownName;
                note = switch (got.what()) {
                    case OK -> friend ? name + " is already in your friends list."
                            : request ? "You and " + name + " are now friends."
                            : "Request sent to " + name + ". You see each other online once they add you back.";
                    case NOT_FOUND -> name + " was not found: they need to use Krovex once first.";
                    case LIMIT -> "Your friends list is full (200).";
                    case SELF -> "That is you.";
                    case BAD -> "Could not add " + name + ".";
                    default -> "Could not reach the Krovex server. Try again in a moment.";
                };
                if (got.what() == LauncherFriends.Added.OK && "name".equals(key)) addField.setText("");
                rebuild();
                if (got.what() == LauncherFriends.Added.OK) refresh(true);
            });
        }, "krovex-friends-add");
        worker.setDaemon(true);
        worker.start();
    }

    private void rebuild() {
        body.removeAll();
        addRow.setVisible(on() && last != null && last.state() == LauncherFriends.State.OK);
        addField.setEnabled(!adding);
        addButton.setEnabled(!adding);
        if (!on()) {
            // switched off (here or in Settings): forget the sign-in and the list
            last = null;
            LauncherFriends.forget();
            status.setText("Off");
            JPanel row = new JPanel(new BorderLayout(14, 0));
            row.setOpaque(false);
            row.setAlignmentX(LEFT_ALIGNMENT);
            row.add(LauncherStyle.text("<html>See which of your Krovex friends are online and join them from here. "
                    + "Turning it on signs this launcher in to the Krovex server with your Minecraft account.</html>",
                    12, false, Glass.sub()), BorderLayout.CENTER);
            JButton enable = LauncherStyle.button("Turn on", true, this::turnOn);
            enable.setFont(Glass.body(true, 13));
            enable.setPreferredSize(new Dimension(Math.max(104, enable.getPreferredSize().width), 38));
            JPanel east = new JPanel(new GridBagLayout());
            east.setOpaque(false);
            east.add(enable);
            row.add(east, BorderLayout.EAST);
            row.setPreferredSize(new Dimension(400, 52));
            row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 52));
            body.add(row);
        } else if (last == null) {
            status.setText("");
            line(busy ? "Looking for your friends..." : "Friends are on.");
        } else if (last.state() != LauncherFriends.State.OK) {
            status.setText("");
            line(switch (last.state()) {
                case NO_ACCOUNT -> "Add an account to see your friends.";
                case START_GAME -> "Start the game once to sign in, then your friends show up here.";
                case NAME_TAKEN -> "Another player already uses this offline name on Krovex, so friends are not available.";
                case SESSION -> "Your Minecraft session could not be checked. Start the game once to sign in.";
                default -> "The Krovex server could not be reached. Trying again in a minute.";
            });
        } else {
            List<LauncherFriends.Friend> online = last.friends().stream().filter(LauncherFriends.Friend::online).toList();
            int offline = last.friends().size() - online.size();
            status.setText(online.size() + " online");
            if (last.friends().isEmpty()) line("No friends yet. Add one below by Minecraft name.");
            else if (online.isEmpty()) line("None of your friends are online right now.");
            int rows = 0;
            for (LauncherFriends.Friend f : online) {
                if (rows == MAX_ROWS) { line("+ " + (online.size() - MAX_ROWS) + " more online"); break; }
                body.add(friendRow(f));
                body.add(Box.createVerticalStrut(6));
                rows++;
            }
            if (offline > 0) line(offline + " offline");
            List<LauncherFriends.Request> requests = last.requests();
            if (!requests.isEmpty()) {
                JLabel title = LauncherStyle.text("FRIEND REQUESTS", 11, true, Glass.c(Glass.ACCENT_PALE));
                title.setAlignmentX(LEFT_ALIGNMENT);
                title.setBorder(BorderFactory.createEmptyBorder(8, 0, 6, 0));
                body.add(title);
                for (int i = 0; i < requests.size() && i < MAX_REQUESTS; i++) {
                    body.add(requestRow(requests.get(i)));
                    body.add(Box.createVerticalStrut(6));
                }
                if (requests.size() > MAX_REQUESTS) line("+" + (requests.size() - MAX_REQUESTS) + " more");
            }
        }
        if (!note.isEmpty()) {
            JLabel n = LauncherStyle.text(note, 12, true, Glass.c(Glass.ACCENT_PALE));
            n.setAlignmentX(LEFT_ALIGNMENT);
            body.add(Box.createVerticalStrut(4));
            body.add(n);
        }
        body.revalidate();
        revalidate();
        repaint();
    }

    private void line(String text) {
        JLabel label = LauncherStyle.text(text, 12, false, Glass.sub());
        label.setAlignmentX(LEFT_ALIGNMENT);
        label.setBorder(BorderFactory.createEmptyBorder(2, 0, 2, 0));
        body.add(label);
    }

    /** Somebody who added you: name and "Add back" (the server has no route to refuse a request, so there is no Ignore). */
    private JPanel requestRow(LauncherFriends.Request q) {
        JPanel row = new JPanel(new BorderLayout(10, 0)) {
            @Override protected void paintComponent(Graphics graphics) {
                Graphics2D g = Glass.aa(graphics);
                Glass.chip(g, 0, 0, getWidth(), getHeight());
                g.dispose();
            }
        };
        row.setOpaque(false);
        row.setAlignmentX(LEFT_ALIGNMENT);
        row.setBorder(BorderFactory.createEmptyBorder(4, 12, 4, 8));
        JPanel text = new JPanel(new GridLayout(2, 1));
        text.setOpaque(false);
        text.add(LauncherStyle.text(q.offlineAccount() ? q.name() + "  (offline account)" : q.name(), 13, true, Glass.ink()));
        text.add(LauncherStyle.text("Added you as a friend", 12, false, Glass.sub()));
        row.add(text, BorderLayout.CENTER);
        JButton back = LauncherStyle.button("Add back", true, () -> addFriend("uuid", q.uuid(), q.name()));
        back.setFont(Glass.body(true, 12));
        back.setBorder(BorderFactory.createEmptyBorder(0, 12, 0, 12));
        back.setPreferredSize(new Dimension(96, 32));
        back.setEnabled(!adding);
        back.getAccessibleContext().setAccessibleName("Add " + q.name() + " back");
        JPanel east = new JPanel(new GridBagLayout());
        east.setOpaque(false);
        east.add(back);
        row.add(east, BorderLayout.EAST);
        row.setPreferredSize(new Dimension(400, 44));
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 44));
        return row;
    }

    /** One online friend: green dot, name, what they do, Join when they share a server. */
    private JPanel friendRow(LauncherFriends.Friend f) {
        JPanel row = new JPanel(new BorderLayout(10, 0)) {
            @Override protected void paintComponent(Graphics graphics) {
                Graphics2D g = Glass.aa(graphics);
                Glass.chip(g, 0, 0, getWidth(), getHeight());
                g.dispose();
            }
        };
        row.setOpaque(false);
        row.setAlignmentX(LEFT_ALIGNMENT);
        row.setBorder(BorderFactory.createEmptyBorder(6, 12, 6, 8));
        JComponent dot = new JComponent() {
            @Override protected void paintComponent(Graphics graphics) {
                Graphics2D g = Glass.aa(graphics);
                g.setColor(Glass.raw(0xFF4ADE80));
                g.fillOval((getWidth() - 9) / 2, (getHeight() - 9) / 2, 9, 9);
                g.dispose();
            }
        };
        dot.setPreferredSize(new Dimension(12, 12));
        row.add(dot, BorderLayout.WEST);
        JPanel text = new JPanel(new GridLayout(2, 1));
        text.setOpaque(false);
        text.add(LauncherStyle.text(f.offlineAccount() ? f.name() + "  (offline account)" : f.name(), 13, true, Glass.ink()));
        JLabel doing = LauncherStyle.text(f.server() != null ? "Playing on " + f.server() : "Online", 12, false, Glass.sub());
        if (f.server() != null) doing.setToolTipText(f.server());
        text.add(doing);
        row.add(text, BorderLayout.CENTER);
        if (f.server() != null) {
            JButton join = LauncherStyle.button("Join", true, () -> join(f));
            join.setFont(Glass.body(true, 12));
            join.setBorder(BorderFactory.createEmptyBorder(0, 12, 0, 12));
            join.setPreferredSize(new Dimension(70, 32));
            join.getAccessibleContext().setAccessibleName("Join " + f.name());
            if (instance == null) {
                join.setEnabled(false);
                join.setToolTipText("Create an instance first.");
            } else join.setToolTipText("Start " + instance.name() + " and join " + f.server());
            JPanel east = new JPanel(new GridBagLayout());
            east.setOpaque(false);
            east.add(join);
            row.add(east, BorderLayout.EAST);
        }
        row.setPreferredSize(new Dimension(400, 46));
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 46));
        return row;
    }

    /** Leaves the address for the game (config/krovex-client/join-on-start.txt) and starts the instance like Launch game. */
    private void join(LauncherFriends.Friend f) {
        String address = f.server();
        if (instance == null || address == null || !LauncherFriends.ADDRESS.matcher(address).matches()) return;
        if (com.krovex.launcher.ui.screens.InstancePage.launchActive(instance.id())) {
            note = instance.name() + " is already running. Join " + f.name() + " from the game's Friends page.";
            rebuild();
            return;
        }
        try {
            Path dir = instance.gameDirectory().resolve("config").resolve("krovex-client");
            Files.createDirectories(dir);
            Files.writeString(dir.resolve("join-on-start.txt"), address, StandardCharsets.UTF_8);
        } catch (Exception error) {
            note = "Could not prepare the join. Start the game and join from its Friends page.";
            rebuild();
            return;
        }
        note = "Starting " + instance.name() + " to join " + f.name() + "...";
        rebuild();
        play.accept(instance);
    }
}
