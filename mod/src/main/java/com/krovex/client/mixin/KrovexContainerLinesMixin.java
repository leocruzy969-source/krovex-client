package com.krovex.client.mixin;

import com.krovex.client.features.ShulkerPreview;
import net.minecraft.component.ComponentsAccess;
import net.minecraft.component.type.ContainerComponent;
import net.minecraft.item.Item;
import net.minecraft.item.tooltip.TooltipType;
import net.minecraft.text.Text;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.function.Consumer;

/** Shulker Box Preview: leaves out vanilla's "Diamond x3 ... and 5 more" lines (method_57409) while the picture shows them. */
@Mixin(ContainerComponent.class)
abstract class KrovexContainerLinesMixin {
    @Inject(method = "method_57409", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void krovexHideContainerLines(Item.TooltipContext context, Consumer<Text> lines, TooltipType type, ComponentsAccess components, CallbackInfo ci) {
        if (ShulkerPreview.active() && ShulkerPreview.covers((ContainerComponent) (Object) this)) ci.cancel();
    }
}
