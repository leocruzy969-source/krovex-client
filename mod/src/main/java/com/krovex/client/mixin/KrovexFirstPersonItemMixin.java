package com.krovex.client.mixin;

import com.krovex.client.features.CombatVisuals;
import com.krovex.client.visuals.SmallHeldItems;
import com.krovex.client.visuals.SmallHeldPreview;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.command.OrderedRenderCommandQueue;
import net.minecraft.client.render.item.HeldItemRenderer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.LivingEntity;
import net.minecraft.item.ItemDisplayContext;
import net.minecraft.item.ItemStack;
import net.minecraft.util.Hand;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * Shield Size and Totem Size (held) in first person, plus the in-game size preview.
 * method_3228 = HeldItemRenderer.renderFirstPersonItem(player, tickDelta, pitch, hand, swing, item, equip, matrices, queue, light).
 * The scale wraps the CALL to renderItem (method_3233) instead of hooking inside it: mods such as bactromod's "low shield"
 * cancel renderItem at its head and draw the shield themselves, which used to skip Krovex's scale entirely.
 */
@Mixin(HeldItemRenderer.class)
abstract class KrovexFirstPersonItemMixin {
    /** The size preview shows a shield / totems in your hands (picture only). */
    @ModifyVariable(method = "method_3228", at = @At("HEAD"), argsOnly = true, ordinal = 0, remap = false, require = 0)
    private ItemStack krovexPreviewItem(ItemStack stack, @Local(argsOnly = true) Hand hand) {
        return CombatVisuals.previewStack(hand, stack);
    }

    @WrapOperation(method = "method_3228", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/class_759;method_3233(Lnet/minecraft/class_1309;Lnet/minecraft/class_1799;Lnet/minecraft/class_811;Lnet/minecraft/class_4587;Lnet/minecraft/class_11659;I)V"),
            remap = false, require = 0)
    private void krovexScaleHeld(HeldItemRenderer self, LivingEntity entity, ItemStack stack, ItemDisplayContext ctx, MatrixStack matrices,
                                 OrderedRenderCommandQueue queue, int light, Operation<Void> original) {
        com.krovex.client.features.Stage.handNanos = System.nanoTime();
        float k = CombatVisuals.firstPersonScale(stack);
        boolean small = "held".equals(CombatVisuals.preview) && !stack.isEmpty() && !SmallHeldItems.loaded();
        if (k == 1f && !small) { original.call(self, entity, stack, ctx, matrices, queue, light); return; }
        matrices.push();
        if (small) SmallHeldPreview.apply(matrices, stack, ctx == ItemDisplayContext.FIRST_PERSON_LEFT_HAND);
        matrices.scale(k, k, k);
        try {
            original.call(self, entity, stack, ctx, matrices, queue, light);
        } finally {
            matrices.pop();
        }
    }

    // ---- shield preview "Shielding": the off-hand shield is drawn raised, as if you were blocking
    @WrapOperation(method = "method_3228", at = @At(value = "INVOKE", target = "Lnet/minecraft/class_742;method_6115()Z"), remap = false, require = 0)
    private boolean krovexFakeUsing(AbstractClientPlayerEntity player, Operation<Boolean> original) {
        return CombatVisuals.fakeBlocking() || original.call(player);
    }

    @WrapOperation(method = "method_3228", at = @At(value = "INVOKE", target = "Lnet/minecraft/class_742;method_6014()I"), remap = false, require = 0)
    private int krovexFakeUseTime(AbstractClientPlayerEntity player, Operation<Integer> original) {
        return CombatVisuals.fakeBlocking() ? 72000 : original.call(player);
    }

    @WrapOperation(method = "method_3228", at = @At(value = "INVOKE", target = "Lnet/minecraft/class_742;method_6058()Lnet/minecraft/class_1268;"), remap = false, require = 0)
    private Hand krovexFakeHand(AbstractClientPlayerEntity player, Operation<Hand> original) {
        return CombatVisuals.fakeBlocking() ? Hand.OFF_HAND : original.call(player);
    }
}
