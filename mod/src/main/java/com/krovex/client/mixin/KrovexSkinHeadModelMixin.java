package com.krovex.client.mixin;

import com.krovex.client.features.skin3d.SkinHeads;
import net.minecraft.client.model.ModelPart;
import net.minecraft.client.render.block.entity.SkullBlockEntityModel;
import net.minecraft.client.render.entity.model.SkullEntityModel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 3D Skin: the flat hat of a player head rests while its blocks are drawn. method_72865 = setAngles, called right before each head is drawn. */
@Mixin(SkullEntityModel.class)
abstract class KrovexSkinHeadModelMixin implements SkinHeads.Hat {
    @Unique private ModelPart krovexHatPart;
    @Unique private boolean krovexLooked, krovexResting;

    @Override
    public ModelPart krovexHat() {
        if (!krovexLooked) {
            krovexLooked = true;
            ModelPart root = ((SkullEntityModel) (Object) this).getRootPart();
            ModelPart head = root.hasChild("head") ? root.getChild("head") : null;
            krovexHatPart = head != null && head.hasChild("hat") ? head.getChild("hat") : null;
        }
        return krovexHatPart;
    }

    @Inject(method = "method_72865", remap = false, require = 0, at = @At("TAIL"))
    private void krovexHatRest(SkullBlockEntityModel.SkullModelState state, CallbackInfo ci) {
        SkinHeads.hooked();
        boolean rest = state instanceof SkinHeads.State;
        if (rest == krovexResting) return;
        ModelPart hat = krovexHat();
        if (hat != null) hat.visible = !rest;
        krovexResting = rest;
    }
}
