package com.krovex.client.gui.kx.screens.title;

/** The view of the Scene title: which way each point of the picture looks, and where a direction lands in the picture. */
final class SceneCamera {
    final int w, h;
    private final double focal, cp, sp, cy, sy;      // picture size per unit, pitch and yaw

    /** A {@code w} x {@code h} picture; the field of view is measured over its height. */
    SceneCamera(int w, int h, double fovDeg, double pitchDeg, double yawDeg) {
        this.w = w;
        this.h = h;
        focal = h / 2.0 / Math.tan(Math.toRadians(fovDeg) / 2);
        cp = Math.cos(Math.toRadians(pitchDeg)); sp = Math.sin(Math.toRadians(pitchDeg));
        cy = Math.cos(Math.toRadians(yawDeg)); sy = Math.sin(Math.toRadians(yawDeg));
    }

    static SceneCamera of(SceneWorld s, int w, int h) { return new SceneCamera(w, h, s.fov, s.pitch, s.yaw); }

    /** Size of one pixel at distance 1. */
    double pixel() { return 1 / focal; }

    /** Unit direction (x right, y up, z ahead) through a point of the picture. */
    void ray(double px, double py, double[] out) {
        double x = (px - w / 2.0) / focal, y = (h / 2.0 - py) / focal, l = Math.sqrt(x * x + y * y + 1);
        double y2 = y * cp + sp, z2 = cp - y * sp;
        out[0] = (x * cy + z2 * sy) / l; out[1] = y2 / l; out[2] = (z2 * cy - x * sy) / l;
    }

    /** Where a direction or an offset from the eye lands: {x, y, depth}; behind the camera depth is 0 or less. */
    void project(double x, double y, double z, double[] out) {
        double xr = x * cy - z * sy, z1 = x * sy + z * cy, yr = y * cp - z1 * sp, zr = z1 * cp + y * sp;
        out[2] = zr;
        if (zr <= 1e-6) return;
        out[0] = w / 2.0 + xr / zr * focal;
        out[1] = h / 2.0 - yr / zr * focal;
    }
}
