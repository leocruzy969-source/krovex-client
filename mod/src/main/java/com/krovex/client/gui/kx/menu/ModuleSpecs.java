package com.krovex.client.gui.kx.menu;

import com.krovex.client.KrovexClientMod;
import com.krovex.client.modules.ModuleDefinition;
import com.krovex.client.modules.ModuleState;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.DoubleFunction;

/**
 * Every per-module option, carried over from the old ModuleSettingsScreen (same keys, ranges and defaults, so saved
 * values keep working), plus the design's Scale and Opacity for every HUD module.
 */
public final class ModuleSpecs {
    private ModuleSpecs() {}

    /** Modules drawn on the HUD (they get Scale + Opacity and "Move on HUD"). */
    public static final Set<String> HUD = Set.of("fps-counter", "ping", "player-ping", "coordinates", "keystrokes", "cps-counter",
            "potion-timers", "equipped-item-indicator", "armor-status", "toggle-sprint", "item-counter", "inventory-hud", "clock", "saturation",
            "combo-counter", "totem-pops", "reach-display", "direction-hud", "server-info", "party-hud");
    static final Set<String> PERFORMANCE = Set.of("particle-controls", "background-fps");

    /** The design's three filters (HUD / Visual / Performance) mapped onto the real modules. */
    static String category(ModuleDefinition d) {
        if (HUD.contains(d.id()) || d.id().equals("dynamic-hud") || d.id().equals("keybind-conflicts")) return "HUD";
        if (PERFORMANCE.contains(d.id())) return "Performance";
        return "Visual";
    }

    /** One control on a module's settings page. */
    public sealed interface Control permits Slider, Flag, Setting, Scale, Opacity, Buttons, Conflicts, Choice, Pick, WaypointList, CustomColour {}

    public record Slider(String label, String key, double min, double max, double def, double step, DoubleFunction<String> fmt) implements Control {}
    public record Flag(String label, String key, boolean def) implements Control {}
    /** The single int "setting" some modules keep (burst limit, attack readiness). */
    public record Setting(String label, int min, int max, int def, int step, boolean onOff) implements Control {}
    public record Scale() implements Control {}
    public record Opacity() implements Control {}
    public record Buttons(String[] labels, Runnable[] actions) implements Control {}
    public record Conflicts() implements Control {}
    /** The waypoints of the world you are in: rename, colour, delete. */
    public record WaypointList() implements Control {}
    /** Pick one of a few named options; stored as the option's index in the module value {@code key}. */
    public record Choice(String label, String key, String[] options) implements Control {}
    /** Like Choice, for many options: the pills wrap onto as many rows as they need under the label. */
    public record Pick(String label, String key, String[] options, int def) implements Control {
        public Pick(String label, String key, String[] options) { this(label, key, options, 0); }
    }
    /**
     * The module's own colour (ModuleColour.KEY, RGB): hue bar + shade bar + hex. Shown only while the module value
     * {@code whenKey} equals {@code whenIndex} (the "Custom" entry of a colour list, or "Colour: Custom").
     * {@code whenKey} null = always shown; {@code label} null = the usual heading; {@code def} = the colour nobody changed yet.
     */
    public record CustomColour(String key, String whenKey, int whenIndex, String label, int def) implements Control {
        public CustomColour(String key, String whenKey, int whenIndex) { this(key, whenKey, whenIndex, null, com.krovex.client.features.ModuleColour.DEF); }
        /** True while the picker should be shown for this module state (an absent value is never the "Custom" entry). */
        public boolean shown(ModuleState s) { return whenKey == null || s != null && whenIndex > 0 && Math.round(s.value(whenKey, 0)) == whenIndex; }
    }

    /** Modules that just use the theme accent: they get "Colour: Theme / Custom" + the picker. */
    public static final Set<String> OWN_COLOUR = Set.of("fps-counter", "ping", "player-ping", "coordinates", "keystrokes", "cps-counter",
            "potion-timers", "equipped-item-indicator", "armor-status", "toggle-sprint", "item-counter", "inventory-hud", "clock", "saturation",
            "combo-counter", "totem-pops", "reach-display", "direction-hud", "server-info", "party-hud",
            "player-outline", "block-outline", "own-nametag", "custom-hotbar", "kill-effects", "totem-effects", "waypoints");

    /** The picker for a list made with ModuleColour.withCustom: shown while the "Custom" entry (last) is picked. */
    public static CustomColour pickerFor(String key, String[] options) {
        return new CustomColour(com.krovex.client.features.ModuleColour.KEY, key, options.length - 1);
    }

    private static String two(double v) { return String.format(Locale.ROOT, "%.2f", v); }
    private static String hour(double v) {
        int m = (int) Math.round(v * 60) % 1440;
        return String.format(Locale.ROOT, "%02d:%02d", m / 60, m % 60);
    }
    public static String pct(double v) { return Math.round(v * 100) + "%"; }
    public static String secs(double v) { return (v == Math.rint(v) ? String.valueOf((int) v) : String.format(Locale.ROOT, "%.1f", v)) + " s"; }

    public static List<Control> controls(String id) { return controls(id, false); }

