package com.krovex.client.mixin;

import com.krovex.client.visuals.ShieldPainter;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.item.ItemModelManager;
import net.minecraft.client.render.item.ItemRenderState;
import net.minecraft.client.render.item.model.SpecialItemModel;
import net.minecraft.client.render.item.model.special.SpecialModelRenderer;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.item.ItemDisplayContext;
import net.minecraft.item.ItemStack;
import net.minecraft.util.HeldItemContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Shield Skins and Transparent Shield: what a shield's model is told about its item is made here, for every slot and hand.
 * The answer is used for the drawing and for the item cache's key, so both know the look.
 */
@Mixin(SpecialItemModel.class)
abstract class KrovexShieldStateMixin {
    // method_65584 = SpecialItemModel.update, method_65695 = SpecialModelRenderer.getData(ItemStack)
    @WrapOperation(method = "method_65584(Lnet/minecraft/class_10444;Lnet/minecraft/class_1799;Lnet/minecraft/class_10442;Lnet/minecraft/class_811;Lnet/minecraft/class_638;Lnet/minecraft/class_11566;I)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/class_10515;method_65695(Lnet/minecraft/class_1799;)Ljava/lang/Object;", remap = false),
            remap = false, require = 0)
    private Object krovexShieldLook(SpecialModelRenderer<?> model, ItemStack item, Operation<Object> original,
                                    ItemRenderState state, ItemStack stack, ItemModelManager manager, ItemDisplayContext ctx,
                                    ClientWorld world, HeldItemContext holder, int seed) {
        return ShieldPainter.dress(original.call(model, item), state, stack, ctx, holder);
    }
}
