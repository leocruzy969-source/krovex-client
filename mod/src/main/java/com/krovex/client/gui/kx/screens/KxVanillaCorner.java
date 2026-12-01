package com.krovex.client.gui.kx.screens;

import com.krovex.client.gui.kx.Kx;
import com.krovex.client.gui.kx.KxPrefs;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.minecraft.client.gui.screen.Screen;

import java.util.Set;

/**
 * With Custom menu OFF, the vanilla screens that have a Krovex version still show the Custom menu corner switch so it
 * can be turned back on (Title.dc.html's vanilla variant). Clicks on the switch never reach the vanilla screen below.
 */
public final class KxVanillaCorner {
    private KxVanillaCorner() {}

    private static final Set<Class<? extends Screen>> SCREENS = new java.util.HashSet<>();

    public static void add(Class<? extends Screen> type) { SCREENS.add(type); }

    private static float[] rect = new float[4];

    public static void register() {
        ScreenEvents.AFTER_INIT.register((client, screen, w, h) -> {
            if (KxPrefs.get().customMenu || !SCREENS.contains(screen.getClass())) return;
            ScreenEvents.afterRender(screen).register((s, ctx, mx, my, delta) -> {
                Kx.begin(ctx, mx, my, 810f);
                try { KxCorner.draw(s); }
                finally { Kx.end(); }
                rect = cornerRect();
            });
            ScreenMouseEvents.allowMouseClick(screen).register((s, click) -> {
                if (!inside(click.x(), click.y())) return true;
                Kx.mousePressed(click.x(), click.y(), click.button());
                return false;
            });
            ScreenMouseEvents.allowMouseRelease(screen).register((s, click) -> {
                Kx.mouseReleased(click.x(), click.y(), click.button());
                return !inside(click.x(), click.y());
            });
        });
    }

    private static float[] cornerRect() {
        float w = 360, h = 56;
        return new float[] {Kx.W - 40 - w, Kx.H - 14 - h, w, h};
    }

    private static boolean inside(double gx, double gy) {
        float x = (float) (gx * Kx.guiScale() / Kx.u), y = (float) (gy * Kx.guiScale() / Kx.u);
        return x >= rect[0] && y >= rect[1] && x < rect[0] + rect[2] && y < rect[1] + rect[3];
    }
}
