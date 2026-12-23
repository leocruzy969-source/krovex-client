package com.krovex.client.lobby;

import java.io.IOException;
import java.io.InputStream;
import net.minecraft.client.MinecraftClient;
import net.minecraft.util.Identifier;

/**
 * The files of the resource packs in use. Everything that reads block pictures or models asks this, so it also runs outside
 * the game (a Shot gives the Minecraft jar). Any thread.
 */
public interface LobbyFiles {
    /** {@code path} below assets/{@code namespace}/, like "textures/block/stone.png"; null when no pack has it. The caller closes it. */
    InputStream open(String namespace, String path) throws IOException;

    /** The packs the player uses now. */
    LobbyFiles GAME = (namespace, path) -> {
        Identifier id = Identifier.tryParse(namespace, path);
        var found = id == null ? java.util.Optional.<net.minecraft.resource.Resource>empty() : MinecraftClient.getInstance().getResourceManager().getResource(id);
        return found.isEmpty() ? null : found.get().getInputStream();
    };
}
