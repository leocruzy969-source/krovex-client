package com.krovex.client.gui.kx.screens.title;

import com.krovex.client.gui.kx.Kx;
import com.krovex.client.gui.kx.KxPrefs;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * The scene editor: a glass panel over the right of the Scene title. Every change is saved at once (KxPrefs) and shows
 * straight away. At the top the style: "Screenshot" (real Minecraft pictures, {@link ScenePhoto}: a land and one tree kind)
 * or "Block world" ({@link SceneRenderer}: every land, any mix of trees, extras; built in the background, fades in).
 * Without any screenshot there is nothing to choose: no style row, and everything the block world has.
 */
public final class SceneEditor {
    private SceneEditor() {}

    public static final float WIDTH = 452;
    private static final float PAD = 24, CHIP_H = 36, GAP = 8;
    private static final String MISSING = "This picture isn't in yet, so the block world shows it";
    /** Chips of the Screenshot style, and the leaf colour dots of the tree kinds. */
    private static final String[] PHOTO_LANDS = labels(SceneSpec.PHOTO_LANDS, SceneSpec::landLabel), PHOTO_TREES = labels(SceneSpec.PHOTO_TREES, SceneSpec::treeLabel);
    private static final int[] PHOTO_DOT = dots(SceneSpec.PHOTO_TREES), TREE_DOT = dots(SceneSpec.TREES);

    private static String[] labels(String[] ids, java.util.function.UnaryOperator<String> label) {
        return java.util.Arrays.stream(ids).map(label).toArray(String[]::new);
    }

    private static int[] dots(String[] trees) { return java.util.Arrays.stream(trees).mapToInt(SceneSpec::treeColour).toArray(); }

    /** Draws the panel; returns true when it should close (Done or the close button). */
    static boolean draw(float x, float y, float w, float h) { return draw(x, y, w, h, false, false); }

    private static final String[] BACKGROUNDS = {"Landscape", "Your world"};

