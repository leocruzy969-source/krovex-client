package com.krovex.launcher.ui;

import com.krovex.launcher.model.Installation;
import com.krovex.launcher.model.InstallationStore;
import com.krovex.launcher.modpack.PackFiles;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.OpenOption;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.BooleanSupplier;

/**
 * "Duplicate": a second instance with the same files and settings. The files are first copied into a helper folder on the
 * disk of the instances; only a finished copy becomes an instance, so Cancel, a full disk or a closed launcher never leave
 * a half one behind. The original is only read. No Swing in here: the pages ask, show the progress and say how it ended.
 */
public final class InstanceCopy {
    /** Where the copy is, and whether the player pressed Cancel. Called from the copying thread. */
    public interface Progress {
        void at(String what, long done, long total);
        boolean cancelled();
    }

    /** What a duplicate would copy. {@code links} and {@code worldLinks}: paths that lead to another folder and stay out. */
    public record Size(long bytes, long worldBytes, int worlds, boolean backups, List<String> links, List<String> worldLinks) {
        public long total(boolean withWorlds) { return withWorlds ? bytes + worldBytes : bytes; }
        public List<String> left(boolean withWorlds) {
            List<String> all = new ArrayList<>(links);
            if (withWorlds) all.addAll(worldLinks);
            return all;
        }
    }

    /** The new instance, and the links that were left out. */
    public record Result(Installation made, List<String> left) { }

    private record Item(String path, long size, boolean world) { }

    /** Everything a walk through the instance found. {@code problem}: the first thing that could not be read. */
    private record Found(List<Item> files, List<Item> folders, Size size, String problem) { }

    private static final int BLOCK = 1 << 20;
    /** Kept free on top of the files: every small file takes a little more room than its size, and Windows needs some too. */
    private static final long SPARE = 256L << 20;
    private static final int LONGEST_NAME = 80;

    private InstanceCopy() { }

    // ------------------------------------------------------------------ names

    /** "OneClient copy", or "OneClient copy (2)" when that name is taken. */
    public static String suggest(InstallationStore store, String original) {
        String wanted = original.strip() + " copy";
        Set<String> taken = new HashSet<>();
        for (Installation one : store.all()) taken.add(one.name().toLowerCase(Locale.ROOT));
        String name = wanted;
        for (int number = 2; taken.contains(name.toLowerCase(Locale.ROOT)); number++) name = wanted + " (" + number + ")";
        return name;
    }

    /** What the player typed as one tidy line; empty when nothing is left of it. */
    public static String cleanName(String typed) {
        String name = typed == null ? "" : typed.replaceAll("[\\p{Cntrl}\\s]+", " ").strip();
        if (name.length() > LONGEST_NAME) {
            int end = Character.isHighSurrogate(name.charAt(LONGEST_NAME - 1)) ? LONGEST_NAME - 1 : LONGEST_NAME;
            name = name.substring(0, end).strip();
        }
        return name;
    }

    // ------------------------------------------------------------------ what belongs to a copy

    /**
     * False for what a copy must not have: logs and crash files (they belong to games of the original and can hold a
     * login), the unpacked natives, lock files, half downloads, the files kept for "Undo last update", a server to join on
     * the next start, and the Spotify sign-in (each sign-in can only be renewed by one of the two, the other would lose it).
     */
    static boolean wanted(String path, boolean folder, long size) {
        String low = path.toLowerCase(Locale.ROOT);
        String name = low.substring(low.lastIndexOf('/') + 1);
        if (low.indexOf('/') < 0) {
            if (folder && (Set.of("logs", "crash-reports", "krovex-launcher-logs", ".krovex-update-undo").contains(name)
                    || name.startsWith(".krovex-natives") || name.startsWith(".krovex-pack-update-"))) return false;
            if (!folder && (name.startsWith("hs_err_pid") || name.startsWith("replay_pid") || name.endsWith(".hprof")
                    || name.equals(".krovex-pack-undone.json"))) return false;
        }
        if (name.startsWith(".krovex-download-") || name.endsWith(".krovex-check")) return false;
        if (folder) return true;
        if (low.equals("config/krovex-client/join-on-start.txt") || low.equals("config/krovex-client/spotify-session.bin")) return false;
        return !name.equals("session.lock") && !name.endsWith(".lck") && !(name.endsWith(".lock") && size == 0);
    }

    /** The worlds and the zipped backups Minecraft makes of them. */
    private static boolean ofWorlds(String path) {
        String low = path.toLowerCase(Locale.ROOT);
        return low.equals("saves") || low.startsWith("saves/") || low.equals("backups") || low.startsWith("backups/");
    }

