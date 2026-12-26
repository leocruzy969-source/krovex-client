package com.krovex.client.gui.kx.screens;

import com.krovex.client.features.EmotePoses;
import com.krovex.client.features.Emotes;
import com.krovex.client.gui.kx.Kx;
import com.krovex.client.gui.kx.KxPrefs;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.input.KeyInput;
import net.minecraft.client.util.InputUtil;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

/**
 * The emote wheel: hold the emote key (default Y), move the mouse toward an emote, release the key to play it.
 * A quick tap keeps the wheel open so an emote can be clicked instead. Esc (or the emote key again) closes it.
 * With more than 8 emotes there are two rings, the party dances stand in the four corners; the emote nearest to the
 * mouse is the picked one.
 * The game stays visible and keeps running (no blur, no pause). Nothing here touches the player: picking an emote
 * only calls Emotes.play, which changes how the model is drawn.
 */
public final class KxEmoteWheelScreen extends Screen {
    private static final float WIDE = 964;
    private final long openedAt = System.nanoTime();
    private boolean clickMode;          // the key was only tapped: stay open and wait for a click
    private boolean clicked;
    private boolean done;

    public KxEmoteWheelScreen() { super(Text.literal("Emotes")); }

    @Override
    public void render(DrawContext context, int mx, int my, float delta) {
        // a narrow window: everything a bit smaller, so that the outer cards stay inside (940 = both sides of them)
        var w = client.getWindow();
        float tall = WIDE * w.getFramebufferHeight() / Math.max(1, w.getFramebufferWidth()) * KxPrefs.get().menuScale / 100f;
        KxHost.render(this, context, mx, my, Math.max(900f, tall), this::ui);
    }

