package com.krovex.client.gui.deck;

import com.krovex.client.KrovexClientMod;
import com.krovex.client.features.ChatPlus;
import com.krovex.client.features.ChatWords;
import com.krovex.client.gui.deck.DeckHits.Cursor;
import com.krovex.client.gui.deck.DeckType.Style;
import net.minecraft.client.input.CharInput;
import net.minecraft.client.input.KeyInput;

import java.util.List;

/** Better Chat's words: what to hide and what to highlight. Shown next to the open chat and on its own page. */
final class DeckChatWords {
    private static final float ROW = 34, FIELD = 32, CHIP = 26;
    private static final String X = "M7 7l10 10M17 7L7 17";
    private final String id;
    private final DeckInput hide = new DeckInput(ChatWords.LONGEST), mark = new DeckInput(ChatWords.LONGEST);
    private int focus;                                                   // 0 none, 1 hide, 2 highlight
    private float scroll, scrollMax;

    DeckChatWords(String id) { this.id = id; }

    void unfocus() { focus = 0; }

    /** Height of everything at this width. */
    static float height(float w) {
        return ROW + 12 + section(ChatWords.hide(), w) + 12 + section(ChatWords.highlight(), w);
    }
    private static float section(List<String> words, float w) { return ROW + FIELD + 8 + chips(null, words, 0, 0, w, null); }

    /** Draws it in a window {@code view} high; scrolls when the lists are longer than that. */
    void draw(float x, float y, float w, float view) {
        scrollMax = Math.max(0, height(w) - view);
        scroll = Math.min(scroll, scrollMax);
        DeckGfx.clip(x - 8, y, w + 16, view);
        DeckHits.pushClip(x - 8, y, w + 16, view);
        try {
            y -= scroll;
            toggle("joinleave", "Hide join and leave messages", false, x, y, w);
            y += ROW + 6;
            DeckPauseKit.divider(x, y, w);
            y += 6;
            y = part(1, hide, ChatWords.hide(), "filter", "Hide messages with these words", "Word to hide", x, y, w) + 6;
            DeckPauseKit.divider(x, y, w);
            y += 6;
            part(2, mark, ChatWords.highlight(), "mention", "Highlight your name and these words", "Word to highlight", x, y, w);
        } finally {
            DeckHits.popClip();
            DeckGfx.unclip();
        }
    }

    void wheel(double amount) { scroll = (float) Math.clamp(scroll - amount * 40, 0, scrollMax); }

    private float part(int n, DeckInput in, List<String> words, String key, String label, String hint, float x, float y, float w) {
        toggle(key, label, true, x, y, w);
        y += ROW;
        boolean full = words.size() >= ChatWords.MAX;
        in.draw(id + ":in" + n, full ? "The list is full" : hint, x, y, w - 74, FIELD, 0, focus == n, () -> focus = n);
        DeckPauseKit.primary(id + ":add" + n, "Add", x + w - 66, y, 66, FIELD, !in.text().isBlank() && !full, () -> add(in, words));
        y += FIELD + 8;
        return y + chips(id + ":w" + n + ":", words, x, y, w, words);
    }

    private static void add(DeckInput in, List<String> words) {
        ChatWords.add(words, in.text());
        in.clear();
    }

    private void toggle(String key, String label, boolean def, float x, float y, float w) {
        var store = KrovexClientMod.moduleStateStore();
        boolean on = store.stateFor(ChatPlus.ID).flag(key, def);
        DeckType.draw(Style.LABEL, DeckPauseKit.fit(Style.LABEL, label, w - 52), x, y + ROW / 2, DeckTheme.TEXT);
        DeckControls.toggle(x + w - 40, y + (ROW - 24) / 2, DeckAnim.smooth(id + ":t:" + key, on ? 1 : 0).to(on ? 1 : 0, 160));
        DeckHits.add(id + ":t:" + key, x, y, w, ROW, Cursor.HAND, () -> { store.stateFor(ChatPlus.ID).setFlag(key, !on); store.save(); });
    }

    /** The words as chips, as many rows as they need; returns the height. {@code id} null = only measure. */
    private static float chips(String id, List<String> words, float x, float y, float w, List<String> from) {
        if (words.isEmpty()) return 0;
        float cx = 0, cy = 0;
        for (String word : List.copyOf(words)) {
            String shown = DeckPauseKit.fit(Style.LABEL, word, w - 40);
            float cw = DeckType.width(Style.LABEL, shown) + 36;
            if (cx > 0 && cx + cw > w) { cx = 0; cy += CHIP + 6; }
            if (id != null) {
                boolean over = DeckHits.isTop(id + word);
                DeckGfx.box(x + cx, y + cy, cw, CHIP, CHIP / 2, DeckControls.solid(over ? DeckTheme.a(0xFFFFFF, .10) : DeckTheme.CHIP_BG), DeckTheme.LINE_2, 0);
                DeckType.draw(Style.LABEL, shown, x + cx + 11, y + cy + CHIP / 2, DeckTheme.TEXT);
                DeckGfx.icon(X, x + cx + cw - 22, y + cy + (CHIP - 12) / 2, 12, 2.2f, over ? DeckTheme.TEXT : DeckTheme.MUTED);
                DeckHits.add(id + word, x + cx, y + cy, cw, CHIP, Cursor.HAND, () -> ChatWords.remove(from, word));
            }
            cx += cw + 6;
        }
        return cy + CHIP + 6;
    }

    /** Keys while one of the fields has the focus; false when none has. */
    boolean key(KeyInput in) {
        if (focus == 0) return false;
        DeckInput field = focus == 1 ? hide : mark;
        if (in.key() == 257 || in.key() == 335) add(field, focus == 1 ? ChatWords.hide() : ChatWords.highlight());
        else if (in.key() == 258) focus = 3 - focus;                     // Tab
        else field.key(in);
        return true;
    }

    boolean chr(CharInput in) {
        if (focus == 0) return false;
        (focus == 1 ? hide : mark).chr(in);
        return true;
    }
}
