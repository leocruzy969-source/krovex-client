package com.krovex.client.mixin;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.hud.InGameHud;
import net.minecraft.scoreboard.ScoreboardObjective;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** The settings preview draws the game's own scoreboard sidebar. method_1757 = renderScoreboardSidebar. */
@Mixin(InGameHud.class)
public interface KrovexPreviewAccess {
    @Invoker(value = "method_1757", remap = false)
    void krovex$sidebar(DrawContext context, ScoreboardObjective objective);
}
