package com.krovex.client.mixin;

import com.krovex.client.gui.kx.screens.KxIntro;
import net.minecraft.client.render.GameRenderer;
import net.minecraft.client.render.RenderTickCounter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Test aid only: after a whole frame (world + GUI + overlay) is drawn, the launch intro may save it to screenshots/
 * (every 0.25 s, only while config/krovex-client/intro-capture.flag exists). Does nothing otherwise.
 */
@Mixin(GameRenderer.class)
abstract class KrovexFrameCaptureMixin {
    // method_3192 = GameRenderer.render(RenderTickCounter, boolean)
    @Inject(method = "method_3192", at = @At("TAIL"), remap = false, require = 0)
    private void krovexCapture(RenderTickCounter counter, boolean tick, CallbackInfo ci) {
        KxIntro.captureFrame();
    }
}
