package com.krovex.client.mixin;

import com.krovex.client.features.ChatPlus;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * Same as KrovexChatTintMixin for the OPEN chat: while the chat screen is open, ChatHud draws through
 * ChatHud.Interactable (class_12235) instead of ChatHud.Hud, so its line boxes need the same treatment.
 */
@Mixin(targets = "net.minecraft.class_338$class_12235", remap = false)
abstract class KrovexChatTintOpenMixin {
    @ModifyVariable(method = "method_75809", at = @At("HEAD"), argsOnly = true, ordinal = 4, remap = false, require = 0)
    private int krovexTint(int colour) {
        try {
            if ((colour & 0xFFFFFF) == 0 && com.krovex.client.gui.kx.screens.KxChatStyle.active()) return 0;
            return ChatPlus.background(colour);
        } catch (RuntimeException e) { return colour; }
    }
}
