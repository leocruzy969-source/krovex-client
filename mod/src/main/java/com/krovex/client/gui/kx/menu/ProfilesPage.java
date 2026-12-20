package com.krovex.client.gui.kx.menu;

import com.krovex.client.gui.kx.Kx;
import com.krovex.client.gui.kx.KxProfiles;

import java.util.HashMap;
import java.util.Map;

/**
 * Profiles (Main.dc.html isProfiles): a 3-column grid of profile cards (state chip, kind, name (editable for your own
 * profiles), description, Use / Duplicate / Share / Delete) and "+ New config" while below 8.
 */
final class ProfilesPage implements Page {
    private final Map<String, String> editing = new HashMap<>();

    @Override public boolean modal() { return SettingsPage.share != null; }
    @Override public boolean escape() { if (SettingsPage.share != null) { SettingsPage.share = null; return true; } return false; }

    @Override
    public void draw(KxMenuScreen menu, float x, float y, float w, float h, float t) {
        var list = KxProfiles.all();
        String active = KxProfiles.active();
        float bx = x;
        if (Ui.whitePill("cfg-share", "Share my config", bx, y, Ui.pillW("Share my config"), 40)) {
            KxProfiles.saveCurrent();
            SettingsPage.openShare("export", active);
        }
        bx += Ui.pillW("Share my config") + 8;
        if (Ui.smallPill("cfg-paste", "Paste a code", bx, y, Ui.pillW("Paste a code"), 40)) SettingsPage.openShare("import", null);
        bx += Ui.pillW("Paste a code") + 8;
        if (Ui.smallPill("cfg-save", "Save to file", bx, y, Ui.pillW("Save to file"), 40)) SettingsPage.saveFile();
        bx += Ui.pillW("Save to file") + 8;
        if (Ui.smallPill("cfg-open", "Open file", bx, y, Ui.pillW("Open file"), 40)) SettingsPage.openFile();
        y += 54;
        h -= 54;
        float cw = (w - 28) / 3, ch = 196;
        int n = list.size() + (KxProfiles.full() ? 0 : 1);
        int rows = (n + 2) / 3;
        float off = Kx.beginScroll("prof-grid", x - 4, y - 4, w + 8, h + 8, rows * (ch + 14) + 8);
        for (int i = 0; i < list.size(); i++) {
            String name = list.get(i).name();
            float cx = x + (i % 3) * (cw + 14), cy = y + (i / 3) * (ch + 14) - off;
            Kx.enter(t - Math.min(i * .045f, .8f), .5f, 12, .97f, cx + cw / 2, cy + ch / 2);
            card(menu, name, name.equals(active), list.size() > 1, cx, cy, cw, ch);
            Kx.endEnter();
        }
        if (!KxProfiles.full()) {
            int i = list.size();
            float cx = x + (i % 3) * (cw + 14), cy = y + (i / 3) * (ch + 14) - off;
            Kx.enter(t - Math.min(i * .045f, .8f), .5f, 12, .97f, cx + cw / 2, cy + ch / 2);
            boolean over = Kx.hover("prof-new", cx, cy, cw, ch);
            Kx.glass(cx, cy, cw, ch, 22);
            Kx.outline(cx + 1, cy + 1, cw - 2, ch - 2, 21, 1, 0x40FFFFFF);
            if (Kx.fade("prof-new#h", over, .15f) > 0) Kx.rect(cx, cy, cw, ch, 22, 0x1EFFFFFF);
            Kx.textC("+ New config", cx + cw / 2, cy + ch / 2 - 8, 15, 800, 0xFFFFFFFF, Kx.Font.BODY);
            if (Kx.area("prof-new", cx, cy, cw, ch)) {
                String made = KxProfiles.create("Custom " + (list.size() + 1), "Your own layout", null, null);
                Kx.toast("New config created");
                editing.put(made, made);
            }
            Kx.endEnter();
        } else {
            // States.dc.html "Profiles · limit"
            int i = list.size();
            float cx = x + (i % 3) * (cw + 14), cy = y + (i / 3) * (ch + 14) - off;
            if (i < 9) Ui.state("prof-limit", "Configs · limit", false, "Config limit reached",
                    "You have the maximum number of configs. Delete one to make another.", null, cx + cw / 2, cy + ch / 2, cw);
        }
        Kx.endScroll();
        if (SettingsPage.share != null) Kx.overlay(() -> SettingsPage.drawShareWindow(menu));
    }

