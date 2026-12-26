package com.krovex.launcher.ui.screens;

import com.krovex.launcher.download.DownloadManager;
import com.krovex.launcher.model.InstalledContentScanner;
import com.krovex.launcher.network.HttpJson;
import java.awt.Component;
import java.awt.Desktop;
import java.awt.Dimension;
import java.awt.GridBagLayout;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileTime;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.IntConsumer;
import java.util.function.IntFunction;
import java.util.function.Predicate;
import java.util.regex.Pattern;
import java.util.zip.ZipFile;
import javax.swing.AbstractCellEditor;
import javax.swing.JPanel;
import javax.swing.JTable;
import javax.swing.SwingUtilities;
import javax.swing.table.TableCellEditor;
import javax.swing.table.TableCellRenderer;

/**
 * The mod update checker of an instance's Content tab.
 *
 * Check: every mod jar / pack zip is hashed (SHA-1) and Modrinth is asked which of those files have a newer version for
 * the instance's Minecraft version and loader. Only the hashes, the Minecraft version and the loader names are sent.
 * Files Modrinth does not know (other sites, private builds) get no answer and are left alone. The Krovex Client mod
 * is never hashed, sent or replaced.
 *
 * Update: the new file is downloaded next to the old one, its checksum is compared with the one Modrinth gave, the old
 * file goes to the Recycle Bin and the new one takes its place, disabled if the old one was disabled.
 */
final class ModUpdates {
    private static final String API = "https://api.modrinth.com/v2";
    private static final int CHUNK = 150;
    static final long AUTO_INTERVAL_MS = 30L * 60L * 1000L;
    private static final Pattern KROVEX_ID = Pattern.compile("\"id\"\\s*:\\s*\"krovex-client\"");
    private static final Pattern SAFE_NAME = Pattern.compile("[^\\\\/:*?\"<>|]+\\.(?i:jar|zip)");

    private ModUpdates() { }

    /** One file of the instance that may be checked. */
    record Candidate(Path file, InstalledContentScanner.Category category, boolean enabled) { }

    /** A newer version Modrinth has for {@code file}. */
    record Update(Path file, InstalledContentScanner.Category category, boolean enabled, String sha1, String projectId,
                  String currentVersion, String newVersion, String versionType, String newFileName, String url,
                  String newSha1, String newSha512, long size, List<String> requires, List<String> missing) {
        String label() { return "Update to " + newVersion; }
    }

    /** What a check found: the updates, how many files were hashed and how many of them Modrinth knows. */
    record Result(Map<Path, Update> updates, int checked, int known) { }

    // ------------------------------------------------------------------ state shared by rebuilt pages

    /** Per instance; static because the instance page is rebuilt often (theme change, leaving Settings). */
    static final class State {
        final Map<Path, Update> updates = new ConcurrentHashMap<>();
        final Set<Path> applying = ConcurrentHashMap.newKeySet();
        final List<Runnable> listeners = new CopyOnWriteArrayList<>();
        volatile boolean checking;
        volatile boolean working;
        volatile boolean announce;
        volatile long checkedAt;
        volatile String message = "";
        /** The last update run that can be undone (null = none); read from disk once per launcher start. */
        volatile UndoInfo undo;
        volatile boolean undoLoaded;

        /** Tells every page that shows this instance (on the event thread). */
        void changed() {
            for (Runnable listener : listeners) SwingUtilities.invokeLater(listener);
        }
    }

    private static final Map<String, State> STATES = new ConcurrentHashMap<>();

    static State state(String installationId) {
        return STATES.computeIfAbsent(installationId, id -> new State());
    }

    private static Path checksFile(Path home) { return home.resolve("mod-update-checks.properties"); }

    /** When this instance was last checked (kept across launcher starts), 0 = never. */
    static synchronized long lastCheck(Path home, String installationId) {
        long memory = state(installationId).checkedAt;
        Properties values = new Properties();
        try (InputStream input = Files.newInputStream(checksFile(home))) {
            values.load(input);
            return Math.max(memory, Long.parseLong(values.getProperty(installationId, "0").trim()));
        } catch (IOException | IllegalArgumentException ignored) {
            return memory;
        }
    }

    static synchronized void markChecked(Path home, String installationId) {
        long now = System.currentTimeMillis();
        state(installationId).checkedAt = now;
        Properties values = new Properties();
        Path file = checksFile(home);
        try (InputStream input = Files.newInputStream(file)) {
            values.load(input);
        } catch (IOException | IllegalArgumentException ignored) {
            values.clear();
        }
        values.setProperty(installationId, Long.toString(now));
        try (OutputStream output = Files.newOutputStream(file)) {
            values.store(output, "Krovex launcher: last Modrinth update check per instance");
        } catch (IOException ignored) {
            // only the in-memory time is kept then
        }
    }

    // ------------------------------------------------------------------ hashing

    private record Hashed(String sha1, long size, FileTime modified) { }
    private static final Map<Path, Hashed> HASHES = new ConcurrentHashMap<>();

    /** SHA-1 of a file as lower-case hex; remembered until the file's size or time changes. */
    static String sha1(Path file) throws IOException {
        Path key = file.toAbsolutePath().normalize();
        BasicFileAttributes attributes = Files.readAttributes(key, BasicFileAttributes.class);
        Hashed cached = HASHES.get(key);
        if (cached != null && cached.size() == attributes.size() && cached.modified().equals(attributes.lastModifiedTime())) {
            return cached.sha1();
        }
        String hash = digest(key, "SHA-1");
        HASHES.put(key, new Hashed(hash, attributes.size(), attributes.lastModifiedTime()));
        return hash;
    }

