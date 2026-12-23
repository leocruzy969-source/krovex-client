package com.krovex.client.mixin;

import com.krovex.client.features.WeatherChanger;
import com.krovex.client.visuals.StormWeather;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.render.WeatherRendering;
import net.minecraft.client.render.state.WeatherRenderState;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.particle.ParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import net.minecraft.world.biome.Biome;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Weather Changer, what falls: WeatherRendering.getPrecipitationAt(World, BlockPos) = method_62317 decides rain, snow
 * or nothing per column from the biome. "Snow" makes it snow everywhere; "Rain" / "Thunder" also rain in dry biomes
 * (cold biomes keep their snow). Columns in chunks that are not loaded stay empty, as in vanilla.
 * <p>
 * Storm Shader, falling weather: while the storm's own rain, snow or pictures fall, the game's sheets of rain and snow
 * (buildPrecipitationPieces = method_62315) and its rain splashes (in addParticlesAndSound = method_62319) step aside, so
 * nothing looks doubled. The sound of the rain stays.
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

    @Inject(method = "method_62315", at = @At("RETURN"), remap = false, require = 0)
    private void krovexStormInstead(World world, int ticks, float tickProgress, Vec3d eye, WeatherRenderState state, CallbackInfo ci) {
        float ours = StormWeather.hidesVanilla();
        if (ours <= 0) return;
        state.intensity *= 1 - ours;
        if (ours < 1) return;
        state.rainPieces.clear();
        state.snowPieces.clear();
    }

    @WrapOperation(method = "method_62319", at = @At(value = "INVOKE", target = "Lnet/minecraft/class_638;method_8406(Lnet/minecraft/class_2394;DDDDDD)V", remap = false), remap = false, require = 0)
    private void krovexStormSplashes(ClientWorld world, ParticleEffect effect, double x, double y, double z, double vx, double vy, double vz, Operation<Void> original) {
        if (effect.getType() == ParticleTypes.RAIN && StormWeather.hidesVanilla() > .5f) return;
        original.call(world, effect, x, y, z, vx, vy, vz);
    }
}
