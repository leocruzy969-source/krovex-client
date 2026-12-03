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
final class ModuleSpecs {
    private ModuleSpecs() {}

    /** Modules drawn on the HUD (they get Scale + Opacity and "Move on HUD"). */
    static final Set<String> HUD = Set.of("fps-counter", "ping", "player-ping", "coordinates", "keystrokes", "cps-counter",
            "potion-timers", "equipped-item-indicator", "armor-status", "toggle-sprint", "item-counter");
    static final Set<String> PERFORMANCE = Set.of("particle-controls", "background-fps");

    /** The design's three filters (HUD / Visual / Performance) mapped onto the real modules. */
    static String category(ModuleDefinition d) {
        if (HUD.contains(d.id()) || d.id().equals("dynamic-hud") || d.id().equals("keybind-conflicts")) return "HUD";
        if (PERFORMANCE.contains(d.id())) return "Performance";
        return "Visual";
    }

    /** One control on a module's settings page. */
    sealed interface Control permits Slider, Flag, Setting, Scale, Opacity, Buttons, Conflicts, Choice, Pick {}

    record Slider(String label, String key, double min, double max, double def, double step, DoubleFunction<String> fmt) implements Control {}
    record Flag(String label, String key, boolean def) implements Control {}
    /** The single int "setting" some modules keep (burst limit, attack readiness). */
    record Setting(String label, int min, int max, int def, int step, boolean onOff) implements Control {}
    record Scale() implements Control {}
    record Opacity() implements Control {}
    record Buttons(String[] labels, Runnable[] actions) implements Control {}
    record Conflicts() implements Control {}
    /** Pick one of a few named options; stored as the option's index in the module value {@code key}. */
    record Choice(String label, String key, String[] options) implements Control {}
    /** Like Choice, for many options: the pills wrap onto as many rows as they need under the label. */
    record Pick(String label, String key, String[] options) implements Control {}

    private static String two(double v) { return String.format(Locale.ROOT, "%.2f", v); }
    private static String pct(double v) { return Math.round(v * 100) + "%"; }

