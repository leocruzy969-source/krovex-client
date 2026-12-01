package com.krovex.client.visuals;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.Std140Builder;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.DepthTestFunction;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.UniformType;
import net.minecraft.client.render.VertexFormats;
import net.minecraft.util.Identifier;
import org.lwjgl.system.MemoryStack;

import java.util.OptionalInt;

/**
 * Colour grading as a real post-process: once per frame, after the world is drawn and before any HUD is, the
 * framebuffer is copied to a texture and drawn back through a small shader (saturation, contrast, warmth, shadows).
 * With neutral settings (or the switch off) nothing at all is done.
 */
public final class ColorGrade {
    private static RenderPipeline pipeline;
    private static GpuTexture copy;
    private static GpuTextureView copyView;
    private static int copyWidth, copyHeight;
    private static GpuBuffer config;
    private static int configHash;
    private static boolean failed;

    private ColorGrade() {}

    private static RenderPipeline pipeline() {
        if (pipeline == null) {
            pipeline = RenderPipeline.builder()
                    .withLocation(Identifier.of("krovex-client", "pipeline/color_grade"))
                    .withVertexShader(Identifier.of("krovex-client", "core/grade_quad"))
                    .withFragmentShader(Identifier.of("krovex-client", "post/color_grade"))
                    .withSampler("InSampler")
                    .withUniform("GradeConfig", UniformType.UNIFORM_BUFFER)
                    .withoutBlend()
                    .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
                    .withCull(false)
                    .withVertexFormat(VertexFormats.EMPTY, VertexFormat.DrawMode.QUADS)
                    .build();
        }
        return pipeline;
    }

    // ---------------------------------------------------------------- live preview for the Color Grading tab
    /** Set every frame the Color Grading tab is drawn over a world; the next frame then keeps a before / after copy. */
    public static volatile long previewRequested;
    public static final Identifier PREVIEW_BEFORE = Identifier.of("krovex-client", "grade_preview_before");
    public static final Identifier PREVIEW_AFTER = Identifier.of("krovex-client", "grade_preview_after");
    private static GpuTexture before, after;
    private static GpuTextureView beforeView, afterView;
    private static int previewW, previewH;
    private static boolean previewReady;
    private static Holder beforeHolder, afterHolder;

    /** Lets the GUI draw a GPU texture this class owns (closing it does nothing: ColorGrade frees it). */
    private static final class Holder extends net.minecraft.client.texture.AbstractTexture {
        void set(GpuTexture t, GpuTextureView v) { glTexture = t; glTextureView = v; }
        @Override public void close() { }
    }

    /** True when this frame's before / after copies exist (in a world, with the tab open). */
    public static boolean previewReady() { return previewReady && !failed; }
    public static int previewWidth() { return previewW; }
    public static int previewHeight() { return previewH; }

    private static boolean previewWanted(MinecraftClient client) {
        return client.world != null && System.nanoTime() - previewRequested < 400_000_000L;
    }

