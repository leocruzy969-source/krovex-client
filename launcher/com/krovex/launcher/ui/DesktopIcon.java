package com.krovex.launcher.ui;

import com.krovex.launcher.model.Installation;
import com.krovex.launcher.ui.deck.DeckTile;

import javax.imageio.ImageIO;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;
import java.util.zip.CRC32;

/**
 * "Put on desktop": a normal Windows shortcut on the player's own Desktop (also when it lives in OneDrive) that starts
 * this launcher the way it runs right now, with {@code --play <instance id> [--server <address>]}.
 *
 * <p>The shortcut's picture is an .ico in {@code <krovex home>/shortcuts}. The .lnk itself is written by Windows'
 * IShellLinkW through a hidden PowerShell (the script host's own shortcut object cannot write every alphabet). All values
 * go to it as environment variables; the script text never changes.
 */
public final class DesktopIcon {
    private DesktopIcon() {}

    private static final int[] SIZES = {16, 20, 24, 30, 32, 36, 40, 48, 60, 64, 72, 96, 128, 256};

    private static final String SCRIPT = """
            $ErrorActionPreference = 'Stop'
            $ProgressPreference = 'SilentlyContinue'
            Add-Type -TypeDefinition @'
            using System;
            using System.IO;
            using System.Runtime.InteropServices;
            using System.Text;
            public static class KrovexShortcut {
                [ComImport, Guid("00021401-0000-0000-C000-000000000046")] class ShellLink { }
                [ComImport, Guid("000214F9-0000-0000-C000-000000000046"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
                interface IShellLinkW {
                    void GetPath([Out, MarshalAs(UnmanagedType.LPWStr)] StringBuilder file, int max, IntPtr data, uint flags);
                    void GetIDList(out IntPtr list);
                    void SetIDList(IntPtr list);
                    void GetDescription([Out, MarshalAs(UnmanagedType.LPWStr)] StringBuilder text, int max);
                    void SetDescription([MarshalAs(UnmanagedType.LPWStr)] string text);
                    void GetWorkingDirectory([Out, MarshalAs(UnmanagedType.LPWStr)] StringBuilder dir, int max);
                    void SetWorkingDirectory([MarshalAs(UnmanagedType.LPWStr)] string dir);
                    void GetArguments([Out, MarshalAs(UnmanagedType.LPWStr)] StringBuilder args, int max);
                    void SetArguments([MarshalAs(UnmanagedType.LPWStr)] string args);
                    void GetHotkey(out short key);
                    void SetHotkey(short key);
                    void GetShowCmd(out int show);
                    void SetShowCmd(int show);
                    void GetIconLocation([Out, MarshalAs(UnmanagedType.LPWStr)] StringBuilder path, int max, out int index);
                    void SetIconLocation([MarshalAs(UnmanagedType.LPWStr)] string path, int index);
                    void SetRelativePath([MarshalAs(UnmanagedType.LPWStr)] string path, uint reserved);
                    void Resolve(IntPtr window, uint flags);
                    void SetPath([MarshalAs(UnmanagedType.LPWStr)] string file);
                }
                [ComImport, Guid("0000010b-0000-0000-C000-000000000046"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
                interface IPersistFile {
                    void GetClassID(out Guid id);
                    [PreserveSig] int IsDirty();
                    void Load([MarshalAs(UnmanagedType.LPWStr)] string file, uint mode);
                    void Save([MarshalAs(UnmanagedType.LPWStr)] string file, [MarshalAs(UnmanagedType.Bool)] bool remember);
                    void SaveCompleted([MarshalAs(UnmanagedType.LPWStr)] string file);
                    void GetCurFile([MarshalAs(UnmanagedType.LPWStr)] out string file);
                }
                static bool Same(string file, string play) {
                    try {
                        object link = new ShellLink();
                        ((IPersistFile)link).Load(file, 0);
                        StringBuilder args = new StringBuilder(4096);
                        ((IShellLinkW)link).GetArguments(args, args.Capacity);
                        return (" " + args.ToString()).EndsWith(" " + play, StringComparison.Ordinal);
                    } catch (Exception) { return false; }
                }
                public static string Make(string dir, string name, string target, string args, string play, string work, string icon, string text) {
                    for (int i = 1; i < 100; i++) {
                        string file = Path.Combine(dir, name + (i == 1 ? "" : " (" + i + ")") + ".lnk");
                        if ((File.Exists(file) && !Same(file, play)) || Directory.Exists(file)) continue;
                        object link = new ShellLink();
                        IShellLinkW w = (IShellLinkW)link;
                        w.SetPath(target);
                        w.SetArguments(args);
                        w.SetWorkingDirectory(work);
                        w.SetDescription(text);
                        w.SetIconLocation(icon, 0);
                        ((IPersistFile)link).Save(file, true);
                        return file;
                    }
                    throw new IOException("too many");
                }
            }
            '@
            $dir = $env:KROVEX_LNK_DIR
            if (-not $dir) { $dir = [Environment]::GetFolderPath('DesktopDirectory') }
            if (-not [IO.Directory]::Exists($dir)) { throw 'no desktop' }
            $made = [KrovexShortcut]::Make($dir, $env:KROVEX_LNK_NAME, $env:KROVEX_LNK_TARGET, $env:KROVEX_LNK_ARGS, $env:KROVEX_LNK_PLAY, $env:KROVEX_LNK_WORK, $env:KROVEX_LNK_ICON, $env:KROVEX_LNK_TEXT)
            [Console]::Out.Write('KROVEX|' + [Convert]::ToBase64String([Text.Encoding]::UTF8.GetBytes($made)) + '|')
            """;

