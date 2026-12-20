package com.krovex.client.gui.kx.screens;

import com.krovex.client.gui.kx.Kx;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.world.SelectWorldScreen;
import net.minecraft.client.gui.screen.world.WorldIcon;
import net.minecraft.client.gui.screen.world.WorldListWidget;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.client.input.CharInput;
import net.minecraft.client.input.KeyInput;
import net.minecraft.world.level.storage.LevelSummary;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.ArrayList;
import java.util.List;

/**
 * Krovex Singleplayer screen (design/new-gui/Worlds.dc.html). It IS a vanilla SelectWorldScreen: vanilla builds the
 * list, search box and buttons; Krovex draws the glass design and presses vanilla's own buttons, so Play, Create,
 * Edit, Delete, Re-Create and Back behave exactly like vanilla (Back = the screen it came from).
 */
public final class KxWorldsScreen extends SelectWorldScreen implements KxSwap.Custom {
    private final Screen back;
    private final long openedAt = System.nanoTime();
    private String lastClickId;
    private long lastClickAt;
    private boolean doubled;

    public KxWorldsScreen(Screen parent) {
        super(parent);
        this.back = parent;
    }

    @Override public Screen vanilla() { return new SelectWorldScreen(back); }

    private WorldListWidget list() { return KxHost.field(this, WorldListWidget.class); }

