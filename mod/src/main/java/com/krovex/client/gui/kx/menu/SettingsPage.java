package com.krovex.client.gui.kx.menu;

import com.krovex.client.KrovexClientMod;
import com.krovex.client.KrovexConfigPaths;
import com.krovex.client.gui.kx.Kx;
import com.krovex.client.gui.kx.Kx.Pill;
import com.krovex.client.gui.kx.KxBind;
import com.krovex.client.gui.kx.KxPrefs;
import com.krovex.client.gui.kx.KxProfiles;
import com.krovex.client.gui.kx.KxSnapshot;
import net.minecraft.client.MinecraftClient;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

/** Settings (Main.dc.html isSettings) with the General, Accessibility and Share sub-tabs, plus the share window. */
final class SettingsPage implements Page {
    /** Share window state: null, "export" or "import". Also opened from Profiles' Share buttons. */
    static String share;
    static String shareName = "", shareText = "";
    static KxSnapshot.Parsed shareRes;
    static boolean fileError;
    private static long shareAt;

    static void openShare(String kind, String name) {
        share = kind;
        shareName = name == null ? "" : name;
        shareText = "";
        shareRes = null;
        fileError = false;
        shareAt = System.nanoTime();
    }

    @Override public boolean modal() { return share != null; }

    @Override public boolean escape() {
        if (share != null) { share = null; return true; }
        return false;
    }

    @Override
    public void draw(KxMenuScreen menu, float x, float y, float w, float h, float t) {
        String[] tabs = {"General", "Accessibility", "Share"};
        float tx = x;
        for (String tab : tabs) {
            float tw = Ui.pillW(tab);
            boolean active = menu.settingsTab.equals(tab);
            if (Kx.pill("set-tab-" + tab, "", tx, y, tw, 44, Pill.GLASS)) menu.settingsTab = tab;
            if (active) Kx.box(tx, y, tw, 44, 22, Kx.on(), 0, 0);
            Kx.textC(tab, tx + tw / 2, y + (44 - Kx.sz(13)) / 2, Kx.sz(13), 700, 0xFFFFFFFF, Kx.Font.BODY);
            tx += tw + 8;
        }
        float cy = y + 44 + 12, ch = y + h - cy;
        switch (menu.settingsTab) {
            case "Accessibility" -> accessibility(menu, x, cy, w, ch, t);
            case "Share" -> shareTab(x, cy, w, ch, t);
            default -> general(menu, x, cy, w, ch, t);
        }
        if (share != null) Kx.overlay(() -> drawShareWindow(menu));
    }

    // ------------------------------------------------------------------ General

