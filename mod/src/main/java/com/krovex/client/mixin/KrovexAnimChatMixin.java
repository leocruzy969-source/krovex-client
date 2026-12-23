package com.krovex.client.mixin;

import com.krovex.client.features.ScreenAnims;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.hud.ChatHud;
import net.minecraft.client.gui.hud.ChatHudLine;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

/**
 * Screen Animations: new chat lines. Only while the chat is drawn on the screen (method_75804); the game looks for a clicked
 * line through another method, so links always work at the line's real place.
 */
@Mixin(ChatHud.class)
abstract class KrovexAnimChatMixin {
    @Shadow(remap = false) @Final private List<ChatHudLine.Visible> field_2064;
    @Shadow(remap = false) private int field_2066;

    // render(context, font, tick, mouseX, mouseY, open, ...)
    @WrapMethod(method = "method_75804", remap = false, require = 0)
    private void krovexAnimChat(DrawContext c, TextRenderer font, int tick, int mouseX, int mouseY, boolean open, boolean extra,
                                Operation<Void> original) {
        ScreenAnims.chatBegin(tick);
        try {
            original.call(c, font, tick, mouseX, mouseY, open, extra);
        } finally {
            ScreenAnims.chatEnd();
        }
    }

    // forEachVisibleLine: accept(line, row, opacity)
    @ModifyArg(method = "method_71990", remap = false, require = 0, index = 2, at = @At(value = "INVOKE", remap = false,
            target = "Lnet/minecraft/class_338$class_11511;accept(Lnet/minecraft/class_303$class_7590;IF)V"))
    private float krovexAnimLine(ChatHudLine.Visible line, int row, float opacity) {
        try {
            return ScreenAnims.chatLine(field_2064, line, row, field_2066, opacity);
        } catch (RuntimeException e) {
            return opacity;
        }
    }

    @Inject(method = "method_71990", at = @At("RETURN"), remap = false, require = 0)
    private void krovexAnimLinesDone(CallbackInfoReturnable<Integer> cir) {
        ScreenAnims.chatLineDone();
    }
}
