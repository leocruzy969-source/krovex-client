package com.krovex.launcher.ui.screens;

import com.krovex.launcher.model.Installation;
import com.krovex.launcher.model.InstallationStore;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collection;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * After a modpack was imported into the Krovex launcher: packs shared from Krovex carry the Krovex mod jar (so other
 * launchers get Krovex) and a root {@code krovex-instance.json} with the sender's launcher settings. Here the launcher
 * adds its own up-to-date managed copy at launch, so the pack's Krovex jar is removed again (and a Fabric API the
 * exporter says it added), while the Krovex settings in {@code config/krovex-client} stay. Sane launcher settings from
 * the json are applied to the new instance. Never reads paths or accounts from the pack.
 */
final class KrovexPackImport {
    static final String FILE = "krovex-instance.json";

    private KrovexPackImport() {}

    /** Never throws: a pack without Krovex data, or a broken json, just leaves the instance as imported. */
    static void afterImport(Path archive, Installation made, InstallationStore store) {
        if (made == null) return;
        Map<String, Object> info = null;
        try {
            info = read(archive);
        } catch (IOException | RuntimeException ignored) {
            // not a Krovex pack, or an unreadable json
        }
        try {
            removeKrovexJars(made.modsDirectory(), addedByKrovex(info));
        } catch (IOException | RuntimeException ignored) {
            // a locked file is left alone
        }
        if (info != null) {
            try {
                if (apply(info, made)) store.save();
            } catch (RuntimeException ignored) {
                // keep the defaults
            }
        }
    }

    static Map<String, Object> read(Path archive) throws IOException {
        if (archive == null || !Files.isRegularFile(archive)) return null;
        try (ZipFile zip = new ZipFile(archive.toFile())) {
            ZipEntry entry = zip.getEntry(FILE);
            if (entry == null || entry.isDirectory()) return null;
            try (InputStream in = zip.getInputStream(entry)) {
                byte[] bytes = in.readNBytes(256 * 1024);
                return com.krovex.theme.json.Json.parseObject(new String(bytes, StandardCharsets.UTF_8));
            }
        }
    }

    /** File names (lower case) the exporter says it added on its own, e.g. the bundled Fabric API. */
    static Set<String> addedByKrovex(Map<String, Object> info) {
        Set<String> names = new HashSet<>();
        if (info == null) return names;
        for (String key : new String[] {"addedByExport", "krovexAdded","addedByKrovex", "addedJars", "krovexAddedJars", "added"}) {
            Object value = info.get(key);
            if (value instanceof Collection<?> list) {
                for (Object item : list) if (item != null) names.add(fileName(item.toString()));
            } else if (value instanceof String text && !text.isBlank()) {
                names.add(fileName(text));
            }
        }
        for (String key : new String[] {"krovexFabricApi", "fabricApiJar", "fabricApi"}) {
            if (info.get(key) instanceof String text && !text.isBlank()) names.add(fileName(text));
        }
        Object mod = info.get("krovexMod");
        if (mod instanceof String text && !text.isBlank()) names.add(fileName(text));
        names.remove("");
        return names;
    }

    private static String fileName(String value) {
        String name = value.replace('\\', '/');
        name = name.substring(name.lastIndexOf('/') + 1);
        return name.trim().toLowerCase(Locale.ROOT);
    }

    static boolean isKrovexJar(String fileName) {
        return fileName.toLowerCase(Locale.ROOT).startsWith("krovex-client");
    }

    static int removeKrovexJars(Path mods, Set<String> added) throws IOException {
        if (mods == null || !Files.isDirectory(mods)) return 0;
        int removed = 0;
        try (DirectoryStream<Path> files = Files.newDirectoryStream(mods)) {
            for (Path file : files) {
                if (!Files.isRegularFile(file)) continue;
                String lower = file.getFileName().toString().toLowerCase(Locale.ROOT);
                String bare = lower.endsWith(".disabled") ? lower.substring(0, lower.length() - ".disabled".length()) : lower;
                if (!bare.endsWith(".jar")) continue;
                boolean krovex = isKrovexJar(bare) || added.contains(bare) && bare.startsWith("krovex");
                boolean fabricByKrovex = added.contains(bare) && bare.startsWith("fabric-api");
                if (!krovex && !fabricByKrovex) continue;
                try {
                    Files.delete(file);
                    removed++;
                } catch (IOException ignored) {
                    // locked: leave it
                }
            }
        }
        return removed;
    }

    /** Applies the values that are present and sane; true when anything changed. */
    static boolean apply(Map<String, Object> info, Installation made) {
        boolean changed = false;
        Integer min = number(info, 256, 65536, "memoryMinMb", "minMemoryMb", "memoryMin", "minMemory");
        Integer max = number(info, 512, 65536, "memoryMaxMb", "maxMemoryMb", "memoryMax", "maxMemory", "memoryMb", "memory");
        if (max != null) {
            made.setMemoryMaxMb(max);
            if (made.memoryMinMb() > max) made.setMemoryMinMb(max);
            changed = true;
        }
        if (min != null) {
            int cap = made.memoryMaxMb();
            made.setMemoryMinMb(cap > 0 ? Math.min(min, cap) : min);
            changed = true;
        }
        Integer width = number(info, 320, 16384, "windowWidth", "width");
        Integer height = number(info, 240, 16384, "windowHeight", "height");
        if (width != null && height != null) {
            made.setWindowWidth(width);
            made.setWindowHeight(height);
            changed = true;
        }
        if (info.get("fullscreen") instanceof Boolean full) {
            made.setFullscreen(full);
            changed = true;
        }
        return changed;
    }

    private static Integer number(Map<String, Object> info, int low, int high, String... keys) {
        for (String key : keys) {
            Object value = info.get(key);
            if (value instanceof Map<?, ?> nested) {          // e.g. "memory": {"min": 2048, "max": 6144}
                Object pick = key.toLowerCase(Locale.ROOT).contains("min") ? nested.get("min") : nested.get("max");
                value = pick;
            }
            double number;
            if (value instanceof Number n) number = n.doubleValue();
            else if (value instanceof String text) {
                try { number = Double.parseDouble(text.trim()); } catch (NumberFormatException e) { continue; }
            } else continue;
            if (Double.isNaN(number) || number < low || number > high) continue;
            return (int) Math.round(number);
        }
        return null;
    }
}