    public static void apply(MinecraftClient client) {
        var store = ColorGradeStore.get();
        boolean grading = !failed && store.enabled() && !store.neutral();
        boolean preview = !failed && previewWanted(client);
        if (!preview) previewReady = false;
        if (!grading && !preview) return;
        try {
            var target = client.getFramebuffer();
            int w = target.textureWidth, h = target.textureHeight;
            var device = RenderSystem.getDevice();
            if (preview) {
                // before = the world as it is; after = the same picture through the grade with the current settings
                // (also when the switch is off, so the tab shows what the grade would do)
                if (before == null || previewW != w || previewH != h) {
                    releasePreview();
                    var fmt = target.getColorAttachment().getFormat();
                    before = device.createTexture("Krovex grade preview before", GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING, fmt, w, h, 1, 1);
                    after = device.createTexture("Krovex grade preview after", GpuTexture.USAGE_RENDER_ATTACHMENT | GpuTexture.USAGE_TEXTURE_BINDING, fmt, w, h, 1, 1);
                    beforeView = device.createTextureView(before);
                    afterView = device.createTextureView(after);
                    previewW = w;
                    previewH = h;
                    var tm = client.getTextureManager();
                    if (beforeHolder == null) { beforeHolder = new Holder(); afterHolder = new Holder(); tm.registerTexture(PREVIEW_BEFORE, beforeHolder); tm.registerTexture(PREVIEW_AFTER, afterHolder); }
                    beforeHolder.set(before, beforeView);
                    afterHolder.set(after, afterView);
                }
                configFor(store, device);
                var enc = device.createCommandEncoder();
                enc.copyTextureToTexture(target.getColorAttachment(), before, 0, 0, 0, 0, 0, w, h);
                try (var pass = enc.createRenderPass(() -> "Krovex grade preview", afterView, OptionalInt.empty())) {
                    pass.setPipeline(pipeline());
                    pass.bindTexture("InSampler", beforeView, RenderSystem.getSamplerCache().get(FilterMode.NEAREST));
                    pass.setUniform("GradeConfig", config);
                    pass.draw(0, 3);
                }
                previewReady = true;
            }
            if (!grading) return;
            if (copy == null || copyWidth != w || copyHeight != h) {
                release();
                copy = device.createTexture("Krovex grade copy", GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING,
                        target.getColorAttachment().getFormat(), w, h, 1, 1);
                copyView = device.createTextureView(copy);
                copyWidth = w;
                copyHeight = h;
            }
            configFor(store, device);
            var encoder = device.createCommandEncoder();
            encoder.copyTextureToTexture(target.getColorAttachment(), copy, 0, 0, 0, 0, 0, w, h);
            try (var pass = encoder.createRenderPass(() -> "Krovex color grade", target.getColorAttachmentView(), OptionalInt.empty())) {
                pass.setPipeline(pipeline());
                pass.bindTexture("InSampler", copyView, RenderSystem.getSamplerCache().get(FilterMode.NEAREST));
                pass.setUniform("GradeConfig", config);
                pass.draw(0, 3);
            }
        } catch (RuntimeException e) {
            failed = true;      // a graphics problem must never crash the game: switch the effect off for this session
            release();
            org.slf4j.LoggerFactory.getLogger("krovex-client").warn("Color grading disabled: {}", e.toString());
        }
    }

    /** The shader settings buffer for the current store values (rebuilt only when they change). */
    private static void configFor(ColorGradeStore store, com.mojang.blaze3d.systems.GpuDevice device) {
        int hash = java.util.Objects.hash(store.saturation(), store.contrast(), store.warmth(), store.shadows(), store.brightness(), store.tintHue(), store.tint());
        if (config != null && hash == configHash) return;
        if (config != null) config.close();
        try (MemoryStack stack = MemoryStack.stackPush()) {
            // tint colour = a fully saturated hue (the design's hsla(hue, 90%, 55%)), strength 0..1
            int rgb = java.awt.Color.HSBtoRGB(store.tintHue() / 360f, .9f, 1f);
            var data = Std140Builder.onStack(stack, 48).putVec4(store.saturation(), store.contrast(), store.warmth(), store.shadows())
                    .putVec4(store.brightness(), store.tint(), 0f, 0f)
                    .putVec4((rgb >> 16 & 255) / 255f, (rgb >> 8 & 255) / 255f, (rgb & 255) / 255f, 1f)
                    .get();
            config = device.createBuffer(() -> "Krovex grade config", GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_COPY_DST, data);
        }
        configHash = hash;
    }

    private static void releasePreview() {
        previewReady = false;
        if (beforeView != null) beforeView.close();
        if (before != null) before.close();
        if (afterView != null) afterView.close();
        if (after != null) after.close();
        beforeView = afterView = null;
        before = after = null;
        if (beforeHolder != null) { beforeHolder.set(null, null); afterHolder.set(null, null); }
    }

    private static void release() {
        releasePreview();
        if (copyView != null) copyView.close();
        if (copy != null) copy.close();
        copyView = null;
        copy = null;
        if (config != null) { config.close(); config = null; }
    }

    /** True if grading hit a graphics error and switched itself off (shown in the Color Grading tab). */
    public static boolean failed() { return failed; }
}