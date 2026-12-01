package com.krovex.client.gui.kx.screens;

import com.krovex.client.KrovexClientMod;
import com.krovex.client.gui.kx.Kx;
import com.krovex.client.gui.kx.Kx.Pill;
import com.krovex.client.gui.kx.KxBind;
import com.krovex.client.gui.kx.KxPaint.Gradient;
import com.krovex.client.gui.kx.KxPrefs;
import com.krovex.client.gui.kx.KxProfiles;
import com.krovex.client.gui.kx.KxScreen;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.client.input.KeyInput;
import net.minecraft.text.Text;

/**
 * First-time setup (design/new-gui/Welcome.dc.html): shown once, on the first launch of this instance, before the
 * title screen (after the launch intro, which hands off into it). Steps: accent colour, sky, HUD profile, menu key,
 * "You are set". Every choice applies and saves at once. The "setup done" flag (ui-settings.json) is written when the
 * player finishes, presses Start playing or Skip setup; quitting mid-way saves no flag, so it comes back. Back goes to
 * the previous step; Escape on the first step = Skip.
 */
public final class KxWelcomeScreen extends KxScreen implements KxSwap.Custom {
    private int step;
    private long stepAt = System.nanoTime();

    public KxWelcomeScreen() {
        super(Text.literal("Krovex first-time setup"), null);
        layoutHeight = 900f;
    }

    /** The first-launch check used by the screen swap: setup not done yet on this instance. */
    public static boolean needed() { return !KxPrefs.get().setupDone; }

    @Override public Screen vanilla() { return new TitleScreen(); }
    @Override public boolean shouldPause() { return false; }

    private void done() {
        KxPrefs p = KxPrefs.get();
        p.setupDone = true;
        p.save();
        KxTitleScreen.revealAt = 0;
        client.setScreen(new KxTitleScreen());
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        super.render(context, mouseX, mouseY, delta);
        if (KxIntro.active()) KxIntro.render(context, mouseX, mouseY);
    }

    @Override
    public boolean mouseClicked(Click click, boolean doubled) {
        if (KxIntro.active()) { KxIntro.skip(); return true; }
        return super.mouseClicked(click, doubled);
    }

    @Override
    public boolean keyPressed(KeyInput input) {
        if (KxIntro.active()) { KxIntro.skip(); return true; }
        return super.keyPressed(input);
    }

    @Override
    protected boolean onEscape() {
        if (step == 0) done();                                  // Escape on step 1 = Skip setup
        else go(step - 1);
        return true;
    }

    @Override public void close() { }

    private void go(int s) { step = Math.clamp(s, 0, 4); stepAt = System.nanoTime(); KxBind.cancel(); }

    private float since() {
        long start = KxTitleScreen.revealAt != 0 ? KxTitleScreen.revealAt : openedAt;
        return (System.nanoTime() - start) / 1e9f;
    }

    @Override
    protected void drawBackdrop(DrawContext context, int mouseX, int mouseY, float delta) { }

