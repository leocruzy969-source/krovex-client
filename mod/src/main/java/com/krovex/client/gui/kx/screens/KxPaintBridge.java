package com.krovex.client.gui.kx.screens;

/** Colour maths for the intro's custom rasters. */
final class KxPaintBridge {
    private KxPaintBridge() {}

    static int lerp(int a, int b, double t) {
        t = Math.max(0, Math.min(1, t));
        int out = 0;
        for (int s = 24; s >= 0; s -= 8) {
            int ca = a >>> s & 255, cb = b >>> s & 255;
            out |= (int) Math.round(ca + (cb - ca) * t) << s;
        }
        return out;
    }
}
