package com.krovex.client.gui.kx;

import com.krovex.client.KrovexClientMod;
import com.krovex.client.KrovexConfigPaths;
import com.krovex.client.config.ConfigFiles;
import com.krovex.client.hud.HudLayouts;
import com.krovex.client.hud.HudProfile;
import com.krovex.theme.json.Json;

import java.io.IOException;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Settings profiles (the Profiles tab). The list and the active profile are the existing HUD profiles
 * (hud-profiles.json: each keeps its own HUD layouts, one or more); this store adds what else a profile holds: a settings
 * snapshot (modules, keybinds, sky, theme, Color Grading), a description and whether the player made it
 * (settings-profiles.json). Switching saves the current settings into the profile being left, then loads the new one.
 * Max 8; any profile can be deleted while one remains. Updates never delete profiles: this file is only ever written
 * by the player's own actions.
 */
public final class KxProfiles {
    private KxProfiles() {}

    public static final int MAX = 8;
    private static Map<String, Object> data;
    /** The file is there but could not be opened (another program holds it): never save over it, try again later. */
    private static boolean locked;
    private static long triedAt;

    private static Path file() { return KrovexConfigPaths.configDir().resolve("settings-profiles.json"); }

    private static Map<String, Object> data() {
        if (data == null || locked && System.nanoTime() - triedAt > 1_000_000_000L) load();
        return data;
    }

