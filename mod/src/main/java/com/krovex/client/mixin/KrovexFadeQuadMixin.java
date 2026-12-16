package com.krovex.client.mixin;

import com.krovex.client.gui.kx.screens.pause.PauseFade;
import net.minecraft.client.gui.render.state.TexturedQuadGuiElementRenderState;
import net.minecraft.client.render.VertexConsumer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * New pause screen, model fade part 2 (see PauseFade). method_70917 = TexturedQuadGuiElementRenderState.setupVertices(
 * VertexConsumer): only the ONE quad claimed by KrovexGuiEntityFadeMixin (identity check) is emitted as a solid part +
 * strips fading to transparent; every other textured quad keeps vanilla's 4 vertices.
 */
@Mixin(TexturedQuadGuiElementRenderState.class)
abstract class KrovexFadeQuadMixin {
    @Inject(method = "method_70917", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void krovexFadeVertices(VertexConsumer vc, CallbackInfo ci) {
        if (PauseFade.emit((TexturedQuadGuiElementRenderState) (Object) this, vc)) ci.cancel();
    }
}
