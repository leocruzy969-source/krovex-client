package com.krovex.client.mixin;

import com.krovex.client.features.ItemNames;
import com.krovex.client.features.ItemPhysics;
import net.minecraft.client.render.entity.state.ItemEntityRenderState;
import net.minecraft.text.Text;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/** Item Physics and Dropped Item Names: the dropped item's pose and label travel with its render state. */
@Mixin(ItemEntityRenderState.class)
abstract class KrovexItemStateMixin implements ItemPhysics.Pose, ItemNames.Label {
    @Unique private boolean krovexActive;
    @Unique private float krovexAngle, krovexRest;
    @Unique private Text krovexLabel;

    @Override
    public void krovex$pose(boolean active, float angle, float rest) {
        krovexActive = active;
        krovexAngle = angle;
        krovexRest = rest;
    }

    @Override public boolean krovex$active() { return krovexActive; }
    @Override public float krovex$angle() { return krovexAngle; }
    @Override public float krovex$rest() { return krovexRest; }

    @Override public void krovex$label(Text label) { krovexLabel = label; }
    @Override public Text krovex$label() { return krovexLabel; }
}
