package com.krovex.client.gui.kx.screens.title;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.util.Identifier;

/**
 * The player in the Gateway title screen, seen from behind in their own skin and cape, as one picture: the upper half is
 * the figure, the lower half its mirror image in the wet floor. Worked out once per skin with the same camera the hall was
 * drawn with ({@link #CAM_Y} and so on), so the feet stand exactly on the floor. Pure Java: no game state is touched.
 */
final class GatewayPlayer {
    private GatewayPlayer() {}

    /** The part of the 16:9 picture the figure is in: left, top, width, height (0..1). Also told to the shader. */
    static final float[] RECT = {860 / 1920f, 600 / 1080f, 200 / 1920f, 480 / 1080f};
    static final int W = 400, H = 960;                 // of one half

    private static final double CAM_Y = 1.45, CAM_Z = -1.2, PITCH = .22, TAN = Math.tan(Math.toRadians(40));
    private static final double X = 0, Z = 5, YAW = 2.85, UNIT = .9375 / 16;

    /** A box of the model. {@code f} = where each side is in the texture {u, v, w, h}: -x, +x, bottom, top, front (-z), back (+z). */
    private record Box(double[] lo, double[] hi, double yc, double ys, double sc, double ss, double hingeY, double hingeZ, int[][] f, int[] tex, int texW) {}

    private static Box part(int[] tex, int k, double x, double y, double z, double w, double h, double d, int u, int v, double grow, double yaw, double swing, double hinge) {
        double q = UNIT, g = grow * q;
        int bw = (int) w * k, bh = (int) h * k, bd = (int) d * k;
        u *= k;
        v *= k;
        int[][] f = {{u, v + bd, bd, bh}, {u + bd + bw, v + bd, bd, bh}, {u + bd + bw, v, bw, bd}, {u + bd, v, bw, bd}, {u + bd, v + bd, bw, bh}, {u + 2 * bd + bw, v + bd, bw, bh}};
        return new Box(new double[] {X + x * q - g, y * q - g, Z + z * q - g}, new double[] {X + (x + w) * q + g, (y + h) * q + g, Z + (z + d) * q + g},
                Math.cos(yaw), Math.sin(yaw), Math.cos(swing), Math.sin(swing), hinge * q, Z, f, tex, 64 * k);
    }

    /** {@code skin}: 64k x 64k pixels; {@code cape}: 64c x 32c or null. Returns W x 2H pixels, straight ARGB. */
    static int[] picture(int[] skin, int k, boolean slim, int[] cape, int c) {
        List<Box> boxes = new ArrayList<>();
        int arm = slim ? 3 : 4;
        for (int l = 0; l < 2; l++) {
            double g = l == 0 ? 0 : .25;
            boxes.add(part(skin, k, -4, 24, -4, 8, 8, 8, l == 0 ? 0 : 32, 0, l == 0 ? 0 : .5, YAW + .22, 0, 24));
            boxes.add(part(skin, k, -4, 12, -2, 8, 12, 4, 16, l == 0 ? 16 : 32, g, YAW, 0, 24));
            boxes.add(part(skin, k, -4 - arm, 12, -2, arm, 12, 4, 40, l == 0 ? 16 : 32, g, YAW, .16, 22));
            boxes.add(part(skin, k, 4, 12, -2, arm, 12, 4, l == 0 ? 32 : 48, 48, g, YAW, -.12, 22));
            boxes.add(part(skin, k, -4, 0, -2, 4, 12, 4, 0, l == 0 ? 16 : 32, g, YAW, -.10, 12));
            boxes.add(part(skin, k, 0, 0, -2, 4, 12, 4, l == 0 ? 16 : 0, 48, g, YAW, .10, 12));
        }
        if (cape != null) {
            double q = UNIT;
            int[] out = {c, c, 10 * c, 16 * c}, in = {12 * c, c, 10 * c, 16 * c}, rim = {0, c, c, 16 * c}, rim2 = {11 * c, c, c, 16 * c}, top = {c, 0, 10 * c, c}, bottom = {11 * c, 0, 10 * c, c};
            boxes.add(new Box(new double[] {X - 5 * q, 8 * q, Z + 2.2 * q}, new double[] {X + 5 * q, 24 * q, Z + 3.2 * q}, Math.cos(YAW), Math.sin(YAW),
                    Math.cos(.17), Math.sin(.17), 24 * q, Z + 2 * q, new int[][] {rim2, rim, bottom, top, in, out}, cape, 64 * c));
        }
        int[] px = new int[W * H * 2];
        double cp = Math.cos(PITCH), sp = Math.sin(PITCH);
        double[] hit = new double[2];
        for (int y = 0; y < H; y++) for (int x = 0; x < W; x++) for (int half = 0; half < 2; half++) {
            double r = 0, g = 0, b = 0, a = 0;
            for (int s = 0; s < 4; s++) {
                double sx = RECT[0] + RECT[2] * (x + .25 + .5 * (s & 1)) / W, sy = RECT[1] + RECT[3] * (y + .25 + .5 * (s >> 1)) / H;
                double u = (sx * 2 - 1) * TAN * 16 / 9, v = (1 - sy * 2) * TAN, dy = v * cp + sp, dz = cp - v * sp, l = Math.sqrt(u * u + dy * dy + dz * dz);
                double ox = 0, oy = CAM_Y, oz = CAM_Z, dx = u / l;
                dy /= l;
                dz /= l;
                if (half == 1) {                        // off the floor and up again
                    if (dy > -1e-3) continue;
                    double t = oy / -dy;
                    ox = dx * t;
                    oz += dz * t;
                    oy = 0;
                    dy = -dy;
                }
                int p = cast(boxes, ox, oy, oz, dx, dy, dz, hit);
                if (p == 0) continue;
                double light = hit[0];
                a++;
                r += (p >> 16 & 255) * light;
                g += (p >> 8 & 255) * light;
                b += (p & 255) * light;
            }
            if (a > 0) px[(half * H + y) * W + x] = (int) Math.round(a / 4 * 255) << 24 | clamp(r / a) << 16 | clamp(g / a) << 8 | clamp(b / a);
        }
        // the shader reads between pixels: give the see-through ones next to the figure its colour, or it gets a dark edge
        int[] out = px.clone();
        for (int y = 1; y < 2 * H - 1; y++) for (int x = 1; x < W - 1; x++) if (px[y * W + x] == 0) {
            for (int n : new int[] {-1, 1, -W, W}) if (px[y * W + x + n] != 0) { out[y * W + x] = px[y * W + x + n] & 0xFFFFFF; break; }
        }
        return out;
    }

