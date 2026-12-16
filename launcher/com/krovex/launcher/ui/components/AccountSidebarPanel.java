package com.krovex.launcher.ui.components;

import com.krovex.launcher.auth.AccountManager;
import com.krovex.launcher.model.MicrosoftAccount;
import com.krovex.launcher.ui.deck.Deck;
import com.krovex.launcher.ui.deck.DeckButton;
import com.krovex.launcher.ui.deck.DeckIcons;
import com.krovex.launcher.ui.screens.SignInDialog;
import com.krovex.theme.KrovexTheme;
import java.awt.*;
import javax.swing.*;

public final class AccountSidebarPanel extends JPanel {
    private final KrovexTheme theme;
    private final AccountManager accounts;
    private final Runnable changed;

    public AccountSidebarPanel(KrovexTheme theme, AccountManager accounts, Runnable changed) {
        super(new BorderLayout());
        this.theme = theme;
        this.accounts = accounts;
        this.changed = changed;
        setOpaque(false);
        setBorder(BorderFactory.createEmptyBorder(16, 16, 16, 16));
        rebuild();
    }

    public void rebuild() {
        removeAll();
        // content of the floating accounts card under the title-bar pill (MainWindow paints the card itself)
        JPanel items = new JPanel();
        items.setOpaque(false);
        items.setLayout(new BoxLayout(items, BoxLayout.Y_AXIS));
        JLabel heading = new JLabel("PLAYING AS");
        heading.setForeground(Deck.muted());
        heading.setFont(Deck.eyebrow());
        heading.setAlignmentX(LEFT_ALIGNMENT);
        heading.setBorder(BorderFactory.createEmptyBorder(0, 2, 0, 0));
        items.add(heading);
        items.add(Box.createVerticalStrut(10));
        var active = accounts.activeAccount().orElse(null);
        String username = active == null ? "No account" : active.minecraftUsername();
        String state = active == null ? "Add an account to play online" : active.isOffline() ? "Offline" : "Microsoft account";
        JButton select = row();
        select.getAccessibleContext().setAccessibleName(username + ", " + state + ", choose account");
        select.setLayout(new BorderLayout(12, 0));
        select.setBorder(BorderFactory.createEmptyBorder(10, 12, 10, 12));
        if (active != null && !active.isOffline()) AccountAvatar.load(active, select);
        JPanel text = new JPanel(new GridLayout(2, 1, 0, 2));
        text.setOpaque(false);
        JLabel name = new JLabel(username);
        name.putClientProperty("html.disable", true);
        name.setFont(Deck.sans(500, 15, -.01f));
        name.setForeground(Color.WHITE);
        text.add(name);
        JLabel subtitle = new JLabel(state) {
            @Override protected void paintComponent(Graphics graphics) {
                Graphics2D g = Deck.aa(graphics);
                if (active != null) Deck.dot(g, 4, getHeight() / 2f, 6, active.isOffline() ? Deck.muted() : Deck.live());
                g.dispose();
                super.paintComponent(graphics);
            }
        };
        subtitle.setBorder(BorderFactory.createEmptyBorder(0, active != null ? 13 : 0, 0, 0));
        subtitle.setForeground(Deck.text2());
        subtitle.setFont(Deck.mono(400, 10.5f, 0));
        text.add(subtitle);
        select.add(text, BorderLayout.CENTER);
        if (active != null) {
            select.add(new JLabel(DeckIcons.icon("chevron", 14, Deck.text2())), BorderLayout.EAST);
        } else {
            select.setEnabled(false);
        }
        select.setAlignmentX(LEFT_ALIGNMENT);
        select.setMaximumSize(new Dimension(Integer.MAX_VALUE, 64));
        items.add(select);
        if (active != null) {
            JPanel disclosure = new JPanel(new BorderLayout(0, 6));
            disclosure.setOpaque(false);
            disclosure.setAlignmentX(LEFT_ALIGNMENT);
            disclosure.setBorder(BorderFactory.createEmptyBorder(8, 0, 0, 0));
            JPanel others = new JPanel(new GridLayout(0, 1, 0, 6));
            others.setOpaque(false);
            for (var account : accounts.accounts()) {
                if (account.accountId().equals(active.accountId())) continue;
                others.add(new DeckButton("Switch to " + account.minecraftUsername(), Deck.Look.NORMAL, () -> {
                    accounts.setActive(account);
                    rebuild();
                    changed.run();
                }).icon("user").height(36).stretch());
            }
            if (others.getComponentCount() > 0) disclosure.add(others, BorderLayout.NORTH);
            disclosure.add(new DeckButton("Remove account", Deck.Look.DANGER, () -> confirmRemoval(active))
                    .icon("trash").height(36).stretch(), BorderLayout.SOUTH);
            int height = disclosure.getPreferredSize().height;
            disclosure.setMaximumSize(new Dimension(Integer.MAX_VALUE, 0));
            disclosure.setVisible(false);
            items.add(disclosure);
            select.addActionListener(event -> AccountAvatar.slide(disclosure, height));
        }
        items.add(Box.createVerticalStrut(12));
        var add = new DeckButton("Add account", Deck.Look.PRIMARY, this::signIn).icon("plus").height(40).stretch();
        add.setAlignmentX(LEFT_ALIGNMENT);
        add.setMaximumSize(new Dimension(Integer.MAX_VALUE, 40));
        items.add(add);
        add(items, BorderLayout.NORTH);
        revalidate();
        repaint();
    }

