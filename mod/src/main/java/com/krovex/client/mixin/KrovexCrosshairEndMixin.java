package com.krovex.client.mixin;

import com.krovex.client.features.Crosshair;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.hud.InGameHud;
import net.minecraft.client.render.RenderTickCounter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Closes the "what is drawn into the crosshair" watch window at the very end of InGameHud.renderCrosshair (method_1736).
 * High priority = applied after other mods' mixins, so this runs after the pictures they add at the end of that method.
 */
@Mixin(value = InGameHud.class, priority = 3000)
abstract class KrovexCrosshairEndMixin {
    @Inject(method = "method_1736", at = @At("RETURN"), remap = false, require = 0)
    private void krovexCrosshairEnd(DrawContext context, RenderTickCounter tickCounter, CallbackInfo ci) {
        Crosshair.crosshairEnd();
    }
}
