package com.krovex.launcher.ui;

import com.krovex.launcher.model.MicrosoftAccount;
import com.krovex.theme.json.Json;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * The launcher's small client for the Krovex friends server (the same server and sign-in as the game's CapeSync):
 * - Microsoft account: POST /auth/start gives a one-time id, the launcher tells Mojang "I join server [id]" with the
 *   account's Minecraft access token (that token goes ONLY to Mojang), POST /auth/finish gives the Krovex token;
 * - offline account: POST /auth/offline with the Java offline UUID of the name and this PC's secret from
 *   [user.home]/.krovex/offline-key.txt. The launcher never creates that file: the game does on its first sign-in.
 * The Krovex token is kept in memory only and is never logged. Every method here blocks: call them off the Swing
 * event thread. Nothing in this class runs unless the Friends card asks (setting "friends.launcher" on).
 */
final class LauncherFriends {
    private LauncherFriends() {}

    static final String BASE = "https://krovex-capes.krovex-capes.workers.dev";
    private static final String MOJANG_JOIN = "https://sessionserver.mojang.com/session/minecraft/join";
    /** A server address the launcher is willing to hand to the game (also used before showing one). */
    static final Pattern ADDRESS = Pattern.compile("^[A-Za-z0-9._\\-:\\[\\]]{1,255}$");
    private static final Pattern NAME = Pattern.compile("[A-Za-z0-9_]{1,16}");
    private static final Pattern SECRET = Pattern.compile("[A-Za-z0-9_-]{32,128}");
    private static final Pattern HEX32 = Pattern.compile("[0-9a-f]{32}");

    enum State {
        /** The list was read. */
        OK,
        /** No account is selected in the launcher. */
        NO_ACCOUNT,
        /** Offline account and this PC has no offline key yet (the game makes it), or the name is not usable. */
        START_GAME,
        /** Offline account whose name another PC claimed first. */
        NAME_TAKEN,
        /** The Microsoft session could not be refreshed, or Mojang refused it. */
        SESSION,
        /** The Krovex server (or the network) could not be reached. */
        UNREACHABLE
    }

    record Friend(String name, boolean mutual, boolean online, String server, boolean offlineAccount) {}

    /** Somebody who added you and whom you have not added back (the "requests" list of GET /friends). */
    record Request(String uuid, String name, boolean offlineAccount) {}

    record Result(State state, List<Friend> friends, List<Request> requests) {
        static Result of(State state) { return new Result(state, List.of(), List.of()); }
    }

    /** What POST /friends said. */
    enum Added {
        /** Added (name = the player's name as the server spells it). */
        OK,
        /** No Krovex player of that name (they must have used Krovex once). */
        NOT_FOUND,
        /** Your friends list is full. */
        LIMIT,
        /** That is your own name. */
        SELF,
        /** The server did not take the name. */
        BAD,
        /** Not signed in, or the server could not be reached. */
        FAILED
    }

