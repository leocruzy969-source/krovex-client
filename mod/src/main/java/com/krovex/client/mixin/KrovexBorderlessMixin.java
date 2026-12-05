package com.krovex.client.mixin;

import com.krovex.client.features.Borderless;
import net.minecraft.client.util.Monitor;
import net.minecraft.client.util.VideoMode;
import net.minecraft.client.util.Window;
import org.lwjgl.glfw.GLFW;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Borderless fullscreen: instead of Minecraft's exclusive fullscreen (glfwSetWindowMonitor with a monitor), the window
 * stays a normal window without a frame, covering the whole monitor. Overlays (Medal, Xbox Game Bar, Discord) and the
 * mouse cursor behave like in windowed mode. method_4479 = Window.updateWindowRegion(); fields: field_5191 fullscreen,
 * field_5187 handle, field_5175/5185/5174/5184 windowedX/Y/Width/Height, field_5183/5198/5182/5197 x/y/width/height.
 */
@Mixin(Window.class)
abstract class KrovexBorderlessMixin {
    @Shadow(remap = false) private boolean field_5191;
    @Shadow(remap = false) private long field_5187;
    @Shadow(remap = false) private int field_5175;
    @Shadow(remap = false) private int field_5185;
    @Shadow(remap = false) private int field_5174;
    @Shadow(remap = false) private int field_5184;
    @Shadow(remap = false) private int field_5183;
    @Shadow(remap = false) private int field_5198;
    @Shadow(remap = false) private int field_5182;
    @Shadow(remap = false) private int field_5197;

    @Inject(method = "method_4479", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void krovexBorderless(CallbackInfo ci) {
        long handle = field_5187;
        if (field_5191 && Borderless.enabled()) {
            Monitor monitor = ((Window) (Object) this).getMonitor();
            if (monitor == null) return;                                   // vanilla logs and falls back
            VideoMode mode = monitor.getCurrentVideoMode();
            boolean exclusive = GLFW.glfwGetWindowMonitor(handle) != 0;
            if (!exclusive && !Borderless.active) {                      // remember the windowed size to go back to
                field_5175 = field_5183; field_5185 = field_5198; field_5174 = field_5182; field_5184 = field_5197;
            }
            int mx = monitor.getViewportX(), my = monitor.getViewportY(), w = mode.getWidth(), h = mode.getHeight();
            GLFW.glfwSetWindowAttrib(handle, GLFW.GLFW_DECORATED, GLFW.GLFW_FALSE);
            // One pixel taller than the monitor: a window that covers the monitor EXACTLY is switched by Windows to its
            // fullscreen presentation (independent flip / overlay planes), where on some graphics drivers the mouse
            // pointer is not drawn in menus. The extra row is below the screen edge, so nothing visible changes.
            GLFW.glfwSetWindowMonitor(handle, 0L, mx, my, w, h + 1, GLFW.GLFW_DONT_CARE);
            field_5183 = mx; field_5198 = my; field_5182 = w; field_5197 = h + 1;
            Borderless.active = true;
            ci.cancel();
            return;
        }
        if (Borderless.active) {                                         // back to a normal framed window (vanilla then sizes it)
            GLFW.glfwSetWindowAttrib(handle, GLFW.GLFW_DECORATED, GLFW.GLFW_TRUE);
            Borderless.active = false;
        }
    }
}
