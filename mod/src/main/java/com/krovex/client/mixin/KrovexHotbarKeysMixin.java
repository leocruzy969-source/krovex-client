package com.krovex.client.mixin;

import com.krovex.client.features.InventoryTools;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.hud.InGameHud;
import net.minecraft.client.render.RenderTickCounter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Key names on the HUD hotbar, over its items. InGameHud.renderHotbar(DrawContext, RenderTickCounter) = method_1759. */
@Mixin(InGameHud.class)
abstract class KrovexHotbarKeysMixin {
    @Inject(method = "method_1759", at = @At("TAIL"), remap = false, require = 0)
    private void krovexHotbarKeys(DrawContext context, RenderTickCounter tickCounter, CallbackInfo ci) {
        InventoryTools.hudHotbar(context);
    }
}
