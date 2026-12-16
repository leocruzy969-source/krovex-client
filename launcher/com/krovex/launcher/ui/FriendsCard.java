package com.krovex.launcher.ui;

import com.krovex.launcher.model.Installation;
import com.krovex.launcher.model.MicrosoftAccount;

import com.krovex.launcher.ui.deck.*;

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
    private final DeckChip status = new DeckChip("");
    private final JPanel body = new JPanel();
    // the "Add a friend" row lives outside body, so a list refresh never clears what is being typed
    private final JPanel addRow = new JPanel(new BorderLayout(10, 0));
    private final DeckField addField = new DeckField("Add a friend by name", false);
    private DeckButton addButton;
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
        setBorder(BorderFactory.createEmptyBorder(18, 18, 18, 18));
        setAlignmentX(LEFT_ALIGNMENT);

        // the deck card head: friends tile, "Friends", a mono status chip (OFF / 2 ONLINE)
        JPanel head = new JPanel(new BorderLayout(10, 0));
        head.setOpaque(false);
        head.setAlignmentX(LEFT_ALIGNMENT);
        head.add(new DeckTile(34, 10, "friends"), BorderLayout.WEST);
        head.add(new DeckText("Friends", Deck.sans(600, 16), Color.WHITE), BorderLayout.CENTER);
        JPanel statusHolder = new JPanel(new GridBagLayout());
        statusHolder.setOpaque(false);
        status.caps();
        statusHolder.add(status);
        head.add(statusHolder, BorderLayout.EAST);
        head.setMaximumSize(new Dimension(Integer.MAX_VALUE, 36));
        add(head);
        add(Box.createVerticalStrut(12));
        body.setOpaque(false);
        body.setLayout(new BoxLayout(body, BoxLayout.Y_AXIS));
        body.setAlignmentX(LEFT_ALIGNMENT);
        add(body);

        addRow.setOpaque(false);
        addRow.setAlignmentX(LEFT_ALIGNMENT);
        addRow.setBorder(BorderFactory.createEmptyBorder(8, 0, 0, 0));
        addField.height(34).width(120);
        addField.getAccessibleContext().setAccessibleName("Minecraft name of the friend to add");
        addField.addActionListener(e -> addByName());
        addRow.add(addField, BorderLayout.CENTER);
        addButton = new DeckButton("Add", Deck.Look.PRIMARY, this::addByName).height(34).fontSize(12.5f).padX(14);
        addRow.add(addButton, BorderLayout.EAST);
        addRow.setPreferredSize(new Dimension(240, 42));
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
        Graphics2D g = Deck.aa(graphics);
        Deck.card(g, 0, 0, getWidth(), getHeight(), Deck.CARD_R, false);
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
            status.live(false);
            DeckText about = DeckText.wrap("See which Krovex friends are online and join them from here. "
                    + "Turning it on signs this launcher in to the Krovex server with your Minecraft account.",
                    Deck.sans(400, 12.5f), Deck.text2(), 0);
            about.setAlignmentX(LEFT_ALIGNMENT);
            body.add(about);
            body.add(Box.createVerticalStrut(16));
            DeckButton enable = new DeckButton("Turn on", Deck.Look.PRIMARY, this::turnOn).height(38).fontSize(13.5f).stretch();
            enable.setAlignmentX(LEFT_ALIGNMENT);
            body.add(enable);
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
            status.live(!online.isEmpty());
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
                body.add(Box.createVerticalStrut(8));
                DeckText title = new DeckText("FRIEND REQUESTS", Deck.eyebrow(), Deck.muted());
                title.setAlignmentX(LEFT_ALIGNMENT);
                body.add(title);
                body.add(Box.createVerticalStrut(6));
                for (int i = 0; i < requests.size() && i < MAX_REQUESTS; i++) {
                    body.add(requestRow(requests.get(i)));
                    body.add(Box.createVerticalStrut(6));
                }
                if (requests.size() > MAX_REQUESTS) line("+" + (requests.size() - MAX_REQUESTS) + " more");
            }
        }
        if (!note.isEmpty()) {
            DeckText n = DeckText.wrap(note, Deck.sans(500, 12), Deck.c(Deck.L1), 0);
            n.setAlignmentX(LEFT_ALIGNMENT);
            body.add(Box.createVerticalStrut(4));
            body.add(n);
        }
        body.revalidate();
        revalidate();
        repaint();
    }

    private void line(String text) {
        DeckText label = DeckText.wrap(text, Deck.sans(400, 12.5f), Deck.text2(), 0);
        label.setAlignmentX(LEFT_ALIGNMENT);
        body.add(label);
        body.add(Box.createVerticalStrut(4));
    }

    /** Somebody who added you: name and "Add back" (the server has no route to refuse a request, so there is no Ignore). */
    private JPanel requestRow(LauncherFriends.Request q) {
        JPanel row = new JPanel(new BorderLayout(10, 0)) {
            @Override protected void paintComponent(Graphics graphics) {
                Graphics2D g = Deck.aa(graphics);
                Deck.well(g, 0, 0, getWidth(), getHeight(), 12);
                g.dispose();
            }
        };
        row.setOpaque(false);
        row.setAlignmentX(LEFT_ALIGNMENT);
        row.setBorder(BorderFactory.createEmptyBorder(4, 12, 4, 8));
        JPanel text = new JPanel(new GridLayout(2, 1));
        text.setOpaque(false);
        text.add(new DeckText(q.offlineAccount() ? q.name() + "  (offline)" : q.name(), Deck.sans(600, 13), Color.WHITE));
        text.add(new DeckText("Added you as a friend", Deck.sans(400, 11.5f), Deck.text2()));
        row.add(text, BorderLayout.CENTER);
        DeckButton back = new DeckButton("Add back", Deck.Look.PRIMARY, () -> addFriend("uuid", q.uuid(), q.name()))
                .height(30).fontSize(12).padX(12);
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
                Graphics2D g = Deck.aa(graphics);
                Deck.well(g, 0, 0, getWidth(), getHeight(), 12);
                g.dispose();
            }
        };
        row.setOpaque(false);
        row.setAlignmentX(LEFT_ALIGNMENT);
        row.setBorder(BorderFactory.createEmptyBorder(6, 12, 6, 8));
        JComponent dot = new JComponent() {
            @Override protected void paintComponent(Graphics graphics) {
                Graphics2D g = Glass.aa(graphics);
                Deck.dot(g, getWidth() / 2f, getHeight() / 2f, 8, Deck.live());
                g.dispose();
            }
        };
        dot.setPreferredSize(new Dimension(12, 12));
        row.add(dot, BorderLayout.WEST);
        JPanel text = new JPanel(new GridLayout(2, 1));
        text.setOpaque(false);
        text.add(new DeckText(f.offlineAccount() ? f.name() + "  (offline)" : f.name(), Deck.sans(600, 13), Color.WHITE));
        DeckText doing = new DeckText(f.server() != null ? "Playing on " + f.server() : "Online", Deck.sans(400, 11.5f), Deck.text2());
        if (f.server() != null) doing.setToolTipText(f.server());
        text.add(doing);
        row.add(text, BorderLayout.CENTER);
        if (f.server() != null) {
            DeckButton join = new DeckButton("Join", Deck.Look.PRIMARY, () -> join(f)).height(30).fontSize(12).padX(14);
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
