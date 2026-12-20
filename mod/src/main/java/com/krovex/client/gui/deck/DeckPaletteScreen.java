package com.krovex.client.gui.deck;

import com.krovex.client.gui.deck.DeckGfx.Grad;
import com.krovex.client.gui.deck.DeckHits.Cursor;
import com.krovex.client.gui.deck.DeckPalette.Entry;
import com.krovex.client.gui.deck.DeckType.Style;
import com.krovex.client.gui.kx.Kx;
import com.krovex.client.gui.kx.KxScreen;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.input.CharInput;
import net.minecraft.client.input.KeyInput;
import net.minecraft.text.Text;

import java.util.ArrayList;
import java.util.List;

/**
 * The "Search everything" box (Ctrl+K), drawn with the new menu's glass, fonts and colours. The screen it was opened on
 * stays visible behind it, so a theme, a sky or a switch can be seen working at once.
 */
public final class DeckPaletteScreen extends KxScreen {
    // layout (design px of the 1280 x 800 frame)
    private static final float PW = 660, HEAD = 64, FOOT = 42, LIST = 408, PH = HEAD + 1 + LIST + 1 + FOOT;
    private static final float PX = (1280 - PW) / 2, PY = 120, LX = PX + 10, LW = PW - 20, LY = PY + HEAD + 1;
    private static final float ROW = 48, ROW_GAP = 2, GROUP = 30, PAD = 8;
    private static final float GEAR = 28;
    private static final float OPEN_MS = 420;

    private final DeckLine line = new DeckLine(60);
    private final List<Entry> all;
    private List<Entry> rows = List.of();
    /** Top of each row inside the list; a group's title sits right above its first row. */
    private float[] tops = {};
    private float content;
    private int selected;
    private final DeckAnim.Smooth scroll = new DeckAnim.Smooth(0), mark = new DeckAnim.Smooth(0);
    private final long born = System.currentTimeMillis();
    private float lastMx = Float.NaN, lastMy;
    private boolean behindBroken;

    public DeckPaletteScreen(Screen from) {
        super(Text.literal("Search everything"), from);
        all = new ArrayList<>(DeckPalette.entries(from));
        refresh();
        DeckPalette.servers(from, found -> {
            if (client == null || client.currentScreen != this) return;
            all.addAll(found);
            Entry keep = selected < rows.size() ? rows.get(selected) : null;
            refresh();
            if (keep != null && rows.contains(keep)) selected = rows.indexOf(keep);
        });
    }

    @Override
    public boolean shouldPause() { return parent != null && parent.shouldPause(); }

    // ------------------------------------------------------------------ behind the box

    @Override
    protected void init() {
        super.init();
        if (parent != null && (parent.width != width || parent.height != height)) parent.resize(width, height);
    }

    @Override
    protected void refreshWidgetPositions() {
        super.refreshWidgetPositions();
        if (parent != null && (parent.width != width || parent.height != height)) parent.resize(width, height);
    }

    @Override
    protected void drawBackdrop(DrawContext context, int mouseX, int mouseY, float delta) {
        if (parent == null || behindBroken) {
            super.drawBackdrop(context, mouseX, mouseY, delta);
            return;
        }
        try {
            parent.renderBackground(context, -1, -1, delta);
            context.createNewRootLayer();
            parent.render(context, -1, -1, delta);
        } catch (RuntimeException e) {
            behindBroken = true;
        }
        context.createNewRootLayer();
    }

    // ------------------------------------------------------------------ drawing

    @Override
    protected void ui() {
        DeckTheme.refresh();
        DeckGfx.setFrameExtraLeft(0);
        float t = DeckAnim.reduced() ? 1 : DeckAnim.out((System.currentTimeMillis() - born) / OPEN_MS);
        DeckGfx.begin(Kx.c, 0, 0);                            // it asks the real mouse itself
        try {
            DeckHits.begin();                                    // the screen behind must not answer to the mouse
            DeckGfx.pushAlpha(t);
            float[] win = DeckGfx.window();
            DeckTheme.Palette pal = DeckTheme.palette();
            DeckGfx.rect(win[0], win[1], win[2], win[3], DeckTheme.a(DeckTheme.BG, .58));
            DeckGfx.radial(640, PY + 60, 1300, 820, new int[] {DeckTheme.a(pal.panelGlow(), .26), DeckTheme.a(pal.panelGlow(), .09), DeckTheme.a(pal.panelGlow(), 0)},
                    new double[] {0, .5, 1});
            DeckGfx.pushOffset(0, -14 * (1 - t));
            try {
                draw(pal);
            } finally {
                DeckGfx.popOffset();
                DeckGfx.popAlpha();
            }
        } finally {
            DeckGfx.end();
        }
    }

