package com.krovex.client.account;

import com.krovex.theme.json.Json;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The skins kept on this PC: {@code <krovex home>/skins}, the very same files as the launcher's Skins page (skins.json and
 * one PNG per skin, named after its pixels). Every change reads the list again first, so the launcher and the game can both
 * be open; fields this version does not know stay in the file. Everything here blocks: not for the render thread.
 */
public final class SkinShelf {
    /** One saved skin. {@code file} is its name in the skins folder. */
    public record Skin(String file, String name, boolean slim, BufferedImage picture) {}

    /** The biggest file that is looked at. A skin has a few KB. */
    static final int MOST = 1 << 18;
    public static final int MAX_NAME = 32;
    private static final String FILE = "[0-9a-f]{16}\\.png";

    private final Path dir;
    /** Pictures already read, by file name (the name is made from the pixels, so it never means another picture). */
    private final Map<String, BufferedImage> read = new LinkedHashMap<>();

    public SkinShelf(Path home) { dir = home.resolve("skins"); }

    public synchronized List<Skin> list() throws IOException {
        List<Skin> out = new ArrayList<>();
        for (Map<String, Object> m : entries(root("skins.json"), "skins")) {
            String file = (String) m.get("file");
            BufferedImage picture = read.get(file);
            Path p = dir.resolve(file);
            if (!Files.isRegularFile(p)) continue;
            if (picture == null) {
                if (Files.size(p) > MOST || !valid(picture = picture(Files.readAllBytes(p)))) continue;
                read.put(file, picture);
            }
            out.add(new Skin(file, m.get("name") instanceof String n && !n.isBlank() ? n : "Skin", Boolean.TRUE.equals(m.get("slim")), picture));
        }
        return out;
    }

    /** Puts a skin at the front of the shelf (one that is already there only moves up) and returns its file name. */
    public synchronized String add(String name, BufferedImage picture, boolean slim) throws IOException {
        String file = hash(picture) + ".png";
        Files.createDirectories(dir);
        ByteArrayOutputStream png = new ByteArrayOutputStream();
        ImageIO.write(picture, "png", png);
        replace(dir.resolve(file), png.toByteArray());
        Map<String, Object> root = root("skins.json");
        List<Object> all = all(root, "skins");
        Map<String, Object> entry = null;
        for (Object o : all) if (o instanceof Map<?, ?> m && file.equals(m.get("file"))) entry = copy(m);
        if (entry == null) {
            entry = new LinkedHashMap<>();
            entry.put("file", file);
            entry.put("name", clean(name));
            entry.put("slim", slim);
        }
        all.removeIf(o -> o instanceof Map<?, ?> m && file.equals(m.get("file")));
        all.addFirst(entry);
        write("skins.json", root, "skins", all);
        return file;
    }

    public void rename(String file, String name) throws IOException { set(file, "name", clean(name)); }
    public void arms(String file, boolean slim) throws IOException { set(file, "slim", slim); }

    private synchronized void set(String file, String key, Object value) throws IOException {
        Map<String, Object> root = root("skins.json");
        List<Object> all = all(root, "skins");
        for (int i = 0; i < all.size(); i++) if (all.get(i) instanceof Map<?, ?> m && file.equals(m.get("file"))) {
            Map<String, Object> entry = copy(m);
            entry.put(key, value);
            all.set(i, entry);
        }
        write("skins.json", root, "skins", all);
    }

    /** Takes a skin off the shelf, with its picture and the launcher outfits that wear it. */
    public synchronized void delete(String file) throws IOException {
        if (!file.matches(FILE)) return;
        Map<String, Object> root = root("skins.json");
        List<Object> all = all(root, "skins");
        all.removeIf(o -> o instanceof Map<?, ?> m && file.equals(m.get("file")));
        write("skins.json", root, "skins", all);
        if (Files.isRegularFile(dir.resolve("outfits.json"))) {
            Map<String, Object> outfits = root("outfits.json");
            List<Object> list = all(outfits, "outfits");
            if (list.removeIf(o -> o instanceof Map<?, ?> m && file.equals(m.get("skin")))) write("outfits.json", outfits, "outfits", list);
        }
        Files.deleteIfExists(dir.resolve(file));
        read.remove(file);
    }

    // ------------------------------------------------------------------ the list file

    /** The whole file as it is; empty when there is none. A file that cannot be read throws, so it is never overwritten. */
    private Map<String, Object> root(String name) throws IOException {
        Path p = dir.resolve(name);
        if (!Files.isRegularFile(p)) return new LinkedHashMap<>();
        try { return new LinkedHashMap<>(Json.parseObject(Files.readString(p, StandardCharsets.UTF_8))); }
        catch (RuntimeException e) { throw new IOException(name + " cannot be read", e); }
    }

    private static List<Object> all(Map<String, Object> root, String key) {
        return root.get(key) instanceof List<?> l ? new ArrayList<>(l) : new ArrayList<>();
    }

