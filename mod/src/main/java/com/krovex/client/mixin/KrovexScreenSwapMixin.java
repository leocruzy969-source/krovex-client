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
        // setScreen(null) outside a world makes vanilla build its own TitleScreen further down in this method (after
        // this hook), e.g. "Cancel" on Create World when there are no worlds: hand it the title screen here instead, so
        // the Krovex one is shown (KxSwap leaves it vanilla when Custom menu is off)
        if (screen == null && ((MinecraftClient) (Object) this).world == null) {
            screen = new net.minecraft.client.gui.screen.TitleScreen();
        }
        return KxSwap.swap(screen);
    }
}
