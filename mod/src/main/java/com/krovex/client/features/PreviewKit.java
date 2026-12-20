package com.krovex.client.features;

import com.krovex.client.gui.kx.Kx;
import org.joml.Matrix3x2fStack;

/** Small shared pieces of the module previews drawn by the feature classes (Kx units in, the game's own HUD look out). */
final class PreviewKit {
    private PreviewKit() {}

    /** The small label in the top left corner of a preview box. */
    static void note(String text, float x, float y) {
        Kx.rect(x + 6, y + 6, Kx.textW(text, 10, 700) + 14, 20, 7, 0xD914101F);
        Kx.textBox(text, x + 13, y + 11, 10, 700, 0xFFFFFFFF);
    }

    /** From here on the matrix has (0, 0) at the Kx point (x, y) and is {@code scale} times as big. Pop it after. */
    static Matrix3x2fStack at(float x, float y, float scale) {
        var m = Kx.c.getMatrices();
        m.pushMatrix();
        m.translate(Kx.px(x), Kx.px(y));
        m.scale(scale, scale);
        return m;
    }

    /** A straight line between two Kx points. */
    static void line(float x1, float y1, float x2, float y2, float width, int argb) {
        float dx = x2 - x1, dy = y2 - y1, len = (float) Math.hypot(dx, dy);
        if (len < .01f) return;
        var m = Kx.c.getMatrices();
        m.pushMatrix();
        m.translate(Kx.px(x1), Kx.px(y1));
        m.rotate((float) Math.atan2(dy, dx));
        Kx.rectRaw(0, -width / 2, len, width, 0, argb);
        m.popMatrix();
    }

    /** Colour a moved toward b by k (RGB, no alpha). */
    static int mix(int a, int b, float k) {
        int r = Math.round((a >> 16 & 255) + ((b >> 16 & 255) - (a >> 16 & 255)) * k);
        int g = Math.round((a >> 8 & 255) + ((b >> 8 & 255) - (a >> 8 & 255)) * k);
        int bl = Math.round((a & 255) + ((b & 255) - (a & 255)) * k);
        return r << 16 | g << 8 | bl;
    }
}
