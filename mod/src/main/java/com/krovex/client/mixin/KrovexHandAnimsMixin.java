package com.krovex.client.mixin;

import com.krovex.client.features.HandAnims;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.command.OrderedRenderCommandQueue;
import net.minecraft.client.render.item.HeldItemRenderer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.item.ItemStack;
import net.minecraft.util.Arm;
import net.minecraft.util.Hand;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Hand Animations. All three hooks wrap CALLS inside method_3228 = HeldItemRenderer.renderFirstPersonItem(player, tickProgress,
 * pitch, hand, swingProgress, item, equipProgress, matrices, queue, light), which pushes and pops the matrices itself:
 * method_3224 = applyEquipOffset(matrices, arm, equipProgress), method_65816 = swingArm(swingProgress, matrices, side, arm),
 * method_3219 = renderArmHoldingItem(matrices, queue, light, equipProgress, swingProgress, arm) = the empty hand.
 * Drawing the item (method_3233) is not touched, so mods that change it, and Krovex's own sizes, go on working inside.
 */
@Mixin(HeldItemRenderer.class)
abstract class KrovexHandAnimsMixin {
    @WrapOperation(method = "method_3228", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/class_759;method_3224(Lnet/minecraft/class_4587;Lnet/minecraft/class_1306;F)V"), remap = false, require = 0)
    private void krovexPlaceHand(HeldItemRenderer self, MatrixStack matrices, Arm arm, float equip, Operation<Void> original,
                                 @Local(argsOnly = true) AbstractClientPlayerEntity player, @Local(argsOnly = true) Hand hand,
                                 @Local(argsOnly = true) ItemStack item, @Local(argsOnly = true, ordinal = 2) float swing) {
        float lowered = -1;
        try { lowered = HandAnims.lower(player, hand, item, swing, equip); } catch (RuntimeException ignored) { }
        original.call(self, matrices, arm, lowered < 0 ? equip : lowered);
        if (lowered < 0) return;
        try { HandAnims.place(matrices, hand, arm); } catch (RuntimeException ignored) { }
    }

    @WrapOperation(method = "method_3228", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/class_759;method_65816(FLnet/minecraft/class_4587;ILnet/minecraft/class_1306;)V"), remap = false, require = 0)
    private void krovexSwingHand(HeldItemRenderer self, float swing, MatrixStack matrices, int side, Arm arm, Operation<Void> original,
                                 @Local(argsOnly = true) Hand hand) {
        boolean done = false;
        try { done = HandAnims.swing(matrices, hand, arm); } catch (RuntimeException ignored) { }
        if (!done) original.call(self, swing, matrices, side, arm);
    }

    @WrapOperation(method = "method_3228", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/class_759;method_3219(Lnet/minecraft/class_4587;Lnet/minecraft/class_11659;IFFLnet/minecraft/class_1306;)V"), remap = false, require = 0)
    private void krovexEmptyHand(HeldItemRenderer self, MatrixStack matrices, OrderedRenderCommandQueue queue, int light, float equip, float swing, Arm arm,
                                 Operation<Void> original, @Local(argsOnly = true) AbstractClientPlayerEntity player, @Local(argsOnly = true) Hand hand) {
        float lowered = -1;
        try { lowered = HandAnims.emptyHand(matrices, player, hand, arm, swing, equip); } catch (RuntimeException ignored) { }
        original.call(self, matrices, queue, light, lowered < 0 ? equip : lowered, lowered < 0 ? swing : 0f, arm);
    }
}
