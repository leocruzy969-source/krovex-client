package com.krovex.client.features;

import net.minecraft.client.MinecraftClient;

/**
 * Borderless Fullscreen module (default on): F11 / the Fullscreen option makes a frameless window that covers the
 * monitor instead of exclusive fullscreen (see KrovexBorderlessMixin). Fixes the mouse vanishing in fullscreen menus
 * with overlays such as Medal or Xbox Game Bar running, and alt-tab is instant.
 */
public final class Borderless {
    private Borderless() {}

    public static final String ID = "borderless-fullscreen";
    /** True while the window is in our borderless fullscreen. */
    public static volatile boolean active;

    public static boolean enabled() { return Features.on(ID); }

    /** Applies a switch of the module while the game is already fullscreen. */
    public static void tick(MinecraftClient mc) {
        var w = mc.getWindow();
        if (w == null || !w.isFullscreen() || enabled() == active) return;
        try { ((com.krovex.client.mixin.WindowRegionAccess) (Object) w).krovex$updateWindowRegion(); }
        catch (RuntimeException ignored) { }
    }
}
