package com.krovex.client.gui.kx.menu;

import com.krovex.client.gui.kx.AutoConfigs;
import com.krovex.client.gui.kx.Kx;
import com.krovex.client.gui.kx.KxProfiles;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Profiles (Main.dc.html isProfiles): a 3-column grid of profile cards (state chip, kind, name (editable for your own
 * profiles), description, Use / Duplicate / Share / Delete) and "+ New config" while below 8.
 */
final class ProfilesPage implements Page {
    private final Map<String, String> editing = new HashMap<>();

    /** The config whose auto config window is open (null = closed), and the address being typed there. */
    private String linkTarget;
    private String linkDraft = "";

    @Override public boolean modal() { return SettingsPage.share != null || linkTarget != null; }
    @Override public boolean escape() {
        if (SettingsPage.share != null) { SettingsPage.share = null; return true; }
        if (linkTarget != null) { linkTarget = null; return true; }
        return false;
    }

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
        // master switch of auto configs (default off) on the right
        boolean auto = AutoConfigs.enabled();
        Kx.textR("Auto configs", x + w - 56 - 12, y + 12, Kx.sz(13), 600, auto ? 0xFFFFFFFF : Kx.SUB);
        boolean nowAuto = Kx.toggle("cfg-auto", x + w - 56, y + 2, auto);
        if (nowAuto != auto) {
            AutoConfigs.setEnabled(nowAuto);
            Kx.toast(nowAuto ? "Auto configs on: linked configs switch when you join" : "Auto configs off");
        }
        y += 54;
        h -= 54;
        float cw = (w - 28) / 3, ch = 222;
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
                String made = KxProfiles.createAndUse("Custom " + (list.size() + 1), "Your own layout");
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
        else if (linkTarget != null) Kx.overlay(this::drawLinkWindow);
    }

    /** Auto config window: the places a config is linked to; add singleplayer, this server or a typed address. */
    private void drawLinkWindow() {
        Kx.beginModal();
        try {
            float W = Kx.W, H = Kx.H, pad = 26, w = 600;
            List<String> linked = AutoConfigs.placesOf(linkTarget);
            String sub = AutoConfigs.enabled()
                    ? "Joining a linked place switches to this config. Leaving puts your earlier config back. Only on join and leave."
                    : "Auto configs are off. Turn them on at the top of the page, then joining a linked place switches to this config.";
            List<String> subLines = Kx.wrap(sub, w - 2 * pad, Kx.sz(14), 500);
            float h = pad + 44 + 12 + subLines.size() * Kx.sz(14) * 1.5f + 12 + Math.max(1, linked.size()) * 48 + 8 + 44 + 12 + 48 + 16 + 44 + pad;
            Kx.rect(32, 32, W - 64, H - 64, 34, -1727528424);              // same dim and panel as the share window
            float x = (W - w) / 2, y = (H - h) / 2;
            Kx.glass(x, y, w, h, 28, Kx.grad(160.0, -146792820, -98956483));
            Kx.head(Kx.fit("Auto config: " + linkTarget, w - 2 * pad - 56, 20, 500), x + pad, y + pad + 10, 20, 500, 0xFFFFFFFF);
            boolean close = Kx.pill("cfg-link-x", "\u2715", x + w - pad - 44, y + pad, 44, 44, Kx.Pill.GLASS);
            float cy = y + pad + 44 + 12;
            for (String l : subLines) { Kx.text(l, x + pad, cy, Kx.sz(14), 500, Kx.SUB); cy += Kx.sz(14) * 1.5f; }
            cy += 12;
            if (linked.isEmpty()) {
                Kx.text("Not linked yet.", x + pad, cy + 12, Kx.sz(13), 500, Kx.SUB2);
                cy += 48;
            }
            for (String place : linked) {
                Kx.glass(x + pad, cy, w - 2 * pad, 40, 14);
                Kx.text(Kx.fit(AutoConfigs.shown(place), w - 2 * pad - 140, Kx.sz(13), 600), x + pad + 14, cy + (40 - Kx.sz(13)) / 2, Kx.sz(13), 600, 0xFFFFFFFF);
                if (Ui.smallPill("cfg-unlink-" + place, "Remove", x + w - pad - 6 - Ui.pillW("Remove"), cy + 4, Ui.pillW("Remove"), 32)) AutoConfigs.unlink(place);
                cy += 48;
            }
            cy += 8;
            float bx = x + pad;
            if (Ui.smallPill("cfg-link-sp", "Singleplayer", bx, cy, Ui.pillW("Singleplayer"), 40)) linkPlace(AutoConfigs.SINGLEPLAYER);
            bx += Ui.pillW("Singleplayer") + 8;
            String here = AutoConfigs.currentPlace(net.minecraft.client.MinecraftClient.getInstance());
            if (here != null && !AutoConfigs.SINGLEPLAYER.equals(here) && Ui.smallPill("cfg-link-here", "This server", bx, cy, Ui.pillW("This server"), 40)) linkPlace(here);
            cy += 52;
            float addW = Ui.pillW("Add");
            linkDraft = Kx.field("cfg-link-addr", linkDraft, "Server address, e.g. play.example.net", x + pad, cy, w - 2 * pad - addW - 8, 44, 14, null, 253);
            if (Ui.smallPill("cfg-link-add", "Add", x + w - pad - addW, cy + 2, addW, 40)) linkPlace(linkDraft);
            cy += 60;
            if (Kx.pill("cfg-link-done", "Done", x + w - pad - 160, cy, 160, 44, Kx.Pill.WHITE)) close = true;
            if (close) linkTarget = null;
        } finally {
            Kx.endModal();
        }
    }

    private void linkPlace(String place) {
        String p = AutoConfigs.normalise(place);
        if (p == null) { Kx.toast("Type a server address first"); return; }
        String before = AutoConfigs.configFor(p);
        AutoConfigs.link(p, linkTarget);
        linkDraft = "";
        Kx.toast(before != null && !before.equals(linkTarget) ? AutoConfigs.shown(p) + " moved from " + before : "Linked " + AutoConfigs.shown(p));
    }

    private void card(KxMenuScreen menu, String name, boolean active, boolean canDel, float x, float y, float w, float h) {
        boolean custom = KxProfiles.custom(name);
        Kx.glass(x, y, w, h, 22);
        Kx.gloss(x, y, w, h, 22);
        Kx.outline(x, y, w, h, 22, active ? 2 : 1, active ? 0xFFFFFFFF : 0x33FFFFFF);
        Kx.chip(active ? "Active" : "Not active", x + 18, y + 16);
        Kx.textR(custom ? "Custom" : "Built-in", x + w - 18, y + 20, Kx.sz(13), 500, Kx.SUB);
        float ny = y + 72;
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
        // auto config: where this config switches on by itself
        String places = AutoConfigs.summary(renamed);
        String linkText = Kx.fit(places.isEmpty() ? "+ Link to a server" : "Auto: " + places, w - 36, Kx.sz(12), 600);
        boolean overLink = Kx.hover("prof-link-" + name, x + 18, y + h - 16 - 36 - 30, Kx.textW(linkText, Kx.sz(12), 600) + 8, 22);
        Kx.text(linkText, x + 18, y + h - 16 - 36 - 26, Kx.sz(12), 600, overLink ? 0xFFFFFFFF : Kx.SUB2);
        String linkCfg = renamed;
        if (Kx.area("prof-link-" + name, x + 18, y + h - 16 - 36 - 30, Kx.textW(linkText, Kx.sz(12), 600) + 8, 22)) { linkTarget = linkCfg; linkDraft = ""; }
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
