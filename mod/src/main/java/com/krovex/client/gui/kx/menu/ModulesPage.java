package com.krovex.client.gui.kx.menu;

import com.krovex.client.KrovexClientMod;
import com.krovex.client.features.KeybindConflicts;
import com.krovex.client.gui.deck.DeckModules;
import com.krovex.client.gui.kx.Kx;
import com.krovex.client.gui.kx.Kx.Pill;
import com.krovex.client.gui.kx.KxBind;
import com.krovex.client.gui.kx.KxKeys;
import com.krovex.client.gui.kx.KxPaint.Gradient;
import com.krovex.client.modules.ModuleDefinition;
import com.krovex.client.modules.ModuleRegistry;
import com.krovex.client.modules.ModuleState;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Modules (Main.dc.html isModules + the module settings aside): search, filters, a 4-column grid of module cards
 * (favourites first) and, on Settings / right click, the full-page settings with live preview, keybind and options.
 */
public final class ModulesPage implements Page, Pages.ModuleOpener {
    public static final String STAR = "M12 3l2.7 5.6 6.1.9-4.4 4.3 1 6.1L12 17l-5.4 2.9 1-6.1L2.8 9.500l6.1-.9z";
    private String query = "", filter = "All";
    private ModuleDefinition open;
    private long openAt;
    private KxMenuScreen menu;

    @Override public void openModule(String id) { open = ModuleRegistry.byId(id); openAt = System.nanoTime(); filter = "All"; query = ""; }

    @Override public boolean modal() { return SettingsPage.share != null; }
    @Override public boolean escape() {
        if (SettingsPage.share != null) { SettingsPage.share = null; return true; }
        if (open != null) { open = null; KxBind.cancel(); return true; }
        return false;
    }

    @Override
    public void draw(KxMenuScreen menu, float x, float y, float w, float h, float t) {
        this.menu = menu;
        if (open != null) { settings(open, x, y, w, h); return; }   // the settings page covers the grid (design: z-index 5, 97% opaque)
        var store = KrovexClientMod.moduleStateStore();
        // ---------------- toolbar
        String[] filters = {"All", "HUD", "Visual", "Performance"};
        String allOff = allOffLabel(menu);
        float pills = Ui.pillW("Share my setup") + Ui.pillW("Paste a code") + Ui.pillW(allOff) + 3 * 8;
        for (String f : filters) pills += Kx.textW(f, Kx.sz(13), 700) + 36 + 8;
        float searchW = Math.clamp(w - pills - 8, 170, 300);          // gives way when everything would not fit in one row
        query = Kx.field("mod-search", query, "Search modules", x, y, searchW, 44, 22, null, 40);
        // share codes (the same window as Settings > Share): your whole setup as a code, or a friend's code pasted in
        float shx = x + searchW + 8;
        if (Ui.smallPill("mod-share", "Share my setup", shx, y, Ui.pillW("Share my setup"), 44)) SettingsPage.openShare("export", "My setup");
        shx += Ui.pillW("Share my setup") + 8;
        if (Ui.smallPill("mod-paste", "Paste a code", shx, y, Ui.pillW("Paste a code"), 44)) SettingsPage.openShare("import", null);
        shx += Ui.pillW("Paste a code") + 8;
        if (Ui.smallPill("mod-alloff", allOff, shx, y, Ui.pillW(allOff), 44)) allOffPressed(menu);
        if (SettingsPage.share != null) Kx.overlay(() -> SettingsPage.drawShareWindow(menu));
        float fx = x + w;
        for (int i = filters.length - 1; i >= 0; i--) {
            float fw = Kx.textW(filters[i], Kx.sz(13), 700) + 36;
            fx -= fw;
            boolean act = filter.equals(filters[i]);
            if (filterPill("mod-f-" + filters[i], filters[i], fx, y, fw, act)) filter = filters[i];
            fx -= 8;
        }
        // ---------------- grid
        String q = query.trim().toLowerCase();
        List<ModuleDefinition> shown = new ArrayList<>();
        for (ModuleDefinition d : ModuleRegistry.all()) {
            if (d.id().equals("capes")) continue;                   // capes live on the Cosmetics page
            if (d.id().equals("auto-update")) continue;             // auto-update is a switch on Settings > General
            if (!filter.equals("All") && !ModuleSpecs.category(d).equals(filter)) continue;
            if (!q.isEmpty() && !d.displayName().toLowerCase().contains(q)) continue;
            shown.add(d);
        }
        shown.sort(Comparator.comparing((ModuleDefinition d) -> store.stateFor(d.id()).favorite() ? 0 : 1));
        float gy = y + 44 + 14, gh = y + h - gy;
        float cw = (w - 3 * 12) / 4, ch = Math.max(118, (gh - 3 * 12) / 4);
        int rows = (shown.size() + 3) / 4;
        float contentH = rows * ch + Math.max(0, rows - 1) * 12;
        if (shown.isEmpty()) {
            float bw = 420, bh = 150, bx = x + (w - bw) / 2, by = gy + gh * .4f - bh / 2;
            Kx.glass(bx, by, bw, bh, 22);
            Kx.textC("No modules match", bx + bw / 2, by + 26, 18, 500, 0xFFFFFFFF, Kx.Font.HEAD);
            Kx.textC("Nothing matches that search or filter.", bx + bw / 2, by + 56, Kx.sz(14), 500, Kx.SUB, Kx.Font.BODY);
            float cbw = Kx.textW("Clear search", 13, 700) + 36;
            if (Kx.pill("mod-clear", "Clear search", bx + (bw - cbw) / 2, by + bh - 26 - 44, cbw, 44, Pill.GLASS)) { query = ""; filter = "All"; }
        } else {
            float off = Kx.beginScroll("mod-grid", x - 4, gy - 4, w + 8, gh + 8, contentH + 8);
            for (int i = 0; i < shown.size(); i++) {
                float cx = x + (i % 4) * (cw + 12), cy = gy + (i / 4) * (ch + 12) - off;
                Kx.enter(t - Math.min(i * .045f, .8f), .5f, 12, .97f, cx + cw / 2, cy + ch / 2);
                card(shown.get(i), cx, cy, cw, ch);
                Kx.endEnter();
            }
            Kx.endScroll();
        }
    }

