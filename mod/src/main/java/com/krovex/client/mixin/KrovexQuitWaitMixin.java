package com.krovex.client.mixin;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Overlay;
import net.minecraft.client.gui.screen.SplashOverlay;
import net.minecraft.resource.ResourceReload;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Fixes a hard crash (EXCEPTION_ACCESS_VIOLATION in freetype.dll, an hs_err_pid file in the game folder) when the game is
 * closed right after leaving a world: leaving starts a resource reload whose font step loads glyphs on worker threads, and
 * shutting down then freed the fonts while those threads still read them. Before the shutdown (MinecraftClient.stop,
 * intermediary method_1490) this waits for a running reload to finish, at most 15 s, still running the game's own tasks so
 * the reload can complete. Nothing changes when no reload is running.
 */
@Mixin(value = MinecraftClient.class, remap = false)
abstract class KrovexQuitWaitMixin {
    @Inject(method = "method_1490", at = @At("HEAD"), remap = false, require = 0)
    private void krovexWaitForReload(CallbackInfo ci) {
        try {
            MinecraftClient client = (MinecraftClient) (Object) this;
            Overlay overlay = client.getOverlay();
            if (!(overlay instanceof SplashOverlay)) return;
            ResourceReload reload = null;
            for (var f : SplashOverlay.class.getDeclaredFields()) {
                if (!ResourceReload.class.isAssignableFrom(f.getType())) continue;
                f.setAccessible(true);
                reload = (ResourceReload) f.get(overlay);
                break;
            }
            if (reload == null || reload.isComplete()) return;
            long until = System.currentTimeMillis() + 15_000;
            ResourceReload r = reload;
            client.runTasks(() -> r.isComplete() || System.currentTimeMillis() > until);
        } catch (Throwable ignored) {
        }
    }
}
