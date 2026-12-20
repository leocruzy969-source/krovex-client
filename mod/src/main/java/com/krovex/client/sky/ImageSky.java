package com.krovex.client.sky;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.OptionalDouble;
import java.util.OptionalInt;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;

/**
 * An imported picture as the sky (Sky page, "+ Import image"). These presets used to be saved and listed but never drawn:
 * {@link SkyRenderer#activeCustom()} only accepted presets with animation controls, so picking one kept vanilla's sky.
 * <p>
 * The picture is wrapped around the viewer on a textured sphere drawn between the gradient dome and the fog-coloured skirt
 * of {@link SkyRenderer}. A wide panorama (2:1, equirectangular) covers the whole sphere. Any other picture covers half the
 * horizon and is mirrored for the other half (so there is no seam), from just under the horizon to high up the sky; above
 * that it fades into a cap of the picture's own top colour. The dome, the cap and the fog take their colours from the
 * picture (top, middle and bottom rows), so the world fades into it.
 */
final class ImageSky implements AutoCloseable {
    private static final float R = 85f, TAU = (float) (2 * Math.PI);
    private static final float BOTTOM = -.05f, TOP = 1.45f, FADE = 1.28f;   // elevations: picture bottom, top, start of top fade
    private static final int MAX_W = 4096, MAX_H = 2048;

    /** What we know about a picture file (the pixels themselves are not kept: they are read again when the sky is built). */
    private record Info(boolean ok, SkyRenderer.Palette palette) {}
    private static final Map<String, Info> INFO = new ConcurrentHashMap<>();
    private static final SkyRenderer.Palette FALLBACK = new SkyRenderer.Palette(0xFF3A3550, 0xFF4A4468, 0xFF6A6488);

    private final NativeImageBackedTexture texture;
    private final GpuBuffer vertices;
    private final int quads;

    private ImageSky(NativeImageBackedTexture texture, GpuBuffer vertices, int quads) {
        this.texture = texture;
        this.vertices = vertices;
        this.quads = quads;
    }

    /** True when the file exists and could be read as a picture (read once, then remembered). */
    static boolean usable(String path) {
        return path != null && info(path).ok();
    }

    /** Zenith / middle / horizon colours of the picture (also the fog colour), or neutral ones if it cannot be read. */
    static SkyRenderer.Palette palette(String path) {
        return path == null ? FALLBACK : info(path).palette();
    }

    private static Info info(String path) {
        return INFO.computeIfAbsent(path, ImageSky::read);
    }

    private static Info read(String path) {
        try {
            BufferedImage img = load(path);
            if (img == null) return new Info(false, FALLBACK);
            int top = average(img, 0f, .08f), mid = average(img, .45f, .55f), bottom = average(img, .92f, 1f);
            return new Info(true, new SkyRenderer.Palette(top, mid, bottom));
        } catch (Throwable e) {
            org.slf4j.LoggerFactory.getLogger("krovex-client").warn("Sky picture {} could not be read: {}", path, e.toString());
            return new Info(false, FALLBACK);
        }
    }

    /** The picture, scaled down to at most MAX_W x MAX_H, or null if the file is missing or not a picture. */
    private static BufferedImage load(String path) throws java.io.IOException {
        Path file = Path.of(path);
        if (!Files.isRegularFile(file)) return null;
        BufferedImage src = javax.imageio.ImageIO.read(file.toFile());
        if (src == null || src.getWidth() < 2 || src.getHeight() < 2) return null;
        return fit(src, MAX_W, MAX_H);
    }

    /** The picture as opaque RGB, scaled down (smoothly) to fit w x h if it is bigger. */
    static BufferedImage fit(BufferedImage src, int maxW, int maxH) {
        double k = Math.min(1.0, Math.min(maxW / (double) src.getWidth(), maxH / (double) src.getHeight()));
        int w = Math.max(1, (int) Math.round(src.getWidth() * k)), h = Math.max(1, (int) Math.round(src.getHeight() * k));
        BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        if (k < 1.0) {
            g.drawImage(src.getScaledInstance(w, h, java.awt.Image.SCALE_AREA_AVERAGING), 0, 0, null);
        } else {
            g.drawImage(src, 0, 0, null);
        }
        g.dispose();
        return out;
    }

    /** Average colour of the rows between the two height fractions. */
    private static int average(BufferedImage img, float from, float to) {
        int y0 = Math.min(img.getHeight() - 1, (int) (from * img.getHeight())), y1 = Math.max(y0 + 1, (int) (to * img.getHeight()));
        long r = 0, g = 0, b = 0, n = 0;
        int stepX = Math.max(1, img.getWidth() / 256), stepY = Math.max(1, (y1 - y0) / 32);
        for (int y = y0; y < y1 && y < img.getHeight(); y += stepY) for (int x = 0; x < img.getWidth(); x += stepX) {
            int c = img.getRGB(x, y);
            r += c >> 16 & 255; g += c >> 8 & 255; b += c & 255; n++;
        }
        if (n == 0) return 0xFF000000;
        return 0xFF000000 | (int) (r / n) << 16 | (int) (g / n) << 8 | (int) (b / n);
    }

