package com.krovex.client.gui.kx.menu;

import com.krovex.client.KrovexClientMod;
import com.krovex.client.KrovexConfigPaths;
import com.krovex.client.gui.KrovexFontRegistry;
import com.krovex.client.gui.kx.Kx;
import com.krovex.client.gui.kx.KxPaint.Gradient;
import com.krovex.client.gui.kx.KxPrefs;
import com.krovex.theme.KrovexTheme;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Theme (Main.dc.html isTheme): the three menu themes, accent presets + hue bar (they save into Custom), fonts, RGB wave
 * and Bubbly. Brought over from the old Theme tab: RGB wave speed, the HUD colour theme (preset list, accent / panel /
 * text colours as hex) and its Reset to default.
 */
public final class ThemePage implements Page {
    private final Map<String, String> hex = new HashMap<>();

    @Override
    public void draw(KxMenuScreen menu, float x, float y, float w, float h, float t) {
        KxPrefs p = KxPrefs.get();
        var style = KrovexClientMod.stylePreference();
        var store = KrovexClientMod.themeStore();
        KrovexTheme hud = store.getActiveTheme();
        List<String> fonts = KrovexFontRegistry.FAMILIES;
        float fontRows = fontRows(fonts, w - 36);
        int themeCount = Kx.themeCount();
        int themeCols = themeCols(w);
        int themeRows = (themeCount + themeCols - 1) / themeCols;
        float themesH = themeRows * CARD_H + (themeRows - 1) * CARD_GAP;
        float contentH = themesH + 14 + 96 + 14 + (46 + fontRows * 44) + 14 + 76 + (style != null && style.rainbow() ? 64 : 0) + 14 + 76 + 14 + (78 + 12 + 76 + 14) + hudHeight(store, w);
        float off = Kx.beginScroll("theme-page", x - 4, y - 4, w + 8, h + 8, contentH + 8);
        float cy = y - off;
        // ---------------- four themes (wrap to two rows when the page is narrow)
        float rowTop = cy;
        // One card per row of the theme table in Kx (card order = table order). Rows are filled
        // left to right; the last row's cards stretch so the grid always ends flush.
        for (int i = 0; i < themeCount; i++) {
            String name = Kx.themeName(i);
            int row = i / themeCols;
            int col = i % themeCols;
            int inRow = Math.min(themeCols, themeCount - row * themeCols);
            float cw = (w - (inRow - 1) * CARD_GAP) / inRow;
            float cx = x + col * (cw + CARD_GAP);
            cy = rowTop + row * (CARD_H + CARD_GAP);
            Kx.enter(t - row * .07f - col * .025f, .5f, 12, .97f, cx + cw / 2, cy + CARD_H / 2);
            boolean active = p.theme.equals(name);
            boolean over = Kx.hover("theme-" + i, cx, cy, cw, CARD_H);
            Kx.glass(cx, cy, cw, CARD_H, 22);
            Kx.gloss(cx, cy, cw, CARD_H, 22);
            Kx.outline(cx, cy, cw, CARD_H, 22, active ? 2 : 1, active ? 0xFFFFFFFF : 0x33FFFFFF);
            if (Kx.fade("theme-" + i + "#h", over, .15f) > 0) Kx.rect(cx, cy, cw, CARD_H, 22, 0x1EFFFFFF);
            // raw (un-themed) preview so each card shows its own colours whatever theme is active
            int[] cols = Kx.themePreview(name, p.hue);
            Kx.rectRaw(cx + 18, cy + 16, cw - 36, CARD_H - 68, 14, Gradient.stops(145, cols, new double[] {0, .55, 1}));
            String desc = name.equals(KxPrefs.CUSTOM) && p.hue != 0 ? "Your saved colour" : Kx.themeDescription(i);
            Kx.text(Kx.fit(name, cw - 36, 15, 800), cx + 18, cy + CARD_H - 16 - 36, 15, 800, 0xFFFFFFFF);
            Kx.text(Kx.fit(desc, cw - 36, Kx.sz(13), 500), cx + 18, cy + CARD_H - 16 - 16, Kx.sz(13), 500, Kx.SUB);
            if (Kx.area("theme-" + i, cx, cy, cw, CARD_H)) { p.theme = name; p.save(); Kx.toast("Theme set to " + name); }
            Kx.endEnter();
        }
        cy = rowTop + themesH + 14;
        // ---------------- accent colour
        Kx.enter(t - .14f, .5f, 12, .97f, x + w / 2, cy + 48);
        Kx.glass(x, cy, w, 96, 22);
        Kx.text("Accent colour", x + 18, cy + 14, 15, 800, 0xFFFFFFFF);
        String[] names = {"Purple", "Pink", "Red", "Gold", "Green", "Blue"};
        int[] hues = {0, 55, 100, 140, 240, 320};
        float ax = x + w - 18;
        for (int i = names.length - 1; i >= 0; i--) {
            float bw = Kx.textW(names[i], 13, 700) + 28;
            ax -= bw;
            // the pills are a Custom-accent tool: selected only while Custom uses exactly this hue
            boolean act = p.theme.equals(KxPrefs.CUSTOM) && p.hue == hues[i];
            boolean over = Kx.hover("acc-" + i, ax, cy + 6, bw, 36);
            Kx.box(ax, cy + 6, bw, 36, 18, Kx.solid(0x14FFFFFF), act ? 2 : 1, act ? 0xFFFFFFFF : 0x40FFFFFF);
            if (Kx.fade("acc-" + i + "#h", over, .15f) > 0) Kx.rect(ax, cy + 6, bw, 36, 18, 0x24FFFFFF);
            Kx.textC(names[i], ax + bw / 2, cy + 6 + (36 - Kx.sz(13)) / 2, Kx.sz(13), 700, 0xFFFFFFFF, Kx.Font.BODY);
            if (Kx.area("acc-" + i, ax, cy + 6, bw, 36)) {
                p.hue = hues[i];
                p.theme = KxPrefs.CUSTOM;
                p.save();
                Kx.toast(names[i] + " saved to your Custom theme");
            }
            ax -= 8;
        }
        float hv = Kx.slider("theme-hue", x + 18, cy + 50, w - 36, 32, 0, 359, 1, Kx.themeHue(p.theme, p.hue));
        if (Kx.dragging("theme-hue") && Math.round(hv) != p.hue) { p.hue = Math.round(hv); p.theme = KxPrefs.CUSTOM; }
        if (ModulesPage.released("theme-hue")) p.save();
        Kx.endEnter();
        cy += 96 + 14;
        // ---------------- font
        float fh = 46 + fontRows * 44;
        Kx.enter(t - .21f, .5f, 12, .97f, x + w / 2, cy + fh / 2);
        Kx.glass(x, cy, w, fh, 22);
        Kx.text("Font", x + 18, cy + 16, 15, 800, 0xFFFFFFFF);
        float fx = x + 18, fy = cy + 46;
        for (String f : fonts) {
            float fw = Ui.pillW(f);
            if (fx + fw > x + w - 18) { fx = x + 18; fy += 44; }
            if (Ui.tabPill("font-" + f, f, fx, fy, 36, f.equals(KrovexFontRegistry.activeFamily()))) {
                p.hudFont = f;
                p.save();
                KrovexFontRegistry.invalidate();
                Kx.toast("Font set to " + f);
            }
            fx += fw + 8;
        }
        Kx.endEnter();
        cy += fh + 14;
        // ---------------- RGB wave (+ speed), Bubbly
        Kx.enter(t - .28f, .5f, 12, .97f, x + w / 2, cy + 38);
        boolean rgb = style != null && style.rainbow();
        boolean nv = Ui.toggleRow("theme-rgb", "RGB wave", "Cycle the accent colour continuously", x, cy, w, 76, rgb);
        if (style != null && nv != rgb) { style.setRainbow(nv); style.save(KrovexConfigPaths.stylePreferenceFile()); }
        Kx.endEnter();
        cy += 76;
        if (rgb) {
            cy += 6;
            Kx.glass(x, cy, w, 58, 18);
            Kx.text("Wave speed", x + 18, cy + 20, 14, 800, 0xFFFFFFFF);
            String sp = String.format(java.util.Locale.ROOT, "%.2fx", style.rainbowSpeed());
            Kx.chip(sp, x + w - 18 - Kx.chipW(sp, 11), cy + 16);
            float v = Kx.slider("theme-rgbspeed", x + 160, cy + 13, w - 160 - 100, 32, .25f, 3f, .05f, style.rainbowSpeed());
            if (Math.abs(v - style.rainbowSpeed()) > .001f) style.setRainbowSpeed(v);
            if (ModulesPage.released("theme-rgbspeed")) style.save(KrovexConfigPaths.stylePreferenceFile());
            cy += 58;
        }
        cy += 14;
        boolean bub = style != null && style.bubbly();
        nv = Ui.toggleRow("theme-bubbly", "Bubbly", "Rounder, softer menu style", x, cy, w, 76, bub);
        if (style != null && nv != bub) {
            style.setBubbly(nv);
            style.save(KrovexConfigPaths.stylePreferenceFile());
            if (nv) { p.hudFont = "Fredoka"; p.save(); KrovexFontRegistry.invalidate(); }   // as before: Bubbly uses the rounded font
        }
        cy += 76 + 14;
        // ---------------- outline of HUD modules whose background is at 0%
        String ow = String.format(java.util.Locale.ROOT, "%.1f px", p.hudOutlineWidth / 10f);
        float nw = ModulesPage.sliderRow("theme-outline-w", "HUD outline thickness (modules at 0% background)", ow, x, cy, w, 1, 6, .5f, p.hudOutlineWidth / 10f);
        if (Math.round(nw * 10) != p.hudOutlineWidth) p.hudOutlineWidth = Math.round(nw * 10);
        if (ModulesPage.released("theme-outline-w")) p.save();
        cy += 78 + 12;
        nv = Ui.toggleRow("theme-outline-c", "HUD outline in your theme colour", "Off draws it white", x, cy, w, 76, p.hudOutlineTheme);
        if (nv != p.hudOutlineTheme) { p.hudOutlineTheme = nv; p.save(); }
        cy += 76 + 14;
        // ---------------- HUD colours (the old theme editor, brought over)
        hudColours(store, hud, x, cy, w);
        Kx.endScroll();
    }

