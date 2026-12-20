package com.krovex.client.gui.deck;

import com.krovex.client.features.ChatPlus;
import com.krovex.client.features.ChatSymbols;
import com.krovex.client.features.ChatView;
import com.krovex.client.features.ChatView.Tab;
import com.krovex.client.features.ChatWords;
import com.krovex.client.features.Friends;
import com.krovex.client.gui.deck.DeckHits.Cursor;
import com.krovex.client.gui.deck.DeckType.Style;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.input.CharInput;
import net.minecraft.client.input.KeyInput;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Better Chat's controls around the open Krovex chat: tabs and search above the messages, the words next to them and the
 * symbols above the bar. Drawn after the chat; the messages themselves are only covered by a window you opened.
 */
public final class DeckChat {
    private static final String SMILE = "M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18ZM8.3 14.2c1 1.6 2.3 2.3 3.7 2.3s2.7-.7 3.7-2.3M9 9.6v.6M15 9.6v.6";
    private static final String FUNNEL = "M4 5h16l-6.2 7.4V19l-3.6-2v-4.6Z", UP = "M6 14l6-6 6 6", DOWN = "M6 10l6 6 6-6", X = "M7 7l10 10M17 7L7 17";
    private static final float ROW = 28, CELL = 32;

    private enum Window { NONE, WORDS, SYMBOLS }

    private final Consumer<String> insert;
    private final DeckInput find = new DeckInput(60);
    private final DeckChatWords words = new DeckChatWords("chw");
    private Window window = Window.NONE;
    private boolean searching, typing, drawn;
    private float scroll, scrollMax;

    private record Glyph(String text, float x, float y, int colour) {}
    private final List<Glyph> glyphs = new ArrayList<>();
    private float[] glyphClip;

    /** {@code insert} gets the symbol that was clicked. */
    public DeckChat(Consumer<String> insert) { this.insert = insert; }

    /**
     * All places in GUI pixels: the left and top edge of the message panel, its right edge, the top of the input bar, and
     * the middle of the symbol button in the bar ({@code smileX} below 0 = no button).
     */
    public void draw(DrawContext context, int mouseX, int mouseY, float left, float top, float right, float bar, float smileX, float smileY) {
        drawn = true;
        glyphs.clear();
        DeckTheme.refresh();
        DeckGfx.begin(context, mouseX, mouseY);
        float[] win = DeckGfx.window();
        float k = win[2] / Math.max(1, MinecraftClient.getInstance().getWindow().getScaledWidth());
        try {
            DeckHits.begin();
            if (!ChatPlus.on()) { window = Window.NONE; return; }
            float y = Math.max(win[1] + 4, win[1] + top * k - ROW - 8), barY = win[1] + bar * k;
            row(win[0] + left * k, y, win[0] + win[2] - 8);
            if (smileX >= 0) smile(win[0] + smileX * k, win[1] + smileY * k);
            if (window == Window.WORDS) wordsWindow(win, win[0] + right * k + 10, barY - 10);
            if (window == Window.SYMBOLS) symbols(win, barY - 10);
            if (DeckHits.top() != null) DeckHits.applyCursor();          // otherwise the chat's own pointer stays
        } finally {
            DeckGfx.end();
        }
        glyphs(context, win, k);
    }

    // ------------------------------------------------------------------ tabs and search

