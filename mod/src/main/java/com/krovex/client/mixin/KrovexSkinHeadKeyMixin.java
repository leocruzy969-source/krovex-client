package com.krovex.client.mixin;

import com.krovex.client.features.skin3d.SkinHeads;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.client.render.item.ItemRenderState;
import net.minecraft.client.render.item.model.SpecialItemModel;
import net.minecraft.client.render.item.model.special.SpecialModelRenderer;
import net.minecraft.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** 3D Skin: the kept slot picture of a player head is made again when its blocks are ready or the setting changes. method_65584 = update, method_65695 = getData. */
@Mixin(SpecialItemModel.class)
abstract class KrovexSkinHeadKeyMixin {
    @WrapOperation(method = "method_65584", remap = false, require = 0, at = @At(value = "INVOKE", remap = false,
            target = "Lnet/minecraft/class_10515;method_65695(Lnet/minecraft/class_1799;)Ljava/lang/Object;"))
    private Object krovexSkinHeadKey(SpecialModelRenderer<?> renderer, ItemStack stack, Operation<Object> original, @Local(argsOnly = true) ItemRenderState state) {
        Object data = original.call(renderer, stack);
        Object more = SkinHeads.itemKey(data);
        if (more != null) state.addModelKey(more);
        return data;
    }
}
