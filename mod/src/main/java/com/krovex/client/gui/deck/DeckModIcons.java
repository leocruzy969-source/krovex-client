package com.krovex.client.gui.deck;

import com.krovex.client.gui.deck.DeckType.Style;
import com.krovex.client.mods.ModEntry;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;

/**
 * Mod icons for {@link DeckMods}: read from the jar, scaled to the exact pixel size and rounded on a thread of its own, so a
 * list of 200 mods scrolls without a hitch. Until one is ready (or when a mod has none) a tile with its first letter stands in.
 */
final class DeckModIcons {
    private DeckModIcons() {}

    /** Finished pixels by icon and size; NONE = could not be read. */
    private static final int KEEP = 700;
    private static final int[] NONE = {}, WAITING = {};
    private static final Map<String, int[]> READY = new LinkedHashMap<>(256, .75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, int[]> e) { return size() > KEEP; }
    };
    private static final ExecutorService READER = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "Krovex mod icons");
        t.setDaemon(true);
        t.setPriority(Thread.NORM_PRIORITY - 1);
        return t;
    });

    static void draw(ModEntry m, float x, float y, float size, float r) {
        int px = Math.max(1, Math.round(size * DeckGfx.s()));
        String key = m.id + "|" + m.version + "|" + m.fileName + "|" + px;
        int[] p = m.icon == null ? NONE : pixels(m, key, px, r * DeckGfx.s());
        if (p != NONE && p != WAITING) {
            DeckGfx.image("mod|" + key, x, y, size, size, 0xFFFFFFFF, false, (w, h) -> p.length == w * h ? p : null);
            return;
        }
        DeckPauseKit.tile(x, y, size, size, r);
        if (p == WAITING) return;                                      // no letter that is replaced a moment later
        int cp = m.name.codePointAt(0);
        DeckType.drawCentre(size > 50 ? Style.L_NUM : Style.L_HEAD, new String(Character.toChars(cp)).toUpperCase(Locale.ROOT), x + size / 2, y + size / 2, DeckTheme.TEXT_2);
    }

    private static int[] pixels(ModEntry m, String key, int px, float r) {
        synchronized (READY) {
            int[] p = READY.get(key);
            if (p != null) return p;
            READY.put(key, WAITING);
        }
        READER.execute(() -> {
            int[] p = NONE;
            try {
                LobbyPics.Px src = decode(m.icon.call());
                if (src != null) p = fit(src, px, r);
            } catch (Exception | OutOfMemoryError ignored) {
                // a missing or odd picture: the letter tile
            }
            synchronized (READY) { READY.put(key, p); }
        });
        return WAITING;
    }

    /** In memory only: ImageIO's usual way writes a temporary file per picture. */
    private static LobbyPics.Px decode(byte[] file) throws IOException {
        if (file == null) return null;
        BufferedImage b = ImageIO.read(new MemoryCacheImageInputStream(new ByteArrayInputStream(file)));
        if (b == null || b.getWidth() > 4096 || b.getHeight() > 4096) return null;
        return new LobbyPics.Px(b.getWidth(), b.getHeight(), b.getRGB(0, 0, b.getWidth(), b.getHeight(), null, 0, b.getWidth()));
    }

    /** The whole picture inside an n x n square with rounded corners: averaged when it shrinks, crisp blocks when it grows. */
    static int[] fit(LobbyPics.Px p, int n, float r) {
        int[] out = new int[n * n];
        double k = Math.max(p.w(), p.h()) / (double) n, ox = (n - p.w() / k) / 2, oy = (n - p.h() / k) / 2;
        for (int y = 0; y < n; y++) for (int x = 0; x < n; x++) {
            double x0 = Math.max(0, (x - ox) * k), x1 = Math.min(p.w(), (x + 1 - ox) * k), y0 = Math.max(0, (y - oy) * k), y1 = Math.min(p.h(), (y + 1 - oy) * k);
            if (x1 <= x0 || y1 <= y0) continue;
            double a = 0, cr = 0, cg = 0, cb = 0;
            for (int sy = (int) y0; sy < y1; sy++) for (int sx = (int) x0; sx < x1; sx++) {
                int c = p.argb()[sy * p.w() + sx];
                double v = (Math.min(x1, sx + 1) - Math.max(x0, sx)) * (Math.min(y1, sy + 1) - Math.max(y0, sy)) * (c >>> 24);
                a += v;
                cr += v * (c >> 16 & 255);
                cg += v * (c >> 8 & 255);
                cb += v * (c & 255);
            }
            if (a <= 0) continue;
            double qx = Math.abs(x + .5 - n / 2.0) - (n / 2.0 - r), qy = Math.abs(y + .5 - n / 2.0) - (n / 2.0 - r);
            double cover = Math.clamp(.5 - (Math.hypot(Math.max(qx, 0), Math.max(qy, 0)) + Math.min(Math.max(qx, qy), 0) - r), 0, 1);
            out[y * n + x] = (int) Math.round(a / (k * k) * cover) << 24 | (int) Math.round(cr / a) << 16 | (int) Math.round(cg / a) << 8 | (int) Math.round(cb / a);
        }
        return out;
    }
}
