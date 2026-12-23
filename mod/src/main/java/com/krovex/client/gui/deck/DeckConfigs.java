package com.krovex.client.gui.deck;

import com.krovex.client.gui.deck.DeckHits.Cursor;
import com.krovex.client.gui.deck.DeckType.Style;
import com.krovex.client.gui.kx.AutoConfigs;
import com.krovex.client.gui.kx.Kx;
import com.krovex.client.gui.kx.KxProfiles;
import com.krovex.client.gui.kx.KxSnapshot;
import net.minecraft.client.MinecraftClient;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * The Configs page of the new menu (the classic menu keeps {@code ProfilesPage}): action buttons, one card per config,
 * and its own share / paste / delete windows, all drawn with the deck engine inside the menu panel. Page id "Profiles".
 */
final class DeckConfigs {
    private DeckConfigs() {}

    static final String PAGE = "Profiles";
    private static final float X = DeckMenuScreen.GRID_LEFT, W = DeckMenuScreen.RIGHT - X;
    private static final float ROW_Y = DeckMenuScreen.BODY_T + 14, ROW_H = 34;
    private static final float TOP = ROW_Y + ROW_H + 14, BOTTOM = DeckMenuScreen.FOOT_T - 6;
    private static final float CARD_W = (W - 28) / 3, CARD_H = 172, GAP = 14;

    private static final int NONE = 0, SHARE = 1, PASTE = 2, DELETE = 3, LINK = 4;
    private static int window = NONE;
    private static float scroll, maxScroll;
    private static String renaming;              // config being renamed, or null
    private static String draft = "";            // its new name while typing
    private static String renamedFrom, renamedTo;   // the rename this very press saved (see named)
    private static String code = "";             // share window: the code; paste window: what was pasted
    private static String target = "";           // share / delete window: the config
    private static List<String> chips = List.of();
    private static KxSnapshot.Parsed parsed;

    static void reset() {
        window = NONE;
        renaming = null;
        scroll = 0;
        code = "";
        parsed = null;
    }

    /** True while keys belong to this page. */
    static boolean busy() { return window != NONE || renaming != null; }

    // ------------------------------------------------------------------ drawing (inside the menu's deck frame)

    static void draw() {
        List<String> names = new ArrayList<>();
        for (var p : KxProfiles.all()) names.add(p.name());
        String active = KxProfiles.active();

        float bx = X;
        String share = "Share my config";
        float sw = DeckType.width(Style.BUTTON, share) + 40;
        DeckPauseKit.primary("cfg:share", share, bx, ROW_Y, sw, ROW_H, true, () -> openShare(active));
        bx += sw + 10;
        bx = button("cfg:paste", "Paste a code", bx, ROW_Y, ROW_H, () -> openPaste("")) + 10;
        bx = button("cfg:save", "Save to file", bx, ROW_Y, ROW_H, DeckConfigs::saveFile) + 10;
        button("cfg:open", "Open file", bx, ROW_Y, ROW_H, DeckConfigs::openFile);
        String count = names.size() + " / " + KxProfiles.MAX;
        DeckType.drawRight(Style.VALUE, count, DeckMenuScreen.RIGHT, ROW_Y + ROW_H / 2, DeckTheme.MUTED);
        // master switch of auto configs (default off), left of the count
        boolean auto = AutoConfigs.enabled();
        float swx = DeckMenuScreen.RIGHT - DeckType.width(Style.VALUE, count) - 24 - 40;
        DeckControls.toggle(swx, ROW_Y + (ROW_H - 24) / 2, DeckAnim.smooth("cfg:auto:t", auto ? 1 : 0).to(auto ? 1 : 0, 160));
        String autoLabel = "Auto configs";
        float lw = DeckType.width(Style.LABEL, autoLabel);
        DeckType.draw(Style.LABEL, autoLabel, swx - 10 - lw, ROW_Y + ROW_H / 2, auto ? DeckTheme.TEXT : DeckTheme.TEXT_2);
        DeckHits.add("cfg:auto", swx - 10 - lw, ROW_Y, lw + 10 + 40, ROW_H, Cursor.HAND, () -> {
            AutoConfigs.setEnabled(!AutoConfigs.enabled());
            Kx.toast(AutoConfigs.enabled() ? "Auto configs on: linked configs switch when you join" : "Auto configs off");
        });

        int cards = names.size() + (KxProfiles.full() ? 0 : 1);
        int rows = (cards + 2) / 3;
        maxScroll = Math.max(0, rows * (CARD_H + GAP) - GAP - (BOTTOM - TOP));
        scroll = Math.clamp(scroll, 0, maxScroll);
        DeckGfx.clip(X - 8, TOP, W + 16, BOTTOM - TOP);
        DeckHits.pushClip(X - 8, TOP, W + 16, BOTTOM - TOP);
        try {
            for (int i = 0; i < cards; i++) {
                float x = X + (i % 3) * (CARD_W + GAP), y = TOP + (i / 3) * (CARD_H + GAP) - scroll;
                if (y > BOTTOM || y + CARD_H < TOP) continue;
                if (i < names.size()) card(names.get(i), names.get(i).equals(active), names.size() > 1, x, y);
                else newCard(names.size(), x, y);
            }
        } finally {
            DeckHits.popClip();
            DeckGfx.unclip();
        }
        if (window != NONE) window();
    }

