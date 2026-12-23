package com.krovex.client.mixin;

import com.krovex.client.features.ScreenAnims;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.ingame.MerchantScreen;
import org.spongepowered.asm.mixin.Mixin;

/** Screen Animations: the villager's list of trades is drawn after the rest of the menu, through the same matrix. */
@Mixin(MerchantScreen.class)
abstract class KrovexAnimMerchantMixin {
    @WrapMethod(method = "method_71085", remap = false, require = 0)
    private void krovexAnimMain(DrawContext c, int mouseX, int mouseY, float delta, Operation<Void> original) {
        if (!ScreenAnims.menuOn(c)) { original.call(c, mouseX, mouseY, delta); return; }
        try {
            original.call(c, mouseX, mouseY, delta);
        } finally {
            ScreenAnims.menuOff(c);
        }
    }
}
