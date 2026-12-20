package com.krovex.client.mixin;

import com.krovex.client.features.Features;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.hud.InGameHud;
import net.minecraft.entity.player.PlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Saturation module, "Hunger bar" look: a yellow outline around the hunger icons, one icon per 2 saturation points
 * (half an outline for an odd point), filling from the right like the hunger bar itself.
 */
@Mixin(InGameHud.class)
abstract class KrovexSaturationBarMixin {
    // method_58477 = InGameHud.renderFood(DrawContext, PlayerEntity, int top, int right); icon i sits at x = right - i*8 - 9
    @Inject(method = "method_58477", at = @At("TAIL"), remap = false, require = 0)
    private void krovexSaturationOutline(DrawContext c, PlayerEntity player, int top, int right, CallbackInfo ci) {
        if (!Features.on("saturation") || Features.value("saturation", "style", 0) >= .5 && Features.value("saturation", "style", 0) < 1.5) return;
        com.krovex.client.features.SaturationBar.draw(c, player.getHungerManager().getSaturationLevel(), top, right);
    }
}
