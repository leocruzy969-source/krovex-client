package com.krovex.client.gui.kx.screens;

import com.krovex.client.gui.kx.Kx;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.option.AccessibilityOptionsScreen;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.client.gui.widget.PressableWidget;
import net.minecraft.client.gui.widget.SliderWidget;
import net.minecraft.client.input.CharInput;
import net.minecraft.client.input.KeyInput;
import net.minecraft.client.option.GameOptions;

import java.util.ArrayList;
import java.util.List;

/**
 * Krovex Accessibility Settings (design/fix-mockups/Accessibility.dc.html): vanilla's Accessibility Settings screen (NOT
 * Krovex's own Settings > Accessibility tab). It IS vanilla's AccessibilityOptionsScreen: every option row is vanilla's
 * own widget (switch, cycle or slider), plus its other buttons; Done returns to where it was opened from.
 */
public final class KxAccessibilityScreen extends AccessibilityOptionsScreen implements KxSwap.Custom {
    private final Screen back;
    private final GameOptions opts;
    private final long openedAt = System.nanoTime();

    public KxAccessibilityScreen(Screen parent, GameOptions options) {
        super(parent, options);
        back = parent;
        opts = options;
    }

    @Override public Screen vanilla() { return new AccessibilityOptionsScreen(back, opts); }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        if (client.world != null && !com.krovex.client.gui.kx.KxPrefs.get().reduceBlur) context.applyBlur();
        KxHost.render(this, context, mouseX, mouseY, 900f, this::ui);
    }

    @Override public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta) { }

    private void ui() {
        float t = (System.nanoTime() - openedAt) / 1e9f;
        if (client.world != null) { Kx.rect(0, 0, Kx.W, Kx.H, 0, 0xCC12072B); Kx.blob(Kx.W / 2, Kx.H / 2 - 40, 420, 90, 0x59E879F9); }
        else KxHost.background(.45f);
        float[] pr = KxHost.fitPanel(760, 732);
        float px = pr[0], py = pr[1], pw = pr[2], ph = pr[3], pad = 26;   // recentred / shrunk at every Menu size
        Kx.enter(t, .5f, 12, .97f, px + pw / 2, py + ph / 2);
        KxHost.panel(px, py, pw, ph);
        float x = px + pad, y = py + pad, w = pw - 2 * pad;
        KxHost.title(getTitle().getString(), "Settings that make the game easier to see and use", x, y);
        List<ClickableWidget> ws = KxVideoScreen.deep(this);
        ClickableWidget done = KxHost.find(ws, "gui.done");
        if (KxHost.btn("acc-done", "Done", x + w - 140, y + 4, 140, 46, true, KxHost.active(done))) KxHost.press(done);
        y += 54 + 14;
        List<ClickableWidget> rows = new ArrayList<>();
        for (ClickableWidget c : ws) {
            if (c == done || !(c instanceof PressableWidget || c instanceof SliderWidget)) continue;
            rows.add(c);
        }
        float listH = py + ph - pad - y, rowH = 58, gap = 8;
        float off = Kx.beginScroll("acc-list", x, y, w, listH, rows.size() * (rowH + gap));
        float rowW = rows.size() * (rowH + gap) > listH ? w - 8 : w;   // room for the scrollbar only when the list scrolls
        for (int i = 0; i < rows.size(); i++) {
            ClickableWidget c = rows.get(i);
            float ry = y + i * (rowH + gap) - off;
            if (ry + rowH < y || ry > y + listH) continue;
            KxVideoScreen.WidgetOpt o = new KxVideoScreen.WidgetOpt(c, "acc" + i, KxHost.keys(c.getMessage()));
            String id = "acc-" + i;
            Kx.pushAlpha(c.active ? 1f : .5f);
            Kx.glass(x, ry, rowW, rowH, 16);
            float right = x + rowW - 12;
            int kind = o.kind();
            float ctlW = kind == 0 ? 200 + 12 + 64 : kind == 2 ? 56 : Math.max(110, Kx.textW(o.text(), 12, 700) + 30);
            if (kind == 3) ctlW = 0;
            float textW = rowW - 32 - ctlW - 12;
            String sub = KxVideoScreen.tooltipText(c);
            if (kind == 3) {
                if (KxHost.btn(id + "-b", c.getMessage().getString(), x + 8, ry + 8, rowW - 16, rowH - 16, false, c.active)) KxHost.press(c);
            } else {
                Kx.textFit(o.name(), x + 16, ry + (sub == null ? 20 : 10), textW, 14, 800, 0xFFFFFFFF, false);
                if (sub != null) Kx.textFit(sub.replace('\n', ' '), x + 16, ry + 32, textW, 12, 500, 0xFFD6CCF7, false);
                if (Kx.hover(id + "#tip", x, ry, rowW, rowH) && sub != null && Kx.textW(sub, 12, 500) > textW) Kx.tip(sub, x + 16, ry, false);
                switch (kind) {
                    case 0 -> {
                        Kx.chip(o.text(), right - 64, ry + 18, Kx.CHIP, 11);
                        float nv = Kx.slider(id + "-s", right - 64 - 12 - 200, ry + 13, 200, 32, 0, 1, 0, o.value());
                        if (c.active && nv != o.value()) o.set(nv);
                    }
                    case 2 -> {
                        boolean cur = o.value() > .5f;
                        if (c.active && Kx.toggle(id + "-t", right - 56, ry + 7, cur) != cur) KxHost.press(c);
                    }
                    default -> {
                        if (KxHost.btn(id + "-c", o.text(), right - ctlW, ry + 13, ctlW, 32, false, c.active)) KxHost.press(c);
                        if (c.active && Kx.rightClickOn(id + "-c", right - ctlW, ry + 13, ctlW, 32)) KxHost.press(c, true);
                    }
                }
            }
            Kx.popAlpha();
        }
        Kx.endScroll();
        Kx.endEnter();
    }

    @Override public boolean mouseClicked(Click click, boolean doubled) { return KxHost.click(click); }
    @Override public boolean mouseReleased(Click click) { return KxHost.release(click); }
    @Override public boolean mouseScrolled(double x, double y, double h, double v) { return KxHost.scroll(v); }
    @Override public boolean mouseDragged(Click click, double dx, double dy) { return true; }
    @Override public boolean charTyped(CharInput input) { return KxHost.chars(input); }
    @Override public boolean keyPressed(KeyInput input) { return KxHost.key(input, this::close); }
}
