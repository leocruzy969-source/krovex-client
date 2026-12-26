package com.krovex.client.mixin;

import com.krovex.client.features.Emotes;
import com.krovex.client.features.PlayerAnims;
import com.krovex.client.features.Sheathed;
import net.minecraft.client.render.entity.model.BipedEntityModel;
import net.minecraft.client.render.entity.state.BipedEntityRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Krovex emotes: after vanilla has posed a biped model, a player who is doing an emote gets the emote's arm / head
 * angles (Emotes.pose); before that the Player Animations module puts its own walk, jump ... there. Picture only: nothing about the entity changes. The player model, its armour models and the
 * cape model all pass through this method (PlayerEntityModel.setAngles calls super), so armour follows the arms.
 * Verified with javap -p -s on the named jar + kxmap:
 * BipedEntityModel.setAngles(T) = method_17087, descriptor (Lnet/minecraft/class_10034;)V
 * (named: (Lnet/minecraft/client/render/entity/state/BipedEntityRenderState;)V).
 */
@Mixin(BipedEntityModel.class)
abstract class KrovexEmotePoseMixin {
    @Inject(method = "method_17087", at = @At("TAIL"), remap = false, require = 0)
    private void krovexEmotePose(BipedEntityRenderState state, CallbackInfo ci) {
        try {
            PlayerAnims.pose((BipedEntityModel<?>) (Object) this, state);
        } catch (RuntimeException ignored) { }
        try {
            Sheathed.arm((BipedEntityModel<?>) (Object) this, state);
        } catch (RuntimeException ignored) { }
        try {
            Emotes.pose((BipedEntityModel<?>) (Object) this, state);
        } catch (RuntimeException ignored) { }
    }
}
