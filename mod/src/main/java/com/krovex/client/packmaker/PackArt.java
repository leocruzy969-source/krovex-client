package com.krovex.client.packmaker;

import com.krovex.client.packmaker.Px.Shades;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RadialGradientPaint;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static com.krovex.client.packmaker.Px.WHITE;
import static com.krovex.client.packmaker.Px.mix;
import static com.krovex.client.packmaker.Px.u8;

/**
 * Everything the web Pack Maker draws, ported from its script function by function (names kept in the comments):
 * recolouring real textures, the three item animations, hotbar / crosshair / bars / inventory screens, enchant glint,
 * low fire, the seamless sky, the pack cover and the block outline shader. Only the parts that work on the game's own
 * textures are here: the web version's built-in pixel art is not part of Krovex.
 */
public final class PackArt {
    private PackArt() {}

    static final int[][] STICK = {{137, 103, 39}, {104, 78, 30}, {73, 54, 21}, {40, 30, 11}};
    /**
     * The colours a handle is drawn with in the game's own tool textures: the stick (every material but netherite) and
     * netherite's dark grip. Matched (almost) exactly: a loose match also caught the dark shading of golden and copper
     * items and the outlines of iron, stone and netherite ones, which then kept their own brown / grey and showed up as
     * colours nobody picked (golden armor came out with orange-brown edges).
     */
    static final int[][] HANDLE_PX = {{137, 103, 39}, {104, 78, 30}, {73, 54, 21}, {40, 30, 11}, {47, 33, 34}, {96, 52, 50}, {115, 69, 67}};
    static final Map<String, int[][]> HANDLES = Map.of("wood", new int[][] {{59, 47, 42}, {112, 88, 72}},
            "dark", new int[][] {{22, 22, 28}, {62, 62, 76}}, "white", new int[][] {{150, 150, 162}, {236, 236, 242}});

    /** An item animation: style, frame count (lace always makes 63), ticks per frame, strength, tool sparks. */
    public record Anim(String style, int frames, int ft, double amp, boolean tool) {}

    // ------------------------------------------------------------------ vanRecolor

    /** vanRecolor(cv, r, {tool}): every pixel keeps its place and shading, only the colour ramp changes. */
    /** An armor trim material palette (8 x 1) in colour s; every pixel keeps its brightness so the trim keeps its shading. */
    public static Img trimPalette(Img v, Px.Shades s) {
        Img o = new Img(v.w, v.h);
        for (int i = 0; i < v.px.length; i++) {
            int p = v.px[i], a = p >>> 24;
            double l = Px.lum(new int[] {p >> 16 & 255, p >> 8 & 255, p & 255});
            int[] c = l > .5 ? Px.mix(s.A(), s.L(), Math.min(1, (l - .5) * 2.2)) : Px.mix(s.D(), s.A(), l * 2);
            o.px[i] = a << 24 | (c[0] & 255) << 16 | (c[1] & 255) << 8 | (c[2] & 255);
        }
        return o;
    }

