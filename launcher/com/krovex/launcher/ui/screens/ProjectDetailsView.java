package com.krovex.launcher.ui.screens;

import com.krovex.launcher.ui.Glass;
import com.krovex.launcher.ui.LauncherStyle;
import java.awt.*;
import java.io.IOException;
import java.io.StringReader;
import java.util.List;
import javax.swing.*;
import javax.swing.text.*;
import javax.swing.text.html.HTML;
import javax.swing.text.html.HTMLEditorKit;
import javax.swing.text.html.parser.ParserDelegator;

final class ProjectDetailsView extends JPanel {
    record Description(String text, boolean html, List<String> tags, List<String> loaders, List<String> images) {}
    record Version(String title, String release, String compatibility) {}

    private final JTextPane description = document();
    private final JPanel reading = new ReadingPanel();
    private final JTextPane versions = document();
    private final JTextArea details = new JTextArea(7, 16);
    private final JButton install;
    private final JLabel status = new JLabel(" ");

    ProjectDetailsView(String title, String subtitle, String summary, String image, String instance,
                       String version, String loader, Runnable back, Runnable download) {
        super(new BorderLayout(16, 16));
        setOpaque(false);
        setBackground(LauncherStyle.BASE);
        JPanel header = LauncherStyle.panel(new BorderLayout(16, 0), 0, 24);
        header.setBorder(BorderFactory.createEmptyBorder(16, 18, 16, 18));
        JPanel logoHolder = new JPanel(new GridBagLayout());
        logoHolder.setOpaque(false);
        logoHolder.add(new ExplorePanel.IconTile(image, 64));
        header.add(logoHolder, BorderLayout.WEST);
        JPanel caption = new JPanel();
        caption.setOpaque(false);
        caption.setLayout(new BoxLayout(caption, BoxLayout.Y_AXIS));
        JLabel heading = plain(title);
        heading.setFont(Glass.head(false, 22));
        heading.setForeground(Glass.c(Glass.INK));
        heading.setToolTipText(title);
        line(caption, heading);
        caption.add(Box.createVerticalStrut(6));
        JLabel by = plain(subtitle);
        by.setFont(Glass.body(true, 13));
        by.setForeground(Glass.c(Glass.TEXT));
        line(caption, by);
        caption.add(Box.createVerticalStrut(3));
        JLabel synopsis = plain(summary);
        synopsis.setFont(Glass.body(false, 12.5f));
        synopsis.setForeground(Glass.c(Glass.SUB));
        synopsis.setToolTipText(summary.startsWith("<") ? null : summary);
        line(caption, synopsis);
        JPanel captionHolder = new JPanel(new GridBagLayout());
        captionHolder.setOpaque(false);
        var fill = new GridBagConstraints();
        fill.fill = GridBagConstraints.HORIZONTAL;
        fill.weightx = 1;
        captionHolder.add(caption, fill);
        header.add(captionHolder, BorderLayout.CENTER);
        JButton backButton = LauncherStyle.button("Back to results", false, back);
        backButton.setFont(Glass.body(true, 13));
        backButton.setBorder(BorderFactory.createEmptyBorder(0, 18, 0, 18));
        backButton.setPreferredSize(new Dimension(Math.max(150, backButton.getPreferredSize().width), 38));
        JPanel backHolder = new JPanel(new GridBagLayout());
        backHolder.setOpaque(false);
        backHolder.add(backButton);
        header.add(backHolder, BorderLayout.EAST);
        add(header, BorderLayout.NORTH);

        var tabs = new JTabbedPane();
        tabs.setUI(new GlassTabs());
        tabs.setOpaque(false);
        tabs.setFont(Glass.body(true, 14));
        tabs.setForeground(Glass.c(Glass.INK));
        reading.setOpaque(false);
        reading.setBackground(LauncherStyle.SURFACE);
        reading.add(description, BorderLayout.CENTER);
        tabs.addTab("Description", framed(scroll(reading)));
        tabs.addTab("Versions", framed(scroll(versions)));
        add(tabs, BorderLayout.CENTER);

        JPanel rail = new JPanel();
        rail.setOpaque(false);
        rail.setBackground(LauncherStyle.BASE);
        rail.setPreferredSize(new Dimension(220, 180));
        rail.setLayout(new BoxLayout(rail, BoxLayout.Y_AXIS));
        rail.setBorder(BorderFactory.createEmptyBorder(50, 0, 0, 0));
        JPanel destination = LauncherStyle.card(new GridLayout(0, 1, 0, 4), 0);
        destination.setBorder(BorderFactory.createEmptyBorder(14, 16, 14, 16));
        JLabel caption2 = plain("INSTALL DESTINATION");
        caption2.setFont(Glass.body(true, 11));
        caption2.setForeground(Glass.c(Glass.MUTED));
        destination.add(caption2);
        JLabel name = plain(instance);
        name.setFont(Glass.body(true, 15));
        name.setForeground(Glass.c(Glass.INK));
        name.setToolTipText(instance);
        destination.add(name);
        JLabel target = plain(version + "  ·  " + loader);
        target.setFont(Glass.body(false, 12.5f));
        target.setForeground(Glass.c(Glass.SUB));
        target.setToolTipText(target.getText());
        destination.add(target);
        destination.setMaximumSize(new Dimension(Integer.MAX_VALUE, destination.getPreferredSize().height));
        destination.setAlignmentX(LEFT_ALIGNMENT);
        rail.add(destination);
        rail.add(Box.createVerticalStrut(12));
        install = new ExplorePanel.Pill("Install", ExplorePanel.Pill.INSTALL, download);
        install.setFont(Glass.body(true, 14));
        install.setAlignmentX(LEFT_ALIGNMENT);
        install.setPreferredSize(new Dimension(220, 44));
        install.setMaximumSize(new Dimension(Integer.MAX_VALUE, 44));
        rail.add(install);
        rail.add(Box.createVerticalStrut(10));
        status.setFont(Glass.body(false, 12.5f));
        status.setForeground(Glass.c(Glass.SUB));
        status.setAlignmentX(LEFT_ALIGNMENT);
        status.setMaximumSize(new Dimension(Integer.MAX_VALUE, status.getPreferredSize().height));
        rail.add(status);
        rail.add(Box.createVerticalStrut(10));
        details.setEditable(false);
        details.setLineWrap(true);
        details.setWrapStyleWord(true);
        details.setOpaque(false);
        details.setForeground(Glass.c(Glass.SUB));
        details.setBackground(LauncherStyle.BASE);
        details.setFont(Glass.body(false, 12.5f));
        details.setBorder(BorderFactory.createEmptyBorder());
        details.setAlignmentX(LEFT_ALIGNMENT);
        rail.add(details);
        rail.add(Box.createVerticalGlue());
        add(rail, BorderLayout.EAST);

        showDescription(new Description(summary + "\n\nLoading project description…", false, List.of(), List.of(), List.of()));
        showVersions(List.of(), "Loading compatible versions…");
    }

