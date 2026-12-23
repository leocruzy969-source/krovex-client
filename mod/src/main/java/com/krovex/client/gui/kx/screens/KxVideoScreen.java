package com.krovex.client.gui.kx.screens;

import com.krovex.client.gui.kx.Kx;
import com.krovex.client.gui.kx.KxPaint;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.Element;
import net.minecraft.client.gui.ParentElement;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.option.VideoOptionsScreen;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.client.gui.widget.CyclingButtonWidget;
import net.minecraft.client.gui.widget.PressableWidget;
import net.minecraft.client.gui.widget.SliderWidget;
import net.minecraft.client.input.CharInput;
import net.minecraft.client.input.KeyInput;
import net.minecraft.client.input.MouseInput;
import net.minecraft.client.option.SimpleOption;
import net.minecraft.text.Text;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Krovex Video Settings (design/new-gui/Video.dc.html), Sodium-style: groups of tabs on the left (MINECRAFT, then one
 * group per mod that adds video options), the options in the middle, help for the hovered option on the right, Undo /
 * Apply / Done at the bottom. Two sources, never bundled code:
 * - Sodium installed: its own config model (ConfigManager.CONFIG, read by reflection), which already holds Minecraft's,
 *   Sodium's and other mods' pages; values are staged like in Sodium's screen (Apply writes them, Undo drops them).
 *   Pages of mods with a fully custom screen become a tab with a button that opens that screen.
 * - No Sodium: vanilla's own video option widgets (built by a hidden VideoOptionsScreen), split into General and
 *   Quality like the design; changes apply at once like vanilla, Undo puts back the values from when the screen opened
 *   (or the last Apply), Apply saves options.txt.
 */
public final class KxVideoScreen extends Screen implements KxSwap.Custom {
    private final Screen parent;
    private final long openedAt = System.nanoTime();
    private Backend backend;
    private String tab, hover, query = "";

    public KxVideoScreen(Screen parent) {
        super(Text.translatable("options.videoTitle"));
        this.parent = parent;
    }

    @Override public Screen vanilla() {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (SodiumBackend.available()) {
            try {
                Class<?> c = Class.forName("net.caffeinemc.mods.sodium.client.gui.VideoSettingsScreen");
                return (Screen) c.getMethod("createScreen", Screen.class).invoke(null, parent);
            } catch (ReflectiveOperationException | RuntimeException ignored) { }
        }
        return new VideoOptionsScreen(parent, mc, mc.options);
    }

    @Override
    protected void init() {
        if (backend == null) backend = SodiumBackend.available() ? SodiumBackend.make() : null;
        if (backend == null) backend = new VanillaBackend(this);
        else if (backend instanceof VanillaBackend v) v.rebuild(this);
        if (tab == null) {
            for (Group g : backend.groups()) for (Tab t : g.tabs) if (tab == null) tab = g.name + "/" + t.name;
        }
    }

    // ------------------------------------------------------------------ model

    public interface Opt {
        String id();
        String name();
        String tooltip();
        String impact();                 // "Low" / "Medium" / "High" / "Varies" or null when unknown
        String def();                    // default value text or null
        int kind();                      // 0 slider, 1 cycle, 2 toggle, 3 button
        boolean enabled();
        boolean changed();
        String text();
        float min(); float max(); float step(); float value();
        void set(float v);
        void next(boolean back);
        void press(Screen current);
    }

    public static final class Tab {
        final String name; final List<Opt> opts; final Consumer<Screen> external;
        Tab(String name, List<Opt> opts, Consumer<Screen> external) { this.name = name; this.opts = opts; this.external = external; }
    }

    public static final class Group {
        final String name; final List<Tab> tabs = new ArrayList<>();
        Group(String name) { this.name = name; }
    }

    public interface Backend {
        List<Group> groups();
        boolean dirty();
        void apply();
        void undo();
    }

