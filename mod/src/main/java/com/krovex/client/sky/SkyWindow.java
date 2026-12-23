package com.krovex.client.sky;

import com.mojang.blaze3d.textures.GpuTextureView;

/**
 * A painted sky drawn into a picture of its own. Either seen from one fixed spot (the opening in the Gateway title screen):
 * a wide picture, 16:9, looking a little up, 80 degrees high (the numbers are in shaders/core/sky_flat.vsh). Or through a
 * camera that moves (the Lobby title screen, shaders/core/sky_view.vsh).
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

    /**
     * Axes (see below) that show only a part of the fixed view: its left and top edge and its size as shares of the whole
     * picture (0..1, from the top left). The part looks exactly like it does in the whole picture, only as fine as the target.
     */
    public static float[] part(double left, double top, double width, double height) {
        double x = 2 * left + width - 1, y = 1 - 2 * top - height;
        double[] ahead = {.8054465, .2182296, .5510342}, side = {-.5646425 * 1.4917327, 0, .8253356 * 1.4917327},
                up = {-.1801126 * .8390996, .9758975 * .8390996, -.1232210 * .8390996};
        float[] out = new float[12];
        for (int i = 0; i < 3; i++) {
            out[i] = (float) (ahead[i] + side[i] * x + up[i] * y);
            out[4 + i] = (float) (side[i] * width);
            out[8 + i] = (float) (up[i] * height);
        }
        return out;
    }

    /** Axes of the preview pictures (textures/sky_preview, 16:10): tools/SkyGl's "preview". */
    public static float[] previewAxes() {
        double yaw = .6, pitch = .3, half = Math.tan(Math.toRadians(75) / 2), cy = Math.cos(yaw), sy = Math.sin(yaw), cp = Math.cos(pitch), sp = Math.sin(pitch);
        return new float[] {(float) (cp * cy), (float) sp, (float) (cp * sy), 0, (float) (-sy * 1.6 * half), 0, (float) (cy * 1.6 * half), 0,
                (float) (-sp * cy * half), (float) (cp * half), (float) (-sp * sy * half), 0};
    }

    /** True when this sky can be drawn for a moving camera here. */
    public static boolean viewLive(SkyPreset preset) {
        return preset != null && PaintedSky.of(preset.kind()) != null && PaintedSky.viewUsable(preset.kind());
    }

    /**
     * Draws the sky over the whole target for a camera: {@code axes} = the direction through the middle of the picture, from
     * there to its right edge and to its top edge (x, y, z, 0 each). False when it failed (then {@link #viewLive} is false).
     */
    public static boolean draw(SkyPreset preset, GpuTextureView target, double seconds, float[] axes) { return draw(preset, target, seconds, axes, ""); }

    /** The same for pictures of which several are drawn in one frame: each {@code use} keeps its own numbers (see PaintedSky.CONFIGS). */
    public static boolean draw(SkyPreset preset, GpuTextureView target, double seconds, float[] axes, String use) {
        try {
            PaintedSky.drawView(preset, target, seconds, axes, use);
            return true;
        } catch (RuntimeException e) {
            PaintedSky.failView(preset.kind(), e.toString());
            return false;
        }
    }
}
