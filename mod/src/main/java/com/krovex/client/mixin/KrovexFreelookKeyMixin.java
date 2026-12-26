package com.krovex.client.mixin;

import com.krovex.client.features.Freelook;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.client.option.KeyBinding;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Krovex's Freelook on the same key as a separate Freelook mod: only one may turn the camera, so the other mod's key
 * counts as not pressed while ours is on. method_1434 = KeyBinding.isPressed, method_1436 = KeyBinding.wasPressed.
 */
@Mixin(KeyBinding.class)
abstract class KrovexFreelookKeyMixin {
    @ModifyReturnValue(method = {"method_1434", "method_1436"}, at = @At("RETURN"), remap = false, require = 0)
    private boolean krovexOneFreelook(boolean pressed) {
        return pressed && !Freelook.replaces((KeyBinding) (Object) this);
    }
}