    // ------------------------------------------------------------------ making one

    /** The pictures of the icon, painted on the event thread: the server's own picture, or the instance's tile. */
    public static List<BufferedImage> art(Installation instance, BufferedImage serverIcon) {
        List<BufferedImage> out = new ArrayList<>();
        for (int size : SIZES) {
            if (serverIcon != null) {
                out.add(InstanceIcons.cropSquare(serverIcon, size));
                continue;
            }
            BufferedImage image = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = image.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
            g.setClip(0, 0, size, size);                   // no room around it: the tile leaves its shadow out
            DeckTile.paint(g, 0, 0, size, Math.round(size * .24f), instance);
            g.dispose();
            out.add(image);
        }
        return out;
    }

    /**
     * Puts the shortcut on the desktop (an older one for the same thing is replaced, any other file with that name is left
     * alone) and returns its name. Blocking. The exception's message is a plain line for the player.
     */
    public static String create(Path krovexHome, String name, QuickPlay.Play play, List<BufferedImage> art) throws IOException {
        return create(krovexHome, null, name, play, art);
    }

    static String create(Path krovexHome, Path desktop, String name, QuickPlay.Play play, List<BufferedImage> art) throws IOException {
        if (!System.getProperty("os.name", "").startsWith("Windows")) throw new IOException("Desktop icons only work on Windows.");
        String[] start = starter(System.getProperty("jpackage.app-path"), System.getProperty("java.class.path", ""),
                Path.of(System.getProperty("java.home")), jvmArguments());
        if (start == null) throw new IOException("Krovex could not find out how it was started, so it cannot make a desktop icon.");
        Path icon;
        try {
            icon = writeIcon(krovexHome.resolve("shortcuts").toAbsolutePath(), play, art);
        } catch (IOException error) {
            throw new IOException("The picture for the desktop icon could not be saved.", error);
        }
        String root = System.getenv("SystemRoot");
        String shell = Path.of(root == null || root.isBlank() ? "C:\\Windows" : root, "System32", "WindowsPowerShell", "v1.0", "powershell.exe").toString();
        ProcessBuilder builder = new ProcessBuilder(shell, "-NoProfile", "-NonInteractive", "-STA", "-ExecutionPolicy", "Bypass",
                "-WindowStyle", "Hidden", "-EncodedCommand", Base64.getEncoder().encodeToString(SCRIPT.getBytes(StandardCharsets.UTF_16LE)));
        var env = builder.environment();
        env.put("KROVEX_LNK_DIR", desktop == null ? "" : desktop.toString());
        env.put("KROVEX_LNK_NAME", fileName(name));
        env.put("KROVEX_LNK_TARGET", start[0]);
        env.put("KROVEX_LNK_ARGS", (start[1] + " " + play.arguments()).strip());
        env.put("KROVEX_LNK_PLAY", play.arguments());
        env.put("KROVEX_LNK_WORK", start[2]);
        env.put("KROVEX_LNK_ICON", icon.toString());
        env.put("KROVEX_LNK_TEXT", "Play Minecraft with Krovex");
        Process process;
        try {
            process = builder.redirectErrorStream(true).start();
            process.getOutputStream().close();
        } catch (IOException error) {
            throw new IOException("Windows PowerShell could not be started, so there is no desktop icon.", error);
        }
        CompletableFuture<String> output = CompletableFuture.supplyAsync(() -> {
            try (var in = process.getInputStream()) { return new String(in.readAllBytes(), StandardCharsets.UTF_8); }
            catch (IOException error) { return ""; }
        });
        String made = null;
        try {
            if (process.waitFor(40, TimeUnit.SECONDS)) {
                var match = Pattern.compile("KROVEX\\|([A-Za-z0-9+/=]+)\\|").matcher(output.get(5, TimeUnit.SECONDS));
                if (match.find()) made = new String(Base64.getDecoder().decode(match.group(1)), StandardCharsets.UTF_8);
            }
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
        } catch (java.util.concurrent.ExecutionException | java.util.concurrent.TimeoutException | RuntimeException ignored) {
            // no answer: the message below
        } finally {
            if (process.isAlive()) process.destroyForcibly();
        }
        if (made == null) throw new IOException("Windows did not let Krovex put the icon on your desktop.");
        String file = made.substring(made.lastIndexOf('\\') + 1);
        return file.toLowerCase(Locale.ROOT).endsWith(".lnk") ? file.substring(0, file.length() - 4) : file;
    }

