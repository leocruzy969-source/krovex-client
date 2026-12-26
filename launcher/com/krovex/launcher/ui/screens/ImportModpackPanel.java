package com.krovex.launcher.ui.screens;

import com.krovex.launcher.model.Installation;
import com.krovex.launcher.model.InstallationStore;
import com.krovex.launcher.modpack.ModpackImportService;
import com.krovex.launcher.modpack.ModpackPreview;
import com.krovex.launcher.modpack.PackDownloads;
import com.krovex.launcher.modpack.PackFiles;
import com.krovex.launcher.modpack.PackImport;
import com.krovex.launcher.ui.Glass;
import com.krovex.launcher.ui.LauncherStyle;
import com.krovex.launcher.ui.MockupChrome;
import com.krovex.launcher.ui.deck.Deck;
import com.krovex.launcher.ui.deck.DeckButton;
import com.krovex.launcher.ui.deck.DeckCard;
import com.krovex.launcher.ui.deck.DeckChip;
import com.krovex.launcher.ui.deck.DeckIcons;
import java.awt.*;
import java.awt.geom.RoundRectangle2D;
import java.nio.file.Path;
import java.util.function.Consumer;
import javax.swing.*;

/**
 * The import step of the Create instance window: what is in the file, then the progress, then (when files could not be
 * downloaded) which ones and what to do. Cancel works at every moment and leaves nothing behind; the instance is only made at
 * the end. Closing the window counts as Cancel.
 */
final class ImportModpackPanel extends JPanel {
    private final ModpackImportService service = new ModpackImportService();
    private final JTextArea status = CreateInstanceDialog.wrapText("Reading modpack\u2026", 13, false, Deck.text2());
    private final Path archive;
    private final InstallationStore store;
    private final Consumer<Installation> imported;
    private final Consumer<Boolean> busy;
    private final JPanel details = CreateInstanceDialog.widthTrackingPanel();
    private final DeckButton confirm, cancel, without;
    private ModpackPreview preview;
    /** The import that runs or waits for an answer; null before it and after it. */
    private PackImport job;
    private boolean working;
    private ImportParts.ProgressCard progress;

