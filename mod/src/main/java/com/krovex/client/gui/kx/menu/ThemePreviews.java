package com.krovex.client.gui.kx.menu;

import com.krovex.client.gui.deck.DeckTheme;
import com.krovex.client.gui.kx.Kx;
import com.krovex.client.gui.kx.KxPaint;
import com.krovex.client.gui.kx.KxPaint.Gradient;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.GpuSampler;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.util.Identifier;

import java.io.InputStream;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Theme page live previews: a miniature of the new Krovex menu (panel, tabs, module cards, switches, slider, Save
 * button) drawn in ANY look (base + accent) over a real picture of the game.
 *
 * <p>The pictures are in-game screenshots (day, sunset, night; HUD hidden) shipped as 768x432 PNGs in
 * {@code assets/krovex-client/textures/gui/theme_*.png}. Each card gets its own texture at the card's exact screen
 * size: cover-cropped, filtered from a small mip pyramid (bilinear, 2x2 taps, so nothing shimmers when it is shrunk)
 * and with anti-aliased rounded corners baked in. These textures are kept in our own small cache, NOT in KxPaint's,
 * so a theme change (which clears KxPaint) does not rebuild them; a few are built per frame at most.
 */
final class ThemePreviews {
    private ThemePreviews() {}

    private static final String[] FILES = {"theme_day", "theme_sunset", "theme_night"};
    /** Placeholder sky colours (top, bottom) while a picture is not ready or missing. */
    private static final int[][] FALLBACK = {{0xFF7FB2F0, 0xFF5E8F4A}, {0xFF5D4C8F, 0xFFE0703A}, {0xFF0B0E1C, 0xFF1C2233}};

    /** Mip levels per scene: [level][pixels] with sizes in LW / LH. */
    private static final int[][][] LEVELS = new int[FILES.length][][];
    private static final int[][] LW = new int[FILES.length][], LH = new int[FILES.length][];
    private static final boolean[] TRIED = new boolean[FILES.length];

    private record Entry(Identifier id, int w, int h) {}
    private static final int CACHE_LIMIT = 48;
    private static final Map<String, Entry> CACHE = new LinkedHashMap<>(64, .75f, true);
    private static int counter;
    /** Build budget: at most this much time per frame goes into new picture textures (the rest wait a frame). */
    private static final long BUDGET_NS = 6_000_000L;
    private static long budgetFrame, spent;

    /** A texture sampled with linear filtering (it is drawn at its own size, this only smooths sub-pixel positions). */
    private static final class Smooth extends NativeImageBackedTexture {
        Smooth(NativeImage image) { super(() -> "krovex_theme_preview", image); }
        @Override public GpuSampler getSampler() { return RenderSystem.getSamplerCache().get(FilterMode.LINEAR); }
    }

    // ------------------------------------------------------------------ pictures