    // ------------------------------------------------------------------ "Turn all off" (both menus)

    /**
     * What "Turn all off" switched off in each HUD layout of each config (a config always has its own layouts), and the
     * menu it was pressed in: forgotten when that menu closes. So nothing is ever turned back on in another config or layout.
     */
    private static final java.util.Map<com.krovex.client.hud.HudLayout, List<String>> OFF = new java.util.WeakHashMap<>();
    private static WeakReference<KxMenuScreen> offIn = new WeakReference<>(null);

    private static com.krovex.client.hud.HudLayout inUse() { return KrovexClientMod.hudProfileStore().active().inUse(); }

    /** Reset everything: this config has nothing to turn back on any more. */
    static void forgetOff() { KrovexClientMod.hudProfileStore().active().layouts().forEach(OFF::remove); }

    /** Renaming a config makes a copy of it: what was switched off there can still be turned back on. */
    public static void offMoved(com.krovex.client.hud.HudProfile from, com.krovex.client.hud.HudProfile to) {
        for (int i = 0; i < from.layouts().size(); i++) {
            List<String> off = OFF.remove(from.layouts().get(i));
            if (off != null) OFF.put(to.layouts().get(i), off);
        }
    }

    /** The button's words now: "Turn all off", or "Turn back on" once it was used here in this menu. */
    public static String allOffLabel(KxMenuScreen menu) {
        return offIn.get() == menu && OFF.containsKey(inUse()) ? "Turn back on" : "Turn all off";
    }

    public static void allOffPressed(KxMenuScreen menu) {
        var store = KrovexClientMod.moduleStateStore();
        if (store == null) return;
        List<String> off = offIn.get() == menu ? OFF.remove(inUse()) : null;
        if (off != null) {
            int n = switchAll(store, off, true).size();
            Kx.toast(n == 0 ? "They are on already" : n == 1 ? "1 module back on" : n + " modules back on");
            return;
        }
        List<String> on = new ArrayList<>();
        for (ModuleDefinition d : ModuleRegistry.all())
            if (!DeckModules.HIDDEN.contains(d.id()) && store.stateFor(d.id()).switchedOn()) on.add(d.id());
        if (on.isEmpty()) { Kx.toast("Every module is off already"); return; }
        Kx.confirm("Turn all modules off?", "Every module is switched off. Your settings stay, and you can turn them back on until you close this menu.",
                "Yes, turn off", () -> {
            if (offIn.get() != menu) OFF.clear();
            offIn = new WeakReference<>(menu);
            OFF.put(inUse(), switchAll(store, on, false));
            Kx.toast("All modules off. Press Turn back on to undo");
        });
    }

    /** Switches these modules and saves once. Returns the ones that really changed. */
    static List<String> switchAll(com.krovex.client.modules.ModuleStateStore store, List<String> ids, boolean on) {
        List<String> changed = new ArrayList<>();
        for (String id : ids) {
            ModuleState s = store.stateFor(id);
            if (s.switchedOn() == on) continue;
            s.setEnabled(on);
            changed.add(id);
        }
        if (!changed.isEmpty()) store.save();
        return List.copyOf(changed);
    }

    static boolean filterPill(String id, String label, float x, float y, float w, boolean active) {
        Gradient bg = active ? Kx.on() : Kx.solid(0x14FFFFFF);
        boolean over = Kx.hover(id, x, y, w, 44);
        float hv = Kx.fade(id + "#h", over, .15f);
        Kx.box(x, y, w, 44, 22, bg, 1, 0x40FFFFFF);
        if (hv > 0) Kx.rect(x, y, w, 44, 22, (Math.round(hv * 0x2E) << 24) | 0xFFFFFF);
        Kx.textBoxC(label, x + w / 2, y + (44 - Kx.sz(13)) / 2, Kx.sz(13), 700, 0xFFFFFFFF);
        return Kx.area(id, x, y, w, 44);
    }

