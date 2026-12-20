package com.krovex.client.mixin;

import com.krovex.client.features.InventoryTools;
import net.minecraft.client.network.ClientPlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Locked slots: the drop key in the world. ClientPlayerEntity.dropSelectedItem(boolean) = method_7290; false = nothing dropped. */
@Mixin(ClientPlayerEntity.class)
abstract class KrovexDropLockMixin {
    @Inject(method = "method_7290", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void krovexLockedDrop(boolean entireStack, CallbackInfoReturnable<Boolean> cir) {
        if (InventoryTools.blocksDrop((ClientPlayerEntity) (Object) this)) cir.setReturnValue(false);
    }
}