    private static void card(String name, boolean active, boolean canDelete, float x, float y) {
        DeckPauseKit.card(x, y, CARD_W, CARD_H, 16);
        if (active) DeckGfx.ring(x, y, CARD_W, CARD_H, 16, DeckTheme.a(DeckTheme.palette().hoverBorder(), .85));
        boolean custom = KxProfiles.custom(name);
        DeckType.draw(Style.CHIP, custom ? "custom" : "built-in", x + 19, y + 24, DeckTheme.MUTED);
        if (active) DeckPauseKit.tag("active", x + CARD_W - 19 - DeckPauseKit.tagWidth("active"), y + 24);

        if (name.equals(renaming)) {
            field("cfg:rename", draft, "Name", x + 13, y + 40, CARD_W - 26, 34, true, () -> {});
        } else {
            String shown = DeckPauseKit.fit(Style.NAME, name, CARD_W - 64);
            DeckType.draw(Style.NAME, shown, x + 19, y + 57, DeckTheme.TEXT);
            if (custom) {
                float nw = DeckType.width(Style.NAME, shown);
                String id = "cfg:name:" + name;
                boolean over = DeckHits.isTop(id);
                DeckType.draw(Style.LABEL, "rename", x + 19 + nw + 10, y + 57, over ? DeckTheme.TEXT : DeckTheme.MUTED);
                DeckHits.add(id, x + 19, y + 44, nw + 62, 26, Cursor.HAND, () -> { renaming = named(name); draft = renaming; });
            }
        }
        DeckType.draw(Style.DESC, DeckPauseKit.fit(Style.DESC, KxProfiles.desc(name), CARD_W - 38), x + 19, y + 88, DeckTheme.TEXT_2);
        // auto config: where this config switches on by itself; click to link a server or singleplayer
        String places = AutoConfigs.summary(name);
        String linkId = "cfg:link:" + name;
        boolean overLink = DeckHits.isTop(linkId);
        String linkText = places.isEmpty() ? "+ Link to a server" : "Auto: " + places;
        String linkShown = DeckPauseKit.fit(Style.LABEL, linkText, CARD_W - 38);
        int linkColour = overLink ? DeckTheme.TEXT : places.isEmpty() ? DeckTheme.MUTED : AutoConfigs.enabled() ? DeckTheme.TEXT_2 : DeckTheme.MUTED;
        DeckType.draw(Style.LABEL, linkShown, x + 19, y + 110, linkColour);
        DeckHits.add(linkId, x + 19, y + 100, DeckType.width(Style.LABEL, linkShown) + 8, 20, Cursor.HAND, () -> openLink(name));

        float by = y + CARD_H - 48, bx = x + 19;
        if (active) {
            DeckPauseKit.primary("cfg:use:" + name, "In use", bx, by, 76, 32, false, () -> {});
        } else {
            DeckPauseKit.primary("cfg:use:" + name, "Use", bx, by, 76, 32, true, () -> { renaming = null; KxProfiles.switchTo(named(name)); });
        }
        bx += 84;
        bx = button("cfg:dup:" + name, "Copy", bx, by, 32, () -> {
            if (KxProfiles.full()) Kx.toast("Config limit reached");
            else { KxProfiles.duplicate(named(name)); Kx.toast(named(name) + " duplicated"); }
        }) + 8;
        button("cfg:shr:" + name, "Share", bx, by, 32, () -> openShare(name));
        if (canDelete) {
            float s = 32;
            DeckPauseKit.iconButton("cfg:del:" + name, "M5 7h14M10 7V5h4v2M8 7l1 12h6l1-12", x + CARD_W - 19 - s, by, s, false, 16, 1.8f,
                    () -> { target = named(name); window = DELETE; });
        }
    }

