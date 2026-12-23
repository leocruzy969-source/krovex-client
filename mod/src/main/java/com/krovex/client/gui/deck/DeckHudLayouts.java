package com.krovex.client.gui.deck;

import com.krovex.client.KrovexClientMod;
import com.krovex.client.features.KeybindConflicts;
import com.krovex.client.gui.deck.DeckHits.Cursor;
import com.krovex.client.gui.deck.DeckType.Style;
import com.krovex.client.gui.kx.Kx;
import com.krovex.client.gui.kx.menu.HudStage;
import com.krovex.client.hud.HudLayout;
import com.krovex.client.hud.HudLayouts;
import com.krovex.client.hud.HudPreset;
import com.krovex.client.hud.HudProfile;
import com.krovex.client.hud.HudProfileStore;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.input.KeyInput;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The contents of the HUD layouts window: like the HUD Editor, a list on the left and your screen with the real
 * widgets on the right (drawn by {@link HudStage} between {@link #draw} and {@link #drawOver}), plus the key and the switch
 * by scoreboard title. Pointing at a layout or a ready-made one shows it. Eight layouts always fit, so nothing scrolls.
 */
final class DeckHudLayouts {
    private static final float W = 1180, PAD = 28, GAP = 14, LIST_W = 296, BOX_W = W - 2 * PAD - LIST_W - 18, BOX_H = 456;
    private static final float HEAD = 86, AUTO_H = 58, BODY = 522, H = HEAD + AUTO_H + GAP + BODY + 46;
    private static final String PENCIL = "M4 20h4L19 9l-4-4L4 16zM13 7l4 4", COPY = "M8 8h12v12H8zM16 8V4H4v12h4",
            BIN = "M5 7h14M10 7V5h4v2M8 7l1 12h6l1-12", CLOSE = "M7 7l10 10M17 7L7 17";

    private static final int NONE = 0, DELETE = 1, WORDS = 2, KEY = 3;
    private final Runnable close;
    private int window = NONE;
    private String target = "";                    // the layout a window is about
    private String renaming, renamedFrom, renamedTo;
    private final DeckLine line = new DeckLine(HudLayout.MAX_WORD), nameLine = new DeckLine(HudLayout.MAX_NAME);
    private boolean listening;
    private InputUtil.Key wantedKey;
    private String keyUsers = "";
    private String note = "";
    private long noteAt;
    private String tip;                            // label of the icon button under the mouse
    private float tipX, tipY;
    private String view = "";                      // the layout picked in the list; "" = the one in use
    private HudLayout shown;                       // what the stage draws this frame
    private final Map<String, Integer> counts = new HashMap<>();
    private long countedAt;
    private float[] stage;                         // its box, design px
    private final Map<HudPreset, HudLayout> presets = new EnumMap<>(HudPreset.class);

    DeckHudLayouts(Runnable close) { this.close = close; }

    private static HudProfileStore store() { return KrovexClientMod.hudProfileStore(); }
    private static HudProfile config() { return store().active(); }

    // ------------------------------------------------------------------ drawing (inside a deck frame)

    void draw() {
        HudProfile p = config();
        float[] win = DeckGfx.window();
        float x = win[0] + (win[2] - W) / 2, y = win[1] + (win[3] - H) / 2, right = x + W - PAD;
        tip = null;
        DeckPauseKit.panel(x, y, W, H);
        x += PAD;
        DeckType.draw(Style.PV_TITLE, "HUD layouts", x, y + 36, DeckTheme.TEXT);
        DeckType.draw(Style.DESC, DeckPauseKit.fit(Style.DESC, "Config: " + p.name() + ".  Each layout keeps its own modules, places and sizes.", 620),
                x, y + 60, DeckTheme.TEXT_2);
        DeckPauseKit.iconButton("hl:close", CLOSE, right - 34, y + 30, 34, true, 14, 2, close);
        keyButton(right - 34 - 14, y + 30);

        autoRow(x, y + HEAD, W - 2 * PAD);

        List<HudLayout> all = p.layouts();
        float top = y + HEAD + AUTO_H + GAP;
        HudLayout picked = p.findLayout(view), look = null;
        if (picked == null) picked = p.inUse();
        HudPreset ready = null;
        for (int i = 0; i < all.size(); i++) {
            row(p, all.get(i), all.get(i) == picked, x, top + i * 44);
            if (window == NONE && DeckHits.isTop("hl:row:" + all.get(i).name())) look = all.get(i);
        }
        if (!p.full()) ready = newRows(x, top + all.size() * 44 + 10);
        if (ready != null) look = presets.computeIfAbsent(ready, k -> k.make(k.title));
        if (look == null) look = picked;
        shown = look;

        // your screen: the shape of the window, inside a box of fixed size
        float bx = right - BOX_W;
        MinecraftClient mc = MinecraftClient.getInstance();
        float shape = mc == null || mc.getWindow() == null ? 16 / 9f : mc.getWindow().getFramebufferWidth() / (float) Math.max(1, mc.getWindow().getFramebufferHeight());
        float sw = Math.min(BOX_W, BOX_H * shape), sh = sw / shape;
        DeckGfx.box(bx, top, BOX_W, BOX_H, 12, DeckControls.solid(DeckTheme.a(DeckTheme.INK, .45)), DeckTheme.LINE, 0);
        stage = new float[] {bx + (BOX_W - sw) / 2, top + (BOX_H - sh) / 2, sw, sh};
        bar(p, look, ready, bx, top + BOX_H + 12);
        float fy = y + H - 24;
        boolean fresh = DeckGfx.nowMs() - noteAt < 3200 && !note.isEmpty();
        DeckType.draw(Style.LABEL, fresh ? note : "Moving a widget or switching a HUD module changes the layout in use.", x, fy,
                fresh ? DeckTheme.TEXT : DeckTheme.MUTED);
        DeckType.drawRight(Style.VALUE, all.size() + " / " + HudProfile.MAX_LAYOUTS, right, fy, DeckTheme.MUTED);
    }

    /** The real widgets; between {@link #draw} and {@link #drawOver}, inside a Kx frame. */
    void drawStage() {
        if (shown == null || stage == null) return;
        if (DeckGfx.nowMs() - countedAt > 400) {
            countedAt = DeckGfx.nowMs();
            counts.clear();
            for (HudLayout l : config().layouts()) counts.put(l.name(), HudStage.count(l));
        }
        float u = Kx.u;
        float x = DeckGfx.physX(stage[0]) / u, y = DeckGfx.physY(stage[1]) / u;
        HudStage.draw(shown, x, y, stage[2] * DeckGfx.s() / u, stage[3] * DeckGfx.s() / u);
    }

    /** What lies over the widgets: the frame of the stage, tooltips and windows. A second deck pass. */
    void drawOver() {
        if (stage != null) DeckGfx.ring(stage[0], stage[1], stage[2], stage[3], 3, DeckTheme.LINE_2);
        if (tip != null && window == NONE) tooltip();
        if (window != NONE) window(DeckGfx.window());
    }

    private void keyButton(float right, float y) {
        KeyBinding b = HudLayouts.KEY;
        String label = listening ? "Press a key" : b == null || b.isUnbound() ? "Not set" : b.getBoundKeyLocalizedText().getString();
        label = DeckPauseKit.fit(Style.BUTTON, label, 150);
        float w = Math.max(84, DeckType.width(Style.BUTTON, label) + 32), x = right - w, h = 34;
        boolean over = DeckHits.isTop("hl:key");
        DeckGfx.box(x, y, w, h, DeckTheme.pill(h), DeckControls.solid(over ? DeckTheme.a(0xFFFFFF, .09) : DeckTheme.CHIP_BG),
                listening ? DeckTheme.SEARCH_BORDER_ACTIVE : over ? DeckTheme.a(DeckTheme.palette().hoverBorder(), .70) : DeckTheme.LINE_2, 0);
        DeckType.drawCentre(Style.BUTTON, label, x + w / 2, y + h / 2, listening || over ? DeckTheme.TEXT : DeckTheme.TEXT_2);
        DeckHits.add("hl:key", x, y, w, h, Cursor.HAND, () -> { listening = b != null && !listening; });
        DeckType.drawRight(Style.LABEL, listening ? "Esc clears it" : "Key for the next layout", x - 12, y + h / 2, DeckTheme.TEXT_2);
    }

    private void autoRow(float x, float y, float w) {
        boolean on = store().autoLayouts();
        DeckGfx.box(x, y, w, AUTO_H, 14, DeckControls.solid(DeckTheme.a(0xFFFFFF, .04)), DeckTheme.LINE, 0);
        DeckType.draw(Style.NAME, "Switch by itself", x + 19, y + 20, DeckTheme.TEXT);
        DeckType.draw(Style.LABEL, "When the scoreboard title has one of a layout's words, that layout is used. When the title is gone, your earlier one comes back.",
                x + 19, y + 40, DeckTheme.TEXT_2);
        DeckControls.toggle(x + w - 19 - 40, y + (AUTO_H - 24) / 2, DeckAnim.smooth("hl:auto:t", on ? 1 : 0).to(on ? 1 : 0, 160));
        DeckHits.add("hl:auto", x, y, w, AUTO_H, Cursor.HAND, () -> HudLayouts.setAuto(!store().autoLayouts()));
    }

    /** One layout in the list. */
    private void row(HudProfile p, HudLayout l, boolean picked, float x, float y) {
        String name = l.name(), id = "hl:row:" + name;
        float h = 40;
        boolean use = l == p.inUse(), over = DeckHits.isTop(id);
        float on = DeckAnim.smooth(id + ":p", picked ? 1 : 0).to(picked ? 1 : 0, 200), hv = DeckAnim.smooth(id + ":h", 0).to(over ? 1 : 0, 200);
        DeckGfx.box(x, y, LIST_W, h, 11, DeckControls.solid(DeckTheme.a(0xFFFFFF, .035 + .05 * Math.round(Math.max(on, hv * .6f) * 8) / 8)),
                picked ? DeckTheme.a(DeckTheme.palette().hoverBorder(), .85) : DeckTheme.LINE, 0);
        if (name.equals(renaming)) { nameField(x + 6, y + 4, LIST_W - 12, 32); return; }
        String side = use ? "In use" : count(l) + " on";
        float cw = DeckType.width(use ? Style.LABEL : Style.VALUE, side);
        DeckType.draw(Style.NAME, DeckPauseKit.fit(Style.NAME, name, LIST_W - 28 - cw - 12), x + 14, y + h / 2, picked || over ? DeckTheme.TEXT : DeckTheme.TEXT_2);
        DeckType.drawRight(use ? Style.LABEL : Style.VALUE, side, x + LIST_W - 14, y + h / 2, use ? DeckTheme.a(DeckTheme.palette().hoverBorder(), 1) : DeckTheme.MUTED);
        DeckHits.add(id, x, y, LIST_W, h, Cursor.HAND, () -> view = named(name));
    }

    /** Counted while the stage is drawn, so the number is what the picture shows. */
    private int count(HudLayout l) { return counts.getOrDefault(l.name(), 0); }

    /** Under the stage: what you are looking at, and what you can do with it. */
    private void bar(HudProfile p, HudLayout l, HudPreset ready, float x, float y) {
        float bs = 34, by = y + 8, right = x + BOX_W;
        if (ready != null) {
            DeckType.draw(Style.NAME, ready.title, x + 2, y + 14, DeckTheme.TEXT);
            DeckType.draw(Style.LABEL, ready.about + ". Click to add it.", x + 2, y + 37, DeckTheme.TEXT_2);
            return;
        }
        String name = l.name();
        boolean use = l == p.inUse(), auto = store().autoLayouts();
        DeckType.draw(Style.NAME, DeckPauseKit.fit(Style.NAME, name, 380), x + 2, y + 14, DeckTheme.TEXT);
        String wid = "hl:words:" + name;                  // its words for the automatic switch
        boolean overW = DeckHits.isTop(wid);
        String words = DeckPauseKit.fit(Style.LABEL, l.words().isEmpty() ? "+ Add words for the automatic switch" : "Words: " + String.join(", ", l.words()), 440);
        DeckType.draw(Style.LABEL, words, x + 2, y + 37, overW ? DeckTheme.TEXT : auto && !l.words().isEmpty() ? DeckTheme.TEXT_2 : DeckTheme.MUTED);
        DeckHits.add(wid, x - 2, y + 26, DeckType.width(Style.LABEL, words) + 8, 22, Cursor.HAND, () -> {
            commitRename();
            target = named(name);
            line.set("");
            window = WORDS;
        });

        float bx = right - 142;
        DeckPauseKit.primary("hl:use:" + name, use ? "In use" : "Use this layout", bx, by, 142, bs, !use, () -> use(name));
        bx -= bs + 10;
        if (p.layouts().size() > 1) {
            icon("hl:del:" + name, BIN, "Delete", bx, by, bs, () -> { target = named(name); window = DELETE; });
            bx -= bs + 7;
        }
        if (!p.full()) {
            icon("hl:copy:" + name, COPY, "Copy", bx, by, bs, () -> copy(named(name)));
            bx -= bs + 7;
        }
        icon("hl:ren:" + name, PENCIL, "Rename", bx, by, bs, () -> { renaming = named(name); nameLine.set(renaming); });
    }

    private void icon(String id, String path, String label, float x, float y, float size, Runnable press) {
        DeckPauseKit.iconButton(id, path, x, y, size, false, 15, 1.8f, press);
        if (DeckHits.isTop(id)) { tip = label; tipX = x + size / 2; tipY = y - 7; }
    }

    private void tooltip() {
        float w = DeckType.width(Style.LABEL, tip) + 20, h = 26, x = tipX - w / 2, y = tipY - h;
        DeckGfx.shadow(x, y, w, h, 8, 0, 6, 16, DeckTheme.a(DeckTheme.INK, .5));
        DeckGfx.box(x, y, w, h, 8, DeckFx.panelFill(), DeckTheme.LINE_2, 0);
        DeckType.drawCentre(Style.LABEL, tip, x + w / 2, y + h / 2, DeckTheme.TEXT);
    }

    /** The ways to start a new layout, two in a row; returns the ready-made one under the mouse. */
    private HudPreset newRows(float x, float y) {
        DeckType.draw(Style.LABEL, "New layout, start from", x + 2, y + 8, DeckTheme.MUTED);
        float w = (LIST_W - 6) / 2, h = 34;
        y += 22;
        newRow("hl:new:copy", "The one in use", x, y, w, h, () -> copy(config().inUse().name()));
        HudPreset over = null;
        int i = 1;
        for (HudPreset preset : HudPreset.values()) {
            String id = "hl:new:" + preset.name();
            newRow(id, preset.title, x + (i % 2) * (w + 6), y + (i / 2) * (h + 6), w, h, () -> {
                commitRename();
                HudLayout made = config().addPreset(preset);
                if (made == null) return;
                HudLayouts.use(made.name());
                view = made.name();
                say(made.name() + " added and in use");
            });
            if (window == NONE && DeckHits.isTop(id)) over = preset;
            i++;
        }
        return over;
    }

    private void newRow(String id, String label, float x, float y, float w, float h, Runnable press) {
        boolean over = DeckHits.isTop(id);
        float hv = DeckAnim.smooth(id + ":h", 0).to(over ? 1 : 0, 240);
        DeckGfx.box(x, y, w, h, 10, DeckControls.solid(DeckTheme.a(0xFFFFFF, .05 + .05 * Math.round(hv * 8) / 8)), DeckTheme.LINE, 0);
        DeckType.draw(Style.BUTTON, DeckPauseKit.fit(Style.BUTTON, label, w - 42), x + 12, y + h / 2, over ? DeckTheme.TEXT : DeckTheme.TEXT_2);
        DeckGfx.icon("M12 5v14M5 12h14", x + w - 23, y + h / 2 - 6, 12, 2, over ? DeckTheme.TEXT : DeckTheme.MUTED);
        DeckHits.add(id, x, y, w, h, Cursor.HAND, press);
    }

    // ------------------------------------------------------------------ windows

    private void window(float[] win) {
        DeckGfx.rect(win[0], win[1], win[2], win[3], DeckTheme.a(DeckTheme.BG, .72));
        DeckHits.add("hl:dim", win[0], win[1], win[2], win[3], Cursor.ARROW, this::closeWindow);
        HudLayout l = config().findLayout(target);
        if (window != KEY && l == null) { window = NONE; return; }
        float w = 520, h = window == WORDS ? 316 : 196;
        float x = win[0] + (win[2] - w) / 2, y = win[1] + (win[3] - h) / 2, ix = x + 28, iw = w - 56, bw = (iw - 12) / 2, by = y + h - 62;
        DeckPauseKit.panel(x, y, w, h);
        DeckHits.add("hl:window", x, y, w, h, Cursor.ARROW, null);
        String title = window == DELETE ? "Delete " + target + "?" : window == WORDS ? "Words for " + target : "Use this key anyway?";
        DeckType.draw(Style.PV_TITLE, DeckPauseKit.fit(Style.PV_TITLE, title, iw), ix, y + 38, DeckTheme.TEXT);
        if (window == DELETE) {
            text(l == config().inUse() ? "It is in use now, so the layout next to it takes over. This cannot be undone."
                    : "Its places, sizes and words are removed. This cannot be undone.", ix, y + 70, iw);
            flat("hl:cancel", "Cancel", ix, by, bw, this::closeWindow);
            DeckPauseKit.danger("hl:really", "Delete layout", null, ix + bw + 12, by, bw, 40, true, this::delete);
        } else if (window == KEY) {
            text(wantedKey.getLocalizedText().getString() + " is also used by " + keyUsers + ". Both would happen when you press it.", ix, y + 70, iw);
            flat("hl:cancel", "Cancel", ix, by, bw, this::closeWindow);
            DeckPauseKit.primary("hl:anyway", "Use it", ix + bw + 12, by, bw, 40, true, () -> { bind(wantedKey); closeWindow(); });
        } else {
            text("If the scoreboard title has one of these in it, this layout is used" + (store().autoLayouts() ? "." : " (once \"Switch by itself\" is on)."), ix, y + 68, iw);
            float cx = ix, cy = y + 126;
            if (l.words().isEmpty()) DeckType.draw(Style.LABEL, "No words yet. For example: bed wars", ix, cy, DeckTheme.MUTED);
            for (String word : l.words()) {
                String shown = DeckPauseKit.fit(Style.LABEL, word, 200);
                float cw = DeckType.width(Style.LABEL, shown) + 42;
                if (cx + cw > ix + iw) { cx = ix; cy += 34; }
                String id = "hl:word:" + word;
                boolean over = DeckHits.isTop(id);
                DeckGfx.box(cx, cy - 14, cw, 28, 14, DeckControls.solid(DeckTheme.CHIP_BG), over ? DeckPauseKit.RED_LINE : DeckTheme.LINE_2, 0);
                DeckType.draw(Style.LABEL, shown, cx + 13, cy, DeckTheme.TEXT);
                DeckGfx.icon(CLOSE, cx + cw - 25, cy - 6, 12, 2, over ? DeckPauseKit.RED_ICON : DeckTheme.MUTED);
                DeckHits.add(id, cx, cy - 14, cw, 28, Cursor.HAND, () -> { config().removeWord(target, word); store().save(); });
                cx += cw + 8;
            }
            field("hl:field", line, "A word from the title", ix, by - 56, iw - 92, 40);
            flat("hl:add", "Add", ix + iw - 82, by - 56, 82, this::addWord);
            DeckPauseKit.primary("hl:done", "Done", ix + iw - 140, by, 140, 40, true, this::closeWindow);
        }
    }

    private static void text(String s, float x, float y, float w) {
        for (String row : DeckType.wrap(Style.DESC, s, w)) { DeckType.draw(Style.DESC, row, x, y, DeckTheme.TEXT_2); y += 20; }
    }

    private static void flat(String id, String label, float x, float y, float w, Runnable press) {
        boolean over = DeckHits.isTop(id);
        DeckGfx.box(x, y, w, 40, DeckTheme.pill(40), DeckControls.solid(over ? DeckTheme.a(0xFFFFFF, .09) : DeckTheme.CHIP_BG),
                over ? DeckTheme.a(DeckTheme.palette().hoverBorder(), .70) : DeckTheme.LINE_2, 0);
        DeckType.drawCentre(Style.BUTTON, label, x + w / 2, y + 20, DeckTheme.TEXT);
        DeckHits.add(id, x, y, w, 40, Cursor.HAND, press);
    }

    private void nameField(float x, float y, float w, float h) { field("hl:rename", nameLine, "Name", x, y, w, h); }

    private static void field(String id, DeckLine line, String hint, float x, float y, float w, float h) {
        DeckGfx.box(x, y, w, h, Math.min(12, h / 2), DeckControls.solid(DeckTheme.INPUT_BG), DeckTheme.SEARCH_BORDER_ACTIVE, 0);
        String shown = line.text();
        while (shown.length() > 1 && DeckType.width(Style.NAV, shown) > w - 30) shown = shown.substring(shown.offsetByCodePoints(0, 1));
        float tw = shown.isEmpty() ? 0 : DeckType.width(Style.NAV, shown), cy = y + h / 2;
        if (line.all()) DeckGfx.box(x + 12, cy - 10, tw + 4, 20, 3, DeckControls.solid(DeckTheme.a(DeckTheme.palette().accent(), .35)), 0, 0);
        if (shown.isEmpty()) DeckType.draw(Style.NAV, hint, x + 14, cy, DeckTheme.SEARCH_PLACEHOLDER);
        else DeckType.draw(Style.NAV, shown, x + 14, cy, DeckTheme.TEXT);
        if (DeckLine.caretOn()) DeckGfx.rect(x + 15 + tw, cy - 8, 1, 16, DeckTheme.TEXT);
        DeckHits.add(id, x, y, w, h, Cursor.IBEAM, () -> {});
    }

    // ------------------------------------------------------------------ actions

    private void say(String s) { note = s; noteAt = DeckGfx.nowMs(); }

    private void closeWindow() { window = NONE; wantedKey = null; }

    private void use(String card) {
        String name = named(card);
        HudLayouts.use(name);
        view = name;
        say("Now using " + name);
    }

    private void copy(String name) {
        commitRename();
        HudProfile p = config();
        HudLayout source = p.findLayout(named(name));
        HudLayout made = p.addCopy(source, named(name) + " copy", HudLayouts.live());
        if (made == null) return;
        store().save();
        view = made.name();
        renaming = made.name();                    // name it right away
        nameLine.set(renaming);
        say("Copied. Type a name, then press Enter");
    }

    private void delete() {
        HudProfile p = config();
        List<HudLayout> all = p.layouts();
        HudLayout l = p.findLayout(target);
        closeWindow();
        if (l == null || all.size() < 2) return;
        if (l == p.inUse()) {
            int i = all.indexOf(l);
            HudLayouts.use(all.get(i > 0 ? i - 1 : 1).name());
        }
        if (p.removeLayout(target)) {
            if (target.equals(store().autoReturn())) store().setAutoReturn(null);
            store().save();
            view = "";
            say(target + " deleted. Now using " + p.inUse().name());
        }
    }

    private void addWord() {
        if (line.text().isBlank()) return;
        if (config().addWord(target, line.text())) { line.set(""); store().save(); }
    }

    void commitRename() {
        if (renaming == null) return;
        renamedFrom = renaming;
        renamedTo = config().renameLayout(renaming, nameLine.text());
        if (renamedFrom.equals(store().autoReturn())) store().setAutoReturn(renamedTo);
        if (!renamedTo.equals(renamedFrom)) { HudLayouts.renamed(renamedFrom, renamedTo); store().save(); }
        else if (!nameLine.text().strip().equals(renaming)) say("That name is empty or already used");
        if (view.equals(renamedFrom)) view = renamedTo;
        renaming = null;
    }

    /** A press on a card's button first saves the name being typed, so the button may still carry the old one. */
    private String named(String card) { return card.equals(renamedFrom) ? renamedTo : card; }

    private void bind(InputUtil.Key key) {
        HudLayouts.KEY.setBoundKey(key);
        KeyBinding.updateKeysByCode();
        MinecraftClient.getInstance().options.write();
        say(key == InputUtil.UNKNOWN_KEY ? "Key cleared" : key.getLocalizedText().getString() + " now goes to the next layout");
    }

    // ------------------------------------------------------------------ input

    /** Before a left press on {@code top}. */
    void pressed(String top) {
        renamedFrom = null;
        if (listening && !"hl:key".equals(top)) listening = false;
        if (renaming != null && !"hl:rename".equals(top)) commitRename();
    }

    /** True when the key was used here (Esc closes the window only when nothing else is open). */
    boolean key(KeyInput input) {
        int key = input.key();
        boolean esc = key == 256, enter = key == 257 || key == 335;
        if (listening) {
            listening = false;
            if (esc) { bind(InputUtil.UNKNOWN_KEY); return true; }
            InputUtil.Key k = InputUtil.Type.KEYSYM.createFromCode(key);
            var others = KeybindConflicts.allUsing(k, HudLayouts.KEY);
            if (others.isEmpty()) bind(k);
            else {
                wantedKey = k;
                keyUsers = String.join(", ", others.stream().map(KeybindConflicts::describe).toList());
                window = KEY;
            }
            return true;
        }
        if (window != NONE) {
            if (esc) closeWindow();
            else if (window == WORDS) { if (enter) addWord(); else line.key(input); }
            return true;
        }
        if (renaming != null) {
            if (esc) renaming = null; else if (enter) commitRename(); else nameLine.key(input);
            return true;
        }
        return false;
    }

    void type(String s) {
        if (window == WORDS) line.type(s);
        else if (window == NONE && renaming != null) nameLine.type(s);
    }
}
