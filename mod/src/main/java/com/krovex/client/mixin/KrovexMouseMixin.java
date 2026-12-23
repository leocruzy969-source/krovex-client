package com.krovex.client.mixin;
import com.krovex.client.features.Zoom;
import com.krovex.client.hud.KrovexHudOverlay;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.Mouse;
import net.minecraft.client.input.MouseInput;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Mouse.class)
abstract class KrovexMouseMixin {
    @Shadow(remap = false) private double field_1789;   // cursorDeltaX
    @Shadow(remap = false) private double field_1787;   // cursorDeltaY

    @Inject(method="method_1601", at=@At("HEAD"), remap=false)
    private void recordKrovexClick(long window, MouseInput input, int action, CallbackInfo ci) {
        var client = MinecraftClient.getInstance();
        if (action == 1 && client.player != null && client.currentScreen == null
                && (KrovexHudOverlay.enabled("cps-counter") || KrovexHudOverlay.enabled("keystrokes")))      // both show clicks per second
            KrovexHudOverlay.recordClick(input.button());
    }

    // method_1606 = updateMouse(double): slower turning while zoomed
    @Inject(method = "method_1606", at = @At("HEAD"), remap = false, require = 0)
    private void krovexZoomSensitivity(double timeDelta, CallbackInfo ci) {
        double k = Zoom.sensitivity();
        if (k < 1) { field_1789 *= k; field_1787 *= k; }
    }

    // method_1598 = onMouseScroll(long, double, double): the wheel zooms while the zoom key is held
    @Inject(method = "method_1598", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void krovexZoomScroll(long window, double horizontal, double vertical, CallbackInfo ci) {
        if (Zoom.scroll(vertical)) ci.cancel();
    }
}
