package com.krovex.launcher;

import com.krovex.launcher.launch.CrashLogCleaner;
import com.krovex.launcher.model.AccountStore;
import com.krovex.launcher.model.InstallationStore;
import com.krovex.launcher.ui.MainWindow;
import com.krovex.launcher.ui.MrpackOpen;
import com.krovex.launcher.ui.QuickPlay;
import com.krovex.theme.ThemeStore;

import javax.swing.SwingUtilities;
import java.nio.file.Path;

/**
 * Launcher entry point (Krovex-Boot.jar calls main with the exe's own arguments).
 * Same start as the original class from 2026-11-21, plus: a .mrpack / .krovexpack path among the arguments
 * (double-click in File Explorer, see {@link MrpackOpen}) opens the import screen for it, and goes to an already
 * running launcher instead when there is one. {@code --play <instance id> [--server <address>]} (a desktop icon, see
 * {@link QuickPlay}) starts that instance the same way.
 */
public final class Main {
    public static Path krovexHome() {
        String home = System.getenv("KROVEX_HOME");
        if (home != null && !home.isBlank()) return Path.of(home);
        return Path.of(System.getProperty("user.home"), ".krovex");
    }

    public static void main(String[] args) {
        Path home = krovexHome();
        Path file = MrpackOpen.fromArgs(args);
        if (file != null && MrpackOpen.handOff(home, file)) return;
        QuickPlay.Play play = file == null ? QuickPlay.fromArgs(args) : null;
        if (play != null && MrpackOpen.handOff(home, play)) return;
        // a launcher that is still starting takes nothing yet: wait for it, so a second double-click never starts a second game
        if (MrpackOpen.starting(home, file != null || play != null)
                && (file != null && MrpackOpen.handOff(home, file) || play != null && MrpackOpen.handOff(home, play))) return;
        ThemeStore themes = new ThemeStore(home);
        themes.initializeIfNeeded();
        InstallationStore installations = new InstallationStore(home);
        installations.load();
        AccountStore accounts = new AccountStore(home);
        accounts.load();
        // crash files from before this version, or from a game that crashed while the launcher was closed
        var folders = installations.all().stream().map(i -> i.gameDirectory()).toList();
        Thread cleaner = new Thread(() -> {
            CrashLogCleaner.deleteLeftovers();
            for (Path folder : folders) CrashLogCleaner.cleanFolder(folder);
            for (Path folder : folders) CrashLogCleaner.cleanAll(folder);        // the normal logs take longer
            com.krovex.launcher.modpack.PackFiles.sweep(installations.installationsRoot().toAbsolutePath().normalize()
                    .resolveSibling("cache").resolve("modpack-installs"), "pack-");       // left by a launcher that was ended in the middle
        }, "krovex-crash-logs");
        cleaner.setDaemon(true);
        cleaner.setPriority(Thread.MIN_PRIORITY);
        cleaner.start();
        SwingUtilities.invokeLater(() -> {
            MainWindow window = new MainWindow(home, installations, accounts, themes);
            window.setVisible(true);
            MrpackOpen.started(window, home, file);
            if (play != null) SwingUtilities.invokeLater(() -> window.playFromOutside(play));
        });
    }
}
