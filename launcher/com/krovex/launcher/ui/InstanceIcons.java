package com.krovex.launcher.ui;

import com.krovex.launcher.ui.deck.Deck;
import com.krovex.launcher.ui.deck.DeckIcons;

import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A custom instance icon, kept IN the instance's game folder so it travels with it:
 * {@code krovex-icon.json} ({"type":"icon|letter|picture","value":"...","colour":"#RRGGBB"}) and, for pictures,
 * {@code krovex-icon.png} (the picked image cropped to a centre square and scaled to {@link #PICTURE_SIZE}).
 * No file = the default K tile. Reads are cached per folder (file times are checked at most every 2 s, and a save
 * through this class drops the cache at once), so painting lists stays cheap.
 * {@link #paint} is used by every place that shows an instance tile (via {@code DeckTile.instance(...)}).
 */
public final class InstanceIcons {
    private InstanceIcons() {}

    public static final String JSON_FILE = "krovex-icon.json";
    public static final String PNG_FILE = "krovex-icon.png";
    public static final long MAX_PICTURE_BYTES = 5L * 1024 * 1024;
    public static final int PICTURE_SIZE = 256;

    /** Built-in icon names (DeckIcons paths), in the order the editor shows them. */
    public static final String[] BUILTIN = {"sword", "pickaxe", "shield", "heart", "starFilled", "flame", "bolt", "gem",
            "crown", "skull", "leaf", "tree", "map", "compass", "globe", "home", "box", "spark", "friends", "cpu"};

    /** Tile colours offered by the editor (0 = the launcher theme's own gradient). */
    public static final int[] COLOURS = {0, 0xFF8A4FFF, 0xFF3E7BFA, 0xFF14B8A6, 0xFF3FBF7F, 0xFFE2A53D, 0xFFF97316,
            0xFFE23D52, 0xFFEC4899, 0xFF6B7280};

    /** type = "icon" (value = icon name), "letter" (value = 1-2 characters) or "picture"; colour 0 = theme. */
    public record Spec(String type, String value, int colour) {
        public static Spec icon(String name, int colour) { return new Spec("icon", name, colour); }
        public static Spec letter(String text, int colour) { return new Spec("letter", text, colour); }
        public static Spec picture() { return new Spec("picture", "", 0); }
    }

    private record Entry(long jsonTime, long pngTime, long checkedAt, Spec spec, BufferedImage picture,
                         Map<Integer, BufferedImage> scaled) {}

    private static final Map<Path, Entry> CACHE = new ConcurrentHashMap<>();
    private static final Entry NONE = new Entry(-1, -1, 0, null, null, Map.of());

    // ------------------------------------------------------------------ reading

    /** The custom icon of the instance in {@code gameDir}, or null for the default tile. */
    public static Spec read(Path gameDir) {
        Entry e = entry(gameDir);
        return e == null ? null : e.spec();
    }

    private static Entry entry(Path gameDir) {
        if (gameDir == null) return null;
        Path key = gameDir.toAbsolutePath().normalize();
        long now = System.currentTimeMillis();
        Entry cached = CACHE.get(key);
        if (cached != null && now - cached.checkedAt() < 2000) return cached.spec() == null ? null : cached;
        long jt = time(key.resolve(JSON_FILE)), pt = time(key.resolve(PNG_FILE));
        if (cached != null && cached.jsonTime() == jt && cached.pngTime() == pt) {
            Entry fresh = new Entry(jt, pt, now, cached.spec(), cached.picture(), cached.scaled());
            CACHE.put(key, fresh);
            return fresh.spec() == null ? null : fresh;
        }
        Entry loaded = load(key, jt, pt, now);
        CACHE.put(key, loaded);
        return loaded.spec() == null ? null : loaded;
    }

    private static long time(Path p) {
        try {
            return Files.getLastModifiedTime(p).toMillis();
        } catch (IOException | RuntimeException e) {
            return -1;
        }
    }

    private static Entry load(Path dir, long jt, long pt, long now) {
        if (jt < 0) return new Entry(jt, pt, now, null, null, Map.of());
        try {
            Spec spec = parse(Files.readString(dir.resolve(JSON_FILE), StandardCharsets.UTF_8));
            if (spec == null) return new Entry(jt, pt, now, null, null, Map.of());
            BufferedImage picture = null;
            if ("picture".equals(spec.type())) {
                if (pt < 0) return new Entry(jt, pt, now, null, null, Map.of());
                picture = ImageIO.read(dir.resolve(PNG_FILE).toFile());
                if (picture == null) return new Entry(jt, pt, now, null, null, Map.of());
            }
            return new Entry(jt, pt, now, spec, picture, new ConcurrentHashMap<>());
        } catch (IOException | RuntimeException e) {
            return new Entry(jt, pt, now, null, null, Map.of());
        }
    }

    private static final Pattern FIELD = Pattern.compile("\"(type|value|colour)\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"");

    static Spec parse(String json) {
        String type = null, value = "", colour = "";
        Matcher m = FIELD.matcher(json == null ? "" : json);
        while (m.find()) {
            String v = unescape(m.group(2));
            switch (m.group(1)) {
                case "type" -> type = v;
                case "value" -> value = v;
                default -> colour = v;
            }
        }
        if (type == null) return null;
        int c = 0;
        if (colour.matches("#[0-9a-fA-F]{6}")) c = 0xFF000000 | Integer.parseInt(colour.substring(1), 16);
        return switch (type) {
            case "icon" -> value.isEmpty() ? null : Spec.icon(value, c);
            case "letter" -> value.isBlank() ? null : Spec.letter(cleanLetters(value), c);
            case "picture" -> Spec.picture();
            default -> null;
        };
    }

    private static String unescape(String s) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (ch == '\\' && i + 1 < s.length()) {
                char n = s.charAt(++i);
                if (n == 'u' && i + 4 < s.length()) {
                    try { out.append((char) Integer.parseInt(s.substring(i + 1, i + 5), 16)); i += 4; continue; }
                    catch (NumberFormatException ignored) { }
                }
                out.append(n == 'n' ? '\n' : n);
            } else out.append(ch);
        }
        return out.toString();
    }

    private static String escape(String s) {
        StringBuilder out = new StringBuilder();
        for (char ch : s.toCharArray()) {
            if (ch == '"' || ch == '\\') out.append('\\').append(ch);
            else if (ch < 0x20 || ch > 0x7E) out.append(String.format("\\u%04x", (int) ch));
            else out.append(ch);
        }
        return out.toString();
    }

    /** The letters a letter tile keeps: up to 2 visible characters, upper case. */
    public static String cleanLetters(String text) {
        String t = text == null ? "" : text.strip();
        int end = t.offsetByCodePoints(0, Math.min(2, t.codePointCount(0, t.length())));
        return t.substring(0, end).toUpperCase(java.util.Locale.ROOT);
    }

    // ------------------------------------------------------------------ writing

    /** Saves an icon or letter tile (removes an old picture file). */
    public static void save(Path gameDir, Spec spec) throws IOException {
        if (spec == null || "picture".equals(spec.type())) throw new IllegalArgumentException("Use savePicture for pictures");
        Files.createDirectories(gameDir);
        writeJson(gameDir, spec);
        Files.deleteIfExists(gameDir.resolve(PNG_FILE));
        forget(gameDir);
    }

    /**
     * Reads a PNG / JPG (max 5 MB), crops it to a centre square, scales it to {@link #PICTURE_SIZE} and stores it as
     * the instance's picture. Throws with a short, readable message when the file is too big or not a picture.
     */
    public static void savePicture(Path gameDir, Path source) throws IOException {
        long bytes = Files.size(source);
        if (bytes > MAX_PICTURE_BYTES) throw new IOException("The picture is bigger than 5 MB.");
        String name = source.getFileName().toString().toLowerCase(java.util.Locale.ROOT);
        if (!(name.endsWith(".png") || name.endsWith(".jpg") || name.endsWith(".jpeg"))) {
            throw new IOException("Pick a PNG or JPG picture.");
        }
        BufferedImage image = ImageIO.read(source.toFile());
        if (image == null) throw new IOException("That file is not a picture Krovex can read.");
        savePicture(gameDir, image);
    }

    /** Stores an already-read picture (cropped + scaled like {@link #savePicture(Path, Path)}). */
    public static void savePicture(Path gameDir, BufferedImage image) throws IOException {
        BufferedImage square = cropSquare(image, PICTURE_SIZE);
        Files.createDirectories(gameDir);
        Path tmp = gameDir.resolve(PNG_FILE + ".tmp");
        if (!ImageIO.write(square, "png", tmp.toFile())) throw new IOException("Could not write the picture.");
        Files.move(tmp, gameDir.resolve(PNG_FILE), StandardCopyOption.REPLACE_EXISTING);
        writeJson(gameDir, Spec.picture());
        forget(gameDir);
    }

    /** "Reset to default": removes the custom icon files, so the default K tile shows again. */
    public static void reset(Path gameDir) throws IOException {
        Files.deleteIfExists(gameDir.resolve(JSON_FILE));
        Files.deleteIfExists(gameDir.resolve(PNG_FILE));
        forget(gameDir);
    }

    private static void writeJson(Path dir, Spec spec) throws IOException {
        String colour = spec.colour() == 0 ? "" : String.format("#%06X", spec.colour() & 0xFFFFFF);
        String json = "{\"type\":\"" + escape(spec.type()) + "\",\"value\":\"" + escape(spec.value())
                + "\",\"colour\":\"" + colour + "\"}\n";
        Path tmp = dir.resolve(JSON_FILE + ".tmp");
        Files.writeString(tmp, json, StandardCharsets.UTF_8);
        Files.move(tmp, dir.resolve(JSON_FILE), StandardCopyOption.REPLACE_EXISTING);
    }

    /** Drops the cached icon of {@code gameDir}, so the next paint reads the files again. */
    public static void forget(Path gameDir) {
        if (gameDir != null) CACHE.remove(gameDir.toAbsolutePath().normalize());
    }

    /** The largest centred square of {@code image}, scaled (in halving steps, so it stays smooth) to {@code size}. */
    public static BufferedImage cropSquare(BufferedImage image, int size) {
        int w = image.getWidth(), h = image.getHeight(), s = Math.min(w, h);
        BufferedImage current = new BufferedImage(s, s, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = current.createGraphics();
        g.drawImage(image, -(w - s) / 2, -(h - s) / 2, null);
        g.dispose();
        return scale(current, size);
    }

    private static BufferedImage scale(BufferedImage source, int size) {
        BufferedImage current = source;
        int s = current.getWidth();
        while (s / 2 >= size) {
            s /= 2;
            current = resize(current, s);
        }
        return s == size ? current : resize(current, size);
    }

    private static BufferedImage resize(BufferedImage src, int size) {
        BufferedImage out = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g.drawImage(src, 0, 0, size, size, null);
        g.dispose();
        return out;
    }

    // ------------------------------------------------------------------ painting

    /**
     * Paints the custom icon of the instance in {@code gameDir} in a {@code size} square at (x, y). Returns false (and
     * paints nothing) when the instance has no custom icon, so the caller paints its default tile.
     */
    public static boolean paint(Graphics2D g, Path gameDir, float x, float y, float size, float radius) {
        Entry e = entry(gameDir);
        if (e == null || e.spec() == null) return false;
        paint(g, e.spec(), e.picture() == null ? null : scaledFor(e, g, size), x, y, size, radius);
        return true;
    }

    /** Paints {@code spec} (editor previews pass the picture they show; null picture = an empty tile). */
    public static void paint(Graphics2D g0, Spec spec, BufferedImage picture, float x, float y, float size, float radius) {
        Graphics2D g = (Graphics2D) g0.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        if ("picture".equals(spec.type())) {
            if (Glass.roomAround(g, x, y, size, size)) Glass.shadow(g, x, y, size, size, radius, 5, 14, 0x59000000);
            RoundRectangle2D.Float shape = new RoundRectangle2D.Float(x, y, size, size, radius * 2, radius * 2);
            if (picture != null) {
                Graphics2D p = (Graphics2D) g.create();
                p.clip(shape);
                p.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                p.drawImage(picture, Math.round(x), Math.round(y), Math.round(size), Math.round(size), null);
                p.dispose();
            } else {
                g.setColor(new Color(0x1B1F2E));
                g.fill(shape);
            }
            g.setColor(new Color(255, 255, 255, 40));
            g.setStroke(new BasicStroke(1f));
            g.draw(new RoundRectangle2D.Float(x + .5f, y + .5f, size - 1, size - 1, radius * 2, radius * 2));
            g.dispose();
            return;
        }
        int[] c = gradient(spec.colour());
        Deck.tile(g, x, y, size, radius, c[0], c[1]);
        if ("letter".equals(spec.type())) {
            String text = cleanLetters(spec.value());
            float fs = size * (text.codePointCount(0, text.length()) > 1 ? .38f : .48f);
            Font font = Deck.sans(600, fs);
            FontMetrics m = g.getFontMetrics(font);
            g.setFont(font);
            g.setColor(new Color(0, 0, 0, 60));
            float tx = x + (size - m.stringWidth(text)) / 2f, ty = y + (size + m.getAscent() - m.getDescent()) / 2f;
            g.drawString(text, tx, ty + Math.max(1, size / 40f));
            g.setColor(Color.WHITE);
            g.drawString(text, tx, ty);
        } else {
            float is = Math.round(size * .5f);
            DeckIcons.paint(g, spec.value(), x + (size - is) / 2f, y + (size - is) / 2f, is, Color.WHITE, size >= 56 ? 1.7f : 1.9f);
        }
        g.dispose();
    }

    /** {top, bottom} raw tile colours for a picked colour (0 = the theme gradient). */
    public static int[] gradient(int colour) {
        if (colour == 0) return new int[] {0, 0};
        return new int[] {mix(colour, 0xFFFFFFFF, .32f), mix(colour, 0xFF000000, .30f)};
    }

    private static int mix(int a, int b, float t) {
        int r = Math.round(((a >> 16) & 255) + (((b >> 16) & 255) - ((a >> 16) & 255)) * t);
        int gg = Math.round(((a >> 8) & 255) + (((b >> 8) & 255) - ((a >> 8) & 255)) * t);
        int bl = Math.round((a & 255) + ((b & 255) - (a & 255)) * t);
        return 0xFF000000 | r << 16 | gg << 8 | bl;
    }

    /** The picture scaled once to the device pixel size of a {@code size} tile (kept per size). */
    private static BufferedImage scaledFor(Entry e, Graphics2D g, float size) {
        double scale = Math.max(1, g.getTransform().getScaleX());
        int px = Math.max(8, Math.min(PICTURE_SIZE, (int) Math.ceil(size * scale)));
        Map<Integer, BufferedImage> map = e.scaled();
        BufferedImage hit = map.get(px);
        if (hit != null) return hit;
        BufferedImage made = scale(e.picture(), px);
        if (map.size() > 8) map.clear();
        map.put(px, made);
        return made;
    }

    /** For the editor: a copy of the stored picture, or null. */
    public static BufferedImage picture(Path gameDir) {
        Entry e = entry(gameDir);
        return e == null ? null : e.picture();
    }
}
