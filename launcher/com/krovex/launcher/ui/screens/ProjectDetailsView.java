package com.krovex.launcher.ui.screens;

import com.krovex.launcher.ui.deck.Deck;
import com.krovex.launcher.ui.deck.DeckButton;
import com.krovex.launcher.ui.deck.DeckCard;
import com.krovex.launcher.ui.deck.DeckChip;
import com.krovex.launcher.ui.deck.DeckScroll;
import com.krovex.launcher.ui.deck.DeckText;
import com.krovex.launcher.ui.deck.PillGroup;
import java.awt.*;
import java.io.IOException;
import java.io.StringReader;
import java.util.List;
import javax.swing.*;
import javax.swing.text.*;
import javax.swing.text.html.HTML;
import javax.swing.text.html.HTMLEditorKit;
import javax.swing.text.html.parser.ParserDelegator;

/**
 * A Modrinth project in the deck look (opened from Explore; the Explore page head above it carries "Back to results"):
 * Description / Versions pill tabs over a reading card on the left, and an aside with the project (icon, name, author,
 * summary), where it installs to, Install and the loaders / tags.
 */
final class ProjectDetailsView extends JPanel {
    record Description(String text, boolean html, List<String> tags, List<String> loaders, List<String> images) {}
    record Version(String title, String release, String compatibility) {}

    private final JTextPane description = document();
    private final JPanel reading = new ReadingPanel();
    private final JTextPane versions = document();
    private final DeckText details = DeckText.wrap("", Deck.sans(400, 12.5f), Deck.text2(), 8).lineGap(1.45f);
    private final DeckButton install;
    private final DeckText status = DeckText.wrap(" ", Deck.sans(400, 12.5f), Deck.text2(), 3);

    ProjectDetailsView(String title, String subtitle, String summary, String image, String instance,
                       String version, String loader, Runnable back, Runnable download) {
        super(new BorderLayout(Deck.GAP, 0));
        setOpaque(false);
        setBorder(BorderFactory.createEmptyBorder(18, Deck.PAD, 14, Deck.PAD));

        // left: tabs + the reading card
        CardLayout pages = new CardLayout();
        JPanel pageHolder = new JPanel(pages);
        pageHolder.setOpaque(false);
        reading.setOpaque(false);
        reading.add(description, BorderLayout.CENTER);
        pageHolder.add(DeckScroll.of(reading), "description");
        pageHolder.add(DeckScroll.of(versions), "versions");
        DeckCard readingCard = new DeckCard(new BorderLayout()).pad(6, 6, 6, 6);
        readingCard.add(pageHolder);
        PillGroup tabs = new PillGroup(40, key -> pages.show(pageHolder, key));
        tabs.add("description", "Description", null, null);
        tabs.add("versions", "Versions", null, null);
        tabs.select("description");
        JPanel tabRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        tabRow.setOpaque(false);
        tabRow.add(tabs);
        JPanel left = new JPanel(new BorderLayout(0, 12));
        left.setOpaque(false);
        left.add(tabRow, BorderLayout.NORTH);
        left.add(readingCard, BorderLayout.CENTER);
        add(left, BorderLayout.CENTER);

        // right: the project, where it goes, Install
        DeckScroll.Body rail = new DeckScroll.Body(null);
        rail.setLayout(new BoxLayout(rail, BoxLayout.Y_AXIS));
        rail.setBorder(BorderFactory.createEmptyBorder(16, 18, 16, 18));
        ExplorePanel.IconTile icon = new ExplorePanel.IconTile(image, 64);
        icon.setAlignmentX(LEFT_ALIGNMENT);
        icon.setMaximumSize(new Dimension(64, 64));
        rail.add(icon);
        rail.add(Box.createVerticalStrut(12));
        rail.add(left(DeckText.wrap(title, Deck.sans(500, 18, -.02f), Color.WHITE, 2)));
        rail.add(Box.createVerticalStrut(2));
        rail.add(left(new DeckText(subtitle, Deck.mono(400, 11, 0), Deck.muted())));
        rail.add(Box.createVerticalStrut(8));
        rail.add(left(DeckText.wrap(summary.startsWith("<") ? "" : summary, Deck.sans(400, 12.5f), Deck.text2(), 4).lineGap(1.45f)));
        rail.add(Box.createVerticalStrut(14));
        rail.add(left(new DeckText("INSTALL INTO", Deck.mono(400, 10, .2f), Deck.muted())));
        rail.add(Box.createVerticalStrut(6));
        rail.add(left(new DeckText(instance, Deck.sans(500, 14), Color.WHITE)));
        rail.add(Box.createVerticalStrut(6));
        JPanel chips = new JPanel(new FlowLayout(FlowLayout.LEFT, 5, 0));
        chips.setOpaque(false);
        chips.add(new DeckChip(version));
        chips.add(new DeckChip(loader));
        chips.setBorder(BorderFactory.createEmptyBorder(0, -5, 0, 0));
        rail.add(left(chips));
        rail.add(Box.createVerticalStrut(16));
        install = new DeckButton("Install", Deck.Look.PRIMARY, download).icon("down").height(40).stretch();
        install.setAlignmentX(LEFT_ALIGNMENT);
        rail.add(install);
        rail.add(Box.createVerticalStrut(10));
        rail.add(left(status));
        rail.add(Box.createVerticalStrut(10));
        rail.add(left(details));
        rail.add(Box.createVerticalGlue());
        DeckCard aside = new DeckCard(new BorderLayout()) {
            @Override public Dimension getPreferredSize() { return new Dimension(Deck.ASIDE, 300); }
        };
        aside.add(DeckScroll.of(rail));
        add(aside, BorderLayout.EAST);

        showDescription(new Description(summary + "\n\nLoading project description\u2026", false, List.of(), List.of(), List.of()));
        showVersions(List.of(), "Loading compatible versions\u2026");
    }

