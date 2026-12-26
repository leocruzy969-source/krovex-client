package com.krovex.client.mixin;

import com.krovex.client.features.Features;
import com.krovex.client.features.Stage;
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
        if (!((World) (Object) this).isClient()) return;
        long real = cir.getReturnValueJ();
        boolean on = Features.on("time-changer");
        double hour = on ? Math.clamp(Features.value("time-changer", "hour", 12), 0, 24) : Math.floorMod(real, 24000L) / 1000.0 + 6;
        if (Stage.wantsDay() && (hour < 6.5 || hour > 17.5 && hour < 30.5)) hour = 10;      // a menu preview that needs light
        else if (Stage.showsTorch()) hour = 0;                                               // and one that needs the dark
        else if (!on) return;
        long ticks = Math.floorMod(Math.round((hour - 6) * 1000), 24000L);        // 06:00 = tick 0
        cir.setReturnValue(real - Math.floorMod(real, 24000L) + ticks);
    }
}
