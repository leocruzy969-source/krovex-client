package com.krovex.theme.json;

import java.io.IOException;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.DirectoryIteratorException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Reads and writes the small settings files ({@link com.krovex.theme.ThemeStore} and the mod's ConfigFiles both use it).
 * A write goes to a temp file first and then takes the place of the old file in one step, so a crash half way leaves
 * the old file. On Windows that last step fails while another program (virus scanner, backup, OneDrive) has the file
 * open: the text is then kept and tried again in the background, so the caller neither waits nor gets an error.
 */
public final class SafeFiles {
    private SafeFiles() {}

    private static final int RETRY_MS = 150, RETRIES = 130;       // about 20 seconds
    private static final int EXIT_WAIT_MS = 900, EXIT_RETRY_MS = 50;
    private static final int READ_WAIT_MS = 50, READ_TRIES = 8;
    private static final long OLD_TEMP_MS = 10 * 60_000L;
    /** The process id keeps two games that share a folder from writing the same temp file. */
    private static final String TEMP_END = "." + ProcessHandle.current().pid() + ".tmp";

    /** Where problems are reported; the mod points this at its own log. */
    public static volatile Consumer<String> log = System.err::println;

    private static final class Waiting {
        final String text;
        int tries;
        Waiting(String text) { this.text = text; }
    }

    private static final Object LOCK = new Object();
    private static final Map<Path, Waiting> WAITING = new LinkedHashMap<>();   // newest text of each file that could not be replaced yet
    private static final Set<Path> CLEANED = new HashSet<>();
    private static boolean retrying, exitHook;

    /** One spelling per file, for use as a map key. */
    public static Path key(Path file) { return file.toAbsolutePath().normalize(); }

    /**
     * The file's text (the newest one when a save of it is still waiting). {@code patient}: when another program has the
     * file locked, wait for it, at most 0.4 s; for start-up only, never every frame.
     */
    public static String read(Path file, boolean patient) throws IOException {
        Path key = key(file);
        for (int left = patient ? READ_TRIES : 0; ; left--) {
            synchronized (LOCK) {
                Waiting w = WAITING.get(key);
                if (w != null) return w.text;
            }
            try {
                String text = Files.readString(key, StandardCharsets.UTF_8);
                return text.startsWith("\uFEFF") ? text.substring(1) : text;    // Notepad can put a byte order mark in front
            } catch (CharacterCodingException | NoSuchFileException e) {
                throw e;                                                         // waiting does not change these
            } catch (IOException e) {
                if (left <= 0) throw e;
            }
            try {
                Thread.sleep(READ_WAIT_MS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                left = 0;
            }
        }
    }

    /** Saves {@code text}; when that is not possible right now it is tried again in the background. Never throws. */
    public static void write(Path file, String text) {
        Path key = key(file);
        synchronized (LOCK) {
            if (!WAITING.containsKey(key)) {
                try {
                    replace(key, text);
                    return;
                } catch (IOException | RuntimeException e) {
                    // locked right now: the retry below takes over
                }
            }
            WAITING.put(key, new Waiting(text));
            if (!exitHook) {
                exitHook = true;
                try {
                    Runtime.getRuntime().addShutdownHook(new Thread(SafeFiles::lastTry, "Krovex settings save (exit)"));
                } catch (IllegalStateException e) {
                    // already shutting down
                }
            }
            if (retrying) return;
            retrying = true;
        }
        Thread t = new Thread(SafeFiles::retry, "Krovex settings save");
        t.setDaemon(true);
        t.start();
    }

    /** Drops a save of {@code file} that is still waiting (the file is about to be deleted). */
    public static void forget(Path file) {
        synchronized (LOCK) { WAITING.remove(key(file)); }
    }

    private static void retry() {
        while (true) {
            try { Thread.sleep(RETRY_MS); } catch (InterruptedException ignored) { }
            synchronized (LOCK) {
                tryWaiting();
                if (WAITING.isEmpty()) {
                    retrying = false;
                    return;
                }
            }
        }
    }

    /** The game is closing: keep trying for a moment, so the last change is not lost to a lock that is about to go. */
    private static void lastTry() {
        long end = System.nanoTime() + EXIT_WAIT_MS * 1_000_000L;
        while (true) {
            synchronized (LOCK) {
                tryWaiting();
                if (WAITING.isEmpty()) return;
            }
            if (System.nanoTime() - end >= 0) return;
            try { Thread.sleep(EXIT_RETRY_MS); } catch (InterruptedException e) { return; }
        }
    }

    /** One try for every file that is waiting; call with LOCK held. */
    private static void tryWaiting() {
        for (Iterator<Map.Entry<Path, Waiting>> it = WAITING.entrySet().iterator(); it.hasNext(); ) {
            var e = it.next();
            try {
                replace(e.getKey(), e.getValue().text);
                it.remove();
            } catch (IOException | RuntimeException problem) {
                if (++e.getValue().tries < RETRIES) continue;
                log.accept("Krovex: " + e.getKey().getFileName() + " could not be saved (" + problem + "); the old file is unchanged");
                it.remove();
            }
        }
    }

    private static void replace(Path file, String text) throws IOException {
        Path dir = file.getParent();
        Files.createDirectories(dir);
        if (CLEANED.add(file)) removeOldTemps(dir, file);
        Path tmp = dir.resolve(file.getFileName() + TEMP_END);
        try {
            Files.writeString(tmp, text, StandardCharsets.UTF_8);
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException e) {
            // this one deletes the old file first, so if it fails the temp file may be the only copy: keep it
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException | RuntimeException e) {
            try { Files.deleteIfExists(tmp); } catch (IOException ignored) { }
            throw e;
        }
    }

    /** Temp files left behind by a game that was killed during a save. */
    private static void removeOldTemps(Path dir, Path file) {
        if (!Files.exists(file)) return;
        String start = file.getFileName() + ".";
        long before = System.currentTimeMillis() - OLD_TEMP_MS;           // a newer one may belong to another running game
        try (DirectoryStream<Path> temps = Files.newDirectoryStream(dir, p -> {
            String n = p.getFileName().toString();
            return n.startsWith(start) && n.endsWith(".tmp");
        })) {
            for (Path p : temps) if (Files.getLastModifiedTime(p).toMillis() < before) Files.deleteIfExists(p);
        } catch (IOException | DirectoryIteratorException ignored) {
            // only tidying up; the next start tries again
        }
    }
}
