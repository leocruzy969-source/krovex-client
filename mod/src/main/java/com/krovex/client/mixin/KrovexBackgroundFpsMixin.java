package com.krovex.client.mixin;

import com.krovex.client.features.Features;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.InactivityFpsLimiter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Background FPS Limit: a low frame-rate cap while the window is not focused, normal cap again the moment it is. */
@Mixin(InactivityFpsLimiter.class)
abstract class KrovexBackgroundFpsMixin {
    // method_61937 = InactivityFpsLimiter.update(): the frame-rate cap for this frame
    @Inject(method = "method_61937", at = @At("RETURN"), cancellable = true, remap = false, require = 0)
    private void krovexBackgroundCap(CallbackInfoReturnable<Integer> cir) {
        MinecraftClient mc = MinecraftClient.getInstance();
        // never while a world is loading: the loading screen only closes once the chunk you stand in has been built,
        // uploaded and faded in, which happens per frame (at 1-15 fps an alt-tab made joining take up to vanilla's 30 s)
        // (connecting and switching servers count too: those steps also move once per frame)
        if (mc.currentScreen instanceof net.minecraft.client.gui.screen.world.LevelLoadingScreen
                || mc.currentScreen instanceof net.minecraft.client.gui.screen.multiplayer.ConnectScreen
                || mc.currentScreen instanceof net.minecraft.client.gui.screen.ReconfiguringScreen
                || (mc.getNetworkHandler() != null && !mc.getNetworkHandler().isLoaded())) return;
        if (Features.limitInBackground() && !mc.isWindowFocused()) {
            cir.setReturnValue(Math.min(cir.getReturnValueI(), Features.backgroundFps()));
        }
    }
}