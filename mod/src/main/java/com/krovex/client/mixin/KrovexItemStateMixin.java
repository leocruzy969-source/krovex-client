package com.krovex.client.mixin;

import com.krovex.client.features.ItemPhysics;
import net.minecraft.client.render.entity.state.ItemEntityRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/** Item Physics: the dropped item's pose travels with its render state. */
@Mixin(ItemEntityRenderState.class)
abstract class KrovexItemStateMixin implements ItemPhysics.Pose {
    @Unique private boolean krovexActive;
    @Unique private float krovexAngle, krovexRest;

    @Override
    public void krovex$pose(boolean active, float angle, float rest) {
        krovexActive = active;
        krovexAngle = angle;
        krovexRest = rest;
    }

    @Override public boolean krovex$active() { return krovexActive; }
    @Override public float krovex$angle() { return krovexAngle; }
    @Override public float krovex$rest() { return krovexRest; }
}