    private static void newCard(int count, float x, float y) {
        String id = "cfg:new";
        boolean over = DeckHits.isTop(id);
        DeckGfx.box(x, y, CARD_W, CARD_H, 16, DeckControls.solid(DeckTheme.a(0xFFFFFF, over ? .07 : .03)), DeckTheme.LINE_2, 0);
        DeckType.drawCentre(Style.BUTTON, "+ New config", x + CARD_W / 2, y + CARD_H / 2, over ? DeckTheme.TEXT : DeckTheme.TEXT_2);
        DeckHits.add(id, x, y, CARD_W, CARD_H, Cursor.HAND, () -> {
            String made = KxProfiles.createAndUse("Custom " + (count + 1), "Your own layout");
            renaming = made;
            draft = made;
        });
    }

    /** A quiet outline button; returns its right edge. */
    private static float button(String id, String label, float x, float y, float h, Runnable press) {
        float w = DeckType.width(Style.BUTTON, label) + 32;
        boolean over = DeckHits.isTop(id);
        float r = DeckTheme.pill(h);
        DeckGfx.box(x, y, w, h, r, DeckControls.solid(over ? DeckTheme.a(0xFFFFFF, .09) : DeckTheme.CHIP_BG),
                over ? DeckTheme.a(DeckTheme.palette().hoverBorder(), .70) : DeckTheme.LINE_2, 0);
        DeckType.drawCentre(Style.BUTTON, label, x + w / 2, y + h / 2, over ? DeckTheme.TEXT : DeckTheme.TEXT_2);
        DeckHits.add(id, x, y, w, h, Cursor.HAND, press);
        return x + w;
    }

    private static void field(String id, String text, String hint, float x, float y, float w, float h, boolean focused, Runnable press) {
        DeckGfx.box(x, y, w, h, 12, DeckControls.solid(DeckTheme.INPUT_BG),
                focused ? DeckTheme.SEARCH_BORDER_ACTIVE : DeckTheme.LINE_2, 0);
        String shown = text.substring(Math.max(0, text.length() - 300));   // more never fits, and measuring a whole code is slow
        while (shown.length() > 1 && DeckType.width(Style.NAV, shown) > w - 30) shown = shown.substring(1);   // keep the end visible
        if (text.isEmpty()) DeckType.draw(Style.NAV, hint, x + 14, y + h / 2, DeckTheme.SEARCH_PLACEHOLDER);
        else DeckType.draw(Style.NAV, shown, x + 14, y + h / 2, DeckTheme.TEXT);
        if (focused && (DeckGfx.nowMs() / 500) % 2 == 0) {
            float tw = text.isEmpty() ? 0 : DeckType.width(Style.NAV, shown);
            DeckGfx.rect(x + 15 + tw, y + h / 2 - 8, 1, 16, DeckTheme.TEXT);
        }
        DeckHits.add(id, x, y, w, h, Cursor.IBEAM, press);
    }

    // ------------------------------------------------------------------ windows

