package com.krovex.client.gui.kx.screens;

import com.krovex.client.gui.kx.Kx;
import com.krovex.client.gui.kx.KxBind;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.option.ControlsOptionsScreen;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.client.gui.widget.CyclingButtonWidget;
import net.minecraft.client.gui.widget.PressableWidget;
import net.minecraft.client.gui.widget.SliderWidget;
import net.minecraft.client.input.CharInput;
import net.minecraft.client.input.KeyInput;
import net.minecraft.client.option.GameOptions;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Krovex Controls (design/new-gui/Controls.dc.html): vanilla's Controls options on the left (Mouse Settings, Sneak,
 * Sprint, Auto-Jump, Sprint Window, Operator Items Tab and anything else vanilla or mods put there) and every key bind in the game on
 * the right (what vanilla's Key Binds screen shows: key button, Reset, Reset Keys). It IS vanilla's ControlsOptionsScreen
 * with the same parent, so Done returns to Options. Keys: click the key, then press a key or mouse button; Escape
 * unbinds it like vanilla. Keys used by more than one action are marked amber.
 */
public final class KxControlsScreen extends ControlsOptionsScreen implements KxSwap.Custom {
    private final Screen back;
    private final GameOptions opts;
    private final long openedAt = System.nanoTime();
    private KeyBinding capturing;
    private long captureStarted;
    private String query = "";

    public KxControlsScreen(Screen parent, GameOptions options) {
        super(parent, options);
        this.back = parent;
        this.opts = options;
    }

    @Override public Screen vanilla() { return new ControlsOptionsScreen(back, opts); }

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
        float[] pr = KxHost.fitPanel(960, 732);
        float px = pr[0], py = pr[1], pw = pr[2], ph = pr[3], pad = 26;   // recentred / shrunk at every Menu size
        Kx.enter(t, .5f, 12, .97f, px + pw / 2, py + ph / 2);
        KxHost.panel(px, py, pw, ph);
        float x = px + pad, y = py + pad, w = pw - 2 * pad;
        KxHost.title("Controls", "Mouse, movement and key binds", x, y);
        if (KxHost.btn("ctl-done", "Done", x + w - 140, y + 4, 140, 46, true, true)) {
            ClickableWidget done = KxHost.find(KxVideoScreen.deep(this), "gui.done");
            if (done != null) KxHost.press(done); else KxHost.later(this::close);
        }
        String before = query;
        float sw = Math.clamp(w - 140 - 14 - 230, 120f, 300f);      // a narrow panel: the search box gives way to the title
        query = Kx.field("ctl-search", query, "Search key binds", x + w - 140 - 14 - sw, y + 5, sw, 44, 22, null, 64);
        if (!query.equals(before)) Kx.scrollTo("ctl-keys", 0);
        y += 54 + 14;
        float bodyH = py + ph - pad - y;

        // ---- left column: vanilla's controls options
        float lw = Math.min(320, (w - 16) * .45f);
        List<ClickableWidget> ws = new ArrayList<>();
        float leftC = -8, leftH = bodyH - 48 - 8;
        for (ClickableWidget wdg : KxVideoScreen.deep(this)) {
            List<String> keys = KxHost.keys(wdg.getMessage());
            if (keys.contains("gui.done") || keys.contains("controls.keybinds")) continue;
            if (!(wdg instanceof PressableWidget || wdg instanceof SliderWidget)) continue;
            ws.add(wdg);
            leftC += (wdg instanceof CyclingButtonWidget<?> || wdg instanceof SliderWidget ? 46 : 52) + 8;
        }
        // scrolls when the rows would run into Reset Keys (big Menu size, or mods that add options here)
        boolean leftScrolls = leftC > leftH;
        float ly = leftScrolls ? y - Kx.beginScroll("ctl-left", x, y, lw, leftH, leftC) : y, optW = leftScrolls ? lw - 8 : lw;
        for (ClickableWidget wdg : ws) {
            String id = "ctl-" + Integer.toHexString(System.identityHashCode(wdg));
            if (wdg instanceof CyclingButtonWidget<?>) {
                String label = wdg.getMessage().getString();
                int i = label.indexOf(": ");
                if (i > 0) label = label.substring(0, i);
                if (KxHost.optionRow(id, label, KxHost.valueOf(wdg), x, ly, optW, KxHost.active(wdg))) KxHost.press(wdg);
                if (Kx.rightClickOn(id, x, ly, optW, 46)) KxHost.press(wdg, true);
                ly += 46 + 8;
            } else if (wdg instanceof SliderWidget) {
                sliderRow(wdg, id, x, ly, optW);
                ly += 46 + 8;
            } else {
                if (KxHost.btn(id, wdg.getMessage().getString(), x, ly, optW, 52, false, KxHost.active(wdg))) KxHost.press(wdg);
                ly += 52 + 8;
            }
        }
        if (leftScrolls) Kx.endScroll();
        boolean anyChanged = Arrays.stream(opts.allKeys).anyMatch(k -> !k.isDefault());
        if (KxHost.btn("ctl-reset-all", "Reset Keys", x, y + bodyH - 48, lw, 48, false, anyChanged))
            Kx.confirmReset("every key bind", () -> {
                for (KeyBinding k : opts.allKeys) k.setBoundKey(k.getDefaultKey());
                KeyBinding.updateKeysByCode();
                opts.write();
                Kx.toast("Key binds reset to default");
            });

        // ---- right column: every key bind, by category
        float rx = x + lw + 16, rw = w - lw - 16;
        Kx.head("Key Binds", rx, y, 14, 500, 0xFFFFFFFF);
        float listY = y + 26, listH = bodyH - 26;
        List<KeyBinding> keys = new ArrayList<>(Arrays.asList(opts.allKeys));
        keys.sort(null);
        Map<String, Integer> uses = new HashMap<>();
        for (KeyBinding k : keys) if (!k.isUnbound()) uses.merge(k.getBoundKeyTranslationKey(), 1, Integer::sum);
        List<Object> rows = new ArrayList<>();
        KeyBinding.Category last = null;
        String q = query.trim().toLowerCase(java.util.Locale.ROOT);
        for (KeyBinding k : keys) {
            String cat = k.getCategory().getLabel().getString();
            // search matches the action, its key ("Left Shift", "R") or its category
            if (!q.isEmpty() && !(net.minecraft.text.Text.translatable(k.getId()).getString().toLowerCase(java.util.Locale.ROOT).contains(q)
                    || KxBind.name(k).toLowerCase(java.util.Locale.ROOT).contains(q)
                    || cat.toLowerCase(java.util.Locale.ROOT).contains(q))) continue;
            if (k.getCategory() != last) { last = k.getCategory(); rows.add(cat); }
            rows.add(k);
        }
        if (rows.isEmpty()) Kx.text("No key binds match \"" + query.trim() + "\".", rx + 4, listY + 8, 13, 500, 0xFFD6CCF7);
        float content = 0;
        for (Object r : rows) content += r instanceof String ? 30 : 54;
        float off = Kx.beginScroll("ctl-keys", rx, listY, rw, listH, content);
        float ry = listY - off;
        for (Object r : rows) {
            if (r instanceof String cat) {
                if (ry + 30 > listY && ry < listY + listH) Kx.text(cat.toUpperCase(java.util.Locale.ROOT), rx + 4, ry + 10, 11, 700, 0xFFC9BCF2);
                ry += 30;
                continue;
            }
            KeyBinding k = (KeyBinding) r;
            if (ry + 46 > listY && ry < listY + listH) keyRow(k, rx, ry, content > listH ? rw - 8 : rw, uses.getOrDefault(k.getBoundKeyTranslationKey(), 0) > 1 && !k.isUnbound());
            ry += 54;
        }
        Kx.endScroll();
        Kx.endEnter();
    }

    /** A vanilla slider option (Sprint Window) as a row: name, slider, value chip. Drives vanilla's own widget. */
    private static void sliderRow(ClickableWidget wdg, String id, float x, float y, float w) {
        KxVideoScreen.WidgetOpt o = new KxVideoScreen.WidgetOpt(wdg, id, KxHost.keys(wdg.getMessage()));
        boolean on = KxHost.active(wdg);
        Kx.pushAlpha(on ? 1f : .5f);
        Kx.glass(x, y, w, 46, 14);
        float nw = Math.min(Kx.textW(o.name(), 14, 700), w * .42f), cw = Math.max(48, Kx.chipW(o.text(), 11));   // fixed room: the slider must not move while dragging
        Kx.textBox(Kx.fit(o.name(), nw, 14, 700), x + 14, y + 16, 14, 700, 0xFFFFFFFF);
        Kx.chip(o.text(), x + w - 14 - Kx.chipW(o.text(), 11), y + (46 - (Kx.sz(11) + 10)) / 2);
        float sx = x + 14 + nw + 12;
        float nv = Kx.slider(id + "-s", sx, y + 7, Math.max(40, x + w - 14 - cw - 10 - sx), 32, 0, 1, 0, o.value());
        if (on && nv != o.value()) o.set(nv);
        Kx.popAlpha();
        if (Kx.hover(id + "-tip", x, y, 14 + nw, 46)) Kx.tip(KxVideoScreen.tooltipText(wdg), x + 14, y, false);
    }

    private void keyRow(KeyBinding k, float x, float y, float w, boolean shared) {
        String id = "ctl-key-" + k.getId();
        Kx.glass(x, y, w, 46, 14);
        if (shared) Kx.outline(x, y, w, 46, 14, 2, 0xFFF59E0B);
        String name = net.minecraft.text.Text.translatable(k.getId()).getString();
        String others = shared ? sharedWith(k) : "";
        if (others.isEmpty()) Kx.textBox(Kx.fit(name, w - 220, 14, 700), x + 14, y + 16, 14, 700, 0xFFFFFFFF);
        else {
            // say WHICH actions share the key, right on the row
            Kx.textBox(Kx.fit(name, w - 220, 14, 700), x + 14, y + 7, 14, 700, 0xFFFFFFFF);
            Kx.textBox(Kx.fit("Also used by: " + others, w - 220, 11, 600), x + 14, y + 27, 11, 600, 0xFFFBBF24);
        }
        boolean listening = capturing == k;
        String key = listening ? "> press a key <" : KxBind.name(k);
        if (shared && !listening) key = (com.krovex.client.gui.kx.KxPrefs.get().colourBlind ? "⚠ " : "") + key;
        float kw = Math.max(70, Kx.textW(key, 11, 700) + 24), rw = Kx.textW("Reset", 11, 700) + 24;
        float kx = x + w - 8 - rw - 8 - kw;
        boolean overKey = Kx.hover(id + "-k", kx, y + 7, kw, 32);
        Kx.box(kx, y + 7, kw, 32, 8, listening ? Kx.on() : Kx.solid(0xB81A0B3D), 1, shared ? 0xFFF59E0B : (overKey ? 0x80FFFFFF : 0x33FFFFFF));
        Kx.textBoxC(key, kx + kw / 2, y + 7 + (32 - 11) / 2f, 11, 700, 0xFFFFFFFF);
        if (Kx.area(id + "-k", kx, y + 7, kw, 32)) { capturing = k; captureStarted = System.currentTimeMillis(); }
        boolean def = k.isDefault();
        Kx.pushAlpha(def ? .5f : 1f);
        Kx.box(x + w - 8 - rw, y + 7, rw, 32, 8, Kx.solid(0xB81A0B3D), 1, 0x33FFFFFF);
        Kx.textBoxC("Reset", x + w - 8 - rw / 2, y + 7 + (32 - 11) / 2f, 11, 700, 0xFFFFFFFF);
        Kx.popAlpha();
        if (!def && Kx.area(id + "-r", x + w - 8 - rw, y + 7, rw, 32)) bind(k, k.getDefaultKey());
        if (shared && Kx.hover(id + "-tip", x, y, w - rw - kw - 30, 46)) Kx.tip(KxBind.name(k) + " is also used by: " + others, x + 14, y, false);
    }

    /** Names of the other actions bound to the same key as {@code k}, comma separated. */
    private String sharedWith(KeyBinding k) {
        List<String> names = new ArrayList<>();
        String code = k.getBoundKeyTranslationKey();
        for (KeyBinding o : opts.allKeys)
            if (o != k && !o.isUnbound() && o.getBoundKeyTranslationKey().equals(code))
                names.add(net.minecraft.text.Text.translatable(o.getId()).getString());
        return String.join(", ", names);
    }

    private void bind(KeyBinding k, InputUtil.Key key) {
        k.setBoundKey(key);
        KeyBinding.updateKeysByCode();
        opts.write();
    }

    @Override
    public boolean mouseClicked(Click click, boolean doubled) {
        if (capturing != null && System.currentTimeMillis() - captureStarted > 150) {     // a mouse button can be a key bind
            bind(capturing, InputUtil.Type.MOUSE.createFromCode(click.button()));
            capturing = null;
            return true;
        }
        return KxHost.click(click);
    }

    @Override
    public boolean keyPressed(KeyInput input) {
        if (capturing != null) {
            bind(capturing, input.key() == 256 ? InputUtil.UNKNOWN_KEY : InputUtil.fromKeyCode(input));
            capturing = null;
            return true;
        }
        return KxHost.key(input, this::close);
    }

    @Override public boolean mouseReleased(Click click) { return KxHost.release(click); }
    @Override public boolean mouseScrolled(double x, double y, double h, double v) { return KxHost.scroll(v); }
    @Override public boolean mouseDragged(Click click, double dx, double dy) { return true; }
    @Override public boolean charTyped(CharInput input) { return KxHost.chars(input); }
}
