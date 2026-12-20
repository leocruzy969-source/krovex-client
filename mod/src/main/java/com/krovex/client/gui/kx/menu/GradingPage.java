package com.krovex.client.gui.kx.menu;

import com.krovex.client.gui.kx.Kx;
import com.krovex.client.gui.kx.KxPaint.Gradient;
import com.krovex.client.visuals.ColorGradeStore;

import java.util.List;

/**
 * Color Grading (Main.dc.html isCg): live preview + presets on the left, the switch, sliders and Reset on the right.
 * The design's five sliders (Saturation, Brightness, Contrast, Tint colour, Tint strength) plus the two existing ones
 * (Warmth, Shadows) and the saved looks (Natural / Vibrant / Midnight and your own), which the design leaves out.
 * The preview is a picture of the world: the theme never recolours it; only the grade does.
 */
final class GradingPage implements Page {
    private static final Object[][] PRESETS = {{"Neutral", 100, 100, 100, 30, 0}, {"Warm", 115, 102, 105, 30, 35},
            {"Cool", 105, 100, 105, 210, 35}, {"Vivid", 150, 105, 115, 30, 0}, {"Film", 85, 98, 120, 40, 25}};

    @Override
    public void draw(KxMenuScreen menu, float x, float y, float w, float h, float t) {
        ColorGradeStore cg = ColorGradeStore.get();
        float rw = 400, lw = w - rw - 18;
        // ---------------- preview
        Kx.enter(t, .5f, 12, .97f, x + lw / 2, y + h / 2);
        Kx.glass(x, y, lw, h, 22);
        Kx.head("Live preview", x + 18, y + 16, 15, 500, 0xFFFFFFFF);
        Kx.text("How your world is graded", x + 18, y + 38, Kx.sz(13), 500, Kx.SUB);
        float px = x + lw - 18;
        for (int i = PRESETS.length - 1; i >= 0; i--) {
            String n = (String) PRESETS[i][0];
            float bw = Ui.pillW(n);          // the width tabPill draws: less made the pills overlap
            px -= bw;
            if (Ui.tabPill("cg-p-" + n, n, px, y + 16, 36, false)) {
                cg.setSaturation((Integer) PRESETS[i][1] / 100f);
                cg.setBrightness((Integer) PRESETS[i][2] / 100f);
                cg.setContrast((Integer) PRESETS[i][3] / 100f);
                cg.setTintHue((Integer) PRESETS[i][4]);
                cg.setTint((Integer) PRESETS[i][5] / 100f);
                cg.setWarmth(0);
                cg.setShadows(0);
                cg.setEnabled(true);
                cg.save();
                Kx.toast("Color Grading: " + n);
            }
            px -= 6;
        }
        float vy = y + 16 + 36 + 12, vh = y + h - 16 - 44 - 12 - vy;
        if (!livePreview(x + 18, vy, lw - 36, vh)) {
            preview(cg, x + 18, vy, lw - 36, vh);
            String note = net.minecraft.client.MinecraftClient.getInstance().world == null
                    ? "Sample scene: open this tab in a world to see your own view" : "Sample scene";
            Kx.chip(note, x + 18 + 10, vy + 10, Kx.CHIP, 12);
        }
        // saved looks (Natural / Vibrant / Midnight + your own)
        float lx = x + 18, ly = y + h - 16 - 44;
        Kx.text("Saved looks", lx, ly + 14, Kx.sz(13), 700, Kx.SUB);
        lx += Kx.textW("Saved looks", Kx.sz(13), 700) + 12;
        List<ColorGradeStore.Look> looks = cg.presets();
        for (ColorGradeStore.Look l : looks) {
            float bw = Ui.pillW(l.name());
            if (lx + bw > x + lw - 18) break;
            if (Ui.tabPill("cg-look-" + l.name(), l.name(), lx, ly + 4, 36, l.name().equals(cg.activePreset()))) {
                cg.apply(l);
                cg.setBrightness(1);
                cg.setTint(0);
                cg.save();
                Kx.toast("Color Grading: " + l.name());
            }
            lx += bw + 6;
        }
        Kx.endEnter();
        // ---------------- controls
        float rx = x + lw + 18;
        Kx.enter(t - .07f, .5f, 12, .97f, rx + rw / 2, y + h / 2);
        Kx.glass(rx, y, rw, 60, 16);
        Kx.text("Color Grading", rx + 14, y + 12, 14, 800, 0xFFFFFFFF);
        String sub = com.krovex.client.visuals.ColorGrade.failed() ? "Switched off after a graphics problem" : "Tone and tint the whole world";
        Kx.text(sub, rx + 14, y + 32, Kx.sz(12), 500, sub.startsWith("Tone") ? Kx.SUB : 0xFFFBBF24);
        boolean nv = Kx.toggle("cg-on", rx + rw - 14 - 56, y + 8, cg.enabled());
        if (nv != cg.enabled()) { cg.setEnabled(nv); cg.save(); }
        float sy = y + 60 + 10, sh = y + h - 44 - 10 - sy;
        Object[][] sliders = {{"Saturation", 0f, 200f, "%"}, {"Brightness", 50f, 150f, "%"}, {"Contrast", 50f, 150f, "%"},
                {"Tint colour", 0f, 359f, "°"}, {"Tint strength", 0f, 100f, "%"}, {"Warmth", -100f, 100f, ""}, {"Shadows", -100f, 100f, ""}};
        float off = Kx.beginScroll("cg-sliders", rx - 2, sy - 2, rw + 8, sh + 4, sliders.length * 88);
        for (int i = 0; i < sliders.length; i++) {
            String n = (String) sliders[i][0];
            float v = switch (i) {
                case 0 -> cg.saturation() * 100; case 1 -> cg.brightness() * 100; case 2 -> cg.contrast() * 100;
                case 3 -> cg.tintHue(); case 4 -> cg.tint() * 100; case 5 -> cg.warmth() * 100; default -> cg.shadows() * 100;
            };
            int shown = Math.round(v);
            float nvv = ModulesPage.sliderRow("cg-s" + i, n, shown + (String) sliders[i][3], rx, sy + i * 88 - off, rw,
                    (Float) sliders[i][1], (Float) sliders[i][2], 1, v);
            if (Math.abs(nvv - v) > .01f) {
                switch (i) {
                    case 0 -> cg.setSaturation(nvv / 100); case 1 -> cg.setBrightness(nvv / 100); case 2 -> cg.setContrast(nvv / 100);
                    case 3 -> cg.setTintHue(nvv); case 4 -> cg.setTint(nvv / 100); case 5 -> cg.setWarmth(nvv / 100); default -> cg.setShadows(nvv / 100);
                }
            }
            if (ModulesPage.released("cg-s" + i)) cg.save();
        }
        Kx.endScroll();
        if (Kx.pill("cg-reset", "", rx, y + h - 44, rw, 44, Kx.Pill.GLASS)) {
            Kx.confirmReset("Color Grading goes back to neutral.", () -> { cg.resetNeutral(); cg.save(); Kx.toast("Reset to default"); });
        }
        Kx.textBoxC("Reset to default", rx + rw / 2, y + h - 44 + (44 - Kx.sz(13)) / 2, Kx.sz(13), 700, 0xFFFFFFFF);
        Kx.endEnter();
    }