    // ------------------------------------------------------------------ how this launcher was started

    /**
     * { program, its own arguments, folder to start in }: the installed exe when it runs from that, else this Java
     * without a console and the same jar. Null when neither is known.
     */
    static String[] starter(String appPath, String classPath, Path javaHome, List<String> jvmArguments) {
        if (appPath != null && !appPath.isBlank()) {
            Path exe = Path.of(appPath).toAbsolutePath();
            if (Files.isRegularFile(exe)) return new String[] {exe.toString(), "", exe.getParent().toString()};
        }
        Path jar = null;
        for (String entry : classPath.split(java.io.File.pathSeparator)) {
            if (!entry.toLowerCase(Locale.ROOT).endsWith(".jar")) continue;
            Path file = Path.of(entry).toAbsolutePath().normalize();
            if (!Files.isRegularFile(file)) continue;
            if (jar == null || file.getFileName().toString().equals("Krovex-Boot.jar")) jar = file;
        }
        Path javaw = javaHome.resolve("bin").resolve("javaw.exe");
        if (jar == null || !Files.isRegularFile(javaw)) return null;
        StringBuilder args = new StringBuilder();
        for (String arg : jvmArguments) args.append(arg).append(' ');
        return new String[] {javaw.toString(), args.append("-jar \"").append(jar).append('"').toString(), jar.getParent().toString()};
    }

    /** The memory limit and the drawing switches this launcher runs with; nothing else is carried over. */
    private static List<String> jvmArguments() {
        try {
            return java.lang.management.ManagementFactory.getRuntimeMXBean().getInputArguments().stream()
                    .filter(a -> a.matches("-Xm[xs]\\d{1,6}[kKmMgG]?|-Dsun\\.java2d\\.[A-Za-z0-9.]+=[A-Za-z0-9.]+")).toList();
        } catch (RuntimeException | LinkageError error) {
            return List.of();                              // a small Java without that module
        }
    }

    // ------------------------------------------------------------------ names and pictures

    /** A name Windows takes for a file (never empty, no device names). */
    static String fileName(String name) {
        String t = (name == null ? "" : name).replaceAll("[<>:\"/\\\\|?*\\p{Cntrl}]", " ").replaceAll("\\s+", " ").strip();
        if (t.codePointCount(0, t.length()) > 60) t = t.substring(0, t.offsetByCodePoints(0, 60));
        t = t.replaceAll("[. ]+$", "").strip();
        if (t.isEmpty()) return "Minecraft";
        return t.matches("(?i)(con|prn|aux|nul|com\\d|lpt\\d)(\\..*)?") ? "Minecraft " + t : t;
    }

    /**
     * One file per picture; its name changes with the picture, so Windows never shows an old one it remembered. Earlier
     * ones stay (they are small): a shortcut the player moved or renamed may still use them.
     */
    private static Path writeIcon(Path folder, QuickPlay.Play play, List<BufferedImage> art) throws IOException {
        byte[] ico = ico(art);
        Files.createDirectories(folder);
        Path file = folder.resolve(String.format("%s-%08x.ico", play.instance(), crc(ico)));
        if (Files.isRegularFile(file) && Files.size(file) == ico.length) return file;
        Path fresh = folder.resolve(file.getFileName() + ".tmp");
        Files.write(fresh, ico);
        Files.move(fresh, file, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        return file;
    }

    private static long crc(byte[] bytes) {
        CRC32 crc = new CRC32();
        crc.update(bytes);
        return crc.getValue();
    }

    /** An .ico with every size as a PNG picture. */
    static byte[] ico(List<BufferedImage> art) throws IOException {
        List<byte[]> pictures = new ArrayList<>();
        for (BufferedImage image : art) {
            ByteArrayOutputStream png = new ByteArrayOutputStream();
            if (!ImageIO.write(image, "png", png)) throw new IOException("no PNG writer");
            pictures.add(png.toByteArray());
        }
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(bytes);
        little(out, 0, 2);
        little(out, 1, 2);
        little(out, art.size(), 2);
        int offset = 6 + 16 * art.size();
        for (int i = 0; i < art.size(); i++) {
            out.writeByte(art.get(i).getWidth());          // 256 is written as 0, as the format wants it
            out.writeByte(art.get(i).getHeight());
            little(out, 0, 2);
            little(out, 1, 2);
            little(out, 32, 2);
            little(out, pictures.get(i).length, 4);
            little(out, offset, 4);
            offset += pictures.get(i).length;
        }
        for (byte[] picture : pictures) out.write(picture);
        return bytes.toByteArray();
    }

    private static void little(DataOutputStream out, int value, int size) throws IOException {
        for (int i = 0; i < size; i++) out.writeByte(value >>> (8 * i));
    }
}
