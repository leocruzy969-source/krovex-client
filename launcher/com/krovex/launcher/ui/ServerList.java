package com.krovex.launcher.ui;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Reads an instance's saved servers (Minecraft's servers.dat, plain NBT). Never writes it: that file belongs to the game.
 * A file that is damaged in any way gives an empty list with {@link Result#damaged()} set.
 */
public final class ServerList {
    private ServerList() {}

    private static final long MAX_BYTES = 32L * 1024 * 1024;
    private static final int MAX_ICON_TEXT = 700_000, MAX_ICON_SIDE = 512;

    /** One server: name without colour codes, address (null = one the launcher cannot use) and picture (or null). */
    public record Server(String name, String address, BufferedImage icon) {}

    public record Result(List<Server> servers, boolean damaged) {}

    /** Blocking (reads the file and decodes the pictures): call it off the event thread. */
    public static Result read(Path gameDirectory) {
        Path file = gameDirectory.resolve("servers.dat");
        if (!Files.exists(file)) return new Result(List.of(), false);
        try {
            if (Files.size(file) > MAX_BYTES) return new Result(List.of(), true);
            return new Result(parse(Files.readAllBytes(file)), false);
        } catch (IOException | RuntimeException error) {
            return new Result(List.of(), true);
        }
    }

    static List<Server> parse(byte[] bytes) throws IOException {
        DataInputStream in = new DataInputStream(new ByteArrayInputStream(bytes));
        if (in.readUnsignedByte() != 10) throw new IOException("not a compound");
        in.readUTF();
        Map<?, ?> root = (Map<?, ?>) value(in, 10, 0);
        Object list = root.get("servers");
        if (list == null) return List.of();
        if (!(list instanceof List<?> entries)) throw new IOException("servers is not a list");
        List<Server> out = new ArrayList<>();
        for (Object entry : entries) {
            if (!(entry instanceof Map<?, ?> server)) throw new IOException("a server is not a compound");
            if (server.get("hidden") instanceof Number hidden && hidden.intValue() != 0) continue;      // Direct Connect's own memory
            String raw = server.get("ip") instanceof String ip ? ip.strip() : "";
            if (raw.toLowerCase(Locale.ROOT).contains(".krovex-world")) continue;                       // a friend's world, only a name
            String address = QuickPlay.address(raw), name = plain(server.get("name") instanceof String n ? n : "");
            if (address == null && name.isEmpty()) continue;
            out.add(new Server(name.isEmpty() ? address : name, address, icon(server.get("icon"))));
        }
        return List.copyOf(out);
    }

    /** One line without colour codes and control characters, at most 80 characters, never read as HTML by a tooltip. */
    static String plain(String text) {
        String t = text.replaceAll("\u00a7.?", "").replaceAll("[\\p{Cntrl}\\p{Zl}\\p{Zp}]", " ").replaceAll(" {2,}", " ").strip();
        while (t.regionMatches(true, 0, "<html", 0, 5)) t = t.substring(1).strip();
        return t.codePointCount(0, t.length()) > 80 ? t.substring(0, t.offsetByCodePoints(0, 80)).strip() : t;
    }

    /** The 64 x 64 PNG a server sent (its size is looked at before anything is decoded), or null. */
    private static BufferedImage icon(Object text) {
        if (!(text instanceof String base64) || base64.isEmpty() || base64.length() > MAX_ICON_TEXT) return null;
        try (var in = ImageIO.createImageInputStream(new ByteArrayInputStream(Base64.getMimeDecoder().decode(base64)))) {
            var readers = ImageIO.getImageReadersByFormatName("png");
            if (in == null || !readers.hasNext()) return null;
            ImageReader reader = readers.next();
            try {
                reader.setInput(in, true, true);
                if (reader.getWidth(0) > MAX_ICON_SIDE || reader.getHeight(0) > MAX_ICON_SIDE) return null;
                return reader.read(0);
            } finally {
                reader.dispose();
            }
        } catch (IOException | RuntimeException error) {
            return null;                                   // only the picture is missing then
        }
    }

    /** Numbers, strings, lists and compounds; arrays are skipped (null). Every length is checked against the file's end. */
    private static Object value(DataInputStream in, int type, int depth) throws IOException {
        if (depth > 32) throw new IOException("too deep");
        switch (type) {
            case 1: return in.readByte();
            case 2: return in.readShort();
            case 3: return in.readInt();
            case 4: return in.readLong();
            case 5: return in.readFloat();
            case 6: return in.readDouble();
            case 7: skip(in, 1); return null;
            case 8: return in.readUTF();
            case 9: {
                int inner = in.readUnsignedByte(), length = in.readInt();
                if (length > 0 && (inner == 0 || length > in.available())) throw new IOException("bad list");
                List<Object> list = new ArrayList<>();
                for (int i = 0; i < length; i++) list.add(value(in, inner, depth + 1));
                return list;
            }
            case 10: {
                Map<String, Object> map = new HashMap<>();
                for (int next; (next = in.readUnsignedByte()) != 0; ) {
                    String key = in.readUTF();
                    map.put(key, value(in, next, depth + 1));
                }
                return map;
            }
            case 11: skip(in, 4); return null;
            case 12: skip(in, 8); return null;
            default: throw new IOException("bad tag " + type);
        }
    }

    private static void skip(DataInputStream in, int size) throws IOException {
        long bytes = (long) in.readInt() * size;
        if (bytes < 0 || bytes > in.available()) throw new IOException("bad array");
        in.skipNBytes(bytes);
    }
}
