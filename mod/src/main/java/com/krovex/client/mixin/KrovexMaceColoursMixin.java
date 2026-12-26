package com.krovex.client.mixin;

import com.krovex.client.features.MaceColours;
import com.krovex.client.features.WeaponSkins;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.client.item.ItemModelManager;
import net.minecraft.client.render.item.ItemRenderState;
import net.minecraft.item.ItemDisplayContext;
import net.minecraft.item.ItemStack;
import net.minecraft.util.HeldItemContext;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;

/**
 * Mace Colours: every item, in a slot or in a hand, gets its model here. The whole method is wrapped, so the pack's (or
 * another mod's) finished mace is what gets the colour. Weapon Skins sits here too: Mace Colours goes first.
 */
@Mixin(ItemModelManager.class)
abstract class KrovexMaceColoursMixin {
    // method_65596 = ItemModelManager.update(ItemRenderState, ItemStack, ItemDisplayContext, World, HeldItemContext, int seed)
    @WrapMethod(method = "method_65596(Lnet/minecraft/class_10444;Lnet/minecraft/class_1799;Lnet/minecraft/class_811;Lnet/minecraft/class_1937;Lnet/minecraft/class_11566;I)V",
            remap = false, require = 0)
    private void krovexMaceColour(ItemRenderState state, ItemStack stack, ItemDisplayContext ctx, World world,
                                  HeldItemContext holder, int seed, Operation<Void> original) {
        int kind = MaceColours.kind(stack, ctx, holder);
        boolean skins = kind < 0 && WeaponSkins.may(stack);
        int before = kind < 0 && !skins ? 0 : ((ItemRenderStateAccess) state).krovex$layerCount();
        original.call(state, stack, ctx, world, holder, seed);
        if (kind < 0 && !skins) return;
        ItemRenderStateAccess parts = (ItemRenderStateAccess) state;
        if (skins) WeaponSkins.dress(state, parts.krovex$layers(), before, parts.krovex$layerCount(), stack, ctx, holder);
        else MaceColours.colour(state, parts.krovex$layers(), before, parts.krovex$layerCount(), kind);
    }
}