    /**
     * A Bedwars block, cleaned up: the block keeps its own (team) colour but loses most of its noise. Wool, terracotta and
     * end stone become a soft flat fill with a faint bevel; glass becomes a clear pane with a thin frame. {@code edge}
     * (null = none) draws a 1-pixel border in that colour, the glass frame too. A pane top is only the frame strip.
     */
    public static Img bedwarsBlock(Img v, int[] edge, boolean glass, boolean pane) {
        int w = v.w, h = v.h;
        long r = 0, g = 0, b = 0, n = 0;
        for (int p : v.px) if ((p >>> 24) > 20) { r += p >> 16 & 255; g += p >> 8 & 255; b += p & 255; n++; }
        if (n == 0) return v;
        int[] avg = {(int) (r / n), (int) (g / n), (int) (b / n)};
        Img o = new Img(w, h);
        int bw = Math.max(1, w / 16);
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            int i = y * w + x, p = v.px[i];
            boolean border = x < bw || y < bw || x >= w - bw || y >= h - bw;
            int[] c;
            int a;
            if (pane) {                                                      // the pane's edge strip: same shape, frame colour
                if ((p >>> 24) == 0) continue;
                c = edge != null ? edge : Px.mix(avg, Px.WHITE, .35);
                a = 255;
            } else if (glass) {
                int[] tint = avg;
                if (border) { c = edge != null ? edge : Px.mix(tint, Px.WHITE, .35); a = 255; }
                else {
                    boolean shine = (x - y == w / 4 || x - y == w / 4 + bw || x - y == -w / 3);
                    c = shine ? Px.mix(tint, Px.WHITE, .7) : tint;
                    a = shine ? 150 : Math.max(36, Math.min(110, (p >>> 24) / 2));
                }
            } else {
                int[] own = {p >> 16 & 255, p >> 8 & 255, p & 255};
                c = Px.mix(own, avg, .78);                                    // most of the noise gone, a little texture kept
                boolean top = y < bw * 2 || x < bw * 2, low = y >= h - bw * 2 || x >= w - bw * 2;
                if (top) c = Px.mix(c, Px.WHITE, .1);
                else if (low) c = Px.mix(c, Px.BLACK, .12);
                if (border && edge != null) c = edge;
                a = 255;
            }
            o.px[i] = a << 24 | (Px.c8(c[0]) & 255) << 16 | (Px.c8(c[1]) & 255) << 8 | (Px.c8(c[2]) & 255);
        }
        return o;
    }

    /** Minecraft's font sheet with its white glyphs multiplied by colour c (the game draws the shadow from it). */
    public static Img tintFont(Img v, int[] c) {
        Img o = new Img(v.w, v.h);
        for (int i = 0; i < v.px.length; i++) {
            int p = v.px[i], a = p >>> 24;
            if (a == 0) continue;
            int r = (p >> 16 & 255) * c[0] / 255, g = (p >> 8 & 255) * c[1] / 255, b = (p & 255) * c[2] / 255;
            o.px[i] = a << 24 | r << 16 | g << 8 | b;
        }
        return o;
    }

    /**
     * AppleSkin's own pictures for a pack whose hunger icons are in the pack colour: assets/appleskin/textures/icons.png
     * (AppleSkin 3.x reads its saturation overlay from it: row y 0 = the four saturation steps, row y 9 = the same while
     * hungry, row y 18 = the exhaustion bar, 81 wide) and the tooltip's hunger outline sprite. The saturation outline is
     * traced around the outer edge of the icon shape (food_full over food_empty), so it always fits the icons, in a
     * lighter tone of the pack colour than the icons themselves.
     */
    public static Img[] appleSkin(Img full, Img empty, Recipe r) {
        Shades s = Px.shades(r.s("c1"));
        int[] ring = mix(s.L(), WHITE, 0.3), hungry = mix(mix(s.L(), new int[] {128, 190, 72}, 0.45), WHITE, 0.15);
        boolean[] shape = new boolean[81];
        for (Img i : new Img[] {empty, full}) {
            if (i == null) continue;
            for (int y = 0; y < 9; y++) for (int x = 0; x < 9; x++)
                if (x < i.w && y < i.h && (i.get(x, y) >>> 24) >= 24) shape[y * 9 + x] = true;
        }
        List<int[]> edge = new ArrayList<>();
        for (int y = 0; y < 9; y++)
            for (int x = 0; x < 9; x++) {
                if (!shape[y * 9 + x]) continue;
                boolean out = x == 0 || y == 0 || x == 8 || y == 8 || !shape[y * 9 + x - 1] || !shape[y * 9 + x + 1] || !shape[(y - 1) * 9 + x] || !shape[(y + 1) * 9 + x];
                if (out) edge.add(new int[] {x, y});
            }
        // steps fill from the bottom-right, the way AppleSkin's own outline grows
        edge.sort((a, b) -> Integer.compare(b[0] + b[1], a[0] + a[1]));
        Img icons = new Img(256, 256), tip = new Img(9, 9);
        for (int step = 0; step < 4; step++) {
            int n = (int) Math.ceil(edge.size() * (step + 1) / 4.0);
            for (int k = 0; k < n; k++) {
                int[] e = edge.get(k);
                icons.set(step * 9 + e[0], e[1], Px.argb(ring));
                icons.set(step * 9 + e[0], 9 + e[1], Px.argb(hungry));
            }
        }
        for (int[] e : edge) tip.set(e[0], e[1], Px.argb(ring));
        for (int y = 18; y < 27; y++) for (int x = 0; x < 81; x++) if ((x + y) % 2 == 1) icons.set(x, y, Px.argb(ring, 125 / 255.0));
        return new Img[] {icons, tip};
    }

    public static Img recolor(Img cv, Recipe r, boolean tool) {
        Img c = cv.copy();
        int[] d = c.px;
        int W = c.w;
        Shades s = Px.shades(r.s("c1")), t = r.b("two") ? Px.shades(r.s("c2")) : null;
        double hint = r.n("hint") / 100;
        int[][] R1 = ramp(s, r), R2 = t != null ? ramp(t, r) : null;
        double lo = 255, hi = 0;
        for (int p : d) {
            if ((p >>> 24) < 8 || (tool && isStick(p))) continue;
            double l = lum(p);
            if (l < lo) lo = l;
            if (l > hi) hi = l;
        }
        double span = Math.max(1, hi - lo);
        String handle = r.s("handle");
        int[][] hd = handle.equals("pack") ? new int[][] {mix(s.D(), Px.BLACK, 0.35), s.D()} : HANDLES.get(handle);
        for (int i = 0; i < d.length; i++) {
            int p = d[i];
            if ((p >>> 24) < 8) continue;
            int[] col;
            if (tool && isStick(p)) {
                if (handle.equals("wood") || hd == null) continue;
                col = mix(hd[0], hd[1], Math.min(1, lum(p) / 110));
            } else {
                double v = (lum(p) - lo) / span;
                col = at(R1, v);
                if (R2 != null) col = mix(col, at(R2, v), (double) (i % W) / Math.max(1, W - 1));
                if (hint != 0) col = mix(col, new int[] {p >> 16 & 255, p >> 8 & 255, p & 255}, hint);
            }
            d[i] = p & 0xFF000000 | u8(col[0]) << 16 | u8(col[1]) << 8 | u8(col[2]);
        }
        return c;
    }

    private static int[][] ramp(Shades q, Recipe r) {
        return new int[][] {r.s("edge").equals("black") ? new int[] {8, 8, 10} : mix(q.D(), Px.BLACK, 0.6), q.D(), q.A(), q.L(), mix(q.L(), WHITE, 0.7)};
    }

    private static double lum(int p) { return 0.299 * (p >> 16 & 255) + 0.587 * (p >> 8 & 255) + 0.114 * (p & 255); }

    private static boolean isStick(int p) {
        int r = p >> 16 & 255, g = p >> 8 & 255, b = p & 255;
        for (int[] k : HANDLE_PX) if (Math.abs(r - k[0]) + Math.abs(g - k[1]) + Math.abs(b - k[2]) <= 3) return true;
        return false;
    }

    private static int[] at(int[][] R, double v) {
        double p = Math.min(3.999, Math.max(0, v * 4));
        int i0 = (int) Math.floor(p);
        return mix(R[i0], R[i0 + 1], p - i0);
    }

    // ------------------------------------------------------------------ animations

    /** animTex(base, r, anim). */
    public static Tex animate(Img base, Recipe r, Anim anim) {
        if (anim == null) return Tex.of(base);
        return anim.style().equals("lace") ? lace(base, r, anim) : sweep(base, anim);
    }

    /** animateCv: shimmer sweep, pulse or sparkle over 12 frames. */
    static Tex sweep(Img cv, Anim anim) {
        int n = cv.w;
        if (cv.h != n) return Tex.of(cv);
        int F = anim.frames();
        Img c = new Img(n, n * F);
        double k = 16.0 / n;
        for (int f = 0; f < F; f++)
            for (int y = 0; y < n; y++)
                for (int q = 0; q < n; q++) {
                    int p = cv.px[y * n + q];
                    int o = (f * n + y) * n + q;
                    c.px[o] = p;
                    if ((p >>> 24) < 8) continue;
                    int gx = (int) Math.floor(q * k), gy = (int) Math.floor(y * k);
                    double m;
                    if (anim.style().equals("pulse")) m = anim.amp() * (0.5 + 0.5 * Math.sin(2 * Math.PI * f / F));
                    else if (anim.style().equals("sparkle")) {
                        int h = (gx * 7349 + gy * 9151 + 527) % 97;
                        m = (h % 4 == 0 && ((f + h) % F) < 2) ? anim.amp() : 0;
                    } else {
                        double pos = -3 + f * 40.0 / F;
                        m = Math.abs(gx + gy - pos) < 1.6 ? anim.amp() : 0;
                    }
                    if (m != 0) {
                        int r = p >> 16 & 255, g = p >> 8 & 255, b = p & 255;
                        c.px[o] = p & 0xFF000000 | u8(r + (255 - r) * m) << 16 | u8(g + (255 - g) * m) << 8 | u8(b + (255 - b) * m);
                    }
                }
        return new Tex(c, F, anim.ft());
    }

    /**
     * laceAnim: flowing light lines inside the item and flickering wisps around its outline, 63 frames with a margin
     * of 2 texture pixels on every side, the way animated packs are built.
     */
    static Tex lace(Img cv, Recipe r, Anim anim) {
        int n = cv.w;
        if (cv.h != n) return Tex.of(cv);
        int sc = Math.max(1, (int) Px.jr(n / 16.0)), P = 2 * sc, N = n + 2 * P, NF = 63;
        double W2 = 2 * Math.PI / NF, N16 = (double) N / sc, k = anim.amp(), cy = N16 / 2 - 0.5, outside = anim.tool() ? 0.9 : 0.75;
        int[] src = cv.px;
        byte[] m = new byte[N * N];
        for (int y = 0; y < n; y++) for (int x = 0; x < n; x++) if ((src[y * n + x] >>> 24) > 0) m[(y + P) * N + x + P] = 1;
        int[] dOut = relax(m, N, 3 * sc, false), dIn = relax(m, N, sc, true);
        Shades sh = Px.shades(r.s("c1")), t2 = r.b("two") ? Px.shades(r.s("c2")) : sh;
        int[] WH = mix(WHITE, t2.L(), 0.4), SIL = mix(new int[] {219, 224, 240}, sh.L(), 0.5);
        double[] OC = {WH[0] * 0.6 + SIL[0] * 0.4, WH[1] * 0.6 + SIL[1] * 0.4, WH[2] * 0.6 + SIL[2] * 0.4};
        List<int[]> cells = new ArrayList<>();
        for (int y = 0; y < N16 / 2; y++) for (int x = 0; x < N16; x++) if (m[y * sc * N + x * sc] != 0) cells.add(new int[] {y, x});
        Img c = new Img(N, N * NF);
        int[] d = new int[N * N * 4];
        for (int f = 0; f < NF; f++) {
            java.util.Arrays.fill(d, 0);
            for (int Y = 0; Y < N; Y++)
                for (int X = 0; X < N; X++) {
                    int i = Y * N + X, o = i * 4;
                    double xx = (double) X / sc, yy = (double) Y / sc;
                    if (m[i] != 0) {
                        int s = src[(Y - P) * n + (X - P)];
                        int sr = s >> 16 & 255, sg = s >> 8 & 255, sb = s & 255;
                        double g = Math.sin(xx * 0.9 + yy * 0.55 + Math.sin(yy * 0.7 + 3 * W2 * f) * 1.6 - 4 * W2 * f) + 0.6 * Math.sin(xx * 0.5 - yy * 1.1 + 3 * W2 * f);
                        double kk = cl(((g > 0.95 ? 0.9 : 0) + (dIn[i] <= sc ? 0.25 + 0.2 * Math.sin(4 * W2 * f + xx * 0.6) : 0)) * k);
                        d[o] = u8(sr + (WH[0] - sr) * kk);
                        d[o + 1] = u8(sg + (WH[1] - sg) * kk);
                        d[o + 2] = u8(sb + (WH[2] - sb) * kk);
                        d[o + 3] = s >>> 24;
                    } else {
                        int dd = (int) Math.ceil((double) dOut[i] / sc);
                        if (dd < 1 || dd > 3) continue;
                        double ang = Math.atan2(yy - cy, xx - cy);
                        double v = 0.5 + 0.5 * Math.sin(ang * 5 + 7 * W2 * f) * Math.sin(ang * 3 - 5 * W2 * f + dd);
                        double up = cl(0.35 + 0.65 * ((cy - yy) / N16 + 0.5));
                        double A = (dd == 1 ? cl(v * 1.2) * 0.85 : dd == 2 ? cl((v - 0.45) * 2.2) * 0.7 * up : cl((v - 0.7) * 3) * 0.6 * up) * outside * k;
                        if (A > 0.02) { d[o] = u8(OC[0]); d[o + 1] = u8(OC[1]); d[o + 2] = u8(OC[2]); d[o + 3] = u8(A * 255); }
                    }
                }
            if (anim.tool() && !cells.isEmpty())
                for (int e = 0; e < 3; e++) {
                    int age = (f + e * 5) % 16;
                    int[] q = cells.get((e * 37) % cells.size());
                    double a = Math.max(0, 1 - age / 16.0) * k;
                    int gy = q[0] - 2 - age / 3, gx = q[1] + ((age / 5) % 2);
                    for (int dy = 0; dy < sc; dy++)
                        for (int dx = 0; dx < sc; dx++) {
                            int Y = gy * sc + dy, X = gx * sc + dx;
                            if (Y < 0 || X < 0 || Y >= N || X >= N || a <= 0) continue;
                            int o = (Y * N + X) * 4;
                            if (d[o + 3] > 0) {
                                d[o] = u8(d[o] + (WH[0] - d[o]) * a);
                                d[o + 1] = u8(d[o + 1] + (WH[1] - d[o + 1]) * a);
                                d[o + 2] = u8(d[o + 2] + (WH[2] - d[o + 2]) * a);
                                d[o + 3] = u8(Math.max(d[o + 3], a * 255));
                            } else { d[o] = WH[0]; d[o + 1] = WH[1]; d[o + 2] = WH[2]; d[o + 3] = u8(a * 255); }
                        }
                }
            int base = f * N * N;
            for (int i = 0; i < N * N; i++) {
                int o = i * 4;
                c.px[base + i] = d[o + 3] == 0 ? 0 : d[o + 3] << 24 | d[o] << 16 | d[o + 1] << 8 | d[o + 2];
            }
        }
        return new Tex(c, NF, anim.ft());
    }

    private static double cl(double v) { return Math.min(1, Math.max(0, v)); }

    /** relax(seed, steps): 4-neighbour distance (capped) from the seed cells. */
    private static int[] relax(byte[] m, int N, int steps, boolean invert) {
        int[] d = new int[N * N];
        for (int i = 0; i < d.length; i++) d[i] = ((m[i] != 0) != invert) ? 0 : 99;
        for (int st = 0; st < steps; st++) {
            int[] o = d.clone();
            for (int y = 0; y < N; y++)
                for (int x = 0; x < N; x++) {
                    int i = y * N + x, v = o[i];
                    if (y > 0) v = Math.min(v, o[i - N] + 1);
                    if (y < N - 1) v = Math.min(v, o[i + N] + 1);
                    if (x > 0) v = Math.min(v, o[i - 1] + 1);
                    if (x < N - 1) v = Math.min(v, o[i + 1] + 1);
                    d[i] = Math.min(255, v);
                }
        }
        return d;
    }

    // ------------------------------------------------------------------ HUD

    static RoundRectangle2D.Double rr(double x, double y, double w, double h, double r) { return new RoundRectangle2D.Double(x, y, w, h, 2 * r, 2 * r); }

    /** drawHotbar(r): 728 x 88. */
    public static Img hotbar(Recipe r) {
        Img c = new Img(728, 88);
        Graphics2D g = c.g();
        var shape = rr(2, 2, 724, 84, 22);
        g.setColor(new Color(10, 10, 14, (int) Px.jr((r.s("hotbar").equals("solid") ? 0.86 : 0.42) * 255)));
        g.fill(shape);
        g.setStroke(new BasicStroke(3));
        String o = r.s("outline");
        g.setColor(o.equals("pack") ? Px.awt(Px.shades(r.s("c1")).A()) : o.equals("white") ? Color.WHITE : new Color(200, 200, 205, 242));
        g.draw(shape);
        g.dispose();
        return c;
    }

    /** drawSelection(r): 96 x 92. */
    public static Img selection(Recipe r) {
        Img c = new Img(96, 92);
        Graphics2D g = c.g();
        boolean p = r.s("sel").equals("pack");
        int[] a = Px.shades(r.s("c1")).L();
        var shape = rr(4, 4, 88, 84, 20);
        g.setColor(p ? Px.awt(a, 0.16) : new Color(255, 255, 255, 36));
        g.fill(shape);
        g.setStroke(new BasicStroke(6));
        g.setColor(p ? Px.awt(a) : Color.WHITE);
        g.draw(shape);
        g.dispose();
        return c;
    }

    /** The off-hand slot next to the hotbar in the hotbar's look: 116 x 96 (4 x the 29 x 24 sprite), the slot on the left or right. */
    public static Img offhand(Recipe r, boolean left) {
        Img c = new Img(116, 96);
        Graphics2D g = c.g();
        var shape = rr(left ? 2 : 30, 6, 84, 84, 22);          // vanilla: the slot is x 0..22 (left) or 7..29 (right), y 1..23
        g.setColor(new Color(10, 10, 14, (int) Px.jr((r.s("hotbar").equals("solid") ? 0.86 : 0.42) * 255)));
        g.fill(shape);
        g.setStroke(new BasicStroke(3));
        String o = r.s("outline");
        g.setColor(o.equals("pack") ? Px.awt(Px.shades(r.s("c1")).A()) : o.equals("white") ? Color.WHITE : new Color(200, 200, 205, 242));
        g.draw(shape);
        g.dispose();
        return c;
    }

    /** A menu button, 200 x 20 (nine-slice, border 3): 0 normal, 1 hovered, 2 disabled. "pack" fills with the pack colour, "glass" is dark with a pack-colour edge. */
    public static Img button(Recipe r, int state) {
        Img c = new Img(200, 20);
        Shades s = Px.shades(r.s("c1")), t = r.b("two") ? Px.shades(r.s("c2")) : s;
        boolean glass = r.s("buttons").equals("glass");
        for (int y = 0; y < 20; y++)
            for (int x = 0; x < 200; x++) {
                boolean corner = (x == 0 || x == 199) && (y == 0 || y == 19);
                if (corner) continue;
                boolean edge = x == 0 || x == 199 || y == 0 || y == 19;
                int[] col;
                double a;
                if (state == 2) { col = edge ? new int[] {70, 70, 78} : new int[] {28, 28, 33}; a = edge ? 0.85 : 0.75; }
                else if (edge) { col = state == 1 ? WHITE : glass ? s.A() : mix(s.D(), Px.BLACK, 0.35); a = 1; }
                else {
                    double v = y / 19.0, k = (double) x / 199;
                    if (glass) { col = mix(new int[] {14, 14, 20}, s.D(), state == 1 ? 0.45 : 0.22); col = mix(col, Px.BLACK, v * 0.25); a = 0.82; }
                    else {
                        int[] top = state == 1 ? s.L() : s.A(), bottom = state == 1 ? s.A() : s.D();
                        col = mix(top, bottom, v);
                        if (t != s) col = mix(col, mix(t.L(), t.D(), v), k * 0.8);
                        a = 1;
                    }
                    if (y == 1) col = mix(col, WHITE, 0.25);
                }
                c.blend(x, y, col[0], col[1], col[2], a);
            }
        return c;
    }

    /** drawCrosshair(style): 15 x 15, white. */
    public static Img crosshair(String style) {
        Img c = new Img(15, 15);
        switch (style) {
            case "dot" -> c.fill(6, 6, 3, 3, WHITE);
            case "thin" -> { c.fill(2, 7, 4, 1, WHITE); c.fill(9, 7, 4, 1, WHITE); c.fill(7, 2, 1, 4, WHITE); c.fill(7, 9, 1, 4, WHITE); }
            case "ring" -> {
                for (int y = 0; y < 15; y++) for (int q = 0; q < 15; q++) { double d = Math.hypot(q - 7, y - 7); if (d > 2.5 && d <= 3.6) c.fill(q, y, 1, 1, WHITE); }
                c.fill(7, 7, 1, 1, WHITE);
            }
            case "x" -> { for (int i = 0; i < 7; i++) if (i != 3) { c.fill(4 + i, 4 + i, 1, 1, WHITE); c.fill(10 - i, 4 + i, 1, 1, WHITE); } c.fill(7, 7, 1, 1, WHITE); }
            case "corners" -> {
                for (int[] k : new int[][] {{3, 3, 1, 1}, {11, 3, -1, 1}, {3, 11, 1, -1}, {11, 11, -1, -1}}) {
                    c.fill(k[0], k[1], 1, 1, WHITE);
                    c.fill(k[0] + k[2], k[1], 1, 1, WHITE);
                    c.fill(k[0], k[1] + k[3], 1, 1, WHITE);
                }
                c.fill(7, 7, 1, 1, WHITE);
            }
            case "square" -> { c.fill(4, 4, 7, 1, WHITE); c.fill(4, 10, 7, 1, WHITE); c.fill(4, 5, 1, 5, WHITE); c.fill(10, 5, 1, 5, WHITE); }
            default -> { c.fill(4, 7, 7, 1, WHITE); c.fill(7, 4, 1, 7, WHITE); }
        }
        return c;
    }

    /** drawXp(r): background and progress, 182 x 5 each. */
    public static Img[] xp(Recipe r) {
        Shades s = Px.shades(r.s("c1"));
        Img bg = new Img(182, 5), fill = new Img(182, 5);
        pixelRoundRect(bg, 0, 0, 182, 5, 2, new double[] {10, 10, 14, 0.6}, new double[] {205, 205, 210, 0.8}, 1);
        fill.fill(1, 1, 180, 3, s.A());
        fill.fill(1, 1, 180, 1, s.L());
        fill.fill(1, 3, 180, 1, s.D());
        return new Img[] {bg, fill};
    }

    /** pixelRoundRect: a rounded rectangle pixel by pixel (fill and stroke as rgba, either may be null). */
    static void pixelRoundRect(Img x, int X, int Y, int w, int h, double rad, double[] fill, double[] stroke, int sw) {
        for (int py = Y; py < Y + h; py++)
            for (int pxx = X; pxx < X + w; pxx++) {
                if (!inside(pxx, py, X, Y, w, h, rad)) continue;
                boolean inner = inside(pxx, py, X + sw, Y + sw, w - 2 * sw, h - 2 * sw, Math.max(0, rad - sw));
                double[] col = inner ? fill : stroke;
                if (col == null) continue;
                x.blend(pxx, py, (int) col[0], (int) col[1], (int) col[2], col[3]);
            }
    }

    private static boolean inside(double px, double py, double x0, double y0, double ww, double hh, double r) {
        if (px < x0 || py < y0 || px >= x0 + ww || py >= y0 + hh) return false;
        double cx = px + 0.5 < x0 + r ? x0 + r : (px + 0.5 > x0 + ww - r ? x0 + ww - r : px + 0.5);
        double cy = py + 0.5 < y0 + r ? y0 + r : (py + 0.5 > y0 + hh - r ? y0 + hh - r : py + 0.5);
        double dx = px + 0.5 - cx, dy = py + 0.5 - cy;
        return dx * dx + dy * dy <= r * r;
    }

    private static final double[] GRAY = {205, 205, 210, 0.92};

    private static void slotBox(Img x, int X, int Y) {
        pixelRoundRect(x, X - 1, Y - 1, 18, 18, 3, new double[] {255, 255, 255, 0.06}, new double[] {255, 255, 255, 0.30}, 1);
    }

    /** drawInventory(): the clear inventory screen, 256 x 256. */
    public static Img inventory() {
        Img c = new Img(256, 256);
        pixelRoundRect(c, 0, 0, 176, 166, 7, new double[] {14, 14, 18, 0.30}, GRAY, 1);
        pixelRoundRect(c, 25, 7, 51, 72, 3, new double[] {0, 0, 0, 0.22}, new double[] {255, 255, 255, 0.22}, 1);
        for (int i = 0; i < 4; i++) slotBox(c, 8, 8 + 18 * i);
        slotBox(c, 77, 62);
        for (int i = 0; i < 2; i++) for (int j = 0; j < 2; j++) slotBox(c, 98 + 18 * i, 18 + 18 * j);
        slotBox(c, 154, 28);
        int[][] arrow = {{136, 35, 10, 2}, {144, 33, 2, 6}, {146, 34, 1, 4}, {147, 35, 1, 2}};
        for (int[] a : arrow) c.fill(a[0], a[1], a[2], a[3], 255, 255, 255, 0.45);
        for (int i = 0; i < 9; i++) { for (int j = 0; j < 3; j++) slotBox(c, 8 + 18 * i, 84 + 18 * j); slotBox(c, 8 + 18 * i, 142); }
        return c;
    }

    /** drawChest(): the clear large chest screen (generic_54). */
    public static Img chest() {
        Img c = new Img(256, 256);
        pixelRoundRect(c, 0, 0, 176, 222, 7, new double[] {14, 14, 18, 0.30}, GRAY, 1);
        for (int i = 0; i < 9; i++) {
            for (int j = 0; j < 6; j++) slotBox(c, 8 + 18 * i, 18 + 18 * j);
            for (int j = 0; j < 3; j++) slotBox(c, 8 + 18 * i, 140 + 18 * j);
            slotBox(c, 8 + 18 * i, 198);
        }
        return c;
    }

    /** drawContainer(h, slots, invY). */
    public static Img container(int h, List<int[]> slots, int invY) {
        Img c = new Img(256, 256);
        pixelRoundRect(c, 0, 0, 176, h, 7, new double[] {14, 14, 18, 0.30}, GRAY, 1);
        for (int[] q : slots) slotBox(c, q[0], q[1]);
        for (int i = 0; i < 9; i++) { for (int j = 0; j < 3; j++) slotBox(c, 8 + 18 * i, invY + 18 * j); slotBox(c, 8 + 18 * i, invY + 58); }
        return c;
    }

    private static List<int[]> slotGrid(int x0, int y0, int w, int h) {
        List<int[]> a = new ArrayList<>();
        for (int j = 0; j < h; j++) for (int i = 0; i < w; i++) a.add(new int[] {x0 + 18 * i, y0 + 18 * j});
        return a;
    }

    /** STATIONS: name -> {height, slots, inventory y}, in the web version's order. */
    public record Station(int h, List<int[]> slots, int invY) {}
    public static final Map<String, Station> STATIONS = new LinkedHashMap<>();
    static {
        List<int[]> furn = List.of(new int[] {56, 17}, new int[] {56, 53}, new int[] {116, 35});
        List<int[]> craft = new ArrayList<>(slotGrid(30, 17, 3, 3));
        craft.add(new int[] {124, 35});
        STATIONS.put("crafting_table", new Station(166, craft, 84));
        STATIONS.put("furnace", new Station(166, furn, 84));
        STATIONS.put("blast_furnace", new Station(166, furn, 84));
        STATIONS.put("smoker", new Station(166, furn, 84));
        STATIONS.put("anvil", new Station(166, List.of(new int[] {27, 47}, new int[] {76, 47}, new int[] {134, 47}), 84));
        STATIONS.put("shulker_box", new Station(166, slotGrid(8, 18, 9, 3), 84));
        STATIONS.put("dispenser", new Station(166, slotGrid(62, 17, 3, 3), 84));
        STATIONS.put("hopper", new Station(133, slotGrid(44, 20, 5, 1), 51));
    }

    // ------------------------------------------------------------------ glint, fire

    /** drawGlint(r, phase): soft glow 128 x 128, the other styles 64 x 64. */
    public static Img glint(Recipe r, double phase) {
        String style = r.s("glintStyle");
        boolean soft = style.isEmpty() || style.equals("soft");
        int n = soft ? 128 : 64;
        Img c = new Img(n, n);
        double gain = (r.n("glintPct") == 0 ? 135 : r.n("glintPct")) / 100;
        double[] h1 = Px.rgbToHsl(Px.hexToRgb(r.s("c1")));
        int[] a = Px.hslToRgb(h1[0], Math.max(h1[1], 0.15), Math.max(h1[2], 0.42)), b = a;
        if (r.b("two")) { double[] h2 = Px.rgbToHsl(Px.hexToRgb(r.s("c2"))); b = Px.hslToRgb(h2[0], Math.max(h2[1], 0.15), Math.max(h2[2], 0.42)); }
        double TP = Math.PI * 2 / n;
        for (int y = 0; y < n; y++)
            for (int q = 0; q < n; q++) {
                double v, core = 0;
                double g = Integer.toUnsignedLong((q * 73856093) ^ (y * 19349663)) % 100 / 100.0;
                if (soft) {
                    double a1 = Math.sin(TP * (2 * q + y) + 0.9 * Math.sin(TP * 2 * y) + phase), a2 = Math.sin(TP * (q - 2 * y) + 1.3 + phase * 0.5);
                    v = Math.pow(Math.max(0, a1), 2.2) * (0.3 + 0.7 * Math.pow(0.5 + 0.5 * a2, 1.5));
                    core = Math.min(0.8, v * v * 1.1);
                } else if (style.equals("sparkle")) {
                    v = g > 0.9 ? 1 : (g > 0.8 ? 0.45 : 0.06);
                    v *= 0.7 + 0.3 * Math.sin(TP * (q + y) * 2 + phase);
                } else if (style.equals("wave")) {
                    v = 0.5 + 0.5 * Math.sin(TP * q * 2 + 2.2 * Math.sin(TP * y * 2 + phase));
                    v = Math.pow(v, 2.2);
                } else {
                    v = 0.5 + 0.5 * Math.sin(TP * (2 * q + y) * 2 + phase);
                    v *= 0.6 + 0.4 * Math.sin(TP * (q - 3 * y) + 1.7);
                    v = Math.pow(Math.max(0, v), 1.6);
                    v *= 0.82 + 0.18 * g;
                }
                v = Math.min(1, Math.max(0, v) * gain);
                int[] col = mix(mix(a, b, 0.5 - 0.5 * Math.cos(TP * q)), WHITE, core);
                c.px[y * n + q] = 0xFF000000 | u8(col[0] * v) << 16 | u8(col[1] * v) << 8 | u8(col[2] * v);
            }
        return c;
    }

    /** makeGlint(r, phase, which): "Vanilla pattern" recolours the game's own glint, the other styles are drawn. */
    public static Img makeGlint(Recipe r, double phase, Img vanillaGlint) {
        if (!r.s("glintStyle").equals("vanilla") || vanillaGlint == null) return glint(r, phase);
        Img c = vanillaGlint.copy();
        double gain = (r.n("glintPct") == 0 ? 135 : r.n("glintPct")) / 100;
        double[] h1 = Px.rgbToHsl(Px.hexToRgb(r.s("c1")));
        int[] a = Px.hslToRgb(h1[0], Math.max(h1[1], 0.15), Math.max(h1[2], 0.42));
        int mx = 1;
        for (int p : c.px) mx = Math.max(mx, Math.max(p >> 16 & 255, Math.max(p >> 8 & 255, p & 255)));
        for (int i = 0; i < c.px.length; i++) {
            int p = c.px[i];
            double v2 = Math.min(1, Math.max(p >> 16 & 255, Math.max(p >> 8 & 255, p & 255)) / (double) mx * gain);
            c.px[i] = p & 0xFF000000 | u8(a[0] * v2) << 16 | u8(a[1] * v2) << 8 | u8(a[2] * v2);
        }
        return c;
    }

    /** makeFire(r, phase, which): low fire = the top 40% of every frame of the game's fire, moved to the bottom. */
    public static Tex makeFire(Recipe r, Img v) {
        if (v == null || v.h < v.w) return null;
        int w = v.w, F = v.h / w, keep = (int) Px.jr(w * 0.4);
        Img c = new Img(w, w * F);
        for (int f = 0; f < F; f++)
            for (int y = 0; y < keep; y++) System.arraycopy(v.px, (f * w + y) * w, c.px, (f * w + w - keep + y) * w, w);
        return new Tex(r.s("fire").equals("pack") ? recolor(c, r, false) : c, F, 1);
    }

    // ------------------------------------------------------------------ sky

    static double h3(int x, int y, int z) {
        int h = x * 374761393 ^ y * 668265263 ^ z * 1274126177;
        h = (h ^ (h >>> 13)) * 1274126177;
        return Integer.toUnsignedLong(h ^ (h >>> 16)) / 4294967296.0;
    }

    static double vnoise(double x, double y, double z) {
        int xi = (int) Math.floor(x), yi = (int) Math.floor(y), zi = (int) Math.floor(z);
        double xf = x - xi, yf = y - yi, zf = z - zi, u = xf * xf * (3 - 2 * xf), v = yf * yf * (3 - 2 * yf), w = zf * zf * (3 - 2 * zf);
        return l(l(l(h3(xi, yi, zi), h3(xi + 1, yi, zi), u), l(h3(xi, yi + 1, zi), h3(xi + 1, yi + 1, zi), u), v),
                l(l(h3(xi, yi, zi + 1), h3(xi + 1, yi, zi + 1), u), l(h3(xi, yi + 1, zi + 1), h3(xi + 1, yi + 1, zi + 1), u), v), w);
    }

    private static double l(double a, double b, double t) { return a + (b - a) * t; }

    static double fbm(double x, double y, double z, int o) {
        double a = 0.5, s = 0, n = 0;
        for (int i = 0; i < o; i++) { s += a * vnoise(x, y, z); n += a; x *= 2.03; y *= 2.03; z *= 2.03; a *= 0.5; }
        return s / n;
    }

    static double sstep(double a, double b, double v) { double t = Math.min(1, Math.max(0, (v - a) / (b - a))); return t * t * (3 - 2 * t); }

    private record SkyPal(Shades s, Shades t, int[] dark) {}

    /** skyColor: the colour depends only on the folded direction, so every face edge matches whichever way it turns. */
    static void skyColor(double dx, double dy, double dz, String style, SkyPal P, double[] out) {
        double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
        dx /= len; dy /= len; dz /= len;
        double ax = Math.abs(dx), az = Math.abs(dz), hi = Math.max(ax, az), lo = Math.min(ax, az), e = Math.abs(dy);
        if (PackSkies.color(style, hi, lo, e, P.s(), P.t(), P.dark(), out)) return;
        double[] c;
        if (style.equals("sunset")) {
            int[] horizon = mix(mix(P.s.L(), WHITE, 0.2), new int[] {255, 170, 90}, 0.35), top = mix(P.dark, P.t.D(), 0.55);
            int[] c0 = mix(horizon, top, Math.pow(e, 0.55));
            double streak = fbm(hi * 1.6 + 3.3, e * 14 + 1.1, lo * 1.6 + 2.2, 4);
            double band = sstep(0.55, 0.75, streak) * Math.exp(-Math.pow((e - 0.16) / 0.12, 2));
            c = d(mix(c0, mix(P.t.L(), WHITE, 0.4), band * 0.7));
        } else if (style.equals("aurora")) {
            int[] c0 = mix(P.dark, mix(P.dark, P.s.D(), 0.5), 1 - e);
            double wave = 0.38 + 0.16 * (fbm(hi * 1.3 + 4.1, 0.5, lo * 1.3 + 2.7, 3) - 0.5) * 2;
            double curtain = Math.exp(-Math.pow((e - wave) / 0.09, 2)) + 0.6 * Math.exp(-Math.pow((e - wave - 0.17) / 0.06, 2));
            double rays = 0.45 + 0.55 * fbm(hi * 14 + 1.9, e * 1.5, lo * 14 + 5.3, 2);
            double k = Math.min(1, curtain * rays * 1.25);
            int[] glow = mix(P.s.L(), P.t == P.s ? mix(P.s.L(), WHITE, 0.35) : P.t.L(), sstep(0.2, 0.7, e));
            c = new double[] {c0[0] + glow[0] * k, c0[1] + glow[1] * k, c0[2] + glow[2] * k};
            double sx = hi * 34 + 3.3, sy = e * 34 + 5.1, sz = lo * 34 + 8.7;
            int cx = (int) Math.floor(sx), cyy = (int) Math.floor(sy), cz = (int) Math.floor(sz);
            if (h3(cx, cyy, cz) > 0.992 && k < 0.3) { double bb = 0.7 * h3(cz, cx, cyy); c = new double[] {c[0] + 255 * bb, c[1] + 255 * bb, c[2] + 255 * bb}; }
        } else if (style.equals("clouds")) {
            int[] base = mix(mix(P.t.L(), WHITE, 0.5), mix(P.s.A(), P.s.D(), 0.35), Math.pow(e, 0.7));
            double n = fbm(hi * 2.4 + 7.3, e * 4.6 + 3.1, lo * 2.4 + 1.7, 5), cov = sstep(0.5, 0.7, n) * (1 - 0.55 * sstep(0.7, 1, e));
            double lit = fbm(hi * 5 + 11, e * 8 + 2, lo * 5 + 6, 3);
            c = d(mix(base, mix(mix(WHITE, P.t.L(), 0.3), WHITE, lit), cov));
        } else if (style.equals("gradient")) {
            int[] c0 = mix(P.t.L(), P.s.D(), Math.pow(e, 0.75));
            double n = fbm(hi * 2 + 7.3, e * 2 + 3.1, lo * 2 + 1.7, 3) - 0.5;
            c = new double[] {c0[0] * (1 + n * 0.12), c0[1] * (1 + n * 0.12), c0[2] * (1 + n * 0.12)};
        } else {
            int[] c0 = mix(P.dark, mix(P.dark, P.s.D(), 0.7), 1 - e);
            double g = Math.pow(1 - e, 3) * 0.45;
            c = new double[] {c0[0] + P.t.A()[0] * g, c0[1] + P.t.A()[1] * g, c0[2] + P.t.A()[2] * g};
            if (style.equals("nebula")) {
                double n1 = fbm(hi * 2 + 7.3, e * 2 + 3.1, lo * 2 + 1.7, 5), n2 = fbm(hi * 3.1 + 21, e * 3.1 + 9, lo * 3.1 + 4, 4);
                double gg = Math.pow(Math.max(0, n1 - 0.36) / 0.64, 1.5), k = Math.pow(n2, 3);
                int[] b = P.t == P.s ? P.s.L() : P.t.A();
                c = new double[] {c[0] + P.s.A()[0] * gg * 1.2 + b[0] * k * 0.9, c[1] + P.s.A()[1] * gg * 1.2 + b[1] * k * 0.9, c[2] + P.s.A()[2] * gg * 1.2 + b[2] * k * 0.9};
            }
            double sx = hi * 34 + 3.3, sy = e * 34 + 5.1, sz = lo * 34 + 8.7;
            int cx = (int) Math.floor(sx), cyy = (int) Math.floor(sy), cz = (int) Math.floor(sz);
            double hv = h3(cx, cyy, cz);
            if (hv > 0.988) {
                double dd = Math.sqrt((sx - cx - 0.5) * (sx - cx - 0.5) + (sy - cyy - 0.5) * (sy - cyy - 0.5) + (sz - cz - 0.5) * (sz - cz - 0.5));
                double bb = Math.max(0, 1 - dd / 0.22) * (0.5 + 0.5 * h3(cz, cx, cyy));
                c = new double[] {c[0] + 255 * bb, c[1] + 255 * bb, c[2] + 255 * bb};
            }
        }
        out[0] = c[0]; out[1] = c[1]; out[2] = c[2];
    }

    private static double[] d(int[] c) { return new double[] {c[0], c[1], c[2]}; }

    /** renderSky(r, F): the 3 x 2 sky sheet (two caps, four sides) the optifine / mcpatcher sky format reads. */
    public static Img sky(Recipe r, int F, Runnable perRow) {
        Shades s = Px.shades(r.s("c1")), t = r.b("two") ? Px.shades(r.s("c2")) : s;
        SkyPal P = new SkyPal(s, t, mix(new int[] {5, 5, 10}, s.D(), 0.3));
        String style = r.s("sky");
        Img side = new Img(F, F), cap = new Img(F, F);
        double[] out = new double[3];
        for (int pass = 0; pass < 2; pass++) {
            Img cv = pass == 0 ? side : cap;
            for (int py = 0; py < F; py++) {
                if (perRow != null) perRow.run();
                for (int pxx = 0; pxx < F; pxx++) {
                    double u = (pxx + 0.5) / F * 2 - 1, v = (py + 0.5) / F * 2 - 1;
                    if (pass == 1) skyColor(u, 1, v, style, P, out); else skyColor(u, -v, 1, style, P, out);
                    cv.px[py * F + pxx] = 0xFF000000 | u8(out[0]) << 16 | u8(out[1]) << 8 | u8(out[2]);
                }
            }
        }
        Img c = new Img(F * 3, F * 2);
        c.draw(cap, 0, 0);
        c.draw(cap, F, 0);
        c.draw(side, 2 * F, 0);
        c.draw(side, 0, F);
        c.draw(side, F, F);
        c.draw(side, 2 * F, F);
        return c;
    }

    /** skySwatch(sky, w, h): a strip of one side, near the horizon. */
    public static Img skySwatch(Img sky, int w, int h) {
        Img c = new Img(w, h);
        int F = sky.w / 3;
        Graphics2D g = c.g();
        g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.drawImage(sky.img, 0, 0, w, h, 2 * F, (int) (F * 0.08), 3 * F, (int) (F * 0.08 + F * 0.42), null);
        g.dispose();
        return c;
    }

    // ------------------------------------------------------------------ cover

    /** drawCover(cv, r, texes, tag): 256 x 256 pack icon with the pack's items, ring / split styles, ANIMATED badge. */
    public static Img cover(Recipe r, List<Tex> texes, boolean tag) {
        int S = 256;
        Img c = new Img(S, S);
        Graphics2D x = c.g();
        Shades s = Px.shades(r.s("c1")), t = r.b("two") ? Px.shades(r.s("c2")) : s;
        x.setColor(new Color(0x0b, 0x0c, 0x11));
        x.fillRect(0, 0, S, S);
        int cells = 16;
        double cs = (double) S / cells;
        for (int j = 0; j < cells; j++)
            for (int i = 0; i < cells; i++) {
                double k = Math.max(0, 1 - Math.hypot(i - 7.5, j - 7.5) / 10.6);
                x.setColor(Px.awt(mix(mix(new int[] {11, 12, 17}, s.D(), k * 0.9), t.D(), r.b("two") ? (double) i / cells * k : 0)));
                x.fillRect((int) (i * cs), (int) (j * cs), (int) Math.ceil(cs), (int) Math.ceil(cs));
            }
        String style = r.s("coverStyle");
        if (style.equals("split")) {
            Path2D.Double tri = new Path2D.Double();
            tri.moveTo(S, 0); tri.lineTo(S, S); tri.lineTo(0, S); tri.closePath();
            x.setColor(Px.awt(mix(t.A(), Px.BLACK, 0.3), 0.55));
            x.fill(tri);
        }
        if (style.equals("ring")) {
            x.setColor(Px.awt(t.L(), 0.7));
            x.setStroke(new BasicStroke((float) Math.max(2, S * 0.045)));
            double rr = S * 0.37;
            x.draw(new Ellipse2D.Double(S / 2.0 - rr, S / 2.0 - rr, 2 * rr, 2 * rr));
        }
        if (tag) {
            Color c0 = Px.awt(t.L(), 0.45), c1 = Px.awt(t.L(), 0);
            x.setPaint(new RadialGradientPaint(S / 2f, S / 2f, S * 0.5f, new float[] {0f, 1f}, new Color[] {c0, c1}));
            x.fillRect(0, 0, S, S);
        }
        int size = (int) Px.jr(S * 0.72), off = (int) Px.jr((S - size) / 2.0);
        if (texes.size() > 1) {
            var saved = x.getTransform();
            x.translate(S, 0);
            x.scale(-1, 1);
            blit(x, texes.get(0), off, off, size);
            x.setTransform(saved);
            blit(x, texes.get(1), off, off, size);
        } else if (!texes.isEmpty()) blit(x, texes.get(0), off, off, size);
        int bw = (int) Math.max(2, Px.jr(S / 40.0));
        x.setColor(Px.awt(mix(s.L(), WHITE, 0.35)));
        x.setStroke(new BasicStroke(bw));
        x.draw(rr(bw / 2.0, bw / 2.0, S - bw, S - bw, S * 0.1 - bw / 2.0));
        if (tag) {
            int u = (int) Math.max(1, Px.jr(S / 64.0));
            x.setColor(Color.WHITE);
            double[][] pts = {{0.2, 0.22}, {0.8, 0.3}, {0.3, 0.62}, {0.72, 0.16}, {0.86, 0.6}};
            for (double[] q : pts) {
                int qx = (int) Px.jr(q[0] * S), qy = (int) Px.jr(q[1] * S);
                x.fillRect(qx, qy - u, u, u * 3);
                x.fillRect(qx - u, qy, u * 3, u);
            }
            int bh = (int) Px.jr(S * 0.13);
            double bwid = S * 0.74, by = S - bh - bw * 3;
            var badge = rr((S - bwid) / 2, by, bwid, bh, bh * 0.35);
            x.setColor(new Color(8, 8, 12, 217));
            x.fill(badge);
            x.setColor(new Color(255, 255, 255, 217));
            x.setStroke(new BasicStroke((float) Math.max(1, S / 128.0)));
            x.draw(badge);
            x.setColor(Color.WHITE);
            x.setFont(new Font(Font.SANS_SERIF, Font.BOLD, (int) Px.jr(bh * 0.7)));
            FontMetrics fm = x.getFontMetrics();
            String txt = "ANIMATED";
            x.drawString(txt, (float) (S / 2.0 - fm.stringWidth(txt) / 2.0), (float) (by + bh / 2.0 + 1 + (fm.getAscent() - fm.getDescent()) / 2.0));
        }
        x.dispose();
        // canvas clip: everything outside the rounded square (radius S * 0.1) is cut away, with a soft edge
        Img mask = new Img(S, S);
        Graphics2D mg = mask.g();
        mg.setColor(Color.WHITE);
        mg.fill(rr(0, 0, S, S, S * 0.1));
        mg.dispose();
        for (int i = 0; i < c.px.length; i++) {
            int ma = mask.px[i] >>> 24, p = c.px[i];
            if (ma == 255) continue;
            c.px[i] = ma == 0 ? 0 : (int) Px.jr((p >>> 24) * ma / 255.0) << 24 | p & 0xFFFFFF;
        }
        return c;
    }

    private static void blit(Graphics2D x, Tex t, int dx, int dy, int size) {
        if (t == null) return;
        x.drawImage(t.img().img, dx, dy, dx + size, dy + size, 0, 0, t.w(), t.w(), null);
    }

    /** A picture chosen as the pack logo, cropped to a centred square and scaled to {@code side} (smooth). */
    public static Img squareCrop(Img src, int side) {
        int s = Math.min(src.w, src.h);
        Img c = new Img(side, side);
        Graphics2D g = c.g();
        g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.setRenderingHint(java.awt.RenderingHints.KEY_RENDERING, java.awt.RenderingHints.VALUE_RENDER_QUALITY);
        int sx = (src.w - s) / 2, sy = (src.h - s) / 2;
        g.drawImage(src.img, 0, 0, side, side, sx, sy, sx + s, sy + s, null);
        g.dispose();
        return c;
    }

    /** A picture scaled smoothly to w x h (logo data URLs). */
    public static Img scaled(Img src, int w, int h) {
        Img c = new Img(w, h);
        Graphics2D g = c.g();
        g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.drawImage(src.img, 0, 0, w, h, null);
        g.dispose();
        return c;
    }

    // ------------------------------------------------------------------ block outline shader

    /** lineColor(r). */
    public static int[] lineColor(Recipe r) { return r.s("blockLine").equals("white") ? new int[] {255, 255, 255} : Px.shades(r.s("c1")).A(); }

    /** outlineShader(r): the game's rendertype_lines.vsh for 1.21.11 with the block outline's colour and width swapped. */
    public static String outlineShader(Recipe r) {
        int[] lc = lineColor(r);
        String[] c = new String[3];
        for (int i = 0; i < 3; i++) c[i] = Recipe.fixedText(lc[i] / 255.0, 3);
        return "#version 330\n\n#moj_import <minecraft:fog.glsl>\n#moj_import <minecraft:globals.glsl>\n#moj_import <minecraft:dynamictransforms.glsl>\n#moj_import <minecraft:projection.glsl>\n\n"
                + "in vec3 Position;\nin vec4 Color;\nin vec3 Normal;\nin float LineWidth;\n\nout float sphericalVertexDistance;\nout float cylindricalVertexDistance;\nout vec4 vertexColor;\n\n"
                + "// Pack Maker settings: block outline colour and how many times thicker than normal.\n"
                + "const vec4 OUTLINE_COLOR = vec4(" + c[0] + ", " + c[1] + ", " + c[2] + ", 1.0);\n"
                + "const float OUTLINE_SCALE = " + Recipe.fixedText(r.n("lineW"), 1) + ";\n\n"
                + "const float VIEW_SHRINK = 1.0 - (1.0 / 256.0);\nconst mat4 VIEW_SCALE = mat4(\n    VIEW_SHRINK, 0.0, 0.0, 0.0,\n    0.0, VIEW_SHRINK, 0.0, 0.0,\n    0.0, 0.0, VIEW_SHRINK, 0.0,\n    0.0, 0.0, 0.0, 1.0\n);\n\n"
                + "void main() {\n    // The block outline is the only line drawn in translucent black.\n"
                + "    bool isOutline = Color.r < 0.02 && Color.g < 0.02 && Color.b < 0.02 && abs(Color.a - 0.4) < 0.03;\n"
                + "    float width = isOutline ? LineWidth * OUTLINE_SCALE : LineWidth;\n\n"
                + "    vec4 linePosStart = ProjMat * VIEW_SCALE * ModelViewMat * vec4(Position, 1.0);\n"
                + "    vec4 linePosEnd = ProjMat * VIEW_SCALE * ModelViewMat * vec4(Position + Normal, 1.0);\n"
                + "    vec3 ndc1 = linePosStart.xyz / linePosStart.w;\n    vec3 ndc2 = linePosEnd.xyz / linePosEnd.w;\n\n"
                + "    vec2 lineScreenDirection = normalize((ndc2.xy - ndc1.xy) * ScreenSize);\n"
                + "    vec2 lineOffset = vec2(-lineScreenDirection.y, lineScreenDirection.x) * width / ScreenSize;\n"
                + "    if (lineOffset.x < 0.0) {\n        lineOffset *= -1.0;\n    }\n"
                + "    if (gl_VertexID % 2 == 0) {\n        gl_Position = vec4((ndc1 + vec3(lineOffset, 0.0)) * linePosStart.w, linePosStart.w);\n"
                + "    } else {\n        gl_Position = vec4((ndc1 - vec3(lineOffset, 0.0)) * linePosStart.w, linePosStart.w);\n    }\n\n"
                + "    sphericalVertexDistance = fog_spherical_distance(Position);\n    cylindricalVertexDistance = fog_cylindrical_distance(Position);\n"
                + "    vertexColor = isOutline ? OUTLINE_COLOR : Color;\n}\n";
    }

    static String lower(String s) { return s.toLowerCase(Locale.ROOT); }
}