    static List<Control> controls(String id) {
        List<Control> l = new ArrayList<>();
        if (HUD.contains(id)) { l.add(new Scale()); l.add(new Opacity()); }
        switch (id) {
            case "equipped-item-indicator" -> l.add(new Setting("Show attack readiness", 0, 1, 1, 1, true));
            case "keystrokes" -> l.add(new Choice("Layout", "layout", new String[] {"Compact", "Full"}));
            case "particle-controls" -> l.add(new Setting("Burst limit", 32, 256, 128, 32, false));
            case "motion-controls" -> {
                l.add(new Flag("Turn off camera bob", "bob", true));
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
                l.add(new Flag("Rain", "rain", false));
                l.add(new Flag("Always on (ignore weather)", "always", false));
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
            case "keybind-conflicts" -> l.add(new Conflicts());
            case "zoom" -> {
                l.add(new Slider("Zoom level", "level", 1.5, 10, 4, .5, v -> String.format(Locale.ROOT, "%.1fx", v)));
                l.add(new Flag("Smooth zoom", "smooth", true));
                l.add(new Flag("Slower mouse while zoomed", "lowsens", true));
                l.add(new Flag("Cinematic camera while zoomed", "cinematic", false));
            }
            case "custom-crosshair" -> {
                l.add(new Buttons(new String[] {"Draw your own crosshair"}, new Runnable[] {() -> {
                    var mc = net.minecraft.client.MinecraftClient.getInstance();
                    mc.setScreen(new com.krovex.client.gui.kx.screens.KxCrosshairEditor(mc.currentScreen));
                }}));
                l.add(new Pick("Shape", "style", com.krovex.client.features.Crosshair.STYLES));
                l.add(new Pick("Colour", "colour", com.krovex.client.features.Crosshair.COLOURS));
                l.add(new Slider("Size", "size", 1, 20, 6, 1, v -> Math.round(v) + " px"));
                l.add(new Slider("Thickness", "thickness", 1, 6, 2, 1, v -> Math.round(v) + " px"));
                l.add(new Slider("Gap", "gap", 0, 12, 3, 1, v -> Math.round(v) + " px"));
                l.add(new Slider("Pixel size (drawn)", "pixel", 1, 6, 2, 1, v -> Math.round(v) + " px"));
                l.add(new Slider("Opacity", "opacity", .2, 1, 1, .05, ModuleSpecs::pct));
                l.add(new Flag("Dark outline", "outline", true));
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
            case "waypoints" -> {
                l.add(new Buttons(new String[] {"Add waypoint here", "Delete nearest", "Delete all in this world"}, new Runnable[] {
                        () -> com.krovex.client.features.Waypoints.addHere(null, false),
                        com.krovex.client.features.Waypoints::deleteNearest,
                        com.krovex.client.features.Waypoints::clearWorld}));
                l.add(new Flag("Add a Death point when you die", "death", true));
                l.add(new Flag("Show distance", "distance", true));
                l.add(new Slider("Hide farther than", "range", 0, 5000, 0, 50, v -> v <= 0 ? "Never" : Math.round(v) + " m"));
            }
            case "better-tab" -> {
                l.add(new Flag("Ping in ms instead of bars", "ms", true));
                l.add(new Flag("Colour the ping", "colour", true));
            }
            case "scoreboard" -> {
                l.add(new Slider("Size", "scale", .5, 1.5, 1, .05, ModuleSpecs::pct));
                l.add(new Slider("Move up / down", "offset", -150, 150, 0, 2, v -> Math.round(v) + " px"));
                l.add(new Flag("Hide the red numbers", "hidenums", true));
                l.add(new Slider("Background", "bg", 0, 1, 1, .05, ModuleSpecs::pct));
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
            }
            case "hit-colour" -> {
                l.add(new Pick("Colour", "colour", com.krovex.client.features.HitColour.NAMES));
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
            default -> { }
        }
        return l;
    }

    /** The design's notes under the preview. */
    static String note(String id) {
        return switch (id) {
            case "player-outline" -> "Colour follows your theme accent. Only your own model is outlined.";
            case "block-outline" -> "Colour follows your theme accent. Restyles the block you are looking at.";
            case "puddles" -> "Reflections mirror whichever sky preset is active.";
            case "particle-controls" -> "Not a HUD element, so it has no position to edit.";
            case "small-held-items" -> "Switching it on or off reloads resources once.";
            case "zoom" -> "Hold the Keybind (U by default) to zoom. Scroll while zooming to zoom further.";
            case "custom-crosshair" -> "Shown in first person. Vanilla's attack indicator still shows under it.";
            case "toggle-sprint" -> "If the game's own Sprint: Toggle option is on, that one is used instead.";
            case "chat-plus" -> "Right-click copies the whole message to your clipboard.";
            case "own-nametag" -> "Only you see it. Shown in third person (F5).";
            case "hit-colour" -> "Changes the flash on anything you hit, for you only.";
            case "screenshot-tools" -> "Open chat (T) to click Copy, Open, Delete or Folder after a screenshot.";
            case "discord-rpc" -> "Needs the Discord app open. While on, Essential's own Discord status is switched off (next game start). Medal: turn its Discord status off in Medal's settings.";
            default -> HUD.contains(id) ? "Position is set in the HUD Editor." : "";
        };
    }

    /** Resets a module to its shipped defaults: its values, HUD opacity and scale. (The keybind is reset by the caller.) */
    static void reset(ModuleDefinition d) {
        var store = KrovexClientMod.moduleStateStore();
        ModuleState fresh = new ModuleState(d.id());
        ModuleState s = store.stateFor(d.id());
        for (Control c : controls(d.id())) {
            switch (c) {
                case Slider sl -> s.setValue(sl.key(), fresh.value(sl.key(), sl.def()));
                case Flag f -> s.setFlag(f.key(), fresh.flag(f.key(), f.def()));
                case Choice ch -> s.setValue(ch.key(), fresh.value(ch.key(), 0));
                case Pick pk -> s.setValue(pk.key(), fresh.value(pk.key(), 0));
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
}
