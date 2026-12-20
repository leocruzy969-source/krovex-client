package com.krovex.client.mixin;

import com.krovex.client.features.CombatVisuals;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.render.DrawStyle;
import net.minecraft.client.render.debug.EntityHitboxDebugRenderer;
import net.minecraft.entity.Entity;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.debug.gizmo.VisibilityConfigurable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Coloured Hitboxes, part 2 (also applies to F3+B while the module is on). method_75432 = drawHitbox(Entity, float,
 * boolean). In it: DrawStyle.stroked(int) = class_12179.method_75535 (ordinal 0 = the main box colour), GizmoDrawing.box
 * (class_12180.method_75541, ordinal 2 = the red eye-height line) and GizmoDrawing.arrow (method_75555: look + speed).
 * Both are static calls whose result vanilla throws away, so returning null for a skipped line is safe.
 */
@Mixin(EntityHitboxDebugRenderer.class)
abstract class KrovexHitboxStyleMixin {
    @Inject(method = "method_75432", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void krovexHitboxFilter(Entity entity, float tickProgress, boolean server, CallbackInfo ci) {
        if (com.krovex.client.features.Stage.hidesHitboxes() || !CombatVisuals.hitboxFor(entity)) ci.cancel();
    }

    @ModifyArg(method = "method_75432", remap = false, require = 0, index = 0,
            at = @At(value = "INVOKE", ordinal = 0, remap = false, target = "Lnet/minecraft/class_12179;method_75535(I)Lnet/minecraft/class_12179;"))
    private int krovexHitboxColour(int colour) {
        return CombatVisuals.hitboxColour(colour);
    }

    @WrapOperation(method = "method_75432", remap = false, require = 0,
            at = @At(value = "INVOKE", ordinal = 2, remap = false, target = "Lnet/minecraft/class_12180;method_75541(Lnet/minecraft/class_238;Lnet/minecraft/class_12179;)Lnet/minecraft/class_12178;"))
    private VisibilityConfigurable krovexEyeLine(Box box, DrawStyle style, Operation<VisibilityConfigurable> original) {
        return CombatVisuals.hitboxExtras() ? original.call(box, style) : null;
    }

    @WrapOperation(method = "method_75432", remap = false, require = 0,
            at = @At(value = "INVOKE", remap = false, target = "Lnet/minecraft/class_12180;method_75555(Lnet/minecraft/class_243;Lnet/minecraft/class_243;I)Lnet/minecraft/class_12178;"))
    private VisibilityConfigurable krovexArrows(Vec3d from, Vec3d to, int colour, Operation<VisibilityConfigurable> original) {
        return CombatVisuals.hitboxExtras() ? original.call(from, to, colour) : null;
    }
}
