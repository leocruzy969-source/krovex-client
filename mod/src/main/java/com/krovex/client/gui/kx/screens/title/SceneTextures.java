package com.krovex.client.gui.kx.screens.title;

import net.minecraft.client.MinecraftClient;
import net.minecraft.util.Identifier;

import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;

/**
 * The block pictures the Scene title is built from, read at run time from the game's own resources (so a resource pack
 * that changes grass or leaves changes the title too; nothing is shipped). Animated textures give their first frame,
 * pictures bigger than 64 px are thinned out, and a missing one becomes a flat colour, never an error.
 */
final class SceneTextures {
    /** A block picture in linear light with its smaller versions (each half the size of the one before, down to 1 x 1). */
    static final class Tex {
        /** Size of the full picture; {@code mip[0]} is n x n texels of red, green, blue, alpha. */
        final int n;
        final float[][] mip;
        /** The same with its holes filled by a dark average (far leaves, where single holes only flicker). */
        float[][] solid;

        Tex(int n, float[] full) {
            this.n = n;
            mip = chain(n, full);
            boolean holes = false;
            for (int i = 3; i < full.length; i += 4) if (full[i] < .5f) { holes = true; break; }
            if (!holes) { solid = mip; return; }
            float[] avg = mip[mip.length - 1], f = full.clone();
            for (int i = 0; i < f.length; i += 4) if (f[i + 3] < .5f) { f[i] = avg[0] * .42f; f[i + 1] = avg[1] * .42f; f[i + 2] = avg[2] * .42f; f[i + 3] = 1; }
            solid = chain(n, f);
        }

        private static float[][] chain(int n, float[] full) {
            int levels = 1;
            while (n >> levels > 0) levels++;
            float[][] m = new float[levels][];
            m[0] = full;
            for (int l = 1; l < levels; l++) {
                int s = n >> l, p = s * 2;
                float[] a = m[l - 1], b = m[l] = new float[s * s * 4];
                for (int y = 0; y < s; y++) for (int x = 0; x < s; x++) {
                    float r = 0, g = 0, bl = 0, al = 0;
                    for (int k = 0; k < 4; k++) {
                        int i = ((y * 2 + (k >> 1)) * p + x * 2 + (k & 1)) * 4;
                        float w = a[i + 3];
                        r += a[i] * w; g += a[i + 1] * w; bl += a[i + 2] * w; al += w;
                    }
                    int o = (y * s + x) * 4;
                    if (al > 0) { b[o] = r / al; b[o + 1] = g / al; b[o + 2] = bl / al; }
                    b[o + 3] = al / 4;
                }
            }
            return m;
        }
    }

    private static final int MAX = 64;
    /** Linear light of every 8-bit value. */
    static final float[] LIN = new float[256];
    static { for (int i = 0; i < 256; i++) LIN[i] = (float) Math.pow(i / 255.0, 2.2); }

    /** Per block: top, side and bottom picture. */
    final Tex[] top = new Tex[SceneBlocks.COUNT], side = new Tex[SceneBlocks.COUNT], bottom = new Tex[SceneBlocks.COUNT];
    /** The coloured fringe on the side of a grass block. */
    final Tex fringe;

    /** {@code source} gives the picture of a path such as textures/block/stone.png (null when missing). */
    SceneTextures(Function<String, BufferedImage> source) {
        Map<String, Tex> all = new HashMap<>();
        Function<String, Tex> get = name -> all.computeIfAbsent(name, n -> read(source, n));
        for (int i = 1; i < SceneBlocks.COUNT; i++) {
            if (SceneBlocks.SHAPE[i] == SceneBlocks.NONE) continue;
            top[i] = get.apply(SceneBlocks.TOP[i]);
            side[i] = get.apply(SceneBlocks.SIDE[i]);
            bottom[i] = get.apply(SceneBlocks.BOTTOM[i]);
        }
        fringe = get.apply("grass_block_side_overlay");
    }

    /** Reads every texture the scene uses. Safe off the game thread (resource reads only). */
    static SceneTextures load() { return new SceneTextures(SceneTextures::image); }

    private static Tex read(Function<String, BufferedImage> source, String name) {
        try {
            BufferedImage img = source.apply("textures/block/" + name + ".png");
            if (img != null) {
                int w = img.getWidth(), n = Math.min(MAX, Integer.highestOneBit(Math.max(1, w)));
                float[] p = new float[n * n * 4];
                for (int y = 0; y < n; y++) for (int x = 0; x < n; x++) {
                    int c = img.getRGB(x * w / n, Math.min(img.getHeight() - 1, y * w / n)), i = (y * n + x) * 4;     // first frame of a strip
                    p[i] = LIN[c >> 16 & 255]; p[i + 1] = LIN[c >> 8 & 255]; p[i + 2] = LIN[c & 255]; p[i + 3] = (c >>> 24) / 255f;
                }
                return new Tex(n, p);
            }
        } catch (RuntimeException | OutOfMemoryError e) { /* a flat colour instead */ }
        float[] flat = {.21f, .21f, .21f, 1};
        return new Tex(1, flat);
    }

    /** Reads a vanilla resource as a picture (null when missing or unreadable). */
    static BufferedImage image(String path) {
        try {
            var res = MinecraftClient.getInstance().getResourceManager().getResource(Identifier.ofVanilla(path));
            if (res.isEmpty()) return null;
            try (InputStream in = res.get().getInputStream()) { return javax.imageio.ImageIO.read(in); }
        } catch (Exception | OutOfMemoryError e) {        // also a pack picture far too big to read
            return null;
        }
    }
}