    static String digest(Path file, String algorithm) throws IOException {
        try {
            MessageDigest digest = MessageDigest.getInstance(algorithm);
            try (InputStream input = new DigestInputStream(Files.newInputStream(file), digest)) {
                input.transferTo(OutputStream.nullOutputStream());
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException error) {
            throw new IOException(algorithm + " is not available.", error);
        }
    }

    // ------------------------------------------------------------------ what may be checked

    private static String plainName(Path file) {
        String name = file.getFileName().toString();
        return name.endsWith(".disabled") ? name.substring(0, name.length() - ".disabled".length()) : name;
    }

    /** True for the Krovex Client mod itself: the launcher manages it, the updater never touches it. */
    static boolean isKrovexClient(Path jar) {
        if (plainName(jar).toLowerCase(Locale.ROOT).startsWith("krovex-client")) return true;
        try (ZipFile archive = new ZipFile(jar.toFile())) {
            var entry = archive.getEntry("fabric.mod.json");
            if (entry == null || entry.getSize() > 1024 * 1024) return false;
            try (InputStream input = archive.getInputStream(entry)) {
                return KROVEX_ID.matcher(new String(input.readAllBytes(), StandardCharsets.UTF_8)).find();
            }
        } catch (IOException | RuntimeException error) {
            return false;
        }
    }

    private static boolean rightExtension(InstalledContentScanner.Category category, String fileName) {
        String lower = fileName.toLowerCase(Locale.ROOT);
        return category == InstalledContentScanner.Category.MOD ? lower.endsWith(".jar") : lower.endsWith(".zip");
    }

    static boolean eligible(Candidate candidate) {
        if (candidate.category() == InstalledContentScanner.Category.OTHER) return false;
        if (!Files.isRegularFile(candidate.file())) return false;                    // pack folders have no hash
        if (!rightExtension(candidate.category(), plainName(candidate.file()))) return false;
        return candidate.category() != InstalledContentScanner.Category.MOD || !isKrovexClient(candidate.file());
    }

    /** Modrinth loader names for a kind of content; null = nothing to ask (mods on a vanilla instance). */
    private static List<String> loadersFor(InstalledContentScanner.Category category, String loader) {
        return switch (category) {
            case MOD -> switch (loader) {
                case "fabric", "forge", "neoforge" -> List.of(loader);
                case "quilt" -> List.of("quilt", "fabric");
                default -> null;
            };
            case TEXTURE_PACK -> List.of("minecraft");
            case SHADER -> List.of("iris", "optifine");
            case OTHER -> null;
        };
    }

    // ------------------------------------------------------------------ check

    /**
     * Off the event thread. {@code loader} is the instance loader in lower case (fabric, quilt, forge, neoforge, vanilla).
     * Sends only SHA-1 hashes, the loader names and the Minecraft version.
     */
    static Result check(String minecraftVersion, String loader, Collection<Candidate> candidates)
            throws IOException, InterruptedException {
        Map<Path, Update> found = new LinkedHashMap<>();
        int checked = 0, known = 0;
        for (InstalledContentScanner.Category category : List.of(InstalledContentScanner.Category.MOD,
                InstalledContentScanner.Category.TEXTURE_PACK, InstalledContentScanner.Category.SHADER)) {
            List<String> loaders = loadersFor(category, loader);
            if (loaders == null) continue;
            Map<String, List<Candidate>> byHash = new LinkedHashMap<>();
            for (Candidate candidate : candidates) {
                if (candidate.category() != category || !eligible(candidate)) continue;
                try {
                    byHash.computeIfAbsent(sha1(candidate.file()), hash -> new ArrayList<>()).add(candidate);
                    checked++;
                } catch (IOException unreadable) {
                    // a locked or vanished file is skipped, the rest is still checked
                }
            }
            if (byHash.isEmpty()) continue;

            // 1. what each file is now (its version, release type and date)
            Map<String, Object> current = new HashMap<>();
            for (List<String> chunk : chunks(new ArrayList<>(byHash.keySet()))) {
                Map<String, Object> body = new LinkedHashMap<>();
                body.put("hashes", chunk);
                body.put("algorithm", "sha1");
                current.putAll(HttpJson.postJson(API + "/version_files", body, Map.of()));
            }
            // a file on a release only moves to a release, one on a beta to a beta or release, an alpha to anything
            Set<String> installedProjects = new java.util.HashSet<>();        // what the instance already has (by file hash)
            for (Object known0 : current.values()) {
                if (known0 instanceof Map<?, ?> version) installedProjects.add(text(version, "project_id"));
            }
            Map<String, List<String>> byTypes = new LinkedHashMap<>();
            for (String hash : byHash.keySet()) {
                if (!(current.get(hash) instanceof Map<?, ?> version)) continue;      // not on Modrinth
                if (!hash.equalsIgnoreCase(text(hashes(primaryFile(version)), "sha1"))) continue;   // an extra file of a version
                known += byHash.get(hash).size();
                String types = switch (text(version, "version_type")) {
                    case "alpha" -> "release,beta,alpha";
                    case "beta" -> "release,beta";
                    default -> "release";
                };
                byTypes.computeIfAbsent(types, key -> new ArrayList<>()).add(hash);
            }
            // 2. the newest version for this Minecraft version + loader
            for (var group : byTypes.entrySet()) {
                for (List<String> chunk : chunks(group.getValue())) {
                    Map<String, Object> body = new LinkedHashMap<>();
                    body.put("hashes", chunk);
                    body.put("algorithm", "sha1");
                    body.put("loaders", loaders);
                    body.put("game_versions", List.of(minecraftVersion));
                    body.put("version_types", List.of(group.getKey().split(",")));
                    Map<String, Object> answer = HttpJson.postJson(API + "/version_files/update", body, Map.of());
                    for (String hash : chunk) {
                        if (!(answer.get(hash) instanceof Map<?, ?> newest)
                                || !(current.get(hash) instanceof Map<?, ?> installed)) continue;
                        for (Candidate candidate : byHash.get(hash)) {
                            Update update = update(candidate, hash, installed, newest, installedProjects);
                            if (update != null) found.put(candidate.file(), update);
                        }
                    }
                }
            }
        }
        return new Result(found, checked, known);
    }

    private static Update update(Candidate candidate, String hash, Map<?, ?> installed, Map<?, ?> newest,
                                 Set<String> installedProjects) {
        Map<?, ?> file = primaryFile(newest);
        String newSha1 = text(hashes(file), "sha1").toLowerCase(Locale.ROOT);
        if (!newSha1.matches("[0-9a-f]{40}") || newSha1.equalsIgnoreCase(hash)) return null;         // already the newest
        for (Map<?, ?> other : objects(newest.get("files"))) {
            if (hash.equalsIgnoreCase(text(hashes(other), "sha1"))) return null;
        }
        if (text(newest, "id").equals(text(installed, "id"))) return null;
        String project = text(newest, "project_id");
        if (project.isEmpty() || !project.equals(text(installed, "project_id"))) return null;
        try {                                                     // never offer an older build as an "update"
            if (!Instant.parse(text(newest, "date_published")).isAfter(Instant.parse(text(installed, "date_published")))) {
                return null;
            }
        } catch (RuntimeException unknownDate) {
            return null;
        }
        String name = text(file, "filename");
        String url = text(file, "url");
        if (!safeFileName(name) || !rightExtension(candidate.category(), name) || !safeUrl(url)) return null;
        String sha512 = text(hashes(file), "sha512").toLowerCase(Locale.ROOT);
        long size = file.get("size") instanceof Number number ? number.longValue() : 0L;
        String version = text(newest, "version_number");
        if (version.isBlank()) version = text(newest, "name");
        return new Update(candidate.file(), candidate.category(), candidate.enabled(), hash, project,
                text(installed, "version_number"), version, text(newest, "version_type"), name, url, newSha1,
                sha512.matches("[0-9a-f]{128}") ? sha512 : "", size, required(newest),
                required(newest).stream().filter(id -> !installedProjects.contains(id)).toList());
    }

    /** Modrinth project ids the version says it cannot run without. */
    private static List<String> required(Map<?, ?> version) {
        List<String> out = new ArrayList<>();
        for (Map<?, ?> dependency : objects(version.get("dependencies"))) {
            String project = text(dependency, "project_id");
            if ("required".equals(text(dependency, "dependency_type")) && project.matches("[A-Za-z0-9]{6,16}")
                    && !out.contains(project)) out.add(project);
        }
        return out;
    }

    private static boolean safeFileName(String name) {
        return SAFE_NAME.matcher(name).matches() && name.chars().allMatch(character -> character >= 32)
                && !name.startsWith(".") && !name.toLowerCase(Locale.ROOT).endsWith(".disabled");
    }

    private static boolean safeUrl(String url) {
        try {
            URI uri = URI.create(url);
            String host = uri.getHost();
            return "https".equals(uri.getScheme()) && host != null
                    && (host.equals("cdn.modrinth.com") || host.endsWith(".modrinth.com"));
        } catch (RuntimeException malformed) {
            return false;
        }
    }

    private static List<List<String>> chunks(List<String> all) {
        List<List<String>> out = new ArrayList<>();
        for (int from = 0; from < all.size(); from += CHUNK) {
            out.add(new ArrayList<>(all.subList(from, Math.min(all.size(), from + CHUNK))));
        }
        return out;
    }

    static Map<?, ?> primaryFile(Map<?, ?> version) {
        List<Map<?, ?>> files = objects(version.get("files"));
        for (Map<?, ?> file : files) {
            if (Boolean.TRUE.equals(file.get("primary"))) return file;
        }
        return files.isEmpty() ? Map.of() : files.get(0);
    }

    static Map<?, ?> hashes(Map<?, ?> file) {
        return file.get("hashes") instanceof Map<?, ?> map ? map : Map.of();
    }

    static String text(Map<?, ?> map, String key) {
        Object value = map.get(key);
        return value == null ? "" : value.toString();
    }

    static List<Map<?, ?>> objects(Object value) {
        List<Map<?, ?>> out = new ArrayList<>();
        if (value instanceof List<?> list) {
            for (Object item : list) {
                if (item instanceof Map<?, ?> map) out.add(map);
            }
        }
        return out;
    }

    // ------------------------------------------------------------------ update

    /**
     * Off the event thread. Downloads and verifies the new file, moves the old one to the Recycle Bin and puts the new
     * one in its place (still disabled when the old one was). Returns the new file. Nothing is changed when the
     * download or its checksum fails.
     */
    static Path apply(Update update) throws IOException {
        return apply(update, null);
    }

    /** Like {@link #apply(Update)}; with a {@code batch} the old file is also kept so the run can be undone. */
    static Path apply(Update update, Batch batch) throws IOException {
        Path old = update.file();
        Path folder = old.getParent();
        if (folder == null || !Files.isRegularFile(old)) throw new IOException("The file is no longer there.");
        if (isKrovexClient(old)) throw new IOException("Krovex Client is updated by the launcher itself.");
        if (!safeFileName(update.newFileName()) || !rightExtension(update.category(), update.newFileName())
                || !safeUrl(update.url()) || !update.newSha1().matches("[0-9a-f]{40}")) {
            throw new IOException("Modrinth did not return a supported file.");
        }
        if (!sha1(old).equalsIgnoreCase(update.sha1())) {
            throw new IOException("The file changed since the check. Check for updates again.");
        }
        boolean disabled = old.getFileName().toString().endsWith(".disabled");
        Path target = folder.resolve(update.newFileName() + (disabled ? ".disabled" : ""));
        boolean sameName = target.getFileName().toString().equalsIgnoreCase(old.getFileName().toString());
        if (!sameName && (Files.exists(folder.resolve(update.newFileName()))
                || Files.exists(folder.resolve(update.newFileName() + ".disabled")))) {
            throw new IOException(update.newFileName() + " is already in the folder.");
        }
        Path temporary = Files.createTempDirectory(folder, ".krovex-download-");
        Path staging = temporary.resolve(update.newFileName());
        try {
            new DownloadManager().download(update.url(), staging, update.newSha1(), null);
            if (!digest(staging, "SHA-1").equalsIgnoreCase(update.newSha1())
                    || (!update.newSha512().isEmpty() && !digest(staging, "SHA-512").equalsIgnoreCase(update.newSha512()))) {
                throw new IOException("The download did not match Modrinth's checksum.");
            }
            boolean kept = batch != null && batch.keep(old);       // a copy for "Undo last update"
            // Swap so that a failure at any step leaves the folder exactly as it was.
            if (sameName) {
                // same file name: park the old file, put the new one in, and put the old one back if that fails
                Path parked = temporary.resolve("old").resolve(old.getFileName().toString());
                Files.createDirectories(parked.getParent());
                Files.move(old, parked);
                try {
                    Files.move(staging, target);
                } catch (IOException error) {
                    Files.move(parked, old);
                    throw new IOException("The new file could not be put in place. Nothing was changed: " + error.getMessage(), error);
                }
                if (!trash(parked)) Files.deleteIfExists(parked);
                Files.deleteIfExists(parked.getParent());
                if (kept) batch.record(folder, old.getFileName().toString(), update.newFileName(), update.projectId());
            } else {
                // new file name: the new file goes in first, and comes out again if the old one cannot be removed
                Files.move(staging, target);
                if (!trash(old)) {
                    Files.deleteIfExists(target);
                    throw new IOException("Windows could not move the old file to the Recycle Bin. Nothing was changed.");
                }
                if (kept) batch.record(folder, old.getFileName().toString(), update.newFileName(), update.projectId());
            }
        } finally {
            try {
                Files.deleteIfExists(staging);
                Files.deleteIfExists(temporary.resolve("old"));
                Files.deleteIfExists(temporary);
            } catch (IOException leftover) {
                // an empty helper folder may stay behind; it is hidden from the Content tab and from the game
            }
        }
        HASHES.remove(old.toAbsolutePath().normalize());
        bookkeeping(folder, plainName(old), update);
        return target;
    }

    // ------------------------------------------------------------------ mods a new version needs

    private static final Pattern FABRIC_ID = Pattern.compile("\"id\"\\s*:\\s*\"([a-z0-9_\\-]{1,64})\"");
    private static final Pattern TOML_ID = Pattern.compile("modId\\s*=\\s*\"([A-Za-z0-9_\\-]{1,64})\"");
    private static final Pattern PROVIDES = Pattern.compile("\"provides\"\\s*:\\s*\\[([^\\]]*)\\]");
    private static final Pattern QUOTED = Pattern.compile("\"([a-z0-9_\\-]{1,64})\"");

    /**
     * Off the event thread, after {@link #apply}. Adds the mods the new version needs and the instance does not have
     * (looked up on Modrinth for this Minecraft version and loader, checksum verified). Very careful on purpose: a
     * mod is only added when no file in the folder, enabled or disabled, already carries its mod id (also inside
     * bundled jars) and no file of that name exists; nothing is ever replaced or removed here. Returns the file names
     * that were added.
     */
    static List<String> addMissing(Update update, Path folder, String minecraftVersion, String loader)
            throws IOException, InterruptedException {
        return addMissing(update, folder, minecraftVersion, loader, null);
    }

    /** With a {@code batch} the added files are written down, so "Undo last update" takes them out again. */
    static List<String> addMissing(Update update, Path folder, String minecraftVersion, String loader, Batch batch)
            throws IOException, InterruptedException {
        List<String> added = addMissing0(update, folder, minecraftVersion, loader);
        if (batch != null) for (String name : added) batch.record(folder, "", name, "");
        return added;
    }

    private static List<String> addMissing0(Update update, Path folder, String minecraftVersion, String loader)
            throws IOException, InterruptedException {
        List<String> added = new ArrayList<>();
        if (update.category() != InstalledContentScanner.Category.MOD || update.missing().isEmpty() || folder == null) return added;
        List<String> loaders = loadersFor(InstalledContentScanner.Category.MOD, loader);
        if (loaders == null) return added;
        Set<String> seen = new java.util.HashSet<>();
        for (String project : update.missing()) addProject(project, folder, minecraftVersion, loaders, seen, added, 0);
        return added;
    }

    /**
     * Off the event thread, after an install from Explore: adds the mods {@code version} (a Modrinth version) needs and the
     * instance does not have, as carefully as {@link #addMissing}. Returns the file names that were added.
     */
    static List<String> addNeeded(Map<?, ?> version, Path folder, String minecraftVersion, String loader)
            throws IOException, InterruptedException {
        List<String> added = new ArrayList<>();
        List<String> loaders = loadersFor(InstalledContentScanner.Category.MOD, loader);
        if (loaders == null) return added;
        Set<String> seen = new java.util.HashSet<>(Set.of(text(version, "project_id")));
        for (String project : required(version)) addProject(project, folder, minecraftVersion, loaders, seen, added, 0);
        return added;
    }

    /** The version to install: the newest release, or the newest of any kind when there is no release. */
    static Map<?, ?> newest(List<?> versions) {
        Map<?, ?> version = null;
        for (Object item : versions) {
            if (!(item instanceof Map<?, ?> candidate)) continue;
            if (version == null) version = candidate;
            if ("release".equals(text(candidate, "version_type"))) return candidate;
        }
        return version;
    }

    /** True when one of these versions is already in the folder (enabled or disabled): nothing to download then. */
    private static boolean present(List<?> versions, Path folder) throws IOException {
        Set<String> known = new java.util.HashSet<>();
        for (Map<?, ?> version : objects(versions))
            for (Map<?, ?> file : objects(version.get("files"))) known.add(text(hashes(file), "sha1").toLowerCase(Locale.ROOT));
        try (var files = Files.list(folder)) {
            for (Path file : files.filter(Files::isRegularFile).toList()) {
                if (plainName(file).toLowerCase(Locale.ROOT).endsWith(".jar") && known.contains(sha1(file))) return true;
            }
        }
        return false;
    }

    private static void addProject(String project, Path folder, String minecraftVersion, List<String> loaders,
                                   Set<String> seen, List<String> added, int depth) throws IOException, InterruptedException {
        if (depth > 3 || added.size() >= 12 || !seen.add(project)) return;
        String query = "?loaders=" + encode(loaders) + "&game_versions=" + encode(List.of(minecraftVersion));
        List<?> versions = HttpJson.getArray(API + "/project/" + project + "/version" + query);
        Map<?, ?> version = newest(versions);
        if (version == null || present(versions, folder)) return;             // nothing for this Minecraft version, or already here
        Map<?, ?> file = primaryFile(version);
        String name = text(file, "filename");
        String url = text(file, "url");
        String sha1 = text(hashes(file), "sha1").toLowerCase(Locale.ROOT);
        String sha512 = text(hashes(file), "sha512").toLowerCase(Locale.ROOT);
        if (!safeFileName(name) || !name.toLowerCase(Locale.ROOT).endsWith(".jar") || !safeUrl(url)
                || !sha1.matches("[0-9a-f]{40}")) return;
        if (Files.exists(folder.resolve(name)) || Files.exists(folder.resolve(name + ".disabled"))) return;
        Set<String> installed = installedModIds(folder);
        Path temporary = Files.createTempDirectory(folder, ".krovex-download-");
        Path staging = temporary.resolve(name);
        boolean placed = false;
        try {
            new DownloadManager().download(url, staging, sha1, null);
            if (!digest(staging, "SHA-1").equalsIgnoreCase(sha1)
                    || (sha512.matches("[0-9a-f]{128}") && !digest(staging, "SHA-512").equalsIgnoreCase(sha512))) {
                throw new IOException("The download of " + name + " did not match Modrinth's checksum.");
            }
            Set<String> ids = modIds(staging, false);
            // unknown id = cannot prove it is missing, so leave the instance alone; a known id = already there
            if (ids.isEmpty() || ids.stream().anyMatch(installed::contains) || isKrovexClient(staging)) return;
            Files.move(staging, folder.resolve(name));
            placed = true;
        } finally {
            try {
                Files.deleteIfExists(staging);
                Files.deleteIfExists(temporary);
            } catch (IOException leftover) {
                // an empty hidden helper folder may stay behind
            }
        }
        if (!placed) return;
        added.add(name);
        try {
            Path receipts = folder.resolve(".krovex-projects");
            Files.createDirectories(receipts);
            Files.writeString(receipts.resolve(name + ".txt"), "Modrinth:" + project);
        } catch (IOException ignored) {
            // only the Explore tab's "installed" mark depends on it
        }
        for (String next : required(version)) addProject(next, folder, minecraftVersion, loaders, seen, added, depth + 1);
    }

    private static String encode(List<String> values) {
        StringBuilder json = new StringBuilder("[");
        for (String value : values) json.append(json.length() > 1 ? "," : "").append('"').append(value).append('"');
        return java.net.URLEncoder.encode(json.append(']').toString(), StandardCharsets.UTF_8);
    }

    /** Mod ids of every jar in the folder, enabled or disabled, including the jars bundled inside them. */
    private static Set<String> installedModIds(Path folder) throws IOException {
        Set<String> ids = new java.util.HashSet<>();
        try (var files = Files.list(folder)) {
            for (Path file : (Iterable<Path>) files::iterator) {
                String name = file.getFileName().toString().toLowerCase(Locale.ROOT);
                if (Files.isRegularFile(file) && (name.endsWith(".jar") || name.endsWith(".jar.disabled"))) ids.addAll(modIds(file, true));
            }
        }
        return ids;
    }

    /** Ids a jar declares (Fabric, Quilt, Forge, NeoForge), plus what it "provides"; with {@code nested} also its bundled jars. */
    static Set<String> modIds(Path jar, boolean nested) {
        Set<String> ids = new java.util.HashSet<>();
        try (ZipFile archive = new ZipFile(jar.toFile())) {
            var entries = archive.entries();
            while (entries.hasMoreElements()) {
                var entry = entries.nextElement();
                String name = entry.getName();
                if (descriptor(name)) {
                    try (InputStream input = archive.getInputStream(entry)) {
                        collectIds(name, new String(input.readNBytes(1024 * 1024), StandardCharsets.UTF_8), ids);
                    }
                } else if (nested && name.startsWith("META-INF/") && name.endsWith(".jar")) {
                    try (var inner = new java.util.zip.ZipInputStream(archive.getInputStream(entry))) {
                        readIds(inner, ids, 1);                              // bundled jar (jar-in-jar)
                    } catch (IOException | RuntimeException unreadable) {
                        // skip this bundled jar, keep reading the others
                    }
                }
            }
        } catch (IOException | RuntimeException unreadable) {
            // an unreadable jar adds nothing
        }
        return ids;
    }

    private static boolean descriptor(String name) {
        return name.equals("fabric.mod.json") || name.equals("quilt.mod.json")
                || name.equals("META-INF/mods.toml") || name.equals("META-INF/neoforge.mods.toml");
    }

    private static void collectIds(String name, String text, Set<String> ids) {
        if (name.endsWith(".json")) {
            var own = FABRIC_ID.matcher(text);
            if (own.find()) ids.add(own.group(1));                           // the first "id" is the mod's own
            var provides = PROVIDES.matcher(text);
            while (provides.find()) {
                var each = QUOTED.matcher(provides.group(1));
                while (each.find()) ids.add(each.group(1));
            }
        } else {
            var each = TOML_ID.matcher(text);
            while (each.find()) ids.add(each.group(1).toLowerCase(Locale.ROOT));
        }
    }

    private static void readIds(java.util.zip.ZipInputStream zip, Set<String> ids, int depth) throws IOException {
        for (var entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
            String name = entry.getName();
            if (descriptor(name)) {
                collectIds(name, new String(zip.readNBytes(1024 * 1024), StandardCharsets.UTF_8), ids);
            } else if (depth > 0 && name.startsWith("META-INF/") && name.endsWith(".jar")) {
                try {
                    readIds(new java.util.zip.ZipInputStream(zip), ids, depth - 1);
                } catch (IOException | RuntimeException unreadable) {
                    // skip it
                }
            }
        }
    }

    // ------------------------------------------------------------------ undo the last update run

    private static final String UNDO_FOLDER = ".krovex-update-undo";
    private static final String UNDO_LIST = "undo.txt";
    private static final String UNDO_STATE = ".krovex-state";
    private static final Pattern UNDO_NAME = Pattern.compile("[^\\\\/:*?\"<>|\\t\\r\\n]{1,200}");

    /** What "Undo last update" would put back: when the run was and how many files it changed. */
    record UndoInfo(Path directory, long time, int files) { }

    /** What an undo did: files put back, and one readable line per file that could not be put back. */
    record UndoResult(int restored, List<String> problems) { }

    /**
     * One update run (a single row or "Update all"). Every old file is copied to
     * {@code <game folder>/.krovex-update-undo/<time>/} before it is replaced, and each swap is written to undo.txt
     * right away, so a run that is cut off can still be undone. Only the newest run is kept.
     */
    static final class Batch {
        private final Path gameDirectory, directory;
        private final List<String> lines = new ArrayList<>();
        private final long time = System.currentTimeMillis();

        private Batch(Path gameDirectory) {
            this.gameDirectory = gameDirectory.toAbsolutePath().normalize();
            this.directory = this.gameDirectory.resolve(UNDO_FOLDER).resolve(Long.toString(time));
        }

        private String relative(Path folder) {
            Path absolute = folder.toAbsolutePath().normalize();
            if (absolute.equals(gameDirectory)) return ".";                       // a file in the game folder itself
            return absolute.startsWith(gameDirectory) ? gameDirectory.relativize(absolute).toString().replace('\\', '/') : null;
        }

        /** Where {@link #keep} and {@link #take} put a file of {@code folder}. */
        Path backup(Path folder, String name) {
            return directory.resolve(relative(folder)).normalize().resolve(name);
        }

        /** Moves the old file away (a modpack update has many files, copying each would take long). Throws when it is in use. */
        synchronized void take(Path old) throws IOException {
            Path target = backup(old.getParent(), old.getFileName().toString());
            Files.createDirectories(target.getParent());
            Files.move(old, target, StandardCopyOption.REPLACE_EXISTING);
        }

        /** A file of the game folder that goes back as it was once the whole run is undone (what the launcher noted down). */
        synchronized void state(String name, String text) throws IOException {
            Path folder = directory.resolve(UNDO_STATE);
            Files.createDirectories(folder);
            Files.writeString(folder.resolve(name), text, StandardCharsets.UTF_8);
        }

        /** The new file that takes the place of one already noted as removed. */
        synchronized void replaced(Path folder, String oldName, String newName, String project) {
            lines.remove(relative(folder) + "\t" + oldName + "\t\t");
            record(folder, oldName, newName, project);
        }

        /** Forgets what was noted so far (the kept files stay), the list is written again by the caller. */
        synchronized void restart() { lines.clear(); }

        /** The run failed and everything is back in place: nothing to undo. */
        synchronized void abandon() {
            lines.clear();
            finish();
        }

        /** Copies the old file away. False = no copy, the file is then left out of the undo list (the update goes on). */
        synchronized boolean keep(Path old) {
            try {
                String relative = relative(old.getParent());
                if (relative == null || relative.isEmpty()) return false;
                Path target = directory.resolve(relative).resolve(old.getFileName().toString());
                Files.createDirectories(target.getParent());
                Files.copy(old, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.COPY_ATTRIBUTES);
                return true;
            } catch (IOException | RuntimeException error) {
                return false;
            }
        }

        /** {@code oldName} empty = a file this run added (a mod a new version needed), {@code newName} empty = one it removed. */
        synchronized void record(Path folder, String oldName, String newName, String project) {
            String relative = relative(folder);
            if (relative == null || relative.isEmpty()) return;
            lines.add(relative + "\t" + oldName + "\t" + newName + "\t" + project);
            try {
                Files.createDirectories(directory);
                Files.write(directory.resolve(UNDO_LIST), lines, StandardCharsets.UTF_8);
            } catch (IOException ignored) {
                // without the list this run cannot be undone; the old files are still in the Recycle Bin
            }
        }

        /** End of the run: an empty run leaves nothing behind, a real one replaces the older undo record. */
        synchronized UndoInfo finish() {
            Path root = gameDirectory.resolve(UNDO_FOLDER);
            if (lines.isEmpty()) {
                deleteTree(directory);
                try { Files.deleteIfExists(root); } catch (IOException ignored) { /* other runs are still in it */ }
                return lastUndo(gameDirectory);
            }
            try (var runs = Files.list(root)) {
                for (Path other : (Iterable<Path>) runs::iterator) {
                    if (!other.equals(directory)) deleteTree(other);
                }
            } catch (IOException ignored) {
                // an older record may stay; the newest one is the one that is used
            }
            return new UndoInfo(directory, time, lines.size());
        }
    }

    static Batch beginBatch(Path gameDirectory) {
        return new Batch(gameDirectory);
    }

    /** The newest update run of this instance that can still be undone, or null. */
    static UndoInfo lastUndo(Path gameDirectory) {
        Path root = gameDirectory.toAbsolutePath().normalize().resolve(UNDO_FOLDER);
        if (!Files.isDirectory(root)) return null;
        UndoInfo best = null;
        try (var runs = Files.list(root)) {
            for (Path run : (Iterable<Path>) runs::iterator) {
                long time;
                try { time = Long.parseLong(run.getFileName().toString()); } catch (NumberFormatException other) { continue; }
                Path list = run.resolve(UNDO_LIST);
                if (!Files.isRegularFile(list)) continue;
                int files = (int) Files.readAllLines(list, StandardCharsets.UTF_8).stream().filter(line -> !line.isBlank()).count();
                if (files > 0 && (best == null || time > best.time())) best = new UndoInfo(run, time, files);
            }
        } catch (IOException | RuntimeException unreadable) {
            return null;
        }
        return best;
    }

    /**
     * Off the event thread. Puts every file of the last update run back: the newer file goes to the Recycle Bin, the
     * kept old file returns (disabled if the newer one is disabled now), and mods the run added are taken out. A file
     * that cannot be put back is left exactly as it is and stays in the undo list.
     */
    static UndoResult undo(Path gameDirectory) throws IOException {
        Path game = gameDirectory.toAbsolutePath().normalize();
        UndoInfo info = lastUndo(game);
        if (info == null) throw new IOException("There is no update to undo.");
        List<String> left = new ArrayList<>(), problems = new ArrayList<>();
        int restored = 0;
        for (String line : Files.readAllLines(info.directory().resolve(UNDO_LIST), StandardCharsets.UTF_8)) {
            if (line.isBlank()) continue;
            String[] part = line.split("\t", -1);
            String problem = part.length < 4 ? "unreadable entry" : undoOne(game, info.directory(), part[0], part[1], part[2], part[3]);
            if (problem == null) {
                restored++;
            } else {
                left.add(line);
                problems.add((part.length > 2 ? part[2].isEmpty() ? part[1] : part[2] : line) + ": " + problem);
            }
        }
        if (left.isEmpty()) {
            putStateBack(game, info.directory().resolve(UNDO_STATE));
            deleteTree(info.directory());
            try { Files.deleteIfExists(game.resolve(UNDO_FOLDER)); } catch (IOException ignored) { /* not empty */ }
        } else {
            Files.write(info.directory().resolve(UNDO_LIST), left, StandardCharsets.UTF_8);
        }
        return new UndoResult(restored, problems);
    }

    private static void putStateBack(Path game, Path state) {
        for (String name : List.of(ModpackRecord.FILE, ModrinthPacks.FILE, ModrinthPacks.UNDONE)) {
            try {
                if (Files.isRegularFile(state.resolve(name))) {
                    Files.copy(state.resolve(name), game.resolve(name), StandardCopyOption.REPLACE_EXISTING);
                }
            } catch (IOException ignored) {
                // the files themselves are back; only the pack's version number is then wrong
            }
        }
    }

    /** Null = done, otherwise the reason this one file was left alone. */
    private static String undoOne(Path game, Path run, String relative, String oldName, String newName, String project) {
        if (newName.isEmpty() ? oldName.isEmpty() : !UNDO_NAME.matcher(newName).matches()) return "unreadable entry";
        if (!oldName.isEmpty() && !UNDO_NAME.matcher(oldName).matches()) return "unreadable entry";
        Path folder = game.resolve(relative).normalize();
        Path kept = run.resolve(relative).normalize();
        if (relative.isBlank() || !folder.startsWith(game) || (folder.equals(game) && !relative.equals(".")) || !kept.startsWith(run)) return "unreadable entry";
        // a removed file may be there again (Minecraft writes missing settings files anew): the kept one takes its place
        String here = !newName.isEmpty() ? newName : oldName.endsWith(".disabled") ? oldName.substring(0, oldName.length() - ".disabled".length()) : oldName;
        Path current = Files.isRegularFile(folder.resolve(here)) ? folder.resolve(here)
                : Files.isRegularFile(folder.resolve(here + ".disabled")) ? folder.resolve(here + ".disabled") : null;
        try {
            if (oldName.isEmpty()) {                                           // a mod the run added
                if (current != null && !isKrovexClient(current) && !trash(current)) return "could not be moved to the Recycle Bin";
                forget(folder, newName);
                return null;
            }
            Path backup = kept.resolve(oldName);
            if (!Files.isRegularFile(backup)) return "the kept old file is missing";
            if (current != null && isKrovexClient(current)) return "Krovex Client is managed by the launcher";
            String plain = oldName.endsWith(".disabled") ? oldName.substring(0, oldName.length() - ".disabled".length()) : oldName;
            boolean disabled = current != null ? current.getFileName().toString().endsWith(".disabled") : oldName.endsWith(".disabled");
            Path target = folder.resolve(plain + (disabled ? ".disabled" : ""));
            boolean sameFile = current != null && current.getFileName().toString().equalsIgnoreCase(target.getFileName().toString());
            if (!sameFile && (Files.exists(folder.resolve(plain)) || Files.exists(folder.resolve(plain + ".disabled")))) {
                return "the old version is already in the folder";
            }
            if (sameFile) {
                // same file name: the newer file steps aside, and comes back if the old one cannot be put in
                Path aside = Files.createTempDirectory(folder, ".krovex-download-").resolve(current.getFileName().toString());
                Files.move(current, aside);
                try {
                    Files.move(backup, target);
                } catch (IOException error) {
                    Files.move(aside, current);
                    Files.deleteIfExists(aside.getParent());
                    return "the old file could not be put back";
                }
                if (!trash(aside)) Files.deleteIfExists(aside);
                Files.deleteIfExists(aside.getParent());
            } else {
                // other file name: the old file goes in first, and comes out again if the newer one cannot be removed
                Files.createDirectories(folder);
                Files.move(backup, target);
                if (current != null && !trash(current)) {
                    Files.move(target, backup);
                    return "the newer file could not be moved to the Recycle Bin";
                }
            }
            HASHES.remove(target.toAbsolutePath().normalize());
            if (current != null) HASHES.remove(current.toAbsolutePath().normalize());
            forget(folder, newName);
            ModpackRecord.renamed(folder, newName, plain);
            if (project.matches("[A-Za-z0-9]{6,16}")) {
                try {
                    Path receipts = folder.resolve(".krovex-projects");
                    Files.createDirectories(receipts);
                    Files.writeString(receipts.resolve(plain + ".txt"), "Modrinth:" + project);
                } catch (IOException ignored) {
                    // only the Explore tab's "installed" mark depends on it
                }
            }
            return null;
        } catch (IOException | RuntimeException error) {
            return describe(error);
        }
    }

    /** Drops the launcher's side files of a file that is gone. */
    static void forget(Path folder, String name) {
        if (name.isEmpty()) return;
        try {
            Files.deleteIfExists(folder.resolve(".krovex-projects").resolve(name + ".txt"));
            Files.deleteIfExists(folder.resolve(".krovex-icons").resolve(name + ".png"));
        } catch (IOException ignored) {
            // harmless leftovers
        }
    }

    static void deleteTree(Path root) {
        if (!Files.exists(root)) return;
        try (var walk = Files.walk(root)) {
            for (Path path : walk.sorted(java.util.Comparator.reverseOrder()).toList()) Files.deleteIfExists(path);
        } catch (IOException | RuntimeException ignored) {
            // what is left is found and removed by the next run
        }
    }

    /** The Recycle Bin, the same way the Content tab's delete button does it. */
    private static boolean trash(Path file) {
        try {
            return Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.MOVE_TO_TRASH)
                    && Desktop.getDesktop().moveToTrash(file.toFile());
        } catch (RuntimeException error) {
            return false;
        }
    }

