package com.krovex.client.gui.kx.menu;

import com.krovex.client.KrovexClientMod;
import com.krovex.client.gui.kx.Kx;
import com.krovex.client.hud.HudEditScreen;
import com.krovex.client.hud.HudElementLayout;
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
            {"equipped-item-indicator", "Item Durability"}, {"armor-status", "Armor Status"}, {"item-counter", "Item Counter"}, {"toggle-sprint", "Sprint label"},
            {"clock", "Clock"}, {"saturation", "Saturation"},
            {"combo-counter", "Combo Counter"}, {"totem-pops", "Totem Pop Counter"}, {"reach-display", "Reach Display"}, {"direction-hud", "Direction HUD"}, {"server-info", "Server Info"}, {"party-hud", "Party HUD"},
            {"music-widget", "Music pill"}, {"hud-lyrics", "Music card"}};
    private boolean grid = true, snap = true;
    private String dragging, selected;
    private float grabX, grabY;
    private String resizing;
    private float resizeStart, resizeDist;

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
        int[] p = l.resolvePixelPosition(W, H, w, h);
        return new int[] {p[0], p[1], w, h};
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
            Kx.text(e[1], x + 18 + 20 + 10, ly + 12, 14, 700, 0xFFFFFFFF);
            if (Kx.area(id, x + 12, rowY, lw - 24, rowH)) { l.setVisible(!l.visible()); store.save(); }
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
            Kx.confirmReset("Your HUD layout goes back to default.", () -> { profile.resetAll(); store.save(); Kx.toast("Reset to default"); });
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
            int[] pos = l.resolvePixelPosition(W, H, Math.round(cw), Math.round(chh));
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
                if (dragging == null) { dragging = e[0]; selected = e[0]; grabX = Kx.mx - px; grabY = Kx.my - py; }
                float nx = Kx.mx - grabX - sx, ny = Kx.my - grabY - cy;
                if (snap) { nx = Math.round(nx / (sw * .025f)) * (sw * .025f); ny = Math.round(ny / (ch * .025f)) * (ch * .025f); }
                nx = Math.clamp(nx, 0, sw - cw);
                ny = Math.clamp(ny, 0, ch - chh);
                l.dragTo(Math.round(nx), Math.round(ny), W, H, Math.round(cw), Math.round(chh), snap ? 6 : 0);
            } else if (e[0].equals(dragging)) { dragging = null; store.save(); }
            if (over) {
                float wv = Kx.wheel(id, px, py, cw, chh);
                if (wv != 0) { l.setScale(Math.clamp(l.scale() + Math.signum(wv) * .1f, .5f, 3f)); store.save(); selected = e[0]; }
            }
            boolean sel = e[0].equals(selected);
            if (sel) {                                      // corner handle: drag to resize
                String hid = "hud-size-" + e[0];
                float hx = px + cw - 2, hy = py + chh - 2;
                Kx.hover(hid, hx - 6, hy - 6, 20, 20);
                Kx.clicked(hid, hx - 6, hy - 6, 20, 20);
                if (Kx.dragging(hid)) {
                    float d = Math.max(8, (float) Math.hypot(Kx.mx - px, Kx.my - py));
                    if (resizing == null) { resizing = e[0]; resizeStart = l.scale(); resizeDist = d; }
                    l.setScale(Math.clamp(Math.round((resizeStart + (d - resizeDist) / 220f) * 20f) / 20f, .5f, 3f));   // gentle: 100% per 220 units
                } else if (e[0].equals(resizing)) { resizing = null; store.save(); }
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
            HudElementLayout l = profile.layoutFor(selected);
            if (Kx.consumeKey(333) || Kx.consumeKey(45)) { l.setScale(Math.max(.5f, l.scale() - .1f)); store.save(); }
            if (Kx.consumeKey(334) || Kx.consumeKey(61)) { l.setScale(Math.min(3f, l.scale() + .1f)); store.save(); }
        }
        Kx.text("Drag to move. Drag the corner, scroll or use − / + to resize (50% to 300%). Layouts save per config.", sx, y + h - 18, Kx.sz(13), 500, Kx.SUB);
    }
}
