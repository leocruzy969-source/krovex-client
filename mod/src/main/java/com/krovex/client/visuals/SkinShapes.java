package com.krovex.client.visuals;

import java.util.Arrays;

/**
 * Weapon Skins: which pixels of a weapon's picture are the blade or the head, on plain ARGB pixels (no game classes, so it
 * can be tried offline). The handle, the guard and the dark outline are never part of it: they stay as the resource pack
 * made them, so the weapon and its material are still seen at a glance. Works out the shape itself, for pictures of any
 * size: which way the weapon lies, where the guard ends and where the head begins.
 */
public final class SkinShapes {
    private SkinShapes() {}

    public static final int SWORD = 0, MACE = 1, SPEAR = 2, TOTEM = 3, SHIELD = 4;

    /**
     * The window of one picture. {@code dx, dy} = the way to the tip (y goes down), {@code x, y} = where the blade begins, in
     * pixels, {@code length} = from there to the tip, {@code metal} = the material's light colour (RGB).
     */
    public record Window(int w, int h, boolean[] in, float[] shade, float x, float y, float dx, float dy, float length, int metal) {
        public boolean any() { for (boolean b : in) if (b) return true; return false; }
    }

    /** {@code flat} = the picture shows the whole weapon (not the unfolded sides of a 3D model). */
    public static Window window(int[] px, int w, int kind, boolean flat) {
        int h = px.length / w;
        boolean[] part = new boolean[px.length];
        float dx = 0, dy = -1, from = Float.NEGATIVE_INFINITY;
        if (kind == TOTEM) figure(px, w, h, part);
        else if (flat) {
            dx = side(px, w, h) * (float) Math.sqrt(.5);
            dy = -(float) Math.sqrt(.5);
            from = start(px, w, h, dx, dy, kind);
            for (int i = 0; i < px.length; i++) part[i] = solid(px[i]) && along(i, w, dx, dy) >= from;
        } else {
            unfolded(px, part);
            dx = (float) Math.sqrt(.5);
            dy = -dx;
        }
        boolean[] in = inside(px, w, h, part, Math.max(1, Math.round(w / (kind == SPEAR ? 32f : 16f))));
        // from the middle of its lower end to the tip
        float low = Float.MAX_VALUE, high = -Float.MAX_VALUE, side = 0;
        int n = 0;
        for (int i = 0; i < in.length; i++) {
            if (!in[i]) continue;
            float t = along(i, w, dx, dy);
            low = Math.min(low, t);
            high = Math.max(high, t);
            side += (i % w + .5f) * -dy + (i / w + .5f) * dx;
            n++;
        }
        if (n == 0) return new Window(w, h, in, new float[in.length], w / 2f, h / 2f, dx, dy, h, 0xFFFFFF);
        side /= n;
        low -= .5f;
        high += .5f;
        int[] light = new int[256];
        for (int i = 0; i < in.length; i++) if (in[i]) light[lum(px[i])]++;
        int dark = share(light, n, .06f), bright = Math.max(dark + 1, share(light, n, .94f));
        float[] shade = new float[in.length];
        for (int i = 0; i < in.length; i++) if (in[i]) shade[i] = Math.clamp((lum(px[i]) - dark) / (float) (bright - dark), 0, 1);
        return new Window(w, h, in, shade, low * dx + side * -dy, low * dy + side * dx, dx, dy, high - low, metal(px, in, share(light, n, .55f), share(light, n, .9f)));
    }

