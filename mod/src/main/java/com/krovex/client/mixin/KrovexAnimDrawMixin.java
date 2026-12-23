package com.krovex.client.mixin;

import com.krovex.client.features.ScreenAnims;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.render.state.ItemGuiElementRenderState;
import net.minecraft.client.gui.render.state.special.SpecialGuiElementRenderState;
import net.minecraft.client.gui.tooltip.TooltipComponent;
import net.minecraft.client.gui.tooltip.TooltipPositioner;
import net.minecraft.util.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import java.util.List;

/**
 * Screen Animations: fades what is drawn while a motion fades in (the last step of every picture, rectangle and text; items
 * and 3D models are remembered for the end of the frame, see KrovexAnimItemFadeMixin), moves 3D models with their menu and
 * grows item tooltips out of the mouse pointer.
 */
@Mixin(DrawContext.class)
abstract class KrovexAnimDrawMixin {
    // drawTexturedQuad(pipeline, texture, sampler, x1, y1, x2, y2, u1, u2, v1, v2, colour)
    @ModifyVariable(method = "method_70847", at = @At("HEAD"), argsOnly = true, ordinal = 4, remap = false, require = 0)
    private int krovexAnimPicture(int colour) { return ScreenAnims.fade(colour); }

    // the tiled one (six ints before the colour)
    @ModifyVariable(method = "method_74707", at = @At("HEAD"), argsOnly = true, ordinal = 6, remap = false, require = 0)
    private int krovexAnimTiles(int colour) { return ScreenAnims.fade(colour); }

    @ModifyVariable(method = "method_70848", at = @At("HEAD"), argsOnly = true, ordinal = 4, remap = false, require = 0)
    private int krovexAnimFill(int colour) { return ScreenAnims.fade(colour); }

    @ModifyVariable(method = "method_70848", at = @At("HEAD"), argsOnly = true, ordinal = 0, remap = false, require = 0)
    private Integer krovexAnimFillEnd(Integer colour) { return colour == null ? null : ScreenAnims.fade(colour); }

    @ModifyVariable(method = "method_51430", at = @At("HEAD"), argsOnly = true, ordinal = 2, remap = false, require = 0)
    private int krovexAnimText(int colour) { return ScreenAnims.fade(colour); }

    @ModifyArg(method = "method_51425", remap = false, require = 0, at = @At(value = "INVOKE", remap = false,
            target = "Lnet/minecraft/class_11246;method_70920(Lnet/minecraft/class_11245;)V"))
    private ItemGuiElementRenderState krovexAnimItem(ItemGuiElementRenderState item) {
        ScreenAnims.faded(item);
        return item;
    }

    // entity, book, banner, sign
    @ModifyArg(method = {"method_70856", "method_70852", "method_70855", "method_70853"}, remap = false, require = 0,
            at = @At(value = "INVOKE", remap = false, target = "Lnet/minecraft/class_11246;method_70922(Lnet/minecraft/class_11256;)V"))
    private SpecialGuiElementRenderState krovexAnimModel(SpecialGuiElementRenderState model) {
        try {
            return ScreenAnims.model(model);
        } catch (RuntimeException e) {
            return model;
        }
    }

    // drawTooltipImmediately
    @WrapMethod(method = "method_51435", remap = false, require = 0)
    private void krovexAnimTooltip(TextRenderer font, List<TooltipComponent> parts, int x, int y, TooltipPositioner positioner,
                                   Identifier style, Operation<Void> original) {
        DrawContext c = (DrawContext) (Object) this;
        if (!ScreenAnims.tooltip(c, x, y)) { original.call(font, parts, x, y, positioner, style); return; }
        try {
            original.call(font, parts, x, y, positioner, style);
        } finally {
            ScreenAnims.tooltipOff(c);
        }
    }
}
