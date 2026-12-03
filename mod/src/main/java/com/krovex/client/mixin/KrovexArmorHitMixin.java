package com.krovex.client.mixin;

import com.krovex.client.features.HitColour;
import net.minecraft.client.render.command.OrderedRenderCommandQueue;
import net.minecraft.client.render.entity.feature.ArmorFeatureRenderer;
import net.minecraft.client.render.entity.state.BipedEntityRenderState;
import net.minecraft.client.util.math.MatrixStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Hit Colour on armor: marks "a hurt entity's armor is being drawn" (method_17157 = ArmorFeatureRenderer.render). */
@Mixin(ArmorFeatureRenderer.class)
abstract class KrovexArmorHitMixin {
    @Inject(method = "method_17157", at = @At("HEAD"), remap = false, require = 0)
    private void krovexArmorHitStart(MatrixStack matrices, OrderedRenderCommandQueue queue, int light, BipedEntityRenderState state,
                                     float limbAngle, float limbDistance, CallbackInfo ci) {
        HitColour.armorHurt = state.hurt;
    }

    @Inject(method = "method_17157", at = @At("RETURN"), remap = false, require = 0)
    private void krovexArmorHitEnd(MatrixStack matrices, OrderedRenderCommandQueue queue, int light, BipedEntityRenderState state,
                                   float limbAngle, float limbDistance, CallbackInfo ci) {
        HitColour.armorHurt = false;
    }
}
