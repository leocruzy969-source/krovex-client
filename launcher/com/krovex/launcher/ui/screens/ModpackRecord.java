package com.krovex.launcher.ui.screens;

import com.krovex.launcher.model.Installation;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Remembers which files of an instance came from the modpack it was imported from, so the Content tab can show them
 * as "Modpack content" and everything added later as "Additional content".
 *
 * Kept in {@code <game folder>/.krovex-modpack.txt}: first line {@code name=<pack name>}, then one line per file,
 * {@code <folder>/<file name>} in lower case and without a ".disabled" ending (so switching a file off keeps it in
 * the pack). Written once, right after the import. Deleting the file ("Unlink modpack") turns the instance back into
 * a normal one; nothing else reads it.
 */
final class ModpackRecord {
    static final String FILE = ".krovex-modpack.txt";

    private ModpackRecord() { }

    /** The pack an instance was made from: its name and the keys of its files. */
    record Pack(String name, Set<String> keys) {
        boolean has(Path file) {
            String key = key(file);
            return key != null && keys.contains(key);
        }
    }

    private static String plain(String name) {
        String lower = name.toLowerCase(Locale.ROOT);
        return lower.endsWith(".disabled") ? lower.substring(0, lower.length() - ".disabled".length()) : lower;
    }

    /** {@code mods/sodium.jar} for a file in a content folder (also for a pack folder parked in ".krovex-disabled"). */
    static String key(Path file) {
        if (file == null || file.getFileName() == null) return null;
        Path folder = file.getParent();
        if (folder != null && folder.getFileName() != null && folder.getFileName().toString().equals(".krovex-disabled")) {
            folder = folder.getParent();
        }
        if (folder == null || folder.getFileName() == null) return null;
        return folder.getFileName().toString().toLowerCase(Locale.ROOT) + "/" + plain(file.getFileName().toString());
    }

    /** Right after an import: everything that is in the content folders now belongs to the pack. */
    static void write(Installation installation, String packName) throws IOException {
        Set<String> keys = new LinkedHashSet<>();
        for (Path folder : new Path[] {installation.modsDirectory(), installation.resourcePacksDirectory(),
                installation.shaderPacksDirectory()}) {
            collect(folder, keys);
            if (folder != null) collect(folder.resolve(".krovex-disabled"), keys);
        }
        save(installation.gameDirectory(), packName == null || packName.isBlank() ? installation.name() : packName, keys);
    }

    /** Notes down the pack's name and the keys of its files. */
    static void save(Path gameDirectory, String packName, Set<String> keys) throws IOException {
        List<String> lines = new ArrayList<>();
        String name = packName == null ? "" : packName.replaceAll("[\\r\\n]+", " ").strip();
        lines.add("name=" + (name.isEmpty() ? "Modpack" : name));
        lines.addAll(keys);
        Files.write(gameDirectory.resolve(FILE), lines, StandardCharsets.UTF_8);
    }

    private static void collect(Path folder, Set<String> keys) {
        if (folder == null || !Files.isDirectory(folder)) return;
        try (var children = Files.list(folder)) {
            for (Path child : (Iterable<Path>) children::iterator) {
                if (child.getFileName().toString().startsWith(".")) continue;      // the launcher's own helper folders
                String key = key(child);
                if (key != null) keys.add(key);
            }
        } catch (IOException ignored) {
            // an unreadable folder adds nothing
        }
    }

    /** What {@link #link} found: the pack's name, how many instance files belong to it, how many the pack lists. */
    record Linked(String name, int matched, int listed) { }

