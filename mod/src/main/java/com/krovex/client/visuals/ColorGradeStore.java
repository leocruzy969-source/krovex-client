package com.krovex.client.visuals;

import com.krovex.client.KrovexConfigPaths;
import com.krovex.client.config.ConfigFiles;
import com.krovex.theme.json.Json;

import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Color Grading settings: four sliders (saturation, contrast, warmth, shadows), an on/off switch, and named presets.
 * Natural / Vibrant / Midnight ship built in; everything the player saves is stored next to them in color-grade.json.
 */
public final class ColorGradeStore {
    /** One look. Neutral is 1 / 1 / 0 / 0. */
    public record Look(String name, float saturation, float contrast, float warmth, float shadows) {
        public boolean neutral() { return Math.abs(saturation - 1) < .002f && Math.abs(contrast - 1) < .002f && Math.abs(warmth) < .002f && Math.abs(shadows) < .002f; }
    }

    public static final List<Look> BUILT_IN = List.of(
            new Look("Natural", 1f, 1f, 0f, 0f),
            new Look("Vibrant", 1.4f, 1.1f, .12f, .1f),
            new Look("Midnight", .85f, 1.2f, -.4f, -.3f));

    private static ColorGradeStore instance;

    public static ColorGradeStore get() {
        if (instance == null) instance = load();
        return instance;
    }

    private boolean enabled;                       // shipped default: off (the author's setting)
    private float saturation = 1.3440861f, contrast = 1.1f, warmth = .12f, shadows = .1f;   // the author's sliders, ready for when it is switched on
    private float brightness = 1f, tintHue = 30f, tint = 0f;   // design additions: neutral by default
    private String activePreset = "";
    private final List<Look> saved = new ArrayList<>();

    public boolean enabled() { return enabled; }
    public void setEnabled(boolean v) { enabled = v; }
    public float saturation() { return saturation; }
    public float contrast() { return contrast; }
    public float warmth() { return warmth; }
    public float shadows() { return shadows; }
    public String activePreset() { return activePreset; }
    public float brightness() { return brightness; }
    public float tintHue() { return tintHue; }
    public float tint() { return tint; }
    public void setBrightness(float v) { brightness = Math.clamp(v, .5f, 1.5f); activePreset = ""; }
    public void setTintHue(float v) { tintHue = Math.clamp(v, 0f, 359f); activePreset = ""; }
    public void setTint(float v) { tint = Math.clamp(v, 0f, 1f); activePreset = ""; }
    /** Back to neutral (Reset to default): every slider at its no-change value, switch off. */
    public void resetNeutral() { saturation = 1; contrast = 1; warmth = 0; shadows = 0; brightness = 1; tintHue = 30; tint = 0; activePreset = ""; enabled = false; }

    // the sliders: every change is live on the very next frame (the renderer reads these each frame)
    public void setSaturation(float v) { saturation = Math.clamp(v, 0f, 2f); activePreset = ""; }
    public void setContrast(float v) { contrast = Math.clamp(v, .5f, 1.5f); activePreset = ""; }
    public void setWarmth(float v) { warmth = Math.clamp(v, -1f, 1f); activePreset = ""; }
    public void setShadows(float v) { shadows = Math.clamp(v, -1f, 1f); activePreset = ""; }

    public boolean neutral() { return new Look("", saturation, contrast, warmth, shadows).neutral() && Math.abs(brightness - 1) < .002f && tint < .002f; }

    /** Built-in presets first, then the player's own. */
    public List<Look> presets() {
        List<Look> all = new ArrayList<>(BUILT_IN);
        all.addAll(saved);
        return all;
    }

    public boolean isBuiltIn(String name) { return BUILT_IN.stream().anyMatch(l -> l.name().equalsIgnoreCase(name)); }

    public void apply(Look look) {
        saturation = look.saturation();
        contrast = look.contrast();
        warmth = look.warmth();
        shadows = look.shadows();
        activePreset = look.name();
        enabled = true;
    }

    /** Saves the current sliders under {@code name} (replacing a saved preset of the same name; built-ins cannot be overwritten). */
    public boolean saveCurrentAs(String name) {
        name = name.strip();
        if (name.isEmpty() || isBuiltIn(name)) return false;
        Look look = new Look(name, saturation, contrast, warmth, shadows);
        saved.removeIf(l -> l.name().equalsIgnoreCase(look.name()));
        saved.add(look);
        activePreset = look.name();
        save();
        return true;
    }

