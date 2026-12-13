package com.krovex.client.mixin;

import com.krovex.client.features.ItemPhysics;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.render.command.OrderedRenderCommandQueue;
import net.minecraft.client.render.entity.ItemEntityRenderer;
import net.minecraft.client.render.entity.state.ItemEntityRenderState;
import net.minecraft.client.render.entity.state.ItemStackEntityRenderState;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.ItemEntity;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.random.Random;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Item Physics: dropped items lie flat on the ground (see {@link ItemPhysics}). */
@Mixin(ItemEntityRenderer.class)
abstract class KrovexItemPhysicsMixin {
    // ItemEntityRenderer.updateRenderState(ItemEntity, ItemEntityRenderState, float)
    //   = method_62470 (Lnet/minecraft/class_1542;Lnet/minecraft/class_10039;F)V
    @Inject(method = "method_62470(Lnet/minecraft/class_1542;Lnet/minecraft/class_10039;F)V", at = @At("TAIL"), remap = false, require = 0)
    private void krovexItemPose(ItemEntity entity, ItemEntityRenderState state, float tickProgress, CallbackInfo ci) {
        ItemPhysics.extract(entity, state, tickProgress);
    }

    // In ItemEntityRenderer.render(ItemEntityRenderState, MatrixStack, OrderedRenderCommandQueue, CameraRenderState)
    //   = method_3996 (Lnet/minecraft/class_10039;Lnet/minecraft/class_4587;Lnet/minecraft/class_11659;Lnet/minecraft/class_12075;)V
    // the call to static render(MatrixStack, OrderedRenderCommandQueue, int, ItemStackEntityRenderState, Random, Box)
    //   = method_72986 (Lnet/minecraft/class_4587;Lnet/minecraft/class_11659;ILnet/minecraft/class_10428;Lnet/minecraft/class_5819;Lnet/minecraft/class_238;)V
    // Vanilla pushed the matrix at the top of the method and then added its bob + spin: pop + push drops those two again,
    // then the Krovex pose goes on; vanilla's own pop after the call still matches.
    @WrapOperation(method = "method_3996(Lnet/minecraft/class_10039;Lnet/minecraft/class_4587;Lnet/minecraft/class_11659;Lnet/minecraft/class_12075;)V",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/class_916;method_72986(Lnet/minecraft/class_4587;Lnet/minecraft/class_11659;ILnet/minecraft/class_10428;Lnet/minecraft/class_5819;Lnet/minecraft/class_238;)V"),
            remap = false, require = 0)
    private void krovexLieFlat(MatrixStack matrices, OrderedRenderCommandQueue queue, int light, ItemStackEntityRenderState state,
                               Random random, Box box, Operation<Void> original) {
        if (ItemPhysics.active(state)) {
            matrices.pop();
            matrices.push();
            ItemPhysics.pose(matrices, state, box);
        }
        original.call(matrices, queue, light, state, random, box);
    }
}