    ImportModpackPanel(Path archive, InstallationStore store, Runnable back, Consumer<Installation> imported,
                       Consumer<Boolean> busy) {
        super(new BorderLayout(0, 12));
        this.archive = archive;
        this.store = store;
        this.imported = imported;
        this.busy = busy;
        setOpaque(false);
        setBorder(BorderFactory.createEmptyBorder(0, 24, 22, 24));
        details.setBorder(BorderFactory.createEmptyBorder(4, 0, 4, 4));
        details.add(loadingCard());
        JScrollPane scroll = new JScrollPane(details);
        scroll.setBorder(null);
        scroll.setOpaque(false);
        scroll.getViewport().setOpaque(false);
        scroll.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.getVerticalScrollBar().setUnitIncrement(16);
        add(scroll);
        confirm = new DeckButton("Import modpack", Deck.Look.PRIMARY, this::go).icon("download").height(40);
        confirm.setEnabled(false);
        without = new DeckButton("Continue without them", Deck.Look.NORMAL, this::goWithout).height(40);
        without.setVisible(false);
        cancel = new DeckButton("Cancel", Deck.Look.NORMAL, () -> { if (job == null) back.run(); else stop(); }).height(40);
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 0));
        buttons.setOpaque(false);
        buttons.add(cancel);
        buttons.add(without);
        buttons.add(confirm);
        JPanel footer = new JPanel(new BorderLayout(16, 0)) {
            @Override protected void paintComponent(Graphics graphics) {
                graphics.setColor(Deck.line());
                graphics.fillRect(0, 0, getWidth(), 1);
            }
        };
        footer.setOpaque(false);
        footer.setBorder(BorderFactory.createEmptyBorder(16, 0, 0, 0));
        JPanel statusHolder = new JPanel(new GridBagLayout());
        statusHolder.setOpaque(false);
        GridBagConstraints fill = new GridBagConstraints();
        fill.weightx = 1;
        fill.fill = GridBagConstraints.HORIZONTAL;
        statusHolder.add(status, fill);
        footer.add(statusHolder);
        footer.add(buttons, BorderLayout.EAST);
        add(footer, BorderLayout.SOUTH);
        new SwingWorker<ModpackPreview, Void>() {
            protected ModpackPreview doInBackground() throws Exception { return service.preview(archive); }
            protected void done() {
                try {
                    preview = get();
                    showPreview(" ");
                } catch (Exception error) {
                    details.removeAll();
                    details.add(errorCard());
                    details.revalidate();
                    details.repaint();
                    status.setText(message("Could not read modpack", error));
                }
            }
        }.execute();
    }

    // ------------------------------------------------------------------ the import

    /** The file's contents with the Import button; {@code says} goes to the line at the bottom. */
    private void showPreview(String says) {
        details.removeAll();
        render(details, archive);
        status.setText(says);
        buttons("Import modpack", "download", false);
    }

    private void buttons(String main, String icon, boolean goOn) {
        confirm.setText(main);
        confirm.icon(icon);
        confirm.getAccessibleContext().setAccessibleName(main);
        confirm.look(Deck.Look.PRIMARY);
        confirm.setVisible(true);
        confirm.setEnabled(true);
        without.setVisible(goOn);
        cancel.setEnabled(true);
    }

    /** Import modpack, and later Try again: the first time everything, then only what is missing. */
    private void go() {
        if (working || preview == null) return;
        if (job == null) job = service.open(archive, preview, store);
        PackImport mine = job;
        work(() -> mine.run(new PackDownloads.Watch() {
            @Override public void at(int number, int count, String name, long bytes, long total) {
                SwingUtilities.invokeLater(() -> {
                    if (job == mine && working && !mine.cancelled()) progress.downloading(number, count, name, bytes, total);
                });
            }
            @Override public boolean cancelled() { return false; }
        }).isEmpty() ? make(mine) : null);
    }

    private void goWithout() {
        PackImport mine = job;
        if (working || mine == null) return;
        work(() -> make(mine));
    }

    private Installation make(PackImport mine) throws Exception {
        SwingUtilities.invokeLater(() -> { if (job == mine && !mine.cancelled()) progress.step("Putting the files in place", 1); });
        Installation made = mine.finish();
        // a pack shared from Krovex: drop its Krovex jar (the launcher adds its own), keep the settings
        try {
            KrovexPackImport.afterImport(archive, made, store);
            if (LoaderFix.raise(made) != null) store.save();
        } catch (Exception | Error error) {
            PackFiles.remove(store, made);
            throw error;
        }
        try {                                           // what the pack brought, for the Content tab's "Modpack content"
            ModpackRecord.write(made, preview.suggestedInstanceName());
        } catch (java.io.IOException | RuntimeException ignored) {
            // the instance works the same; its content just shows as one list
        }
        if (!mine.keep(made)) throw new InterruptedException("Cancelled.");
        return made;
    }

    private interface Work { Installation run() throws Exception; }

    /** Runs one part of the import next to the window. Its result null = files are missing, the player decides. */
    private void work(Work part) {
        PackImport mine = job;
        working = true;
        busy.accept(true);
        progress = new ImportParts.ProgressCard();
        progress.step(mine.count() == 0 ? "Unpacking the modpack" : "Starting", 0);
        details.removeAll();
        append(details, hero(archive), 18);
        append(details, progress, 8);
        details.revalidate();
        details.repaint();
        status.setText(" ");
        confirm.setVisible(false);
        without.setVisible(false);
        cancel.setEnabled(true);
        new SwingWorker<Installation, Void>() {
            private java.util.List<PackDownloads.Item> missing = java.util.List.of();
            protected Installation doInBackground() throws Exception {
                try {
                    Installation made = part.run();
                    if (made == null) missing = mine.missing();
                    return made;
                } catch (Exception | Error error) {
                    mine.discard();
                    throw error;
                }
            }
            protected void done() {
                working = false;
                busy.accept(false);
                Installation made;
                try {
                    made = get();
                } catch (Exception error) {
                    job = null;
                    showPreview(mine.cancelled() ? "Import cancelled. Nothing was kept." : message("Import failed", error));
                    return;
                }
                if (made != null) {
                    job = null;
                    imported.accept(made);
                } else if (mine.cancelled()) {                 // in the very last moment
                    stop();
                } else {
                    showMissing(missing, mine.count());
                }
            }
        }.execute();
    }

    private void showMissing(java.util.List<PackDownloads.Item> missing, int count) {
        details.removeAll();
        append(details, ImportParts.missingHead(missing, count, true), 16);
        append(details, ImportParts.missingList(missing), 8);
        details.revalidate();
        details.repaint();
        status.setText(" ");
        boolean retry = missing.stream().anyMatch(PackDownloads.Item::canRetry);
        buttons("Try again", "refresh", true);
        without.setText(ImportParts.goOn(missing));
        without.look(retry ? Deck.Look.NORMAL : Deck.Look.PRIMARY);
        confirm.setVisible(retry);
    }

    /** Cancel, while it runs or while it waits for an answer. */
    private void stop() {
        PackImport mine = job;
        if (mine == null || !mine.cancel()) return;
        cancel.setEnabled(false);
        confirm.setVisible(false);
        without.setVisible(false);
        status.setText("Cancelling\u2026");
        if (working) return;                                   // it notices by itself and tidies up
        working = true;
        busy.accept(true);
        new SwingWorker<Void, Void>() {
            protected Void doInBackground() { mine.discard(); return null; }
            protected void done() {
                working = false;
                busy.accept(false);
                job = null;
                showPreview("Import cancelled. Nothing was kept.");
            }
        }.execute();
    }

    /** The window was closed: an import that is not finished ends. */
    @Override public void removeNotify() {
        super.removeNotify();
        if (job != null) stop();
    }

    // ------------------------------------------------------------------ the page

    /** Shown while the archive is being read. */
    private static JPanel loadingCard() {
        JPanel card = new DeckCard(new BorderLayout(14, 0)).pad(18);
        card.setAlignmentX(LEFT_ALIGNMENT);
        card.add(iconTile("box"), BorderLayout.WEST);
        card.add(text("Reading the modpack\u2026", 15, true));
        card.setMaximumSize(new Dimension(Integer.MAX_VALUE, card.getPreferredSize().height));
        return card;
    }

    /** Shown when the archive could not be read (the reason is in the status line below). */
    private static JPanel errorCard() {
        JPanel card = new DeckCard(new BorderLayout(0, 4)).pad(18);
        card.setAlignmentX(LEFT_ALIGNMENT);
        JLabel title = text("This modpack could not be read", 15, true);
        title.setForeground(Deck.danger());
        card.add(title, BorderLayout.NORTH);
        card.add(CreateInstanceDialog.wrapText("Check that it is a .mrpack or .krovexpack file, then go back and try again.",
                13, false, Deck.text2()));
        return card;
    }

    private JPanel hero(Path archive) {
        JPanel hero = new DeckCard(new BorderLayout(18, 0)).pad(16);
        JLabel icon = new JLabel(ContentIcons.local(archive, hero)) {
            @Override public Icon getIcon() { return ContentIcons.local(archive, this); }
            @Override protected void paintComponent(Graphics graphics) {
                Graphics2D g = Glass.aa(graphics);
                int w = getWidth(), h = getHeight();
                g.setColor(Deck.c(Deck.CHIP));
                g.fill(Deck.round(0, 0, w, h, 16));
                g.setColor(Deck.line2());
                g.draw(Deck.round(.5f, .5f, w - 1, h - 1, 15.5f));
                g.dispose();
                super.paintComponent(graphics);
            }
        };
        icon.setHorizontalAlignment(SwingConstants.CENTER);
        icon.setOpaque(false);
        icon.setPreferredSize(new Dimension(96, 96));
        JPanel iconHolder = new JPanel(new GridBagLayout());
        iconHolder.setOpaque(false);
        iconHolder.add(icon);
        hero.add(iconHolder, BorderLayout.WEST);
        JPanel metadata = new JPanel();
        metadata.setOpaque(false);
        metadata.setLayout(new BoxLayout(metadata, BoxLayout.Y_AXIS));
        JLabel name = text(preview.suggestedInstanceName(), 22, false);
        name.setFont(Deck.sans(500, 22, -.02f));
        name.setForeground(java.awt.Color.WHITE);
        name.setToolTipText(preview.suggestedInstanceName());
        boolean modrinth = archive.getFileName().toString().toLowerCase(java.util.Locale.ROOT).endsWith(".mrpack");
        JLabel source = text(modrinth ? "Modrinth  \u00b7  .mrpack" : "Krovex  \u00b7  .krovexpack", 13, false);
        source.setFont(Deck.mono(400, 11.5f, 0));
        String loader = preview.loaderName();
        if (loader != null && !loader.isBlank()) {
            loader = loader.substring(0, 1) + loader.substring(1).toLowerCase(java.util.Locale.ROOT);
        }
        JPanel chips = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        chips.setOpaque(false);
        chips.add(new DeckChip("Minecraft " + java.util.Objects.toString(preview.minecraftVersion(), "version unknown")));
        chips.add(new DeckChip(java.util.Objects.toString(loader, "Loader unknown")));
        for (JComponent part : new JComponent[] {name, source, chips}) part.setAlignmentX(LEFT_ALIGNMENT);
        metadata.add(name);
        metadata.add(Box.createVerticalStrut(4));
        metadata.add(source);
        metadata.add(Box.createVerticalStrut(12));
        metadata.add(chips);
        JPanel centred = new JPanel(new GridBagLayout());
        centred.setOpaque(false);
        GridBagConstraints fill = new GridBagConstraints();
        fill.weightx = 1;
        fill.fill = GridBagConstraints.HORIZONTAL;
        centred.add(metadata, fill);
        hero.add(centred);
        return hero;
    }

    private void render(JPanel details, Path archive) {
        append(details, hero(archive), 18);
        JLabel contents = text("CONTENTS", 11, false);
        contents.setFont(Deck.eyebrow());
        contents.setForeground(Deck.muted());
        append(details, contents, 10);
        for (String summary : preview.contentsSummary()) {
            JPanel row = new DeckCard(new BorderLayout(14, 0)).pad(14);
            var count = java.util.regex.Pattern.compile("^(\\d+)\\s+(.*)$").matcher(summary);
            if (count.matches()) {
                String description = count.group(2);
                boolean download = description.contains("download");
                String title = description.startsWith("disabled") ? "Disabled files" : download ? "Files to download"
                        : description.contains("override") ? "Bundled overrides" : "Bundled files";
                JPanel labels = new JPanel(new GridLayout(2, 1, 0, 2));
                labels.setOpaque(false);
                labels.add(text(title, 15, true));
                JLabel detail = text(description, 13, false);
                detail.setToolTipText(description);
                labels.add(detail);
                row.add(iconTile(download ? "download" : "box"), BorderLayout.WEST);
                row.add(labels);
                JLabel number = text(java.text.NumberFormat.getIntegerInstance().format(Long.parseLong(count.group(1))), 20, false);
                number.setFont(Deck.mono(500, 16, 0));
                number.setForeground(java.awt.Color.WHITE);
                row.add(number, BorderLayout.EAST);
            } else {
                JLabel line = text(summary, 14, true);
                line.setToolTipText(summary);
                row.add(line);
            }
            append(details, row, 8);
        }
        for (String warning : preview.warnings()) {
            JPanel box = new JPanel(new BorderLayout(10, 0)) {
                @Override protected void paintComponent(Graphics graphics) {
                    Graphics2D g = Glass.aa(graphics);
                    int w = getWidth(), h = getHeight();
                    g.setColor(Deck.c(0x6B090812));
                    g.fill(Deck.round(0, 0, w, h, 12));
                    g.setColor(Deck.line2());
                    g.draw(Deck.round(.5f, .5f, w - 1, h - 1, 11.5f));
                    g.setColor(Deck.warn());
                    g.fill(new RoundRectangle2D.Float(10, 12, 3, Math.max(4, h - 24), 3, 3));
                    g.dispose();
                }
            };
            box.setOpaque(false);
            box.setBorder(BorderFactory.createEmptyBorder(11, 24, 11, 14));
            box.add(CreateInstanceDialog.wrapText(warning, 13, false, Deck.text()));
            box.setAlignmentX(LEFT_ALIGNMENT);
            details.add(box);
            details.add(Box.createVerticalStrut(6));
        }
        details.revalidate();
        details.repaint();
    }

    private static JComponent iconTile(String type) { return ImportParts.tile(type, false); }

    private static void append(JPanel container, JComponent row, int gap) {
        row.setAlignmentX(LEFT_ALIGNMENT);
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, row.getPreferredSize().height));
        container.add(row);
        container.add(Box.createVerticalStrut(gap));
    }

    private static JLabel text(String value, int size, boolean bold) {
        JLabel label = new JLabel(value);
        label.putClientProperty("html.disable", true);
        label.setFont(Deck.sans(bold ? 500 : 400, size));
        label.setForeground(bold ? java.awt.Color.WHITE : Deck.text2());
        return label;
    }

    private static String message(String prefix, Exception error) {
        Throwable cause = error.getCause() == null ? error : error.getCause();
        return prefix + ": " + (cause.getMessage() == null ? "something went wrong." : cause.getMessage());
    }
}
