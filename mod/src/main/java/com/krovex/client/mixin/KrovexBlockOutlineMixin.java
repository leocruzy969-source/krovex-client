package com.krovex.client.mixin;

import com.krovex.client.features.Features;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.WorldRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * Block Outline: vanilla's block-select lines are drawn by WorldRenderer.drawBlockOutline(..., int color, float lineWidth).
 * While the module is on, the line colour becomes the theme accent and the width the configured thickness.
 */
@Mixin(WorldRenderer.class)
abstract class KrovexBlockOutlineMixin {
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
