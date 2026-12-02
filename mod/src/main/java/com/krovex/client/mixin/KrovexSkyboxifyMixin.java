package com.krovex.client.mixin;

import com.krovex.client.sky.SkyRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * A chosen Krovex sky wins over resource-pack skies: the Skyboxify mod (which draws OptiFine-style custom skies from
 * packs, also for Bauloo Styles) is told it has nothing to draw while a Krovex sky is active. With the Krovex sky off
 * (vanilla), Skyboxify works as normal. Optional: @Pseudo + require = 0, so nothing happens when Skyboxify is absent.
 */
@Pseudo
@Mixin(targets = "btw.lowercase.skyboxify.skybox.SkyboxManager", remap = false)
abstract class KrovexSkyboxifyMixin {
    @Inject(method = "isEnabled", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void krovexSkyWins(CallbackInfoReturnable<Boolean> cir) {
        if (SkyRenderer.activeCustom() != null) cir.setReturnValue(false);
    }

    @Inject(method = "extractSkyboxes", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void krovexSkipExtract(CallbackInfo ci) {
        if (SkyRenderer.activeCustom() != null) ci.cancel();
    }
}
