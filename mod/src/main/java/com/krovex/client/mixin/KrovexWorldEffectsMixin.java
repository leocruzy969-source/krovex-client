package com.krovex.client.mixin;

import com.krovex.client.hud.KrovexHudOverlay;
import net.minecraft.client.render.GameRenderer;
import net.minecraft.client.render.RenderTickCounter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Runs Color Grading and the Storm Shader's grade right before the HUD, from GameRenderer itself. They used to run from
 * Fabric's HUD callback, but HUD-caching mods (Gnetum) draw that callback into their own off-screen layer at a lower rate,
 * so the graded world ended up as an opaque layer over the real one: a black screen with only the HUD visible.
 */
@Mixin(GameRenderer.class)
abstract class KrovexWorldEffectsMixin {
    // method_3192 = GameRenderer.render(RenderTickCounter, boolean); class_329.method_1753 = InGameHud.render(DrawContext, RenderTickCounter)
    @Inject(method = "method_3192", at = @At(value = "INVOKE", target = "Lnet/minecraft/class_329;method_1753(Lnet/minecraft/class_332;Lnet/minecraft/class_9779;)V"),
            remap = false, require = 0)
    private void krovexWorldEffects(RenderTickCounter tickCounter, boolean tick, CallbackInfo ci) {
        KrovexHudOverlay.worldEffects();
    }
}
