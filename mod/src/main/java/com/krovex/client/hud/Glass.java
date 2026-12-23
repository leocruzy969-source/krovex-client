package com.krovex.client.hud;

import com.krovex.client.gui.kx.Kx;
import com.krovex.client.gui.kx.KxPaint;
import com.krovex.client.gui.kx.KxPaint.Gradient;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;

import java.awt.Rectangle;
import java.util.List;

/**
 * The HUD redesign's painter (design/hud-redesign/*.dc.html). Every HUD module is laid out in the design's CSS pixels;
 * one design px is half a GUI px times the module's scale, so at GUI scale 2 and 100% the HUD is pixel-for-pixel the
 * design. Shapes go through the menu toolkit's cached rasters (one texture per distinct shape, drawn as one quad), so
 * nothing is allocated or rasterised per frame once a module has been seen. Colours here are RAW: the HUD accent has
 * already been matched to the menu theme (Features.themeAccent), so the menu's own colour transform is never applied.
 */
final class Glass {
    private Glass() {}

    /** HUD text colours of the design: #f5f3f7 and the same at 62%. */
    static int text = 0xFFF5F3F7, dim = 0x9EF5F3F7;
    /** Accent of the module being drawn, and the panel strength from the module's background opacity (0 = no panel). */
    static int accent = 0xFF8A4FFF;
    static float k = 1f;
    /** 0..1: the module sits on something bright (HudContrast), so the no-panel outline goes dark too. */
    static float outlineDark = 0f;
    /** GUI origin and GUI px per design px of the module being drawn (for click areas). */
    static float originX, originY, guiPerDesign = .5f;

    static void theme(com.krovex.theme.KrovexTheme t) {
        accent = t.accentColor() | 0xFF000000;
        text = t.textColor() | 0xFF000000;
        dim = alpha(text, .62f);
        panel = pickedPanel(t);
    }

    /** The panel colour the player picked (Theme page, "HUD panel"), or 0 = the standard dark glass. */
    static int panel = 0;
    private static java.util.Set<Integer> presetPanels;

    /**
     * Presets have always carried a panel colour that was never drawn, so a preset (or a Custom set that still has its
     * preset's panel colour) keeps the standard glass. Only a colour that belongs to no preset was picked by the player.
     */
    static int pickedPanel(com.krovex.theme.KrovexTheme t) {
        if (t.builtin()) return 0;
        if (presetPanels == null) {
            var all = new java.util.HashSet<Integer>();
            for (var p : com.krovex.theme.ThemePresets.all()) all.add(p.panelColor() & 0xFFFFFF);
            presetPanels = all;
        }
        int rgb = t.panelColor() & 0xFFFFFF;
        return presetPanels.contains(rgb) ? 0 : 0xFF000000 | rgb;
    }

    /** The fill of every HUD panel (a touch lighter at the top) at these two strengths. */
    static Gradient panelFill(float top, float bottom) {
        if (panel == 0) return Gradient.of(180, Kx.themed(alpha(0xFF3A3548, top)), Kx.themed(alpha(0xFF1F1A2C, bottom)));
        return Gradient.of(180, alpha(mix(panel, 0xFFFFFFFF, .86f), top), alpha(panel, bottom));
    }

    /** How bright that fill is (0..1), for the text colour (HudContrast). */
    static float panelBrightness() {
        if (panel == 0) return .15f;
        return (.2126f * (panel >> 16 & 255) + .7152f * (panel >> 8 & 255) + .0722f * (panel & 255)) / 255f;
    }

    /** Panel strength for a module: its background opacity, but never so faint that the glass stops reading as glass. */
    static float strength(String moduleId) {
        float o = KrovexHudOverlay.backgroundAlpha(moduleId);
        return o <= 0f ? 0f : .55f + .45f * o;
    }

    /** Places a module of w x h design px at its layout position and runs {@code draw} in design px. */
    /** Preview mode (menu pages): {x, y, scale} in the current Kx design units, or null for the real HUD. */
    static float[] preview;
    static boolean previewMeasure;
    static float lastW, lastH;

    static Rectangle place(DrawContext c, HudElementLayout layout, float w, float h, Runnable draw) {
        if (preview != null) {
            lastW = w;
            lastH = h;
            if (previewMeasure) return new Rectangle(0, 0, Math.round(w), Math.round(h));
            var pm = c.getMatrices();
            pm.pushMatrix();
            try {
                pm.translate(Kx.px(preview[0]), Kx.px(preview[1]));
                pm.scale(preview[2], preview[2]);
                draw.run();
            } finally { pm.popMatrix(); }
            return new Rectangle(0, 0, Math.round(w), Math.round(h));
        }
        int sw = c.getScaledWindowWidth(), sh = c.getScaledWindowHeight();
        float scale = Math.min(layout.scale(), Math.min(sw / (w * .5f), sh / (h * .5f)));
        int gw = (int) Math.ceil(w * .5f * scale), gh = (int) Math.ceil(h * .5f * scale);
        int[] pos = layout.resolvePixelPosition(sw, sh, gw, gh);
        int x = Math.clamp(pos[0], 0, Math.max(0, sw - gw)), y = Math.clamp(pos[1], 0, Math.max(0, sh - gh));
        var m = c.getMatrices();
        m.pushMatrix();
        try {
            m.translate(x, y);
            float gs = (float) MinecraftClient.getInstance().getWindow().getScaleFactor();
            originX = x;
            originY = y;
            guiPerDesign = .5f * scale;
            Kx.beginHud(c, gs * .5f * scale);
            try { draw.run(); } finally { Kx.endOverlay(); }
        } finally {
            m.popMatrix();
        }
        return new Rectangle(x, y, gw, gh);
    }

