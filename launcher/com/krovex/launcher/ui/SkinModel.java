package com.krovex.launcher.ui;

import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * A Minecraft player with a skin (and cape), turned any way. Every pixel keeps how near it is, so a nearer part always
 * covers a farther one, like in the game: hats, sleeves, walking legs and the cape can never be drawn in the wrong order.
 */
final class SkinModel {
    /** A box: middle of its top, sizes, where its texture starts, where its second layer does, how much bigger that is, how it swings and from which height. */
    private record Box(double x, double top, double z, int w, int h, int d, int u, int v, int u2, int v2, double grow, int swing, double hinge) {}

    private final List<Box> boxes = new ArrayList<>();
    private final int[] skin;
    private int[] cape;
    private int capeW, capeH;
    /** Plain coloured boxes (Krovex wings, hats, pets): 8 corners x, y, z each, then the colour. */
    private final List<double[]> parts = new ArrayList<>();

    /** {@code skin} null = no player, only the cape and the coloured boxes. */
    SkinModel(BufferedImage skin, boolean slim, BufferedImage cape) {
        this.skin = skin == null ? new int[0] : modern(skin).getRGB(0, 0, 64, 64, null, 0, 64);
        boolean has = cape != null && cape.getWidth() >= 64 && cape.getHeight() >= 32;
        capeW = has ? cape.getWidth() : 0;
        capeH = has ? cape.getHeight() : 0;
        this.cape = has ? cape.getRGB(0, 0, capeW, capeH, null, 0, capeW) : null;
        if (skin == null) return;
        int arm = slim ? 3 : 4;
        boxes.add(new Box(0, 32, 0, 8, 8, 8, 0, 0, 32, 0, .5, 0, 24));
        boxes.add(new Box(0, 24, 0, 8, 12, 4, 16, 16, 16, 32, .25, 0, 24));
        boxes.add(new Box(-4 - arm / 2.0, 24, 0, arm, 12, 4, 40, 16, 40, 32, .25, 1, 22));
        boxes.add(new Box(4 + arm / 2.0, 24, 0, arm, 12, 4, 32, 48, 48, 48, .25, -1, 22));
        boxes.add(new Box(-2, 12, 0, 4, 12, 4, 0, 16, 0, 32, .25, -1, 12));
        boxes.add(new Box(2, 12, 0, 4, 12, 4, 16, 48, 0, 48, .25, 1, 12));
    }

    /** Swaps the cape picture (an animated one is painted again every frame); null = no cape. */
    void cape(int[] pixels, int w, int h) {
        cape = pixels;
        capeW = pixels == null ? 0 : w;
        capeH = pixels == null ? 0 : h;
    }

    /** Drops the coloured boxes; {@link #part} adds them again for the next picture. */
    void clearParts() { parts.clear(); }

    /**
     * A coloured box given by its 8 corners in model pixels (y up, +z = the player's front): corner i is x1 when bit 0
     * is set, y1 for bit 1 and z1 for bit 2, already turned and moved where the box belongs.
     */
    void part(double[] corners, int rgb) {
        double[] p = java.util.Arrays.copyOf(corners, 25);
        p[24] = Double.longBitsToDouble(0xFF000000L | rgb);
        parts.add(p);
    }

    /** A 64 x 32 skin as a 64 x 64 one: the left arm and leg are the right ones mirrored, like the game does it. */
    static BufferedImage modern(BufferedImage s) {
        if (s.getHeight() == 64) return s;
        BufferedImage o = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = o.createGraphics();
        g.drawImage(s, 0, 0, null);
        g.dispose();
        // like the game: an old skin with nothing see-through in its hat part has no hat
        boolean hat = false;
        for (int y = 0; y < 16 && !hat; y++) for (int x = 32; x < 64; x++) if (o.getRGB(x, y) >>> 24 < 128) { hat = true; break; }
        if (!hat) for (int y = 0; y < 16; y++) for (int x = 32; x < 64; x++) o.setRGB(x, y, 0);
        for (int[] m : new int[][] {{0, 16, 16, 48}, {40, 16, 32, 48}}) {
            int[][] parts = {{4, 0, 4, 4, 4}, {8, 0, 4, 4, 8}, {0, 4, 4, 12, 8}, {4, 4, 4, 12, 4}, {8, 4, 4, 12, 0}, {12, 4, 4, 12, 12}};   // x, y, w, h, x there
            for (int[] p : parts) for (int y = 0; y < p[3]; y++) for (int x = 0; x < p[2]; x++)
                o.setRGB(m[2] + p[4] + p[2] - 1 - x, m[3] + p[1] + y, o.getRGB(m[0] + p[0] + x, m[1] + p[1] + y));
        }
        return o;
    }

