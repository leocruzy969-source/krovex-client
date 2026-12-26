package com.krovex.client.mixin;

import com.krovex.client.features.Features;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.entity.PlayerEntityRenderer;
import net.minecraft.client.render.entity.state.PlayerEntityRenderState;
import net.minecraft.entity.PlayerLikeEntity;
import net.minecraft.text.Text;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Own Nametag look: your name in the theme colour. When another mod already changed your nametag (e.g. a tier tagger
 * that writes "[HT4] Name"), its tag is kept and the Krovex name is added as a second line under it (the slot vanilla
 * uses for a scoreboard "below name" line, only when the server shows none).
 * method_62604 = PlayerEntityRenderer.updateRenderState(player, state, tickDelta).
 */
@Mixin(PlayerEntityRenderer.class)
abstract class KrovexOwnNametagStyleMixin {
    @Inject(method = "method_62604", at = @At("RETURN"), remap = false, require = 0)
    private void krovexOwnNametagStyle(PlayerLikeEntity entity, PlayerEntityRenderState state, float tickDelta, CallbackInfo ci) {
        com.krovex.client.features.Outfits.hideCape(state);
        MinecraftClient mc = MinecraftClient.getInstance();
        if (entity instanceof com.krovex.client.features.PreviewActor) { state.displayName = null; state.playerName = null; return; }
        if (entity != mc.player && state.displayName != null) {
            try {
                // a friend who uses Krovex: "star K name" (same order as in the Tab list)
                if (com.krovex.client.features.KrovexBadge.nametag(entity.getUuid()))
                    state.displayName = com.krovex.client.features.KrovexBadge.mark(state.displayName);
                if (com.krovex.client.features.FriendHighlight.isFriend(entity.getUuid()))
                    state.displayName = com.krovex.client.features.FriendHighlight.mark(state.displayName);
            } catch (RuntimeException ignored) { }
            return;
        }
        if (entity == mc.player) {
            try { com.krovex.client.features.CombatVisuals.wearPreviewShield(state); } catch (RuntimeException ignored) { }
        }
        if (entity != mc.player || state.displayName == null || !Features.on("own-nametag")) return;
        try {
            Text name = entity.getName();
            Text styled = Text.literal(name.getString()).styled(s -> s.withColor(com.krovex.client.features.ModuleColour.accent("own-nametag", Features.accent()) & 0xFFFFFF));
            if (state.displayName.getString().equals(name.getString())) state.displayName = styled;   // nobody changed it
            else if (state.playerName == null) state.playerName = styled;                           // keep the other mod's tag
        } catch (RuntimeException ignored) { }
    }
}