    /**
     * True for a link (symbolic link or junction) to somewhere else. A folder or file of a cloud drive (OneDrive) carries
     * the same mark in Windows, but leads to itself.
     */
    static boolean leadsAway(Path path, BasicFileAttributes info) {
        if (info.isSymbolicLink()) return true;
        if (!info.isOther()) return false;
        try {
            return !path.toRealPath().equals(path.toAbsolutePath().getParent().toRealPath().resolve(path.getFileName()));
        } catch (IOException | RuntimeException broken) {
            return true;
        }
    }

    /** The folder of the instance itself may be a link; what is in it is still this instance. */
    private static Path root(Installation original) throws IOException {
        Path game = original.gameDirectory();
        if (game == null || !Files.isDirectory(game)) throw new IOException("The folder of this instance was not found.");
        return game.toRealPath();
    }

    private static Found walk(Path root, BooleanSupplier cancelled) throws IOException, InterruptedException {
        List<Item> files = new ArrayList<>(), folders = new ArrayList<>();
        List<String> links = new ArrayList<>(), worldLinks = new ArrayList<>();
        long[] bytes = new long[2];
        boolean[] seen = new boolean[2];                       // stopped, has world backups
        int[] worlds = {0};
        String[] problem = {null};
        Files.walkFileTree(root, new SimpleFileVisitor<>() {
            private String name(Path path) { return root.relativize(path).toString().replace('\\', '/'); }

            private boolean link(Path path, String name, BasicFileAttributes info) {
                if (!leadsAway(path, info)) return false;
                (ofWorlds(name) ? worldLinks : links).add(name);
                return true;
            }

            @Override public FileVisitResult preVisitDirectory(Path folder, BasicFileAttributes info) {
                if (cancelled.getAsBoolean()) { seen[0] = true; return FileVisitResult.TERMINATE; }
                if (folder.equals(root)) return FileVisitResult.CONTINUE;
                String name = name(folder);
                if (!wanted(name, true, 0) || link(folder, name, info)) return FileVisitResult.SKIP_SUBTREE;
                folders.add(new Item(name, 0, ofWorlds(name)));
                return FileVisitResult.CONTINUE;
            }

            @Override public FileVisitResult visitFile(Path file, BasicFileAttributes info) {
                if (cancelled.getAsBoolean()) { seen[0] = true; return FileVisitResult.TERMINATE; }
                String name = name(file);
                if (!wanted(name, false, info.size()) || link(file, name, info)) return FileVisitResult.CONTINUE;
                boolean world = ofWorlds(name);
                files.add(new Item(name, info.size(), world));
                bytes[world ? 1 : 0] += info.size();
                String low = name.toLowerCase(Locale.ROOT);
                if (low.matches("saves/[^/]+/level\\.dat")) worlds[0]++;
                if (low.startsWith("backups/")) seen[1] = true;
                return FileVisitResult.CONTINUE;
            }

            @Override public FileVisitResult visitFileFailed(Path file, IOException error) {
                String name = name(file);
                if (error instanceof NoSuchFileException || !wanted(name, true, 0) || !wanted(name, false, 1)) return FileVisitResult.CONTINUE;
                if (problem[0] == null) problem[0] = name;
                return FileVisitResult.CONTINUE;
            }

            @Override public FileVisitResult postVisitDirectory(Path folder, IOException error) {
                if (error != null && problem[0] == null) problem[0] = name(folder);
                return FileVisitResult.CONTINUE;
            }
        });
        if (seen[0]) throw new InterruptedException("Cancelled.");
        return new Found(files, folders, new Size(bytes[0], bytes[1], worlds[0], seen[1], List.copyOf(links), List.copyOf(worldLinks)), problem[0]);
    }

    /** How much there is to copy. Takes a moment on a big instance, so not on the event thread. */
    public static Size measure(Installation original, BooleanSupplier cancelled) throws IOException, InterruptedException {
        return walk(root(original), cancelled).size();
    }

    // ------------------------------------------------------------------ room and open files

    /** Free bytes on the disk of the instances; -1 when Windows does not say. */
    public static long free(InstallationStore store) {
        Path at = store.installationsRoot().toAbsolutePath();
        while (at != null && !Files.isDirectory(at)) at = at.getParent();
        long room = at == null ? Long.MAX_VALUE : room(at);
        return room == Long.MAX_VALUE ? -1 : room;
    }

    private static long room(Path folder) {
        try {
            return Files.getFileStore(folder).getUsableSpace();
        } catch (IOException | RuntimeException unknown) {
            return Long.MAX_VALUE;
        }
    }

    /** The sentence for a disk that is too full for {@code bytes} more, or null when they fit (or nobody knows). */
    public static String noRoom(long bytes, long free) {
        if (free < 0 || free >= bytes + SPARE) return null;
        return "There is not enough space on this disk. The copy needs " + human(bytes + SPARE) + ", " + human(free) + " is free.";
    }

