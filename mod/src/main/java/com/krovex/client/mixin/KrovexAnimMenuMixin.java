package com.krovex.client.mixin;

import com.krovex.client.features.ScreenAnims;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Screen Animations: a menu with slots while it opens. Its background (method_25420, after the game's own darkening) and
 * its contents (method_71085) are drawn through the same matrix; the mouse, the carried item and tooltips are not.
 */
@Mixin(HandledScreen.class)
abstract class KrovexAnimMenuMixin {
    @WrapMethod(method = "method_25420", remap = false, require = 0)
    private void krovexAnimBackground(DrawContext c, int mouseX, int mouseY, float delta, Operation<Void> original) {
        ScreenAnims.menuFrame();
        try {
            original.call(c, mouseX, mouseY, delta);
        } finally {
            ScreenAnims.menuOff(c);
        }
    }

    @Inject(method = "method_25420", remap = false, require = 0, at = @At(value = "INVOKE", remap = false, shift = At.Shift.AFTER,
            target = "Lnet/minecraft/class_437;method_25420(Lnet/minecraft/class_332;IIF)V"))
    private void krovexAnimBegin(DrawContext c, int mouseX, int mouseY, float delta, CallbackInfo ci) {
        try {
            ScreenAnims.menuBackground((HandledScreen<?>) (Object) this, c);
        } catch (RuntimeException ignored) { }
    }

    @WrapMethod(method = "method_71085", remap = false, require = 0)
    private void krovexAnimMain(DrawContext c, int mouseX, int mouseY, float delta, Operation<Void> original) {
        if (!ScreenAnims.menuOn(c)) { original.call(c, mouseX, mouseY, delta); return; }
        try {
            original.call(c, mouseX, mouseY, delta);
        } finally {
            ScreenAnims.menuOff(c);
        }
    }
}
