package com.krovex.client.mixin;

import com.krovex.client.gui.kx.screens.KxIntro;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.SplashOverlay;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Launch intro: drawn over Minecraft's loading overlay while the game starts. The overlay keeps running underneath
 * (it finishes the resource load and removes itself), so start-up is never slowed or blocked.
 */
@Mixin(SplashOverlay.class)
abstract class KrovexIntroMixin {
    // method_25394 = Drawable.render(DrawContext, int, int, float)
    @Inject(method = "method_25394", at = @At("TAIL"), remap = false, require = 0)
    private void krovexIntro(DrawContext context, int mouseX, int mouseY, float delta, CallbackInfo ci) {
        try { KxIntro.render(context, mouseX, mouseY); }
        catch (RuntimeException e) { org.slf4j.LoggerFactory.getLogger("krovex-client").warn("Launch intro skipped: {}", e.toString()); }
    }
}