    /**
     * The design's preview scene (sky, grass, sun, tree, stone), graded on the CPU with the same maths as the shader so
     * it matches the real effect. Raw colours: the theme never recolours it.
     */
    /**
     * The player's CURRENT view (the world as it is behind the menu, copied before any menu or blur is drawn): the left
     * half as it is, the right half through the grade with the current settings. A picture of the game: never themed.
     * Returns false when there is no world or no copy yet (then the sample scene is shown).
     */
    private static boolean livePreview(float x, float y, float w, float h) {
        if (net.minecraft.client.MinecraftClient.getInstance().world == null) return false;
        com.krovex.client.visuals.ColorGrade.previewRequested = System.nanoTime();
        if (!com.krovex.client.visuals.ColorGrade.previewReady()) return false;
        int tw = com.krovex.client.visuals.ColorGrade.previewWidth(), th = com.krovex.client.visuals.ColorGrade.previewHeight();
        if (tw <= 0 || th <= 0) return false;
        // cover-fit the frame into the box, then draw its left half "before" and its right half "after"
        float scale = Math.max(w / tw, h / th), iw = tw * scale, ih = th * scale;
        float ox = x + (w - iw) / 2, oy = y + (h - ih) / 2;
        Kx.clip(x, y, w / 2, h);
        frame(com.krovex.client.visuals.ColorGrade.PREVIEW_BEFORE, ox, oy, iw, ih, tw, th);
        Kx.unclip();
        Kx.clip(x + w / 2, y, w - w / 2, h);
        frame(com.krovex.client.visuals.ColorGrade.PREVIEW_AFTER, ox, oy, iw, ih, tw, th);
        Kx.unclip();
        Kx.rectRaw(x + w / 2 - 1, y, 2, h, 0, 0xE6FFFFFF);
        Kx.outline(x, y, w, h, 18, 1, 0x4DFFFFFF);
        Kx.chip("Before", x + 10, y + 10, Kx.CHIP, 12);
        Kx.chip("After", x + w - 10 - Kx.chipW("After", 12), y + 10, Kx.CHIP, 12);
        Kx.chip("Your view right now", x + w / 2 - Kx.chipW("Your view right now", 12) / 2, y + h - 36, Kx.CHIP, 12);
        return true;
    }

