package com.krovex.client.mixin;

import com.krovex.client.features.ChatSymbols;
import com.krovex.client.features.ChatView;
import net.minecraft.client.gui.screen.ChatScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Better Chat: ":heart:" becomes the symbol when a message is sent. method_44056 = ChatScreen.sendMessage(String, boolean). */
@Mixin(ChatScreen.class)
abstract class KrovexChatSendMixin {
    @ModifyVariable(method = "method_44056", at = @At("HEAD"), argsOnly = true, ordinal = 0, remap = false, require = 0)
    private String krovexSymbols(String text) {
        return ChatView.names() ? ChatSymbols.replace(text) : text;
    }
}
