package com.krovex.client.mixin;

import com.krovex.client.features.WeatherChanger;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Weather Changer. Everything the client draws from weather (falling rain, sky, fog, the weather attributes) reads
 * World.getRainGradient(F)F = method_8430 and getThunderGradient(F)F = method_8478, so those give the picked weather.
 * They are wrapped from the outside: a mod that stops the rain (No Rain) cancels both at their start, and a handler at
 * the end would never run then. With the module off the original answers, so such a mod keeps working.
 * isRaining()Z = method_8419 and isThundering()Z = method_8546 are what GAMEPLAY asks (rain on an entity, Riptide):
 * they are answered with the real weather, by running the original once with the override switched off.
 * Names and descriptors checked with kxmap -Javap on World.
 */
@Mixin(World.class)
abstract class KrovexWeatherChangerMixin {
    @Unique private boolean krovex$realWeather;

    @WrapMethod(method = "method_8430", remap = false, require = 0)
    private float krovexRain(float tickProgress, Operation<Float> original) {
        int weather = krovex$realWeather ? -1 : WeatherChanger.forced((World) (Object) this);
        if (weather < 0) return original.call(tickProgress);
        return weather == 0 ? 0f : 1f;
    }

    @WrapMethod(method = "method_8478", remap = false, require = 0)
    private float krovexThunder(float tickProgress, Operation<Float> original) {
        int weather = krovex$realWeather ? -1 : WeatherChanger.forced((World) (Object) this);
        if (weather < 0) return original.call(tickProgress);
        return weather == 2 ? 1f : 0f;
    }

    @Inject(method = "method_8419", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void krovexRealRain(CallbackInfoReturnable<Boolean> cir) {
        World self = (World) (Object) this;
        if (krovex$realWeather || WeatherChanger.forced(self) < 0) return;
        krovex$realWeather = true;
        try {
            cir.setReturnValue(self.isRaining());
        } finally {
            krovex$realWeather = false;
        }
    }

    @Inject(method = "method_8546", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void krovexRealThunder(CallbackInfoReturnable<Boolean> cir) {
        World self = (World) (Object) this;
        if (krovex$realWeather || WeatherChanger.forced(self) < 0) return;
        krovex$realWeather = true;
        try {
            cir.setReturnValue(self.isThundering());
        } finally {
            krovex$realWeather = false;
        }
    }
}
