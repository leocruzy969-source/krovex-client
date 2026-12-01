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
        KxCorner.draw(this);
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
