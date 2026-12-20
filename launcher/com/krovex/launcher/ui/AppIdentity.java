package com.krovex.launcher.ui;

import java.awt.Window;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Brings the current Krovex logo to a launcher that was installed with an older one, without a new installer.
 *
 * The installed "Krovex Launcher.exe" is never touched: a changed exe would be a new unsigned file for Smart App Control.
 * Two harmless things are done instead:
 *  - the icon file next to it (krovex-logo.ico), which the Desktop, Downloads and Start menu shortcuts and pins made from
 *    them point at, is replaced when it differs from the one in this jar;
 *  - the window tells Windows its own taskbar name and icon, so the taskbar does not take the picture out of the exe.
 *    Skipped when an older taskbar pin exists: the window would no longer belong to that pin and show up as a second button.
 */
final class AppIdentity {
    private AppIdentity() {}

    private static final String ID = "Krovex.Launcher";
    private static final String EXE = "Krovex Launcher.exe", ICON = "krovex-logo.ico";

    /** The main window's native side exists (event thread, before it shows). */
    static void attached(Window window) {
        try {
            Path home = installFolder();
            if (home == null) return;
            Thread worker = new Thread(() -> refreshIcon(home), "Krovex icon refresh");
            worker.setDaemon(true);
            worker.start();
            // only when started by the exe itself; a shortcut that runs javaw already brings its own icon
            if (System.getProperty("jpackage.app-path") == null || olderPin()) return;
            NativeFrame.identity(window, ID, home.resolve(ICON) + ",0", "\"" + home.resolve(EXE) + "\"", "Krovex Launcher");
        } catch (Throwable error) {
            System.err.println("Krovex: could not set the taskbar icon: " + error);
        }
    }

    /** The folder the installer made, or null when this launcher does not run from one. */
    private static Path installFolder() {
        for (String entry : System.getProperty("java.class.path", "").split(java.io.File.pathSeparator)) {
            if (!entry.endsWith("Krovex-Boot.jar")) continue;
            Path app = Path.of(entry).toAbsolutePath().getParent(), home = app == null ? null : app.getParent();
            if (home != null && Files.isRegularFile(home.resolve(EXE)) && Files.isRegularFile(home.resolve(ICON))) return home;
        }
        return null;
    }

    private static void refreshIcon(Path home) {
        Path icon = home.resolve(ICON), fresh = home.resolve(ICON + ".new");
        try (InputStream in = AppIdentity.class.getResourceAsStream("/assets/krovex-logo.ico")) {
            if (in == null) return;
            byte[] bytes = in.readAllBytes();
            if (bytes.length == 0 || Arrays.equals(bytes, Files.readAllBytes(icon))) return;
            Files.write(fresh, bytes);
            Files.move(fresh, icon, StandardCopyOption.REPLACE_EXISTING);
            NativeFrame.iconsChanged(drawnWith(icon));
        } catch (Exception error) {
            System.err.println("Krovex: could not refresh the shortcut icon: " + error);
            try { Files.deleteIfExists(fresh); } catch (Exception ignored) { }
        }
    }

    /** The icon file first, then every Krovex shortcut and pin in the places the installer and Windows put them. */
    private static List<Path> drawnWith(Path icon) {
        List<Path> files = new ArrayList<>(List.of(icon));
        String roaming = System.getenv("APPDATA"), user = System.getProperty("user.home");
        List<Path> folders = new ArrayList<>(List.of(pins(), Path.of(user, "Downloads"),
                Path.of(roaming + "\\Microsoft\\Windows\\Start Menu\\Programs\\Krovex Launcher")));
        java.io.File desktop = javax.swing.filechooser.FileSystemView.getFileSystemView().getHomeDirectory();   // also when it lives in OneDrive
        if (desktop != null) folders.add(desktop.toPath());
        for (Path folder : folders) {
            if (!Files.isDirectory(folder)) continue;
            try (var links = Files.newDirectoryStream(folder, "*Krovex*.lnk")) {
                for (Path link : links) files.add(link);
            } catch (Exception ignored) { }
        }
        return files;
    }

    private static Path pins() {
        return Path.of(System.getProperty("krovex.pins", System.getenv("APPDATA") + "\\Microsoft\\Internet Explorer\\Quick Launch\\User Pinned\\TaskBar"));
    }

    /** True when the taskbar has a Krovex pin that does not carry {@link #ID} (or the pins cannot be read). */
    private static boolean olderPin() {
        Path pins = pins();
        if (!Files.isDirectory(pins)) return false;
        try (var links = Files.newDirectoryStream(pins, "*.lnk")) {
            for (Path link : links) {
                // a .lnk holds its texts as plain or two-byte characters: without the zero bytes both read the same
                String text = new String(Files.readAllBytes(link), StandardCharsets.ISO_8859_1).replace("\0", "").toLowerCase(Locale.ROOT);
                if ((text.contains(EXE.toLowerCase(Locale.ROOT)) || text.contains("krovex-boot.jar")) && !text.contains(ID.toLowerCase(Locale.ROOT))) return true;
            }
            return false;
        } catch (Exception error) {
            return true;
        }
    }
}