    /**
     * The front of a shield, {@code px} = only that side (12 x 22 or a multiple): all inside its metal rim, but not the rivets.
     * The boards stay faintly visible as light and shadow.
     */
    public static Window shield(int[] px, int w) {
        int h = px.length / w, rim = Math.max(1, w / 12), n = 0, grey = 0;
        boolean[] in = new boolean[px.length], rivet = new boolean[px.length];
        for (int y = rim; y < h - rim; y++) for (int x = rim; x < w - rim; x++) {
            int i = y * w + x, p = px[i], r = p >> 16 & 255, g = p >> 8 & 255, b = p & 255, top = Math.max(r, Math.max(g, b));
            if (!solid(p)) continue;
            in[i] = true;
            n++;
            if (rivet[i] = top - Math.min(r, Math.min(g, b)) < top * .14f) grey++;
        }
        if (grey < n * .12f) for (int i = 0; i < in.length; i++) if (rivet[i]) { in[i] = false; n--; }        // more than that: a shield of iron
        int[] light = new int[256];
        for (int i = 0; i < in.length; i++) if (in[i]) light[lum(px[i])]++;
        int dark = share(light, n, .06f), bright = Math.max(dark + 1, share(light, n, .94f));
        float[] shade = new float[in.length];
        for (int i = 0; i < in.length; i++) if (in[i]) shade[i] = .35f + .5f * Math.clamp((lum(px[i]) - dark) / (float) (bright - dark), 0, 1);
        // the fine line inside the rim is of the rim's metal, as light as the boards
        long mr = 0, mg = 0, mb = 0;
        int m = 0;
        for (int x = 0; x < w; x++) if (solid(px[x])) { mr += px[x] >> 16 & 255; mg += px[x] >> 8 & 255; mb += px[x] & 255; m++; }
        int metal = 0xFFFFFF;
        if (m > 0) {
            float k = Math.max(bright, 60) / (float) Math.max(1, lum((int) (mr / m) << 16 | (int) (mg / m) << 8 | (int) (mb / m)));
            metal = Math.min(255, Math.round(mr * k / m)) << 16 | Math.min(255, Math.round(mg * k / m)) << 8 | Math.min(255, Math.round(mb * k / m));
        }
        return new Window(w, h, in, shade, w / 2f, h - rim, 0, -1, h - rim * 2, metal);
    }

    /**
     * What the shader needs to know of every pixel of a picture {@code k} times as fine, as ARGB: red = 1 in the window,
     * green = how far it is to the window's edge (1 = one and a half of the weapon's pixels or more), blue = the
     * original's light and shadow, soft.
     */
    public static int[] plan(Window s, int k) {
        int w = s.w * k, h = s.h * k;
        int[] out = new int[w * h];
        for (int y = 0; y < s.h; y++) for (int x = 0; x < s.w; x++) {
            boolean in = s.in[y * s.w + x];
            boolean near = false;
            for (int b = -2; b <= 2 && !near; b++) for (int a = -2; a <= 2; a++) if (in(s, x + a, y + b) != in) { near = true; break; }
            for (int v = 0; v < k; v++) for (int u = 0; u < k; u++) {
                float fx = x + (u + .5f) / k, fy = y + (v + .5f) / k, best = 2.25f;
                if (near) for (int b = -2; b <= 2; b++) for (int a = -2; a <= 2; a++) {
                    if (in(s, x + a, y + b) == in) continue;
                    float ex = Math.max(0, Math.abs(fx - (x + a + .5f)) - .5f), ey = Math.max(0, Math.abs(fy - (y + b + .5f)) - .5f);
                    best = Math.min(best, ex * ex + ey * ey);
                }
                int far = Math.round(Math.min(1, (float) Math.sqrt(best) / 1.5f) * 255);
                int light = in ? Math.round(soft(s, fx, fy) * 255) : 0;
                out[(y * k + v) * w + x * k + u] = 0xFF000000 | (in ? 0xFF0000 : 0) | far << 8 | light;
            }
        }
        return out;
    }

    private static boolean in(Window s, int x, int y) { return x >= 0 && y >= 0 && x < s.w && y < s.h && s.in[y * s.w + x]; }

    /** The shading between the middles of the window's pixels. */
    private static float soft(Window s, float x, float y) {
        int x0 = (int) Math.floor(x - .5f), y0 = (int) Math.floor(y - .5f);
        float sum = 0, all = 0;
        for (int b = 0; b < 2; b++) for (int a = 0; a < 2; a++) {
            if (!in(s, x0 + a, y0 + b)) continue;
            float k = (1 - Math.abs(x - .5f - x0 - a)) * (1 - Math.abs(y - .5f - y0 - b));
            sum += s.shade[(y0 + b) * s.w + x0 + a] * k;
            all += k;
        }
        return all <= 0 ? 0 : sum / all;
    }

    // ------------------------------------------------------------------ finding the shape

    private static float along(int i, int w, float dx, float dy) { return (i % w + .5f) * dx + (i / w + .5f) * dy; }