    private void card(ModuleDefinition d, float x, float y, float w, float h) {
        var store = KrovexClientMod.moduleStateStore();
        ModuleState s = store.stateFor(d.id());
        String id = "mod-card-" + d.id();
        boolean over = Kx.hover(id, x, y, w, h);
        float lift = Kx.fade(id + "#h", over, .15f);
        var m = Kx.c.getMatrices();
        m.pushMatrix();
        m.translate(0, Kx.px(-2 * lift));
        Kx.glass(x, y, w, h, 22);
        Kx.gloss(x, y, w, h, 22);
        if (lift > 0) Kx.rect(x, y, w, h, 22, (Math.round(lift * 0x1E) << 24) | 0xFFFFFF);
        Kx.text(Kx.fit(d.displayName(), w - 32 - 60, 15, 800), x + 16, y + 10, 15, 800, 0xFFFFFFFF);
        Kx.text(ModuleSpecs.category(d), x + 16, y + 30, Kx.sz(12), 500, Kx.SUB);
        boolean nv = Kx.toggle("mod-tg-" + d.id(), x + w - 16 - 56, y + 6, s.switchedOn());
        if (nv != s.switchedOn()) { Pages.setModule(d.id(), nv); Kx.toast(d.displayName() + (nv ? " on" : " off")); }
        List<String> desc = Kx.wrap(d.description(), w - 32, Kx.sz(13), 500);
        float dy = y + 52;
        for (int i = 0; i < Math.min(2, desc.size()); i++) {
            String line = i == 1 && desc.size() > 2 ? Kx.fit(desc.get(1) + " " + desc.get(2), w - 32, Kx.sz(13), 500) : desc.get(i);
            Kx.text(line, x + 16, dy + i * Kx.sz(13) * 1.3f, Kx.sz(13), 500, Kx.SUB);
        }
        float by = y + h - 10 - 32;
        float sw = Kx.textW("Settings", 12, 700) + 24;
        if (Kx.pill("mod-set-" + d.id(), "", x + 16, by, sw, 32, Pill.GLASS, 10, true)) openModule(d.id());
        Kx.textBoxC("Settings", x + 16 + sw / 2, by + (32 - Kx.sz(12)) / 2, Kx.sz(12), 700, 0xFFFFFFFF);
        float star = x + w - 16 - 32;
        String key = Pages.keyName(d.id());
        float kw = Kx.chipW(key, 11);
        Kx.chip(key, star - 8 - kw, by + 5);
        if (starButton("mod-star-" + d.id(), star, by, s.favorite())) {
            s.setFavorite(!s.favorite());
            store.save();
            Kx.toast(d.displayName() + (s.favorite() ? " added to favourites" : " removed from favourites"));
        }
        m.popMatrix();
        if (Kx.rightClickOn(id + "-ctx", x, y, w, h)) openModule(d.id());
        if (over && Kx.lastHot() != null && Kx.lastHot().equals(id)) Kx.tip(d.description(), x + 14, y, false);
    }

    /** The .sb star button: 32 x 32, radius 10, dark fill, white star (filled when on). */
    public static boolean starButton(String id, float x, float y, boolean on) {
        boolean over = Kx.hover(id, x, y, 32, 32);
        Kx.rect(x, y, 32, 32, 10, 0xB31A0B3D);
        if (Kx.fade(id + "#h", over, .15f) > 0) Kx.rect(x, y, 32, 32, 10, 0x24FFFFFF);
        if (on) com.krovex.client.gui.kx.KxPaint.iconFilled(Kx.c, STAR, Kx.px(x + 8), Kx.px(y + 8), Kx.px(16), Kx.col(0xFFFFFFFF));
        Kx.icon(STAR, x + 8, y + 8, 16, 2, 0xFFFFFFFF);
        return Kx.area(id, x, y, 32, 32);
    }

    // ------------------------------------------------------------------ settings page

    /** Modules whose settings show no preview at all. */
    public static boolean noPreview(String id) { return LivePreview.none(id); }

