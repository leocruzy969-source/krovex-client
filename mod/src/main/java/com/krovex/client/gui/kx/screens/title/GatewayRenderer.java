package com.krovex.client.gui.kx.screens.title;

import com.krovex.client.KrovexClientMod;
import com.krovex.client.features.Capes;
import com.krovex.client.gui.kx.Kx;
import com.krovex.client.gui.kx.KxAccount;
import com.krovex.client.sky.SkyPreset;
import com.krovex.client.sky.SkyPreviews;
import com.krovex.client.sky.SkyWindow;
import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.Std140Builder;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.DepthTestFunction;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.textures.TextureFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.util.OptionalInt;
import java.util.concurrent.CompletableFuture;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.UniformType;
import net.minecraft.client.render.VertexFormats;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.entity.player.PlayerSkinType;
import net.minecraft.util.Identifier;
import org.lwjgl.system.MemoryStack;

/**
 * The picture behind the Gateway title screen: a wet stone hall with a round opening that shows the chosen Krovex sky. The
 * hall was drawn once, beforehand, as separate light layers ({@code gateway/*.jpg, mask.png}); every frame the sky is painted into a texture
 * ({@link SkyWindow}) and {@code shaders/post/gateway.fsh} puts sky, stone, water and player together. Two full-screen
 * passes, so it costs little more than the sky itself. Any error turns it off for the session ({@link #broken()}).
 */
final class GatewayRenderer {
    private GatewayRenderer() {}

    private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger("krovex-client");
    private static final boolean VULKAN = FabricLoader.getInstance().isModLoaded("vulkanmod");
    private static final Identifier ID = Identifier.of("krovex-client", "gateway_title");
    private static final String[] LAYERS = {"lamps.jpg", "stone.jpg", "mask.png"};
    private static final int BYTES = 96;

    private static final class Holder extends net.minecraft.client.texture.AbstractTexture {
        void set(GpuTexture t, GpuTextureView v) { glTexture = t; glTextureView = v; }
        @Override public void close() { }
    }

    private static final SkyPreset CLEAR = SkyPreset.clearDay();
    private static boolean failed, hooked;
    private static CompletableFuture<NativeImage[]> loading;
    private static NativeImageBackedTexture[] layers;
    private static RenderPipeline pipeline;
    private static GpuBuffer config;
    private static GpuTexture skyTexture, outTexture;
    private static GpuTextureView skyView, outView;
    private static Holder holder;
    private static int width, height;

    static boolean broken() { return failed; }

    /** True when {@link #draw} has its pictures, or cannot draw here at all. */
    static boolean ready() { return failed || layers != null; }

