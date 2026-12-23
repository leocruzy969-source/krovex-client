package com.krovex.client.gui.kx.screens;

import com.krovex.client.gui.kx.Kx;
import com.krovex.client.gui.kx.KxAccount;
import com.krovex.client.gui.kx.KxPrefs;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.client.gui.widget.PressableWidget;
import net.minecraft.client.gui.widget.SliderWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Krovex look for the remaining vanilla option screens, forms and dialogs (design/new-screens: MusicSounds, ChatSettings,
 * SkinCustomization, Telemetry, OpenToLan, Credits; and by the same pattern Mouse / Font / Online settings, Direct
 * Connection, Edit World, the online-play warning and confirm dialogs). Painted over the vanilla
 * screen object (KxSkin): every row is one of vanilla's own widgets, pressed / dragged / typed into through vanilla, so
 * every option and action is vanilla's. Custom menu off = vanilla, untouched.
 */
public final class KxFormSkin {
    private KxFormSkin() {}

    /** Vanilla screens this painter handles, by exact class (other mods' subclasses keep their own look) -> kind. */
    private static final Map<Class<?>, String> FORMS = new HashMap<>();
    static {
        FORMS.put(net.minecraft.client.gui.screen.option.SoundOptionsScreen.class, "sounds");
        FORMS.put(net.minecraft.client.gui.screen.option.ChatOptionsScreen.class, "chat");
        FORMS.put(net.minecraft.client.gui.screen.option.SkinOptionsScreen.class, "skin");
        FORMS.put(net.minecraft.client.gui.screen.option.MouseOptionsScreen.class, "form");
        FORMS.put(net.minecraft.client.gui.screen.option.FontOptionsScreen.class, "form");
        FORMS.put(net.minecraft.client.gui.screen.option.OnlineOptionsScreen.class, "form");
        FORMS.put(net.minecraft.client.gui.screen.option.TelemetryInfoScreen.class, "telemetry");
        FORMS.put(net.minecraft.client.gui.screen.option.CreditsAndAttributionScreen.class, "credits");
        FORMS.put(net.minecraft.client.gui.screen.OpenToLanScreen.class, "lan");
        FORMS.put(net.minecraft.client.gui.screen.multiplayer.DirectConnectScreen.class, "form");
        FORMS.put(net.minecraft.client.gui.screen.world.EditWorldScreen.class, "form");
        FORMS.put(net.minecraft.client.gui.screen.multiplayer.MultiplayerWarningScreen.class, "dialog");
        FORMS.put(com.krovex.client.gui.deck.LobbyWarning.class, "dialog");
        FORMS.put(net.minecraft.client.gui.screen.ConfirmScreen.class, "dialog");
        FORMS.put(net.minecraft.client.gui.screen.ConfirmLinkScreen.class, "dialog");
        FORMS.put(net.minecraft.client.gui.screen.NoticeScreen.class, "dialog");
    }

    public static boolean handles(Screen s) { return s != null && !(s instanceof KxSwap.Custom) && FORMS.containsKey(s.getClass()); }

    private static String kind(Screen s) { return FORMS.getOrDefault(s.getClass(), "form"); }
    private static final Map<String, String> SUBS = Map.of(
            "sounds", "Volume for every kind of sound",
            "chat", "How chat looks and behaves",
            "skin", "Choose which parts of your skin show",
            "telemetry", "Minecraft's own data setting",
            "credits", "Who made what",
            "lan", "Let players on your network join this world");

    /** Buttons that end the screen (shown as the screen's actions, not as rows). */
    private static final Set<String> ACTIONS = Set.of("gui.done", "gui.back", "gui.cancel", "gui.proceed", "gui.yes", "gui.no",
            "gui.ok", "gui.continue", "gui.acknowledge", "lanServer.start", "selectServer.select", "selectWorld.edit.save",
            "chat.link.open", "chat.copy", "gui.toTitle", "menu.returnToMenu");
    private static final Set<String> PRIMARY = Set.of("gui.done", "gui.proceed", "gui.yes", "gui.ok", "gui.continue",
            "gui.acknowledge", "lanServer.start", "selectServer.select", "selectWorld.edit.save", "chat.link.open");

    private static final Map<Screen, float[]> ANGLE = new java.util.WeakHashMap<>();

