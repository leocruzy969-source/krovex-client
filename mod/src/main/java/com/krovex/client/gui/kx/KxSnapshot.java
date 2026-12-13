package com.krovex.client.gui.kx;

import com.krovex.client.KrovexClientMod;
import com.krovex.client.features.KeybindConflicts;
import com.krovex.client.hud.HudProfile;
import com.krovex.client.modules.ModuleRegistry;
import com.krovex.client.modules.ModuleState;
import com.krovex.client.visuals.ColorGradeStore;
import com.krovex.theme.json.Json;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Everything a settings profile holds: modules with their options and HUD opacity, Krovex keybinds, sky, menu theme +
 * hue + RGB wave / Bubbly + HUD theme, Color Grading, and (for share codes only) the HUD layout. Never the account,
 * Spotify sign-in, worlds, servers or play stats.
 *
 * Share code format: "KRX1-" + base64(JSON) with {"v":1, "name":..., ...}. Newer versions (KRX2-...) are refused.
 */
public final class KxSnapshot {
    private KxSnapshot() {}

    public static final int VERSION = 1;

    /** The current settings. {@code withHud} adds the active HUD layout (share codes and backup files). */
    public static Map<String, Object> capture(String name, boolean withHud) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("v", VERSION);
        m.put("name", name == null ? "My setup" : name);
        var store = KrovexClientMod.moduleStateStore();
        List<Object> mods = new ArrayList<>();
        for (var d : ModuleRegistry.all()) mods.add(store.stateFor(d.id()).toMap());
        m.put("modules", mods);
        Map<String, Object> keys = new LinkedHashMap<>();
        for (KeyBinding b : KeybindConflicts.ours()) keys.put(b.getId(), b.getBoundKeyTranslationKey());
        m.put("keys", keys);
        var skies = KrovexClientMod.skyPresetStore();
        if (skies != null) {
            Map<String, Object> sky = new LinkedHashMap<>();
            sky.put("enabled", skies.enabled());
            sky.put("active", skies.active().id());
            m.put("sky", sky);
        }
        Map<String, Object> theme = new LinkedHashMap<>();
        KxPrefs p = KxPrefs.get();
        theme.put("menu", p.theme);
        theme.put("hue", p.hue);
        theme.put("outlineWidth", p.hudOutlineWidth);
        theme.put("outlineTheme", p.hudOutlineTheme);
        var music = KrovexClientMod.musicPreferences();
        if (music != null) theme.put("musicBackground", (double) music.hudBackground());
        var style = KrovexClientMod.stylePreference();
        if (style != null) { theme.put("rainbow", style.rainbow()); theme.put("rainbowSpeed", (double) style.rainbowSpeed()); theme.put("bubbly", style.bubbly()); }
        var ts = KrovexClientMod.themeStore();
        if (ts != null) theme.put("hudTheme", ts.getActiveThemeId());
        m.put("theme", theme);
        ColorGradeStore cg = ColorGradeStore.get();
        Map<String, Object> grade = new LinkedHashMap<>();
        grade.put("on", cg.enabled());
        grade.put("saturation", (double) cg.saturation());
        grade.put("contrast", (double) cg.contrast());
        grade.put("warmth", (double) cg.warmth());
        grade.put("shadows", (double) cg.shadows());
        grade.put("brightness", (double) cg.brightness());
        grade.put("tintHue", (double) cg.tintHue());
        grade.put("tint", (double) cg.tint());
        m.put("cg", grade);
        if (withHud) m.put("hud", KrovexClientMod.hudProfileStore().active().toMap());
        return m;
    }

    /** Loads a snapshot into the live settings (and saves every store). The HUD layout is applied only if present. */
    @SuppressWarnings("unchecked")
    public static void apply(Map<String, Object> m) {
        var store = KrovexClientMod.moduleStateStore();
        if (m.get("modules") instanceof List<?> mods) {
            for (Object o : mods) if (o instanceof Map<?, ?> mm) {
                ModuleState s = ModuleState.fromMap((Map<String, Object>) mm);
                if (ModuleRegistry.byId(s.moduleId()) != null) store.put(s);
            }
            store.save();
        }
        if (m.get("keys") instanceof Map<?, ?> keys) {
            boolean changed = false;
            for (KeyBinding b : KeybindConflicts.ours()) {
                if (keys.get(b.getId()) instanceof String k) {
                    try { b.setBoundKey(InputUtil.fromTranslationKey(k)); changed = true; } catch (RuntimeException ignored) { }
                }
            }
            if (changed) { KeyBinding.updateKeysByCode(); net.minecraft.client.MinecraftClient.getInstance().options.write(); }
        }
        var skies = KrovexClientMod.skyPresetStore();
        if (skies != null && m.get("sky") instanceof Map<?, ?> sky) {
            if (sky.get("active") instanceof String id && skies.findById(id).isPresent()) skies.setActive(id);
            if (sky.get("enabled") instanceof Boolean b) skies.setEnabled(b);
            skies.save();
        }
        if (m.get("theme") instanceof Map<?, ?> theme) {
            KxPrefs p = KxPrefs.get();
            if (theme.get("menu") instanceof String t && (t.equals(KxPrefs.PURPLE) || t.equals(KxPrefs.MONO) || t.equals(KxPrefs.CUSTOM))) p.theme = t;
            if (theme.get("hue") instanceof Number h) p.hue = Math.floorMod(h.intValue(), 360);
            if (theme.get("outlineWidth") instanceof Number ow) p.hudOutlineWidth = Math.clamp(ow.intValue(), 10, 60);
            if (theme.get("outlineTheme") instanceof Boolean ot) p.hudOutlineTheme = ot;
            var music = KrovexClientMod.musicPreferences();
            if (music != null && theme.get("musicBackground") instanceof Number mb) {
                music.setHudBackground(mb.floatValue());
                music.save(com.krovex.client.KrovexConfigPaths.musicPreferencesFile());
            }
            p.save();
            var style = KrovexClientMod.stylePreference();
            if (style != null) {
                if (theme.get("rainbow") instanceof Boolean b) style.setRainbow(b);
                if (theme.get("rainbowSpeed") instanceof Number n) style.setRainbowSpeed(n.floatValue());
                if (theme.get("bubbly") instanceof Boolean b) style.setBubbly(b);
                style.save(com.krovex.client.KrovexConfigPaths.stylePreferenceFile());
            }
            var ts = KrovexClientMod.themeStore();
            if (ts != null && theme.get("hudTheme") instanceof String id && ts.findById(id).isPresent()) ts.setActiveThemeId(id);
            com.krovex.client.gui.KrovexFontRegistry.invalidate();
        }
        if (m.get("cg") instanceof Map<?, ?> g) {
            ColorGradeStore cg = ColorGradeStore.get();
            if (g.get("saturation") instanceof Number n) cg.setSaturation(n.floatValue());
            if (g.get("contrast") instanceof Number n) cg.setContrast(n.floatValue());
            if (g.get("warmth") instanceof Number n) cg.setWarmth(n.floatValue());
            if (g.get("shadows") instanceof Number n) cg.setShadows(n.floatValue());
            if (g.get("brightness") instanceof Number n) cg.setBrightness(n.floatValue());
            if (g.get("tintHue") instanceof Number n) cg.setTintHue(n.floatValue());
            if (g.get("tint") instanceof Number n) cg.setTint(n.floatValue());
            if (g.get("on") instanceof Boolean b) cg.setEnabled(b);
            cg.save();
        }
        if (m.get("hud") instanceof Map<?, ?> hud) {
            var profiles = KrovexClientMod.hudProfileStore();
            HudProfile src = HudProfile.fromMap((Map<String, Object>) hud);
            HudProfile dst = profiles.active();
            for (var e : src.allLayouts().entrySet()) dst.putLayout(e.getValue());
            profiles.save();
        }
    }

    // ------------------------------------------------------------------ share codes

    /** Result of reading a code: ok + snapshot, or the design's message. */
    public record Parsed(boolean ok, String msg, Map<String, Object> snap) {}

    public static String encode(Map<String, Object> snap) {
        return "KRX" + VERSION + "-" + Base64.getEncoder().encodeToString(Json.write(snap, false).getBytes(StandardCharsets.UTF_8));
    }

    public static Parsed parse(String text) {
        String t = text == null ? "" : text.replaceAll("\\s+", "");
        if (t.isEmpty()) return new Parsed(false, "Paste a code first.", null);
        var m = java.util.regex.Pattern.compile("^KRX(\\d+)-(.*)$").matcher(t);
        if (!m.matches()) return new Parsed(false, "That is not a Krovex code. It should start with KRX1-.", null);
        try {
            if (Integer.parseInt(m.group(1)) > VERSION)
                return new Parsed(false, "This code was made with a newer Krovex. Update the client, then try again.", null);
        } catch (NumberFormatException e) {
            return new Parsed(false, "That is not a Krovex code. It should start with KRX1-.", null);
        }
        try {
            String json = new String(Base64.getDecoder().decode(m.group(2)), StandardCharsets.UTF_8);
            Map<String, Object> o = Json.parseObject(json);
            if (!(o.get("v") instanceof Number v) || v.intValue() != VERSION || !(o.get("modules") instanceof List<?>)) throw new IllegalArgumentException();
            String name = o.get("name") instanceof String s ? s : "Shared setup";
            return new Parsed(true, "Code is valid: " + name, o);
        } catch (RuntimeException e) {
            return new Parsed(false, "This code is damaged or cut off. Copy it again in full. Nothing was changed.", null);
        }
    }

    /** The design's summary chips: "N options on", "N keybinds", sky, theme. */
    public static List<String> chips(Map<String, Object> o) {
        int on = 0;
        if (o.get("modules") instanceof List<?> l) for (Object x : l) if (x instanceof Map<?, ?> mm && Boolean.TRUE.equals(mm.get("enabled"))) on++;
        int keys = 0;
        if (o.get("keys") instanceof Map<?, ?> k) for (Object v : k.values()) if (v instanceof String s && !s.equals("key.keyboard.unknown")) keys++;
        String sky = "Vanilla sky";
        if (o.get("sky") instanceof Map<?, ?> s && Boolean.TRUE.equals(s.get("enabled")) && s.get("active") instanceof String id) {
            var store = KrovexClientMod.skyPresetStore();
            sky = store == null ? id : store.findById(id).map(p -> p.name()).orElse(id);
        }
        String theme = o.get("theme") instanceof Map<?, ?> t && t.get("menu") instanceof String s ? s : KxPrefs.PURPLE;
        return List.of(on + " options on", keys + " keybinds", sky, theme);
    }
}
