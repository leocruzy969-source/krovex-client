package com.krovex.client.config;

import com.krovex.theme.json.SafeFiles;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.charset.CharacterCodingException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Safe reading and writing for the small JSON config files. A file that cannot be parsed (half written, hand edited)
 * must never stop the game from starting: the store falls back to its defaults and the bad file is kept next to it as
 * {@code <name>.broken}, so the next save does not silently lose it. A file that cannot be read at all (locked by
 * another program) is most likely fine: it is left alone until the next start. Saves go through a temp file and a move,
 * so a crash mid-save leaves the old file, not half a file (see {@link SafeFiles}).
 */
public final class ConfigFiles {
    private ConfigFiles() {}

    private static final Logger LOG = LoggerFactory.getLogger("krovex-client");
    /** Good files this run never got to see: saving would replace them with defaults. */
    private static final Set<Path> LEFT_ALONE = ConcurrentHashMap.newKeySet();

    static { SafeFiles.log = LOG::warn; }

    /** The file's text. Waits up to 0.4 s for a locked file, so for loading at start-up, not for every frame. */
    public static String readText(Path file) throws IOException {
        String text = SafeFiles.read(file, true);
        LEFT_ALONE.remove(SafeFiles.key(file));
        return text;
    }

    /**
     * Call when a store falls back to its defaults because of {@code problem}. Damaged contents: logs it and keeps a copy
     * of the file as {@code <name>.broken}. Not readable (an IOException other than bad text): the file is not touched,
     * and saves to it are skipped for the rest of this run.
     */
    public static void keepBroken(Path file, Exception problem) {
        if (problem instanceof NoSuchFileException) return;      // no file after all: a normal first start
        if (problem instanceof IOException && !(problem instanceof CharacterCodingException)) {
            leaveAlone(file, problem);
            return;
        }
        Path copy = file.resolveSibling(file.getFileName() + ".broken");
        try {
            if (Files.size(file) == 0) {                         // nothing in it, and an older .broken may hold something
                LOG.warn("Krovex: {} is empty; using defaults", file.getFileName());
                return;
            }
            keepOlder(file, copy);
            Files.copy(file, copy, StandardCopyOption.REPLACE_EXISTING);
            LOG.warn("Krovex: {} could not be read ({}); using defaults. The old file is kept as {}", file.getFileName(), problem.toString(), copy.getFileName());
        } catch (IOException e) {
            leaveAlone(file, e);                                 // no copy could be made, so the file itself has to stay
        }
    }

    /** A different file that broke earlier moves to {@code <name>.broken.old} instead of being overwritten. */
    private static void keepOlder(Path file, Path copy) {
        try {
            if (Files.exists(copy) && Files.mismatch(file, copy) != -1) {
                Files.move(copy, copy.resolveSibling(copy.getFileName() + ".old"), StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException ignored) {
            // the newest one matters most
        }
    }

    private static void leaveAlone(Path file, Exception problem) {
        LEFT_ALONE.add(SafeFiles.key(file));
        LOG.warn("Krovex: {} could not be opened ({}). It is left as it is: this run uses defaults and does not save changes to it", file.getFileName(), problem.toString());
    }

    /**
     * Writes {@code text} to {@code file} through a temp file in the same folder. A locked file is tried again in the
     * background, so this neither waits nor fails for it.
     */
    public static void writeAtomic(Path file, String text) throws IOException {
        save(file, text);
    }

    /** True when this run never got to read {@code file}, so it is not saved either. */
    public static boolean leftAlone(Path file) { return LEFT_ALONE.contains(SafeFiles.key(file)); }

    /** The same as {@link #writeAtomic}, without the checked exception. */
    public static void save(Path file, String text) {
        if (!LEFT_ALONE.contains(SafeFiles.key(file))) SafeFiles.write(file, text);
    }
}
