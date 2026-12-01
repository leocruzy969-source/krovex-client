package com.krovex.client.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Essential builds its pause-screen skin + side panel (Host, Social, Wardrobe, Pictures, Settings) from its draw-screen
 * event for any GameMenuScreen, which includes the Krovex pause screen (a subclass). Skipped only for the Krovex pause
 * screen, which shows the player's skin itself. @Pseudo + require = 0: without Essential this does nothing.
 */
@Pseudo
@Mixin(targets = "gg.essential.handlers.PauseMenuDisplay", remap = false)
public class KrovexEssentialPauseDrawMixin {
    @Inject(method = "drawScreen", at = @At("HEAD"), cancellable = true, require = 0, remap = false)
    private void krovex$skipOnKrovexPause(CallbackInfo ci) {
        if (com.krovex.client.gui.kx.screens.KxPauseScreen.showing()) ci.cancel();
    }
}