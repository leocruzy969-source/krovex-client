package com.krovex.client.gui.deck;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.texture.AbstractTexture;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.entity.player.SkinTextures;
import net.minecraft.util.Identifier;

import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;

/**
 * Rounded skin heads for the deck engine (the new pause screen's top bar and player card). The 8x8 face (skin pixels
 * at 8,8) with the hat layer (40,8) on top is read ONCE per skin texture and kept as 64 ARGB ints; the picture itself
 * is rasterised by {@link DeckGfx#image} (cached per skin + physical size): nearest-neighbour scaled, clipped to a
 * rounded square with an anti-aliased edge (radius = 20% of the size).
 * <p>
 * Pixels come from the texture the game already holds: a downloaded skin is a {@link NativeImageBackedTexture}
 * (PlayerSkinTextureDownloader registers one per skin), so its image is read in memory; the default skins (Steve,
 * Alex...) are resources and are read from the resource manager once. When neither works {@link #draw} returns false
 * and the caller draws the old square head. A failure is retried at most every 5 s (no file read every frame).
 */
public final class DeckHeads {
    private DeckHeads() {}

    private static final long RETRY_MS = 5000;
    private static final Map<Identifier, int[]> FACES = new HashMap<>();
    private static final Map<Identifier, Long> FAILED = new HashMap<>();

    /**
     * Draws {@code skin}'s rounded head into the design square (x, y, size). Inside a deck frame. Returns false (nothing
     * drawn) when the skin's pixels can't be read; the caller then falls back to the square head.
     */
    public static boolean draw(SkinTextures skin, float x, float y, float size) { return draw(skin, x, y, size, .20); }

    /** The same as a full circle. */
    static boolean drawRound(SkinTextures skin, float x, float y, float size) { return draw(skin, x, y, size, .5); }

    private static boolean draw(SkinTextures skin, float x, float y, float size, double round) {
        if (skin == null || size <= 0) return false;
        Identifier id;
        try {
            id = skin.body().texturePath();
        } catch (RuntimeException e) {
            return false;
        }
        if (id == null) return false;
        int[] face = face(id);
        if (face == null) return false;
        DeckGfx.image((round < .5 ? "head|" : "round|") + id, x, y, size, size, 0xFFFFFFFF, false, (w, h) -> raster(face, w, h, round));
        return true;
    }

    /** The 64 pixels of a skin's face with its hat layer, null while they can't be read; for {@link #raster} on another thread. */
    static int[] pixels(SkinTextures skin) {
        try {
            return skin == null || skin.body() == null ? null : face(skin.body().texturePath());
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** The 8x8 face (hat layer composited over it), straight ARGB, or null when it can't be read (yet). */
    private static int[] face(Identifier id) {
        int[] f = FACES.get(id);
        if (f != null) return f;
        Long failedAt = FAILED.get(id);
        long now = System.currentTimeMillis();
        if (failedAt != null && now - failedAt < RETRY_MS) return null;
        try {
            f = read(id);
        } catch (RuntimeException | LinkageError e) {
            f = null;
        }
        if (f == null) {
            if (FAILED.size() > 64) FAILED.clear();
            FAILED.put(id, now);
            return null;
        }
        if (FACES.size() > 32) FACES.clear();   // a handful of skins per session; never grows without bound
        FACES.put(id, f);
        FAILED.remove(id);
        return f;
    }

    private static int[] read(Identifier id) {
        MinecraftClient mc = MinecraftClient.getInstance();
        // 1) the texture the game holds (downloaded skins)
        AbstractTexture tex = mc.getTextureManager().getTexture(id);
        if (tex instanceof NativeImageBackedTexture nt) {
            NativeImage img = nt.getImage();
            if (img != null) {
                int[] f = extract(img);
                if (f != null) return f;
            }
        }
        // 2) a resource (default skins)
        var res = mc.getResourceManager().getResource(id);
        if (res.isEmpty()) return null;
        try (InputStream in = res.get().getInputStream(); NativeImage img = NativeImage.read(in)) {
            return extract(img);
        } catch (java.io.IOException e) {
            return null;
        }
    }

    /** Face (8,8) + hat (40,8) from a 64-wide skin (64x32 legacy skins have both in the top half too). */
    private static int[] extract(NativeImage img) {
        int iw = img.getWidth(), ih = img.getHeight();
        if (iw < 64 || ih < 16) return null;
        int sc = iw / 64;                                     // HD skins (128, 256 ...) scale the layout
        if (sc < 1 || ih < 16 * sc) return null;
        int[] out = new int[64];
        for (int y = 0; y < 8; y++) {
            for (int x = 0; x < 8; x++) {
                int base = img.getColorArgb((8 + x) * sc, (8 + y) * sc) | 0xFF000000;   // the face layer is opaque
                int hat = img.getColorArgb((40 + x) * sc, (8 + y) * sc);
                out[y * 8 + x] = over(hat, base);
            }
        }
        return out;
    }

    /** Straight-alpha "hat over face" (face is opaque, so the result is opaque). */
    private static int over(int top, int bottom) {
        int a = top >>> 24;
        if (a == 0) return bottom;
        if (a == 255) return top;
        float k = a / 255f;
        int r = Math.round((top >> 16 & 255) * k + (bottom >> 16 & 255) * (1 - k));
        int g = Math.round((top >> 8 & 255) * k + (bottom >> 8 & 255) * (1 - k));
        int b = Math.round((top & 255) * k + (bottom & 255) * (1 - k));
        return 0xFF000000 | r << 16 | g << 8 | b;
    }

    /** The face scaled nearest-neighbour to w x h, clipped to a rounded square (radius = {@code round} of its size), straight ARGB. */
    static int[] raster(int[] face, int w, int h, double round) {
        int[] out = new int[w * h];
        double r = Math.min(w, h) * round;
        for (int py = 0; py < h; py++) {
            int fy = Math.min(7, py * 8 / h);
            for (int px = 0; px < w; px++) {
                int fx = Math.min(7, px * 8 / w);
                double cov = coverage(px + .5, py + .5, w, h, r);
                if (cov <= 0) continue;
                int c = face[fy * 8 + fx];
                int a = (int) Math.round((c >>> 24) * cov);
                out[py * w + px] = a << 24 | (c & 0xFFFFFF);
            }
        }
        return out;
    }

    /** Anti-aliased coverage of the pixel centre (x, y) inside a w x h rounded rect with corner radius r. */
    private static double coverage(double x, double y, double w, double h, double r) {
        double qx = Math.abs(x - w / 2) - (w / 2 - r), qy = Math.abs(y - h / 2) - (h / 2 - r);
        double outside = Math.hypot(Math.max(qx, 0), Math.max(qy, 0)) + Math.min(Math.max(qx, qy), 0) - r;
        double c = .5 - outside;
        return c < 0 ? 0 : c > 1 ? 1 : c;
    }
}
