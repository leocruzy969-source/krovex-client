package com.krovex.client.mixin;

import com.krovex.client.features.skin3d.SkinHands;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.client.model.ModelPart;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.command.OrderedRenderCommandQueue;
import net.minecraft.client.render.entity.PlayerEntityRenderer;
import net.minecraft.client.texture.Sprite;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** 3D Skin on your first person arm. method_23205 = renderArm; method_73491 = submitModelPart(part, matrices, layer, light, overlay, sprite). */
@Mixin(PlayerEntityRenderer.class)
abstract class KrovexSkinArmMixin {
    @WrapOperation(method = "method_23205", remap = false, require = 0, at = @At(value = "INVOKE", remap = false,
            target = "Lnet/minecraft/class_11659;method_73491(Lnet/minecraft/class_630;Lnet/minecraft/class_4587;Lnet/minecraft/class_1921;IILnet/minecraft/class_1058;)V"))
    private void krovexSkinArm(OrderedRenderCommandQueue queue, ModelPart arm, MatrixStack matrices, RenderLayer layer, int light, int overlay,
                               Sprite sprite, Operation<Void> original, @Local(argsOnly = true) Identifier skin) {
        var model = ((PlayerEntityRenderer<?>) (Object) this).getModel();
        var mesh = SkinHands.before(model, arm, skin);
        original.call(queue, arm, matrices, layer, light, overlay, sprite);
        SkinHands.after(mesh, model, arm, matrices, queue, skin, light, overlay);
    }
}