    private static int clamp(double v) { return Math.clamp((int) Math.round(v), 0, 255); }

    /** The nearest solid pixel along a ray (0 = none); {@code shade[0]} = how bright that side is. */
    private static int cast(List<Box> boxes, double ox, double oy, double oz, double dx, double dy, double dz, double[] shade) {
        double best = 1e9;
        int found = 0;
        for (Box b : boxes) {
            double x = ox - X, z = oz - Z;
            double px = X + x * b.yc - z * b.ys, pz = Z + x * b.ys + z * b.yc, vx = dx * b.yc - dz * b.ys, vz = dx * b.ys + dz * b.yc;
            double y = oy - b.hingeY, q = pz - b.hingeZ;
            double py = b.hingeY + y * b.sc - q * b.ss;
            pz = b.hingeZ + y * b.ss + q * b.sc;
            double vy = dy * b.sc - vz * b.ss;
            vz = dy * b.ss + vz * b.sc;
            double near = -1e9, far = 1e9;
            int nearSide = 0, farSide = 0;
            for (int i = 0; i < 3; i++) {
                double o = i == 0 ? px : i == 1 ? py : pz, v = i == 0 ? vx : i == 1 ? vy : vz;
                if (Math.abs(v) < 1e-9) v = 1e-9;
                double t0 = (b.lo[i] - o) / v, t1 = (b.hi[i] - o) / v;
                int s0 = i * 2, s1 = i * 2 + 1;
                if (t0 > t1) { double t = t0; t0 = t1; t1 = t; s0 = s1; s1 = i * 2; }
                if (t0 > near) { near = t0; nearSide = s0; }
                if (t1 < far) { far = t1; farSide = s1; }
            }
            if (near > far || far < 1e-4) continue;
            for (int pass = 0; pass < 2; pass++) {      // through the holes of a side you see the inside of the other one
                double t = pass == 0 ? near : far;
                int side = pass == 0 ? nearSide : farSide;
                if (t < 1e-4 || t >= best) continue;
                double hx = (px + vx * t - b.lo[0]) / (b.hi[0] - b.lo[0]), hy = (py + vy * t - b.lo[1]) / (b.hi[1] - b.lo[1]), hz = (pz + vz * t - b.lo[2]) / (b.hi[2] - b.lo[2]);
                double u = side == 0 ? 1 - hz : side == 1 ? hz : side == 5 ? 1 - hx : hx, v = side == 2 || side == 3 ? 1 - hz : 1 - hy;
                int[] f = b.f[side];
                int c = b.tex[(f[1] + (int) (Math.clamp(v, 0, .99999) * f[3])) * b.texW + f[0] + (int) (Math.clamp(u, 0, .99999) * f[2])];
                if (c >>> 24 < 100) continue;
                best = t;
                found = c | 0xFF000000;
                shade[0] = side == 3 ? 1.22 : side == 2 ? .6 : side >= 4 ? 1 : .86;
                break;
            }
        }
        return found;
    }

    // ------------------------------------------------------------------ reading the textures (render thread)

    /** All pixels of a texture the game holds (a downloaded skin, a Krovex cape) or of a game file; null when there are none (yet). */
    static NativePixels read(Identifier id) {
        if (id == null) return null;
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.getTextureManager().getTexture(id) instanceof NativeImageBackedTexture t && t.getImage() != null) return copy(t.getImage());
        var res = mc.getResourceManager().getResource(id);
        if (res.isEmpty()) return null;
        try (InputStream in = res.get().getInputStream(); NativeImage img = NativeImage.read(in)) {
            return copy(img);
        } catch (java.io.IOException e) {
            return null;
        }
    }

    record NativePixels(int[] argb, int w, int h) {}

    private static NativePixels copy(NativeImage img) {
        int w = img.getWidth(), h = img.getHeight();
        int[] px = new int[w * h];
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) px[y * w + x] = img.getColorArgb(x, y);
        return new NativePixels(px, w, h);
    }
}
