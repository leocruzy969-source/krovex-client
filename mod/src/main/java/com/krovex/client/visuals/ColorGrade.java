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
                    .withVertexFormat(VertexFormats.EMPTY, FrameCopy.MODE)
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
                    before = device.createTexture("Krovex grade preview before", GpuTexture.USAGE_RENDER_ATTACHMENT | GpuTexture.USAGE_TEXTURE_BINDING, fmt, w, h, 1, 1);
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
                FrameCopy.copy(enc, target.getColorAttachmentView(), beforeView);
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
                copy = device.createTexture("Krovex grade copy", GpuTexture.USAGE_RENDER_ATTACHMENT | GpuTexture.USAGE_TEXTURE_BINDING,
                        target.getColorAttachment().getFormat(), w, h, 1, 1);
                copyView = device.createTextureView(copy);
                copyWidth = w;
                copyHeight = h;
                checkState = 0;     // new size: check the output again
            }
            if (target.getColorAttachment().getFormat().pixelSize() != 4) {
                // another mod switched the main picture to a format the black-screen check cannot read: grading off
                failed = true;
                release();
                org.slf4j.LoggerFactory.getLogger("krovex-client").warn("Color grading disabled: unsupported picture format {}", target.getColorAttachment().getFormat());
                return;
            }
            if (checkState == 2 && System.currentTimeMillis() >= nextCheckAt) checkState = 0;   // keep checking every few seconds
            configFor(store, device);
            var encoder = device.createCommandEncoder();
            boolean check = checkState == 0 && System.currentTimeMillis() >= nextCheckAt;
            GpuBuffer probeBefore = null, probeAfter = null;
            GpuTexture texBefore = null, texAfter = null;
            int pw = Math.min(PROBE, w), ph = Math.min(PROBE, h), px = (w - pw) / 2, py = (h - ph) / 2;
            if (check) {
                try {
                    // copyTextureToBuffer checks the buffer against the WHOLE texture size, so the centre is first copied
                    // into small textures of its own and those are read back whole
                    var fmt = target.getColorAttachment().getFormat();
                    long size = (long) pw * ph * fmt.pixelSize();
                    int usage = GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_COPY_SRC;
                    texBefore = device.createTexture("Krovex grade check before", usage, fmt, pw, ph, 1, 1);
                    texAfter = device.createTexture("Krovex grade check after", usage, fmt, pw, ph, 1, 1);
                    probeBefore = device.createBuffer(() -> "Krovex grade check before", GpuBuffer.USAGE_MAP_READ | GpuBuffer.USAGE_COPY_DST, size);
                    probeAfter = device.createBuffer(() -> "Krovex grade check after", GpuBuffer.USAGE_MAP_READ | GpuBuffer.USAGE_COPY_DST, size);
                    encoder.copyTextureToTexture(target.getColorAttachment(), texBefore, 0, 0, 0, px, py, pw, ph);
                    encoder.copyTextureToBuffer(texBefore, probeBefore, 0, () -> { }, 0);
                } catch (RuntimeException e) {
                    // the check itself must never switch grading off: skip it
                    if (probeBefore != null) probeBefore.close();
                    if (probeAfter != null) probeAfter.close();
                    if (texBefore != null) texBefore.close();
                    if (texAfter != null) texAfter.close();
                    texBefore = texAfter = null;
                    probeBefore = probeAfter = null;
                    check = false;
                    checkState = 2;
                    nextCheckAt = Long.MAX_VALUE;
                    org.slf4j.LoggerFactory.getLogger("krovex-client").warn("Color grading check skipped: {}", e.toString());
                }
            }
            FrameCopy.copy(encoder, target.getColorAttachmentView(), copyView);   // drawn, not copyTextureToTexture (a no-op on VulkanMod)
            try (var pass = encoder.createRenderPass(() -> "Krovex color grade", target.getColorAttachmentView(), OptionalInt.empty())) {
                pass.setPipeline(pipeline());
                pass.bindTexture("InSampler", copyView, RenderSystem.getSamplerCache().get(FilterMode.NEAREST));
                pass.setUniform("GradeConfig", config);
                pass.draw(0, 3);
            }
            if (check) {
                checkState = 1;
                final GpuBuffer a = probeBefore, b = probeAfter;
                final GpuTexture ta = texBefore, tb = texAfter;
                final int bpp = target.getColorAttachment().getFormat().pixelSize();
                try {
                    encoder.copyTextureToTexture(target.getColorAttachment(), tb, 0, 0, 0, px, py, pw, ph);
                    encoder.copyTextureToBuffer(tb, b, 0, () -> { verify(device, a, b, bpp); ta.close(); tb.close(); }, 0);
                } catch (RuntimeException e) {
                    a.close();
                    b.close();
                    ta.close();
                    tb.close();
                    checkState = 2;
                    nextCheckAt = Long.MAX_VALUE;
                    org.slf4j.LoggerFactory.getLogger("krovex-client").warn("Color grading check skipped: {}", e.toString());
                }
            }
        } catch (RuntimeException e) {
            failed = true;      // a graphics problem must never crash the game: switch the effect off for this session
            release();
            org.slf4j.LoggerFactory.getLogger("krovex-client").warn("Color grading disabled: {}", e.toString());
        }
    }

    // ---------------------------------------------------------------- self-check
    // Some graphics drivers give a BLACK picture from this pass without any error (a tester's screen went black until
    // grading was switched off). So the first graded frame (and the first after a resize) reads back the centre of
    // the screen before and after the grade; if the world was visible before and is black after, grading switches
    // itself off for this session. If the centre was dark anyway (a cave, night), the check is tried again later.
    private static final int PROBE = 64;   // 64 px x 4 bytes = 256-byte rows (read-backs want aligned rows)
    private static volatile int checkState;    // 0 = not checked, 1 = waiting for the read-back, 2 = output is fine
    private static volatile long nextCheckAt;
    private static int checkTries;

    private static void verify(com.mojang.blaze3d.systems.GpuDevice device, GpuBuffer before, GpuBuffer after, int bpp) {
        try {
            float in = average(device, before, bpp), out = average(device, after, bpp);
            if (in > .06f && (out < .012f || out < in * .12f)) {
                failed = true;
                release();
                org.slf4j.LoggerFactory.getLogger("krovex-client").warn(
                        "Color grading disabled: the graded picture came out black on this graphics card (before {} after {})", in, out);
            } else if (in > .06f || ++checkTries >= 40) {
                checkState = 2;
                nextCheckAt = System.currentTimeMillis() + 3000;   // checked again later (other mods can change the picture mid-game)
            } else {
                checkState = 0;
                nextCheckAt = System.currentTimeMillis() + 1500;
            }
        } catch (RuntimeException e) {
            checkState = 2;     // could not read back: leave grading as it is
            nextCheckAt = Long.MAX_VALUE;
        } finally {
            before.close();
            after.close();
        }
    }

    /** Mean of the first three channels of an RGBA8-style read-back, 0..1. */
    private static float average(com.mojang.blaze3d.systems.GpuDevice device, GpuBuffer buffer, int bpp) {
        try (var view = device.createCommandEncoder().mapBuffer(buffer, true, false)) {
            var data = view.data();
            long sum = 0;
            int n = 0;
            for (int i = 0; i + 2 < data.limit(); i += Math.max(4, bpp)) {
                sum += (data.get(i) & 255) + (data.get(i + 1) & 255) + (data.get(i + 2) & 255);
                n++;
            }
            return n == 0 ? 1f : sum / (n * 3f * 255f);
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