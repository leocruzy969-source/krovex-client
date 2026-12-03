package com.krovex.client.mixin;

import com.krovex.client.features.Freelook;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Freelook: while active the mouse turns the camera, not the player. method_5872 = Entity.changeLookDirection. */
@Mixin(Entity.class)
abstract class KrovexFreelookLookMixin {
    @Inject(method = "method_5872", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void krovexFreelookTurn(double dx, double dy, CallbackInfo ci) {
        if (!Freelook.active() || (Object) this != MinecraftClient.getInstance().player) return;
        Freelook.turn(dx, dy);
        ci.cancel();
    }
}
