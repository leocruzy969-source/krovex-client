package com.krovex.launcher.ui;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

/**
 * Double-clicking a .mrpack opens the launcher on the import screen for that file.
 *
 * <p>Registration (Settings &gt; Behavior, "files.mrpack", default off) is for the CURRENT Windows user only
 * (HKCU\Software\Classes, no admin): a progid {@value #PROGID} whose open command is the installed
 * "Krovex Launcher.exe" "%1" (the exe starts Krovex-Boot.jar, which passes its arguments on to the newest
 * launcher jar, so this keeps working through self-updates), or javaw -jar &lt;this jar&gt; "%1" when the launcher does
 * not run from an install. The extension's earlier owner is kept in the value {@value #PREVIOUS} and put back when
 * the setting is turned off. Windows' own "Open with > Always" choice (FileExts\.mrpack\UserChoice) wins over any of
 * this; {@link #userChoice} reports it so the settings page can say so. Everything goes through reg.exe.
 *
 * <p>When a launcher is already open, a second start with a file hands the file to it over 127.0.0.1 (port + random
 * key in &lt;krovex home&gt;/launcher-open.txt) and exits, so only one window shows. If that fails, the second
 * launcher simply opens its own window.
 */
public final class MrpackOpen {
    private MrpackOpen() {}

    public static final String KEY = "files.mrpack";
    // -Dkrovex.test.fileType=<.ext> makes a test launcher register a throwaway extension instead of .mrpack
    private static final String TEST_EXT = System.getProperty("krovex.test.fileType", "");
    static final String EXT = TEST_EXT.matches("\\.[a-z0-9]{2,16}") ? TEST_EXT : ".mrpack";
    static final String PROGID = EXT.equals(".mrpack") ? "Krovex.Modpack" : "Krovex.TestModpack";
    static final String PREVIOUS = "krovex_previous";
    private static final String EXE = "Krovex Launcher.exe", ICON = "krovex-logo.ico";
    private static final String HANDOFF = "launcher-open.txt";

    // ------------------------------------------------------------------ the file argument

    /** The modpack file among the program arguments (last one wins), or null. */
    public static Path fromArgs(String[] args) {
        if (args == null) return null;
        for (int i = args.length - 1; i >= 0; i--) {
            Path file = modpack(args[i]);
            if (file != null) return file;
        }
        return null;
    }

    /** An existing .mrpack / .krovexpack file, or null. */
    static Path modpack(String text) {
        if (text == null || text.isBlank() || text.length() > 4000) return null;
        try {
            Path file = Path.of(text.strip()).toAbsolutePath().normalize();
            String name = file.getFileName() == null ? "" : file.getFileName().toString().toLowerCase(Locale.ROOT);
            if (!(name.endsWith(".mrpack") || name.endsWith(".krovexpack"))) return null;
            return Files.isRegularFile(file) ? file : null;
        } catch (Exception e) {
            return null;
        }
    }

    // ------------------------------------------------------------------ one window: hand the file to a running launcher

    /** True when a running launcher took the file (this start should then exit). Never throws. */
    public static boolean handOff(Path home, Path file) { return file != null && handOff(home, file.toString()); }

    /** The same for a desktop icon's "play this" (see {@link QuickPlay}); a launcher from before it answers no. */
    public static boolean handOff(Path home, QuickPlay.Play play) { return play != null && handOff(home, play.wire()); }