    /** Starts reading the hall pictures (off the render thread); safe to call again. */
    static void prepare() {
        if (layers != null || loading != null || failed) return;
        if (!hooked) {                                      // 50 MB on the graphics card: not needed while playing
            hooked = true;
            net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> client.execute(GatewayRenderer::release));
        }
        loading = CompletableFuture.supplyAsync(() -> {
            NativeImage[] out = new NativeImage[LAYERS.length];
            for (int i = 0; i < LAYERS.length; i++) {
                try (InputStream in = GatewayRenderer.class.getResourceAsStream("/assets/krovex-client/gateway/" + LAYERS[i])) {
                    BufferedImage b = javax.imageio.ImageIO.read(in);
                    int w = b.getWidth(), h = b.getHeight();
                    int[] px = b.getRGB(0, 0, w, h, null, 0, w);
                    NativeImage img = new NativeImage(w, h, false);
                    for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) img.setColorArgb(x, y, px[y * w + x]);
                    out[i] = img;
                } catch (java.io.IOException e) {
                    throw new java.util.concurrent.CompletionException(e);
                }
            }
            return out;
        });
    }

    /**
     * Draws the hall over the whole frame ({@code fw} x {@code fh} GUI pixels, cut to fill it). Returns false while the
     * pictures are still loading or when it cannot be drawn here.
     */
    static boolean draw(SkyPreset sky, float fw, float fh) {
        if (failed) return false;
        try {
            prepare();
            if (layers == null) {
                if (!loading.isDone()) return false;
                NativeImage[] images = loading.join();
                layers = new NativeImageBackedTexture[images.length];
                for (int i = 0; i < images.length; i++) layers[i] = new NativeImageBackedTexture(() -> "Krovex gateway layer", images[i]);
            }
            targets();
            compose(sky);
            float s = Math.max(fw / 16f, fh / 9f), w = 16 * s, h = 9 * s;
            var m = Kx.c.getMatrices();
            m.pushMatrix();
            m.translate((fw - w) / 2, (fh - h) / 2);
            m.scale(w / 1000f, h / 1000f);
            Kx.c.drawTexturedQuad(ID, 0, 0, 1000, 1000, 0f, 1f, VULKAN ? 0f : 1f, VULKAN ? 1f : 0f);      // stored bottom-up, except on VulkanMod
            m.popMatrix();
            return true;
        } catch (RuntimeException | LinkageError e) {
            failed = true;
            LOG.warn("The Gateway title screen cannot be drawn here", e);
            return false;
        }
    }

    /** Frees the big pictures (a world was joined); they are read again for the next title screen. */
    static void release() {
        if (layers == null && outTexture == null) return;
        if (layers != null) for (var l : layers) l.close();
        layers = null;
        loading = null;
        closeTargets();
        if (picture != null) { picture.close(); picture = null; pictureFor = null; }
        if (figure != null) { figure.close(); figure = null; figureFor = null; }
    }

    // ------------------------------------------------------------------ the sky

    private static NativeImageBackedTexture picture;      // of a sky no shader paints
    private static String pictureFor, shownSky;
    private static double flow;
    private static long previous;
    private static float fade = 1;
    private static final float[] light = new float[7];      // sky r g b, sun r g b, 1 = set
    private static float[] lightGoal;
    private static String lightFor;

    private static void compose(SkyPreset sky) {
        long now = System.nanoTime();
        float dt = previous == 0 ? 0 : Math.min(.1f, (now - previous) / 1e9f);
        previous = now;
        // another sky: the opening goes dark for a moment and the new one fades up
        if (!sky.id().equals(shownSky)) { fade = shownSky == null || Kx.reduced() ? 1 : 0; shownSky = sky.id(); flow = 20; }
        if (sky.animationEnabled()) flow += dt * (sky.lowMotion() ? Math.min(.25f, sky.animationSpeed()) : sky.animationSpeed());
        boolean live = SkyWindow.live(sky) && SkyWindow.draw(sky, skyView, flow);
        GpuTextureView from = skyView;
        if (!live) {
            int[] px = SkyPreviews.pixels(sky);
            if (px != null && !SkyPreviews.id(sky).equals(pictureFor)) {
                if (picture != null) picture.close();
                picture = upload(px, SkyPreviews.W, SkyPreviews.H, true);
                pictureFor = SkyPreviews.id(sky);
            }
            from = picture != null && SkyPreviews.id(sky).equals(pictureFor) ? picture.getGlTextureView() : null;
        }
        if (from != null) fade = Math.min(1, fade + dt / .45f);
        light(sky, dt);
        figure();

        var device = RenderSystem.getDevice();
        var encoder = device.createCommandEncoder();
        if (pipeline == null) pipeline = RenderPipeline.builder()
                .withLocation(Identifier.of("krovex-client", "pipeline/gateway"))
                .withVertexShader(Identifier.of("krovex-client", "core/grade_quad"))
                .withFragmentShader(Identifier.of("krovex-client", "post/gateway"))
                .withSampler("SkySampler").withSampler("LampSampler").withSampler("StoneSampler").withSampler("MaskSampler").withSampler("PlayerSampler")
                .withUniform("KrovexGateway", UniformType.UNIFORM_BUFFER)
                .withoutBlend()
                .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
                .withDepthWrite(false)
                .withCull(false)
                .withVertexFormat(VertexFormats.EMPTY, VertexFormat.DrawMode.TRIANGLES)
                .build();
        if (!device.precompilePipeline(pipeline).isValid()) throw new IllegalStateException("the gateway shader is not valid here");
        if (config == null) config = device.createBuffer(() -> "Krovex gateway config", GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_COPY_DST, BYTES);
        float[] r = GatewayPlayer.RECT, l = light;
        float shown = from == null ? 0 : fade * fade * (3 - 2 * fade);
        try (MemoryStack stack = MemoryStack.stackPush()) {
            var b = Std140Builder.onStack(stack, BYTES)
                    .putVec4(Kx.reduced() ? 0f : (float) (now / 1_000_000 % 3_600_000) / 1000f, 1f, shown, 0f)
                    .putVec4(l[0], l[1], l[2], 0f)
                    .putVec4(l[3], l[4], l[5], 0f);
            if (live) { if (VULKAN) b.putVec4(1f, -1f, 0f, 1f); else b.putVec4(1f, 1f, 0f, 0f); }
            else b.putVec4(1f, -.9f, 0f, .95f);                       // a 480 x 300 picture, stored top-down
            if (figure == null) b.putVec4(2f, 2f, 1f, 1f); else b.putVec4(r[0], r[1], r[2], r[3]);
            b.putVec4(l[0] * .75f + l[3] * .05f + .10f, l[1] * .75f + l[4] * .05f + .062f, l[2] * .75f + l[5] * .05f + .03f, 0f);
            encoder.writeToBuffer(config.slice(), b.get());
        }
        var linear = RenderSystem.getSamplerCache().get(FilterMode.LINEAR);
        GpuTextureView lamps = layers[0].getGlTextureView();
        try (var pass = encoder.createRenderPass(() -> "Krovex gateway", outView, OptionalInt.empty())) {
            pass.setPipeline(pipeline);
            pass.setUniform("KrovexGateway", config.slice());
            pass.bindTexture("SkySampler", from == null ? lamps : from, linear);
            pass.bindTexture("LampSampler", lamps, linear);
            pass.bindTexture("StoneSampler", layers[1].getGlTextureView(), linear);
            pass.bindTexture("MaskSampler", layers[2].getGlTextureView(), linear);
            pass.bindTexture("PlayerSampler", figure == null ? lamps : figure.getGlTextureView(), linear);
            pass.draw(0, 3);
        }
    }

    /** The colour the sky throws on the stone, from its preview picture: the average above the horizon, and its brightest part. */
    private static void light(SkyPreset sky, float dt) {
        String id = SkyPreviews.id(sky);
        if (!id.equals(lightFor)) {
            int[] px = SkyPreviews.pixels(sky);
            if (px != null) { lightGoal = lightOf(px); lightFor = id; }
        }
        float[] goal = lightGoal != null ? lightGoal : new float[] {.10f, .11f, .15f, .3f, .3f, .4f};
        float k = light[6] == 0 || Kx.reduced() ? 1 : 1 - (float) Math.exp(-dt * 5);
        for (int i = 0; i < 6; i++) light[i] += (goal[i] - light[i]) * k;
        if (lightGoal != null) light[6] = 1;
    }

    static float[] lightOf(int[] px) {
        int n = SkyPreviews.W * SkyPreviews.H * 3 / 5;
        double[] sum = new double[3], top = new double[3];
        int[] count = new int[256];
        double lum = 0;
        for (int i = 0; i < n; i++) {
            count[luma(px[i])]++;
            for (int c = 0; c < 3; c++) sum[c] += Math.pow((px[i] >> 16 - 8 * c & 255) / 255.0, 2.2) / n;
        }
        int bright = 255, seen = 0;
        while (bright > 0 && (seen += count[bright]) < n * .07) bright--;
        for (int i = 0; i < n; i++) if (luma(px[i]) >= bright) for (int c = 0; c < 3; c++) top[c] += Math.pow((px[i] >> 16 - 8 * c & 255) / 255.0, 2.2);
        lum = Math.max(.002, sum[0] * .21 + sum[1] * .72 + sum[2] * .07);
        double k = .62 * Math.pow(lum, .6) / lum, most = Math.max(1e-6, Math.max(top[0], Math.max(top[1], top[2]))), s = 1.4 + lum;
        return new float[] {(float) (sum[0] * k + .060), (float) (sum[1] * k + .068), (float) (sum[2] * k + .080),
                (float) (top[0] / most * s), (float) (top[1] / most * s), (float) (top[2] / most * s)};
    }

    private static int luma(int c) { return ((c >> 16 & 255) * 54 + (c >> 8 & 255) * 183 + (c & 255) * 19) >> 8; }

    // ------------------------------------------------------------------ the player

    private static NativeImageBackedTexture figure;
    private static String figureFor;
    private static CompletableFuture<int[]> drawing;
    private static String drawingFor;

    private static void figure() {
        if (drawing != null) {
            if (!drawing.isDone()) return;
            int[] px = drawing.isCompletedExceptionally() ? null : drawing.join();
            drawing = null;
            figureFor = drawingFor;
            if (px != null) {
                if (figure != null) figure.close();
                figure = upload(px, GatewayPlayer.W, GatewayPlayer.H * 2, false);
            }
        }
        var skin = Capes.apply(KxAccount.skin());
        Identifier body = skin.body().texturePath(), cape = skin.cape() == null ? null : skin.cape().texturePath();
        String want = body + "|" + cape + "|" + skin.model();
        if (want.equals(figureFor)) return;
        var s = GatewayPlayer.read(body);
        if (s == null || s.w() < 64 || s.h() != s.w()) { figureFor = want; return; }       // not readable: keep what is shown
        var c = GatewayPlayer.read(cape);
        boolean slim = skin.model() == PlayerSkinType.SLIM, capeOk = c != null && c.w() >= 64 && c.h() * 2 >= c.w();
        drawingFor = want;
        drawing = CompletableFuture.supplyAsync(() -> GatewayPlayer.picture(s.argb(), s.w() / 64, slim, capeOk ? c.argb() : null, capeOk ? c.w() / 64 : 1));
    }

    // ------------------------------------------------------------------ textures

    private static NativeImageBackedTexture upload(int[] px, int w, int h, boolean opaque) {
        NativeImage img = new NativeImage(w, h, false);
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) img.setColorArgb(x, y, opaque ? px[y * w + x] | 0xFF000000 : px[y * w + x]);
        return new NativeImageBackedTexture(() -> "Krovex gateway picture", img);
    }

    /** Both targets are 16:9, big enough to fill the window without stretching, at most 2560 x 1440. */
    private static void targets() {
        var window = MinecraftClient.getInstance().getWindow();
        int h = (int) Math.ceil(Math.max(window.getFramebufferHeight(), window.getFramebufferWidth() * 9 / 16.0));
        h = Math.clamp(h, 360, 1440);
        int w = (int) Math.round(h * 16 / 9.0);
        if (outTexture != null && w == width && h == height) return;
        closeTargets();
        width = w;
        height = h;
        var device = RenderSystem.getDevice();
        int usage = GpuTexture.USAGE_RENDER_ATTACHMENT | GpuTexture.USAGE_TEXTURE_BINDING;
        skyTexture = device.createTexture("Krovex gateway sky", usage, TextureFormat.RGBA8, w, h, 1, 1);
        skyView = device.createTextureView(skyTexture);
        outTexture = device.createTexture("Krovex gateway", usage, TextureFormat.RGBA8, w, h, 1, 1);
        outView = device.createTextureView(outTexture);
        if (holder == null) {
            holder = new Holder();
            MinecraftClient.getInstance().getTextureManager().registerTexture(ID, holder);
        }
        holder.set(outTexture, outView);
    }

    private static void closeTargets() {
        if (skyView != null) skyView.close();
        if (skyTexture != null) skyTexture.close();
        if (outView != null) outView.close();
        if (outTexture != null) outTexture.close();
        skyView = outView = null;
        skyTexture = outTexture = null;
    }

    /** The sky to show: the active one; with skies off (Vanilla) a clear day, the painted sky closest to Minecraft's own. */
    static SkyPreset sky() {
        var store = KrovexClientMod.skyPresetStore();
        SkyPreset p = store != null && store.enabled() ? store.active() : null;
        return p == null || p.isVanilla() ? CLEAR : p;
    }
}
