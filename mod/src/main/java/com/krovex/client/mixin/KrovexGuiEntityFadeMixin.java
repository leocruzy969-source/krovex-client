package com.krovex.client.mixin;

import com.krovex.client.features.Outfits;
import com.krovex.client.gui.kx.screens.pause.PauseFade;
import com.krovex.client.gui.kx.screens.pause.PauseModel;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuTextureView;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.gui.ScreenRect;
import net.minecraft.client.gui.render.SpecialGuiElementRenderer;
import net.minecraft.client.gui.render.state.GuiRenderState;
import net.minecraft.client.gui.render.state.TexturedQuadGuiElementRenderState;
import net.minecraft.client.gui.render.state.special.EntityGuiElementRenderState;
import net.minecraft.client.gui.render.state.special.SpecialGuiElementRenderState;
import net.minecraft.client.render.entity.state.PlayerEntityRenderState;
import net.minecraft.client.texture.TextureSetup;
import net.minecraft.client.util.math.MatrixStack;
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

    /**
     * The menu figure (PauseModel.drawFigure) only: adds its Krovex wings, hat and pet to the same draw, and keeps a
     * failure while the model is drawn (it happens long after addEntity, and other mods may expect a real player in a
     * world) from crashing the game: the figure is then replaced by the plain skin model for this session.
     * method_70913 = render(state, GuiRenderState, int); method_70905 = the abstract render(state, MatrixStack) it calls.
     */
    @WrapOperation(method = "method_70913", remap = false, require = 0, at = @At(value = "INVOKE", remap = false,
            target = "Lnet/minecraft/class_11239;method_70905(Lnet/minecraft/class_11256;Lnet/minecraft/class_4587;)V"))
    private void krovexDrawFigure(SpecialGuiElementRenderer<?> self, SpecialGuiElementRenderState state, MatrixStack matrices,
                                  Operation<Void> original) {
        if (!(state instanceof EntityGuiElementRenderState entity) || !(entity.renderState() instanceof PlayerEntityRenderState ps)
                || !Outfits.isFigure(ps)) {
            original.call(self, state, matrices);
            return;
        }
        var queue = MinecraftClient.getInstance().gameRenderer.getEntityRenderDispatcher().getQueue();
        try {
            Outfits.renderFigure(ps, entity.translation(), entity.rotation(), matrices, queue);
        } catch (RuntimeException ignored) { }               // the cape hook draws them then
        try {
            original.call(self, state, matrices);
        } catch (RuntimeException e) {
            PauseModel.figureFailed(e);
            queue.clear();
        }
    }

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
