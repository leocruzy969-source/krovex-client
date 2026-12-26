package com.krovex.client.mixin;

import com.krovex.client.features.SkinTotem;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.client.gui.hud.InGameOverlayRenderer;
import net.minecraft.client.render.command.OrderedRenderCommandQueue;
import net.minecraft.client.util.math.MatrixStack;
import org.spongepowered.asm.mixin.Mixin;

/** Skin Totem: the big totem that flies up is drawn like an item in a frame, so this says that it is yours. */
@Mixin(InGameOverlayRenderer.class)
abstract class KrovexSkinTotemPopMixin {
    // method_70939 = renderFloatingItem(MatrixStack, float tickProgress, OrderedRenderCommandQueue)
    @WrapMethod(method = "method_70939", remap = false, require = 0)
    private void krovexSkinTotemPop(MatrixStack matrices, float tickProgress, OrderedRenderCommandQueue queue, Operation<Void> original) {
        SkinTotem.popping(true);
        try {
            original.call(matrices, tickProgress, queue);
        } finally {
            SkinTotem.popping(false);
        }
    }
}
