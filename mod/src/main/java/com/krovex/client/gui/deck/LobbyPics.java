package com.krovex.client.gui.deck;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;

/**
 * Small pictures on the lobby pages (server icons, world icons, skins, sky previews): read in the background, then drawn
 * with round corners at screen size. What is drawn stays on the graphics card; the pixels it was made from only stay a moment
 * and are read again when another size is needed.
 */
final class LobbyPics {
    private LobbyPics() {}

    /** Straight ARGB pixels. */
    record Px(int w, int h, int[] argb) {}

    private static final class Pic {
        CompletableFuture<Px> pixels;                           // null = let go
        long asked;
        int w, h;                                               // drawn last in this size, in window pixels
    }

    private static final int KEEP = 160;
    /** Icons and skins (up to 64 x 64) keep their pixels; bigger pictures only so long after somebody wanted them, less when there are {@link #MANY}. */
    private static final int SMALL = 64 * 64;
    private static final long HOLD_NS = 1_000_000_000L, SHORT_NS = 200_000_000L, MANY = 1_500_000;
    private static final Map<String, Pic> LOADED = new LinkedHashMap<>(64, .75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, Pic> e) { return size() > KEEP; }
    };

    /**
     * Draws the picture called {@code key} into the box, cut to fill it, corners {@code r}. {@code load} runs off the render
     * thread, again when the pixels are needed later, and may return null; without it (null) only what is there is drawn. False
     * while it is not there (yet): draw a stand-in. Use another key when the content changes.
     */
    static boolean draw(String key, Callable<Px> load, float x, float y, float w, float h, float r) {
        String name = "lp|" + key + "|" + r;
        Pic had = LOADED.get(key);
        if (had != null && DeckGfx.again(name, x, y, w, h, 0, 0)) return true;
        Px p = get(key, load);
        if (p == null) return had != null && had.w > 0 && DeckGfx.again(name, x, y, w, h, had.w, had.h);        // another size: the old one until the pixels are back
        DeckGfx.image(name, x, y, w, h, 0xFFFFFFFF, false, (pw, ph) -> raster(p, pw, ph, r * DeckGfx.s()));
        Pic now = LOADED.get(key);
        now.w = Math.max(1, Math.round(w * DeckGfx.s()));
        now.h = Math.max(1, Math.round(h * DeckGfx.s()));
        return true;
    }

    /** The pixels, or null while they load (or cannot be read). To draw them use {@link #draw}: asking keeps them. */
    static Px get(String key, Callable<Px> load) {
        Pic p = LOADED.get(key);
        if ((p == null || p.pixels == null) && load != null) {
            if (p == null) LOADED.put(key, p = new Pic());
            p.pixels = CompletableFuture.supplyAsync(() -> {
                try { return load.call(); } catch (Exception | LinkageError e) { return null; }
            });
        }
        if (p == null || p.pixels == null) return null;
        p.asked = System.nanoTime();
        return p.pixels.isDone() ? p.pixels.join() : null;
    }

    /** Now and then while a menu is drawn: lets go of pixels nobody asked for lately. */
    static void sweep() {
        long now = System.nanoTime(), all = 0;
        for (Pic p : LOADED.values()) all += big(p);
        for (Pic p : LOADED.values()) if (big(p) > 0 && now - p.asked > (all > MANY ? SHORT_NS : HOLD_NS)) p.pixels = null;
    }

    /** How many pixels it holds; 0 for a small one, one that is still read and one that cannot be read. */
    private static int big(Pic p) {
        Px px = p.pixels != null && p.pixels.isDone() ? p.pixels.join() : null;
        return px == null || px.argb.length <= SMALL ? 0 : px.argb.length;
    }

    static void forget(String key) { LOADED.remove(key); }
    static void forgetAll(String start) { LOADED.keySet().removeIf(k -> k.startsWith(start)); }

    static Px png(byte[] bytes) throws java.io.IOException { return bytes == null ? null : png(new ByteArrayInputStream(bytes)); }

    static Px png(InputStream in) throws java.io.IOException {
        try (in) {
            BufferedImage b = javax.imageio.ImageIO.read(in);
            return b == null || b.getWidth() > 4096 || b.getHeight() > 4096 ? null : new Px(b.getWidth(), b.getHeight(), b.getRGB(0, 0, b.getWidth(), b.getHeight(), null, 0, b.getWidth()));
        }
    }

    /** Cut to fill w x h; averaged when it gets smaller, hard pixels when it gets bigger. */
    private static int[] raster(Px p, int w, int h, double r) {
        double k = Math.min(p.w / (double) w, p.h / (double) h), ox = (p.w - w * k) / 2, oy = (p.h - h * k) / 2;
        int[] out = new int[w * h];
        double rr = Math.min(r, Math.min(w, h) / 2.0);
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            double qx = Math.abs(x + .5 - w / 2.0) - (w / 2.0 - rr), qy = Math.abs(y + .5 - h / 2.0) - (h / 2.0 - rr);
            double cov = Math.clamp(.5 - (Math.hypot(Math.max(qx, 0), Math.max(qy, 0)) + Math.min(Math.max(qx, qy), 0) - rr), 0, 1);
            if (cov <= 0) continue;
            int c = area(p, ox + x * k, oy + y * k, ox + (x + 1) * k, oy + (y + 1) * k);
            out[y * w + x] = (int) Math.round((c >>> 24) * cov) << 24 | c & 0xFFFFFF;
        }
        return out;
    }

    private static int area(Px p, double x0, double y0, double x1, double y1) {
        double a = 0, r = 0, g = 0, b = 0, n = 0;
        for (int y = (int) Math.floor(y0); y < Math.ceil(y1); y++) for (int x = (int) Math.floor(x0); x < Math.ceil(x1); x++) {
            double part = (Math.min(x + 1, x1) - Math.max(x, x0)) * (Math.min(y + 1, y1) - Math.max(y, y0));
            if (part <= 0) continue;
            int c = p.argb[Math.clamp(y, 0, p.h - 1) * p.w + Math.clamp(x, 0, p.w - 1)];
            double ca = (c >>> 24) * part;
            a += ca; r += (c >> 16 & 255) * ca; g += (c >> 8 & 255) * ca; b += (c & 255) * ca; n += part;
        }
        if (a <= 0 || n <= 0) return 0;
        return (int) Math.round(a / n) << 24 | (int) Math.round(r / a) << 16 | (int) Math.round(g / a) << 8 | (int) Math.round(b / a);
    }
}
