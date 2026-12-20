package com.krovex.client.mixin;

import com.krovex.client.features.PreviewActor;
import com.krovex.client.features.TierTagger;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.entity.PlayerEntityRenderer;
import net.minecraft.client.render.entity.state.PlayerEntityRenderState;
import net.minecraft.entity.PlayerLikeEntity;
import net.minecraft.entity.player.PlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Tier Tagger: the tier next to a player's name tag. method_62604 = PlayerEntityRenderer.updateRenderState(player, state,
 * tickDelta). High priority: it runs after Own Nametag and other mods have changed the name.
 */
@Mixin(value = PlayerEntityRenderer.class, priority = 2500)
abstract class KrovexTierNametagMixin {
    @Inject(method = "method_62604", at = @At("RETURN"), remap = false, require = 0)
    private void krovexTierNametag(PlayerLikeEntity entity, PlayerEntityRenderState state, float tickDelta, CallbackInfo ci) {
        if (state.displayName == null || entity instanceof PreviewActor || !(entity instanceof PlayerEntity player)) return;
        state.displayName = TierTagger.nametag(state.displayName, player.getUuid(), player.getGameProfile().name(),
                player == MinecraftClient.getInstance().player);
    }
}