    /** Theme card columns for a page width: as many as fit at CARD_MIN_W, between 2 and CARD_MAX_COLS. */
    private static int themeCols(float w) {
        return Math.clamp((int) ((w + CARD_GAP) / (CARD_MIN_W + CARD_GAP)), 2, CARD_MAX_COLS);
    }

    private static float fontRows(List<String> fonts, float w) {
        float fx = 0;
        int rows = 1;
        for (String f : fonts) {
            float fw = Ui.pillW(f);
            if (fx + fw > w) { fx = 0; rows++; }
            fx += fw + 8;
        }
        return rows;
    }

    /** Preset chips wrap onto as many rows as they need (no sideways scrolling). */
    private static int chipRows(List<KrovexTheme> themes, float w) {
        float fx = 0;
        int rows = 1;
        for (KrovexTheme th : themes) {
            float bw = Ui.pillW("     " + th.name());
            if (fx > 0 && fx + bw > w) { fx = 0; rows++; }
            fx += bw + 8;
        }
        return rows;
    }

    private static float hudHeight(com.krovex.theme.ThemeStore store, float w) {
        return 152 + 10 + Kx.PICKER_H + chipRows(store.listThemes(), w - 36) * 44;
    }

    private void hudColours(com.krovex.theme.ThemeStore store, KrovexTheme hud, float x, float y, float w) {
        List<KrovexTheme> themes = store.listThemes();
        int rows = chipRows(themes, w - 36);
        float h = 152 + 10 + Kx.PICKER_H + rows * 44;
        Kx.glass(x, y, w, h, 22);
        Kx.text("HUD colours", x + 18, y + 16, 15, 800, 0xFFFFFFFF);
        Kx.text("Your HUD modules. Colour themes, Monochrome and Custom above recolour these too.", x + 18, y + 38, Kx.sz(13), 500, Kx.SUB);
        float rw = Ui.pillW("Reset to default");
        if (Ui.smallPill("hud-theme-reset", "Reset to default", x + w - 18 - rw, y + 14, rw, 40))
            Kx.confirmReset("Your HUD colours go back to the default preset. Themes you made yourself are kept.", () -> {
                var def = store.resetBuiltin(store.defaultTheme().id());
                store.setActiveThemeId(def.id());
                KrovexFontRegistry.invalidate();
                hex.clear();
                Kx.toast("Reset to default");
            });
        // preset chips, wrapped onto rows
        float cx = x + 18, py = y + 64;
        for (KrovexTheme th : themes) {
            float bw = Ui.pillW("     " + th.name());
            if (cx > x + 18 && cx + bw > x + w - 18) { cx = x + 18; py += 44; }
            boolean act = th.id().equals(hud.id());
            if (Ui.tabPill("hud-theme-" + th.id(), "     " + th.name(), cx, py, 36, act)) {
                // a colour preset changes colours only: the picked font lives in KxPrefs.hudFont, so no copy is made
                store.setActiveThemeId(th.id());
                KrovexFontRegistry.invalidate();
                hex.clear();
                Kx.toast("HUD colours set to " + th.name());
            }
            Kx.rectRaw(cx + 12, py + 13, 10, 10, 5, 0xFF000000 | th.accentColor());
            cx += bw + 8;
        }
        // accent / panel / text as hex
        String[] labels = {"Accent", "HUD panel", "HUD text"};
        int[] values = {hud.accentColor(), hud.panelColor(), hud.textColor()};
        float fw = (w - 36 - 24) / 3, fy = y + 64 + rows * 44 + 8;
        for (int i = 0; i < 3; i++) {
            float fx = x + 18 + i * (fw + 12);
            Kx.text(labels[i], fx, fy, Kx.sz(12), 700, Kx.SUB);
            Kx.rectRaw(fx + fw - 22, fy - 2, 18, 18, 6, 0xFF000000 | values[i]);
            String key = "hex-" + i;
            final int value = values[i];
            String cur = hex.computeIfAbsent(key, k -> String.format("#%06X", value & 0xFFFFFF));
            String nv = Kx.field("hud-hex-" + i, cur, "#RRGGBB", fx, fy + 22, fw, 40, 14, null, 7);
            // drag to pick, under the hex field (both edit the same colour)
            int picked = Kx.colourPicker("hud-pick-" + i, values[i] & 0xFFFFFF, fx, fy + 22 + 40 + 10, fw);
            if (picked != (values[i] & 0xFFFFFF)) nv = String.format("#%06X", picked);
            hex.put(key, nv);
            if (nv.matches("#?[0-9a-fA-F]{6}") && !nv.equalsIgnoreCase(String.format("#%06X", values[i] & 0xFFFFFF))) {
                int rgb = Integer.parseInt(nv.replace("#", ""), 16);
                int argb = values[i] & 0xFF000000 | rgb;
                if (values[i] >>> 24 == 0) argb |= 0xFF000000;
                var b = hud.toBuilder();
                switch (i) { case 0 -> b.accentColor(argb); case 1 -> b.panelColor(argb); default -> b.textColor(argb); }
                save(store, b.build());
            }
        }
    }

