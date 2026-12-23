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

    /** Mods that make their own borderless window. With one of them installed, two mods would resize the window in turn
     *  every frame (the window shakes), so Krovex leaves fullscreen to that mod. */
    private static final String[] OTHER_BORDERLESS = {"cwb", "borderlessmining", "borderless-mining", "fullscreenwindowed"};
    private static volatile String other = "?";

    /** The id of another installed borderless-window mod, or null. */
    public static String otherMod() {
        String o = other;
        if ("?".equals(o)) {
            o = null;
            try {
                var loader = net.fabricmc.loader.api.FabricLoader.getInstance();
                for (String id : OTHER_BORDERLESS) if (loader.isModLoaded(id)) { o = id; break; }
            } catch (RuntimeException ignored) { }
            if (o != null) org.slf4j.LoggerFactory.getLogger("krovex-client").info("Krovex borderless fullscreen is off: the mod '{}' already makes a borderless window", o);
            other = o;
        }
        return o;
    }

    public static boolean enabled() { return Features.on(ID) && otherMod() == null; }

    /** Applies a switch of the module while the game is already fullscreen. */
    public static void tick(MinecraftClient mc) {
        var w = mc.getWindow();
        if (w == null || !w.isFullscreen() || enabled() == active) return;
        try { ((com.krovex.client.mixin.WindowRegionAccess) (Object) w).krovex$updateWindowRegion(); }
        catch (RuntimeException ignored) { }
    }
}
