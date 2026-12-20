package com.krovex.client.visuals;

import com.krovex.client.features.Features;
import net.fabricmc.fabric.api.resource.ResourceManagerHelper;
import net.fabricmc.fabric.api.resource.ResourcePackActivationType;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.resource.ResourcePackProfile;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

import java.util.ArrayList;

/**
 * Small Held Items: the "Small Held Items" resource pack (item model display overrides) ships inside the mod jar under
 * {@code resourcepacks/small_held_items} and is registered as a Fabric built-in pack. The module switch decides whether
 * that pack is in the game's enabled-pack list; when the two disagree this class enables or disables the pack the same way
 * the Resource Packs screen does (ResourcePackManager.setEnabledProfiles + GameOptions.refreshResourcePacks, which writes
 * options.txt and runs the game's normal resource reload only when the list actually changed).
 */
public final class SmallHeldItems {
    public static final String ID = "small-held-items";
    private static final Identifier PACK = Identifier.of("krovex-client", "small_held_items");
    private static long lastChange;
    private static boolean lastWant;
    private static int tries;                                          // reloads tried for the current switch position

    private SmallHeldItems() {}

    public static void register() {
        FabricLoader.getInstance().getModContainer("krovex-client").ifPresent(container ->
                ResourceManagerHelper.registerBuiltinResourcePack(PACK, container, Text.literal("Krovex: Small Held Items"),
                        ResourcePackActivationType.NORMAL));
    }

    /** The registered pack's profile (Fabric names built-in packs after the registered id), or null if it is not known (yet). */
    private static ResourcePackProfile profile(MinecraftClient client) {
        for (ResourcePackProfile p : client.getResourcePackManager().getProfiles()) {
            String id = p.getId();
            if (id.endsWith("small_held_items") && id.contains("krovex-client")) return p;
        }
        return null;
    }

    /** True when the pack is really in the game, so held items are already small. */
    public static boolean loaded() {
        MinecraftClient client = MinecraftClient.getInstance();
        ResourcePackProfile profile = profile(client);
        return profile != null && client.getResourcePackManager().getEnabledIds().contains(profile.getId());
    }

    /** Called every client tick: brings the pack list in line with the module switch. */
    public static void tick(MinecraftClient client) {
        if (client.getOverlay() != null) return;                       // a resource reload / the loading screen is running
        // never while joining a world: a reload pauses singleplayer, and a paused game never finishes the join
        if (client.currentScreen instanceof net.minecraft.client.gui.screen.world.LevelLoadingScreen
                || (client.getNetworkHandler() != null && !client.getNetworkHandler().isLoaded())) return;
        long now = System.currentTimeMillis();
        if (now - lastChange < 2000) return;                           // never chain reloads
        ResourcePackProfile profile = profile(client);
        if (profile == null) return;
        var manager = client.getResourcePackManager();
        var enabled = new ArrayList<>(manager.getEnabledIds());
        boolean has = enabled.contains(profile.getId());
        boolean want = Features.on(ID);
        if (want != lastWant) { lastWant = want; tries = 0; }
        if (want == has) {
            if (now - lastChange > 60_000) tries = 0;                  // it took and stayed: later changes get their own tries
            return;
        }
        if (tries >= 3) return;                                        // the pack never took: stop, no endless reload loop
        tries++;
        lastChange = now;
        if (want) enabled.add(profile.getId());                        // last = highest priority
        else enabled.remove(profile.getId());
        manager.setEnabledProfiles(enabled);
        client.options.refreshResourcePacks(manager);                  // saves options.txt and reloads resources (the normal pack-change path)
    }
}