    /** {@code all} = also the controls that are hidden at the moment because another setting makes them useless. */
    public static List<Control> controls(String id, boolean all) {
        List<Control> l = new ArrayList<>();
        if (HUD.contains(id)) { l.add(new Scale()); l.add(new Opacity()); }
        switch (id) {
            case "player-ping" -> l.add(new Slider("Show for", "duration", 1, 12, 6, .5,
                    v -> (v == Math.rint(v) ? String.valueOf((int) v) : String.format(Locale.ROOT, "%.1f", v)) + " s"));
            case "equipped-item-indicator" -> l.add(new Setting("Show attack readiness", 0, 1, 1, 1, true));
            case "keystrokes" -> l.add(new Choice("Layout", "layout", new String[] {"Compact", "Full"}));
            case "particle-controls" -> {
                l.add(new Flag("Explosion particles", "explosion", true));
                l.add(new Flag("Wind charge particles", "wind", true));
                l.add(new Flag("Mace smash particles", "mace", true));
                l.add(new Flag("Totem particles", "totem", true));
                l.add(new Setting("Burst limit", 32, 256, 128, 32, false));
            }
            case "shulker-preview" -> {
                l.add(new Flag("Colour like the box", "colour", true));
                l.add(new Flag("Chests and other containers too", "others", true));
                l.add(new Flag("Only while holding Shift", "shift", false));
            }
            case "enderchest-preview" -> l.add(new Choice("Show", "mode", new String[] {"Hold a key", "Always"}));
            case "durability-tooltip" -> l.add(new Flag("Also show the percentage", "percent", false));
            case "krovex-badge" -> {
                l.add(new Flag("On name tags above heads", "nametag", true));
                l.add(new Flag("In the Tab list", "tab", true));
            }
            case "map-viewer" -> {
                l.add(new Choice("Show", "mode", new String[] {"While I hold the key", "Always"}));
                l.add(new Slider("Picture size", "size", 32, 192, 64, 8, v -> Math.round(v) + " px"));
            }
            case "clear-view" -> {
                l.add(new Flag("Pumpkin (and other worn overlays)", "pumpkin", true));
                l.add(new Flag("Powder snow frost", "frost", true));
                l.add(new Flag("Portal swirl", "portal", true));
                l.add(new Flag("Green nausea tint", "nausea", true));
                l.add(new Flag("Water over the screen", "water", false));
                l.add(new Flag("Dark screen edges (vignette)", "vignette", false));
                l.add(new Flag("Spyglass frame", "spyglass", false));
            }
            case "low-fire" -> {
                l.add(new Slider("Fire height", "height", 0, 1, .4, .05, v -> v >= .995 ? "Vanilla" : pct(v)));
                l.add(new Slider("Fire opacity", "opacity", .1, 1, .9, .05, ModuleSpecs::pct));
            }
            case "shield-size" -> {
                l.add(new Slider("Shield size", "size", .2, 1.5, .7, .05, v -> pct(v) + (Math.abs(v - 1) < .01 ? " (vanilla)" : "")));
                l.add(new Buttons(new String[] {"Preview in game"}, new Runnable[] {() -> sizePreview(com.krovex.client.features.CombatVisuals.SHIELD, false)}));
            }
            case "totem-size" -> {
                l.add(new Slider("Totem size (in your hand)", "held", .2, 1.5, 1, .05, v -> pct(v) + (Math.abs(v - 1) < .01 ? " (vanilla)" : "")));
                l.add(new Slider("Totem pop size", "size", .1, 1.5, .5, .05, v -> pct(v) + (Math.abs(v - 1) < .01 ? " (vanilla)" : "")));
                l.add(new Buttons(new String[] {"Preview in game", "Test pop"}, new Runnable[] {
                        () -> sizePreview(com.krovex.client.features.CombatVisuals.TOTEM, false),
                        () -> sizePreview(com.krovex.client.features.CombatVisuals.TOTEM, true)}));
            }
            case "skin-totem" -> com.krovex.client.features.SkinTotem.controls(l);
            case "hitboxes" -> {
                l.add(new Pick("Colour", "colour", com.krovex.client.features.CombatVisuals.HITBOX_COLOURS));
                l.add(pickerFor("colour", com.krovex.client.features.CombatVisuals.HITBOX_COLOURS));
                l.add(new Flag("Players", "players", true));
                l.add(new Flag("Mobs and animals", "mobs", true));
                l.add(new Flag("Items, arrows and other things", "other", true));
                l.add(new Flag("Eye line and look direction", "look", false));
            }
            case "clock" -> {
                l.add(new Choice("Format", "format", new String[] {"24-hour", "12-hour"}));
                l.add(new Flag("Show seconds", "seconds", false));
            }
            case "saturation" -> {
                l.add(new Choice("Show", "style", new String[] {"Hunger bar", "HUD chip", "Both"}));
                l.add(new Flag("Chip: also show hunger", "hunger", false));
            }
            case "combo-counter" -> {
                l.add(new Slider("Reset after", "reset", 1, 10, 3, .5, ModuleSpecs::secs));
                l.add(new Flag("Count only hits on players", "players", false));
                l.add(new Flag("Hide when there is no combo", "hidezero", true));
            }
            case "totem-pops" -> {
                l.add(new Slider("Reset after", "reset", 5, 120, 30, 5, ModuleSpecs::secs));
                l.add(new Flag("Show the other player's name", "name", true));
                l.add(new Flag("Hide when nobody has popped", "hidezero", true));
            }
            case "reach-display" -> {
                l.add(new Choice("Decimals", "decimals", new String[] {"1", "2", "3"}));
                l.add(new Slider("Show for", "hold", 1, 10, 3, .5, ModuleSpecs::secs));
                l.add(new Flag("Only hits on players", "players", false));
            }
            case "direction-hud" -> {
                l.add(new Slider("Width", "width", 200, 700, 360, 10, v -> Math.round(v) + " px"));
                l.add(new Flag("Show degrees", "degrees", true));
                l.add(new Flag("Show waypoints on the strip", "waypoints", true));
            }
            case "server-info" -> {
                l.add(new Flag("Server address", "address", true));
                l.add(new Flag("Players online", "players", true));
                l.add(new Flag("TPS estimate", "tps", true));
                l.add(new Flag("Colour TPS by quality", "quality", true));
            }
            case "hit-particles" -> {
                l.add(new Choice("Crit particles", "crit", com.krovex.client.features.HitParticles.MODES));
                l.add(new Choice("Sharpness particles", "sharp", com.krovex.client.features.HitParticles.MODES));
                l.add(new Pick("Own colour", "colour", com.krovex.client.features.HitParticles.COLOURS));
                l.add(pickerFor("colour", com.krovex.client.features.HitParticles.COLOURS));
                l.add(new Slider("Amount", "amount", .5, 5, 1, .5, v -> String.format(Locale.ROOT, "%.1fx", v)));
                l.add(new Flag("Always show sharpness particles on your hits", "always", false));
            }
            case "break-particles" -> {
                l.add(new Slider("Amount", "amount", 0, 3, 1, .1, v -> v < .005 ? "None" : pct(v)));
                l.add(new Pick("Colour", "colour", com.krovex.client.features.BreakParticles.COLOURS));
                l.add(pickerFor("colour", com.krovex.client.features.BreakParticles.COLOURS));
                l.add(new Slider("Size", "size", .5, 2.5, 1, .1, ModuleSpecs::pct));
                l.add(new Flag("Also the particles while mining", "mining", true));
            }
            case "item-names" -> {
                l.add(new Slider("Distance", "range", 4, 32, 12, 1, v -> Math.round(v) + " blocks"));
                l.add(new Flag("Only when looking near it", "looking", false));
                l.add(new Flag("Show the count", "count", true));
                l.add(new Flag("Rarity colour", "rarity", true));
            }
            case "dimension-fog" -> {
                String[] dimNames = {"Overworld", "Nether", "End"};
                String[] cols = com.krovex.client.features.DimensionFog.COLOURS;
                for (int i = 0; i < 3; i++) {
                    String p = com.krovex.client.features.DimensionFog.DIMS[i];
                    l.add(new Slider(dimNames[i] + " fog distance", p + "dist", 0, 2, 1, .05,
                            v -> v < .005 ? "Off" : Math.abs(v - 1) < .005 ? "Vanilla" : pct(v)));
                    l.add(new Pick(dimNames[i] + " fog colour", p + "colour", cols));
                    l.add(new CustomColour(p + "custom", p + "colour", cols.length - 1));
                }
            }
            case "block-overlay" -> {
                l.add(new Pick("Colour", "colour", com.krovex.client.features.CombatVisuals.HITBOX_COLOURS));
                l.add(pickerFor("colour", com.krovex.client.features.CombatVisuals.HITBOX_COLOURS));
                l.add(new Slider("Opacity", "opacity", .05, .8, .3, .05, ModuleSpecs::pct));
            }
            case "item-physics" -> l.add(new Flag("Spin while falling", "spin", true));
            case "motion-controls" -> {
                l.add(new Flag("Turn off camera bob", "bob", true));
                l.add(new Flag("Turn off hand bob", "handbob", true));
                l.add(new Flag("Turn off hurt shake", "shake", true));
                l.add(new Flag("Turn off sprint FOV stretch", "fov", false));
                l.add(new Flag("Turn off portal wobble", "portal", false));
            }
            case "weather-audio" -> {
                l.add(new Slider("Rain volume", "rain", 0, 1, 1, .01, ModuleSpecs::pct));
                l.add(new Slider("Thunder volume", "thunder", 0, 1, 1, .01, ModuleSpecs::pct));
                l.add(new Buttons(new String[] {"Test rain", "Test thunder"}, new Runnable[] {
                        () -> play(net.minecraft.sound.SoundEvents.WEATHER_RAIN),
                        () -> play(net.minecraft.sound.SoundEvents.ENTITY_LIGHTNING_BOLT_THUNDER)}));
            }
            case "dynamic-hud" -> {
                l.add(new Slider("Fade after", "timeout", 1, 30, 5, 1, v -> String.format(Locale.ROOT, "%.0f s idle", v)));
                l.add(new Slider("Fade time", "fade", .1, 3, .6, .1, v -> String.format(Locale.ROOT, "%.1f s", v)));
                l.add(new Slider("Faded opacity", "floor", 0, .6, 0, .01, ModuleSpecs::pct));
            }
            case "puddles" -> {
                l.add(new Slider("Sky brightness", "sky", 0, 1, .35, .01, ModuleSpecs::two));
                l.add(new Slider("Wet reflections", "reflect", 0, 1, .85, .01, ModuleSpecs::two));
                l.add(new Slider("Puddles", "density", 0, 1, .55, .01, ModuleSpecs::two));
                l.add(new Slider("Fog", "haze", 0, 1, 1.0, .01, ModuleSpecs::two));
                l.add(new Slider("Glow", "glow", 0, 1, .65, .01, ModuleSpecs::two));
                l.add(new Flag("Always on (ignore weather)", "always", false));
                com.krovex.client.visuals.StormWeather.controls(l, all);
                l.add(new Flag("Color grade", "grade", true));
                l.add(new Slider("Saturation", "saturation", 0, 2, .65, .01, ModuleSpecs::two));
                l.add(new Slider("Brightness", "brightness", 0, 2, .95, .01, ModuleSpecs::two));
                l.add(new Slider("Contrast", "contrast", 0, 2, 1.05, .01, ModuleSpecs::two));
                l.add(new Slider("Color tint", "tint", 0, 1, .30, .01, ModuleSpecs::two));
            }
            case "background-fps" -> l.add(new Slider("Background cap", "fps", 1, 60, 15, 1, v -> Math.round(v) + " FPS"));
            case "player-outline" -> {
                l.add(new Slider("Outline thickness", "thickness", 1, 8, 4, .1, v -> String.format(Locale.ROOT, "%.1f px", v)));
                l.add(new Flag("Soft glow outline", "softglow", false));
            }
            case "block-outline" -> l.add(new Slider("Outline thickness", "thickness", 1, 10, 4, .1, v -> String.format(Locale.ROOT, "%.1f px", v)));
            case "zoom" -> {
                l.add(new Slider("Zoom level", "level", 1.5, 10, 4, .5, v -> String.format(Locale.ROOT, "%.1fx", v)));
                l.add(new Flag("Smooth zoom", "smooth", true));
                l.add(new Flag("Slower mouse while zoomed", "lowsens", true));
                l.add(new Flag("Cinematic camera while zoomed", "cinematic", false));
            }
            case "crosshair-indicator" -> {
                l.add(new Buttons(new String[] {"Draw your own indicator"}, new Runnable[] {() -> {
                    var mc = net.minecraft.client.MinecraftClient.getInstance();
                    mc.setScreen(new com.krovex.client.gui.kx.screens.KxCrosshairEditor(mc.currentScreen, com.krovex.client.features.Crosshair.INDICATOR));
                }}));
                l.add(new Pick("Shape", "shape", com.krovex.client.features.Crosshair.IND_SHAPES));
                l.add(new Pick("Colour", "colour", com.krovex.client.features.Crosshair.IND_COLOURS));
                l.add(pickerFor("colour", com.krovex.client.features.Crosshair.IND_COLOURS));
                l.add(new Slider("Size", "size", 1, 20, 6, 1, v -> Math.round(v) + " px"));
                l.add(new Slider("Thickness", "thickness", 1, 6, 2, 1, v -> Math.round(v) + " px"));
                l.add(new Slider("Gap", "gap", 0, 12, 3, 1, v -> Math.round(v) + " px"));
                l.add(new Slider("Opacity", "opacity", .1, 1, 1, .05, ModuleSpecs::pct));
                l.add(new Flag("Dark outline", "outline", true));
                l.add(new Flag("Also when aiming at mobs", "mobs", false));
            }
            case "custom-crosshair" -> {
                l.add(new Buttons(new String[] {"Draw your own crosshair"}, new Runnable[] {() -> {
                    var mc = net.minecraft.client.MinecraftClient.getInstance();
                    mc.setScreen(new com.krovex.client.gui.kx.screens.KxCrosshairEditor(mc.currentScreen, com.krovex.client.features.Crosshair.ID));
                }}));
                l.add(new Pick("Shape", "style", com.krovex.client.features.Crosshair.STYLES));
                l.add(new Pick("Colour", "colour", com.krovex.client.features.Crosshair.COLOURS, com.krovex.client.features.Crosshair.DEFAULT_COLOUR));
                l.add(pickerFor("colour", com.krovex.client.features.Crosshair.COLOURS));
                l.add(new Slider("Size", "size", 1, 20, 6, 1, v -> Math.round(v) + " px"));
                l.add(new Slider("Thickness", "thickness", 1, 6, 2, 1, v -> Math.round(v) + " px"));
                l.add(new Slider("Gap", "gap", 0, 12, 3, 1, v -> Math.round(v) + " px"));
                l.add(new Slider("Pixel size (drawn)", "pixel", 1, 6, 2, 1, v -> Math.round(v) + " px"));
                l.add(new Slider("Opacity", "opacity", .2, 1, 1, .05, ModuleSpecs::pct));
                l.add(new Flag("Dark outline", "outline", true));
                l.add(new Flag("Step aside for indicator mods", "giveway", true));
            }
            case "armor-status" -> {
                l.add(new Choice("Layout", "layout", new String[] {"Column", "Row"}));
                l.add(new Choice("Look", "look", new String[] {"Panel", "No background"}));
                l.add(new Choice("Show", "text", new String[] {"Percent", "Numbers", "Bar", "Armor only"}));
                l.add(new Flag("Colour by durability", "tint", true));
                l.add(new Flag("Also show held item", "hand", false));
            }
            case "item-counter" -> {
                l.add(new Choice("Layout", "layout", new String[] {"Row", "Column"}));
                l.add(new Choice("Look", "look", new String[] {"Panel", "No background"}));
                l.add(new Flag("Ender pearls", "pearls", true));
                l.add(new Flag("Wind charges", "wind", true));
                l.add(new Flag("Totems", "totems", true));
                l.add(new Flag("Golden apples", "gapples", true));
                l.add(new Flag("Arrows", "arrows", true));
                l.add(new Flag("Potions", "potions", true));
                l.add(new Flag("Bottles o' enchanting", "xp", false));
                l.add(new Flag("Cobwebs", "cobwebs", false));
                l.add(new Flag("Hide items you have none of", "hidezero", true));
            }
            case "inventory-hud" -> {
                l.add(new Choice("Layout", "layout", new String[] {"3 rows", "Upright"}));
                l.add(new Choice("Look", "look", new String[] {"Panel", "No background", "Slots only"}));
                l.add(new Flag("Hide empty slots", "hideempty", false));
                l.add(new Flag("Hide it while all slots are empty", "hidewhenempty", false));
            }
            case "waypoints" -> {
                l.add(new Buttons(new String[] {"Open waypoints menu", "Add waypoint here", "Delete nearest"}, new Runnable[] {
                        ModuleSpecs::openWaypoints,
                        () -> com.krovex.client.features.Waypoints.addHere(null, false),
                        com.krovex.client.features.Waypoints::deleteNearest}));
                l.add(new WaypointList());
                l.add(new Flag("Death waypoints (mark where you die)", "death", true));
                l.add(new Flag("Show distance", "distance", true));
                l.add(new Slider("Hide farther than", "range", 0, 5000, 0, 50, v -> v <= 0 ? "Never" : Math.round(v) + " m"));
            }
            case "better-tab" -> {
                l.add(new Choice("Look", "look", com.krovex.client.hud.TabList.LOOKS));
                l.add(new Slider("Size", "size", .7, 1.3, 1, .05, ModuleSpecs::pct));
                l.add(new Opacity());
                l.add(new Flag("Ping in ms instead of bars", "ms", true));
                l.add(new Flag("Colour the ping", "colour", true));
            }
            case "scoreboard" -> {
                l.add(new Slider("Size", "scale", .5, 1.5, 1, .05, ModuleSpecs::pct));
                l.add(new Slider("Move up / down", "offset", -150, 150, 0, 2, v -> Math.round(v) + " px"));
                l.add(new Flag("Hide the red numbers", "hidenums", true));
                l.add(new Slider("Background", "bg", 0, 1, 1, .05, ModuleSpecs::pct));
            }
            case "weather-changer" -> l.add(new Pick("Weather", "weather", com.krovex.client.features.WeatherChanger.NAMES));
            case "projectile-trails" -> {
                l.add(new Pick("Trail", "style", com.krovex.client.features.ProjectileTrails.NAMES));
                l.add(new CustomColour(com.krovex.client.features.ModuleColour.KEY, "style", com.krovex.client.features.ProjectileTrails.CUSTOM_STYLE));
                l.add(new Slider("Amount", "amount", .1, 1, 1, .05, ModuleSpecs::pct));
                l.add(new Flag("Only my projectiles", "mine", true));
            }
            case "custom-hotbar" -> {
                l.add(new Slider("Background", "opacity", 0, 1, .6, .05, ModuleSpecs::pct));
                l.add(new Flag("Theme colour on the selected slot", "accent", true));
            }
            case "chat-heads" -> {
                l.add(new Flag("Show the hat layer", "hat", true));
                l.add(new Flag("Also on server messages that name a player", "system", true));
            }
            case "kill-effects" -> {
                l.add(new Pick("Effect", "effect", com.krovex.client.features.KillEffects.NAMES));
                l.add(new Slider("Size", "size", .5, 2.5, 1.25, .05, ModuleSpecs::pct));
                l.add(new Slider("Particles", "amount", .1, 1, 1, .05, ModuleSpecs::pct));
                l.add(new Flag("Big burst at the end", "burst", true));
                l.add(new Flag("Sound with the particle effects", "sound", true));
                l.add(new Buttons(new String[] {"Test effect (closes the menu)"}, new Runnable[] {() -> {
                    var mc = net.minecraft.client.MinecraftClient.getInstance();
                    if (mc.world == null) return;
                    mc.setScreen(null);
                    com.krovex.client.features.KillEffects.test(mc);
                }}));
            }
            case "clean-explosions" -> com.krovex.client.features.CleanExplosions.controls(l);
            case "glint-colour" -> {
                l.add(new Pick("Colour", "colour", com.krovex.client.features.HitColour.NAMES));
                l.add(pickerFor("colour", com.krovex.client.features.HitColour.NAMES));
                l.add(new Slider("Brightness", "strength", .3, 2, 1, .05, ModuleSpecs::pct));
            }
            case "player-animations" -> com.krovex.client.features.PlayerAnims.controls(l);
            case "hand-animations" -> com.krovex.client.features.HandAnims.controls(l);
            case "screen-animations" -> com.krovex.client.features.ScreenAnims.controls(l);
            case "mace-colours" -> com.krovex.client.features.MaceColours.controls(l);
            case "motion-blur" -> l.add(new Slider("Strength", "strength", .05, 1, .5, .05, ModuleSpecs::pct));
            case "time-changer" -> l.add(new Slider("Time of day", "hour", 0, 24, 12, .5, ModuleSpecs::hour));
            case "boss-titles" -> {
                l.add(new Flag("Hide the boss bar", "hidebar", false));
                l.add(new Slider("Boss bar size", "barsize", .5, 1.5, 1, .05, ModuleSpecs::pct));
                l.add(new Slider("Boss bar: move down", "bary", 0, 200, 0, 2, v -> Math.round(v) + " px"));
                l.add(new Flag("Hide titles", "hidetitle", false));
                l.add(new Slider("Title size", "titlesize", .25, 1, .6, .05, ModuleSpecs::pct));
            }
            case "stretched-res" -> {
                l.add(new Pick("Shape", "shape", com.krovex.client.features.StretchedRes.SHAPES, com.krovex.client.features.StretchedRes.DEFAULT));
                l.add(new Slider("Custom shape", "custom", com.krovex.client.features.StretchedRes.MIN, com.krovex.client.features.StretchedRes.MAX,
                        4 / 3.0, .01, com.krovex.client.features.StretchedRes::ratio));
                l.add(new Flag("Stretch my hand too", "hand", false));
            }
            case "freelook" -> {
                l.add(new Flag("Hold the key (off = tap to toggle)", "hold", true));
                l.add(new Flag("Invert up / down", "invert", false));
            }
            case "capes" -> {
                l.add(new Pick("Cape", "cape", com.krovex.client.features.Capes.NAMES));
                l.add(new Flag("Share my cape and see other Krovex players' capes", "online", true));
            }
            case "toggle-sprint" -> {
                l.add(new Flag("Toggle sprint", "sprint", true));
                l.add(new Flag("Toggle sneak", "sneak", false));
                l.add(new Flag("Show label", "label", true));
            }
            case "chat-plus" -> {
                l.add(new Flag("Timestamps", "time", true));
                l.add(new Flag("Seconds in timestamps", "seconds", false));
                l.add(new Flag("Stack repeated messages (x2, x3)", "stack", true));
                l.add(new Flag("New messages fade in", "fade", true));
                l.add(new Flag("Tinted glass background", "tint", true));
                l.add(new Flag("Right-click a message to copy it", "copy", true));
                l.add(new Pick("Remember messages", "remember", com.krovex.client.features.ChatMemory.AMOUNTS, com.krovex.client.features.ChatMemory.DEFAULT));
                l.add(new Flag("Keep after leaving", "keep", true));
                l.add(new Flag("Search with Ctrl + F (Krovex chat)", "search", true));
                l.add(new Flag("Tabs above the chat (Krovex chat)", "tabs", true));
                l.add(new Flag("Hide join and leave messages", "joinleave", false));
                l.add(new Flag("Hide messages with your words", "filter", true));
                l.add(new Flag("Highlight your name and words", "mention", true));
                l.add(new Flag("Soft sound when you are named", "mentionsound", false));
                l.add(new Buttons(new String[] {"Edit the words"}, new Runnable[] {com.krovex.client.gui.deck.DeckChatWordsScreen::open}));
                l.add(new Flag("Symbol button in the chat bar (Krovex chat)", "emoji", true));
                l.add(new Flag("Turn :heart: into the symbol", "names", true));
                l.add(new Flag("Peek at chat while you hold a key (J)", "peek", true));
            }
            case "hit-colour" -> {
                l.add(new Pick("Colour", "colour", com.krovex.client.features.HitColour.NAMES));
                l.add(pickerFor("colour", com.krovex.client.features.HitColour.NAMES));
                l.add(new Slider("Strength", "strength", .2, 1, .7, .05, ModuleSpecs::pct));
            }
            case "screenshot-tools" -> {
                l.add(new Flag("Preview card", "card", true));
                l.add(new Flag("Copy / Open / Delete buttons in chat", "buttons", true));
            }
            case "discord-rpc" -> {
                l.add(new Flag("Show time played", "time", true));
                l.add(new Flag("Show the server address", "server", false));
            }
            case "attack-indicator" -> com.krovex.client.features.AttackIndicator.controls(l);
            case "tier-tagger" -> com.krovex.client.features.TierTagger.controls(l);
            case "inventory-tools" -> com.krovex.client.features.InventoryTools.controls(l);
            case "heart-hunger" -> com.krovex.client.features.HeartColours.controls(l);
            case "tnt-timer" -> com.krovex.client.features.TntTimer.controls(l);
            case "cobweb-outline" -> com.krovex.client.features.CobwebOutline.controls(l);
            case "clear-glass" -> com.krovex.client.features.ClearGlass.controls(l);
            case "dynamic-lights" -> com.krovex.client.features.DynamicLights.controls(l);
            case "loot-beams" -> com.krovex.client.features.LootBeams.controls(l);
            case "sheathed" -> com.krovex.client.features.Sheathed.controls(l);
            case "weapon-skins" -> com.krovex.client.features.WeaponSkins.controls(l);
            case "shield-skins" -> com.krovex.client.features.ShieldSkins.controls(l);
            case "transparent-shield" -> com.krovex.client.features.ClearShield.controls(l);
            case "totem-effects" -> com.krovex.client.features.TotemEffects.controls(l);
            case "3d-skin" -> SkinPreview.controls(l);
            case "better-grass" -> com.krovex.client.features.GrassMenu.controls(l);
            case "streamer-mode" -> com.krovex.client.features.StreamerMode.controls(l);
            default -> { }
        }
        if (OWN_COLOUR.contains(id)) {
            l.add(new Choice("Colour", com.krovex.client.features.ModuleColour.OWN, com.krovex.client.features.ModuleColour.OWN_OPTIONS));
            l.add(new CustomColour(com.krovex.client.features.ModuleColour.KEY, com.krovex.client.features.ModuleColour.OWN, 1));
        }
        return l;
    }

