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
 * {@link #refresh()} after the active account changed.
 */
final class AccountPill extends JButton {
    private final Supplier<MicrosoftAccount> account;
    private BufferedImage head;
    private String headFor = "";
    private float hover;
    private final Timer fade = new FrameTimer(e -> {
        float target = getModel().isRollover() ? 1f : 0f;
        hover += (target - hover) * FrameTimer.ease(.055);
        if (Math.abs(target - hover) < .02f) { hover = target; ((Timer) e.getSource()).stop(); }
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
        Shape clip = g.getClip();
        g.clip(Deck.round(hx, hy, hs, hs, 5));
        if (head != null) {
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
            g.drawImage(head, Math.round(hx), Math.round(hy), Math.round(hs), Math.round(hs), null);
        } else {
            g.setPaint(new GradientPaint(hx, hy, Deck.c(Deck.L2), hx + hs, hy + hs, Deck.c(Deck.ACC3)));
            g.fill(new Rectangle(Math.round(hx), Math.round(hy), Math.round(hs), Math.round(hs)));
            DeckIcons.paint(g, "user", hx + 3, hy + 3, 12, Color.WHITE, 1.8f);
        }
        g.setClip(clip);
        float x = hx + hs + 8;
        String name = name();
        Deck.centredText(g, name, font(), Color.WHITE, x, y, h);
        x += g.getFontMetrics(font()).stringWidth(name) + 8;
        MicrosoftAccount a = account.get();
        Deck.dot(g, x + 3, y + h / 2f, 6, a != null && !a.isOffline() ? Deck.live() : Deck.muted());
        x += 14;
        DeckIcons.paint(g, "chevron", x, y + (h - 12) / 2f, 12, Deck.muted(), 1.8f);
        g.dispose();
    }
}
