package com.krovex.client.sky;

import com.mojang.blaze3d.textures.GpuTextureView;

/**
 * A painted sky drawn into a picture of its own, seen from one fixed spot (the opening in the Gateway title screen). Wide
 * picture, 16:9; looking a little up, 80 degrees high (the numbers are in shaders/core/sky_flat.vsh).
 */
public final class SkyWindow {
    private SkyWindow() {}

    /** True when this sky is painted by a shader that works here; the others only have their preview picture. */
    public static boolean live(SkyPreset preset) {
        return preset != null && PaintedSky.of(preset.kind()) != null && PaintedSky.flatUsable(preset.kind());
    }

    /** Draws the sky over the whole target. False when it failed (then {@link #live} is false from now on). */
    public static boolean draw(SkyPreset preset, GpuTextureView target, double seconds) {
        try {
            PaintedSky.drawFlat(preset, target, seconds);
            return true;
        } catch (RuntimeException e) {
            PaintedSky.failFlat(preset.kind(), e.toString());
            return false;
        }
    }
}
