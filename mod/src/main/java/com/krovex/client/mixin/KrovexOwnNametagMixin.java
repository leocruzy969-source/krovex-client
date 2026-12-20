package com.krovex.client.mixin;

import com.krovex.client.features.Features;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.entity.PlayerEntityRenderer;
import net.minecraft.entity.PlayerLikeEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Own Nametag: vanilla never labels the camera entity; with the module on, your own player gets its nametag in third
 * person (F5). method_74935 = PlayerEntityRenderer.hasLabel(player, squaredDistance).
 */
@Mixin(PlayerEntityRenderer.class)
abstract class KrovexOwnNametagMixin {
    @Inject(method = "method_74935", at = @At("RETURN"), cancellable = true, remap = false, require = 0)
    private void krovexOwnNametag(PlayerLikeEntity entity, double squaredDistance, CallbackInfoReturnable<Boolean> cir) {
        if (cir.getReturnValueZ()) return;
        MinecraftClient mc = MinecraftClient.getInstance();
        if (entity != mc.player || mc.player == null || !Features.on("own-nametag")) return;
        if ((mc.options.getPerspective().isFirstPerson() && !com.krovex.client.features.Stage.showsPlayer()) || !MinecraftClient.isHudEnabled() || mc.player.isInvisible()) return;
        cir.setReturnValue(true);
    }
}
