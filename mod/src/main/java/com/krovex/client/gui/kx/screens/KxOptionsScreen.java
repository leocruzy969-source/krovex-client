package com.krovex.client.gui.kx.screens;

import com.krovex.client.gui.kx.Kx;
import com.krovex.client.gui.kx.menu.KxMenuScreen;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.option.OptionsScreen;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.client.gui.widget.LockButtonWidget;
import net.minecraft.client.input.CharInput;
import net.minecraft.client.input.KeyInput;
import net.minecraft.client.option.GameOptions;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Krovex Options (design/new-gui/Options.dc.html). It IS vanilla's OptionsScreen with the same parent: Done (and
 * Escape) go back to where it was opened (title screen or pause screen), and every sub-screen it opens has this screen
 * as its parent, so their Done returns here (BACK RULE).
 */
public final class KxOptionsScreen extends OptionsScreen implements KxSwap.Custom {
    private final Screen back;
    private final GameOptions opts;
    private final long openedAt = System.nanoTime();

    public KxOptionsScreen(Screen parent, GameOptions options) {
        super(parent, options);
        this.back = parent;
        this.opts = options;
    }

    @Override public Screen vanilla() { return new OptionsScreen(back, opts); }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        if (client.world != null && !com.krovex.client.gui.kx.KxPrefs.get().reduceBlur) context.applyBlur();
        KxHost.render(this, context, mouseX, mouseY, 900f, this::ui);
    }

    @Override public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta) { }

    private static final String[][] BUTTONS = {
            {"options.skinCustomisation", "Skin Customization"}, {"options.sounds", "Music & Sounds"},
            {"options.video", "Video Settings"}, {"options.controls", "Controls"}, {"options.language", "Language"},
            {"options.chat", "Chat Settings"}, {"options.resourcepack", "Resource Packs"}, {"options.accessibility", "Accessibility Settings"},
            {"options.telemetry", "Telemetry Data"}, {"options.credits_and_attribution", "Credits & Attribution"}};

    private void ui() {
        float t = (System.nanoTime() - openedAt) / 1e9f;
        boolean inWorld = client.world != null;
        if (inWorld) {                                   // over a world: its blurred picture under the design's veil
            Kx.rect(0, 0, Kx.W, Kx.H, 0, 0xCC12072B);
            Kx.blob(Kx.W / 2, Kx.H / 2 - 40, 420, 90, 0x59E879F9);
        } else KxHost.background(.45f);
        List<ClickableWidget> ws = KxHost.widgets(this);
        List<String[]> items = new ArrayList<>();
        items.addAll(Arrays.asList(BUTTONS));          // fixed order: a missing vanilla button shows greyed out, nothing shifts
        items.add(new String[] {"krovex", "Krovex Menu"});
        float px = 240 + KxHost.ox(), pw = 960, pad = 26, gap = 12, rowH = 52;
        int rows = (items.size() + 1) / 2;
        float ph = pad + 54 + 16 + 74 + 16 + rows * (rowH + gap) - gap + pad;
        float py = Math.min(140, Math.max(40, (Kx.H - ph) / 2));
        Kx.enter(t, .5f, 12, .97f, px + pw / 2, py + ph / 2);
        KxHost.panel(px, py, pw, ph);
        float x = px + pad, w = pw - 2 * pad, y = py + pad, cw = (w - gap) / 2;
        KxHost.title("Options", "Minecraft settings, in the Krovex look", x, y);
        ClickableWidget done = KxHost.find(ws, "gui.done");
        if (KxHost.btn("opt-done", "Done", x + w - 140, y + 4, 140, 46, true, true)) {
            if (done != null) KxHost.press(done); else KxHost.later(this::close);
        }
        y += 54 + 16;

        // FOV slider + Difficulty
        Kx.glass(x, y, cw, 74, 16);
        int fov = opts.getFov().getValue();
        Kx.text("FOV", x + 16, y + 12, 14, 800, 0xFFFFFFFF);
        String fovText = fov == 70 ? "Normal" : fov == 110 ? "Quake Pro" : String.valueOf(fov);
        Kx.chip(fovText, x + cw - 16 - Kx.chipW(fovText, 11), y + 10);
        float nf = Kx.slider("opt-fov", x + 16, y + 38, cw - 32, 26, 30, 110, 1, fov);
        if (Math.round(nf) != fov) opts.getFov().setValue(Math.round(nf));
        float dx = x + cw + gap;
        Kx.glass(dx, y, cw, 74, 16);
        ClickableWidget diff = KxHost.find(ws, "options.difficulty");
        // vanilla puts "Online..." in THIS slot when no world is loaded: show it here too, never in the grid, so the
        // grid order (and which column each button is in) never changes when it comes and goes
        ClickableWidget online = diff == null ? KxHost.find(ws, "options.online") : null;
        if (online != null) {
            Kx.text("Online", dx + 16, y + 27, 14, 800, 0xFFFFFFFF);
            if (KxHost.btn("opt-online", "Online...", dx + cw - 16 - 150, y + 15, 150, 44, false, KxHost.active(online))) KxHost.press(online);
            y += 74 + 16;
            grid(items, ws, x, y, cw, gap, rowH);
            Kx.endEnter();
            KxCorner.draw(this);
            return;
        }
        Kx.text("Difficulty", dx + 16, y + 27, 14, 800, 0xFFFFFFFF);
        LockButtonWidget lock = null;
        for (ClickableWidget c : ws) if (c instanceof LockButtonWidget l) lock = l;
        float lockW = lock != null ? 54 : 0;
        String dv = diff != null ? KxHost.valueOf(diff) : (inWorld ? "" : "Set per world");
        float bw = Math.max(150, Kx.textW(dv, 13, 700) + 40);
        if (KxHost.btn("opt-diff", dv, dx + cw - 16 - lockW - bw, y + 15, bw, 44, false, KxHost.active(diff))) KxHost.press(diff);
        if (diff != null && KxHost.active(diff) && Kx.rightClickOn("opt-diff", dx + cw - 16 - lockW - bw, y + 15, bw, 44)) KxHost.press(diff, true);
        if (lock != null) {
            boolean locked = lock.isLocked();
            if (KxHost.btn("opt-lock", locked ? "Locked" : "Lock", dx + cw - 16 - 48, y + 15, 48, 44, false, lock.active))
                KxHost.press(lock);
            if (Kx.hover("opt-lock#t", dx + cw - 64, y + 15, 48, 44)) Kx.tip(locked ? "Difficulty is locked for this world" : "Lock the difficulty of this world", dx + cw - 64, y, false);
        }
        y += 74 + 16;
        grid(items, ws, x, y, cw, gap, rowH);
        Kx.endEnter();
        KxCorner.draw(this);
    }

    private void grid(List<String[]> items, List<ClickableWidget> ws, float x, float y, float cw, float gap, float rowH) {
        for (int i = 0; i < items.size(); i++) {
            String[] it = items.get(i);
            float bx = x + (i % 2) * (cw + gap), by = y + (i / 2) * (rowH + gap);
            if (it[0].equals("krovex")) {
                if (KxHost.btn("opt-krovex", "Krovex Menu", bx, by, cw, rowH, false, true)) KxHost.later(() -> client.setScreen(KxMenuScreen.open(this)));
                Kx.chip(com.krovex.client.gui.kx.KxBind.menuChip(), bx + cw / 2 + Kx.textW("Krovex Menu", 14, 700) / 2 + 10, by + rowH / 2 - 11);
                continue;
            }
            ClickableWidget b = KxHost.find(ws, it[0]);
            if (KxHost.btn("opt-" + it[0], it[1], bx, by, cw, rowH, false, KxHost.active(b))) KxHost.press(b);
        }
    }

    @Override
    protected void init() {
        super.init();
    }

    @Override public boolean mouseClicked(Click click, boolean doubled) { return KxHost.click(click); }
    @Override public boolean mouseReleased(Click click) { return KxHost.release(click); }
    @Override public boolean mouseScrolled(double x, double y, double h, double v) { return KxHost.scroll(v); }
    @Override public boolean mouseDragged(Click click, double dx, double dy) { return true; }
    @Override public boolean charTyped(CharInput input) { return KxHost.chars(input); }
    @Override public boolean keyPressed(KeyInput input) { return KxHost.key(input, this::close); }
}
