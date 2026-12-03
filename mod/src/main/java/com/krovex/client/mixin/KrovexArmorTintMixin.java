package com.krovex.client.mixin;

import com.krovex.client.features.HitColour;
import net.minecraft.client.render.entity.equipment.EquipmentRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/**
 * Hit Colour on armor: tints the colour argument of every armor layer submitted while a hurt entity's armor is drawn.
 * method_64078 = EquipmentRenderer.render(..., Identifier, int, int); method_73490 = RenderCommandQueue.submitModel
 * (model, state, matrices, layer, light, overlay, COLOUR, sprite, outline, crumbling).
 */
@Mixin(EquipmentRenderer.class)
abstract class KrovexArmorTintMixin {
    @ModifyArg(method = "method_64078", remap = false, require = 0, index = 6, at = @At(value = "INVOKE", remap = false,
            target = "Lnet/minecraft/class_11785;method_73490(Lnet/minecraft/class_3879;Ljava/lang/Object;Lnet/minecraft/class_4587;Lnet/minecraft/class_1921;IIILnet/minecraft/class_1058;ILnet/minecraft/class_11683$class_11792;)V"))
    private int krovexArmorTint(int colour) {
        return HitColour.armorTint(colour);
    }
}