    // ------------------------------------------------------------------ the picture being made

    private int w, h;
    private int[] out;
    private float[] near;
    private double cx, ground, size, cosY, sinY, cosP, sinP;

    /**
     * The player standing on ({@code cx}, {@code ground}) in a picture of {@code w} x {@code h}; {@code size} = pixels per
     * skin pixel. {@code yaw} 0 looks at you, {@code swing} moves arms and legs (radians). {@code into} is used again when it fits.
     */
    BufferedImage render(BufferedImage into, int w, int h, double cx, double ground, double size, double yaw, double pitch, double swing) {
        if (into == null || into.getWidth() != w || into.getHeight() != h) into = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        out = pixels(into);
        if (near == null || near.length != w * h) near = new float[w * h];
        Arrays.fill(out, 0);
        Arrays.fill(near, Float.NEGATIVE_INFINITY);
        this.w = w; this.h = h; this.cx = cx; this.ground = ground; this.size = size;
        cosY = Math.cos(yaw); sinY = Math.sin(yaw); cosP = Math.cos(pitch); sinP = Math.sin(pitch);
        for (Box b : boxes) box(b, false, b.swing * swing);
        // the cape hangs a little away from the back and moves softly with the steps
        if (cape != null) cape(.14 + Math.abs(swing) * .22);
        for (double[] p : parts) part(p);
        for (Box b : boxes) box(b, true, b.swing * swing);            // last, so a see-through layer lies over what is behind it
        return into;
    }

    private static int[] pixels(BufferedImage i) { return ((DataBufferInt) i.getRaster().getDataBuffer()).getData(); }

    private void box(Box b, boolean second, double angle) {
        double e = second ? b.grow : 0, x0 = b.x - b.w / 2.0 - e, x1 = b.x + b.w / 2.0 + e, y1 = b.top + e, y0 = b.top - b.h - e, z0 = b.z - b.d / 2.0 - e, z1 = b.z + b.d / 2.0 + e;
        int u = second ? b.u2 : b.u, t = second ? b.v2 : b.v, w = b.w, h = b.h, d = b.d;
        Side s = new Side(skin, 64, 64, !second, angle, b.hinge, 0);
        s.draw(u + d, t + d, w, h, x0, y1, z1, x1, y1, z1, x0, y0, z1);                // front
        s.draw(u + 2 * d + w, t + d, w, h, x1, y1, z0, x0, y1, z0, x1, y0, z0);        // back
        s.draw(u, t + d, d, h, x0, y1, z0, x0, y1, z1, x0, y0, z0);                    // the player's right
        s.draw(u + d + w, t + d, d, h, x1, y1, z1, x1, y1, z0, x1, y0, z1);            // left
        s.draw(u + d, t, w, d, x0, y1, z0, x1, y1, z0, x0, y1, z1);                    // top
        s.draw(u + d + w, t, w, d, x0, y0, z1, x1, y0, z1, x0, y0, z0);                // bottom
    }

    private static final int[][] FACES = {{0, 1, 2}, {4, 5, 6}, {0, 4, 2}, {1, 5, 3}, {0, 1, 4}, {2, 3, 6}};

    private void part(double[] p) {
        Side s = new Side(new int[] {(int) Double.doubleToRawLongBits(p[24])}, 1, 1, false, 0, 0, 0);
        for (int[] f : FACES) {
            int a = f[0] * 3, b = f[1] * 3, c = f[2] * 3;
            s.draw(0, 0, 1, 1, p[a], p[a + 1], p[a + 2], p[b], p[b + 1], p[b + 2], p[c], p[c + 1], p[c + 2]);
        }
    }

    private void cape(double lift) {
        int k = capeW / 64;
        double x0 = -5, x1 = 5, y1 = 24, y0 = 8, z1 = -2.3, z0 = -3.3;
        Side s = new Side(cape, capeW, capeH, false, lift, y1, z1);
        s.draw(k, k, 10 * k, 16 * k, x1, y1, z0, x0, y1, z0, x1, y0, z0);              // outside
        s.draw(12 * k, k, 10 * k, 16 * k, x0, y1, z1, x1, y1, z1, x0, y0, z1);         // inside
        s.draw(0, k, k, 16 * k, x1, y1, z1, x1, y1, z0, x1, y0, z1);
        s.draw(11 * k, k, k, 16 * k, x0, y1, z0, x0, y1, z1, x0, y0, z0);
        s.draw(k, 0, 10 * k, k, x1, y1, z1, x0, y1, z1, x1, y1, z0);                   // top
        s.draw(11 * k, 0, 10 * k, k, x1, y0, z0, x0, y0, z0, x1, y0, z1);              // bottom
    }