    /** The design's notes under the preview. */
    public static String note(String id) {
        String other = com.krovex.client.features.OtherMods.note(id);
        if (!other.isEmpty()) return other;
        return switch (id) {
            case "attack-indicator" -> com.krovex.client.features.AttackIndicator.NOTE;
            case "mace-colours" -> com.krovex.client.features.MaceColours.NOTE;
            case "tier-tagger" -> com.krovex.client.features.TierTagger.NOTE;
            case "inventory-tools" -> com.krovex.client.features.InventoryTools.NOTE;
            case "heart-hunger" -> com.krovex.client.features.HeartColours.NOTE;
            case "tnt-timer" -> com.krovex.client.features.TntTimer.NOTE;
            case "cobweb-outline" -> com.krovex.client.features.CobwebOutline.NOTE;
            case "clear-glass" -> com.krovex.client.features.ClearGlass.NOTE;
            case "dynamic-lights" -> com.krovex.client.features.DynamicLights.NOTE;
            case "loot-beams" -> com.krovex.client.features.LootBeams.NOTE;
            case "sheathed" -> com.krovex.client.features.Sheathed.NOTE;
            case "weapon-skins" -> com.krovex.client.features.WeaponSkins.NOTE;
            case "shield-skins" -> com.krovex.client.features.ShieldSkins.NOTE;
            case "transparent-shield" -> com.krovex.client.features.ClearShield.NOTE;
            case "totem-effects" -> com.krovex.client.features.TotemEffects.NOTE;
            case "3d-skin" -> SkinPreview.NOTE;
            case "better-grass" -> com.krovex.client.features.GrassMenu.NOTE;
            case "streamer-mode" -> com.krovex.client.features.StreamerMode.NOTE;
            case "player-outline" -> "Colour follows your theme accent. Only your own model is outlined.";
            case "block-outline" -> "Colour follows your theme accent. Restyles the block you are looking at.";
            case "puddles" -> com.krovex.client.visuals.StormWeather.NOTE;
            case "particle-controls" -> "Switch off the particles you don't want to see. Only changes what you see.";
            case "shulker-preview" -> "Works in any inventory screen, also the creative one. The picture replaces the text list of the box's items. Only you see it.";
            case "enderchest-preview" -> "Hold Z (change it in Controls) while hovering an ender chest item, or pick Always. It shows what was in your ender chest the last time you opened one in this world or on this server.";
            case "durability-tooltip" -> "Only you see it. With advanced tooltips (F3+H) on, vanilla's own durability line is used instead.";
            case "krovex-badge" -> "Shows for Krovex players the cape server knows (they share a cosmetic) and that you have been near, and for your Krovex friends, right after their green star.";
            case "clear-view" -> "Only the pictures over your screen are hidden. Freezing, nausea and portals still work the same, and other players see no difference. The green tint only shows when Distortion Effects is turned down in Accessibility. For fire use Low Fire.";
            case "low-fire" -> "Only the fire on your own screen. Other players still see you burning.";
            case "weather-changer" -> "Only what you see changes. The game still plays by the real weather, so a Riptide trident only works in real rain.";
            case "projectile-trails" -> "Pearls, arrows, tridents, wind charges, snowballs and potions. Stuck arrows leave no trail.";
            case "custom-hotbar" -> "Items, numbers and the attack indicator stay as they are. A resource pack hotbar is hidden while this is on.";
            case "chat-heads" -> "Works in the normal chat and the Krovex chat. New messages get a face; ones already in chat stay as they are.";
            case "kill-effects" -> "Plays where a player you hit in the last 5 seconds dies. Only you see and hear it. Each effect is a short show that ends in a burst. For a calmer look lower Particles or switch the big burst off. Lightning always thunders. Test effect plays it four blocks in front of you.";
            case "clean-explosions" -> com.krovex.client.features.CleanExplosions.NOTE;
            case "glint-colour" -> "Recolours the enchantment shine for you only. Resource pack glints keep their pattern and get the new colour.";
            case "player-animations" -> "Krovex players see each other's styles while sharing is on (Cosmetics page). F5 shows you yours. Eating, drinking, maps, boats and riding start as Vanilla.";
            case "hand-animations" -> com.krovex.client.features.HandAnims.NOTE;
            case "screen-animations" -> com.krovex.client.features.ScreenAnims.NOTE;
            case "motion-blur" -> "A light, natural blur along the way you turn, like a camera. Sharp when you stand still. Only the world is blurred. If anything looks wrong, switch it off: nothing else depends on it.";
            case "time-changer" -> "06:00 is sunrise, 12:00 noon, 18:00 sunset, 00:00 midnight. Only what you see changes: the real time keeps running and mobs act on it.";
            case "boss-titles" -> "Titles are the big text in the middle of the screen (and the line under it). The boss bar is the bar at the top.";
            case "totem-pops" -> "Yours on the left, theirs on the right. The other player is the last one you hit. Resets when you die or the fight goes quiet.";
            case "combo-counter" -> "A hit counts when your target visibly takes it. Getting hit, or waiting too long, resets the combo.";
            case "reach-display" -> "Measured from your eyes to the nearest point of the target's hitbox when you hit.";
            case "inventory-hud" -> "The hotbar is not in it. Empty slots can be hidden; items always keep their place. Size and place: HUD Editor.";
            case "party-hud" -> "Shows while you are in a party (Friends page). Here = in your world, yellow = online elsewhere.";
            case "server-info" -> "TPS is an estimate from the time updates the server already sends. 20 is perfect. Nothing is sent to the server.";
            case "hit-particles" -> "Only changes what you see. Own colour is used when a style is set to Own colour.";
            case "break-particles" -> "The pieces when a block breaks, and the small cracks while you mine one. Only changes what you see.";
            case "item-names" -> "Shows the item's name and how many there are. Hidden with F1, like other name tags.";
            case "dimension-fog" -> "0% turns that dimension's fog off, 100% is vanilla. Water, lava, powder snow, blindness and darkness fog stay vanilla. A Krovex sky keeps its own fog colour.";
            case "block-overlay" -> "Works together with Block Outline: that one styles the line, this one fills the block.";
            case "item-physics" -> "Only changes how dropped items look for you.";
            case "shield-size" -> "Only your own first-person view. Blocking still works the same. Preview in game shows it live in your hand.";
            case "totem-size" -> "Two sizes: the totem in your hand, and the one that flies up when a totem saves you. Test pop plays it at your size.";
            case "skin-totem" -> com.krovex.client.features.SkinTotem.NOTE;
            case "hitboxes" -> "Like F3+B, always on while this module is on. Also recolours F3+B.";
            case "small-held-items" -> "Switching it on or off reloads resources once.";
            case "stretched-res" -> com.krovex.client.features.StretchedRes.note();
            case "zoom" -> "Hold the Keybind (U by default) to zoom. Scroll while zooming to zoom further.";
            case "freelook" -> "Hold the Keybind (Left Alt by default) and move the mouse. If a separate Freelook mod uses the same key, only this one answers while it is on.";
            case "crosshair-indicator" -> "Works with or without Custom Crosshair. Replaces the Crosshair Indicator mod's corners while it is on. Drawn is your own drawing (your crosshair's until you draw one for the indicator).";
            case "custom-crosshair" -> "Shown in first person. Vanilla's attack indicator still shows under it. Step aside: when another mod draws its own crosshair picture while you aim at something, yours hides so only that one shows.";
            case "toggle-sprint" -> "If the game's own Sprint: Toggle option is on, that one is used instead.";
            case "chat-plus" -> "Right-click copies the whole message to your clipboard. The chats of your last 5 servers and worlds are kept until you close the game.";
            case "own-nametag" -> "Only you see it. Shown in third person (F5).";
            case "hit-colour" -> "You, other players and mobs, armor included. Only you see it.";
            case "screenshot-tools" -> "F7 turns it on or off. Open chat (T) to click Copy, Open, Delete or Folder after a screenshot.";
            case "discord-rpc" -> "Needs the Discord app open. While on, Essential's own Discord status is switched off (next game start). Medal: turn its Discord status off in Medal's settings.";
            default -> HUD.contains(id) ? "Position is set in the HUD Editor." : "";
        };
    }

