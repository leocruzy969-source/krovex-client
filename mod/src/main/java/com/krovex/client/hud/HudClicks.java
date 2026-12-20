package com.krovex.client.hud;

import java.awt.Rectangle;
import java.util.ArrayList;
import java.util.List;

/**
 * Clickable areas of the HUD (the music card's previous / play-pause / next). The HUD records them in GUI px while it
 * draws; a click on a screen where the cursor is free (chat, pause) is checked against the last frame's areas.
 */
public final class HudClicks {
    private HudClicks() {}

    private record Area(Rectangle r, String action) {}
    private static final List<Area> AREAS = new ArrayList<>(), LAST = new ArrayList<>();

    private static boolean registered;

    /** Chat and pause screens (cursor free): a click on a HUD button runs it and is not passed on to the screen. */
    static void register() {
        if (registered) return;
        registered = true;
        net.fabricmc.fabric.api.client.screen.v1.ScreenEvents.AFTER_INIT.register((client, screen, w, h) -> {
            if (!(screen instanceof net.minecraft.client.gui.screen.ChatScreen) && !(screen instanceof net.minecraft.client.gui.screen.GameMenuScreen)) return;
            net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents.allowMouseClick(screen)
                    .register((s, click) -> click.button() != 0 || !click(click.x(), click.y()));
        });
    }

    static void frame() {
        LAST.clear();
        LAST.addAll(AREAS);
        AREAS.clear();
    }

    static void add(Rectangle r, String action) { AREAS.add(new Area(r, action)); }

    /** Runs the action under the GUI point and returns true, or false when no HUD button is there. */
    public static boolean click(double x, double y) {
        if (covered()) return false;
        List<Area> all = new ArrayList<>(AREAS);
        all.addAll(LAST);
        for (Area a : all) {
            if (a.r().contains(x, y)) {
                com.krovex.client.KrovexClientMod.musicAction(a.action());
                return true;
            }
        }
        return false;
    }

    /** The HUD is hidden (F1, Spotlight pause) or lies behind the New pause menu: its buttons must not take the click. */
    private static boolean covered() {
        var client = net.minecraft.client.MinecraftClient.getInstance();
        return client.options.hudHidden || client.currentScreen instanceof com.krovex.client.gui.kx.screens.KxPauseScreen
                && !com.krovex.client.gui.kx.KxPrefs.STYLE_CLASSIC.equals(com.krovex.client.gui.kx.KxPrefs.get().pauseStyle);
    }

    /** True when the GUI point is over a HUD button (for the hand cursor / hover). */
    public static boolean over(double x, double y) {
        for (Area a : LAST) if (a.r().contains(x, y)) return true;
        return false;
    }
}
