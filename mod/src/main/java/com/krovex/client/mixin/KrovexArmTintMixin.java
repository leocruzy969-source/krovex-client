package com.krovex.client.mixin;

import com.krovex.client.features.HitColour;
import net.minecraft.client.render.entity.PlayerEntityRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** Damage Tint on your first person arm. method_23205 = renderArm; method_73491 = submitModelPart(.., light, overlay, sprite). */
@Mixin(PlayerEntityRenderer.class)
abstract class KrovexArmTintMixin {
    @ModifyArg(method = "method_23205", remap = false, require = 0, index = 4, at = @At(value = "INVOKE", remap = false,
            target = "Lnet/minecraft/class_11659;method_73491(Lnet/minecraft/class_630;Lnet/minecraft/class_4587;Lnet/minecraft/class_1921;IILnet/minecraft/class_1058;)V"))
    private int krovexArmOverlay(int overlay) {
        return HitColour.armHurt() ? HitColour.hurtUv() : overlay;
    }
}