    /** The GUI rectangle {@link #place} would use for a module of w x h design px, without drawing it (real HUD only). */
    static Rectangle area(DrawContext c, HudElementLayout layout, float w, float h) {
        int sw = c.getScaledWindowWidth(), sh = c.getScaledWindowHeight();
        float scale = Math.min(layout.scale(), Math.min(sw / (w * .5f), sh / (h * .5f)));
        int gw = (int) Math.ceil(w * .5f * scale), gh = (int) Math.ceil(h * .5f * scale);
        int[] pos = layout.resolvePixelPosition(sw, sh, gw, gh);
        return new Rectangle(Math.clamp(pos[0], 0, Math.max(0, sw - gw)), Math.clamp(pos[1], 0, Math.max(0, sh - gh)), gw, gh);
    }

    /** GUI rectangle of a design-px area of the module being drawn (for clicks). */
    static Rectangle gui(float x, float y, float w, float h) {
        return new Rectangle(Math.round(originX + x * guiPerDesign), Math.round(originY + y * guiPerDesign),
                Math.max(1, Math.round(w * guiPerDesign)), Math.max(1, Math.round(h * guiPerDesign)));
    }

    // ------------------------------------------------------------------ shapes

    private static float px(float v) { return Kx.px(v); }

    /** The .g glass: top-lit gradient over a dark translucent fill, 1px light border, inset top light, drop shadow, accent ring. */
    static void panel(float x, float y, float w, float h, float r) {
        r = Math.min(r, Math.min(w, h) / 2);
        if (k <= 0f) {                 // opacity 0: no background at all, but the outline stays
            // a clear light line (reads well over the world with nothing behind it); width and colour: Theme page
            var prefs = com.krovex.client.gui.kx.KxPrefs.get();
            float ow = prefs.hudOutlineWidth / 10f;
            int oc = prefs.hudOutlineTheme ? alpha(accent, .85f) : alpha(mix(0xFF14111C, 0xFFFFFFFF, outlineDark), .5f);
            KxPaint.rrect(Kx.c, px(x), px(y), px(w), px(h), px(r), null, null, Math.max(1f, px(ow)), oc, 0, 0);
            return;
        }
        KxPaint.shadow(Kx.c, px(x), px(y + 10), px(w), px(h), px(r), px(28), alpha(0xFF000000, .38f * k));
        KxPaint.rrect(Kx.c, px(x - 1), px(y - 1), px(w + 2), px(h + 2), px(r + 1), null, null,
                Math.max(1f, px(1)), alpha(accent, .14f * k), 0, 0);
        // linear-gradient(180deg, white .10 -> .03) over rgba(18,13,32,.58), a touch darker since there is no backdrop blur
        KxPaint.rrect(Kx.c, px(x), px(y), px(w), px(h), px(r),
                panelFill(.68f * k, .66f * k), null,
                Math.max(1f, px(1)), alpha(0xFFFFFFFF, .16f * k), alpha(0xFFFFFFFF, .20f * k), 0);
    }

    static void rect(float x, float y, float w, float h, float r, int argb) {
        if ((argb >>> 24) == 0 || w <= 0 || h <= 0) return;
        Kx.rectRaw(x, y, w, h, Math.min(r, Math.min(w, h) / 2), argb);
    }

    static void rect(float x, float y, float w, float h, float r, Gradient g) {
        if (w <= 0 || h <= 0) return;
        Kx.rectRaw(x, y, w, h, Math.min(r, Math.min(w, h) / 2), g);
    }

    /** Rounded box with a gradient fill, a border and an optional inset bottom line (key caps). */
    static void box(float x, float y, float w, float h, float r, Gradient fill, int border, int insetBottom) {
        KxPaint.rrect(Kx.c, px(x), px(y), px(w), px(h), px(Math.min(r, Math.min(w, h) / 2)), fill, null,
                (border >>> 24) == 0 ? 0 : Math.max(1f, px(1)), border, 0, insetBottom);
    }

    static void outline(float x, float y, float w, float h, float r, float t, int argb) {
        KxPaint.rrect(Kx.c, px(x), px(y), px(w), px(h), px(Math.min(r, Math.min(w, h) / 2)), null, null, Math.max(1f, px(t)), argb, 0, 0);
    }

