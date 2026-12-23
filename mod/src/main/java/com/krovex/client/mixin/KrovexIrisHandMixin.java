package com.krovex.client.mixin;

import com.krovex.client.features.StretchedRes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * With a shader pack on, Iris draws the hand itself and asks the game for the world's projection to do it. Stretched
 * Resolution has to know that this one is for the hand.
 */
@Pseudo
@Mixin(targets = "net.irisshaders.iris.pathways.HandRenderer", remap = false)
abstract class KrovexIrisHandMixin {
    @Inject(method = "setupGlState", at = @At("HEAD"), remap = false, require = 0)
    private void krovexHandStart(CallbackInfoReturnable<?> cir) { StretchedRes.irisHand(true); }

    @Inject(method = "setupGlState", at = @At("RETURN"), remap = false, require = 0)
    private void krovexHandEnd(CallbackInfoReturnable<?> cir) { StretchedRes.irisHand(false); }
}
