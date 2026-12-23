package com.krovex.client.mixin;

import com.krovex.client.features.ChatPlus;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.gui.DrawContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * Same as KrovexChatTintMixin for the OPEN chat: while the chat screen is open, ChatHud draws through
 * ChatHud.Interactable (class_12235) instead of ChatHud.Hud, so its line boxes need the same treatment.
 */
@Mixin(targets = "net.minecraft.class_338$class_12235", priority = 900, remap = false)
abstract class KrovexChatTintOpenMixin {
    @ModifyVariable(method = "method_75809", at = @At("HEAD"), argsOnly = true, ordinal = 4, remap = false, require = 0)
    private int krovexTint(int colour) {
        try {
            if ((colour & 0xFFFFFF) == 0 && com.krovex.client.gui.kx.screens.KxChatStyle.active()) return 0;
            return ChatPlus.background(colour);
        } catch (RuntimeException e) { return colour; }
    }

    // The box itself (class_332.method_25294 = DrawContext.fill): the Chatting mod puts its own colour in just before it. A box
    // that is still plain black gets the tint here; a colour the player picked there stays. Priority 900 = after that mod.
    @WrapOperation(method = "method_75809", remap = false, require = 0,
            at = @At(value = "INVOKE", remap = false, target = "Lnet/minecraft/class_332;method_25294(IIIII)V"))
    private void krovexTintBox(DrawContext c, int x1, int y1, int x2, int y2, int colour, Operation<Void> original) {
        original.call(c, x1, y1, x2, y2, (colour & 0xFFFFFF) == 0 ? krovexTint(colour) : colour);
    }
}
