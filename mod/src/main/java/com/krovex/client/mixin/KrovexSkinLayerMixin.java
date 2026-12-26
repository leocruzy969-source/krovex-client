package com.krovex.client.mixin;

import com.krovex.client.features.skin3d.SkinDraw;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.client.model.Model;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.command.ModelCommandRenderer;
import net.minecraft.client.render.command.OrderedRenderCommandQueueImpl;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.client.render.entity.state.PlayerEntityRenderState;
import net.minecraft.client.util.math.MatrixStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * 3D Skin on every player figure. method_73000 = ModelCommandRenderer.render(command, ..), the place where a queued body is
 * really drawn, right after its pose; method_62100 = Model.render: once for the body and once more for the glowing outline.
 */
@Mixin(ModelCommandRenderer.class)
abstract class KrovexSkinLayerMixin {
    @WrapOperation(method = "method_73000(Lnet/minecraft/class_11661$class_11670;Lnet/minecraft/class_1921;Lnet/minecraft/class_4588;Lnet/minecraft/class_4618;Lnet/minecraft/class_4597$class_4598;)V",
            remap = false, require = 0, at = @At(value = "INVOKE", remap = false,
            target = "Lnet/minecraft/class_3879;method_62100(Lnet/minecraft/class_4587;Lnet/minecraft/class_4588;III)V"))
    private void krovexSkinLayer(Model<?> model, MatrixStack matrices, VertexConsumer out, int light, int overlay, int colour, Operation<Void> original,
                                 @Local(argsOnly = true) OrderedRenderCommandQueueImpl.ModelCommand<?> command) {
        var mesh = SkinDraw.mesh(model, command.state(), colour);
        if (mesh == null || command.sprite() != null) { original.call(model, matrices, out, light, overlay, colour); return; }
        PlayerEntityModel player = (PlayerEntityModel) model;
        int parts = SkinDraw.parts(player, (PlayerEntityRenderState) command.state(), mesh);
        SkinDraw.flat(player, parts, false);
        try { original.call(model, matrices, out, light, overlay, colour); }
        finally { SkinDraw.flat(player, parts, true); }
        if (parts != 0) SkinDraw.draw(player, mesh, parts, matrices, out, light, overlay, colour);
    }
}