    private void draw(DeckTheme.Palette pal) {
        float mx = DeckGfx.mouseX(), my = DeckGfx.mouseY();
        DeckMenuScreen.panelAt(PX, PY, PW, PH);
        // a thin line of light along the top edge, strongest in the middle
        DeckGfx.rectGrad(PX + PW * .18f, PY, PW * .64f, 1.4f, Grad.of(90, DeckTheme.a(pal.accent(), 0), DeckTheme.a(pal.accent(), .85), DeckTheme.a(pal.accent(), 0)));
        DeckGfx.glow(PX + 33, PY + HEAD / 2, 62, DeckTheme.a(pal.logoGlow(), .20));

        head(pal);
        DeckGfx.rect(PX + 1, PY + HEAD, PW - 2, 1, DeckTheme.LINE);
        boolean moved = !Float.isNaN(lastMx) && (mx != lastMx || my != lastMy);
        lastMx = mx;
        lastMy = my;
        int over = rowAt(mx, my);
        if (moved && over >= 0) selected = over;
        list(pal, over, mx, my);
        DeckGfx.rect(PX + 1, LY + LIST, PW - 2, 1, DeckTheme.LINE);
        foot();
        DeckHits.setCursor(over >= 0 ? Cursor.HAND : my >= PY && my < PY + HEAD && mx >= PX && mx < PX + PW ? Cursor.IBEAM : Cursor.ARROW);
    }

    private void head(DeckTheme.Palette pal) {
        float cy = PY + HEAD / 2, tx = PX + 58;
        DeckGfx.icon(DeckIcons.SEARCH, PX + 23, cy - 10, 20, 2, DeckTheme.a(pal.accent(), 1));
        String esc = "Esc";
        float kw = DeckType.width(Style.KEY_HINT, esc) + 16, end = PX + PW - 20 - kw;
        keyCap(esc, end, cy);
        end -= 14;
        String text = line.text();
        if (text.isEmpty()) {
            DeckType.draw(Style.PV_TITLE, "Search modules, settings, skies, servers...", tx + 3, cy, DeckTheme.SEARCH_PLACEHOLDER);
            if (DeckLine.caretOn()) DeckGfx.rect(tx, cy - 10, 1.5f, 20, DeckTheme.TEXT);
            return;
        }
        String shown = text;
        while (!shown.isEmpty() && DeckType.width(Style.PV_TITLE, shown) > end - tx) shown = shown.substring(shown.offsetByCodePoints(0, 1));
        float w = DeckType.width(Style.PV_TITLE, shown);
        if (line.all()) DeckGfx.box(tx - 3, cy - 13, w + 6, 26, 5, DeckControls.solid(DeckTheme.a(pal.accent(), .32)), 0, 0);
        DeckType.draw(Style.PV_TITLE, shown, tx, cy, DeckTheme.TEXT);
        if (DeckLine.caretOn()) DeckGfx.rect(tx + w + 1.5f, cy - 10, 1.5f, 20, DeckTheme.TEXT);
    }

    private static float keyCap(String s, float x, float cy) {
        float w = DeckType.width(Style.KEY_HINT, s) + 16;
        DeckGfx.box(x, cy - 11.25f, w, 22.5f, DeckTheme.R_KEY_HINT, DeckControls.solid(DeckTheme.CHIP_BG), DeckTheme.LINE_2, 0);
        DeckType.draw(Style.KEY_HINT, s, x + 8, cy, DeckTheme.TEXT_2);
        return w;
    }

    private void foot() {
        float cy = LY + LIST + 1 + FOOT / 2, x = PX + 20;
        Entry e = selected < rows.size() ? rows.get(selected) : null;
        x = hint("\u2191\u2193", "Move", x, cy);
        if (e != null) x = hint("Enter", e.on != null ? e.on.getAsBoolean() ? "Turn off" : "Turn on" : doing(e), x, cy);
        if (e != null && e.card != null) hint("Tab", e.id != null && e.id.startsWith("friend:") ? "Friends page" : "Settings", x, cy);
        DeckType.drawRight(Style.FOOT, DeckPalette.keyText() + " opens this anywhere", PX + PW - 20, cy, DeckTheme.MUTED);
    }

    private static String doing(Entry e) {
        if (e.group.equals(DeckPalette.CALC)) return "Copy";
        if (e.note != null && "Join".equals(e.note.get())) return "Join";
        return e.stay ? "Use" : "Open";
    }

    private static float hint(String key, String what, float x, float cy) {
        x += keyCap(key, x, cy) + 8;
        DeckType.draw(Style.FOOT, what, x, cy, DeckTheme.MUTED);
        return x + DeckType.width(Style.FOOT, what) + 18;
    }