    /** Draws a framebuffer copy (stored bottom-up) the right way up. */
    private static void frame(net.minecraft.util.Identifier id, float x, float y, float w, float h, int tw, int th) {
        var m = Kx.c.getMatrices();
        m.pushMatrix();
        m.translate(Kx.px(x), Kx.px(y));
        m.scale(Kx.px(w) / tw, Kx.px(h) / th);
        Kx.c.drawTexturedQuad(id, 0, 0, tw, th, 0f, 1f, 1f, 0f);       // v from 1 to 0: flipped without mirroring the quad
        m.popMatrix();
    }

    private static void preview(ColorGradeStore cg, float x, float y, float w, float h) {
        Kx.clip(x, y, w, h);
        float horizon = y + h * .52f;
        Kx.rectRaw(x, y, w, horizon - y + 1, 0, Gradient.of(180, grade(cg, 0xFF5B9BFF), grade(cg, 0xFFBFE0FF)));
        Kx.rectRaw(x, horizon, w, y + h - horizon, 0, Gradient.of(180, grade(cg, 0xFF6FBF55), grade(cg, 0xFF2F7F34)));
        Kx.rectRaw(x + w * .86f - 70, y + h * .12f, 70, 70, 35, grade(cg, 0xFFFFF3B0));
        Kx.rectRaw(x + w * .16f, y + h * .30f, 110, 150, 0, grade(cg, 0xFF2F8F3A));
        Kx.rectRaw(x + w * .195f, y + h * .52f, 34, 110, 0, grade(cg, 0xFF7A4A22));
        Kx.rectRaw(x + w * .52f, y + h * .46f, 120, 120, 0, grade(cg, 0xFF9A9A9A));
        Kx.unclip();
        Kx.outline(x, y, w, h, 20, 1, 0x40FFFFFF);
    }

    /** color_grade.fsh on one colour. */
    static int grade(ColorGradeStore cg, int argb) {
        if (!cg.enabled()) return argb;
        double r = (argb >> 16 & 255) / 255.0, g = (argb >> 8 & 255) / 255.0, b = (argb & 255) / 255.0;
        double luma = .2126 * r + .7152 * g + .0722 * b;
        double dark = 1 - smooth(0, .55, luma);
        r += cg.shadows() * .18 * dark; g += cg.shadows() * .18 * dark; b += cg.shadows() * .18 * dark;
        luma = .2126 * r + .7152 * g + .0722 * b;
        r = luma + (r - luma) * cg.saturation(); g = luma + (g - luma) * cg.saturation(); b = luma + (b - luma) * cg.saturation();
        r = (r - .5) * cg.contrast() + .5; g = (g - .5) * cg.contrast() + .5; b = (b - .5) * cg.contrast() + .5;
        r *= 1 + .14 * cg.warmth(); g *= 1 + .03 * cg.warmth(); b *= 1 - .14 * cg.warmth();
        r *= cg.brightness(); g *= cg.brightness(); b *= cg.brightness();
        int rgb = java.awt.Color.HSBtoRGB(cg.tintHue() / 360f, .9f, 1f);
        double tr = (rgb >> 16 & 255) / 255.0, tg = (rgb >> 8 & 255) / 255.0, tb = (rgb & 255) / 255.0, s = cg.tint() * .7;
        r = r + (soft(clamp(r), tr) - r) * s; g = g + (soft(clamp(g), tg) - g) * s; b = b + (soft(clamp(b), tb) - b) * s;
        return 0xFF000000 | (int) Math.round(clamp(r) * 255) << 16 | (int) Math.round(clamp(g) * 255) << 8 | (int) Math.round(clamp(b) * 255);
    }

    private static double soft(double c, double t) { return t < .5 ? 2 * c * t + c * c * (1 - 2 * t) : Math.sqrt(c) * (2 * t - 1) + 2 * c * (1 - t); }
    private static double clamp(double v) { return Math.max(0, Math.min(1, v)); }
    private static double smooth(double a, double b, double v) { double t = clamp((v - a) / (b - a)); return t * t * (3 - 2 * t); }
}
