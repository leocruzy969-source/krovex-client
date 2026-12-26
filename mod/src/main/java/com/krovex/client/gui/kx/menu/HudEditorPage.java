package com.krovex.client.gui.kx.menu;

import com.krovex.client.KrovexClientMod;
import com.krovex.client.gui.kx.Kx;
import com.krovex.client.hud.HudEditScreen;
import com.krovex.client.hud.HudEditSession;
import com.krovex.client.hud.HudElementLayout;
import com.krovex.client.hud.HudHistory;
import com.krovex.client.hud.HudProfile;
import net.minecraft.client.MinecraftClient;

/**
 * HUD Editor (Main.dc.html isHud): element list with checkboxes (show / hide), Grid and Snap guides, Reset layout,
 * Save, and a scaled-down stage of the screen where each element is a chip you drag. Positions are the real HUD layout
 * of the active profile (same anchor + fraction maths as the in-game editor), so what you place here is where it shows.
 * Scroll over a chip, or select it and press - / +, to resize from 50% to 300%. "Open in game" opens the old full-screen
 * editor with the real widgets (kept from before).
 */
final class HudEditorPage implements Page {
    private static final String[][] ELEMENTS = {{"fps-counter", "FPS"}, {"ping", "Ping"}, {"coordinates", "Coordinates"},
            {"player-ping", "Player Ping"}, {"potion-timers", "Potion Timers"}, {"keystrokes", "Keystrokes"}, {"cps-counter", "CPS Counter"},
            {"equipped-item-indicator", "Item Durability"}, {"armor-status", "Armor Status"}, {"item-counter", "Item Counter"}, {"inventory-hud", "Inventory HUD"}, {"toggle-sprint", "Sprint label"},
            {"clock", "Clock"}, {"saturation", "Saturation"},
            {"combo-counter", "Combo Counter"}, {"totem-pops", "Totem Pop Counter"}, {"reach-display", "Reach Display"}, {"direction-hud", "Direction HUD"}, {"server-info", "Server Info"}, {"party-hud", "Party HUD"},
            {"music-widget", "Music pill"}, {"hud-lyrics", "Music card"}};
    private boolean grid = true, snap = true;
    private String dragging, selected;
    private float grabX, grabY, pressX, pressY;
    private boolean moved;                                  // the pointer went somewhere since the press: only then it is a drag
    private String resizing;
    private float resizeStart, resizeDist;
    private long saveAt;
    private HudElementLayout.Place before;                  // where the element was when the drag or resize started (undo)

    /** Only what really shows on your HUD: the module is switched on and it draws a HUD element. */
    private static boolean shown(String id) {
        var music = KrovexClientMod.musicPreferences();
        boolean on = switch (id) {
            case "music-widget" -> music != null && music.enabled();
            case "hud-lyrics" -> music != null && music.enabled() && music.hudLyricsEnabled();
            default -> KrovexClientMod.moduleStateStore().stateFor(id).switchedOn();
        };
        return on && com.krovex.client.hud.HudPreview.size(id) != null;
    }

    /** Where module {@code id} sits on the stage ({x, y, w, h} in stage units), or null when it is not shown. */
    private static int[] stageRect(HudElementLayout l, String id, float sw, int W, int H) {
        if (!l.visible() || !shown(id)) return null;
        float[] real = com.krovex.client.hud.HudPreview.size(id);
        if (real == null) return null;
        float ps = com.krovex.client.hud.HudPreview.stageScale(sw, l.scale());
        int w = Math.round(real[0] * ps), h = Math.round(real[1] * ps);
        int[] p = onStage(l.resolvePixelPosition(W, H, w, h, com.krovex.client.hud.HudPreview.stageUnit(sw)), w, h, W, H);
        return new int[] {p[0], p[1], w, h};
    }

    /** Never outside the stage: the real HUD keeps every element on the screen too, whatever the resolution. */
    private static int[] onStage(int[] p, int w, int h, int W, int H) {
        return new int[] {Math.clamp(p[0], 0, Math.max(0, W - w)), Math.clamp(p[1], 0, Math.max(0, H - h))};
    }

    private static void remember(HudProfile profile, String id, HudElementLayout.Place was, String burst) {
        HudHistory.of(profile).record(profile, id, was, burst, System.nanoTime());
    }

