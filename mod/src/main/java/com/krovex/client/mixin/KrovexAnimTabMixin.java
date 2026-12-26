package com.krovex.client.mixin;

import com.krovex.client.features.ScreenAnims;
import com.krovex.client.hud.TabList;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.hud.PlayerListHud;
import net.minecraft.scoreboard.Scoreboard;
import net.minecraft.scoreboard.ScoreboardObjective;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Screen Animations: the Tab list coming in, and the Krovex look of the list (hud/TabList). setVisible(false) runs in every frame without the key held. */
@Mixin(PlayerListHud.class)
abstract class KrovexAnimTabMixin {
    @Unique private float krovex$tabT;
    @Unique private long krovex$tabSeen;

    @Inject(method = "method_1921", at = @At("HEAD"), remap = false, require = 0)
    private void krovexAnimTabShown(boolean visible, CallbackInfo ci) {
        if (!visible) krovex$tabT = 0;
    }

    @WrapMethod(method = "method_1919", remap = false, require = 0)
    private void krovexAnimTab(DrawContext c, int width, Scoreboard scoreboard, ScoreboardObjective objective, Operation<Void> original) {
        if (krovex$tabT > 0) krovex$tabT = ScreenAnims.tabStep(krovex$tabT, krovex$tabSeen);
        krovex$tabSeen = System.nanoTime();
        boolean moved = ScreenAnims.tab(c, krovex$tabT);
        if (krovex$tabT <= 0) krovex$tabT = 1e-4f;
        try {
            // Better Tab List, look "Krovex"; here and not in a wrapper of its own, so the motion is always around it
            if (!TabList.draw((PlayerListHud) (Object) this, c, width, scoreboard, objective)) original.call(c, width, scoreboard, objective);
        } finally {
            if (moved) ScreenAnims.listOff(c);
        }
    }
}
