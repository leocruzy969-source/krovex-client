package com.krovex.client.mixin;

import com.krovex.client.features.ShulkerPreview;
import net.minecraft.item.ItemStack;
import net.minecraft.item.tooltip.TooltipData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Optional;

/** Shulker Box Preview: ItemStack.getTooltipData (method_32347) gives the picture data for container items with contents. */
@Mixin(ItemStack.class)
abstract class KrovexShulkerTooltipMixin {
    @Inject(method = "method_32347", at = @At("RETURN"), cancellable = true, remap = false, require = 0)
    private void krovexShulkerPreview(CallbackInfoReturnable<Optional<TooltipData>> cir) {
        Optional<TooltipData> out = ShulkerPreview.tooltipData((ItemStack) (Object) this, cir.getReturnValue());
        out = com.krovex.client.features.MapViewer.tooltipData((ItemStack) (Object) this, out);   // Map Viewer: map art in the tooltip
        out = com.krovex.client.features.EnderChestPreview.tooltipData((ItemStack) (Object) this, out);   // Ender Chest Preview
        if (out != cir.getReturnValue()) cir.setReturnValue(out);
    }
}