    /** Sides that share a texture and a swing: {@code angle} around the line at height {@code hinge} and depth {@code hz}. */
    private final class Side {
        final int[] from;
        final int fw, fh;
        final boolean solid;
        final double c, s, hinge, hz;

        Side(int[] from, int fw, int fh, boolean solid, double angle, double hinge, double hz) {
            this.from = from; this.fw = fw; this.fh = fh; this.solid = solid; this.hinge = hinge; this.hz = hz;
            c = Math.cos(angle); s = Math.sin(angle);
        }

        private double turnY(double y, double z) { return hinge + (y - hinge) * c - (z - hz) * s; }
        private double turnZ(double y, double z) { return hz + (y - hinge) * s + (z - hz) * c; }

        /** One side: its picture (tu, tv, tw x th) laid from corner a (top left) to b (top right) and c (bottom left). */
        void draw(int tu, int tv, int tw, int th, double ax, double ay0, double az0, double bx, double by0, double bz0, double cx0, double cy0, double cz0) {
            double ay = turnY(ay0, az0), az = turnZ(ay0, az0), by = turnY(by0, bz0), bz = turnZ(by0, bz0), cy = turnY(cy0, cz0), cz = turnZ(cy0, cz0);
            double x = px(ax, az), y = py(ax, ay, az), n = depth(ax, ay, az);
            double rx = px(bx, bz) - x, ry = py(bx, by, bz) - y, rn = depth(bx, by, bz) - n;
            double dx = px(cx0, cz) - x, dy = py(cx0, cy, cz) - y, dn = depth(cx0, cy, cz) - n;
            double turn = rx * dy - ry * dx;
            boolean back = turn < 0;                                                   // we see its inside
            if (Math.abs(turn) < .5 || solid && back) return;
            int light = (int) Math.round(256 * light(ax, ay, az, bx, by, bz, cx0, cy, cz, back));

            int left = (int) Math.max(0, Math.floor(x + Math.min(0, rx) + Math.min(0, dx))), right = (int) Math.min(w - 1, Math.ceil(x + Math.max(0, rx) + Math.max(0, dx)));
            int top = (int) Math.max(0, Math.floor(y + Math.min(0, ry) + Math.min(0, dy))), bottom = (int) Math.min(h - 1, Math.ceil(y + Math.max(0, ry) + Math.max(0, dy)));
            double ux = dy / turn * tw, uy = -dx / turn * tw, vx = -ry / turn * th, vy = rx / turn * th, nx = rn / tw, ny = dn / th;
            // a hair over the edge, so two sides that meet leave no gap between them
            double lap = 1e-6;
            for (int j = top; j <= bottom; j++) {
                double oy = j + .5 - y, ox = left + .5 - x, u = ox * ux + oy * uy, v = ox * vx + oy * vy;
                for (int i = left, at = j * w + left; i <= right; i++, at++, u += ux, v += vx) {
                    if (u < -lap || v < -lap || u > tw + lap || v > th + lap) continue;
                    float z = (float) (n + u * nx + v * ny);
                    if (z <= near[at]) continue;
                    int fx = tu + Math.clamp((int) u, 0, tw - 1), fy = tv + Math.clamp((int) v, 0, th - 1);
                    int p = fx < fw && fy < fh ? from[fy * fw + fx] : 0, a = solid ? 255 : p >>> 24;
                    if (a < 26) continue;
                    int r = (p >> 16 & 255) * light >> 8, g = (p >> 8 & 255) * light >> 8, b = (p & 255) * light >> 8;
                    if (a < 255 && out[at] != 0) {
                        int o = out[at];
                        r = (r * a + (o >> 16 & 255) * (255 - a)) / 255;
                        g = (g * a + (o >> 8 & 255) * (255 - a)) / 255;
                        b = (b * a + (o & 255) * (255 - a)) / 255;
                        a = 255;
                    }
                    out[at] = a << 24 | r << 16 | g << 8 | b;
                    near[at] = z;
                }
            }
        }
    }

