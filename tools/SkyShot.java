package com.krovex.client.sky;

import java.awt.image.BufferedImage;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.file.*;
import java.util.*;

/**
 * Offline software renderer for the sky meshes (what the in-game pass draws), for tuning the presets by eye.
 *
 * <pre>
 * java -cp &lt;mod classes&gt;;&lt;minecraft jar&gt;;&lt;joml&gt;;. [options] com.krovex.client.sky.SkyShot all | &lt;factory names&gt;
 *   -Dshot.out=DIR        where the PNGs go (required)
 *   -Dshot.t=4.2          seconds since the sky was picked (animation time)
 *   -Dshot.w=1100 -Dshot.h=620
 *   -Dshot.ss=2           supersampling (2 = 4 samples a pixel, like a game with MSAA; 1 = raw pixels, best to look for banding)
 *   -Dshot.views=40:16,215:52,120:89,300:2     yaw:pitch[:fov] in degrees, one picture each (default: low, high, zenith, horizon)
 *   -Dshot.quant=true     round to 8 bits after every blend, like the game's colour buffer (shows banding as the game would)
 *   -Dshot.dither=false   add the sky pipeline's dither (krovex-client:core/sky) before each blend
 *   -Dshot.ground=true    paint flat ground below the horizon (false shows the sky's own skirt)
 * </pre>
 * Output: NAME-VIEW.png, plus one line per preset with quad and layer counts.
 */
public final class SkyShot {
    static int W = Integer.getInteger("shot.w", 1100), H = Integer.getInteger("shot.h", 620);
    static int SS = Math.max(1, Integer.getInteger("shot.ss", 2));
    static boolean QUANT = Boolean.parseBoolean(System.getProperty("shot.quant", "true"));
    static boolean DITHER = Boolean.getBoolean("shot.dither");
    static boolean GROUND = Boolean.parseBoolean(System.getProperty("shot.ground", "true"));

    static SkyPreset presetFor(String name) throws Exception {
        return (SkyPreset) SkyPreset.class.getMethod(name).invoke(null);
    }

    /** Every built-in preset factory (public static, no arguments, returns a SkyPreset), Vanilla left out. */
    static List<String> allFactories() {
        List<String> out = new ArrayList<>();
        for (Method m : SkyPreset.class.getDeclaredMethods()) {
            if (Modifier.isPublic(m.getModifiers()) && Modifier.isStatic(m.getModifiers()) && m.getParameterCount() == 0
                    && m.getReturnType() == SkyPreset.class && !m.getName().equals("vanilla")) out.add(m.getName());
        }
        out.sort(null);
        return out;
    }

    public static void main(String[] args) throws Exception {
        Path out = Path.of(System.getProperty("shot.out"));
        Files.createDirectories(out);
        double t = Double.parseDouble(System.getProperty("shot.t", "4.2"));
        List<double[]> views = new ArrayList<>();
        for (String v : System.getProperty("shot.views", "40:16,215:52,120:89,300:2").split(",")) {
            String[] p = v.split(":");
            views.add(new double[] {Double.parseDouble(p[0]), Double.parseDouble(p[1]), p.length > 2 ? Double.parseDouble(p[2]) : 75});
        }
        List<String> names = args.length == 1 && args[0].equals("all") ? allFactories() : List.of(args);
        for (String name : names) {
            SkyPreset p = presetFor(name);
            long t0 = System.nanoTime();
            var built = SkyRenderer.buildForPreview(new SkyRenderer.MeshKey(p.kind(), p.primaryColorArgb(), p.secondaryColorArgb()));
            long buildMs = (System.nanoTime() - t0) / 1_000_000;
            for (int view = 0; view < views.size(); view++) {
                double[] v = views.get(view);
                BufferedImage img = render(built, p, t, Math.toRadians(v[0]), Math.toRadians(v[1]), v[2]);
                javax.imageio.ImageIO.write(img, "png", out.resolve((Boolean.getBoolean("shot.bykind") ? p.kind().name().toLowerCase(Locale.ROOT) : name) + "-" + view + ".png").toFile());
            }
            System.out.println(name + " quads=" + built.mesh().count / 4 + " layers=" + built.layers().size() + " build=" + buildMs + "ms");
        }
    }