    /** Keeps the launcher's side files (Explore receipt, remembered icon) with the renamed file. */
    private static void bookkeeping(Path folder, String oldName, Update update) {
        ModpackRecord.renamed(folder, oldName, update.newFileName());        // a pack file stays a pack file
        try {
            Path receipts = folder.resolve(".krovex-projects");
            Files.deleteIfExists(receipts.resolve(oldName + ".txt"));
            Files.createDirectories(receipts);
            Files.writeString(receipts.resolve(update.newFileName() + ".txt"), "Modrinth:" + update.projectId());
        } catch (IOException ignored) {
            // the file is still recognised by its metadata or name
        }
        try {
            Path icon = folder.resolve(".krovex-icons").resolve(oldName + ".png");
            if (Files.isRegularFile(icon) && !oldName.equalsIgnoreCase(update.newFileName())) {
                Files.move(icon, icon.resolveSibling(update.newFileName() + ".png"), StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException ignored) {
            // the icon inside the new file is used instead
        }
    }

    /** A short, readable reason for the status line or the progress card. */
    static String describe(Exception error) {
        if (error instanceof HttpJson.HttpException http) {
            return http.statusCode == 429 ? "Modrinth is busy right now. Try again in a minute."
                    : "Modrinth answered with an error (HTTP " + http.statusCode + ").";
        }
        if (error instanceof java.net.ConnectException || error instanceof java.net.UnknownHostException
                || error instanceof java.net.http.HttpTimeoutException
                || error instanceof java.nio.channels.UnresolvedAddressException) {
            return "Modrinth could not be reached. Check your internet connection.";
        }
        String message = error.getMessage();
        if (message == null || message.isBlank()) return "Something went wrong.";
        if (message.contains("sha1 mismatch")) return "The download did not match Modrinth's checksum.";
        return message.length() > 160 ? message.substring(0, 160) + "\u2026" : message;
    }

    // ------------------------------------------------------------------ the table's "Update" column

    /** Renderer and editor of the Update column: a pill "Update to <version>" on rows that have one, nothing otherwise. */
    static final class UpdateAction extends AbstractCellEditor implements TableCellRenderer, TableCellEditor {
        static final int WIDTH = 120;
        private final IntFunction<Update> lookup;          // model row -> update or null
        private final Predicate<Update> busy;
        private final IntConsumer action;                  // gets the model row
        private final JPanel empty = holder(null);
        private final ExplorePanel.Pill painted = pill(() -> { });
        private final JPanel paintedHolder = holder(painted);

        UpdateAction(IntFunction<Update> lookup, Predicate<Update> busy, IntConsumer action) {
            this.lookup = lookup;
            this.busy = busy;
            this.action = action;
        }

        private static ExplorePanel.Pill pill(Runnable action) {
            ExplorePanel.Pill pill = new ExplorePanel.Pill("", ExplorePanel.Pill.INSTALL, action);
            pill.setPreferredSize(new Dimension(WIDTH - 22, 30));
            return pill;
        }

        private static JPanel holder(Component child) {
            JPanel panel = new JPanel(new GridBagLayout());
            panel.setOpaque(false);
            if (child != null) panel.add(child);
            return panel;
        }

        private void dress(ExplorePanel.Pill pill, Update update) {
            boolean working = busy.test(update);
            pill.setText(working ? "Updating\u2026" : "Update");
            pill.setEnabled(!working);
            String tip = update.currentVersion().isBlank() ? update.label()
                    : update.currentVersion() + " \u2192 " + update.newVersion();
            pill.setToolTipText(tip);
            pill.getAccessibleContext().setAccessibleName(update.label());
        }

        @Override public Component getTableCellRendererComponent(JTable table, Object value, boolean selected,
                                                                 boolean focused, int row, int column) {
            Update update = lookup.apply(table.convertRowIndexToModel(row));
            if (update == null) return empty;
            dress(painted, update);
            return paintedHolder;
        }

        @Override public Component getTableCellEditorComponent(JTable table, Object value, boolean selected,
                                                               int row, int column) {
            int modelRow = table.convertRowIndexToModel(row);
            Update update = lookup.apply(modelRow);
            if (update == null) return holder(null);
            ExplorePanel.Pill live = pill(() -> {
                cancelCellEditing();
                action.accept(modelRow);
            });
            dress(live, update);
            return holder(live);
        }

        @Override public Object getCellEditorValue() { return null; }
    }
}