    private void settings(ModuleDefinition d, float x, float y, float w, float h) {
        var store = KrovexClientMod.moduleStateStore();
        ModuleState s = store.stateFor(d.id());
        float age = (System.nanoTime() - openAt) / 1e9f;
        Kx.enter(age, .5f, 12, .97f, x + w / 2, y + h / 2);
        Kx.glass(x, y, w, h, 26, Kx.grad(160, 0xF7401E8C, 0xFA1A0B3D));
        float lx = x + 20, ly = y + 20, rw = 400, lw = w - 40 - 18 - rw;
        // title row
        Kx.head(d.displayName(), lx, ly, 22, 500, 0xFFFFFFFF);
        Kx.text(Kx.fit(ModuleSpecs.category(d) + " module · " + d.description(), lw - 200, Kx.sz(13), 500), lx, ly + 32, Kx.sz(13), 500, Kx.SUB);
        float backW = Kx.textW("Back to modules", 14, 700) + 36;
        if (Kx.pill("mod-back", "Back to modules", lx + lw - backW, ly, backW, 44, Pill.GLASS)) { if (!menu.leaveModule()) open = null; KxBind.cancel(); }
        // live preview on the active sky (a picture of the world: raw colours)
        float pvY = ly + 56, note = ModuleSpecs.note(d.id()).isEmpty() ? 0 : 30, pvH = y + h - 20 - note - pvY;
        if (hasRealPreview(d.id())) {
            var skies = KrovexClientMod.skyPresetStore();
            Kx.rectRaw(lx, pvY, lw, pvH, 20, SkyCards.gradient(skies == null || !skies.enabled() ? null : skies.active()));
            Kx.outline(lx, pvY, lw, pvH, 20, 1, 0x40FFFFFF);
            Kx.chip("Live preview", lx + 10, pvY + 10);
            previewMaxW = lw - 40;
            previewMaxH = pvH - 60;
            preview(d, s, lx + lw / 2, pvY + pvH / 2 + 12);
        }
        if (note > 0) Kx.text(ModuleSpecs.note(d.id()), lx, y + h - 20 - 18, Kx.sz(13), 500, Kx.SUB);

        // right column
        float rx = x + w - 20 - rw, ry = y + 20;
        float colH = y + h - 20 - 44 - 10 - ry;
        float listH = 0;
        List<ModuleSpecs.Control> controls = ModuleSpecs.controls(d.id());
        for (ModuleSpecs.Control c : controls) { float ch = height(c, s); if (ch > 0) listH += ch + 10; }
        float off = Kx.beginScroll("mod-cfg-" + d.id(), rx - 2, ry - 2, rw + 8, colH + 4, 60 + 10 + 60 + 10 + listH);
        float cy = ry - off;
        // Enabled
        row(rx, cy, rw, 60);
        Kx.textBox("Enabled", rx + 14, cy + (60 - 14) / 2, 14, 800, 0xFFFFFFFF);
        boolean nv = Kx.toggle("cfg-on-" + d.id(), rx + rw - 14 - 56, cy + 8, s.switchedOn());
        if (nv != s.switchedOn()) Pages.setModule(d.id(), nv);
        cy += 70;
        // Keybind
        row(rx, cy, rw, 60);
        Kx.textBox("Keybind", rx + 14, cy + 12, 14, 800, 0xFFFFFFFF);
        Kx.textBox("Click, then press a key. Esc clears it.", rx + 14, cy + 32, Kx.sz(12), 500, Kx.SUB);
        var binding = KxKeys.binding(d.id());
        boolean listening = binding != null && KxBind.capturing(binding);
        String keyLabel = listening ? "Press a key…" : KxBind.name(binding);
        boolean shared = binding != null && !binding.isUnbound()
                && !KeybindConflicts.allUsing(net.minecraft.client.util.InputUtil.fromTranslationKey(binding.getBoundKeyTranslationKey()), binding).isEmpty();
        float kw = Math.max(110, Kx.textW(keyLabel, 13, 700) + 36);
        float kx = rx + rw - 14 - kw;
        Gradient kbg = listening ? Kx.on() : shared ? Kx.solid(0xFFB45309) : Kx.solid(0x1AFFFFFF);
        Kx.box(kx, cy + 8, kw, 44, 22, kbg, 1, 0x66FFFFFF);
        String shownKey = (shared && !listening && com.krovex.client.gui.kx.KxPrefs.get().colourBlind ? "⚠ " : "") + keyLabel;
        Kx.textBoxC(shownKey, kx + kw / 2, cy + 8 + (44 - Kx.sz(13)) / 2, Kx.sz(13), 700, 0xFFFFFFFF);
        if (binding != null && Kx.area("cfg-key-" + d.id(), kx, cy + 8, kw, 44)) KxBind.start(binding, d.displayName());
        cy += 70;
        for (ModuleSpecs.Control c : controls) {
            float hh = height(c, s);
            if (hh <= 0) continue;                 // a hidden control (the colour picker while "Custom" is not picked)
            control(d, s, c, rx, cy, rw, hh);
            cy += hh + 10;
        }
        Kx.endScroll();
        // bottom buttons
        float bw = (rw - 8) / 2, by = y + h - 20 - 44;
        boolean hud = ModuleSpecs.HUD.contains(d.id());
        if (hud) {
            if (Kx.pill("cfg-move", "Move on HUD", rx, by, bw, 44, Pill.GLASS)) menu.go("HUD Editor");
        }
        if (Kx.pill("cfg-reset", "Reset to default", hud ? rx + bw + 8 : rx, by, hud ? bw : rw, 44, Pill.GLASS)) {
            Kx.confirmReset(d.displayName() + " goes back to its default settings and keybind.", () -> {
                ModuleSpecs.reset(d);
                if (binding != null) KxBind.reset(binding);
                Kx.toast("Reset to default");
            });
        }
        Kx.endEnter();
    }

    private static void row(float x, float y, float w, float h) { Kx.glass(x, y, w, h, 16); }

    /** Text in the custom-colour hex boxes while they are being typed in (module id + key -> text). */
    private static final java.util.Map<String, String> HEX = new java.util.HashMap<>();
    /** The colour each hex box last showed (to notice changes made elsewhere). */
    private static final java.util.Map<String, Integer> HEX_RGB = new java.util.HashMap<>();