    static BufferedImage render(SkyRenderer.Built built, SkyPreset p, double t, double yaw, double pitch, double fov) {
        int w = W * SS, h = H * SS;
        float[] r = new float[w * h], g = new float[w * h], b = new float[w * h];
        double fx = Math.cos(pitch) * Math.cos(yaw), fy = Math.sin(pitch), fz = Math.cos(pitch) * Math.sin(yaw);
        double rx = -Math.sin(yaw), ry = 0, rz = Math.cos(yaw);                       // right
        double ux = fy * rz - fz * ry, uy = fz * rx - fx * rz, uz = fx * ry - fy * rx;  // up = f x r
        double ul = Math.sqrt(ux * ux + uy * uy + uz * uz); ux /= ul; uy /= ul; uz /= ul;
        if (uy < 0) { ux = -ux; uy = -uy; uz = -uz; }
        double focal = (h / 2.0) / Math.tan(Math.toRadians(fov) / 2);
        double rotation = 0;                                  // no layer turns any more (they only sway)
        var mesh = built.mesh();
        int layerNo = 0;
        for (SkyRenderer.Layer layer : built.layers()) {
            layerNo++;
            float level = layer.pulse() == null ? 1f : layer.pulse().at(t);
            if (level <= .004f) continue;
            double turn = rotation * layer.spin() % (2 * Math.PI) + (layer.drift() == null ? 0f : layer.drift().at(t));
            float dy = layer.rise() == null ? 0f : layer.rise().at(t);
            float opacity = layer.solid() ? Math.min(1f, level) : Math.min(1f, p.intensity() * level);
            double cs = Math.cos(turn), sn = Math.sin(turn);
            int n = layer.quads() * 4;
            double[][] sv = new double[n][];
            for (int i = 0; i < n; i++) {
                int idx = layer.baseVertex() + i;
                double x = mesh.pos[idx * 3], y = mesh.pos[idx * 3 + 1], z = mesh.pos[idx * 3 + 2];
                // the game turns with rotateY(turn): x' = x cos + z sin, z' = -x sin + z cos
                double x2 = x * cs + z * sn, z2 = -x * sn + z * cs, y2 = y + dy;
                double xc = x2 * rx + y2 * ry + z2 * rz, yc = x2 * ux + y2 * uy + z2 * uz, zc = x2 * fx + y2 * fy + z2 * fz;
                if (zc <= .5) { sv[i] = null; continue; }
                int c = mesh.col[idx];
                sv[i] = new double[]{w / 2.0 + xc / zc * focal, h / 2.0 - yc / zc * focal, c >> 16 & 255, c >> 8 & 255, c & 255, (c >>> 24) * (double) opacity};
            }
            float seed = layerNo * .618034f % 1f * 64f;
            for (int q = 0; q < layer.quads(); q++) {
                double[] a = sv[q * 4], bb = sv[q * 4 + 1], cc = sv[q * 4 + 2], d = sv[q * 4 + 3];
                if (a == null || bb == null || cc == null || d == null) continue;
                tri(r, g, b, w, h, a, bb, cc, seed);
                tri(r, g, b, w, h, a, cc, d, seed);
            }
        }
        BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
        for (int py = 0; py < H; py++) for (int px = 0; px < W; px++) {
            float rr = 0, gg = 0, bb = 0;
            for (int sy = 0; sy < SS; sy++) for (int sx = 0; sx < SS; sx++) {
                int X = px * SS + sx, Y = py * SS + sy, i = Y * w + X;
                float cr = r[i], cg = g[i], cb = b[i];
                if (GROUND) {
                    // ground: flat dark grass for rays that point below the horizon
                    double dx = (X + .5 - w / 2.0) / focal, dyy = -(Y + .5 - h / 2.0) / focal;
                    double vy = fy + dyy * uy + dx * ry;
                    if (vy < -0.0005) { double k = Math.min(1, -vy * 6); cr = (float) (22 + 12 * (1 - k)); cg = (float) (46 + 16 * (1 - k)); cb = (float) (20 + 8 * (1 - k)); }
                }
                rr += cr; gg += cg; bb += cb;
            }
            float k = 1f / (SS * SS);
            img.setRGB(px, py, clamp(rr * k) << 16 | clamp(gg * k) << 8 | clamp(bb * k));
        }
        return img;
    }

