package com.krovex.launcher.ui.screens;

import com.krovex.launcher.modpack.PackDownloads;
import com.krovex.launcher.ui.FrameTimer;
import com.krovex.launcher.ui.MockupChrome;
import com.krovex.launcher.ui.deck.Deck;
import com.krovex.launcher.ui.deck.DeckButton;
import com.krovex.launcher.ui.deck.DeckCard;
import com.krovex.launcher.ui.deck.DeckIcons;
import com.krovex.launcher.ui.deck.DeckScroll;
import com.krovex.launcher.ui.deck.DeckText;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridBagLayout;
import java.awt.event.KeyEvent;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.KeyStroke;
import javax.swing.Timer;

/** What importing a modpack file and installing one from Explore show alike: the progress, and the list of missing files. */
final class ImportParts {
    private ImportParts() { }

    static String size(long bytes) {
        double mb = Math.max(0, bytes) / 1048576.0;
        return mb < 1024 ? String.format(Locale.ROOT, "%.1f MB", mb) : String.format(Locale.ROOT, "%.2f GB", mb / 1024);
    }

    /** The purple tile with a white icon in front of a card's text. {@code warn} = yellow. */
    static JComponent tile(String icon, boolean warn) {
        JComponent tile = new JComponent() {
            @Override protected void paintComponent(Graphics graphics) {
                Graphics2D g = Deck.aa(graphics);
                Deck.tile(g, 0, 0, 38, 10, warn ? 0xFFF5D58A : 0, warn ? 0xFFB45309 : 0);
                DeckIcons.paint(g, icon, 10, 10, 18, Color.WHITE, 1.8f);
                g.dispose();
            }
        };
        tile.setPreferredSize(new Dimension(38, 38));
        JPanel holder = new JPanel(new GridBagLayout());
        holder.setOpaque(false);
        holder.add(tile);
        return holder;
    }

    // ------------------------------------------------------------------ progress

    /** "Downloading 37 of 142", the file, a bar, "12.4 MB of 310.0 MB" and the percentage. */
    static final class ProgressCard extends DeckCard {
        private final DeckText title = new DeckText("Unpacking the modpack", Deck.sans(500, 15), Color.WHITE);
        private final DeckText file = new DeckText(" ", Deck.sans(400, 13), Deck.text2());
        private final DeckText amount = new DeckText(" ", Deck.mono(400, 12, 0), Deck.text2());
        private final DeckText percent = new DeckText(" ", Deck.mono(400, 12, 0), Deck.text2());
        private final Bar bar = new Bar();

        ProgressCard() {
            super(new BorderLayout(0, 14));
            pad(18);
            noTilt();
            JPanel words = new JPanel(new BorderLayout(0, 3));
            words.setOpaque(false);
            words.add(title, BorderLayout.NORTH);
            words.add(file);
            JPanel top = new JPanel(new BorderLayout(14, 0));
            top.setOpaque(false);
            top.add(tile("download", false), BorderLayout.WEST);
            top.add(words);
            JPanel numbers = new JPanel(new BorderLayout(10, 0));
            numbers.setOpaque(false);
            numbers.setBorder(BorderFactory.createEmptyBorder(8, 0, 0, 0));
            numbers.add(amount);
            numbers.add(percent, BorderLayout.EAST);
            JPanel bottom = new JPanel(new BorderLayout());
            bottom.setOpaque(false);
            bottom.add(bar, BorderLayout.NORTH);
            bottom.add(numbers);
            add(top, BorderLayout.NORTH);
            add(bottom);
        }

        void downloading(int number, int count, String name, long bytes, long total) {
            title.setText("Downloading " + number + " of " + count);
            file.setText(name);
            double part = total > 0 ? (double) bytes / total : count > 0 ? (number - 1.0) / count : 0;
            amount.setText(ImportParts.size(bytes) + (total > 0 ? " of " + ImportParts.size(total) : ""));
            percent.setText((int) (part * 100) + "%");
            bar.set(part);
        }

        void step(String what, double part) {
            title.setText(what);
            file.setText(" ");
            amount.setText(" ");
            percent.setText(" ");
            bar.set(part);
        }
    }

