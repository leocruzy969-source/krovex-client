package com.krovex.client.mixin;

import com.krovex.client.features.Features;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Time Changer: the time of day the CLIENT world reports is replaced by the hour picked in the module (same day number,
 * so the moon phase stays). Only what you see changes (sky, light, clocks); the server's time is untouched, and the
 * stored client time is not modified (ClientWorld.tickTime works on the properties object, not through this getter).
 * World.getTimeOfDay() = method_8532, descriptor ()J (kxmap -Javap on World). The sky, the light and every timeline
 * attribute read the time through this method (Timeline.getRawTimeOfDay, WorldEnvironmentAttributeAccess).
 */
@Mixin(World.class)
abstract class KrovexTimeChangerMixin {
    @Inject(method = "method_8532", at = @At("RETURN"), cancellable = true, remap = false, require = 0)
    private void krovexFixedTime(CallbackInfoReturnable<Long> cir) {
        if (!((World) (Object) this).isClient() || !Features.on("time-changer")) return;
        long real = cir.getReturnValueJ();
        double hour = Math.clamp(Features.value("time-changer", "hour", 12), 0, 24);
        long ticks = Math.floorMod(Math.round((hour - 6) * 1000), 24000L);        // 06:00 = tick 0
        cir.setReturnValue(real - Math.floorMod(real, 24000L) + ticks);
    }
}
