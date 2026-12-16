package com.krovex.launcher.ui;

import com.krovex.launcher.model.Installation;
import com.krovex.launcher.ui.deck.Deck;
import com.krovex.launcher.ui.deck.DeckButton;
import com.krovex.launcher.ui.deck.DeckCard;
import com.krovex.launcher.ui.deck.DeckScroll;
import com.krovex.launcher.ui.deck.DeckText;
import com.krovex.launcher.ui.deck.DeckTile;

import javax.swing.*;
import java.awt.*;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.List;
import java.util.function.Consumer;

/**
 * "Where should it go?": the popup Explore shows when something is installed from the Explore tab (not from inside an
 * instance's own page). One row per instance (tile, name, Minecraft version and loader), a "New instance" button, and
 * Cancel. It sits in the window's glass pane over a dimmed window, fades and rises in, and Esc or a click outside
 * cancels. Choosing an instance calls {@code onPick}; "New instance" calls {@code onCreate}.
 */
public final class InstancePicker extends JPanel {
    private final JRootPane root;
    private final Component previousGlass;
    private final DeckCard card;
    private float shown;                                   // 0..1, the opening animation
    private final Timer opening;

    public static void open(Component near, String title, String message, List<Installation> instances,
                            Installation current, Consumer<Installation> onPick, Runnable onCreate) {
        JRootPane root = near == null ? null : SwingUtilities.getRootPane(near);
        if (root == null || !root.isShowing()) return;
        new InstancePicker(root, title, message, instances, current, onPick, onCreate);
    }