    private TextFieldWidget search() { return KxHost.field(this, TextFieldWidget.class); }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        WorldListWidget list = list();
        if (list != null) {                       // vanilla fills the list while it renders: render it where nothing shows
            context.enableScissor(0, 0, 0, 0);
            list.render(context, -1000, -1000, delta);
            context.disableScissor();
        }
        KxHost.render(this, context, mouseX, mouseY, 900f, this::ui);
    }

    @Override public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta) { }

    private float age() { return (System.nanoTime() - openedAt) / 1e9f; }

    private void ui() {
        float t = age();
        if (KxSceneLook.on()) { sceneUi(t); return; }      // Title: Scene has its own layout; classic stays as below
        KxHost.background(.4f);
        float px = 200 + KxHost.ox(), py = 56, pw = 1040, ph = 744, pad = 26;
        Kx.enter(t, .5f, 12, .97f, px + pw / 2, py + ph / 2);
        KxHost.panel(px, py, pw, ph);
        float x = px + pad, w = pw - 2 * pad, y = py + pad;
        KxHost.title("Singleplayer", "Pick a world to play", x, y);
        TextFieldWidget sb = search();
        if (sb != null) {
            String now = sb.getText();
            String next = Kx.field("worlds-search", now, "Search worlds", x + w - 320, y + 4, 320, 44, 22, null, 64);
            if (!next.equals(now)) sb.setText(next);
        }
        y += 54 + 14;

        // ---------------- buttons (3 x 2 grid, 48 high)
        float gridH = 48 * 2 + 10, gy = py + ph - pad - gridH, cw = (w - 20) / 3;
        float listH = gy - 14 - y;
        rows(x, y, w, listH, t);

        String[][] grid = {{"selectWorld.select", "Play Selected World"}, {"selectWorld.create", "Create New World"},
                {"selectWorld.edit", "Edit"}, {"selectWorld.delete", "Delete"}, {"selectWorld.recreate", "Re-Create"}, {"gui.back", "Back"}};
        List<ClickableWidget> ws = KxHost.widgets(this);
        for (int i = 0; i < grid.length; i++) {
            ClickableWidget b = KxHost.find(ws, grid[i][0]);
            float bx = x + (i % 3) * (cw + 10), by = gy + (i / 3) * 58;
            if (KxHost.btn("worlds-" + i, grid[i][1], bx, by, cw, 48, i == 0, KxHost.active(b))) KxHost.press(b);
        }
        Kx.endEnter();
    }

    // ------------------------------------------------------------------ Title: Scene layout

    /**
     * Scene look: the landscape behind, back arrow and title top left, search and New World top right, the worlds on the
     * left and the chosen world's details with Play, Edit, Delete and Re-Create on the right.
     */
    private void sceneUi(float t) {
        float W = Kx.W, H = Kx.H, M = KxSceneLook.M;
        KxHost.background(.55f);
        List<ClickableWidget> ws = KxHost.widgets(this);
        if (KxSceneLook.top("worlds-back", "Singleplayer", "Your worlds", M, t)) KxHost.press(this, "gui.back");

        float newW = 168, room = W - M - (M + KxSceneLook.topW("Singleplayer", "Your worlds") + 24) - newW - 10;
        Kx.enter(t, .5f, 10, .98f, W - M - 200, M + 26);
        ClickableWidget create = KxHost.find(ws, "selectWorld.create");
        if (KxSceneLook.action("worlds-new", "New World", KxSceneLook.IC_PLUS, W - M - newW, M + 3, newW, 46, false, false, KxHost.active(create)))
            KxHost.press(create);
        TextFieldWidget sb = search();
        if (sb != null && room >= 160) {
            String now = sb.getText();
            String next = KxSceneLook.search("worlds-search", now, "Search worlds", W - M - newW - 10 - Math.min(320, room), M + 3, Math.min(320, room));
            if (!next.equals(now)) sb.setText(next);
        } else if (sb != null && !sb.getText().isEmpty()) sb.setText("");        // no room for the box: no hidden filter
        Kx.endEnter();

        float side = KxSceneLook.sideW(), gap = 24, y = KxSceneLook.TOP;
        float lw = W - 2 * M - gap - side, lh = H - y - M;
        Kx.enter(t, .55f, 12, .98f, M + lw / 2, y + lh / 2);
        sceneRows(M, y, lw, lh, t);
        Kx.endEnter();
        Kx.enter(t - .08f, .55f, 12, .98f, W - M - side / 2, y + lh / 2);
        sceneSide(ws, W - M - side, y, side, lh);
        Kx.endEnter();
    }

    private void sceneRows(float x, float y, float w, float h, float t) {
        WorldListWidget list = list();
        if (list == null) return;
        List<WorldListWidget.WorldEntry> worlds = new ArrayList<>();
        boolean loading = false;
        for (WorldListWidget.Entry e : list.children()) {
            if (e instanceof WorldListWidget.WorldEntry we) worlds.add(we);
            else if (e instanceof WorldListWidget.LoadingEntry) loading = true;
        }
        if (worlds.isEmpty()) {
            TextFieldWidget sb = search();
            boolean searching = sb != null && !sb.getText().isBlank();
            KxSceneLook.card(x, y, w, Math.min(h, 150), 22);
            String head = loading ? "Loading worlds…" : searching ? "No worlds match your search" : "No worlds yet";
            String line = loading ? "" : searching ? "Try another name." : "Press New World to make your first one.";
            Kx.textC(head, x + w / 2, y + 48, Kx.sz(16), 800, 0xFFFFFFFF, Kx.Font.BODY);
            if (!line.isEmpty()) Kx.textC(line, x + w / 2, y + 78, Kx.sz(13), 500, KxSceneLook.SUB, Kx.Font.BODY);
            return;
        }
        float rowH = 84, gap = 10;
        float content = worlds.size() * (rowH + gap) - gap;
        float off = Kx.beginScroll("worlds-scene-list", x, y, w, h, content);
        float rw = content > h ? w - 10 : w;
        WorldListWidget.Entry selected = list.getSelectedOrNull();
        for (int i = 0; i < worlds.size(); i++) {
            WorldListWidget.WorldEntry we = worlds.get(i);
            float ry = y + i * (rowH + gap) - off;
            if (ry + rowH < y || ry > y + h) continue;
            LevelSummary lv = we.getLevel();
            String id = "world-scene-" + lv.getName();
            boolean sel = we == selected, over = Kx.hover(id, x, ry, rw, rowH);
            float hv = Kx.fade(id + "#h", over, .15f);
            Kx.pushAlpha(Math.clamp((t - .05f * Math.min(i, 6)) / .45f, 0f, 1f));
            Kx.box(x, ry, rw, rowH, 18, Kx.grad(160, KxSceneLook.GLASS_TOP, KxSceneLook.GLASS_BOTTOM), sel ? 2 : 1,
                    sel ? 0xFFC4B5FD : over ? 0x66FFFFFF : KxSceneLook.LINE);
            if (hv > 0) Kx.rect(x, ry, rw, rowH, 18, (Math.round(hv * 0x14) << 24) | 0xFFFFFF);
            if (sel) Kx.rect(x + 2, ry + 18, 4, rowH - 36, 2, 0xFFC4B5FD);
            WorldIcon icon = KxHost.field(we, WorldIcon.class);
            KxSceneLook.picture(icon != null ? icon.getTextureId() : null, x + 16, ry + 12, 60, 14);
            float tx = x + 16 + 60 + 16;
            String chip = lv.isHardcore() ? "Hardcore" : lv.getGameMode().getTranslatableName().getString();
            float chipW = Kx.chipW(chip, 11), textW = rw - (tx - x) - 16 - chipW - 14;
            Kx.text(Kx.fit(lv.getDisplayName(), textW, Kx.sz(16), 800), tx, ry + 20, Kx.sz(16), 800, 0xFFFFFFFF);
            Kx.text(Kx.fit(lastPlayed(lv), textW, Kx.sz(13), 500), tx, ry + 46, Kx.sz(13), 500, KxSceneLook.SUB);
            Kx.chip(chip, x + rw - 16 - chipW, ry + rowH / 2 - 11);
            Kx.popAlpha();
            if (lv.isLocked() || !lv.isSelectable()) {
                if (over) Kx.tip(lv.getDetails().getString(), x + 16, ry, false);
            }
            if (Kx.area(id, x, ry, rw, rowH)) {
                long now = System.currentTimeMillis();
                boolean dbl = id.equals(lastClickId) && now - lastClickAt < 350 || doubled;
                doubled = false;
                lastClickId = id;
                lastClickAt = now;
                list.setSelected(we);
                if (dbl && we.allowConfirmationByKeyboard()) KxHost.later(we::play);
            }
        }
        Kx.endScroll();
    }

    /** "Last played [date]" or "Never played". */
    private static String lastPlayed(LevelSummary lv) {
        if (lv.getLastPlayed() <= 0) return "Never played";
        return "Last played " + DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).format(Instant.ofEpochMilli(lv.getLastPlayed()).atZone(ZoneId.systemDefault()));
    }

    /** The chosen world: picture, name, mode, last played, version, folder; Play, Edit, Delete, Re-Create. */
    private void sceneSide(List<ClickableWidget> ws, float x, float y, float w, float h) {
        KxSceneLook.card(x, y, w, h, 22);
        float pad = 20, ix = x + pad, iw = w - 2 * pad;
        WorldListWidget list = list();
        WorldListWidget.Entry sel = list == null ? null : list.getSelectedOrNull();

        float bottom = y + h - pad, rowH = 46, g = 8, half = (iw - g) / 2;
        ClickableWidget edit = KxHost.find(ws, "selectWorld.edit"), del = KxHost.find(ws, "selectWorld.delete"),
                recreate = KxHost.find(ws, "selectWorld.recreate"), play = KxHost.find(ws, "selectWorld.select");
        float reY = bottom - rowH;
        if (KxSceneLook.action("worlds-recreate", "Re-Create", KxSceneLook.IC_RECREATE, ix, reY, iw, rowH, false, false, KxHost.active(recreate))) KxHost.press(recreate);
        float editY = reY - g - rowH;
        if (KxSceneLook.action("worlds-edit", "Edit", KxSceneLook.IC_EDIT, ix, editY, half, rowH, false, false, KxHost.active(edit))) KxHost.press(edit);
        if (KxSceneLook.action("worlds-delete", "Delete", KxSceneLook.IC_TRASH, ix + half + g, editY, half, rowH, false, true, KxHost.active(del))) KxHost.press(del);
        float playH = 62, playY = editY - g - playH;
        String playLine = sel instanceof WorldListWidget.WorldEntry we ? we.getLevel().getDisplayName() : "Pick a world first";
        if (KxSceneLook.tile("worlds-play", "Play", playLine, KxSceneLook.IC_PLAY, ix, playY, iw, playH, true, KxHost.active(play))) KxHost.press(play);

        float infoBottom = playY - 16, cy = y + pad;
        Kx.clip(x, y, w, Math.max(0, infoBottom - y));
        if (sel instanceof WorldListWidget.WorldEntry we) {
            LevelSummary lv = we.getLevel();
            WorldIcon icon = KxHost.field(we, WorldIcon.class);
            KxSceneLook.picture(icon != null ? icon.getTextureId() : null, ix, cy, 72, 16);
            float nx = ix + 72 + 14, nw = iw - 72 - 14;
            List<String> name = Kx.wrap(lv.getDisplayName(), nw, Kx.sz(17), 800);
            float ny = cy + 6;
            for (int i = 0; i < Math.min(2, name.size()); i++, ny += Kx.sz(17) + 4)
                Kx.text(i == 1 && name.size() > 2 ? Kx.fit(name.get(1) + "…", nw, Kx.sz(17), 800) : name.get(i), nx, ny, Kx.sz(17), 800, 0xFFFFFFFF);
            Kx.text(Kx.fit(lv.getName(), nw, Kx.sz(12), 500), nx, ny + 2, Kx.sz(12), 500, KxSceneLook.FAINT);
            cy += 72 + 20;
            cy = fact("Mode", lv.isHardcore() ? "Hardcore" : lv.getGameMode().getTranslatableName().getString(), ix, cy, iw);
            cy = fact("Played", lv.getLastPlayed() <= 0 ? "Never" : DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
                    .format(Instant.ofEpochMilli(lv.getLastPlayed()).atZone(ZoneId.systemDefault())), ix, cy, iw);
            cy = fact("Version", lv.getVersion().getString(), ix, cy, iw);
            if (lv.isLocked() || !lv.isSelectable()) {
                cy += 8;
                for (String line : Kx.wrap(lv.getDetails().getString(), iw, Kx.sz(12), 600)) {
                    if (cy + Kx.sz(12) > infoBottom) break;
                    Kx.text(line, ix, cy, Kx.sz(12), 600, 0xFFFF9AA0);
                    cy += Kx.sz(12) + 5;
                }
            }
        } else {
            Kx.icon(KxSceneLook.IC_SEARCH, ix, cy + 2, 22, 2f, 0xB3FFFFFF);
            Kx.text("No world chosen", ix + 34, cy + 3, Kx.sz(16), 800, 0xFFFFFFFF);
            float ly = cy + 36;
            for (String line : Kx.wrap("Click a world on the left to see it here. Double-click to play straight away.", iw, Kx.sz(13), 500)) {
                Kx.text(line, ix, ly, Kx.sz(13), 500, KxSceneLook.SUB);
                ly += Kx.sz(13) + 6;
            }
        }
        Kx.unclip();
    }

    /** One "Label .... value" line of the details; returns the next y. */
    private static float fact(String label, String value, float x, float y, float w) {
        float ts = Kx.sz(13), lw = Kx.textW(label, ts, 600);
        Kx.text(label, x, y, ts, 600, KxSceneLook.FAINT);
        String v = Kx.fit(value, w - lw - 16, ts, 700);
        Kx.text(v, x + w - Kx.textW(v, ts, 700), y, ts, 700, 0xFFFFFFFF);
        Kx.rect(x, y + ts + 9, w, 1, 0, 0x14FFFFFF);
        return y + ts + 19;
    }

    private void rows(float x, float y, float w, float h, float t) {
        WorldListWidget list = list();
        if (list == null) return;
        List<WorldListWidget.Entry> entries = new ArrayList<>(list.children());
        WorldListWidget.Entry selected = list.getSelectedOrNull();
        float rowH = 76, gap = 10;
        if (entries.stream().noneMatch(e -> e instanceof WorldListWidget.WorldEntry)) {
            boolean loading = entries.stream().anyMatch(e -> e instanceof WorldListWidget.LoadingEntry);
            String msg = loading ? "Loading worlds…" : "No worlds match your search";
            Kx.textC(msg, x + w / 2, y + h / 2 - 10, 15, 700, 0xFFD6CCF7, Kx.Font.BODY);
            return;
        }
        float content = entries.size() * (rowH + gap) - gap;
        float off = Kx.beginScroll("worlds-list", x, y, w, h, content);
        int i = 0;
        for (WorldListWidget.Entry e : entries) {
            if (!(e instanceof WorldListWidget.WorldEntry we)) continue;
            float ry = y + i * (rowH + gap) - off;
            i++;
            if (ry + rowH < y || ry > y + h) continue;
            LevelSummary lv = we.getLevel();
            String id = "world-" + lv.getName();
            boolean sel = e == selected, over = Kx.hover(id, x, ry, w, rowH);
            float hv = Kx.fade(id + "#h", over, .15f);
            Kx.pushAlpha(Math.clamp((t - .06f * Math.min(i - 1, 6)) / .5f, 0f, 1f));
            Kx.glass(x, ry, w, rowH, 18);
            if (hv > 0) Kx.rect(x, ry, w, rowH, 18, (Math.round(hv * 0x1A) << 24) | 0xFFFFFF);
            Kx.outline(x, ry, w, rowH, 18, sel ? 2 : 1, sel ? 0xFFFFFFFF : 0x33FFFFFF);
            icon(we, x + 14, ry + 10);
            float tx = x + 14 + 56 + 14;
            String chip = lv.getVersion().getString();
            float chipW = Kx.chipW(chip, 11);
            Kx.text(Kx.fit(lv.getDisplayName(), w - (tx - x) - chipW - 30, 16, 800), tx, ry + 18, 16, 800, 0xFFFFFFFF);
            Kx.text(Kx.fit(details(lv), w - (tx - x) - chipW - 30, 13, 500), tx, ry + 42, 13, 500, 0xFFD6CCF7);
            Kx.chip(chip, x + w - 14 - chipW, ry + rowH / 2 - 11);
            if (lv.isLocked() || !lv.isSelectable()) Kx.tip(lv.getDetails().getString(), x + 14, ry, false);
            Kx.popAlpha();
            if (Kx.area(id, x, ry, w, rowH)) {
                long now = System.currentTimeMillis();
                boolean dbl = id.equals(lastClickId) && now - lastClickAt < 350 || doubled;
                doubled = false;
                lastClickId = id;
                lastClickAt = now;
                list.setSelected(e);
                if (dbl && we.allowConfirmationByKeyboard()) KxHost.later(we::play);
            }
        }
        Kx.endScroll();
    }

    /** "[Game mode] · last played [date]". */
    private static String details(LevelSummary lv) {
        String mode = lv.isHardcore() ? "Hardcore" : lv.getGameMode().getTranslatableName().getString();
        if (lv.getLastPlayed() <= 0) return mode;
        String date = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).format(Instant.ofEpochMilli(lv.getLastPlayed()).atZone(ZoneId.systemDefault()));
        return mode + " · last played " + date;
    }

    private static void icon(WorldListWidget.WorldEntry we, float x, float y) {
        WorldIcon icon = KxHost.field(we, WorldIcon.class);
        Kx.rect(x, y, 56, 56, 12, Kx.grad(145, Kx.L2, Kx.ACC3));
        if (icon != null) {
            var m = Kx.c.getMatrices();
            m.pushMatrix();
            m.translate(Kx.px(x), Kx.px(y));
            m.scale(Kx.px(56) / 64f, Kx.px(56) / 64f);
            Kx.c.drawTexture(RenderPipelines.GUI_TEXTURED, icon.getTextureId(), 0, 0, 0f, 0f, 64, 64, 64, 64, Kx.raw(0xFFFFFFFF));
            m.popMatrix();
        }
        Kx.outline(x, y, 56, 56, 12, 1, 0x4DFFFFFF);
    }

    // ---------------- input: everything goes to Kx (never straight to the hidden vanilla widgets)

    @Override public boolean mouseClicked(Click click, boolean doubled) { this.doubled = doubled; return KxHost.click(click); }
    @Override public boolean mouseReleased(Click click) { return KxHost.release(click); }
    @Override public boolean mouseScrolled(double x, double y, double h, double v) { return KxHost.scroll(v); }
    @Override public boolean mouseDragged(Click click, double dx, double dy) { return true; }
    @Override public boolean charTyped(CharInput input) { return KxHost.chars(input); }

    @Override
    public boolean keyPressed(KeyInput input) {
        WorldListWidget list = list();
        if (!Kx.hasFocus() && !Kx.confirmOpen() && list != null) {
            if (input.key() == 257 || input.key() == 335) {                  // Enter: play the selected world
                list.getSelectedAsOptional().ifPresent(we -> { if (we.allowConfirmationByKeyboard()) we.play(); });
                return true;
            }
            if (input.key() == 264 || input.key() == 265) {                  // Down / Up: move the selection
                List<WorldListWidget.Entry> es = list.children().stream().filter(e -> e instanceof WorldListWidget.WorldEntry).toList();
                if (!es.isEmpty()) {
                    int i = es.indexOf(list.getSelectedOrNull());
                    i = Math.clamp(i + (input.key() == 264 ? 1 : -1), 0, es.size() - 1);
                    list.setSelected(es.get(i));
                }
                return true;
            }
        }
        return KxHost.key(input, this::close);
    }
}