    private void row(float x, float y, float edge) {
        boolean search = ChatView.search();
        List<Tab> shown = new ArrayList<>();
        if (ChatView.tabs()) for (Tab t : Tab.values()) if (t != Tab.FRIENDS || Friends.on()) shown.add(t);
        float w = 4 + (search ? 2 : 1) * (ROW - 4);
        for (Tab t : shown) w += tabWidth(t) + 2;
        bar(x, y, w);
        float cx = x + 4, h = ROW - 8;
        for (Tab t : shown) {
            float tw = tabWidth(t);
            String id = "chat:tab:" + t.name();
            boolean on = ChatView.tab() == t, over = DeckHits.isTop(id);
            if (on) DeckFx.activePill(cx, y + 4, tw, h, h / 2);
            else if (over) DeckGfx.box(cx, y + 4, tw, h, h / 2, DeckControls.solid(DeckTheme.a(0xFFFFFF, .07)), 0, 0);
            DeckType.drawCentre(Style.LABEL, t.label, cx + tw / 2, y + ROW / 2, on || over ? DeckTheme.TEXT : DeckTheme.TEXT_2);
            if (!on && ChatView.unread(t)) DeckGfx.box(cx + tw - 8, y + 6, 5, 5, 2.5f, DeckControls.solid(DeckPauseKit.accent(1)), 0, 0);
            DeckHits.add(id, cx, y, tw, ROW, Cursor.HAND, () -> ChatView.show(t));
            cx += tw + 2;
        }
        cx -= 2;
        if (search) { small("chat:find", DeckIcons.SEARCH, cx, y, searching, this::search); cx += ROW - 4; }
        small("chat:words", FUNNEL, cx, y, window == Window.WORDS, () -> toggle(Window.WORDS));
        if (searching) searchField(x + w + 6, y, edge);
    }

    private static float tabWidth(Tab t) { return DeckType.width(Style.LABEL, t.label) + 20; }

    private static void bar(float x, float y, float w) {
        DeckGfx.shadow(x, y, w, ROW, ROW / 2, 0, 6, 18, DeckTheme.a(DeckTheme.INK, .45));
        DeckGfx.box(x, y, w, ROW, ROW / 2, DeckControls.solid(DeckTheme.a(DeckTheme.BG, .86)), DeckTheme.LINE, 0);
    }

    private static void small(String id, String icon, float x, float y, boolean on, Runnable press) {
        boolean over = DeckHits.isTop(id);
        float s = ROW - 8;
        if (on) DeckFx.activePill(x + 2, y + 4, s, s, s / 2);
        else if (over) DeckGfx.box(x + 2, y + 4, s, s, s / 2, DeckControls.solid(DeckTheme.a(0xFFFFFF, .07)), 0, 0);
        DeckGfx.icon(icon, x + 2 + (s - 13) / 2, y + (ROW - 13) / 2, 13, 2, on || over ? DeckTheme.TEXT : DeckTheme.TEXT_2);
        DeckHits.add(id, x, y, ROW - 4, ROW, Cursor.HAND, press);
    }

    private void searchField(float x, float y, float edge) {
        float w = Math.min(340, edge - x);
        if (w < 200) { w = 340; x = edge - w; y = y >= 2 * ROW ? y - ROW - 4 : y + ROW + 4; }
        bar(x, y, w);
        boolean asked = !ChatView.query().isEmpty();
        int hits = asked ? ChatView.hits() : 0;
        String count = !asked ? "" : hits == 0 ? "None" : ChatView.hit() > 0 ? ChatView.hit() + " of " + hits : Integer.toString(hits);
        float right = 3 * (ROW - 4) + 4, cw = count.isEmpty() ? 0 : DeckType.width(Style.LABEL, count) + 10;
        find.draw("chat:field", "Search the chat", x + 3, y + 3, w - right - 4, ROW - 6, cw, typing, () -> typing = true);
        if (cw > 0) DeckType.drawRight(Style.LABEL, count, x + w - right - 11, y + ROW / 2, DeckTheme.TEXT_2);
        float bx = x + w - right;
        small("chat:older", UP, bx, y, false, () -> ChatView.jump(1));
        small("chat:newer", DOWN, bx + ROW - 4, y, false, () -> ChatView.jump(-1));
        small("chat:stop", X, bx + 2 * (ROW - 4), y, false, this::search);
    }

    /** Opens the search, or closes it and shows everything again. */
    private void search() {
        searching = typing = !searching;
        if (!searching) { find.clear(); ChatView.find(""); }
    }

    private void toggle(Window w) {
        window = window == w ? Window.NONE : w;
        words.unfocus();
        scroll = 0;
    }

