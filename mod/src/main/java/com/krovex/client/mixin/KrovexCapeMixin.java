package com.krovex.client.mixin;

import com.krovex.client.features.Capes;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.entity.player.SkinTextures;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Krovex Capes: your own cape, and other Krovex players' capes from the cape server. method_52814 = getSkin. */
@Mixin(AbstractClientPlayerEntity.class)
abstract class KrovexCapeMixin {
    @Inject(method = "method_52814", at = @At("RETURN"), cancellable = true, remap = false, require = 0)
    private void krovexCape(CallbackInfoReturnable<SkinTextures> cir) {
        if (cir.getReturnValue() == null) return;
        try {
            if ((Object) this == MinecraftClient.getInstance().player) cir.setReturnValue(Capes.apply(cir.getReturnValue()));
            else {
                int style = com.krovex.client.features.CapeSync.styleOf(((AbstractClientPlayerEntity) (Object) this).getUuid());
                if (style >= 0) cir.setReturnValue(Capes.apply(cir.getReturnValue(), style));
            }
        } catch (RuntimeException ignored) { }
    }
}
