package com.krovex.launcher.ui;

import com.krovex.launcher.model.MicrosoftAccount;
import com.krovex.launcher.ui.components.AccountSidebarPanel;
import com.krovex.launcher.ui.deck.Deck;
import com.krovex.launcher.ui.deck.DeckIcons;

import javax.swing.*;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.util.function.Supplier;

/**
 * The title bar's account pill (design/launcher-deck): skin head, name, a dot (green = Microsoft account, grey =
 * offline or none) and a chevron. Clicking it runs {@code open} (MainWindow shows the accounts panel).
 * {@link #refresh()} after the active account changed, {@link #setOpen} while the panel shows (the chevron turns).
 */
final class AccountPill extends JButton {
    private final Supplier<MicrosoftAccount> account;
    private BufferedImage head;
    private String headFor = "";
    private float hover, turn;
    private boolean open;
    private final com.krovex.launcher.ui.deck.Tilt tilt = new com.krovex.launcher.ui.deck.Tilt(this).install();
    private final Timer fade = new FrameTimer(e -> {
        float target = getModel().isRollover() ? 1f : 0f;
        hover += (target - hover) * FrameTimer.ease(.055);
        float turned = open ? 1f : 0f;
        turn += (turned - turn) * FrameTimer.ease(open ? .055 : .035);
        if (Math.abs(target - hover) < .02f) hover = target;
        if (Math.abs(turned - turn) < .01f) turn = turned;
        if (hover == target && turn == turned) ((Timer) e.getSource()).stop();
        repaint();
    });

    AccountPill(Supplier<MicrosoftAccount> account, Runnable open) {
        this.account = account;
        setContentAreaFilled(false);
        setBorderPainted(false);
        setFocusPainted(false);
        setRolloverEnabled(true);
        setOpaque(false);
        setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        getModel().addChangeListener(e -> { if (isShowing()) fade.start(); });
        addActionListener(e -> open.run());
        refresh();
    }

    /** The accounts panel opened or closed: the chevron points up while it is open. */
    void setOpen(boolean open) {
        this.open = open;
        if (isShowing()) fade.start(); else turn = open ? 1f : 0f;
    }

    void refresh() {
        MicrosoftAccount a = account.get();
        String key = a == null ? "" : a.accountId() + ":" + a.skinUrl();
        String name = a == null ? "No account" : a.minecraftUsername();
        setToolTipText("Accounts");
        getAccessibleContext().setAccessibleName("Accounts: " + name);
        if (!key.equals(headFor)) {
            headFor = key;
            head = null;
            AccountSidebarPanel.loadHead(a, image -> { if (key.equals(headFor)) { head = image; repaint(); } });
        }
        revalidate();
        repaint();
    }

    private String name() {
        MicrosoftAccount a = account.get();
        return a == null ? "No account" : a.minecraftUsername();
    }

    private Font font() { return Deck.sans(500, 12.5f); }

    @Override public Dimension getPreferredSize() {
        return new Dimension(8 + 18 + 8 + com.krovex.launcher.ui.deck.Deck.textW(this, font(), name()) + 8 + 6 + 8 + 10 + 10, 26);
    }

    @Override public void paint(Graphics graphics) { tilt.render(graphics, 13, super::paint); }

    @Override protected void paintComponent(Graphics graphics) {
        Graphics2D g = Deck.aa(graphics);
        int w = getWidth(), h = 26, y = (getHeight() - h) / 2;
        g.setColor(Deck.c(Deck.CHIP));
        g.fill(Deck.round(0, y, w, h, h / 2f));
        g.setColor(Deck.line2());
        g.draw(Deck.round(.5f, y + .5f, w - 1, h - 1, h / 2f - .5f));
        if (hover > .01f) {
            g.setColor(new Color(255, 255, 255, Math.round(22 * hover)));
            g.fill(Deck.round(0, y, w, h, h / 2f));
        }
        float hx = 5, hy = y + 4, hs = 18;
        AccountSidebarPanel.head(g, head, hx, hy, hs, 5);
        float x = hx + hs + 8;
        String name = name();
        Deck.centredText(g, name, font(), Color.WHITE, x, y, h);
        x += g.getFontMetrics(font()).stringWidth(name) + 8;
        MicrosoftAccount a = account.get();
        Deck.dot(g, x + 3, y + h / 2f, 6, a != null && !a.isOffline() ? Deck.live() : Deck.muted());
        x += 14;
        java.awt.geom.AffineTransform flat = g.getTransform();
        g.rotate(Math.PI * turn, x + 6, y + h / 2.0);
        DeckIcons.paint(g, "chevron", x, y + (h - 12) / 2f, 12, turn > .5f ? Color.WHITE : Deck.muted(), 1.8f);
        g.setTransform(flat);
        com.krovex.launcher.ui.deck.Focus.paint(this, g, 0, y, w, h, h / 2f);
        g.dispose();
    }
}