    public static void draw(Screen s, float age) {
        MinecraftClient mc = MinecraftClient.getInstance();
        String kind = kind(s);
        boolean inWorld = mc.world != null;
        if (inWorld) { Kx.rect(0, 0, Kx.W, Kx.H, 0, 0xFF12072B); Kx.blob(Kx.W / 2, Kx.H / 2 - 40, 420, 90, 0x59E879F9); }
        else KxHost.background(.45f);

        // ---- sort vanilla's widgets: text, actions, rows
        List<ClickableWidget> all = KxVideoScreen.deep(s);
        List<String> body = new ArrayList<>();
        List<ClickableWidget> actions = new ArrayList<>(), rows = new ArrayList<>();
        for (ClickableWidget w : all) {
            if (!w.visible) continue;
            if (w instanceof net.minecraft.client.gui.widget.TextWidget || w.getClass().getSimpleName().contains("TextWidget")
                    || w instanceof net.minecraft.client.gui.widget.MultilineTextWidget) {
                String t = w.getMessage().getString();
                if (!t.isBlank() && !t.equals(s.getTitle().getString())) body.add(t);
                continue;
            }
            List<String> keys = KxHost.keys(w.getMessage());
            boolean action = w instanceof PressableWidget && !(w instanceof net.minecraft.client.gui.widget.CyclingButtonWidget<?>)
                    && !(w instanceof net.minecraft.client.gui.widget.CheckboxWidget)
                    && (kind.equals("dialog") || keys.stream().anyMatch(ACTIONS::contains));
            (action ? actions : rows).add(w);
        }
        if (kind.equals("dialog") || body.isEmpty()) body.addAll(screenTexts(s, all));
        for (ClickableWidget w : rows) if (w instanceof TextFieldWidget) body.remove(w.getMessage().getString());

        // ---- size
        boolean skin = kind.equals("skin");
        float room = Math.max(320, Kx.W - 48);                      // widest panel this window has room for
        boolean twoCol = !skin && rows.size() > 9 && room >= 860;   // narrower: one column, or the names have no room
        float pw = skin ? 1020 : twoCol ? 980 : kind.equals("dialog") || rows.size() <= 4 ? 600 : 760;
        pw = Math.min(pw, room);
        float pad = 26, rowH = twoCol ? 52 : 58, gap = 8;
        float prevW = Math.min(300, (pw - 2 * pad) * .42f);         // Skin Customization's preview card
        float cw = twoCol ? (pw - 2 * pad - gap) / 2 : skin ? pw - 2 * pad - prevW - 14 : pw - 2 * pad;
        List<String> lines = new ArrayList<>();
        for (String b : body) lines.addAll(Kx.wrap(b, pw - 2 * pad, 14, 500));
        float textH = lines.isEmpty() ? 0 : lines.size() * 20 + 14;
        int rowCount = twoCol ? (rows.size() + 1) / 2 : rows.size();
        ClickableWidget headerAction = null;
        List<ClickableWidget> bottom = new ArrayList<>(actions);
        if (actions.size() == 1) { headerAction = actions.get(0); bottom.clear(); }
        else {
            for (ClickableWidget a : actions) if (KxHost.keys(a.getMessage()).stream().anyMatch(k -> k.equals("gui.cancel") || k.equals("gui.back") || k.equals("gui.done"))) { headerAction = a; break; }
            if (headerAction != null && actions.size() > 1) bottom.remove(headerAction);
            if (kind.equals("dialog")) { headerAction = null; bottom = new ArrayList<>(actions); }
        }
        float extra = kind.equals("telemetry") || kind.equals("credits") ? 90 : 0;
        float contentH = textH + rowCount * (rowH + gap) + extra + (bottom.isEmpty() ? 0 : 52 + 14);
        float ph = Math.min(Kx.H - 100, pad + 54 + 14 + contentH + pad);
        if (skin) ph = Math.min(Kx.H - 100, Math.max(ph, 600));
        float px = (Kx.W - pw) / 2, py = Math.max(20, Math.min(Math.max(40, (Kx.H - ph) / 2), Kx.H - 70 - ph));   // bottom clear of the corner switch (H - 70)
        Kx.enter(age, .5f, 12, .97f, px + pw / 2, py + ph / 2);
        KxHost.panel(px, py, pw, ph);
        float x = px + pad, y = py + pad, w = pw - 2 * pad;
        String sub = SUBS.get(kind);
        KxHost.title(Kx.fit(s.getTitle().getString(), w - (headerAction != null ? 160 : 0), 26, 500), sub, x, y);
        if (headerAction != null) {
            boolean primary = KxHost.keys(headerAction.getMessage()).stream().anyMatch(PRIMARY::contains);
            float bw = Math.max(140, Kx.textW(headerAction.getMessage().getString(), 15, 700) + 40);
            if (KxHost.btn("form-head", headerAction.getMessage().getString(), x + w - bw, y + 4, bw, 46, primary, KxHost.active(headerAction))) KxHost.press(headerAction);
        }
        y += 54 + 14;
        for (String l : lines) { Kx.text(l, x, y, 14, 500, 0xFFE6DEFB); y += 20; }
        if (!lines.isEmpty()) y += 14;

        // ---- rows (scrolls when they do not fit)
        float listBottom = py + ph - pad - (bottom.isEmpty() ? 0 : 52 + 14) - extra;
        float listH = Math.max(rowH, listBottom - y);
        float off = Kx.beginScroll("form-list", x, y, skin ? cw : w, listH, rowCount * (rowH + gap));
        for (int i = 0; i < rows.size(); i++) {
            int r = twoCol ? i / 2 : i, c = twoCol ? i % 2 : 0;
            float rx = x + c * (cw + gap), ry = y + r * (rowH + gap) - off;
            if (ry + rowH < y || ry > y + listH) continue;
            row(s, rows.get(i), "form-" + i, rx, ry, twoCol ? cw : (skin ? cw : w), rowH);
        }
        Kx.endScroll();
        float ny = listBottom;
        if (kind.equals("telemetry")) note(x, ny + 10, w, "Krovex collects nothing",
                "This screen is Minecraft's own setting. The Krovex client does not send any usage data, ever.");
        if (kind.equals("credits")) note(x, ny + 10, w, "Krovex Client",
                "Built on Minecraft and Fabric. Its source code and the file hashes of every release are on the Krovex site.");
        if (!bottom.isEmpty()) {
            float by = py + ph - pad - 52, bw = (w - (bottom.size() - 1) * 10) / bottom.size(), bx = x;
            for (int i = 0; i < bottom.size(); i++) {
                ClickableWidget b = bottom.get(i);
                boolean primary = KxHost.keys(b.getMessage()).stream().anyMatch(PRIMARY::contains) || (bottom.size() == 1);
                if (KxHost.btn("form-act-" + i, Kx.fit(b.getMessage().getString(), bw - 24, 15, 700), bx, by, bw, 52, primary, KxHost.active(b))) KxHost.press(b);
                bx += bw + 10;
            }
        }
        if (skin) skinPreview(s, mc, x + cw + 14, py + pad + 54 + 14, prevW, py + ph - pad - (py + pad + 54 + 14));
        Kx.endEnter();
    }

