package com.krovex.client.visuals;

import com.mojang.blaze3d.systems.GpuDevice;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.textures.TextureFormat;
import net.minecraft.client.texture.NativeImage;

/**
 * The noise the storm shader lays puddles, waves and fog lumps with, as one picture that repeats without a seam. The shader used
 * to work it out for every pixel; the picture is cheaper, and its smaller copies (mip levels) keep far ground calm: noise finer
 * than a pixel flickers as soon as the camera moves.
 * <p>
 * Red + green / 255 = the big shapes, repeating every {@link #BIG} blocks. Blue = the small shapes and the shore line, alpha =
 * waves, both every {@link #SMALL} blocks. Both sizes fit into the 4096 blocks after which {@link Puddles} starts the camera
 * position over, so nothing moves there.
 */
final class StormNoise {
    static final int SIZE = 1024, LEVELS = 8, BIG = 512, SMALL = 64;

    private static Thread painter;
    private static volatile NativeImage[] painted;
    private static volatile Throwable problem;
    private static GpuTexture texture;
    private static GpuTextureView view;

    private StormNoise() {}

    /** The picture, or null as long as it is being painted (a moment, on a thread of its own). */
    static GpuTextureView view(GpuDevice device) {
        if (view != null) return view;
        if (problem != null) throw new IllegalStateException("storm noise: " + problem);
        if (painter == null) {
            painter = new Thread(() -> {
                try { painted = paint(); } catch (Throwable e) { problem = e; }
            }, "Krovex storm noise");
            painter.setDaemon(true);
            painter.start();
        }
        NativeImage[] levels = painted;
        if (levels == null) return null;
        texture = device.createTexture("Krovex storm noise", GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING, TextureFormat.RGBA8, SIZE, SIZE, 1, LEVELS);
        var encoder = device.createCommandEncoder();
        for (int l = 0; l < LEVELS; l++) {
            encoder.writeToTexture(texture, levels[l], l, 0, 0, 0, SIZE >> l, SIZE >> l, 0, 0);
            levels[l].close();
        }
        painted = null;
        view = device.createTextureView(texture);
        return view;
    }

    static GpuTexture texture() { return texture; }

    /** How much the ground at a place wants to be a puddle, 0..1: the same numbers the shader reads from the picture. */
    static float field(double x, double z) {
        return big((float) (floorMod(x, BIG) / BIG), (float) (floorMod(z, BIG) / BIG)) * .74f
                + small((float) (floorMod(x, SMALL) / SMALL), (float) (floorMod(z, SMALL) / SMALL)) * .282f - .011f;
    }

    private static double floorMod(double v, int n) { return v - Math.floor(v / n) * n; }

    private static float big(float u, float v) { return noise(u, v, 44, 0) * .55f + noise(u, v, 93, 7) * .28f + noise(u, v, 205, 3) * .17f; }

    private static float small(float u, float v) {
        float shapes = noise(u, v, 20, 31) * .55f + noise(u, v, 42, 73) * .28f + noise(u, v, 93, 149) * .17f;
        return (shapes * .26f + noise(u, v, 166, 5) * .022f) / .282f;
    }

    private static NativeImage[] paint() {
        int n = SIZE;
        float[] big = new float[n * n], small = new float[n * n], wave = new float[n * n];
        for (int y = 0; y < n; y++) for (int x = 0; x < n; x++) {
            float u = (x + .5f) / n, v = (y + .5f) / n;
            int i = y * n + x;
            big[i] = big(u, v);
            small[i] = small(u, v);
            wave[i] = noise(u, v, 109, 211);
        }
        NativeImage[] out = new NativeImage[LEVELS];
        for (int l = 0; l < LEVELS; l++, n >>= 1) {
            if (l > 0) { big = half(big, n); small = half(small, n); wave = half(wave, n); }
            out[l] = new NativeImage(n, n, false);
            for (int i = 0; i < n * n; i++) {
                float b = Math.clamp(big[i], 0f, 1f) * 255f;
                int hi = Math.min(254, (int) b), lo = Math.round((b - hi) * 255f);
                out[l].setColorArgb(i % n, i / n, Math.round(wave[i] * 255f) << 24 | hi << 16 | lo << 8 | Math.round(small[i] * 255f));
            }
        }
        return out;
    }

    /** The next smaller level: n = its size. */
    private static float[] half(float[] from, int n) {
        float[] to = new float[n * n];
        for (int y = 0; y < n; y++) for (int x = 0; x < n; x++) {
            int i = y * 2 * n * 2 + x * 2;
            to[y * n + x] = (from[i] + from[i + 1] + from[i + n * 2] + from[i + n * 2 + 1]) * .25f;
        }
        return to;
    }

    /** Soft noise of so many cells across the picture; the last cell joins the first one. */
    private static float noise(float u, float v, int cells, int seed) {
        float x = u * cells, y = v * cells;
        int ix = (int) x, iy = (int) y;
        float fx = x - ix, fy = y - iy;
        fx = fx * fx * (3f - 2f * fx);
        fy = fy * fy * (3f - 2f * fy);
        int x0 = ix % cells + seed, x1 = (ix + 1) % cells + seed, y0 = iy % cells + seed, y1 = (iy + 1) % cells + seed;
        float a = hash(x0, y0), b = hash(x1, y0), c = hash(x0, y1), d = hash(x1, y1);
        float top = a + (b - a) * fx, bottom = c + (d - c) * fx;
        return top + (bottom - top) * fy;
    }

    private static float hash(float x, float y) {
        float a = fract(x * .1031f), b = fract(y * .1031f), c = a;
        float d = a * (b + 33.33f) + b * (c + 33.33f) + c * (a + 33.33f);
        a += d; b += d; c += d;
        return fract((a + b) * c);
    }

    private static float fract(float v) { return v - (float) Math.floor(v); }
}