    private void list(DeckTheme.Palette pal, int over, float mx, float my) {
        if (rows.isEmpty()) {
            DeckGfx.icon(DeckIcons.SEARCH, 640 - 15, LY + LIST / 2 - 46, 30, 1.6f, DeckTheme.MUTED);
            DeckType.drawCentre(Style.NAME, "Nothing found", 640, LY + LIST / 2 + 6, DeckTheme.TEXT);
            DeckType.drawCentre(Style.DESC, "Try another word, or a sum like 64*27", 640, LY + LIST / 2 + 30, DeckTheme.MUTED);
            return;
        }
        scroll.target = Math.max(0, Math.min(scroll.target, maxScroll()));
        float off = scroll.step(260);
        DeckGfx.clip(PX + 1, LY, PW - 2, LIST);
        try {
            float sel = mark.to(tops[selected], 170), y0 = LY - off;
            DeckGfx.shadow(LX, y0 + sel, LW, ROW, 14, 0, 0, 22, DeckTheme.a(pal.cardGlow(), .16));
            DeckGfx.box(LX, y0 + sel, LW, ROW, 14, DeckControls.solid(DeckTheme.a(pal.accent(), .13)), DeckTheme.a(pal.hoverBorder(), .34), 0);
            for (int i = 0; i < rows.size(); i++) {
                float y = y0 + tops[i];
                if (y > LY + LIST || y + ROW < LY - GROUP) continue;
                Entry e = rows.get(i);
                if (i == 0 || !rows.get(i - 1).group.equals(e.group)) DeckType.draw(Style.EYEBROW, e.group, LX + 12, y - GROUP / 2 + 2, DeckTheme.MUTED);
                row(pal, e, i, y, i == over ? mx : -1, my);
            }
        } finally {
            DeckGfx.unclip();
        }
        float max = maxScroll();
        if (max > 0) {
            float h = Math.max(36, LIST * LIST / (LIST + max)), top = LY + 4 + (LIST - 8 - h) * (off / max);
            DeckGfx.box(PX + PW - 7, top, 3, h, 1.5f, DeckControls.solid(DeckTheme.LINE_2), 0, 0);
        }
    }

    private void row(DeckTheme.Palette pal, Entry e, int i, float y, float mx, float my) {
        float cy = y + ROW / 2, ix = LX + 10, iy = cy - 16;
        if (e.sky != null && e.sky.length >= 3) {
            DeckGfx.box(ix, iy, 32, 32, DeckTheme.R_ICON_TILE, Grad.of(180, 0xFF000000 | e.sky[0], 0xFF000000 | e.sky[1], 0xFF000000 | e.sky[2]), DeckTheme.LINE_2, 0);
        } else {
            DeckGfx.box(ix, iy, 32, 32, DeckTheme.R_ICON_TILE, DeckFx.tileFill(), DeckTheme.LINE, 0);
            if (e.dot != 0) DeckGfx.box(ix + 8, iy + 8, 16, 16, 8, DeckControls.solid(e.dot), DeckTheme.LINE_2, 0);
            else if (e.icon != null) DeckGfx.icon(e.icon, ix + 8, iy + 8, 16, 1.8f, i == selected ? DeckTheme.TEXT : DeckTheme.TEXT_2);
        }
        float right = LX + LW - 14;
        if (e.on != null) {
            boolean on = e.on.getAsBoolean();
            right -= 40;
            DeckControls.toggle(right, cy - 12, DeckAnim.smooth("pal:" + e.id, on ? 1 : 0).to(on ? 1 : 0, 350));
            right -= 12;
        }
        if (e.card != null && i == selected) {
            right -= GEAR;
            boolean hot = mx >= right && mx < right + GEAR && my >= cy - GEAR / 2 && my < cy + GEAR / 2;
            DeckGfx.box(right, cy - GEAR / 2, GEAR, GEAR, 9, hot ? DeckControls.solid(DeckTheme.CHIP_BG) : null, hot ? DeckTheme.a(pal.hoverBorder(), .7) : DeckTheme.LINE_2, 0);
            String gear = e.id != null && e.id.startsWith("friend:") ? DeckIcons.page("Friends") : DeckIcons.page("Settings");
            DeckGfx.icon(gear, right + 6.5f, cy - 7.5f, 15, 1.8f, hot ? DeckTheme.TEXT : DeckTheme.TEXT_2);
            right -= 12;
        }
        String note = e.note == null ? "" : e.note.get();
        if (note != null && !note.isEmpty()) {
            note = DeckControls.ellipsize(Style.VALUE, note, 150);
            DeckType.drawRight(Style.VALUE, note, right, cy, note.equals("In use") || note.equals("Join") ? DeckTheme.a(pal.accent(), 1) : DeckTheme.MUTED);
            right -= DeckType.width(Style.VALUE, note) + 14;
        }
        float tx = ix + 46;
        title(pal, e, tx, e.sub.isEmpty() ? cy : cy - 9, right - tx);
        if (!e.sub.isEmpty()) DeckType.draw(Style.FOOT, DeckControls.ellipsize(Style.FOOT, e.sub, right - tx), tx, cy + 11, DeckTheme.MUTED);
    }