    /** One vanilla widget as a design row: switch, value button, slider, text field or plain button. */
    private static void row(Screen s, ClickableWidget c, String id, float x, float y, float w, float h) {
        Kx.pushAlpha(c.active ? 1f : .5f);
        Kx.glass(x, y, w, h, 16);
        float right = x + w - 12;
        if (c instanceof TextFieldWidget tf) {
            String label = c.getMessage().getString();
            float lw = label.isBlank() ? 0 : Math.min(w * .4f, Kx.textW(label, 14, 800) + 16);
            if (lw > 0) Kx.textFit(label, x + 16, y + h / 2 - 7, lw - 16, 14, 800, 0xFFFFFFFF, false);
            KxHost.boundField(s, tf, id, x + 16 + lw, y + (h - 40) / 2, w - 28 - lw, 40);
        } else if (c instanceof net.minecraft.client.gui.widget.CheckboxWidget cb) {
            Kx.textFit(c.getMessage().getString(), x + 16, y + h / 2 - 7, w - 32 - 56 - 12, 14, 800, 0xFFFFFFFF, false);
            boolean on = cb.isChecked();
            if (c.active && Kx.toggle(id + "-t", right - 56, y + (h - 44) / 2, on) != on) KxHost.press(c);
        } else {
            KxVideoScreen.WidgetOpt o = new KxVideoScreen.WidgetOpt(c, id, KxHost.keys(c.getMessage()));
            int kind = o.kind();
            String sub = KxVideoScreen.tooltipText(c);
            if (kind == 3) {
                boolean over = c.active && Kx.hover(id, x, y, w, h);
                if (Kx.fade(id + "#h", over, .15f) > 0) Kx.rect(x, y, w, h, 16, 0x14FFFFFF);
                Kx.textFit(c.getMessage().getString(), x + 16, y + (sub == null ? h / 2 - 7 : h / 2 - 16), w - 60, 14, 800, 0xFFFFFFFF, false);
                if (sub != null) Kx.textFit(sub.replace('\n', ' '), x + 16, y + h / 2 + 2, w - 60, 12, 500, 0xFFD6CCF7, false);
                Kx.textC("›", right - 10, y + h / 2 - 8, 20, 700, 0xFFFFFFFF, Kx.Font.BODY);
                if (c.active && Kx.area(id, x, y, w, h)) KxHost.press(c);
            } else {
                float ctlW = kind == 0 ? 170 + 12 + 64 : kind == 2 ? 56 : Math.max(90, Kx.textW(o.text(), 12, 700) + 30);
                float textW = w - 32 - ctlW - 12;
                Kx.textFit(o.name(), x + 16, y + (sub == null ? h / 2 - 7 : h / 2 - 16), textW, 14, 800, 0xFFFFFFFF, false);
                if (sub != null) Kx.textFit(sub.replace('\n', ' '), x + 16, y + h / 2 + 2, textW, 12, 500, 0xFFD6CCF7, false);
                if (Kx.hover(id + "#tip", x, y, w, h) && sub != null && Kx.textW(sub, 12, 500) > textW) Kx.tip(sub, x + 16, y, false);
                switch (kind) {
                    case 0 -> {
                        Kx.chip(o.text(), right - 64, y + h / 2 - 11, Kx.CHIP, 11);
                        float nv = Kx.slider(id + "-s", right - 64 - 12 - 170, y + (h - 32) / 2, 170, 32, 0, 1, 0, o.value());
                        if (c.active && nv != o.value()) o.set(nv);
                    }
                    case 2 -> {
                        boolean cur = o.value() > .5f;
                        if (c.active && Kx.toggle(id + "-t", right - 56, y + (h - 44) / 2, cur) != cur) KxHost.press(c);
                    }
                    default -> {
                        if (KxHost.btn(id + "-c", Kx.fit(o.text(), ctlW - 20, 12, 700), right - ctlW, y + (h - 32) / 2, ctlW, 32, false, c.active)) KxHost.press(c);
                        if (c.active && Kx.rightClickOn(id + "-c", right - ctlW, y + (h - 32) / 2, ctlW, 32)) KxHost.press(c, true);
                    }
                }
            }
        }
        Kx.popAlpha();
    }