    /** Loads a scene's picture once and builds its mip pyramid. False if it is missing (the gradient is drawn instead). */
    private static boolean load(int scene) {
        if (LEVELS[scene] != null) return true;
        if (TRIED[scene]) return false;
        TRIED[scene] = true;
        Identifier id = Identifier.of("krovex-client", "textures/gui/" + FILES[scene] + ".png");
        try {
            var res = MinecraftClient.getInstance().getResourceManager().getResource(id);
            if (res.isEmpty()) return false;
            int w, h;
            int[] px;
            try (InputStream in = res.get().getInputStream(); NativeImage img = NativeImage.read(in)) {
                w = img.getWidth();
                h = img.getHeight();
                px = new int[w * h];
                for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) px[y * w + x] = img.getColorArgb(x, y) | 0xFF000000;
            }
            int n = 1;
            while ((w >> n) >= 48 && (h >> n) >= 27 && n < 5) n++;
            int[][] lv = new int[n][];
            int[] lw = new int[n], lh = new int[n];
            lv[0] = px; lw[0] = w; lh[0] = h;
            for (int k = 1; k < n; k++) {
                int pw = lw[k - 1], nw = pw / 2, nh = lh[k - 1] / 2;
                int[] src = lv[k - 1], dst = new int[nw * nh];
                for (int y = 0; y < nh; y++) for (int x = 0; x < nw; x++) {
                    int a = src[2 * y * pw + 2 * x], b = src[2 * y * pw + 2 * x + 1];
                    int c = src[(2 * y + 1) * pw + 2 * x], d = src[(2 * y + 1) * pw + 2 * x + 1];
                    dst[y * nw + x] = 0xFF000000 | avg(a, b, c, d, 16) << 16 | avg(a, b, c, d, 8) << 8 | avg(a, b, c, d, 0);
                }
                lv[k] = dst; lw[k] = nw; lh[k] = nh;
            }
            LW[scene] = lw;
            LH[scene] = lh;
            LEVELS[scene] = lv;
            return true;
        } catch (Exception e) {
            org.slf4j.LoggerFactory.getLogger("krovex-client").warn("Theme preview picture {} could not be loaded", id, e);
            return false;
        }
    }

    private static int avg(int a, int b, int c, int d, int sh) {
        return ((a >> sh & 255) + (b >> sh & 255) + (c >> sh & 255) + (d >> sh & 255) + 2) >> 2;
    }

    /** Bilinear sample (RGB) of a mip level at continuous pixel coordinates (centre of pixel i at i + .5). */
    private static int bilinear(int[] px, int w, int h, double x, double y, int[] out) {
        x -= .5; y -= .5;
        int x0 = (int) Math.floor(x), y0 = (int) Math.floor(y);
        double fx = x - x0, fy = y - y0;
        int xa = Math.clamp(x0, 0, w - 1), xb = Math.clamp(x0 + 1, 0, w - 1), ya = Math.clamp(y0, 0, h - 1), yb = Math.clamp(y0 + 1, 0, h - 1);
        int p00 = px[ya * w + xa], p10 = px[ya * w + xb], p01 = px[yb * w + xa], p11 = px[yb * w + xb];
        for (int k = 0, sh = 16; k < 3; k++, sh -= 8) {
            double top = (p00 >> sh & 255) * (1 - fx) + (p10 >> sh & 255) * fx;
            double bot = (p01 >> sh & 255) * (1 - fx) + (p11 >> sh & 255) * fx;
            out[k] += (int) Math.round(top * (1 - fy) + bot * fy);
        }
        return 0;
    }

    /** Builds the cover-cropped, rounded picture texture of a scene at an exact pixel size. */
    private static Entry build(int scene, int pw, int ph, float pr) {
        int[][] lv = LEVELS[scene];
        int[] lw = LW[scene], lh = LH[scene];
        double sw = lw[0], sh = lh[0];
        double s = Math.max(pw / sw, ph / sh);                 // target pixels per source pixel (cover)
        double cropX = (sw - pw / s) / 2, cropY = (sh - ph / s) / 2;
        double foot = 1 / s;                                   // source pixels under one target pixel
        int level = Math.clamp((int) Math.floor(Math.log(Math.max(1, foot)) / Math.log(2)), 0, lv.length - 1);
        double ls = 1.0 / (1 << level);
        int[] src = lv[level];
        int w = lw[level], h = lh[level];
        double f = foot * ls / 4;                              // quarter footprint at that level: 2x2 taps
        NativeImage image = new NativeImage(pw, ph, false);
        final double rr = Math.min(pr, Math.min(pw, ph) / 2.0);
        java.util.function.IntConsumer row = ty -> {
            int[] acc = new int[3];
            for (int tx = 0; tx < pw; tx++) {
                double cover = Math.clamp(.5 - sdRound(tx + .5, ty + .5, pw, ph, rr), 0, 1);
                if (cover <= 0) { image.setColorArgb(tx, ty, 0); continue; }
                double sx = (cropX + (tx + .5) / s) * ls, sy = (cropY + (ty + .5) / s) * ls;
                acc[0] = acc[1] = acc[2] = 0;
                if (foot <= 1.01) bilinear(src, w, h, sx, sy, acc);
                else {
                    bilinear(src, w, h, sx - f, sy - f, acc);
                    bilinear(src, w, h, sx + f, sy - f, acc);
                    bilinear(src, w, h, sx - f, sy + f, acc);
                    bilinear(src, w, h, sx + f, sy + f, acc);
                    acc[0] = (acc[0] + 2) >> 2; acc[1] = (acc[1] + 2) >> 2; acc[2] = (acc[2] + 2) >> 2;
                }
                int a = (int) Math.round(cover * 255);
                image.setColorArgb(tx, ty, a << 24 | acc[0] << 16 | acc[1] << 8 | acc[2]);
            }
        };
        if ((long) pw * ph >= 40_000) java.util.stream.IntStream.range(0, ph).parallel().forEach(row);
        else for (int y = 0; y < ph; y++) row.accept(y);
        Identifier id = Identifier.of("krovex-client", "theme_preview/" + (counter++));
        MinecraftClient.getInstance().getTextureManager().registerTexture(id, new Smooth(image));
        return new Entry(id, pw, ph);
    }

    /** Signed distance to a rounded rectangle w x h, radius r (negative inside). */
    private static double sdRound(double x, double y, double w, double h, double r) {
        double qx = Math.abs(x - w / 2) - (w / 2 - r), qy = Math.abs(y - h / 2) - (h / 2 - r);
        return Math.min(Math.max(qx, qy), 0) + Math.hypot(Math.max(qx, 0), Math.max(qy, 0)) - r;
    }

    /**
     * Draws a scene's picture into the rounded box (design units). While its texture is still waiting for the frame
     * budget (or the picture is missing), a soft sky gradient of the scene stands in for it.
     */
    static void backdrop(int scene, float x, float y, float w, float h, float r) {
        scene = Math.clamp(scene, 0, FILES.length - 1);
        int pw = Math.max(1, Math.round(Kx.px(w))), ph = Math.max(1, Math.round(Kx.px(h)));
        float pr = Kx.px(r);
        String key = scene + "@" + pw + "x" + ph + "r" + Math.round(pr * 2);
        Entry e = CACHE.get(key);
        if (e == null && load(scene)) {
            long now = Kx.now();
            if (now != budgetFrame) { budgetFrame = now; spent = 0; }
            if (spent < BUDGET_NS) {
                long t0 = System.nanoTime();
                try {
                    e = build(scene, pw, ph, pr);
                    CACHE.put(key, e);
                    while (CACHE.size() > CACHE_LIMIT) {
                        var eldest = CACHE.entrySet().iterator().next();
                        MinecraftClient.getInstance().getTextureManager().destroyTexture(eldest.getValue().id());
                        CACHE.remove(eldest.getKey());
                    }
                } catch (RuntimeException ex) {
                    e = null;
                }
                spent += System.nanoTime() - t0;
            }
        }
        if (e == null) {
            Kx.rectRaw(x, y, w, h, r, Gradient.of(180, FALLBACK[scene][0], FALLBACK[scene][1]));
            return;
        }
        var m = Kx.c.getMatrices();
        m.pushMatrix();
        m.translate(Kx.px(x), Kx.px(y));
        m.scale(Kx.px(w) / e.w(), Kx.px(h) / e.h());
        Kx.c.drawTexture(RenderPipelines.GUI_TEXTURED, e.id(), 0, 0, 0f, 0f, e.w(), e.h(), e.w(), e.h(), Kx.a(0xFFFFFFFF));
        m.popMatrix();
    }

    // ------------------------------------------------------------------ the miniature menu

    /**
     * A miniature of the new Krovex menu in look {@code l}: panel, logo, tab group with the first tab active, search,
     * two module cards (icon tile, title, one switch on and one off), a slider and the Save button. All colours come
     * from {@link DeckTheme#mini}, i.e. the same tokens the real menu uses for that look. {@code labels}: real words
     * (large previews) instead of text bars.
     */
    static void mini(Kx.Look l, float x, float y, float w, float h, boolean labels) {
        int[] t = DeckTheme.mini(l);
        int panelTop = t[0], panelBottom = t[1], cardTop = t[2], cardBottom = t[3], line = t[4], text = t[5], muted = t[6];
        int chip = t[7], trackOff = t[8], knobOff = t[9], tileFrom = t[10], tileTo = t[11], saveTop = t[12], saveBottom = t[13];
        int saveText = t[14], trackTop = t[16], trackBottom = t[17], activeTab = t[18];
        float s = h / 100f;
        float px = x + w * .07f, py = y + h * .13f, pw = w * .86f, ph = h * .76f;
        // panel (with a soft shadow so it lifts off the picture like the real one)
        KxPaint.shadow(Kx.c, Kx.px(px), Kx.px(py + 2 * s), Kx.px(pw), Kx.px(ph), Kx.px(7 * s), Kx.px(9 * s), 0x66000000);
        KxPaint.rrect(Kx.c, Kx.px(px), Kx.px(py), Kx.px(pw), Kx.px(ph), Kx.px(7 * s), Gradient.of(180, panelTop, panelBottom), null,
                Math.max(1, Kx.px(.6f * s)), line, 0, 0);
        // header: logo, tab group (first tab active), search
        float hy = py + 6 * s;
        Kx.rectRaw(px + 6 * s, hy + 1 * s, 8 * s, 8 * s, 2.5f * s, Gradient.of(145, trackTop, trackBottom));
        float tgW = pw * .46f, tgH = 10 * s, tgX = px + (pw - tgW) / 2;
        Kx.rectRaw(tgX, hy, tgW, tgH, tgH / 2, chip);
        float tabW = (tgW - 3 * s) / 3, tabH = tgH - 3 * s;
        String[] tabs = {"Home", "Modules", "Theme"};
        for (int i = 0; i < 3; i++) {
            float tx = tgX + 1.5f * s + i * tabW;
            if (i == 0) Kx.rectRaw(tx, hy + 1.5f * s, tabW, tabH, tabH / 2, activeTab);
            int tc = i == 0 ? text : muted;
            if (labels) {
                float fs = 4.2f * s;
                Kx.textRaw(tabs[i], tx + (tabW - Kx.textW(tabs[i], fs, 700)) / 2, hy + 1.5f * s + (tabH - fs) / 2 - .3f * s, fs, 700, tc);
            } else {
                float bw = tabW * .5f;
                Kx.rectRaw(tx + (tabW - bw) / 2, hy + 1.5f * s + tabH / 2 - 1.1f * s, bw, 2.2f * s, 1.1f * s, tc);
            }
        }
        Kx.rectRaw(px + pw - 6 * s - pw * .13f, hy + 1 * s, pw * .13f, 8 * s, 4 * s, chip);
        // two module cards: one on, one off
        float by = py + 22 * s, gap = 5 * s;
        float cw = (pw - 12 * s - gap) / 2, ch = Math.max(20 * s, ph - 22 * s - 20 * s);
        String[][] cards = {{"Sprint", "Movement"}, {"Zoom", "Camera"}};
        for (int i = 0; i < 2; i++) {
            float cx = px + 6 * s + i * (cw + gap);
            KxPaint.rrect(Kx.c, Kx.px(cx), Kx.px(by), Kx.px(cw), Kx.px(ch), Kx.px(5 * s), Gradient.of(180, cardTop, cardBottom), null,
                    Math.max(1, Kx.px(.5f * s)), line, 0, 0);
            Kx.rectRaw(cx + 4.5f * s, by + 4.5f * s, 9 * s, 9 * s, 2.6f * s, Gradient.of(160, tileFrom, tileTo));
            float tyy = by + 4.5f * s + 9 * s + 3.5f * s;
            if (labels) {
                Kx.textRaw(cards[i][0], cx + 4.5f * s, tyy, 4.6f * s, 800, text);
                Kx.textRaw(cards[i][1], cx + 4.5f * s, tyy + 6 * s, 3.6f * s, 600, muted);
            } else {
                Kx.rectRaw(cx + 4.5f * s, tyy, cw * .42f, 2.6f * s, 1.3f * s, text);
                Kx.rectRaw(cx + 4.5f * s, tyy + 5 * s, cw * .28f, 2.2f * s, 1.1f * s, muted);
            }
            // switch
            float sw = 15 * s, sh = 8.5f * s, sx = cx + cw - 4.5f * s - sw, sy = by + 5 * s;
            boolean on = i == 0;
            if (on) Kx.rectRaw(sx, sy, sw, sh, sh / 2, Gradient.of(180, trackTop, trackBottom));
            else Kx.rectRaw(sx, sy, sw, sh, sh / 2, trackOff);
            float kd = sh - 2.4f * s;
            Kx.rectRaw(on ? sx + sw - 1.2f * s - kd : sx + 1.2f * s, sy + 1.2f * s, kd, kd, kd / 2, on ? 0xFFFFFFFF : knobOff);
        }
        // slider and Save button along the bottom
        float bottom = by + ch + (py + ph - (by + ch)) / 2;
        float slW = pw * .42f, slX = px + 6 * s;
        Kx.rectRaw(slX, bottom - 1.1f * s, slW, 2.2f * s, 1.1f * s, line | 0x40000000);
        Kx.rectRaw(slX, bottom - 1.1f * s, slW * .62f, 2.2f * s, 1.1f * s, Gradient.of(90, trackTop, trackBottom));
        Kx.rectRaw(slX + slW * .62f - 2.6f * s, bottom - 2.6f * s, 5.2f * s, 5.2f * s, 2.6f * s, 0xFFFFFFFF);
        float bw = 22 * s, bh = 8.5f * s, bx = px + pw - 6 * s - bw;
        Kx.rectRaw(bx, bottom - bh / 2, bw, bh, bh / 2, Gradient.of(180, saveTop, saveBottom));
        if (labels) {
            float fs = 4.2f * s;
            Kx.textRaw("Save", bx + (bw - Kx.textW("Save", fs, 800)) / 2, bottom - fs / 2 - .3f * s, fs, 800, saveText);
        } else {
            Kx.rectRaw(bx + bw * .3f, bottom - 1.1f * s, bw * .4f, 2.2f * s, 1.1f * s, saveText);
        }
    }
}