    private double depth(double x, double y, double z) { return (-x * sinY + z * cosY) * cosP + y * sinP; }
    private double px(double x, double z) { return cx + (x * cosY + z * sinY) * size; }
    private double py(double x, double y, double z) { return ground - (y * cosP - (-x * sinY + z * cosY) * sinP) * size; }

    /** How bright a side is: the light stands in front of the player you see, above and a little to the left. */
    private double light(double ax, double ay, double az, double bx, double by, double bz, double cx, double cy, double cz, boolean back) {
        double ux = bx - ax, uy = by - ay, uz = bz - az, wx = cx - ax, wy = cy - ay, wz = cz - az;
        double nx = wy * uz - wz * uy, ny = wz * ux - wx * uz, nz = wx * uy - wy * ux, len = Math.sqrt(nx * nx + ny * ny + nz * nz) * (back ? -1 : 1);
        double fx = (nx * cosY + nz * sinY) / len, fz = (-nx * sinY + nz * cosY) / len;
        return Math.clamp(.70 + .34 * Math.max(0, -.28 * fx + .55 * ny / len + .80 * fz), 0, 1);
    }

    /** A still picture for a card, drawn three times the size and made smaller so its edges are smooth. */
    static BufferedImage still(BufferedImage skin, boolean slim, int w, int h, double yaw) { return still(skin, slim, w, h, yaw, null); }

    /** {@link #still} wearing a cape (null = none). */
    static BufferedImage still(BufferedImage skin, boolean slim, int w, int h, double yaw, BufferedImage cape) {
        return still(new SkinModel(skin, slim, cape), w, h, yaw, 36.5);
    }

    /** {@link #still} of a dressed player; {@code tall} = how many skin pixels fit in the height. */
    static BufferedImage still(SkinModel model, int w, int h, double yaw, double tall) {
        int k = 3;
        double size = h * k / tall;
        return smaller(model.render(null, w * k, h * k, w * k / 2.0, h * k - size * 1.8, size, yaw, .14, .14), k, null);
    }

    /** Only the coloured boxes (a hat, wings, a pet), in the middle of the picture and as big as fits. */
    BufferedImage parts(int w, int h, double yaw, double pitch) {
        int k = 3;
        cx = 0; ground = 0; size = 1;
        cosY = Math.cos(yaw); sinY = Math.sin(yaw); cosP = Math.cos(pitch); sinP = Math.sin(pitch);
        double x0 = 1e9, x1 = -1e9, y0 = 1e9, y1 = -1e9;
        for (double[] p : parts) for (int i = 0; i < 24; i += 3) {
            double x = px(p[i], p[i + 2]), y = py(p[i], p[i + 1], p[i + 2]);
            x0 = Math.min(x0, x); x1 = Math.max(x1, x); y0 = Math.min(y0, y); y1 = Math.max(y1, y);
        }
        if (x1 < x0) return new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        double s = Math.min(w * k / (x1 - x0), h * k / (y1 - y0)) * .97;
        return smaller(render(null, w * k, h * k, w * k / 2.0 - (x0 + x1) / 2 * s, h * k / 2.0 - (y0 + y1) / 2 * s, s, yaw, pitch, 0), k, null);
    }

    /** {@code big} with every {@code k} x {@code k} pixels as one: smooth edges, sharp skin pixels. */
    static BufferedImage smaller(BufferedImage big, int k, BufferedImage into) {
        int w = big.getWidth() / k, h = big.getHeight() / k;
        if (into == null || into.getWidth() != w || into.getHeight() != h) into = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        int[] in = pixels(big), row = pixels(into);
        int bw = big.getWidth(), all = k * k;
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int first = in[y * k * bw + x * k], a = 0, r = 0, g = 0, b = 0;
                if (k == 2) {                                        // most squares are one colour, or empty
                    int at = y * 2 * bw + x * 2;
                    if (in[at + 1] == first && in[at + bw] == first && in[at + bw + 1] == first) { row[y * w + x] = first; continue; }
                }
                for (int j = 0; j < k; j++) for (int i = 0, at = (y * k + j) * bw + x * k; i < k; i++, at++) {
                    int p = in[at], q = p >>> 24;
                    a += q; r += (p >> 16 & 255) * q; g += (p >> 8 & 255) * q; b += (p & 255) * q;
                }
                row[y * w + x] = a == 0 ? 0 : a / all << 24 | r / a << 16 | g / a << 8 | b / a;
            }
        }
        return into;
    }
}
