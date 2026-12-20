package com.krovex.client.mixin;

import com.krovex.client.features.BlockOverlay;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.WorldRenderer;
import net.minecraft.client.render.state.OutlineRenderState;
import net.minecraft.client.render.state.WorldRenderState;
import net.minecraft.client.util.math.MatrixStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Block Overlay: the see-through fill of the targeted block, drawn right before vanilla's outline lines. */
@Mixin(WorldRenderer.class)
abstract class KrovexBlockOverlayMixin {
    // WorldRenderer.renderTargetBlockOutline(VertexConsumerProvider.Immediate, MatrixStack, boolean translucentPass, WorldRenderState)
    //   = method_62210 (Lnet/minecraft/class_4597$class_4598;Lnet/minecraft/class_4587;ZLnet/minecraft/class_11658;)V
    // Called twice per frame; vanilla draws in the pass that matches the block (solid / translucent), so does the fill.
    @Inject(method = "method_62210", at = @At("HEAD"), remap = false, require = 0)
    private void krovexBlockFill(VertexConsumerProvider.Immediate immediate, MatrixStack matrices, boolean translucentPass,
                                 WorldRenderState states, CallbackInfo ci) {
        if (!BlockOverlay.on() || states == null) return;
        if (BlockOverlay.ID.equals(com.krovex.client.features.Stage.id())) return;      // the preview draws its own (KrovexHitboxMixin)
        OutlineRenderState outline = states.outlineRenderState;
        if (outline == null || outline.isTranslucent() != translucentPass || states.cameraRenderState == null) return;
        BlockOverlay.draw(immediate, matrices, outline, states.cameraRenderState.pos);
    }
}
