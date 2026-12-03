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
            "potion-timers", "equipped-item-indicator");
    static final Set<String> PERFORMANCE = Set.of("particle-controls", "background-fps");

    /** The design's three filters (HUD / Visual / Performance) mapped onto the real modules. */
    static String category(ModuleDefinition d) {
        if (HUD.contains(d.id()) || d.id().equals("dynamic-hud") || d.id().equals("keybind-conflicts")) return "HUD";
        if (PERFORMANCE.contains(d.id())) return "Performance";
        return "Visual";
    }

    /** One control on a module's settings page. */
    sealed interface Control permits Slider, Flag, Setting, Scale, Opacity, Buttons, Conflicts, Choice {}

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
