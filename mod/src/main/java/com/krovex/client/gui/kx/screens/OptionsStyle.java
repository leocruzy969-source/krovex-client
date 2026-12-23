package com.krovex.client.gui.kx.screens;

import com.krovex.client.gui.kx.Kx;
import com.krovex.client.gui.kx.KxPrefs;
import com.krovex.client.gui.kx.screens.pause.PauseStyle;
import com.krovex.client.gui.kx.screens.title.TitleStyle;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.option.OptionsScreen;
import net.minecraft.client.gui.widget.ClickableWidget;

/**
 * The title / pause look drop-down on the Options screens (Krovex KxOptionsScreen and Minecraft's own OptionsScreen).
 * It is the SAME switch as on the title screen ("Title: ...", {@link TitleStyle}) and the pause screen ("Pause: ...",
 * {@link PauseStyle}): Options opened from the title shows the title one, Options opened in a world the pause one.
 * Picking a look that changes which Options screen should show (Vanilla title = vanilla menus, or Custom menu turned
 * back on) swaps the open Options screen at once.
 */
public final class OptionsStyle {
    private OptionsStyle() {}

    private static final float LAYOUT = 900f;

    /** In a world: the pause switch; on the title side: the title switch. */
    private static boolean pause() { return MinecraftClient.getInstance().world != null; }

    public static float width() { return pause() ? PauseStyle.pickerW() : TitleStyle.pickerW(); }
    public static boolean isOpen() { return pause() ? PauseStyle.isOpen() : TitleStyle.pickerOpen(); }
    public static void close() { PauseStyle.close(); TitleStyle.closePicker(); }
    public static boolean coversGui(double gx, double gy) { return pause() ? PauseStyle.coversGui(gx, gy) : TitleStyle.coversGui(gx, gy); }

    private static String state() {
        KxPrefs p = KxPrefs.get();
        return p.customMenu + "/" + p.titleStyle + "/" + p.pauseStyle;
    }

    /**
     * Draws the switch with its top-left at ({@code x}, {@code y}) (36 high, list opens up when {@code up}), in a Kx
     * frame that takes input. {@code screen} = the open Options screen: swapped when the pick changes its look.
     */
    public static void draw(Screen screen, float x, float y, boolean up) {
        String before = state();
        if (pause()) PauseStyle.picker(x, y, up); else TitleStyle.picker(x, y, up);
        if (!before.equals(state())) sync(screen);
    }

    /** After a pick: show the Krovex or the vanilla Options screen, whichever the new setting asks for. */
    private static void sync(Screen screen) {
        MinecraftClient mc = MinecraftClient.getInstance();
        boolean krovex = KxSwap.menusOn();
        if (screen instanceof KxOptionsScreen k && !krovex) mc.send(() -> { if (mc.currentScreen == screen) mc.setScreen(k.vanilla()); });
        else if (screen.getClass() == OptionsScreen.class && krovex) {
            Screen parent = KxHost.parentOf(screen);
            // a fresh vanilla Options screen goes through KxSwap, which makes it the Krovex one
            mc.send(() -> { if (mc.currentScreen == screen) mc.setScreen(new OptionsScreen(parent, mc.options)); });
        }
    }

    // ------------------------------------------------------------------ Minecraft's own Options screen

    /**
     * Vanilla's Options screen gets the switch in the first free corner (bottom right, top right, bottom left, top
     * left) where it touches no button or text, so nothing of vanilla's is ever covered; its list opens over the screen
     * like on the vanilla pause screen.
     */
    public static void register() {
        ScreenEvents.AFTER_INIT.register((client, screen, w, h) -> {
            if (screen.getClass() != OptionsScreen.class) return;
            close();
            ScreenEvents.afterRender(screen).register((s, ctx, mx, my, delta) -> {
                ctx.createNewRootLayer();        // over vanilla's button text (see VanillaPauseHook)
                Kx.begin(ctx, mx, my, LAYOUT);
                try {
                    float[] at = freeCorner(s);
                    draw(s, at[0], at[1], at[2] > 0);
                } finally { Kx.end(); }
            });
            ScreenMouseEvents.allowMouseClick(screen).register((s, click) -> {
                boolean mine = coversGui(click.x(), click.y());
                if (!mine && isOpen()) { close(); return false; }
                if (mine) Kx.mousePressed(click.x(), click.y(), click.button());
                return !mine;
            });
            ScreenMouseEvents.allowMouseRelease(screen).register((s, click) -> {
                Kx.mouseReleased(click.x(), click.y(), click.button());
                return !coversGui(click.x(), click.y());
            });
            ScreenKeyboardEvents.allowKeyPress(screen).register((s, input) -> {
                if (input.key() == 256 && isOpen()) { close(); return false; }
                return true;
            });
        });
    }

    /** {x, y, up (1/0)} in design units of the current Kx frame. */
    private static float[] freeCorner(Screen s) {
        float pw = width(), ph = 36, W = Kx.W, H = Kx.H;
        float[][] tries = {{W - 40 - pw, H - 24 - ph, 1}, {W - 40 - pw, 24, 0}, {40, H - 24 - ph, 1}, {40, 24, 0}};
        float k = Kx.guiScale() / Kx.u;            // GUI px -> design units
        for (float[] t : tries) {
            boolean clear = true;
            for (ClickableWidget b : Screens.getButtons(s)) {
                if (!b.visible) continue;
                float bx = b.getX() * k, by = b.getY() * k, bw = b.getWidth() * k, bh = b.getHeight() * k;
                if (t[0] < bx + bw + 8 && t[0] + pw + 8 > bx && t[1] < by + bh + 8 && t[1] + ph + 8 > by) { clear = false; break; }
            }
            if (clear) return t;
        }
        return tries[0];
    }
}
