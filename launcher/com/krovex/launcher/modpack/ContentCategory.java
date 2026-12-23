package com.krovex.launcher.modpack;

/**
 * What an export can include. Recreated from the shipped class (same names, labels and order) with two changes:
 * Krovex Settings is now on by default, and WORLDS (the instance's saves, off by default) was appended at the END
 * so the ordinals of the older constants stay the same.
 */
public enum ContentCategory {
    MODS("Mods", true),
    TEXTURE_PACKS("Texture Packs", true),
    SHADERS("Shaders", false),
    MOD_CONFIGS("Mod Configs/Data", false),
    GAME_OPTIONS("Game Options", false),
    KEYBINDS("Keybinds", false),
    KROVEX_SETTINGS("Krovex Settings", true),
    WORLDS("Worlds", false);

    public final String label;
    public final boolean preselected;

    ContentCategory(String label, boolean preselected) {
        this.label = label;
        this.preselected = preselected;
    }
}