    private static float height(ModuleSpecs.Control c, ModuleState st) {
        return switch (c) {
            case ModuleSpecs.CustomColour cc -> cc.shown(st) ? 14 + 18 + 8 + 40 + 10 + Kx.PICKER_H + 14 : 0;
            case ModuleSpecs.Slider s -> 78;
            case ModuleSpecs.Setting s -> s.onOff() ? 60 : 78;
            case ModuleSpecs.Scale s -> 78;
            case ModuleSpecs.Opacity o -> 78;
            case ModuleSpecs.Flag f -> 60;
            case ModuleSpecs.Choice ch -> 60;
            case ModuleSpecs.Pick pk -> 48 + pickRows(pk.options(), 400 - 28) * 44;
            case ModuleSpecs.Buttons b -> 44;
            case ModuleSpecs.Conflicts cf -> 150;
            case ModuleSpecs.WaypointList wl -> 48 + Math.max(1, com.krovex.client.features.Waypoints.here().size()) * 52;
        };
    }

    private void control(ModuleDefinition d, ModuleState s, ModuleSpecs.Control c, float x, float y, float w, float h) {
        var store = KrovexClientMod.moduleStateStore();
        String id = "cfg-" + d.id() + "-";
        switch (c) {
            case ModuleSpecs.Slider sl -> {
                double v = s.value(sl.key(), sl.def());
                float nv = sliderRow(id + sl.key(), sl.label(), sl.fmt().apply(v), x, y, w, (float) sl.min(), (float) sl.max(), (float) sl.step(), (float) v);
                if (Math.abs(nv - v) > 1e-6) {
                    s.setValue(sl.key(), nv);
                    if (d.id().equals(com.krovex.client.features.StretchedRes.ID) && sl.key().equals("custom")) s.setValue("shape", com.krovex.client.features.StretchedRes.CUSTOM);
                }
                if (released(id + sl.key())) store.save();
            }
            case ModuleSpecs.Setting st when st.onOff() -> {
                row(x, y, w, h);
                Kx.textBox(st.label(), x + 14, y + (60 - 14) / 2, 14, 800, 0xFFFFFFFF);
                boolean on = s.setting(st.def()) == 1;
                boolean nv = Kx.toggle(id + "set", x + w - 14 - 56, y + 8, on);
                if (nv != on) { s.setSetting(nv ? 1 : 0); store.save(); }
            }
            case ModuleSpecs.Setting st -> {
                int v = s.setting(st.def());
                float nv = sliderRow(id + "set", st.label(), Integer.toString(v), x, y, w, st.min(), st.max(), st.step(), v);
                if (Math.round(nv) != v) s.setSetting(Math.round(nv));
                if (released(id + "set")) store.save();
            }
            case ModuleSpecs.Scale sc -> {
                var profiles = KrovexClientMod.hudProfileStore();
                var layout = profiles.active().layoutFor(d.id());
                int pct = Math.round(layout.scale() * 100);
                float nv = sliderRow(id + "scale", "Scale", pct + "%", x, y, w, 50, 300, 5, pct);
                if (Math.round(nv) != pct) layout.setScale(Math.round(nv) / 100f);
                if (released(id + "scale")) profiles.save();
            }
            case ModuleSpecs.Opacity o -> {
                int v = s.backgroundOpacity();
                float nv = sliderRow(id + "op", "Opacity", v + "%", x, y, w, 0, 100, 1, v);
                if (Math.round(nv) != v) s.setBackgroundOpacity(Math.round(nv));
                if (released(id + "op")) store.save();
            }
            case ModuleSpecs.Choice ch -> {
                row(x, y, w, h);
                Kx.textBox(ch.label(), x + 14, y + (60 - 14) / 2, 14, 800, 0xFFFFFFFF);
                int cur = (int) Math.round(s.value(ch.key(), 0));
                float bx = x + w - 14;
                for (int i = ch.options().length - 1; i >= 0; i--) {
                    float bw = Ui.pillW(ch.options()[i]);
                    bx -= bw;
                    if (Ui.tabPill(id + ch.key() + i, ch.options()[i], bx, y + 12, 36, cur == i)) { s.setValue(ch.key(), i); store.save(); }
                    bx -= 8;
                }
            }
            case ModuleSpecs.Pick pk -> {
                row(x, y, w, h);
                Kx.text(pk.label(), x + 14, y + 14, 14, 800, 0xFFFFFFFF);
                int cur = (int) Math.round(s.value(pk.key(), pk.def()));
                float px = x + 14, py = y + 42, maxX = x + w - 14;
                for (int i = 0; i < pk.options().length; i++) {
                    float bw = Ui.pillW(pk.options()[i]);
                    if (px + bw > maxX && px > x + 14) { px = x + 14; py += 44; }
                    if (Ui.tabPill(id + pk.key() + i, pk.options()[i], px, py, 36, cur == i)) { s.setValue(pk.key(), i); store.save(); }
                    px += bw + 8;
                }
            }
            case ModuleSpecs.Flag f -> {
                row(x, y, w, h);
                Kx.textBox(f.label(), x + 14, y + (60 - 14) / 2, 14, 800, 0xFFFFFFFF);
                boolean on = s.flag(f.key(), f.def());
                boolean nv = Kx.toggle(id + f.key(), x + w - 14 - 56, y + 8, on);
                if (nv != on) { s.setFlag(f.key(), nv); store.save(); }
            }
            case ModuleSpecs.Buttons b -> {
                float bw = (w - 8 * (b.labels().length - 1)) / b.labels().length;
                for (int i = 0; i < b.labels().length; i++)
                    if (Kx.pill(id + "b" + i, b.labels()[i], x + i * (bw + 8), y, bw, 44, Pill.GLASS)) b.actions()[i].run();
            }
            case ModuleSpecs.WaypointList wl -> waypointList(x, y, w, h);
            case ModuleSpecs.CustomColour cc -> {
                row(x, y, w, h);
                if (cc.whenKey() == null) id += cc.key() + "-";      // more than one picker in this module
                int rgb = (int) Math.round(s.value(cc.key(), cc.def())) & 0xFFFFFF;
                Kx.text(cc.label() == null ? "Your colour" : cc.label(), x + 14, y + 14, 14, 800, 0xFFFFFFFF);
                Kx.rectRaw(x + w - 14 - 22, y + 12, 22, 22, 7, 0xFF000000 | rgb);
                String hexKey = d.id() + ":" + cc.key();
                // the value changed somewhere else (reset, share code): show it in the box again
                if (!Integer.valueOf(rgb).equals(HEX_RGB.get(hexKey))) { HEX.put(hexKey, String.format("#%06X", rgb)); HEX_RGB.put(hexKey, rgb); }
                String nv = Kx.field(id + "hex", HEX.get(hexKey), "#RRGGBB", x + 14, y + 40, w - 28, 40, 14, null, 7);
                int picked = Kx.colourPicker(id + "pick", rgb, x + 14, y + 40 + 40 + 10, w - 28);
                boolean dragged = picked != rgb;
                if (dragged) nv = String.format("#%06X", picked);
                HEX.put(hexKey, nv);
                if (nv.matches("#?[0-9a-fA-F]{6}")) {
                    int want = Integer.parseInt(nv.replace("#", ""), 16);
                    if (want != rgb) {
                        s.setValue(cc.key(), want);
                        HEX_RGB.put(hexKey, want);
                        if (!dragged) store.save();      // typed: save now; dragged: saved on release below
                    }
                }
                if (released(id + "pick-hue") || released(id + "pick-shade")) store.save();
            }
            case ModuleSpecs.Conflicts cf -> {
                row(x, y, w, h);
                var list = KeybindConflicts.current();
                if (list.isEmpty()) {
                    Kx.text("No conflicts: no other keybind uses a Krovex key.", x + 14, y + 14, 14, 800, 0xFFFFFFFF);
                    Kx.para("When you rebind a Krovex key to one that is taken, Krovex asks first and shows both actions.", x + 14, y + 38, w - 28, Kx.sz(12), 500, Kx.SUB, 1.4f);
                } else {
                    Kx.text((KxPrefsHolder.cb() ? "⚠ " : "") + list.size() + (list.size() == 1 ? " shared key" : " shared keys"), x + 14, y + 14, 14, 800, 0xFFFBBF24);
                    for (int i = 0; i < Math.min(5, list.size()); i++) {
                        var k = list.get(i);
                        String line = KxBind.name(k.ours()) + "  " + KeybindConflicts.describe(k.ours()) + " with " + KeybindConflicts.describe(k.other());
                        Kx.text(Kx.fit(line, w - 28, Kx.sz(12), 500), x + 14, y + 38 + i * 20, Kx.sz(12), 500, Kx.SUB);
                    }
                }
            }
        }
    }

