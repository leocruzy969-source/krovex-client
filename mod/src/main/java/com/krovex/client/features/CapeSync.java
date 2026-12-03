package com.krovex.client.features;

import com.krovex.theme.json.Json;
import net.minecraft.client.MinecraftClient;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Talks to the Krovex cape server (cape-server/ in the repo, a Cloudflare Worker):
 * - signs in once per game start with Mojang's server-join check (the game's access token goes only to Mojang, the
 *   cape server gets a random one-time id and asks Mojang who joined with it), keeps the returned token in memory only;
 * - sends your cape choice when it changes, and removes it when Krovex Capes or "Share and see capes" is switched off;
 * - asks which capes the players around you wear, in batches of up to 100 ids, each answer kept for 5 minutes.
 * Offline accounts can't pass the Mojang check, so they never share or see capes. All requests run off the game thread.
 */
public final class CapeSync {
    private CapeSync() {}

    static final String BASE = "https://krovex-capes.krovex-capes.workers.dev";
    private static final long KEEP_NS = 5 * 60_000_000_000L, RETRY_NS = 10 * 60_000_000_000L;

    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).build();
    private static final Map<UUID, Object[]> CACHE = new ConcurrentHashMap<>();   // uuid -> {style (Integer), fetchedAt (Long)}

    private static volatile String token;
    private static volatile boolean busy;
    private static volatile long failedAt;
    private static volatile String sent = "";               // what the server has for you ("" = unknown, "-" = none)
    private static long lastLookup;

    private static boolean enabled() { return Features.on("capes") && Features.flag("capes", "online", true); }

    /** The Krovex cape style another player wears (-1 = none or not known yet). */
    public static int styleOf(UUID id) {
        if (!enabled()) return -1;
        Object[] e = CACHE.get(id);
        return e == null ? -1 : (Integer) e[0];
    }

    public static void tick(MinecraftClient mc) {
        if (mc.player == null || mc.world == null || busy) return;
        long now = System.nanoTime();
        if (failedAt != 0 && now - failedAt < RETRY_NS) return;
        String want = enabled() ? Capes.KEYS[Capes.myStyle()] : "-";
        if (!want.equals(sent) && !(want.equals("-") && token == null && sent.isEmpty() && !Features.on("capes"))) {
            busy = true;
            String accessToken = mc.getSession().getAccessToken();
            UUID me = mc.getSession().getUuidOrNull();
            String name = mc.getSession().getUsername();
            var sessions = mc.getApiServices().sessionService();
            Thread.ofVirtual().start(() -> {
                try {
                    if (token == null) token = signIn(sessions, me, name, accessToken);
                    if (token != null) {
                        int code = want.equals("-") ? send("DELETE", "/cape", null) : send("PUT", "/cape", "{\"cape\":\"" + want + "\"}");
                        if (code == 401) token = null;
                        else if (code == 200) sent = want;
                        else failedAt = System.nanoTime();
                    } else failedAt = System.nanoTime();
                } catch (Exception e) {
                    failedAt = System.nanoTime();
                } finally { busy = false; }
            });
            return;
        }
        if (!enabled() || now - lastLookup < 3_000_000_000L) return;
        lastLookup = now;
        List<UUID> ask = new ArrayList<>();
        for (var p : mc.world.getPlayers()) {
            if (p == mc.player) continue;
            Object[] e = CACHE.get(p.getUuid());
            if (e == null || now - (Long) e[1] > KEEP_NS) ask.add(p.getUuid());
            if (ask.size() >= 100) break;
        }
        if (ask.isEmpty()) return;
        busy = true;
        Thread.ofVirtual().start(() -> {
            try {
                StringBuilder sb = new StringBuilder("{\"uuids\":[");
                for (int i = 0; i < ask.size(); i++) sb.append(i == 0 ? "" : ",").append('"').append(ask.get(i).toString().replace("-", "")).append('"');
                sb.append("]}");
                HttpResponse<String> r = HTTP.send(request("/capes").POST(HttpRequest.BodyPublishers.ofString(sb.toString())).build(),
                        HttpResponse.BodyHandlers.ofString());
                if (r.statusCode() != 200) { failedAt = System.nanoTime(); return; }
                Map<String, Object> got = Json.parseObject(r.body());
                long t = System.nanoTime();
                for (UUID id : ask) {
                    Object v = got.get(id.toString().replace("-", ""));
                    CACHE.put(id, new Object[] {v instanceof String s ? Capes.styleOf(s) : -1, t});
                }
            } catch (Exception e) {
                failedAt = System.nanoTime();
            } finally { busy = false; }
        });
    }

    private static HttpRequest.Builder request(String path) {
        return HttpRequest.newBuilder(URI.create(BASE + path)).timeout(Duration.ofSeconds(10))
                .header("content-type", "application/json").header("user-agent", "KrovexClient");
    }

    private static int send(String method, String path, String json) throws Exception {
        var b = request(path).header("authorization", "Bearer " + token);
        b = json == null ? b.method(method, HttpRequest.BodyPublishers.noBody()) : b.method(method, HttpRequest.BodyPublishers.ofString(json));
        return HTTP.send(b.build(), HttpResponse.BodyHandlers.ofString()).statusCode();
    }

    /** Mojang server-join handshake; returns the cape server token or null (offline account, Mojang down...). */
    private static String signIn(com.mojang.authlib.minecraft.MinecraftSessionService sessions, UUID me, String name, String accessToken) throws Exception {
        if (me == null || accessToken == null || accessToken.length() < 20) return null;
        HttpResponse<String> start = HTTP.send(request("/auth/start").POST(HttpRequest.BodyPublishers.noBody()).build(), HttpResponse.BodyHandlers.ofString());
        if (start.statusCode() != 200) return null;
        Object serverId = Json.parseObject(start.body()).get("serverId");
        if (!(serverId instanceof String sid)) return null;
        sessions.joinServer(me, accessToken, sid);
        HttpResponse<String> fin = HTTP.send(request("/auth/finish").POST(HttpRequest.BodyPublishers.ofString(
                "{\"name\":\"" + name + "\",\"serverId\":\"" + sid + "\"}")).build(), HttpResponse.BodyHandlers.ofString());
        if (fin.statusCode() != 200) return null;
        Object t = Json.parseObject(fin.body()).get("token");
        return t instanceof String s ? s : null;
    }
}
