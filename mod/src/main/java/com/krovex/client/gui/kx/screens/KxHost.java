package com.krovex.client.gui.kx.screens;

import com.krovex.client.gui.kx.Kx;
import com.krovex.client.gui.kx.KxBind;
import com.krovex.client.gui.kx.KxPaint;
import com.krovex.client.gui.kx.KxPrefs;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.Element;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.tab.Tab;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.client.gui.widget.CyclingButtonWidget;
import net.minecraft.client.gui.widget.PressableWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.client.input.CharInput;
import net.minecraft.client.input.KeyInput;
import net.minecraft.text.Text;
import net.minecraft.text.TranslatableTextContent;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Shared parts of the Krovex versions of vanilla screens (world list, server list, create world, add server, options...).
 * Those screens SUBCLASS the vanilla screen: vanilla's init() still builds every widget and keeps every action and
 * parent link (BACK RULE), but nothing vanilla is drawn or clicked directly. The glass design is drawn with Kx and each
 * Krovex button presses the matching vanilla widget (found by its translation key), so no vanilla behaviour is lost.
 */
public final class KxHost {
    private KxHost() {}

    // ------------------------------------------------------------------ frame

    /** Draws one frame of a hosted screen in design units (1440 x 900 designs). */
    public static void render(Screen s, DrawContext c, int mx, int my, float layoutHeight, Runnable ui) {
        Kx.begin(c, mx, my, layoutHeight);
        try {
            if (Kx.confirmOpen()) Kx.modalComing();
            ui.run();
            Kx.drawConfirm();
        } finally {
            Kx.end();
        }
    }

    /** The designs' page background: dark violet with three soft glows, the pink blob and a dark veil. */
    public static void background(float veil) {
        // Title: Scene: every menu shows the title's landscape (the crash screen and the plain loading screen pass 0 and
        // keep this page). Krovex classic: exactly this page, as always
        if (veil > 0 && KxSceneLook.landscape()) { KxSceneLook.backdrop(veil); return; }
        float W = Kx.W, H = Kx.H;
        Kx.rect(0, 0, W, H, 0, Kx.BG);
        KxPaint.glow(Kx.c, Kx.px(W * .18f - 900), Kx.px(H * .12f - 600), Kx.px(1800), Kx.px(1200), Kx.col(0x997C3AED));
        KxPaint.glow(Kx.c, Kx.px(W * .88f - 800), Kx.px(H * .20f - 600), Kx.px(1600), Kx.px(1200), Kx.col(0x8CC026D3));
        KxPaint.glow(Kx.c, Kx.px(W * .60f - 900), Kx.px(H - 700), Kx.px(1800), Kx.px(1400), Kx.col(0x994338CA));
        Kx.blob(W / 2, H / 2 - 40, 420, 90, 0x59E879F9);
        if (veil > 0) Kx.rect(0, 0, W, H, 0, (Math.round(veil * 255) << 24) | 0x0A021E);
    }

    /** Horizontal offset that centres the 1440-wide designs on the current window (design units). */
    public static float ox() { return (Kx.W - 1440) / 2; }

    /**
     * Panel {x, y, w, h} of the Options sub-screens (900-high layout): the design size {@code pw} x {@code ph}, centred,
     * a little above the middle (exactly the old py 64 for ph 732 at Menu size 100%). When Menu size or a narrow window
     * makes the screen smaller, it shrinks to fit, its bottom kept clear of the Custom menu corner switch (H - 70); the
     * lists inside size themselves from this rectangle. Never smaller than 320 x 360, so nothing inside turns negative
     * in a tiny window.
     */
    public static float[] fitPanel(float pw, float ph) {
        float w = Math.max(320, Math.min(pw, Kx.W - 48)), h = Math.max(360, Math.min(ph, Kx.H - 100));
        return new float[] {(Kx.W - w) / 2, Math.max(20, (Kx.H - h) / 2 - 20), w, h};
    }

    /** The glass panel of these screens: radius 34, the darker violet glass. */
    public static void panel(float x, float y, float w, float h) {
        Kx.glass(x, y, w, h, 34, Kx.grad(160, 0x9928125A, 0xAD160934));
        Kx.gloss(x, y, w, h, 34);
    }

    /** Title (Unbounded 26) + sub line (13, #d6ccf7). */
    public static void title(String title, String sub, float x, float y) {
        Kx.head(title, x, y, 26, 500, 0xFFFFFFFF);
        if (sub != null) Kx.text(sub, x, y + 36, 13, 500, 0xFFD6CCF7);
    }

