package com.krovex.launcher.modpack;

import com.krovex.launcher.model.Installation;
import com.krovex.theme.json.Json;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileVisitOption;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Exports an instance as a Modrinth modpack ({@code .mrpack}: {@code modrinth.index.json} + an {@code overrides/} folder), which
 * the Krovex launcher, the Modrinth App and other launchers can import. It is the ONLY way personal Krovex setup travels
 * to another person. Everything is bundled under {@code overrides/} (nothing is downloaded on import).
 *
 * Privacy rules (enforced here, not by the UI):
 *  - sign-in data never leaves: anything that looks like a session / token / credential / account store is skipped
 *    from "Mod Configs/Data" ({@link #isSensitive}), including the Krovex client's own Spotify credential file;
 *  - "Krovex Settings" exports exactly the client's settings files (modules, HUD layout, theme, sky, music look,
 *    colour grade, style) as real {@code config/krovex-client/...} entries, so importing the pack applies them;
 *    nothing else from that folder (credentials, caches, local file paths) is included.
 */
public final class KrovexPackExporter {
    private static final String KROVEX_CONFIG = "krovex-client";
    /** The client's settings files that "Krovex Settings" exports (all plain preferences, no credentials). */
    private static final List<String> KROVEX_SETTINGS_FILES = List.of(
            "modules.json", "hud-profiles.json", "music-preferences.json", "sky-presets.json",
            "style-preference.json", "color-grade.json", "escape-menu.json", "popup-preference.json");
    /** Words that mark a file as holding a sign-in, a credential or something financial: never exported. */
    private static final List<String> SENSITIVE_MARKERS = List.of(
            "token", "session", "credential", "secret", "password", "passwd", "auth", "account", "login", "cookie",
            "apikey", "api_key", "payment", "spotify", ".key", ".pem", ".p12", ".jks", "ias.json", "lyrics-cache", "proxies", "proxy", "slot-locks", "chat-words", "tier-cache", "palette-recent", ".broken", "cover.png");

    private final OptionsFileSplitter optionsFileSplitter = new OptionsFileSplitter();

    /** Receives how many bytes of the export have been written so far, and the expected total. */
    public interface Progress { void update(long doneBytes, long totalBytes); }

    private Progress progress;
    private long done, total, lastReport;

    /** True when a path (relative to the config folder) must never be put in an export. */
    static boolean isSensitive(String relativePath) {
        String p = relativePath.replace('\\', '/').toLowerCase(java.util.Locale.ROOT);
        for (String marker : SENSITIVE_MARKERS) if (p.contains(marker)) return true;
        return false;
    }

    public long estimateSizeBytes(Installation installation, Set<ContentCategory> selected) {
        return estimateSizeBytes(installation, selected, Set.of());
    }

    /**
     * @param excluded individual files or pack folders left out of the pack, as paths like {@code mods/Name.jar}
     *                 (the same items the instance page can switch off)
     */
    public long estimateSizeBytes(Installation installation, Set<ContentCategory> selected, Set<String> excluded) {
        long total = 0L;
        if (selected.contains(ContentCategory.MODS)) total += dirSize(installation.modsDirectory(), false, "mods", excluded);
        if (selected.contains(ContentCategory.TEXTURE_PACKS)) total += dirSize(installation.resourcePacksDirectory(), false, "resourcepacks", excluded);
        if (selected.contains(ContentCategory.SHADERS)) total += dirSize(installation.shaderPacksDirectory(), false, "shaderpacks", excluded);
        if (selected.contains(ContentCategory.MOD_CONFIGS)) total += dirSize(installation.configDirectory(), true);
        if (selected.contains(ContentCategory.GAME_OPTIONS) || selected.contains(ContentCategory.KEYBINDS)) {
            total += fileSize(installation.gameDirectory().resolve("options.txt"));
        }
        if (selected.contains(ContentCategory.KROVEX_SETTINGS)) {
            Path krovex = installation.configDirectory().resolve(KROVEX_CONFIG);
            for (String name : KROVEX_SETTINGS_FILES) total += fileSize(krovex.resolve(name));
            total += dirSize(krovex.resolve("themes"), false);
        }
        return total;
    }

    private long dirSize(Path dir, boolean filterSensitive) {
        return dirSize(dir, filterSensitive, null, Set.of());
    }

    /**
     * The launcher keeps a DISABLED pack folder in a hidden {@code .krovex-disabled} folder (named {@code Name.disabled}); in a
     * pack it is shipped as {@code Name.disabled} right beside the enabled content, so importing it brings it back disabled.
     * (Disabled files are already stored as {@code Name.jar.disabled} and are copied as they are.)
     */
    private static String effective(String relative) {
        String hidden = ".krovex-disabled/";
        return relative.startsWith(hidden) ? relative.substring(hidden.length()) : relative;
    }

    /** True when a file inside mods/resourcepacks/shaderpacks was switched off in the export page. */
    private static boolean left(String keyPrefix, String relative, Set<String> excluded) {
        if (keyPrefix == null) return false;
        String shipped = effective(relative);
        String top = shipped.contains("/") ? shipped.substring(0, shipped.indexOf('/')) : shipped;
        return excluded.contains(keyPrefix + "/" + top);
    }

    private long dirSize(Path dir, boolean filterSensitive, String keyPrefix, Set<String> excluded) {
        if (!Files.isDirectory(dir)) return 0L;
        try (Stream<Path> walk = Files.walk(dir, new FileVisitOption[0])) {
            return walk.filter(p -> Files.isRegularFile(p, new LinkOption[0]))
                    .filter(p -> !filterSensitive || !isSensitive(dir.relativize(p).toString()))
                    .filter(p -> !left(keyPrefix, dir.relativize(p).toString().replace('\\', '/'), excluded))
                    .mapToLong(this::fileSize).sum();
        } catch (IOException e) {
            return 0L;
        }
    }

    private long fileSize(Path file) {
        try {
            return Files.isRegularFile(file, new LinkOption[0]) ? Files.size(file) : 0L;
        } catch (IOException e) {
            return 0L;
        }
    }

    public void export(Installation installation, Set<ContentCategory> selected, KrovexSettingsBundle settingsBundle, Path destinationZip) throws IOException {
        export(installation, selected, settingsBundle, destinationZip, null);
    }

    public void export(Installation installation, Set<ContentCategory> selected, KrovexSettingsBundle settingsBundle, Path destinationZip, Progress listener) throws IOException {
        export(installation, selected, Set.of(), settingsBundle, destinationZip, listener);
    }

    public void export(Installation installation, Set<ContentCategory> selected, Set<String> excluded, KrovexSettingsBundle settingsBundle, Path destinationZip, Progress listener) throws IOException {
        this.progress = listener;
        this.done = 0;
        this.total = Math.max(1, estimateSizeBytes(installation, selected, excluded));
        this.lastReport = 0;
        report(true);
        EnumSet<ContentCategory> included = EnumSet.noneOf(ContentCategory.class);
        included.addAll(selected);
        Files.createDirectories(destinationZip.getParent());
        Set<String> written = new HashSet<>();
        try (OutputStream fos = Files.newOutputStream(destinationZip); ZipOutputStream zos = new ZipOutputStream(fos)) {
            writeEntry(zos, written, "modrinth.index.json", modrinthIndex(installation).getBytes(StandardCharsets.UTF_8));
            if (included.contains(ContentCategory.MODS)) addDirectory(zos, written, installation.modsDirectory(), "overrides/mods", false, "mods", excluded);
            if (included.contains(ContentCategory.TEXTURE_PACKS)) addDirectory(zos, written, installation.resourcePacksDirectory(), "overrides/resourcepacks", false, "resourcepacks", excluded);
            if (included.contains(ContentCategory.SHADERS)) addDirectory(zos, written, installation.shaderPacksDirectory(), "overrides/shaderpacks", false, "shaderpacks", excluded);
            if (included.contains(ContentCategory.MOD_CONFIGS)) addDirectory(zos, written, installation.configDirectory(), "overrides/config", true);
            if (included.contains(ContentCategory.GAME_OPTIONS) || included.contains(ContentCategory.KEYBINDS)) {
                Path tempOptions = Files.createTempFile("krovex-export-options", ".txt");
                try {
                    optionsFileSplitter.writeSelected(installation.gameDirectory().resolve("options.txt"), tempOptions,
                            included.contains(ContentCategory.GAME_OPTIONS), included.contains(ContentCategory.KEYBINDS));
                    writeEntry(zos, written, "overrides/options.txt", Files.readAllBytes(tempOptions));
                } finally {
                    Files.deleteIfExists(tempOptions);
                }
            }
            if (included.contains(ContentCategory.KROVEX_SETTINGS)) {
                addKrovexSettings(zos, written, installation.configDirectory().resolve(KROVEX_CONFIG));
            }
        }
        done = total;
        report(true);
    }

    /** The client's own settings as real config entries (so importing the pack applies them), minus anything personal. */
    private void addKrovexSettings(ZipOutputStream zos, Set<String> written, Path krovexConfig) throws IOException {
        for (String name : KROVEX_SETTINGS_FILES) {
            Path file = krovexConfig.resolve(name);
            if (!Files.isRegularFile(file)) continue;
            byte[] bytes = Files.readAllBytes(file);
            writeEntry(zos, written, "overrides/config/" + KROVEX_CONFIG + "/" + name, bytes);
        }
        Path themes = krovexConfig.resolve("themes");
        if (Files.isDirectory(themes)) addDirectory(zos, written, themes, "overrides/config/" + KROVEX_CONFIG + "/themes", true);
    }

    /** A saved music setup points at a lyrics file on the exporter's disk: that path is theirs alone. */
    @SuppressWarnings("unchecked")
    private static byte[] withoutLocalPaths(byte[] json) {
        try {
            Map<String, Object> m = Json.parseObject(new String(json, StandardCharsets.UTF_8));
            m.put("lyricsFilePath", null);
            return Json.write(m, true).getBytes(StandardCharsets.UTF_8);
        } catch (RuntimeException e) {
            return json;
        }
    }

    private void addDirectory(ZipOutputStream zos, Set<String> written, Path dir, String zipPrefix, boolean filterSensitive) throws IOException {
        addDirectory(zos, written, dir, zipPrefix, filterSensitive, null, Set.of());
    }

    private void addDirectory(ZipOutputStream zos, Set<String> written, Path dir, String zipPrefix, boolean filterSensitive,
                              String keyPrefix, Set<String> excluded) throws IOException {
        if (!Files.isDirectory(dir)) return;
        try (Stream<Path> stream = Files.walk(dir, new FileVisitOption[0])) {
            for (Path file : stream.filter(p -> Files.isRegularFile(p, new LinkOption[0])).toList()) {
                String relative = dir.relativize(file).toString().replace('\\', '/');
                if (filterSensitive && isSensitive(relative)) continue;
                if (left(keyPrefix, relative, excluded)) continue;
                String entryName = zipPrefix + "/" + (keyPrefix != null ? effective(relative) : relative);
                if (entryName.equals("overrides/config/" + KROVEX_CONFIG + "/music-preferences.json")) writeEntry(zos, written, entryName, Files.readAllBytes(file));
                else writeFile(zos, written, entryName, file);
            }
        }
    }

    /** Streams a file into the zip in chunks (progress moves while a big mod or resource pack is written). */
    private void writeFile(ZipOutputStream zos, Set<String> written, String name, Path file) throws IOException {
        if (!written.add(name)) return;
        zos.putNextEntry(new ZipEntry(name));
        try (var in = Files.newInputStream(file)) {
            byte[] buffer = new byte[256 * 1024];
            for (int read; (read = in.read(buffer)) > 0; ) {
                zos.write(buffer, 0, read);
                done += read;
                report(false);
            }
        }
        zos.closeEntry();
    }

    private void report(boolean force) {
        if (progress == null) return;
        long now = System.nanoTime();
        if (force || now - lastReport > 80_000_000L) {
            lastReport = now;
            progress.update(Math.min(done, total), total);
        }
    }

    /** Writes an entry once: a file asked for by two categories (Mod Configs and Krovex Settings) must not duplicate. */
    private void writeEntry(ZipOutputStream zos, Set<String> written, String name, byte[] content) throws IOException {
        if (!written.add(name)) return;
        // wherever it comes from (Mod Configs or Krovex Settings), the saved music setup loses the exporter's local lyrics file path
        if (name.equals("overrides/config/" + KROVEX_CONFIG + "/music-preferences.json")) content = withoutLocalPaths(content);
        zos.putNextEntry(new ZipEntry(name));
        zos.write(content);
        zos.closeEntry();
        done += content.length;
        report(false);
    }

    public static String suggestedFileName(Installation installation) {
        String safe = (installation.name() + "-" + installation.minecraftVersion() + "-" + installation.loader().name().toLowerCase()).replaceAll("[^a-zA-Z0-9_.-]", "_");
        return safe + ".mrpack";
    }

    /** The pack description Modrinth-format importers read: game, versions and the mod loader (files are all bundled as overrides). */
    private static String modrinthIndex(Installation installation) {
        Map<String, Object> dependencies = new java.util.LinkedHashMap<>();
        dependencies.put("minecraft", installation.minecraftVersion());
        String loaderVersion = installation.loaderVersion();
        String key = switch (installation.loader()) {
            case FABRIC -> "fabric-loader";
            case QUILT -> "quilt-loader";
            case FORGE -> "forge";
            case NEOFORGE -> "neoforge";
            default -> null;
        };
        if (key != null && loaderVersion != null && !loaderVersion.isBlank()) dependencies.put(key, loaderVersion);
        Map<String, Object> index = new java.util.LinkedHashMap<>();
        index.put("formatVersion", 1L);
        index.put("game", "minecraft");
        index.put("versionId", "1.0.0");
        index.put("name", installation.name());
        index.put("summary", "Exported from the Krovex Launcher");
        index.put("files", new java.util.ArrayList<Object>());
        index.put("dependencies", dependencies);
        return Json.write(index, true);
    }
}