    private final java.util.Map<Integer, String> wpNames = new java.util.HashMap<>();

    /** Waypoints of this world: colour dot (click = next colour), name field (saved when you leave it), coordinates, delete. */
    private void waypointList(float x, float y, float w, float h) {
        row(x, y, w, h);
        var list = com.krovex.client.features.Waypoints.here();
        Kx.text("Waypoints in this world", x + 14, y + 14, 14, 800, 0xFFFFFFFF);
        if (list.isEmpty()) {
            Kx.text(net.minecraft.client.MinecraftClient.getInstance().world == null ? "Join a world to see its waypoints." : "None yet: press B to add one where you stand.",
                    x + 14, y + 46, Kx.sz(12), 500, Kx.SUB);
            return;
        }
        float ry = y + 44;
        for (int i = 0; i < list.size(); i++) {
            var p = list.get(i);
            int col = com.krovex.client.features.Waypoints.colourOf(p);
            float dot = 28;
            Kx.rectRaw(x + 14, ry + 8, dot, dot, 14, Kx.solid(0xFF000000 | col));
            Kx.outline(x + 14, ry + 8, dot, dot, 14, 1, 0x66FFFFFF);
            if (Kx.area("wp-col-" + i, x + 14, ry + 8, dot, dot)) {
                int[] cs = com.krovex.client.features.Waypoints.COLOURS;
                int at = 0;
                for (int k = 0; k < cs.length; k++) if (cs[k] == p.colour()) at = k;
                com.krovex.client.features.Waypoints.setColour(i, cs[(at + 1) % cs.length]);
            }
            String fid = "wp-name-" + i;
            String cur = wpNames.getOrDefault(i, p.name());
            float fw = w - 14 - dot - 10 - 120 - 44 - 14;
            String nv = Kx.field(fid, cur, "Name", x + 14 + dot + 10, ry + 2, fw, 40, 20, null, 32);
            if (Kx.focused(fid)) wpNames.put(i, nv);
            else if (wpNames.containsKey(i)) { com.krovex.client.features.Waypoints.rename(i, wpNames.remove(i)); }
            String where = com.krovex.client.features.StreamerMode.coords(p.x() + " " + p.y() + " " + p.z());
            Kx.text(Kx.fit(where, 116, Kx.sz(11), 500), x + w - 14 - 44 - 120 + 6, ry + 15, Kx.sz(11), 500, Kx.SUB);
            if (Kx.pill("wp-del-" + i, "✕", x + w - 14 - 40, ry + 4, 40, 36, Pill.GLASS)) {
                wpNames.clear();
                com.krovex.client.features.Waypoints.delete(i);
                break;
            }
            ry += 52;
        }
    }

