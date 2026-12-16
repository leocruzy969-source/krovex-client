package com.krovex.client.mixin;

import com.krovex.client.features.HitColour;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.RenderLayers;
import net.minecraft.client.render.TexturedRenderLayers;
import net.minecraft.client.render.entity.equipment.EquipmentRenderer;
import net.minecraft.util.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/**
 * Damage Tint on armor, elytra and trims. Armor's own render layer ignores the hurt overlay, so while a hurt entity is
 * drawn the layers are swapped for entity layers (same depth offset) and given the skin's hurt overlay.
 * method_64078 = EquipmentRenderer.render; method_75966 = RenderLayers.armorCutoutNoCull; method_48480 =
 * TexturedRenderLayers.getArmorTrims; method_73490 = submitModel (.., layer, light, overlay, colour, ..).
 */
@Mixin(EquipmentRenderer.class)
abstract class KrovexEquipmentTintMixin {
    @WrapOperation(method = "method_64078", remap = false, require = 0, at = @At(value = "INVOKE", remap = false,
            target = "Lnet/minecraft/class_12249;method_75966(Lnet/minecraft/class_2960;)Lnet/minecraft/class_1921;"))
    private RenderLayer krovexArmorLayer(Identifier texture, Operation<RenderLayer> original) {
        return HitColour.tinting ? RenderLayers.entityCutoutNoCullZOffset(texture) : original.call(texture);
    }

    @WrapOperation(method = "method_64078", remap = false, require = 0, at = @At(value = "INVOKE", remap = false,
            target = "Lnet/minecraft/class_4722;method_48480(Z)Lnet/minecraft/class_1921;"))
    private RenderLayer krovexTrimLayer(boolean decal, Operation<RenderLayer> original) {
        return HitColour.tinting
                ? RenderLayers.entityCutoutNoCullZOffset(TexturedRenderLayers.ARMOR_TRIMS_ATLAS_TEXTURE)
                : original.call(decal);
    }

    @ModifyArg(method = "method_64078", remap = false, require = 0, index = 5, at = @At(value = "INVOKE", remap = false,
            target = "Lnet/minecraft/class_11785;method_73490(Lnet/minecraft/class_3879;Ljava/lang/Object;Lnet/minecraft/class_4587;Lnet/minecraft/class_1921;IIILnet/minecraft/class_1058;ILnet/minecraft/class_11683$class_11792;)V"))
    private int krovexEquipmentOverlay(int overlay) {
        return HitColour.overlay(overlay);
    }
}
