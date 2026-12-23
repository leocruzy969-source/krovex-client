package com.krovex.client.mixin;

import com.krovex.client.features.FriendHighlight;
import com.krovex.client.features.KrovexBadge;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.client.gui.hud.PlayerListHud;
import net.minecraft.client.network.PlayerListEntry;
import net.minecraft.text.Text;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.UUID;

/**
 * Friend star and Krovex Badge in the Tab list: "star K name", each with its own switch. method_1918 = PlayerListHud.getPlayerName(entry);
 * the list measures its columns with this text, so they are wide enough.
 */
@Mixin(value = PlayerListHud.class, priority = 2600)
abstract class KrovexFriendTabMixin {
    @ModifyReturnValue(method = "method_1918", at = @At("RETURN"), remap = false, require = 0)
    private Text krovexFriendTab(Text shown, PlayerListEntry entry) {
        try {
            UUID id = entry.getProfile().id();
            if (KrovexBadge.tab(id)) shown = KrovexBadge.mark(shown);
            if (FriendHighlight.isFriend(id)) shown = FriendHighlight.mark(shown);
        } catch (RuntimeException ignored) { }
        return shown;
    }
}
