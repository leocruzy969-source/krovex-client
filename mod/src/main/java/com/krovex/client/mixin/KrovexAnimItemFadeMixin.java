package com.krovex.client.mixin;

import com.krovex.client.features.ScreenAnims;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.client.gui.render.GuiRenderer;
import net.minecraft.client.gui.render.state.ItemGuiElementRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** Screen Animations: the finished picture of an item is put on the screen here; index 11 is its colour. */
@Mixin(GuiRenderer.class)
abstract class KrovexAnimItemFadeMixin {
    @ModifyArg(method = "method_70887", remap = false, require = 0, index = 11, at = @At(value = "INVOKE", remap = false,
            target = "Lnet/minecraft/class_11241;<init>(Lcom/mojang/blaze3d/pipeline/RenderPipeline;Lnet/minecraft/class_11231;Lorg/joml/Matrix3x2f;IIIIFFFFILnet/minecraft/class_8030;Lnet/minecraft/class_8030;)V"))
    private int krovexAnimItemColour(int colour, @Local(argsOnly = true) ItemGuiElementRenderState item) {
        return ScreenAnims.fadedColour(item, colour);
    }
}