    /** Reads the file. A damaged one is kept as settings-profiles.json.broken; entries that make no sense are skipped. */
    private static void load() {
        triedAt = System.nanoTime();
        locked = false;
        Map<String, Object> read = new LinkedHashMap<>();
        if (Files.exists(file())) {
            try {
                read = Json.parseObject(Files.readString(file(), StandardCharsets.UTF_8));
            } catch (CharacterCodingException | RuntimeException e) {
                ConfigFiles.keepBroken(file(), e);
            } catch (IOException e) {
                locked = true;
            }
        }
        Map<String, Object> good = new LinkedHashMap<>();
        boolean skipped = read.containsKey("profiles") && !(read.get("profiles") instanceof Map<?, ?>);
        if (read.get("profiles") instanceof Map<?, ?> all) {
            for (var e : all.entrySet()) {
                if (e.getValue() instanceof Map<?, ?>) good.put(String.valueOf(e.getKey()), e.getValue());
                else skipped = true;
            }
        }
        if (skipped) ConfigFiles.keepBroken(file(), new IllegalArgumentException("some configs in it are not readable"));
        // what was changed while the file could not be opened goes on top of it
        if (data != null) for (var e : profiles(data).entrySet()) if (e.getValue() instanceof Map<?, ?> m && !m.isEmpty()) good.put(e.getKey(), m);
        read.put("profiles", good);
        data = read;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> profiles(Map<String, Object> root) { return (Map<String, Object>) root.get("profiles"); }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> entry(String name) {
        return (Map<String, Object>) profiles(data()).computeIfAbsent(name, k -> new LinkedHashMap<String, Object>());
    }

    private static void forget(String name) { profiles(data()).remove(name); }

    private static void save() {
        if (locked) load();
        if (locked) return;                           // still held: the changes stay in memory for the next save
        try {
            ConfigFiles.writeAtomic(file(), Json.write(data(), true));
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

    /**
     * What "Share" on a config sends; changes nothing. The active config is the live settings. Any other one is what is
     * stored in it plus its own HUD layout: parts it was saved without (by an older Krovex) stay out of the code, so the
     * receiver keeps their own there. A config that was never used holds only a HUD layout; using it keeps the current
     * settings, so that is what it sends.
     */
    @SuppressWarnings("unchecked")
    public static Map<String, Object> shared(String name) {
        HudProfile layout = KrovexClientMod.hudProfileStore().findByName(name).orElse(null);
        if (layout == null || name.equals(active())) return KxSnapshot.capture(name, true);
        if (entry(name).get("snapshot") instanceof Map<?, ?> snap && snap.get("modules") instanceof List<?>) {
            return KxSnapshot.stored(name, (Map<String, Object>) snap, layout);
        }
        Map<String, Object> m = KxSnapshot.capture(name, false);
        KxSnapshot.putHud(m, layout);
        return m;
    }

    public static void switchTo(String name) { switchTo(name, true); }

    /** Switches config; {@code toast} = the menu note "Config set to" (auto configs show their own game toast). */
    @SuppressWarnings("unchecked")
    public static void switchTo(String name, boolean toast) {
        var hud = KrovexClientMod.hudProfileStore();
        if (name.equals(active()) || hud.findByName(name).isEmpty()) return;
        HudLayouts.leaving();
        saveCurrent();
        hud.setActive(name);
        if (entry(name).get("snapshot") instanceof Map<?, ?> snap) KxSnapshot.apply((Map<String, Object>) snap);
        if (toast) Kx.toast("Config set to " + name);
    }

    public static boolean full() { return all().size() >= MAX; }

    /** A new profile starting from the current settings and HUD layout. */
    public static String create(String base, String desc, Map<String, Object> snapshot, HudProfile layoutFrom) {
        HudLayouts.leaving();
        String name = unique(base);
        var hud = KrovexClientMod.hudProfileStore();
        HudProfile p = hud.createProfile(name);
        HudProfile src = layoutFrom != null ? layoutFrom : hud.active();
        if (src == hud.active()) src.remember(HudLayouts.live());
        p.copyLayoutsFrom(src);
        hud.save();
        Map<String, Object> en = entry(name);
        en.put("custom", true);
        en.put("desc", desc);
        en.put("snapshot", snapshot != null ? snapshot : KxSnapshot.capture(name, false));
        save();
        return name;
    }

    /**
     * "+ New config": a copy of the current settings under a new name, in use from now on; the config you were in keeps
     * those settings too. Nothing is loaded, because what is live is exactly what the new one holds. Returns its name.
     */
    public static String createAndUse(String base, String desc) {
        String old = active();
        String name = create(base, desc, null, null);
        saveCurrent();
        KrovexClientMod.hudProfileStore().setActive(name);
        Kx.toast("Now using " + name + ". Your settings are also saved in " + old);
        return name;
    }

    @SuppressWarnings("unchecked")
    public static String duplicate(String name) {
        HudLayouts.leaving();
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
            HudLayouts.leaving();
            hud.setActive(next);
            if (entry(next).get("snapshot") instanceof Map<?, ?> snap) KxSnapshot.apply((Map<String, Object>) snap);
        }
        hud.deleteProfile(name);
        forget(name);
        save();
        AutoConfigs.deleted(name);
        return wasActive ? next : null;
    }

    /** Returns the name the config has afterwards ({@code from} when the new one is empty or taken). */
    public static String rename(String from, String to) {
        to = to.strip();
        if (to.isEmpty() || to.equals(from) || KrovexClientMod.hudProfileStore().findByName(to).isPresent()) return from;
        var hud = KrovexClientMod.hudProfileStore();
        HudProfile old = hud.findByName(from).orElse(null);
        if (old == null) return from;
        boolean wasActive = from.equals(active());
        HudProfile p = hud.createProfile(to);
        p.copyLayoutsFrom(old);
        com.krovex.client.gui.kx.menu.ModulesPage.offMoved(old, p);
        Map<String, Object> en = entry(from);
        hud.deleteProfile(from);
        forget(from);
        forget(to);                                   // nothing left over from a config that once had this name
        entry(to).putAll(en);
        if (wasActive) hud.setActive(to);
        hud.save();
        save();
        AutoConfigs.renamed(from, to);
        return to;
    }

    /** Import: never overwrites. Current settings go into the active profile; a NEW profile is made, activated, loaded. */
    public static String importSnapshot(Map<String, Object> snap) {
        String old = active();
        HudLayouts.leaving();
        saveCurrent();
        KxSnapshot.keepOwnColours(snap);
        String base = snap.get("name") instanceof String s && !s.isBlank() && !s.equals("My setup") ? s : "Imported config";
        String name = create(base, "Added from a share code", snap, null);
        // a code brings all its layouts or, from before layouts existed, the one HUD: never the ones of the config you were in
        KrovexClientMod.hudProfileStore().findByName(name).ifPresent(HudProfile::onlyMain);
        KrovexClientMod.hudProfileStore().setActive(name);
        try {
            KxSnapshot.apply(snap);
        } catch (RuntimeException e) {                // a damaged or hand-made code: never crash the menu
            org.slf4j.LoggerFactory.getLogger("krovex-client").warn("Krovex: share code could not be applied fully", e);
            Kx.toastFailed("Part of that code could not be used. Your old settings are saved in " + old);
            return name;
        }
        Kx.toast("Added to your configs. Your old settings are saved in " + old);
        return name;
    }

    private static String unique(String base) {
        var hud = KrovexClientMod.hudProfileStore();
        String name = base;
        for (int n = 2; hud.findByName(name).isPresent(); n++) name = base + " " + n;
        return name;
    }
}