    private static final java.util.regex.Pattern CONTENT = java.util.regex.Pattern.compile(
            "^(?:(?:client-|server-)?overrides/)?(mods|resourcepacks|shaderpacks)/([^/]+)(?:/.*)?$");
    private static final java.util.regex.Pattern INDEX_PATH = java.util.regex.Pattern.compile(
            "\"path\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"");
    private static final java.util.regex.Pattern INDEX_NAME = java.util.regex.Pattern.compile(
            "\"name\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"");

    /** A file name without its version: "sodium-fabric-0.8.14+mc1.21.11.jar" and "...-0.8.15..." give the same. */
    static String stem(String key) {
        int slash = key.indexOf('/');
        String name = key.substring(slash + 1).replaceFirst("\\.(jar|zip)$", "").replaceFirst("[-_ +]v?\\d.*$", "");
        return key.substring(0, slash + 1) + (name.isEmpty() ? key.substring(slash + 1) : name);
    }

    /**
     * For an instance that was imported before the launcher kept a record: reads the file list of the pack file
     * (.mrpack: modrinth.index.json plus overrides; other packs: their mods / resourcepacks / shaderpacks entries)
     * and marks the instance files that belong to it. A file counts when its name is in the pack, or when it is the
     * same file in another version (an update since the import). Nothing in the instance is changed.
     */
    static Linked link(Installation installation, Path archive) throws IOException {
        Set<String> listed = new LinkedHashSet<>();
        String name = null;
        try (java.util.zip.ZipFile zip = new java.util.zip.ZipFile(archive.toFile())) {
            var entries = zip.entries();
            while (entries.hasMoreElements()) {
                var entry = entries.nextElement();
                String path = entry.getName().replace('\\', '/');
                var content = CONTENT.matcher(path);
                if (content.matches() && !content.group(2).startsWith(".")) {
                    listed.add(content.group(1).toLowerCase(Locale.ROOT) + "/" + plain(content.group(2)));
                }
                if (path.equals("modrinth.index.json") && entry.getSize() < 32L * 1024 * 1024) {
                    String json;
                    try (var in = zip.getInputStream(entry)) {
                        json = new String(in.readAllBytes(), StandardCharsets.UTF_8);
                    }
                    var paths = INDEX_PATH.matcher(json);
                    while (paths.find()) {
                        var file = CONTENT.matcher(paths.group(1).replace("\\/", "/").replace("\\\\", "/"));
                        if (file.matches()) listed.add(file.group(1).toLowerCase(Locale.ROOT) + "/" + plain(file.group(2)));
                    }
                    // the pack's own name is the first "name" that is not inside the files list
                    int files = json.indexOf("\"files\"");
                    var names = INDEX_NAME.matcher(json);
                    while (names.find()) {
                        if (files < 0 || names.start() < files || names.start() > json.lastIndexOf(']')) {
                            name = names.group(1).replace("\\\"", "\"").replace("\\\\", "\\");
                            break;
                        }
                    }
                }
            }
        }
        if (listed.isEmpty()) throw new IOException("This file lists no mods or packs.");
        Set<String> stems = new LinkedHashSet<>();
        for (String key : listed) stems.add(stem(key));
        Set<String> present = new LinkedHashSet<>();
        for (Path folder : new Path[] {installation.modsDirectory(), installation.resourcePacksDirectory(),
                installation.shaderPacksDirectory()}) {
            collect(folder, present);
            if (folder != null) collect(folder.resolve(".krovex-disabled"), present);
        }
        List<String> lines = new ArrayList<>();
        if (name == null || name.isBlank()) {
            name = archive.getFileName().toString().replaceFirst("(?i)\\.(mrpack|krovexpack|zip)$", "");
        }
        name = name.replaceAll("[\\r\\n]+", " ").strip();
        lines.add("name=" + name);
        for (String key : present) {
            if (key.contains("krovex-client")) continue;                          // the launcher's own mod is never pack content
            if (listed.contains(key) || stems.contains(stem(key))) lines.add(key);
        }
        if (lines.size() == 1) throw new IOException("None of this instance's files are in that modpack.");
        Files.write(installation.gameDirectory().resolve(FILE), lines, StandardCharsets.UTF_8);
        return new Linked(name, lines.size() - 1, listed.size());
    }

    /** Null when the instance was not imported from a modpack (or was unlinked). */
    static Pack read(Path gameDirectory) {
        Path file = gameDirectory.resolve(FILE);
        if (!Files.isRegularFile(file)) return null;
        try {
            List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
            if (lines.isEmpty() || !lines.get(0).startsWith("name=")) return null;
            Set<String> keys = new LinkedHashSet<>();
            for (String line : lines.subList(1, lines.size())) {
                if (!line.isBlank()) keys.add(line.strip().toLowerCase(Locale.ROOT));
            }
            String name = lines.get(0).substring("name=".length()).strip();
            return new Pack(name.isEmpty() ? "Modpack" : name, keys);
        } catch (IOException | RuntimeException unreadable) {
            return null;
        }
    }

    /** A pack file got a new file name (an update, or its undo): it stays part of the pack. */
    static void renamed(Path contentFolder, String oldName, String newName) {
        if (contentFolder == null || contentFolder.getParent() == null) return;
        Path file = contentFolder.getParent().resolve(FILE);
        if (!Files.isRegularFile(file)) return;
        String before = key(contentFolder.resolve(oldName)), after = key(contentFolder.resolve(newName));
        if (before == null || after == null || before.equals(after)) return;
        try {
            List<String> lines = new ArrayList<>(Files.readAllLines(file, StandardCharsets.UTF_8));
            boolean changed = false;
            for (int index = 1; index < lines.size(); index++) {
                if (lines.get(index).strip().equalsIgnoreCase(before)) {
                    lines.set(index, after);
                    changed = true;
                }
            }
            if (changed) Files.write(file, lines, StandardCharsets.UTF_8);
        } catch (IOException | RuntimeException ignored) {
            // the file then shows under Additional content; nothing else depends on it
        }
    }

    /** "Unlink modpack": the files stay, the instance just stops treating them as a pack. */
    static boolean unlink(Path gameDirectory) {
        try {
            ModrinthPacks.unlink(gameDirectory);                                  // no pack, no pack updates
            return Files.deleteIfExists(gameDirectory.resolve(FILE));
        } catch (IOException error) {
            return false;
        }
    }
}
