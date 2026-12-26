package com.krovex.client.mixin;

import com.krovex.client.features.skin3d.SkinHeads;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.block.SkullBlock;
import net.minecraft.client.model.Model;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.block.entity.SkullBlockEntityRenderer;
import net.minecraft.client.render.command.ModelCommandRenderer;
import net.minecraft.client.render.command.OrderedRenderCommandQueue;
import net.minecraft.client.util.DefaultSkinHelper;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 3D Skin on player heads (blocks, items, worn). method_72958 = the one render method for all of them; method_73489 =
 * submitModel(model, state, matrices, layer, light, overlay, outline, cracks); method_72165 / method_3578 = the layer of a skin.
 */
@Mixin(SkullBlockEntityRenderer.class)
abstract class KrovexSkinHeadMixin {
    @WrapOperation(method = "method_72958", remap = false, require = 0, at = @At(value = "INVOKE", remap = false,
            target = "Lnet/minecraft/class_11659;method_73489(Lnet/minecraft/class_3879;Ljava/lang/Object;Lnet/minecraft/class_4587;Lnet/minecraft/class_1921;IIILnet/minecraft/class_11683$class_11792;)V"))
    private static void krovexSkinHead(OrderedRenderCommandQueue queue, Model<?> model, Object state, MatrixStack matrices, RenderLayer layer, int light,
                                       int overlay, int outline, ModelCommandRenderer.CrumblingOverlayCommand cracks, Operation<Void> original) {
        var ours = SkinHeads.state(model, state, matrices, layer, light, outline, cracks != null);
        original.call(queue, model, ours == null ? state : ours, matrices, layer, light, overlay, outline, cracks);
        if (ours != null) SkinHeads.queue(ours, matrices, queue, layer);
    }

    @Inject(method = "method_72165", remap = false, require = 0, at = @At("RETURN"))
    private static void krovexSkinLayer(Identifier skin, CallbackInfoReturnable<RenderLayer> cir) {
        SkinHeads.remember(cir.getReturnValue(), skin);
    }

    @Inject(method = "method_3578", remap = false, require = 0, at = @At("RETURN"))
    private static void krovexPlainHeadLayer(SkullBlock.SkullType type, Identifier skin, CallbackInfoReturnable<RenderLayer> cir) {
        if (type == SkullBlock.Type.PLAYER) SkinHeads.remember(cir.getReturnValue(), skin != null ? skin : DefaultSkinHelper.getTexture());
    }
}
