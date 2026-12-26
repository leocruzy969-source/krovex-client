package com.krovex.launcher.modpack;

import com.krovex.launcher.launch.ManagedClientMod;
import com.krovex.launcher.model.Installation;
import com.krovex.theme.json.Json;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileVisitOption;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.LinkedHashMap;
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
 * What always goes in:
 *  - the Krovex mod (and Fabric API when the exported mods have none) for instances the launcher's bundled build supports,
 *    whatever the player switched on: the Krovex launcher adds that jar at launch, so without this a pack opened in the
 *    Modrinth App / Prism would have no Krovex;
 *  - {@code krovex-instance.json} at the zip root (other launchers ignore unknown root files): the instance's non-personal
 *    launcher settings plus a marker naming the jars the export added, so the Krovex launcher can leave them out again.
 *
 * Privacy rules (enforced here, not by the UI):
 *  - sign-in data never leaves: anything that looks like a session / token / credential / account store is skipped
 *    ({@link #isSensitive}), including the Krovex client's own Spotify credential file;
 *  - "Krovex Settings" exports the client's whole config folder minus personal files, logs and caches
 *    ({@link #isKrovexPrivate}); sharing switches, favourite servers and "already seen" markers are taken out of the
 *    files that hold them; the saved music setup loses its local lyrics file path, and
 *    the lyrics files a player imported ({@code lyrics-own}) stay here;
 *  - worlds ("Worlds", off by default) are copied whole, except the game's {@code session.lock}.
 */
public final class KrovexPackExporter {
    private static final String KROVEX_CONFIG = "krovex-client";
    /** Words that mark a file as holding a sign-in, a credential or something financial: never exported. */
    private static final List<String> SENSITIVE_MARKERS = List.of(
            "token", "session", "credential", "secret", "password", "passwd", "auth", "account", "login", "cookie",
            "apikey", "api_key", "payment", "spotify", ".key", ".pem", ".p12", ".jks", "ias.json", "lyrics-cache", "lyrics-own", "proxies", "proxy", "slot-locks", "chat-words", "tier-cache", "palette-recent", ".broken", "cover.png",
            "offline-key", "game-link", "auto-configs");
    /** Files of the Krovex config folder that are personal, local to this PC, logs or caches (path inside that folder). */
    private static final List<String> KROVEX_PRIVATE = List.of(
            "stats.json", "servers-played", "enderchest", "waypoints.json", "server-notes", "saved-outfits", "cursor-log", "crash-shown", "join-on-start", "friends-read", "update-notes-seen",
            "storm-picture", "screenshot-clipboard", "intro-capture", "perf-test", ".marker", ".flag", ".hprof", ".phd", "hs_err_pid", "replay_pid", ".log", ".tmp", ".ps1", ".vbs");
    /** Sub-folders of the Krovex config folder that are caches or downloads, never settings. */
    private static final List<String> KROVEX_PRIVATE_FOLDERS = List.of("update/", "sky-previews/", "lyrics-cache/", "lyrics-own/", "lobby-servers/", "sky-images/");
    /** Module values that are the player's own sharing choices (same list as the mod's share codes leave out). */
    private static final Map<String, List<String>> PRIVATE_MODULE_VALUES = Map.of(
            "capes", List.of("online", "friends", "friendsServer", "friendsNotify", "friendsAskNotify", "friendsRequestNotify", "partySky", "deletedSeen", "lobbyWalkIn"),
            "discord-rpc", List.of("server"));
    /** ui-settings.json keys that describe this PC's history, not a look or a setting. */
    private static final List<String> PRIVATE_UI_KEYS = List.of(
            "lastVersion", "notesSeen", "previousVersion", "lastCrashSeen", "lastNativeCrashSeen", "favouriteServers");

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

    /** True when a path inside the Krovex config folder is personal, a log or a cache. */
    static boolean isKrovexPrivate(String relativePath) {
        String p = relativePath.replace('\\', '/').toLowerCase(java.util.Locale.ROOT);
        for (String folder : KROVEX_PRIVATE_FOLDERS) if (p.startsWith(folder)) return true;
        for (String marker : KROVEX_PRIVATE) if (p.contains(marker)) return true;
        return false;
    }

    /** A path relative to the config folder that must stay out of a pack. */
    private static boolean isPrivateConfig(String configRelative) {
        String p = configRelative.replace('\\', '/');
        if (isSensitive(p)) return true;
        String prefix = KROVEX_CONFIG + "/";
        return p.startsWith(prefix) && isKrovexPrivate(p.substring(prefix.length()));
    }

    public long estimateSizeBytes(Installation installation, Set<ContentCategory> selected) {
        return estimateSizeBytes(installation, selected, Set.of());
    }

    /**
     * @param excluded individual files or pack folders left out of the pack, as paths like {@code mods/Name.jar} or
     *                 {@code saves/World} (the same items the export page can switch off)
     */
    public long estimateSizeBytes(Installation installation, Set<ContentCategory> selected, Set<String> excluded) {
        long total = 0L;
        if (selected.contains(ContentCategory.MODS)) total += dirSize(installation.modsDirectory(), null, "mods", excluded);
        if (selected.contains(ContentCategory.TEXTURE_PACKS)) total += dirSize(installation.resourcePacksDirectory(), null, "resourcepacks", excluded);
        if (selected.contains(ContentCategory.SHADERS)) total += dirSize(installation.shaderPacksDirectory(), null, "shaderpacks", excluded);
        if (selected.contains(ContentCategory.WORLDS)) total += dirSize(installation.savesDirectory(), null, "saves", excluded);
        if (selected.contains(ContentCategory.MOD_CONFIGS)) total += dirSize(installation.configDirectory(), "", null, Set.of());
        if (selected.contains(ContentCategory.GAME_OPTIONS) || selected.contains(ContentCategory.KEYBINDS)) {
            total += fileSize(installation.gameDirectory().resolve("options.txt"));
        }
        if (selected.contains(ContentCategory.KROVEX_SETTINGS) && !selected.contains(ContentCategory.MOD_CONFIGS)) {
            total += dirSize(installation.configDirectory().resolve(KROVEX_CONFIG), KROVEX_CONFIG + "/", null, Set.of());
        }
        return total;
    }

    /** Size of the launcher's own jars the pack will carry (the Krovex mod, Fabric API when needed): always included. */
    public long bundledSizeBytes(Installation installation, Set<ContentCategory> selected, Set<String> excluded) {
        long total = 0L;
        for (String jar : bundledToAdd(installation, selected, excluded)) total += bundledSize(jar);
        return total;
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

    /** True when a file inside mods/resourcepacks/shaderpacks/saves was switched off in the export page (or never travels). */
    private static boolean left(String keyPrefix, String relative, Set<String> excluded) {
        if (keyPrefix == null) return false;
        String shipped = effective(relative);
        if ("saves".equals(keyPrefix) && (shipped.equals("session.lock") || shipped.endsWith("/session.lock"))) return true;
        String top = shipped.contains("/") ? shipped.substring(0, shipped.indexOf('/')) : shipped;
        return excluded.contains(keyPrefix + "/" + top);
    }

    /** @param privacyPrefix null = no privacy filter; otherwise the path of {@code dir} inside the config folder ("" = config itself) */
    private long dirSize(Path dir, String privacyPrefix, String keyPrefix, Set<String> excluded) {
        if (!Files.isDirectory(dir)) return 0L;
        try (Stream<Path> walk = Files.walk(dir, new FileVisitOption[0])) {
            return walk.filter(p -> Files.isRegularFile(p, new LinkOption[0]))
                    .filter(p -> privacyPrefix == null || !isPrivateConfig(privacyPrefix + dir.relativize(p).toString().replace('\\', '/')))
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

    // ------------------------------------------------------------------ the Krovex mod, always in the pack

    /**
     * The launcher's own jars this pack needs: the Krovex mod unless an enabled krovex-client jar is among the exported mods,
     * and Fabric API unless an enabled fabric-api jar is. Only for instances the bundled build supports (1.21.11 Fabric).
     */
    private static List<String> bundledToAdd(Installation installation, Set<ContentCategory> selected, Set<String> excluded) {
        if (!ManagedClientMod.supports(installation.minecraftVersion(), installation.loader())) return List.of();
        Set<String> ids = new HashSet<>();
        Path mods = installation.modsDirectory();
        if (selected.contains(ContentCategory.MODS) && Files.isDirectory(mods)) {
            try (Stream<Path> files = Files.list(mods)) {
                for (Path jar : files.filter(p -> p.getFileName().toString().endsWith(".jar")).toList()) {
                    if (excluded.contains("mods/" + jar.getFileName())) continue;
                    String id = ManagedClientMod.modId(jar);
                    if (id != null) ids.add(id);
                }
            } catch (IOException ignored) { }
        }
        List<String> add = new ArrayList<>(2);
        if (!ids.contains("krovex-client")) add.add(ManagedClientMod.bundledKrovexName());
        if (!ids.contains("fabric-api")) add.add(ManagedClientMod.bundledFabricApiName());
        return add;
    }

    private static final Map<String, Long> BUNDLED_SIZES = new java.util.concurrent.ConcurrentHashMap<>();

    private static long bundledSize(String name) {
        return BUNDLED_SIZES.computeIfAbsent(name, n -> {
            try (InputStream in = ManagedClientMod.openBundled(n)) {
                return in.transferTo(OutputStream.nullOutputStream());
            } catch (IOException e) {
                return 0L;
            }
        });
    }

    // ------------------------------------------------------------------ export

    public void export(Installation installation, Set<ContentCategory> selected, KrovexSettingsBundle settingsBundle, Path destinationZip) throws IOException {
        export(installation, selected, settingsBundle, destinationZip, null);
    }

    public void export(Installation installation, Set<ContentCategory> selected, KrovexSettingsBundle settingsBundle, Path destinationZip, Progress listener) throws IOException {
        export(installation, selected, Set.of(), settingsBundle, destinationZip, listener);
    }

    public void export(Installation installation, Set<ContentCategory> selected, Set<String> excluded, KrovexSettingsBundle settingsBundle, Path destinationZip, Progress listener) throws IOException {
        this.progress = listener;
        this.done = 0;
        this.total = Math.max(1, estimateSizeBytes(installation, selected, excluded) + bundledSizeBytes(installation, selected, excluded));
        this.lastReport = 0;
        report(true);
        EnumSet<ContentCategory> included = EnumSet.noneOf(ContentCategory.class);
        included.addAll(selected);
        List<String> bundled = bundledToAdd(installation, included, excluded);
        Path parent = destinationZip.toAbsolutePath().getParent();
        if (parent != null) Files.createDirectories(parent);
        Set<String> written = new HashSet<>();
        try (OutputStream fos = Files.newOutputStream(destinationZip); ZipOutputStream zos = new ZipOutputStream(fos)) {
            writeEntry(zos, written, "modrinth.index.json", modrinthIndex(installation).getBytes(StandardCharsets.UTF_8));
            writeEntry(zos, written, "krovex-instance.json", instanceInfo(installation, bundled).getBytes(StandardCharsets.UTF_8));
            if (included.contains(ContentCategory.MODS)) addDirectory(zos, written, installation.modsDirectory(), "overrides/mods", null, "mods", excluded);
            for (String jar : bundled) {
                try (InputStream in = ManagedClientMod.openBundled(jar)) {
                    writeStream(zos, written, "overrides/mods/" + jar, in);
                }
            }
            if (included.contains(ContentCategory.TEXTURE_PACKS)) addDirectory(zos, written, installation.resourcePacksDirectory(), "overrides/resourcepacks", null, "resourcepacks", excluded);
            if (included.contains(ContentCategory.SHADERS)) addDirectory(zos, written, installation.shaderPacksDirectory(), "overrides/shaderpacks", null, "shaderpacks", excluded);
            if (included.contains(ContentCategory.WORLDS)) addDirectory(zos, written, installation.savesDirectory(), "overrides/saves", null, "saves", excluded);
            if (included.contains(ContentCategory.MOD_CONFIGS)) addDirectory(zos, written, installation.configDirectory(), "overrides/config", "", null, Set.of());
            if (included.contains(ContentCategory.GAME_OPTIONS) || included.contains(ContentCategory.KEYBINDS)) {
                Path tempOptions = Files.createTempFile("krovex-export-options", ".txt");
                try {
                    optionsFileSplitter.writeSelected(installation.gameDirectory().resolve("options.txt"), tempOptions,
                            included.contains(ContentCategory.GAME_OPTIONS), included.contains(ContentCategory.KEYBINDS));
                    // Minecraft keeps the address of the last server in here too
                    List<String> lines = new ArrayList<>(List.of(new String(Files.readAllBytes(tempOptions), StandardCharsets.UTF_8).split("\\R")));
                    lines.removeIf(l -> l.startsWith("lastServer:"));
                    writeEntry(zos, written, "overrides/options.txt", (String.join("\n", lines) + "\n").getBytes(StandardCharsets.UTF_8));
                } finally {
                    Files.deleteIfExists(tempOptions);
                }
            }
            if (included.contains(ContentCategory.KROVEX_SETTINGS)) {
                addDirectory(zos, written, installation.configDirectory().resolve(KROVEX_CONFIG),
                        "overrides/config/" + KROVEX_CONFIG, KROVEX_CONFIG + "/", null, Set.of());
            }
        }
        done = total;
        report(true);
    }

    /** The instance's launcher settings that are not personal (no account, no paths of this PC), at the zip root. */
    private static String instanceInfo(Installation installation, List<String> addedJars) {
        Map<String, Object> info = new LinkedHashMap<>();
        info.put("formatVersion", 1L);
        info.put("krovexManaged", Boolean.TRUE);
        info.put("krovexMod", ManagedClientMod.supports(installation.minecraftVersion(), installation.loader())
                ? ManagedClientMod.bundledKrovexName() : null);
        // the jars under overrides/mods that the export added from the launcher (not from the player's mods folder):
        // the Krovex launcher adds them itself at launch, so its importer can leave these files out
        info.put("addedByExport", new ArrayList<Object>(addedJars));
        info.put("name", installation.name());
        info.put("minecraftVersion", installation.minecraftVersion());
        info.put("loader", installation.loader().name());
        info.put("loaderVersion", installation.loaderVersion());
        info.put("memoryMinMb", (long) installation.memoryMinMb());
        info.put("memoryMaxMb", (long) installation.memoryMaxMb());
        info.put("windowWidth", (long) installation.windowWidth());
        info.put("windowHeight", (long) installation.windowHeight());
        info.put("fullscreen", installation.fullscreen());
        info.put("logoId", installation.logoId());
        return Json.write(info, true);
    }

    /** Takes the personal parts out of a Krovex settings file on its way into the pack (the file on disk is untouched). */
    @SuppressWarnings("unchecked")
    private static byte[] sanitize(String entryName, byte[] content) {
        String base = "overrides/config/" + KROVEX_CONFIG + "/";
        if (!entryName.startsWith(base)) return content;
        String name = entryName.substring(base.length());
        try {
            switch (name) {
                case "music-preferences.json" -> {
                    // points at a lyrics file on the exporter's disk: that path is theirs alone
                    Map<String, Object> m = Json.parseObject(new String(content, StandardCharsets.UTF_8));
                    m.put("lyricsFilePath", null);
                    return Json.write(m, true).getBytes(StandardCharsets.UTF_8);
                }
                case "ui-settings.json" -> {
                    Map<String, Object> m = Json.parseObject(new String(content, StandardCharsets.UTF_8));
                    PRIVATE_UI_KEYS.forEach(m::remove);
                    // the Lobby in a saved server spawn: made from the server's address, and the spawn itself stays here
                    if (m.get("lobbyScene") instanceof String place && place.startsWith("server:")) m.remove("lobbyScene");
                    return Json.write(m, true).getBytes(StandardCharsets.UTF_8);
                }
                case "modules.json" -> {
                    Map<String, Object> m = Json.parseObject(new String(content, StandardCharsets.UTF_8));
                    if (m.get("modules") instanceof List<?> modules) {
                        for (Object o : modules) {
                            if (!(o instanceof Map<?, ?> module)) continue;
                            List<String> keys = PRIVATE_MODULE_VALUES.get(String.valueOf(module.get("moduleId")));
                            if (keys != null && module.get("values") instanceof Map<?, ?> values) {
                                keys.forEach(((Map<String, Object>) values)::remove);
                            }
                        }
                    }
                    return Json.write(m, true).getBytes(StandardCharsets.UTF_8);
                }
                case "sky-presets.json" -> {
                    // an imported picture is saved with its full path, and that path has the Windows user name in it
                    Map<String, Object> m = Json.parseObject(new String(content, StandardCharsets.UTF_8));
                    if (m.get("presets") instanceof List<?> presets) {
                        List<Object> kept = new ArrayList<>();
                        for (Object o : presets) if (!(o instanceof Map<?, ?> p) || p.get("imagePath") == null) kept.add(o);
                        m.put("presets", kept);
                    }
                    return Json.write(m, true).getBytes(StandardCharsets.UTF_8);
                }
                default -> { return content; }
            }
        } catch (RuntimeException e) {
            return content;
        }
    }

    private static boolean needsSanitizing(String entryName) {
        String base = "overrides/config/" + KROVEX_CONFIG + "/";
        return entryName.equals(base + "music-preferences.json") || entryName.equals(base + "ui-settings.json")
                || entryName.equals(base + "modules.json") || entryName.equals(base + "sky-presets.json");
    }

    /**
     * @param privacyPrefix null = copy everything (content folders); otherwise the path of {@code dir} inside the config
     *                      folder ("" = config itself), and private / sensitive files are skipped
     */
    private void addDirectory(ZipOutputStream zos, Set<String> written, Path dir, String zipPrefix, String privacyPrefix,
                              String keyPrefix, Set<String> excluded) throws IOException {
        if (!Files.isDirectory(dir)) return;
        try (Stream<Path> stream = Files.walk(dir, new FileVisitOption[0])) {
            for (Path file : stream.filter(p -> Files.isRegularFile(p, new LinkOption[0])).toList()) {
                String relative = dir.relativize(file).toString().replace('\\', '/');
                if (privacyPrefix != null && isPrivateConfig(privacyPrefix + relative)) continue;
                if (left(keyPrefix, relative, excluded)) continue;
                String entryName = zipPrefix + "/" + (keyPrefix != null ? effective(relative) : relative);
                if (needsSanitizing(entryName)) writeEntry(zos, written, entryName, Files.readAllBytes(file));
                else writeFile(zos, written, entryName, file);
            }
        }
    }

    /** Streams a file into the zip in chunks (progress moves while a big mod or resource pack is written). */
    private void writeFile(ZipOutputStream zos, Set<String> written, String name, Path file) throws IOException {
        if (written.contains(name)) return;
        try (InputStream in = Files.newInputStream(file)) {
            writeStream(zos, written, name, in);
        }
    }

    private void writeStream(ZipOutputStream zos, Set<String> written, String name, InputStream in) throws IOException {
        if (!written.add(name)) return;
        zos.putNextEntry(new ZipEntry(name));
        byte[] buffer = new byte[256 * 1024];
        for (int read; (read = in.read(buffer)) > 0; ) {
            zos.write(buffer, 0, read);
            done += read;
            report(false);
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
        // wherever it comes from (Mod Configs or Krovex Settings), personal parts of Krovex settings files are taken out
        content = sanitize(name, content);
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
        Map<String, Object> dependencies = new LinkedHashMap<>();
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
        Map<String, Object> index = new LinkedHashMap<>();
        index.put("formatVersion", 1L);
        index.put("game", "minecraft");
        index.put("versionId", "1.0.0");
        index.put("name", installation.name());
        index.put("summary", "Exported from the Krovex Launcher");
        index.put("files", new ArrayList<Object>());
        index.put("dependencies", dependencies);
        return Json.write(index, true);
    }
}
