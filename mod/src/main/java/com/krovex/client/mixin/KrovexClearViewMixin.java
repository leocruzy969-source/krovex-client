package com.krovex.client.mixin;

import com.krovex.client.features.Features;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.hud.InGameHud;
import net.minecraft.entity.Entity;
import net.minecraft.util.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Clear View: hides the pictures the game lays over your screen. Only pictures are skipped; the effects themselves
 * (frost damage, nausea, the portal trip) work as always.
 * method_31977 = InGameHud.renderOverlay(DrawContext, Identifier, float): the carved pumpkin (any worn item with a camera
 * overlay) and the powder snow frost; method_1746 = renderPortalOverlay; method_61980 = renderNauseaOverlay (the green
 * tint); method_32598 = renderSpyglassOverlay; method_1735 = renderVignetteOverlay.
 */
@Mixin(InGameHud.class)
abstract class KrovexClearViewMixin {
    private static final String ID = "clear-view";

    @Inject(method = "method_31977", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void krovexClearOverlay(DrawContext context, Identifier texture, float opacity, CallbackInfo ci) {
        if (!Features.on(ID) || texture == null) return;
        boolean frost = texture.getPath().contains("powder_snow");
        if (Features.flag(ID, frost ? "frost" : "pumpkin", true)) ci.cancel();
    }

    @Inject(method = "method_1746", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void krovexClearPortal(DrawContext context, float strength, CallbackInfo ci) {
        if (Features.on(ID) && Features.flag(ID, "portal", true)) ci.cancel();
    }

    @Inject(method = "method_61980", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void krovexClearNausea(DrawContext context, float strength, CallbackInfo ci) {
        if (Features.on(ID) && Features.flag(ID, "nausea", true)) ci.cancel();
    }

    @Inject(method = "method_32598", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void krovexClearSpyglass(DrawContext context, float scale, CallbackInfo ci) {
        if (Features.on(ID) && Features.flag(ID, "spyglass", false)) ci.cancel();
    }

    @Inject(method = "method_1735", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void krovexClearVignette(DrawContext context, Entity entity, CallbackInfo ci) {
        if (Features.on(ID) && Features.flag(ID, "vignette", false)) ci.cancel();
    }
}
