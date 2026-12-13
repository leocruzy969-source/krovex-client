package com.krovex.client.mixin;

import com.krovex.client.features.ChatHeads;
import com.mojang.authlib.GameProfile;
import net.minecraft.client.network.message.MessageHandler;
import net.minecraft.network.message.MessageType;
import net.minecraft.network.message.SignedMessage;
import net.minecraft.text.Text;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.time.Instant;

/**
 * Chat Heads: remembers who sent the player chat message that is being put into the chat.
 * MessageHandler.processChatMessageInternal(MessageType.Parameters, SignedMessage, Text, GameProfile, boolean, Instant)Z
 * = method_44943 (kxmap -Javap); it calls ChatHud.addMessage inside, where ChatHeads reads the sender.
 */
@Mixin(MessageHandler.class)
abstract class KrovexChatSenderMixin {
    @Inject(method = "method_44943", at = @At("HEAD"), remap = false, require = 0)
    private void krovexChatSender(MessageType.Parameters params, SignedMessage message, Text decorated, GameProfile sender,
                                  boolean onlyShowSecureChat, Instant receptionTimestamp, CallbackInfoReturnable<Boolean> cir) {
        ChatHeads.signedSender = sender;
    }

    @Inject(method = "method_44943", at = @At("RETURN"), remap = false, require = 0)
    private void krovexChatSenderDone(MessageType.Parameters params, SignedMessage message, Text decorated, GameProfile sender,
                                      boolean onlyShowSecureChat, Instant receptionTimestamp, CallbackInfoReturnable<Boolean> cir) {
        ChatHeads.signedSender = null;
    }
}
