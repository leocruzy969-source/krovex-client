package com.krovex.client.gui.kx;

import com.krovex.client.KrovexClientMod;

/** Reads the existing theme effects (RGB wave, Bubbly) that the glass GUI follows. */
public final class KxTheme {
    private KxTheme() {}

    public static boolean rainbow() {
        var s = KrovexClientMod.stylePreference();
        return s != null && s.rainbow();
    }

    public static float rainbowSpeed() {
        var s = KrovexClientMod.stylePreference();
        return s == null ? 1f : Math.max(.25f, s.rainbowSpeed());
    }

    public static boolean bubbly() {
        var s = KrovexClientMod.stylePreference();
        return s != null && s.bubbly();
    }
}
