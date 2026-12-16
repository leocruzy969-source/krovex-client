package com.krovex.launcher.ui;

import com.krovex.launcher.ui.deck.Deck;
import com.krovex.launcher.ui.deck.DeckButton;
import com.krovex.launcher.ui.deck.DeckCard;
import com.krovex.launcher.ui.deck.DeckText;
import com.krovex.launcher.ui.deck.DeckTile;

import javax.swing.*;
import java.awt.*;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;

/**
 * Deck-look replacement for JOptionPane message / confirm boxes: a dimmed veil over the window (or dialog) and a card
 * in its centre with an icon tile, a title, the message and pill buttons. It lives in the window's glass pane, so it
 * works inside the launcher frame and inside undecorated dialogs alike. Esc = No / close, Enter = the main button.
 * Falls back to a JOptionPane when the component is not on screen.
 */
public final class DeckAlert extends JPanel {
    private final JRootPane root;
    private final Component previousGlass;
    private final DeckCard card;

    /** A message with one "OK" button. {@code warn} draws the warning tile. */
    public static void show(Component near, String title, String message, boolean warn) {
        open(near, title, message, "OK", null, warn, false, null);
    }

    /**
     * A question with two buttons. {@code onYes} runs after the main button; nothing runs on No, Esc or a click outside.
     * {@code danger} paints the main button red (deletes).
     */
    public static void confirm(Component near, String title, String message, String yes, String no, boolean danger, Runnable onYes) {
        open(near, title, message, yes, no == null ? "Cancel" : no, danger, danger, onYes);
    }

    private static void open(Component near, String title, String message, String yes, String no, boolean warn,
                             boolean danger, Runnable onYes) {
        JRootPane root = near == null ? null : SwingUtilities.getRootPane(near);
        if (root == null || !root.isShowing()) {
            if (no == null) {
                JOptionPane.showMessageDialog(near, message, title, warn ? JOptionPane.WARNING_MESSAGE : JOptionPane.INFORMATION_MESSAGE);
            } else if (JOptionPane.showConfirmDialog(near, message, title, JOptionPane.YES_NO_OPTION) == JOptionPane.YES_OPTION
                    && onYes != null) {
                onYes.run();
            }
            return;
        }
        new DeckAlert(root, title, message, yes, no, warn, danger, onYes);
    }

    private DeckAlert(JRootPane root, String title, String message, String yes, String no, boolean warn, boolean danger,
                      Runnable onYes) {
        super(null);
        this.root = root;
        this.previousGlass = root.getGlassPane();
        setOpaque(false);
        addMouseListener(new MouseAdapter() {
            @Override public void mousePressed(java.awt.event.MouseEvent e) {
                if (!card.getBounds().contains(e.getPoint()) && no != null) close();
            }
        });
        addMouseMotionListener(new MouseAdapter() { });

        card = new DeckCard(new BorderLayout(16, 0)).pad(20, 20, 18, 20);
        DeckTile tile = new DeckTile(40, 11, warn ? "warn" : "spark");
        if (warn) tile.colours(danger ? 0xFFFDA4AF : 0xFFF5D58A, danger ? 0xFFBE123C : 0xFFB45309);
        JPanel tileHolder = new JPanel(new BorderLayout());
        tileHolder.setOpaque(false);
        tileHolder.add(tile, BorderLayout.NORTH);
        card.add(tileHolder, BorderLayout.WEST);

        JPanel text = new JPanel();
        text.setOpaque(false);
        text.setLayout(new BoxLayout(text, BoxLayout.Y_AXIS));
        DeckText heading = new DeckText(title, Deck.sans(500, 16, -.02f), Color.WHITE);
        heading.setAlignmentX(LEFT_ALIGNMENT);
        text.add(heading);
        text.add(Box.createVerticalStrut(5));
        DeckText body = DeckText.wrap(message == null ? "" : message, Deck.sans(400, 13), Deck.text2(), 8);
        body.setAlignmentX(LEFT_ALIGNMENT);
        text.add(body);
        text.add(Box.createVerticalStrut(16));
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        buttons.setOpaque(false);
        buttons.setAlignmentX(LEFT_ALIGNMENT);
        DeckButton main = new DeckButton(yes, danger ? Deck.Look.DANGER : Deck.Look.PRIMARY, () -> {
            close();
            if (onYes != null) onYes.run();
        }).height(34).padX(18);
        if (no != null) buttons.add(new DeckButton(no, Deck.Look.NORMAL, this::close).height(34).padX(16));
        buttons.add(main);
        buttons.setMaximumSize(new Dimension(Integer.MAX_VALUE, 36));
        text.add(buttons);
        card.add(text, BorderLayout.CENTER);
        add(card);

        InputMap keys = getInputMap(WHEN_IN_FOCUSED_WINDOW);
        keys.put(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "krovex.alert.close");
        keys.put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0), "krovex.alert.yes");
        getActionMap().put("krovex.alert.close", new AbstractAction() {
            @Override public void actionPerformed(java.awt.event.ActionEvent e) { close(); }
        });
        getActionMap().put("krovex.alert.yes", new AbstractAction() {
            @Override public void actionPerformed(java.awt.event.ActionEvent e) { main.doClick(); }
        });

        root.setGlassPane(this);
        setVisible(true);
        revalidate();
        repaint();
        SwingUtilities.invokeLater(main::requestFocusInWindow);
    }

    private void close() {
        setVisible(false);
        if (root.getGlassPane() == this) {
            root.setGlassPane(previousGlass);
            previousGlass.setVisible(false);
        }
        root.repaint();
    }

    @Override public void doLayout() {
        int w = getWidth(), h = getHeight();
        int cw = Math.max(260, Math.min(440, w - 48));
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
