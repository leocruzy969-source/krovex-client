package com.krovex.client.mixin;

import com.krovex.client.gui.kx.screens.KxSwap;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Custom menu: the screen the game is about to open is swapped for its Krovex version when Custom menu is on. */
@Mixin(MinecraftClient.class)
abstract class KrovexScreenSwapMixin {
    // method_1507 = MinecraftClient.setScreen(Screen)
    @ModifyVariable(method = "method_1507", at = @At("HEAD"), argsOnly = true, ordinal = 0, remap = false, require = 0)
    private Screen krovexSwapScreen(Screen screen) {
        return KxSwap.swap(screen);
    }
}
