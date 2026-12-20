package com.krovex.client.mixin;

import com.krovex.client.features.StreamerMode;
import net.minecraft.client.gui.hud.DebugHud;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import java.util.List;

/** Streamer Mode: F3 without your position. method_51745 = DebugHud.drawText(context, lines, left). */
@Mixin(DebugHud.class)
abstract class KrovexDebugTextMixin {
    @ModifyVariable(method = "method_51745", at = @At("HEAD"), argsOnly = true, ordinal = 0, remap = false, require = 0)
    private List<String> krovexHidePosition(List<String> lines) { return StreamerMode.debug(lines); }
}