    @Override
    protected void ui() {
        float W = Kx.W, H = Kx.H, t = since();
        KxPrefs p = KxPrefs.get();
        // background like the design (purple radial glows on deep violet)
        Kx.rectRaw(0, 0, W, H, 0, Kx.col(Kx.BG));
        Kx.blob(W * .18f, H * .12f, 900, 0, 0xFF7C3AED);
        Kx.blob(W * .88f, H * .2f, 800, 0, 0xCCC026D3);
        Kx.blob(W * .6f, H, 900, 0, 0xFF4338CA);
        Kx.blob(W / 2, H / 2, 420, 90, 0x59E879F9);
        float px = (W - 940) / 2, py = (H - 640) / 2;
        Kx.enter(t, .5f, 12, .97f, W / 2, H / 2);
        Kx.glass(px, py, 940, 640, 34, Kx.grad(160, 0x9928125A, 0xAD160934));
        // steps column
        float sx = px + 22, sy = py + 22;
        Kx.glass(sx, sy, 250, 640 - 44, 26);
        Kx.shadow(sx + 18, sy + 18, 44, 44, 16, 8, 20, 0x997C3AED);
        Kx.box(sx + 18, sy + 18, 44, 44, 16, Kx.gradStops(145, new int[] {Kx.L1, Kx.ACC, Kx.ACC3}, new double[] {0, .6, 1}), 0, 0);
        Kx.gloss(sx + 18, sy + 18, 44, 44, 16);
        Kx.textC("K", sx + 40, sy + 18 + 11, 20, 700, 0xFFFFFFFF, Kx.Font.HEAD);
        Kx.head("KROVEX", sx + 18 + 56, sy + 22, 15, 700, 0xFFFFFFFF);
        Kx.text("First-time setup", sx + 18 + 56, sy + 42, Kx.sz(13), 500, Kx.SUB);
        String[] names = {"Accent colour", "Sky", "HUD profile", "Menu key"};
        float ry = sy + 18 + 44 + 14;
        for (int i = 0; i < 4; i++) {
            String id = "ws-step-" + i;
            boolean over = Kx.hover(id, sx + 18, ry, 214, 46);
            if (step == i) Kx.box(sx + 18, ry, 214, 46, 14, Kx.navOn(), 0, 0);
            else if (Kx.fade(id + "#h", over, .15f) > 0) Kx.rect(sx + 18, ry, 214, 46, 14, 0x1AFFFFFF);
            float cw = Kx.chip(Integer.toString(i + 1), sx + 30, ry + 10);
            Kx.text(names[i], sx + 30 + cw + 12, ry + 15, 14, 700, 0xFFFFFFFF);
            if (Kx.area(id, sx + 18, ry, 214, 46)) go(i);
            ry += 46 + 6;
        }
        // content
        float cx = sx + 250 + 22, cw = px + 940 - 22 - cx, cy = sy;
        float st = (System.nanoTime() - stepAt) / 1e9f;
        Kx.enter(st, .5f, 12, .97f, cx + cw / 2, cy + 200);
        switch (step) {
            case 0 -> accents(cx, cy, cw, p);
            case 1 -> skies(cx, cy, cw);
            case 2 -> profiles(cx, cy, cw);
            case 3 -> menuKey(cx, cy, cw);
            default -> finished(cx, cy, cw, 640 - 44);
        }
        Kx.endEnter();
        if (step < 4) {
            float by = py + 640 - 22 - 52;
            Kx.pushAlpha(step == 0 ? .4f : 1);
            if (Kx.pill("ws-back", "Back", cx, by, 140, 52, Pill.GLASS, 16, step > 0)) go(step - 1);
            Kx.popAlpha();
            float skw = Kx.textW("Skip setup", 14, 700);
            boolean over = Kx.hover("ws-skip", cx + cw / 2 - skw / 2, by + 14, skw, 24);
            Kx.text("Skip setup", cx + cw / 2 - skw / 2, by + 18, 14, 700, over ? 0xFFFFFFFF : 0xFFE6DEFB);
            if (Kx.area("ws-skip", cx + cw / 2 - skw / 2, by + 14, skw, 24)) done();
            if (Kx.pill("ws-next", step == 3 ? "Finish" : "Next", cx + cw - 160, by, 160, 52, Pill.PRIMARY, 16, true)) go(step + 1);
        }
        Kx.endEnter();
        KxCorner.draw(this);
    }

    private static void title(String t, String sub, float x, float y) {
        Kx.head(t, x, y, 26, 500, 0xFFFFFFFF);
        Kx.text(sub, x, y + 38, Kx.sz(13), 500, Kx.SUB);
    }

    private void accents(float x, float y, float w, KxPrefs p) {
        title("Pick your colour", "It recolours every Krovex screen. Change it any time in Theme.", x, y);
        String[] n = {"Purple", "Pink", "Red", "Gold", "Green", "Blue"};
        int[] hues = {0, 55, 100, 140, 240, 320};
        int[] cols = {0xFF8B5CF6, 0xFFEC4899, 0xFFEF4444, 0xFFF59E0B, 0xFF22C55E, 0xFF3B82F6};
        float cw = (w - 24) / 3, gy = y + 38 + 18 + 18;
        for (int i = 0; i < 6; i++) {
            float bx = x + (i % 3) * (cw + 12), by = gy + (i / 3) * (130 + 12);
            boolean act = (p.theme.equals(KxPrefs.CUSTOM) ? p.hue : 0) == hues[i] && !Kx.mono();
            String id = "ws-acc-" + i;
            Kx.glass(bx, by, cw, 130, 22);
            Kx.outline(bx, by, cw, 130, 22, act ? 3 : 1, act ? 0xFFFFFFFF : 0x40FFFFFF);
            Kx.rectRaw(bx + cw / 2 - 26, by + 22, 52, 52, 26, cols[i]);            // the swatch shows that colour (never hue-shifted)
            Kx.outline(bx + cw / 2 - 26, by + 22, 52, 52, 26, 2, 0xFFFFFFFF);
            Kx.textC(n[i], bx + cw / 2, by + 22 + 52 + 14, 15, 800, 0xFFFFFFFF, Kx.Font.BODY);
            if (Kx.area(id, bx, by, cw, 130)) {
                if (hues[i] == 0) p.theme = KxPrefs.PURPLE; else { p.theme = KxPrefs.CUSTOM; p.hue = hues[i]; }
                p.save();
            }
        }
    }

