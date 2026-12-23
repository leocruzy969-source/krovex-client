package com.krovex.client.mixin;

import com.krovex.client.features.BlockOutline;
import com.krovex.client.features.Features;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.RenderTickCounter;
import net.minecraft.client.render.WorldRenderer;
import net.minecraft.client.util.memory.ObjectAllocator;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Block Outline: vanilla's block-select lines are drawn by WorldRenderer.drawBlockOutline(..., int color, float lineWidth).
 * While the module is on, the line colour becomes the theme accent and the width the configured thickness.
 * An outline mod can switch those lines off, so BlockOutline also draws the same lines itself, in the same place.
 */
@Mixin(WorldRenderer.class)
abstract class KrovexBlockOutlineMixin {
    // method_22710 = WorldRenderer.render: says whether Minecraft wants an outline in this frame
    @Inject(method = "method_22710", at = @At("HEAD"), remap = false, require = 0)
    private void krovexOutlineFrame(ObjectAllocator allocator, RenderTickCounter tickCounter, boolean renderBlockOutline, Camera camera,
                                    Matrix4f positionMatrix, Matrix4f basicProjectionMatrix, Matrix4f projectionMatrix,
                                    GpuBufferSlice fogBuffer, Vector4f fogColor, boolean renderSky, CallbackInfo ci) {
        BlockOutline.begin(renderBlockOutline);
    }

    // method_22712 = WorldRenderer.drawBlockOutline(MatrixStack, VertexConsumer, double, double, double, OutlineRenderState, int color, float width)
    @ModifyVariable(method = "method_22712", at = @At("HEAD"), argsOnly = true, ordinal = 0, remap = false, require = 0)
    private int krovexOutlineColour(int colour) {
        // the black backing line of high-contrast mode keeps its colour
        if (!Features.blockOutline() || colour == 0xFF000000) return colour;
        return Features.blockOutlineColour();
    }

    @ModifyVariable(method = "method_22712", at = @At("HEAD"), argsOnly = true, ordinal = 0, remap = false, require = 0)
    private float krovexOutlineWidth(float width) {
        if (!Features.blockOutline() || width == 7.0f) return width;       // 7.0 = the high-contrast backing line
        float scale = Math.max(1f, MinecraftClient.getInstance().getWindow().getFramebufferWidth() / 1920f);
        return Features.blockOutlineWidth() * scale + 0.001f;
    }
}
