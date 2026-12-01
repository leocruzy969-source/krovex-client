package com.krovex.client.gui.kx.screens;

import com.krovex.client.gui.kx.Kx;
import com.krovex.client.gui.kx.KxPrefs;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;

/**
 * The "Custom menu" switch in the bottom-right corner of every custom screen (the same setting as Settings > General).
 * Turning it off swaps the current screen for its vanilla version at once; the vanilla screens show the same switch
 * through KxVanillaCorner so it can be turned back on.
 */
public final class KxCorner {
    private KxCorner() {}

    /** Draws the corner switch (glass row, right 40, bottom 14). {@code current} is the custom screen being shown. */
    public static void draw(Screen current) {
        KxPrefs p = KxPrefs.get();
        boolean on = p.customMenu;
        String sub = on ? "On for every screen. Turn off for vanilla." : "Off. Showing the vanilla screens.";
        float w = 16 + Math.max(Kx.textW("Custom menu", 13, 800), Kx.textW(sub, 12, 500)) + 14 + 56 + 12, h = 56;
        float x = Kx.W - 40 - w, y = Kx.H - 14 - h;
        Kx.glass(x, y, w, h, 20, Kx.grad(160, 0xE628125A, 0xF0160934));
        Kx.text("Custom menu", x + 16, y + 12, 13, 800, 0xFFFFFFFF);
        Kx.text(sub, x + 16, y + 30, 12, 500, 0xFFE6DEFB);
        boolean nv = Kx.toggle("corner-custom", x + w - 12 - 56, y + 6, on);
        if (nv != on) set(nv, current);
    }

    /** Changes Custom menu everywhere and swaps the screen that is open now. */
    public static void set(boolean on, Screen current) {
        long t0 = System.nanoTime();
        KxPrefs p = KxPrefs.get();
        p.customMenu = on;
        p.save();
        MinecraftClient mc = MinecraftClient.getInstance();
        try { swapNow(on, current, mc); }
        finally {
            org.slf4j.LoggerFactory.getLogger("krovex-client").info("Custom menu {} switch: {} ms ({})", on ? "on" : "off",
                    String.format(java.util.Locale.ROOT, "%.1f", (System.nanoTime() - t0) / 1e6), current == null ? "none" : current.getClass().getSimpleName());
        }
    }

    private static void swapNow(boolean on, Screen current, MinecraftClient mc) {
        // one-frame swap: only screens that have a Krovex version are replaced; skinned screens (KxSkin) just stop or
        // start painting, nothing is rebuilt
        if (!on && current instanceof KxSwap.Custom c) mc.setScreen(c.vanilla());
        else if (on && current != null) {
            Screen next = KxSwap.swap(current);
            if (next != current) mc.setScreen(next);
        }
    }
}
