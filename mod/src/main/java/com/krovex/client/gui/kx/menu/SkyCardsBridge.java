package com.krovex.client.gui.kx.menu;

import com.krovex.client.gui.kx.KxPaint.Gradient;
import com.krovex.client.sky.SkyPreset;

/** Public access to the sky preview colours for screens outside the menu package. */
public final class SkyCardsBridge {
    private SkyCardsBridge() {}
    public static Gradient gradient(SkyPreset preset) { return SkyCards.gradient(preset); }
    public static void picture(SkyPreset preset, float x, float y, float w, float h, float r) { SkyCards.picture(preset, x, y, w, h, r); }
}