    /** 1 = the tip is at the top right (like the pictures in your slots), -1 = at the top left. */
    private static int side(int[] px, int w, int h) {
        double n = 0, mx = 0, my = 0, xy = 0;
        for (int i = 0; i < px.length; i++) if (solid(px[i])) { n++; mx += i % w; my += i / w; }
        if (n == 0) return 1;
        mx /= n;
        my /= n;
        for (int i = 0; i < px.length; i++) if (solid(px[i])) xy += (i % w - mx) * (i / w - my);
        return xy > 0 ? -1 : 1;
    }

    /** Where the blade or head begins, along the weapon. */
    private static float start(int[] px, int w, int h, float dx, float dy, int kind) {
        int steps = 96;
        float low = Float.MAX_VALUE, high = -Float.MAX_VALUE;
        for (int i = 0; i < px.length; i++) if (solid(px[i])) {
            float t = along(i, w, dx, dy);
            low = Math.min(low, t);
            high = Math.max(high, t);
        }
        if (high <= low) return low;
        // how wide the weapon is at each step
        float[] min = new float[steps + 1], max = new float[steps + 1], wide = new float[steps + 1];
        Arrays.fill(min, Float.MAX_VALUE);
        Arrays.fill(max, -Float.MAX_VALUE);
        float reach = w / 16f * .75f, step = (high - low) / steps;
        for (int i = 0; i < px.length; i++) {
            if (!solid(px[i])) continue;
            float t = along(i, w, dx, dy) - low, across = (i % w) * -dy + (i / w) * dx;
            for (int s = Math.max(0, (int) Math.ceil((t - reach) / step)); s <= steps && s * step <= t + reach; s++) {
                min[s] = Math.min(min[s], across);
                max[s] = Math.max(max[s], across);
            }
        }
        for (int s = 0; s <= steps; s++) wide[s] = max[s] < min[s] ? 0 : max[s] - min[s] + w / 16f;
        int at;
        if (kind == SWORD) {
            float blade = middle(wide, .55f, .88f);
            int guard = at(.08f);
            for (int s = guard; s <= at(.55f); s++) if (wide[s] > wide[guard]) guard = s;
            at = at(.34f);
            if (wide[guard] > blade * 1.35f) {
                for (at = guard; at < at(.7f) && wide[at] > blade * 1.2f; ) at++;
                at -= Math.round(reach / step);
            }
        } else {
            float handle = middle(wide, .12f, .42f);
            int run = 0;
            at = at(kind == MACE ? .5f : .66f);
            for (int s = at(.42f); s <= at(.95f); s++) {
                run = wide[s] > handle * 1.4f ? run + 1 : 0;
                if (run == 4) { at = s - 3; break; }
            }
        }
        return low + at * step;
    }

    private static int at(float share) { return Math.round(share * 96); }

    private static float middle(float[] wide, float from, float to) {
        float[] some = Arrays.copyOfRange(wide, at(from), at(to) + 1);
        Arrays.sort(some);
        return some[some.length / 2];
    }

    /** The totem: the whole figure but its eyes (what has another colour than the most of it). */
    private static void figure(int[] px, int w, int h, boolean[] part) {
        double r = 0, g = 0, b = 0;
        for (int p : px) if (solid(p)) { r += p >> 16 & 255; g += p >> 8 & 255; b += p & 255; }
        boolean green = g > r && g > b;                       // a green totem: then nothing is left out
        for (int i = 0; i < px.length; i++) {
            int p = px[i], cr = p >> 16 & 255, cg = p >> 8 & 255, cb = p & 255;
            part[i] = solid(p) && (green || cg <= Math.max(cr, cb) * 1.12f);
        }
        boolean[] eyes = part.clone();
        for (int i = 0; i < px.length; i++) {                 // the white of the eyes, right next to them
            int x = i % w, y = i / w;
            if (!part[i] || lum(px[i]) < 236) continue;
            if ((eye(px, eyes, w, h, x - 1, y) || eye(px, eyes, w, h, x + 1, y)) && (eye(px, eyes, w, h, x, y - 1) || eye(px, eyes, w, h, x, y + 1))) part[i] = false;
        }
    }

    private static boolean eye(int[] px, boolean[] part, int w, int h, int x, int y) {
        return x >= 0 && y >= 0 && x < w && y < h && solid(px[y * w + x]) && !part[y * w + x];
    }

