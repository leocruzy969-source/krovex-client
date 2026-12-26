package com.krovex.launcher.ui;

import java.awt.*;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.geom.RoundRectangle2D;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import javax.swing.*;

/**
 * The progress card shown in the top-right corner of the launcher while a modpack is being exported: the file name, a
 * progress bar with percentage and size, then "Export complete" with a "Show in folder" button (or the error).
 * It lives in the window's popup layer, so it stays put while the player navigates around.
 */
public final class ExportToast extends JPanel {
    private static final int WIDTH = 370, HEIGHT = 136, TOP = 75, RIGHT = 15, GAP = 0;   // the card is drawn INSET px inside these bounds (room for its shadow)
    private static final List<ExportToast> ACTIVE = new ArrayList<>();

    private final JFrame frame;
    private final JLabel title = new JLabel("Exporting modpack");
    private final JLabel status = new JLabel("Starting\u2026");
    private final Bar bar = new Bar();
    private final JPanel actions = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
    private final ComponentAdapter follow = new ComponentAdapter() {
        @Override public void componentResized(ComponentEvent event) { reposition(frame); }
    };
    private Timer dismiss;

    private ExportToast(JFrame frame, String fileName) {
        super(new BorderLayout(0, 6));
        this.frame = frame;
        setOpaque(false);
        setBorder(BorderFactory.createEmptyBorder(14 + INSET, 18 + INSET, 16 + INSET, 12 + INSET));

        title.setFont(com.krovex.launcher.ui.deck.Deck.eyebrow());
        title.setForeground(com.krovex.launcher.ui.deck.Deck.text2());
        title.setIcon(com.krovex.launcher.ui.deck.DeckIcons.icon("download", 14, com.krovex.launcher.ui.deck.Deck.text2()));
        title.setIconTextGap(8);
        JButton close = new JButton("\u00d7") {
            @Override protected void paintComponent(Graphics graphics) {
                Graphics2D g = Glass.aa(graphics);
                java.awt.Color ink = getModel().isRollover() ? java.awt.Color.WHITE : com.krovex.launcher.ui.deck.Deck.text2();
                com.krovex.launcher.ui.deck.DeckIcons.paint(g, "close", (getWidth() - 14) / 2f, (getHeight() - 14) / 2f, 14, ink, 1.8f);
                g.dispose();
            }
        };
        close.setPreferredSize(new Dimension(26, 22));
        close.setToolTipText("Close");
        close.setRolloverEnabled(true);
        close.setOpaque(false);
        close.setContentAreaFilled(false);
        close.setBorderPainted(false);
        close.setFocusPainted(false);
        close.setMargin(new Insets(0, 4, 0, 4));
        close.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        close.addActionListener(event -> dismiss());
        JPanel header = new JPanel(new BorderLayout());
        header.setOpaque(false);
        header.add(title);
        header.add(close, BorderLayout.EAST);

        JLabel name = new JLabel(fileName);
        name.putClientProperty("html.disable", true);
        name.setFont(com.krovex.launcher.ui.deck.Deck.sans(500, 15, -.01f));
        name.setForeground(java.awt.Color.WHITE);
        name.setMinimumSize(new Dimension(0, name.getPreferredSize().height));
        name.setToolTipText(fileName);

        status.setFont(com.krovex.launcher.ui.deck.Deck.mono(400, 11, 0));
        status.setForeground(com.krovex.launcher.ui.deck.Deck.text2());
        status.setMinimumSize(new Dimension(0, 0));
        actions.setOpaque(false);
        JPanel bottom = new JPanel(new BorderLayout(0, 7));
        bottom.setOpaque(false);
        bottom.add(bar, BorderLayout.NORTH);
        JPanel line = new JPanel(new BorderLayout(10, 0));
        line.setOpaque(false);
        line.add(status);
        line.add(actions, BorderLayout.EAST);
        bottom.add(line);

        JPanel top = new JPanel(new BorderLayout(0, 2));
        top.setOpaque(false);
        top.add(header, BorderLayout.NORTH);
        top.add(name);
        add(top, BorderLayout.NORTH);
        add(bottom, BorderLayout.SOUTH);
        setSize(WIDTH, HEIGHT);
    }

