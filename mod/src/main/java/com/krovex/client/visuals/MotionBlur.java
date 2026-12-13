package com.krovex.client.visuals;

import com.krovex.client.features.Features;
import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.Std140Builder;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.DepthTestFunction;
import com.mojang.blaze3d.systems.GpuDevice;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.GpuTextureView;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.UniformType;
import net.minecraft.client.render.VertexFormats;
import net.minecraft.util.Identifier;
import org.lwjgl.system.MemoryStack;

import java.util.OptionalInt;

/**
 * Motion Blur module: every frame the world picture is mixed with the previous (already blurred) picture, so fast
 * turns leave a short trail. Runs with the other world effects (after the world and hand, before the HUD), so the HUD
 * and menus stay sharp.
 * Three draws, the same kind Color Grading uses (and proven there on OpenGL, Polydium and VulkanMod):
 *   screen -> frame copy,   mix(frame copy, history) -> screen,   screen -> history.
 * Each texture is written by one draw from the screen and read by one draw to the screen, so VulkanMod's "every
 * full-screen draw turns the picture over" cancels out without special cases.
 * The mix amount follows real time (k = exp(-dt / tau)), so the trail is the same length at 60 and at 240 fps.
 * Any graphics error switches the module off for this session.
 */
public final class MotionBlur {
    private MotionBlur() {}

    public static final String ID = "motion-blur";
    private static final int LEVELS = 64;
    private static RenderPipeline pipeline;
    private static GpuTexture frame, history;
    private static GpuTextureView frameView, historyView;
    private static int width, height;
    private static final GpuBuffer[] AMOUNTS = new GpuBuffer[LEVELS + 1];
    private static long lastNanos;
    private static boolean historyValid, failed;

    private static RenderPipeline pipeline() {
        if (pipeline == null) {
            pipeline = RenderPipeline.builder()
                    .withLocation(Identifier.of("krovex-client", "pipeline/motion_blur"))
                    .withVertexShader(Identifier.of("krovex-client", "core/grade_quad"))
                    .withFragmentShader(Identifier.of("krovex-client", "post/motion_blur"))
                    .withSampler("InSampler")
                    .withSampler("HistSampler")
                    .withUniform("KrovexMotion", UniformType.UNIFORM_BUFFER)
                    .withoutBlend()
                    .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
                    .withDepthWrite(false)
                    .withCull(false)
                    .withVertexFormat(VertexFormats.EMPTY, FrameCopy.MODE)
                    .build();
        }
        return pipeline;
    }

    public static void apply(MinecraftClient client) {
        if (failed) return;
        if (!Features.on(ID)) {
            if (frame != null) release();
            return;
        }
        try {
            var target = client.getFramebuffer();
            if (target == null || target.getColorAttachment() == null) return;
            int w = target.textureWidth, h = target.textureHeight;
            if (w <= 0 || h <= 0) return;
            GpuDevice device = RenderSystem.getDevice();
            if (frame == null || width != w || height != h) {
                release();
                var format = target.getColorAttachment().getFormat();
                int usage = GpuTexture.USAGE_RENDER_ATTACHMENT | GpuTexture.USAGE_TEXTURE_BINDING;
                frame = device.createTexture("Krovex motion blur frame", usage, format, w, h, 1, 1);
                history = device.createTexture("Krovex motion blur history", usage, format, w, h, 1, 1);
                frameView = device.createTextureView(frame);
                historyView = device.createTextureView(history);
                width = w;
                height = h;
            }
            long now = System.nanoTime();
            double dt = (now - lastNanos) / 1e9;
            lastNanos = now;
            if (dt <= 0 || dt > .25) historyValid = false;      // first frame, or the effect was paused: no stale ghost picture

            var encoder = device.createCommandEncoder();
            GpuTextureView screen = target.getColorAttachmentView();
            if (historyValid) {
                double strength = Math.clamp(Features.value(ID, "strength", .5), .05, 1);
                double tau = .008 + .06 * strength;                              // seconds the trail takes to fade to about a third
                int level = (int) Math.round(Math.min(.88, Math.exp(-dt / tau)) * LEVELS);
                if (level > 0) {
                    GpuBuffer amount = amount(device, level);                    // made before the pass opens
                    FrameCopy.copy(encoder, screen, frameView);
                    try (var pass = encoder.createRenderPass(() -> "Krovex motion blur", screen, OptionalInt.empty())) {
                        var sampler = RenderSystem.getSamplerCache().get(FilterMode.NEAREST);
                        pass.setPipeline(pipeline());
                        pass.bindTexture("InSampler", frameView, sampler);
                        pass.bindTexture("HistSampler", historyView, sampler);
                        pass.setUniform("KrovexMotion", amount);
                        pass.draw(0, 3);
                    }
                }
            }
            FrameCopy.copy(encoder, screen, historyView);
            historyValid = true;
        } catch (RuntimeException e) {
            failed = true;
            release();
            org.slf4j.LoggerFactory.getLogger("krovex-client").warn("Motion blur disabled: {}", e.toString());
        }
    }

    /** One tiny settings buffer per mix level (made once each), so nothing is created per frame. */
    private static GpuBuffer amount(GpuDevice device, int level) {
        GpuBuffer buffer = AMOUNTS[level];
        if (buffer == null) {
            try (MemoryStack stack = MemoryStack.stackPush()) {
                var data = Std140Builder.onStack(stack, 16).putVec4(level / (float) LEVELS, 0f, 0f, 0f).get();
                buffer = device.createBuffer(() -> "Krovex motion blur amount", GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_COPY_DST, data);
            }
            AMOUNTS[level] = buffer;
        }
        return buffer;
    }

    private static void release() {
        if (frameView != null) frameView.close();
        if (frame != null) frame.close();
        if (historyView != null) historyView.close();
        if (history != null) history.close();
        frameView = historyView = null;
        frame = history = null;
        historyValid = false;
    }

    /** True if the effect hit a graphics error and switched itself off. */
    public static boolean failed() { return failed; }
}