    private void general(KxMenuScreen menu, float x, float y, float w, float h, float t) {
        KxPrefs p = KxPrefs.get();
        var popup = KrovexClientMod.popupPreference();
        var pause = KrovexClientMod.escapeMenuSettings();
        String[][] rows = {
                {"Reduce animations", "Turn off menu motion and fades"},
                {"Reduce blur", "Solid panels instead of glass blur. Better FPS on slower PCs"},
                {"Click sounds", "Soft sound on clicks and toggles"},
                {"Quick popup", "The menu key opens a small popup instead of the full menu"},
                {"Custom Pause Appearance", "Use the Krovex pause screen instead of the vanilla one"},
                {"Play launch intro", "Show the Krovex logo animation when the game starts. Off goes straight to the title screen"},
                {"Custom menu", "Use the Krovex screens everywhere. Off shows the normal Minecraft screens. This menu stays"},
                {"Custom chat", "Use the Krovex chat. Off shows the normal Minecraft chat. Separate from Custom menu"}};
        float cw = (w - 12) / 2, rh = Math.min(76, (h - 5 * 12) / 6);
        float off = Kx.beginScroll("set-gen", x - 4, y - 4, w + 8, h + 8, 6 * rh + 5 * 12 + 8);
        for (int i = 0; i < rows.length; i++) {
            float rx = x + (i % 2) * (cw + 12), ry = y + (i / 2) * (rh + 12) - off;
            boolean cur = switch (i) {
                case 0 -> p.reduceAnimations; case 1 -> p.reduceBlur; case 2 -> p.clickSounds;
                case 3 -> popup.showQuickPopup(); case 4 -> pause.customPauseAppearanceEnabled();
                case 5 -> p.playIntro; case 6 -> p.customMenu; default -> p.customChat;
            };
            Kx.enter(t - Math.min(i * .07f, .28f), .5f, 12, .97f, rx + cw / 2, ry + rh / 2);
            boolean nv = Ui.toggleRow("set-" + i, rows[i][0], rows[i][1], rx, ry, cw, rh, cur);
            Kx.endEnter();
            if (nv != cur) {
                switch (i) {
                    case 0 -> p.reduceAnimations = nv; case 1 -> p.reduceBlur = nv; case 2 -> p.clickSounds = nv;
                    case 3 -> { popup.setShowQuickPopup(nv); popup.save(KrovexConfigPaths.popupPreferenceFile()); }
                    case 4 -> { pause.setCustomPauseAppearanceEnabled(nv); pause.save(KrovexConfigPaths.escapeMenuSettingsFile()); }
                    case 5 -> p.playIntro = nv; case 6 -> p.customMenu = nv; default -> p.customChat = nv;
                }
                p.save();
            }
        }
        // Menu background opacity
        float ry = y + 4 * (rh + 12) - off;
        Kx.glass(x, ry, cw, rh, 22);
        Kx.text("Menu background opacity", x + 18, ry + 14, 15, 800, 0xFFFFFFFF);
        float chipW = Kx.chipW(p.backgroundOpacity + "%", 11);
        Kx.chip(p.backgroundOpacity + "%", x + cw - 18 - chipW, ry + 12);
        float op = Kx.slider("set-bgop", x + 18, ry + rh - 14 - 28, cw - 36, 28, 0, 100, 1, p.backgroundOpacity);
        if (Math.round(op) != p.backgroundOpacity) p.backgroundOpacity = Math.round(op);
        if (ModulesPage.released("set-bgop")) p.save();
        // Menu key
        float mx = x + cw + 12;
        var key = KrovexClientMod.KROVEX_MENU_KEY;
        String label = KxBind.capturing(key) ? "Press a key…" : KxBind.name(key);
        if (Ui.buttonRow("set-menukey", "Menu key", "Opens and closes this menu", label, mx, ry, cw, rh)) KxBind.start(key, "Menu key");
        // Reset everything
        ry += rh + 12;
        Kx.glass(x, ry, cw, rh, 22);
        Kx.text("Reset everything", x + 18, ry + rh / 2 - 18, 15, 800, 0xFFFFFFFF);
        Kx.text("Back to the default modules, keys, sky and theme", x + 18, ry + rh / 2 + 2, Kx.sz(13), 500, Kx.SUB);
        float bw = Ui.pillW("Reset");
        boolean over = Kx.hover("set-reset", x + cw - 18 - bw, ry + (rh - 44) / 2, bw, 44);
        Kx.box(x + cw - 18 - bw, ry + (rh - 44) / 2, bw, 44, 22, Kx.solid(0x1AFFFFFF), 1, 0x80FFFFFF);
        if (Kx.fade("set-reset#h", over, .15f) > 0) Kx.rect(x + cw - 18 - bw, ry + (rh - 44) / 2, bw, 44, 22, 0x24FFFFFF);
        Kx.textC("Reset", x + cw - 18 - bw / 2, ry + (rh - Kx.sz(13)) / 2, Kx.sz(13), 700, 0xFFFFFFFF, Kx.Font.BODY);
        if (Kx.area("set-reset", x + cw - 18 - bw, ry + (rh - 44) / 2, bw, 44))
            Kx.confirmReset("Everything in Krovex goes back to default: modules, keys, sky, theme and HUD.", () -> { ResetAll.run(); menu.settingsTab = "General"; });
        // Auto-update: the "auto-update" module, shown here instead of on the Modules page
        var mods = KrovexClientMod.moduleStateStore();
        if (mods != null) {
            var au = mods.stateFor("auto-update");
            boolean auOn = au.enabled();
            boolean auNew = Ui.toggleRow("set-autoupdate", "Auto-update", "Gets new Krovex versions by itself. They install when you close the game", mx, ry, cw, rh, auOn);
            if (auNew != auOn) { au.setEnabled(auNew); mods.save(); }
        }
        Kx.endScroll();
    }