    /** The player's own looks, for a config. */
    public List<Object> savedLooks() {
        List<Object> list = new ArrayList<>();
        for (Look look : saved) list.add(toMap(look));
        return list;
    }

    /** Looks from a config: new names are added, a look this PC already has under that name is never changed. */
    public void addLooks(List<?> looks) {
        for (Object o : looks) {
            if (saved.size() >= 100) return;             // a hand-made code must not fill the file
            if (!(o instanceof Map<?, ?> p) || !(p.get("name") instanceof String raw)) continue;
            String name = raw.strip();
            if (name.isEmpty() || name.length() > 60 || presets().stream().anyMatch(l -> l.name().equalsIgnoreCase(name))) continue;
            saved.add(new Look(name, Math.clamp(number(p, "saturation", 1f), 0f, 2f), Math.clamp(number(p, "contrast", 1f), .5f, 1.5f),
                    Math.clamp(number(p, "warmth", 0f), -1f, 1f), Math.clamp(number(p, "shadows", 0f), -1f, 1f)));
        }
    }

    /** Shows {@code name} as the look in use, if the sliders really are that look. */
    public void markPreset(String name) {
        for (Look l : presets()) {
            if (l.name().equals(name) && Math.abs(l.saturation() - saturation) < .002f && Math.abs(l.contrast() - contrast) < .002f
                    && Math.abs(l.warmth() - warmth) < .002f && Math.abs(l.shadows() - shadows) < .002f) { activePreset = name; return; }
        }
    }

    public boolean delete(String name) {
        boolean removed = saved.removeIf(l -> l.name().equalsIgnoreCase(name));
        if (removed) save();
        return removed;
    }

    private static Map<String, Object> toMap(Look l) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("name", l.name());
        m.put("saturation", (double) l.saturation());
        m.put("contrast", (double) l.contrast());
        m.put("warmth", (double) l.warmth());
        m.put("shadows", (double) l.shadows());
        return m;
    }

    public void save() {
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("enabled", enabled);
        root.put("saturation", (double) saturation);
        root.put("contrast", (double) contrast);
        root.put("warmth", (double) warmth);
        root.put("shadows", (double) shadows);
        root.put("brightness", (double) brightness);
        root.put("tintHue", (double) tintHue);
        root.put("tint", (double) tint);
        root.put("activePreset", activePreset);
        List<Object> list = new ArrayList<>();
        for (Look look : saved) list.add(toMap(look));
        root.put("presets", list);
        ConfigFiles.save(KrovexConfigPaths.configDir().resolve("color-grade.json"), Json.write(root, true));
    }

    private static float number(Map<?, ?> m, String key, float fallback) {
        return m.get(key) instanceof Number n ? n.floatValue() : fallback;
    }

    private static ColorGradeStore load() {
        ColorGradeStore store = new ColorGradeStore();
        var file = KrovexConfigPaths.configDir().resolve("color-grade.json");
        if (!Files.exists(file)) return store;
        try {
            Map<String, Object> m = Json.parseObject(ConfigFiles.readText(file));
            store.enabled = Boolean.TRUE.equals(m.get("enabled"));
            store.saturation = Math.clamp(number(m, "saturation", 1f), 0f, 2f);
            store.contrast = Math.clamp(number(m, "contrast", 1f), .5f, 1.5f);
            store.warmth = Math.clamp(number(m, "warmth", 0f), -1f, 1f);
            store.shadows = Math.clamp(number(m, "shadows", 0f), -1f, 1f);
            store.brightness = Math.clamp(number(m, "brightness", 1f), .5f, 1.5f);
            store.tintHue = Math.clamp(number(m, "tintHue", 30f), 0f, 359f);
            store.tint = Math.clamp(number(m, "tint", 0f), 0f, 1f);
            store.activePreset = m.get("activePreset") instanceof String s ? s : "";
            if (m.get("presets") instanceof List<?> list) {
                for (Object o : list) {
                    if (o instanceof Map<?, ?> p && p.get("name") instanceof String name) {
                        store.saved.add(new Look(name, number(p, "saturation", 1f), number(p, "contrast", 1f), number(p, "warmth", 0f), number(p, "shadows", 0f)));
                    }
                }
            }
        } catch (IOException | RuntimeException e) {   // unreadable file: the defaults
            ConfigFiles.keepBroken(file, e);
            return new ColorGradeStore();
        }
        return store;
    }
}