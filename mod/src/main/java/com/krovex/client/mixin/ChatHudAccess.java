package com.krovex.client.mixin;

import net.minecraft.client.gui.hud.ChatHud;
import net.minecraft.client.gui.hud.ChatHudLine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.List;

/** Read access to the chat's wrapped lines and scroll, for Better Chat's right-click copy. */
@Mixin(ChatHud.class)
public interface ChatHudAccess {
    @Accessor(value = "field_2064", remap = false)
    List<ChatHudLine.Visible> krovex$visible();      // visibleMessages (newest first)

    @Accessor(value = "field_2066", remap = false)
    int krovex$scrolled();                           // scrolledLines
}
