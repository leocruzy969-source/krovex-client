package com.krovex.client.mixin;

import com.krovex.client.features.ChatView;
import net.minecraft.client.Mouse;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The wheel scrolls the chat while the peek key is held. method_1598 = Mouse.onMouseScroll(window, horizontal, vertical). */
@Mixin(Mouse.class)
abstract class KrovexChatPeekScrollMixin {
    @Inject(method = "method_1598", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void krovexPeekScroll(long window, double horizontal, double vertical, CallbackInfo ci) {
        if (ChatView.scroll(vertical)) ci.cancel();
    }
}