    /**
     * The same panel on the Dock ({@code dock}): first the background (the landscape or, on the pause screen =
     * {@code inWorld}, your blurred world) and whether the landscape is blurred, then everything the Scene title has.
     */
    public static boolean draw(float x, float y, float w, float h, boolean dock, boolean inWorld) {
        KxPrefs p = KxPrefs.get();
        // no screenshots: the block world drew the picks of that style all along, so it goes on from exactly this scene
        if (!ScenePhoto.any() && SceneSpec.photoStyle()) { SceneSpec.put(p, SceneSpec.of(p), SceneSpec.WORLD); p.save(); }
        Kx.shadow(x, y, w, h, 26, 16, 40, 0x8C000000);
        Kx.box(x, y, w, h, 26, Kx.grad(160, 0xE61A1036, 0xF00C0720), 1, 0x40FFFFFF);
        boolean close = false;

        // header
        Kx.head("Scene", x + PAD, y + 22, 22, 500, 0xFFFFFFFF);
        Kx.text("Changes are saved as you go", x + PAD, y + 54, Kx.sz(12), 500, 0xB8FFFFFF);
        float cb = 36;
        boolean overX = Kx.hover("scene-ed-x", x + w - PAD - cb + 6, y + 18, cb, cb);
        Kx.rect(x + w - PAD - cb + 6, y + 18, cb, cb, cb / 2, overX ? 0x33FFFFFF : 0x1AFFFFFF);
        Kx.icon("M7 7l10 10M17 7L7 17", x + w - PAD - cb + 6 + 9, y + 18 + 9, 18, 2.2f, 0xFFFFFFFF);
        if (Kx.area("scene-ed-x", x + w - PAD - cb + 6, y + 18, cb, cb)) close = true;

        float top = y + 84, bottom = y + h - 76, inner = w - 2 * PAD;
        // for this whole frame, also when something is changed below
        String style = SceneSpec.style(p);
        boolean photo = SceneSpec.PHOTO.equals(style);
        SceneSpec now = SceneSpec.of(p);
        boolean missing = photo && ScenePhoto.missing(now);                // no such screenshot: the block world is shown, and its switches count
        float contentH = contentHeight(inner, photo) + (missing ? 30 + EXTRAS_H : 0) + (amountShown(p, photo, missing) ? AMOUNT_H : 0);
        boolean worldOnly = dock && inWorld && p.dockWorld;                 // your world is behind it: there is no scene to change
        float dockH = !dock ? 0 : (inWorld ? 26 + CHIP_H + 18 : 0) + (worldOnly ? 0 : 50 + 18);
        contentH = worldOnly ? dockH : contentH + dockH;
        boolean scroll = contentH > bottom - top;
        float off = scroll ? Kx.beginScroll("scene-ed-scroll", x, top, w, bottom - top, contentH + 8) : 0;
        float cy = top - off, cx = x + PAD;

        if (dock) {
            if (inWorld) {
                cy = label("Background", cx, cy);
                int bg = segmented("scene-ed-bg", BACKGROUNDS, p.dockWorld ? 1 : 0, cx, cy, inner);
                if (bg == 1 != p.dockWorld) { p.dockWorld = bg == 1; p.save(); }
                cy += CHIP_H + 18;
            }
            if (!worldOnly) {
                Kx.rect(cx, cy, inner, 50, 14, 0x14FFFFFF);
                Kx.text("Blur the landscape", cx + 14, cy + (50 - Kx.sz(14)) / 2, Kx.sz(14), 700, 0xFFFFFFFF);
                boolean was = inWorld ? p.dockBlur : p.dockTitleBlur;         // the pause screen and the title each have their own
                boolean blur = Kx.toggle("scene-ed-blur", cx + inner - 56 - 8, cy + 3, was);
                if (blur != was) { if (inWorld) p.dockBlur = blur; else p.dockTitleBlur = blur; p.save(); }
                cy += 50 + 18;
            }
        }
        if (!worldOnly) scene(p, style, photo, missing, now, cx, cy, inner);
        if (scroll) Kx.endScroll();

        // footer
        float fy = y + h - 22 - 44, bw = (inner - 2 * 10) / 3;
        if (!worldOnly && Kx.pill("scene-ed-random", "Randomize", cx, fy, bw, 44, Kx.Pill.GLASS)) { SceneSpec.put(p, SceneSpec.random(new Random(), style), style); p.save(); }
        if (Kx.pill("scene-ed-reset", "Reset", cx + bw + 10, fy, bw, 44, Kx.Pill.GHOST)) {
            SceneSpec.reset(p);
            if (dock && inWorld) { p.dockWorld = false; p.dockBlur = true; }
            else if (dock) p.dockTitleBlur = false;
            p.save();
        }
        if (Kx.pill("scene-ed-done", "Done", cx + 2 * (bw + 10), fy, bw, 44, Kx.Pill.PRIMARY)) close = true;
        return close;
    }

    /** Everything that shapes the scene: style, land, trees, time, weather, extras. */
    private static void scene(KxPrefs p, String style, boolean photo, boolean missing, SceneSpec now, float cx, float cy, float inner) {
        // style
        if (ScenePhoto.any()) {
            cy = label("Style", cx, cy);
            int styleNow = SceneSpec.index(SceneSpec.STYLES, style);
            int newStyle = segmented("scene-ed-style", SceneSpec.STYLE_LABELS, styleNow, cx, cy, inner);
            if (newStyle != styleNow) save(p, SceneSpec.STYLES[newStyle]);
            cy += CHIP_H + 18;
        }

        cy = photo ? photoPicks(p, now, cx, cy, inner) : worldPicks(p, cx, cy, inner);

        // time
        cy = label("Time", cx, cy);
        int time = segmented("scene-ed-time", SceneSpec.TIME_LABELS, Math.max(0, SceneSpec.index(SceneSpec.TIMES, p.sceneTime)), cx, cy, inner);
        if (!SceneSpec.TIMES[time].equals(p.sceneTime)) { p.sceneTime = SceneSpec.TIMES[time]; save(p, style); }
        cy += CHIP_H + 18;

        // weather
        cy = label("Weather", cx, cy);
        int weather = segmented("scene-ed-weather", SceneSpec.WEATHER_LABELS, Math.max(0, SceneSpec.index(SceneSpec.WEATHERS, p.sceneWeather)), cx, cy, inner);
        if (!SceneSpec.WEATHERS[weather].equals(p.sceneWeather)) { p.sceneWeather = SceneSpec.WEATHERS[weather]; save(p, style); }
        cy += CHIP_H + 18;

        if (amountShown(p, photo, missing)) cy = amount(p, style, cx, cy, inner);
        if (missing) { Kx.text(Kx.fit(MISSING, inner - 2, Kx.sz(12), 500), cx + 2, cy, Kx.sz(12), 500, 0xA6FFFFFF); cy += 30; }
        if (!photo || missing) extras(p, style, cx, cy, inner);
    }

