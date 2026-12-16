package com.krovex.client.mixin;

import com.krovex.client.features.Features;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The colour of the Glowing outline is the entity's team colour: for your own player it becomes the theme accent while Player Outline is on. */
@Mixin(Entity.class)
abstract class KrovexEntityColorMixin {
    // method_22861 = Entity.getTeamColorValue()
    @Inject(method = "method_22861", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void krovexAccentOutline(CallbackInfoReturnable<Integer> cir) {
        if (Features.playerOutline() && (Object) this == MinecraftClient.getInstance().player) {
            cir.setReturnValue(Features.playerOutlineColour());
        }
    }
}
