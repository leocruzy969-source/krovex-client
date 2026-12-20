package com.krovex.client.mixin;

import com.krovex.client.features.ChatView;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.hud.ChatHud;
import net.minecraft.client.gui.hud.InGameHud;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Better Chat's peek key: the chat on the HUD is drawn like the open one (no fading), with the mouse nowhere near it.
 * method_55802 = InGameHud.renderChat, method_75804 = ChatHud.render(context, font, ticks, mouseX, mouseY, open, insert).
 */
@Mixin(InGameHud.class)
abstract class KrovexChatPeekMixin {
    @WrapOperation(method = "method_55802", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/class_338;method_75804(Lnet/minecraft/class_332;Lnet/minecraft/class_327;IIIZZ)V"), remap = false, require = 0)
    private void krovexPeek(ChatHud hud, DrawContext context, TextRenderer font, int ticks, int mouseX, int mouseY, boolean open, boolean insert, Operation<Void> original) {
        if (ChatView.peeking()) original.call(hud, context, font, ticks, -1000, -1000, true, false);
        else original.call(hud, context, font, ticks, mouseX, mouseY, open, insert);
    }
}
