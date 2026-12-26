package com.krovex.client.mixin;

import com.krovex.client.features.CombatVisuals;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.client.render.item.property.bool.UsingItemProperty;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.LivingEntity;
import net.minecraft.item.ItemDisplayContext;
import net.minecraft.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;

/** Raised is another model of the shield, picked by "is it in use": the shield of a preview is only a picture, so it is told here. */
@Mixin(UsingItemProperty.class)
abstract class KrovexPreviewShieldMixin {
    // method_65638 = UsingItemProperty.test(stack, world, entity, seed, context); around all of it, since other mods answer early there
    @WrapMethod(method = "method_65638(Lnet/minecraft/class_1799;Lnet/minecraft/class_638;Lnet/minecraft/class_1309;ILnet/minecraft/class_811;)Z",
            remap = false, require = 0)
    private boolean krovexRaisedPreview(ItemStack stack, ClientWorld world, LivingEntity entity, int seed, ItemDisplayContext ctx, Operation<Boolean> original) {
        return original.call(stack, world, entity, seed, ctx) || CombatVisuals.previewShield(stack) && CombatVisuals.fakeBlocking();
    }
}
