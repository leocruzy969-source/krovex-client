package com.krovex.client.mixin;

import net.minecraft.client.render.item.ItemRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Read access to the parts of an item that is about to be drawn, for Mace Colours. */
@Mixin(ItemRenderState.class)
public interface ItemRenderStateAccess {
    @Accessor(value = "field_55339", remap = false)
    int krovex$layerCount();                         // layerCount

    @Accessor(value = "field_55340", remap = false)
    ItemRenderState.LayerRenderState[] krovex$layers();   // layers
}
