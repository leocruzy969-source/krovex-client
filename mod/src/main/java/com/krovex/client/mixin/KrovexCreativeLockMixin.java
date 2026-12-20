package com.krovex.client.mixin;

import com.krovex.client.features.InventoryTools;
import net.minecraft.client.gui.screen.ingame.CreativeInventoryScreen;
import net.minecraft.screen.slot.Slot;
import net.minecraft.screen.slot.SlotActionType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Locked slots in the creative menu, which handles its clicks itself: onMouseClick(Slot, int, int, SlotActionType) = method_2383. */
@Mixin(CreativeInventoryScreen.class)
abstract class KrovexCreativeLockMixin {
    @Inject(method = "method_2383", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void krovexLockedCreativeClick(Slot slot, int slotId, int button, SlotActionType type, CallbackInfo ci) {
        if (InventoryTools.blocksCreativeClick((CreativeInventoryScreen) (Object) this, slot, slotId, button, type)) ci.cancel();
    }
}
