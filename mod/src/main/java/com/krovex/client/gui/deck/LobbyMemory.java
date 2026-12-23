package com.krovex.client.gui.deck;

import com.krovex.client.sky.SkyPreviews;
import net.minecraft.client.MinecraftClient;

/** The pictures of the lobby pages and panels, in one place to let them go. */
public final class LobbyMemory {
    private LobbyMemory() {}

    /** The lobby is left (a world was joined, another title look was picked). Render thread. */
    public static void drop() {
        LobbyPics.forgetAll("");
        SkyPreviews.dropPixels();
        if (MinecraftClient.getInstance().world != null) DeckGfx.release();        // else a menu is still drawn, and it lets go of what it does not use
    }
}