    /** The current-account row: a dark deck pill face (radius 12) with a hover lift; children paint on top. */
    private static JButton row() {
        JButton button = new JButton() {
            private float hover;
            private final javax.swing.Timer fade = new com.krovex.launcher.ui.FrameTimer(event -> {
                float target = getModel().isRollover() && isEnabled() ? 1f : 0f;
                hover += (target - hover) * com.krovex.launcher.ui.FrameTimer.ease(.06);
                if (Math.abs(target - hover) < .02f) { hover = target; ((javax.swing.Timer) event.getSource()).stop(); }
                repaint();
            });
            { getModel().addChangeListener(event -> { if (isShowing()) fade.start(); }); }
            @Override protected void paintComponent(Graphics graphics) {
                Graphics2D g = Deck.aa(graphics);
                Deck.pill(g, 0, 0, getWidth(), getHeight(), 12, Deck.Look.NORMAL, hover, true);
                if (isFocusOwner()) {
                    g.setColor(Deck.c(0xB3C4B5FD));
                    g.draw(Deck.round(1.5f, 1.5f, getWidth() - 3, getHeight() - 3, 10.5f));
                }
                g.dispose();
            }
        };
        button.setOpaque(false);
        button.setContentAreaFilled(false);
        button.setBorderPainted(false);
        button.setFocusPainted(false);
        button.setRolloverEnabled(true);
        button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        return button;
    }

    private void confirmRemoval(MicrosoftAccount account) {
        com.krovex.launcher.ui.DeckAlert.confirm(this, "Remove account?",
                "Remove " + account.minecraftUsername() + " from this launcher? You can sign in again at any time.",
                "Remove", "Cancel", true, () -> {
                    accounts.signOut(account);
                    rebuild();
                    changed.run();
                });
    }

    private void signIn() {
        if (!(SwingUtilities.getWindowAncestor(this) instanceof Frame owner)) return;
        new SignInDialog(owner, theme, accounts, account -> {
            accounts.setActive(account);
            rebuild();
            changed.run();
        }).setVisible(true);
    }

    /** Puts the account's real skin face on {@code target} (a BorderLayout component) when it can be loaded. */
    public static void loadFace(com.krovex.launcher.model.MicrosoftAccount account, javax.swing.JButton target) {
        AccountAvatar.load(account, target);
    }

    /**
     * Loads the account's skin head (8x8 face + hat, scale it with nearest-neighbour) off the event thread and gives it
     * to {@code done} on the event thread; nothing happens for offline accounts or when the skin can't be read.
     */
    public static void loadHead(com.krovex.launcher.model.MicrosoftAccount account,
                                java.util.function.Consumer<java.awt.image.BufferedImage> done) {
        if (account == null || account.isOffline()) return;
        AccountAvatar.loadSkin(account, skin -> done.accept(AccountAvatar.head(skin)));
    }
}