    private static final float AMOUNT_H = 50 + 18;

    /** Rain and snow only move in the block world: a screenshot has them in the picture. */
    private static boolean amountShown(KxPrefs p, boolean photo, boolean missing) {
        return (!photo || missing) && SceneSpec.index(SceneSpec.WEATHERS, p.sceneWeather) > 0;
    }

    /** How much of the picked weather falls. Saved when the mouse is let go. Returns the y below. */
    private static float amount(KxPrefs p, String style, float cx, float cy, float inner) {
        boolean snow = "snow".equals(p.sceneWeather);
        float now = snow ? p.sceneSnow : p.sceneRain, ts = Kx.sz(14);
        Kx.rect(cx, cy, inner, 50, 14, 0x14FFFFFF);
        Kx.text(snow ? "Snow amount" : "Rain amount", cx + 14, cy + (50 - ts) / 2, ts, 700, 0xFFFFFFFF);
        String value = Math.round(now * 100) + "%";
        Kx.text(value, cx + inner - 14 - Kx.textW(value, ts, 700), cy + (50 - ts) / 2, ts, 700, 0xCCFFFFFF);
        float v = Kx.slider("scene-ed-much", cx + 126, cy + 10, inner - 126 - 72, 30, .1f, 2, .05f, now);
        if (v != now) { if (snow) p.sceneSnow = v; else p.sceneRain = v; amountChanged = true; }
        if (amountChanged && !Kx.dragging("scene-ed-much")) { amountChanged = false; save(p, style); }
        return cy + AMOUNT_H;
    }

    private static boolean amountChanged;

    /** Saves a change made in {@code style}; from then on that style counts as chosen. */
    private static void save(KxPrefs p, String style) { p.sceneStyle = style; p.save(); }

    /** Land and tree kind of the Screenshot style (one kind: every picture shows one). Returns the y below. */
    private static float photoPicks(KxPrefs p, SceneSpec now, float cx, float cy, float inner) {
        cy = label("Land", cx, cy);
        int land = SceneSpec.index(SceneSpec.PHOTO_LANDS, now.land());
        int pick = chips("scene-ed-pland", PHOTO_LANDS, land, cx, cy, inner, null, null);
        if (pick >= 0 && pick != land) { p.scenePhotoLand = SceneSpec.PHOTO_LANDS[pick]; save(p, SceneSpec.PHOTO); }
        cy += chipsHeight(PHOTO_LANDS, inner, null) + 18;

        cy = label("Trees", cx, cy);
        int tree = SceneSpec.index(SceneSpec.PHOTO_TREES, now.tree());
        pick = chips("scene-ed-ptree", PHOTO_TREES, tree, cx, cy, inner, null, PHOTO_DOT);
        if (pick >= 0 && pick != tree) { p.scenePhotoTree = SceneSpec.PHOTO_TREES[pick]; save(p, SceneSpec.PHOTO); }
        return cy + chipsHeight(PHOTO_TREES, inner, PHOTO_DOT) + 18;
    }

