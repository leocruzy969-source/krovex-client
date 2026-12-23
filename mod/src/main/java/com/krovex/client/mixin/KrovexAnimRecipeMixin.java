package com.krovex.client.mixin;

import com.krovex.client.features.ScreenAnims;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.ingame.RecipeBookScreen;
import net.minecraft.client.gui.screen.recipebook.RecipeBookWidget;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Screen Animations: the recipe book opens together with the menu next to it. */
@Mixin(RecipeBookScreen.class)
abstract class KrovexAnimRecipeMixin {
    @WrapOperation(method = "method_25394", remap = false, require = 0, at = @At(value = "INVOKE", remap = false,
            target = "Lnet/minecraft/class_507;method_25394(Lnet/minecraft/class_332;IIF)V"))
    private void krovexAnimBook(RecipeBookWidget book, DrawContext c, int mouseX, int mouseY, float delta, Operation<Void> original) {
        if (!ScreenAnims.menuOn(c)) { original.call(book, c, mouseX, mouseY, delta); return; }
        try {
            original.call(book, c, mouseX, mouseY, delta);
        } finally {
            ScreenAnims.menuOff(c);
        }
    }
}