    void installation(boolean available, boolean installed, String message) {
        install.setEnabled(available && !installed);
        install.setText(installed ? "✓ Installed" : "Install");
        status.setText(message);
        status.setToolTipText(message);
    }

    void showDescription(Description project) {
        description.setText("");
        String text = project.html() ? htmlText(project.text()) : project.text();
        for (String line : text.split("\\R", -1)) {
            String value = line.stripTrailing();
            boolean heading = value.matches("^#{1,6}\\s+.+");
            if (heading) value = value.replaceFirst("^#{1,6}\\s+", "");
            if (!project.html()) {
                value = value.replaceAll("!\\[([^]]*)]\\([^)]+\\)", "$1")
                        .replaceAll("\\[([^]]+)]\\([^)]+\\)", "$1")
                        .replaceFirst("^[-*]\\s+", "• ");
            }
            append(description, value + "\n", heading);
        }
        description.setCaretPosition(0);
        Component old = ((BorderLayout) reading.getLayout()).getLayoutComponent(BorderLayout.SOUTH);
        if (old != null) reading.remove(old);
        if (!project.images().isEmpty()) {
            JPanel gallery = new JPanel();
            gallery.setLayout(new BoxLayout(gallery, BoxLayout.Y_AXIS));
            gallery.setOpaque(false);
            gallery.setBackground(LauncherStyle.SURFACE);
            gallery.setBorder(BorderFactory.createEmptyBorder(0, 14, 14, 14));
            JLabel previews = plain("Project previews");
            previews.setFont(Glass.head(false, 14));
            previews.setForeground(Glass.c(Glass.INK));
            gallery.add(previews);
            for (String link : project.images()) {
                JLabel preview = new JLabel("Loading preview…");
                preview.setFont(Glass.body(false, 12.5f));
                preview.setForeground(Glass.c(Glass.SUB));
                preview.setAlignmentX(LEFT_ALIGNMENT);
                gallery.add(Box.createVerticalStrut(8));
                gallery.add(preview);
                ContentIcons.loadPreview(link, preview);
            }
            reading.add(gallery, BorderLayout.SOUTH);
        }
        details.setText((project.loaders().isEmpty() ? "" : "Loaders\n" + String.join(", ", project.loaders()) + "\n\n")
                + (project.tags().isEmpty() ? "" : "Tags\n" + String.join(", ", project.tags())));
        reading.revalidate();
        reading.repaint();
    }