    private static void resize(HudProfile profile, com.krovex.client.hud.HudProfileStore store, String id, float by) {
        HudElementLayout l = profile.layoutFor(id);
        var was = l.place();
        l.setScale(Math.clamp(l.scale() + by, .5f, 3f));
        remember(profile, id, was, "size");
        store.save();
    }

    /** Arrow keys (one pixel of the real screen, ten with Shift) and Ctrl+Z / Ctrl+Y. */
    private void keys(HudProfile profile, com.krovex.client.hud.HudProfileStore store) {
        if (saveAt != 0 && System.nanoTime() > saveAt) { saveAt = 0; store.save(); }
        if (dragging != null || resizing != null || Kx.hasFocus() || Kx.confirmOpen()
                || com.krovex.client.gui.deck.DeckState.searchFocused) return;       // typing in the new menu's search box
        for (var it = Kx.keys().iterator(); it.hasNext(); ) {
            int[] key = it.next();
            int go = HudEditSession.shortcut(key[0], key[1]);
            if (go != 0) {
                it.remove();
                var history = HudHistory.of(profile);
                String id = go == 1 ? history.undo(profile) : history.redo(profile);
                if (id == null) { Kx.toast(go == 1 ? "Nothing to undo" : "Nothing to redo"); continue; }
                if (!id.isEmpty()) selected = id;
                store.save();
                Kx.toast((go == 1 ? "Undone: " : "Done again: ") + (id.isEmpty() ? "Reset layout" : HudEditSession.name(id)));
            } else if (key[0] >= 262 && key[0] <= 265 && selected != null) {       // right, left, down, up
                it.remove();
                float[] real = shown(selected) ? com.krovex.client.hud.HudPreview.size(selected) : null;
                HudElementLayout l = profile.layoutFor(selected);
                if (real == null || !l.visible()) continue;
                var win = MinecraftClient.getInstance().getWindow();
                int sw = win.getScaledWidth(), sh = win.getScaledHeight(), step = (key[1] & 1) != 0 ? 10 : 1;
                float s = .5f * Math.min(l.scale(), Math.min(sw / (real[0] * .5f), sh / (real[1] * .5f)));
                int w = (int) Math.ceil(real[0] * s), h = (int) Math.ceil(real[1] * s);
                int[] p = onStage(l.resolvePixelPosition(sw, sh, w, h), w, h, sw, sh);
                int[] to = onStage(new int[] {p[0] + (key[0] == 262 ? step : key[0] == 263 ? -step : 0),
                        p[1] + (key[0] == 264 ? step : key[0] == 265 ? -step : 0)}, w, h, sw, sh);
                if (to[0] == p[0] && to[1] == p[1]) continue;
                var was = l.place();
                l.moveTo(to[0], to[1], sw, sh, w, h);
                remember(profile, selected, was, "move");
                saveAt = System.nanoTime() + 250_000_000L;           // a held key writes the file once, not at every step
            }
        }
    }

    /** The menu closes: ends a drag or resize that still runs and writes what waits to be saved. */
    void closed() {
        String id = resizing != null ? resizing : dragging;
        if (id == null && saveAt == 0) return;
        var store = KrovexClientMod.hudProfileStore();
        if (id != null) remember(store.active(), id, before, null);
        dragging = resizing = null;
        saveAt = 0;
        store.save();
    }

    /** The vanilla hotbar on the stage (stage units, bottom middle). */
    private static int[] stageHotbar(float sw, int W, int H) {
        int guiW = Math.max(1, MinecraftClient.getInstance().getWindow().getScaledWidth());
        int[] hb = HudElementLayout.hotbarArea(guiW, 0, sw / guiW);
        hb[1] = H - hb[3];
        return hb;
    }

