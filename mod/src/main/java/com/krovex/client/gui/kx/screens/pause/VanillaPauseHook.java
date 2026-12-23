package com.krovex.client.gui.kx.screens.pause;

import com.krovex.client.gui.kx.Kx;
import com.krovex.client.gui.kx.screens.KxSocialScreen;
import com.krovex.client.gui.kx.screens.title.TitleStyle;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.minecraft.client.gui.screen.GameMenuScreen;

/**
 * Minecraft's own pause screen (pause style "Vanilla", or Custom menu off) gets the "Pause:" drop-down in the
 * bottom-right corner so the Krovex looks are one click away, and Social in the top-right one. Not on the F3+Esc pause
 * (no menu). Clicks on them never reach the vanilla buttons.
 */
public final class VanillaPauseHook {
    private VanillaPauseHook() {}

    private static final float LAYOUT = 900f;

    public static void register() {
        ScreenEvents.AFTER_INIT.register((client, screen, w, h) -> {
            if (screen.getClass() != GameMenuScreen.class || !((GameMenuScreen) screen).shouldShowMenu()) return;
            PauseStyle.close();
            ScreenEvents.afterRender(screen).register((s, ctx, mx, my, delta) -> {
                // a new layer over everything vanilla drew: otherwise vanilla's button text (drawn after the shapes of its
                // layer) can show through the open list, e.g. in a narrow window where the list reaches the buttons
                ctx.createNewRootLayer();
                Kx.begin(ctx, mx, my, LAYOUT);
                try {
                    TitleStyle.social(s);
                    PauseStyle.draw();
                }
                finally { Kx.end(); }
            });
            ScreenMouseEvents.allowMouseClick(screen).register((s, click) -> {
                if (KxSocialScreen.justLeft()) return false;
                boolean mine = covers(click.x(), click.y());
                // a press outside the open list only closes it (see VanillaTitleHook: no press leaks into the next screen)
                if (!mine && PauseStyle.isOpen()) { PauseStyle.close(); return false; }
                if (mine) Kx.mousePressed(click.x(), click.y(), click.button());
                return !mine;
            });
            ScreenMouseEvents.allowMouseRelease(screen).register((s, click) -> {
                Kx.mouseReleased(click.x(), click.y(), click.button());
                return !covers(click.x(), click.y());
            });
            ScreenKeyboardEvents.allowKeyPress(screen).register((s, input) -> {
                if (input.key() == 256 && KxSocialScreen.justLeft()) return false;
                if (input.key() == 256 && PauseStyle.isOpen()) { PauseStyle.close(); return false; }
                return true;
            });
        });
    }

    /** Is the GUI point on the switch, its open list or Social? */
    private static boolean covers(double gx, double gy) {
        return PauseStyle.coversGui(gx, gy) || TitleStyle.socialCoversGui(gx, gy);
    }
}
