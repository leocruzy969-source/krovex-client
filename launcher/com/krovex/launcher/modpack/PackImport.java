package com.krovex.launcher.modpack;

import com.krovex.launcher.model.Installation;
import com.krovex.launcher.model.InstallationStore;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * One modpack file on its way to becoming an instance. Everything is put together in a helper folder; the instance is only
 * made by {@link #finish}, so whatever happens before that leaves nothing behind.
 *
 * <pre>
 * PackImport job = service.open(archive, preview, store);
 * List&lt;Item&gt; missing = job.run(watch);      // unpacks and downloads; again = tries only the missing files
 * Installation made = job.finish(watch);       // with or without the missing ones
 * job.discard();                               // instead of finish, or after an exception
 * </pre>
 * run, finish and discard block and belong off the event thread; {@link #cancel} can be called from anywhere at any time.
 */
public final class PackImport {
    /** What a pack format does: name the pack and its versions, unpack its files, list what is to be downloaded. */
    interface Format { void unpack(ZipFile zip, PackImport into) throws IOException, InterruptedException; }

    private final Path archive;
    private final InstallationStore store;
    private final Format format;
    private final Map<String, PackDownloads.Item> files = new LinkedHashMap<>();
    private volatile boolean cancelled;
    private boolean kept;                        // guarded by "this", like the change of cancelled
    private boolean unpacked, ended;
    private Path work, game;
    private long room;

    String name = "Imported Modpack", minecraft = "unknown", loaderVersion;
    Installation.Loader loader = Installation.Loader.VANILLA;

    PackImport(Path archive, InstallationStore store, Format format) {
        this.archive = archive;
        this.store = store;
        this.format = format;
    }

    // ------------------------------------------------------------------ for the formats

    /** Unpacks {@code prefix...} of the archive into {@code folder} of the game folder ("" = itself). A path that leaves it is skipped. */
    void unpack(ZipFile zip, String prefix, String folder) throws IOException, InterruptedException {
        var entries = zip.entries();
        while (entries.hasMoreElements()) {
            ZipEntry entry = entries.nextElement();
            String at = entry.getName().replace('\\', '/');
            if (!entry.isDirectory() && at.startsWith(prefix)) unpack(zip, entry, folder + at.substring(prefix.length()).replaceFirst("^/+", ""));
        }
    }

    void unpack(ZipFile zip, ZipEntry entry, String to) throws IOException, InterruptedException {
        stopIf();
        String path = PackFiles.clean(to, false);
        if (path == null) {
            // the launcher's own notes are left out without a word, everything else is told
            if (!PackFiles.own(to)) files.putIfAbsent(PackFiles.low(to), PackDownloads.Item.refused(to, PackDownloads.Reason.NAME));
            return;
        }
        Path target = PackFiles.inside(game, path);
        Files.createDirectories(target.getParent());
        byte[] buffer = new byte[1 << 16];
        try (InputStream in = zip.getInputStream(entry); OutputStream out = Files.newOutputStream(target)) {
            for (int read = in.read(buffer); read >= 0; read = in.read(buffer)) {
                stopIf();
                room -= read;
                if (room < 0) throw new IOException("There is not enough free space on the disk to unpack this modpack.");
                out.write(buffer, 0, read);
            }
        } catch (java.util.zip.ZipException damaged) {
            throw new IOException("The modpack file is damaged (" + path + "). Download it again.", damaged);
        }
    }

    /** A file the pack wants downloaded. One that the pack also brings itself is not downloaded: the pack's own copy counts. */
    void add(String rawPath, List<String> urls, Object sha1, Object sha512, long size) throws IOException {
        String path = PackFiles.clean(rawPath, false);
        if (path == null) {
            String shown = rawPath == null || rawPath.isBlank() ? "(no name)" : rawPath;
            files.putIfAbsent(PackFiles.low(shown), PackDownloads.Item.refused(shown, PackDownloads.Reason.NAME));
            return;
        }
        String lower = PackFiles.low(path);
        // the launcher puts its own, newest copy in at every start
        if (lower.startsWith("mods/krovex-client") && lower.endsWith(".jar")) return;
        if (Files.exists(PackFiles.inside(game, path))) return;
        files.putIfAbsent(lower, new PackDownloads.Item(path, urls, sha1, sha512, size, true));
    }

    private void stopIf() throws InterruptedException {
        if (cancelled || Thread.interrupted()) throw new InterruptedException("Cancelled.");
    }

    // ------------------------------------------------------------------ for the page

    /** How many files the pack names for download. */
    public int count() { return files.size(); }

    /** The files that are not there (yet), in the order of the pack. */
    public List<PackDownloads.Item> missing() {
        return files.values().stream().filter(PackDownloads.Item::missing).toList();
    }

    /**
     * The first time: unpacks the pack and downloads its files. After that: tries the missing ones again. Returns what is
     * missing now. InterruptedException = cancelled. After any exception call {@link #discard}.
     */
    public List<PackDownloads.Item> run(PackDownloads.Watch watch) throws IOException, InterruptedException {
        if (ended) throw new IOException("This import has ended already.");
        stopIf();
        if (!unpacked) {
            work = PackFiles.workFolder(store);
            game = Files.createDirectories(work.resolve("game"));
            room = Files.getFileStore(work).getUsableSpace() - (200L << 20);
            try (ZipFile zip = new ZipFile(archive.toFile())) {
                format.unpack(zip, this);
            } catch (ClassCastException | IllegalArgumentException | IllegalStateException | NullPointerException broken) {
                throw new IOException("This modpack is broken: its file list could not be read.", broken);
            }
            unpacked = true;
        }
        PackDownloads.get(new ArrayList<>(files.values()), work.resolve("downloads"), new PackDownloads.Watch() {
            @Override public void at(int number, int count, String name, long bytes, long total) {
                if (watch != null) watch.at(number, count, name, bytes, total);
            }
            @Override public boolean cancelled() { return cancelled || watch != null && watch.cancelled(); }
        });
        for (PackDownloads.Item item : files.values()) {
            if (item.missing() || !item.source().startsWith(work.resolve("downloads"))) continue;
            stopIf();
            Path target = PackFiles.inside(game, item.path);
            try {
                Files.createDirectories(target.getParent());
                PackFiles.move(item.source(), target);
                item.moved(target);
            } catch (IOException taken) {                                      // a virus scanner took it away, most likely
                item.lost();
            }
        }
        return missing();
    }

    /**
     * Makes the instance from everything that is there and notes down in it what is not. InterruptedException = cancelled
     * meanwhile. After an exception nothing of the instance is left.
     */
    public Installation finish() throws IOException, InterruptedException {
        if (ended || !unpacked) throw new IOException("This import cannot be finished.");
        PackDownloads.saveList(game, name, missing());
        stopIf();
        Installation made = PackFiles.onEventThread(() -> {
            Installation created = PackFiles.create(store, name, minecraft, loader);
            if (loaderVersion != null) created.setLoaderVersion(loaderVersion);
            return created;
        });
        try {
            PackFiles.moveInto(game, made.gameDirectory());
            PackFiles.onEventThread(() -> { store.save(); return null; });
            stopIf();
        } catch (IOException | InterruptedException | RuntimeException error) {
            PackFiles.remove(store, made);
            throw error;
        }
        discard();
        return made;
    }

    /** Stops whatever runs; the thread that runs it gets an InterruptedException. False = too late, the instance is there to stay. */
    public synchronized boolean cancel() {
        if (kept) return false;
        cancelled = true;
        return true;
    }

    public boolean cancelled() { return cancelled; }

    /**
     * After {@link #finish} and everything the page still did to the new instance: from here on a cancel comes too late.
     * False = it was cancelled just before; the instance is gone again then.
     */
    public boolean keep(Installation made) {
        synchronized (this) {
            if (!cancelled) return kept = true;
        }
        PackFiles.remove(store, made);
        return false;
    }

    /** Deletes the helper folder. Not while {@link #run} or {@link #finish} runs in another thread: cancel and let that end first. */
    public void discard() {
        ended = true;
        if (work != null) PackFiles.delete(work);
    }
}