    static int clamp(float v) { return Math.max(0, Math.min(255, Math.round(v))); }

    /** Interleaved gradient noise in 0..1, the same formula as the sky fragment shader. */
    static double noise(double x, double y) {
        double f = (x * .06711056 + y * .00583715) % 1.0;
        return (52.9829189 * f) % 1.0;
    }

    static void tri(float[] r, float[] g, float[] b, int w, int h, double[] p0, double[] p1, double[] p2, float seed) {
        double minX = Math.min(p0[0], Math.min(p1[0], p2[0])), maxX = Math.max(p0[0], Math.max(p1[0], p2[0]));
        double minY = Math.min(p0[1], Math.min(p1[1], p2[1])), maxY = Math.max(p0[1], Math.max(p1[1], p2[1]));
        if (maxX < 0 || maxY < 0 || minX >= w || minY >= h || maxX - minX > 3000 * SS) return;
        int x0 = Math.max(0, (int) Math.floor(minX)), x1 = Math.min(w - 1, (int) Math.ceil(maxX));
        int y0 = Math.max(0, (int) Math.floor(minY)), y1 = Math.min(h - 1, (int) Math.ceil(maxY));
        double den = (p1[1] - p2[1]) * (p0[0] - p2[0]) + (p2[0] - p1[0]) * (p0[1] - p2[1]);
        if (Math.abs(den) < 1e-9) return;
        for (int y = y0; y <= y1; y++) for (int x = x0; x <= x1; x++) {
            double px = x + .5, py = y + .5;
            double l0 = ((p1[1] - p2[1]) * (px - p2[0]) + (p2[0] - p1[0]) * (py - p2[1])) / den;
            double l1 = ((p2[1] - p0[1]) * (px - p2[0]) + (p0[0] - p2[0]) * (py - p2[1])) / den;
            double l2 = 1 - l0 - l1;
            if (l0 < -1e-6 || l1 < -1e-6 || l2 < -1e-6) continue;
            double a = (l0 * p0[5] + l1 * p1[5] + l2 * p2[5]) / 255.0;
            if (a <= 0) continue;
            double cr = l0 * p0[2] + l1 * p1[2] + l2 * p2[2], cg = l0 * p0[3] + l1 * p1[3] + l2 * p2[3], cb = l0 * p0[4] + l1 * p1[4] + l2 * p2[4];
            if (DITHER) {
                // the shader adds +-half a step of the 8-bit buffer, scaled up for faint layers so the blended result gets it
                double d = (noise(x / SS + seed, y / SS + seed) - .5) / Math.max(a, .0625);
                cr += d; cg += d; cb += d;
            }
            int i = y * w + x;
            double nr = cr * a + r[i] * (1 - a), ng = cg * a + g[i] * (1 - a), nb = cb * a + b[i] * (1 - a);
            if (QUANT) { nr = Math.round(Math.clamp(nr, 0, 255)); ng = Math.round(Math.clamp(ng, 0, 255)); nb = Math.round(Math.clamp(nb, 0, 255)); }
            r[i] = (float) nr; g[i] = (float) ng; b[i] = (float) nb;
        }
    }
}