    private static void window() {
        float[] win = DeckGfx.window();
        DeckGfx.rect(win[0], win[1], win[2], win[3], DeckTheme.a(DeckTheme.BG, .72));
        DeckHits.add("cfg:dim", win[0], win[1], win[2], win[3], Cursor.ARROW, DeckConfigs::reset);
        List<String> linked = window == LINK ? AutoConfigs.placesOf(target) : List.of();
        float w = 600, h = window == SHARE ? 340 : window == PASTE ? 330 : window == LINK ? 316 + Math.max(1, linked.size()) * 38 : 190;
        // centred on the window (the dim covers it), not the panel: they differ with the sidebar on
        float x = win[0] + (win[2] - w) / 2, y = win[1] + (win[3] - h) / 2, ix = x + 28, iw = w - 56;
        DeckPauseKit.panel(x, y, w, h);
        DeckHits.add("cfg:window", x, y, w, h, Cursor.ARROW, null);
        String title = window == SHARE ? "Share " + target : window == PASTE ? "Paste a code" : window == LINK ? "Auto config: " + target : "Delete " + target + "?";
        DeckType.draw(Style.PV_TITLE, DeckPauseKit.fit(Style.PV_TITLE, title, iw - 50), ix, y + 36, DeckTheme.TEXT);
        DeckPauseKit.iconButton("cfg:close", "M7 7l10 10M17 7L7 17", x + w - 60, y + 20, 32, true, 14, 2, DeckConfigs::close);

        if (window == SHARE) {
            text("Send this code to anyone. It holds every module, on or off, with its settings, your themes, skies and HUD layout. Nothing about your account.", ix, y + 70, iw);
            float by = y + 110;
            DeckGfx.box(ix, by, iw, 110, 12, DeckControls.solid(DeckTheme.INPUT_BG), DeckTheme.LINE_2, 0);
            int per = Math.max(10, (int) ((iw - 28) / DeckType.width(Style.VALUE, "W")));
            for (int i = 0; i < 5 && i * per < code.length(); i++) {
                String line = code.substring(i * per, Math.min(code.length(), (i + 1) * per));
                if (i == 4 && code.length() > 5 * per) line = line.substring(0, Math.max(0, line.length() - 3)) + "...";
                DeckType.draw(Style.VALUE, line, ix + 14, by + 19 + i * 18, DeckTheme.TEXT_2);
            }
            chips(chips, ix, y + 244);
            float bw = (iw - 12) / 2;
            flat("cfg:done", "Done", ix, y + h - 62, bw, DeckConfigs::close);
            DeckPauseKit.primary("cfg:copy", "Copy code", ix + bw + 12, y + h - 62, bw, 40, true, () -> {
                MinecraftClient.getInstance().keyboard.setClipboard(code);
                Kx.toast("Code copied");
            });
        } else if (window == PASTE) {
            text("Paste a code from a friend. It is added as a new config, so your own settings are never overwritten.", ix, y + 70, iw);
            field("cfg:code", code, "A code that starts with KRX", ix, y + 108, iw - 92, 42, true, () -> {});
            flat("cfg:clip", "Paste", ix + iw - 82, y + 109, 82, () -> setCode(MinecraftClient.getInstance().keyboard.getClipboard()));
            boolean ok = parsed != null && parsed.ok();
            if (parsed != null) {
                DeckType.draw(Style.DESC, DeckPauseKit.fit(Style.DESC, parsed.msg(), iw), ix, y + 178, ok ? DeckTheme.TEXT : 0xFFFF9C9C);
                if (ok) chips(chips, ix, y + 210);
            }
            float bw = (iw - 12) / 2;
            flat("cfg:cancel", "Cancel", ix, y + h - 62, bw, DeckConfigs::close);
            DeckPauseKit.primary("cfg:add", "Add to my configs", ix + bw + 12, y + h - 62, bw, 40, ok, DeckConfigs::add);
        } else if (window == LINK) {
            linkWindow(linked, x, y, w, h, ix, iw);
        } else {
            text("The settings and HUD layout saved in it are removed. This cannot be undone.", ix, y + 72, iw);
            float bw = (iw - 12) / 2;
            flat("cfg:cancel", "Cancel", ix, y + h - 62, bw, DeckConfigs::close);
            DeckPauseKit.danger("cfg:really", "Delete config", null, ix + bw + 12, y + h - 62, bw, 40, true, () -> {
                String next = KxProfiles.delete(target);
                Kx.toast(target + " deleted" + (next != null ? ". Now using " + next : ""));
                window = NONE;
            });
        }
    }

    private static void text(String s, float x, float y, float w) {
        for (String line : DeckType.wrap(Style.DESC, s, w)) {
            DeckType.draw(Style.DESC, line, x, y, DeckTheme.TEXT_2);
            y += 20;
        }
    }

    private static void chips(List<String> list, float x, float cy) {
        for (String c : list) x += DeckPauseKit.tag(c, x, cy) + 8;
    }

