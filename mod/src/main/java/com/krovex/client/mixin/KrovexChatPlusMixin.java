package com.krovex.client.mixin;

import com.krovex.client.features.ChatPlus;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.client.gui.hud.ChatHud;
import net.minecraft.client.gui.hud.ChatHudLine;
import net.minecraft.client.gui.hud.MessageIndicator;
import net.minecraft.network.message.MessageSignatureData;
import net.minecraft.text.Text;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

/** Better Chat: stacking + timestamps on every new message, and new lines fading in. */
@Mixin(ChatHud.class)
abstract class KrovexChatPlusMixin {
    @Shadow(remap = false) @Final private List<ChatHudLine> field_2061;   // messages (newest first)

    @Shadow(remap = false)
    private void method_44813() { throw new AssertionError(); }          // refresh(): rebuilds the visible lines

    // method_44811 = addMessage(Text, MessageSignatureData, MessageIndicator)
    @ModifyVariable(method = "method_44811", at = @At("HEAD"), argsOnly = true, ordinal = 0, remap = false, require = 0)
    private Text krovexIncoming(Text message) {
        if (message == null) return null;
        // Chat Heads goes on last, so the face is the first thing on the line (before a timestamp)
        return com.krovex.client.features.ChatHeads.decorate(krovexBetterChat(message), message);
    }

    @Unique
    private Text krovexBetterChat(Text message) {
        if (!ChatPlus.on()) return message;
        try {
            String plain = message.getString();
            int count = 1;
            if (ChatPlus.stack() && plain.equals(ChatPlus.lastPlain) && ChatPlus.lastLine != null
                    && !field_2061.isEmpty() && field_2061.get(0) == ChatPlus.lastLine) {
                count = ChatPlus.lastCount + 1;
                field_2061.remove(0);
                method_44813();
            }
            ChatPlus.lastPlain = plain;
            ChatPlus.lastCount = count;
            if (!com.krovex.client.gui.kx.menu.HudScenes.isPreviewChat(this)) com.krovex.client.features.ChatView.incoming(message);
            return ChatPlus.decorate(message, count);
        } catch (RuntimeException e) {
            return message;
        }
    }

    @Inject(method = "method_44811", at = @At("TAIL"), remap = false, require = 0)
    private void krovexAdded(Text message, MessageSignatureData signature, MessageIndicator indicator, CallbackInfo ci) {
        ChatPlus.lastLine = field_2061.isEmpty() ? null : field_2061.get(0);
    }

    // method_71990 = forEachVisibleLine: the line's opacity right after OpacityRule.calculate
    @ModifyVariable(method = "method_71990", at = @At("STORE"), ordinal = 0, remap = false, require = 0)
    private float krovexFadeIn(float opacity, @Local ChatHudLine.Visible line) {
        return line == null ? opacity : opacity * ChatPlus.fadeIn(line.addedTime());
    }
}
