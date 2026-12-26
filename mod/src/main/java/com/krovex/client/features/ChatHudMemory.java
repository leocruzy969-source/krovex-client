package com.krovex.client.features;

import net.minecraft.client.gui.hud.ChatHudLine;

/** What Better Chat asks the game's chat for (KrovexChatMemoryMixin puts it on ChatHud). */
public interface ChatHudMemory {
    /** A copy of everything the chat holds: messages, what you sent, messages waiting to be removed. */
    ChatMemory.Kept krovex$keep();

    /** Puts older messages back under the ones that are there now. */
    void krovex$bring(ChatMemory.Kept kept);

    /** The newest message was just taken out of the list: takes its lines off the screen too. */
    void krovex$dropNewest(ChatHudLine line);
}