    /** How many rows of pills {@code options} wrap onto in a row {@code w} wide (same rule as the Pick drawing). */
    private static int pickRows(String[] options, float w) {
        int rows = 1;
        float px = 0;
        for (String o : options) {
            float bw = Ui.pillW(o);
            if (px + bw > w && px > 0) { rows++; px = 0; }
            px += bw + 8;
        }
        return rows;
    }

    static final class KxPrefsHolder { static boolean cb() { return com.krovex.client.gui.kx.KxPrefs.get().colourBlind; } }

    private static boolean wasDragging(String id) { return DRAGS.contains(id); }
    private static final java.util.Set<String> DRAGS = new java.util.HashSet<>();

    /** True on the frame a slider drag ends (save once per drag, not every pixel). */
    static boolean released(String id) {
        boolean now = Kx.dragging(id);
        if (now) { DRAGS.add(id); return false; }
        return DRAGS.remove(id);
    }

    /** A glass slider row: label + value chip, then the range input. */
    static float sliderRow(String id, String label, String value, float x, float y, float w, float min, float max, float step, float v) {
        row(x, y, w, 78);
        Kx.textBox(label, x + 14, y + 12, 14, 800, 0xFFFFFFFF);
        float cw = Kx.chipW(value, 11);
        Kx.chip(value, x + w - 14 - cw, y + 9);
        return Kx.slider(id, x + 14, y + 36, w - 28, 36, min, max, step, v);
    }

    private float previewMaxW = 400, previewMaxH = 200;

    private void preview(ModuleDefinition d, ModuleState s, float cx, float cy) {
        if (drawRealPreview(d.id(), s, cx, cy, previewMaxW, previewMaxH)) return;
        fallbackPreview(d, s, cx, cy);
    }

    /**
     * True when {@link #drawRealPreview} draws something real for this module (its HUD widget, the crosshair, or one of
     * {@link VisualPreviews}); the other modules only get the classic page's text chip. Used by the new menu's aside.
     */
    public static boolean hasRealPreview(String id) {
        return id != null && LivePreview.has(id);
    }

    /** Bridge for the new menu: the module's real live preview, centred on (cx, cy) in Kx units, inside maxW x maxH. */
    public static boolean drawRealPreview(String id, float cx, float cy, float maxW, float maxH) {
        var store = KrovexClientMod.moduleStateStore();
        if (store == null) return false;
        return drawRealPreview(id, store.stateFor(id), cx, cy, maxW, maxH);
    }

