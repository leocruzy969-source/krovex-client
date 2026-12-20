package com.krovex.client.mixin;

import com.krovex.client.gui.kx.menu.HudScenes;
import net.minecraft.client.gui.hud.PlayerListHud;
import net.minecraft.client.network.PlayerListEntry;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

/** The preview's own Tab list is filled with sample players. method_48213 = collectPlayerEntries. */
@Mixin(PlayerListHud.class)
abstract class KrovexPreviewTabMixin {
    @Inject(method = "method_48213", at = @At("HEAD"), remap = false, require = 0, cancellable = true)
    private void krovexSamplePlayers(CallbackInfoReturnable<List<PlayerListEntry>> cir) {
        List<PlayerListEntry> sample = HudScenes.samplePlayers((PlayerListHud) (Object) this);
        if (sample != null) cir.setReturnValue(sample);
    }
}
