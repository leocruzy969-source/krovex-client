package com.krovex.client.hud;

import com.krovex.client.config.ConfigFiles;
import com.krovex.theme.json.Json;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Persists HUD profiles (and which one is active) to `hud-profiles.json` under the mod's config dir. Words for switching
 * layouts that are not simply the name of a game mode may be a server or a name: they go to `hud-chat-words.json`
 * instead, which Export Modpack leaves out ("chat-words" is on its list of private files).
 */
public final class HudProfileStore {

    public static final String PVP = "PvP";
    public static final String SURVIVAL = "Survival";
    public static final String RECORDING = "Recording";

    private final Path file, wordsFile;
    private final List<HudProfile> profiles = new ArrayList<>();
    private String activeProfileName = PVP;
    private boolean autoLayouts;
    private String autoReturn;
    private String wordsWritten = "{}";

    public HudProfileStore(Path modConfigDir) {
        this.file = modConfigDir.resolve("hud-profiles.json");
        this.wordsFile = modConfigDir.resolve("hud-chat-words.json");
    }

    public void initializeIfNeeded() {
        load();
        if (profiles.isEmpty()) {
            profiles.add(HudProfile.createBuiltin(PVP));
            profiles.add(HudProfile.createBuiltin(SURVIVAL));
            profiles.add(HudProfile.createBuiltin(RECORDING));
            activeProfileName = PVP;
            save();
        } else if (tidy()) {
            save();
        }
    }

    /**
     * Repairs a file written by the old active(), which added a "PvP" profile on every call while the stored active name
     * had no profile: exact copies (same name, same contents) go, other profiles that share a name get a name of their own
     * (everything looks profiles up by name, so only the first was reachable), and the active name points at a profile
     * that exists. Nothing that differs is ever dropped. True when something changed.
     */
    private boolean tidy() {
        boolean changed = false;
        Set<String> names = new HashSet<>();
        for (HudProfile p : profiles) names.add(p.name());
        if (names.size() < profiles.size()) {
            Set<Map<String, Object>> contents = new HashSet<>();
            Set<String> taken = new HashSet<>();
            List<HudProfile> kept = new ArrayList<>();
            for (HudProfile p : profiles) {
                if (!contents.add(contents(p))) continue;
                if (!taken.add(p.name())) {
                    String name = p.name();
                    for (int n = 2; !names.add(name); n++) name = p.name() + " " + n;
                    Map<String, Object> m = p.toMap();
                    m.put("name", name);
                    p = HudProfile.fromMap(m);
                }
                kept.add(p);
            }
            profiles.clear();
            profiles.addAll(kept);
            changed = true;
        }
        if (findByName(activeProfileName).isEmpty()) {
            activeProfileName = fallback().name();
            changed = true;
        }
        return changed;
    }

    /** Everything a profile holds, to compare two; an element at its default place counts the same as one not stored. */
    private static Map<String, Object> contents(HudProfile p) {
        Map<String, Object> m = p.toMap();
        Map<String, Object> elements = new LinkedHashMap<>();
        for (var e : p.allLayouts().entrySet()) {
            Map<String, Object> layout = e.getValue().toMap();
            if (!layout.equals(new HudElementLayout(e.getKey()).toMap())) elements.put(e.getKey(), layout);
        }
        m.put("elements", elements);
        return m;
    }

    /** The profile to use when the active name has none: "PvP", else the first; a new "PvP" only when there is no profile at all. */
    private HudProfile fallback() {
        if (profiles.isEmpty()) profiles.add(HudProfile.createBuiltin(PVP));
        return findByName(PVP).orElseGet(() -> profiles.get(0));
    }

    @SuppressWarnings("unchecked")
    public void load() {
        profiles.clear();
        autoLayouts = false;
        autoReturn = null;
        if (!Files.exists(file)) return;
        try {
            Map<String, Object> root = Json.parseObject(ConfigFiles.readText(file));
            activeProfileName = root.get("activeProfile") instanceof String a ? a : PVP;
            autoLayouts = Boolean.TRUE.equals(root.get("autoLayouts"));
            autoReturn = root.get("autoReturn") instanceof String s ? s : null;
            Object list = root.get("profiles");
            if (list instanceof List<?> l) {
                for (Object o : l) {
                    if (o instanceof Map<?, ?> m) profiles.add(HudProfile.fromMap((Map<String, Object>) m));
                }
            }
        } catch (IOException | RuntimeException e) {   // unreadable file: defaults, never a crash at start-up
            profiles.clear();
            activeProfileName = PVP;
            ConfigFiles.keepBroken(file, e);
        }
        loadWords();
    }

