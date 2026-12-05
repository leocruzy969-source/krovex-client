package com.krovex.client.mixin;

import net.minecraft.client.util.Window;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Calls Window.updateWindowRegion (method_4479) so a Borderless switch applies at once while in fullscreen. */
@Mixin(Window.class)
public interface WindowRegionAccess {
    @Invoker(value = "method_4479", remap = false) void krovex$updateWindowRegion();
}
