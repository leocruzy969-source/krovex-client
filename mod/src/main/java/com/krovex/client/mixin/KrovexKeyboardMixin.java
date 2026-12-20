package com.krovex.client.mixin;

import com.krovex.client.features.InventoryTools;
import com.krovex.client.gui.deck.DeckPalette;
import net.minecraft.client.Keyboard;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.input.CharInput;
import net.minecraft.client.input.KeyInput;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Keys that must be taken before anything else sees them: Ctrl + the "Search everything" key (so nothing else bound to
 * that key fires) and typing in Inventory Tools' search box (so E, Q and the number keys stay letters).
 * Keyboard.onKey(long, int, KeyInput) = method_1466, onChar(long, CharInput) = method_1457.
 */
@Mixin(Keyboard.class)
abstract class KrovexKeyboardMixin {
    @Inject(method = "method_1466", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void krovexKey(long window, int action, KeyInput input, CallbackInfo ci) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (window != mc.getWindow().getHandle()) return;
        if (DeckPalette.globalKey(mc, action, input) || InventoryTools.searchKey(mc, action, input)) {
            mc.getInactivityFpsLimiter().onInput();
            ci.cancel();
        }
    }

    @Inject(method = "method_1457", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void krovexChar(long window, CharInput input, CallbackInfo ci) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (window == mc.getWindow().getHandle() && InventoryTools.searchChar(mc, input)) ci.cancel();
    }
}
