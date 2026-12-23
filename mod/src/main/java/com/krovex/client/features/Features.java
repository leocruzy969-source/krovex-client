package com.krovex.client.features;

import com.krovex.client.KrovexClientMod;
import com.krovex.client.hud.KrovexHudOverlay;

/** Cheap static reads of the module settings, used from mixins and the render loop (no allocation, no file access). */
public final class Features {
    private Features() {}

    private static com.krovex.client.modules.ModuleState state(String id) {
        var store = KrovexClientMod.moduleStateStore();
        return store == null ? null : store.stateFor(id);
    }

    public static boolean on(String id) {
        var s = state(id);
        return s != null && s.enabled();
    }

    public static double value(String id, String key, double fallback) {
        var s = state(id);
        return s == null ? fallback : s.value(key, fallback);
    }

    public static boolean flag(String id, String key, boolean fallback) {
        var s = state(id);
        return s == null ? fallback : s.flag(key, fallback);
    }

    /** The theme accent colour (opaque ARGB), including the RGB wave: the one colour source every Krovex element uses. */
    public static int accent() {
        var store = KrovexClientMod.themeStore();
        int colour = store == null ? 0xFFB04CFF : store.getActiveTheme().accentColor();
        return themeAccent(colour) | 0xFF000000;
    }

    /**
     * A HUD accent colour made to follow the menu theme's accent, so the menu, HUD modules and outlines always match:
     * RGB wave = the travelling colour; a Silver accent (Monochrome, Stealth) = the grey of the Monochrome preset;
     * Nightfall bases = their light accent for purple HUD colours; any other accent = the same hue rotation, saturation
     * and brightness the menu uses (Purple Glass and Black, accent Violet, leave the HUD colour as picked).
     */
    public static int themeAccent(int accent) {
        if (com.krovex.client.gui.MenuStyle.rainbow()) return com.krovex.client.gui.MenuStyle.liveAccent(accent);
        var look = com.krovex.client.gui.kx.Kx.look();
        if (look.sat() == 0) return accent & 0xFF000000 | 0xBFBFBF;
        if (com.krovex.client.gui.kx.Kx.night()) {
            float[] hsb = java.awt.Color.RGBtoHSB(accent >> 16 & 255, accent >> 8 & 255, accent & 255, null);
            return hsb[1] > .12f && hsb[0] * 360f >= 235f && hsb[0] * 360f <= 345f ? com.krovex.client.gui.kx.Kx.accentOnly(accent & 0xFF000000 | 0xA78BFA) : accent;
        }
        if (look.hue() == 0 && look.sat() == 100 && look.bright() == 100) return accent;
        return com.krovex.client.gui.kx.Kx.accentMap(accent, look.hue(), look.sat(), look.bright());
    }

    /**
     * Minecraft's own Hide Lightning Flashes option (also "No flashing" in Krovex Settings > Accessibility). Everything of
     * Krovex that flashes the sky or the screen asks here; there is no second setting.
     */
    public static boolean noFlashing() {
        var mc = net.minecraft.client.MinecraftClient.getInstance();
        return mc != null && mc.options != null && mc.options.getHideLightningFlashes().getValue();
    }

    // ---- Player Outline / Block Outline
    public static boolean playerOutline() { return on("player-outline"); }
    public static boolean blockOutline() { return on("block-outline"); }
    /** Player Outline blur radius in pixels (vanilla's glow is 2). */
    /** True = the "Soft glow outline" look (setting, off by default); false = the crisp thin outline. */
    public static boolean playerOutlineSoft() { return flag("player-outline", "softglow", false); }

    /**
     * What the outline shader is told: the blur radius, negative for the crisp look (the shader reads the sign as the mode).
     * Soft glow: the Thickness slider as the glow reach (never exactly 2.0, which means "vanilla" to the shader).
     */
    public static float playerOutlineRadius() {
        float r = (float) Math.clamp(value("player-outline", "thickness", 4), 1, 8);
        if (playerOutlineSoft()) return Math.abs(r - 2f) < .02f ? 2.03f : r;
        return -Math.max(1.5f, r * .75f);
    }
    /** Player Outline colour: the bright theme accent, or the module's own colour ("Colour: Custom"), at full brightness. */
    public static int playerOutlineColour() {
        return ModuleColour.own("player-outline") ? ModuleColour.bright(0xFF000000 | ModuleColour.custom("player-outline")) : accentBright();
    }
    /** Block Outline line colour: the theme accent, or the module's own colour. */
    public static int blockOutlineColour() { return ModuleColour.accent("block-outline", accent()); }
    /** The accent at full brightness (hue kept): the outline shader keeps only the hue, so this is the colour you see. */
    public static int accentBright() {
        int c = accent();
        int max = Math.max(c >> 16 & 255, Math.max(c >> 8 & 255, c & 255));
        if (max <= 0) return 0xFFFFFFFF;
        float k = 255f / max;
        return 0xFF000000 | Math.min(255, Math.round((c >> 16 & 255) * k)) << 16 | Math.min(255, Math.round((c >> 8 & 255) * k)) << 8 | Math.min(255, Math.round((c & 255) * k));
    }
    /** Block Outline line width in pixels at 1080p (vanilla is about 2.5). */
    public static float blockOutlineWidth() { return (float) Math.clamp(value("block-outline", "thickness", 4), 1, 10); }

    // ---- Motion Controls: each toggle ON means "that motion is switched OFF"
    public static boolean noBob() { return on("motion-controls") && flag("motion-controls", "bob", true); }
    /** First-person hand bob (separate from the camera bob). */
    public static boolean noHandBob() { return on("motion-controls") && flag("motion-controls", "handbob", true); }
    public static boolean noHurtShake() { return on("motion-controls") && flag("motion-controls", "shake", true); }
    public static boolean noSprintFov() { return on("motion-controls") && flag("motion-controls", "fov", false); }
    public static boolean noPortalWobble() { return on("motion-controls") && flag("motion-controls", "portal", false); }

    // ---- Weather Audio: volumes 0..1
    public static float rainVolume() { return on("weather-audio") ? (float) value("weather-audio", "rain", 1.0) : 1f; }
    public static float thunderVolume() { return on("weather-audio") ? (float) value("weather-audio", "thunder", 1.0) : 1f; }

    // ---- Background FPS Limit
    public static boolean limitInBackground() { return on("background-fps"); }
    public static int backgroundFps() { return (int) Math.clamp(Math.round(value("background-fps", "fps", 15)), 1, 120); }
}