    private static JComponent left(JComponent c) {
        c.setAlignmentX(LEFT_ALIGNMENT);
        if (!(c instanceof DeckText)) c.setMaximumSize(new Dimension(Integer.MAX_VALUE, c.getPreferredSize().height));
        return c;
    }

    void installation(boolean available, boolean installed, String message) {
        install.setEnabled(available && !installed);
        install.setText(installed ? "Installed" : "Install");
        install.icon(installed ? "check" : "down");
        install.look(installed ? Deck.Look.NORMAL : Deck.Look.PRIMARY);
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
                        .replaceFirst("^[-*]\\s+", "\u2022 ");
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
                        gallery.setBorder(BorderFactory.createEmptyBorder(0, 14, 14, 14));
            JLabel previews = plain("Project previews");
            previews.setFont(Deck.sans(500, 14));
            previews.setForeground(Color.WHITE);
            gallery.add(previews);
            for (String link : project.images()) {
                JLabel preview = new JLabel("Loading preview\u2026");
                preview.setFont(Deck.sans(400, 12.5f));
                preview.setForeground(Deck.text2());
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
            append(versions, release.release() + "  \u00b7  " + release.compatibility() + "\n\n", false);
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
        pane.setCaretColor(Color.WHITE);
        pane.setSelectionColor(Deck.c(0xFF6D28D9));
        pane.setSelectedTextColor(Color.WHITE);
        pane.setBorder(BorderFactory.createEmptyBorder(14, 16, 14, 16));
        return pane;
    }

    private static void append(JTextPane pane, String value, boolean heading) {
        var style = new SimpleAttributeSet();
        StyleConstants.setFontFamily(style, Deck.sans(heading ? 600 : 400, heading ? 16 : 13.5f).getFamily());
        StyleConstants.setFontSize(style, heading ? 16 : 14);
        StyleConstants.setBold(style, heading);
        StyleConstants.setForeground(style, heading ? Color.WHITE : Deck.text2());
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
                    if (tag == HTML.Tag.LI) text.append("\n\u2022 ");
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