    /** Resets a module to its shipped defaults: its values, HUD opacity and scale. (The keybind is reset by the caller.) */
    public static void reset(ModuleDefinition d) {
        var store = KrovexClientMod.moduleStateStore();
        ModuleState fresh = new ModuleState(d.id());
        ModuleState s = store.stateFor(d.id());
        for (Control c : controls(d.id(), true)) {
            switch (c) {
                case Slider sl -> s.setValue(sl.key(), fresh.value(sl.key(), sl.def()));
                case Flag f -> s.setFlag(f.key(), fresh.flag(f.key(), f.def()));
                case Choice ch -> s.setValue(ch.key(), fresh.value(ch.key(), 0));
                case Pick pk -> s.setValue(pk.key(), fresh.value(pk.key(), pk.def()));
                case CustomColour cc -> s.setValue(cc.key(), fresh.value(cc.key(), cc.def()));
                case Setting st -> s.setSetting(fresh.setting(st.def()));
                case Opacity o -> s.setBackgroundOpacity(fresh.backgroundOpacity());
                case Scale sc -> {
                    var profiles = KrovexClientMod.hudProfileStore();
                    profiles.active().layoutFor(d.id()).setScale(new com.krovex.client.hud.HudElementLayout(d.id()).scale());
                    profiles.save();
                }
                default -> { }
            }
        }
        store.save();
    }

    private static void play(net.minecraft.sound.SoundEvent e) {
        var mc = net.minecraft.client.MinecraftClient.getInstance();
        mc.getSoundManager().play(net.minecraft.client.sound.PositionedSoundInstance.ambient(e, 1f, 1f));
    }

    /** Opens the Waypoints menu (list, add with a name, rename, colour, delete); Done goes back here. */
    private static void openWaypoints() {
        var mc = net.minecraft.client.MinecraftClient.getInstance();
        mc.setScreen(new com.krovex.client.gui.kx.screens.KxWaypointsScreen(mc.currentScreen));
    }

    /** Opens the live in-game size preview (needs a world); {@code pop} = play a test totem pop right away. */
    static void openSizePreview(String id, boolean pop) { sizePreview(id, pop); }

    private static void sizePreview(String id, boolean pop) {
        var mc = net.minecraft.client.MinecraftClient.getInstance();
        if (mc.world == null || mc.player == null) {
            com.krovex.client.gui.kx.Kx.toast("Join a world to preview this in game");
            return;
        }
        mc.setScreen(new com.krovex.client.gui.kx.screens.KxSizePreviewScreen(mc.currentScreen, id, pop));
    }
}
