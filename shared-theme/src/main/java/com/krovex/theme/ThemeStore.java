package com.krovex.theme;

import com.krovex.theme.json.Json;
import com.krovex.theme.json.SafeFiles;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryIteratorException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Reads/writes `.krovextheme` files under a themes directory, plus a small
 * `active-theme.json` pointer file. Both the launcher and the mod point this
 * at the SAME on-disk directory (see README "Shared theme directory"), which is
 * how a theme created in one shows up in the other without any network or IPC.
 *
 * Not thread-safe; callers on the Swing EDT / render thread should not need to
 * share an instance across threads, but if they do, synchronize externally.
 */
public final class ThemeStore {

    private static final String ACTIVE_POINTER_FILE = "active-theme.json";
    private static final String THEME_EXTENSION = ".krovextheme";

    private final Path themesDir;
    /** Which built-in theme a fresh store starts on. The launcher keeps Monochrome; the mod sets its own (see KrovexClientMod). */
    private java.util.function.Supplier<KrovexTheme> defaultTheme = ThemePresets::defaultTheme;

    /** The last good version of each theme read or saved here, for when its file cannot be read for a moment. */
    private final Map<String, KrovexTheme> known = new ConcurrentHashMap<>();
    private volatile String lastActiveId;

    public ThemeStore(Path krovexHomeDir) {
        this.themesDir = krovexHomeDir.resolve("themes");
    }

    public void setDefaultTheme(java.util.function.Supplier<KrovexTheme> supplier) { this.defaultTheme = supplier; }
    public KrovexTheme defaultTheme() { return defaultTheme.get(); }

    /** Creates the themes directory and writes the four built-in presets if they're missing. */
    public void initializeIfNeeded() {
        for (KrovexTheme preset : ThemePresets.all()) {
            Path file = fileFor(preset.id());
            if (!Files.exists(file) || damaged(file)) {
                save(preset);
            }
        }
        if (!Files.exists(themesDir.resolve(ACTIVE_POINTER_FILE))) {
            setActiveThemeId(defaultTheme.get().id());
        }
    }

    /** True when the file can be read but holds no theme (a locked file is not damaged). */
    private static boolean damaged(Path file) {
        try {
            ThemeJsonCodec.fromJson(SafeFiles.read(file, false));
            return false;
        } catch (CharacterCodingException | RuntimeException e) {
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    private Path fileFor(String themeId) {
        String safe = themeId.replaceAll("[^a-zA-Z0-9_-]", "_");
        return themesDir.resolve(safe + THEME_EXTENSION);
    }

    public List<KrovexTheme> listThemes() {
        List<KrovexTheme> result = new ArrayList<>();
        if (!Files.isDirectory(themesDir)) return result;
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(themesDir, "*" + THEME_EXTENSION)) {
            for (Path p : stream) {
                try {
                    result.add(ThemeJsonCodec.fromJson(SafeFiles.read(p, false)));
                } catch (Exception e) {
                    // Skip a corrupt/foreign file rather than failing the whole listing.
                }
            }
        } catch (IOException | DirectoryIteratorException e) {
            // the folder cannot be listed right now: show what was found, this runs while a menu is being drawn
        }
        result.sort((a, b) -> {
            if (a.builtin() != b.builtin()) return a.builtin() ? -1 : 1;
            return a.name().compareToIgnoreCase(b.name());
        });
        return result;
    }

    public Optional<KrovexTheme> findById(String id) {
        try {
            KrovexTheme theme = ThemeJsonCodec.fromJson(SafeFiles.read(fileFor(id), false));
            known.put(id, theme);
            return Optional.of(theme);
        } catch (NoSuchFileException e) {
            known.remove(id);
            return Optional.empty();
        } catch (IOException | RuntimeException e) {     // locked or damaged: the last good version, else the shipped preset
            KrovexTheme last = known.get(id);
            if (last != null) return Optional.of(last);
            return ThemePresets.all().stream().filter(t -> t.id().equals(id)).findFirst();
        }
    }

    public void save(KrovexTheme theme) {
        cachedActive = null;
        known.put(theme.id(), theme);
        SafeFiles.write(fileFor(theme.id()), ThemeJsonCodec.toJson(theme, true));
    }

    /** Deletes a theme file. Refuses to delete a builtin preset (use {@link #resetBuiltin}). */
    public void delete(KrovexTheme theme) {
        cachedActive = null;
        if (theme.builtin()) {
            throw new IllegalArgumentException("Built-in presets cannot be deleted, only reset.");
        }
        known.remove(theme.id());
        SafeFiles.forget(fileFor(theme.id()));
        try {
            Files.deleteIfExists(fileFor(theme.id()));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public KrovexTheme duplicate(KrovexTheme theme, String newName) {
        KrovexTheme copy = theme.duplicateAs(newName);
        save(copy);
        return copy;
    }

    public KrovexTheme rename(KrovexTheme theme, String newName) {
        if (theme.builtin()) {
            throw new IllegalArgumentException("Built-in presets cannot be renamed.");
        }
        KrovexTheme renamed = theme.toBuilder().name(newName).build();
        save(renamed);
        return renamed;
    }

    /** Restores a built-in preset (matched by id) to its shipped defaults. */
    public KrovexTheme resetBuiltin(String builtinId) {
        KrovexTheme fresh = ThemePresets.all().stream()
                .filter(t -> t.id().equals(builtinId))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Unknown builtin id: " + builtinId));
        save(fresh);
        return fresh;
    }

    public KrovexTheme importFrom(Path file) {
        try {
            String json = Files.readString(file, StandardCharsets.UTF_8);
            KrovexTheme imported = ThemeJsonCodec.fromJson(json);
            // Imported themes always get a fresh id so they never collide with an existing one.
            KrovexTheme withNewId = imported.toBuilder()
                    .id(java.util.UUID.randomUUID().toString())
                    .builtin(false)
                    .build();
            save(withNewId);
            return withNewId;
        } catch (IOException e) {
            throw new UncheckedIOException("Could not import theme from " + file, e);
        }
    }

    public void exportTo(KrovexTheme theme, Path destination) {
        try {
            Files.writeString(destination, ThemeJsonCodec.toJson(theme, true), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException("Could not export theme to " + destination, e);
        }
    }

    public String getActiveThemeId() {
        Path pointer = themesDir.resolve(ACTIVE_POINTER_FILE);
        try {
            Map<String, Object> m = Json.parseObject(SafeFiles.read(pointer, false));
            if (m.get("activeThemeId") instanceof String s) return lastActiveId = s;
        } catch (NoSuchFileException e) {
            lastActiveId = null;
        } catch (IOException | RuntimeException e) {     // unreadable pointer file: the theme used so far, never a crash
            String last = lastActiveId;
            if (last != null) return last;
        }
        return defaultTheme.get().id();
    }

    // The active theme is read by the HUD and menus every frame; reading two files each time is wasteful, so it is cached for a moment.
    private volatile KrovexTheme cachedActive;
    private volatile long cachedActiveAt;

    public KrovexTheme getActiveTheme() {
        long now = System.nanoTime();
        KrovexTheme cached = cachedActive;
        if (cached != null && now - cachedActiveAt < 250_000_000L) return cached;
        KrovexTheme fresh = findById(getActiveThemeId()).orElseGet(defaultTheme);
        cachedActive = fresh;
        cachedActiveAt = now;
        return fresh;
    }

    public void setActiveThemeId(String themeId) {
        cachedActive = null;
        lastActiveId = themeId;
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("activeThemeId", themeId);
        SafeFiles.write(themesDir.resolve(ACTIVE_POINTER_FILE), Json.write(m, true));
    }
}