    // ------------------------------------------------------------------ Accessibility

    private void accessibility(KxMenuScreen menu, float x, float y, float w, float h, float t) {
        KxPrefs p = KxPrefs.get();
        // Menu size card (span 2)
        float ch = 190;
        Kx.enter(t, .5f, 12, .97f, x + w / 2, y + ch / 2);
        Kx.glass(x, y, w, ch, 22);
        Kx.text("Menu size", x + 18, y + 16, 15, 800, 0xFFFFFFFF);
        float cw = Kx.chipW(pendingScale(p) + "%", 11);
        Kx.chip(pendingScale(p) + "%", x + w - 18 - cw, y + 14);
        Kx.text("Scales the whole menu and every Krovex screen in game. The sample below shows the effect.", x + 18, y + 40, Kx.sz(13), 500, Kx.SUB);
        float v = Kx.slider("set-ui-scale", x + 18, y + 60, w - 36, 28, 80, 130, 5, pendingScale(p));
        pending = Math.round(v);
        if (ModulesPage.released("set-ui-scale")) { p.menuScale = pending; pending = -1; p.save(); }
        // sample: drawn at the chosen size relative to now
        float sy = y + 98, sh = ch - 98 - 16;
        Kx.box(x + 18, sy, w - 36, sh, 16, Kx.solid(0x731A0B3D), 1, 0x40FFFFFF);
        Kx.clip(x + 18, sy, w - 36, sh);
        float z = pendingScale(p) / (float) p.menuScale;
        var m = Kx.c.getMatrices();
        m.pushMatrix();
        m.translate(Kx.px(x + 28), Kx.px(sy + 10));
        m.scale(z, z);
        Kx.text("Sample setting", 0, 2, 15, 800, 0xFFFFFFFF);
        Kx.text("This is how text and buttons will look", 0, 22, Kx.sz(13), 500, Kx.SUB);
        Kx.glass(300, 0, Ui.pillW("Button"), 44, 22);
        Kx.textC("Button", 300 + Ui.pillW("Button") / 2, (44 - Kx.sz(13)) / 2, Kx.sz(13), 700, 0xFFFFFFFF, Kx.Font.BODY);
        m.popMatrix();
        Kx.unclip();
        Kx.endEnter();
        // toggles
        String[][] rows = {{"Larger text", "Bigger descriptions and buttons everywhere"},
                {"High contrast", "Stronger borders and darker panels"},
                {"Colour-blind friendly", "ON and OFF text on switches, and a warning mark on conflicts"}};
        float half = (w - 12) / 2, rh = 76, ry = y + ch + 12;
        for (int i = 0; i < 3; i++) {
            float rx = x + (i % 2) * (half + 12), yy = ry + (i / 2) * (rh + 12);
            boolean cur = i == 0 ? p.largerText : i == 1 ? p.highContrast : p.colourBlind;
            Kx.enter(t - .07f * (i + 1), .5f, 12, .97f, rx + half / 2, yy + rh / 2);
            boolean nv = Ui.toggleRow("acc-" + i, rows[i][0], rows[i][1], rx, yy, half, rh, cur);
            Kx.endEnter();
            if (nv != cur) {
                if (i == 0) p.largerText = nv; else if (i == 1) p.highContrast = nv; else p.colourBlind = nv;
                p.save();
            }
        }
        float rx = x + half + 12, yy = ry + rh + 12;
        Kx.enter(t - .28f, .5f, 12, .97f, rx + half / 2, yy + rh / 2);
        if (Ui.buttonRow("acc-general", "Reduce animations and blur", "Also help with motion sensitivity. Find them in General.", "Open General", rx, yy, half, rh))
            menu.settingsTab = "General";
        Kx.endEnter();
    }

