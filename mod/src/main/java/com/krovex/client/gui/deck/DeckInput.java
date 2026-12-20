package com.krovex.client.gui.deck;

import com.krovex.client.gui.deck.DeckHits.Cursor;
import com.krovex.client.gui.deck.DeckType.Style;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.input.CharInput;
import net.minecraft.client.input.KeyInput;
import net.minecraft.util.StringHelper;

/** A one-line text field in the deck look, with the caret at the end. Ctrl+A, then typing, replaces everything. */
final class DeckInput {
    private final int max;
    private String text = "";
    private boolean all;

    DeckInput(int max) { this.max = max; }

    String text() { return text; }
    void clear() { text = ""; all = false; }

    /** {@code right} = room kept free at the right end. */
    void draw(String id, String hint, float x, float y, float w, float h, float right, boolean focused, Runnable press) {
        DeckGfx.box(x, y, w, h, Math.min(12, h / 2), DeckControls.solid(DeckTheme.INPUT_BG), focused ? DeckTheme.SEARCH_BORDER_ACTIVE : DeckTheme.LINE_2, 0);
        float room = w - 22 - right, cy = y + h / 2;
        String shown = text;
        while (shown.length() > 1 && DeckType.width(Style.PILL, shown) > room) shown = shown.substring(shown.offsetByCodePoints(0, 1));
        float tw = text.isEmpty() ? 0 : DeckType.width(Style.PILL, shown);
        if (all && focused && tw > 0) DeckGfx.rect(x + 10, cy - 8, tw + 2, 16, DeckTheme.a(DeckTheme.palette().accent(), .35));
        if (text.isEmpty()) DeckType.draw(Style.PILL, DeckPauseKit.fit(Style.PILL, hint, room), x + 11, cy, DeckTheme.SEARCH_PLACEHOLDER);
        else DeckType.draw(Style.PILL, shown, x + 11, cy, DeckTheme.TEXT);
        if (focused && !all && DeckGfx.nowMs() / 500 % 2 == 0) DeckGfx.rect(x + 12 + tw, cy - 7, 1, 14, DeckTheme.TEXT);
        DeckHits.add(id, x, y, w, h, Cursor.IBEAM, press);
    }

    boolean chr(CharInput in) {
        if (!in.isValidChar()) return false;
        put(in.asString());
        return true;
    }

    private void put(String s) {
        if (all) clear();
        String t = text + StringHelper.stripInvalidChars(s);
        text = t.length() > max ? t.substring(0, max) : t;
    }

    void key(KeyInput in) {
        boolean ctrl = (in.modifiers() & (2 | 8)) != 0;
        if (in.key() == 259) {                                           // backspace
            if (all || ctrl && text.indexOf(' ') < 0) clear();
            else if (ctrl) text = text.stripTrailing().replaceFirst("\\S+$", "");
            else if (!text.isEmpty()) text = text.substring(0, text.offsetByCodePoints(text.length(), -1));
        } else if (ctrl && in.key() == 65) all = !text.isEmpty();
        else if (ctrl && in.key() == 86) put(MinecraftClient.getInstance().keyboard.getClipboard());
        else if (ctrl && in.key() == 67 && all) MinecraftClient.getInstance().keyboard.setClipboard(text);
        else if (in.key() == 263 || in.key() == 262) all = false;
    }
}
