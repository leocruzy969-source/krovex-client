package com.krovex.client.features;

import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import org.lwjgl.glfw.GLFW;

/**
 * Zoom module: hold the Zoom key (U by default, a normal KeyBinding listed in Controls) to zoom in. Scrolling while
 * zooming changes how far (the hotbar does not move then); letting go resets it. The FOV is divided by {@link #factor()}
 * in GameRenderer.getFov (KrovexZoomMixin), mouse speed drops with the zoom (KrovexMouseMixin), and the change eases in
 * and out. Settings: Zoom level, Smooth zoom, Lower mouse speed, Cinematic camera.
 */
public final class Zoom {
    private Zoom() {}

    public static KeyBinding KEY;
    private static float current = 1f, extra = 1f;
    private static long lastNanos;
    private static boolean cinematicSet, cinematicBefore;

    public static void register(KeyBinding.Category category) {
        KEY = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.krovex-client.zoom", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_U, category));
    }

    /** True while the player is holding the zoom key in game. */
    public static boolean held() {
        MinecraftClient mc = MinecraftClient.getInstance();
        return KEY != null && mc.player != null && mc.currentScreen == null && Features.on("zoom") && KEY.isPressed();
    }

    private static float level() { return (float) Math.clamp(Features.value("zoom", "level", 4), 1.5, 10); }

    /** How many times closer the view is right now (1 = no zoom). Eases toward the target in real time. */
    public static float factor() {
        float target = held() ? Math.clamp(level() * extra, 1.2f, 50f) : 1f;
        // the settings preview: the real zoom, 1.5 s out and 2.5 s in
        if ("zoom".equals(Stage.id())) target = System.nanoTime() / 1_000_000 % 4000 < 1500 ? 1f : level();
        long now = System.nanoTime();
        float dt = lastNanos == 0 ? 1f : Math.min(1f, (now - lastNanos) / 1e9f);
        lastNanos = now;
        if (!Features.flag("zoom", "smooth", true)) current = target;
        else current = target + (current - target) * (float) Math.exp(-dt * 14f);
        if (Math.abs(current - target) < .002f) current = target;
        return current;
    }

    /** Mouse speed multiplier while zoomed (1 when not zoomed or the setting is off). */
    public static double sensitivity() {
        if (current <= 1.01f || !Features.flag("zoom", "lowsens", true)) return 1;
        return 1.0 / current;
    }

    /** A wheel step while zooming changes the zoom instead of the hotbar slot. Returns true when it was used. */
    public static boolean scroll(double vertical) {
        if (!held() || vertical == 0) return false;
        extra = Math.clamp(extra * (float) Math.pow(1.25, Math.signum(vertical)), 1.2f / level(), 50f / level());
        return true;
    }

    /** Each client tick: reset the scroll amount on release and switch the cinematic camera with the zoom. */
    public static void tick(MinecraftClient client) {
        boolean zooming = held();
        if (!zooming) extra = 1f;
        if (client.options == null) return;
        boolean wantCinematic = zooming && Features.flag("zoom", "cinematic", false);
        if (wantCinematic && !cinematicSet) {
            cinematicBefore = client.options.smoothCameraEnabled;
            client.options.smoothCameraEnabled = true;
            cinematicSet = true;
        } else if (!wantCinematic && cinematicSet) {
            client.options.smoothCameraEnabled = cinematicBefore;
            cinematicSet = false;
        }
    }
}
