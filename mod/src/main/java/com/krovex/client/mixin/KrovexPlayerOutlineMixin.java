package com.krovex.client.mixin;

import com.krovex.client.features.Features;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Player Outline: makes the game treat your own player like a "Glowing" entity, so the model is drawn into vanilla's entity
 * outline framebuffer (the same OutlineVertexConsumerProvider path the Glowing effect uses). Only the model's own geometry
 * is outlined, so nothing shows when the model is not drawn (first person). The colour comes from {@link KrovexEntityColorMixin}.
 */
@Mixin(MinecraftClient.class)
abstract class KrovexPlayerOutlineMixin {
    // method_27022 = MinecraftClient.hasOutline(Entity)
    @Inject(method = "method_27022", at = @At("RETURN"), cancellable = true, remap = false, require = 0)
    private void krovexOutlineSelf(Entity entity, CallbackInfoReturnable<Boolean> cir) {
        if (!cir.getReturnValueZ() && entity != null && Features.playerOutline() && entity == ((MinecraftClient) (Object) this).player) {
            cir.setReturnValue(true);
        }
    }
}
