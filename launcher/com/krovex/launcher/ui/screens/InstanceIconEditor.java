package com.krovex.launcher.ui.screens;

import com.krovex.launcher.model.Installation;
import com.krovex.launcher.ui.InstanceIcons;
import com.krovex.launcher.ui.deck.*;

import javax.swing.*;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;

/**
 * The body of the "Instance icon" popup (InstancePage shows it in its centred deck popup): a big preview, tabs Icons /
 * Letter / Picture, and the colour choice (swatches + a hue bar) for icons and letter tiles. {@link #save()} writes the
 * choice into the instance folder through {@link InstanceIcons}; nothing is written before that.
 */
final class InstanceIconEditor extends JPanel {
    private final Installation instance;
    private final Runnable onChange;
    private String mode;                 // "icons", "letter", "picture"
    private String iconName;
    private int colour;
    private BufferedImage picture;       // the picture shown / to be saved
    private boolean pictureIsNew;        // picked in this popup (else it is the one already stored)
    private boolean changed;
    private final DeckField letters;
    private final DeckText status;
    private final JPanel cards = new JPanel(new CardLayout());
    private final JPanel colourSection;
    private final PillGroup tabs;
    private final JComponent preview;

    InstanceIconEditor(Installation instance, Runnable onChange) {
        this.instance = instance;
        this.onChange = onChange == null ? () -> { } : onChange;
        setOpaque(false);
        setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
        setAlignmentX(LEFT_ALIGNMENT);

        InstanceIcons.Spec current = InstanceIcons.read(instance.gameDirectory());
        mode = current == null ? "icons" : switch (current.type()) {
            case "letter" -> "letter";
            case "picture" -> "picture";
            default -> "icons";
        };
        iconName = current != null && "icon".equals(current.type()) ? current.value() : null;
        colour = current == null ? 0 : current.colour();
        picture = current != null && "picture".equals(current.type()) ? InstanceIcons.picture(instance.gameDirectory()) : null;

        preview = new JComponent() {
            @Override public Dimension getPreferredSize() { return new Dimension(76, 76); }
            @Override public Dimension getMaximumSize() { return getPreferredSize(); }
            @Override protected void paintComponent(Graphics graphics) {
                Graphics2D g = Deck.aa(graphics);
                InstanceIcons.Spec spec = spec();
                if (spec == null) DeckTile.paint(g, 4, 4, 68, 17, instance.logoId());
                else InstanceIcons.paint(g, spec, picture, 4, 4, 68, 17);
                g.dispose();
            }
        };
        JPanel top = clear(new JPanel(new BorderLayout(16, 0)));
        JPanel previewHolder = clear(new JPanel(new GridBagLayout()));
        previewHolder.add(preview);
        top.add(previewHolder, BorderLayout.WEST);
        JPanel topWords = clear(new JPanel());
        topWords.setLayout(new BoxLayout(topWords, BoxLayout.Y_AXIS));
        topWords.add(left(DeckText.wrap("Pick a built-in icon, a letter tile or your own picture. It shows everywhere this "
                + "instance does and is kept in the instance folder.", Deck.sans(400, 13), Deck.text2(), 0).lineGap(1.4f)));
        topWords.add(Box.createVerticalStrut(10));
        tabs = new PillGroup(34, key -> { mode = key; showMode(); touch(); });
        tabs.add("icons", "Icons", "grid", null);
        tabs.add("letter", "Letter", "type", null);
        tabs.add("picture", "Picture", "folder", null);
        JPanel tabsRow = clear(new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0)));
        tabsRow.add(tabs);
        topWords.add(left(tabsRow));
        top.add(topWords, BorderLayout.CENTER);
        top.setAlignmentX(LEFT_ALIGNMENT);
        add(top);
        add(Box.createVerticalStrut(16));

        // --- icons
        JPanel grid = clear(new JPanel(new GridLayout(0, 10, 5, 5)));
        for (String name : InstanceIcons.BUILTIN) grid.add(new IconCell(name));
        JPanel gridHolder = clear(new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0)));
        gridHolder.add(grid);
        cards.setOpaque(false);
        cards.add(gridHolder, "icons");

        // --- letter
        letters = new DeckField("1 or 2 letters", false).height(38).width(180);
        String start = current != null && "letter".equals(current.type()) ? current.value() : initials(instance.name());
        letters.setText(start);
        letters.onChange(() -> {
            String clean = InstanceIcons.cleanLetters(letters.getText());
            if (!clean.equals(letters.getText()) && letters.getText().strip().codePointCount(0, letters.getText().strip().length()) > 2) {
                SwingUtilities.invokeLater(() -> { if (!letters.getText().equals(clean)) letters.setText(clean); });
            }
            touch();
        });
        JPanel letterRow = clear(new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0)));
        letterRow.add(letters);
        JPanel letterPane = clear(new JPanel());
        letterPane.setLayout(new BoxLayout(letterPane, BoxLayout.Y_AXIS));
        letterPane.add(left(new DeckText("Letters on the tile", Deck.sans(400, 12.5f), Deck.text2())));
        letterPane.add(Box.createVerticalStrut(6));
        letterPane.add(left(letterRow));
        cards.add(letterPane, "letter");

        // --- picture
        JPanel picturePane = clear(new JPanel());
        picturePane.setLayout(new BoxLayout(picturePane, BoxLayout.Y_AXIS));
        DeckButton choose = new DeckButton("Choose a picture", Deck.Look.NORMAL, this::choosePicture).icon("folder").height(38).fontSize(13.5f);
        JPanel chooseRow = clear(new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0)));
        chooseRow.add(choose);
        picturePane.add(left(chooseRow));
        picturePane.add(Box.createVerticalStrut(8));
        picturePane.add(left(DeckText.wrap("PNG or JPG, up to 5 MB. The middle square of the picture is used.",
                Deck.sans(400, 12.5f), Deck.muted(), 0)));
        cards.add(picturePane, "picture");
        cards.setAlignmentX(LEFT_ALIGNMENT);
        add(cards);

        // --- colours (icons + letter)
        colourSection = clear(new JPanel());
        colourSection.setLayout(new BoxLayout(colourSection, BoxLayout.Y_AXIS));
        colourSection.add(Box.createVerticalStrut(14));
        colourSection.add(left(new DeckText("Tile colour", Deck.sans(400, 12.5f), Deck.text2())));
        colourSection.add(Box.createVerticalStrut(6));
        JPanel swatches = clear(new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0)));
        swatches.setBorder(BorderFactory.createEmptyBorder(0, -6, 0, 0));
        for (int c : InstanceIcons.COLOURS) swatches.add(new Swatch(c));
        colourSection.add(left(swatches));
        colourSection.add(Box.createVerticalStrut(8));
        JPanel hueRow = clear(new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0)));
        hueRow.add(new HueBar());
        colourSection.add(left(hueRow));
        add(colourSection);

        add(Box.createVerticalStrut(8));
        status = new DeckText(" ", Deck.sans(400, 12.5f), Deck.muted());
        add(left(status));

        tabs.select(mode);
        showMode();
    }

    /** True when something was picked in this popup. */
    boolean changed() { return changed; }

    /** The tile as it would be saved now, or null when nothing is picked yet (preview = default tile). */
    private InstanceIcons.Spec spec() {
        return switch (mode) {
            case "letter" -> {
                String t = InstanceIcons.cleanLetters(letters == null ? "" : letters.getText());
                yield t.isEmpty() ? null : InstanceIcons.Spec.letter(t, colour);
            }
            case "picture" -> picture == null ? null : InstanceIcons.Spec.picture();
            default -> iconName == null ? null : InstanceIcons.Spec.icon(iconName, colour);
        };
    }

    /** Writes the choice into the instance folder. Returns an error message, or null when it worked. */
    String save() {
        Path dir = instance.gameDirectory();
        try {
            InstanceIcons.Spec spec = spec();
            if (spec == null) return "Pick an icon, type a letter or choose a picture first.";
            if ("picture".equals(spec.type())) {
                if (pictureIsNew) InstanceIcons.savePicture(dir, picture);
            } else {
                InstanceIcons.save(dir, spec);
            }
            return null;
        } catch (IOException | RuntimeException error) {
            return "Could not save the icon: " + error.getMessage();
        }
    }

    void showError(String message) { status.setColour(Deck.c(0xFFFDA4AF)); status.setText(message); }

    private void touch() {
        changed = true;
        preview.repaint();
        repaint();
        onChange.run();
    }

    private void showMode() {
        ((CardLayout) cards.getLayout()).show(cards, mode);
        colourSection.setVisible(!"picture".equals(mode));
        revalidate();
        repaint();
        Window w = SwingUtilities.getWindowAncestor(this);
        if (w != null) w.validate();
    }

    private void choosePicture() {
        Window window = SwingUtilities.getWindowAncestor(this);
        status.setColour(Deck.muted());
        status.setText("Choose a picture\u2026");
        Thread.ofVirtual().start(() -> {
            BufferedImage read = null;
            String message;
            try {
                List<File> picked = NativeFilePicker.open(window, "Choose a picture for this instance", false, "png", "jpg", "jpeg");
                if (picked == null || picked.isEmpty()) {
                    message = " ";
                } else {
                    Path file = picked.getFirst().toPath();
                    read = readPicture(file);
                    message = file.getFileName().toString();
                }
            } catch (IOException | RuntimeException error) {
                message = error.getMessage() == null ? "Could not read that picture." : error.getMessage();
            }
            BufferedImage image = read;
            String shown = message;
            boolean failed = read == null && !" ".equals(message);
            SwingUtilities.invokeLater(() -> {
                if (image != null) {
                    picture = image;
                    pictureIsNew = true;
                    mode = "picture";
                    tabs.select("picture");
                    touch();
                }
                status.setColour(failed ? Deck.c(0xFFFDA4AF) : Deck.muted());
                status.setText(shown);
            });
        });
    }

    /** Checks size and type and returns the picture cropped + scaled as it will be stored. */
    static BufferedImage readPicture(Path file) throws IOException {
        if (java.nio.file.Files.size(file) > InstanceIcons.MAX_PICTURE_BYTES) throw new IOException("The picture is bigger than 5 MB.");
        String name = file.getFileName().toString().toLowerCase(Locale.ROOT);
        if (!(name.endsWith(".png") || name.endsWith(".jpg") || name.endsWith(".jpeg"))) throw new IOException("Pick a PNG or JPG picture.");
        BufferedImage image = javax.imageio.ImageIO.read(file.toFile());
        if (image == null) throw new IOException("That file is not a picture Krovex can read.");
        return InstanceIcons.cropSquare(image, InstanceIcons.PICTURE_SIZE);
    }

    private static String initials(String name) {
        if (name == null) return "K";
        StringBuilder out = new StringBuilder();
        for (String word : name.strip().split("[\\s_\\-]+")) {
            if (word.isEmpty()) continue;
            int cp = word.codePointAt(0);
            if (Character.isLetterOrDigit(cp)) out.appendCodePoint(cp);
            if (out.codePointCount(0, out.length()) == 2) break;
        }
        return out.isEmpty() ? "K" : InstanceIcons.cleanLetters(out.toString());
    }

    private static <T extends JComponent> T clear(T c) { c.setOpaque(false); return c; }

    private static <T extends JComponent> T left(T c) { c.setAlignmentX(LEFT_ALIGNMENT); return c; }

    /** A clickable cell with a ring when selected / hovered. */
    private abstract static class Cell extends JComponent {
        private boolean hover;
        Cell(String tip) {
            setToolTipText(tip);
            getAccessibleContext().setAccessibleName(tip);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setFocusable(true);
            addMouseListener(new MouseAdapter() {
                @Override public void mouseEntered(MouseEvent e) { hover = true; repaint(); }
                @Override public void mouseExited(MouseEvent e) { hover = false; repaint(); }
                @Override public void mousePressed(MouseEvent e) { if (SwingUtilities.isLeftMouseButton(e)) pick(); }
            });
            addKeyListener(new java.awt.event.KeyAdapter() {
                @Override public void keyPressed(java.awt.event.KeyEvent e) {
                    if (e.getKeyCode() == java.awt.event.KeyEvent.VK_ENTER || e.getKeyCode() == java.awt.event.KeyEvent.VK_SPACE) pick();
                }
            });
            addFocusListener(new java.awt.event.FocusAdapter() {
                @Override public void focusGained(java.awt.event.FocusEvent e) { repaint(); }
                @Override public void focusLost(java.awt.event.FocusEvent e) { repaint(); }
            });
        }
        abstract void pick();
        abstract boolean selected();
        void ring(Graphics2D g, float r) {
            int w = getWidth(), h = getHeight();
            if (selected()) {
                g.setColor(Deck.c(0x597C3AED));
                g.setStroke(new BasicStroke(3f));
                g.draw(Deck.round(1.5f, 1.5f, w - 3, h - 3, r));
                g.setColor(Deck.c(0xFFC4B5FD));
                g.setStroke(new BasicStroke(1.5f));
                g.draw(Deck.round(1.5f, 1.5f, w - 3, h - 3, r));
            } else if (hover || Focus.ring(this)) {
                g.setColor(new Color(255, 255, 255, 90));
                g.setStroke(new BasicStroke(1f));
                g.draw(Deck.round(1.5f, 1.5f, w - 3, h - 3, r));
            }
        }
    }

    private final class IconCell extends Cell {
        private final String name;
        IconCell(String name) { super(name.replace("Filled", "")); this.name = name; }
        @Override public Dimension getPreferredSize() { return new Dimension(42, 42); }
        @Override void pick() { iconName = name; mode = "icons"; touch(); getParent().repaint(); }
        @Override boolean selected() { return "icons".equals(mode) && name.equals(iconName); }
        @Override protected void paintComponent(Graphics graphics) {
            Graphics2D g = Deck.aa(graphics);
            int w = getWidth(), h = getHeight();
            g.setColor(new Color(255, 255, 255, selected() ? 22 : 10));
            g.fill(Deck.round(3, 3, w - 6, h - 6, 10));
            DeckIcons.paint(g, name, (w - 20) / 2f, (h - 20) / 2f, 20, selected() ? Color.WHITE : Deck.text2(), 1.7f);
            ring(g, 11);
            g.dispose();
        }
    }

    private final class Swatch extends Cell {
        private final int value;
        Swatch(int value) { super(value == 0 ? "Theme colour" : String.format("#%06X", value & 0xFFFFFF)); this.value = value; }
        @Override public Dimension getPreferredSize() { return new Dimension(32, 32); }
        @Override void pick() { colour = value; touch(); getParent().repaint(); }
        @Override boolean selected() { return colour == value; }
        @Override protected void paintComponent(Graphics graphics) {
            Graphics2D g = Deck.aa(graphics);
            int[] c = InstanceIcons.gradient(value);
            Deck.tile(g, 5, 5, getWidth() - 10, 7, c[0], c[1]);
            ring(g, 10);
            g.dispose();
        }
    }

    /** A rainbow bar: click or drag to pick any hue for the tile. */
    private final class HueBar extends JComponent {
        HueBar() {
            setToolTipText("Any colour: click or drag");
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            MouseAdapter m = new MouseAdapter() {
                @Override public void mousePressed(MouseEvent e) { set(e.getX()); }
                @Override public void mouseDragged(MouseEvent e) { set(e.getX()); }
            };
            addMouseListener(m);
            addMouseMotionListener(m);
        }
        private void set(int x) {
            float h = Math.max(0, Math.min(1, (x - 8f) / Math.max(1, getWidth() - 16f)));
            colour = 0xFF000000 | (Color.HSBtoRGB(h, .62f, .92f) & 0xFFFFFF);
            touch();
            Container p = colourSection;
            p.repaint();
        }
        @Override public Dimension getPreferredSize() { return new Dimension(360, 22); }
        @Override protected void paintComponent(Graphics graphics) {
            Graphics2D g = Deck.aa(graphics);
            int w = getWidth(), h = getHeight();
            float bw = w - 16, by = (h - 10) / 2f;
            float[] stops = new float[7];
            Color[] cs = new Color[7];
            for (int i = 0; i < 7; i++) { stops[i] = i / 6f; cs[i] = new Color(Color.HSBtoRGB(i / 6f, .62f, .92f)); }
            g.setPaint(new LinearGradientPaint(8, 0, 8 + bw, 0, stops, cs));
            g.fill(Deck.round(8, by, bw, 10, 5));
            if (colour != 0) {
                float[] hsb = Color.RGBtoHSB((colour >> 16) & 255, (colour >> 8) & 255, colour & 255, null);
                float x = 8 + hsb[0] * bw;
                g.setColor(Color.WHITE);
                g.fill(new java.awt.geom.Ellipse2D.Float(x - 7, h / 2f - 7, 14, 14));
                g.setColor(new Color(colour));
                g.fill(new java.awt.geom.Ellipse2D.Float(x - 4.5f, h / 2f - 4.5f, 9, 9));
            }
            g.dispose();
        }
    }
}
