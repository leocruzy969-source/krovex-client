package com.krovex.launcher.ui;

import java.awt.*;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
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
    private static final int WIDTH = 360, HEIGHT = 118, TOP = 80, RIGHT = 20, GAP = 10;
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
        setBorder(BorderFactory.createEmptyBorder(14, 16, 14, 14));

        title.setFont(title.getFont().deriveFont(Font.BOLD, 13f));
        title.setForeground(LauncherStyle.MUTED);
        title.setIcon(MockupChrome.icon("download", 18));
        title.setIconTextGap(8);
        JButton close = new JButton("\u00d7");
        close.setFont(close.getFont().deriveFont(Font.BOLD, 17f));
        close.setForeground(LauncherStyle.MUTED);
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
        name.setFont(name.getFont().deriveFont(Font.BOLD, 15f));
        name.setForeground(LauncherStyle.INK);
        name.setToolTipText(fileName);

        status.setFont(status.getFont().deriveFont(Font.PLAIN, 12f));
        status.setForeground(LauncherStyle.MUTED);
        actions.setOpaque(false);
        JPanel bottom = new JPanel(new BorderLayout(0, 5));
        bottom.setOpaque(false);
        bottom.add(bar, BorderLayout.NORTH);
        JPanel line = new JPanel(new BorderLayout());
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
            title.setForeground(LauncherStyle.ACCENT);
            bar.set(1.0);
            status.setText("Saved  \u00b7  " + size(file.toFile().length()));
            JButton show = new JButton("Show in folder");
            show.setForeground(LauncherStyle.ACCENT);
            show.setFont(show.getFont().deriveFont(Font.BOLD, 12f));
            show.setContentAreaFilled(false);
            show.setBorderPainted(false);
            show.setFocusPainted(false);
            show.setMargin(new Insets(0, 6, 0, 0));
            show.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            show.addActionListener(event -> reveal(file));
            actions.add(show);
            actions.revalidate();
            autoDismiss(14_000);
        });
    }

    public void failed(String message) {
        SwingUtilities.invokeLater(() -> {
            title.setText("Export failed");
            title.setForeground(new Color(255, 107, 107));
            bar.fail();
            status.setText(message == null || message.isBlank() ? "Something went wrong." : message);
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

    @Override protected void paintComponent(Graphics graphics) {
        Graphics2D g = (Graphics2D) graphics.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setColor(new Color(0, 0, 0, 70));
        g.fillRoundRect(2, 4, getWidth() - 4, getHeight() - 4, 18, 18);          // soft drop shadow
        g.setPaint(new GradientPaint(0, 0, new Color(34, 36, 44), 0, getHeight(), new Color(22, 24, 29)));
        g.fillRoundRect(0, 0, getWidth() - 3, getHeight() - 3, 18, 18);
        g.setColor(LauncherStyle.EDGE);
        g.drawRoundRect(0, 0, getWidth() - 4, getHeight() - 4, 18, 18);
        g.dispose();
    }

    /** The rounded progress bar. */
    private static final class Bar extends JComponent {
        private double fraction, shown;
        private boolean failed;
        private final Timer ease = new Timer(16, event -> {
            shown += (fraction - shown) * 0.25;
            if (Math.abs(fraction - shown) < 0.002) { shown = fraction; ((Timer) event.getSource()).stop(); }
            repaint();
        });

        Bar() { setPreferredSize(new Dimension(10, 8)); }

        void set(double value) { fraction = Math.max(fraction, value); if (!ease.isRunning()) ease.start(); }
        void fail() { failed = true; repaint(); }

        @Override protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int w = getWidth(), h = getHeight();
            g.setColor(new Color(44, 46, 56));
            g.fillRoundRect(0, 0, w, h, h, h);
            int fill = (int) Math.round(w * shown);
            if (fill > 0) {
                g.setColor(failed ? new Color(255, 107, 107) : LauncherStyle.ACCENT);
                g.fillRoundRect(0, 0, Math.max(h, fill), h, h, h);
            }
            g.dispose();
        }
    }
}
