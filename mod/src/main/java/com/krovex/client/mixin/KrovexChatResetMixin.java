package com.krovex.client.mixin;

import com.krovex.client.features.ChatMemory;
import net.minecraft.client.network.ClientConfigurationNetworkHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Better Chat: a server that asks for an empty chat (method_58577 = onResetChat) gets one. */
@Mixin(ClientConfigurationNetworkHandler.class)
abstract class KrovexChatResetMixin {
    @Inject(method = "method_58577", at = @At("HEAD"), remap = false, require = 0)
    private void krovexServerReset(CallbackInfo ci) { ChatMemory.serverReset(); }
}