    private static void flat(String id, String label, float x, float y, float w, Runnable press) {
        boolean over = DeckHits.isTop(id);
        DeckGfx.box(x, y, w, 40, DeckTheme.pill(40), DeckControls.solid(over ? DeckTheme.a(0xFFFFFF, .09) : DeckTheme.CHIP_BG),
                over ? DeckTheme.a(DeckTheme.palette().hoverBorder(), .70) : DeckTheme.LINE_2, 0);
        DeckType.drawCentre(Style.BUTTON, label, x + w / 2, y + 20, DeckTheme.TEXT);
        DeckHits.add(id, x, y, w, 40, Cursor.HAND, press);
    }

    /** The auto config window: the places this config is linked to, and ways to add one. */
    private static void linkWindow(List<String> linked, float x, float y, float w, float h, float ix, float iw) {
        text(AutoConfigs.enabled()
                ? "Joining a linked place switches to this config. Leaving puts your earlier config back. Only on join and leave."
                : "Auto configs are off. Turn them on at the top of the page, then joining a linked place switches to this config.", ix, y + 70, iw);
        float ly = y + 124;
        if (linked.isEmpty()) {
            DeckType.draw(Style.DESC, "Not linked yet.", ix, ly + 14, DeckTheme.MUTED);
        }
        for (String place : linked) {
            DeckGfx.box(ix, ly, iw, 30, 10, DeckControls.solid(DeckTheme.INPUT_BG), DeckTheme.LINE_2, 0);
            DeckType.draw(Style.NAV, DeckPauseKit.fit(Style.NAV, AutoConfigs.shown(place), iw - 120), ix + 14, ly + 15, DeckTheme.TEXT);
            String id = "cfg:unlink:" + place;
            boolean over = DeckHits.isTop(id);
            DeckType.drawRight(Style.LABEL, "Remove", ix + iw - 14, ly + 15, over ? 0xFFFF9C9C : DeckTheme.TEXT_2);
            DeckHits.add(id, ix + iw - 80, ly, 80, 30, Cursor.HAND, () -> AutoConfigs.unlink(place));
            ly += 38;
        }
        if (linked.isEmpty()) ly += 38;
        // add: singleplayer, the server you are on, or a typed address
        float by = ly + 8;
        String here = AutoConfigs.currentPlace(MinecraftClient.getInstance());
        float bx = button("cfg:link:sp", "Singleplayer", ix, by, 34, () -> linkPlace(AutoConfigs.SINGLEPLAYER)) + 8;
        if (here != null && !AutoConfigs.SINGLEPLAYER.equals(here)) button("cfg:link:here", "This server", bx, by, 34, () -> linkPlace(here));
        field("cfg:addr", code, "Server address, e.g. play.example.net", ix, by + 46, iw - 92, 40, true, () -> {});
        flat("cfg:link:add", "Add", ix + iw - 82, by + 46, 82, () -> linkPlace(code));
        DeckPauseKit.primary("cfg:link:done", "Done", ix + iw - 160, y + h - 62, 160, 40, true, DeckConfigs::close);
    }

    private static void linkPlace(String place) {
        String p = AutoConfigs.normalise(place);
        if (p == null) { Kx.toast("Type a server address first"); return; }
        String before = AutoConfigs.configFor(p);
        AutoConfigs.link(p, target);
        code = "";
        Kx.toast(before != null && !before.equals(target) ? AutoConfigs.shown(p) + " moved from " + before : "Linked " + AutoConfigs.shown(p));
    }

    // ------------------------------------------------------------------ actions

    private static void openLink(String card) {
        commitRename();
        target = named(card);
        code = "";
        window = LINK;
    }

    private static void close() {
        window = NONE;
        code = "";
        parsed = null;
    }

    private static void openShare(String card) {
        commitRename();
        String name = named(card);
        if (name.equals(KxProfiles.active())) KxProfiles.saveCurrent();
        var snap = KxProfiles.shared(name);
        code = KxSnapshot.encode(snap);
        chips = KxSnapshot.chips(snap);
        target = name;
        window = SHARE;
    }

    private static void openPaste(String text) {
        commitRename();
        window = PASTE;
        setCode(text);
    }