    /** Message texts the screen draws itself (dialog messages, warnings), from its Text / MultilineText fields. */
    private static List<String> screenTexts(Screen s, List<ClickableWidget> widgets) {
        List<String> out = new ArrayList<>();
        Set<String> skip = new java.util.HashSet<>();
        skip.add(s.getTitle().getString());
        for (ClickableWidget w : widgets) skip.add(w.getMessage().getString());
        for (Text t : KxHost.fieldsOf(s, Text.class)) {
            String v = t.getString();
            if (!v.isBlank() && !skip.contains(v) && v.length() > 2) { out.add(v); skip.add(v); }
        }
        return out;
    }

    private static void note(float x, float y, float w, String title, String text) {
        Kx.glass(x, y, w, 76, 18, Kx.grad(160, 0x477C3AED, 0x8028125A));
        Kx.rect(x + 14, y + 16, 44, 44, 12, Kx.grad(145, 0xFFC4B5FD, 0xFF7C3AED));
        Kx.textC("K", x + 14 + 22, y + 16 + 22 - 9, 18, 700, 0xFFFFFFFF, Kx.Font.HEAD);
        Kx.text(title, x + 14 + 44 + 14, y + 14, 14, 800, 0xFFFFFFFF);
        Kx.para(text, x + 14 + 44 + 14, y + 36, w - 14 - 44 - 14 - 14, 12, 500, 0xFFD6CCF7, 1.35f);
    }

    /** Skin Customization: the real skin, updating as parts are switched, drag to turn. */
    private static void skinPreview(Screen s, MinecraftClient mc, float x, float y, float w, float h) {
        Kx.glass(x, y, w, h, 22);
        Kx.text("PREVIEW", x + 18, y + 18, 11, 800, 0xFFD6CCF7);
        float[] a = ANGLE.computeIfAbsent(s, k -> new float[] {25f, 0});
        String id = "skin-turn";
        float ay = y + 44, ah = h - 44 - 70;
        Kx.hover(id, x, ay, w, ah);
        Kx.clicked(id, x, ay, w, ah);
        if (Kx.dragging(id)) a[0] += (Kx.mx - a[1]) * .9f;
        a[1] = Kx.mx;
        Kx.blob(x + w / 2, ay + ah / 2, 200, 60, 0x66A78BFA);
        var skin = mc.player != null ? mc.player.getSkin() : KxAccount.skin();
        float mh = Math.min(ah - 10, 360), mw = mh * .5f;
        KxAccount.drawModel(skin, x + (w - mw) / 2, ay + (ah - mh) / 2, mw, mh, a[0], mc.options);
        String hint = "Your real skin. Updates as you toggle. Drag to turn.";
        Kx.textC(w < 300 ? Kx.fit(hint, w - 16, 11, 600) : hint, x + w / 2, y + h - 64, 11, 600, 0xFFD6CCF7, Kx.Font.BODY);
        String name = KxAccount.name(), model = skin.model() == net.minecraft.entity.player.PlayerSkinType.SLIM ? "Slim" : "Classic";
        float nw = Kx.chipW(name, 12), mw2 = Kx.chipW(model, 11);
        float cx = x + (w - nw - 8 - mw2) / 2;
        Kx.chip(Kx.fit(name, w - 80 - mw2, 12, 700), cx, y + h - 40, Kx.CHIP, 12);
        Kx.chip(model, cx + nw + 8, y + h - 39);
    }

}
