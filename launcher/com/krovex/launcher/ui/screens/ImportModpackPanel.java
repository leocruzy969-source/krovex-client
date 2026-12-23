package com.krovex.launcher.ui.screens;

import com.krovex.launcher.model.Installation;
import com.krovex.launcher.model.InstallationStore;
import com.krovex.launcher.modpack.ModpackImportService;
import com.krovex.launcher.modpack.ModpackPreview;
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

final class ImportModpackPanel extends JPanel {
    private final ModpackImportService service = new ModpackImportService();
    private final JTextArea status = CreateInstanceDialog.wrapText("Reading modpack\u2026", 13, false, Deck.text2());
    private final JButton confirm;
    private final JButton cancel;
    private ModpackPreview preview;

    ImportModpackPanel(Path archive, InstallationStore store, Runnable back, Consumer<Installation> imported,
                       Consumer<Boolean> busy) {
        super(new BorderLayout(0, 12));
        setOpaque(false);
        setBorder(BorderFactory.createEmptyBorder(0, 24, 22, 24));
        JPanel details = CreateInstanceDialog.widthTrackingPanel();
        details.setBorder(BorderFactory.createEmptyBorder(4, 0, 4, 4));
        details.add(loadingCard());
        JScrollPane scroll = new JScrollPane(details);
        scroll.setBorder(null);
        scroll.setOpaque(false);
        scroll.getViewport().setOpaque(false);
        scroll.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.getVerticalScrollBar().setUnitIncrement(16);
        add(scroll);
        confirm = new DeckButton("Import modpack", Deck.Look.PRIMARY, () -> {
            confirmEnabled(false);
            busy.accept(true);
            status.setText("Importing\u2026");
            new SwingWorker<Installation, Integer>() {
                protected Installation doInBackground() throws Exception {
                    Installation made = service.importAsNewInstance(archive, preview, store,
                            (done, total) -> publish(done, total));
                    // a pack shared from Krovex: drop its Krovex jar (the launcher adds its own), keep the settings
                    KrovexPackImport.afterImport(archive, made, store);
                    if (LoaderFix.raise(made) != null) store.save();
                    try {                                   // what the pack brought, for the Content tab's "Modpack content"
                        ModpackRecord.write(made, preview.suggestedInstanceName());
                    } catch (java.io.IOException | RuntimeException ignored) {
                        // the instance works the same; its content just shows as one list
                    }
                    return made;
                }
                protected void process(java.util.List<Integer> progress) {
                    int end = progress.size();
                    status.setText("Downloading files " + progress.get(end - 2) + " / " + progress.get(end - 1));
                }
                protected void done() {
                    busy.accept(false);
                    try { imported.accept(get()); }
                    catch (Exception error) {
                        status.setText(message("Import failed", error));
                        confirmEnabled(true);
                    }
                }
            }.execute();
        });
        ((DeckButton) confirm).icon("download").height(40);
        confirm.setEnabled(false);
        cancel = new DeckButton("Cancel", Deck.Look.NORMAL, back).height(40);
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 0));
        buttons.setOpaque(false);
        buttons.add(cancel);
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
                    details.removeAll();
                    render(details, archive);
                    status.setText(" ");
                    confirm.setEnabled(true);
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

    private void confirmEnabled(boolean enabled) {
        confirm.setEnabled(enabled);
        cancel.setEnabled(enabled);
    }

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

    private void render(JPanel details, Path archive) {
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
        append(details, hero, 18);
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

    private static JComponent iconTile(String type) {
        JComponent tile = new JComponent() {
            @Override protected void paintComponent(Graphics graphics) {
                Graphics2D g = Deck.aa(graphics);
                Deck.tile(g, 0, 0, 38, 10, 0, 0);
                DeckIcons.paint(g, type, 10, 10, 18, java.awt.Color.WHITE, 1.8f);
                g.dispose();
            }
        };
        tile.setPreferredSize(new Dimension(38, 38));
        JPanel holder = new JPanel(new GridBagLayout());
        holder.setOpaque(false);
        holder.add(tile);
        return holder;
    }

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
        return prefix + " \u2014 " + cause.getMessage();
    }
}