    /** Shows a new card in the top-right corner (below any that are already there). */
    public static ExportToast show(JFrame frame, String fileName) {
        ExportToast toast = new ExportToast(frame, fileName);
        frame.getLayeredPane().add(toast, JLayeredPane.POPUP_LAYER);
        frame.getLayeredPane().addComponentListener(toast.follow);
        ACTIVE.add(toast);
        reposition(frame);
        return toast;
    }

    /** The same card for other jobs (e.g. "Updating content"): {@code heading} replaces "Exporting modpack". */
    public static ExportToast show(JFrame frame, String heading, String name) {
        ExportToast toast = show(frame, name);
        toast.title.setText(heading);
        return toast;
    }

    /** A status line of the caller's own plus the bar position 0..1 (safe to call from any thread). */
    public void step(String text, double fraction) {
        SwingUtilities.invokeLater(() -> {
            bar.set(Math.max(0, Math.min(1.0, fraction)));
            status.setText(text);
            status.setToolTipText(text);
        });
    }

    /** Finished without a file to show: green heading, full bar, the given line; goes away by itself. */
    public void done(String heading, String text) {
        SwingUtilities.invokeLater(() -> {
            title.setText(heading);
            title.setForeground(com.krovex.launcher.ui.deck.Deck.live());
            bar.set(1.0);
            status.setText(text);
            status.setToolTipText(text);
            autoDismiss(10_000);
        });
    }

    /** Ended without a result and without an error (cancelled): quiet heading; goes away by itself. */
    public void stopped(String heading, String text) {
        SwingUtilities.invokeLater(() -> {
            title.setText(heading);
            status.setText(text);
            status.setToolTipText(text);
            autoDismiss(5_000);
        });
    }

    /**
     * The card's one button, right of the status line: "Cancel" while a job runs, "Open instance" at its end.
     * A null {@code label} takes it away. A finished job's button closes the card too.
     */
    public void action(String label, String icon, Runnable run) {
        SwingUtilities.invokeLater(() -> {
            actions.removeAll();
            if (label != null) {
                boolean ended = dismiss != null;
                actions.add(new com.krovex.launcher.ui.deck.DeckButton(label, ended ? com.krovex.launcher.ui.deck.Deck.Look.PRIMARY
                        : com.krovex.launcher.ui.deck.Deck.Look.NORMAL, () -> { if (ended) dismiss(); run.run(); })
                        .icon(icon).height(28).fontSize(12));
                if (ended) autoDismiss(20_000);
            }
            revalidate();
            repaint();
        });
    }

    /** False once the card was closed (by its x, or by itself). */
    public boolean isOpen() { return ACTIVE.contains(this); }

    /** Like {@link #failed(String)} with the caller's own heading instead of "Export failed". */
    public void failed(String heading, String message) {
        failed(message);
        SwingUtilities.invokeLater(() -> title.setText(heading));
    }

    private static void reposition(JFrame frame) {
        int index = 0;
        for (ExportToast toast : ACTIVE) {
            if (toast.frame != frame) continue;
            int x = frame.getLayeredPane().getWidth() - WIDTH - RIGHT;
            toast.setBounds(Math.max(0, x), TOP + index * (HEIGHT + GAP), WIDTH, HEIGHT);
            index++;
        }
        frame.getLayeredPane().repaint();
    }

    /** Bytes written so far out of the expected total (safe to call from any thread). */
    public void progress(long done, long total) {
        SwingUtilities.invokeLater(() -> {
            double fraction = total <= 0 ? 0 : Math.min(1.0, (double) done / total);
            bar.set(fraction);
            status.setText(Math.round(fraction * 100) + "%    " + size(done) + " / " + size(total));
        });
    }

    public void finished(Path file) {
        SwingUtilities.invokeLater(() -> {
            title.setText("Export complete");
            title.setForeground(com.krovex.launcher.ui.deck.Deck.live());
            bar.set(1.0);
            status.setText("Saved  \u00b7  " + size(file.toFile().length()));
            JButton show = new com.krovex.launcher.ui.deck.DeckButton("Show in folder",
                    com.krovex.launcher.ui.deck.Deck.Look.PRIMARY, () -> reveal(file)).icon("folder").height(28).fontSize(12);
            actions.add(show);
            actions.revalidate();
            autoDismiss(14_000);
        });
    }

