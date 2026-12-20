package com.krovex.client.mixin;

import com.krovex.client.features.Stage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** PolyHitbox draws hitboxes itself, not through vanilla: hide them too while a preview shows your player. */
@Pseudo
@Mixin(targets = "org.polyfrost.polyhitbox.render.HitboxRenderer", remap = false)
abstract class KrovexPolyHitboxMixin {
    @Inject(method = "renderHitboxes", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void krovexPreviewHitboxes(CallbackInfo ci) {
        if (Stage.hidesHitboxes()) ci.cancel();
    }
}