    static void shadow(float x, float y, float w, float h, float r, float blur, int argb) {
        KxPaint.shadow(Kx.c, px(x), px(y), px(w), px(h), px(r), px(blur), argb);
    }

    /** A soft round glow filling the rectangle (the design's blurred accent halos). */
    static void glow(float x, float y, float w, float h, int argb) {
        KxPaint.glow(Kx.c, px(x), px(y), px(w), px(h), argb);
    }

    /** SVG ring: a track and an arc that starts at 12 o'clock, {@code size} outer, {@code stroke} wide. */
    static void ring(float x, float y, float size, float stroke, double fraction, int track, int arc) {
        KxPaint.ring(Kx.c, px(x), px(y), px(size), px(stroke), 1.0, track);
        if (fraction > .002) KxPaint.ring(Kx.c, px(x), px(y), px(size), px(stroke), Math.min(1, fraction), arc);
    }

    /** A filled icon from a 16-unit SVG path (the design's icons), {@code size} px square. */
    static void icon16(String path24, float x, float y, float size, int argb) {
        KxPaint.iconFilled(Kx.c, path24, px(x), px(y), px(size * 1.5f), argb);
    }

    /** A filled icon from a 24-unit SVG path. */
    static void icon24(String path, float x, float y, float size, int argb) {
        KxPaint.iconFilled(Kx.c, path, px(x), px(y), px(size), argb);
    }

    /** A stroked icon from a 24-unit SVG path. */
    static void stroke24(String path, float x, float y, float size, float width, int argb) {
        KxPaint.icon(Kx.c, path, px(x), px(y), px(size), width, argb);
    }

    /** Clips in HUD px; menu previews skip it (the page's own clip is in page units and must not be mixed in). */
    static void clip(float x, float y, float w, float h) { if (preview == null) Kx.clip(x, y, w, h); }
    static void unclip() { if (preview == null) Kx.unclip(); }

    // ------------------------------------------------------------------ text (theme font, raw colours)

    static float w(String s, float size, int weight) { return s == null || s.isEmpty() ? 0 : Kx.textW(s, size, weight); }

    /**
     * Text with its line box (CSS line-height 1) starting at y. Placed the CSS way at every GUI scale (Kx.textRaw css):
     * before, the baseline sat a fixed 8 GUI px down, so values were drawn high in their chips at GUI scale 3-4 and low
     * at GUI scale 2.
     */
    static void text(String s, float x, float y, float size, int weight, int argb) {
        if (s == null || s.isEmpty() || (argb >>> 24) < 4) return;
        Kx.textRaw(s, x, y, size, weight, argb, true);
    }

    /** Text vertically centred on cy. */
    static void mid(String s, float x, float cy, float size, int weight, int argb) { text(s, x, cy - size / 2f, size, weight, argb); }

    static void centre(String s, float cx, float cy, float size, int weight, int argb) { mid(s, cx - w(s, size, weight) / 2f, cy, size, weight, argb); }

    static String fit(String s, float max, float size, int weight) {
        if (s == null) return "";
        if (w(s, size, weight) <= max) return s;
        String e = "…";
        int lo = 0, hi = s.length();
        while (lo < hi) {
            int m = (lo + hi + 1) / 2;
            if (w(s.substring(0, m) + e, size, weight) <= max) lo = m; else hi = m - 1;
        }
        return lo == 0 ? "" : s.substring(0, lo).stripTrailing() + e;
    }

    /** Letter-spaced text (CSS letter-spacing in em). */
    static float spaced(String s, float x, float cy, float size, int weight, int argb, float em) {
        float gap = em * size;
        for (int i = 0; i < s.length(); i++) {
            String ch = s.substring(i, i + 1);
            mid(ch, x, cy, size, weight, argb);
            x += w(ch, size, weight) + gap;
        }
        return x;
    }

    static float spacedW(String s, float size, int weight, float em) {
        float t = 0;
        for (int i = 0; i < s.length(); i++) t += w(s.substring(i, i + 1), size, weight);
        return t + em * size * Math.max(0, s.length() - 1);
    }

    // ------------------------------------------------------------------ colour

    static int alpha(int argb, float a) {
        return Math.round((argb >>> 24) * Math.clamp(a, 0f, 1f)) << 24 | argb & 0xFFFFFF;
    }

    /** CSS color-mix(in srgb, a p%, b). */
    static int mix(int a, int b, float p) {
        int out = 0xFF000000;
        for (int s = 16; s >= 0; s -= 8) {
            int ca = a >> s & 255, cb = b >> s & 255;
            out |= Math.round(ca * p + cb * (1 - p)) << s;
        }
        return out;
    }

    static Gradient grad(double angle, int... colours) { return Gradient.of(angle, colours); }

    /** Rounds a width up so slowly changing numbers do not make a new panel picture every frame. */
    static float quant(float w) { return (float) Math.ceil(w / 2f) * 2f; }

    static final List<String> NONE = List.of();
}
