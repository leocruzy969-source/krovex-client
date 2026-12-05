package com.krovex.client.features;

import com.krovex.theme.json.Json;
import net.minecraft.client.MinecraftClient;

import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Krovex friends, through the cape server (same Mojang sign-in as capes). Settings live on the "capes" module state:
 * flag "friends" (default off) = take part at all, flag "friendsServer" (default on) = show my server to mutual friends.
 * While on: tells the server "I am playing" about every 30 s (with the server address or "Singleplayer" when shared),
 * and reads the friends list while the Friends page is open. Everything runs off the game thread.
 */
public final class Friends {
    private Friends() {}

    public record Friend(String uuid, String name, boolean mutual, boolean online, String server) {}
    public record Request(String uuid, String name) {}

    private static volatile List<Friend> friends = List.of();
    private static volatile List<Request> requests = List.of();
    private static volatile String status = "";
    private static volatile boolean busy, loaded, wasOn;
    private static volatile long lastBeat, lastList;

    public static boolean on() { return Features.flag("capes", "friends", false); }
    public static boolean shareServer() { return Features.flag("capes", "friendsServer", true); }
    /** Toast when a mutual friend comes online (flag "friendsNotify", default on). */
    public static boolean notifyOnline() { return Features.flag("capes", "friendsNotify", true); }

    private static volatile java.util.Set<String> onlineBefore;     // null = not known yet (first list only sets the baseline)
    public static List<Friend> friends() { return friends; }
    public static List<Request> requests() { return requests; }
    public static boolean loaded() { return loaded; }
    /** Last error / info line for the page ("" = none). */
    public static String status() { return status; }

    private static String where(MinecraftClient mc) {
        if (mc.world == null) return "";
        if (mc.isInSingleplayer()) return "Singleplayer";
        var e = mc.getCurrentServerEntry();
        if (e == null) return "";
        return e.isRealm() ? "Realms" : e.address;
    }

    public static void tick(MinecraftClient mc) {
        boolean on = on();
        long now = System.nanoTime();
        if (!on) {
            if (wasOn) { wasOn = false; onlineBefore = null; run(() -> CapeSync.call("DELETE", "/presence", null)); }
            return;
        }
        wasOn = true;
        if (now - lastBeat > 30_000_000_000L || lastBeat == 0) {
            lastBeat = now;
            String server = shareServer() ? where(mc) : "";
            boolean share = shareServer();
            run(() -> CapeSync.call("POST", "/presence", "{\"server\":" + Json.write(server, false) + ",\"share\":" + share + "}"));
        }
        // the list is also read about once a minute in the background, so "came online" toasts work anywhere
        if (lastList == 0 || now - lastList > 60_000_000_000L) {
            lastList = now;
            refresh();
        }
    }

    /** Called by the Friends page every frame: refreshes the list every 10 s while it is open. */
    public static void pageOpen() {
        if (!on()) return;
        long now = System.nanoTime();
        if (lastList != 0 && now - lastList < 10_000_000_000L) return;
        lastList = now;
        refresh();
    }

    public static void refresh() {
        run(() -> {
            HttpResponse<String> r = CapeSync.call("GET", "/friends", null);
            if (r == null) { status = "Friends need a Microsoft account (offline accounts can't sign in)."; return; }
            if (r.statusCode() != 200) { status = "The Krovex server did not answer. Trying again soon."; return; }
            Map<String, Object> o = Json.parseObject(r.body());
            List<Friend> f = new ArrayList<>();
            if (o.get("friends") instanceof List<?> l)
                for (Object x : l) if (x instanceof Map<?, ?> m)
                    f.add(new Friend(str(m.get("uuid")), str(m.get("name")), Boolean.TRUE.equals(m.get("mutual")),
                            Boolean.TRUE.equals(m.get("online")), str(m.get("server"))));
            List<Request> q = new ArrayList<>();
            if (o.get("requests") instanceof List<?> l)
                for (Object x : l) if (x instanceof Map<?, ?> m) q.add(new Request(str(m.get("uuid")), str(m.get("name"))));
            java.util.Set<String> online = new java.util.HashSet<>();
            for (Friend x : f) if (x.mutual() && x.online()) online.add(x.uuid());
            java.util.Set<String> before = onlineBefore;
            if (before != null && notifyOnline()) {
                List<Friend> came = new ArrayList<>();
                for (Friend x : f) if (online.contains(x.uuid()) && !before.contains(x.uuid())) came.add(x);
                if (!came.isEmpty()) toast(came);
            }
            onlineBefore = online;
            friends = f;
            requests = q;
            loaded = true;
            status = "";
        });
    }

    public static void add(String nameOrUuid) {
        String v = nameOrUuid.trim();
        if (v.isEmpty()) return;
        run(() -> {
            String key = v.replace("-", "").matches("[0-9a-fA-F]{32}") ? "uuid" : "name";
            HttpResponse<String> r = CapeSync.call("POST", "/friends", "{\"" + key + "\":" + Json.write(v, false) + "}");
            if (r == null) status = "Friends need a Microsoft account.";
            else if (r.statusCode() == 404) status = v + " has not used Krovex yet (they need Krovex with sharing on once).";
            else if (r.statusCode() == 400) {
                Object e = Json.parseObject(r.body()).get("error");
                status = "that is you".equals(e) ? "That's you." : "too many friends".equals(e) ? "Your friends list is full (200)." : "Could not add " + v + ".";
            } else if (r.statusCode() == 200) { status = "Added " + v + "."; lastList = 0; }
            else status = "Could not add " + v + ".";
        });
    }

    public static void remove(String uuid) {
        run(() -> {
            CapeSync.call("DELETE", "/friends/" + uuid, null);
            lastList = 0;
        });
    }

    private static void toast(List<Friend> came) {
        String title = came.size() == 1 ? came.get(0).name() + " is online"
                : came.size() == 2 ? came.get(0).name() + " and " + came.get(1).name() + " are online"
                : came.get(0).name() + " and " + (came.size() - 1) + " more friends are online";
        String line = came.size() == 1 && !came.get(0).server().isEmpty() ? "Playing on " + came.get(0).server() : "Krovex friends";
        MinecraftClient mc = MinecraftClient.getInstance();
        mc.execute(() -> net.minecraft.client.toast.SystemToast.show(mc.getToastManager(),
                net.minecraft.client.toast.SystemToast.Type.PERIODIC_NOTIFICATION,
                net.minecraft.text.Text.literal(title), net.minecraft.text.Text.literal(line)));
    }

    private static String str(Object o) { return o == null ? "" : String.valueOf(o); }

    private interface Job { void run() throws Exception; }

    private static void run(Job job) {
        if (busy) { Thread.ofVirtual().start(() -> { try { job.run(); } catch (Exception ignored) { } }); return; }
        busy = true;
        Thread.ofVirtual().start(() -> {
            try { job.run(); } catch (Exception e) { status = "The Krovex server could not be reached."; }
            finally { busy = false; }
        });
    }
}
