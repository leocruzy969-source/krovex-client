package com.krovex.client.mixin;

import com.krovex.client.features.TierTagger;
import net.minecraft.client.gui.hud.PlayerListHud;
import net.minecraft.client.network.PlayerListEntry;
import net.minecraft.text.Text;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Tier Tagger: the tier next to the names in the Tab list. method_1918 = PlayerListHud.getPlayerName(entry). */
@Mixin(value = PlayerListHud.class, priority = 2500)
abstract class KrovexTierTabMixin {
    @Inject(method = "method_1918", at = @At("RETURN"), cancellable = true, remap = false, require = 0)
    private void krovexTierTab(PlayerListEntry entry, CallbackInfoReturnable<Text> cir) {
        Text shown = cir.getReturnValue(), tagged = TierTagger.tab(shown, entry.getProfile().id(), entry.getProfile().name());
        if (tagged != shown) cir.setReturnValue(tagged);
    }
}
