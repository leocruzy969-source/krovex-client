package com.krovex.client.packmaker;

import com.krovex.theme.json.Json;

import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * One of the player's resource packs (zip or folder) as this game version sees it: the pack's files with the overlays
 * for this version laid over them, and old file names (up to 1.8 packs) under their new names. Opening it only lists
 * the files; a file is read when it is asked for, so a big pack costs nothing until one of its parts is used.
 */
final class MixSource implements Closeable {
    /** Resource pack format of Minecraft 1.21.11. */
    static final int FORMAT = 75;
    private static final int MAX_FILE = 40 * 1024 * 1024;

    /** A cut-out of an old picture sheet, in pixels of a sheet {@code base} wide. */
    private record Cut(String sheet, int x, int y, int w, int h, int base) {}

    private static final String T = "assets/minecraft/textures/";
    /** Pre-1.13 item names that are not just gold_ / wood_. */
    private static final Map<String, String> OLD_ITEMS = Map.of("apple_golden", "golden_apple", "bow_standby", "bow", "potion_bottle_drinkable", "potion",
            "potion_bottle_splash", "splash_potion", "potion_bottle_lingering", "lingering_potion", "totem", "totem_of_undying", "potion_bottle_empty", "glass_bottle");
    private static final String[] MOONS = {"full_moon", "waning_gibbous", "third_quarter", "waning_crescent", "new_moon", "waxing_crescent", "first_quarter", "waxing_gibbous"};

    final Path path;
    /** Path in the pack as this version knows it, to the real entry (zip name, or path in the folder). */
    final Map<String, String> files = new TreeMap<>();
    private final Map<String, Cut> cuts = new TreeMap<>();
    private final ZipFile zip;

    MixSource(Path path) throws IOException {
        this.path = path;
        List<String> names = new ArrayList<>();
        if (Files.isDirectory(path)) {
            zip = null;
            try (Stream<Path> s = Files.walk(path, 20)) {
                s.filter(Files::isRegularFile).forEach(p -> names.add(path.relativize(p).toString().replace('\\', '/')));
            }
        } else {
            zip = new ZipFile(path.toFile());
            zip.stream().filter(e -> !e.isDirectory()).forEach(e -> names.add(e.getName()));
        }
        for (String n : names) if (n.startsWith("assets/") && !n.contains("..")) files.put(n, n);
        for (String dir : overlays())
            for (String n : names) if (n.startsWith(dir + "/assets/") && !n.contains("..")) files.put(n.substring(dir.length() + 1), n);
        oldNames();
    }

    boolean has(String file) { return files.containsKey(file) || cuts.containsKey(file); }

    Iterable<String> names() {
        List<String> all = new ArrayList<>(files.keySet());
        all.addAll(cuts.keySet());
        return all;
    }

    /** The file, or null when the pack does not have it. */
    PackBuilder.PackFile file(String name, String as) throws IOException {
        Cut c = cuts.get(name);
        if (c == null) return files.containsKey(name) ? new PackBuilder.PackFile(as, read(name), null) : null;
        Img sheet = Img.read(read(c.sheet()));
        double k = sheet.w / (double) c.base();
        int x = (int) Math.round(c.x() * k), y = (int) Math.round(c.y() * k), w = Math.max(1, (int) Math.round(c.w() * k)), h = Math.max(1, (int) Math.round(c.h() * k));
        Img out = new Img(w, h);
        out.draw(sheet, x, y, w, h, 0, 0, w, h);
        return new PackBuilder.PackFile(as, null, out);
    }

    byte[] read(String name) throws IOException { return raw(files.get(name)); }

    private byte[] raw(String entry) throws IOException {
        InputStream in;
        if (zip == null) in = Files.newInputStream(path.resolve(entry));
        else {
            ZipEntry e = zip.getEntry(entry);
            if (e == null) throw new IOException("Could not read " + entry + " from " + PackMix.nameOf(path) + ".");
            in = zip.getInputStream(e);
        }
        try (in) {
            byte[] b = in.readNBytes(MAX_FILE + 1);
            if (b.length > MAX_FILE) throw new IOException(PackMix.nameOf(path) + " has a file that is too big to use here.");
            return b;
        }
    }

