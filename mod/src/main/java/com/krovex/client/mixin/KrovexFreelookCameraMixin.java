package com.krovex.client.mixin;

import com.krovex.client.features.Freelook;
import net.minecraft.client.render.Camera;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArgs;
import org.spongepowered.asm.mixin.injection.invoke.arg.Args;

/** Freelook: the camera uses the freelook angles. method_19321 = Camera.update, method_19325 = Camera.setRotation. */
@Mixin(Camera.class)
abstract class KrovexFreelookCameraMixin {
    @ModifyArgs(method = "method_19321", remap = false, require = 0,
            at = @At(value = "INVOKE", remap = false, target = "Lnet/minecraft/class_4184;method_19325(FF)V"))
    private void krovexFreelookAngles(Args args) {
        if (!Freelook.active()) return;
        args.set(0, Freelook.yaw());
        args.set(1, Freelook.pitch());
    }
}