    void showVersions(List<Version> releases, String message) {
        versions.setText("");
        if (!message.isBlank()) append(versions, message + "\n", false);
        for (Version release : releases) {
            append(versions, release.title() + "\n", true);
            append(versions, release.release() + "  ·  " + release.compatibility() + "\n\n", false);
        }
        versions.setCaretPosition(0);
    }

    private static final class ReadingPanel extends JPanel implements Scrollable {
        ReadingPanel() { super(new BorderLayout(0, 10)); }
        @Override public Dimension getPreferredScrollableViewportSize() { return getPreferredSize(); }
        @Override public int getScrollableUnitIncrement(Rectangle visible, int orientation, int direction) { return 18; }
        @Override public int getScrollableBlockIncrement(Rectangle visible, int orientation, int direction) {
            return Math.max(18, visible.height - 18);
        }
        @Override public boolean getScrollableTracksViewportWidth() { return true; }
        @Override public boolean getScrollableTracksViewportHeight() { return false; }
    }

    /** One full-width line in a vertical box (long text ends with an ellipsis). */
    private static void line(JPanel box, JComponent component) {
        component.setAlignmentX(LEFT_ALIGNMENT);
        component.setMaximumSize(new Dimension(Integer.MAX_VALUE, component.getPreferredSize().height));
        component.setMinimumSize(new Dimension(0, component.getPreferredSize().height));
        box.add(component);
    }

    /** The dark glass panel the tab pages sit in. */
    private static JPanel framed(JComponent content) {
        JPanel frame = LauncherStyle.panel(new BorderLayout(), 0, 22);
        frame.setBorder(BorderFactory.createEmptyBorder(6, 6, 6, 6));
        frame.add(content, BorderLayout.CENTER);
        return frame;
    }

    /** Description / Versions tabs as the design's .tab buttons (selected = the glass selected face). */
    private static final class GlassTabs extends javax.swing.plaf.basic.BasicTabbedPaneUI {
        @Override protected void installDefaults() {
            super.installDefaults();
            tabInsets = new Insets(10, 18, 10, 18);
            selectedTabPadInsets = new Insets(0, 0, 0, 0);
            tabAreaInsets = new Insets(0, 0, 10, 0);
            contentBorderInsets = new Insets(0, 0, 0, 0);
        }
        @Override protected int calculateTabWidth(int placement, int index, FontMetrics metrics) {
            return super.calculateTabWidth(placement, index, metrics) + 6;
        }
        @Override protected void paintTabBackground(Graphics graphics, int placement, int index, int x, int y, int w, int h, boolean selected) {
            Graphics2D g = Glass.aa(graphics);
            if (selected) Glass.selected(g, x + 3, y, w - 6, h, 12);
            else if (getRolloverTab() == index) Glass.hover(g, x + 3, y, w - 6, h, 12, 1);
            g.dispose();
        }
        @Override protected void paintTabBorder(Graphics g, int placement, int index, int x, int y, int w, int h, boolean selected) {}
        @Override protected void paintContentBorder(Graphics g, int placement, int selected) {}
        @Override protected void paintFocusIndicator(Graphics graphics, int placement, Rectangle[] rects, int index,
                                                     Rectangle icon, Rectangle text, boolean selected) {
            if (!tabPane.isFocusOwner() || index < 0 || index >= rects.length) return;
            Rectangle r = rects[index];
            Graphics2D g = Glass.aa(graphics);
            g.setColor(Glass.c(0xCCC4B5FD));
            g.draw(new java.awt.geom.RoundRectangle2D.Float(r.x + 3.5f, r.y + .5f, r.width - 7, r.height - 1, 23, 23));
            g.dispose();
        }
        @Override protected void paintText(Graphics graphics, int placement, Font font, FontMetrics metrics, int index,
                                           String title, Rectangle text, boolean selected) {
            Graphics2D g = Glass.aa(graphics);
            g.setFont(font);
            g.setColor(Glass.c(selected ? Glass.INK : Glass.SUB));
            g.drawString(title, text.x, text.y + metrics.getAscent());
            g.dispose();
        }
    }

