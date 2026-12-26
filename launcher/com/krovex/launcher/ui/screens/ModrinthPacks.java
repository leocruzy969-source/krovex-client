package com.krovex.launcher.ui.screens;

import com.krovex.launcher.launch.ManagedClientMod;
import com.krovex.launcher.model.Installation;
import com.krovex.launcher.model.InstallationStore;
import com.krovex.launcher.modpack.PackDownloads;
import com.krovex.launcher.modpack.PackFiles;
import com.krovex.launcher.network.HttpJson;
import com.krovex.launcher.ui.InstanceIcons;
import com.krovex.theme.json.Json;
import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Modpacks from Modrinth: their versions, a new instance made from one, and later the update of that instance.
 *
 * Install: everything is downloaded and checked in a helper folder first, the instance is only made at the end. When files
 * cannot be had, {@link Progress#missing} asks: try again, go on without them, or stop. What the pack brought is noted
 * down in {@code <game folder>/.krovex-modrinth.json} (path and SHA-1 of every file), next to the {@link ModpackRecord}
 * the Content tab uses.
 *
 * Update: the new version is compared with those notes, so only the pack's own files are touched. Mods the player added,
 * worlds, options, settings files the player changed, mods switched off or deleted all stay as they are. The replaced
 * files are kept by {@link ModUpdates.Batch}, which is what "Undo last update" puts back.
 */
public final class ModrinthPacks {
    static final String FILE = ".krovex-modrinth.json";
    /** Only there right after an undo: the Minecraft and loader version from before the update, see {@link #afterUndo}. */
    static final String UNDONE = ".krovex-pack-undone.json";
    private static final String API = "https://api.modrinth.com/v2";
    private static final Pattern ID = Pattern.compile("[A-Za-z0-9]{6,16}");
    private static final Pattern PROJECT_URL = Pattern.compile("https://cdn\\.modrinth\\.com/data/([A-Za-z0-9]{6,16})/versions/.*");
    private static final Pattern CONTENT = Pattern.compile("(mods|resourcepacks|shaderpacks)/[^/]+\\.(jar|zip)");
    private static final Pattern RELEASE = Pattern.compile("\\d+(\\.\\d+)+");
    private static final Set<String> OWN_OPTIONS = Set.of("options.txt", "optionsof.txt", "optionsshaders.txt", "servers.dat");
    private static final long MAX_UNPACKED = 4L << 30;
    private static final Set<String> RUNNING = ConcurrentHashMap.newKeySet();

    private ModrinthPacks() { }

    /** type = release, beta or alpha; date = ISO time; loaders in lower case. */
    public record PackVersion(String id, String number, String name, List<String> gameVersions, List<String> loaders,
                              String type, String date) {
        public boolean isRelease() { return "release".equals(type); }
    }

    /** Called from the worker thread. done and total are bytes, total 0 = not known. */
    public interface Progress {
        void at(String what, long done, long total);
        boolean cancelled();
        /**
         * Some of the {@code count} files could not be downloaded: waits for the player's answer. {@code without} = going on
         * without them is possible. Null = nobody to ask, the install or update fails then.
         */
        default Answer missing(List<PackDownloads.Item> files, int count, boolean without) throws InterruptedException { return null; }
    }

    public enum Answer { TRY_AGAIN, WITHOUT, CANCEL }

    public record Origin(String project, String version, String number, String title) { }

    public record PackUpdate(Origin from, PackVersion to) { }

    // ------------------------------------------------------------------ versions

    /** Newest first. */
    public static List<PackVersion> versions(String projectId) throws IOException {
        return versions(projectId, "");
    }

    private static List<PackVersion> versions(String projectId, String filter) throws IOException {
        List<PackVersion> all = new ArrayList<>();
        for (Map<?, ?> version : ModUpdates.objects(array("/project/" + part(projectId) + "/version?include_changelog=false" + filter))) {
            if (packFile(version) == null) continue;
            String number = ModUpdates.text(version, "version_number"), name = ModUpdates.text(version, "name");
            all.add(new PackVersion(ModUpdates.text(version, "id"), number.isBlank() ? name : number, name,
                    strings(version.get("game_versions")), strings(version.get("loaders")),
                    ModUpdates.text(version, "version_type"), ModUpdates.text(version, "date_published")));
        }
        all.sort((a, b) -> time(b.date()).compareTo(time(a.date())));
        return all;
    }

    /** The version to offer first: the newest release Krovex works with, else the newest release, else the newest. */
    public static PackVersion recommended(List<PackVersion> all) {
        for (PackVersion version : all) if (version.isRelease() && krovex(version)) return version;
        for (PackVersion version : all) if (version.isRelease()) return version;
        return all.isEmpty() ? null : all.get(0);
    }

    private static boolean krovex(PackVersion version) {
        return version.loaders().contains("fabric")
                && version.gameVersions().stream().anyMatch(game -> ManagedClientMod.supports(game, Installation.Loader.FABRIC));
    }

    private static List<?> array(String path) throws IOException {
        try {
            return HttpJson.getArray(API + path);
        } catch (InterruptedException stop) {
            Thread.currentThread().interrupt();
            throw new InterruptedIOException("Cancelled.");
        }
    }

    private static String part(String id) { return URLEncoder.encode(id, StandardCharsets.UTF_8); }

    private static List<String> strings(Object value) {
        List<String> out = new ArrayList<>();
        if (value instanceof List<?> list) for (Object item : list) if (item instanceof String text) out.add(text.toLowerCase(Locale.ROOT));
        return List.copyOf(out);
    }

    private static Instant time(String date) {
        try {
            return Instant.parse(date);
        } catch (RuntimeException unknown) {
            return Instant.EPOCH;
        }
    }

    /** The .mrpack of a version (packs may carry other files too), or null. */
    private static Map<?, ?> packFile(Map<?, ?> version) {
        Map<?, ?> first = ModUpdates.primaryFile(version);
        if (isPack(first)) return first;
        for (Map<?, ?> file : ModUpdates.objects(version.get("files"))) if (isPack(file)) return file;
        return null;
    }

    private static boolean isPack(Map<?, ?> file) {
        return ModUpdates.text(file, "filename").toLowerCase(Locale.ROOT).endsWith(".mrpack");
    }

    // ------------------------------------------------------------------ what an instance was made from

    /** One file of the pack: its path without ".disabled", and whether the pack ships it switched off. */
    private record Noted(String path, String sha1, String project, boolean disabled) { }

    private record Notes(Origin origin, String date, Map<String, Noted> files) { }

    private record Cached(FileTime time, long size, Notes notes) { }
    private static final Map<Path, Cached> NOTES = new ConcurrentHashMap<>();

    private static Notes notes(Installation installation) {
        if (installation == null || installation.gameDirectory() == null) return null;
        Path file = installation.gameDirectory().resolve(FILE).toAbsolutePath().normalize();
        if (!Files.isRegularFile(file) || !Files.isRegularFile(file.resolveSibling(ModpackRecord.FILE))) return null;
        try {
            FileTime time = Files.getLastModifiedTime(file);
            long size = Files.size(file);
            Cached cached = NOTES.get(file);
            if (cached != null && cached.time().equals(time) && cached.size() == size) return cached.notes();
            Map<String, Object> json = Json.parseObject(Files.readString(file, StandardCharsets.UTF_8));
            Map<String, Noted> files = new LinkedHashMap<>();
            for (Map<?, ?> item : ModUpdates.objects(json.get("files"))) {
                Noted noted = new Noted(ModUpdates.text(item, "path"), ModUpdates.text(item, "sha1"),
                        ModUpdates.text(item, "project"), Boolean.TRUE.equals(item.get("disabled")));
                if (PackFiles.clean(noted.path(), true) != null) files.put(low(noted.path()), noted);
            }
            Origin origin = new Origin(ModUpdates.text(json, "project"), ModUpdates.text(json, "version"),
                    ModUpdates.text(json, "number"), ModUpdates.text(json, "title"));
            Notes notes = ID.matcher(origin.project()).matches() ? new Notes(origin, ModUpdates.text(json, "date"), files) : null;
            NOTES.put(file, new Cached(time, size, notes));
            return notes;
        } catch (IOException | RuntimeException unreadable) {
            return null;                                                       // a normal instance then
        }
    }

    private static String write(Origin origin, String date, Iterable<Noted> files) {
        Map<String, Object> json = new LinkedHashMap<>();
        json.put("format", 1);
        json.put("project", origin.project());
        json.put("version", origin.version());
        json.put("number", origin.number());
        json.put("title", origin.title());
        json.put("date", date);
        List<Object> list = new ArrayList<>();
        for (Noted noted : files) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("path", noted.path());
            item.put("sha1", noted.sha1());
            if (!noted.project().isEmpty()) item.put("project", noted.project());
            if (noted.disabled()) item.put("disabled", true);
            list.add(item);
        }
        json.put("files", list);
        return Json.write(json, false);
    }

    /** Null = this instance was not made from a Modrinth pack (or was unlinked). Reads one small file, remembered. */
    public static Origin origin(Installation installation) {
        Notes notes = notes(installation);
        return notes == null ? null : notes.origin();
    }

    /** True when an instance was made from this pack (the project's id, not its slug). */
    public static boolean installed(InstallationStore store, String projectId) {
        for (Installation installation : store.all()) {
            Origin origin = origin(installation);
            if (origin != null && origin.project().equals(projectId)) return true;
        }
        return false;
    }

    static void unlink(Path gameDirectory) throws IOException {
        Files.deleteIfExists(gameDirectory.resolve(FILE));
    }

    public static boolean running(String installationId) { return RUNNING.contains(installationId); }

    // ------------------------------------------------------------------ reading a pack

    /** One file the pack wants in the instance. {@code source} = where it lies now, null = still to be downloaded. */
    private static final class Entry {
        String path, sha1 = "", project = "";
        boolean disabled;
        PackDownloads.Item item;                                               // how to get it; null = the pack brings it
        Path source;

        String key() { return low(path); }
        String target() { return path + (disabled ? ".disabled" : ""); }
        String name() { return path.substring(path.lastIndexOf('/') + 1); }
        Noted noted() { return new Noted(path, sha1, project, disabled); }
    }

    private record Pack(String id, String project, String number, String date, String name, String minecraft,
                        Installation.Loader loader, String loaderVersion, Map<String, Object> krovex, Map<String, Entry> files,
                        List<PackDownloads.Item> refused) {
        String loaderName() { return loader.name().toLowerCase(Locale.ROOT); }
    }

    private static String low(String path) { return path.toLowerCase(Locale.ROOT); }

    private static boolean isContent(String path) { return CONTENT.matcher(low(path)).matches(); }

    /** Downloads the .mrpack into {@code work}, unpacks its overrides there and lists everything the pack brings. */
    private static Pack open(String versionId, Path work, Progress progress) throws IOException, InterruptedException {
        progress.at("Getting the modpack", 0, 0);
        if (!ID.matcher(versionId).matches()) throw new IOException("This modpack version is not valid.");
        Map<String, Object> version = HttpJson.getObject(API + "/version/" + versionId);
        Map<?, ?> file = packFile(version);
        if (file == null) throw new IOException("This version has no modpack file.");
        var archive = new PackDownloads.Item("pack.mrpack", List.of(ModUpdates.text(file, "url")), ModUpdates.hashes(file).get("sha1"),
                ModUpdates.hashes(file).get("sha512"), file.get("size") instanceof Number size ? size.longValue() : 0);
        if (!archive.canRetry()) throw new IOException("Modrinth did not return a supported file.");
        PackDownloads.get(List.of(archive), work.resolve("pack"), watch(progress, "Getting the modpack"));
        if (archive.missing()) throw new IOException("The modpack itself could not be downloaded. " + archive.reason().text + ".");

        Map<String, Object> index;
        Map<String, Entry> files = new LinkedHashMap<>();
        List<PackDownloads.Item> refused = new ArrayList<>();
        Map<String, Object> krovex = null;
        try {
            krovex = KrovexPackImport.read(archive.source());
        } catch (IOException | RuntimeException notFromKrovex) {
            // an ordinary pack
        }
        Set<String> added = KrovexPackImport.addedByKrovex(krovex);
        try (ZipFile zip = new ZipFile(archive.source().toFile())) {
            ZipEntry list = zip.getEntry("modrinth.index.json");
            if (list == null || list.getSize() > 64L << 20) throw new IOException("This is not a valid modpack (its file list is missing).");
            try (InputStream in = zip.getInputStream(list)) {
                index = Json.parseObject(new String(in.readAllBytes(), StandardCharsets.UTF_8));
            } catch (RuntimeException broken) {
                throw new IOException("This is not a valid modpack (its file list is broken).", broken);
            }
            for (Map<?, ?> item : ModUpdates.objects(index.get("files"))) {
                if (item.get("env") instanceof Map<?, ?> env && "unsupported".equals(env.get("client"))) continue;
                Entry entry = entry(ModUpdates.text(item, "path"));
                if (entry == null) {
                    refused.add(PackDownloads.Item.refused(ModUpdates.text(item, "path"), PackDownloads.Reason.NAME));
                    continue;
                }
                if (own(entry, added)) continue;
                Map<?, ?> hashes = ModUpdates.hashes(item);
                entry.item = new PackDownloads.Item(entry.target(), item.get("downloads") instanceof List<?> urls
                        ? urls.stream().filter(String.class::isInstance).map(String.class::cast).toList() : List.of(),
                        hashes.get("sha1"), hashes.get("sha512"), item.get("fileSize") instanceof Number size ? size.longValue() : 0);
                entry.sha1 = entry.item.sha1();
                var project = PROJECT_URL.matcher(entry.item.urls.isEmpty() ? "" : entry.item.urls.get(0));
                if (project.matches()) entry.project = project.group(1);
                files.put(entry.key(), entry);
            }
            unpack(zip, "overrides/", work.resolve("overrides"), added, files, progress);
            unpack(zip, "client-overrides/", work.resolve("client-overrides"), added, files, progress);
        }
        Map<?, ?> needs = index.get("dependencies") instanceof Map<?, ?> map ? map : Map.of();
        String minecraft = ModUpdates.text(needs, "minecraft");
        if (minecraft.isBlank()) throw new IOException("The modpack does not say which Minecraft version it needs.");
        Installation.Loader loader = Installation.Loader.VANILLA;
        String loaderVersion = null;
        for (String[] known : new String[][] {{"fabric-loader", "FABRIC"}, {"quilt-loader", "QUILT"}, {"forge", "FORGE"}, {"neoforge", "NEOFORGE"}}) {
            if (!ModUpdates.text(needs, known[0]).isBlank()) {
                loader = Installation.Loader.valueOf(known[1]);
                loaderVersion = ModUpdates.text(needs, known[0]);
                break;
            }
        }
        String number = ModUpdates.text(version, "version_number");
        return new Pack(versionId, ModUpdates.text(version, "project_id"), number.isBlank() ? ModUpdates.text(version, "name") : number,
                ModUpdates.text(version, "date_published"), ModUpdates.text(index, "name"), minecraft, loader, loaderVersion, krovex, files, refused);
    }

    private static Entry entry(String raw) {
        String path = PackFiles.clean(raw, true);
        if (path == null) return null;
        Entry entry = new Entry();
        entry.disabled = low(path).endsWith(".disabled") && isContent(path.substring(0, path.length() - ".disabled".length()));
        entry.path = entry.disabled ? path.substring(0, path.length() - ".disabled".length()) : path;
        return entry;
    }

    /** Krovex itself (and a Fabric API our exporter added): the launcher brings its own up-to-date copy. */
    private static boolean own(Entry entry, Set<String> added) {
        if (!low(entry.path).startsWith("mods/") || !isContent(entry.path)) return false;
        String name = low(entry.name());
        return KrovexPackImport.isKrovexJar(name) || added.contains(name) && (name.startsWith("krovex") || name.startsWith("fabric-api"));
    }

    private static void unpack(ZipFile zip, String prefix, Path into, Set<String> added, Map<String, Entry> files, Progress progress)
            throws IOException, InterruptedException {
        long left = MAX_UNPACKED;
        byte[] buffer = new byte[1 << 16];
        var entries = zip.entries();
        while (entries.hasMoreElements()) {
            ZipEntry item = entries.nextElement();
            String name = item.getName().replace('\\', '/');
            if (item.isDirectory() || !name.startsWith(prefix)) continue;
            stopIf(progress);
            Entry entry = entry(name.substring(prefix.length()));
            if (entry == null || own(entry, added)) continue;                   // a path that leaves the folder is never unpacked
            Path target = PackFiles.inside(into, entry.path);
            Files.createDirectories(target.getParent());
            try (InputStream in = zip.getInputStream(item); var out = Files.newOutputStream(target)) {
                for (int read = in.read(buffer); read >= 0; read = in.read(buffer)) {
                    left -= read;
                    if (left < 0) throw new IOException("The modpack is too big to unpack.");
                    out.write(buffer, 0, read);
                }
            }
            entry.source = target;
            entry.sha1 = ModUpdates.digest(target, "SHA-1");
            files.put(entry.key(), entry);
        }
    }

    // ------------------------------------------------------------------ downloads

    private static void stopIf(Progress progress) throws InterruptedException {
        if (progress.cancelled() || Thread.interrupted()) throw new InterruptedException("Cancelled.");
    }

    private static PackDownloads.Watch watch(Progress progress, String title) {
        return new PackDownloads.Watch() {
            @Override public void at(int number, int count, String name, long bytes, long total) {
                progress.at(title != null ? title : "Downloading " + number + " of " + count + ": " + name, bytes, total);
            }
            @Override public boolean cancelled() { return progress.cancelled(); }
        };
    }

    /**
     * Gets every entry that has no {@code source} yet. When some cannot be had the player is asked, as often as he tries
     * again. Returns the entries to go on without. {@code without} says whether that is possible; {@code refused} are files
     * the launcher does not take from a pack, only there to be told.
     */
    private static List<Entry> download(Collection<Entry> files, List<PackDownloads.Item> refused, Path into, Progress progress,
                                        Predicate<List<Entry>> without) throws IOException, InterruptedException {
        List<Entry> open = files.stream().filter(entry -> entry.source == null).toList();
        while (true) {
            PackDownloads.get(open.stream().map(entry -> entry.item).toList(), into, watch(progress, null));
            for (Entry entry : open) {
                if (entry.item.missing()) continue;
                entry.source = entry.item.source();
                entry.sha1 = entry.item.sha1();
            }
            stopIf(progress);
            List<Entry> missing = open.stream().filter(entry -> entry.source == null).toList();
            if (missing.isEmpty() && refused.isEmpty()) return missing;
            List<PackDownloads.Item> told = new ArrayList<>(missing.stream().map(entry -> entry.item).toList());
            told.addAll(refused);
            Answer answer = progress.missing(told, open.size() + refused.size(), without.test(missing));
            if (answer == null) {
                String names = String.join(", ", told.stream().limit(3).map(PackDownloads.Item::name).toList());
                throw new IOException("Could not download " + names + (told.size() > 3 ? " and " + (told.size() - 3) + " more" : "")
                        + ". " + told.get(0).reason().text + ".");
            }
            if (answer == Answer.CANCEL) throw new InterruptedException("Cancelled.");
            if (answer == Answer.WITHOUT) return missing;
        }
    }

    // ------------------------------------------------------------------ install

    /**
     * Makes a new instance from a pack version. {@code title} and {@code iconUrl} are what the pack's page shows (both may
     * be null). Throws InterruptedException when cancelled; a cancelled or failed install leaves nothing behind.
     */
    public static Installation install(InstallationStore store, String projectId, String title, String iconUrl,
                                       PackVersion version, Progress progress) throws IOException, InterruptedException {
        Path work = PackFiles.workFolder(store);
        try {
            Pack pack = open(version.id(), work, progress);
            // left out ones are not noted as part of the pack: its next update brings them then
            List<Entry> without = download(pack.files().values(), pack.refused(), work.resolve("downloads"), progress, missing -> true);
            pack.files().values().removeAll(without);
            progress.at("Preparing the instance", 0, 0);
            Path game = Files.createDirectories(work.resolve("game"));
            Set<String> keys = new LinkedHashSet<>();
            for (Entry entry : pack.files().values()) {
                stopIf(progress);
                Path target = PackFiles.inside(game, entry.target());
                Files.createDirectories(target.getParent());
                PackFiles.move(entry.source, target);
                String key = recordKey(entry.path);
                if (key != null) keys.add(key);
            }
            String wanted = title == null || title.isBlank() ? pack.name() : title;
            wanted = wanted.replaceAll("[\\p{Cntrl}]+", " ").strip();
            if (wanted.isEmpty()) wanted = "Modpack";
            if (wanted.length() > 60) wanted = wanted.substring(0, 60).strip();
            String project = ID.matcher(pack.project()).matches() ? pack.project() : projectId;
            ModpackRecord.save(game, wanted, keys);
            Files.writeString(game.resolve(FILE), write(new Origin(project, pack.id(), pack.number(), wanted), pack.date(),
                    pack.files().values().stream().map(Entry::noted).toList()), StandardCharsets.UTF_8);
            PackDownloads.saveList(game, wanted, left(without, pack));
            icon(iconUrl, game);
            String loaderVersion = loaderVersion(pack, pack.minecraft(), work);
            stopIf(progress);

            progress.at("Putting files in place", 0, 0);
            String name = freeName(store, wanted);
            Installation made = PackFiles.onEventThread(() -> {
                Installation created = PackFiles.create(store, name, pack.minecraft(), pack.loader());
                if (loaderVersion != null) created.setLoaderVersion(loaderVersion);
                return created;
            });
            try {
                PackFiles.moveInto(game, made.gameDirectory());
                if (pack.krovex() != null) KrovexPackImport.apply(pack.krovex(), made);
                InstanceIcons.forget(made.gameDirectory());
                PackFiles.onEventThread(() -> { store.save(); return null; });
                stopIf(progress);
            } catch (IOException | InterruptedException | RuntimeException error) {
                PackFiles.remove(store, made);
                throw error;
            }
            return made;
        } finally {
            PackFiles.delete(work);
        }
    }

    private static List<PackDownloads.Item> left(List<Entry> without, Pack pack) {
        List<PackDownloads.Item> all = new ArrayList<>(without.stream().map(entry -> entry.item).toList());
        all.addAll(pack.refused());
        return all;
    }

    private static String freeName(InstallationStore store, String wanted) {
        Set<String> taken = new HashSet<>();
        for (Installation installation : store.all()) taken.add(low(installation.name()));
        String name = wanted;
        for (int number = 2; taken.contains(low(name)); number++) name = wanted + " (" + number + ")";
        return name;
    }

    /** The pack's loader version, or a newer one when Krovex needs it. */
    private static String loaderVersion(Pack pack, String minecraft, Path work) {
        if (pack.loaderVersion() == null) return null;
        Installation asks = new Installation("check", "check", minecraft, pack.loader(), work);
        asks.setLoaderVersion(pack.loaderVersion());
        LoaderFix.raise(asks);
        return asks.loaderVersion();
    }

    private static void icon(String url, Path game) {
        if (url == null || !PackDownloads.allowed(url)) return;
        try {
            var asks = java.net.http.HttpRequest.newBuilder(java.net.URI.create(url)).header("User-Agent", "KrovexLauncher/0.1.0").build();
            var answer = HttpJson.rawClient().sendAsync(asks, java.net.http.HttpResponse.BodyHandlers.ofByteArray()).get(15, TimeUnit.SECONDS);
            if (answer.statusCode() != 200 || answer.body().length > InstanceIcons.MAX_PICTURE_BYTES) return;
            ContentIcons.missing(null);                                        // loads the class that teaches Java to read webp
            var picture = javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(answer.body()));
            if (picture != null) InstanceIcons.savePicture(game, picture);
        } catch (InterruptedException stop) {
            Thread.currentThread().interrupt();
        } catch (Exception | LinkageError noPicture) {
            // the instance gets the usual tile
        }
    }

    /** {@code mods/sodium.jar} like {@link ModpackRecord#key}, or null for a file outside the content folders. */
    private static String recordKey(String path) {
        String[] step = low(path).split("/");
        return step.length > 1 && Set.of("mods", "resourcepacks", "shaderpacks").contains(step[0]) && !step[1].startsWith(".")
                ? step[0] + "/" + step[1] : null;
    }

    // ------------------------------------------------------------------ update

    /**
     * The newest version for the same loader, or null. A release only moves to a release, a beta also to a beta, an alpha to
     * anything. Versions for the same Minecraft come first; one for a newer Minecraft is only offered when there is none and
     * the move does not take Krovex away.
     */
    public static PackUpdate check(Installation installation) throws IOException {
        Notes notes = notes(installation);
        if (notes == null) return null;
        String loader = installation.loader().name().toLowerCase(Locale.ROOT);
        boolean vanilla = installation.loader() == Installation.Loader.VANILLA;
        List<PackVersion> all = versions(notes.origin().project(),
                vanilla ? "" : "&loaders=" + URLEncoder.encode("[\"" + loader + "\"]", StandardCharsets.UTF_8));
        String type = "release";
        Instant since = time(notes.date());
        for (PackVersion version : all) {
            if (!version.id().equals(notes.origin().version())) continue;
            type = version.type();
            since = time(version.date());
        }
        String game = installation.minecraftVersion();
        PackVersion newerGame = null;
        for (PackVersion version : all) {
            if (version.id().equals(notes.origin().version()) || !time(version.date()).isAfter(since)) continue;
            if (!vanilla && !version.loaders().contains(loader)) continue;
            if (!version.isRelease() && !(type.equals("alpha") || type.equals("beta") && version.type().equals("beta"))) continue;
            if (version.gameVersions().contains(low(game))) return new PackUpdate(notes.origin(), version);
            if (newerGame == null && RELEASE.matcher(game).matches() && version.gameVersions().stream()
                    .anyMatch(other -> RELEASE.matcher(other).matches() && LoaderFix.compare(other, game) > 0)) newerGame = version;
        }
        if (newerGame == null || ManagedClientMod.supports(game, installation.loader()) && !krovex(newerGame)) return null;
        return new PackUpdate(notes.origin(), newerGame);
    }

    /** One more sentence for the question before the update, or null. */
    public static String warning(Installation installation, PackUpdate update) {
        List<String> games = update.to().gameVersions();
        if (games.isEmpty() || games.contains(low(installation.minecraftVersion()))) return null;
        return "This version is for Minecraft " + games.get(games.size() - 1) + ", your instance uses " + installation.minecraftVersion()
                + ". Worlds you open after the update cannot go back, and mods you added yourself may not fit.";
    }

    /** What the update does with one file: {@code out} leaves the instance, {@code in} comes in (either may be null). */
    private record Change(Path out, Entry in, boolean disabled) { }

    private static Path on(Path game, String path) throws IOException {
        Path file = PackFiles.inside(game, path), off = file.resolveSibling(file.getFileName() + ".disabled");
        return Files.isRegularFile(file) ? file : isContent(path) && Files.isRegularFile(off) ? off : null;
    }

    private static boolean packFolderGone(Path game, String path, Set<String> keys) throws IOException {
        String key = recordKey(path);
        if (key == null || isContent(path) || path.split("/").length < 3 || !keys.contains(key)) return false;
        return !Files.isDirectory(PackFiles.inside(game, key));
    }

    private static boolean isOff(Path file) { return low(file.getFileName().toString()).endsWith(".disabled"); }

    /**
     * Brings an instance to another version of its pack and returns one sentence with what changed. Throws
     * InterruptedException when cancelled. When anything fails, the instance is exactly as it was.
     */
    public static String update(Installation installation, PackUpdate update, Progress progress) throws IOException, InterruptedException {
        if (!RUNNING.add(installation.id())) throw new IOException("This modpack is being updated already.");
        Path game = installation.gameDirectory().toAbsolutePath().normalize();
        Path work = null;
        try {
            Notes notes = notes(installation);
            if (notes == null) throw new IOException("This instance is not linked to a Modrinth modpack.");
            PackFiles.sweep(game, ".krovex-pack-update-");
            work = Files.createTempDirectory(game, ".krovex-pack-update-");
            return update(installation, notes, update.to(), game, work, progress);
        } finally {
            if (work != null) PackFiles.delete(work);
            RUNNING.remove(installation.id());
        }
    }

    private static String update(Installation installation, Notes notes, PackVersion to, Path game, Path work, Progress progress)
            throws IOException, InterruptedException {
        Pack pack = open(to.id(), work, progress);
        if (!pack.project().equals(notes.origin().project())) throw new IOException("This version belongs to another modpack.");
        if (pack.loader() != installation.loader()) {
            throw new IOException("This version needs " + pack.loaderName() + ", the instance uses "
                    + installation.loader().name().toLowerCase(Locale.ROOT) + ". Install it as a new instance.");
        }
        progress.at("Comparing files", 0, 0);
        String minecraft = minecraft(installation, pack, to);
        boolean sameGame = minecraft.equals(installation.minecraftVersion());
        ModpackRecord.Pack record = ModpackRecord.read(game);
        Set<String> keys = new LinkedHashSet<>(record == null ? Set.of() : record.keys());

        // which old file does each new one follow: the same path, else the same Modrinth project, else the same name without a version
        Map<String, Noted> before = new LinkedHashMap<>(notes.files());
        Map<Entry, Noted> follows = new HashMap<>();
        for (int pass = 0; pass < 3; pass++) {
            for (Entry entry : pack.files().values()) {
                if (follows.containsKey(entry)) continue;
                Noted match = pass == 0 ? before.get(entry.key()) : null;
                if (pass > 0 && isContent(entry.path)) {
                    for (Noted old : before.values()) {
                        if (!isContent(old.path()) || pack.files().containsKey(low(old.path())) || !folder(old.path()).equals(folder(entry.path))) continue;
                        boolean same = pass == 1 ? !old.project().isEmpty() && old.project().equals(entry.project)
                                : (old.project().isEmpty() || entry.project.isEmpty())
                                        && ModpackRecord.stem(low(old.path())).equals(ModpackRecord.stem(entry.key()));
                        if (same) { match = old; break; }
                    }
                }
                if (match == null) continue;
                follows.put(entry, match);
                before.remove(low(match.path()));
            }
        }

        List<Change> changes = new ArrayList<>();
        List<Noted> after = new ArrayList<>();
        Set<Path> claimed = new HashSet<>();
        int keptSettings = 0, stayOut = 0, alreadyThere = 0;
        for (Entry entry : pack.files().values()) {
            stopIf(progress);
            if (low(entry.path).startsWith("saves/")) continue;                  // worlds are the player's
            Noted old = follows.get(entry);
            boolean content = isContent(entry.path);
            Path there = on(game, entry.path);
            if (packFolderGone(game, entry.path, keys)) {                        // a switched off or deleted pack folder is not put back in pieces
                after.add(entry.noted());
                continue;
            }
            if (OWN_OPTIONS.contains(entry.key()) && there != null) {
                after.add(entry.noted());
                continue;
            }
            if (old == null) {
                if (there != null && content && !keys.contains(entry.key())) {     // the player's own file of that name wins and stays his
                    alreadyThere++;
                    continue;
                }
                if (there == null) {
                    changes.add(new Change(null, entry, entry.disabled));
                } else if (!ModUpdates.sha1(there).equals(entry.sha1)) {
                    if (content) { alreadyThere++; continue; }
                    keptSettings++;
                }
                after.add(entry.noted());
                continue;
            }
            after.add(entry.noted());
            Path now = on(game, old.path());
            boolean own = false;                                                // the player updated this mod himself
            if (now == null && content) {
                now = renamed(game, old, keys, notes);
                if (now != null && claimed.contains(now)) now = null;
                own = now != null;
            }
            if (now == null) {
                if (content) stayOut++;
                else if (!entry.sha1.equals(old.sha1())) changes.add(new Change(null, entry, false));
                continue;
            }
            String hash = ModUpdates.sha1(now);
            if (!content) {
                if (hash.equals(entry.sha1) || entry.sha1.equals(old.sha1())) continue;
                if (hash.equals(old.sha1())) changes.add(new Change(now, entry, false));
                else keptSettings++;
                continue;
            }
            claimed.add(now);
            boolean off = isOff(now) == old.disabled() ? entry.disabled : isOff(now);      // the player's switch wins
            boolean sameName = low(plain(now)).equals(low(entry.name()));
            if (hash.equals(entry.sha1) && sameName) continue;
            if (!hash.equals(old.sha1()) && entry.sha1.equals(old.sha1())) continue;       // the pack did not change it, the player did
            if ((own || !hash.equals(old.sha1())) && sameGame && newer(hash, entry.sha1)) continue;
            if (!sameName && there != null) changes.add(new Change(now, null, false));     // the new version is already in the folder
            else changes.add(new Change(now, entry, off));
        }
        int gone = 0;
        for (Noted old : before.values()) {                                     // no longer part of the pack
            String path = low(old.path());
            if (path.startsWith("saves/") || OWN_OPTIONS.contains(path)) continue;
            boolean content = isContent(old.path());
            Path now = on(game, old.path());
            if (now == null && content) now = renamed(game, old, keys, notes);
            if (now == null || claimed.contains(now) || !content && !ModUpdates.sha1(now).equals(old.sha1())) continue;
            changes.add(new Change(now, null, false));
            gone++;
        }

        List<Entry> wanted = changes.stream().map(Change::in).filter(java.util.Objects::nonNull).toList();
        Map<Entry, Change> places = new HashMap<>();
        for (Change change : changes) if (change.in() != null) places.put(change.in(), change);
        // without a file: the old one stays as it is. Not with a new Minecraft, the old mods would not start there
        List<Entry> without = download(wanted, List.of(), work.resolve("downloads"), progress, missing -> sameGame || missing.stream()
                .allMatch(entry -> places.get(entry).out() == null || !isContent(entry.path)));
        for (Entry entry : without) {
            changes.remove(places.get(entry));
            after.removeIf(noted -> low(noted.path()).equals(entry.key()));
            if (places.get(entry).out() != null && follows.get(entry) != null) after.add(follows.get(entry));
        }
        alreadyThere += dropDoubles(game, changes, after, keys, progress);
        boolean anyGame = pack.loader() == Installation.Loader.FABRIC || pack.loader() == Installation.Loader.QUILT;
        // a Forge version only fits the Minecraft it was made for
        String loaderVersion = anyGame || minecraft.equals(pack.minecraft()) ? loaderVersion(pack, minecraft, work) : null;
        if (loaderVersion != null && installation.loaderVersion() != null && LoaderFix.compare(installation.loaderVersion(), loaderVersion) > 0
                && (sameGame || anyGame)) {
            loaderVersion = installation.loaderVersion();                       // never back to an older loader
        }
        stopIf(progress);

        progress.at("Putting files in place", 0, 0);
        ModUpdates.Batch batch = ModUpdates.beginBatch(game);
        Origin origin = new Origin(pack.project(), pack.id(), pack.number(), notes.origin().title());
        swap(game, changes, batch, keys, () -> {
            for (String name : List.of(FILE, ModpackRecord.FILE)) batch.state(name, Files.readString(game.resolve(name), StandardCharsets.UTF_8));
            Map<String, Object> was = new LinkedHashMap<>();
            was.put("minecraft", installation.minecraftVersion());
            was.put("loaderVersion", installation.loaderVersion() == null ? "" : installation.loaderVersion());
            batch.state(UNDONE, Json.write(was, false));
        }, () -> {
            Path temporary = work.resolve("notes");
            Files.writeString(temporary, write(origin, pack.date(), after), StandardCharsets.UTF_8);
            for (String key : List.copyOf(keys)) if (isContent(key) && on(game, key) == null) keys.remove(key);     // deleted by the player
            ModpackRecord.save(game, record == null ? origin.title() : record.name(), keys);
            Files.move(temporary, game.resolve(FILE), StandardCopyOption.REPLACE_EXISTING);
        });
        batch.finish();
        try {
            PackDownloads.saveList(game, origin.title(), left(without, pack));
        } catch (IOException onlyANote) {
            // the update itself is done
        }
        installation.setMinecraftVersion(minecraft);
        if (loaderVersion != null) installation.setLoaderVersion(loaderVersion);

        int added = (int) changes.stream().filter(change -> change.out() == null).count();
        int changed = changes.size() - added - gone;
        List<String> did = new ArrayList<>();
        if (changed > 0) did.add(count(changed, "file") + " updated");
        if (added > 0) did.add(added + " added");
        if (gone > 0) did.add(gone + " removed");
        StringBuilder text = new StringBuilder("Updated to " + pack.number() + ": " + (did.isEmpty() ? "no files had to change" : String.join(", ", did)) + ".");
        if (!sameGame) text.append(" It uses Minecraft ").append(minecraft).append(" now.");
        if (keptSettings > 0) text.append(" Kept ").append(count(keptSettings, "settings file")).append(" you changed.");
        if (stayOut > 0) text.append(" Left out ").append(count(stayOut, "file")).append(" you had deleted.");
        if (!without.isEmpty()) text.append(" Could not download ").append(count(without.size(), "file")).append(", see ").append(PackDownloads.LIST).append(".");
        if (alreadyThere > 0) text.append(" Kept your own copy of ").append(count(alreadyThere, "file")).append(".");
        return text.toString();
    }

    /**
     * A version can be for several Minecraft versions while its file names one of them. Never back to an older Minecraft
     * (worlds cannot go back) and never away from Krovex when the instance's own version is on that list.
     */
    private static String minecraft(Installation installation, Pack pack, PackVersion to) {
        String now = installation.minecraftVersion(), next = pack.minecraft();
        if (now.equals(next) || !to.gameVersions().contains(low(now))) return next;
        boolean older = RELEASE.matcher(now).matches() && RELEASE.matcher(next).matches() && LoaderFix.compare(next, now) < 0;
        boolean losesKrovex = ManagedClientMod.supports(now, installation.loader()) && !ManagedClientMod.supports(next, installation.loader());
        return older || losesKrovex ? now : next;
    }

    private static String count(int number, String what) { return number + " " + what + (number == 1 ? "" : "s"); }

    private static String folder(String path) { return low(path.substring(0, path.lastIndexOf('/') + 1)); }

    private static String plain(Path file) {
        String name = file.getFileName().toString();
        return low(name).endsWith(".disabled") ? name.substring(0, name.length() - ".disabled".length()) : name;
    }

    /** A pack file the player updated with "Update": it has another name now, but is still marked as pack content. */
    private static Path renamed(Path game, Noted old, Set<String> keys, Notes notes) throws IOException {
        Path folder = PackFiles.inside(game, old.path()).getParent();
        if (!Files.isDirectory(folder)) return null;
        String prefix = folder(old.path()), stem = ModpackRecord.stem(low(old.path()));
        Path byName = null;
        try (var files = Files.list(folder)) {
            for (Path file : (Iterable<Path>) files::iterator) {
                String key = prefix + low(plain(file));
                if (!Files.isRegularFile(file) || !isContent(key) || !keys.contains(key) || notes.files().containsKey(key)) continue;
                Path receipt = folder.resolve(".krovex-projects").resolve(plain(file) + ".txt");
                String project = Files.isRegularFile(receipt) ? Files.readString(receipt, StandardCharsets.UTF_8).strip() : "";
                if (!old.project().isEmpty() && project.equals("Modrinth:" + old.project())) return file;
                if (project.isEmpty() && ModpackRecord.stem(key).equals(stem)) byName = file;
            }
        }
        return byName;
    }

    /** True when Modrinth says the first file came out after the second one. Unknown = false, the pack's file is taken. */
    private static boolean newer(String installed, String offered) throws InterruptedException {
        if (installed.equals(offered)) return false;
        try {
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("hashes", List.of(installed, offered));
            body.put("algorithm", "sha1");
            Map<String, Object> answer = HttpJson.postJson(API + "/version_files", body, Map.of());
            return answer.get(installed) instanceof Map<?, ?> mine && answer.get(offered) instanceof Map<?, ?> theirs
                    && ModUpdates.text(mine, "project_id").equals(ModUpdates.text(theirs, "project_id"))
                    && time(ModUpdates.text(mine, "date_published")).isAfter(time(ModUpdates.text(theirs, "date_published")));
        } catch (IOException | RuntimeException unknown) {
            return false;
        }
    }

    /** A mod that is new in the pack but that the player added himself long ago would be there twice: his copy stays. */
    private static int dropDoubles(Path game, List<Change> changes, List<Noted> after, Set<String> keys, Progress progress)
            throws IOException, InterruptedException {
        List<Change> fresh = changes.stream().filter(change -> change.out() == null && low(change.in().path).startsWith("mods/")
                && isContent(change.in().path)).toList();
        Path mods = game.resolve("mods");
        if (fresh.isEmpty() || !Files.isDirectory(mods)) return 0;
        Set<String> own = new HashSet<>();
        try (var files = Files.list(mods)) {
            for (Path file : (Iterable<Path>) files::iterator) {
                stopIf(progress);
                String name = low(file.getFileName().toString());
                if (Files.isRegularFile(file) && name.endsWith(".jar") && !keys.contains("mods/" + name)) own.addAll(ModUpdates.modIds(file, false));
            }
        }
        int dropped = 0;
        for (Change change : fresh) {
            if (java.util.Collections.disjoint(ModUpdates.modIds(change.in().source, false), own)) continue;
            changes.remove(change);
            after.removeIf(noted -> low(noted.path()).equals(change.in().key()));
            dropped++;
        }
        return dropped;
    }

    private interface Step { void run() throws IOException; }

    /**
     * Takes the old files out, then puts the new ones in. The old ones lie in the undo folder afterwards. A step that fails
     * (a file is in use) turns every step before it around.
     */
    private static void swap(Path game, List<Change> changes, ModUpdates.Batch batch, Set<String> keys, Step first, Step last) throws IOException {
        Deque<Step> back = new ArrayDeque<>();
        // mods first: when Minecraft still runs, it is the first one that says so
        List<Change> order = new ArrayList<>(changes);
        order.sort(java.util.Comparator.comparingInt(change -> change.out() != null && low(plain(change.out())).endsWith(".jar") ? 0 : 1));
        String at = "";
        try {
            first.run();
            for (Change change : order) {
                if (change.out() == null) continue;
                Path out = change.out();
                at = plain(out);
                batch.take(out);
                back.push(() -> PackFiles.move(batch.backup(out.getParent(), out.getFileName().toString()), out));
                batch.record(out.getParent(), out.getFileName().toString(), "", "");       // right away: a launcher that is closed now can still undo
            }
            for (Change change : order) {
                Path out = change.out();
                Entry in = change.in();
                Path target = in == null ? null : PackFiles.inside(game, in.path + (change.disabled() ? ".disabled" : ""));
                String project = in == null ? "" : in.project;
                if (target != null) {
                    at = in.name();
                    Files.createDirectories(target.getParent());
                    PackFiles.move(in.source, target);
                    back.push(() -> PackFiles.move(target, in.source));
                }
                if (target != null && (out == null || !out.getParent().equals(target.getParent()))) {
                    batch.record(target.getParent(), "", in.name(), isContent(in.path) ? project : "");
                } else if (target != null) {
                    batch.replaced(out.getParent(), out.getFileName().toString(), in.name(), isContent(in.path) ? project : "");
                }
                if (out != null) {
                    String key = recordKey(relative(game, out.resolveSibling(plain(out))));
                    if (key != null && isContent(key)) keys.remove(key);
                }
                String key = in == null ? null : recordKey(in.path);
                if (key != null) keys.add(key);
            }
            last.run();
        } catch (IOException | RuntimeException error) {
            boolean whole = true;
            while (!back.isEmpty()) {
                try {
                    back.pop().run();
                } catch (IOException | RuntimeException stuck) {
                    whole = false;
                }
            }
            for (String name : whole ? List.of(ModpackRecord.FILE) : List.<String>of()) {
                Path saved = batch.backup(game, ".krovex-state").resolve(name);
                if (Files.isRegularFile(saved)) Files.copy(saved, game.resolve(name), StandardCopyOption.REPLACE_EXISTING);
            }
            if (!whole) {
                batch.restart();                                               // only what is really out of place now
                for (Change change : order) {
                    Path out = change.out();
                    Entry in = change.in();
                    Path target = in == null ? null : PackFiles.inside(game, in.path + (change.disabled() ? ".disabled" : ""));
                    boolean kept = out != null && Files.isRegularFile(batch.backup(out.getParent(), out.getFileName().toString()));
                    boolean placed = target != null && Files.isRegularFile(target) && !Files.exists(in.source);
                    if (kept || placed) batch.record((kept ? out : target).getParent(), kept ? out.getFileName().toString() : "", placed ? in.name() : "", "");
                }
                batch.finish();
                throw new IOException("The update stopped at " + at + ". Close Minecraft, then use Undo last update.", error);
            }
            batch.abandon();
            throw new IOException(at.isEmpty() ? "The update could not start: " + error.getMessage()
                    : at + " is in use. Close Minecraft and try again. Nothing was changed.", error);
        }
        for (Change change : changes) {                                         // side files of what left (Explore's mark, the remembered icon)
            if (change.out() != null && isContent(relative(game, change.out().resolveSibling(plain(change.out()))))) {
                ModUpdates.forget(change.out().getParent(), plain(change.out()));
            }
        }
    }

    private static String relative(Path game, Path file) { return game.relativize(file).toString().replace('\\', '/'); }

    /**
     * After {@link ModUpdates#undo}: puts the instance's Minecraft and loader version back when that undid a pack update.
     * True = save the store.
     */
    public static boolean afterUndo(Installation installation) {
        Path file = installation.gameDirectory().resolve(UNDONE);
        if (!Files.isRegularFile(file)) return false;
        try {
            Map<String, Object> was = Json.parseObject(Files.readString(file, StandardCharsets.UTF_8));
            String minecraft = ModUpdates.text(was, "minecraft"), loader = ModUpdates.text(was, "loaderVersion");
            if (!minecraft.isBlank()) installation.setMinecraftVersion(minecraft);
            if (!loader.isBlank()) installation.setLoaderVersion(loader);
            Files.deleteIfExists(file);
            return true;
        } catch (IOException | RuntimeException unreadable) {
            return false;
        }
    }

    /** A short reason for a failed install or update. */
    public static String describe(Exception error) {
        if (error instanceof InterruptedException || error instanceof InterruptedIOException) return "Cancelled.";
        return ModUpdates.describe(error);
    }
}