    /** The one HUD colour set the player edits. Editing any built-in preset writes here (never a new copy per preset). */
    public static final String CUSTOM_ID = "custom";
    private static final float CARD_H = 112, CARD_GAP = 14, CARD_MIN_W = 168;
    private static final int CARD_MAX_COLS = 5;

    /** Never overwrite a built-in preset: an edit goes into the single "Custom" entry (made on the first edit). */
    static void save(com.krovex.theme.ThemeStore store, KrovexTheme updated) {
        if (updated.builtin()) updated = updated.toBuilder().id(CUSTOM_ID).name("Custom").builtin(false).build();
        store.save(updated);
        store.setActiveThemeId(updated.id());
        KrovexFontRegistry.invalidate();
    }

    /**
     * Once per install: removes the old automatic "<name> (edited)" copies. The active one becomes the preset itself when
     * only its font differed (the font moves to KxPrefs.hudFont), otherwise the single "Custom" entry. The font in use
     * before is kept as the picked font so nothing changes on screen.
     */
    public static void cleanUpEdited() {
        KxPrefs p = KxPrefs.get();
        if (p.themeCleanV1) return;
        p.themeCleanV1 = true;
        var store = KrovexClientMod.themeStore();
        try {
            if (store != null) {
                KrovexTheme active = store.getActiveTheme();
                if (p.hudFont.isBlank() && !p.freshFile && active.fontFamily() != null) p.hudFont = active.fontFamily();
                String newActive = null;
                for (KrovexTheme th : store.listThemes()) {
                    if (th.builtin() || !th.name().endsWith(" (edited)")) continue;
                    if (th.id().equals(active.id())) {
                        String baseId = th.id().startsWith("custom-") ? th.id().substring(7) : "";
                        var base = store.findById(baseId).filter(KrovexTheme::builtin);
                        if (base.isPresent() && th.toBuilder().id(base.get().id()).name(base.get().name()).builtin(true)
                                .fontFamily(base.get().fontFamily()).build().equals(base.get())) {
                            newActive = base.get().id();
                        } else if (store.findById(CUSTOM_ID).isEmpty()) {
                            store.save(th.toBuilder().id(CUSTOM_ID).name("Custom").builtin(false).build());
                            newActive = CUSTOM_ID;
                        } else continue;   // a Custom already exists: keep this one rather than lose it
                    }
                    store.delete(th);
                }
                if (newActive != null) store.setActiveThemeId(newActive);
            }
        } catch (RuntimeException error) {
            org.slf4j.LoggerFactory.getLogger("krovex-client").warn("HUD colour clean-up failed", error);
        }
        p.save();
        KrovexFontRegistry.invalidate();
    }
}
