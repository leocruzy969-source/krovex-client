package com.krovex.client.modules;

import java.util.LinkedHashMap;
import java.util.Map;

/** Per-module persisted state: enabled flag, favorite flag, and its rebindable keybind's saved code (if rebound). */
public final class ModuleState {
    /**
     * The shipped defaults for a brand-new install (no modules.json yet): the author's own setup as of 2026-11-24.
     * ONLY values live here, never a saved file. An existing player's modules.json is never changed by these
     * (see {@link #fromMap}: a saved file starts from neutral values, not from these).
     */
    private record Preset(boolean enabled, int opacity, Map<String, Double> values) {}

    private static final Preset NEUTRAL = new Preset(true, 100, Map.of());
    private static final Map<String, Preset> DEFAULTS = Map.ofEntries(
            Map.entry("fps-counter", new Preset(true, 15, Map.of())),
            Map.entry("ping", new Preset(true, 14, Map.of())),
            Map.entry("coordinates", new Preset(false, 100, Map.of())),
            Map.entry("keystrokes", new Preset(false, 29, Map.of())),
            Map.entry("cps-counter", new Preset(true, 54, Map.of())),
            Map.entry("player-ping", new Preset(false, 45, Map.of())),
            Map.entry("potion-timers", new Preset(true, 20, Map.of())),
            Map.entry("equipped-item-indicator", new Preset(false, 30, Map.of())),
            Map.entry("clear-inventory", new Preset(true, 100, Map.of())),
            Map.entry("particle-controls", new Preset(false, 100, Map.of())),
            Map.entry("motion-controls", new Preset(false, 100, Map.of())),
            Map.entry("weather-audio", new Preset(false, 100, Map.of())),
            Map.entry("dynamic-hud", new Preset(false, 100, Map.of())),
            Map.entry("background-fps", new Preset(true, 100, Map.of())),
            Map.entry("small-held-items", new Preset(false, 100, Map.of())),
            Map.entry("discord-rpc", new Preset(true, 100, Map.of())),
            Map.entry("auto-update", new Preset(true, 100, Map.of())),
            Map.entry("zoom", new Preset(true, 100, Map.of())),
            Map.entry("custom-crosshair", new Preset(false, 100, Map.of())),
            Map.entry("armor-status", new Preset(false, 40, Map.of())),
            Map.entry("toggle-sprint", new Preset(false, 40, Map.of())),
            Map.entry("chat-plus", new Preset(true, 100, Map.of())),
            Map.entry("own-nametag", new Preset(false, 100, Map.of())),
            Map.entry("krovex-badge", new Preset(true, 100, Map.of())),
            Map.entry("hit-colour", new Preset(false, 100, Map.of())),
            Map.entry("screenshot-tools", new Preset(false, 100, Map.of())),
            Map.entry("waypoints", new Preset(true, 100, Map.of())),
            Map.entry("item-counter", new Preset(false, 40, Map.of())),
            Map.entry("inventory-hud", new Preset(false, 40, Map.of())),
            Map.entry("better-tab", new Preset(true, 100, Map.of())),
            Map.entry("scoreboard", new Preset(false, 100, Map.of())),
            Map.entry("freelook", new Preset(false, 100, Map.of())),
            Map.entry("stretched-res", new Preset(false, 100, Map.of())),
            Map.entry("time-changer", new Preset(false, 100, Map.of())),
            Map.entry("kill-effects", new Preset(false, 100, Map.of())),
            Map.entry("clean-explosions", new Preset(false, 100, Map.of())),
            Map.entry("weather-changer", new Preset(false, 100, Map.of())),
            Map.entry("projectile-trails", new Preset(false, 100, Map.of())),
            Map.entry("custom-hotbar", new Preset(false, 100, Map.of())),
            Map.entry("chat-heads", new Preset(false, 100, Map.of())),
            Map.entry("crosshair-indicator", new Preset(false, 100, Map.of())),
            Map.entry("glint-colour", new Preset(false, 100, Map.of())),
            Map.entry("player-animations", new Preset(false, 100, Map.of())),
            Map.entry("hand-animations", new Preset(false, 100, Map.of())),
            Map.entry("screen-animations", new Preset(false, 100, Map.of())),
            Map.entry("motion-blur", new Preset(false, 100, Map.of())),
            Map.entry("boss-titles", new Preset(false, 100, Map.of())),
            Map.entry("capes", new Preset(false, 100, Map.of())),
            Map.entry("borderless-fullscreen", new Preset(true, 100, Map.of())),
            Map.entry("low-fire", new Preset(false, 100, Map.of())),
            Map.entry("clear-view", new Preset(false, 100, Map.of())),
            Map.entry("map-viewer", new Preset(false, 100, Map.of())),
            Map.entry("shulker-preview", new Preset(true, 100, Map.of())),
            Map.entry("enderchest-preview", new Preset(false, 100, Map.of())),
            Map.entry("durability-tooltip", new Preset(false, 100, Map.of())),
            Map.entry("shield-size", new Preset(false, 100, Map.of())),
            Map.entry("totem-size", new Preset(false, 100, Map.of())),
            Map.entry("skin-totem", new Preset(false, 100, Map.of())),
            Map.entry("hitboxes", new Preset(false, 100, Map.of())),
            Map.entry("clock", new Preset(false, 40, Map.of())),
            Map.entry("saturation", new Preset(false, 40, Map.of())),
            Map.entry("combo-counter", new Preset(false, 40, Map.of())),
            Map.entry("totem-pops", new Preset(false, 40, Map.of())),
            Map.entry("reach-display", new Preset(false, 40, Map.of())),
            Map.entry("direction-hud", new Preset(false, 40, Map.of())),
            Map.entry("server-info", new Preset(false, 40, Map.of())),
            Map.entry("party-hud", new Preset(false, 40, Map.of())),
            Map.entry("hit-particles", new Preset(false, 100, Map.of())),
            Map.entry("break-particles", new Preset(false, 100, Map.of())),
            Map.entry("item-names", new Preset(false, 100, Map.of())),
            Map.entry("loot-beams", new Preset(false, 100, Map.of())),
            Map.entry("sheathed", new Preset(false, 100, Map.of())),
            Map.entry("weapon-skins", new Preset(false, 100, Map.of())),
            Map.entry("shield-skins", new Preset(false, 100, Map.of())),
            Map.entry("transparent-shield", new Preset(false, 100, Map.of())),
            Map.entry("totem-effects", new Preset(false, 100, Map.of())),
            Map.entry("dynamic-lights", new Preset(false, 100, Map.of())),
            Map.entry("dimension-fog", new Preset(false, 100, Map.of())),
            Map.entry("block-overlay", new Preset(false, 100, Map.of())),
            Map.entry("item-physics", new Preset(false, 100, Map.of())),
            Map.entry("attack-indicator", new Preset(false, 100, Map.of())),
            Map.entry("mace-colours", new Preset(false, 100, Map.of())),
            Map.entry("tier-tagger", new Preset(false, 100, Map.of())),
            Map.entry("inventory-tools", new Preset(false, 100, Map.of())),
            Map.entry("heart-hunger", new Preset(false, 100, Map.of())),
            Map.entry("tnt-timer", new Preset(false, 100, Map.of())),
            Map.entry("cobweb-outline", new Preset(false, 100, Map.of())),
            Map.entry("clear-glass", new Preset(false, 100, Map.of())),
            Map.entry("3d-skin", new Preset(false, 100, Map.of())),
            Map.entry("better-grass", new Preset(false, 100, Map.of())),
            Map.entry("streamer-mode", new Preset(false, 100, Map.of())),
            Map.entry("puddles", new Preset(false, 100, Map.ofEntries(
                    Map.entry("reflect", 1.0), Map.entry("rain", 0.0), Map.entry("always", 1.0),
                    Map.entry("glow", 0.6609195402298851), Map.entry("grade", 1.0),
                    Map.entry("saturation", 1.0459770114942528), Map.entry("brightness", 1.0114942528735633),
                    Map.entry("contrast", 1.0459770114942528), Map.entry("tint", 0.3505747126436782),
                    Map.entry("sky", 0.45977011494252873), Map.entry("density", 0.6781609195402298),
                    Map.entry("haze", 0.8793103448275862)))),
            Map.entry("player-outline", new Preset(false, 100, Map.of("thickness", 5.022988505747126, "softglow", 0.0))),
            Map.entry("block-outline", new Preset(true, 100, Map.of("thickness", 7.982758620689655))));

