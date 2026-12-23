package com.krovex.launcher.ui.components;

import com.krovex.launcher.auth.AccountManager;
import com.krovex.launcher.model.MicrosoftAccount;
import com.krovex.launcher.ui.FrameTimer;
import com.krovex.launcher.ui.LauncherVariant;
import com.krovex.launcher.ui.deck.Deck;
import com.krovex.launcher.ui.deck.DeckButton;
import com.krovex.launcher.ui.deck.DeckIcons;
import com.krovex.launcher.ui.deck.DeckScroll;
import com.krovex.launcher.ui.deck.DeckText;
import com.krovex.launcher.ui.deck.Focus;
import com.krovex.launcher.ui.screens.SignInDialog;
import com.krovex.theme.KrovexTheme;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import javax.swing.*;

/**
 * What is inside the accounts card under the title bar's pill: every saved account at once. The one in use is on top and
 * a bit bigger; a click on any other one switches to it straight away. Each row has its own remove button, and
 * "Add account" is at the bottom. More than {@link #MAX_OTHERS} other accounts scroll inside the card.
 */
public final class AccountSidebarPanel extends JPanel {
    private static final int MAX_OTHERS = 5, ROW = 44, GAP = 4;
    /** Heads that were loaded already, so the list never blinks when it is built again (event thread only). */
    private static final Map<String, BufferedImage> HEADS = new HashMap<>();

    private final KrovexTheme theme;
    private final AccountManager accounts;
    private final Runnable changed;
    private Row active;

    public AccountSidebarPanel(KrovexTheme theme, AccountManager accounts, Runnable changed) {
        super(new BorderLayout());
        this.theme = theme;
        this.accounts = accounts;
        this.changed = changed;
        setOpaque(false);
        setBorder(BorderFactory.createEmptyBorder(16, 14, 14, 14));
        rebuild();
    }

    public void rebuild() {
        boolean hadFocus = SwingUtilities.findFocusOwner(this) != null;
        removeAll();
        MicrosoftAccount current = accounts.activeAccount().orElse(null);
        List<MicrosoftAccount> others = new ArrayList<>();
        for (MicrosoftAccount account : accounts.accounts())
            if (current == null || !account.accountId().equals(current.accountId())) others.add(account);

        JPanel top = new JPanel();
        top.setOpaque(false);
        top.setLayout(new BoxLayout(top, BoxLayout.Y_AXIS));
        top.add(heading("PLAYING AS"));
        top.add(Box.createVerticalStrut(8));
        active = new Row(current, true);
        top.add(active);
        if (!others.isEmpty()) {
            top.add(Box.createVerticalStrut(14));
            top.add(heading("SWITCH TO"));
            top.add(Box.createVerticalStrut(6));
        }
        add(top, BorderLayout.NORTH);

        if (!others.isEmpty()) {
            boolean scrolls = others.size() > MAX_OTHERS;
            DeckScroll.Body list = new DeckScroll.Body(null);
            list.setLayout(new BoxLayout(list, BoxLayout.Y_AXIS));
            list.setBorder(BorderFactory.createEmptyBorder(0, 0, 0, scrolls ? 6 : 0));
            for (int i = 0; i < others.size(); i++) {
                if (i > 0) list.add(Box.createVerticalStrut(GAP));
                list.add(new Row(others.get(i), false));
            }
            JScrollPane scroll = DeckScroll.of(list);
            // the half row at the bottom shows that there is more below
            int height = scrolls ? MAX_OTHERS * (ROW + GAP) + ROW / 2 : others.size() * (ROW + GAP) - GAP;
            scroll.setPreferredSize(new Dimension(10, height));
            add(scroll, BorderLayout.CENTER);
        }

        JPanel bottom = new JPanel(new BorderLayout());
        bottom.setOpaque(false);
        bottom.setBorder(BorderFactory.createEmptyBorder(12, 0, 0, 0));
        bottom.add(new DeckButton("Add account", Deck.Look.PRIMARY, this::signIn).icon("plus").height(38).stretch());
        add(bottom, BorderLayout.SOUTH);
        revalidate();
        repaint();
        if (hadFocus) focusActive();
    }

    /** Puts the keyboard on the account in use (the list was opened with the keyboard). */
    public void focusActive() { active.select.requestFocusInWindow(); }

    private static JComponent heading(String text) {
        DeckText heading = new DeckText(text, Deck.eyebrow(), Deck.muted());
        heading.setAlignmentX(LEFT_ALIGNMENT);
        return heading;
    }

    private void switchTo(MicrosoftAccount account) {
        accounts.setActive(account);
        rebuild();
        changed.run();
    }

