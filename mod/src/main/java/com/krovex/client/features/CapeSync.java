package com.krovex.client.features;

import com.krovex.theme.json.Json;
import net.minecraft.client.MinecraftClient;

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
import java.util.concurrent.ConcurrentHashMap;

/**
 * Talks to the Krovex cape server (cape-server/ in the repo, a Cloudflare Worker):
 * - signs in once per game start, keeps the returned token in memory only. Microsoft accounts use Mojang's server-join
 *   check (the game's access token goes only to Mojang, the cape server gets a random one-time id and asks Mojang who
 *   joined with it). Offline accounts use /auth/offline: the Java offline UUID of the name plus a random secret kept in
 *   [user.home]/.krovex/offline-key.txt (first use claims the name, see {@link #account()});
 * - sends what you wear (cape, wings, hat, pet, trail) when it changes, and removes it when sharing is switched off;
 * - asks what the players around you wear, in batches of up to 100 ids, each answer kept for 5 minutes. This needs no
 *   sign-in and works whether or not you wear something yourself (switch "online" on the capes module);
 * - wearing nothing, it asks once per account and game start, on the first multiplayer world, whether the server still has
 *   something for you (taken off in the launcher or on the title screen). Only then does it sign in, to remove that;
 * - emotes: {@link #sendEmote} tells the server, {@link #emoteOf} says what a nearby Krovex player is doing (asked at
 *   most every 4 s, only while a player the server knows is within 48 blocks).
 * All requests run off the game thread; failures are quiet and retried later.
 */
public final class CapeSync {
    private CapeSync() {}