    private final String moduleId;
    private boolean enabled;
    private boolean favorite;
    private Integer setting;
    private Integer customKeyCode; // null = use the module's shipped default binding
    private int backgroundOpacity = 100;   // HUD widgets: 0 = no background panel, 100 = fully solid

    public ModuleState(String moduleId) {
        this.moduleId = moduleId;
        Preset preset = DEFAULTS.getOrDefault(moduleId, NEUTRAL);
        this.enabled = preset.enabled();
        this.backgroundOpacity = preset.opacity();
        values.putAll(preset.values());
    }

    /**
     * A module that is new to an install that already has a modules.json (an update added the module): it gets the
     * old placeholder behaviour (on, except the modules that were always opt-in), never the shipped defaults above,
     * so updating never switches something on for someone who set up their own client.
     */
    public static ModuleState forExistingInstall(String moduleId) {
        ModuleState s = new ModuleState(moduleId);
        s.enabled = !java.util.Set.of("coordinates", "motion-controls", "player-outline", "block-outline", "small-held-items",
                "custom-crosshair", "armor-status", "toggle-sprint", "own-nametag", "hit-colour", "item-counter", "inventory-hud", "scoreboard", "freelook", "capes", "screenshot-tools",
                "low-fire", "shield-size", "totem-size", "skin-totem", "hitboxes", "clock", "saturation",
                "combo-counter", "totem-pops", "reach-display", "direction-hud", "server-info", "party-hud", "hit-particles", "break-particles", "item-names", "loot-beams", "sheathed", "weapon-skins", "shield-skins", "transparent-shield", "totem-effects", "dynamic-lights", "dimension-fog", "block-overlay", "item-physics",
                "time-changer", "boss-titles", "kill-effects", "clean-explosions", "glint-colour", "motion-blur", "player-animations", "hand-animations", "screen-animations",
                "weather-changer", "projectile-trails", "custom-hotbar", "chat-heads", "crosshair-indicator", "clear-view", "map-viewer", "enderchest-preview", "durability-tooltip",
                "attack-indicator", "mace-colours", "tier-tagger", "inventory-tools", "heart-hunger", "tnt-timer", "cobweb-outline", "clear-glass", "3d-skin", "better-grass", "streamer-mode", "stretched-res").contains(moduleId);
        s.backgroundOpacity = 100;
        s.values.clear();
        return s;
    }

