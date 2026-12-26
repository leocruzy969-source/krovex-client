package com.krovex.client.features;

import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** Friend requests you do not want: hidden here at once and by the Krovex server from then on. The other player is not told. */
public final class FriendRequests {
    private FriendRequests() {}

    private static final Set<String> HIDDEN = ConcurrentHashMap.newKeySet();

    public static boolean ignored(String uuid) { return HIDDEN.contains(norm(uuid)); }

    public static void ignore(String uuid) {
        String id = norm(uuid);
        if (!id.matches("[0-9a-f]{32}") || !HIDDEN.add(id)) return;
        Thread.ofVirtual().start(() -> {
            try {
                var r = CapeSync.call("POST", "/friends/ignore", "{\"uuid\":\"" + id + "\"}");
                if (r == null || r.statusCode() != 200) HIDDEN.remove(id);       // not saved: show it again
            } catch (Exception e) {
                HIDDEN.remove(id);
            }
        });
    }

    /** Adding somebody makes them a normal request / friend again. */
    public static void forget(String uuid) { HIDDEN.remove(norm(uuid)); }

    /** Another account has its own requests. */
    static void reset() { HIDDEN.clear(); }

    private static String norm(String uuid) { return uuid == null ? "" : uuid.replace("-", "").toLowerCase(Locale.ROOT); }
}