    /** One account: head, name and state; the whole row switches to it, the bin at its right end removes it. */
    private final class Row extends JPanel {
        private final MicrosoftAccount account;
        private final boolean inUse;
        /** An offline account is only for the game's own account window, except in the offline launcher. */
        private final boolean canPlay;
        private final JButton select;
        private final JButton remove;
        private BufferedImage head;
        private float hover;
        private final Timer fade = new FrameTimer(e -> {
            float target = hovered() ? 1f : 0f;
            hover += (target - hover) * FrameTimer.ease(.05);
            if (Math.abs(target - hover) < .02f) { hover = target; ((Timer) e.getSource()).stop(); }
            repaint();
        });

        Row(MicrosoftAccount account, boolean inUse) {
            super(null);
            this.account = account;
            this.inUse = inUse;
            canPlay = account == null || !account.isOffline() || LauncherVariant.offline();
            setOpaque(false);
            setAlignmentX(LEFT_ALIGNMENT);
            String name = name();
            select = new JButton() {
                @Override protected void paintComponent(Graphics graphics) { face(graphics, this); }
            };
            remove = account == null ? null : new JButton() {
                @Override protected void paintComponent(Graphics graphics) {
                    Graphics2D g = Deck.aa(graphics);
                    boolean over = getModel().isRollover();
                    int w = getWidth(), h = getHeight();
                    if (over) {
                        Color red = Deck.danger();
                        g.setColor(new Color(red.getRed(), red.getGreen(), red.getBlue(), 46));
                        g.fill(Deck.round(0, 0, w, h, 9));
                    }
                    DeckIcons.paint(g, "trash", (w - 15) / 2f, (h - 15) / 2f, 15, over ? Deck.danger() : Deck.muted(), 1.7f);
                    Focus.paint(this, g, 0, 0, w, h, 9);
                    g.dispose();
                }
            };
            if (remove != null) {
                plain(remove);
                remove.setToolTipText("Remove " + name);
                remove.getAccessibleContext().setAccessibleName("Remove " + name);
                remove.addActionListener(e -> confirmRemoval(account));
                add(remove);                                   // first = on top of the row's own button
            }
            plain(select);
            select.getAccessibleContext().setAccessibleName(inUse ? name + ", " + state() + ", in use" : canPlay ? "Switch to " + name : name + ", only in the game");
            if (!canPlay) select.setToolTipText("Offline accounts can be used in the game: click your name on the title screen.");
            if (!inUse && canPlay) select.addActionListener(e -> switchTo(account));
            else select.setCursor(Cursor.getDefaultCursor());
            add(select);
            loadHead(account, image -> { head = image; repaint(); });
        }

        private void plain(JButton button) {
            button.setOpaque(false);
            button.setContentAreaFilled(false);
            button.setBorderPainted(false);
            button.setFocusPainted(false);
            button.setRolloverEnabled(true);
            button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            button.getModel().addChangeListener(e -> { if (isShowing()) fade.start(); });
        }

        private boolean hovered() {
            return !inUse && canPlay && (select.getModel().isRollover() || remove != null && remove.getModel().isRollover());
        }

        private String name() { return account == null ? "No account" : account.minecraftUsername(); }

        private String state() {
            return account == null ? "Add one to play online" : account.isOffline() ? "Offline account" : "Microsoft account";
        }

        private int height() { return inUse ? 66 : ROW; }

        @Override public Dimension getPreferredSize() { return new Dimension(200, height()); }
        @Override public Dimension getMinimumSize() { return new Dimension(80, height()); }
        @Override public Dimension getMaximumSize() { return new Dimension(Integer.MAX_VALUE, height()); }
        @Override public boolean isOptimizedDrawingEnabled() { return false; }
        @Override public void doLayout() {
            select.setBounds(0, 0, getWidth(), getHeight());
            if (remove != null) remove.setBounds(getWidth() - 30 - (inUse ? 10 : 7), (getHeight() - 30) / 2, 30, 30);
        }

