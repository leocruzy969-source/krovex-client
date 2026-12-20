package com.krovex.client.mixin;

import com.krovex.client.features.AttackIndicator;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.hud.InGameHud;
import net.minecraft.client.option.SimpleOption;
import net.minecraft.client.render.RenderTickCounter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Attack Indicator, on InGameHud.renderCrosshair (method_1736). "Hide the normal one": while ours is shown, the method is
 * told that the attack indicator option is off; that is the only SimpleOption it reads (method_41753 = getValue).
 */
@Mixin(InGameHud.class)
abstract class KrovexAttackIndicatorMixin {
    @WrapOperation(method = "method_1736", remap = false, require = 0,
            at = @At(value = "INVOKE", remap = false, target = "Lnet/minecraft/class_7172;method_41753()Ljava/lang/Object;"))
    private Object krovexHideAttackIndicator(SimpleOption<?> option, Operation<Object> original) {
        Object value = original.call(option);
        return value instanceof net.minecraft.client.option.AttackIndicator && AttackIndicator.hidesVanilla()
                ? net.minecraft.client.option.AttackIndicator.OFF : value;
    }

    @Inject(method = "method_1736", at = @At("TAIL"), remap = false, require = 0)
    private void krovexAttackIndicator(DrawContext context, RenderTickCounter tickCounter, CallbackInfo ci) {
        AttackIndicator.draw(context, tickCounter.getTickProgress(false));
    }
}
