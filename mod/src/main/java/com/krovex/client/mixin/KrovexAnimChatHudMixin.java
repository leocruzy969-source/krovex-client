package com.krovex.client.mixin;

import com.krovex.client.features.ScreenAnims;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.client.font.DrawnTextConsumer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.text.OrderedText;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/** Screen Animations: draws the text and the rectangles of a chat line where the line is right now (closed chat). */
@Mixin(targets = "net.minecraft.class_338$class_12333", remap = false)
abstract class KrovexAnimChatHudMixin {
    @Shadow(remap = false) @Final private DrawContext field_64427;
    @Shadow(remap = false) private DrawnTextConsumer.Transformation field_64429;

    @WrapMethod(method = "method_75807", remap = false, require = 0)
    private boolean krovexAnimText(int y, float opacity, OrderedText text, Operation<Boolean> original) {
        DrawnTextConsumer.Transformation real = field_64429, moved = ScreenAnims.chatText(real);
        if (moved == null) return original.call(y, opacity, text);
        field_64429 = moved;
        try {
            return original.call(y, opacity, text);
        } finally {
            field_64429 = real;
        }
    }

    // the message indicator's bar at the left of a line
    @WrapMethod(method = "method_75808", remap = false, require = 0)
    private void krovexAnimIndicator(int x1, int y1, int x2, int y2, float opacity, net.minecraft.client.gui.hud.MessageIndicator indicator, Operation<Void> original) {
        if (!ScreenAnims.chatPart(field_64427)) { original.call(x1, y1, x2, y2, opacity, indicator); return; }
        try {
            original.call(x1, y1, x2, y2, opacity, indicator);
        } finally {
            ScreenAnims.boxOff(field_64427);
        }
    }

    @WrapMethod(method = "method_75809", remap = false, require = 0)
    private void krovexAnimFill(int x1, int y1, int x2, int y2, int colour, Operation<Void> original) {
        if (!ScreenAnims.chatPart(field_64427)) { original.call(x1, y1, x2, y2, colour); return; }
        try {
            original.call(x1, y1, x2, y2, colour);
        } finally {
            ScreenAnims.boxOff(field_64427);
        }
    }
}