    private static boolean handOff(Path home, String request) {
        if (home == null) return false;
        try {
            String[] parts = Files.readString(home.resolve(HANDOFF), StandardCharsets.UTF_8).trim().split("\\s+");
            if (parts.length != 2) return false;
            int port = Integer.parseInt(parts[0]);
            try (Socket socket = new Socket()) {
                socket.connect(new InetSocketAddress(InetAddress.getLoopbackAddress(), port), 800);
                socket.setSoTimeout(2000);
                OutputStream out = socket.getOutputStream();
                out.write((parts[1] + "\n" + request + "\n").getBytes(StandardCharsets.UTF_8));
                out.flush();
                String answer = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8)).readLine();
                return "OK".equals(answer);
            }
        } catch (Exception e) {
            return false;
        }
    }

    private static java.nio.channels.FileLock startLock;

    /**
     * Marks this launcher as starting until {@link #started}. When another one is starting right now and {@code wait} is
     * set, waits for it (at most half a minute) and returns true: ask it again then. Never throws.
     */
    public static boolean starting(Path home, boolean wait) {
        boolean waited = false;
        try {
            Files.createDirectories(home);
            java.nio.channels.FileChannel file = java.nio.channels.FileChannel.open(home.resolve("launcher-start.lock"),
                    java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.WRITE);
            for (int i = 0; ; i++) {
                startLock = file.tryLock();
                if (startLock != null || !wait || i == 150) break;
                waited = true;
                Thread.sleep(200);
            }
            if (startLock == null) file.close();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (Exception ignored) {
            // no lock on this disk: as before
        }
        return waited;
    }

    private static void startOver() {
        try {
            if (startLock != null) startLock.channel().close();
        } catch (Exception ignored) { }
        startLock = null;
    }

    /**
     * Called once the main window shows: opens the import screen for the file this launcher was started with (if any)
     * and starts listening for files from later double-clicks.
     */
    public static void started(MainWindow window, Path home, Path file) {
        listen(window, home);
        startOver();
        if (file != null) javax.swing.SwingUtilities.invokeLater(() -> window.openImportFile(file));
    }

    private static void listen(MainWindow window, Path home) {
        try {
            ServerSocket server = new ServerSocket(0, 4, InetAddress.getLoopbackAddress());
            byte[] raw = new byte[24];
            new SecureRandom().nextBytes(raw);
            String key = HexFormat.of().formatHex(raw);
            Path note = home.resolve(HANDOFF);
            Files.createDirectories(home);
            Files.writeString(note, server.getLocalPort() + " " + key, StandardCharsets.UTF_8);
            Runtime.getRuntime().addShutdownHook(new Thread(() -> {
                try {
                    // only our own note: a newer launcher may have written its own meanwhile
                    if (Files.readString(note, StandardCharsets.UTF_8).trim().endsWith(key)) Files.deleteIfExists(note);
                } catch (Exception ignored) { }
            }));
            Thread accept = new Thread(() -> {
                while (true) {
                    try (Socket socket = server.accept()) {
                        socket.setSoTimeout(2000);
                        BufferedReader in = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
                        String got = line(in), path = line(in);
                        if (got == null || !MessageDigest.isEqual(got.getBytes(StandardCharsets.UTF_8), key.getBytes(StandardCharsets.UTF_8))) continue;
                        QuickPlay.Play play = QuickPlay.fromWire(path);
                        Path file = play != null ? null : modpack(path);
                        socket.getOutputStream().write((file != null || play != null ? "OK\n" : "NO\n").getBytes(StandardCharsets.UTF_8));
                        if (file != null) javax.swing.SwingUtilities.invokeLater(() -> window.openImportFile(file));
                        if (play != null) javax.swing.SwingUtilities.invokeLater(() -> window.playFromOutside(play));
                    } catch (Exception ignored) {
                        // a bad caller never stops the loop
                    }
                }
            }, "Krovex open-file");
            accept.setDaemon(true);
            accept.start();
        } catch (Exception error) {
            System.err.println("Krovex: double-click handoff is off: " + error);
        }
    }

    /** One line of at most 4000 characters, or null. */
    private static String line(BufferedReader in) throws java.io.IOException {
        StringBuilder text = new StringBuilder();
        for (int c; (c = in.read()) != -1; ) {
            if (c == '\n') return text.toString().replace("\r", "");
            if (text.length() >= 4000) return null;
            text.append((char) c);
        }
        return text.length() == 0 ? null : text.toString();
    }

    // ------------------------------------------------------------------ the file type (HKCU, reg.exe)

    /** True when this user's .mrpack points at Krovex. Blocking (reg.exe). */
    static boolean registered() { return registered(EXT, PROGID); }

    static boolean registered(String ext, String progid) {
        return progid.equalsIgnoreCase(defaultOf("HKCU\\Software\\Classes\\" + ext));
    }

    /** Makes Krovex the owner of .mrpack for this user. Returns null when done, else what went wrong. Blocking. */
    static String register(Path home) { return register(EXT, PROGID, home); }

    static String register(String ext, String progid, Path home) {
        if (!windows()) return "This only works on Windows.";
        String[] command = openCommand();
        if (command == null) return "Could not find the launcher program to open the files with.";
        String classes = "HKCU\\Software\\Classes\\";
        String current = defaultOf(classes + ext);
        if (current != null && !current.equalsIgnoreCase(progid)
                && !reg("add", classes + ext, "/v", PREVIOUS, "/t", "REG_SZ", "/d", current, "/f"))
            return "Could not save the program that opened these files before.";
        if (!reg("add", classes + progid, "/ve", "/t", "REG_SZ", "/d", "Krovex modpack", "/f")
                || !reg("add", classes + progid + "\\DefaultIcon", "/ve", "/t", "REG_SZ", "/d", icon(home) + ",0", "/f")
                || !reg("add", classes + progid + "\\shell\\open\\command", "/ve", "/t", "REG_SZ", "/d", command[0], "/f")
                || !reg("add", classes + ext + "\\OpenWithProgids", "/v", progid, "/t", "REG_NONE", "/f")
                || !reg("add", classes + ext, "/ve", "/t", "REG_SZ", "/d", progid, "/f"))
            return "Windows did not accept the change.";
        refreshExplorer();
        return null;
    }

    /** Puts the earlier owner of .mrpack back and removes Krovex's entries. Null when done. Blocking. */
    static String unregister() { return unregister(EXT, PROGID); }

    static String unregister(String ext, String progid) {
        if (!windows()) return null;
        String classes = "HKCU\\Software\\Classes\\";
        String previous = valueOf(classes + ext, PREVIOUS);
        if (progid.equalsIgnoreCase(defaultOf(classes + ext))) {
            boolean ok = previous != null && !previous.isBlank()
                    ? reg("add", classes + ext, "/ve", "/t", "REG_SZ", "/d", previous, "/f")
                    : reg("delete", classes + ext, "/ve", "/f");
            if (!ok) return "Windows did not accept the change.";
        }
        if (previous != null) reg("delete", classes + ext, "/v", PREVIOUS, "/f");
        if (valueOf(classes + ext + "\\OpenWithProgids", progid) != null) reg("delete", classes + ext + "\\OpenWithProgids", "/v", progid, "/f");
        if (exists(classes + progid)) reg("delete", classes + progid, "/f");
        refreshExplorer();
        return null;
    }

    /**
     * The program Windows' own "Always use this app" picked for .mrpack, or null when there is none or it is Krovex.
     * That choice wins over the registration above; only the user can change it (Open with > Choose another app).
     */
    static String userChoice() { return userChoice(EXT, PROGID); }

    static String userChoice(String ext, String progid) {
        if (!windows()) return null;
        String choice = valueOf("HKCU\\Software\\Microsoft\\Windows\\CurrentVersion\\Explorer\\FileExts\\" + ext + "\\UserChoice", "ProgId");
        return choice == null || choice.equalsIgnoreCase(progid) ? null : choice;
    }

    /** { open command } for the registry, or null. */
    static String[] openCommand() {
        Path installed = installFolder();
        if (installed != null) return new String[] {"\"" + installed.resolve(EXE) + "\" \"%1\""};
        try {
            Path jar = Path.of(MrpackOpen.class.getProtectionDomain().getCodeSource().getLocation().toURI());
            Path javaw = Path.of(System.getProperty("java.home"), "bin", "javaw.exe");
            if (!Files.isRegularFile(jar) || !Files.isRegularFile(javaw)) return null;
            return new String[] {"\"" + javaw + "\" -jar \"" + jar + "\" \"%1\""};
        } catch (Exception e) {
            return null;
        }
    }

    /** The installed launcher's icon, else a copy of this jar's logo in the Krovex home folder. */
    private static String icon(Path home) {
        Path installed = installFolder();
        if (installed != null) return installed.resolve(ICON).toString();
        Path copy = home.resolve("krovex-file.ico");
        try (InputStream in = MrpackOpen.class.getResourceAsStream("/assets/krovex-logo.ico")) {
            if (in != null) {
                Files.createDirectories(home);
                Files.write(copy, in.readAllBytes());
                return copy.toString();
            }
        } catch (Exception ignored) { }
        Path javaw = Path.of(System.getProperty("java.home"), "bin", "javaw.exe");
        return javaw.toString();
    }

    /** The installer's folder (same test as AppIdentity), or null when not running from an install. */
    private static Path installFolder() {
        for (String entry : System.getProperty("java.class.path", "").split(java.io.File.pathSeparator)) {
            if (!entry.endsWith("Krovex-Boot.jar")) continue;
            Path app = Path.of(entry).toAbsolutePath().getParent(), home = app == null ? null : app.getParent();
            if (home != null && Files.isRegularFile(home.resolve(EXE)) && Files.isRegularFile(home.resolve(ICON))) return home;
        }
        return null;
    }

    private static void refreshExplorer() {
        try { NativeFrame.iconsChanged(List.of()); } catch (Throwable ignored) { }
    }

    private static boolean windows() {
        return System.getProperty("os.name", "").toLowerCase(Locale.ROOT).startsWith("windows");
    }

    // ------------------------------------------------------------------ reg.exe

    private static boolean exists(String key) { return run(List.of("reg", "query", key)) != null; }

    /**
     * The (Default) text of a key, or null (no key, or no default: reg.exe then prints "(value not set)" in the
     * Windows language, which a progid never looks like).
     */
    private static String defaultOf(String key) {
        for (String line : query(key, "/ve")) {
            if (!line.trim().startsWith("(")) continue;          // "(Default)" in any language
            String v = parseAny(line);
            if (v == null) continue;
            return v.isEmpty() || (v.startsWith("(") && v.endsWith(")")) ? null : v;
        }
        return null;
    }

    private static String valueOf(String key, String name) {
        for (String line : query(key, "/v", name)) {
            String v = parse(line, name);
            if (v != null) return v;
        }
        return null;
    }

    /** "    name    REG_SZ    value" -> value (empty for REG_NONE / no data), or null. */
    private static String parse(String line, String name) {
        String t = line.trim();
        if (!t.toLowerCase(Locale.ROOT).startsWith(name.toLowerCase(Locale.ROOT) + "    ")) return null;
        return parseAny(t);
    }

    private static String parseAny(String line) {
        String[] parts = line.trim().split(" {4}", 3);
        if (parts.length < 2 || !parts[1].startsWith("REG_")) return null;
        return parts.length == 3 ? parts[2].trim() : "";
    }

    private static List<String> query(String key, String... more) {
        List<String> args = new ArrayList<>(List.of("reg", "query", key));
        args.addAll(List.of(more));
        List<String> out = run(args);
        return out == null ? List.of() : out;
    }

    private static boolean reg(String... args) {
        List<String> all = new ArrayList<>(List.of("reg"));
        for (String arg : args) all.add(quoted(arg));
        return run(all) != null;
    }

    /**
     * Java passes an argument that already starts and ends with a quote as it is, so a value like
     * "C:\...\Krovex Launcher.exe" "%1" would reach reg.exe as several words. Quote it ourselves with the inner quotes
     * escaped (\"), the way reg.exe reads its command line.
     */
    private static String quoted(String arg) {
        if (arg.indexOf('"') < 0 && arg.indexOf(' ') < 0) return arg;
        return "\"" + arg.replace("\"", "\\\"") + "\"";
    }

    /** Output lines, or null when reg.exe failed (exit code not 0). */
    private static List<String> run(List<String> command) {
        try {
            Process p = new ProcessBuilder(command).redirectErrorStream(true).start();
            p.getOutputStream().close();
            List<String> lines = new BufferedReader(new InputStreamReader(p.getInputStream(), java.nio.charset.Charset.defaultCharset())).lines().toList();
            if (!p.waitFor(10, TimeUnit.SECONDS)) { p.destroyForcibly(); return null; }
            return p.exitValue() == 0 ? lines : null;
        } catch (Exception e) {
            return null;
        }
    }
}