    // ------------------------------------------------------------------ the words

    private void wordsWindow(float[] win, float x, float bottom) {
        float w = 372, iw = w - 40, view = Math.min(DeckChatWords.height(iw), win[3] - 150), h = view + 74;
        x = Math.max(win[0] + 8, Math.min(x, win[0] + win[2] - w - 8));
        float y = Math.max(win[1] + 8, bottom - h);
        DeckPauseKit.panel(x, y, w, h);
        DeckHits.add("chat:window", x, y, w, h, Cursor.ARROW, words::unfocus);
        DeckType.draw(Style.PV_TITLE, "Chat filter", x + 20, y + 32, DeckTheme.TEXT);
        DeckPauseKit.iconButton("chat:close", X, x + w - 46, y + 18, 28, true, 13, 2, () -> toggle(Window.WORDS));
        words.draw(x + 20, y + 58, iw, view);
    }

    // ------------------------------------------------------------------ the symbols

    private void smile(float cx, float cy) {
        boolean on = window == Window.SYMBOLS, over = DeckHits.isTop("chat:smile");
        if (on || over) DeckGfx.box(cx - 11, cy - 11, 22, 22, 11, DeckControls.solid(DeckTheme.a(0xFFFFFF, on ? .14 : .08)), 0, 0);
        DeckGfx.icon(SMILE, cx - 9, cy - 9, 18, 1.7f, on || over ? DeckTheme.TEXT : DeckTheme.TEXT_2);
        DeckHits.add("chat:smile", cx - 12, cy - 12, 24, 24, Cursor.HAND, () -> toggle(Window.SYMBOLS));
    }

    private void symbols(float[] win, float bottom) {
        float w = 12 * CELL + 40, view = Math.min(320, win[3] - 170), h = view + 84;
        float x = win[0] + win[2] - w - 8, y = Math.max(win[1] + 8, bottom - h);
        DeckPauseKit.panel(x, y, w, h);
        DeckHits.add("chat:window", x, y, w, h, Cursor.ARROW, null);
        DeckType.draw(Style.PV_TITLE, "Symbols", x + 20, y + 27, DeckTheme.TEXT);
        DeckPauseKit.iconButton("chat:close", X, x + w - 46, y + 13, 28, true, 13, 2, () -> toggle(Window.SYMBOLS));
        float top = y + 46, from = top - scroll, cy = from;
        glyphClip = new float[] {x + 12, top, x + w - 12, top + view};
        DeckGfx.clip(x + 12, top, w - 24, view);
        DeckHits.pushClip(x + 12, top, w - 24, view);
        try {
            List<String> recent = ChatWords.recent();
            if (!recent.isEmpty()) {
                List<ChatSymbols.Symbol> r = new ArrayList<>();
                for (String s : recent) r.add(new ChatSymbols.Symbol(s, ""));
                cy = group("chat:recent:", "Recent", r, x + 20, cy, w - 40, top, view);
            }
            for (ChatSymbols.Group g : ChatSymbols.GROUPS) cy = group("chat:sym:", g.title(), g.symbols(), x + 20, cy, w - 40, top, view);
            scrollMax = Math.max(0, cy - from - view);
            scroll = Math.min(scroll, scrollMax);
        } finally {
            DeckHits.popClip();
            DeckGfx.unclip();
        }
        String id = DeckHits.top(), line = "Click to put it in your message";
        if (id != null && id.startsWith("chat:sym:") && ChatView.names()) line = "You can also type :" + id.substring(9) + ":";
        DeckPauseKit.divider(x + 20, top + view + 4, w - 40);
        DeckType.draw(Style.LABEL, line, x + 20, top + view + 21, DeckTheme.TEXT_2);
    }