    private static final class Bar extends JComponent {
        private double goal, shown;
        private final Timer ease = new FrameTimer(event -> {
            shown += (goal - shown) * FrameTimer.ease(.08);
            if (Math.abs(goal - shown) < .002 || !isShowing()) { shown = goal; ((Timer) event.getSource()).stop(); }
            repaint();
        });

        Bar() { setPreferredSize(new Dimension(10, 8)); }

        void set(double value) {
            goal = Math.max(0, Math.min(1, value));
            if (!ease.isRunning()) ease.start();
        }

        @Override protected void paintComponent(Graphics graphics) {
            Graphics2D g = Deck.aa(graphics);
            int w = getWidth(), h = getHeight();
            g.setColor(Deck.c(Deck.INPUT));
            g.fill(Deck.round(0, 0, w, h, h / 2f));
            g.setColor(Deck.line());
            g.draw(Deck.round(.5f, .5f, w - 1, h - 1, (h - 1) / 2f));
            if (shown > .001) {
                float fill = (float) Math.max(h, w * shown);
                g.setPaint(new java.awt.GradientPaint(0, 0, Deck.c(0xFFA78BFA), Math.max(1, fill), 0, Deck.c(0xFF6D28D9)));
                g.fill(Deck.round(0, 0, fill, h, h / 2f));
            }
            g.dispose();
        }
    }

    // ------------------------------------------------------------------ missing files

    static String explain(boolean without, boolean retry) {
        if (!retry) return without ? "Another try cannot change that. You can go on without " : "Another try cannot change that.";
        return without ? "Everything else is ready. Try again, or go on without " : "Everything else is ready. Try again, or stop here.";
    }

    /** The headline and what can be done now. */
    static JPanel missingHead(List<PackDownloads.Item> missing, int count, boolean without) {
        boolean retry = missing.stream().anyMatch(PackDownloads.Item::canRetry);
        String more = explain(without, retry);
        if (without) more += (missing.size() == 1 ? "it" : "them") + ": the list then stays in the game folder (" + PackDownloads.LIST + ").";
        JPanel head = new JPanel(new BorderLayout(14, 0));
        head.setOpaque(false);
        JPanel words = new JPanel(new BorderLayout(0, 4));
        words.setOpaque(false);
        words.add(new DeckText(PackDownloads.headline(missing.size(), count), Deck.sans(500, 16, -.01f), Color.WHITE), BorderLayout.NORTH);
        words.add(CreateInstanceDialog.wrapText(more, 13, false, Deck.text2()));
        JPanel tile = new JPanel(new BorderLayout());
        tile.setOpaque(false);
        tile.add(tile("warn", true), BorderLayout.NORTH);
        head.add(tile, BorderLayout.WEST);
        head.add(words);
        return head;
    }

    /** One card with a line per file: its name, why it is missing, and the folder it belongs in. */
    static JComponent missingList(List<PackDownloads.Item> missing) {
        DeckCard card = new DeckCard(null).noTilt().pad(4, 16, 4, 16);
        card.setLayout(new BoxLayout(card, BoxLayout.Y_AXIS));
        boolean first = true;
        for (PackDownloads.Item item : missing) {
            boolean line = !first;
            first = false;
            JPanel row = new JPanel(new BorderLayout(14, 0)) {
                @Override protected void paintComponent(Graphics graphics) {
                    if (!line) return;
                    graphics.setColor(Deck.line());
                    graphics.fillRect(0, 0, getWidth(), 1);
                }
            };
            row.setOpaque(false);
            row.setBorder(BorderFactory.createEmptyBorder(9, 0, 9, 0));
            JPanel words = new JPanel(new BorderLayout(0, 2));
            words.setOpaque(false);
            words.add(new DeckText(item.name(), Deck.sans(500, 14), Color.WHITE), BorderLayout.NORTH);
            words.add(new DeckText(item.reason() == null ? "Not tried yet" : item.reason().text, Deck.sans(400, 13), Deck.warn()));
            row.add(words);
            int slash = item.path.replace('\\', '/').lastIndexOf('/');
            String folder = slash <= 0 ? "" : item.path.substring(0, slash);
            if (!folder.isEmpty() && folder.length() <= 40) {
                row.add(new DeckText(folder, Deck.mono(400, 12, 0), Deck.muted()), BorderLayout.EAST);
            }
            row.setToolTipText(item.path);
            row.setAlignmentX(JComponent.LEFT_ALIGNMENT);
            card.add(row);
        }
        return card;
    }

