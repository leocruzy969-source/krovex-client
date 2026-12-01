package com.krovex.client.gui.kx;

import com.krovex.client.KrovexClientMod;
import com.krovex.client.KrovexConfigPaths;
import com.krovex.client.hud.HudProfile;
import com.krovex.theme.json.Json;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Settings profiles (the Profiles tab). The list and the active profile are the existing HUD profiles
 * (hud-profiles.json: each keeps its own HUD layout, as before); this store adds what else a profile holds: a settings
 * snapshot (modules, keybinds, sky, theme, Color Grading), a description and whether the player made it
 * (settings-profiles.json). Switching saves the current settings into the profile being left, then loads the new one.
 * Max 8; any profile can be deleted while one remains. Updates never delete profiles: this file is only ever written
 * by the player's own actions.
 */
public final class KxProfiles {
    private KxProfiles() {}

    public static final int MAX = 8;
    private static Map<String, Object> data;

    private static Path file() { return KrovexConfigPaths.configDir().resolve("settings-profiles.json"); }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> data() {
        if (data == null) {
            data = new LinkedHashMap<>();
            try {
                if (Files.exists(file())) data = Json.parseObject(Files.readString(file(), StandardCharsets.UTF_8));
            } catch (IOException | RuntimeException ignored) { data = new LinkedHashMap<>(); }
            data.computeIfAbsent("profiles", k -> new LinkedHashMap<String, Object>());
        }
        return data;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> entry(String name) {
        Map<String, Object> all = (Map<String, Object>) data().get("profiles");
        return (Map<String, Object>) all.computeIfAbsent(name, k -> new LinkedHashMap<String, Object>());
    }

    @SuppressWarnings("unchecked")
    private static void forget(String name) { ((Map<String, Object>) data().get("profiles")).remove(name); }

    private static void save() {
        try {
            Files.createDirectories(file().getParent());
            Path tmp = file().resolveSibling("settings-profiles.json.tmp");
            Files.writeString(tmp, Json.write(data(), true), StandardCharsets.UTF_8);
            Files.move(tmp, file(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException ignored) { }
    }

    public static List<HudProfile> all() { return KrovexClientMod.hudProfileStore().all(); }
    public static String active() { return KrovexClientMod.hudProfileStore().active().name(); }

    public static boolean custom(String name) { return Boolean.TRUE.equals(entry(name).get("custom")); }

    public static String desc(String name) {
        if (entry(name).get("desc") instanceof String s) return s;
        return switch (name) {
            case "PvP" -> "Minimal HUD for fights";
            case "Survival" -> "Full info layout";
            case "Recording" -> "Clean screen for clips";
            default -> "Your own layout";
        };
    }

    /** Saves the current settings into the active profile. */
    public static void saveCurrent() {
        entry(active()).put("snapshot", KxSnapshot.capture(active(), false));
        save();
    }

    @SuppressWarnings("unchecked")
    public static void switchTo(String name) {
        if (name.equals(active())) return;
        saveCurrent();
        var hud = KrovexClientMod.hudProfileStore();
        hud.setActive(name);
        if (entry(name).get("snapshot") instanceof Map<?, ?> snap) KxSnapshot.apply((Map<String, Object>) snap);
        Kx.toast("Profile set to " + name);
    }

    public static boolean full() { return all().size() >= MAX; }

    /** A new profile starting from the current settings and HUD layout. */
    public static String create(String base, String desc, Map<String, Object> snapshot, HudProfile layoutFrom) {
        String name = unique(base);
        var hud = KrovexClientMod.hudProfileStore();
        HudProfile p = hud.createProfile(name);
        HudProfile src = layoutFrom != null ? layoutFrom : hud.active();
        for (var e : src.allLayouts().entrySet()) p.putLayout(copy(e.getValue()));
        hud.save();
        Map<String, Object> en = entry(name);
        en.put("custom", true);
        en.put("desc", desc);
        en.put("snapshot", snapshot != null ? snapshot : KxSnapshot.capture(name, false));
        save();
        return name;
    }

    private static com.krovex.client.hud.HudElementLayout copy(com.krovex.client.hud.HudElementLayout l) {
        return com.krovex.client.hud.HudElementLayout.fromMap(l.elementId(), l.toMap());
    }

    @SuppressWarnings("unchecked")
    public static String duplicate(String name) {
        if (name.equals(active())) saveCurrent();
        Object snap = entry(name).get("snapshot");
        var src = KrovexClientMod.hudProfileStore().findByName(name).orElse(null);
        return create(name + " copy", "Copy of " + name, snap instanceof Map<?, ?> m ? new LinkedHashMap<>((Map<String, Object>) m) : null, src);
    }

    /** Deletes a profile (never the last one). Deleting the active one switches to the previous in the list (or first). */
    @SuppressWarnings("unchecked")
    public static String delete(String name) {
        var hud = KrovexClientMod.hudProfileStore();
        List<HudProfile> list = all();
        if (list.size() <= 1) return null;
        int i = 0;
        for (int j = 0; j < list.size(); j++) if (list.get(j).name().equals(name)) i = j;
        boolean wasActive = name.equals(active());
        String next = list.get(i > 0 ? i - 1 : 1).name();
        if (wasActive) {
            hud.setActive(next);
            if (entry(next).get("snapshot") instanceof Map<?, ?> snap) KxSnapshot.apply((Map<String, Object>) snap);
        }
        hud.deleteProfile(name);
        forget(name);
        save();
        return wasActive ? next : null;
    }

    public static void rename(String from, String to) {
        to = to.strip();
        if (to.isEmpty() || to.equals(from) || KrovexClientMod.hudProfileStore().findByName(to).isPresent()) return;
        var hud = KrovexClientMod.hudProfileStore();
        HudProfile old = hud.findByName(from).orElse(null);
        if (old == null) return;
        boolean wasActive = from.equals(active());
        HudProfile p = hud.createProfile(to);
        for (var e : old.allLayouts().entrySet()) p.putLayout(copy(e.getValue()));
        Map<String, Object> en = entry(from);
        hud.deleteProfile(from);
        forget(from);
        entry(to).putAll(en);
        if (wasActive) hud.setActive(to);
        hud.save();
        save();
    }

    /** Import: never overwrites. Current settings go into the active profile; a NEW profile is made, activated, loaded. */
    public static String importSnapshot(Map<String, Object> snap) {
        String old = active();
        saveCurrent();
        String base = snap.get("name") instanceof String s && !s.isBlank() && !s.equals("My setup") ? s : "Imported setup";
        String name = create(base, "Imported from a share code", snap, null);
        KrovexClientMod.hudProfileStore().setActive(name);
        KxSnapshot.apply(snap);
        Kx.toast("Imported as a new profile. Your old settings are saved in " + old);
        return name;
    }

    private static String unique(String base) {
        var hud = KrovexClientMod.hudProfileStore();
        String name = base;
        for (int n = 2; hud.findByName(name).isPresent(); n++) name = base + " " + n;
        return name;
    }
}
