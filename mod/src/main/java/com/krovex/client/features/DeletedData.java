package com.krovex.client.features;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;

/**
 * "Delete my Krovex data" counts for the whole PC: a line in [user.home]/.krovex/krovex-deleted.txt ("uuid seconds") says which
 * account did it and when. Other instances and the launcher's Friends card read it before they sign in; without it they would
 * make the account anew by themselves. The line goes when the player switches Friends or sharing on again. The launcher
 * (LauncherFriends) reads and writes the same file: change both sides together.
 */
final class DeletedData {
    private DeletedData() {}

    /** The capes module's value with the time of the deletion this instance has switched itself off for. */
    static final String SEEN = "deletedSeen";

    private static Path file() { return Path.of(System.getProperty("user.home"), ".krovex", "krovex-deleted.txt"); }

    /** When this account's data was deleted (seconds), 0 = it was not, or it is used again. */
    static synchronized long at(String uuid) {
        if (uuid == null || uuid.isEmpty()) return 0;
        for (String l : lines()) if (l.startsWith(uuid + " ")) {
            try { return Long.parseLong(l.substring(uuid.length() + 1).trim()); } catch (NumberFormatException e) { return 0; }
        }
        return 0;
    }

    static synchronized void mark(String uuid) {
        if (uuid == null || uuid.isEmpty()) return;
        List<String> l = without(uuid);
        l.add(uuid + " " + System.currentTimeMillis() / 1000);
        write(l);
    }

    static synchronized void clear(String uuid) {
        if (at(uuid) > 0) write(without(uuid));
    }

    private static List<String> without(String uuid) {
        List<String> l = new ArrayList<>(lines());
        l.removeIf(x -> x.isBlank() || x.startsWith(uuid + " "));
        return l;
    }

    private static List<String> lines() {
        try { return Files.isRegularFile(file()) ? Files.readAllLines(file(), StandardCharsets.UTF_8) : List.of(); }
        catch (IOException | RuntimeException e) { return List.of(); }
    }

    private static void write(List<String> lines) {
        try {
            Files.createDirectories(file().getParent());
            Path part = file().resolveSibling("krovex-deleted.txt.part");
            Files.write(part, lines, StandardCharsets.UTF_8);
            Files.move(part, file(), StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException | RuntimeException ignored) {
            // then only this instance knows
        }
    }
}