    @Override public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta) { }

    /** Is the emote key (keyboard key or mouse button) held right now? Asked from the window: bindings do not update under a screen. */
    private boolean keyDown() {
        if (client == null || Emotes.KEY == null) return false;
        InputUtil.Key bound = KeyBindingHelper.getBoundKeyOf(Emotes.KEY);
        int code = bound.getCode();
        if (code < 0) return false;
        try {
            if (bound.getCategory() == InputUtil.Type.KEYSYM) return InputUtil.isKeyPressed(client.getWindow(), code);
            if (bound.getCategory() == InputUtil.Type.MOUSE)
                return GLFW.glfwGetMouseButton(client.getWindow().getHandle(), code) == GLFW.GLFW_PRESS;
        } catch (RuntimeException ignored) { }
        return false;
    }

    private void ui() {
        float t = (System.nanoTime() - openedAt) / 1e9f;
        int n = Emotes.count();
        float cx = Kx.W / 2, cy = Kx.H / 2;
        // up to 8 emotes: one ring. More: the first 8 on the outer ring, the rest on an inner ring; past 15 the outer
        // ring takes 11 and the inner ring spreads out a little (narrower cards) so no two cards touch.
        int rings = Math.min(n, EmotePoses.FIRST_DANCE);
        int outer = rings > 19 ? 12 : rings > 15 ? 11 : Math.min(rings, 8), inner = rings - outer;
        boolean two = inner > 0, wide = rings > 15, wider = rings > 19;
        float hub = two ? 72 : 96;
        float[] px = new float[n], py = new float[n], pw = new float[n], ph = new float[n];
        for (int i = rings; i < n; i++) {                                 // dances: top left, top right, bottom left, bottom right
            int k = i - rings;
            pw[i] = 150;
            ph[i] = 52;
            px[i] = cx + (k % 2 == 0 ? -395 : 395);
            py[i] = cy + (k % 4 < 2 ? -262 : 262) + k / 4 * 60;
        }
        for (int i = 0; i < rings; i++) {
            boolean in = i >= outer;
            int k = in ? i - outer : i, count = in ? inner : outer;
            double a = -Math.PI / 2 + k * Math.PI * 2 / count;
            float rx = two ? (in ? (wider ? 228 : wide ? 215 : 190) : 390) : 215, ry = two ? (in ? (wider ? 174 : wide ? 165 : 150) : 300) : 176;
            pw[i] = two && in ? (wider ? 110 : wide ? 120 : 136) : 150;
            ph[i] = two && in ? 48 : two ? 52 : 56;
            px[i] = cx + (float) Math.cos(a) * rx;
            py[i] = cy + (float) Math.sin(a) * ry;
        }
        // the emote whose card is nearest to the mouse, once the mouse has left the middle
        float dx = Kx.mx - cx, dy = Kx.my - cy;
        float dist = (float) Math.sqrt(dx * dx + dy * dy);
        int sel = -1;
        if (dist > hub * .75f && Kx.mx >= 0) {
            float best = Float.MAX_VALUE;
            for (int i = 0; i < n; i++) {
                float ex = Kx.mx - px[i], ey = Kx.my - py[i], d = ex * ex + ey * ey;
                if (d < best) { best = d; sel = i; }
            }
        }

        Kx.enter(t, .16f, 0, .94f, cx, cy);
        Kx.rect(cx - hub, cy - hub, hub * 2, hub * 2, hub, 0xD9120A22);
        Kx.outline(cx - hub, cy - hub, hub * 2, hub * 2, hub, 1, 0x33FFFFFF);
        String title = sel >= 0 ? Emotes.NAMES[sel] : "Emotes";
        float ts = two ? 15 : 20;
        float titleW = Kx.textW(title, ts, 800);
        if (titleW > hub * 2 - 16) ts = Math.max(10, (float) Math.floor(ts * (hub * 2 - 16) / titleW));
        Kx.textC(Kx.fit(title, hub * 2 - 16, ts, 800), cx, cy - (two ? 16 : 22), ts, 800, 0xFFFFFFFF, Kx.Font.BODY);
        String doing = sel >= rings ? "dance" : "play";
        String hint = sel >= 0 ? (clickMode ? "Click to " : "Release to ") + doing : (clickMode ? "Click an emote" : "Move the mouse");
        Kx.textC(hint, cx, cy + (two ? 8 : 10), two ? 11 : 12, 600, 0xB3FFFFFF, Kx.Font.BODY);
        for (int i = 0; i < n; i++) {
            float x = px[i] - pw[i] / 2, y = py[i] - ph[i] / 2, cw = pw[i], ch = ph[i];
            float on = Kx.fade("emote-wheel-" + i, sel == i, .1f);
            Kx.rect(x, y, cw, ch, ch / 2, 0xD9120A22);
            if (on > 0) {
                Kx.pushAlpha(on);
                Kx.rect(x, y, cw, ch, ch / 2, Kx.on());
                Kx.popAlpha();
            }
            // a dance has a line in the theme's colour: others can join in
            Kx.outline(x, y, cw, ch, ch / 2, i >= rings ? 1.5f : 1, sel == i ? 0x80FFFFFF : i >= rings ? 0xB0C4B5FD : 0x33FFFFFF);
            float fs = two ? 14 : 15;
            float nameW = Kx.textW(Emotes.NAMES[i], fs, 700);
            if (nameW > cw - 18) fs = Math.max(10, (float) Math.floor(fs * (cw - 18) / nameW));   // long name: smaller, not cut
            while (fs > 9 && Kx.textW(Emotes.NAMES[i], fs, 700) > cw - 18) fs -= .5f;
            Kx.textC(Kx.fit(Emotes.NAMES[i], cw - 18, fs, 700), x + cw / 2, y + (ch - fs) / 2, fs, 700, 0xFFFFFFFF, Kx.Font.BODY);
        }
        Kx.endEnter();

        if (done) return;
        if (clicked) {
            clicked = false;
            if (sel >= 0) { finish(sel); return; }
            if (clickMode) { finish(-1); return; }                       // a click on the middle closes the wheel
        }
        if (!clickMode && !keyDown()) {
            if (sel >= 0) finish(sel);
            else if (t < .25f) clickMode = true;                         // a tap: keep it open for a click
            else finish(-1);
        }
    }

    private void finish(int emote) {
        if (done) return;
        done = true;
        if (client != null) client.setScreen(null);
        if (emote >= 0) Emotes.play(emote);
    }

    @Override
    public boolean mouseClicked(Click click, boolean doubled) {
        if (click.button() == 0) clicked = true;
        return true;
    }

    @Override public boolean mouseReleased(Click click) { return true; }
    @Override public boolean mouseDragged(Click click, double dx, double dy) { return true; }
    @Override public boolean mouseScrolled(double x, double y, double h, double v) { return true; }

    @Override
    public boolean keyPressed(KeyInput input) {
        if (input.key() == GLFW.GLFW_KEY_ESCAPE || (clickMode && Emotes.KEY != null && Emotes.KEY.matchesKey(input))) finish(-1);
        return true;
    }

    @Override public void close() { finish(-1); }
    @Override public boolean shouldPause() { return false; }
}