    private static List<Map<String, Object>> entries(Map<String, Object> root, String key) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Object o : all(root, key)) if (o instanceof Map<?, ?> m && m.get("file") instanceof String f && f.matches(FILE)) out.add(copy(m));
        return out;
    }

    private static Map<String, Object> copy(Map<?, ?> m) {
        Map<String, Object> out = new LinkedHashMap<>();
        m.forEach((k, v) -> out.put(String.valueOf(k), v));
        return out;
    }

    private void write(String name, Map<String, Object> root, String key, List<Object> list) throws IOException {
        root.put(key, list);
        Files.createDirectories(dir);
        replace(dir.resolve(name), Json.write(root, true).getBytes(StandardCharsets.UTF_8));
    }

    private static void replace(Path file, byte[] bytes) throws IOException {
        Path part = file.resolveSibling(file.getFileName() + ".part");
        Files.write(part, bytes);
        Files.move(part, file, StandardCopyOption.REPLACE_EXISTING);
    }

    private static String clean(String name) {
        String s = name == null ? "" : name.replaceAll("[\\p{Cntrl}\u00a7]", "").strip();
        if (s.length() > MAX_NAME) s = s.substring(0, MAX_NAME).strip();
        return s.isEmpty() ? "Skin" : s;
    }

    // ------------------------------------------------------------------ pictures

    /** Decodes a small PNG, looking at its size first; null when it is not one. */
    public static BufferedImage picture(byte[] bytes) {
        if (bytes == null || bytes.length > MOST) return null;
        try (var in = ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
            var readers = ImageIO.getImageReadersByFormatName("png");
            if (!readers.hasNext()) return null;
            var reader = readers.next();
            try {
                reader.setInput(in);
                int w = reader.getWidth(0), h = reader.getHeight(0);
                if (w > 1024 || h > 1024) return null;
                BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
                out.setRGB(0, 0, w, h, reader.read(0).getRGB(0, 0, w, h, null, 0, w), 0, w);
                return out;
            } finally { reader.dispose(); }
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    public static boolean valid(BufferedImage skin) { return skin != null && skin.getWidth() == 64 && (skin.getHeight() == 64 || skin.getHeight() == 32); }

    /** Thin arms: the column only wide arms use is empty. */
    public static boolean looksSlim(BufferedImage skin) {
        if (skin.getHeight() != 64) return false;
        for (int y = 20; y < 32; y++) if (skin.getRGB(54, y) >>> 24 > 20) return false;
        return true;
    }

    /** Same pixels = same name, whatever file they came from (as the launcher does it). */
    static String hash(BufferedImage skin) { return hash(skin.getRGB(0, 0, skin.getWidth(), skin.getHeight(), null, 0, skin.getWidth())); }

    private static String hash(int[] argb) {
        try {
            var md = MessageDigest.getInstance("SHA-256");
            for (int p : argb) {
                if (p >>> 24 == 0) p = 0;
                md.update(new byte[] {(byte) (p >> 24), (byte) (p >> 16), (byte) (p >> 8), (byte) p});
            }
            return HexFormat.of().formatHex(md.digest(), 0, 8);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * The 64x64 pixels the game draws for a skin file: old 64x32 skins get their left arm and leg from the right ones, and
     * the inner layer is made solid. Same steps as Minecraft's own skin download.
     */
    public static int[] shown(BufferedImage skin) {
        int[] p = new int[64 * 64];
        boolean old = skin.getHeight() == 32;
        skin.getRGB(0, 0, 64, skin.getHeight(), p, 0, 64);
        if (old) {
            int[][] parts = {{4, 16, 16, 32, 4, 4}, {8, 16, 16, 32, 4, 4}, {0, 20, 24, 32, 4, 12}, {4, 20, 16, 32, 4, 12}, {8, 20, 8, 32, 4, 12}, {12, 20, 16, 32, 4, 12},
                    {44, 16, -8, 32, 4, 4}, {48, 16, -8, 32, 4, 4}, {40, 20, 0, 32, 4, 12}, {44, 20, -8, 32, 4, 12}, {48, 20, -16, 32, 4, 12}, {52, 20, -8, 32, 4, 12}};
            for (int[] a : parts) for (int y = 0; y < a[5]; y++) for (int x = 0; x < a[4]; x++)
                p[(a[1] + a[3] + y) * 64 + a[0] + a[2] + a[4] - 1 - x] = p[(a[1] + y) * 64 + a[0] + x];
        }
        solid(p, 0, 0, 32, 16);
        if (old) {
            boolean holes = false;                          // an old skin with a full hat area has no hat
            for (int y = 0; y < 32; y++) for (int x = 32; x < 64; x++) holes |= p[y * 64 + x] >>> 24 < 128;
            if (!holes) for (int y = 0; y < 32; y++) for (int x = 32; x < 64; x++) p[y * 64 + x] &= 0xFFFFFF;
        }
        solid(p, 0, 16, 64, 32);
        solid(p, 16, 48, 48, 64);
        return p;
    }

    private static void solid(int[] p, int x0, int y0, int x1, int y1) {
        for (int y = y0; y < y1; y++) for (int x = x0; x < x1; x++) p[y * 64 + x] |= 0xFF000000;
    }

    /** Tells whether two skins look the same in game. */
    public static String look(int[] shown) { return hash(shown); }
}
