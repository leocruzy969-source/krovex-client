package com.krovex.client.mixin;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.hud.PlayerListHud;
import net.minecraft.client.network.PlayerListEntry;
import net.minecraft.text.Text;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

import java.util.List;
import java.util.UUID;

/**
 * What the Krovex look of the Tab list takes from the game's own list (hud/TabList). method_48213 = collectPlayerEntries
 * (sorted, at most 80), method_1923 = renderLatencyIcon, method_45590 = renderHearts, field_2153 / field_2154 = header / footer.
 */
@Mixin(PlayerListHud.class)
public interface KrovexTabAccess {
    @Accessor(value = "field_2153", remap = false)
    Text krovex$header();

    @Accessor(value = "field_2154", remap = false)
    Text krovex$footer();

    @Invoker(value = "method_48213", remap = false)
    List<PlayerListEntry> krovex$entries();

    @Invoker(value = "method_1923", remap = false)
    void krovex$pingIcon(DrawContext context, int width, int x, int y, PlayerListEntry entry);

    @Invoker(value = "method_45590", remap = false)
    void krovex$hearts(int y, int left, int right, UUID player, DrawContext context, int score);
}
