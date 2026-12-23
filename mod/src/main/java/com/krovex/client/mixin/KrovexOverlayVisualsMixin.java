package com.krovex.client.mixin;

import com.krovex.client.features.CombatVisuals;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.gui.hud.InGameOverlayRenderer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.util.math.MatrixStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

/**
 * Low Fire and Totem Size. method_23070 = InGameOverlayRenderer.renderFireOverlay (static; each fire picture is moved by
 * translate(.., -0.3, 0) and drawn with VertexConsumer.color = class_4588.method_22915, alpha 0.9; the alpha is changed in
 * that call, because Overlay Tweaks replaces the 0.9 itself); method_70939 = renderFloatingItem (the totem pop, one
 * MatrixStack.scale = class_4587.method_22905).
 */
@Mixin(InGameOverlayRenderer.class)
abstract class KrovexOverlayVisualsMixin {
    @ModifyConstant(method = "method_23070", constant = @Constant(floatValue = -0.3f), remap = false, require = 0)
    private static float krovexLowFire(float y) {
        return y - CombatVisuals.fireDrop();
    }

    @WrapOperation(method = "method_23070", remap = false, require = 0,
            at = @At(value = "INVOKE", remap = false, target = "Lnet/minecraft/class_4588;method_22915(FFFF)Lnet/minecraft/class_4588;"))
    private static VertexConsumer krovexFireAlpha(VertexConsumer corner, float r, float g, float b, float a, Operation<VertexConsumer> original) {
        return original.call(corner, r, g, b, CombatVisuals.fireAlpha(a));
    }

    @WrapOperation(method = "method_70939", remap = false, require = 0,
            at = @At(value = "INVOKE", remap = false, target = "Lnet/minecraft/class_4587;method_22905(FFF)V"))
    private void krovexTotemSize(MatrixStack matrices, float x, float y, float z, Operation<Void> original) {
        float s = CombatVisuals.totemScale();
        original.call(matrices, x * s, y * s, z * s);
    }
}