    /** {config: {layout: [words]}}: puts the private words back into their layouts. */
    private void loadWords() {
        wordsWritten = "{}";
        if (!Files.exists(wordsFile)) return;
        try {
            Map<String, Object> root = Json.parseObject(ConfigFiles.readText(wordsFile));
            for (HudProfile p : profiles) {
                if (!(root.get(p.name()) instanceof Map<?, ?> byLayout)) continue;
                for (HudLayout l : p.layouts()) {
                    if (byLayout.get(l.name()) instanceof List<?> words) for (Object w : words) if (w instanceof String s) l.addWord(s);
                }
            }
            wordsWritten = Json.write(privateWords(), true);
        } catch (IOException | RuntimeException e) {
            ConfigFiles.keepBroken(wordsFile, e);
        }
    }

    private Map<String, Object> privateWords() {
        Map<String, Object> root = new LinkedHashMap<>();
        for (HudProfile p : profiles) {
            Map<String, Object> byLayout = new LinkedHashMap<>();
            for (HudLayout l : p.layouts()) {
                List<Object> words = new ArrayList<>();
                for (String w : l.words()) if (!HudLayout.shareable(w)) words.add(w);
                if (!words.isEmpty()) byLayout.put(l.name(), words);
            }
            if (!byLayout.isEmpty()) root.put(p.name(), byLayout);
        }
        return root;
    }

    public void save() {
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("activeProfile", activeProfileName);
        List<Object> list = new ArrayList<>();
        for (HudProfile p : profiles) list.add(p.toMap());
        if (autoLayouts) root.put("autoLayouts", true);
        if (autoReturn != null) root.put("autoReturn", autoReturn);
        root.put("profiles", list);
        ConfigFiles.save(file, Json.write(root, true));
        if (ConfigFiles.leftAlone(file)) return;       // the layouts were not read this run, so neither were their words
        Map<String, Object> words = privateWords();
        String text = Json.write(words, true);
        if (text.equals(wordsWritten) || words.isEmpty() && !Files.exists(wordsFile)) return;
        wordsWritten = text;
        ConfigFiles.save(wordsFile, text);
    }

    /** Switch layouts by the scoreboard title (off unless the player turns it on). */
    public boolean autoLayouts() { return autoLayouts; }

    public void setAutoLayouts(boolean on) {
        if (on == autoLayouts) return;
        autoLayouts = on;
        save();
    }

    /** The layout to go back to after an automatic switch, or null. Stored, so a game closed in between still goes back. */
    public String autoReturn() { return autoReturn; }

    /** Saved with the next {@link #save()}. */
    public void setAutoReturn(String layout) { autoReturn = layout; }

    public List<HudProfile> all() { return List.copyOf(profiles); }

    /** The active profile. Called every frame: when its name has no profile, one is picked and the name repaired, once. */
    public HudProfile active() {
        Optional<HudProfile> found = findByName(activeProfileName);
        if (found.isPresent()) return found.get();
        HudProfile p = fallback();
        activeProfileName = p.name();
        save();
        return p;
    }

    public Optional<HudProfile> findByName(String name) {
        return profiles.stream().filter(p -> p.name().equals(name)).findFirst();
    }

    public void setActive(String name) {
        this.activeProfileName = name;
        save();
    }

    public HudProfile createProfile(String name) {
        HudProfile profile = new HudProfile(name);
        profiles.add(profile);
        save();
        return profile;
    }

    public void deleteProfile(String name) {
        profiles.removeIf(p -> p.name().equals(name));
        if (activeProfileName.equals(name) && !profiles.isEmpty()) {
            activeProfileName = profiles.get(0).name();
        }
        save();
    }
}