    /** While the Menu size slider is dragged the value is previewed in the sample, and applied on release. */
    private int pending = -1;
    private int pendingScale(KxPrefs p) { return pending > 0 ? pending : p.menuScale; }

    // ------------------------------------------------------------------ Share tab

    private void shareTab(float x, float y, float w, float h, float t) {
        float cw = (w - 12) / 2, ch = 200;
        Kx.enter(t, .5f, 12, .97f, x + cw / 2, y + ch / 2);
        card(x, y, cw, ch, "Share code", "Share your setup",
                "Get a short code to post on Discord. Anyone can paste it to get your modules, keybinds, sky, theme and HUD layout.");
        float by = y + ch - 22 - 44;
        if (Ui.whitePill("share-get", "Get my code", x + 22, by, Ui.pillW("Get my code"), 44)) openShare("export", "My setup");
        if (Ui.smallPill("share-paste", "Paste a code", x + 22 + Ui.pillW("Get my code") + 8, by, Ui.pillW("Paste a code"), 44)) openShare("import", null);
        Kx.endEnter();
        float rx = x + cw + 12;
        Kx.enter(t - .07f, .5f, 12, .97f, rx + cw / 2, y + ch / 2);
        card(rx, y, cw, ch, "Backup file", "Save to a file",
                "The same setup as a .krovex file in your game folder. Good for backups before you try something new.");
        if (Ui.smallPill("share-save", "Save file", rx + 22, by, Ui.pillW("Save file"), 44)) saveFile();
        if (Ui.smallPill("share-open", "Open file", rx + 22 + Ui.pillW("Save file") + 8, by, Ui.pillW("Open file"), 44)) openFile();
        Kx.endEnter();
        float sy = y + ch + 12;
        Kx.enter(t - .14f, .5f, 12, .97f, x + w / 2, sy + 30);
        Kx.glass(x, sy, w, 60, 22);
        float cwid = Kx.chip("Safe", x + 18, sy + 18);
        Kx.text("A code never includes your account, Spotify sign-in, worlds or servers. Importing asks first and tells you what will change.",
                x + 18 + cwid + 12, sy + 22, Kx.sz(13), 500, Kx.SUB);
        Kx.endEnter();
    }

    private static void card(float x, float y, float w, float h, String chip, String title, String text) {
        Kx.glass(x, y, w, h, 22);
        Kx.gloss(x, y, w, h, 22);
        Kx.chip(chip, x + 22, y + 22);
        Kx.head(title, x + 22, y + 22 + 27 + 12, 18, 500, 0xFFFFFFFF);
        Kx.para(text, x + 22, y + 22 + 27 + 12 + 24 + 6, w - 44, Kx.sz(13), 500, Kx.SUB, 1.5f);
    }

    static Path backupFile() { return MinecraftClient.getInstance().runDirectory.toPath().resolve("krovex-setup.krovex"); }

    private static void saveFile() {
        try {
            KxProfiles.saveCurrent();
            Files.writeString(backupFile(), KxSnapshot.encode(KxSnapshot.capture("My setup", true)), StandardCharsets.UTF_8);
            Kx.toast("Saved krovex-setup.krovex");
        } catch (Exception e) {
            Kx.toast("Could not save the file");
        }
    }

    private static void openFile() {
        Thread th = new Thread(() -> {
            String path = org.lwjgl.util.tinyfd.TinyFileDialogs.tinyfd_openFileDialog("Open a Krovex setup file",
                    backupFile().toString(), null, "Krovex setup (*.krovex)", false);
            if (path == null) return;
            String text;
            try { text = Files.readString(Path.of(path), StandardCharsets.UTF_8).strip(); } catch (Exception e) { text = ""; }
            String code = text;
            MinecraftClient.getInstance().execute(() -> {
                openShare("import", null);
                shareText = code;
                shareRes = KxSnapshot.parse(code);
                fileError = !shareRes.ok();
            });
        }, "krovex-open-setup");
        th.setDaemon(true);
        th.start();
    }

