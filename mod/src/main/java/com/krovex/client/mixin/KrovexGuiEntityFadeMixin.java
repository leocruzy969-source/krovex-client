package com.krovex.client.mixin;

import com.krovex.client.gui.kx.screens.pause.PauseFade;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuTextureView;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.gui.ScreenRect;
import net.minecraft.client.gui.render.SpecialGuiElementRenderer;
import net.minecraft.client.gui.render.state.GuiRenderState;
import net.minecraft.client.gui.render.state.TexturedQuadGuiElementRenderState;
import net.minecraft.client.gui.render.state.special.EntityGuiElementRenderState;
import net.minecraft.client.gui.render.state.special.SpecialGuiElementRenderState;
import net.minecraft.client.texture.TextureSetup;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * New pause screen, model fade part 1 (see PauseFade). method_72114 = SpecialGuiElementRenderer.renderElement(
 * SpecialGuiElementRenderState, GuiRenderState): after the element was drawn into the renderer's offscreen texture it
 * adds ONE TexturedQuadGuiElementRenderState (GUI_TEXTURED_PREMULTIPLIED_ALPHA, nearest repeated sampler, uv 0..1 /
 * 1..0, colour -1) to the current layer. For the pause model's marked entity state only, the same quad is built here,
 * handed to PauseFade (part 2 = KrovexFadeQuadMixin emits it faded) and vanilla's is skipped. Any other element: no
 * change. field_60572 = textureView.
 */
@Mixin(SpecialGuiElementRenderer.class)
abstract class KrovexGuiEntityFadeMixin {
    @Shadow(remap = false) private GpuTextureView field_60572;

    @Inject(method = "method_72114", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void krovexFadeModel(SpecialGuiElementRenderState state, GuiRenderState gui, CallbackInfo ci) {
        if (!(state instanceof EntityGuiElementRenderState entity)) return;
        float[] range = PauseFade.rangeFor(entity.renderState());
        if (range == null || field_60572 == null) return;
        try {
            TexturedQuadGuiElementRenderState quad = new TexturedQuadGuiElementRenderState(
                    RenderPipelines.GUI_TEXTURED_PREMULTIPLIED_ALPHA,
                    TextureSetup.of(field_60572, RenderSystem.getSamplerCache().getRepeated(FilterMode.NEAREST)),
                    state.pose(), state.x1(), state.y1(), state.x2(), state.y2(),
                    0f, 1f, 1f, 0f, -1, state.scissorArea(), (ScreenRect) null);
            PauseFade.claim(quad, range);
            gui.addSimpleElementToCurrentLayer(quad);
            ci.cancel();
        } catch (RuntimeException ignored) {
            // vanilla's own (unfaded) blit runs
        }
    }
}
