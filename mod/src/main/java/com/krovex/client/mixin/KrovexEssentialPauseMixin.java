package com.krovex.client.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Essential (gg.essential) decorates vanilla's pause screen: PauseMenuDisplay.isEnabled() gates its proxy buttons
 * (MixinGuiPauseMenu_ProxyButtons) and its side panel. While the KROVEX pause screen is open, it reports "off", so
 * Essential leaves that one screen alone. Everywhere else (vanilla pause with Custom menu off, its own screens) Essential
 * is untouched. @Pseudo + require = 0: without Essential this does nothing.
 */
@Pseudo
@Mixin(targets = "gg.essential.handlers.PauseMenuDisplay$Companion", remap = false)
public class KrovexEssentialPauseMixin {
    @Inject(method = "isEnabled", at = @At("HEAD"), cancellable = true, require = 0, remap = false)
    private void krovex$offOnKrovexPause(CallbackInfoReturnable<Boolean> cir) {
        if (com.krovex.client.gui.kx.screens.KxPauseScreen.showing()) cir.setReturnValue(false);
    }
}