    private InstancePicker(JRootPane root, String title, String message, List<Installation> instances,
                           Installation current, Consumer<Installation> onPick, Runnable onCreate) {
        super(null);
        this.root = root;
        this.previousGlass = root.getGlassPane();
        setOpaque(false);
        addMouseListener(new MouseAdapter() {
            @Override public void mousePressed(MouseEvent e) { if (!card.getBounds().contains(e.getPoint())) close(); }
        });
        addMouseMotionListener(new MouseAdapter() { });

        card = new DeckCard(new BorderLayout(0, 0)).pad(22, 22, 20, 22);
        JPanel top = new JPanel();
        top.setOpaque(false);
        top.setLayout(new BoxLayout(top, BoxLayout.Y_AXIS));
        DeckText heading = new DeckText(title, Deck.sans(500, 18, -.02f), Color.WHITE);
        heading.setAlignmentX(LEFT_ALIGNMENT);
        top.add(heading);
        top.add(Box.createVerticalStrut(6));
        DeckText body = DeckText.wrap(message, Deck.sans(400, 13.5f), Deck.text2(), 0);
        body.setAlignmentX(LEFT_ALIGNMENT);
        top.add(body);
        top.add(Box.createVerticalStrut(14));
        card.add(top, BorderLayout.NORTH);

        DeckScroll.Body list = new DeckScroll.Body(new GridLayout(0, 1, 0, 8));
        for (Installation instance : instances) list.add(new Row(instance, instance == current, () -> {
            close();
            onPick.accept(instance);
        }));
        JScrollPane scroll = DeckScroll.of(list);
        int rows = Math.max(1, Math.min(instances.size(), 5));
        scroll.setPreferredSize(new Dimension(10, rows * 62 - 8 + 4));
        card.add(scroll, BorderLayout.CENTER);

        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 0));
        buttons.setOpaque(false);
        buttons.setBorder(BorderFactory.createEmptyBorder(16, 0, 0, 0));
        buttons.add(new DeckButton("Cancel", Deck.Look.NORMAL, this::close).height(40).fontSize(14).padX(20));
        buttons.add(new DeckButton("New instance", Deck.Look.PRIMARY, () -> {
            close();
            if (onCreate != null) onCreate.run();
        }).icon("plus").height(40).fontSize(14).padX(20));
        card.add(buttons, BorderLayout.SOUTH);
        add(card);

        getInputMap(WHEN_IN_FOCUSED_WINDOW).put(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "krovex.picker.close");
        getActionMap().put("krovex.picker.close", new AbstractAction() {
            @Override public void actionPerformed(java.awt.event.ActionEvent e) { close(); }
        });

        opening = new FrameTimer(e -> {
            shown += (1f - shown) * FrameTimer.ease(.07);
            if (shown > .995f) { shown = 1f; ((Timer) e.getSource()).stop(); }
            repaint();
        });
        root.setGlassPane(this);
        setVisible(true);
        revalidate();
        opening.start();
        SwingUtilities.invokeLater(this::requestFocusInWindow);
    }

    private void close() {
        opening.stop();
        setVisible(false);
        if (root.getGlassPane() == this) {
            root.setGlassPane(previousGlass);
            previousGlass.setVisible(false);
        }
        root.repaint();
    }

    @Override public void doLayout() {
        int w = getWidth(), h = getHeight();
        int cw = Math.max(280, Math.min(480, w - 48));
        card.setSize(cw, 10);
        card.doLayout();
        int ch = Math.min(h - 32, card.getPreferredSize().height);
        card.setBounds((w - cw) / 2, Math.max(16, (h - ch) / 2), cw, ch);
        card.validate();
    }

    @Override protected void paintComponent(Graphics graphics) {
        Graphics2D g = Deck.aa(graphics);
        g.setColor(Deck.c(0x8C07060E));
        g.setComposite(AlphaComposite.SrcOver.derive(Math.min(1f, shown)));
        g.fillRect(0, 0, getWidth(), getHeight());
        g.dispose();
    }

    /** The card fades in and rises a few pixels while the popup opens. */
    @Override protected void paintChildren(Graphics graphics) {
        if (shown >= 1f) { super.paintChildren(graphics); return; }
        Graphics2D g = (Graphics2D) graphics.create();
        g.setComposite(AlphaComposite.SrcOver.derive(Math.max(0f, Math.min(1f, shown))));
        g.translate(0, Math.round((1f - shown) * 14f));
        super.paintChildren(g);
        g.dispose();
    }

    /** One instance: tile, name, "1.21.11 . Fabric"; the whole row is the button. */
    private static final class Row extends DeckCard {
        Row(Installation instance, boolean current, Runnable pick) {
            super(new BorderLayout(14, 0));
            well().radius(13).pad(10, 12, 10, 14).hoverable().ring(current);
            DeckTile tile = DeckTile.logo(38, 10);
            tile.instanceColour(instance.logoId());
            add(tile, BorderLayout.WEST);
            JPanel text = new JPanel();
            text.setOpaque(false);
            text.setLayout(new BoxLayout(text, BoxLayout.Y_AXIS));
            DeckText name = new DeckText(instance.name(), Deck.sans(500, 14), Color.WHITE);
            name.setAlignmentX(LEFT_ALIGNMENT);
            DeckText meta = new DeckText(instance.minecraftVersion() + "  ·  " + instance.loaderDisplayLabel(),
                    Deck.mono(400, 12, 0), Deck.muted());
            meta.setAlignmentX(LEFT_ALIGNMENT);
            text.add(name);
            text.add(Box.createVerticalStrut(3));
            text.add(meta);
            add(text, BorderLayout.CENTER);
            if (current) add(new DeckText("last used", Deck.mono(400, 12, 0), Deck.muted()), BorderLayout.EAST);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setPreferredSize(new Dimension(10, 54));
            MouseAdapter click = new MouseAdapter() {
                @Override public void mouseClicked(MouseEvent e) { if (SwingUtilities.isLeftMouseButton(e)) pick.run(); }
            };
            addMouseListener(click);
            for (Component c : getComponents()) {
                c.addMouseListener(click);
                if (c instanceof Container k) for (Component child : k.getComponents()) child.addMouseListener(click);
            }
        }
    }
}