    /** Land, tree kinds (any mix) and their amount in the Block world style. Returns the y below. */
    private static float worldPicks(KxPrefs p, float cx, float cy, float inner) {
        cy = label("Land", cx, cy);
        int land = SceneSpec.index(SceneSpec.LANDS, p.sceneLand);
        int pick = chips("scene-ed-land", SceneSpec.LAND_LABELS, land, cx, cy, inner, null, null);
        if (pick >= 0 && pick != land) { p.sceneLand = SceneSpec.LANDS[pick]; save(p, SceneSpec.WORLD); }
        cy += chipsHeight(SceneSpec.LAND_LABELS, inner, null) + 18;

        cy = label("Trees", cx, cy);
        List<String> trees = new ArrayList<>(List.of(SceneSpec.cleanTrees(p.sceneTrees).split(",")));
        trees.remove("");
        boolean[] on = new boolean[SceneSpec.TREES.length];
        for (int i = 0; i < on.length; i++) on[i] = trees.contains(SceneSpec.TREES[i]);
        pick = chips("scene-ed-tree", SceneSpec.TREE_LABELS, -1, cx, cy, inner, on, TREE_DOT);
        if (pick >= 0) {
            String id = SceneSpec.TREES[pick];
            if (on[pick]) trees.remove(id); else trees.add(id);
            p.sceneTrees = SceneSpec.cleanTrees(String.join(",", trees));
            if (!on[pick] && p.sceneTreeAmount == 0) p.sceneTreeAmount = 1;    // picking a kind with None shows it
            save(p, SceneSpec.WORLD);
        }
        cy += chipsHeight(SceneSpec.TREE_LABELS, inner, TREE_DOT) + GAP;
        int amount = segmented("scene-ed-amount", SceneSpec.AMOUNT_LABELS, p.sceneTreeAmount, cx, cy, inner);
        if (amount != p.sceneTreeAmount) { p.sceneTreeAmount = amount; save(p, SceneSpec.WORLD); }
        return cy + CHIP_H + 18;
    }

    private static final float EXTRAS_H = 26 + 150;

    /** The switches of the block world. */
    private static void extras(KxPrefs p, String style, float cx, float cy, float inner) {
        cy = label("Extras", cx, cy);
        float colW = (inner - 16) / 2;
        String[] names = {"Clouds", "Water", "Puddles", "Flowers", "Fireflies"};
        boolean[] vals = {p.sceneClouds, p.sceneWater, p.scenePuddles, p.sceneFlowers, p.sceneFireflies};
        for (int i = 0; i < names.length; i++) {
            float rx = cx + (i % 2) * (colW + 16), ry = cy + (i / 2) * 50;
            Kx.rect(rx, ry, colW, 44, 14, 0x14FFFFFF);
            Kx.text(names[i], rx + 14, ry + (44 - Kx.sz(14)) / 2, Kx.sz(14), 700, 0xFFFFFFFF);
            boolean nv = Kx.toggle("scene-ed-tg-" + i, rx + colW - 56 - 6, ry, vals[i]);
            if (nv != vals[i]) {
                switch (i) {
                    case 0 -> p.sceneClouds = nv;
                    case 1 -> p.sceneWater = nv;
                    case 2 -> p.scenePuddles = nv;
                    case 3 -> p.sceneFlowers = nv;
                    default -> p.sceneFireflies = nv;
                }
                save(p, style);
            }
        }
    }

    private static float contentHeight(float inner, boolean photo) {
        float h = (ScenePhoto.any() ? 3 : 2) * (26 + CHIP_H + 18);      // style, time, weather
        if (photo) return h + 26 + chipsHeight(PHOTO_LANDS, inner, null) + 18 + 26 + chipsHeight(PHOTO_TREES, inner, PHOTO_DOT) + 18 + 22;   // 22: the line
        h += 26 + chipsHeight(SceneSpec.LAND_LABELS, inner, null) + 18;
        h += 26 + chipsHeight(SceneSpec.TREE_LABELS, inner, TREE_DOT) + GAP + CHIP_H + 18;
        return h + EXTRAS_H;
    }

