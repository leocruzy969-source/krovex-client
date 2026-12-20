package com.krovex.client.gui.kx.screens;

import com.krovex.client.gui.kx.Kx;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.ParentElement;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.client.gui.widget.CyclingButtonWidget;
import net.minecraft.client.gui.widget.EntryListWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.screen.ScreenTexts;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;
import net.minecraft.world.rule.GameRule;
import net.minecraft.world.rule.GameRules;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Game Rules (vanilla's EditGameRulesScreen), from Create New World and from the pause menu's World options.
 * Every row is one entry of vanilla's own list: a switch presses its button, a number is typed into its text field, so
 * the checks, the red "not allowed" state and Done / Cancel stay vanilla's. Rules added by mods show up too.
 */
public final class KxGameRules {
    private KxGameRules() {}

    /** One line of the list; the defaults below are a heading's. */
    interface Row {
        String name();
        default boolean heading() { return false; }
        default String about() { return ""; }                 // "Default: ON", then the description
        default String tip() { return ""; }                   // the whole description + the rule's real name
        default Boolean on() { return null; }                 // a switch, or null
        default KxWorldForms.Box box() { return null; }       // a text box, or null
        default String value() { return ""; }                 // neither (a mod's rule): the value on its button
        default boolean bad() { return false; }
        default void press() { }
        default boolean changed() { return false; }
        default void reset() { }
    }

    private static final class State {
        TextFieldWidget search;
        Object first;             // the entry the rows were made from: a rebuilt list makes new rows
        int count = -1;
        List<Row> rows = List.of();
        String query = "";
    }

    private static final Map<Screen, State> STATES = new WeakHashMap<>();

    public static void draw(Screen s, float age) {
        EntryListWidget<?> list = KxHost.field(s, EntryListWidget.class);
        if (list == null) throw new IllegalStateException("not the vanilla screen Krovex knows");   // KxPaintOver then shows vanilla's
        State st = STATES.get(s);
        if (st == null) {
            STATES.put(s, st = new State());
            st.search = new TextFieldWidget(MinecraftClient.getInstance().textRenderer, 200, 20, Text.literal("Search rules"));
            st.search.setMaxLength(60);
            Kx.scrollTo("gr-list", 0);
        }
        List<?> entries = list.children();
        Object first = entries.isEmpty() ? null : entries.get(0);
        if (st.first != first || st.count != entries.size()) {
            st.first = first;
            st.count = entries.size();
            st.rows = rows(s, entries);
        }
        String q = st.search.getText().trim().toLowerCase(Locale.ROOT);
        if (!q.equals(st.query)) { st.query = q; Kx.scrollTo("gr-list", 0); }
        int press = paint(st.rows, KxWorldForms.box(s, st.search), q, KxHost.active(s, "gui.done"), age);
        if (press == 1) KxHost.press(s, "gui.done");
        if (press == 2) KxHost.press(s, "gui.cancel");
    }

    /** Draws the menu. Returns 1 = Done, 2 = Cancel. */
    static int paint(List<Row> all, KxWorldForms.Box search, String q, boolean canFinish, float age) {
        float sw = Math.clamp(Kx.W * .25f, 150f, 280f);
        KxWorldForms.Frame f = KxWorldForms.open("Game Rules", "Choose how this world works", 960, 732, sw + 16, age);
        float x = f.x(), w = f.w(), y = f.y(), h = f.bottom() - y, rowH = 58, total = 0;
        KxWorldForms.input(search, "gr-search", "Search rules", x + w - sw, y - 66, sw, 44, 22, false);

        List<Row> rows = shown(all, q);
        for (Row r : rows) total += r.heading() ? 40 : rowH + 8;
        if (rows.isEmpty()) Kx.textC("No rules match \u201c" + Kx.fit(q, 240, 14, 500) + "\u201d", x + w / 2, y + 40, 14, 500, KxWorldForms.SUB, Kx.Font.BODY);
        float ry = y - Kx.beginScroll("gr-list", x, y, w, h, total);
        for (Row r : rows) {
            float step = r.heading() ? 40 : rowH + 8;
            if (ry + step > y && ry < y + h) {
                if (r.heading()) Kx.head(r.name(), x + 2, ry + 14, 14, 500, 0xFFFFFFFF);
                else rule(r, x, ry, w - 12, rowH);                              // 12 = room for the scroll bar
            }
            ry += step;
        }
        Kx.endScroll();

        boolean changed = false, bad = false;
        for (Row r : all) { changed |= r.changed(); bad |= r.bad(); }
        float bw = (w - 20) / 3, by = f.by();
        int press = 0;
        if (KxHost.btn("gr-done", "Done", x, by, bw, 52, true, canFinish)) press = 1;
        if (bad && Kx.over(x, by, bw, 52)) Kx.tip("A number marked red is not allowed. Change it first.", x, by, false);
        if (KxHost.btn("gr-cancel", "Cancel", x + bw + 10, by, bw, 52, false, true)) press = 2;
        if (KxHost.btn("gr-reset", "Reset all", x + 2 * (bw + 10), by, bw, 52, false, changed)) for (Row r : all) if (r.changed()) r.reset();
        Kx.endEnter();
        return press;
    }

    private static void rule(Row r, float x, float y, float w, float h) {
        String id = "gr-" + r.name() + r.tip();
        Boolean on = r.on();
        KxWorldForms.Box box = r.box();
        KxWorldForms.row(id, x, y, w, h, false, box == null);
        float right = x + w - 14;
        boolean flip = false;
        if (on != null) {
            flip = Kx.toggle(id + "#t", right - 56, y + (h - 44) / 2, on) != on;
            right -= 56 + 12;
        } else if (box != null) {
            float bw = Math.clamp(w * .22f, 90f, 150f);
            KxWorldForms.input(box, id + "#b", "Number", right - bw, y + 9, bw, h - 18, 12, r.bad());
            right -= bw + 12;
        } else {
            String v = Kx.fit(r.value(), 160, 12, 700);
            right -= Kx.chipW(v, 12);
            Kx.chip(v, right, y + (h - 22) / 2, 0x4DA78BFA, 12);
            right -= 12;
        }
        if (r.changed()) {
            right -= 62;
            if (KxHost.btn(id + "#r", "Reset", right, y + 13, 62, h - 26, false, true)) r.reset();
            right -= 12;
        }
        if (box == null && Kx.area(id, x, y, w, h)) flip = true;     // last: the parts above take their own clicks first
        if (flip) r.press();
        float tx = x + 16, room = right - tx;
        KxWorldForms.line(r.name(), tx, y + 12, room, 14, 700, 0xFFFFFFFF);
        Kx.textBox(Kx.fit(r.about(), room, 12, 500), tx, y + 34, 12, 500, KxWorldForms.SUB);
        if (Kx.hover(id + "#tip", tx, y, room, h)) Kx.tip(r.tip(), tx, y, false);
    }

    /** Rules matching the search (name, description or real name), each under its heading; empty headings go. */
    private static List<Row> shown(List<Row> all, String q) {
        if (q.isEmpty()) return all;
        List<Row> out = new ArrayList<>();
        Row head = null;
        boolean whole = false;
        for (Row r : all) {
            if (r.heading()) { head = r; whole = has(r.name(), q); continue; }
            if (!whole && !has(r.name(), q) && !has(r.tip(), q)) continue;
            if (head != null) { out.add(head); head = null; }
            out.add(r);
        }
        return out;
    }

    private static boolean has(String s, String q) { return s.toLowerCase(Locale.ROOT).contains(q); }

    // ------------------------------------------------------------------ vanilla's list

    private static List<Row> rows(Screen s, List<?> entries) {
        Map<String, GameRule<?>> byName = new HashMap<>();
        GameRules rules = KxHost.field(s, GameRules.class);
        if (rules != null) rules.streamRules().forEach(r -> byName.put(r.toShortString(), r));
        Set<?> invalid = KxHost.field(s, Set.class);                       // vanilla's list of entries with a wrong number
        List<Row> out = new ArrayList<>();
        for (Object e : entries) {
            ClickableWidget w = null;
            if (e instanceof ParentElement p) for (Object c : p.children()) if (w == null && c instanceof ClickableWidget cw) w = cw;
            if (w == null) {
                Text head = KxHost.field(e, Text.class);
                if (head != null) out.add(new Heading(head.getString()));
                continue;
            }
            // two lists of text lines: the name, then (from the base class) real name / description / default
            List<List<String>> texts = new ArrayList<>();
            for (List<?> l : KxHost.fieldsOf(e, List.class)) if (!l.isEmpty() && l.get(0) instanceof OrderedText) texts.add(lines(l));
            List<String> about = texts.size() > 1 ? texts.get(texts.size() - 1) : List.of();
            String name = texts.isEmpty() ? w.getMessage().getString() : String.join(" ", texts.get(0));
            String real = about.isEmpty() ? name : about.get(0);
            String text = about.size() > 2 ? String.join(" ", about.subList(1, about.size() - 1)) : "";
            GameRule<?> rule = byName.get(real);
            String def = rule == null ? null : defaultOf(rule);
            String line = def != null ? "Default: " + pretty(def) : about.size() > 1 ? about.get(about.size() - 1) : "";
            out.add(new Rule(s, w, e, invalid, name, line + (text.isEmpty() ? "" : "  \u00b7  " + text), (text.isEmpty() ? "" : text + "  ") + "(" + real + ")", def));
        }
        return out;
    }

    private static <T> String defaultOf(GameRule<T> r) { return r.getValueName(r.getDefaultValue()); }

    private static String pretty(String v) {
        return v.equals("true") ? ScreenTexts.ON.getString() : v.equals("false") ? ScreenTexts.OFF.getString() : v;
    }

    private static List<String> lines(List<?> texts) {
        List<String> out = new ArrayList<>();
        for (Object t : texts) {
            StringBuilder b = new StringBuilder();
            ((OrderedText) t).accept((i, style, cp) -> { b.appendCodePoint(cp); return true; });
            out.add(b.toString().trim());
        }
        return out;
    }

    private record Heading(String name) implements Row {
        @Override public boolean heading() { return true; }
    }

    private record Rule(Screen s, ClickableWidget w, Object entry, Set<?> invalid, String name, String about, String tip, String def) implements Row {
        @Override public Boolean on() { return w instanceof CyclingButtonWidget<?> b && b.getValue() instanceof Boolean v ? v : null; }
        @Override public KxWorldForms.Box box() { return w instanceof TextFieldWidget tf ? KxWorldForms.box(s, tf) : null; }
        @Override public String value() { return KxHost.valueOf(w); }
        @Override public boolean bad() { return invalid != null && invalid.contains(entry); }
        @Override public void press() { KxHost.press(w); }
        @Override public boolean changed() {
            if (def == null) return false;
            return w instanceof TextFieldWidget tf ? !def.equals(tf.getText()) : on() != null && !def.equals(on().toString());
        }
        @Override public void reset() {
            if (w instanceof TextFieldWidget tf) tf.setText(def);
            else KxHost.press(w);                                          // a switch off its default is one press away from it
        }
    }
}