    private float group(String prefix, String title, List<ChatSymbols.Symbol> symbols, float x, float y, float w, float top, float view) {
        if (y + 24 > top && y < top + view) DeckType.draw(Style.LABEL, title, x, y + 13, DeckTheme.MUTED);
        y += 24;
        float cx = 0;
        for (ChatSymbols.Symbol s : symbols) {
            float tw = MinecraftClient.getInstance().textRenderer.getWidth(s.text()) * 2, cw = Math.max(CELL, tw + 16);
            if (cx > 0 && cx + cw > w + .5f) { cx = 0; y += CELL; }
            if (y + CELL > top && y < top + view) {
                String id = prefix + (s.name().isEmpty() ? s.text() : s.name());
                boolean over = DeckHits.isTop(id);
                if (over) DeckGfx.box(x + cx + 1, y + 1, cw - 2, CELL - 2, 9, DeckControls.solid(DeckTheme.a(0xFFFFFF, .10)), 0, 0);
                glyphs.add(new Glyph(s.text(), x + cx + (cw - tw) / 2, y + (CELL - 16) / 2, over ? 0xFFFFFFFF : 0xFF000000 | DeckTheme.TEXT));
                DeckHits.add(id, x + cx, y, cw, CELL, Cursor.HAND, () -> { insert.accept(s.text()); ChatWords.used(s.text()); });
            }
            cx += cw;
        }
        return y + CELL + 6;
    }

    /** The symbols in Minecraft's own font, so they look here the way they look in chat. */
    private void glyphs(DrawContext context, float[] win, float k) {
        if (glyphs.isEmpty() || glyphClip == null) return;
        context.enableScissor((int) Math.floor((glyphClip[0] - win[0]) / k), (int) Math.floor((glyphClip[1] - win[1]) / k),
                (int) Math.ceil((glyphClip[2] - win[0]) / k), (int) Math.ceil((glyphClip[3] - win[1]) / k));
        var m = context.getMatrices();
        for (Glyph g : glyphs) {
            m.pushMatrix();
            m.translate((g.x() - win[0]) / k, (g.y() - win[1]) / k);
            m.scale(2 / k, 2 / k);
            context.drawText(MinecraftClient.getInstance().textRenderer, g.text(), 0, 0, g.colour(), false);
            m.popMatrix();
        }
        context.disableScissor();
    }

    // ------------------------------------------------------------------ input

    /** The pointer is on one of these controls, so the chat under it must not react. */
    public boolean over() { return drawn && DeckHits.top() != null; }

    /** True when the click was for one of these controls. A click next to them closes an open window. */
    public boolean click(int button) {
        if (over()) {
            typing = false;                                              // the search field takes it back when it was pressed
            words.unfocus();
            if (button == 0) DeckHits.press();
            return true;
        }
        window = Window.NONE;
        typing = false;
        words.unfocus();
        return false;
    }

    public boolean wheel(double amount) {
        if (!over() || window == Window.NONE) return false;
        if (window == Window.WORDS) words.wheel(amount);
        else scroll = (float) Math.clamp(scroll - amount * 40, 0, scrollMax);
        return true;
    }

    public boolean key(KeyInput in) {
        boolean ctrl = (in.modifiers() & (2 | 8)) != 0, shift = (in.modifiers() & 1) != 0;
        if (ctrl && in.key() == 70 && ChatView.search()) {
            if (searching && !typing) typing = true; else search();
            words.unfocus();
            return true;
        }
        if (in.key() == 256) {                                           // Esc: first what was opened last
            if (window != Window.NONE) { toggle(window); return true; }
            if (searching) { search(); return true; }
            return false;
        }
        if (window == Window.WORDS && words.key(in)) return true;
        if (!searching || !typing) return false;
        switch (in.key()) {
            case 257, 335 -> ChatView.jump(shift ? -1 : 1);              // Enter: the next older one
            case 265 -> ChatView.jump(1);
            case 264 -> ChatView.jump(-1);
            default -> { find.key(in); ChatView.find(find.text()); }
        }
        return true;
    }

    public boolean chr(CharInput in) {
        if (window == Window.WORDS && words.chr(in)) return true;
        if (!searching || !typing) return false;
        find.chr(in);
        ChatView.find(find.text());
        return true;
    }
}
