package com.krovex.launcher.launch;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * Takes the player's Minecraft login out of crash files, so they are safe to send to someone who helps.
 *
 * Minecraft gets its login on the command line ({@code --accessToken}), and when Java itself crashes it writes that whole
 * command line into {@code hs_err_pid<N>.log} in the game folder (twice). Only the secret values are replaced; every
 * other line, and the file's date, stay as they are.
 *
 * The mod has the same class (config/CrashLogCleaner) for games started without this launcher: change both together.
 */
public final class CrashLogCleaner {
    private CrashLogCleaner() {}

    static final String REMOVED = "LOGIN-REMOVED-BY-KROVEX";
    private static final long MAX_BYTES = 48L << 20;

    /** Command line options whose value is secret: --accessToken X, --accessToken=X, --session X, --proxyPass X. */
    private static final Pattern OPTION = Pattern.compile("(?i)(--(?:accessToken|session|refreshToken|proxyPass|password)[ =]+)(?!--)(\"[^\"\\r\\n]*\"|[^\\s\"]+)");
    /** Java properties whose name says they are secret: -Dhttp.proxyPassword=X, -Dsome.token=X. */
    private static final Pattern PROPERTY = Pattern.compile("(?i)(-D[\\w.\\-]{0,80}(?:token|password|passwd|secret)[\\w.\\-]{0,40}=)(\"[^\"\\r\\n]*\"|[^\\s\"]+)");
    /** Minecraft's own debug line "(Session ID is token:LOGIN:UUID)". */
    private static final Pattern SESSION = Pattern.compile("(?i)(session id is )([^\\s)]+)");
    /** A login token anywhere else: three or more parts with dots, the first one starting with eyJ. */
    private static final Pattern TOKEN = Pattern.compile("()(eyJ[\\w\\-]{10,4000}+(?:\\.[\\w\\-]*+){2,4})");
    private static final Pattern BEARER = Pattern.compile("(?i)(bearer )([\\w.~+/=\\-]{20,})");

    /** Files already looked at (path -> date and size), so opening a folder twice does not read them twice. */
    private static final Map<Path, String> CLEAN = new HashMap<>();

    /** The text without logins; the same object when there was nothing to take out. */
    public static String strip(String text) {
        Set<String> secrets = new LinkedHashSet<>();
        String out = text;
        for (Pattern p : new Pattern[] {OPTION, PROPERTY, SESSION, TOKEN, BEARER}) out = replace(p, out, secrets);
        // the same value anywhere else in the file (only long ones: a short password could be part of a normal word)
        for (String s : secrets) if (s.length() >= 16) out = out.replace(s, REMOVED);
        return out;
    }

    private static String replace(Pattern pattern, String text, Set<String> secrets) {
        Matcher m = pattern.matcher(text);
        StringBuilder sb = null;
        while (m.find()) {
            String value = m.group(2);
            if (value.equals(REMOVED) || value.equals("0") || value.equals("null") || value.equals("token:0:0")) continue;   // done, or offline play
            if (sb == null) sb = new StringBuilder(text.length());
            secrets.add(value.replace("\"", ""));
            m.appendReplacement(sb, Matcher.quoteReplacement(m.group(1) + REMOVED));
        }
        return sb == null ? text : m.appendTail(sb).toString();
    }

