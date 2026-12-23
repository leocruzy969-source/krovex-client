package com.krovex.client.mixin;

import com.krovex.client.features.Capes;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.entity.player.SkinTextures;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Krovex Capes: your own cape, and other Krovex players' capes from the cape server. method_52814 = getSkin.
 * Your own player also gets your real skin back when a server sent it with a broken signature (Minecraft then falls
 * back to the default skin): see KxAccount.ownSkin.
 */
@Mixin(AbstractClientPlayerEntity.class)
abstract class KrovexCapeMixin {
    @Inject(method = "method_52814", at = @At("RETURN"), cancellable = true, remap = false, require = 0)
    private void krovexCape(CallbackInfoReturnable<SkinTextures> cir) {
        SkinTextures shown = cir.getReturnValue();
        if (shown == null) return;
        try {
            SkinTextures krovex = (Object) this == MinecraftClient.getInstance().player
                    ? Capes.apply(com.krovex.client.gui.kx.KxAccount.ownSkin(shown))
                    : Capes.apply(shown, com.krovex.client.features.CapeSync.styleOf(((AbstractClientPlayerEntity) (Object) this).getUuid()));
            // only an answer that changes something: any answer ends the method here, and capes of other mods come after
            if (krovex != shown) cir.setReturnValue(krovex);
        } catch (RuntimeException ignored) { }
    }
}
