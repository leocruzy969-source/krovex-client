package com.krovex.client.features;

/**
 * "My own colour" for modules that draw a colour on screen. The theme colour stays the default everywhere it is the
 * default today; the player can pick any colour instead.
 *
 * <p>Two shapes, one stored colour ({@link #KEY}, RGB in a module value, default {@link #DEF}):
 * <ul>
 * <li>Modules with a colour LIST (Theme, Red, Orange ...): the list gets one entry "Custom" APPENDED at the end
 *     ({@link #withCustom}; saved indices never move). Index {@code names.length - 1} means "use the custom colour".</li>
 * <li>Modules that just use the theme accent (HUD widgets, outlines, nametag ...): a "Colour: Theme / Custom" choice
 *     ({@link #OWN}, 0 = Theme) and {@link #accent(String, int)}.</li>
 * </ul>
 * The menu theme sync and the RGB wave ({@link Features#themeAccent}) only apply while a module is on "Theme".
 */
public final class ModuleColour {
    private ModuleColour() {}

    /** The appended list entry. */
    public static final String CUSTOM = "Custom";
    /** Module value: the custom colour as RGB (no alpha). */
    public static final String KEY = "customcolour";
    /** Module value: 0 = theme colour, 1 = custom colour (modules without a colour list). */
    public static final String OWN = "owncolour";
    public static final String[] OWN_OPTIONS = {"Theme", "Custom"};
    /** Default custom colour: Krovex purple. */
    public static final int DEF = 0x8A4FFF;

    /** {@code names} with "Custom" appended (never reorders: saved indices stay valid). */
    public static String[] withCustom(String... names) {
        String[] out = java.util.Arrays.copyOf(names, names.length + 1);
        out[names.length] = CUSTOM;
        return out;
    }

    /** True when {@code index} is the appended "Custom" entry of a list made by {@link #withCustom}. */
    public static boolean isCustom(String[] names, int index) {
        return names.length > 0 && index == names.length - 1 && CUSTOM.equals(names[names.length - 1]);
    }

    /** The module's custom colour, RGB (no alpha). */
    public static int custom(String moduleId) {
        return (int) Math.round(Features.value(moduleId, KEY, DEF)) & 0xFFFFFF;
    }

    /** True while the module is set to "Custom" (modules without a colour list). */
    public static boolean own(String moduleId) {
        return Math.round(Features.value(moduleId, OWN, 0)) == 1;
    }

    /**
     * The accent a module draws with: its custom colour when it is set to "Custom", otherwise {@code themeAccent}
     * unchanged. The alpha of {@code themeAccent} is kept (opaque when it had none).
     */
    public static int accent(String moduleId, int themeAccent) {
        if (!own(moduleId)) return themeAccent;
        int a = themeAccent >>> 24 == 0 ? 0xFF000000 : themeAccent & 0xFF000000;
        return a | custom(moduleId);
    }

    /** Same colour at full brightness (hue kept), for the outline shader which keeps only the hue. */
    public static int bright(int argb) {
        int max = Math.max(argb >> 16 & 255, Math.max(argb >> 8 & 255, argb & 255));
        if (max <= 0) return 0xFFFFFFFF;
        float k = 255f / max;
        return 0xFF000000 | Math.min(255, Math.round((argb >> 16 & 255) * k)) << 16
                | Math.min(255, Math.round((argb >> 8 & 255) * k)) << 8 | Math.min(255, Math.round((argb & 255) * k));
    }
}