    /** The cape server; the system property is only for tests (point it at a dead address to see "Not connected"). */
    static final String BASE = System.getProperty("krovex.capeServer", "https://krovex-capes.krovex-capes.workers.dev");
    private static final long KEEP_NS = 5 * 60_000_000_000L, RETRY_NS = 10 * 60_000_000_000L;
    private static final long SIGN_RETRY_NS = 60_000_000_000L;
    private static final long EMOTE_POLL_NS = 4_000_000_000L, DUO_POLL_NS = 1_000_000_000L, EMOTE_KEEP_NS = 8_000_000_000L, EMOTE_SERVER_NS = 6_000_000_000L;
    private static final double EMOTE_RANGE_SQ = 48.0 * 48.0;

    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).build();
    // uuid -> {cape (Integer), fetchedAt (Long), wings (Integer), hat (Integer), pet (Integer), trail (Integer), sky of the wings (Integer)}
    private static final Map<UUID, Object[]> CACHE = new ConcurrentHashMap<>();
    private static final Map<UUID, Emote> EMOTES = new ConcurrentHashMap<>();
    /** Players the cape server knows (= they use Krovex and share something): the Krovex Badge, and whose emotes are asked for. */
    private static final java.util.Set<UUID> USERS = ConcurrentHashMap.newKeySet();

    private static volatile String token;
    private static volatile boolean busy;
    /** When a lookup / sending your outfit last failed: each waits by itself, so a failed sign-in does not stop you seeing others. */
    private static volatile long failedAt, sendFailedAt;
    private static volatile String sent = "";               // what the server has for you ("" = unknown, else see outfit())
    private static long lastLookup;
    private static String lastWant = "";
    private static long wantSince;

    /** What the server has for this account, asked without a sign-in while you wear nothing. Never used to draw anything. */
    static final int OWN_UNKNOWN = 0, OWN_NOTHING = 1, OWN_EMOTE = 2, OWN_WORN = 3;
    /** Counts account switches, so an answer that was asked for the old account is not taken for the new one. */
    private static volatile int accountNo;
    /** accountNo * 4 + one of OWN_...: an account switch makes it unknown by itself. */
    private static volatile int own;

    private static int own() { int o = own; return o >> 2 == accountNo ? o & 3 : OWN_UNKNOWN; }
    /** Seen with this account during this run: the sharing switch on / a cosmetic worn while it was on. */
    private static volatile boolean sharedOnce, woreOnce;

    // ------------------------------------------------------------------------------------------------ account state

    /** How this game is signed in to the Krovex server. Read from any thread. */
    public enum Account {
        /** Not tried yet (nothing needed the server so far). */
        UNKNOWN,
        /** Microsoft account, checked through Mojang. */
        MOJANG,
        /** Offline account, signed in with this PC's key. Other players see it flagged as offline. */
        OFFLINE,
        /** Offline account whose name was claimed by another PC first: nothing is shared, cosmetics stay local. */
        OFFLINE_NAME_TAKEN,
        /** Offline account with a name the server does not take (not 1-16 of A-Z a-z 0-9 _): cosmetics stay local. */
        OFFLINE_UNSUPPORTED,
        /** The last sign-in failed (server or Mojang not reachable, session not valid). Tried again after a minute. */
        UNREACHABLE
    }

    private static volatile Account account = Account.UNKNOWN;
    private static volatile long signFailedAt;

    public static Account account() { return account; }

    /** True when this game runs an offline (non-Microsoft) account, whether or not the sign-in worked. */
    public static boolean offlineAccount() {
        Account a = account;
        return a == Account.OFFLINE || a == Account.OFFLINE_NAME_TAKEN || a == Account.OFFLINE_UNSUPPORTED;
    }

    /** True when sharing cannot work for this account at all (pages should say "cosmetics stay on this PC only"). */
    public static boolean localOnly() {
        Account a = account;
        return a == Account.OFFLINE_NAME_TAKEN || a == Account.OFFLINE_UNSUPPORTED;
    }

    /** One plain line for the Cosmetics / Friends pages about the account ("" = nothing to say). */
    public static String accountNote() {
        return switch (account) {
            case OFFLINE -> "Offline account: other Krovex players see you marked as an offline player.";
            case OFFLINE_NAME_TAKEN -> "Another player already uses this offline name on Krovex, so your cosmetics stay on this PC only.";
            case OFFLINE_UNSUPPORTED -> "This offline name can't be used on Krovex (letters, numbers and _ only), so your cosmetics stay on this PC only.";
            case UNREACHABLE -> "Not connected to Krovex: " + reason + ". Trying again in a minute.";
            default -> "";
        };
    }

    /** Plain words for why the last sign-in failed (shown on the pages; never contains secrets). */
    private static volatile String reason = "the Krovex server could not be reached";

    private static void because(String plain) { reason = plain; }

    /** What the Cosmetics / Friends pages show in their connection chip. */
    public enum Conn { CONNECTED, CONNECTING, NOT_CONNECTED, LOCAL_ONLY, SHARING_OFF }

    private static volatile boolean waking;

    public static Conn connection() {
        if (!sharing()) return Conn.SHARING_OFF;
        if (localOnly()) return Conn.LOCAL_ONLY;
        if (token != null) return Conn.CONNECTED;
        if (account == Account.UNREACHABLE) return Conn.NOT_CONNECTED;
        return Conn.CONNECTING;
    }

    /** Short chip text. */
    public static String connectionLabel() {
        return switch (connection()) {
            case CONNECTED -> account == Account.OFFLINE ? "Connected (offline account)" : "Connected to Krovex";
            case CONNECTING -> "Connecting to Krovex...";
            case NOT_CONNECTED -> "Not connected";
            case LOCAL_ONLY -> "Only on this PC";
            case SHARING_OFF -> "Sharing is off";
        };
    }

    /** The longer text for the chip's hover tip. */
    public static String connectionDetail() {
        return switch (connection()) {
            case CONNECTED -> "Other Krovex players can see your cosmetics, and Friends works.";
            case CONNECTING -> "Signing in to the Krovex server...";
            case NOT_CONNECTED -> "Not connected to Krovex: " + reason + ". Other players don't see your cosmetics and Friends can't load. "
                    + "Trying again in a minute.";
            case LOCAL_ONLY -> accountNote();
            case SHARING_OFF -> "Turn sharing on to show your cosmetics to other Krovex players.";
        };
    }

    /** This account needs the Krovex server: it wears something, or Friends is on. */
    public static boolean inUse() { return wearsAnything() || Friends.on(); }

    /** Called by the pages every frame: starts a sign-in in the background if none was tried (cheap when nothing to do). */
    public static void wakeSignIn() {
        if (token != null || waking || !sharing() || localOnly()) return;
        if (account == Account.UNREACHABLE && System.nanoTime() - signFailedAt < SIGN_RETRY_NS) return;
        waking = true;
        Thread.ofVirtual().start(() -> { try { token(); } finally { waking = false; } });
    }

    // ------------------------------------------------------------------------------------------------ outfits

    /** True when you wear anything Krovex (cape, wings, hat, pet or trail). */
    static boolean wearsAnything() {
        return Features.on("capes") || Outfits.myWings() > 0 || Outfits.myHat() > 0 || Outfits.myPet() > 0 || Outfits.myTrail() > 0;
    }

    /** "Show mine and see others" is on (flag "online" on the capes module). Off = nobody's ids are looked up and nothing is sent. */
    private static boolean sharing() { return Features.flag("capes", "online", true); }

    private static int cached(UUID id, int slot, int none) {
        if (!sharing()) return none;
        Object[] e = CACHE.get(id);
        return e == null ? none : (Integer) e[slot];
    }

    /** The Krovex cape style another player wears: index into Capes.KEYS, Capes.CUSTOM_FLAG | rgb, Capes.SKY_FLAG | sky, or -1 = none / not known yet. */
    public static int styleOf(UUID id) { return cached(id, 0, -1); }

    /** Wings another player wears (index into Outfits.WING_KEYS, 0 = none). */
    public static int wingsOf(UUID id) { return cached(id, 2, 0); }

    /** The sky another player's "Your sky" wings show (index into SkyCloth.KINDS). */
    static int wingSkyOf(UUID id) { return cached(id, 6, SkyCloth.DEFAULT); }

    /** Hat another player wears (index into Outfits.HAT_KEYS, 0 = none). */
    public static int hatOf(UUID id) { return cached(id, 3, 0); }

    /** Shoulder pet another player wears (index into Outfits.PET_KEYS, 0 = none). */
    public static int petOf(UUID id) { return cached(id, 4, 0); }

    /** Trail another player wears (index into Outfits.TRAIL_KEYS, 0 = none). */
    public static int trailOf(UUID id) { return cached(id, 5, 0); }

    /** True when the cape server knows this player (they use Krovex). Cheap: a set lookup, safe every frame. */
    public static boolean isKrovexUser(UUID id) { return id != null && sharing() && USERS.contains(id); }

    /** Remembers one answer of /outfits: {@code v} = what this player wears, anything but a map = not known there. */
    private static void keep(UUID id, Object v, long now) {
        if (!(v instanceof Map<?, ?> o)) {
            CACHE.put(id, new Object[] {-1, now, 0, 0, 0, 0, SkyCloth.DEFAULT});
            USERS.remove(id);
            return;
        }
        int sky = o.get("wings") instanceof String w && w.startsWith("sky-") ? SkyCloth.index(w.substring(4)) : -1;
        CACHE.put(id, new Object[] {o.get("cape") instanceof String c ? Capes.styleOf(c) : -1, now,
                Outfits.indexOf(Outfits.WING_KEYS, o.get("wings")), Outfits.indexOf(Outfits.HAT_KEYS, o.get("hat")),
                Outfits.indexOf(Outfits.PET_KEYS, o.get("pet")), Outfits.indexOf(Outfits.TRAIL_KEYS, o.get("trail")),
                sky < 0 ? SkyCloth.DEFAULT : sky});
        USERS.add(id);
    }

    private static final java.util.Set<UUID> PROFILE_ASKED = ConcurrentHashMap.newKeySet();
    private static final Map<UUID, Long> PROFILE_FAILED = new ConcurrentHashMap<>();

    /**
     * What a friend wears, for the profile card on the Friends page (works outside a world and without wearing anything):
     * {cape style, wings, hat, pet, trail, sky of sky wings} like styleOf / wingsOf ..., or null while it is being looked up.
     */
    public static int[] profileOutfit(UUID id) {
        Object[] e = CACHE.get(id);
        long now = System.nanoTime();
        if (e != null && now - (Long) e[1] < KEEP_NS) return worn(e);
        Long failed = PROFILE_FAILED.get(id);
        if ((failed == null || now - failed > 30_000_000_000L) && PROFILE_ASKED.add(id)) Thread.ofVirtual().start(() -> {
            try {
                HttpResponse<String> r = HTTP.send(request("/outfits").POST(HttpRequest.BodyPublishers.ofString(uuidsJson(List.of(id)))).build(),
                        HttpResponse.BodyHandlers.ofString());
                if (r.statusCode() == 200) {
                    Object v = Json.parseObject(r.body()).get(id.toString().replace("-", ""));
                    long t = System.nanoTime();
                    keep(id, v, t);
                } else PROFILE_FAILED.put(id, System.nanoTime());
            } catch (Exception ex) {
                PROFILE_FAILED.put(id, System.nanoTime());
            } finally { PROFILE_ASKED.remove(id); }
        });
        return e == null ? null : worn(e);
    }

    private static int[] worn(Object[] e) {
        return new int[] {(Integer) e[0], (Integer) e[2], (Integer) e[3], (Integer) e[4], (Integer) e[5], (Integer) e[6]};
    }

    private static final String[] SLOTS = {"cape", "wings", "hat", "pet", "trail"};

    /** What you wear, as the server stores it ("-" = nothing, "off" = sharing is switched off: the server forgets your emote too). */
    private static String outfit() {
        if (!sharing()) return "off";
        if (!wearsAnything()) return "-";
        String cape = Features.on("capes") ? Capes.wireName() : "";     // the custom cape goes as "custom-rrggbb"
        String w = Outfits.myWings() == Outfits.WING_SKY ? "sky-" + Capes.skyKind() : Outfits.WING_KEYS[Outfits.myWings()], h = Outfits.HAT_KEYS[Outfits.myHat()];
        int pet = Outfits.myPet(), trail = Outfits.myTrail();
        return cape + "|" + (w == null ? "" : w) + "|" + (h == null ? "" : h)
                + "|" + (pet > 0 ? Outfits.PET_KEYS[pet] : "") + "|" + (trail > 0 ? Outfits.TRAIL_KEYS[trail] : "");
    }

    private static String outfitJson(String want) {
        String[] p = want.split("\\|", -1);
        StringBuilder sb = new StringBuilder("{");
        boolean first = true;
        for (int i = 0; i < SLOTS.length && i < p.length; i++) {
            if (p[i].isEmpty()) continue;
            sb.append(first ? "" : ",").append('"').append(SLOTS[i]).append("\":\"").append(p[i]).append('"');
            first = false;
        }
        return sb.append('}').toString();
    }

    // ------------------------------------------------------------------------------------------------ emotes

    /**
     * An emote somebody is doing. key = entry of Outfits.EMOTE_KEYS, index = its index there.
     * startNanos = when it started (System.nanoTime clock, estimated from the server's age for other players).
     * seenNanos = when THIS game first learned about it (for other players up to ~4 s after the start: play the
     * animation from seenNanos if it should be shown in full, from startNanos if it should be in sync).
     */
    public record Emote(String key, int index, long startNanos, long seenNanos) {}

    private static volatile long lastEmoteSent, lastEmotePoll, lastDuoPoll, emoteFailedAt;
    private static volatile boolean emoteBusy;

    /**
     * Starts an emote for you (key from Outfits.EMOTE_KEYS) or stops it (null, "" or "none"). Call on the game thread.
     * Your own emote is visible through {@link #emoteOf} at once; the server is told off-thread when sharing is on
     * (at most about once a second, extra calls only change the local state). Returns false for an unknown key.
     */
    public static boolean sendEmote(String key) {
        MinecraftClient mc = MinecraftClient.getInstance();
        UUID me = mc.player != null ? mc.player.getUuid() : null;
        boolean stop = key == null || key.isEmpty() || "none".equals(key);
        int index = stop ? -1 : Outfits.emoteIndex(key);
        if (!stop && index < 0) return false;
        long now = System.nanoTime();
        boolean had = me != null && EMOTES.containsKey(me);
        if (me != null) {
            if (stop) EMOTES.remove(me);
            else EMOTES.put(me, new Emote(key, index, now, now));
        }
        if (!sharing() || localOnly()) return true;
        if (stop && !had) return true;                                   // nothing to stop on the server
        if (!stop && now - lastEmoteSent < 1_100_000_000L) return true;  // the server takes one a second
        if (!stop) lastEmoteSent = now;
        String json = "{\"emote\":\"" + (stop ? "none" : key) + "\"}";
        Thread.ofVirtual().start(() -> {
            try { call("POST", "/emote", json); } catch (Exception ignored) { }
        });
        return true;
    }

    /** The emote this player is doing right now (yourself included), or null. Cheap: safe to call every frame. */
    public static Emote emoteOf(UUID id) {
        if (id == null) return null;
        Emote e = EMOTES.get(id);
        if (e == null) return null;
        if (System.nanoTime() - e.seenNanos() > EMOTE_KEEP_NS) { EMOTES.remove(id, e); return null; }
        return e;
    }

    /**
     * Asks which nearby Krovex players are doing an emote (game thread, called from tick): everybody in range every 4 s, and
     * while your hand is up for a high five, handshake or fist bump only those in front of you, once a second.
     */
    private static void pollEmotes(MinecraftClient mc, long now) {
        if (emoteBusy) return;
        boolean all = now - lastEmotePoll >= EMOTE_POLL_NS;
        if (!all && now - lastDuoPoll < DUO_POLL_NS || !sharing()) return;
        if (emoteFailedAt != 0 && now - emoteFailedAt < 60_000_000_000L) return;
        List<UUID> ask = Emotes.awaited(mc);
        if (all) {
            lastEmotePoll = now;
            for (var p : mc.world.getPlayers()) {
                if (ask.size() >= 100) break;
                if (p instanceof PreviewActor) continue;
                if (p == mc.player || p.squaredDistanceTo(mc.player) > EMOTE_RANGE_SQ) continue;
                if (USERS.contains(p.getUuid()) && !ask.contains(p.getUuid())) ask.add(p.getUuid());
            }
        }
        if (ask.isEmpty()) return;
        lastDuoPoll = now;
        emoteBusy = true;
        Thread.ofVirtual().start(() -> {
            try {
                HttpResponse<String> r = HTTP.send(request("/emotes").POST(HttpRequest.BodyPublishers.ofString(uuidsJson(ask))).build(),
                        HttpResponse.BodyHandlers.ofString());
                if (r.statusCode() != 200) { emoteFailedAt = System.nanoTime(); return; }
                emoteFailedAt = 0;
                Map<String, Object> got = Json.parseObject(r.body());
                long t = System.nanoTime();
                for (UUID id : ask) {
                    Emote old = EMOTES.get(id);
                    Object v = got.get(id.toString().replace("-", ""));
                    int index = v instanceof Map<?, ?> o ? Outfits.emoteIndex(o.get("emote")) : -1;
                    if (index < 0) {
                        // stopped (or never started): forget it unless the server would have dropped it by age anyway
                        if (old != null && t - old.startNanos() < EMOTE_SERVER_NS) EMOTES.remove(id, old);
                        continue;
                    }
                    Object age = ((Map<?, ?>) v).get("age_ms");
                    long ageMs = age instanceof Number n ? Math.clamp(n.longValue(), 0L, 60_000L) : 0L;
                    long start = t - ageMs * 1_000_000L;
                    String key = Outfits.EMOTE_KEYS[index];
                    // the same emote seen again (start within 1.5 s of what we have) keeps its first times
                    if (old != null && old.key().equals(key) && Math.abs(old.startNanos() - start) < 1_500_000_000L) continue;
                    EMOTES.put(id, new Emote(key, index, start, t));
                }
            } catch (Exception e) {
                emoteFailedAt = System.nanoTime();
            } finally { emoteBusy = false; }
        });
    }

    // ------------------------------------------------------------------------------------------------ sign-in

    /**
     * The cape server token, signing in first if needed. Blocking: call off the game thread.
     * Null when the sign-in did not work; {@link #account()} says why.
     */
    static String token() {
        String t = token;
        return t != null ? t : signIn();
    }

    static void dropToken() { token = null; }

    /** The game switched to another account: forget everything that belonged to the old one; the next use signs in again. */
    public static void accountChanged() {
        token = null;
        account = Account.UNKNOWN;
        sent = "";
        sharedOnce = woreOnce = false;
        accountNo++;
        signFailedAt = 0;
        failedAt = 0;
        sendFailedAt = 0;
        Friends.accountChanged();
    }

    /** The UUID Java gives an offline player of this name (MD5 name-based, version 3). */
    static UUID offlineUuid(String name) {
        return UUID.nameUUIDFromBytes(("OfflinePlayer:" + name).getBytes(StandardCharsets.UTF_8));
    }

    /** True for a session that signs in with the name and this PC's key (no Microsoft account behind it). */
    private static boolean offline(net.minecraft.client.session.Session session) {
        UUID me = session.getUuidOrNull();
        String name = session.getUsername();
        return me == null || me.version() != 4 || !com.krovex.client.gui.kx.KxAccount.hasSessionToken()
                || (name != null && me.equals(offlineUuid(name)));
    }

    private static synchronized String signIn() {
        if (token != null) return token;
        if (localOnly()) return null;
        long now = System.nanoTime();
        if (signFailedAt != 0 && now - signFailedAt < SIGN_RETRY_NS) return null;
        MinecraftClient mc = MinecraftClient.getInstance();
        try {
            var session = mc.getSession();
            UUID me = session.getUuidOrNull();
            String name = session.getUsername();
            boolean offline = offline(session);
            String t = offline ? signInOffline(name) : signInMojang(mc.getApiServices().sessionService(), me, name);
            if (mc.getSession() != session) return null;      // switched account meanwhile: this sign-in is the old one's
            if (t != null) {
                account = offline ? Account.OFFLINE : Account.MOJANG;
                signFailedAt = 0;
                token = t;
                return t;
            }
            if (!localOnly()) { account = Account.UNREACHABLE; signFailedAt = System.nanoTime(); }
        } catch (java.io.IOException e) {
            because("the Krovex server could not be reached (check your internet)");
            account = Account.UNREACHABLE;
            signFailedAt = System.nanoTime();
        } catch (Exception e) {
            because("the sign-in did not work (" + e.getClass().getSimpleName() + ")");
            account = Account.UNREACHABLE;
            signFailedAt = System.nanoTime();
        }
        return null;
    }

    private static boolean signWarned;

    /** One log line per game run when the sign-in of a Microsoft account fails, so the cause can be read later. Never logs secrets. */
    private static void signWarn(String what) {
        if (signWarned) return;
        signWarned = true;
        org.slf4j.LoggerFactory.getLogger("Krovex").warn("Krovex server sign-in failed: {}", what);
    }

    /** A Mojang-signed player key: what the game uses for chat signing. */
    private record Cert(java.security.PrivateKey privateKey, byte[] publicKey, byte[] signature, long expiresAt) {}

    /** The game's own player key pair (already fetched for chat), or one asked from Mojang when the game has none. */
    private static Cert playerCert(MinecraftClient mc) {
        try {
            var pair = mc.getProfileKeys().fetchKeyPair().get(12, java.util.concurrent.TimeUnit.SECONDS);
            if (pair.isPresent()) {
                var data = pair.get().publicKey().data();
                if (data.expiresAt().toEpochMilli() > System.currentTimeMillis() + 60_000)
                    return new Cert(pair.get().privateKey(), data.key().getEncoded(), data.keySignature(), data.expiresAt().toEpochMilli());
            }
        } catch (Exception | LinkageError ignored) {
            // no key from the game (a mod switched chat signing off): ask Mojang below
        }
        try {
            // the game's own Mojang API (authlib) asks for the key with its sign-in; Krovex never handles the access token
            var api = ((com.krovex.client.mixin.MinecraftClientUserApiAccess) mc).krovex$userApi();
            var r = api == null ? null : api.getKeyPair();
            if (r == null || r.keyPair() == null || r.keyPair().privateKey() == null || r.keyPair().publicKey() == null
                    || r.publicKeySignature() == null || r.expiresAt() == null) {
                because("Mojang did not give a sign-in key (if this keeps happening, restart the game from the launcher)");
                signWarn("Mojang gave no player key");
                return null;
            }
            var sigBuf = r.publicKeySignature().duplicate();
            byte[] sig = new byte[sigBuf.remaining()];
            sigBuf.get(sig);
            var factory = java.security.KeyFactory.getInstance("RSA");
            var privateKey = factory.generatePrivate(new java.security.spec.PKCS8EncodedKeySpec(pem(r.keyPair().privateKey())));
            return new Cert(privateKey, pem(r.keyPair().publicKey()), sig, java.time.Instant.parse(r.expiresAt()).toEpochMilli());
        } catch (Exception | LinkageError e) {
            because("Mojang could not be reached for a sign-in key");
            signWarn("could not get a player key (" + e.getClass().getSimpleName() + ")");
            return null;
        }
    }

    private static byte[] pem(String pem) {
        return java.util.Base64.getMimeDecoder().decode(pem.replaceAll("-----[A-Z ]+-----", "").trim());
    }

    /**
     * Sign-in that needs no call from the Krovex server to Mojang (Mojang blocks Cloudflare, where that server runs):
     * the server gets the player key Mojang signed for this account, a proof made with that key over the server's
     * one-time id, and the profile Mojang signed (id + name). It checks all three with Mojang's public keys.
     * The access token is never read by Krovex, and the private key never leaves this PC.
     */
    private static String signInCert(MinecraftClient mc, com.mojang.authlib.minecraft.MinecraftSessionService sessions, UUID me) throws Exception {
        Cert cert = playerCert(mc);
        if (cert == null) return null;
        var result = sessions.fetchProfile(me, true);
        com.mojang.authlib.properties.Property textures = null;
        if (result != null && result.profile() != null)
            for (var prop : result.profile().properties().get("textures")) if (prop.hasSignature()) { textures = prop; break; }
        if (textures == null) { because("Mojang did not send your signed profile"); signWarn("Mojang gave no signed profile"); return null; }
        HttpResponse<String> start = HTTP.send(request("/auth/start").POST(HttpRequest.BodyPublishers.noBody()).build(), HttpResponse.BodyHandlers.ofString());
        if (start.statusCode() != 200) { because("the Krovex server is not answering (HTTP " + start.statusCode() + ")"); signWarn("server /auth/start HTTP " + start.statusCode()); return null; }
        if (!(Json.parseObject(start.body()).get("serverId") instanceof String sid) || !sid.matches("[0-9a-f]{32}")) return null;
        var signer = java.security.Signature.getInstance("SHA256withRSA");
        signer.initSign(cert.privateKey());
        signer.update(("krovex-capes:" + sid).getBytes(StandardCharsets.UTF_8));
        var b64 = java.util.Base64.getEncoder();
        String body = "{\"serverId\":\"" + sid + "\",\"uuid\":\"" + me.toString().replace("-", "") + "\",\"expiresAt\":" + cert.expiresAt()
                + ",\"publicKey\":\"" + b64.encodeToString(cert.publicKey()) + "\",\"keySignature\":\"" + b64.encodeToString(cert.signature())
                + "\",\"proof\":\"" + b64.encodeToString(signer.sign()) + "\",\"textures\":" + Json.write(textures.value(), false)
                + ",\"texturesSignature\":" + Json.write(textures.signature(), false) + "}";
        HttpResponse<String> fin = HTTP.send(request("/auth/cert").POST(HttpRequest.BodyPublishers.ofString(body)).build(), HttpResponse.BodyHandlers.ofString());
        if (fin.statusCode() != 200) {
            String why = fin.body() == null ? "" : fin.body().replaceAll("[^A-Za-z0-9 ,.:{}\"_-]", "");
            because("the Krovex server did not accept the sign-in (HTTP " + fin.statusCode() + ")");
            signWarn("server /auth/cert HTTP " + fin.statusCode() + " " + (why.length() > 120 ? why.substring(0, 120) : why));
            return null;
        }
        return Json.parseObject(fin.body()).get("token") instanceof String s ? s : null;
    }

    /** Microsoft account sign-in; returns the cape server token or null (reason in {@link #reason}). */
    private static String signInMojang(com.mojang.authlib.minecraft.MinecraftSessionService sessions, UUID me, String name) throws Exception {
        try {
            String viaCert = signInCert(MinecraftClient.getInstance(), sessions, me);
            if (viaCert != null) return viaCert;
        } catch (java.io.IOException e) {
            because("the Krovex server could not be reached (check your internet)");
            signWarn("certificate sign-in error (" + e.getClass().getSimpleName() + ")");
        } catch (Exception | LinkageError e) {
            because("the sign-in did not work (" + e.getClass().getSimpleName() + ")");
            signWarn("certificate sign-in error (" + e.getClass().getSimpleName() + ")");
        }
        // the old join + /auth/finish route is not tried: Mojang blocks the server's half of it, so it always failed
        return null;
    }

    /**
     * Offline accounts: the server takes the Java offline UUID of the name plus this PC's secret. The first PC to use
     * a name owns it; a 403 means another PC did (then nothing is shared for the rest of this game run).
     */
    private static String signInOffline(String name) throws Exception {
        if (!offlineName(name)) { account = Account.OFFLINE_UNSUPPORTED; return null; }
        String secret = offlineSecret();
        if (secret == null) { because("this PC's offline key could not be saved"); return null; }
        String uuid = offlineUuid(name).toString().replace("-", "");
        HttpResponse<String> r = HTTP.send(request("/auth/offline").POST(HttpRequest.BodyPublishers.ofString(
                "{\"name\":\"" + name + "\",\"uuid\":\"" + uuid + "\",\"secret\":\"" + secret + "\"}")).build(), HttpResponse.BodyHandlers.ofString());
        if (r.statusCode() == 403) { account = Account.OFFLINE_NAME_TAKEN; return null; }
        if (r.statusCode() == 400) { account = Account.OFFLINE_UNSUPPORTED; return null; }
        if (r.statusCode() != 200) { because("the Krovex server is not answering (HTTP " + r.statusCode() + ")"); return null; }
        Object t = Json.parseObject(r.body()).get("token");
        return t instanceof String s ? s : null;
    }

    private static boolean offlineName(String name) { return name != null && name.matches("[A-Za-z0-9_]{1,16}"); }

    private static Path offlineKey() { return Path.of(System.getProperty("user.home"), ".krovex", "offline-key.txt"); }

    /**
     * This PC's offline-account secret: 64 hex characters in [user.home]/.krovex/offline-key.txt, made once.
     * It is only ever sent to the Krovex server's /auth/offline and never logged.
     */
    private static String offlineSecret() {
        try {
            Path file = offlineKey();
            if (Files.isRegularFile(file)) {
                String s = Files.readString(file, StandardCharsets.UTF_8).trim();
                if (s.matches("[A-Za-z0-9_-]{32,128}")) return s;
            }
            byte[] raw = new byte[32];
            new java.security.SecureRandom().nextBytes(raw);
            String s = java.util.HexFormat.of().formatHex(raw);
            Files.createDirectories(file.getParent());
            Files.writeString(file, s, StandardCharsets.UTF_8);
            return s;
        } catch (Exception e) {
            return null;
        }
    }

    /** An authorised request (signs in when needed, once more after a 401). Blocking; null = not signed in. */
    static HttpResponse<String> call(String method, String path, String json) throws Exception {
        String t = token();
        if (t == null) return null;
        HttpResponse<String> r = HTTP.send(authed(method, path, json, t), HttpResponse.BodyHandlers.ofString());
        if (r.statusCode() == 401) {        // token ran out: sign in again once
            token = null;
            t = token();
            if (t == null) return r;
            r = HTTP.send(authed(method, path, json, t), HttpResponse.BodyHandlers.ofString());
        }
        return r;
    }

    private static HttpRequest authed(String method, String path, String json, String t) {
        var b = request(path).header("authorization", "Bearer " + t);
        return (json == null ? b.method(method, HttpRequest.BodyPublishers.noBody()) : b.method(method, HttpRequest.BodyPublishers.ofString(json))).build();
    }

    private static HttpRequest.Builder request(String path) {
        return HttpRequest.newBuilder(URI.create(BASE + path)).timeout(Duration.ofSeconds(10))
                .header("content-type", "application/json").header("user-agent", "KrovexClient");
    }

    private static String uuidsJson(List<UUID> ids) {
        StringBuilder sb = new StringBuilder("{\"uuids\":[");
        for (int i = 0; i < ids.size(); i++) sb.append(i == 0 ? "" : ",").append('"').append(ids.get(i).toString().replace("-", "")).append('"');
        return sb.append("]}").toString();
    }

    // ------------------------------------------------------------------------------------------------ tick

    /**
     * May this outfit be sent now? Something worn: always. Nothing worn or sharing off: only when there can be something to
     * remove, because sending signs in, and a player who never shared anything is never signed in for this. {@code tried} =
     * a sign-in was started already and failed.
     */
    static boolean maySend(String want, boolean inWorld, boolean signedIn, String sent, int own, boolean sharedOnce, boolean woreOnce, boolean tried) {
        boolean off = want.equals("off");
        if (!off && !want.equals("-")) return inWorld;
        // on the title screen only what this run shared is taken back: a game that starts with sharing off sends nothing there
        if (!inWorld && (off ? !sharedOnce : sent.isEmpty())) return false;
        if (signedIn || !sent.isEmpty()) return true;
        return off ? sharedOnce && (woreOnce || own >= OWN_EMOTE || tried) : own == OWN_WORN;
    }

    /** What one answer of /outfits says about your own account. */
    static int ownState(Object v) {
        if (!(v instanceof Map<?, ?> o)) return OWN_NOTHING;
        for (String slot : SLOTS) if (o.get(slot) instanceof String s && !s.isEmpty()) return OWN_WORN;
        return OWN_EMOTE;                                   // known there for an emote of the last days, wears nothing
    }

    /** The id the server keeps this account under (not the one a server gave you in the world), or null = it cannot have one. */
    private static UUID ownId(net.minecraft.client.session.Session session, boolean offline) {
        return !offline ? session.getUuidOrNull() : offlineName(session.getUsername()) ? offlineUuid(session.getUsername()) : null;
    }

    public static void tick(MinecraftClient mc) {
        SkyCloth.tick();
        boolean inWorld = mc.player != null && mc.world != null;
        long now = System.nanoTime();
        String want = outfit();
        if (!want.equals("off")) sharedOnce = true;
        if (!want.equals("off") && !want.equals("-")) woreOnce = true;
        // wait until the outfit has stood still for a moment (dragging the custom cape colour changes it every frame)
        if (!want.equals(lastWant)) { lastWant = want; wantSince = now; }
        if (inWorld) pollEmotes(mc, now);
        if (busy) return;
        boolean settled = now - wantSince > 1_200_000_000L;
        boolean mayRetry = sendFailedAt == 0 || now - sendFailedAt >= RETRY_NS;
        int who = accountNo;
        if (settled && mayRetry && !want.equals(sent) && !localOnly()
                && maySend(want, inWorld, token != null, sent, own(), sharedOnce, woreOnce, account == Account.UNREACHABLE)) {
            busy = true;
            Thread.ofVirtual().start(() -> {
                try {
                    String t = token();
                    if (t != null) {
                        int code = HTTP.send(authed("PUT", "/outfit", want.equals("off") ? "{\"share\":false}" : want.equals("-") ? "{}" : outfitJson(want), t),
                                HttpResponse.BodyHandlers.ofString()).statusCode();
                        if (who != accountNo) return;                 // switched account meanwhile: the new one sends its own
                        if (code == 401) token = null;
                        else if (code == 200) sent = want;
                        else sendFailedAt = System.nanoTime();
                    } else if (localOnly()) sent = want;
                    else sendFailedAt = System.nanoTime();
                } catch (Exception e) {
                    sendFailedAt = System.nanoTime();
                } finally { busy = false; }
            });
            return;
        }
        if (!inWorld || !sharing() || now - lastLookup < 3_000_000_000L || failedAt != 0 && now - failedAt < RETRY_NS) return;
        lastLookup = now;
        if (CACHE.size() > 4000) CACHE.values().removeIf(e -> now - (Long) e[1] > KEEP_NS);
        // wearing nothing and not signed in: does the server still have something from earlier? (not in singleplayer)
        boolean left = own() == OWN_UNKNOWN && settled && want.equals("-") && token == null && sent.isEmpty() && !localOnly()
                && !mc.isInSingleplayer();
        boolean offline = left && offline(mc.getSession());
        UUID me = left ? ownId(mc.getSession(), offline) : null;
        List<UUID> ask = new ArrayList<>();
        for (var p : mc.world.getPlayers()) {
            if (p instanceof PreviewActor) continue;
            if (p == mc.player) continue;
            if (p.getUuid().version() != 4 && p.getUuid().version() != 3) continue;        // a server's own figure, not a player
            Object[] e = CACHE.get(p.getUuid());
            if (e == null || now - (Long) e[1] > KEEP_NS) ask.add(p.getUuid());
            if (ask.size() >= (me == null ? 100 : 99)) break;      // the server takes 100 ids
        }
        if (ask.isEmpty() && me == null) return;
        busy = true;
        Thread.ofVirtual().start(() -> {
            try {
                // an offline name is only this PC's once it has a key: without one nothing there can be yours
                boolean askMe = me != null && (!offline || Files.isRegularFile(offlineKey()));
                if (me != null && !askMe) own = who * 4 + OWN_NOTHING;
                List<UUID> ids = new ArrayList<>(ask);
                if (askMe) ids.add(me);
                if (ids.isEmpty()) return;
                HttpResponse<String> r = HTTP.send(request("/outfits").POST(HttpRequest.BodyPublishers.ofString(uuidsJson(ids))).build(),
                        HttpResponse.BodyHandlers.ofString());
                if (r.statusCode() != 200) { failedAt = System.nanoTime(); return; }
                Map<String, Object> got = Json.parseObject(r.body());
                long t = System.nanoTime();
                for (UUID id : ask) {
                    Object v = got.get(id.toString().replace("-", ""));
                    keep(id, v, t);
                }
                // not kept with the others: what you wear is what this game says, never the server
                if (askMe) own = who * 4 + ownState(got.get(me.toString().replace("-", "")));
            } catch (Exception e) {
                failedAt = System.nanoTime();
            } finally { busy = false; }
        });
    }
}