    /** A .btn (radius 16, 15px bold), primary = the accent gloss. Returns true when clicked. */
    public static boolean btn(String id, String label, float x, float y, float w, float h, boolean primary, boolean enabled) {
        return Kx.pill(id, label, x, y, w, h, primary ? Kx.Pill.PRIMARY : Kx.Pill.GLASS, 16, enabled);
    }

    /** Label (13/800) above a glass text field (46 high, radius 14). Returns the new text. */
    public static String input(String id, String label, String value, String placeholder, float x, float y, float w, int maxLen) {
        Kx.text(label, x, y, 13, 800, 0xFFFFFFFF);
        return Kx.field(id, value, placeholder, x, y + 22, w, 46, 14, null, maxLen);
    }

    /** A glass row button (46 high, radius 14): label on the left, value chip on the right. True when clicked. */
    public static boolean optionRow(String id, String label, String chip, float x, float y, float w, boolean enabled) {
        boolean over = enabled && Kx.hover(id, x, y, w, 46);
        float hv = Kx.fade(id + "#h", over, .15f);
        Kx.pushAlpha(enabled ? 1f : .5f);
        Kx.glass(x, y, w, 46, 14);
        if (hv > 0) Kx.rect(x, y, w, 46, 14, (Math.round(hv * 0x1E) << 24) | 0xFFFFFF);
        Kx.textBox(label, x + 14, y + 16, 14, 700, 0xFFFFFFFF);
        if (chip != null && !chip.isEmpty()) {
            String c = Kx.fit(chip, w - Kx.textW(label, 14, 700) - 60, 11, 700);
            Kx.chip(c, x + w - 14 - Kx.chipW(c, 11), y + (46 - (Kx.sz(11) + 10)) / 2);
        }
        Kx.popAlpha();
        return enabled && Kx.area(id, x, y, w, 46);
    }

    // ------------------------------------------------------------------ input (forward to Kx, never to vanilla widgets)

    public static boolean click(Click click) {
        Kx.mousePressed(click.x(), click.y(), click.button());
        return true;
    }

    public static boolean release(Click click) {
        Kx.mouseReleased(click.x(), click.y(), click.button());
        return true;
    }

    public static boolean scroll(double vertical) {
        Kx.scrolled(vertical);
        return true;
    }

    public static boolean chars(CharInput input) {
        if (input.isValidChar()) Kx.typed(input.asString());
        return true;
    }

    /** Key handling like KxScreen: Escape closes a dialog / unfocuses / runs {@code escape}; other keys go to Kx. */
    public static boolean key(KeyInput input, Runnable escape) {
        if (KxBind.capturing() && !Kx.confirmOpen()) { KxBind.key(input.key()); return true; }
        if (input.key() == 256) {
            if (Kx.confirmOpen()) { Kx.key(256, input.modifiers()); return true; }
            if (Kx.hasFocus()) { Kx.clearFocus(); return true; }
            escape.run();
            return true;
        }
        Kx.key(input.key(), input.modifiers());
        return true;
    }

    // ------------------------------------------------------------------ vanilla widgets

    /** Every widget of the screen, including those on tabs that are not shown (CreateWorldScreen). */
    public static List<ClickableWidget> widgets(Screen s) {
        List<ClickableWidget> out = new ArrayList<>();
        for (Element e : s.children()) if (e instanceof ClickableWidget w && !out.contains(w)) out.add(w);
        for (Tab t : tabs(s)) t.forEachChild(w -> { if (!out.contains(w)) out.add(w); });
        return out;
    }

    /** The tabs of a tabbed vanilla screen (empty when it has none). */
    public static List<Tab> tabs(Screen s) {
        List<Tab> out = new ArrayList<>();
        Object nav = field(s, net.minecraft.client.gui.widget.TabNavigationWidget.class);
        if (nav == null) return out;
        for (Field f : allFields(nav.getClass())) {
            if (!List.class.isAssignableFrom(f.getType())) continue;
            try {
                f.setAccessible(true);
                Object v = f.get(nav);
                if (v instanceof List<?> l && !l.isEmpty() && l.get(0) instanceof Tab) for (Object o : l) out.add((Tab) o);
            } catch (ReflectiveOperationException | RuntimeException ignored) { }
        }
        return out;
    }

    /** The widgets on one tab. */
    public static List<ClickableWidget> tabWidgets(Tab t) {
        List<ClickableWidget> out = new ArrayList<>();
        t.forEachChild(out::add);
        return out;
    }

    /** Translation keys found in a text (its own key, and for "Option: value" texts also the option's key). */
    public static List<String> keys(Text t) {
        List<String> out = new ArrayList<>();
        collect(t, out, 0);
        return out;
    }