    /**
     * Cleans one log or crash file (.gz too). True = it holds no login now. False = it could not be read or replaced
     * (for example still in use), so it must not be offered for sending.
     */
    public static synchronized boolean clean(Path file) {
        Path temp = null;
        try {
            FileTime date = Files.getLastModifiedTime(file);
            String state = date.toMillis() + "|" + Files.size(file);
            Path key = file.toAbsolutePath().normalize();
            if (state.equals(CLEAN.get(key))) return true;
            boolean zipped = file.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".gz");
            byte[] bytes;
            try (InputStream raw = Files.newInputStream(file); InputStream in = zipped ? new GZIPInputStream(raw) : raw) {
                bytes = in.readNBytes((int) MAX_BYTES + 1);
            }
            if (bytes.length > MAX_BYTES) return false;
            String text = new String(bytes, StandardCharsets.ISO_8859_1);      // one char per byte: nothing else can change
            String safe = strip(text);
            if (safe != text) {
                temp = Files.createTempFile(file.toAbsolutePath().getParent(), ".krovex-clean", ".tmp");
                try (OutputStream raw = Files.newOutputStream(temp); OutputStream out = zipped ? new GZIPOutputStream(raw) : raw) {
                    out.write(safe.getBytes(StandardCharsets.ISO_8859_1));
                }
                Files.setLastModifiedTime(temp, date);                         // "newest crash" checks go by the date
                swap(temp, file);
                temp = null;
                state = date.toMillis() + "|" + Files.size(file);
            }
            CLEAN.put(key, state);
            return true;
        } catch (IOException | RuntimeException error) {
            return false;
        } finally {
            if (temp != null) try { Files.deleteIfExists(temp); } catch (IOException ignored) { }
        }
    }

    /**
     * Puts the cleaned copy in the file's place in one step, so a crash file is never lost half way. A virus scanner can
     * hold a new file open for a moment: tried again for up to a second.
     */
    private static void swap(Path temp, Path file) throws IOException {
        for (int attempt = 1; ; attempt++) {
            try {
                Files.move(temp, file, StandardCopyOption.ATOMIC_MOVE);
                return;
            } catch (IOException error) {
                if (attempt == 10) throw error;
                try { Thread.sleep(100); }
                catch (InterruptedException stop) { Thread.currentThread().interrupt(); throw error; }
            }
        }
    }

    /** Cleans every hard-crash file of one game folder. False = at least one could not be cleaned. */
    public static boolean cleanFolder(Path gameDir) {
        return cleanMatching(gameDir, "{hs_err_pid,replay_pid,.krovex-clean}*");
    }

    /**
     * The hard-crash files and also the normal logs of a game folder (or of its logs folder itself): old Minecraft
     * versions, like 1.8.9, write the login into latest.log at every start.
     */
    public static boolean cleanAll(Path folder) {
        boolean ok = cleanFolder(folder);
        String logs = "*.{log,log.gz,txt,tmp}";
        for (String name : new String[] {"logs", "crash-reports", "krovex-launcher-logs"}) {
            ok &= cleanMatching(folder.resolve(name), logs);
            if (folder.getFileName() != null && folder.getFileName().toString().equals(name)) ok &= cleanMatching(folder, logs);
        }
        return ok;
    }

    private static boolean cleanMatching(Path dir, String glob) {
        if (!Files.isDirectory(dir)) return true;
        List<Path> found = new ArrayList<>();
        try (DirectoryStream<Path> files = Files.newDirectoryStream(dir, glob)) {
            for (Path f : files) if (Files.isRegularFile(f)) found.add(f);
        } catch (IOException | RuntimeException error) { return false; }
        boolean ok = true;
        for (Path f : found) {
            String name = f.getFileName().toString();
            if (name.startsWith(".krovex-clean")) dropOldCopy(f);
            else if (!name.endsWith(".tmp")) ok &= clean(f);
        }
        return ok;
    }

    /**
     * A cleaned copy left behind when the launcher or game was ended in the middle of a swap. The launcher and a game can
     * clean the same folder at once, so a copy made in the last minute stays (its creation date: the other date is the log's).
     */
    private static void dropOldCopy(Path copy) {
        try {
            FileTime made = Files.readAttributes(copy, BasicFileAttributes.class).creationTime();
            if (made.toMillis() < System.currentTimeMillis() - 60_000L) Files.deleteIfExists(copy);
        } catch (IOException ignored) { }
    }

    /**
     * The start command (with the login) waits in a small file in the Windows temp folder for a moment while a game
     * starts, see {@link DetachedProcess}. If the launcher was ended in that moment the file stayed behind: delete it.
     */
    public static void deleteLeftovers() {
        Path temp = Path.of(System.getProperty("java.io.tmpdir"));
        long old = System.currentTimeMillis() - 5 * 60_000L;
        try (DirectoryStream<Path> files = Files.newDirectoryStream(temp, "krovex-launch*.txt")) {
            for (Path f : files) {
                if (!f.getFileName().toString().matches("krovex-launch\\d+\\.txt")) continue;
                try { if (Files.getLastModifiedTime(f).toMillis() < old) Files.deleteIfExists(f); } catch (IOException ignored) { }
            }
        } catch (IOException | RuntimeException ignored) { }
    }
}
