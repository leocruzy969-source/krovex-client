package com.krovex.client.mixin;

import com.krovex.client.features.Features;
import net.minecraft.client.render.item.ItemRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * Player Outline outlines the player only, not what they hold or wear on their head: items go through ItemRenderState.render,
 * whose last int is the outline colour. When that colour is the Player Outline colour it becomes 0 (= no outline) for the item.
 */
@Mixin(ItemRenderState.class)
abstract class KrovexOutlineItemMixin {
    // method_65604 = ItemRenderState.render(MatrixStack, OrderedRenderCommandQueue, int light, int overlay, int outlineColor)
    @ModifyVariable(method = "method_65604", at = @At("HEAD"), argsOnly = true, ordinal = 2, remap = false, require = 0)
    private int krovexNoItemOutline(int outlineColor) {
        return outlineColor != 0 && Features.playerOutline() && outlineColor == Features.playerOutlineColour() ? 0 : outlineColor;
    }
}
