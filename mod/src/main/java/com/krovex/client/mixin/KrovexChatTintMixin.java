package com.krovex.client.mixin;

import com.krovex.client.features.ChatPlus;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Better Chat: the in-game chat's background boxes (ChatHud.Hud.fill = method_75809) get a dark theme tint. */
@Mixin(targets = "net.minecraft.class_338$class_12333", remap = false)
abstract class KrovexChatTintMixin {
    @ModifyVariable(method = "method_75809", at = @At("HEAD"), argsOnly = true, ordinal = 4, remap = false, require = 0)
    private int krovexTint(int colour) {
        try { return ChatPlus.background(colour); } catch (RuntimeException e) { return colour; }
    }
}
