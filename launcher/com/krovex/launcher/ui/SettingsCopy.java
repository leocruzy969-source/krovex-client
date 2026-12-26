package com.krovex.launcher.ui;

import com.krovex.launcher.model.Installation;
import com.krovex.launcher.modpack.PackFiles;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * "Copy settings from" in Create instance: a new instance starts with the Minecraft settings and / or the Krovex settings
 * of another one. Only settings: no mods, packs, worlds or servers. Everything stays on this PC, so the player's own notes
 * and choices come along; what belongs to the other instance's past (stats, waypoints, logs) and caches do not. The other
 * instance is only read. No Swing in here.
 */
public final class SettingsCopy {
    private static final String KROVEX = "config/krovex-client";
    /** Video settings of Sodium live beside Minecraft's own; without Sodium nobody reads them. */
    private static final List<String> VIDEO = List.of("config/sodium-options.json", "config/sodium-extra-options.json");
    /** Lines of options.txt that name packs or a server of the other instance. */
    private static final List<String> NOT_SETTINGS = List.of("resourcePacks:", "incompatibleResourcePacks:", "lastServer:");
    /** Files and folders right inside the Krovex folder that are history, caches or about that instance only. */
    private static final Set<String> NOT_KROVEX_SETTINGS = Set.of(
            "stats.json", "servers-played.json", "enderchest.json", "waypoints.json", "tier-cache.json", "cover.png",
            "crash-shown.txt", "cursor-log.txt", "join-on-start.txt", "screenshot-clipboard.png", "media-session.ps1",
            "spotify-session.bin", "texture-pack-order.json", "pack-groups.json",
            "update", "sky-previews", "lyrics-cache");

    private SettingsCopy() { }

    /** True when this instance has Minecraft settings to copy (it was started at least once). */
    public static boolean hasGame(Installation from) { return Files.isRegularFile(from.gameDirectory().resolve("options.txt")); }

    /** True when this instance has Krovex settings to copy. */
    public static boolean hasKrovex(Installation from) {
        return Files.isRegularFile(from.gameDirectory().resolve(KROVEX).resolve("modules.json"));
    }

    /** Copies what was asked for into a new instance; gives back the files that could not be copied (empty = all good). */
    public static List<String> run(Installation from, Installation to, boolean game, boolean krovex) {
        List<String> failed = new ArrayList<>();
        Path source = from.gameDirectory(), target = to.gameDirectory();
        if (game) {
            attempt("options.txt", failed, () -> options(source.resolve("options.txt"), target.resolve("options.txt")));
            for (String file : VIDEO) attempt(file, failed, () -> copy(source.resolve(file), target.resolve(file)));
        }
        if (krovex) krovex(source.resolve(KROVEX), target.resolve(KROVEX), failed);
        return failed;
    }

    /** The launcher's part of the game settings: memory and window. Changes the instance, so on the event thread. */
    public static void launcherSettings(Installation from, Installation to) {
        to.setMemoryMinMb(from.memoryMinMb());
        to.setMemoryMaxMb(from.memoryMaxMb());
        to.setWindowWidth(from.windowWidth());
        to.setWindowHeight(from.windowHeight());
        to.setFullscreen(from.fullscreen());
    }

    private static void krovex(Path source, Path target, List<String> failed) {
        if (!Files.isDirectory(source)) return;
        try {
            Files.walkFileTree(source, new SimpleFileVisitor<>() {
                private String name(Path path) { return source.relativize(path).toString().replace('\\', '/'); }

                @Override public FileVisitResult preVisitDirectory(Path folder, BasicFileAttributes info) {
                    if (folder.equals(source)) return FileVisitResult.CONTINUE;
                    return wanted(name(folder)) && !InstanceCopy.leadsAway(folder, info) ? FileVisitResult.CONTINUE : FileVisitResult.SKIP_SUBTREE;
                }

                @Override public FileVisitResult visitFile(Path file, BasicFileAttributes info) {
                    String name = name(file);
                    if (wanted(name) && !InstanceCopy.leadsAway(file, info)) {
                        attempt(name, failed, () -> copy(file, PackFiles.inside(target, name)));
                    }
                    return FileVisitResult.CONTINUE;
                }

                @Override public FileVisitResult visitFileFailed(Path file, IOException error) {
                    if (wanted(name(file)) && !(error instanceof NoSuchFileException)) failed.add(name(file));
                    return FileVisitResult.CONTINUE;
                }

                @Override public FileVisitResult postVisitDirectory(Path folder, IOException error) {
                    if (error != null) failed.add(folder.equals(source) ? "Krovex settings" : name(folder));
                    return FileVisitResult.CONTINUE;
                }
            });
        } catch (IOException unreadable) {
            failed.add("Krovex settings");
        }
    }

    /** False for history, caches, logs and half-written files (path inside the Krovex folder). */
    static boolean wanted(String path) {
        String low = path.toLowerCase(Locale.ROOT);
        if (NOT_KROVEX_SETTINGS.contains(low)) return false;
        String name = low.substring(low.lastIndexOf('/') + 1);
        return !name.endsWith(".marker") && !name.endsWith(".flag") && !name.endsWith(".log") && !name.endsWith(".tmp")
                && !name.endsWith(".lock") && !name.contains(".broken") && !name.endsWith(".hprof") && !name.startsWith("hs_err_pid");
    }

    /** options.txt without the lines about packs and servers the new instance does not have. */
    private static void options(Path from, Path to) throws IOException {
        // one byte = one character, so whatever is in the other lines comes out exactly as it was
        String text = new String(Files.readAllBytes(from), StandardCharsets.ISO_8859_1);
        StringBuilder kept = new StringBuilder(text.length());
        for (String line : text.split("(?<=\n)")) {
            if (NOT_SETTINGS.stream().noneMatch(line::startsWith)) kept.append(line);
        }
        Files.createDirectories(to.getParent());
        Files.write(to, kept.toString().getBytes(StandardCharsets.ISO_8859_1));
    }

    private static void copy(Path from, Path to) throws IOException {
        if (!Files.isRegularFile(from, LinkOption.NOFOLLOW_LINKS)) return;
        Files.createDirectories(to.getParent());
        Files.copy(from, to, StandardCopyOption.REPLACE_EXISTING);
    }

    private interface Step { void run() throws IOException; }

    /** A running game or a virus scanner may hold a file for a moment: a few tries, then it counts as not copied. */
    private static void attempt(String name, List<String> failed, Step step) {
        for (int again = 0; ; again++) {
            try {
                step.run();
                return;
            } catch (NoSuchFileException gone) {
                return;                                        // the game swapped or deleted it: nothing to copy
            } catch (IOException held) {
                if (again == 4) { failed.add(name); return; }
                try {
                    Thread.sleep(60L * (again + 1));
                } catch (InterruptedException stop) {
                    Thread.currentThread().interrupt();
                    failed.add(name);
                    return;
                }
            }
        }
    }
}