    private static boolean drawRealPreview(String id, ModuleState s, float cx, float cy, float previewMaxW, float previewMaxH) {
        if (LivePreview.draw(id, s, cx, cy, previewMaxW, previewMaxH)) return true;     // made of the real game
        if (ModuleSpecs.HUD.contains(id)) {          // the real redesigned module, at its HUD scale (fitted)
            float[] sz = com.krovex.client.hud.HudPreview.size(id);
            if (sz != null) {
                float layoutScale = KrovexClientMod.hudProfileStore().active().layoutFor(id).scale();
                float k = Math.min(layoutScale * 1.15f, Math.min(previewMaxW / sz[0], previewMaxH / sz[1]));
                com.krovex.client.hud.HudPreview.draw(id, cx - sz[0] * k / 2, cy - sz[1] * k / 2, k);
                return true;
            }
        }
        if (id.equals(com.krovex.client.features.Crosshair.INDICATOR) || id.equals(com.krovex.client.features.Crosshair.ID))
            com.krovex.client.visuals.GameView.fill(cx - previewMaxW / 2, cy - previewMaxH / 2, previewMaxW, previewMaxH, 4f);   // over your real view
        if (id.equals(com.krovex.client.features.Crosshair.INDICATOR)) {      // the indicator crosshair, enlarged
            var cm = com.krovex.client.features.Crosshair.indicatorMask();
            int pixel = com.krovex.client.features.Crosshair.indicatorPixel();
            int k = Math.max(1, Math.round(Math.min(previewMaxW, previewMaxH) * Kx.guiScale() * .5f / Math.max(1, cm.n() * pixel)));
            k = Math.min(k, 5) * pixel;
            var m = Kx.c.getMatrices();
            m.pushMatrix();
            m.translate(Kx.px(cx), Kx.px(cy));
            m.scale(1f / Kx.guiScale(), 1f / Kx.guiScale());
            int size = cm.n() * k;
            com.krovex.client.features.Crosshair.paint(Kx.c, cm, -size / 2, -size / 2, k, com.krovex.client.features.Crosshair.indicatorColour(),
                    (float) s.value("opacity", 1), s.flag("outline", true));
            m.popMatrix();
            return true;
        }
        if (id.equals(com.krovex.client.features.Crosshair.ID)) {      // the real crosshair, 4x
            var cm = com.krovex.client.features.Crosshair.mask();
            int pixel = com.krovex.client.features.Crosshair.style() == com.krovex.client.features.Crosshair.DRAWN
                    ? (int) Math.clamp(Math.round(s.value("pixel", 2)), 1, 6) : 1;
            int k = Math.max(1, Math.round(Math.min(previewMaxW, previewMaxH) * Kx.guiScale() * .5f / Math.max(1, cm.n() * pixel)));
            k = Math.min(k, 5) * pixel;
            var m = Kx.c.getMatrices();
            m.pushMatrix();
            m.translate(Kx.px(cx), Kx.px(cy));
            m.scale(1f / Kx.guiScale(), 1f / Kx.guiScale());
            int size = cm.n() * k;
            com.krovex.client.features.Crosshair.paint(Kx.c, cm, -size / 2, -size / 2, k, com.krovex.client.features.Crosshair.colour(),
                    (float) s.value("opacity", 1), s.flag("outline", true));
            m.popMatrix();
            return true;
        }
        return false;
    }

    /** The classic page's text chip for modules without a real preview (unchanged from before the split). */
    private void fallbackPreview(ModuleDefinition d, ModuleState s, float cx, float cy) {
        String text;
        float scale = 1, alpha = 1, border = 1;
        int borderColor = 0x4DFFFFFF;
        switch (d.id()) {
            case "fps-counter" -> text = net.minecraft.client.MinecraftClient.getInstance().getCurrentFps() + " FPS";
            case "ping" -> text = "23 ms";
            case "coordinates" -> text = "X 120  Y 64  Z -38";
            case "keystrokes" -> text = "W A S D";
            case "cps-counter" -> text = "9 CPS";
            case "player-ping" -> text = "[Player] 31 ms";
            case "potion-timers" -> text = "Speed 1:24";
            case "equipped-item-indicator" -> text = "Sword 87%";
            case "player-outline" -> { text = "You"; border = (float) s.value("thickness", 4); borderColor = 0xFFC4B5FD; }
            case "block-outline" -> { text = "Block"; border = (float) s.value("thickness", 4); borderColor = 0xFFC4B5FD; }
            case "puddles" -> text = "Wet world";
            case "particle-controls" -> {
                java.util.List<String> off = new java.util.ArrayList<>();
                if (!s.flag("explosion", true)) off.add("explosions");
                if (!s.flag("wind", true)) off.add("wind charges");
                if (!s.flag("mace", true)) off.add("mace smash");
                if (!s.flag("totem", true)) off.add("totems");
                text = off.isEmpty() ? "Up to " + s.setting(128) + " particles per burst" : "Hiding " + String.join(", ", off);
            }
            case "background-fps" -> text = "Capped at " + Math.round(s.value("fps", 15)) + " FPS in the background";
            default -> text = d.displayName();
        }
        if (ModuleSpecs.HUD.contains(d.id())) {
            scale = Math.min(2.2f, KrovexClientMod.hudProfileStore().active().layoutFor(d.id()).scale());
            alpha = Math.max(.15f, s.backgroundOpacity() / 100f);
        }
        float tw = Kx.textW(text, 20, 800) + 40, th = 20 + 24;
        var m = Kx.c.getMatrices();
        m.pushMatrix();
        m.translate(Kx.px(cx), Kx.px(cy));
        m.scale(scale, scale);
        m.translate(-Kx.px(cx), -Kx.px(cy));
        if (d.id().equals("puddles")) Kx.shadow(cx - tw / 2, cy - th / 2, tw, th, 12, (float) (s.value("density", .55) * 10), (float) (s.value("reflect", .85) * 30), 0xB37DD3FC);
        Kx.pushAlpha(alpha);
        Kx.box(cx - tw / 2, cy - th / 2, tw, th, 12, Kx.solid(0xC71A0B3D), border, borderColor);
        Kx.popAlpha();
        Kx.textC(text, cx, cy - 10, 20, 800, 0xFFFFFFFF, Kx.Font.BODY);
        m.popMatrix();
    }
}
