package com.krovex.client.stats;

import com.krovex.client.KrovexClientMod;
import com.krovex.client.KrovexConfigPaths;
import com.krovex.client.config.ConfigFiles;
import com.krovex.client.modules.ModuleRegistry;
import com.krovex.theme.json.Json;
import com.krovex.theme.json.SafeFiles;
import net.minecraft.client.MinecraftClient;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * Local play stats for the Profile page (config/krovex-client/stats.json). Counts time while you are in a world: per
 * day, sessions, longest session, singleplayer vs multiplayer, per server NAME and per world name, per time of day, time
 * each module was on, time with each sky, and packs made in the Pack Maker. Nothing else (no chat, coordinates, server
 * addresses or other players; kills and deaths were added at the user's request). Written on a background thread every minute and on exit, never
 * sent anywhere, never in crash reports, share codes or profiles. "Reset stats" deletes only this file.
 */
public final class KxStats {
    private KxStats() {}

    private static final ExecutorService WRITER = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "krovex-stats");
        t.setDaemon(true);
        return t;
    });

    private static Map<String, Object> data;
    private static long lastTick, lastWrite, sessionStart;
    private static boolean inWorld;
    private static double sessionSeconds;
    private static int sessionKills, sessionDeaths;
    private static boolean dirty;

    private static Path file() { return KrovexConfigPaths.configDir().resolve("stats.json"); }

    public static synchronized Map<String, Object> data() {
        if (data == null) {
            data = new LinkedHashMap<>();
            try {
                if (Files.exists(file())) data = Json.parseObject(ConfigFiles.readText(file()));
                // every group holds numbers only; the Profile page counts on it
                for (Object group : data.values()) if (group instanceof Map<?, ?> m) m.values().removeIf(v -> !(v instanceof Number));
            } catch (IOException | RuntimeException e) {   // unreadable file: count from zero, the file itself is kept
                ConfigFiles.keepBroken(file(), e);
                data = new LinkedHashMap<>();
            }
        }
        return data;
    }

    @SuppressWarnings("unchecked")
    static Map<String, Object> map(String key) {
        return (Map<String, Object>) data().compute(key, (k, v) -> v instanceof Map<?, ?> ? v : new LinkedHashMap<String, Object>());
    }

    static double num(Map<String, Object> m, String key) { return m.get(key) instanceof Number n ? n.doubleValue() : 0; }
    private static void add(Map<String, Object> m, String key, double v) { m.put(key, num(m, key) + v); }

    /** Called every client tick (cheap: a few map updates once per second). */
    public static synchronized void tick(MinecraftClient client) {
        long now = System.nanoTime();
        boolean playing = client.world != null && client.player != null;
        if (playing && !inWorld) { inWorld = true; sessionStart = now; sessionSeconds = 0; sessionKills = 0; sessionDeaths = 0; lastTick = now; add(data(), "sessions", 1); dirty = true; }
        if (!playing && inWorld) { endSession(); }
        if (!playing) { lastTick = now; return; }
        double dt = (now - lastTick) / 1e9;
        if (dt < 1) return;
        lastTick = now;
        if (dt > 5) dt = 5;                       // the game was frozen or suspended: don't count the gap
        if (client.isPaused()) return;            // singleplayer pause menu: not playing
        sessionSeconds += dt;
        add(data(), "total", dt);
        add(map("days"), LocalDate.now().toString(), dt);
        int hour = LocalTime.now().getHour();
        add(map("timeOfDay"), hour >= 5 && hour < 12 ? "Morning" : hour < 17 && hour >= 12 ? "Afternoon" : hour >= 17 && hour < 22 ? "Evenings" : "Nights", dt);
        boolean sp = client.isIntegratedServerRunning();
        add(map("where"), sp ? "sp" : "mp", dt);
        if (sp && client.getServer() != null) add(map("worlds"), client.getServer().getSaveProperties().getLevelName(), dt);
        else if (client.getCurrentServerEntry() != null) add(map("servers"), client.getCurrentServerEntry().name, dt);
        var store = KrovexClientMod.moduleStateStore();
        if (store != null) for (var d : ModuleRegistry.all()) if (store.stateFor(d.id()).enabled()) add(map("modules"), d.id(), dt);
        var skies = KrovexClientMod.skyPresetStore();
        if (skies != null && skies.enabled() && !skies.active().isVanilla()) add(map("skies"), skies.active().name(), dt);
        dirty = true;
        if (now - lastWrite > 60_000_000_000L) write();
    }

    private static void endSession() {
        inWorld = false;
        Map<String, Object> d = data();
        if (sessionSeconds > num(d, "longest")) d.put("longest", sessionSeconds);
        dirty = true;
        write();
    }

    /** On exit: close the running session and write. */
    public static synchronized void shutdown() {
        if (inWorld) endSession(); else if (dirty) write();
        WRITER.shutdown();
        try {
            WRITER.awaitTermination(500, TimeUnit.MILLISECONDS);      // a daemon thread: the exit would cut the last write off
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /** One more pack made in the Pack Maker. */
    public static synchronized void packMade() { add(data(), "packsMade", 1); dirty = true; write(); }

    public static synchronized void kill() { sessionKills++; add(data(), "kills", 1); dirty = true; }
    public static synchronized void death() { sessionDeaths++; add(data(), "deaths", 1); dirty = true; }
    public static synchronized int sessionKills() { return sessionKills; }
    public static synchronized int sessionDeaths() { return sessionDeaths; }

    public static synchronized double sessionSeconds() { return inWorld ? sessionSeconds : 0; }

    /** Profile > Reset stats: clears only stats.json. */
    public static synchronized void reset() {
        data = new LinkedHashMap<>();
        sessionSeconds = 0;
        sessionKills = 0;
        sessionDeaths = 0;
        if (inWorld) add(data, "sessions", 1);
        WRITER.submit(() -> { SafeFiles.forget(file()); try { Files.deleteIfExists(file()); } catch (IOException ignored) { } });
    }

    private static void write() {
        lastWrite = System.nanoTime();
        dirty = false;
        String json = Json.write(new LinkedHashMap<>(data()), true);
        WRITER.submit(() -> ConfigFiles.save(file(), json));
    }
}
