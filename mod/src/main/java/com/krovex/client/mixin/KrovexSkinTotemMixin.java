package com.krovex.client.mixin;

import com.krovex.client.features.SkinTotem;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.client.item.ItemModelManager;
import net.minecraft.client.render.item.ItemRenderState;
import net.minecraft.item.ItemDisplayContext;
import net.minecraft.item.ItemStack;
import net.minecraft.util.HeldItemContext;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;

/** Skin Totem: every item, in a slot or in a hand, gets its model here. Your own totem gets the one with your skin. */
@Mixin(ItemModelManager.class)
abstract class KrovexSkinTotemMixin {
    // method_65596 = ItemModelManager.update(ItemRenderState, ItemStack, ItemDisplayContext, World, HeldItemContext, int seed)
    @WrapMethod(method = "method_65596(Lnet/minecraft/class_10444;Lnet/minecraft/class_1799;Lnet/minecraft/class_811;Lnet/minecraft/class_1937;Lnet/minecraft/class_11566;I)V",
            remap = false, require = 0)
    private void krovexSkinTotem(ItemRenderState state, ItemStack stack, ItemDisplayContext ctx, World world,
                                 HeldItemContext holder, int seed, Operation<Void> original) {
        ItemStack mine = SkinTotem.swap(stack, ctx, holder);
        original.call(state, mine == null ? stack : mine, ctx, world, holder, seed);
        if (mine != null) state.addModelKey(SkinTotem.key());
    }
}