    // ------------------------------------------------------------------ drawing

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        if (client.world != null && !com.krovex.client.gui.kx.KxPrefs.get().reduceBlur) context.applyBlur();
        KxHost.render(this, context, mouseX, mouseY, 900f, this::ui);
    }

    @Override public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta) { }

    private void ui() {
        float t = (System.nanoTime() - openedAt) / 1e9f;
        if (client.world != null) {
            Kx.rect(0, 0, Kx.W, Kx.H, 0, 0xCC12072B);
            Kx.blob(Kx.W / 2, Kx.H / 2 - 40, 420, 90, 0x59E879F9);
        } else KxHost.background(.45f);
        // many mods with video pages (Sodium, Iris, ...): use most of the screen so the lists have room
        int tabCount = 0;
        for (Group g : backend.groups()) tabCount += g.tabs.size();
        // the wide layout also when the normal 1120 x 744 panel does not fit (big Menu size or a narrow window): it
        // takes the screen's size, so the Done row is never cut off
        boolean wide = backend.groups().size() > 1 || tabCount > 6 || Kx.W - 48 < 1120 || Kx.H - 100 < 744;
        float pw = wide ? Math.clamp(Kx.W - 48, 480f, 1480f) : 1120, ph = wide ? Math.max(320, Kx.H - 100) : 744;   // bottom stays clear of the Custom menu corner switch (H - 70)
        float px = (Kx.W - pw) / 2, py = wide ? 20 : Math.max(20, (Kx.H - ph) / 2 - 22), pad = 24;   // normal: centred at every Menu size (56 at 100%)
        Kx.enter(t, .5f, 12, .97f, px + pw / 2, py + ph / 2);
        KxHost.panel(px, py, pw, ph);
        float x = px + pad, y = py + pad, w = pw - 2 * pad;
        boolean dirty = backend.dirty();
        KxHost.title("Video Settings", dirty ? "You have unapplied changes" : "All changes applied", x, y);
        float sw = Math.clamp(w - 290, 120f, 320f);                  // a narrow panel: the search box gives way to the title
        query = Kx.field("video-search", query, "Search settings", x + w - sw, y + 4, sw, 44, 22, null, 64);
        y += 54 + 14;
        float bodyH = ph - 2 * pad - 54 - 14 - 48 - 14;

        // ---- left: tab groups (scrolls when there are more than fit)
        boolean tight = wide && w < 1100;            // wide layout on a small screen (big Menu size): narrower side columns
        float lw = wide && !tight ? 250 : 200;
        Kx.glass(x, y, lw, bodyH, 24);
        float tabH = wide ? 38 : 44, tabStep = tabH + (wide ? 4 : 6), headH = wide ? 26 : 30;
        float navH = 12;
        for (Group g : backend.groups()) navH += headH + g.tabs.size() * tabStep + 6;
        float vy = y + 4, vh = bodyH - 8;
        float navOff = Kx.beginScroll("video-tabs", x, vy, lw, vh, navH);
        float ty = y + 12 - navOff;
        Tab current = null;
        boolean searching = !query.isBlank();
        for (Group g : backend.groups()) {
            if (ty + headH > vy && ty < vy + vh) Kx.text(Kx.fit(g.name.toUpperCase(Locale.ROOT), lw - 52, 11, 700), x + 26, ty + 10, 11, 700, 0xFFC9BCF2);
            ty += headH;
            for (Tab tb : g.tabs) {
                String key = g.name + "/" + tb.name;
                boolean on = !searching && key.equals(tab);
                if (on) current = tb;
                if (ty + tabH < vy || ty > vy + vh) { ty += tabStep; continue; }
                String id = "video-tab-" + key;
                boolean over = Kx.hover(id, x + 12, ty, lw - 24, tabH);
                float hv = Kx.fade(id + "#h", over, .15f);
                if (on) Kx.rect(x + 12, ty, lw - 24, tabH, 14, Kx.on());
                else if (hv > 0) Kx.rect(x + 12, ty, lw - 24, tabH, 14, (Math.round(hv * 0x1E) << 24) | 0xFFFFFF);
                String count = tb.external != null ? "↗" : String.valueOf(tb.opts.size());
                float cw = Kx.chipW(count, 11);
                Kx.textBox(Kx.fit(tb.name, lw - 58 - cw, 14, 700), x + 26, ty + (tabH - 14) / 2, 14, 700, 0xFFFFFFFF);
                Kx.chip(count, x + lw - 26 - cw, ty + (tabH - (Kx.sz(11) + 10)) / 2);
                if (over && Kx.area(id, x + 12, ty, lw - 24, tabH)) {
                    if (tb.external != null) { Screen self = this; KxHost.later(() -> tb.external.accept(self)); }
                    else { tab = key; query = ""; hover = tb.opts.isEmpty() ? null : tb.opts.get(0).id(); Kx.scrollTo("video-list", 0); }
                }
                ty += tabStep;
            }
            ty += 6;
        }
        Kx.endScroll();
        if (current == null && !searching) {
            for (Group g : backend.groups()) for (Tab tb : g.tabs) if (current == null && tb.external == null) current = tb;
        }

        // ---- middle: option rows
        float hw = tight ? 220 : 270, mx = x + lw + 14, mw = w - lw - hw - 28;
        boolean help = mw >= 380;                    // narrower: the rows get the help column's room, the help is a tooltip
        if (!help) mw = w - lw - 14;
        List<Opt> rows = new ArrayList<>();
        if (searching) {
            String q = query.trim().toLowerCase(Locale.ROOT);
            for (Group g : backend.groups()) for (Tab tb : g.tabs) for (Opt o : tb.opts)
                if (o.name().toLowerCase(Locale.ROOT).contains(q)) rows.add(o);
        } else if (current != null) rows.addAll(current.opts);
        Kx.head(searching ? "Search results" : current != null ? current.name : "", mx, y, 14, 500, 0xFFFFFFFF);
        float ly = y + 26, lh = bodyH - 26;
        if (rows.isEmpty()) Kx.text(searching ? "No settings match that search." : "", mx, ly + 4, 13, 500, 0xFFD6CCF7);
        float off = Kx.beginScroll("video-list", mx, ly, mw, lh, rows.size() * 47f);
        Opt hovered = null;
        for (int i = 0; i < rows.size(); i++) {
            Opt o = rows.get(i);
            float ry = ly + i * 47 - off;
            if (ry + 42 < ly || ry > ly + lh) continue;
            if (row(o, mx, ry, (rows.size() * 47f > lh ? mw - 6 : mw), i, t)) {
                hover = o.id();
                if (!help) Kx.tip(o.tooltip(), mx + 14, ry, false);
            }
            if (o.id().equals(hover)) hovered = o;
        }
        Kx.endScroll();
        if (hovered == null && !rows.isEmpty()) hovered = rows.get(0);

        // ---- right: help
        float hx = x + w - hw;
        if (help) {
            Kx.glass(hx, y, hw, bodyH, 24);
            Kx.gloss(hx, y, hw, bodyH, 24);
        }
        if (help && hovered != null) {
            List<String> title = Kx.wrap(hovered.name(), hw - 36, 17, 500);
            float hy = y + 18;
            for (String l : title) { Kx.head(l, hx + 18, hy, 17, 500, 0xFFFFFFFF); hy += 24; }
            hy += 12;
            String desc = hovered.tooltip() == null || hovered.tooltip().isBlank() ? "No description from the game for this option." : hovered.tooltip();
            desc = desc.replace('\n', ' ');
            float by = y + bodyH - 18 - 26;
            // long help in a short panel: smaller text, then cut, so it never runs into Default / Performance impact
            int chips = (hovered.def() != null ? 1 : 0) + (hovered.impact() != null ? 1 : 0);
            float room = (chips == 0 ? by + 26 : by - 38 * (chips - 1) - 10) - hy, ds = 14;
            List<String> dl = Kx.wrap(desc, hw - 36, ds, 500);
            if (dl.size() * ds * 1.55f > room) { ds = 12; dl = Kx.wrap(desc, hw - 36, ds, 500); }
            int fits = Math.max(1, (int) (room / (ds * 1.55f)));
            for (int i = 0; i < Math.min(fits, dl.size()); i++) {
                String l = i == fits - 1 && dl.size() > fits ? Kx.fit(dl.get(i) + " " + dl.get(i + 1), hw - 36, ds, 500) : dl.get(i);
                Kx.text(l, hx + 18, hy + i * ds * 1.55f, ds, 500, 0xFFF3EEFF);
            }
            if (hovered.def() != null) {
                Kx.textBox("Default", hx + 18, by + (Kx.sz(12) + 10 - 13) / 2, 13, 500, 0xFFD6CCF7);
                Kx.chip(hovered.def(), hx + hw - 18 - Kx.chipW(hovered.def(), 12), by, Kx.CHIP, 12);
                by -= 38;
            }
            if (hovered.impact() != null) {
                String il = "Performance impact";         // the narrow column has no room for it beside "Medium"
                if (Kx.textW(il, 13, 500) + Kx.chipW(hovered.impact(), 12) + 8 > hw - 36) il = "Impact";
                Kx.textBox(il, hx + 18, by + (Kx.sz(12) + 10 - 13) / 2, 13, 500, 0xFFD6CCF7);
                int bg = switch (hovered.impact()) { case "Low" -> 0xFF166534; case "Medium" -> 0xFF92400E; case "High" -> 0xFF991B1B; default -> 0xFF3730A3; };
                Kx.chip(hovered.impact(), hx + hw - 18 - Kx.chipW(hovered.impact(), 12), by, bg, 12);
            }
        }

        // ---- footer
        float fy = py + ph - pad - 48;
        if (KxHost.btn("video-undo", "Undo", x, fy, 130, 48, false, dirty)) backend.undo();
        if (KxHost.btn("video-apply", "Apply", x + 140, fy, 130, 48, dirty, dirty)) { backend.apply(); Kx.toast("Video settings applied"); }
        if (KxHost.btn("video-done", "Done", x + w - 150, fy, 150, 48, true, true)) KxHost.later(this::close);
        Kx.endEnter();
    }

    /** One option row (42 high). Returns true when hovered. */
    private boolean row(Opt o, float x, float y, float w, int i, float t) {
        String id = "video-row-" + o.id();
        boolean over = Kx.hover(id, x, y, w, 42), sel = o.id().equals(hover);
        Kx.pushAlpha(Math.clamp((t - Math.min(i * .03f, .4f)) / .5f, 0f, 1f) * (o.enabled() ? 1f : .5f));
        Kx.glass(x, y, w, 42, 13);
        Kx.outline(x, y, w, 42, 13, 1, sel ? 0xFFFFFFFF : 0x33FFFFFF);
        float right = x + w - 8;
        boolean on = o.enabled();
        int kind = o.kind();
        // where the control starts: a narrow row gets a shorter slider, then a cut name, never text under the control
        float cw = kind == 0 ? Math.max(78, Kx.chipW(o.text(), 11)) : 0, slW = Math.clamp(w - 8 - cw - 10 - 282, 90f, 190f);
        float ctl = kind == 0 ? right - cw - 10 - slW : kind == 1 ? right - Math.max(130, Kx.textW(o.text(), 13, 700) + 28)
                : kind == 2 ? right - 56 - 12 - Kx.textW("Off", 13, 500) : right - 130;
        float nameW = Math.clamp(ctl - x - 14 - 8 - (o.changed() ? Kx.textW("Changed", 11, 700) + 10 : 0), 20f, 210f);
        Kx.textBox(Kx.fit(o.name(), nameW, 14, 700), x + 14, y + 14, 14, 700, 0xFFFFFFFF);
        if (o.changed()) Kx.textBox("Changed", x + 14 + nameW + 10, y + 15.5f, 11, 700, 0xFFF0ABFC);
        switch (kind) {
            case 0 -> {
                Kx.chip(o.text(), right - Kx.chipW(o.text(), 11), y + (42 - (Kx.sz(11) + 10)) / 2);   // right edge in line with the buttons and switches
                float nv = Kx.slider(id + "-s", ctl, y + 5, slW, 32, o.min(), o.max(), o.step(), o.value());
                if (on && nv != o.value()) o.set(nv);
            }
            case 1 -> {
                float bw = Math.max(130, Kx.textW(o.text(), 13, 700) + 28);
                if (KxHost.btn(id + "-c", o.text(), right - bw, y + 4, bw, 34, false, on)) o.next(false);
                if (on && Kx.rightClickOn(id + "-c", right - bw, y + 4, bw, 34)) o.next(true);
            }
            case 2 -> {
                boolean cur = o.value() > .5f;
                Kx.textBox(cur ? "On" : "Off", right - 56 - 12 - Kx.textW(cur ? "On" : "Off", 13, 500), y + 14.5f, 13, 500, 0xFFD6CCF7);
                boolean nv = Kx.toggle(id + "-t", right - 56, y - 1, cur);
                if (on && nv != cur) o.set(nv ? 1 : 0);
            }
            default -> {
                if (KxHost.btn(id + "-b", o.text(), right - 130, y + 4, 130, 34, false, on)) { Screen self = this; KxHost.later(() -> o.press(self)); }
            }
        }
        Kx.popAlpha();
        return over;
    }

    @Override public void close() { KxHost.later(() -> client.setScreen(parent)); }

    @Override
    public void removed() {
        // Done keeps what the player set (Apply first when something is still pending)
        if (backend != null && backend.dirty()) backend.apply();
    }

    @Override public boolean mouseClicked(Click click, boolean doubled) { return KxHost.click(click); }
    @Override public boolean mouseReleased(Click click) { return KxHost.release(click); }
    @Override public boolean mouseScrolled(double x, double y, double h, double v) { return KxHost.scroll(v); }
    @Override public boolean mouseDragged(Click click, double dx, double dy) { return true; }
    @Override public boolean charTyped(CharInput input) { return KxHost.chars(input); }
    @Override public boolean keyPressed(KeyInput input) { return KxHost.key(input, this::close); }
    @Override public boolean shouldPause() { return parent == null || parent.shouldPause(); }

    // ================================================================== vanilla backend

    /** Help texts, impact and default from the design for vanilla options (keyed by translation key). */
    private static final Map<String, String[]> VANILLA_INFO = new HashMap<>();
    static {
        String[][] info = {
                {"options.renderDistance", "High", "12 chunks", "How far away terrain is drawn. Shorter distances mean less terrain to render and better frame rates."},
                {"options.simulationDistance", "High", "12 chunks", "How far away entities and blocks keep updating. Lower values reduce server and CPU load."},
                {"options.gamma", "Low", null, "Overall brightness of the world. Does not change light levels for gameplay."},
                {"options.guiScale", "Low", "Auto", "Size of menus and the HUD. Auto picks the largest scale that fits."},
                {"options.fullscreen", "Low", "Off", "Runs the game in fullscreen instead of a window."},
                {"options.vsync", "Varies", "On", "Syncs frames to your monitor to stop tearing. Can add input delay."},
                {"options.framerateLimit", "Low", null, "Caps the frame rate."},
                {"options.viewBobbing", "Low", "On", "Sways the camera while you walk."},
                {"options.attackIndicator", "Low", "Crosshair", "Where the attack cooldown meter is shown."},
                {"options.autosaveIndicator", "Low", "On", "Shows an icon while the game is saving."},
                {"options.graphics", "High", null, "Default quality level that other options can follow. Fabulous is the most demanding."},
                {"options.renderClouds", "Low", null, "How clouds are drawn. A custom Krovex sky replaces vanilla clouds."},
                {"options.particles", "Medium", "All", "How many particles are shown."},
                {"options.ao", "Medium", "On", "Blends light and shadow across blocks."},
                {"options.biomeBlendRadius", "Low", null, "How far biome colours blend into each other."},
                {"options.entityDistanceScaling", "Medium", "100%", "How far away entities are drawn."},
                {"options.entityShadows", "Low", "On", "Draws simple shadows under mobs and players."},
                {"options.mipmapLevels", "Medium", null, "Smooths far-away textures. Higher uses more video memory."}};
        for (String[] i : info) VANILLA_INFO.put(i[0], new String[] {i[1], i[2], i[3]});
    }

    private static final Set<String> GENERAL = Set.of("options.renderDistance", "options.simulationDistance", "options.gamma",
            "options.guiScale", "options.fullscreen", "options.vsync", "options.framerateLimit", "options.viewBobbing",
            "options.attackIndicator", "options.autosaveIndicator", "options.fullscreen.resolution");

    static final class VanillaBackend implements Backend {
        private VideoOptionsScreen hidden;
        private final List<Group> groups = new ArrayList<>();
        private final Map<SimpleOption<?>, Object> snapshot = new HashMap<>();

        VanillaBackend(Screen owner) {
            rebuild(owner);
            takeSnapshot();
        }

        void rebuild(Screen owner) {
            MinecraftClient mc = MinecraftClient.getInstance();
            hidden = new VideoOptionsScreen(owner, mc, mc.options);
            hidden.init(mc.getWindow().getScaledWidth(), mc.getWindow().getScaledHeight());
            groups.clear();
            Group g = new Group("Minecraft");
            List<Opt> general = new ArrayList<>(), quality = new ArrayList<>();
            int n = 0;
            for (ClickableWidget w : deep(hidden)) {
                if (w instanceof net.minecraft.client.gui.widget.TextFieldWidget) continue;
                List<String> keys = KxHost.keys(w.getMessage());
                if (keys.contains("gui.done")) continue;
                if (!(w instanceof SliderWidget) && !(w instanceof PressableWidget)) continue;
                Opt o = new WidgetOpt(w, "v" + (n++), keys);
                (keys.stream().anyMatch(GENERAL::contains) ? general : quality).add(o);
            }
            g.tabs.add(new Tab("General", general, null));
            g.tabs.add(new Tab("Quality", quality, null));
            groups.add(g);
        }

        private void takeSnapshot() {
            snapshot.clear();
            for (SimpleOption<?> o : allOptions()) snapshot.put(o, o.getValue());
        }

        private static List<SimpleOption<?>> allOptions() {
            List<SimpleOption<?>> out = new ArrayList<>();
            for (Field f : net.minecraft.client.option.GameOptions.class.getDeclaredFields()) {
                if (f.getType() != SimpleOption.class || java.lang.reflect.Modifier.isStatic(f.getModifiers())) continue;
                try { f.setAccessible(true); out.add((SimpleOption<?>) f.get(MinecraftClient.getInstance().options)); }
                catch (ReflectiveOperationException | RuntimeException ignored) { }
            }
            return out;
        }

        @Override public List<Group> groups() { return groups; }

        @Override
        public boolean dirty() {
            for (var e : snapshot.entrySet()) if (!java.util.Objects.equals(e.getKey().getValue(), e.getValue())) return true;
            return false;
        }

        @Override
        public void apply() {
            MinecraftClient.getInstance().options.write();
            takeSnapshot();
        }

        @Override
        @SuppressWarnings("unchecked")
        public void undo() {
            for (var e : snapshot.entrySet()) {
                if (java.util.Objects.equals(e.getKey().getValue(), e.getValue())) continue;
                try { ((SimpleOption<Object>) e.getKey()).setValue(e.getValue()); } catch (RuntimeException ignored) { }
            }
            MinecraftClient mc = MinecraftClient.getInstance();
            rebuild(mc.currentScreen);
        }
    }

    /** Every clickable widget inside a screen, including those inside lists. */
    static List<ClickableWidget> deep(ParentElement p) {
        List<ClickableWidget> out = new ArrayList<>();
        for (Element e : p.children()) {
            if (e instanceof ParentElement pe && !(e instanceof PressableWidget)) out.addAll(deep(pe));
            else if (e instanceof ClickableWidget w) out.add(w);
        }
        return out;
    }

    /** A vanilla option widget (cycling button or slider) shown as a design row. */
    static final class WidgetOpt implements Opt {
        private final ClickableWidget w;
        private final String id, key;

        WidgetOpt(ClickableWidget w, String id, List<String> keys) {
            this.w = w;
            this.id = id;
            String k = null;
            for (String s : keys) if (!s.equals("options.generic_value") && !s.startsWith("options.percent") && !s.startsWith("options.pixel")) { k = s; break; }
            this.key = k == null ? "" : k;
        }

        @Override public String id() { return id; }
        @Override public String name() {
            String s = w.getMessage().getString();
            int i = s.indexOf(": ");
            return i > 0 ? s.substring(0, i) : s;
        }
        @Override public String tooltip() { String[] i = VANILLA_INFO.get(key); return i != null ? i[2] : tooltipText(w); }
        @Override public String impact() { String[] i = VANILLA_INFO.get(key); return i != null ? i[0] : null; }
        @Override public String def() { String[] i = VANILLA_INFO.get(key); return i != null ? i[1] : null; }
        @Override public int kind() {
            if (w instanceof SliderWidget) return 0;
            if (w instanceof CyclingButtonWidget<?> c) {
                if (key.equals("options.narrator")) return 1;      // Off / All / Chat / System: a value button, not a switch
                String v = KxHost.valueOf(w);
                return v.equals(net.minecraft.screen.ScreenTexts.ON.getString()) || v.equals(net.minecraft.screen.ScreenTexts.OFF.getString()) ? 2 : 1;
            }
            return 3;
        }
        @Override public boolean enabled() { return w.active; }
        @Override public boolean changed() { return false; }
        @Override public String text() { return kind() == 3 ? w.getMessage().getString() : KxHost.valueOf(w); }
        @Override public float min() { return 0; }
        @Override public float max() { return 1; }
        @Override public float step() { return 0; }
        @Override public float value() {
            if (w instanceof SliderWidget) {
                for (Class<?> c = w.getClass(); c != null; c = c.getSuperclass()) {
                    if (c != SliderWidget.class) continue;
                    for (Field f : c.getDeclaredFields()) if (f.getType() == double.class && !java.lang.reflect.Modifier.isStatic(f.getModifiers())) {
                        try { f.setAccessible(true); return (float) f.getDouble(w); } catch (ReflectiveOperationException e) { return 0; }
                    }
                }
                return 0;
            }
            return KxHost.valueOf(w).equals(net.minecraft.screen.ScreenTexts.ON.getString()) ? 1 : 0;
        }
        @Override public void set(float v) {
            if (w instanceof SliderWidget s) {
                // the same as clicking that spot on vanilla's slider: it sets, applies and relabels the option
                double gx = s.getX() + 4 + v * (s.getWidth() - 8), gy = s.getY() + s.getHeight() / 2.0;
                // only the press: vanilla plays its click sound on RELEASE, and this runs every frame while dragging
                // (that was a click per frame). Kx.slider plays one soft click when the mouse is really let go.
                s.mouseClicked(new Click(gx, gy, new MouseInput(0, 0)), false);
            } else KxHost.press(w);
        }
        @Override public void next(boolean back) { KxHost.press(w, back); }
        @Override public void press(Screen current) { if (w instanceof PressableWidget p) p.onPress(new KeyInput(257, 0, 0)); }
    }

    static String tooltipText(ClickableWidget w) {
        try {
            for (Class<?> c = w.getClass(); c != null; c = c.getSuperclass())
                for (Field f : c.getDeclaredFields()) {
                    if (f.getType() != net.minecraft.client.gui.tooltip.TooltipState.class && f.getType() != net.minecraft.client.gui.tooltip.Tooltip.class) continue;
                    f.setAccessible(true);
                    Object st = f.get(w);
                    if (st == null) continue;
                    net.minecraft.client.gui.tooltip.Tooltip tip = st instanceof net.minecraft.client.gui.tooltip.Tooltip tt ? tt : KxHost.field(st, net.minecraft.client.gui.tooltip.Tooltip.class);
                    if (tip == null) continue;
                    Text content = KxHost.field(tip, Text.class);
                    if (content != null) return content.getString();
                }
        } catch (ReflectiveOperationException | RuntimeException ignored) { }
        return null;
    }

    // ================================================================== Sodium backend (reflection; Sodium is never bundled)

    static final class SodiumBackend implements Backend {
        private final Object config;
        private final List<Group> groups = new ArrayList<>();

        static boolean available() { return net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("sodium"); }

        static SodiumBackend make() {
            try {
                Class<?> cm = Class.forName("net.caffeinemc.mods.sodium.client.config.ConfigManager");
                Object cfg = cm.getField("CONFIG").get(null);
                if (cfg == null) return null;
                SodiumBackend b = new SodiumBackend(cfg);
                return b.groups.isEmpty() ? null : b;
            } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
                org.slf4j.LoggerFactory.getLogger("krovex-client").warn("Video Settings: Sodium options could not be read ({}), using vanilla's", e.toString());
                return null;
            }
        }

        private SodiumBackend(Object config) throws ReflectiveOperationException {
            this.config = config;
            int n = 0;
            for (Object mod : (List<?>) call(config, "getModOptions")) {
                Group g = new Group((String) call(mod, "name"));
                // Sodium keeps Minecraft's own pages (General, Quality) first: they form the MINECRAFT group like the design
                boolean sodium = "sodium".equals(call(mod, "configId"));
                Group minecraft = sodium ? new Group("Minecraft") : null;
                int pageIndex = 0;
                for (Object page : (List<?>) call(mod, "pages")) {
                    Group into = minecraft != null && pageIndex++ < 2 ? minecraft : g;
                    String pname = ((Text) call(page, "name")).getString();
                    if (page.getClass().getSimpleName().equals("ExternalPage")) {
                        @SuppressWarnings("unchecked") Consumer<Screen> c = (Consumer<Screen>) call(page, "currentScreenConsumer");
                        into.tabs.add(new Tab(pname, List.of(), c));
                        continue;
                    }
                    List<Opt> opts = new ArrayList<>();
                    for (Object group : (List<?>) call(page, "groups"))
                        for (Object option : (List<?>) call(group, "options")) opts.add(new SodiumOpt(this, option, "s" + (n++)));
                    into.tabs.add(new Tab(pname, opts, null));
                }
                if (minecraft != null && !minecraft.tabs.isEmpty()) groups.add(0, minecraft);
                if (!g.tabs.isEmpty()) groups.add(g);
            }
        }

        @Override public List<Group> groups() { return groups; }
        @Override public boolean dirty() { try { return (Boolean) call(config, "anyOptionChanged"); } catch (ReflectiveOperationException e) { return false; } }
        @Override public void apply() { try { call(config, "applyAllOptions"); } catch (ReflectiveOperationException e) { fail(e); } }
        @Override public void undo() { try { call(config, "resetAllOptionsFromBindings"); } catch (ReflectiveOperationException e) { fail(e); } }

        private static void fail(Exception e) { Kx.toastFailed("Sodium did not accept that: " + e.getClass().getSimpleName()); }
    }

    static final class SodiumOpt implements Opt {
        private final SodiumBackend b;
        private final Object o;
        private final String id, type;

        SodiumOpt(SodiumBackend b, Object o, String id) {
            this.b = b; this.o = o; this.id = id;
            String t = "";
            for (Class<?> c = o.getClass(); c != null; c = c.getSuperclass()) {
                String s = c.getSimpleName();
                if (s.equals("BooleanOption") || s.equals("IntegerOption") || s.equals("EnumOption") || s.equals("ExternalButtonOption")) { t = s; break; }
            }
            this.type = t;
        }

        private Object v() { try { return call(o, "getValidatedValue"); } catch (ReflectiveOperationException e) { return null; } }

        private String format(Object v) {
            try {
                return switch (type) {
                    case "BooleanOption" -> Boolean.TRUE.equals(v) ? "On" : "Off";
                    case "IntegerOption" -> ((Text) call(o, "formatValue", v)).getString();
                    case "EnumOption" -> ((Text) call(o, "getElementName", v)).getString();
                    default -> String.valueOf(v);
                };
            } catch (ReflectiveOperationException | RuntimeException e) { return String.valueOf(v); }
        }

        private int[] range() {
            try {
                Object r = call(o, "getSteppedValidator");
                return new int[] {(Integer) call(r, "min"), (Integer) call(r, "max"), (Integer) call(r, "step")};
            } catch (ReflectiveOperationException | RuntimeException e) { return new int[] {0, 1, 1}; }
        }

        @Override public String id() { return id; }
        @Override public String name() { try { return ((Text) call(o, "getName")).getString(); } catch (ReflectiveOperationException e) { return "?"; } }
        @Override public String tooltip() { try { Object t = call(o, "getTooltip"); return t instanceof Text tt ? tt.getString() : null; } catch (ReflectiveOperationException | RuntimeException e) { return null; } }
        @Override public String impact() {
            try {
                Object imp = call(o, "getImpact");
                if (imp == null) return null;
                String n = ((Enum<?>) imp).name();
                return n.charAt(0) + n.substring(1).toLowerCase(Locale.ROOT);
            } catch (ReflectiveOperationException | RuntimeException e) { return null; }
        }
        @Override public String def() {
            try {
                Object dv = call(o, "getDefaultValue");
                Object v = dv == null ? null : call(dv, "get", b.config);
                return v == null ? null : format(v);
            } catch (ReflectiveOperationException | RuntimeException e) { return null; }
        }
        @Override public int kind() {
            return switch (type) { case "IntegerOption" -> 0; case "EnumOption" -> 1; case "BooleanOption" -> 2; default -> 3; };
        }
        @Override public boolean enabled() { try { return (Boolean) call(o, "isEnabled"); } catch (ReflectiveOperationException | RuntimeException e) { return true; } }
        @Override public boolean changed() { try { return (Boolean) call(o, "hasChanged"); } catch (ReflectiveOperationException | RuntimeException e) { return false; } }
        @Override public String text() {
            if (type.equals("ExternalButtonOption")) return "Open";
            return format(v());
        }
        @Override public float min() { return range()[0]; }
        @Override public float max() { return range()[1]; }
        @Override public float step() { return Math.max(1, range()[2]); }
        @Override public float value() {
            Object v = v();
            if (v instanceof Integer i) return i;
            if (v instanceof Boolean bo) return bo ? 1 : 0;
            return 0;
        }
        @Override public void set(float v) {
            try {
                if (type.equals("IntegerOption")) call(o, "modifyValue", Math.round(v));
                else if (type.equals("BooleanOption")) call(o, "modifyValue", v > .5f);
            } catch (ReflectiveOperationException | RuntimeException e) { SodiumBackend.fail(e); }
        }
        @Override public void next(boolean back) {
            try {
                Class<?> ec = (Class<?>) call(o, "getEnumClass");
                Object[] all = ec.getEnumConstants();
                Object cur = v();
                int i = java.util.Arrays.asList(all).indexOf(cur);
                for (int k = 1; k <= all.length; k++) {
                    Object cand = all[Math.floorMod(i + (back ? -k : k), all.length)];
                    if ((Boolean) call(o, "isValueAllowed", cand)) { call(o, "modifyValue", cand); return; }
                }
            } catch (ReflectiveOperationException | RuntimeException e) { SodiumBackend.fail(e); }
        }
        @Override public void press(Screen current) {
            try {
                @SuppressWarnings("unchecked") Consumer<Screen> c = (Consumer<Screen>) call(o, "getCurrentScreenConsumer");
                c.accept(current);
            } catch (ReflectiveOperationException | RuntimeException e) { SodiumBackend.fail(e); }
        }
    }

    /** Calls a public method by name and argument count (Sodium's own names are not obfuscated). */
    static Object call(Object target, String name, Object... args) throws ReflectiveOperationException {
        for (Class<?> c = target.getClass(); c != null; c = c.getSuperclass()) {
            for (Method m : c.getDeclaredMethods()) {
                if (!m.getName().equals(name) || m.getParameterCount() != args.length || m.isBridge() && args.length > 0 && false) continue;
                try { m.setAccessible(true); return m.invoke(target, args); }
                catch (IllegalArgumentException ignored) { }
            }
        }
        for (Method m : target.getClass().getMethods()) {
            if (!m.getName().equals(name) || m.getParameterCount() != args.length) continue;
            try { return m.invoke(target, args); } catch (IllegalArgumentException ignored) { }
        }
        throw new NoSuchMethodException(target.getClass().getName() + "." + name);
    }

    @SuppressWarnings("unused") private static KxPaint unused;
}
