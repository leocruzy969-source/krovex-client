package com.krovex.client.mixin;

import com.krovex.client.sky.SkyRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * A chosen Krovex sky wins over Nuit (a FabricSkyBoxes-style sky mod). Every Nuit path (drawing the skybox, the sky pass
 * switch, sky colour, fog colour/density, sun angle) checks {@code SkyboxManager.isEnabled()} first (checked in
 * nuit-fabric 1.0.0-beta.6+mc1.21.11), so answering false there while a Krovex sky is active turns all of it off. With the
 * Krovex sky off (vanilla), Nuit works as normal. Optional: @Pseudo + require = 0, nothing happens when Nuit is absent.
 */
@Pseudo
@Mixin(targets = "me.flashyreese.mods.nuit.SkyboxManager", remap = false)
abstract class KrovexNuitMixin {
    @Inject(method = "isEnabled", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void krovexSkyWins(CallbackInfoReturnable<Boolean> cir) {
        if (SkyRenderer.activeCustom() != null) cir.setReturnValue(false);
    }

    @Inject(method = "hasActiveRenderableSkyboxes", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void krovexNothingToDraw(CallbackInfoReturnable<Boolean> cir) {
        if (SkyRenderer.activeCustom() != null) cir.setReturnValue(false);
    }
}
