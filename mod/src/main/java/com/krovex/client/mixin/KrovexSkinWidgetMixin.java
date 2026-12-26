package com.krovex.client.mixin;

import com.krovex.client.features.skin3d.SkinDraw;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.client.gui.render.PlayerSkinGuiElementRenderer;
import net.minecraft.client.gui.render.state.special.PlayerSkinGuiElementRenderState;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.client.util.math.MatrixStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** 3D Skin on the figure that menus draw from a skin alone. method_70912 = render(state, matrices), method_60879 = Model.render. */
@Mixin(PlayerSkinGuiElementRenderer.class)
abstract class KrovexSkinWidgetMixin {
    @WrapOperation(method = "method_70912", remap = false, require = 0, at = @At(value = "INVOKE", remap = false,
            target = "Lnet/minecraft/class_591;method_60879(Lnet/minecraft/class_4587;Lnet/minecraft/class_4588;II)V"))
    private void krovexSkinWidget(PlayerEntityModel model, MatrixStack matrices, VertexConsumer out, int light, int overlay, Operation<Void> original,
                                  @Local(argsOnly = true) PlayerSkinGuiElementRenderState state) {
        var mesh = SkinDraw.menuMesh(model, state.texture());
        if (mesh == null) { original.call(model, matrices, out, light, overlay); return; }
        int parts = SkinDraw.parts(model, null, mesh);
        SkinDraw.flat(model, parts, false);
        try { original.call(model, matrices, out, light, overlay); }
        finally { SkinDraw.flat(model, parts, true); }
        if (parts != 0) SkinDraw.draw(model, mesh, parts, matrices, out, light, overlay, -1);
    }
}
