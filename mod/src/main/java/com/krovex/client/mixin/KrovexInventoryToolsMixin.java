package com.krovex.client.mixin;

import com.krovex.client.features.InventoryTools;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.client.input.KeyInput;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Inventory Tools in HandledScreen: drawSlots(DrawContext, int, int) = method_64508 (container coordinates: pictures
 * under and over the items), renderMain(DrawContext, int, int, float) = method_71085 (the search box, under the item on
 * the cursor and under tooltips), keyPressed(KeyInput) = method_25404 (only reached when no text box took the key).
 */
@Mixin(HandledScreen.class)
abstract class KrovexInventoryToolsMixin {
    @Inject(method = "method_64508", at = @At("HEAD"), remap = false, require = 0)
    private void krovexUnderSlots(DrawContext context, int mouseX, int mouseY, CallbackInfo ci) {
        InventoryTools.underSlots((HandledScreen<?>) (Object) this, context);
    }

    @Inject(method = "method_64508", at = @At("TAIL"), remap = false, require = 0)
    private void krovexOverSlots(DrawContext context, int mouseX, int mouseY, CallbackInfo ci) {
        InventoryTools.overSlots((HandledScreen<?>) (Object) this, context);
    }

    @Inject(method = "method_71085", at = @At("TAIL"), remap = false, require = 0)
    private void krovexSearchBox(DrawContext context, int mouseX, int mouseY, float delta, CallbackInfo ci) {
        InventoryTools.drawSearch((HandledScreen<?>) (Object) this, context, mouseX, mouseY);
    }

    @Inject(method = "method_25404", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void krovexInventoryKey(KeyInput input, CallbackInfoReturnable<Boolean> cir) {
        if (InventoryTools.screenKey((HandledScreen<?>) (Object) this, input)) cir.setReturnValue(true);
    }
}