    // ------------------------------------------------------------------ the share window

    static void drawShareWindow(KxMenuScreen menu) {
        Kx.beginModal();
        float W = Kx.W, H = Kx.H;
        Kx.rect(32, 32, W - 64, H - 64, 34, 0x99080218);
        boolean export = "export".equals(share);
        Map<String, Object> snap = export ? KxSnapshot.capture(shareName.isEmpty() ? "My setup" : shareName, true) : null;
        String code = export ? KxSnapshot.encode(snap) : "";
        String title = export ? "Share " + (shareName.isEmpty() || shareName.equals("My setup") ? "my setup" : shareName) : "Paste a share code";
        String sub = export ? "Post this code anywhere. It holds modules, keybinds, sky, theme and HUD layout, and nothing about your account."
                : "Paste a code from a friend or Discord. It becomes a new profile, so your own settings are never overwritten.";
        float w = 620, pad = 26;
        List<String> subLines = Kx.wrap(sub, w - 2 * pad, Kx.sz(14), 500);
        float h = pad + 44 + 12 + subLines.size() * Kx.sz(14) * 1.5f + 12;
        List<String> codeLines = export ? Kx.wrap(breakable(code), w - 2 * pad - 28, 12, 500) : List.of();
        if (export) h += Math.min(96, codeLines.size() * 18 + 24) + 12 + 27 + 12 + 44;
        else {
            h += 52 + 12;
            if (fileError) h += 150 + 12;
            else if (shareRes != null && !shareRes.ok()) h += 44 + 12;
            else if (shareRes != null) h += 140 + 12;
            h += 44;
        }
        h += pad;
        float x = (W - w) / 2, y = (H - h) / 2;
        float age = (System.nanoTime() - shareAt) / 1e9f;
        Kx.enter(age, .5f, 12, .97f, W / 2, H / 2);
        Kx.glass(x, y, w, h, 28, Kx.grad(160, 0xF7401E8C, 0xFA1A0B3D));
        Kx.head(title, x + pad, y + pad + 10, 20, 500, 0xFFFFFFFF);
        boolean close = Kx.pill("share-x", "✕", x + w - pad - 44, y + pad, 44, 44, Pill.GLASS);
        float cy = y + pad + 44 + 12;
        for (String l : subLines) { Kx.text(l, x + pad, cy, Kx.sz(14), 500, Kx.SUB); cy += Kx.sz(14) * 1.5f; }
        cy += 12;
        if (export) {
            float bh = Math.min(96, codeLines.size() * 18 + 24);
            Kx.glass(x + pad, cy, w - 2 * pad, bh, 16);
            Kx.clip(x + pad, cy, w - 2 * pad, bh);
            for (int i = 0; i < codeLines.size(); i++) Kx.text(codeLines.get(i), x + pad + 14, cy + 12 + i * 18, 12, 500, 0xFFFFFFFF);
            Kx.unclip();
            cy += bh + 12;
            float chx = x + pad;
            for (String c : KxSnapshot.chips(snap)) chx += Kx.chip(c, chx, cy) + 6;
            cy += 27 + 12;
            float bw = (w - 2 * pad - 10) / 2;
            if (Kx.pill("share-done", "Done", x + pad, cy, bw, 44, Pill.GLASS)) close = true;
            if (Kx.pill("share-copy", "Copy code", x + pad + bw + 10, cy, bw, 44, Pill.WHITE)) {
                MinecraftClient.getInstance().keyboard.setClipboard(code);
                Kx.toast("Code copied");
            }
        } else {
            String before = shareText;
            shareText = Kx.field("share-in", shareText, "Paste a code that starts with KRX1-", x + pad, cy, w - 2 * pad, 52, 16, null, 20000);
            if (!shareText.equals(before)) { shareRes = null; fileError = false; }
            cy += 52 + 12;
            if (fileError) {
                Kx.glass(x + pad, cy, w - 2 * pad, 150, 22);
                Kx.chip("Import · error", x + pad + 18, cy + 16, 0xFF991B1B, 11);
                Kx.head("That setup file did not load", x + pad + 18, cy + 52, 18, 500, 0xFFFFFFFF);
                Kx.text("The file is not a Krovex setup or is damaged. Nothing was changed.", x + pad + 18, cy + 80, Kx.sz(14), 500, Kx.SUB);
                if (Ui.smallPill("share-another", "Choose another file", x + pad + 18, cy + 150 - 14 - 36, Ui.pillW("Choose another file"), 36)) openFile();
                cy += 150 + 12;
            } else if (shareRes != null && !shareRes.ok()) {
                Kx.box(x + pad, cy, w - 2 * pad, 44, 14, Kx.solid(0xFF7F1D1D), 1, 0x4DFFFFFF);
                Kx.text(Kx.fit(shareRes.msg(), w - 2 * pad - 28, Kx.sz(13), 700), x + pad + 14, cy + (44 - Kx.sz(13)) / 2, Kx.sz(13), 700, 0xFFFFFFFF);
                cy += 44 + 12;
            } else if (shareRes != null) {
                Kx.box(x + pad, cy, w - 2 * pad, 140, 14, Kx.solid(0x991A0B3D), 1, 0x40FFFFFF);
                Kx.text(shareRes.msg(), x + pad + 14, cy + 12, 14, 800, 0xFFFFFFFF);
                float chx = x + pad + 14;
                for (String c : KxSnapshot.chips(shareRes.snap())) chx += Kx.chip(c, chx, cy + 38) + 6;
                Kx.para("Importing adds a new profile and switches to it. Your current settings stay saved in your own profile, so nothing is lost. Switch back any time in Profiles.",
                        x + pad + 14, cy + 74, w - 2 * pad - 28, Kx.sz(13), 500, Kx.SUB, 1.4f);
                cy += 140 + 12;
            }
            float bw = (w - 2 * pad - 20) / 3;
            if (Kx.pill("share-cancel", "Cancel", x + pad, cy, bw, 44, Pill.GLASS)) close = true;
            if (Kx.pill("share-check", "Check code", x + pad + bw + 10, cy, bw, 44, Pill.GLASS)) { shareRes = KxSnapshot.parse(shareText); fileError = false; }
            boolean ready = shareRes != null && shareRes.ok();
            Kx.pushAlpha(ready ? 1 : .4f);
            boolean apply = Ui.whitePill("share-apply", "Import as new profile", x + pad + 2 * (bw + 10), cy, bw, 44);
            Kx.popAlpha();
            if (apply) {
                KxSnapshot.Parsed r = ready ? shareRes : KxSnapshot.parse(shareText);
                if (!r.ok()) shareRes = r;
                else if (KxProfiles.full()) shareRes = new KxSnapshot.Parsed(false, "Profile limit reached. Delete a profile first, then import again.", null);
                else { KxProfiles.importSnapshot(r.snap()); close = true; }
            }
        }
        Kx.endEnter();
        if (Kx.pressPending() && !Kx.over(x, y, w, h) && !overDialog(x, y, w, h)) close = true;
        Kx.endModal();
        if (close) share = null;
    }

    private static boolean overDialog(float x, float y, float w, float h) {
        return Kx.pressX() >= x && Kx.pressY() >= y && Kx.pressX() < x + w && Kx.pressY() < y + h;
    }

    /** Lets a long code wrap: a space every 48 characters (only for display). */
    private static String breakable(String s) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < s.length(); i += 48) { if (i > 0) b.append(' '); b.append(s, i, Math.min(s.length(), i + 48)); }
        return b.toString();
    }
}