    private static float label(String s, float x, float y) {
        Kx.text(s.toUpperCase(java.util.Locale.ROOT), x + 2, y, Kx.sz(11), 800, 0xA6FFFFFF);
        return y + 26;
    }

    private static float chipW(String label, int[] dots) {
        return Kx.textW(label, Kx.sz(13), 700) + 28 + (dots != null ? 18 : 0);
    }

    /** Height of a wrapped row of chips. */
    private static float chipsHeight(String[] labels, float max, int[] dots) {
        float x = 0, rows = 1;
        for (String l : labels) {
            float w = chipW(l, dots);
            if (x > 0 && x + w > max) { rows++; x = 0; }
            x += w + GAP;
        }
        return rows * CHIP_H + (rows - 1) * GAP;
    }

    /**
     * Wrapped chips. Single choice: {@code selected} is the picked one; several: {@code on} marks each. Returns the
     * index clicked this frame, or -1.
     */
    private static int chips(String id, String[] labels, int selected, float x, float y, float max, boolean[] on, int[] dots) {
        float cx = 0, cy = 0;
        int hit = -1;
        for (int i = 0; i < labels.length; i++) {
            float w = chipW(labels[i], dots);
            if (cx > 0 && cx + w > max) { cy += CHIP_H + GAP; cx = 0; }
            boolean sel = on != null ? on[i] : i == selected;
            if (chip(id + "-" + i, labels[i], x + cx, y + cy, w, sel, dots != null ? dots[i] : 0)) hit = i;
            cx += w + GAP;
        }
        return hit;
    }

    private static boolean chip(String id, String label, float x, float y, float w, boolean sel, int dot) {
        float h = CHIP_H;
        boolean over = Kx.hover(id, x, y, w, h);
        float hv = Kx.fade(id + "#h", over, .12f);
        if (sel) Kx.box(x, y, w, h, h / 2, Kx.navOn(), 1, 0x59FFFFFF);
        else Kx.box(x, y, w, h, h / 2, Kx.solid(0x14FFFFFF), 1, 0x2EFFFFFF);
        if (hv > 0) Kx.rect(x, y, w, h, h / 2, (Math.round(hv * 0x1F) << 24) | 0xFFFFFF);
        float ts = Kx.sz(13), tx = x + 14;
        if (dot != 0) {
            Kx.rectRaw(tx, y + (h - 10) / 2, 10, 10, 3, dot);            // the leaf colour of the kind (not themed)
            tx += 18;
        }
        Kx.text(label, tx, y + (h - ts) / 2, ts, 700, sel ? 0xFFFFFFFF : 0xE0FFFFFF);
        return Kx.area(id, x, y, w, h);
    }

    /** Equal segments in one rounded track; returns the selected index (changed when one is clicked). */
    private static int segmented(String id, String[] labels, int selected, float x, float y, float w) {
        float h = CHIP_H, sw = (w - 8) / labels.length;
        Kx.box(x, y, w, h, h / 2, Kx.solid(0x14FFFFFF), 1, 0x2EFFFFFF);
        float knob = Kx.approach(id + "#k", Math.max(0, selected), .2f);
        Kx.box(x + 4 + knob * sw, y + 3, sw, h - 6, (h - 6) / 2, Kx.navOn(), 0, 0);
        int out = selected;
        float ts = Kx.sz(13);
        for (int i = 0; i < labels.length; i++) {
            float sx = x + 4 + i * sw;
            boolean over = Kx.hover(id + "-" + i, sx, y, sw, h);
            if (over && i != selected) Kx.rect(sx + 2, y + 5, sw - 4, h - 10, (h - 10) / 2, 0x14FFFFFF);
            float tw = Kx.textW(labels[i], ts, 700);
            Kx.text(labels[i], sx + (sw - tw) / 2, y + (h - ts) / 2, ts, 700, i == selected ? 0xFFFFFFFF : 0xCCFFFFFF);
            if (Kx.area(id + "-" + i, sx, y, sw, h)) out = i;
        }
        return out;
    }
}
