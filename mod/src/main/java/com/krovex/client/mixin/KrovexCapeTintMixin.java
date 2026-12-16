package com.krovex.client.mixin;

import com.krovex.client.features.HitColour;
import net.minecraft.client.render.entity.feature.CapeFeatureRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** Damage Tint on a normal cape. method_4177 = CapeFeatureRenderer.render; method_73489 = submitModel (.., light, overlay, ..). */
@Mixin(CapeFeatureRenderer.class)
abstract class KrovexCapeTintMixin {
    @ModifyArg(method = "method_4177", remap = false, require = 0, index = 5, at = @At(value = "INVOKE", remap = false,
            target = "Lnet/minecraft/class_11659;method_73489(Lnet/minecraft/class_3879;Ljava/lang/Object;Lnet/minecraft/class_4587;Lnet/minecraft/class_1921;IIILnet/minecraft/class_11683$class_11792;)V"))
    private int krovexCapeOverlay(int overlay) {
        return HitColour.overlay(overlay);
    }
}
