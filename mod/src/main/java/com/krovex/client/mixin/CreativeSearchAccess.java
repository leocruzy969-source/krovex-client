package com.krovex.client.mixin;

import net.minecraft.client.gui.screen.ingame.CreativeInventoryScreen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** The creative menu's own search box: visible = its search tab is open. */
@Mixin(CreativeInventoryScreen.class)
public interface CreativeSearchAccess {
    @Accessor(value = "field_2894", remap = false)
    TextFieldWidget krovex$searchBox();
}
