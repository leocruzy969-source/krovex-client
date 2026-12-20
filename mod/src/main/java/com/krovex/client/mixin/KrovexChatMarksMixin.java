package com.krovex.client.mixin;

import com.krovex.client.features.ChatView;
import net.minecraft.client.font.DrawnTextConsumer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.text.OrderedText;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Better Chat: your name stands out in the chat on the HUD (ChatHud.Hud; the open chat does it in KxChatStyle).
 * method_75807 = Backend.text(int y, float opacity, OrderedText text).
 */
@Mixin(targets = "net.minecraft.class_338$class_12333", remap = false)
abstract class KrovexChatMarksMixin {
    @Shadow(remap = false) @Final private DrawContext field_64427;                         // context
    @Shadow(remap = false) private DrawnTextConsumer.Transformation field_64429;           // transformation (chat scale + offset)

    @Inject(method = "method_75807", at = @At("HEAD"), remap = false, require = 0)
    private void krovexMarks(int y, float opacity, OrderedText text, CallbackInfoReturnable<Boolean> cir) {
        try {
            ChatView.marks(field_64427, field_64429 == null ? null : field_64429.pose(), y, opacity, text, text);
        } catch (RuntimeException ignored) { }
    }
}
