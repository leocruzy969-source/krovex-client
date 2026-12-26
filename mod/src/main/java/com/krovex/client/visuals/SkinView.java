package com.krovex.client.visuals;

/** Weapon Skins: the part of the sky a blade shows (no game classes). Horizon at the guard, high up at the tip. */
public final class SkinView {
    private SkinView() {}

    /** Axes for SkyWindow: looking up, 84 degrees high and wide, swaying slowly to both sides so there is always something else to see. */
    public static float[] axes(double seconds) {
        double yaw = .6 + .30 * Math.sin(seconds * .055), pitch = .56, half = Math.tan(Math.toRadians(42));
        double cy = Math.cos(yaw), sy = Math.sin(yaw), cp = Math.cos(pitch), sp = Math.sin(pitch);
        return new float[] {(float) (cp * cy), (float) sp, (float) (cp * sy), 0, (float) (-sy * half), 0, (float) (cy * half), 0,
                (float) (-sp * cy * half), (float) (cp * half), (float) (-sp * sy * half), 0};
    }
}
