package com.krovex.client.mixin;

import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.screen.slot.Slot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Read access to where a container screen is and which slot the mouse is on (Inventory Tools). */
@Mixin(HandledScreen.class)
public interface HandledScreenAccess {
    @Accessor(value = "field_2776", remap = false)
    int krovex$x();

    @Accessor(value = "field_2800", remap = false)
    int krovex$y();

    @Accessor(value = "field_2792", remap = false)
    int krovex$backgroundWidth();

    @Accessor(value = "field_2779", remap = false)
    int krovex$backgroundHeight();

    @Accessor(value = "field_2787", remap = false)
    Slot krovex$focusedSlot();
}
