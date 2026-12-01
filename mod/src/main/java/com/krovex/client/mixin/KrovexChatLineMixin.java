package com.krovex.client.mixin;

import com.krovex.client.gui.kx.screens.KxChatStyle;
import net.minecraft.client.font.DrawnTextConsumer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.text.OrderedText;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * ChatHud.Interactable (the open chat's line drawer): lets the Krovex chat restyle each line (Theme font, player heads)
 * just before vanilla draws, hovers and clicks it. Does nothing unless the Krovex chat screen is open.
 */
@Mixin(targets = "net.minecraft.class_338$class_12235")
abstract class KrovexChatLineMixin {
    @Shadow(remap = false) @Final private DrawContext field_63876;                        // context
    @Shadow(remap = false) private DrawnTextConsumer.Transformation field_63879;           // transformation (chat scale + offset)

    // method_75807 = Backend.text(int y, float opacity, OrderedText text)
    @ModifyVariable(method = "method_75807", at = @At("HEAD"), argsOnly = true, remap = false, require = 0)
    private OrderedText krovexChatLine(OrderedText text, int y, float opacity) {
        try {
            return KxChatStyle.line(field_63876, field_63879 == null ? null : field_63879.pose(), y, opacity, text);
        } catch (RuntimeException e) {
            return text;
        }
    }
}
