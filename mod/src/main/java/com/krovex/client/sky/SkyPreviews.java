package com.krovex.client.sky;

import com.krovex.client.KrovexConfigPaths;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.util.Identifier;

import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Real previews of the sky presets (fix list 10): each preset's actual sky mesh (the same one the game draws) is rendered
 * on the CPU by a small software rasteriser (the one tools/SkyShot uses) on ONE background thread, once, and kept as a
 * PNG in config/krovex-client/sky-previews (key = kind, colours and intensity, so a changed sky is rebuilt). The game
 * thread only uploads the finished picture. Pictures of the game world: never tinted by the theme.
 * <p>
 * v2: twice the size, rendered with 4 samples a pixel (smooth edges, no stair-stepped lines), shown with a smooth
 * (linear) filter, and the sky's own horizon instead of a flat green ground. Imported picture skies show the picture.
 */
public final class SkyPreviews {
    private SkyPreviews() {}

    public static final int W = 480, H = 300;
    private static final int SS = 2;                 // samples per pixel along each axis
    private static final String VERSION = "-v5";
    private static final Map<String, Identifier> READY = new ConcurrentHashMap<>();
    private static final Set<String> QUEUED = ConcurrentHashMap.newKeySet();
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "Krovex sky previews");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY);
        return t;
    });

    private static String key(SkyPreset p) {
        if (p.isImageSky()) return "image-" + Integer.toHexString(String.valueOf(p.imagePath()).hashCode()) + VERSION;
        return p.kind().name().toLowerCase(java.util.Locale.ROOT) + "-" + Integer.toHexString(p.primaryColorArgb()) + "-"
                + Integer.toHexString(p.secondaryColorArgb()) + "-" + Math.round(p.intensity() * 100) + VERSION;
    }

    /** The preview texture for this preset, or null while it is still being made (it is queued on the first call). */
    public static Identifier get(SkyPreset p) {
        if (p == null || p.isVanilla() || p.isImageSky() && p.imagePath() == null) return null;
        String k = key(p);
        Identifier id = READY.get(k);
        if (id != null) return id;
        if (QUEUED.add(k)) {
            SkyPreset copy = p;
            WORKER.submit(() -> make(k, copy));
        }
        return null;
    }

    private static final class Pixels {
        final int[] px;
        volatile long asked = System.nanoTime();

        Pixels(int[] px) { this.px = px; }
    }

    private static final long HOLD_NS = 60_000_000_000L;
    private static final Map<String, Pixels> PIXELS = new ConcurrentHashMap<>();
    private static final Set<String> PIXELS_ASKED = ConcurrentHashMap.newKeySet();

    /**
     * The same preview as RGB pixels (W x H), for screens that draw their own pictures; Vanilla gets a drawing of
     * Minecraft's own sky. Null while it is being made (asked for on the first call). They go a minute after the last call.
     */
    public static int[] pixels(SkyPreset p) {
        if (p == null || p.isImageSky() && p.imagePath() == null) return null;
        String k = p.isVanilla() ? "vanilla" : key(p);
        Pixels had = PIXELS.get(k);
        if (had != null) had.asked = System.nanoTime();
        else if (PIXELS_ASKED.add(k)) WORKER.submit(() -> {
            try {
                if (p.isVanilla()) { keep(k, vanilla()); return; }
                Path file = file(k, p);
                BufferedImage img = file == null ? null : javax.imageio.ImageIO.read(file.toFile());
                if (img != null && img.getWidth() == W && img.getHeight() == H) keep(k, img.getRGB(0, 0, W, H, null, 0, W));
            } catch (Throwable e) {
                org.slf4j.LoggerFactory.getLogger("krovex-client").warn("Sky preview {} could not be made: {}", k, e.toString());
            }
        });
        return had == null ? null : had.px;
    }

    private static void keep(String k, int[] px) {
        Pixels p = new Pixels(px);
        PIXELS.put(k, p);
        look(k, p);
    }

    /** Lets the pixels go when nobody asked for them lately, else looks again later. */
    private static void look(String k, Pixels p) {
        java.util.concurrent.CompletableFuture.delayedExecutor(HOLD_NS, java.util.concurrent.TimeUnit.NANOSECONDS).execute(() -> {
            if (System.nanoTime() - p.asked < HOLD_NS) { if (PIXELS.get(k) == p) look(k, p); }
            else if (PIXELS.remove(k, p)) PIXELS_ASKED.remove(k);
        });
    }

    /** A name for this preset's preview that changes when its look changes. */
    public static String id(SkyPreset p) { return p.isVanilla() ? "vanilla" : key(p); }

    /** Frees the pixels of one sky, for a caller that has made its own picture of them. */
    public static void dropPixels(SkyPreset p) {
        String k = p.isVanilla() ? "vanilla" : key(p);
        PIXELS.remove(k);
        PIXELS_ASKED.remove(k);
    }

    /** Frees what {@link #pixels} keeps, now. */
    public static void dropPixels() {
        PIXELS.clear();
        PIXELS_ASKED.clear();
    }

    /** Minecraft's own day sky from the same viewpoint: blue, the square sun and the flat block clouds. */
    static int[] vanilla() {
        int[] out = new int[W * H];
        double pitch = .3, focal = H / 2.0 / Math.tan(Math.toRadians(75) / 2), cp = Math.cos(pitch), sp = Math.sin(pitch);
        for (int y = 0; y < H; y++) for (int x = 0; x < W; x++) {
            double r = 0, g = 0, b = 0;
            for (int s = 0; s < 4; s++) {
                double vx = (x + .25 + .5 * (s & 1) - W / 2.0) / focal, vy = (H / 2.0 - y - .25 - .5 * (s >> 1)) / focal;
                double dy = sp + vy * cp, dz = cp - vy * sp, up = Math.clamp(dy / Math.sqrt(vx * vx + dy * dy + dz * dz), 0, 1);
                double t = Math.pow(1 - up, 3);                                 // the fog colour toward the horizon
                double cr = 120 + 72 * t, cg = 167 + 49 * t, cb = 255;
                if (Math.max(Math.abs(vx - .52), Math.abs(vy - .34)) < .085) { cr = 255; cg = 255; cb = 232; }
                if (dy > .02) {
                    double k = 120 / dy, a = .82 * Math.clamp(1.25 - k / 1500, 0, 1);
                    if (a > 0 && cloud((int) Math.floor(vx * k / 12), (int) Math.floor(dz * k / 12))) {
                        cr += (255 - cr) * a; cg += (255 - cg) * a; cb += (255 - cb) * a;
                    }
                }
                r += cr; g += cg; b += cb;
            }
            out[y * W + x] = clamp((float) r / 4) << 16 | clamp((float) g / 4) << 8 | clamp((float) b / 4);
        }
        return out;
    }

    /** Clumps of 12 x 12 block cells, like the game's cloud picture. */
    private static boolean cloud(int x, int z) {
        double v = 0;
        for (int size = 8, w = 4; size > 1; size /= 2, w /= 2) {
            int gx = Math.floorDiv(x, size), gz = Math.floorDiv(z, size);
            double fx = (x - gx * size + .5) / size, fz = (z - gz * size + .5) / size;
            v += w * ((hash(gx, gz, size) * (1 - fx) + hash(gx + 1, gz, size) * fx) * (1 - fz)
                    + (hash(gx, gz + 1, size) * (1 - fx) + hash(gx + 1, gz + 1, size) * fx) * fz);
        }
        return v / 7 > .56;
    }

    private static double hash(int x, int z, int seed) {
        int h = x * 374761393 + z * 668265263 + seed * 1274126177;
        h = (h ^ h >>> 13) * 1274126177;
        return ((h ^ h >>> 16) & 0xFFFF) / 65535.0;
    }

    /** The preset's picture on disk, made now if it is not there yet; null when an imported picture cannot be read. */
    private static Path file(String k, SkyPreset p) throws java.io.IOException {
        Path dir = KrovexConfigPaths.configDir().resolve("sky-previews");
        Path file = dir.resolve(k + ".png");
        cleanOldVersions(dir);
        if (PaintedSky.of(p.kind()) != null) return shipped(dir, k, p);
        if (Files.exists(file)) return file;
        BufferedImage img;
        if (p.isImageSky()) {
            img = picture(p.imagePath());
            if (img == null) return null;
        } else {
            var built = SkyRenderer.buildForPreview(new SkyRenderer.MeshKey(p.kind(), p.primaryColorArgb(), p.secondaryColorArgb()));
            img = render(built, p, 8.0, .6, .3);
        }
        Files.createDirectories(dir);
        Path tmp = dir.resolve(k + ".tmp");
        javax.imageio.ImageIO.write(img, "png", tmp.toFile());
        Files.move(tmp, file, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        return file;
    }

    /** Painted skies come with their picture (drawn by tools/SkyGl from the same shader): copied out of the mod once. */
    private static Path shipped(Path dir, String k, SkyPreset p) throws java.io.IOException {
        Path file = dir.resolve(k + ".png");
        if (Files.exists(file)) return file;
        String from = "/assets/krovex-client/textures/sky_preview/" + p.kind().name().toLowerCase(java.util.Locale.ROOT) + ".png";
        try (var in = SkyPreviews.class.getResourceAsStream(from)) {
            if (in == null) throw new java.io.FileNotFoundException(from);
            Files.createDirectories(dir);
            Files.copy(in, file, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        }
        return file;
    }

    private static void make(String k, SkyPreset p) {
        try {
            Path file = file(k, p);
            if (file == null) return;
            byte[] png = Files.readAllBytes(file);
            MinecraftClient.getInstance().execute(() -> {
                try {
                    NativeImage image = NativeImage.read(new java.io.ByteArrayInputStream(png));
                    Identifier id = Identifier.of("krovex-client", "sky-preview/" + k);
                    // shown with a linear filter: the default nearest filter made the scaled previews blocky or jagged
                    var texture = new NativeImageBackedTexture(() -> "Krovex sky preview", image) {
                        { sampler = com.mojang.blaze3d.systems.RenderSystem.getSamplerCache().get(com.mojang.blaze3d.textures.FilterMode.LINEAR); }
                    };
                    MinecraftClient.getInstance().getTextureManager().registerTexture(id, texture);
                    texture.setImage(null);                    // the graphics card has it: frees the picture it came from
                    READY.put(k, id);
                } catch (Exception e) {
                    org.slf4j.LoggerFactory.getLogger("krovex-client").warn("Sky preview {} could not be shown: {}", k, e.toString());
                }
            });
        } catch (Throwable e) {
            org.slf4j.LoggerFactory.getLogger("krovex-client").warn("Sky preview {} could not be made: {}", k, e.toString());
        }
    }

    private static boolean cleaned;

    /** Deletes previews made by older versions of this class (they are never shown again). */
    private static void cleanOldVersions(Path dir) {
        if (cleaned) return;
        cleaned = true;
        if (!Files.isDirectory(dir)) return;
        try (var files = Files.list(dir)) {
            files.filter(f -> f.getFileName().toString().endsWith(".png") && !f.getFileName().toString().endsWith(VERSION + ".png"))
                    .forEach(f -> { try { Files.deleteIfExists(f); } catch (java.io.IOException ignored) { } });
        } catch (java.io.IOException ignored) {
        }
    }

    /** An imported picture, cover-fitted to W x H. */
    private static BufferedImage picture(String path) throws java.io.IOException {
        BufferedImage src = javax.imageio.ImageIO.read(Path.of(path).toFile());
        if (src == null) return null;
        double k = Math.max(W / (double) src.getWidth(), H / (double) src.getHeight());
        int w = Math.max(W, (int) Math.ceil(src.getWidth() * k)), h = Math.max(H, (int) Math.ceil(src.getHeight() * k));
        BufferedImage scaled = ImageSky.fit(src, w, h);
        BufferedImage out = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
        var g = out.createGraphics();
        g.drawImage(scaled, (W - scaled.getWidth()) / 2, (H - scaled.getHeight()) / 2, null);
        g.dispose();
        return out;
    }

    // ------------------------------------------------------------------ software render of the sky mesh (from tools/SkyShot)

    static BufferedImage render(SkyRenderer.Built built, SkyPreset p, double t, double yaw, double pitch) {
        int w = W * SS, h = H * SS;
        float[] r = new float[w * h], g = new float[w * h], b = new float[w * h];
        double fx = Math.cos(pitch) * Math.cos(yaw), fy = Math.sin(pitch), fz = Math.cos(pitch) * Math.sin(yaw);
        double rx = -Math.sin(yaw), ry = 0, rz = Math.cos(yaw);
        double ux = fy * rz - fz * ry, uy = fz * rx - fx * rz, uz = fx * ry - fy * rx;
        double ul = Math.sqrt(ux * ux + uy * uy + uz * uz); ux /= ul; uy /= ul; uz /= ul;
        if (uy < 0) { ux = -ux; uy = -uy; uz = -uz; }
        double focal = (h / 2.0) / Math.tan(Math.toRadians(75) / 2);
        var mesh = built.mesh();
        for (SkyRenderer.Layer layer : built.layers()) {
            float level = layer.pulse() == null ? 1f : layer.pulse().at(t);
            if (level <= .004f) continue;
            float turn = SkyRenderer.turnOf(layer, t);
            float dy = layer.rise() == null ? 0f : layer.rise().at(t);
            float opacity = layer.solid() ? Math.min(1f, level) : Math.min(1f, p.intensity() * level);
            double cs = Math.cos(turn), sn = Math.sin(turn);
            int n = layer.quads() * 4;
            double[][] sv = new double[n][];
            for (int i = 0; i < n; i++) {
                int idx = layer.baseVertex() + i;
                double x = mesh.pos[idx * 3], y = mesh.pos[idx * 3 + 1], z = mesh.pos[idx * 3 + 2];
                double x2 = x * cs + z * sn, z2 = -x * sn + z * cs, y2 = y + dy;
                double xc = x2 * rx + y2 * ry + z2 * rz, yc = x2 * ux + y2 * uy + z2 * uz, zc = x2 * fx + y2 * fy + z2 * fz;
                if (zc <= .5) continue;
                int c = mesh.col[idx];
                sv[i] = new double[] {w / 2.0 + xc / zc * focal, h / 2.0 - yc / zc * focal, c >> 16 & 255, c >> 8 & 255, c & 255, (c >>> 24) * (double) opacity};
            }
            for (int q = 0; q < layer.quads(); q++) {
                double[] a = sv[q * 4], bb = sv[q * 4 + 1], cc = sv[q * 4 + 2], d = sv[q * 4 + 3];
                if (a == null || bb == null || cc == null || d == null) continue;
                tri(r, g, b, w, h, a, bb, cc);
                tri(r, g, b, w, h, a, cc, d);
            }
        }
        BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
        float k = 1f / (SS * SS);
        for (int py = 0; py < H; py++) for (int px = 0; px < W; px++) {
            float rr = 0, gg = 0, bb = 0;
            for (int sy = 0; sy < SS; sy++) for (int sx = 0; sx < SS; sx++) {
                int i = (py * SS + sy) * w + px * SS + sx;
                rr += r[i]; gg += g[i]; bb += b[i];
            }
            img.setRGB(px, py, clamp(rr * k) << 16 | clamp(gg * k) << 8 | clamp(bb * k));
        }
        return img;
    }

    private static int clamp(float v) { return Math.max(0, Math.min(255, Math.round(v))); }

    private static void tri(float[] r, float[] g, float[] b, int w, int h, double[] p0, double[] p1, double[] p2) {
        double minX = Math.min(p0[0], Math.min(p1[0], p2[0])), maxX = Math.max(p0[0], Math.max(p1[0], p2[0]));
        double minY = Math.min(p0[1], Math.min(p1[1], p2[1])), maxY = Math.max(p0[1], Math.max(p1[1], p2[1]));
        if (maxX < 0 || maxY < 0 || minX >= w || minY >= h || maxX - minX > 3000 * SS) return;
        int x0 = Math.max(0, (int) Math.floor(minX)), x1 = Math.min(w - 1, (int) Math.ceil(maxX));
        int y0 = Math.max(0, (int) Math.floor(minY)), y1 = Math.min(h - 1, (int) Math.ceil(maxY));
        double den = (p1[1] - p2[1]) * (p0[0] - p2[0]) + (p2[0] - p1[0]) * (p0[1] - p2[1]);
        if (Math.abs(den) < 1e-9) return;
        for (int y = y0; y <= y1; y++) for (int x = x0; x <= x1; x++) {
            double px = x + .5, py = y + .5;
            double l0 = ((p1[1] - p2[1]) * (px - p2[0]) + (p2[0] - p1[0]) * (py - p2[1])) / den;
            double l1 = ((p2[1] - p0[1]) * (px - p2[0]) + (p0[0] - p2[0]) * (py - p2[1])) / den;
            double l2 = 1 - l0 - l1;
            if (l0 < -1e-6 || l1 < -1e-6 || l2 < -1e-6) continue;
            double a = (l0 * p0[5] + l1 * p1[5] + l2 * p2[5]) / 255.0;
            if (a <= 0) continue;
            double cr = l0 * p0[2] + l1 * p1[2] + l2 * p2[2], cg = l0 * p0[3] + l1 * p1[3] + l2 * p2[3], cb = l0 * p0[4] + l1 * p1[4] + l2 * p2[4];
            int i = y * w + x;
            r[i] = (float) (cr * a + r[i] * (1 - a));
            g[i] = (float) (cg * a + g[i] * (1 - a));
            b[i] = (float) (cb * a + b[i] * (1 - a));
        }
    }
}
