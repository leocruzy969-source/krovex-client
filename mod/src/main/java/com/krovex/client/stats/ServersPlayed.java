package com.krovex.client.stats;

import com.krovex.client.KrovexConfigPaths;
import com.krovex.client.config.ConfigFiles;
import com.krovex.client.features.ServerNotes;
import com.krovex.theme.json.Json;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.network.ServerInfo;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * When each server was last joined, for the lobby's "recent" lists (Minecraft only remembers this for worlds). Kept on this PC
 * in {@code config/krovex-client/servers-played.json}: address to time.
 */
public final class ServersPlayed {
    private ServersPlayed() {}

    private static final int KEEP = 60;
    private static Map<String, Long> times;
    private static boolean registered;

    private static Path file() { return KrovexConfigPaths.configDir().resolve("servers-played.json"); }

    /** Starts remembering; calling it again does nothing. */
    public static synchronized void register() {
        if (registered) return;
        registered = true;
        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> client.execute(() -> {
            ServerInfo s = client.getCurrentServerEntry();
            if (s != null && !s.isLocal() && !s.isRealm() && s.address != null && !com.krovex.client.features.FriendWorld.is(s.address)) joined(s.address, System.currentTimeMillis());
        }));
    }

    private static synchronized Map<String, Long> data() {
        if (times != null) return times;
        times = new LinkedHashMap<>();
        try {
            if (Files.exists(file()))
                for (var e : Json.parseObject(ConfigFiles.readText(file())).entrySet())
                    if (e.getValue() instanceof Number n && !e.getKey().isBlank()) times.put(e.getKey(), n.longValue());
        } catch (IOException | RuntimeException e) {
            ConfigFiles.keepBroken(file(), e);
            times = new LinkedHashMap<>();
        }
        return times;
    }

    /** ms since 1970, 0 = never (or before Krovex remembered it). */
    public static synchronized long last(String address) { return data().getOrDefault(ServerNotes.key(address), 0L); }

    static synchronized void joined(String address, long now) {
        String k = ServerNotes.key(address);
        if (k.isEmpty()) return;
        Map<String, Long> d = data();
        d.remove(k);                                   // to the end: the first ones are the oldest
        d.put(k, now);
        while (d.size() > KEEP) d.remove(d.keySet().iterator().next());
        ConfigFiles.save(file(), Json.write(new LinkedHashMap<String, Object>(d), true));
    }
}
