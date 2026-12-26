package com.krovex.launcher.modpack;

import com.krovex.launcher.model.Installation;
import com.krovex.launcher.model.InstallationStore;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.function.Supplier;
import java.util.regex.Pattern;

/**
 * File work shared by everything that makes an instance from a modpack: which paths a pack may use, the helper folder a
 * pack is put together in, moving it into the new instance and taking all of it away again.
 */
public final class PackFiles {
    /** Names Windows keeps for devices. */
    private static final Pattern DEVICE = Pattern.compile("(con|prn|aux|nul|(com|lpt)\\d)(\\..*)?");

    private PackFiles() { }

    static String low(String text) { return text.toLowerCase(Locale.ROOT); }

    // ------------------------------------------------------------------ paths

    /**
     * The path with forward slashes, or null when it could leave the instance, when Windows cannot use it, or when it names
     * something the launcher keeps there itself. {@code strict} also refuses the launcher's helper folders inside mods and
     * resourcepacks (a pack exported from Krovex brings those along, a pack from Modrinth has no business there).
     */
    public static String clean(String raw, boolean strict) {
        if (raw == null) return null;
        String path = plain(raw);
        if (path.isBlank() || path.startsWith("/") || path.length() > 400) return null;
        for (int i = 0; i < path.length(); i++) if (path.charAt(i) < 32 || "<>:\"|?*".indexOf(path.charAt(i)) >= 0) return null;
        boolean first = true;
        for (String step : path.split("/", -1)) {
            if (step.isBlank() || step.endsWith(".") || step.endsWith(" ")) return null;       // also "." and ".."
            if (low(step).startsWith(".krovex") && (strict || first) || DEVICE.matcher(low(step)).matches()) return null;
            first = false;
        }
        String lower = low(path);
        if (lower.startsWith("krovex-icon.") || lower.equals("config/krovex-client/join-on-start.txt")) return null;
        return path;
    }

    /** Forward slashes, without the empty and "." steps some zip tools write. A path from the root of a disk keeps its first slash. */
    private static String plain(String raw) {
        String path = raw.replace('\\', '/');
        while (path.startsWith("./")) path = path.substring(2);
        return path.replaceAll("/(\\./)+", "/").replaceAll("(?<=[^/])/{2,}", "/");
    }

    /** Something the launcher keeps in an instance itself. */
    static boolean own(String raw) {
        String lower = low(plain(raw));
        return lower.startsWith(".krovex") || lower.startsWith("krovex-icon.") || lower.equals("config/krovex-client/join-on-start.txt");
    }

    /** {@code root/path}; an IOException when that would not lie inside {@code root}. */
    public static Path inside(Path root, String path) throws IOException {
        try {
            Path base = root.toAbsolutePath().normalize(), result = base.resolve(path).normalize();
            if (result.startsWith(base) && !result.equals(base)) return result;
        } catch (InvalidPathException ignored) {
            // told below
        }
        throw new IOException("The modpack has a file with a name Windows cannot use: " + path);
    }

    // ------------------------------------------------------------------ the helper folder

    /** A new, empty folder to put a pack together in; on the disk of the instances, so moving it there takes no time. */
    public static Path workFolder(InstallationStore store) throws IOException {
        Path helpers = store.installationsRoot().toAbsolutePath().normalize().resolveSibling("cache").resolve("modpack-installs");
        Files.createDirectories(helpers);
        sweep(helpers, "pack-");
        return Files.createTempDirectory(helpers, "pack-");
    }

    /** Helper folders of a launcher that was closed in the middle of something. */
    public static void sweep(Path helpers, String prefix) {
        try (var old = Files.list(helpers)) {
            for (Path folder : (Iterable<Path>) old::iterator) {
                if (!folder.getFileName().toString().startsWith(prefix)) continue;
                if (Files.getLastModifiedTime(folder).toMillis() < System.currentTimeMillis() - 86_400_000L) delete(folder);
            }
        } catch (IOException | RuntimeException ignored) {
            // next time
        }
    }

    /** A virus scanner may hold a fresh file for a moment, so a move is tried a few times. */
    public static void move(Path from, Path to) throws IOException {
        for (int attempt = 0; ; attempt++) {
            try {
                Files.move(from, to);
                return;
            } catch (FileAlreadyExistsException | NoSuchFileException | AtomicMoveNotSupportedException sure) {
                throw sure;
            } catch (IOException busy) {
                if (attempt == 8) throw busy;
                pause(60L * (attempt + 1), busy);
            }
        }
    }