    /** The title with the letters that matched in the accent colour. */
    private static void title(DeckTheme.Palette pal, Entry e, float x, float cy, float maxW) {
        String t = DeckControls.ellipsize(Style.NAME, e.title, maxW);
        if (e.mark == 0) { DeckType.draw(Style.NAME, t, x, cy, DeckTheme.TEXT); return; }
        int lit = DeckTheme.a(pal.accent(), 1);
        for (int a = 0; a < t.length(); ) {
            boolean on = a < 64 && (e.mark >> a & 1) != 0;
            int b = a + 1;
            while (b < t.length() && (b < 64 && (e.mark >> b & 1) != 0) == on) b++;
            // placed by the width up to here, so letters stay where they are in the plain title
            DeckType.draw(Style.NAME, t.substring(a, b), x + DeckType.width(Style.NAME, t.substring(0, a)), cy, on ? lit : DeckTheme.TEXT);
            a = b;
        }
    }

    // ------------------------------------------------------------------ list

    private void refresh() {
        rows = DeckPalette.search(all, line.text());
        tops = new float[rows.size()];
        float y = PAD;
        for (int i = 0; i < tops.length; i++) {
            if (i == 0 || !rows.get(i - 1).group.equals(rows.get(i).group)) y += GROUP - (i == 0 ? PAD - 2 : 0);
            tops[i] = y;
            y += ROW + ROW_GAP;
        }
        content = y + PAD - ROW_GAP;
        selected = 0;
        scroll.snap(0);
        mark.snap(tops.length == 0 ? 0 : tops[0]);
    }

    private float maxScroll() { return Math.max(0, content - LIST); }

    private int rowAt(float mx, float my) {
        if (mx < LX || mx >= LX + LW || my < LY || my >= LY + LIST) return -1;
        float y = my - LY + scroll.value;
        for (int i = 0; i < tops.length; i++) if (y >= tops[i] && y < tops[i] + ROW + ROW_GAP) return i;
        return -1;
    }

    private void select(int i) {
        if (rows.isEmpty()) return;
        selected = Math.max(0, Math.min(rows.size() - 1, i));
        float top = tops[selected] - GROUP, bottom = tops[selected] + ROW + PAD;
        if (top < scroll.target) scroll.target = Math.max(0, top);
        else if (bottom > scroll.target + LIST) scroll.target = Math.min(maxScroll(), bottom - LIST);
    }

    private void run(Entry e, boolean card) {
        Runnable r = card ? e.card : e.run;
        if (r == null) return;
        DeckPalette.remember(e.id);
        Kx.blip();
        r.run();
        if (client != null && client.currentScreen == this && (card || !e.stay)) close();
    }

    // ------------------------------------------------------------------ input

    @Override
    public boolean mouseClicked(Click click, boolean doubled) {
        float mx = DeckGfx.mouseX(), my = DeckGfx.mouseY();
        if (mx < PX || my < PY || mx >= PX + PW || my >= PY + PH) { close(); return true; }
        int i = rowAt(mx, my);
        if (i < 0 || click.button() > 1) return true;
        Entry e = rows.get(i);
        boolean shown = i == selected;                            // the gear is only drawn on the selected row
        selected = i;
        float right = LX + LW - 14 - (e.on != null ? 52 : 0) - GEAR;
        run(e, e.card != null && (click.button() == 1 || shown && mx >= right - 3 && mx < right + GEAR + 3));
        return true;
    }

    @Override
    public boolean mouseReleased(Click click) { return true; }

    @Override
    public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        scroll.target = (float) Math.max(0, Math.min(maxScroll(), scroll.target - vertical * 76));
        return true;
    }

    @Override
    public boolean keyPressed(KeyInput input) {
        int key = input.key();
        if (key == 256) close();
        else if (input.isDown()) select(selected + 1 < rows.size() ? selected + 1 : 0);
        else if (input.isUp()) select(selected > 0 ? selected - 1 : rows.size() - 1);
        else if (key == 267) select(selected + 7);                // Page Down
        else if (key == 266) select(selected - 7);                // Page Up
        else if (input.isEnter()) { if (selected < rows.size()) run(rows.get(selected), false); }
        else if (input.isTab()) { if (selected < rows.size()) run(rows.get(selected), true); }
        else {
            String before = line.text();
            line.key(input);
            if (!before.equals(line.text())) refresh();
        }
        return true;
    }

    @Override
    public boolean charTyped(CharInput input) {
        if ((input.modifiers() & 2) != 0 && (input.modifiers() & 4) == 0 || !input.isValidChar()) return true;
        String before = line.text();
        line.type(input.asString());
        if (!before.equals(line.text())) refresh();
        return true;
    }
}
