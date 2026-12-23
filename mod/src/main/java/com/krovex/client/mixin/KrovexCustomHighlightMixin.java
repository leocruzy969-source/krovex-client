package com.krovex.client.mixin;

import com.krovex.client.features.BlockOutline;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Custom Block Highlight (part of the OneClient pack) switches Minecraft's block outline off and draws its own at the end of
 * the frame, a thin dark line on top of ours. In a frame that shows Krovex's Block Outline it draws nothing. With the module
 * off, or where Krovex draws no outline (a mob, Adventure, HUD hidden), it works as always. Checked in 2.96+1.21.11:
 * Renderer.mainLoop is all of its drawing. Optional: @Pseudo + require = 0, nothing happens when the mod is absent.
 */
@Pseudo
@Mixin(targets = "tektonikal.customblockhighlight.Renderer", remap = false)
abstract class KrovexCustomHighlightMixin {
    @Inject(method = "mainLoop", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private static void krovexOutlineWins(CallbackInfo ci) {
        if (BlockOutline.drawn()) ci.cancel();
    }
}