    private static void pause(long millis, IOException instead) throws IOException {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException later) {
            Thread.currentThread().interrupt();
            throw instead;
        }
    }

    /** Moves everything in {@code from} into {@code to}, whole folders at once where that is possible. */
    public static void moveInto(Path from, Path to) throws IOException {
        Files.createDirectories(to);
        List<Path> children;
        try (var list = Files.list(from)) {
            children = list.toList();
        }
        for (Path child : children) {
            Path target = to.resolve(child.getFileName().toString());
            if (Files.isDirectory(child)) {
                if (!Files.exists(target)) {
                    try {
                        Files.move(child, target);
                        continue;
                    } catch (IOException oneFileBusy) {
                        // file by file then
                    }
                }
                moveInto(child, target);
            } else {
                Files.deleteIfExists(target);
                move(child, target);
            }
        }
    }

    /**
     * Deletes a folder with everything in it. A file that is held for a moment (virus scanner, search index) is tried again
     * for up to two seconds, also when this thread was interrupted. True when nothing is left.
     */
    public static boolean delete(Path root) {
        boolean interrupted = false;
        try {
            for (int attempt = 0; attempt < 12; attempt++) {
                if (!Files.exists(root, LinkOption.NOFOLLOW_LINKS)) return true;
                try {
                    Files.walkFileTree(root, new SimpleFileVisitor<>() {
                        @Override public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) {
                            return remove(file);
                        }
                        @Override public FileVisitResult visitFileFailed(Path file, IOException error) {
                            return remove(file);
                        }
                        @Override public FileVisitResult postVisitDirectory(Path folder, IOException error) {
                            return remove(folder);
                        }
                        private FileVisitResult remove(Path path) {
                            try {
                                Files.deleteIfExists(path);
                            } catch (IOException held) {
                                path.toFile().setWritable(true);
                            }
                            return FileVisitResult.CONTINUE;
                        }
                    });
                } catch (IOException | RuntimeException again) {
                    // the next round
                }
                if (!Files.exists(root, LinkOption.NOFOLLOW_LINKS)) return true;
                try {
                    Thread.sleep(30L * (attempt + 1));
                } catch (InterruptedException later) {
                    interrupted = true;
                }
            }
            return !Files.exists(root, LinkOption.NOFOLLOW_LINKS);
        } finally {
            if (interrupted) Thread.currentThread().interrupt();
        }
    }

    // ------------------------------------------------------------------ the list of instances

    /** The store is used by the pages, so it is only changed on their thread. */
    public static <T> T onEventThread(Supplier<T> work) throws IOException {
        try {
            if (java.awt.EventQueue.isDispatchThread() || java.awt.GraphicsEnvironment.isHeadless()) return work.get();
            CompletableFuture<T> answer = new CompletableFuture<>();
            java.awt.EventQueue.invokeLater(() -> {
                try {
                    answer.complete(work.get());
                } catch (Throwable error) {
                    answer.completeExceptionally(error);
                }
            });
            return answer.join();
        } catch (UncheckedIOException disk) {
            throw disk.getCause();
        } catch (CompletionException error) {
            if (error.getCause() instanceof UncheckedIOException disk) throw disk.getCause();
            throw new IOException("The instance could not be saved: " + error.getCause().getMessage(), error.getCause());
        }
    }

    /** {@code store.create}, but when the list cannot be written no empty instance stays behind. On the store's thread. */
    public static Installation create(InstallationStore store, String name, String minecraft, Installation.Loader loader) {
        List<String> before = store.all().stream().map(Installation::id).toList();
        try {
            return store.create(name, minecraft, loader);
        } catch (RuntimeException unsaved) {
            for (Installation left : store.all()) {
                if (before.contains(left.id())) continue;
                delete(left.gameDirectory());
                try {
                    store.remove(left);
                } catch (RuntimeException still) {
                    // it is off the list on screen
                }
            }
            throw unsaved;
        }
    }

    /** Takes a new instance that is not finished away again: its files and its entry in the list. */
    public static void remove(InstallationStore store, Installation made) {
        delete(made.gameDirectory());
        try {
            onEventThread(() -> { store.remove(made); return null; });
        } catch (IOException | RuntimeException unsaved) {
            // it is gone from the list on screen; the file with the list could not be written
        }
    }
}