    record AddResult(Added what, String name) {}

    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).build();
    private static volatile String token;          // memory only
    private static volatile String tokenOwner;     // which account the token belongs to

    /** Forgets the sign-in (feature switched off). Never blocks: safe on the event thread. */
    static void forget() { token = null; tokenOwner = null; }

    /** The UUID Java gives an offline player of this name (MD5 name-based, version 3). */
    static UUID offlineUuid(String name) {
        return UUID.nameUUIDFromBytes(("OfflinePlayer:" + name).getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Reads the friends list, signing in first when needed (once more after a 401). Blocking.
     * {@code freshToken} turns the selected account into one with a valid Minecraft access token (the launcher's own
     * refresh, the same call the game launch makes); it may throw.
     */
    static synchronized Result fetch(MicrosoftAccount account, java.util.function.UnaryOperator<MicrosoftAccount> freshToken) {
        if (account == null) return Result.of(State.NO_ACCOUNT);
        String owner = (account.isOffline() ? "offline:" : "ms:") + account.accountId() + ":" + account.minecraftUsername();
        if (!owner.equals(tokenOwner)) { token = null; tokenOwner = owner; }
        try {
            for (int attempt = 0; attempt < 2; attempt++) {
                if (token == null) {
                    State problem = signIn(account, freshToken);
                    if (problem != State.OK) return Result.of(problem);
                }
                String t = token;
                if (t == null) return Result.of(State.UNREACHABLE);   // switched off meanwhile
                HttpResponse<String> r = HTTP.send(request("/friends").header("authorization", "Bearer " + t).GET().build(),
                        HttpResponse.BodyHandlers.ofString());
                if (r.statusCode() == 401) { token = null; continue; }
                if (r.statusCode() != 200) return Result.of(State.UNREACHABLE);
                return parse(r.body());
            }
            return Result.of(State.UNREACHABLE);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return Result.of(State.UNREACHABLE);
        } catch (Exception e) {
            return Result.of(State.UNREACHABLE);
        }
    }

    /**
     * Adds a friend: POST /friends with {"name": ...} (key "name") or {"uuid": ...} (key "uuid", for Add back).
     * Blocking; signs in first when needed, once more after a 401.
     */
    static synchronized AddResult add(MicrosoftAccount account, java.util.function.UnaryOperator<MicrosoftAccount> freshToken,
                                      String key, String value) {
        boolean byName = "name".equals(key);
        if (account == null || value == null || !(byName ? NAME : HEX32).matcher(value).matches())
            return new AddResult(Added.BAD, null);
        String owner = (account.isOffline() ? "offline:" : "ms:") + account.accountId() + ":" + account.minecraftUsername();
        if (!owner.equals(tokenOwner)) { token = null; tokenOwner = owner; }
        try {
            for (int attempt = 0; attempt < 2; attempt++) {
                if (token == null && signIn(account, freshToken) != State.OK) return new AddResult(Added.FAILED, null);
                String t = token;
                if (t == null) return new AddResult(Added.FAILED, null);
                HttpResponse<String> r = HTTP.send(request("/friends").header("authorization", "Bearer " + t)
                        .POST(HttpRequest.BodyPublishers.ofString("{\"" + (byName ? "name" : "uuid") + "\":\"" + value + "\"}")).build(),
                        HttpResponse.BodyHandlers.ofString());
                if (r.statusCode() == 401) { token = null; continue; }
                if (r.statusCode() == 404) return new AddResult(Added.NOT_FOUND, null);
                if (r.statusCode() == 200) {
                    Object n = Json.parseObject(r.body()).get("name");
                    return new AddResult(Added.OK, n instanceof String s && NAME.matcher(s).matches() ? s : null);
                }
                if (r.statusCode() == 400) {
                    Object error = null;
                    try { error = Json.parseObject(r.body()).get("error"); } catch (RuntimeException ignored) { }
                    if ("too many friends".equals(error)) return new AddResult(Added.LIMIT, null);
                    if ("that is you".equals(error)) return new AddResult(Added.SELF, null);
                    return new AddResult(Added.BAD, null);
                }
                return new AddResult(Added.FAILED, null);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (Exception e) {
            // falls through
        }
        return new AddResult(Added.FAILED, null);
    }

    private static State signIn(MicrosoftAccount account, java.util.function.UnaryOperator<MicrosoftAccount> freshToken) throws Exception {
        String name = account.minecraftUsername();
        if (account.isOffline()) return signInOffline(name);
        MicrosoftAccount fresh;
        try {
            fresh = freshToken.apply(account);
        } catch (RuntimeException e) {
            return State.SESSION;
        }
        String accessToken = fresh == null ? null : fresh.minecraftAccessToken();
        String uuid = fresh == null || fresh.minecraftUuid() == null ? "" : fresh.minecraftUuid().replace("-", "").toLowerCase(java.util.Locale.ROOT);
        if (accessToken == null || accessToken.length() < 20 || !HEX32.matcher(uuid).matches() || name == null) return State.SESSION;

        HttpResponse<String> start = HTTP.send(request("/auth/start").POST(HttpRequest.BodyPublishers.noBody()).build(),
                HttpResponse.BodyHandlers.ofString());
        if (start.statusCode() != 200) return State.UNREACHABLE;
        Object serverId = Json.parseObject(start.body()).get("serverId");
        if (!(serverId instanceof String sid) || !sid.matches("[A-Za-z0-9_-]{8,64}")) return State.UNREACHABLE;

        // Mojang's server-join check: the access token goes to Mojang only
        String join = "{\"accessToken\":" + Json.write(accessToken, false) + ",\"selectedProfile\":\"" + uuid
                + "\",\"serverId\":\"" + sid + "\"}";
        HttpResponse<Void> joined = HTTP.send(HttpRequest.newBuilder(URI.create(MOJANG_JOIN)).timeout(Duration.ofSeconds(10))
                .header("content-type", "application/json").POST(HttpRequest.BodyPublishers.ofString(join)).build(),
                HttpResponse.BodyHandlers.discarding());
        if (joined.statusCode() == 401 || joined.statusCode() == 403) return State.SESSION;
        if (joined.statusCode() / 100 != 2) return State.UNREACHABLE;

        HttpResponse<String> fin = HTTP.send(request("/auth/finish").POST(HttpRequest.BodyPublishers.ofString(
                "{\"name\":" + Json.write(name, false) + ",\"serverId\":\"" + sid + "\"}")).build(), HttpResponse.BodyHandlers.ofString());
        if (fin.statusCode() != 200) return State.UNREACHABLE;
        Object t = Json.parseObject(fin.body()).get("token");
        if (!(t instanceof String s) || s.isEmpty()) return State.UNREACHABLE;
        token = s;
        return State.OK;
    }

    private static State signInOffline(String name) throws Exception {
        if (name == null || !NAME.matcher(name).matches()) return State.START_GAME;
        String secret = offlineSecret();
        if (secret == null) return State.START_GAME;
        String uuid = offlineUuid(name).toString().replace("-", "");
        HttpResponse<String> r = HTTP.send(request("/auth/offline").POST(HttpRequest.BodyPublishers.ofString(
                "{\"name\":\"" + name + "\",\"uuid\":\"" + uuid + "\",\"secret\":\"" + secret + "\"}")).build(), HttpResponse.BodyHandlers.ofString());
        if (r.statusCode() == 403) return State.NAME_TAKEN;
        if (r.statusCode() == 400) return State.START_GAME;
        if (r.statusCode() != 200) return State.UNREACHABLE;
        Object t = Json.parseObject(r.body()).get("token");
        if (!(t instanceof String s) || s.isEmpty()) return State.UNREACHABLE;
        token = s;
        return State.OK;
    }

    /** This PC's offline secret as the game wrote it, or null. Read only: the launcher never makes one. */
    private static String offlineSecret() {
        try {
            Path file = Path.of(System.getProperty("user.home"), ".krovex", "offline-key.txt");
            if (!Files.isRegularFile(file)) return null;
            String s = Files.readString(file, StandardCharsets.UTF_8).trim();
            return SECRET.matcher(s).matches() ? s : null;
        } catch (Exception e) {
            return null;
        }
    }

    private static Result parse(String body) {
        Map<String, Object> got = Json.parseObject(body);
        List<Friend> friends = new ArrayList<>();
        if (got.get("friends") instanceof List<?> list) {
            for (Object o : list) {
                if (!(o instanceof Map<?, ?> f)) continue;
                // names and addresses come from the network: anything unexpected is not shown at all
                String name = f.get("name") instanceof String n && NAME.matcher(n).matches() ? n : null;
                if (name == null) continue;
                boolean mutual = Boolean.TRUE.equals(f.get("mutual"));
                boolean online = mutual && Boolean.TRUE.equals(f.get("online"));
                String server = online && f.get("server") instanceof String s && ADDRESS.matcher(s).matches() ? s : null;
                friends.add(new Friend(name, mutual, online, server, Boolean.TRUE.equals(f.get("offline"))));
            }
        }
        List<Request> requests = new ArrayList<>();
        if (got.get("requests") instanceof List<?> list) {
            for (Object o : list) {
                if (!(o instanceof Map<?, ?> q)) continue;
                String name = q.get("name") instanceof String n && NAME.matcher(n).matches() ? n : null;
                String uuid = q.get("uuid") instanceof String u && HEX32.matcher(u).matches() ? u : null;
                if (name != null && uuid != null) requests.add(new Request(uuid, name, Boolean.TRUE.equals(q.get("offline"))));
            }
        }
        return new Result(State.OK, List.copyOf(friends), List.copyOf(requests));
    }

    private static HttpRequest.Builder request(String path) {
        return HttpRequest.newBuilder(URI.create(BASE + path)).timeout(Duration.ofSeconds(10))
                .header("content-type", "application/json").header("user-agent", "KrovexLauncher");
    }
}