    public void failed(String message) {
        SwingUtilities.invokeLater(() -> {
            title.setText("Export failed");
            title.setForeground(com.krovex.launcher.ui.deck.Deck.danger());
            bar.fail();
            status.setText(message == null || message.isBlank() ? "Something went wrong." : message);
            status.setToolTipText(status.getText());
            autoDismiss(25_000);
        });
    }

    private void autoDismiss(int millis) {
        if (dismiss != null) dismiss.stop();
        dismiss = new Timer(millis, event -> dismiss());
        dismiss.setRepeats(false);
        dismiss.start();
    }

    private void dismiss() {
        if (dismiss != null) dismiss.stop();
        ACTIVE.remove(this);
        frame.getLayeredPane().removeComponentListener(follow);
        frame.getLayeredPane().remove(this);
        reposition(frame);
    }

    private static void reveal(Path file) {
        try {
            if (System.getProperty("os.name", "").startsWith("Windows")) {
                new ProcessBuilder("explorer.exe", "/select," + file.toAbsolutePath()).start();
            } else if (Desktop.isDesktopSupported()) {
                Desktop.getDesktop().open(file.toAbsolutePath().getParent().toFile());
            }
        } catch (Exception ignored) { }
    }

    private static String size(long bytes) {
        if (bytes < 1024L * 1024L) return Math.max(0, bytes / 1024L) + " KB";
        double mb = bytes / 1048576.0;
        return mb < 1024 ? String.format(java.util.Locale.ROOT, "%.1f MB", mb) : String.format(java.util.Locale.ROOT, "%.2f GB", mb / 1024);
    }

    /** Room around the card for its soft shadow. */
    private static final int INSET = 5;

    /** A dark glass card (the design's account popup: rgba(40,18,90,.92) -> rgba(22,9,52,.95), light border, top light). */
    @Override protected void paintComponent(Graphics graphics) {
        Graphics2D g = Glass.aa(graphics);
        float x = INSET, y = INSET - 2, w = getWidth() - INSET * 2, h = getHeight() - INSET * 2, r = com.krovex.launcher.ui.deck.Deck.CARD_R;
        Glass.shadow(g, x, y, w, h, r, 6, INSET * 1.6f, 0x99000000);
        g.setColor(Glass.c(0xFF100C1E));                                         // solid under the card (it floats over pages)
        g.fill(com.krovex.launcher.ui.deck.Deck.round(x, y, w, h, r));
        com.krovex.launcher.ui.deck.Deck.card(g, x, y, w, h, r, false);
        g.dispose();
    }

    /** The rounded progress bar. */
    private static final class Bar extends JComponent {
        private double fraction, shown;
        private boolean failed;
        private final Timer ease = new FrameTimer(event -> {
            shown += (fraction - shown) * FrameTimer.ease(.08);
            if (Math.abs(fraction - shown) < 0.002) { shown = fraction; ((Timer) event.getSource()).stop(); }
            repaint();
        });

        Bar() { setPreferredSize(new Dimension(10, 8)); }

        void set(double value) { fraction = Math.max(fraction, value); if (!ease.isRunning()) ease.start(); }
        void fail() { failed = true; repaint(); }

        @Override protected void paintComponent(Graphics graphics) {
            Graphics2D g = Glass.aa(graphics);
            int w = getWidth(), h = getHeight();
            g.setColor(Glass.c(com.krovex.launcher.ui.deck.Deck.INPUT));          // dark track
            g.fill(new RoundRectangle2D.Float(0, 0, w, h, h, h));
            g.setColor(com.krovex.launcher.ui.deck.Deck.line());
            g.draw(new RoundRectangle2D.Float(.5f, .5f, w - 1, h - 1, h - 1, h - 1));
            int fill = (int) Math.round(w * shown);
            if (fill > 0) {
                int fw = Math.max(h, fill);
                if (failed) g.setColor(com.krovex.launcher.ui.deck.Deck.danger());
                else g.setPaint(new GradientPaint(0, 0, Glass.c(0xFFA78BFA), Math.max(1, fw), 0, Glass.c(0xFF6D28D9)));
                g.fill(new RoundRectangle2D.Float(0, 0, fw, h, h, h));
                g.setColor(Glass.c(0x3CFFFFFF));                       // gloss on the top half
                g.fill(new RoundRectangle2D.Float(1, 1, Math.max(0, fw - 2), h / 2f - 1, h / 2f, h / 2f));
            }
            g.dispose();
        }
    }
}
