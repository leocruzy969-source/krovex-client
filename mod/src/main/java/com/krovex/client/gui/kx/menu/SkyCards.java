package com.krovex.client.gui.kx.menu;

import com.krovex.client.gui.kx.KxPaint.Gradient;
import com.krovex.client.sky.SkyPreset;
import com.krovex.client.sky.SkyRenderer;

/**
 * Sky preview pictures. These are pictures of the game world: theme and accent NEVER recolour them (drawn raw).
 * Built from each preset's own preview colours (the same ones the real sky uses), top to horizon.
 */
final class SkyCards {
    private SkyCards() {}

    static Gradient gradient(SkyPreset preset) {
        if (preset == null || preset.isVanilla()) return Gradient.stops(180, new int[] {0xFF78A7FF, 0xFFB8D4FF, 0xFFE6F0FF}, new double[] {0, .7, 1});
        int[] c = SkyRenderer.previewColors(preset.kind());
        if (c == null || c.length == 0) return Gradient.solid(0xFF1E1B4B);
        int[] cs = new int[c.length];
        for (int i = 0; i < c.length; i++) cs[i] = 0xFF000000 | c[i];
        if (cs.length == 1) return Gradient.solid(cs[0]);
        return Gradient.of(180, cs);
    }

    /**
     * A sky card picture: the real preview of the preset (SkyPreviews) cover-fitted into the card, or its colour gradient
     * while the preview is still being made. Never themed.
     */
    static void picture(SkyPreset preset, float x, float y, float w, float h, float r) {
        com.krovex.client.gui.kx.Kx.rectRaw(x, y, w, h, r, gradient(preset));
        net.minecraft.util.Identifier id = com.krovex.client.sky.SkyPreviews.get(preset);
        if (id == null) return;
        float tw = com.krovex.client.sky.SkyPreviews.W, th = com.krovex.client.sky.SkyPreviews.H;
        float s = Math.max(w / tw, h / th), iw = tw * s, ih = th * s;
        com.krovex.client.gui.kx.Kx.clip(x + r * .3f, y + r * .3f, w - r * .6f, h - r * .6f);
        var m = com.krovex.client.gui.kx.Kx.c.getMatrices();
        m.pushMatrix();
        m.translate(com.krovex.client.gui.kx.Kx.px(x + (w - iw) / 2), com.krovex.client.gui.kx.Kx.px(y + (h - ih) / 2));
        m.scale(com.krovex.client.gui.kx.Kx.px(iw) / tw, com.krovex.client.gui.kx.Kx.px(ih) / th);
        com.krovex.client.gui.kx.Kx.c.drawTexture(net.minecraft.client.gl.RenderPipelines.GUI_TEXTURED, id, 0, 0, 0f, 0f, (int) tw, (int) th, (int) tw, (int) th, com.krovex.client.gui.kx.Kx.raw(0xFFFFFFFF));
        m.popMatrix();
        com.krovex.client.gui.kx.Kx.unclip();
    }
}