    /**
     * True while a game (or another program) works in this instance, also one that this launcher did not start or no longer
     * knows about. Minecraft keeps its log, its mods and an open world locked or open all the time, so they cannot be opened
     * alone then. Only opens and closes files, changes nothing.
     */
    static boolean busy(Path root) throws InterruptedException {
        List<Path> probes = new ArrayList<>(List.of(root.resolve("logs").resolve("latest.log")));
        try (var mods = Files.list(root.resolve("mods"))) {
            mods.filter(file -> file.toString().toLowerCase(Locale.ROOT).endsWith(".jar")).limit(3).forEach(probes::add);
        } catch (IOException | RuntimeException none) {
            // no mods
        }
        try (var worlds = Files.list(root.resolve("saves"))) {
            worlds.map(world -> world.resolve("session.lock")).forEach(probes::add);
        } catch (IOException | RuntimeException none) {
            // no worlds
        }
        for (Path probe : probes) {
            // a virus scanner or the search index has a file open for a moment too: only what stays open counts
            for (int attempt = 0; !alone(probe); attempt++) {
                if (attempt == 6) return true;
                Thread.sleep(120L * (attempt + 1));
            }
        }
        return false;
    }

    private static boolean alone(Path file) {
        if (!Files.isRegularFile(file)) return true;
        try (FileChannel only = FileChannel.open(file, ALONE)) {
            return only.isOpen();
        } catch (NoSuchFileException | java.nio.file.AccessDeniedException notOurs) {
            return true;                                       // the copying itself says what cannot be read
        } catch (IOException shared) {
            return false;
        } catch (UnsupportedOperationException otherSystem) {
            return true;
        }
    }

    /** Read, and share with nobody: Windows refuses that while another program has the file open. */
    private static final Set<OpenOption> ALONE = alone();

    private static Set<OpenOption> alone() {
        Set<OpenOption> options = new HashSet<>(Set.of(StandardOpenOption.READ));
        try {                                                  // by name: javac warns about this class in every build otherwise
            for (Object option : Class.forName("com.sun.nio.file.ExtendedOpenOption").getEnumConstants()) {
                if (option.toString().startsWith("NOSHARE_")) options.add((OpenOption) option);
            }
        } catch (ReflectiveOperationException | LinkageError missing) {
            // then only the launcher's own list of running games counts
        }
        return options;
    }

    // ------------------------------------------------------------------ the copy

    /**
     * Makes the duplicate: same version, loader, memory, window, Java, colour and icon; never played yet. Throws an
     * IOException with a sentence for the player, or an InterruptedException after Cancel; nothing is left behind then.
     */
    public static Result run(InstallationStore store, Installation original, String name, boolean worlds, Progress progress)
            throws IOException, InterruptedException {
        progress.at("Looking at the files", 0, 0);
        Path from = root(original);
        if (busy(from)) throw new IOException("A file of this instance is open in another program, usually Minecraft. Close it, then try again.");
        Path work = null;
        try {
            Found found = walk(from, progress::cancelled);
            if (found.problem() != null) throw new IOException(cannotRead(found.problem()));
            long total = found.size().total(worlds);
            String full = noRoom(total, free(store));
            if (full != null) throw new IOException(full);
            work = PackFiles.workFolder(store);
            full = noRoom(total, room(work));                   // the same disk, unless the instances were moved with a link
            if (full != null) throw new IOException(full);
            Path game = Files.createDirectory(work.resolve("game"));
            for (Item folder : found.folders()) {
                if (worlds || !folder.world()) Files.createDirectories(PackFiles.inside(game, folder.path()));
            }
            Copier copier = new Copier(progress, total);
            for (Item file : found.files()) {
                if (worlds || !file.world()) copier.copy(from.resolve(file.path()), PackFiles.inside(game, file.path()), file.path());
            }
            stopIf(progress);
            progress.at("Putting the copy in place", total, total);
            Installation made = listed(() -> like(original, PackFiles.create(store, name, original.minecraftVersion(), original.loader())));
            try {
                try {
                    PackFiles.moveInto(game, made.gameDirectory());
                } catch (IOException held) {
                    throw new Said("The finished copy could not be moved into place. Try again.");
                }
                InstanceIcons.forget(made.gameDirectory());
                listed(() -> { store.save(); return null; });
                stopIf(progress);
            } catch (IOException | InterruptedException | RuntimeException error) {
                PackFiles.remove(store, made);
                throw error;
            }
            return new Result(made, found.size().left(worlds));
        } finally {
            if (work != null) PackFiles.delete(work);
        }
    }

    private static <T> T listed(java.util.function.Supplier<T> change) throws IOException {
        try {
            return PackFiles.onEventThread(change);
        } catch (IOException unsaved) {
            throw new Said("The list of instances could not be saved. Try again.");
        }
    }

