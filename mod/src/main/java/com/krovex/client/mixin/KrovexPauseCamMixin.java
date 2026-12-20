package com.krovex.client.mixin;

import com.krovex.client.features.PauseCam;
import net.minecraft.client.render.Camera;
import net.minecraft.entity.Entity;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Spotlight pause camera (PauseCam). method_19321 = Camera.update; field_18719 = thirdPerson; method_19327 = setPos(DDD); method_19325 = setRotation. */
@Mixin(Camera.class)
abstract class KrovexPauseCamMixin {
    @Shadow(remap = false) private boolean field_18719;
    @Shadow(remap = false) protected abstract void method_19327(double x, double y, double z);
    @Shadow(remap = false) protected abstract void method_19325(float yaw, float pitch);

    @Inject(method = "method_19321", remap = false, require = 0, at = @At("RETURN"))
    private void krovexPauseCam(World area, Entity focused, boolean thirdPerson, boolean inverseView, float tickDelta, CallbackInfo ci) {
        Camera self = (Camera) (Object) this;
        PauseCam.Pose p = PauseCam.pose(focused, tickDelta, self.getCameraPos(), self.getYaw(), self.getPitch());
        if (p == null) p = com.krovex.client.features.Stage.pose(focused, tickDelta, self.getCameraPos(), self.getYaw(), self.getPitch());
        if (p == null) return;
        method_19327(p.x(), p.y(), p.z());
        method_19325(p.yaw(), p.pitch());
        if (p.third()) field_18719 = true;
    }
}
