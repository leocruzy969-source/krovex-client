package com.krovex.client.gui.kx.screens.title;

import com.krovex.client.gui.deck.KrovexToast;
import com.krovex.client.gui.kx.Kx;
import com.krovex.client.gui.kx.screens.KxIntro;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.minecraft.client.gui.screen.TitleScreen;

/**
 * Minecraft's own title screen (title style "Vanilla", or Custom menu off), plus (1) the launch intro, which hands
 * off into whichever title is shown, and (2) the title switch, Social, Skins, Customize and the player card in the top-right
 * corner, in the same places as on the Krovex titles ({@link TitleStyle#corner}; picking a Krovex title turns Custom menu back
 * on when it was off). Clicks on them never reach the vanilla buttons. Also gives every title and pause menu the click on a friend's
 * message ({@link KrovexToast}).
 */
public final class VanillaTitleHook {
    private VanillaTitleHook() {}

    private static final float LAYOUT = 900f;

    public static void register() {
        ScreenEvents.AFTER_INIT.register((client, screen, w, h) -> {
            if (KrovexToast.on(screen)) ScreenMouseEvents.allowMouseClick(screen).register((s, click) ->
                    KxIntro.active() || click.button() != 0 || !KrovexToast.click());
            if (KrovexToast.on(screen)) KrovexToast.warm();
            if (screen.getClass() != TitleScreen.class) return;
            TitleStyle.closePicker();
            ScreenEvents.afterRender(screen).register((s, ctx, mx, my, delta) -> {
                if (!active()) {
                    if (KxIntro.active()) KxIntro.render(ctx, mx, my);
                    return;
                }
                // a new layer over everything vanilla drew: otherwise vanilla's button text (drawn after the shapes of its
                // layer) can show through the open list, e.g. in a narrow window where the list reaches the buttons
                ctx.createNewRootLayer();
                Kx.begin(ctx, mx, my, LAYOUT);
                try { TitleStyle.corner(s); }
                finally { Kx.end(); }
                if (KxIntro.active()) KxIntro.render(ctx, mx, my);
            });
            ScreenMouseEvents.allowMouseClick(screen).register((s, click) -> {
                if (KxIntro.active()) { KxIntro.skip(); return false; }
                if (!active()) return true;
                boolean mine = covers(click.x(), click.y());
                // a press outside the open list only closes it: a vanilla button pressed now would open a Krovex
                // screen that still holds this press as pending and click whatever is under the mouse there
                if (!mine && TitleStyle.pickerOpen()) { TitleStyle.closePicker(); return false; }
                if (mine) Kx.mousePressed(click.x(), click.y(), click.button());
                return !mine;
            });
            ScreenMouseEvents.allowMouseRelease(screen).register((s, click) -> {
                if (!active()) return true;
                Kx.mouseReleased(click.x(), click.y(), click.button());
                return !covers(click.x(), click.y());
            });
            ScreenKeyboardEvents.allowKeyPress(screen).register((s, input) -> {
                if (KxIntro.active()) { KxIntro.skip(); return false; }
                if (active() && input.key() == 256 && TitleStyle.pickerOpen()) { TitleStyle.closePicker(); return false; }
                return true;
            });
        });
    }

    /**
     * The switch always shows on the vanilla title: with Custom menu on (Vanilla picked as the title look) and with it
     * off, where it replaced the Custom menu corner switch as the way back to a Krovex title.
     */
    private static boolean active() { return true; }

    /** Is the GUI point on one of the corner buttons (or the switch's open list)? */
    private static boolean covers(double gx, double gy) {
        return TitleStyle.cornerCoversGui(gx, gy);
    }
}
