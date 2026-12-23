package com.krovex.client.mixin;

import com.krovex.client.features.TierTagger;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.client.gui.hud.PlayerListHud;
import net.minecraft.client.network.PlayerListEntry;
import net.minecraft.text.Text;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Tier Tagger: the tier next to the names in the Tab list. method_1918 = PlayerListHud.getPlayerName(entry). It passes the
 * name on instead of answering: an answer ends the method there, and the friend star and Krovex badge come after it.
 */
@Mixin(value = PlayerListHud.class, priority = 2500)
abstract class KrovexTierTabMixin {
    @ModifyReturnValue(method = "method_1918", at = @At("RETURN"), remap = false, require = 0)
    private Text krovexTierTab(Text shown, PlayerListEntry entry) {
        return TierTagger.tab(shown, entry.getProfile().id(), entry.getProfile().name());
    }
}