        private void face(Graphics graphics, JButton button) {
            Graphics2D g = Deck.aa(graphics);
            int w = button.getWidth(), h = button.getHeight();
            float r = inUse ? 14 : 11;
            if (inUse) {
                g.setPaint(new GradientPaint(0, 0, alpha(Deck.c(Deck.L2), 62), w, h, alpha(Deck.c(Deck.ACC3), 40)));
                g.fill(Deck.round(0, 0, w, h, r));
                g.setColor(alpha(Deck.c(Deck.L1), 120));
                g.draw(Deck.round(.5f, .5f, w - 1, h - 1, r - .5f));
            } else if (hover > .01f) {
                g.setColor(new Color(255, 255, 255, Math.round(22 * hover)));
                g.fill(Deck.round(0, 0, w, h, r));
            }
            if (button.getModel().isPressed() && !inUse) {
                g.setColor(new Color(255, 255, 255, 16));
                g.fill(Deck.round(0, 0, w, h, r));
            }
            float s = inUse ? 42 : 26, x = inUse ? 12 : 9, y = (h - s) / 2f;
            head(g, head, x, y, s, inUse ? 10 : 7);
            float tx = x + s + (inUse ? 13 : 11);
            float room = w - tx - (remove == null ? 12 : 44);
            if (inUse) {
                Font name = Deck.sans(600, 17, -.01f);
                Deck.centredText(g, fit(button, name, name(), room), name, Color.WHITE, tx, 12, 22);
                boolean online = account != null && !account.isOffline();
                float dot = account == null ? 0 : 13;
                if (account != null) Deck.dot(g, tx + 4, 46, 7, Deck.live());
                Font small = Deck.sans(400, 12.5f);
                String text = account == null ? state() : online ? "In use" : "In use, offline";
                Deck.centredText(g, fit(button, small, text, room - dot), small, Deck.text2(), tx + dot, 36, 20);
            } else {
                Font name = Deck.sans(500, 14, -.01f), small = Deck.sans(400, 12);
                String tag = account != null && account.isOffline() ? canPlay ? "Offline" : "Only in game" : "";
                float tagW = tag.isEmpty() ? 0 : Deck.textW(button, small, tag) + 8;
                String shown = fit(button, name, name(), room - tagW);
                Deck.centredText(g, shown, name, hover > .5f ? Color.WHITE : Deck.c(0xFFE9E5F8), tx, 0, h);
                if (!tag.isEmpty())
                    Deck.centredText(g, tag, small, Deck.muted(), tx + Deck.textW(button, name, shown) + 8, 0, h);
            }
            Focus.paint(button, g, 0, 0, w, h, r);
            g.dispose();
        }
    }

    private static Color alpha(Color c, int a) { return new Color(c.getRed(), c.getGreen(), c.getBlue(), a); }

    private static String fit(Component c, Font font, String text, float room) {
        if (Deck.textW(c, font, text) <= room) return text;
        String cut = text;
        while (cut.length() > 1 && Deck.textW(c, font, cut + "\u2026") > room) cut = cut.substring(0, cut.length() - 1);
        return cut + "\u2026";
    }

    /** Draws a skin head in a rounded square; a plain person on the theme's colour until it is loaded (or offline). */
    public static void head(Graphics2D g, BufferedImage head, float x, float y, float size, float radius) {
        if (head != null) {
            // the head as a paint, so the rounded corners are smooth
            g.setPaint(new TexturePaint(sharp(head, size, g), new java.awt.geom.Rectangle2D.Float(x, y, size, size)));
            g.fill(Deck.round(x, y, size, size, radius));
            return;
        }
        g.setPaint(new GradientPaint(x, y, alpha(Deck.c(Deck.L2), 150), x + size, y + size, alpha(Deck.c(Deck.ACC3), 150)));
        g.fill(Deck.round(x, y, size, size, radius));
        float icon = size * .62f;
        DeckIcons.paint(g, "user", x + (size - icon) / 2, y + (size - icon) / 2, icon, Color.WHITE, 1.8f);
    }

    /** The 8x8 head enlarged with hard pixel edges to the size it has on this screen. */
    private static BufferedImage sharp(BufferedImage head, float size, Graphics2D g) {
        int px = Math.max(8, (int) Math.round(size * g.getTransform().getScaleX()));
        BufferedImage big = new BufferedImage(px, px, BufferedImage.TYPE_INT_ARGB);
        Graphics2D b = big.createGraphics();
        b.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
        b.drawImage(head, 0, 0, px, px, null);
        b.dispose();
        return big;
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

    /**
     * Loads the account's skin head (8x8 face + hat, see {@link #head}) off the event thread and gives it to {@code done}
     * on the event thread; nothing happens for offline accounts or when the skin can't be read. A head that was loaded
     * before is given at once.
     */
    public static void loadHead(MicrosoftAccount account, Consumer<BufferedImage> done) {
        if (account == null || account.isOffline() || account.skinUrl() == null) return;
        String key = account.accountId() + ":" + account.skinUrl();
        BufferedImage known = HEADS.get(key);
        if (known != null) { done.accept(known); return; }
        AccountAvatar.loadSkin(account, skin -> {
            BufferedImage head = AccountAvatar.head(skin);
            HEADS.put(key, head);
            done.accept(head);
        });
    }
}
