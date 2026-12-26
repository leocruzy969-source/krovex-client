package com.krovex.client.mixin;

import com.krovex.client.features.ChatMemory;
import com.krovex.client.features.ChatView;
import com.krovex.client.gui.kx.menu.HudScenes;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.hud.ChatHud;
import net.minecraft.client.gui.hud.ChatHudLine;
import net.minecraft.text.OrderedText;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

/**
 * Better Chat: leaves messages out of the laid out chat (tabs, search, hidden words), marks the lines that name you, and
 * gives the chat its open height while the peek key is held. method_1815 = addVisibleMessage(ChatHudLine).
 */
@Mixin(ChatHud.class)
abstract class KrovexChatViewMixin {
    @Inject(method = "method_1815", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void krovexAllow(ChatHudLine line, CallbackInfo ci) {
        if (HudScenes.isPreviewChat(this)) return;
        try {
            if (!ChatView.allow(line)) ci.cancel();
        } catch (RuntimeException ignored) { }                           // better a message too many than one too few
    }

    // method_75757 = ChatHudLine.breakLines(TextRenderer, int)
    @WrapOperation(method = "method_1815", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/class_303;method_75757(Lnet/minecraft/class_327;I)Ljava/util/List;"), remap = false, require = 0)
    private List<OrderedText> krovexLines(ChatHudLine line, TextRenderer renderer, int width, Operation<List<OrderedText>> original) {
        List<OrderedText> lines = ChatMemory.cut(line, renderer, width, () -> original.call(line, renderer, width));
        if (!HudScenes.isPreviewChat(this)) {
            try { ChatView.laidOut(line, lines); } catch (RuntimeException ignored) { }
        }
        return lines;
    }

    // method_1819 = isChatFocused(): new messages keep your place while you read back with the peek key
    @WrapOperation(method = "method_1815", at = @At(value = "INVOKE", target = "Lnet/minecraft/class_338;method_1819()Z"), remap = false, require = 0)
    private boolean krovexKeepPlace(ChatHud hud, Operation<Boolean> original) {
        return original.call(hud) || ChatView.peeking() && !HudScenes.isPreviewChat(this);
    }

    // method_1810 = getHeight()
    @ModifyReturnValue(method = "method_1810", at = @At("RETURN"), remap = false, require = 0)
    private int krovexPeekHeight(int height) {
        if (!ChatView.peeking() || HudScenes.isPreviewChat(this)) return height;
        return Math.max(height, ChatHud.getHeight(MinecraftClient.getInstance().options.getChatHeightFocused().getValue()));
    }
}
