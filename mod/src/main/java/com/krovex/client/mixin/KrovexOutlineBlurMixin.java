package com.krovex.client.mixin;

import com.krovex.client.visuals.OutlineThickness;
import net.minecraft.client.gl.PostEffectPass;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Before each post-effect pass runs, lets {@link OutlineThickness} set the width of vanilla's entity-outline blur (Player Outline thickness). */
@Mixin(PostEffectPass.class)
abstract class KrovexOutlineBlurMixin {
    // method_62255 = PostEffectPass.render(FrameGraphBuilder, Map, GpuBufferSlice)
    @Inject(method = "method_62255", at = @At("HEAD"), remap = false, require = 0)
    private void krovexOutlineThickness(CallbackInfo ci) {
        OutlineThickness.apply(this);
    }
}