    private static Installation like(Installation original, Installation made) {
        made.setLoaderVersion(original.loaderVersion());
        made.setLogoId(original.logoId());
        made.setMemoryMinMb(original.memoryMinMb());
        made.setMemoryMaxMb(original.memoryMaxMb());
        made.setWindowWidth(original.windowWidth());
        made.setWindowHeight(original.windowHeight());
        made.setFullscreen(original.fullscreen());
        made.setJavaRuntimePath(original.javaRuntimePath());
        made.setKrovexClientInstalled(original.krovexClientInstalled());
        made.setPlaytimeSeconds(0);
        made.setLastPlayedEpochMs(0);
        return made;
    }

    private static void stopIf(Progress progress) throws InterruptedException {
        if (progress.cancelled()) throw new InterruptedException("Cancelled.");
    }

    private static String cannotRead(String path) {
        return path + " could not be read. Close the program that has it open, then try again.";
    }

    /** Copies one file after the other and counts the bytes. */
    private static final class Copier {
        private final ByteBuffer block = ByteBuffer.allocateDirect(BLOCK);
        private final Progress progress;
        private final long total;
        private long done;

        Copier(Progress progress, long total) { this.progress = progress; this.total = total; }

        void copy(Path from, Path to, String name) throws IOException, InterruptedException {
            long before = done;
            for (int attempt = 0; ; attempt++) {
                done = before;
                stopIf(progress);
                boolean last = attempt == 5;
                try {
                    BasicFileAttributes start = Files.readAttributes(from, BasicFileAttributes.class);
                    long copied = bytes(from, to);
                    BasicFileAttributes end = Files.readAttributes(from, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
                    if (copied == end.size() && start.lastModifiedTime().equals(end.lastModifiedTime())) {
                        FileTime time = end.lastModifiedTime();
                        try {
                            Files.setLastModifiedTime(to, time);
                        } catch (IOException unimportant) {
                            // the copy just shows today's date
                        }
                        return;
                    }
                    if (last) throw new Said(name + " changes all the time. Close the program that uses it, then try again.");
                } catch (Said said) {
                    throw said;
                } catch (NoSuchFileException gone) {
                    throw new Said(name + " was moved or deleted during the copy. Try again.");
                } catch (Unwritten disk) {
                    if (last || InstanceCopy.room(to.getParent()) < BLOCK) throw new Said(InstanceCopy.room(to.getParent()) < BLOCK ? "The disk is full." : "The copy of " + name + " could not be written.");
                } catch (IOException held) {                    // a virus scanner may have it for a moment
                    if (last) throw new Said(cannotRead(name));
                }
                Thread.sleep(80L * (attempt + 1));
            }
        }

        private long bytes(Path from, Path to) throws IOException, InterruptedException {
            long copied = 0;
            try (FileChannel in = FileChannel.open(from, StandardOpenOption.READ); FileChannel out = create(to)) {
                while (true) {
                    stopIf(progress);
                    block.clear();
                    int read = in.read(block);
                    if (read < 0) break;
                    block.flip();
                    try {
                        while (block.hasRemaining()) out.write(block);
                    } catch (IOException disk) {
                        throw new Unwritten(disk);
                    }
                    copied += read;
                    done += read;
                    long shown = Math.min(done, total);
                    progress.at(human(shown) + " of " + human(total), shown, total);
                }
            }
            return copied;
        }

        private static FileChannel create(Path file) throws Unwritten {
            try {
                return FileChannel.open(file, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE);
            } catch (IOException disk) {
                throw new Unwritten(disk);
            }
        }

    }

    /** An error that already is a sentence for the player: no second try. */
    private static final class Said extends IOException {
        Said(String text) { super(text); }
    }

    /** The copy could not be written (the original is fine). */
    private static final class Unwritten extends IOException {
        Unwritten(IOException cause) { super(cause); }
    }

    // ------------------------------------------------------------------ words

    public static String human(long bytes) {
        if (bytes < 1024) return Math.max(0, bytes) + " B";
        if (bytes < 1024 * 1024) return bytes / 1024 + " KB";
        if (bytes < 1024L * 1024 * 1024) return bytes / (1024 * 1024) + " MB";
        double gb = bytes / (1024.0 * 1024 * 1024);
        return String.format(Locale.ENGLISH, gb < 100 ? "%.2f GB" : "%.0f GB", gb);
    }

    /** "saves/Test and mods are links to other folders and are not copied."; empty without links. */
    public static String leftOut(List<String> links) {
        if (links.isEmpty()) return "";
        if (links.size() == 1) return links.getFirst() + " is a link to another folder and is not copied.";
        int shown = Math.min(3, links.size());
        String names = links.size() > shown ? String.join(", ", links.subList(0, shown)) + " and " + (links.size() - shown) + " more"
                : String.join(", ", links.subList(0, shown - 1)) + " and " + links.get(shown - 1);
        return names + " are links to other folders and are not copied.";
    }
}