    @Override
    public void draw(KxMenuScreen menu, float x, float y, float w, float h, float t) {
        var store = KrovexClientMod.hudProfileStore();
        var profile = store.active();
        // ---------------- element list
        float lw = 240;
        Kx.enter(t, .5f, 12, .97f, x + lw / 2, y + h / 2);
        Kx.glass(x, y, lw, h, 22);
        Kx.head("Elements", x + 18, y + 16, 15, 500, 0xFFFFFFFF);
        float ly = y + 16 + 28;
        java.util.List<String[]> live = new java.util.ArrayList<>();
        for (String[] e : ELEMENTS) if (shown(e[0])) live.add(e);
        float rowH = Math.min(40, (h - 44 - 8 - 34) / Math.max(1, live.size()));
        if (live.isEmpty()) Kx.text("No HUD modules are on.", x + 18, ly + 8, 13, 500, Kx.SUB);
        Kx.text("Only modules you have switched", x + 18, y + h - 38, 11, 500, Kx.SUB);
        Kx.text("on are listed (see Modules).", x + 18, y + h - 22, 11, 500, Kx.SUB);
        for (String[] e : live) {
            HudElementLayout l = profile.layoutFor(e[0]);
            String id = "hud-el-" + e[0];
            boolean over = Kx.hover(id, x + 12, ly, lw - 24, rowH);
            if (Kx.fade(id + "#h", over, .15f) > 0) Kx.rect(x + 12, ly, lw - 24, rowH, 10, 0x14FFFFFF);
            float rowY = ly;
            ly += (rowH - 40) / 2;
            Kx.box(x + 18, ly + 10, 20, 20, 5, l.visible() ? Kx.switchOn() : Kx.solid(0x14FFFFFF), 1.5f, 0x80FFFFFF);
            if (l.visible()) Kx.icon("M5 12l4 4 10-10", x + 20, ly + 12, 16, 3, 0xFFFFFFFF);
            boolean picked = e[0].equals(selected) && l.visible();
            if (picked) Kx.outline(x + 12, rowY + 1, lw - 24, rowH - 2, 10, 1, 0x80FFFFFF);
            float resetW = 0;
            if (picked && !l.atDefault()) {                 // the selected element alone goes back to its shipped place
                resetW = Kx.textW("Reset", 12, 700) + 20;
                float bh = Math.min(24, rowH - 6), rx = x + lw - 16 - resetW, ry = rowY + (rowH - bh) / 2;
                boolean on = Kx.hover("hud-one-reset", rx, ry, resetW, bh);
                Kx.box(rx, ry, resetW, bh, bh / 2, Kx.solid(on ? 0x40FFFFFF : 0x1FFFFFFF), 1, 0x40FFFFFF);
                Kx.textBoxC("Reset", rx + resetW / 2, ry + (bh - 12) / 2, 12, 700, 0xFFFFFFFF);
                if (Kx.area("hud-one-reset", rx, ry, resetW, bh)) {
                    var was = l.place();
                    l.resetPlace();
                    remember(profile, e[0], was, null);
                    store.save();
                }
                resetW += 8;
            }
            float nameX = x + 18 + 20 + 10;                 // a long name makes room for "Reset"
            Kx.text(resetW > 0 ? Kx.fit(e[1], x + lw - 16 - resetW - nameX, 14, 700) : e[1], nameX, ly + 12, 14, 700, 0xFFFFFFFF);
            if (Kx.area(id, x + 12, rowY, lw - 24 - resetW, rowH)) {
                var was = l.place();
                l.setVisible(!l.visible());
                remember(profile, e[0], was, null);
                store.save();
            }
            ly = rowY + rowH;
        }
        Kx.endEnter();
        // ---------------- toolbar
        float sx = x + lw + 14, sw = w - lw - 14;
        if (Ui.tabPill("hud-grid", "Grid", sx, y, 44, grid)) grid = !grid;
        if (Ui.tabPill("hud-snap", "Snap guides", sx + Ui.pillW("Grid") + 8, y, 44, snap)) snap = !snap;
        float bx = sx + sw;
        float saveW = Ui.pillW("Save");
        bx -= saveW;
        if (Ui.whitePill("hud-save", "Save", bx, y, saveW, 44)) { store.save(); Kx.toast("HUD layout saved to " + profile.name()); }
        float rw = Ui.pillW("Reset layout");
        bx -= 8 + rw;
        if (Ui.smallPill("hud-reset", "Reset layout", bx, y, rw, 44))
            Kx.confirmReset("Your HUD layout goes back to default.", () -> {
                var was = HudHistory.all(profile);
                profile.resetAll();
                HudHistory.of(profile).recordAll(profile, was, System.nanoTime());
                store.save(); Kx.toast("Reset to default. Ctrl+Z brings it back"); });
        if (MinecraftClient.getInstance().world != null) {
            float ow = Ui.pillW("Edit on live game");
            bx -= 8 + ow;
            if (Ui.whitePill("hud-ingame", "Edit on live game", bx, y, ow, 44)) MinecraftClient.getInstance().setScreen(new HudEditScreen(store, menu));
        }
        // the config's HUD layouts (Bedwars, Survival, ...): next to Snap guides, or on the stage when the row is full
        float layW = Ui.pillW("Layouts"), layX = sx + Ui.pillW("Grid") + 8 + Ui.pillW("Snap guides") + 8;
        boolean layFits = layX + layW + 8 <= bx;
        if (layFits && Ui.smallPill("hud-layouts", "Layouts", layX, y, layW, 44)) com.krovex.client.gui.deck.DeckHudLayoutsScreen.open();
        // ---------------- stage
        float cy = y + 44 + 12, ch = y + h - cy - 26;
        var skies = KrovexClientMod.skyPresetStore();
        Kx.rectRaw(sx, cy, sw, ch, 24, SkyCards.gradient(skies == null || !skies.enabled() ? null : skies.active()));
        Kx.outline(sx, cy, sw, ch, 24, 1.5f, 0x80FFFFFF);
        Kx.clip(sx, cy, sw, ch);
        if (grid) {
            for (float gx = sx + 40; gx < sx + sw; gx += 40) Kx.rect(gx, cy, 1, ch, 0, 0x29FFFFFF);
            for (float gy = cy + 40; gy < cy + ch; gy += 40) Kx.rect(sx, gy, sw, 1, 0, 0x29FFFFFF);
        }
        if (snap) {
            for (float d = cy; d < cy + ch; d += 8) Kx.rect(sx + sw / 2, d, 1, 4, 0, 0xFFF0ABFC);
            for (float d = sx; d < sx + sw; d += 8) Kx.rect(d, cy + ch / 2, 4, 1, 0, 0xFFF0ABFC);
        }
        int W = Math.round(sw), H = Math.round(ch);
        for (String[] e : live) {
            HudElementLayout l = profile.layoutFor(e[0]);
            if (!l.visible()) continue;
            float[] real = com.krovex.client.hud.HudPreview.size(e[0]);     // the real module, scaled to the stage
            float ps = real == null ? 0 : com.krovex.client.hud.HudPreview.stageScale(sw, l.scale());
            float cw = real == null ? (Kx.textW(e[1], 13, 700) + 24) * l.scale() : real[0] * ps;
            float chh = real == null ? 33 * l.scale() : real[1] * ps;
            int[] pos = onStage(l.resolvePixelPosition(W, H, Math.round(cw), Math.round(chh), com.krovex.client.hud.HudPreview.stageUnit(sw)),
                    Math.round(cw), Math.round(chh), W, H);
            if (e[0].equals("cps-counter") && !e[0].equals(dragging)) {
                // same rule as the real HUD: the CPS chip never covers the keystrokes, it docks beside them
                int[] keys = stageRect(profile.layoutFor("keystrokes"), "keystrokes", sw, W, H);
                int[] at = keys == null ? null : HudElementLayout.dockBeside(new int[] {pos[0], pos[1], Math.round(cw), Math.round(chh)},
                        keys, W, H, Math.max(2, Math.round(14 * ps)), stageHotbar(sw, W, H));
                if (at != null) pos = at;
            }
            float px = sx + pos[0], py = cy + pos[1];
            String id = "hud-chip-" + e[0];
            boolean over = Kx.hover(id, px, py, cw, chh);
            Kx.clicked(id, px, py, cw, chh);
            if (Kx.dragging(id)) {
                if (dragging == null) { dragging = e[0]; selected = e[0]; grabX = Kx.mx - px; grabY = Kx.my - py; pressX = Kx.mx; pressY = Kx.my; moved = false; before = l.place(); }
                // a click only selects: it must not jump to the snap grid or lose its place in the middle of the screen
                if (!moved && Math.hypot(Kx.mx - pressX, Kx.my - pressY) > 2) moved = true;
                float nx = Kx.mx - grabX - sx, ny = Kx.my - grabY - cy;
                if (snap) { nx = Math.round(nx / (sw * .025f)) * (sw * .025f); ny = Math.round(ny / (ch * .025f)) * (ch * .025f); }
                nx = Math.clamp(nx, 0, Math.max(0, sw - cw));
                ny = Math.clamp(ny, 0, Math.max(0, ch - chh));
                if (moved) l.dragTo(Math.round(nx), Math.round(ny), W, H, Math.round(cw), Math.round(chh), snap ? 6 : 0);
            } else if (e[0].equals(dragging)) { dragging = null; remember(profile, e[0], before, null); store.save(); }
            if (over) {
                float wv = Kx.wheel(id, px, py, cw, chh);
                if (wv != 0) { resize(profile, store, e[0], Math.signum(wv) * .1f); selected = e[0]; }
            }
            boolean sel = e[0].equals(selected);
            if (sel) {                                      // corner handle: drag to resize
                String hid = "hud-size-" + e[0];
                float hx = px + cw - 2, hy = py + chh - 2;
                Kx.hover(hid, hx - 6, hy - 6, 20, 20);
                Kx.clicked(hid, hx - 6, hy - 6, 20, 20);
                if (Kx.dragging(hid)) {
                    float d = Math.max(8, (float) Math.hypot(Kx.mx - px, Kx.my - py));
                    if (resizing == null) { resizing = e[0]; resizeStart = l.scale(); resizeDist = d; before = l.place(); }
                    if (d != resizeDist || l.scale() != resizeStart) l.setScale(Math.clamp(Math.round((resizeStart + (d - resizeDist) / 220f) * 20f) / 20f, .5f, 3f));   // gentle: 100% per 220 units
                } else if (e[0].equals(resizing)) { resizing = null; remember(profile, e[0], before, null); store.save(); }
            }
            if (real != null) {
                com.krovex.client.hud.HudPreview.draw(e[0], px, py, ps);
                if (sel || over) Kx.outline(px - 3, py - 3, cw + 6, chh + 6, 8, sel ? 2 : 1, sel ? 0xFFFFFFFF : 0x80FFFFFF);
            } else {
                Kx.box(px, py, cw, chh, 10 * l.scale(), Kx.solid(Kx.CHIP), sel ? 2 : 1, sel ? 0xFFFFFFFF : 0x33FFFFFF);
                var m = Kx.c.getMatrices();
                m.pushMatrix();
                m.translate(Kx.px(px), Kx.px(py));
                m.scale(l.scale(), l.scale());
                Kx.text(e[1], 12, 9, 13, 700, 0xFFFFFFFF);
                m.popMatrix();
            }
            if (sel) {
                Kx.rect(px + cw - 6, py + chh - 6, 12, 12, 3, 0xFF000000);
                Kx.rect(px + cw - 4, py + chh - 4, 8, 8, 2, 0xFFFFFFFF);
            }
            if (resizing != null && e[0].equals(resizing)) Kx.tip(Math.round(l.scale() * 100) + "%", px, py, false);
            else if (over && dragging == null) Kx.tip(e[1] + " · " + Math.round(l.scale() * 100) + "%", px, py, false);
        }
        Kx.unclip();
        if (!layFits && Ui.smallPill("hud-layouts", "Layouts", sx + 12, cy + 12, layW, 44)) com.krovex.client.gui.deck.DeckHudLayoutsScreen.open();
        if (selected != null) {
            if (Kx.consumeKey(333) || Kx.consumeKey(45)) resize(profile, store, selected, -.1f);
            if (Kx.consumeKey(334) || Kx.consumeKey(61)) resize(profile, store, selected, .1f);
        }
        keys(profile, store);
        Kx.text(selected != null ? "Arrow keys move it by 1 pixel, with Shift by 10. Ctrl+Z to undo, Ctrl+Y to redo."
                : "Drag to move. Drag the corner, scroll or use − / + to resize (50% to 300%). Layouts save per config.", sx, y + h - 18, Kx.sz(13), 500, Kx.SUB);
    }
}