    private void card(KxMenuScreen menu, String name, boolean active, boolean canDel, float x, float y, float w, float h) {
        boolean custom = KxProfiles.custom(name);
        Kx.glass(x, y, w, h, 22);
        Kx.gloss(x, y, w, h, 22);
        Kx.outline(x, y, w, h, 22, active ? 2 : 1, active ? 0xFFFFFFFF : 0x33FFFFFF);
        Kx.chip(active ? "Active" : "Not active", x + 18, y + 16);
        Kx.textR(custom ? "Custom" : "Built-in", x + w - 18, y + 20, Kx.sz(13), 500, Kx.SUB);
        float ny = y + h / 2 - 26;
        String renamed = name;       // a press outside the name box saves the new name, and may hit a button below in the same frame
        if (custom) {
            String cur = editing.getOrDefault(name, name);
            String nv = Kx.field("prof-name-" + name, cur, "", x + 18, ny, w - 36, 40, 12, null, 32);
            editing.put(name, nv);
            if (!Kx.hasFocus() && !nv.equals(name) && !nv.isBlank()) { renamed = KxProfiles.rename(name, nv); editing.remove(name); editing.remove(nv); }
            Kx.text(Kx.fit(KxProfiles.desc(renamed), w - 36, Kx.sz(13), 500), x + 18, ny + 46, Kx.sz(13), 500, Kx.SUB);
        } else {
            Kx.head(Kx.fit(name, w - 36, 20, 500), x + 18, ny + 6, 20, 500, 0xFFFFFFFF);
            Kx.text(Kx.fit(KxProfiles.desc(name), w - 36, Kx.sz(13), 500), x + 18, ny + 38, Kx.sz(13), 500, Kx.SUB);
        }
        String[] actions = canDel ? new String[] {"Use", "Duplicate", "Share", "Delete"} : new String[] {"Use", "Duplicate", "Share"};
        float bx = x + 18, by = y + h - 16 - 36;
        // buttons are 14px padded like the design; in a wide font the padding shrinks so all of them always fit
        float textTotal = 0;
        for (String a : actions) textTotal += Kx.textW(a, Kx.sz(13), 700);
        float pad = Math.clamp((w - 36 - 8 * (actions.length - 1) - textTotal) / actions.length, 8, 28);
        String cfg = renamed;
        for (String a : actions) {
            float bw = Kx.textW(a, Kx.sz(13), 700) + pad;
            if (Ui.smallPill("prof-" + a + "-" + name, a, bx, by, bw, 36)) {
                switch (a) {
                    case "Use" -> KxProfiles.switchTo(cfg);
                    case "Duplicate" -> {
                        if (KxProfiles.full()) Kx.toast("Config limit reached");
                        else { KxProfiles.duplicate(cfg); Kx.toast(cfg + " duplicated"); }
                    }
                    case "Share" -> { if (active) KxProfiles.saveCurrent(); SettingsPage.openShareConfig(cfg); }
                    default -> Kx.confirmDanger("Delete " + cfg + "?",
                            active ? "This is your active config. The settings saved in it are removed and Krovex switches to another config. This can not be undone."
                                    : "The settings and HUD layout saved in it are removed. Your other configs are not touched. This can not be undone.",
                            "Delete config", () -> {
                                String next = KxProfiles.delete(cfg);
                                Kx.toast(cfg + " deleted" + (next != null ? ". Now using " + next : ""));
                            });
                }
            }
            bx += bw + 8;
        }
    }
}
