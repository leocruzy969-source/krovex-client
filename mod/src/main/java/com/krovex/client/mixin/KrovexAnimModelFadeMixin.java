package com.krovex.client.mixin;

import com.krovex.client.features.ScreenAnims;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.client.gui.render.SpecialGuiElementRenderer;
import net.minecraft.client.gui.render.state.special.SpecialGuiElementRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** Screen Animations: the finished picture of a 3D model in a menu (you, a book ...) is put on the screen here. */
@Mixin(SpecialGuiElementRenderer.class)
abstract class KrovexAnimModelFadeMixin {
    @ModifyArg(method = "method_72114", remap = false, require = 0, index = 11, at = @At(value = "INVOKE", remap = false,
            target = "Lnet/minecraft/class_11241;<init>(Lcom/mojang/blaze3d/pipeline/RenderPipeline;Lnet/minecraft/class_11231;Lorg/joml/Matrix3x2f;IIIIFFFFILnet/minecraft/class_8030;Lnet/minecraft/class_8030;)V"))
    private int krovexAnimModelColour(int colour, @Local(argsOnly = true) SpecialGuiElementRenderState model) {
        return ScreenAnims.fadedColour(model, colour);
    }
}