    /** The picture of a 3D model: all but the wood and leather of its handle, when there is enough of something else. */
    private static void unfolded(int[] px, boolean[] part) {
        int all = 0, rest = 0;
        for (int i = 0; i < px.length; i++) {
            int p = px[i], r = p >> 16 & 255, g = p >> 8 & 255, b = p & 255;
            if (!solid(p)) continue;
            all++;
            boolean brown = r > g && g > b && r - b > r * .3f && r < 190 && g > r * .45f;
            if (part[i] = !brown) rest++;
        }
        if (rest < all * .25f) for (int i = 0; i < px.length; i++) part[i] = solid(px[i]);
    }

    /** Without the dark line round it (a pack without one keeps nothing back). */
    private static boolean[] inside(int[] px, int w, int h, boolean[] part, int thick) {
        boolean[] edge = new boolean[px.length], in = part.clone();
        int[] light = new int[256];
        int inner = 0, all = 0, left = 0;
        for (int i = 0; i < px.length; i++) {
            if (!part[i]) continue;
            int x = i % w, y = i / w;
            all++;
            edge[i] = x == 0 || y == 0 || x == w - 1 || y == h - 1 || !solid(px[i - 1]) || !solid(px[i + 1]) || !solid(px[i - w]) || !solid(px[i + w]);
            if (!edge[i]) { light[lum(px[i])]++; inner++; }
        }
        if (inner == 0) return in;
        float line = share(light, inner, .8f) * .66f;
        for (int i = 0; i < px.length; i++) if (part[i]) in[i] = !(edge[i] && lum(px[i]) < line);
        for (int pass = 1; pass < thick; pass++) {            // a finer picture has a thicker outline
            boolean[] now = in.clone();
            for (int i = 0; i < px.length; i++) {
                if (!now[i] || edge[i] || lum(px[i]) >= line) continue;
                in[i] = !(part[i - 1] && !now[i - 1] || part[i + 1] && !now[i + 1] || part[i - w] && !now[i - w] || part[i + w] && !now[i + w]);
            }
        }
        for (boolean b : in) if (b) left++;
        if (left < all * .2f) return part;
        crumbs(in, w, h, left);
        return in;
    }

    /** Leaves out single spots that are cut off from the rest. */
    private static void crumbs(boolean[] in, int w, int h, int all) {
        int[] group = new int[in.length], stack = new int[in.length], sizes = new int[in.length + 1];
        int name = 0;
        for (int i = 0; i < in.length; i++) {
            if (!in[i] || group[i] != 0) continue;
            name++;
            int top = 0, size = 0;
            stack[top++] = i;
            group[i] = name;
            while (top > 0) {
                int k = stack[--top], x = k % w;
                size++;
                if (x > 0 && in[k - 1] && group[k - 1] == 0) { group[k - 1] = name; stack[top++] = k - 1; }
                if (x < w - 1 && in[k + 1] && group[k + 1] == 0) { group[k + 1] = name; stack[top++] = k + 1; }
                if (k >= w && in[k - w] && group[k - w] == 0) { group[k - w] = name; stack[top++] = k - w; }
                if (k < in.length - w && in[k + w] && group[k + w] == 0) { group[k + w] = name; stack[top++] = k + w; }
            }
            sizes[name] = size;
        }
        for (int k = 0; k < in.length; k++) if (group[k] != 0 && sizes[group[k]] < all * .06f) in[k] = false;
    }

    /** The lightness that {@code part} of all pixels stay under. */
    private static int share(int[] light, int n, float part) {
        float left = n * part;
        int l = 0;
        while (l < 255 && (left -= light[l]) > 0) l++;
        return l;
    }

    /** The usual colour of the lighter part of the material. */
    private static int metal(int[] px, boolean[] in, int from, int to) {
        long r = 0, g = 0, b = 0, n = 0;
        for (int i = 0; i < px.length; i++) {
            if (!in[i] || lum(px[i]) < from || lum(px[i]) > to) continue;
            r += px[i] >> 16 & 255;
            g += px[i] >> 8 & 255;
            b += px[i] & 255;
            n++;
        }
        return n == 0 ? 0xFFFFFF : (int) (r / n) << 16 | (int) (g / n) << 8 | (int) (b / n);
    }

    private static boolean solid(int p) { return p >>> 24 >= 16; }

    private static int lum(int p) { return ((p >> 16 & 255) * 54 + (p >> 8 & 255) * 183 + (p & 255) * 19) >> 8; }
}
