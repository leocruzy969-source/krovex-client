package com.krovex.launcher.ui.screens;

import com.krovex.launcher.model.Installation;
import com.krovex.launcher.model.InstallationStore;
import com.krovex.launcher.modpack.ModpackImportService;
import com.krovex.launcher.modpack.ModpackPreview;
import com.krovex.launcher.ui.Glass;
import com.krovex.launcher.ui.LauncherStyle;
import com.krovex.launcher.ui.MockupChrome;
import java.awt.*;
import java.awt.geom.RoundRectangle2D;
import java.nio.file.Path;
import java.util.function.Consumer;
import javax.swing.*;

final class ImportModpackPanel extends JPanel {
    private final ModpackImportService service = new ModpackImportService();
    private final JTextArea status = CreateInstanceDialog.wrapText("Reading modpack…", 13, true, Glass.c(Glass.SUB));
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
        confirm = LauncherStyle.button("Import modpack", true, () -> {
            confirmEnabled(false);
            busy.accept(true);
            status.setText("Importing…");
            new SwingWorker<Installation, Integer>() {
                protected Installation doInBackground() throws Exception {
                    Installation made = service.importAsNewInstance(archive, preview, store,
                            (done, total) -> publish(done, total));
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
        confirm.setIcon(MockupChrome.icon("download", 18));
        confirm.setIconTextGap(10);
        confirm.setBorder(BorderFactory.createEmptyBorder(13, 22, 13, 22));
        confirm.setEnabled(false);
        cancel = LauncherStyle.button("Cancel", false, back);
        cancel.setBorder(BorderFactory.createEmptyBorder(13, 20, 13, 20));
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 0));
        buttons.setOpaque(false);
        buttons.add(cancel);
        buttons.add(confirm);
        JPanel footer = new JPanel(new BorderLayout(16, 0)) {
            @Override protected void paintComponent(Graphics graphics) {
                graphics.setColor(Glass.c(0x26FFFFFF));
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
        JPanel card = LauncherStyle.card(new BorderLayout(14, 0), 18);
        card.setAlignmentX(LEFT_ALIGNMENT);
        JLabel icon = new JLabel(MockupChrome.icon("box", 26));
        card.add(icon, BorderLayout.WEST);
        card.add(text("Reading the modpack…", 15, true));
        card.setMaximumSize(new Dimension(Integer.MAX_VALUE, card.getPreferredSize().height));
        return card;
    }

    /** Shown when the archive could not be read (the reason is in the status line below). */
    private static JPanel errorCard() {
        JPanel card = LauncherStyle.panel(new BorderLayout(0, 4), 18, 20);
        card.setAlignmentX(LEFT_ALIGNMENT);
        JLabel title = text("This modpack could not be read", 15, true);
        title.setForeground(Glass.c(Glass.DANGER));
        card.add(title, BorderLayout.NORTH);
        card.add(CreateInstanceDialog.wrapText("Check that it is a .mrpack or .krovexpack file, then go back and try again.",
                13, false, Glass.c(Glass.SUB)));
        return card;
    }

    private void render(JPanel details, Path archive) {
        JPanel hero = LauncherStyle.card(new BorderLayout(18, 0), 16);
        JLabel icon = new JLabel(ContentIcons.local(archive, hero)) {
            @Override public Icon getIcon() { return ContentIcons.local(archive, this); }
            @Override protected void paintComponent(Graphics graphics) {
                Graphics2D g = Glass.aa(graphics);
                int w = getWidth(), h = getHeight();
                g.setColor(Glass.c(0xB81A0B3D));
                g.fill(new RoundRectangle2D.Float(0, 0, w, h, 32, 32));
                g.setColor(Glass.c(0x40FFFFFF));
                g.draw(new RoundRectangle2D.Float(.5f, .5f, w - 1, h - 1, 31, 31));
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
        name.setFont(Glass.head(false, 22));
        name.setToolTipText(preview.suggestedInstanceName());
        boolean modrinth = archive.getFileName().toString().toLowerCase(java.util.Locale.ROOT).endsWith(".mrpack");
        JLabel source = text(modrinth ? "Modrinth  ·  .mrpack" : "Krovex  ·  .krovexpack", 13, false);
        String loader = preview.loaderName();
        if (loader != null && !loader.isBlank()) {
            loader = loader.substring(0, 1) + loader.substring(1).toLowerCase(java.util.Locale.ROOT);
        }
        JPanel chips = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        chips.setOpaque(false);
        chips.add(LauncherStyle.chip("Minecraft " + java.util.Objects.toString(preview.minecraftVersion(), "version unknown")));
        chips.add(LauncherStyle.chip(java.util.Objects.toString(loader, "Loader unknown")));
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
        append(details, text("Contents", 16, true), 10);
        for (String summary : preview.contentsSummary()) {
            JPanel row = LauncherStyle.card(new BorderLayout(14, 0), 14);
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
                number.setFont(Glass.head(false, 20));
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
                    g.setColor(Glass.c(0x8C0A031C));
                    g.fill(new RoundRectangle2D.Float(0, 0, w, h, 28, 28));
                    g.setColor(Glass.c(0x33FFFFFF));
                    g.draw(new RoundRectangle2D.Float(.5f, .5f, w - 1, h - 1, 27, 27));
                    g.setColor(Glass.c(Glass.DANGER));
                    g.fill(new RoundRectangle2D.Float(10, 12, 3, Math.max(4, h - 24), 3, 3));
                    g.dispose();
                }
            };
            box.setOpaque(false);
            box.setBorder(BorderFactory.createEmptyBorder(11, 24, 11, 14));
            box.add(CreateInstanceDialog.wrapText(warning, 13, false, Glass.c(Glass.TEXT)));
            box.setAlignmentX(LEFT_ALIGNMENT);
            details.add(box);
            details.add(Box.createVerticalStrut(6));
        }
        details.revalidate();
        details.repaint();
    }

    private static JComponent iconTile(String type) {
        JLabel tile = new JLabel(MockupChrome.icon(type, 22)) {
            @Override protected void paintComponent(Graphics graphics) {
                Graphics2D g = Glass.aa(graphics);
                g.setColor(Glass.c(0xB31A0B3D));
                g.fill(new RoundRectangle2D.Float(0, 0, getWidth(), getHeight(), 24, 24));
                g.setColor(Glass.c(0x40FFFFFF));
                g.draw(new RoundRectangle2D.Float(.5f, .5f, getWidth() - 1, getHeight() - 1, 23, 23));
                g.dispose();
                super.paintComponent(graphics);
            }
        };
        tile.setHorizontalAlignment(SwingConstants.CENTER);
        tile.setPreferredSize(new Dimension(42, 42));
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
        label.setFont(Glass.body(bold, size));
        label.setForeground(bold ? LauncherStyle.INK : Glass.c(Glass.SUB));
        return label;
    }

    private static String message(String prefix, Exception error) {
        Throwable cause = error.getCause() == null ? error : error.getCause();
        return prefix + " — " + cause.getMessage();
    }
}