    private static void setCode(String text) {
        code = text == null ? "" : text.strip();
        // one character over the limit is enough for parse() to say that it is too long
        if (code.length() > KxSnapshot.MAX_CODE) code = code.substring(0, KxSnapshot.MAX_CODE + 1);
        parsed = code.isEmpty() ? null : KxSnapshot.parse(code);
        chips = parsed != null && parsed.ok() ? KxSnapshot.chips(parsed.snap()) : List.of();
    }

    private static void add() {
        if (parsed == null || !parsed.ok()) return;
        if (KxProfiles.full()) {
            parsed = new KxSnapshot.Parsed(false, "Config limit reached. Delete a config first.", null);
            return;
        }
        KxProfiles.importSnapshot(parsed.snap());
        close();
    }

    private static Path backupFile() { return MinecraftClient.getInstance().runDirectory.toPath().resolve("krovex-setup.krovex"); }

    private static void saveFile() {
        try {
            KxProfiles.saveCurrent();
            Files.writeString(backupFile(), KxSnapshot.encode(KxSnapshot.capture("My setup", true)), StandardCharsets.UTF_8);
            Kx.toast("Saved krovex-setup.krovex in the game folder");
        } catch (Exception e) {
            Kx.toastFailed("Could not save the file");
        }
    }

    private static void openFile() {
        Thread t = new Thread(() -> {
            String path = org.lwjgl.util.tinyfd.TinyFileDialogs.tinyfd_openFileDialog("Open a Krovex setup file",
                    backupFile().toString(), null, "Krovex setup (*.krovex)", false);
            if (path == null) return;
            String read;
            try { read = KxSnapshot.readFile(Path.of(path)); }
            catch (Exception e) { read = "unreadable file"; }
            String text = read;
            MinecraftClient.getInstance().execute(() -> openPaste(text));
        }, "krovex-open-setup");
        t.setDaemon(true);
        t.start();
    }

    private static void commitRename() {
        if (renaming == null) return;
        String from = renaming, to = draft.strip();
        renaming = null;
        renamedFrom = from;
        renamedTo = KxProfiles.rename(from, to);
    }

    /** A press on a card's button first saves the name being typed, so the button may still carry the old one. */
    private static String named(String card) { return card.equals(renamedFrom) ? renamedTo : card; }

    // ------------------------------------------------------------------ input

    /** Before a left press: clicking anywhere but the name box saves the new name. */
    static void pressed(String top) {
        renamedFrom = null;
        if (renaming != null && !"cfg:rename".equals(top)) commitRename();
    }

    static void wheel(float amount) {
        if (window == NONE) scroll = Math.clamp(scroll - amount * 48, 0, maxScroll);
    }

    /** Keys while a window is open or a name is being typed. */
    static boolean key(int key, int modifiers) {
        if (!busy()) return false;
        if (key == 256) {                                   // Esc
            if (window != NONE) close(); else renaming = null;
        } else if (key == 257 || key == 335) {              // Enter
            if (window == PASTE) add(); else if (window == LINK) linkPlace(code); else if (renaming != null) commitRename();
        } else if (key == 259) {                            // Backspace
            boolean all = (modifiers & 2) != 0;
            if (window == PASTE) setCode(all || code.isEmpty() ? "" : code.substring(0, code.length() - 1));
            else if (window == LINK) code = all || code.isEmpty() ? "" : code.substring(0, code.length() - 1);
            else if (renaming != null) draft = all || draft.isEmpty() ? "" : draft.substring(0, draft.length() - 1);
        } else if (key == 86 && (modifiers & 2) != 0) {     // Ctrl+V
            String clip = MinecraftClient.getInstance().keyboard.getClipboard();
            if (window == PASTE) setCode(clip);
            else if (window == LINK) code = clip == null ? "" : clip.strip();
            else if (renaming != null) type(clip);
        }
        return true;
    }

    static boolean type(String s) {
        if (!busy()) return false;
        for (char c : s.toCharArray()) {
            if (Character.isISOControl(c)) continue;
            if (window == PASTE) setCode(code + c);
            else if (window == LINK) { if (code.length() < 253) code += c; }
            else if (renaming != null && draft.length() < 32) draft += c;
        }
        return true;
    }
}