    private static JScrollPane scroll(Component pane) {
        JScrollPane scroll = new JScrollPane(pane);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.setOpaque(false);
        scroll.getViewport().setOpaque(false);
        scroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.getVerticalScrollBar().setUnitIncrement(18);
        return scroll;
    }

    private static JLabel plain(String text) {
        JLabel label = new JLabel();
        label.putClientProperty("html.disable", true);
        label.setText(text);
        return label;
    }

    private static JTextPane document() {
        var pane = new JTextPane();
        pane.setEditable(false);
        pane.setOpaque(false);
        pane.setBackground(LauncherStyle.SURFACE);
        pane.setCaretColor(Glass.c(Glass.INK));
        pane.setSelectionColor(Glass.c(0xFF6D28D9));
        pane.setSelectedTextColor(Glass.c(Glass.INK));
        pane.setBorder(BorderFactory.createEmptyBorder(14, 16, 14, 16));
        return pane;
    }

    private static void append(JTextPane pane, String value, boolean heading) {
        var style = new SimpleAttributeSet();
        StyleConstants.setFontFamily(style, Glass.body(heading, heading ? 17 : 14).getFamily());
        StyleConstants.setFontSize(style, heading ? 17 : 14);
        StyleConstants.setBold(style, heading);
        StyleConstants.setForeground(style, Glass.c(heading ? Glass.INK : Glass.SUB));
        StyleConstants.setSpaceBelow(style, heading ? 5 : 2);
        StyledDocument document = pane.getStyledDocument();
        try {
            int start = document.getLength();
            document.insertString(start, value, style);
            document.setParagraphAttributes(start, value.length(), style, false);
        } catch (BadLocationException error) {
            throw new IllegalStateException(error);
        }
    }

    static String htmlText(String markup) {
        StringBuilder text = new StringBuilder();
        try {
            new ParserDelegator().parse(new StringReader(markup), new HTMLEditorKit.ParserCallback() {
                @Override public void handleText(char[] data, int pos) { text.append(data); }
                @Override public void handleStartTag(HTML.Tag tag, MutableAttributeSet attributes, int pos) {
                    if (tag == HTML.Tag.LI) text.append("\n• ");
                    if (tag == HTML.Tag.H1 || tag == HTML.Tag.H2 || tag == HTML.Tag.H3) text.append("\n## ");
                }
                @Override public void handleEndTag(HTML.Tag tag, int pos) {
                    if (tag == HTML.Tag.P || tag == HTML.Tag.DIV || tag == HTML.Tag.LI
                            || tag == HTML.Tag.H1 || tag == HTML.Tag.H2 || tag == HTML.Tag.H3) text.append("\n");
                }
                @Override public void handleSimpleTag(HTML.Tag tag, MutableAttributeSet attributes, int pos) {
                    if (tag == HTML.Tag.BR) text.append("\n");
                }
            }, true);
        } catch (IOException ignored) {
            return "";
        }
        return text.toString().strip();
    }
}

