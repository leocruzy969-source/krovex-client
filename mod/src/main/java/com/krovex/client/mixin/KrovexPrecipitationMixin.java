package com.krovex.client.mixin;

import com.krovex.client.features.WeatherChanger;
import net.minecraft.client.render.WeatherRendering;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraft.world.biome.Biome;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Weather Changer, what falls: WeatherRendering.getPrecipitationAt(World, BlockPos) = method_62317 decides rain, snow
 * or nothing per column from the biome. "Snow" makes it snow everywhere; "Rain" / "Thunder" also rain in dry biomes
 * (cold biomes keep their snow). Columns in chunks that are not loaded stay empty, as in vanilla.
 */
@Mixin(WeatherRendering.class)
abstract class KrovexPrecipitationMixin {
    @Inject(method = "method_62317", at = @At("RETURN"), cancellable = true, remap = false, require = 0)
    private void krovexPrecipitation(World world, BlockPos pos, CallbackInfoReturnable<Biome.Precipitation> cir) {
        int weather = WeatherChanger.forced(world);
        if (weather <= 0) return;
        Biome.Precipitation now = cir.getReturnValue();
        if (now == Biome.Precipitation.NONE && !world.getChunkManager().isChunkLoaded(pos.getX() >> 4, pos.getZ() >> 4)) return;
        if (weather == 3) cir.setReturnValue(Biome.Precipitation.SNOW);
        else if (now == Biome.Precipitation.NONE) cir.setReturnValue(Biome.Precipitation.RAIN);
    }
}
