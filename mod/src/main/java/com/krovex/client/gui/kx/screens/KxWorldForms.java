package com.krovex.client.gui.kx.screens;

import com.krovex.client.gui.kx.Kx;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.item.ItemStack;

import java.util.List;

/**
 * Parts shared by the menus behind "Create New World" (game rules, experiments, customize), all in that screen's look.
 * They only draw: the vanilla screen underneath keeps its values, checks and Done / Cancel.
 */
final class KxWorldForms {
    private KxWorldForms() {}

    static final int SUB = 0xFFD6CCF7, RED = 0xFFF87171;
    static final float PAD = 26, BUTTON = 52;

    /** The inside of a panel: content goes from {@code y} to {@code bottom}, the buttons sit at {@code by}. */
    record Frame(float x, float y, float w, float bottom, float by) {}

    /** Backdrop, glass panel and title. {@code right} = room kept free at the right of the title. */
    static Frame open(String title, String sub, float pw, float ph, float right, float age) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc != null && mc.world != null) {                                   // from the pause menu
            Kx.rect(0, 0, Kx.W, Kx.H, 0, 0xFF12072B);
            Kx.blob(Kx.W / 2, Kx.H / 2 - 40, 420, 90, 0x59E879F9);
        } else KxHost.background(.45f);
        float[] p = KxHost.fitPanel(pw, ph);
        Kx.enter(age, .5f, 12, .97f, p[0] + p[2] / 2, p[1] + p[3] / 2);
        KxHost.panel(p[0], p[1], p[2], p[3]);
        float x = p[0] + PAD, y = p[1] + PAD, w = p[2] - 2 * PAD, max = w - right;
        float tw = Kx.textW(title, 26, 500, Kx.Font.HEAD), size = tw <= max ? 26 : Math.max(13, 26 * max / tw);
        Kx.head(title, x, y + (26 - size) / 2, size, 500, 0xFFFFFFFF);
        line(sub, x, y + 36, max, 13, 500, SUB);
        float by = p[1] + p[3] - PAD - BUTTON;
        return new Frame(x, y + 54 + 14, w, by - 14, by);
    }

    /** One line of text centred in its line box [y, y + size], made smaller and then cut to fit {@code max}. */
    static void line(String s, float x, float y, float max, float size, int weight, int color) {
        float sz = size;
        while (sz > size * .8f && Kx.textW(s, sz, weight) > max) sz -= .5f;
        Kx.textBox(Kx.fit(s, max, sz, weight), x, y + (size - sz) / 2, sz, weight, color);
    }

    /** Text over several lines. */
    static void lines(List<String> text, float x, float y, float step, float size, int weight, int color) {
        for (int i = 0; i < text.size(); i++) Kx.textBox(text.get(i), x, y + i * step, size, weight, color);
    }

    /** A text box the player types into. Behind it is a vanilla field, so typing, pasting and selecting are vanilla's. */
    interface Box {
        String text();
        int cursor();
        String selected();
        boolean focused();
        void focus();
    }

    static Box box(Screen s, TextFieldWidget tf) {
        return new Box() {
            @Override public String text() { return tf.getText(); }
            @Override public int cursor() { return Math.clamp(tf.getCursor(), 0, tf.getText().length()); }
            @Override public String selected() { return tf.getSelectedText(); }
            @Override public boolean focused() { return s.getFocused() == tf && tf.isFocused(); }
            @Override public void focus() {
                if (s.getFocused() instanceof TextFieldWidget old && old != tf) old.setFocused(false);
                s.setFocused(tf);
                tf.setFocused(true);
                tf.setCursorToEnd(false);
            }
        };
    }

    /** Draws a box as a glass field: long text follows the caret, {@code bad} = red (the value is not allowed). */
    static void input(Box b, String id, String placeholder, float x, float y, float w, float h, float r, boolean bad) {
        boolean focused = b.focused();
        Kx.glass(x, y, w, h, r);
        if (bad) { Kx.rect(x, y, w, h, r, 0x33EF4444); Kx.outline(x, y, w, h, r, 2, RED); }
        else if (focused) Kx.outline(x - 2, y - 2, w + 4, h + 4, r + 2, 2, 0xCCC4B5FD);
        String text = b.text(), sel = b.selected();
        int at = Math.min(b.cursor(), text.length());
        float in = 14, room = w - 2 * in, ty = y + (h - 14) / 2;
        float caret = Kx.textW(text.substring(0, at), 14, 600), shift = focused ? Math.max(0, caret + 4 - room) : 0;
        Kx.clip(x + in - 2, y, room + 4, h);
        if (focused && !sel.isEmpty()) {          // the selection runs from the caret to either side
            int from = text.startsWith(sel, at) ? at : Math.max(0, at - sel.length());
            Kx.rect(x + in - shift + Kx.textW(text.substring(0, from), 14, 600), ty - 3, Kx.textW(sel, 14, 600), 21, 4, 0x80A78BFA);
        }
        if (text.isEmpty()) Kx.textBox(Kx.fit(placeholder, room, 14, 500), x + in, ty, 14, 500, 0x99D6CCF7);
        else Kx.textBox(text, x + in - shift, ty, 14, 600, bad ? 0xFFFCA5A5 : 0xFFFFFFFF);
        if (focused && System.currentTimeMillis() / 500 % 2 == 0) Kx.rect(x + in - shift + caret, ty - 2, 1.5f, 18, 0, 0xFFFFFFFF);
        Kx.unclip();
        if (Kx.area(id, x, y, w, h)) b.focus();
    }

    /** A glass row with a soft hover; {@code chosen} = marked with the accent. Only draws: ask {@link Kx#area} for the click. */
    static void row(String id, float x, float y, float w, float h, boolean chosen, boolean clickable) {
        float hv = Kx.fade(id + "#h", clickable && Kx.hover(id, x, y, w, h), .15f);
        Kx.glass(x, y, w, h, 14);
        if (chosen) { Kx.rect(x, y, w, h, 14, 0x40A78BFA); Kx.outline(x, y, w, h, 14, 2, 0xFFC4B5FD); }
        if (hv > 0) Kx.rect(x, y, w, h, 14, (Math.round(hv * 0x1E) << 24) | 0xFFFFFF);
    }

    /** A picture of an item in a square (drawn by the game, so never recoloured). */
    interface Icon { void draw(float x, float y, float size); }

    static Icon icon(ItemStack stack) {
        return (x, y, size) -> {
            if (stack == null || stack.isEmpty()) return;
            var m = Kx.c.getMatrices();
            m.pushMatrix();
            m.translate(Kx.px(x), Kx.px(y));
            m.scale(Kx.px(size) / 16f, Kx.px(size) / 16f);
            Kx.c.drawItem(stack, 0, 0);
            m.popMatrix();
        };
    }

    /** The icon on a small dark tile. */
    static void tile(Icon icon, float x, float y, float size) {
        Kx.rect(x, y, size, size, 9, 0x33000000);
        icon.draw(x + 4, y + 4, size - 8);
    }
}
