package com.krovex.client.mixin;

import com.krovex.client.visuals.ShieldPainter;
import com.krovex.client.visuals.SkinPainter;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.model.ModelPart;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.RenderLayers;
import net.minecraft.client.render.command.ModelCommandRenderer;
import net.minecraft.client.render.command.OrderedRenderCommandQueue;
import net.minecraft.client.render.item.model.special.ShieldModelRenderer;
import net.minecraft.client.texture.Sprite;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.component.ComponentMap;
import net.minecraft.item.ItemDisplayContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Draws the shield that KrovexShieldStateMixin dressed: painted sides (Shield Skins), all of it see-through (Transparent Shield). */
@Mixin(ShieldModelRenderer.class)
abstract class KrovexShieldModelMixin {
    // method_65707 = ShieldModelRenderer.render(ComponentMap, ItemDisplayContext, MatrixStack, OrderedRenderCommandQueue, light, overlay, glint, outline)
    @WrapMethod(method = "method_65707(Lnet/minecraft/class_9323;Lnet/minecraft/class_811;Lnet/minecraft/class_4587;Lnet/minecraft/class_11659;IIZI)V",
            remap = false, require = 0)
    private void krovexClearShield(ComponentMap data, ItemDisplayContext ctx, MatrixStack matrices, OrderedRenderCommandQueue queue,
                                   int light, int overlay, boolean glint, int outline, Operation<Void> original) {
        original.call(data, ctx, matrices, ShieldPainter.queue(data, queue), light, overlay, glint, outline);
    }

    // method_73494 = submitModelPart(part, matrices, layer, light, overlay, sprite, sheeted, glint, tint, crumbling, outline): 0 = handle, 1 = plate without a banner
    @WrapOperation(method = "method_65707(Lnet/minecraft/class_9323;Lnet/minecraft/class_811;Lnet/minecraft/class_4587;Lnet/minecraft/class_11659;IIZI)V",
            at = @At(value = "INVOKE", ordinal = 1, remap = false,
                    target = "Lnet/minecraft/class_11659;method_73494(Lnet/minecraft/class_630;Lnet/minecraft/class_4587;Lnet/minecraft/class_1921;IILnet/minecraft/class_1058;ZZILnet/minecraft/class_11683$class_11792;I)V"),
            remap = false, require = 0)
    private void krovexShieldFront(OrderedRenderCommandQueue queue, ModelPart plate, MatrixStack matrices, RenderLayer layer, int light, int overlay,
                                   Sprite sprite, boolean sheeted, boolean glint, int tint, ModelCommandRenderer.CrumblingOverlayCommand crumbling,
                                   int outline, Operation<Void> original, ComponentMap data) {
        SkinPainter.Front front = ShieldPainter.front(data, plate);
        if (front == null) {
            original.call(queue, plate, matrices, layer, light, overlay, sprite, sheeted, glint, tint, crumbling, outline);
            return;
        }
        original.call(queue, ShieldPainter.rest(), matrices, layer, light, overlay, sprite, sheeted, glint, tint, crumbling, outline);
        // another mod may have made the shield see-through already
        RenderLayer look = (tint >>> 24) < 255 ? RenderLayers.entityTranslucent(front.id()) : RenderLayers.entitySolid(front.id());
        original.call(queue, ShieldPainter.painted(front), matrices, look, ShieldPainter.light(data, light), overlay,
                null, false, false, tint, crumbling, outline);
        // the shine goes by the place in the game's own picture: on ours it would be tiny specks
        if (glint) original.call(queue, ShieldPainter.face(), matrices, RenderLayers.entityGlint(), light, overlay, sprite, false, false, tint, null, 0);
    }
}
