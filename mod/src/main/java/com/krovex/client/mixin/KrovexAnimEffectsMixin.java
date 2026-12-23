package com.krovex.client.mixin;

import com.krovex.client.features.ScreenAnims;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.ingame.StatusEffectsDisplay;
import org.spongepowered.asm.mixin.Mixin;

/** Screen Animations: the potion effects beside the inventory open together with it. */
@Mixin(StatusEffectsDisplay.class)
abstract class KrovexAnimEffectsMixin {
    @WrapMethod(method = "method_75368", remap = false, require = 0)
    private void krovexAnimEffects(DrawContext c, int mouseX, int mouseY, Operation<Void> original) {
        if (!ScreenAnims.menuOn(c)) { original.call(c, mouseX, mouseY); return; }
        try {
            original.call(c, mouseX, mouseY);
        } finally {
            ScreenAnims.menuOff(c);
        }
    }
}
