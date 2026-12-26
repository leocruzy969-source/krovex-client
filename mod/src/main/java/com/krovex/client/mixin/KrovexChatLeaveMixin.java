package com.krovex.client.mixin;

import com.krovex.client.features.ChatMemory;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.gui.hud.ChatHud;
import net.minecraft.client.gui.hud.InGameHud;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Better Chat: InGameHud.clear (method_1747) runs when you leave a world, whatever the reason, and empties the chat. What was
 * said is put aside just before. F3 + D empties the chat directly (method_1808) and does not come past here.
 */
@Mixin(InGameHud.class)
abstract class KrovexChatLeaveMixin {
    @WrapOperation(method = "method_1747", at = @At(value = "INVOKE", target = "Lnet/minecraft/class_338;method_1808(Z)V", remap = false),
            remap = false, require = 0)
    private void krovexLeave(ChatHud chat, boolean history, Operation<Void> original) {
        ChatMemory.leaving(chat);
        original.call(chat, history);
    }
}
