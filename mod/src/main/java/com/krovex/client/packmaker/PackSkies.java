package com.krovex.client.packmaker;

import static com.krovex.client.packmaker.PackArt.fbm;
import static com.krovex.client.packmaker.PackArt.h3;
import static com.krovex.client.packmaker.PackArt.sstep;
import static com.krovex.client.packmaker.Px.WHITE;
import static com.krovex.client.packmaker.Px.mix;

import com.krovex.client.packmaker.Px.Shades;

/** More sky styles for the Pack Maker (galaxy, storm, pastel, void, ocean). Same folded-direction rules as PackArt.skyColor. */
final class PackSkies {
    private PackSkies() {}

    /**
     * Colours one sky direction for the styles this class owns: hi / lo = the larger / smaller of |x| and |z|, e = |y|
     * (all 0..1, the direction is folded so every face edge matches). Writes r, g, b (0..255, may overshoot) into out
     * and returns true, or returns false for a style it does not know.
     */
    static boolean color(String style, double hi, double lo, double e, Shades s, Shades t, int[] dark, double[] out) {
        switch (style) {
            case "galaxy" -> galaxy(hi, lo, e, s, t, dark, out);
            case "storm" -> storm(hi, lo, e, s, t, out);
            case "pastel" -> pastel(hi, lo, e, s, t, out);
            case "void" -> voidSky(hi, lo, e, s, t, out);
            case "ocean" -> ocean(hi, lo, e, s, t, out);
            default -> { return false; }
        }
        return true;
    }

    private static void put(double[] out, double r, double g, double b) { out[0] = r; out[1] = g; out[2] = b; }

    private static void put(double[] out, int[] c) { out[0] = c[0]; out[1] = c[1]; out[2] = c[2]; }

    /** A twinkle of white at a hashed cell (0 when there is no star there). */
    private static double star(double hi, double lo, double e, double scale, double chance, double size) {
        double sx = hi * scale + 3.3, sy = e * scale + 5.1, sz = lo * scale + 8.7;
        int cx = (int) Math.floor(sx), cy = (int) Math.floor(sy), cz = (int) Math.floor(sz);
        if (h3(cx, cy, cz) <= 1 - chance) return 0;
        double ox = sx - cx - 0.5, oy = sy - cy - 0.5, oz = sz - cz - 0.5;
        double dd = Math.sqrt(ox * ox + oy * oy + oz * oz);
        return Math.max(0, 1 - dd / size) * (0.45 + 0.55 * h3(cz, cx, cy));
    }

    /** Galaxy: a dark sky crossed by a bright band of stars and dust in the pack colour, with a dark dust lane. */
    private static void galaxy(double hi, double lo, double e, Shades s, Shades t, int[] dark, double[] out) {
        int[] base = mix(dark, mix(dark, s.D(), 0.45), Math.pow(1 - e, 2));
        // the band leans across every side (higher towards the corners), warped by noise so it looks hand-made
        double warp = (fbm(hi * 2.2 + 1.3, e * 2.2 + 4.4, lo * 2.2 + 7.1, 3) - 0.5) * 0.22;
        double centre = 0.16 + 0.75 * lo * lo + warp;
        double dist = Math.abs(e - centre);
        double band = Math.exp(-Math.pow(dist / 0.2, 2)), core = Math.exp(-Math.pow(dist / 0.07, 2));
        double dust = fbm(hi * 5.5 + 2.7, e * 5.5 + 9.3, lo * 5.5 + 3.9, 5);
        double clump = 0.25 + 1.5 * Math.max(0, dust - 0.32);
        double lane = sstep(0.5, 0.68, fbm(hi * 9 + 13, e * 9 + 2, lo * 9 + 6, 4)) * Math.exp(-Math.pow(dist / 0.05, 2)) * 0.8;
        int[] glow = mix(s.A(), t == s ? mix(s.L(), WHITE, 0.2) : t.A(), sstep(0.02, 0.16, dist));
        int[] hot = mix(s.L(), WHITE, 0.55);
        double k = band * clump * 0.7 * (1 - lane), kc = core * clump * 0.55 * (1 - lane);
        double r = base[0] + glow[0] * k + hot[0] * kc, g = base[1] + glow[1] * k + hot[1] * kc, b = base[2] + glow[2] * k + hot[2] * kc;
        // stars everywhere, and many more inside the band
        double st = star(hi, lo, e, 46, 0.012, 0.25) + star(hi, lo, e, 90, 0.02 + 0.2 * band, 0.3) * (0.4 + 0.6 * band);
        r += 255 * st; g += 255 * st; b += 255 * st;
        put(out, r, g, b);
    }

