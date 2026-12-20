package com.krovex.client.gui.kx.menu;

import com.krovex.client.KrovexClientMod;
import com.krovex.client.KrovexConfigPaths;
import com.krovex.client.gui.KrovexFontRegistry;
import com.krovex.client.gui.deck.DeckTheme;
import com.krovex.client.gui.kx.Kx;
import com.krovex.client.gui.kx.KxPaint.Gradient;
import com.krovex.client.gui.kx.KxPrefs;
import com.krovex.theme.KrovexTheme;
import net.minecraft.client.MinecraftClient;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Theme: the menu theme as a BASE (background, panels, glass, text contrast) plus an ACCENT (switches, tabs, buttons,
 * glows), with a big live preview, the base row, the accent row (palette + custom colour picker) and a grid of preset
 * cards, each a miniature of the real menu in that theme over a picture of the game (ThemePreviews). Hovering a
 * preset, base or accent shows it in the big preview at once; a click applies it everywhere. Then fonts, RGB wave and
 * Bubbly, the HUD outline and the HUD colour theme (preset list, accent / panel / text colours, Reset to default).
 */
public final class ThemePage implements Page {
    private final Map<String, String> hex = new HashMap<>();
    /** What the mouse is over (set while drawing, shown in the big preview on the next frame); null = the look in use. */
    private Kx.Look hoverLook, shownHover;
    private String hoverName, shownHoverName;
    /** Backdrop of the big preview: -1 Auto (the theme's own picture, the live game in a world), else a scene or LIVE. */
    private static int heroScene = -1;
    private static final int LIVE = 3;
    private static final String[] SCENES = {"Auto", "Day", "Sunset", "Night", "Live"};

