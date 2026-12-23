package com.krovex.client.mixin;

import com.krovex.client.features.ItemNames;
import net.minecraft.client.render.command.OrderedRenderCommandQueue;
import net.minecraft.client.render.entity.EntityRenderer;
import net.minecraft.client.render.entity.state.EntityRenderState;
import net.minecraft.client.render.state.CameraRenderState;
import net.minecraft.client.util.math.MatrixStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Dropped Item Names: draws the name where Minecraft draws name tags. Not in the item renderer itself: mods like
 * ItemPhysic Lite replace that one, but they still come through here. Anything without a Krovex label returns at once.
 */
@Mixin(EntityRenderer.class)
abstract class KrovexItemNameDrawMixin {
    // EntityRenderer.render(EntityRenderState, MatrixStack, OrderedRenderCommandQueue, CameraRenderState)
    //   = method_3936 (Lnet/minecraft/class_10017;Lnet/minecraft/class_4587;Lnet/minecraft/class_11659;Lnet/minecraft/class_12075;)V
    @Inject(method = "method_3936(Lnet/minecraft/class_10017;Lnet/minecraft/class_4587;Lnet/minecraft/class_11659;Lnet/minecraft/class_12075;)V", at = @At("TAIL"), remap = false, require = 0)
    private void krovexDrawItemName(EntityRenderState state, MatrixStack matrices, OrderedRenderCommandQueue queue, CameraRenderState camera, CallbackInfo ci) {
        ItemNames.draw(state, matrices, queue, camera);
    }
}
