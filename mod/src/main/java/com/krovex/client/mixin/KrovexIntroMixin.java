package com.krovex.client.mixin;

import com.krovex.client.gui.kx.screens.KxIntro;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.SplashOverlay;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Launch intro: drawn over Minecraft's loading overlay while the game starts. The overlay keeps running underneath and
 * finishes the resource load. Then it would stay 2 s more, only to fade out: nobody sees that under the intro, so it goes
 * right away and the title is ready that much sooner. Without the intro (a reload, or the setting is off) it fades as always.
 */
@Mixin(SplashOverlay.class)
abstract class KrovexIntroMixin {
    @Shadow(remap = false) private float field_17770;       // progress, 0..1
    @Shadow(remap = false) private long field_17771;        // reloadCompleteTime: -1 until tick() has finished the load and set the title screen

    // method_25394 = Drawable.render(DrawContext, int, int, float)
    @Inject(method = "method_25394", at = @At("TAIL"), remap = false, require = 0)
    private void krovexIntro(DrawContext context, int mouseX, int mouseY, float delta, CallbackInfo ci) {
        try {
            KxIntro.progress(field_17770);
            KxIntro.render(context, mouseX, mouseY);
            // a load that failed has put up a new overlay by now: that one stays
            MinecraftClient mc = MinecraftClient.getInstance();
            if (KxIntro.active() && field_17771 != -1L && mc.getOverlay() == (Object) this) mc.setOverlay(null);
        } catch (RuntimeException e) { org.slf4j.LoggerFactory.getLogger("krovex-client").warn("Launch intro skipped: {}", e.toString()); }
    }
}
