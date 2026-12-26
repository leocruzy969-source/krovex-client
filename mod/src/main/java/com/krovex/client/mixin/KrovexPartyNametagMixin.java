package com.krovex.client.mixin;

import com.krovex.client.features.PartyMark;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.render.command.OrderedRenderCommandQueue;
import net.minecraft.client.render.entity.PlayerEntityRenderer;
import net.minecraft.client.render.entity.state.PlayerEntityRenderState;
import net.minecraft.client.render.state.CameraRenderState;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.text.Text;
import net.minecraft.util.math.Vec3d;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * "Party leader" above the name tag of whoever leads your party (see {@link PartyMark}).
 * method_4213 = PlayerEntityRenderer.renderLabelIfPresent(state, matrices, queue, camera): it submits the below-name line of a
 * server first (ordinal 0) and the name second (ordinal 1), with OrderedRenderCommandQueue.submitLabel = method_73482. Ours goes
 * right after the name, so it is there exactly when the name is and stands on top of it wherever the name went.
 */
@Mixin(value = PlayerEntityRenderer.class, priority = 2500)
abstract class KrovexPartyNametagMixin {
    @WrapOperation(method = "method_4213", at = @At(value = "INVOKE", ordinal = 1,
            target = "Lnet/minecraft/class_11659;method_73482(Lnet/minecraft/class_4587;Lnet/minecraft/class_243;ILnet/minecraft/class_2561;ZIDLnet/minecraft/class_12075;)V"),
            remap = false, require = 0)
    private void krovexPartyLeader(OrderedRenderCommandQueue queue, MatrixStack matrices, Vec3d place, int y, Text name, boolean throughWalls,
                                   int light, double distance, CameraRenderState camera, Operation<Void> original, PlayerEntityRenderState state) {
        original.call(queue, matrices, place, y, name, throughWalls, light, distance, camera);
        PartyMark.above(state, matrices, queue, place, y, throughWalls, light, distance, camera);
    }
}