    private static void collect(Text t, List<String> out, int depth) {
        if (t == null || depth > 3) return;
        if (t.getContent() instanceof TranslatableTextContent tc) {
            out.add(tc.getKey());
            for (Object a : tc.getArgs()) if (a instanceof Text at) collect(at, out, depth + 1);
        }
        for (Text sib : t.getSiblings()) collect(sib, out, depth + 1);
    }

    /** The first widget whose message carries translation key {@code key}, or null. */
    public static ClickableWidget find(List<ClickableWidget> widgets, String key) {
        for (ClickableWidget w : widgets) if (w instanceof PressableWidget && keys(w.getMessage()).contains(key)) return w;
        // cycling buttons that show only their value keep the option name in a Text field of their own
        for (ClickableWidget w : widgets) {
            if (!(w instanceof CyclingButtonWidget<?>)) continue;
            for (Text t : fieldsOf(w, Text.class)) if (keys(t).contains(key)) return w;
        }
        // option grids (Create World: Generate Structures, Bonus Chest): a text label followed by its on/off button
        for (int i = 0; i < widgets.size(); i++) {
            if (widgets.get(i) instanceof PressableWidget || !keys(widgets.get(i).getMessage()).contains(key)) continue;
            for (int j = i + 1; j < widgets.size(); j++) if (widgets.get(j) instanceof CyclingButtonWidget<?> c) return c;
        }
        return null;
    }

    /**
     * A glass text field that shows and edits a VANILLA text field: clicking it gives the vanilla field the focus, so
     * typing, selection, paste and its change listener all stay vanilla's (used on screens Krovex paints over).
     */
    public static void vfield(Screen s, TextFieldWidget tf, String id, String label, String placeholder, float x, float y, float w) {
        if (tf == null) return;
        Kx.text(label, x, y, 13, 800, 0xFFFFFFFF);
        y += 22;
        boolean focused = s.getFocused() == tf && tf.isFocused();
        Kx.glass(x, y, w, 46, 14);
        if (focused) Kx.outline(x - 2, y - 2, w + 4, 50, 16, 2, 0xCCC4B5FD);
        String text = tf.getText();
        Kx.clip(x + 10, y, w - 20, 46);
        if (text.isEmpty()) Kx.text(placeholder, x + 14, y + 15, 14, 500, 0x99D6CCF7);
        else Kx.text(text, x + 14, y + 15, 14, 600, 0xFFFFFFFF);
        if (focused && (System.currentTimeMillis() / 500) % 2 == 0) {
            float cx = x + 14 + Kx.textW(text.substring(0, Math.min(tf.getCursor(), text.length())), 14, 600);
            Kx.rect(cx, y + 13, 1.5f, 20, 0, 0xFFFFFFFF);
        }
        Kx.unclip();
        if (Kx.area(id, x, y, w, 46)) {
            if (s.getFocused() instanceof TextFieldWidget old && old != tf) old.setFocused(false);
            s.setFocused(tf);
            tf.setFocused(true);
            tf.setCursorToEnd(false);
        }
    }

    /** A label-less Krovex text field drawn over a vanilla TextFieldWidget (focus and typing stay with vanilla). */
    public static void boundField(Screen s, TextFieldWidget tf, String id, float x, float y, float w, float h) {
        boolean focused = s.getFocused() == tf && tf.isFocused();
        Kx.glass(x, y, w, h, h / 2);
        if (focused) Kx.outline(x - 2, y - 2, w + 4, h + 4, h / 2 + 2, 2, 0xCCC4B5FD);
        String text = tf.getText();
        Kx.clip(x + 14, y, w - 28, h);
        float ty = y + (h - 14) / 2;
        if (text.isEmpty()) Kx.text("Type here", x + 16, ty, 14, 500, 0x99D6CCF7);
        else Kx.text(text, x + 16, ty, 14, 600, 0xFFFFFFFF);
        if (focused && (System.currentTimeMillis() / 500) % 2 == 0) {
            float cx = x + 16 + Kx.textW(text.substring(0, Math.min(tf.getCursor(), text.length())), 14, 600);
            Kx.rect(cx, ty - 2, 1.5f, 18, 0, 0xFFFFFFFF);
        }
        Kx.unclip();
        if (Kx.area(id, x, y, w, h)) {
            if (s.getFocused() instanceof TextFieldWidget old && old != tf) old.setFocused(false);
            s.setFocused(tf);
            tf.setFocused(true);
            tf.setCursorToEnd(false);
        }
    }

    /** Drops vanilla text-field focus when the player clicks somewhere else. */
    public static void unfocusVanilla(Screen s) {
        if (s.getFocused() instanceof TextFieldWidget tf) tf.setFocused(false);
        s.setFocused(null);
    }

    public static ClickableWidget find(Screen s, String key) { return find(widgets(s), key); }