    Img picture(String name) {
        try {
            PackBuilder.PackFile f = file(name, name);
            return f == null ? null : f.img != null ? f.img : Img.read(f.bytes());
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    Map<String, Object> json(String name) {
        try { return Json.parseObject(text(read(name))); } catch (IOException | RuntimeException e) { return null; }
    }

    static String text(byte[] data) {
        String s = new String(data, StandardCharsets.UTF_8);
        return s.startsWith("\ufeff") ? s.substring(1) : s;
    }

    @Override public void close() throws IOException { if (zip != null) zip.close(); }

    // ------------------------------------------------------------------ overlays

    /** The overlay folders of pack.mcmeta that are meant for this version, in the game's order (later ones win). */
    private List<String> overlays() {
        List<String> out = new ArrayList<>();
        try {
            if (zip == null ? !Files.exists(path.resolve("pack.mcmeta")) : zip.getEntry("pack.mcmeta") == null) return out;
            if (!(Json.parseObject(text(raw("pack.mcmeta"))).get("overlays") instanceof Map<?, ?> o) || !(o.get("entries") instanceof List<?> entries)) return out;
            for (Object e : entries)
                if (e instanceof Map<?, ?> m && m.get("directory") instanceof String dir && !dir.contains("..") && fits(m)) out.add(dir);
        } catch (IOException | RuntimeException e) {
            // a broken pack.mcmeta: the pack without its overlays
        }
        return out;
    }

    private static boolean fits(Map<?, ?> m) {
        if (m.containsKey("min_format") || m.containsKey("max_format"))
            return major(m.get("min_format"), 0) <= FORMAT && FORMAT <= major(m.get("max_format"), 9999);
        return switch (m.get("formats")) {
            case Number n -> n.intValue() == FORMAT;
            case List<?> l when l.size() == 2 -> major(l.get(0), 0) <= FORMAT && FORMAT <= major(l.get(1), 9999);
            case Map<?, ?> r -> major(r.get("min_inclusive"), 0) <= FORMAT && FORMAT <= major(r.get("max_inclusive"), 9999);
            case null, default -> false;
        };
    }

    /** A format is a number or [major, minor]. */
    private static int major(Object o, int fallback) {
        return o instanceof Number n ? n.intValue() : o instanceof List<?> l && !l.isEmpty() && l.getFirst() instanceof Number n ? n.intValue() : fallback;
    }

    // ------------------------------------------------------------------ old packs

    private void oldNames() {
        boolean before113 = files.keySet().stream().anyMatch(n -> n.startsWith(T + "items/")) && files.keySet().stream().noneMatch(n -> n.startsWith(T + "item/"));
        if (before113) files.keySet().removeIf(n -> n.startsWith("assets/minecraft/models/") || n.startsWith("assets/minecraft/blockstates/"));   // made for other names
        for (String n : List.copyOf(files.keySet())) {
            if (!n.startsWith(T)) continue;
            String f = n.substring(T.length()), end = f.endsWith(".png.mcmeta") ? ".png.mcmeta" : f.endsWith(".png") ? ".png" : null;
            if (end == null) continue;
            String b = f.substring(0, f.length() - end.length()), to = null;
            if (before113 && b.startsWith("items/")) {
                String item = b.substring(6);
                to = "item/" + OLD_ITEMS.getOrDefault(item, item.replaceFirst("^gold_", "golden_").replaceFirst("^wood_", "wooden_"));
            } else if (before113 && b.startsWith("blocks/fire_layer_")) to = "block/fire_" + b.substring(18);
            else if (b.equals("entity/endercrystal/endercrystal")) to = "entity/end_crystal/end_crystal";
            else if (b.equals("entity/arrow/arrow")) to = "entity/projectiles/arrow";
            else if (b.matches("models/armor/\\w+_layer_[12](_overlay)?")) {
                boolean legs = b.contains("_layer_2");
                String m = b.substring(13).replaceFirst("_layer_[12]", "");
                to = "entity/equipment/humanoid" + (legs ? "_leggings/" : "/") + (m.equals("turtle") ? "turtle_scute" : m);
            } else if (b.equals("environment/sun")) to = "environment/celestial/sun";
            if (to != null) files.putIfAbsent(T + to + end, files.get(n));
        }
        if (files.containsKey(T + "misc/enchanted_item_glint.png"))
            for (String g : List.of("misc/enchanted_glint_item.png", "misc/enchanted_glint_armor.png"))
                for (String end : List.of("", ".mcmeta")) {
                    String old = files.get(T + "misc/enchanted_item_glint.png" + end);
                    if (old != null) files.putIfAbsent(T + g + end, old);
                }
        String hud = "gui/sprites/hud/";
        cut("gui/widgets.png", hud + "hotbar", 0, 0, 182, 22, 256);
        cut("gui/widgets.png", hud + "hotbar_selection", 0, 22, 24, 23, 256);
        cut("gui/widgets.png", hud + "hotbar_offhand_left", 24, 22, 29, 24, 256);
        cut("gui/widgets.png", hud + "hotbar_offhand_right", 53, 22, 29, 24, 256);
        cut("gui/icons.png", hud + "crosshair", 0, 0, 15, 15, 256);
        cut("gui/icons.png", hud + "heart/container", 16, 0, 9, 9, 256);
        cut("gui/icons.png", hud + "heart/full", 52, 0, 9, 9, 256);
        cut("gui/icons.png", hud + "heart/half", 61, 0, 9, 9, 256);
        cut("gui/icons.png", hud + "heart/absorbing_full", 160, 0, 9, 9, 256);
        cut("gui/icons.png", hud + "heart/absorbing_half", 169, 0, 9, 9, 256);
        cut("gui/icons.png", hud + "armor_empty", 16, 9, 9, 9, 256);
        cut("gui/icons.png", hud + "armor_half", 25, 9, 9, 9, 256);
        cut("gui/icons.png", hud + "armor_full", 34, 9, 9, 9, 256);
        cut("gui/icons.png", hud + "food_empty", 16, 27, 9, 9, 256);
        cut("gui/icons.png", hud + "food_full", 52, 27, 9, 9, 256);
        cut("gui/icons.png", hud + "food_half", 61, 27, 9, 9, 256);
        cut("gui/icons.png", hud + "experience_bar_background", 0, 64, 182, 5, 256);
        cut("gui/icons.png", hud + "experience_bar_progress", 0, 69, 182, 5, 256);
        for (int i = 0; i < MOONS.length; i++) cut("environment/moon_phases.png", "environment/celestial/moon/" + MOONS[i], i % 4 * 32, i / 4 * 32, 32, 32, 128);
    }

    /** Packs from before a sheet was split into single pictures: the piece is cut out when it is needed. */
    private void cut(String sheet, String to, int x, int y, int w, int h, int base) {
        if (files.containsKey(T + sheet) && !files.containsKey(T + to + ".png")) cuts.put(T + to + ".png", new Cut(T + sheet, x, y, w, h, base));
    }
}
