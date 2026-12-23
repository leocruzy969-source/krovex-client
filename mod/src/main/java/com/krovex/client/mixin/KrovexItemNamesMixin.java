package com.krovex.client.mixin;

import com.krovex.client.features.ItemNames;
import net.minecraft.client.render.entity.ItemEntityRenderer;
import net.minecraft.client.render.entity.state.ItemEntityRenderState;
import net.minecraft.entity.ItemEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Dropped Item Names: gives near dropped items a name tag in their render state. {@link KrovexItemNameDrawMixin} draws it. */
@Mixin(ItemEntityRenderer.class)
abstract class KrovexItemNamesMixin {
    // ItemEntityRenderer.updateRenderState(ItemEntity, ItemEntityRenderState, float)
    //   = method_62470 (Lnet/minecraft/class_1542;Lnet/minecraft/class_10039;F)V
    @Inject(method = "method_62470(Lnet/minecraft/class_1542;Lnet/minecraft/class_10039;F)V", at = @At("TAIL"), remap = false, require = 0)
    private void krovexItemName(ItemEntity entity, ItemEntityRenderState state, float tickProgress, CallbackInfo ci) {
        ItemNames.label(entity, state, tickProgress);
    }
}