    /** Presses the vanilla widget with {@code key} the way a click would (only when it is active and visible). */
    public static boolean press(ClickableWidget w) { return press(w, false); }

    public static boolean press(ClickableWidget w, boolean backwards) {
        if (!(w instanceof PressableWidget p) || !w.active || !w.visible) return false;
        // run after this frame: an action may open a screen or start a world, which can draw frames of its own
        later(() -> p.onPress(new KeyInput(257, 0, backwards ? 1 : 0)));   // modifiers 1 = Shift: cycling buttons step back
        return true;
    }

    public static boolean press(Screen s, String key) { return press(find(s, key)); }

    /** Runs {@code r} on the client thread after the current frame (never inside Kx.begin / Kx.end). */
    public static void later(Runnable r) { net.minecraft.client.MinecraftClient.getInstance().send(r); }

    public static boolean active(ClickableWidget w) { return w != null && w.active && w.visible; }

    public static boolean active(Screen s, String key) { return active(find(s, key)); }

    /** "Option: value" of a cycling button -> "value"; other buttons -> their label. */
    public static String valueOf(ClickableWidget w) {
        if (w == null) return "";
        if (w instanceof CyclingButtonWidget<?> && w.getMessage().getContent() instanceof TranslatableTextContent tc
                && tc.getKey().equals("options.generic_value") && tc.getArgs().length > 1) {
            Object v = tc.getArgs()[1];
            return v instanceof Text t ? t.getString() : String.valueOf(v);
        }
        String s = w.getMessage().getString();
        int i = s.lastIndexOf(": ");
        return i >= 0 ? s.substring(i + 2) : s;
    }

    /** Text fields of a list of widgets, in order. */
    public static List<TextFieldWidget> fields(List<ClickableWidget> ws) {
        List<TextFieldWidget> out = new ArrayList<>();
        for (ClickableWidget w : ws) if (w instanceof TextFieldWidget t) out.add(t);
        return out;
    }

    /** Kx field bound to a vanilla text field: shows its text, and typing sets it (its change listener runs). */
    public static void bind(TextFieldWidget tf, String id, String label, String placeholder, float x, float y, float w) {
        if (tf == null) return;
        String now = tf.getText();
        String next = input(id, label, now, placeholder, x, y, w, 256);
        if (!next.equals(now)) tf.setText(next);
    }

    // ------------------------------------------------------------------ reflection by type (names differ at runtime)

    /** The value of the first field of {@code type} (exact or subtype) declared anywhere in o's class hierarchy. */
    @SuppressWarnings("unchecked")
    public static <T> T field(Object o, Class<T> type) {
        if (o == null) return null;
        for (Field f : allFields(o.getClass())) {
            if (java.lang.reflect.Modifier.isStatic(f.getModifiers()) || !type.isAssignableFrom(f.getType())) continue;
            try {
                f.setAccessible(true);
                Object v = f.get(o);
                if (v != null) return (T) v;
            } catch (ReflectiveOperationException | RuntimeException ignored) { }
        }
        return null;
    }

    /** All values of fields of {@code type} in o's class hierarchy, in declaration order (subclass first). */
    @SuppressWarnings("unchecked")
    public static <T> List<T> fieldsOf(Object o, Class<T> type) {
        List<T> out = new ArrayList<>();
        if (o == null) return out;
        for (Field f : allFields(o.getClass())) {
            if (java.lang.reflect.Modifier.isStatic(f.getModifiers()) || !type.isAssignableFrom(f.getType())) continue;
            try {
                f.setAccessible(true);
                Object v = f.get(o);
                if (v != null) out.add((T) v);
            } catch (ReflectiveOperationException | RuntimeException ignored) { }
        }
        return out;
    }

    /** The parent screen kept in a vanilla screen (its first Screen field). */
    public static Screen parentOf(Screen s) {
        for (Field f : allFields(s.getClass())) {
            if (java.lang.reflect.Modifier.isStatic(f.getModifiers()) || !Screen.class.isAssignableFrom(f.getType())) continue;
            try { f.setAccessible(true); return (Screen) f.get(s); } catch (ReflectiveOperationException | RuntimeException ignored) { }
        }
        return null;
    }

    private static List<Field> allFields(Class<?> c) {
        List<Field> out = new ArrayList<>();
        for (Class<?> k = c; k != null && k != Object.class; k = k.getSuperclass())
            for (Field f : k.getDeclaredFields()) out.add(f);
        return out;
    }

    /** Runs {@code r} for each element, ignoring failures of single items. */
    public static <T> void each(List<T> list, Consumer<T> r) {
        for (T t : list) try { r.accept(t); } catch (RuntimeException ignored) { }
    }

    public static boolean blurOff() { return KxPrefs.get().reduceBlur; }
}
