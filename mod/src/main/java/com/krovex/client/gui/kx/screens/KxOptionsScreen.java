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
        if (KxSceneLook.on()) { sceneUi(t); return; }      // Title: Scene has its own layout; classic stays as below
        boolean inWorld = client.world != null;
        if (inWorld) {                                   // over a world: its blurred picture under the design's veil
            Kx.rect(0, 0, Kx.W, Kx.H, 0, 0xCC12072B);
            Kx.blob(Kx.W / 2, Kx.H / 2 - 40, 420, 90, 0x59E879F9);
        } else KxHost.background(.45f);
        List<ClickableWidget> ws = KxHost.widgets(this);
        List<String[]> items = new ArrayList<>();
        items.addAll(Arrays.asList(BUTTONS));          // fixed order: a missing vanilla button shows greyed out, nothing shifts
        items.add(new String[] {"krovex", "Krovex Menu"});
        float pw = Math.max(320, Math.min(960, Kx.W - 48)), px = (Kx.W - pw) / 2;   // a narrow window: Done stays on screen
        float pad = 26, gap = 12, rowH = 52;
        int rows = (items.size() + 1) / 2;
        float ph = pad + 54 + 16 + 74 + 16 + rows * (rowH + gap) - gap + pad;
        float py = Math.max(8, (Kx.H - ph) / 2 - 20);   // centred at every Menu size (was stuck at 140 from the top)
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
        Kx.textBox("FOV", x + 16, y + 13.5f, 14, 800, 0xFFFFFFFF);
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
            Kx.textBox("Online", dx + 16, y + 30, 14, 800, 0xFFFFFFFF);
            if (KxHost.btn("opt-online", "Online...", dx + cw - 16 - 150, y + 15, 150, 44, false, KxHost.active(online))) KxHost.press(online);
            y += 74 + 16;
            grid(items, ws, x, y, cw, gap, rowH);
            Kx.endEnter();
            styleSwitch();
            return;
        }
        Kx.textBox("Difficulty", dx + 16, y + 30, 14, 800, 0xFFFFFFFF);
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
        styleSwitch();
    }

    /** The title / pause look switch (OptionsStyle), bottom right like on the pause screen, clear of the panel. */
    private void styleSwitch() {
        OptionsStyle.draw(this, Kx.W - 40 - OptionsStyle.width(), Kx.H - 24 - 36, true);
    }

    // ------------------------------------------------------------------ Title: Scene layout

    /** The settings in groups: {translation key, title, line, icon}. "krovex" = the Krovex menu. */
    private static final String[][][] GROUPS = {
            {{"options.video", "Video Settings", "Graphics, distance and frame rate", KxSceneLook.IC_VIDEO},
                    {"options.sounds", "Music & Sounds", "Volume for each kind of sound", KxSceneLook.IC_SOUND},
                    {"options.resourcepack", "Resource Packs", "Change how blocks and items look", KxSceneLook.IC_PACKS}},
            {{"options.controls", "Controls", "Keys, mouse and sensitivity", KxSceneLook.IC_CONTROLS},
                    {"options.chat", "Chat Settings", "Chat look, filters and links", KxSceneLook.IC_CHAT},
                    {"options.language", "Language", "The language of the game", KxSceneLook.IC_LANG}},
            {{"options.skinCustomisation", "Skin Customization", "Skin parts and main hand", KxSceneLook.IC_SKIN},
                    {"options.accessibility", "Accessibility", "Text, motion and contrast", KxSceneLook.IC_ACCESS},
                    {"krovex", "Krovex Menu", "Mods, HUD and themes", KxSceneLook.IC_MENU}}};
    private static final String[] GROUP_NAMES = {"Display & sound", "Controls & chat", "You & Krovex"};

    /**
     * Scene look: the landscape (or the blurred world) behind, back arrow and title top left, Done top right; FOV and
     * Difficulty first, then every setting as a card with an icon and a line saying what is in it, in three groups;
     * Telemetry and Credits as small buttons at the end. Scrolls when the window is short.
     */
    private void sceneUi(float t) {
        float W = Kx.W, H = Kx.H, M = KxSceneLook.M;
        boolean inWorld = client.world != null;
        if (inWorld) Kx.rect(0, 0, W, H, 0, 0xB80A0618);           // over a world: its blurred picture, darker
        else KxHost.background(.55f);
        List<ClickableWidget> ws = KxHost.widgets(this);
        ClickableWidget done = KxHost.find(ws, "gui.done");
        Runnable finish = () -> { if (done != null) KxHost.press(done); else KxHost.later(this::close); };

        float cw = Math.min(1080, W - 2 * M), x0 = (W - cw) / 2;
        if (KxSceneLook.top("opt-back", "Options", "Minecraft settings", x0, t)) finish.run();
        Kx.enter(t, .5f, 10, .98f, x0 + cw - 65, M + 26);
        if (KxSceneLook.action("opt-scene-done", "Done", null, x0 + cw - 130, M + 3, 130, 46, true, false, true)) finish.run();
        Kx.endEnter();
        // the title / pause look switch in the top bar, left of Done (the list below scrolls under it otherwise)
        OptionsStyle.draw(this, x0 + cw - 130 - 12 - OptionsStyle.width(), M + 3 + 5, false);

        int cols = cw >= 760 ? 3 : 1;
        float gap = 12, tileH = 74, quickH = 86, groupGap = 26, labelH = 26;
        int rows = (3 + cols - 1) / cols;
        float groupH = labelH + rows * tileH + (rows - 1) * gap;
        float footH = 46;
        float contentH = quickH + groupGap + 3 * groupH + 2 * groupGap + groupGap + footH + 8;
        float y0 = KxSceneLook.TOP, viewH = H - y0 - 20;
        Kx.enter(t, .55f, 12, .98f, x0 + cw / 2, y0 + viewH / 2);
        float off = Kx.beginScroll("opt-scene", x0 - 12, y0, cw + 24, viewH, contentH);
        float y = y0 - off;

        // ---------------- FOV + Difficulty
        float half = (cw - 16) / 2;
        sceneFov(x0, y, half, quickH);
        sceneDifficulty(ws, x0 + half + 16, y, half, quickH, inWorld);
        y += quickH + groupGap;

        // ---------------- the groups
        float tw = (cw - (cols - 1) * gap) / cols;
        for (int g = 0; g < GROUPS.length; g++) {
            KxSceneLook.label(GROUP_NAMES[g], x0 + 4, y + 4);
            float ty = y + labelH;
            for (int i = 0; i < GROUPS[g].length; i++) {
                String[] it = GROUPS[g][i];
                float tx = x0 + (i % cols) * (tw + gap), yy = ty + (i / cols) * (tileH + gap);
                if (it[0].equals("krovex")) {
                    String line = it[2] + " · " + com.krovex.client.gui.kx.KxBind.menuChip();
                    if (KxSceneLook.tile("opt-scene-krovex", it[1], line, it[3], tx, yy, tw, tileH, false, true))
                        KxHost.later(() -> client.setScreen(KxMenuScreen.open(this)));
                    continue;
                }
                ClickableWidget b = KxHost.find(ws, it[0]);
                if (KxSceneLook.tile("opt-scene-" + it[0], it[1], it[2], it[3], tx, yy, tw, tileH, false, KxHost.active(b))) KxHost.press(b);
            }
            y += groupH + groupGap;
        }

        // ---------------- the small ones
        ClickableWidget tele = KxHost.find(ws, "options.telemetry"), credits = KxHost.find(ws, "options.credits_and_attribution");
        float fw = Math.min(240, (cw - gap) / 2), fx = x0 + (cw - 2 * fw - gap) / 2;
        if (KxSceneLook.action("opt-scene-telemetry", "Telemetry Data", null, fx, y, fw, footH, false, false, KxHost.active(tele))) KxHost.press(tele);
        if (KxSceneLook.action("opt-scene-credits", "Credits & Attribution", null, fx + fw + gap, y, fw, footH, false, false, KxHost.active(credits))) KxHost.press(credits);
        Kx.endScroll();
        Kx.endEnter();
    }

    private void sceneFov(float x, float y, float w, float h) {
        KxSceneLook.card(x, y, w, h, 18);
        Kx.box(x + 14, y + 14, 34, 34, 10, Kx.solid(0x29FFFFFF), 0, 0);
        Kx.icon(KxSceneLook.IC_FOV, x + 14 + 8, y + 14 + 8, 18, 2f, 0xFFFFFFFF);
        Kx.text("Field of view", x + 60, y + 16, Kx.sz(15), 800, 0xFFFFFFFF);
        int fov = opts.getFov().getValue();
        String fovText = fov == 70 ? "Normal" : fov == 110 ? "Quake Pro" : String.valueOf(fov);
        Kx.chip(fovText, x + w - 16 - Kx.chipW(fovText, 11), y + 16);
        float nf = Kx.slider("opt-scene-fov", x + 60, y + 48, w - 60 - 16, 24, 30, 110, 1, fov);
        if (Math.round(nf) != fov) opts.getFov().setValue(Math.round(nf));
    }

    private void sceneDifficulty(List<ClickableWidget> ws, float x, float y, float w, float h, boolean inWorld) {
        KxSceneLook.card(x, y, w, h, 18);
        Kx.box(x + 14, y + (h - 34) / 2, 34, 34, 10, Kx.solid(0x29FFFFFF), 0, 0);
        Kx.icon(KxSceneLook.IC_SHIELD, x + 14 + 8, y + (h - 34) / 2 + 8, 18, 2f, 0xFFFFFFFF);
        ClickableWidget diff = KxHost.find(ws, "options.difficulty");
        // vanilla puts "Online..." here when no world is loaded (as in the classic layout)
        ClickableWidget online = diff == null ? KxHost.find(ws, "options.online") : null;
        float bh = 44, by = y + (h - bh) / 2;
        if (online != null) {
            Kx.text("Online", x + 60, y + (h - Kx.sz(15)) / 2, Kx.sz(15), 800, 0xFFFFFFFF);
            float bw = Math.min(150, w - 60 - Kx.textW("Online", Kx.sz(15), 800) - 16 - 16);
            if (KxSceneLook.action("opt-scene-online", "Online...", null, x + w - 16 - bw, by, bw, bh, false, false, KxHost.active(online))) KxHost.press(online);
            return;
        }
        String label = "Difficulty";
        Kx.text(label, x + 60, y + (h - Kx.sz(15)) / 2, Kx.sz(15), 800, 0xFFFFFFFF);
        LockButtonWidget lock = null;
        for (ClickableWidget c : ws) if (c instanceof LockButtonWidget l) lock = l;
        float lockW = lock != null ? 44 + 8 : 0;
        String dv = diff != null ? KxHost.valueOf(diff) : (inWorld ? "" : "Set per world");
        float room = w - 60 - Kx.textW(label, Kx.sz(15), 800) - 16 - 16 - lockW;
        float bw = Math.min(room, Math.max(130, Kx.textW(dv, Kx.sz(14), 700) + 40));
        float bx = x + w - 16 - lockW - bw;
        if (KxSceneLook.action("opt-scene-diff", dv, null, bx, by, bw, bh, false, false, KxHost.active(diff))) KxHost.press(diff);
        if (diff != null && KxHost.active(diff) && Kx.rightClickOn("opt-scene-diff", bx, by, bw, bh)) KxHost.press(diff, true);
        if (lock != null) {
            boolean locked = lock.isLocked();
            float lx = x + w - 16 - 44;
            if (KxSceneLook.action("opt-scene-lock", "", null, lx, by, 44, bh, false, false, lock.active)) KxHost.press(lock);
            Kx.icon(locked ? "M7 11V8a5 5 0 0 1 10 0v3M5 11h14v10H5z" : "M7 11V8a5 5 0 0 1 9.5-2M5 11h14v10H5z", lx + 13, by + 13, 18, 2f, 0xFFFFFFFF);
            if (Kx.hover("opt-scene-lock#t", lx, by, 44, bh)) Kx.tip(locked ? "Difficulty is locked for this world" : "Lock the difficulty of this world", lx, by - 30, false);
        }
    }

    private void grid(List<String[]> items, List<ClickableWidget> ws, float x, float y, float cw, float gap, float rowH) {
        for (int i = 0; i < items.size(); i++) {
            String[] it = items.get(i);
            float bx = x + (i % 2) * (cw + gap), by = y + (i / 2) * (rowH + gap);
            if (it[0].equals("krovex")) {
                // label and key chip centred together (the chip used to hang off a centred label, ~36 right of centre)
                if (KxHost.btn("opt-krovex", "", bx, by, cw, rowH, false, true)) KxHost.later(() -> client.setScreen(KxMenuScreen.open(this)));
                String key = com.krovex.client.gui.kx.KxBind.menuChip();
                float ts = Kx.sz(14), lw = Kx.textW("Krovex Menu", ts, 700), gx = bx + (cw - lw - 10 - Kx.chipW(key, 11)) / 2;
                Kx.textBox("Krovex Menu", gx, by + (rowH - ts) / 2, ts, 700, 0xFFFFFFFF);
                Kx.chip(key, gx + lw + 10, by + (rowH - (Kx.sz(11) + 10)) / 2);
                continue;
            }
            ClickableWidget b = KxHost.find(ws, it[0]);
            if (KxHost.btn("opt-" + it[0], it[1], bx, by, cw, rowH, false, KxHost.active(b))) KxHost.press(b);
        }
    }

    @Override
    protected void init() {
        super.init();
        OptionsStyle.close();
    }

    @Override public boolean mouseClicked(Click click, boolean doubled) { return KxHost.click(click); }
    @Override public boolean mouseReleased(Click click) { return KxHost.release(click); }
    @Override public boolean mouseScrolled(double x, double y, double h, double v) { return KxHost.scroll(v); }
    @Override public boolean mouseDragged(Click click, double dx, double dy) { return true; }
    @Override public boolean charTyped(CharInput input) { return KxHost.chars(input); }
    @Override public boolean keyPressed(KeyInput input) {
        if (input.key() == 256 && OptionsStyle.isOpen()) { OptionsStyle.close(); return true; }
        return KxHost.key(input, this::close);
    }
}