    /** Uploads the picture and its sphere (render thread). Null if the picture cannot be used. */
    static ImageSky create(String path) {
        if (!usable(path)) return null;
        try {
            BufferedImage img = load(path);
            if (img == null) throw new java.io.IOException("not a picture");
            var bytes = new ByteArrayOutputStream();
            javax.imageio.ImageIO.write(img, "png", bytes);
            NativeImage pixels = NativeImage.read(bytes.toByteArray());
            var texture = new NativeImageBackedTexture(() -> "Krovex sky picture", pixels);
            boolean panorama = img.getWidth() >= 1.9f * img.getHeight();
            // position (3 floats), uv (2 floats), colour (4 bytes)
            int segments = 128, rings = panorama ? 64 : 48;
            int quads = segments * rings;
            ByteBuffer data = ByteBuffer.allocateDirect(quads * 4 * 24).order(ByteOrder.nativeOrder());
            float el0 = panorama ? (float) -Math.PI / 2 : BOTTOM, el1 = panorama ? (float) Math.PI / 2 : TOP;
            for (int i = 0; i < rings; i++) {
                float e0 = el0 + (el1 - el0) * i / rings, e1 = el0 + (el1 - el0) * (i + 1) / rings;
                for (int j = 0; j < segments; j++) {
                    float a0 = j * TAU / segments, a1 = (j + 1) * TAU / segments;
                    put(data, a0, e0, panorama); put(data, a1, e0, panorama);
                    put(data, a1, e1, panorama); put(data, a0, e1, panorama);
                }
            }
            data.flip();
            GpuBuffer vertices = RenderSystem.getDevice().createBuffer(() -> "Krovex sky picture mesh", GpuBuffer.USAGE_VERTEX, data);
            return new ImageSky(texture, vertices, quads);
        } catch (Throwable e) {
            org.slf4j.LoggerFactory.getLogger("krovex-client").warn("Sky picture {} could not be shown: {}", path, e.toString());
            INFO.put(path, new Info(false, FALLBACK));
            return null;
        }
    }

    private static void put(ByteBuffer data, float az, float el, boolean panorama) {
        float c = (float) Math.cos(el);
        data.putFloat(R * c * (float) Math.cos(az)).putFloat(R * (float) Math.sin(el)).putFloat(R * c * (float) Math.sin(az));
        float u, v, alpha;
        if (panorama) {
            u = az / TAU;
            v = .5f - el / (float) Math.PI;
            alpha = 1f;
        } else {
            float half = az / (float) Math.PI;                          // 0..2 around: half the horizon, then mirrored back
            u = half <= 1f ? half : 2f - half;
            v = 1f - (el - BOTTOM) / (TOP - BOTTOM);
            float t = Math.clamp((el - FADE) / (TOP - FADE), 0f, 1f);
            alpha = 1f - t * t * (3 - 2 * t);                          // the top fades into the dome's cap of the same colour
        }
        data.putFloat(Math.clamp(u, 0f, 1f)).putFloat(Math.clamp(v, 0f, 1f));
        data.put((byte) 255).put((byte) 255).put((byte) 255).put((byte) Math.round(alpha * 255));
    }

    /** Draws the picture sphere with the given (already scaled) sky matrix. */
    void draw(Matrix4f matrix) {
        var indices = RenderSystem.getSequentialBuffer(VertexFormat.DrawMode.QUADS);
        GpuBuffer indexBuffer = indices.getIndexBuffer(quads * 6);
        var uniforms = RenderSystem.getDynamicUniforms().write(matrix, new Vector4f(1, 1, 1, 1), new Vector3f(), new Matrix4f());
        var target = MinecraftClient.getInstance().getFramebuffer();
        try (var pass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(
                () -> "Krovex sky picture", target.getColorAttachmentView(), OptionalInt.empty(),
                target.getDepthAttachmentView(), OptionalDouble.empty())) {
            pass.setPipeline(RenderPipelines.POSITION_TEX_COLOR_END_SKY);     // textured, translucent, no depth writes
            RenderSystem.bindDefaultUniforms(pass);
            pass.setUniform("DynamicTransforms", uniforms);
            pass.bindTexture("Sampler0", texture.getGlTextureView(), RenderSystem.getSamplerCache().get(FilterMode.LINEAR));
            pass.setVertexBuffer(0, vertices);
            pass.setIndexBuffer(indexBuffer, indices.getIndexType());
            pass.drawIndexed(0, 0, quads * 6, 1);
        }
    }

    @Override public void close() {
        vertices.close();
        texture.close();
    }
}
