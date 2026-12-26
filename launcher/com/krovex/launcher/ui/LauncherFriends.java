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
 * - Microsoft account: a Mojang-signed player key + signed profile, checked by POST /auth/cert (see signInCert);
 *   the account's Minecraft access token goes ONLY to Mojang;
 * - offline account: POST /auth/offline with the Java offline UUID of the name and this PC's secret from
 *   [user.home]/.krovex/offline-key.txt. The launcher never creates that file: the game does on its first sign-in.
 * The Krovex token is kept in memory only and is never logged. Every method here blocks: call them off the Swing
 * event thread. Nothing in this class runs unless the Friends card asks (setting "friends.launcher" on).
 */
final class LauncherFriends {
    private LauncherFriends() {}

    /** The live server; {@code -Dkrovex.capeServer=<url>} points a test launcher at a local copy instead. */
    static final String BASE = System.getProperty("krovex.capeServer", "https://krovex-capes.krovex-capes.workers.dev");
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
        UNREACHABLE,
        /** The player deleted their Krovex data: nothing signs in until they switch this on again. */
        DELETED
    }

    /** {@code agoMs} = how long ago a mutual, offline friend was last online (-1 = not known / not offline). */
    record Friend(String uuid, String name, boolean mutual, boolean online, String server, boolean offlineAccount, long agoMs) {}

    /** What a player wears from Krovex (cape server keys; null = nothing of that kind). */
    record Outfit(String cape, String wings, String hat, String pet, String trail) {
        boolean any() { return cape != null || wings != null || hat != null || pet != null || trail != null; }
    }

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
        /** They switched friend requests off. */
        NO_REQUESTS,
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
                if (r.statusCode() == 403) {
                    Object error = null;
                    try { error = Json.parseObject(r.body()).get("error"); } catch (RuntimeException ignored) { }
                    if ("no requests".equals(error)) return new AddResult(Added.NO_REQUESTS, null);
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

    /**
     * Removes a friend: DELETE /friends/<uuid>?ignore=1. The ignore part keeps them from showing up again at once as a
     * friend request (they still have you on their list); adding them again later clears it. Blocking. True when done.
     */
    static synchronized boolean remove(MicrosoftAccount account, java.util.function.UnaryOperator<MicrosoftAccount> freshToken, String uuid) {
        if (uuid == null || !HEX32.matcher(uuid).matches()) return false;
        return send(account, freshToken, "DELETE", "/friends/" + uuid + "?ignore=1", null);
    }

    /** Ignores a friend request: POST /friends/ignore {"uuid"}. It stops showing in the requests list. Blocking. */
    static synchronized boolean ignore(MicrosoftAccount account, java.util.function.UnaryOperator<MicrosoftAccount> freshToken, String uuid) {
        if (uuid == null || !HEX32.matcher(uuid).matches()) return false;
        return send(account, freshToken, "POST", "/friends/ignore", "{\"uuid\":\"" + uuid + "\"}");
    }

    /** One signed-in call (sign in first when needed, once more after a 401). True on 200. */
    private static boolean send(MicrosoftAccount account, java.util.function.UnaryOperator<MicrosoftAccount> freshToken,
                                String method, String path, String json) {
        if (account == null) return false;
        String owner = (account.isOffline() ? "offline:" : "ms:") + account.accountId() + ":" + account.minecraftUsername();
        if (!owner.equals(tokenOwner)) { token = null; tokenOwner = owner; }
        try {
            for (int attempt = 0; attempt < 2; attempt++) {
                if (token == null && signIn(account, freshToken) != State.OK) return false;
                String t = token;
                if (t == null) return false;
                HttpRequest.BodyPublisher pub = json == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(json);
                HttpResponse<String> r = HTTP.send(request(path).header("authorization", "Bearer " + t).method(method, pub).build(),
                        HttpResponse.BodyHandlers.ofString());
                if (r.statusCode() == 401) { token = null; continue; }
                return r.statusCode() == 200;
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (Exception e) {
            // falls through
        }
        return false;
    }

    private static State signIn(MicrosoftAccount account, java.util.function.UnaryOperator<MicrosoftAccount> freshToken) throws Exception {
        String name = account.minecraftUsername();
        if (deletedAt(account) > 0) return State.DELETED;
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

        return signInCert(accessToken, uuid);
    }

    /**
     * Sign-in that needs no call from the Krovex server to Mojang (Mojang blocks Cloudflare, where that server runs; the
     * old /auth/finish route never worked for that reason). The same method as the game's CapeSync:
     * 1. Mojang gives this account a player key (api.minecraftservices.com/player/certificates; the access token goes
     *    ONLY to Mojang), with Mojang's signature over (uuid, expiry, public key);
     * 2. Mojang's session server gives the signed profile (id + name);
     * 3. the launcher signs the server's one-time id with the player key and sends key, Mojang's signatures and the
     *    proof to POST /auth/cert, which checks all of them with Mojang's public keys.
     * The private key and the access token never leave this PC.
     */
    private static State signInCert(String accessToken, String uuid) throws Exception {
        HttpResponse<String> certs = HTTP.send(HttpRequest.newBuilder(URI.create("https://api.minecraftservices.com/player/certificates"))
                .timeout(Duration.ofSeconds(10)).header("authorization", "Bearer " + accessToken).header("content-type", "application/json")
                .POST(HttpRequest.BodyPublishers.noBody()).build(), HttpResponse.BodyHandlers.ofString());
        if (certs.statusCode() == 401 || certs.statusCode() == 403) return State.SESSION;
        if (certs.statusCode() != 200) return State.UNREACHABLE;
        Map<String, Object> c = Json.parseObject(certs.body());
        if (!(c.get("keyPair") instanceof Map<?, ?> kp) || !(kp.get("privateKey") instanceof String priv) || !(kp.get("publicKey") instanceof String pub)
                || !(c.get("publicKeySignatureV2") instanceof String keySig) || !(c.get("expiresAt") instanceof String exp))
            return State.UNREACHABLE;
        long expiresAt = java.time.Instant.parse(exp).toEpochMilli();
        java.security.PrivateKey privateKey = java.security.KeyFactory.getInstance("RSA")
                .generatePrivate(new java.security.spec.PKCS8EncodedKeySpec(pem(priv)));

        HttpResponse<String> prof = HTTP.send(HttpRequest.newBuilder(URI.create(
                "https://sessionserver.mojang.com/session/minecraft/profile/" + uuid + "?unsigned=false"))
                .timeout(Duration.ofSeconds(10)).GET().build(), HttpResponse.BodyHandlers.ofString());
        if (prof.statusCode() != 200) return State.UNREACHABLE;
        String textures = null, texturesSig = null;
        if (Json.parseObject(prof.body()).get("properties") instanceof List<?> props)
            for (Object o : props)
                if (o instanceof Map<?, ?> m && "textures".equals(m.get("name")) && m.get("value") instanceof String v
                        && m.get("signature") instanceof String s) { textures = v; texturesSig = s; break; }
        if (textures == null) return State.UNREACHABLE;

        HttpResponse<String> start = HTTP.send(request("/auth/start").POST(HttpRequest.BodyPublishers.noBody()).build(),
                HttpResponse.BodyHandlers.ofString());
        if (start.statusCode() != 200) return State.UNREACHABLE;
        if (!(Json.parseObject(start.body()).get("serverId") instanceof String sid) || !HEX32.matcher(sid).matches()) return State.UNREACHABLE;
        java.security.Signature signer = java.security.Signature.getInstance("SHA256withRSA");
        signer.initSign(privateKey);
        signer.update(("krovex-capes:" + sid).getBytes(StandardCharsets.UTF_8));
        java.util.Base64.Encoder b64 = java.util.Base64.getEncoder();
        String body = "{\"serverId\":\"" + sid + "\",\"uuid\":\"" + uuid + "\",\"expiresAt\":" + expiresAt
                + ",\"publicKey\":\"" + b64.encodeToString(pem(pub)) + "\",\"keySignature\":\""
                + b64.encodeToString(java.util.Base64.getMimeDecoder().decode(keySig)) + "\",\"proof\":\"" + b64.encodeToString(signer.sign())
                + "\",\"textures\":" + Json.write(textures, false) + ",\"texturesSignature\":" + Json.write(texturesSig, false) + "}";
        HttpResponse<String> fin = HTTP.send(request("/auth/cert").POST(HttpRequest.BodyPublishers.ofString(body)).build(),
                HttpResponse.BodyHandlers.ofString());
        if (fin.statusCode() == 401 || fin.statusCode() == 403) return State.SESSION;
        if (fin.statusCode() != 200) return State.UNREACHABLE;
        Object t = Json.parseObject(fin.body()).get("token");
        if (!(t instanceof String s) || s.isEmpty()) return State.UNREACHABLE;
        token = s;
        return State.OK;
    }

    // "Delete my Krovex data" in the game counts for the whole PC: [user.home]/.krovex/krovex-deleted.txt, lines "uuid seconds".
    // Written by the game's DeletedData; change both sides together.

    private static Path deletedFile() { return Path.of(System.getProperty("user.home"), ".krovex", "krovex-deleted.txt"); }

    private static String idOf(MicrosoftAccount account) {
        if (account == null) return "";
        if (account.isOffline()) return account.minecraftUsername() == null ? "" : offlineUuid(account.minecraftUsername()).toString().replace("-", "");
        return account.minecraftUuid() == null ? "" : account.minecraftUuid().replace("-", "").toLowerCase(java.util.Locale.ROOT);
    }

    /** When this account's data was deleted (seconds), 0 = it was not. */
    static long deletedAt(MicrosoftAccount account) {
        String id = idOf(account);
        if (id.isEmpty()) return 0;
        try {
            if (Files.isRegularFile(deletedFile()))
                for (String l : Files.readAllLines(deletedFile(), StandardCharsets.UTF_8))
                    if (l.startsWith(id + " ")) return Long.parseLong(l.substring(id.length() + 1).trim());
        } catch (Exception ignored) { }
        return 0;
    }

    /** The player switched Friends on again after that. */
    static void useAgain(MicrosoftAccount account) {
        String id = idOf(account);
        try {
            if (id.isEmpty() || !Files.isRegularFile(deletedFile())) return;
            List<String> keep = new ArrayList<>(Files.readAllLines(deletedFile(), StandardCharsets.UTF_8));
            if (keep.removeIf(l -> l.isBlank() || l.startsWith(id + " "))) Files.write(deletedFile(), keep, StandardCharsets.UTF_8);
        } catch (Exception ignored) { }
    }

    private static byte[] pem(String pem) {
        return java.util.Base64.getMimeDecoder().decode(pem.replaceAll("-----[A-Z ]+-----", "").trim());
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
                String uuid = f.get("uuid") instanceof String u && HEX32.matcher(u).matches() ? u : null;
                long ago = mutual && !online && f.get("ago") instanceof Number n ? Math.max(0, n.longValue()) : -1;
                friends.add(new Friend(uuid, name, mutual, online, server, Boolean.TRUE.equals(f.get("offline")), ago));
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

    // ------------------------------------------------------------------ profile pieces (friend profile popup)

    private static final long OUTFIT_KEEP_MS = 3 * 60_000, FACE_KEEP_MS = 10 * 60_000;
    private static final Pattern KEY = Pattern.compile("[a-z0-9-]{1,32}");
    private static final Pattern TEXTURE_URL = Pattern.compile("\"url\"\\s*:\\s*\"(https?://textures\\.minecraft\\.net/texture/[A-Za-z0-9]+)\"");
    private record Kept<T>(T value, long at) {}
    private static final Map<String, Kept<Outfit>> OUTFITS = new java.util.concurrent.ConcurrentHashMap<>();
    private static final Map<String, Kept<java.awt.image.BufferedImage>> FACES = new java.util.concurrent.ConcurrentHashMap<>();

    /** An outfit asked for within the last few minutes, or null (then call {@link #outfit}). Never blocks. */
    static Outfit knownOutfit(String uuid) {
        Kept<Outfit> k = uuid == null ? null : OUTFITS.get(uuid);
        return k != null && System.currentTimeMillis() - k.at() < OUTFIT_KEEP_MS ? k.value() : null;
    }

    /**
     * What a player wears: POST /outfits {"uuids":[uuid]} (no sign-in needed; the same public lookup the game makes for
     * players it sees). Kept for 3 minutes. Blocking. Null when the server could not be reached.
     */
    static Outfit outfit(String uuid) {
        if (uuid == null || !HEX32.matcher(uuid).matches()) return null;
        Outfit known = knownOutfit(uuid);
        if (known != null) return known;
        try {
            HttpResponse<String> r = HTTP.send(request("/outfits").POST(HttpRequest.BodyPublishers.ofString("{\"uuids\":[\"" + uuid + "\"]}")).build(),
                    HttpResponse.BodyHandlers.ofString());
            if (r.statusCode() != 200) return null;
            Outfit o = new Outfit(null, null, null, null, null);
            if (Json.parseObject(r.body()).get(uuid) instanceof Map<?, ?> m)
                o = new Outfit(key(m.get("cape")), key(m.get("wings")), key(m.get("hat")), key(m.get("pet")), key(m.get("trail")));
            OUTFITS.put(uuid, new Kept<>(o, System.currentTimeMillis()));
            return o;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        } catch (Exception e) {
            return null;
        }
    }

    private static String key(Object o) {
        return o instanceof String s && KEY.matcher(s).matches() && !"none".equals(s) ? s : null;
    }

    /** A player's look from Mojang: the skin (64 x 64 or 64 x 32), slim arms, and their Minecraft cape (null = none). */
    record Look(java.awt.image.BufferedImage skin, boolean slim, java.awt.image.BufferedImage cape) {}

    private static final Map<String, Kept<Look>> LOOKS = new java.util.concurrent.ConcurrentHashMap<>();

    /** True when {@link #look} was already asked for this player lately (the answer may be null = no skin). */
    static boolean lookKnown(String uuid) {
        Kept<Look> k = uuid == null ? null : LOOKS.get(uuid);
        return k != null && System.currentTimeMillis() - k.at() < FACE_KEEP_MS;
    }

    /**
     * The player's skin and Minecraft cape, read from Mojang's session server (profile -> texture URLs on
     * textures.minecraft.net), the same way the game finds them. Kept for 10 minutes. Blocking. Null for offline accounts,
     * players without a skin of their own, or when it can't be read.
     */
    static Look look(String uuid) {
        if (uuid == null || !HEX32.matcher(uuid).matches()) return null;
        if (lookKnown(uuid)) return LOOKS.get(uuid).value();
        Look look = null;
        try {
            HttpResponse<String> r = HTTP.send(HttpRequest.newBuilder(URI.create("https://sessionserver.mojang.com/session/minecraft/profile/" + uuid))
                    .timeout(Duration.ofSeconds(10)).GET().build(), HttpResponse.BodyHandlers.ofString());
            if (r.statusCode() != 200 && r.statusCode() != 204 && r.statusCode() != 404) return null;   // try again next time
            if (r.statusCode() == 200 && Json.parseObject(r.body()).get("properties") instanceof List<?> props)
                for (Object o : props)
                    if (o instanceof Map<?, ?> m && "textures".equals(m.get("name")) && m.get("value") instanceof String v) {
                        String decoded = new String(java.util.Base64.getMimeDecoder().decode(v), StandardCharsets.UTF_8);
                        if (!(Json.parseObject(decoded).get("textures") instanceof Map<?, ?> tex)) break;
                        java.awt.image.BufferedImage skin = null, cape = null;
                        boolean slim = false;
                        if (tex.get("SKIN") instanceof Map<?, ?> sk && sk.get("url") instanceof String u && TEXTURE_URL.matcher("\"url\":\"" + u + "\"").matches()) {
                            skin = SkinService.texture(u);
                            slim = sk.get("metadata") instanceof Map<?, ?> md && "slim".equals(md.get("model"));
                        }
                        if (tex.get("CAPE") instanceof Map<?, ?> ck && ck.get("url") instanceof String u && TEXTURE_URL.matcher("\"url\":\"" + u + "\"").matches())
                            cape = SkinService.texture(u);
                        if (skin != null && skin.getWidth() == 64 && skin.getHeight() >= 32) look = new Look(skin, slim, cape);
                        break;
                    }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        } catch (Exception e) {
            return null;
        }
        LOOKS.put(uuid, new Kept<>(look, System.currentTimeMillis()));
        return look;
    }

    /** True when {@link #face} was already asked for this player lately (the answer may be null = no skin). */
    static boolean faceKnown(String uuid) { return lookKnown(uuid); }

    /** The player's 8x8 face with the hat layer, cut from {@link #look}. Blocking. Null when there is no skin. */
    static java.awt.image.BufferedImage face(String uuid) {
        Kept<java.awt.image.BufferedImage> k = uuid == null ? null : FACES.get(uuid);
        if (k != null && lookKnown(uuid)) return k.value();
        Look look = look(uuid);
        java.awt.image.BufferedImage head = null;
        if (look != null) {
            head = new java.awt.image.BufferedImage(8, 8, java.awt.image.BufferedImage.TYPE_INT_ARGB);
            java.awt.Graphics2D g = head.createGraphics();
            g.drawImage(look.skin(), 0, 0, 8, 8, 8, 8, 16, 16, null);
            g.drawImage(look.skin(), 0, 0, 8, 8, 40, 8, 48, 16, null);
            g.dispose();
        }
        if (lookKnown(uuid)) FACES.put(uuid, new Kept<>(head, System.currentTimeMillis()));
        return head;
    }

    private static HttpRequest.Builder request(String path) {
        return HttpRequest.newBuilder(URI.create(BASE + path)).timeout(Duration.ofSeconds(10))
                .header("content-type", "application/json").header("user-agent", "KrovexLauncher");
    }
}
