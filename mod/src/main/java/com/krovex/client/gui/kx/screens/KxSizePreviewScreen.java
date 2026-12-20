package com.krovex.client.gui.kx.screens;

import com.krovex.client.KrovexClientMod;
import com.krovex.client.features.CombatVisuals;
import com.krovex.client.gui.kx.Kx;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.input.CharInput;
import net.minecraft.client.input.KeyInput;
import net.minecraft.text.Text;

/**
 * Live size preview for Shield Size and Totem Size: the menu gets out of the way, the real game stays visible (no blur,
 * no pause), your first-person hands show a shield (off hand) or totems (both hands) and a small panel top right holds
 * the sliders. Moving a slider resizes the item in your hand at once. Totem: "Test pop" plays the totem animation at the
 * pop size. The items are a picture only: your inventory is never touched. Esc / Done goes back to the module page.
 */
public final class KxSizePreviewScreen extends Screen {
    private final Screen back;
    private final String id;
    private final boolean popOnOpen;
    private final long openedAt = System.nanoTime();
    private net.minecraft.client.option.Perspective wasView;     // your F5 view, put back on close

    public KxSizePreviewScreen(Screen back, String id, boolean popOnOpen) {
        super(Text.literal(CombatVisuals.SHIELD.equals(id) ? "Shield size" : "Totem size"));
        this.back = back;
        this.id = id;
        this.popOnOpen = popOnOpen;
    }

    @Override
    protected void init() {
        com.krovex.client.features.Stage.end(client);
        if (wasView == null) wasView = client.options.getPerspective();
        client.options.setPerspective(net.minecraft.client.option.Perspective.FIRST_PERSON);     // the size is about your hands
        CombatVisuals.preview = id;
        if (popOnOpen && System.nanoTime() - openedAt < 1_000_000_000L) CombatVisuals.testPop();
    }

    @Override
    public void render(DrawContext context, int mx, int my, float delta) {
        KxHost.render(this, context, mx, my, 900f, this::ui);
    }

    @Override public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta) { }

    private void ui() {
        float t = (System.nanoTime() - openedAt) / 1e9f;
        boolean shield = CombatVisuals.SHIELD.equals(id);
        float pw = 440, ph = shield ? 250 : 320, px = Kx.W - pw - 28, py = Kx.H * .16f, pad = 22;
        Kx.enter(t, .3f, 8, .98f, px + pw / 2, py + ph / 2);
        Kx.rect(px, py, pw, ph, 18, 0xE6120A22);
        Kx.outline(px, py, pw, ph, 18, 1, 0x33FFFFFF);
        float x = px + pad, y = py + pad, w = pw - pad * 2;
        Kx.text(shield ? "SHIELD SIZE" : "TOTEM SIZE", x, y + 14, 13, 800, 0xB3FFFFFF);
        Kx.text("Esc to go back", x + w - Kx.textW("Esc to go back", 11, 600), y + 14, 11, 600, 0x80FFFFFF);
        y += 30;
        var state = KrovexClientMod.moduleStateStore().stateFor(id);
        if (shield) {
            y = row(state, "Shield size", "size", .2f, 1.5f, .7f, x, y, w);
            float half = (w - 10) / 2;
            boolean blocking = CombatVisuals.previewBlocking;
            if (KxHost.btn("sp-hold", "Holding", x, y, half, 42, !blocking, true)) CombatVisuals.previewBlocking = false;
            if (KxHost.btn("sp-block", "Shielding", x + half + 10, y, half, 42, blocking, true)) CombatVisuals.previewBlocking = true;
            y += 42 + 14;
        } else {
            y = row(state, "In your hand", "held", .2f, 1.5f, 1f, x, y, w);
            y = row(state, "Pop size", "size", .1f, 1.5f, .5f, x, y, w);
            if (KxHost.btn("sp-pop", "Test pop", x, y, w, 42, false, true)) CombatVisuals.testPop();
            y += 42 + 14;
        }
        if (KxHost.btn("sp-done", "Done", x, y, w, 42, true, true)) close();
        Kx.endEnter();
    }

    /** One labelled slider bound to a module value; returns the y below it. */
    private static float row(com.krovex.client.modules.ModuleState state, String label, String key, float min, float max, float def,
                             float x, float y, float w) {
        float v = (float) state.value(key, def);
        String pct = Math.round(v * 100) + "%" + (Math.abs(v - 1) < .01f ? " (vanilla)" : "");
        Kx.text(label, x, y + 14, 14, 700, 0xFFFFFFFF);
        Kx.text(pct, x + w - Kx.textW(pct, 14, 700), y + 14, 14, 700, 0xFFFFFFFF);
        float nv = Kx.slider("sp-" + key, x, y + 24, w, 32, min, max, .05f, v);
        if (nv != v) {
            state.setValue(key, nv);
            KrovexClientMod.moduleStateStore().save();
        }
        return y + 24 + 32 + 14;
    }

    @Override
    public void removed() {
        CombatVisuals.preview = null;
        CombatVisuals.previewBlocking = false;
        if (wasView != null) client.options.setPerspective(wasView);
        wasView = null;
    }

    @Override public void close() { if (client != null) client.setScreen(back); }
    @Override public boolean mouseClicked(Click click, boolean doubled) { return KxHost.click(click); }
    @Override public boolean mouseReleased(Click click) { return KxHost.release(click); }
    @Override public boolean mouseScrolled(double x, double y, double h, double v) { return KxHost.scroll(v); }
    @Override public boolean mouseDragged(Click click, double dx, double dy) { return true; }
    @Override public boolean charTyped(CharInput input) { return KxHost.chars(input); }
    @Override public boolean keyPressed(KeyInput input) { return KxHost.key(input, this::close); }
    @Override public boolean shouldPause() { return false; }
}