    @Override
    public void draw(KxMenuScreen menu, float x, float y, float w, float h, float t) {
        KxPrefs p = KxPrefs.get();
        var style = KrovexClientMod.stylePreference();
        var store = KrovexClientMod.themeStore();
        KrovexTheme hud = store.getActiveTheme();
        List<String> fonts = KrovexFontRegistry.FAMILIES;
        float fontRows = fontRows(fonts, w - 36);
        Kx.Look cur = Kx.look();
        float heroH = heroHeight(w);
        int baseCols = baseCols(w), baseRows = (Kx.baseCount() + baseCols - 1) / baseCols;
        float baseH = 62 + baseRows * BASE_TILE_H + (baseRows - 1) * 12 + 18;
        float accentH = 62 + ACCENT_ROW_H + 16 + Kx.PICKER_H + 18;
        int presetCount = Kx.themeCount() - 1;                    // Custom is the player's own mix, not a card
        int cols = presetCols(w), rows = (presetCount + cols - 1) / cols;
        float cardW = (w - (cols - 1) * CARD_GAP) / cols, cardH = cardHeight(cardW);
        float presetsH = 54 + rows * cardH + (rows - 1) * CARD_GAP;
        float contentH = heroH + 14 + baseH + 14 + accentH + 14 + presetsH + 14 + (46 + fontRows * 44) + 14 + 76 + (style != null && style.rainbow() ? 64 : 0) + 14 + 76 + 14 + (78 + 12 + 76 + 14) + hudHeight(store, w);
        float off = Kx.beginScroll("theme-page", x - 4, y - 4, w + 8, h + 8, contentH + 8);
        float cy = y - off;
        shownHover = hoverLook;
        shownHoverName = hoverName;
        hoverLook = null;                                         // set again below by whatever is under the mouse
        hoverName = null;
        // ---------------- live preview of the theme in use (or of what the mouse is over)
        hero(p, cur, x, cy, w, heroH, t);
        cy += heroH + 14;
        // ---------------- base
        baseRow(cur, x, cy, w, baseH, baseCols, t - .07f);
        cy += baseH + 14;
        // ---------------- accent
        accentRow(p, cur, x, cy, w, accentH, t - .14f);
        cy += accentH + 14;
        // ---------------- presets
        Kx.text("Presets", x + 4, cy + 6, 15, 800, 0xFFFFFFFF);
        Kx.text("Ready-made pairs of a base and an accent. Hover to preview, click to use.", x + 4, cy + 28, Kx.sz(13), 500, Kx.SUB);
        float gridTop = cy + 54;
        for (int i = 0; i < presetCount; i++) {
            int row = i / cols, col = i % cols;
            float cx = x + col * (cardW + CARD_GAP), ky = gridTop + row * (cardH + CARD_GAP);
            if (ky + cardH < y - 8 || ky > y + h + 8) continue;    // off screen: nothing to draw or hover
            presetCard(p, i, cx, ky, cardW, cardH, t - .2f - row * .05f - col * .02f);
        }
        cy = gridTop + rows * cardH + (rows - 1) * CARD_GAP + 14;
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


    // ------------------------------------------------------------------ theme sections

    /** The big preview: the real menu in miniature over a picture (or the live game), the theme's name and parts. */
    private void hero(KxPrefs p, Kx.Look cur, float x, float y, float w, float h, float t) {
        Kx.Look shown = shownHover != null ? shownHover : cur;
        boolean previewing = shownHover != null && !shownHover.same(cur);
        String name = shownHover != null ? shownHoverName : KxPrefs.CUSTOM.equals(p.theme) ? "Your mix" : p.theme;
        Kx.enter(t, .5f, 12, .97f, x + w / 2, y + h / 2);
        Kx.glass(x, y, w, h, 22);
        boolean narrow = w < NARROW;
        float pw = narrow ? w - 36 : Math.min(w * .58f, 620), ph = pw * HERO_ASPECT;
        float bx = x + 18, by = y + 18;
        boolean inWorld = MinecraftClient.getInstance().world != null;
        boolean live = (heroScene == LIVE || heroScene < 0 && inWorld) && inWorld
                && com.krovex.client.visuals.GameView.fill(bx, by, pw, ph, 1f);
        if (!live) ThemePreviews.backdrop(heroScene >= 0 && heroScene < LIVE ? heroScene : sceneFor(shown), bx, by, pw, ph, 16);
        ThemePreviews.mini(shown, bx, by, pw, ph, true);
        Kx.outline(bx, by, pw, ph, live ? 2 : 16, 1, 0x33FFFFFF);
        // name, description and parts
        float rx = narrow ? x + 18 : bx + pw + 24, ry = narrow ? by + ph + 18 : y + 22, rw = x + w - 18 - rx;
        Ui.label(previewing ? "PREVIEW" : "IN USE", rx, ry);
        Kx.text(Kx.fit(name, rw, 24, 800), rx, ry + 24, 24, 800, 0xFFFFFFFF);
        float dy = ry + 24 + 38;
        dy += Kx.para(describe(shown), rx, dy, rw, Kx.sz(13), 500, Kx.SUB, 1.45f) + 12;
        int ai = Kx.accentIndex(shown);
        float chx = rx;
        chx += Kx.chip("Base: " + Kx.baseName(shown.base()), chx, dy) + 8;
        String accent = "Accent: " + (ai >= 0 ? Kx.accentName(ai) : "Custom");
        if (chx + Kx.chipW(accent, 11) > rx + rw) { chx = rx; dy += Kx.sz(11) + 18; }
        Kx.chip(accent, chx, dy);
        dy += Kx.sz(11) + 18;
        // the look's own colours, as the new menu uses them
        if (!narrow && dy + 74 < y + h - 18 - 30 - 28) {
            int[] m = DeckTheme.mini(shown);
            int[][] sw = {{m[0], m[1]}, {m[2], m[3]}, {m[16], m[17]}, {m[12], m[13]}, {m[5], m[5]}, {m[6], m[6]}};
            String[] names = {"Panel", "Card", "Accent", "Button", "Text", "Muted"};
            float cw = Math.min(54, (rw - 5 * 8) / 6);
            for (int i = 0; i < 6; i++) {
                float sx0 = rx + i * (cw + 8);
                Kx.rectRaw(sx0, dy + 4, cw, 34, 10, Gradient.of(160, sw[i][0], sw[i][1]));
                Kx.outline(sx0, dy + 4, cw, 34, 10, 1, 0x29FFFFFF);
                float fs = Kx.sz(10);
                Kx.text(names[i], sx0 + (cw - Kx.textW(names[i], fs, 600)) / 2, dy + 44, fs, 600, Kx.SUB);
            }
            dy += 66;
        }
        if (previewing) Kx.text("Click it to use this theme everywhere", rx, dy + 2, Kx.sz(12), 600, Kx.SUB2);
        // backdrop picker for this preview
        float sy = narrow ? dy + 30 : y + h - 18 - 30;
        Ui.label("BACKDROP", rx, sy - 20);
        float sx = rx;
        for (int i = 0; i < SCENES.length; i++) {
            if (i == SCENES.length - 1 && !inWorld) break;
            int scene = i == 0 ? -1 : i - 1;
            float sw = Kx.textW(SCENES[i], Kx.sz(12), 700) + 24;
            if (sx + sw > rx + rw) break;
            if (scenePill("theme-scene-" + i, SCENES[i], sx, sy, sw, heroScene == scene)) heroScene = scene;
            sx += sw + 6;
        }
        Kx.endEnter();
    }

    /** One line about a look: the preset's own text, or what a custom mix is made of. */
    private static String describe(Kx.Look l) {
        String preset = Kx.presetFor(l);
        if (!KxPrefs.CUSTOM.equals(preset)) return Kx.themeDescription(Kx.themeIndex(preset));
        int ai = Kx.accentIndex(l);
        return "Your own mix: the " + Kx.baseName(l.base()) + " base (" + Kx.baseDescription(l.base()).toLowerCase(java.util.Locale.ROOT)
                + ") with " + (ai >= 0 ? "the " + Kx.accentName(ai) + " accent" : "your own accent colour") + ".";
    }

    /** A small pill for the backdrop choice. */
    private static boolean scenePill(String id, String label, float x, float y, float w, boolean active) {
        float h = 30;
        boolean over = Kx.hover(id, x, y, w, h);
        float hv = Kx.fade(id + "#h", over, .15f);
        Kx.box(x, y, w, h, h / 2, active ? Kx.on() : Kx.solid(0x14FFFFFF), 1, active ? 0x66FFFFFF : 0x33FFFFFF);
        if (hv > 0) Kx.rect(x, y, w, h, h / 2, (Math.round(hv * 0x2E) << 24) | 0xFFFFFF);
        Kx.textBoxC(label, x + w / 2, y + (h - Kx.sz(12)) / 2, Kx.sz(12), 700, 0xFFFFFFFF);
        return Kx.area(id, x, y, w, h);
    }

    /** The base row: one tile per base, each showing that base's panel and card with your accent. */
    private void baseRow(Kx.Look cur, float x, float y, float w, float h, int cols, float t) {
        Kx.enter(t, .5f, 12, .97f, x + w / 2, y + h / 2);
        Kx.glass(x, y, w, h, 22);
        Kx.text("Base", x + 18, y + 16, 15, 800, 0xFFFFFFFF);
        Kx.text("Background, panels, glass and text", x + 18, y + 38, Kx.sz(13), 500, Kx.SUB);
        float tw = (w - 36 - (cols - 1) * 10) / cols;
        for (int i = 0; i < Kx.baseCount(); i++) {
            float tx = x + 18 + (i % cols) * (tw + 10), ty = y + 62 + (i / cols) * (BASE_TILE_H + 12);
            Kx.Look l = new Kx.Look(i, cur.hue(), cur.sat(), cur.bright());
            String id = "theme-base-" + i;
            boolean over = Kx.hover(id, tx, ty, tw, BASE_TILE_H);
            boolean active = cur.base() == i;
            int[] m = DeckTheme.mini(l);
            float sh = BASE_TILE_H - 24;
            Kx.rectRaw(tx, ty, tw, sh, 12, Gradient.of(160, m[0], m[1]));
            Kx.rectRaw(tx + 9, ty + sh - 9 - 18, Math.max(10, tw - 18 - 22), 18, 6, Gradient.of(180, m[2], m[3]));
            Kx.rectRaw(tx + 15, ty + sh - 9 - 12, Math.max(6, (tw - 18 - 22) * .45f), 5, 2.5f, m[5]);
            Kx.rectRaw(tx + tw - 9 - 14, ty + 9, 14, 14, 7, Gradient.of(145, m[16], m[17]));
            Kx.outline(tx, ty, tw, sh, 12, active ? 2 : 1, active ? 0xFFFFFFFF : 0x29FFFFFF);
            if (Kx.fade(id + "#h", over, .15f) > 0) Kx.rect(tx, ty, tw, sh, 12, 0x1AFFFFFF);
            Kx.text(Kx.fit(Kx.baseName(i), tw - 2, Kx.sz(12), 700), tx + 2, ty + sh + 7, Kx.sz(12), 700, active ? 0xFFFFFFFF : Kx.SUB);
            if (over) { hoverLook = l; hoverName = Kx.presetFor(l).equals(KxPrefs.CUSTOM) ? Kx.baseName(i) + " base" : Kx.presetFor(l); }
            if (Kx.area(id, tx, ty, tw, BASE_TILE_H) && !active) {
                apply(l, true);
                Kx.toast("Base set to " + Kx.baseName(i));
            }
        }
        Kx.endEnter();
    }

    /** The accent row: the palette (swatches with names) and a colour picker for any other colour. */
    private void accentRow(KxPrefs p, Kx.Look cur, float x, float y, float w, float h, float t) {
        Kx.enter(t, .5f, 12, .97f, x + w / 2, y + h / 2);
        Kx.glass(x, y, w, h, 22);
        Kx.text("Accent", x + 18, y + 16, 15, 800, 0xFFFFFFFF);
        Kx.text("Switches, tabs, buttons and glows", x + 18, y + 38, Kx.sz(13), 500, Kx.SUB);
        int n = Kx.accentCount(), ai = Kx.accentIndex(cur);
        float slot = (w - 36) / n, d = 34;
        boolean names = slot >= 58;
        for (int i = 0; i < n; i++) {
            float cx = x + 18 + slot * i + slot / 2, sy = y + 62;
            String id = "theme-accent-" + i;
            Kx.Look l = new Kx.Look(cur.base(), Kx.accentHue(i), Kx.accentSat(i), 100);
            boolean over = Kx.hover(id, cx - slot / 2, sy - 4, slot, ACCENT_ROW_H);
            boolean active = ai == i;
            if (active) Kx.outline(cx - d / 2 - 4, sy - 4, d + 8, d + 8, (d + 8) / 2, 2, 0xFFFFFFFF);
            Kx.rectRaw(cx - d / 2, sy, d, d, d / 2, Gradient.of(145, Kx.accentMap(Kx.L1, l.hue(), l.sat(), 100), Kx.accentMap(Kx.ACC, l.hue(), l.sat(), 100)));
            float hv = Kx.fade(id + "#h", over, .15f);
            if (hv > 0) Kx.rectRaw(cx - d / 2, sy, d, d, d / 2, (Math.round(hv * 0x30) << 24) | 0xFFFFFF);
            if (names) {
                float fs = Kx.sz(11);
                Kx.text(Kx.accentName(i), cx - Kx.textW(Kx.accentName(i), fs, 700) / 2, sy + d + 8, fs, 700, active ? 0xFFFFFFFF : Kx.SUB);
            } else if (over) Kx.tip(Kx.accentName(i), cx - d / 2, sy, false);
            if (over) { hoverLook = l; hoverName = Kx.presetFor(l).equals(KxPrefs.CUSTOM) ? Kx.accentName(i) + " accent" : Kx.presetFor(l); }
            if (Kx.area(id, cx - slot / 2, sy - 4, slot, ACCENT_ROW_H) && !active) {
                p.accentRgb = -1;
                apply(l, true);
                Kx.toast("Accent set to " + Kx.accentName(i));
            }
        }
        // custom colour: drag to pick any colour (hue bar + shade bar)
        float py = y + 62 + ACCENT_ROW_H + 16, lw = 150;
        Kx.text("Custom colour", x + 18, py + 4, 14, 800, 0xFFFFFFFF);
        Kx.text(ai >= 0 ? "Drag to pick your own" : "Your own colour is in use", x + 18, py + 26, Kx.sz(12), 500, ai >= 0 ? Kx.SUB : 0xFFFFFFFF);
        int shown = Kx.accentSwatch(cur) & 0xFFFFFF;
        if (p.accentRgb >= 0 && ai < 0) {
            int[] a = Kx.accentFromRgb(p.accentRgb);
            if (new Kx.Look(cur.base(), a[0], a[1], a[2]).same(cur)) shown = p.accentRgb;   // keep the thumbs where they were dragged
        }
        float pickW = w - 36 - lw - 64;
        int picked = Kx.colourPicker("theme-accent", shown, x + 18 + lw, py, pickW);
        Kx.rectRaw(x + w - 18 - 46, py + 3, 46, 46, 23, Gradient.of(145, Kx.accentMap(Kx.L1, cur.hue(), cur.sat(), cur.bright()),
                Kx.accentMap(Kx.ACC, cur.hue(), cur.sat(), cur.bright())));
        Kx.outline(x + w - 18 - 46, py + 3, 46, 46, 23, 1, 0x40FFFFFF);
        boolean dragging = Kx.dragging("theme-accent-hue") || Kx.dragging("theme-accent-shade");
        if (picked != shown) {
            int[] a = Kx.accentFromRgb(picked);
            p.accentRgb = picked;
            apply(new Kx.Look(cur.base(), a[0], a[1], a[2]), !dragging);
        }
        if (ModulesPage.released("theme-accent-hue") | ModulesPage.released("theme-accent-shade")) {
            p.save();
            Kx.toast("Your accent colour is saved");
        }
        Kx.endEnter();
    }

    /** One preset: a live miniature of the menu in that theme over its picture, its name and description. */
    private void presetCard(KxPrefs p, int i, float x, float y, float w, float h, float t) {
        String name = Kx.themeName(i);
        Kx.Look l = Kx.themeLook(i);
        String id = "theme-" + i;
        Kx.enter(t, .5f, 12, .97f, x + w / 2, y + h / 2);
        boolean active = p.theme.equals(name);
        boolean over = Kx.hover(id, x, y, w, h);
        Kx.glass(x, y, w, h, 20);
        float pw = w - 20, ph = pw * CARD_ASPECT;
        ThemePreviews.backdrop(Kx.themeScene(i), x + 10, y + 10, pw, ph, 13);
        ThemePreviews.mini(l, x + 10, y + 10, pw, ph, false);
        Kx.outline(x + 10, y + 10, pw, ph, 13, 1, 0x26FFFFFF);
        // accent dot + name, then the description
        float ny = y + 10 + ph + 10;
        Kx.rectRaw(x + 14, ny + 3, 10, 10, 5, 0xFF000000 | Kx.accentSwatch(l));
        Kx.text(Kx.fit(name, w - 44, 14, 800), x + 30, ny, 14, 800, 0xFFFFFFFF);
        Kx.text(Kx.fit(Kx.themeDescription(i), w - 28, Kx.sz(12), 500), x + 14, ny + 20, Kx.sz(12), 500, Kx.SUB);
        if (active) Kx.chip("In use", x + 18, y + 18);
        Kx.outline(x, y, w, h, 20, active ? 2 : 1, active ? 0xFFFFFFFF : 0x33FFFFFF);
        if (Kx.fade(id + "#h", over, .15f) > 0) Kx.rect(x, y, w, h, 20, 0x14FFFFFF);
        if (over) { hoverLook = l; hoverName = name; }
        if (Kx.area(id, x, y, w, h)) {
            p.theme = name;
            p.save();
            Kx.toast("Theme set to " + name);
        }
        Kx.endEnter();
    }

    /**
     * Makes a look the menu theme: the preset with exactly that base + accent, otherwise Custom with the look's base,
     * hue, saturation and brightness. Takes effect on the next frame everywhere (Kx.look() reads the prefs).
     */
    static void apply(Kx.Look l, boolean save) {
        KxPrefs p = KxPrefs.get();
        String name = Kx.presetFor(l);
        p.theme = name;
        if (KxPrefs.CUSTOM.equals(name)) {
            p.base = Kx.baseId(l.base());
            p.hue = l.hue();
            p.accentSat = l.sat();
            p.accentBright = l.bright();
        }
        if (save) p.save();
    }

    /** The picture behind a look's preview: the preset's own, else night for dark bases, sunset for warm ones. */
    private static int sceneFor(Kx.Look l) {
        String preset = Kx.presetFor(l);
        if (!KxPrefs.CUSTOM.equals(preset)) return Kx.themeScene(Kx.themeIndex(preset));
        return switch (Kx.baseId(l.base())) {
            case "nightfall", "oled", "navy" -> Kx.SCENE_NIGHT;
            case "warm", "wine" -> Kx.SCENE_SUNSET;
            default -> Kx.SCENE_DAY;
        };
    }

    private static float heroHeight(float w) {
        if (w < NARROW) return 18 + (w - 36) * HERO_ASPECT + 18 + 230;
        return Math.min(w * .58f, 620) * HERO_ASPECT + 36;
    }

    private static int baseCols(float w) {
        return Math.clamp((int) ((w - 36 + 10) / (BASE_TILE_MIN_W + 10)), 3, Kx.baseCount());
    }

    /** Preset card columns for a page width: as many as fit at CARD_MIN_W, between 2 and CARD_MAX_COLS. */
    private static int presetCols(float w) {
        return Math.clamp((int) ((w + CARD_GAP) / (CARD_MIN_W + CARD_GAP)), 2, CARD_MAX_COLS);
    }

    private static float cardHeight(float cardW) {
        return 10 + (cardW - 20) * CARD_ASPECT + 10 + 20 + 18 + 12;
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
        Kx.text("Your HUD modules. The accent above recolours these too.", x + 18, y + 38, Kx.sz(13), 500, Kx.SUB);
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
    private static final float CARD_GAP = 14, CARD_MIN_W = 176, CARD_ASPECT = .56f;
    private static final int CARD_MAX_COLS = 5;
    private static final float HERO_ASPECT = .5f, NARROW = 700, BASE_TILE_H = 78, BASE_TILE_MIN_W = 84, ACCENT_ROW_H = 62;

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
