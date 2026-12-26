package com.krovex.client.features;

import net.fabricmc.loader.api.FabricLoader;

/**
 * Next to some mods a module does nothing, because that mod does the same job first. The menus ask here for the line that
 * says so: a switch that does nothing without a word looks broken.
 */
public final class OtherMods {
    private OtherMods() {}

    /** Why this module does nothing next to a mod that is installed, or "" when nothing is in its way. */
    public static String note(String module) {
        return switch (module) {
            case StretchedRes.ID -> StretchedRes.otherMod().isEmpty() ? "" : StretchedRes.note();
            case Borderless.ID -> Borderless.otherMod() == null ? ""
                    : name(Borderless.otherMod()) + " is installed and makes the borderless window, so this switch does nothing. Use that mod's own fullscreen setting.";
            case com.krovex.client.features.grass.BetterGrass.ID -> !com.krovex.client.features.grass.BetterGrass.taken() ? ""
                    : "Another mod you have installed already joins the grass, so this switch does nothing. Use that mod's own settings.";
            case DynamicLights.ID -> !DynamicLights.taken() ? ""
                    : "Another mod you have installed already lights up the ground around torches, so this switch does nothing. Take that mod out to use this one.";
            case LootBeams.ID -> !LootBeams.taken() ? ""
                    : "Another mod you have installed already draws beams over dropped items, so this switch does nothing. Take that mod out to use this one.";
            case "screenshot-tools" -> !loaded("screencapper") ? ""
                    : "Screencapper is installed: it takes the screenshots and shows its own buttons. Turn off Fast saving in its settings to use these instead.";
            case com.krovex.client.features.skin3d.Skin3D.ID -> !com.krovex.client.features.skin3d.Skin3D.taken() ? ""
                    : "Another mod you have installed already makes the second layer of skins 3D, so this switch does nothing. Take that mod out to use this one.";
            default -> "";
        };
    }

    /** A module's text in the menus: what it does, or why it does nothing here. */
    public static String describe(String module, String description) {
        String note = note(module);
        if (!note.isEmpty()) return note;
        // the module works next to Sodium Extra, but not while that mod's own switches for the same pieces are off
        if (module.equals(BreakParticles.ID) && loaded("sodium-extra")) return description + " No pieces? Turn on Block broken and Block breaking in Sodium Extra.";
        if (module.equals(Freelook.ID) && Freelook.noKey()) return "No key is set, so nothing happens yet. Click the key box and press the key you want to hold. Some servers do not allow Freelook.";
        return description;
    }

    private static boolean loaded(String mod) { return FabricLoader.getInstance().isModLoaded(mod); }

    private static String name(String mod) {
        return FabricLoader.getInstance().getModContainer(mod).map(m -> m.getMetadata().getName()).orElse(mod);
    }
}