    private void skies(float x, float y, float w) {
        title("Pick a sky", "A few favourites to start. All presets are in the Sky tab.", x, y);
        String[] n = {"Ribbon Sky", "Aurora Ribbons", "Golden Hour", "Synthwave", "Deep Ocean", "Vanilla (off)"};
        var store = KrovexClientMod.skyPresetStore();
        float cw = (w - 24) / 3, gy = y + 38 + 18 + 18;
        for (int i = 0; i < 6; i++) {
            float bx = x + (i % 3) * (cw + 12), by = gy + (i / 3) * (130 + 12);
            final String name = n[i];
            var preset = store == null ? null : store.all().stream().filter(s -> s.name().equals(name)).findFirst().orElse(null);
            boolean vanilla = name.startsWith("Vanilla");
            boolean act = store != null && (vanilla ? !store.enabled() : store.enabled() && preset != null && store.active().id().equals(preset.id()));
            Gradient g = com.krovex.client.gui.kx.menu.SkyCardsBridge.gradient(vanilla ? null : preset);
            Kx.rectRaw(bx, by, cw, 130, 22, g);
            Kx.gloss(bx, by, cw, 130, 22);
            Kx.outline(bx, by, cw, 130, 22, act ? 3 : 1, act ? 0xFFFFFFFF : 0x40FFFFFF);
            Kx.chip(name, bx + 10, by + 130 - 10 - 26, Kx.CHIP, 12);
            if (Kx.area("ws-sky-" + i, bx, by, cw, 130) && store != null) {
                if (vanilla) { store.setEnabled(false); store.save(); }
                else if (preset != null) { store.setActive(preset.id()); store.setEnabled(true); store.save(); }
            }
        }
    }

    private void profiles(float x, float y, float w) {
        title("Pick a HUD profile", "A ready-made HUD layout. Switch or make your own later.", x, y);
        String[][] n = {{"PvP", "Minimal HUD for fights"}, {"Survival", "Full info layout"}, {"Recording", "Clean screen for clips"}};
        float cw = (w - 24) / 3, gy = y + 38 + 18 + 18;
        for (int i = 0; i < 3; i++) {
            float bx = x + i * (cw + 12);
            boolean exists = KrovexClientMod.hudProfileStore().findByName(n[i][0]).isPresent();
            boolean act = KxProfiles.active().equals(n[i][0]);
            Kx.glass(bx, gy, cw, 200, 22);
            Kx.gloss(bx, gy, cw, 200, 22);
            Kx.outline(bx, gy, cw, 200, 22, act ? 3 : 1, act ? 0xFFFFFFFF : 0x40FFFFFF);
            Kx.head(n[i][0], bx + 18, gy + 200 - 18 - 18 - 30, 20, 500, 0xFFFFFFFF);
            Kx.text(n[i][1], bx + 18, gy + 200 - 18 - 18, Kx.sz(13), 500, Kx.SUB);
            if (exists && Kx.area("ws-prof-" + i, bx, gy, cw, 200)) KxProfiles.switchTo(n[i][0]);
        }
    }

    private void menuKey(float x, float y, float w) {
        title("Set your menu key", "This key opens and closes the Krovex menu in game.", x, y);
        float by = y + 38 + 18 + 18;
        Kx.glass(x, by, w, 96, 22);
        Kx.text("Menu key", x + 22, by + 30, 16, 800, 0xFFFFFFFF);
        Kx.text("Click the button, then press a key", x + 22, by + 52, Kx.sz(13), 500, Kx.SUB);
        var key = KrovexClientMod.KROVEX_MENU_KEY;
        boolean listening = KxBind.capturing(key);
        String label = listening ? "Press a key…" : KxBind.name(key);
        float kw = Math.max(180, Kx.textW(label, 15, 700) + 40);
        Kx.box(x + w - 22 - kw, by + 22, kw, 52, 16, listening ? Kx.navOn() : Kx.solid(0x1AFFFFFF), 1, 0x66FFFFFF);
        Kx.textC(label, x + w - 22 - kw / 2, by + 22 + 18, 15, 700, 0xFFFFFFFF, Kx.Font.BODY);
        if (Kx.area("ws-key", x + w - 22 - kw, by + 22, kw, 52)) KxBind.start(key, "Menu key");
    }

    private void finished(float x, float y, float w, float h) {
        var store = KrovexClientMod.skyPresetStore();
        String sky = store == null || !store.enabled() ? "Vanilla" : store.active().name();
        String summary = sky + " sky · " + KxProfiles.active() + " profile · menu on " + KxBind.name(KrovexClientMod.KROVEX_MENU_KEY);
        float cy = y + h / 2 - 70;
        Kx.textC("You are set", x + w / 2, cy, 32, 500, 0xFFFFFFFF, Kx.Font.HEAD);
        Kx.textC(summary, x + w / 2, cy + 50, Kx.sz(15), 500, Kx.SUB, Kx.Font.BODY);
        if (Kx.pill("ws-start", "Start playing", x + w / 2 - 120, cy + 50 + 34, 240, 52, Pill.PRIMARY, 16, true)) done();
    }
}