    /** Storm: low heavy clouds in a grey version of the pack colour, lighter rims where the cloud tops catch light. */
    private static void storm(double hi, double lo, double e, Shades s, Shades t, double[] out) {
        // pale grey light low in the gaps, darker overhead; the pack colour only tints it
        int[] gap = mix(new int[] {104, 108, 118}, t.L(), 0.15), deep = mix(new int[] {30, 31, 37}, s.D(), 0.1);
        int[] sky = mix(gap, deep, Math.pow(e, 0.55));
        double x = hi * 2.2 + 5.2, y = e * 3.6 + 1.6, z = lo * 2.2 + 8.8;
        double n = fbm(x, y, z, 6), nUp = fbm(x, y + 0.12, z, 6);
        double cov = Math.max(sstep(0.4, 0.52, n), sstep(0.55, 0.95, e) * 0.9);
        // heavy dark bellies, the tops facing up catch a little light
        double rim = sstep(0.0, 0.09, n - nUp) * sstep(0.42, 0.6, n) * (1 - sstep(0.45, 0.85, e));
        double shade = sstep(0.42, 0.7, n);
        int[] belly = mix(new int[] {18, 19, 23}, s.D(), 0.12), body = mix(new int[] {50, 52, 60}, s.D(), 0.12);
        int[] lit = mix(new int[] {150, 155, 168}, t.L(), 0.2);
        int[] cloud = mix(mix(body, belly, shade), lit, rim * 0.7);
        int[] c = mix(sky, cloud, cov);
        // a lightning glow low behind the clouds
        double flash = Math.pow(sstep(0.6, 0.78, fbm(hi * 1.3 + 40, e * 1.3 + 7, lo * 1.3 + 2, 2)), 2) * Math.exp(-e / 0.2) * 0.6;
        int[] fc = mix(t.L(), WHITE, 0.4);
        put(out, c[0] + fc[0] * flash, c[1] + fc[1] * flash, c[2] + fc[2] * flash);
    }

    /** Pastel: a soft light gradient with puffy pale clouds and a gentle glow at the horizon. */
    private static void pastel(double hi, double lo, double e, Shades s, Shades t, double[] out) {
        int[] top = mix(s.L(), WHITE, 0.35), mid = mix(t.L(), WHITE, 0.55), low = mix(mix(s.L(), t.L(), 0.5), WHITE, 0.78);
        int[] c0 = e < 0.35 ? mix(low, mid, e / 0.35) : mix(mid, top, Math.pow((e - 0.35) / 0.65, 0.8));
        double x = hi * 3.2 + 2.1, y = e * 6.2 + 4.3, z = lo * 3.2 + 6.6;
        double n = fbm(x, y, z, 4);
        double belt = Math.exp(-Math.pow((e - 0.22) / 0.2, 2)) * 0.8 + 0.3;
        double cov = sstep(0.5, 0.6, n * (0.75 + 0.35 * belt)) * (1 - sstep(0.55, 0.8, e));
        double under = sstep(0.5, 0.2, fbm(x, y - 0.12, z, 4) - n + 0.5);
        int[] cloud = mix(WHITE, mix(s.L(), WHITE, 0.55), 0.35 * (1 - under));
        put(out, mix(c0, cloud, cov * 0.92));
    }

    /** Void: almost black, a faint pack-colour glow low on the horizon, a thin bright horizon line and a few stars. */
    private static void voidSky(double hi, double lo, double e, Shades s, Shades t, double[] out) {
        int[] base = mix(new int[] {2, 2, 4}, s.D(), 0.06);
        double glow = (Math.exp(-e / 0.16) + 0.35 * Math.exp(-e / 0.45)) * (0.7 + 0.6 * (fbm(hi * 3 + 9, 0.3, lo * 3 + 1, 3) - 0.5));
        double line = Math.exp(-Math.pow(e / 0.012, 2)) * 0.5;
        int[] gc = s.A(), lc = mix(t == s ? s.L() : t.L(), WHITE, 0.3);
        double st = (star(hi, lo, e, 30, 0.008, 0.24) + star(hi, lo, e, 70, 0.006, 0.3) * 0.6) * sstep(0.04, 0.25, e);
        put(out, base[0] + gc[0] * glow * 0.55 + lc[0] * line + 255 * st, base[1] + gc[1] * glow * 0.55 + lc[1] * line + 255 * st,
                base[2] + gc[2] * glow * 0.55 + lc[2] * line + 255 * st);
    }

    /** Deep ocean: dark deep water at the horizon rising to the pack colour lit from above, with soft rays and caustics. */
    private static void ocean(double hi, double lo, double e, Shades s, Shades t, double[] out) {
        int[] deep = mix(new int[] {3, 14, 34}, s.D(), 0.3), mid = mix(new int[] {14, 70, 120}, t.A(), 0.45);
        int[] surf = mix(mix(new int[] {120, 205, 235}, t.L(), 0.5), WHITE, 0.15);
        int[] c0 = e < 0.55 ? mix(deep, mid, Math.pow(e / 0.55, 1.3)) : mix(mid, surf, Math.pow((e - 0.55) / 0.45, 1.6));
        // light rays: lo / hi only changes across a side face, never up it, so the streaks run straight down
        double q = lo / (hi + 1e-6);
        double ray = fbm(q * 7 + 2.2, e * 0.9 + 6.1, 4.7, 3);
        double rays = sstep(0.5, 0.78, ray) * sstep(0.08, 0.7, e) * (1 - 0.75 * sstep(0.7, 1, e)) * 0.34;
        // the bright surface overhead, gently rippled
        double ripple = 0.75 + 0.5 * fbm(hi * 4 + 1.1, e * 4 + 3.3, lo * 4 + 5.5, 3);
        double caus = Math.pow(e, 5) * 0.16 * ripple;
        int[] lc = mix(surf, WHITE, 0.4);
        double k = rays + caus;
        // a few drifting particles in the deep
        double p = star(hi, lo, e, 60, 0.01, 0.22) * 0.35 * (1 - sstep(0.3, 0.7, e));
        put(out, c0[0] + lc[0] * k + 180 * p, c0[1] + lc[1] * k + 220 * p, c0[2] + lc[2] * k + 230 * p);
    }
}