    /**
     * The question for a pack from Explore, over the launcher window. {@code answered} gets null when the window was closed
     * without an answer (the progress card can open it again). {@link JDialog#dispose} from outside counts as that too.
     */
    static JDialog ask(JFrame owner, String pack, List<PackDownloads.Item> missing, int count, boolean without,
                       Consumer<ModrinthPacks.Answer> answered) {
        JDialog dialog = new JDialog(owner, "Missing files", true);
        dialog.setDefaultCloseOperation(JDialog.DISPOSE_ON_CLOSE);
        dialog.setUndecorated(true);
        JPanel root = CreateInstanceDialog.glassRoot(dialog, 28);
        MockupChrome.dimOwner(dialog);
        ModrinthPacks.Answer[] answer = {null};
        dialog.addWindowListener(new java.awt.event.WindowAdapter() {
            private boolean told;
            @Override public void windowClosed(java.awt.event.WindowEvent event) {
                if (told) return;
                told = true;
                answered.accept(answer[0]);
            }
        });
        dialog.getRootPane().registerKeyboardAction(event -> dialog.dispose(), KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0),
                JComponent.WHEN_IN_FOCUSED_WINDOW);
        root.add(question(pack, missing, count, without, dialog::dispose, picked -> {
            answer[0] = picked;
            dialog.dispose();
        }));
        dialog.setSize(640, Math.min(620, 300 + 53 * Math.min(missing.size(), 6)));
        dialog.setLocationRelativeTo(owner);
        return dialog;
    }

    static JPanel question(String pack, List<PackDownloads.Item> missing, int count, boolean without, Runnable close,
                           Consumer<ModrinthPacks.Answer> picked) {
        JPanel page = new JPanel(new BorderLayout(0, 14));
        page.setOpaque(false);
        page.setBorder(BorderFactory.createEmptyBorder(22, 24, 22, 24));
        JPanel title = new JPanel(new BorderLayout(14, 0));
        title.setOpaque(false);
        title.add(new DeckText(pack == null || pack.isBlank() ? "Modpack" : pack, Deck.sans(500, 21, -.02f), Color.WHITE));
        title.add(CreateInstanceDialog.closeButton(close, "Close and decide later"), BorderLayout.EAST);
        JPanel top = new JPanel(new BorderLayout(0, 16));
        top.setOpaque(false);
        top.add(title, BorderLayout.NORTH);
        top.add(missingHead(missing, count, without));
        page.add(top, BorderLayout.NORTH);
        DeckScroll.Body body = new DeckScroll.Body(new BorderLayout());
        body.setBorder(BorderFactory.createEmptyBorder(2, 4, 8, 6));
        body.add(missingList(missing), BorderLayout.NORTH);
        page.add(DeckScroll.of(body));
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 0));
        buttons.setOpaque(false);
        boolean retry = missing.stream().anyMatch(PackDownloads.Item::canRetry);
        buttons.add(new DeckButton("Cancel", Deck.Look.NORMAL, () -> picked.accept(ModrinthPacks.Answer.CANCEL)).height(38));
        if (without) buttons.add(new DeckButton(goOn(missing), retry ? Deck.Look.NORMAL : Deck.Look.PRIMARY,
                () -> picked.accept(ModrinthPacks.Answer.WITHOUT)).height(38));
        if (retry) buttons.add(new DeckButton("Try again", Deck.Look.PRIMARY, () -> picked.accept(ModrinthPacks.Answer.TRY_AGAIN)).icon("refresh").height(38));
        page.add(buttons, BorderLayout.SOUTH);
        return page;
    }

    static String goOn(List<PackDownloads.Item> missing) { return missing.size() == 1 ? "Continue without it" : "Continue without them"; }
}