    public String moduleId() { return moduleId; }
    /** A module a settings preview has switched on for as long as it is on screen; never saved. */
    public static volatile String previewForced;

    /** On for the game: the player's switch, or a preview showing it. */
    public boolean enabled() { return enabled || moduleId.equals(previewForced); }
    /** The player's own switch (what menus show). */
    public boolean switchedOn() { return enabled; }
    public void setEnabled(boolean v) { this.enabled = v; }
    public boolean favorite() { return favorite; }
    public void setFavorite(boolean v) { this.favorite = v; }
    public Integer customKeyCode() { return customKeyCode; }
    public void setCustomKeyCode(Integer v) { this.customKeyCode = v; }

    public int backgroundOpacity() { return backgroundOpacity; }
    public void setBackgroundOpacity(int percent) { this.backgroundOpacity = Math.max(0, Math.min(100, percent)); }
    public boolean transparent() { return backgroundOpacity <= 0; }

    private final Map<String, Double> values = new LinkedHashMap<>();

    /** Extra named settings for modules with more than one (sliders, toggles stored as 0/1). */
    public double value(String key, double fallback) { Double v = values.get(key); return v == null ? fallback : v; }
    public boolean flag(String key, boolean fallback) { return value(key, fallback ? 1 : 0) >= .5; }
    public void setValue(String key, double v) { if (Double.isFinite(v)) values.put(key, v); }
    public void setFlag(String key, boolean v) { values.put(key, v ? 1.0 : 0.0); }

    public int setting(int fallback) { return setting == null ? fallback : setting; }
    public void setSetting(int value) { setting = value; }

    public Map<String, Object> toMap() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("moduleId", moduleId);
        m.put("enabled", enabled);
        m.put("favorite", favorite);
        if (backgroundOpacity != 100) m.put("opacity", (long) backgroundOpacity);
        if (setting != null) m.put("setting", setting.longValue());
        if (customKeyCode != null) m.put("customKeyCode", (long) (int) customKeyCode);
        if (!values.isEmpty()) m.put("values", new LinkedHashMap<String, Object>(values));
        return m;
    }

    public static ModuleState fromMap(Map<String, Object> m) {
        ModuleState s = new ModuleState((String) m.get("moduleId"));
        // A saved file always wins completely: start from neutral values so the shipped defaults above never leak into
        // an existing player's setup (toMap omits opacity 100 and empty values, so "absent" means "neutral" here)
        s.backgroundOpacity = 100;
        s.values.clear();
        if (m.get("enabled") instanceof Boolean enabled) s.enabled = enabled;
        if (m.get("setting") instanceof Number value) s.setting = value.intValue();
        s.favorite = m.get("favorite") instanceof Boolean b && b;
        if (m.get("opacity") instanceof Number o) s.backgroundOpacity = Math.max(0, Math.min(100, o.intValue()));
        else if (m.get("transparent") instanceof Boolean t && t) s.backgroundOpacity = 0;   // saved by the old Solid/Transparent switch
        s.customKeyCode = m.get("customKeyCode") instanceof Number n ? n.intValue() : null;
        if (m.get("values") instanceof Map<?, ?> saved) {
            for (var e : saved.entrySet()) if (e.getKey() instanceof String k && e.getValue() instanceof Number n) s.setValue(k, n.doubleValue());
        }
        return s;
    }
}
