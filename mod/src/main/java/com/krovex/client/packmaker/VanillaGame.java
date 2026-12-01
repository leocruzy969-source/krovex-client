package com.krovex.client.packmaker;

import net.minecraft.client.MinecraftClient;
import net.minecraft.resource.ResourcePack;
import net.minecraft.resource.ResourcePackProfile;
import net.minecraft.resource.ResourceType;

import java.io.IOException;
import java.util.concurrent.CompletableFuture;

/**
 * Reads the textures the Pack Maker needs from the game's built-in "vanilla" pack, straight from the
 * ResourcePackManager's profile (never the merged resource manager, so the player's enabled packs do not leak in).
 * Loaded once, off the render thread, and kept for the session.
 */
public final class VanillaGame {
    private VanillaGame() {}

    private static CompletableFuture<Vanilla> loading;

    /** The textures (loading starts on the first call). */
    public static synchronized CompletableFuture<Vanilla> get() {
        if (loading == null || loading.isCompletedExceptionally()) loading = CompletableFuture.supplyAsync(VanillaGame::load, r -> {
            Thread t = new Thread(r, "krovex-pack-maker-textures");
            t.setDaemon(true);
            t.start();
        });
        return loading;
    }

    private static Vanilla load() {
        Vanilla v = new Vanilla();
        ResourcePackProfile profile = MinecraftClient.getInstance().getResourcePackManager().getProfile("vanilla");
        if (profile == null) throw new IllegalStateException("The game's own textures were not found.");
        try (ResourcePack pack = profile.createResourcePack()) {
            String pre = "textures/";
            pack.findResources(ResourceType.CLIENT_RESOURCES, "minecraft", "textures", (id, supplier) -> {
                String p = id.getPath();
                if (!p.startsWith(pre)) return;
                v.offer(p.substring(pre.length()), () -> {
                    try { return supplier.get(); } catch (IOException e) { return null; }
                });
            });
        }
        if (v.size() == 0) throw new IllegalStateException("The game's own textures could not be read.");
        return v;
    }
}
