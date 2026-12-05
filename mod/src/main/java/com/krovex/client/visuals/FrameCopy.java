package com.krovex.client.visuals;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.DepthTestFunction;
import com.mojang.blaze3d.systems.CommandEncoder;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.render.VertexFormats;
import net.minecraft.util.Identifier;

import java.util.OptionalInt;

/**
 * Copies one texture into another by DRAWING it (a full-screen triangle that samples the source), instead of
 * CommandEncoder.copyTextureToTexture. VulkanMod's copyTextureToTexture does nothing at all, so a copied frame stayed
 * empty there and the screen effects drew black. Drawing works on every backend (OpenGL, Polydium, VulkanMod).
 * The destination texture needs USAGE_RENDER_ATTACHMENT, the source USAGE_TEXTURE_BINDING.
 */
public final class FrameCopy {
    private static RenderPipeline pipeline, flipped;

    private FrameCopy() {}

    /** The full-screen triangle used by every Krovex screen pass (3 vertices, no vertex buffer). */
    public static final VertexFormat.DrawMode MODE = VertexFormat.DrawMode.TRIANGLES;

    private static RenderPipeline pipeline(boolean flip) {
        if (flip) {
            if (flipped == null) flipped = build("frame_copy_flip");
            return flipped;
        }
        if (pipeline == null) pipeline = build("frame_copy");
        return pipeline;
    }

    private static RenderPipeline build(String name) {
            return RenderPipeline.builder()
                    .withLocation(Identifier.of("krovex-client", "pipeline/" + name))
                    .withVertexShader(Identifier.of("krovex-client", "core/grade_quad"))
                    .withFragmentShader(Identifier.of("krovex-client", "post/" + name))
                    .withSampler("InSampler")
                    .withoutBlend()
                    .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
                    .withDepthWrite(false)
                    .withCull(false)
                    .withVertexFormat(VertexFormats.EMPTY, MODE)
                    .build();
    }

    public static void copy(CommandEncoder encoder, GpuTextureView from, GpuTextureView to) {
        copy(encoder, from, to, false);
    }

    /** flip = upside down. On VulkanMod every full-screen draw turns the picture over once, so a chain with an odd number of draws needs one flipped copy. */
    public static void copy(CommandEncoder encoder, GpuTextureView from, GpuTextureView to, boolean flip) {
        try (var pass = encoder.createRenderPass(() -> "Krovex frame copy", to, OptionalInt.empty())) {
            pass.setPipeline(pipeline(flip));
            pass.bindTexture("InSampler", from, RenderSystem.getSamplerCache().get(FilterMode.NEAREST));
            pass.draw(0, 3);
        }
    }
}
