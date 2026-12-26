package com.krovex.client.gui.kx.menu;

import com.krovex.client.KrovexClientMod;
import com.krovex.client.features.KeybindConflicts;
import com.krovex.client.gui.kx.Kx;
import com.krovex.client.gui.kx.KxPrefs;
import com.krovex.client.gui.kx.screens.intro.IntroStyle;
import com.krovex.client.modules.ModuleRegistry;
import com.krovex.client.modules.ModuleState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;

/**
 * Settings > Reset everything (after the standard question): modules and their options, Krovex keybinds, sky, theme and
 * the active profile's HUD layout go back to the shipped defaults. Profiles, play stats and Pack Maker packs stay.
 */
final class ResetAll {
    private ResetAll() {}

    static void run() {
        ModulesPage.forgetOff();
        var store = KrovexClientMod.moduleStateStore();
        for (var d : ModuleRegistry.all()) store.put(new ModuleState(d.id()));
        store.save();
        for (KeyBinding b : KeybindConflicts.ours()) b.setBoundKey(b.getDefaultKey());
        KeyBinding.updateKeysByCode();
        MinecraftClient.getInstance().options.write();
        var skies = KrovexClientMod.skyPresetStore();
        if (skies != null) { skies.setEnabled(false); skies.save(); }
        KxPrefs p = KxPrefs.get();
        p.theme = KxPrefs.NIGHTFALL;
        p.hue = 0;
        p.menuStyle = KxPrefs.STYLE_NEW;
        p.deckAccent = "violet";
        p.deckStrongGlass = false;
        p.deckSidebar = false;
        p.hudFont = "";
        p.hudAdaptiveText = false;
        p.pauseStyle = KxPrefs.STYLE_NEW;
        p.titleStyle = KxPrefs.TITLE_CLASSIC;    // the landscape somebody built for the Scene title stays
        p.introStyle = IntroStyle.DEFAULT;
        p.pauseMedia = true;
        p.pausePerf = true;
        p.pausePlayer = true;
        p.save();
        var esc = KrovexClientMod.escapeMenuSettings();     // the pause choice shows "Vanilla" while this is off
        if (esc != null && !esc.customPauseAppearanceEnabled()) {
            esc.setCustomPauseAppearanceEnabled(true);
            esc.save(com.krovex.client.KrovexConfigPaths.escapeMenuSettingsFile());
        }
        var style = KrovexClientMod.stylePreference();
        if (style != null) {
            style.setRainbow(false);
            style.setBubbly(false);
            style.setRainbowSpeed(1f);
            style.save(com.krovex.client.KrovexConfigPaths.stylePreferenceFile());
        }
        var themes = KrovexClientMod.themeStore();
        if (themes != null) themes.setActiveThemeId(themes.defaultTheme().id());
        com.krovex.client.gui.KrovexFontRegistry.invalidate();
        var hud = KrovexClientMod.hudProfileStore();
        hud.active().resetAll();
        hud.save();
        Kx.toast("Reset to default");
    }
}
