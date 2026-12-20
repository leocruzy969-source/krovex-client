package com.krovex.client.mixin;

import com.krovex.client.features.InventoryTools;
import net.minecraft.client.network.ClientPlayerInteractionManager;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.screen.slot.SlotActionType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Locked slots: a blocked click ends here, before it changes anything or is sent. clickSlot = method_2906. */
@Mixin(ClientPlayerInteractionManager.class)
abstract class KrovexSlotLockMixin {
    @Inject(method = "method_2906", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void krovexLockedClick(int syncId, int slotId, int button, SlotActionType type, PlayerEntity player, CallbackInfo ci) {
        if (InventoryTools.blocksClick(syncId, slotId, button, type, player)) ci.cancel();
    }
}
