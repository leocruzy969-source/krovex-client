package com.krovex.client.mixin;

import com.krovex.client.features.ScreenAnims;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.hud.InGameHud;
import net.minecraft.client.render.RenderTickCounter;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.scoreboard.ScoreboardObjective;
import net.minecraft.util.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Screen Animations on the HUD: the hotbar's selection box and chosen item, the hearts and the scoreboard. Applied after
 * KrovexHotbarMixin (priority), so its matrix is around the Custom Hotbar's box as well as around the vanilla one.
 */
@Mixin(value = InGameHud.class, priority = 1500)
abstract class KrovexAnimHudMixin {
    @WrapOperation(method = "method_1759", remap = false, require = 0, at = @At(value = "INVOKE", remap = false,
            target = "Lnet/minecraft/class_332;method_52706(Lcom/mojang/blaze3d/pipeline/RenderPipeline;Lnet/minecraft/class_2960;IIII)V"))
    private void krovexAnimBox(DrawContext c, RenderPipeline pipeline, Identifier sprite, int x, int y, int w, int h, Operation<Void> original) {
        if (!ScreenAnims.box(c, sprite, x, y, w, h, () -> original.call(c, pipeline, sprite, x, y, w, h)))
            original.call(c, pipeline, sprite, x, y, w, h);
    }

    // renderHotbarItem(context, x, y, tickCounter, player, stack, seed)
    @WrapMethod(method = "method_1762", remap = false, require = 0)
    private void krovexAnimItem(DrawContext c, int x, int y, RenderTickCounter ticks, PlayerEntity player, ItemStack stack, int seed,
                                Operation<Void> original) {
        if (!ScreenAnims.hotbarItem(c, x, y, seed)) { original.call(c, x, y, ticks, player, stack, seed); return; }
        try {
            original.call(c, x, y, ticks, player, stack, seed);
        } finally {
            ScreenAnims.boxOff(c);
        }
    }

    // renderHealthBar(context, player, x, y, lines, regenerating, maxHealth, health now, health before, absorption, blinking)
    @Inject(method = "method_37298", at = @At("HEAD"), remap = false, require = 0)
    private void krovexAnimHealth(DrawContext c, PlayerEntity player, int x, int y, int lines, int regen, float max, int now, int before,
                                  int absorption, boolean blinking, CallbackInfo ci) {
        ScreenAnims.hearts(player, x, now + absorption);
    }

    // drawHeart
    @WrapOperation(method = "method_37299", remap = false, require = 0, at = @At(value = "INVOKE", remap = false,
            target = "Lnet/minecraft/class_332;method_52706(Lcom/mojang/blaze3d/pipeline/RenderPipeline;Lnet/minecraft/class_2960;IIII)V"))
    private void krovexAnimHeart(DrawContext c, RenderPipeline pipeline, Identifier sprite, int x, int y, int w, int h, Operation<Void> original) {
        if (!ScreenAnims.heart(c, x, y)) { original.call(c, pipeline, sprite, x, y, w, h); return; }
        try {
            original.call(c, pipeline, sprite, x, y, w, h);
        } finally {
            ScreenAnims.boxOff(c);
        }
    }

    // the scoreboard at the side
    @WrapMethod(method = "method_1757", remap = false, require = 0)
    private void krovexAnimBoard(DrawContext c, ScoreboardObjective objective, Operation<Void> original) {
        if (!ScreenAnims.board(c)) { original.call(c, objective); return; }
        try {
            original.call(c, objective);
        } finally {
            ScreenAnims.listOff(c);
        }
    }
}
