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
 * - sends what you wear (cape, wings, hat, pet, trail) and your Player Animations styles when they change, and removes them
 *   when sharing is switched off;
 * - asks what the players around you wear, in batches of up to 100 ids, each answer kept for 5 minutes. This needs no
 *   sign-in and works whether or not you wear something yourself (switch "online" on the capes module);
 * - wearing nothing, it asks once per account and game start, on the first multiplayer world, whether the server still has
 *   something for you (taken off in the launcher or on the title screen). Only then does it sign in, to remove that;
 * - emotes: {@link #sendEmote} tells the server, {@link #emoteOf} says what a nearby Krovex player is doing (asked at
 *   most every 4 s, only while a player the server knows is within 48 blocks; every 2 s for a minute after a dance near you began).
 * All requests run off the game thread; failures are quiet and retried later.
 */
public final class CapeSync {
    private CapeSync() {}

    /** The cape server; the system property is only for tests (point it at a dead address to see "Not connected"). */
    static final String BASE = System.getProperty("krovex.capeServer", "https://krovex-capes.krovex-capes.workers.dev");
    private static final long KEEP_NS = 5 * 60_000_000_000L, NEAR_NS = 60_000_000_000L, RIDE_NS = 20_000_000_000L, AGAIN_NS = 10 * 60_000_000_000L, RETRY_NS = 10 * 60_000_000_000L;
    private static final long SIGN_RETRY_NS = 60_000_000_000L;
    private static final long EMOTE_POLL_NS = 4_000_000_000L, DUO_POLL_NS = 1_000_000_000L, EMOTE_KEEP_NS = 8_000_000_000L, EMOTE_SERVER_NS = 6_000_000_000L;
    /** Dances go on: the server keeps one for 30 s, so your own is sent again in time, and others' are asked for more often. */
    private static final long DANCE_POLL_NS = 2_000_000_000L, DANCE_AGAIN_NS = 25_000_000_000L, DANCE_KEEP_NS = 32_000_000_000L, EMOTE_GAP_NS = 1_100_000_000L;
    private static final double EMOTE_RANGE_SQ = 48.0 * 48.0;

    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).build();
    // uuid -> {cape (Integer), fetchedAt (Long), wings (Integer), hat (Integer), pet (Integer), trail (Integer), sky of the wings (Integer),
    //          Player Animations styles (int[] of PlayerAnims.parse, or null), Weapon Skins (WeaponSkins.Theirs, or null)}
    private static final Map<UUID, Object[]> CACHE = new ConcurrentHashMap<>();
    private static final Map<UUID, Emote> EMOTES = new ConcurrentHashMap<>();
    /** Players the cape server knows (= they use Krovex and share something): the Krovex Badge, and whose emotes are asked for. */
    private static final java.util.Set<UUID> USERS = ConcurrentHashMap.newKeySet();

    private static volatile String token;
    private static volatile boolean busy;
    /** When a lookup / sending your outfit last failed: each waits by itself, so a failed sign-in does not stop you seeing others. */
    private static volatile long failedAt, sendFailedAt;
    private static volatile String sent = "";               // what the server has for you ("" = unknown, else see outfit())
    /** When the server last took your outfit. */
    private static volatile long sentAt;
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
            case SHARING_OFF -> "Turn sharing on to show your cosmetics and animations to other Krovex players and to see theirs.";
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

    /** True when there is anything of yours to show: a cape, wings, hat, pet, trail, Player Animations styles or Weapon Skins. */
    static boolean wearsAnything() {
        return Features.on("capes") || Outfits.myWings() > 0 || Outfits.myHat() > 0 || Outfits.myPet() > 0 || Outfits.myTrail() > 0
                || !PlayerAnims.wire().isEmpty() || !WeaponSkins.wire().isEmpty();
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

    /** The Player Animations styles another player shares ({@link PlayerAnims#parse}), or null. Cheap: safe every tick. */
    static int[] animsOf(UUID id) {
        if (!sharing()) return null;
        Object[] e = CACHE.get(id);
        return e == null ? null : (int[]) e[7];
    }

    /** The Weapon Skins another player shares, or null. Cheap: safe every frame. */
    static WeaponSkins.Theirs skinsOf(UUID id) {
        if (!sharing()) return null;
        Object[] e = CACHE.get(id);
        return e == null ? null : (WeaponSkins.Theirs) e[8];
    }

    /** True when the cape server knows this player (they use Krovex). Cheap: a set lookup, safe every frame. */
    public static boolean isKrovexUser(UUID id) { return id != null && sharing() && USERS.contains(id); }

    /** Remembers one answer of /outfits: {@code v} = what this player wears, anything but a map = not known there. */
    private static void keep(UUID id, Object v, long now) {
        if (!(v instanceof Map<?, ?> o)) {
            CACHE.put(id, new Object[] {-1, now, 0, 0, 0, 0, SkyCloth.DEFAULT, null, null});
            USERS.remove(id);
            return;
        }
        int sky = o.get("wings") instanceof String w && w.startsWith("sky-") ? SkyCloth.index(w.substring(4)) : -1;
        CACHE.put(id, new Object[] {o.get("cape") instanceof String c ? Capes.styleOf(c) : -1, now,
                Outfits.indexOf(Outfits.WING_KEYS, o.get("wings")), Outfits.indexOf(Outfits.HAT_KEYS, o.get("hat")),
                Outfits.indexOf(Outfits.PET_KEYS, o.get("pet")), Outfits.indexOf(Outfits.TRAIL_KEYS, o.get("trail")),
                sky < 0 ? SkyCloth.DEFAULT : sky, PlayerAnims.parse(o.get("anim")), WeaponSkins.parse(o.get("skins"))});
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

    private static final String[] SLOTS = {"cape", "wings", "hat", "pet", "trail", "anim", "skins"};

    /** What you wear, as the server stores it ("-" = nothing, "off" = sharing is switched off: the server forgets your emote too). */
    private static String outfit() {
        if (!sharing()) return "off";
        if (!wearsAnything()) return "-";
        String cape = Features.on("capes") ? Capes.wireName() : "";     // the custom cape goes as "custom-rrggbb"
        String w = Outfits.myWings() == Outfits.WING_SKY ? "sky-" + Capes.skyKind() : Outfits.WING_KEYS[Outfits.myWings()], h = Outfits.HAT_KEYS[Outfits.myHat()];
        int pet = Outfits.myPet(), trail = Outfits.myTrail();
        return cape + "|" + (w == null ? "" : w) + "|" + (h == null ? "" : h)
                + "|" + (pet > 0 ? Outfits.PET_KEYS[pet] : "") + "|" + (trail > 0 ? Outfits.TRAIL_KEYS[trail] : "") + "|" + PlayerAnims.wire()
                + "|" + WeaponSkins.wire();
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
     * untilNanos = forgotten then, if nothing new is heard about it.
     */
    public record Emote(String key, int index, long startNanos, long seenNanos, long untilNanos) {}

    private static volatile long lastEmoteSent, lastEmotePoll, lastDuoPoll, emoteFailedAt;
    private static volatile boolean emoteBusy;
    // what goes out about your own emote: always in order and only the newest (a "none" may never overtake the start)
    private static final Object EMOTE_OUT = new Object();
    private static String emoteNext;
    private static int emoteNo;
    private static volatile boolean emoteOut;
    /** The dance the server has for you (null = not known there), whether it may still have one, and when to try again after a failure. */
    private static volatile String danceThere;
    private static boolean danceSent;
    private static volatile long danceRetryAt;
    private static int danceFails;
    private static UUID emoteMe;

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
        boolean dance = !stop && EmotePoses.dance(index);
        if (me == null && stop) me = emoteMe;                            // left the world in the middle of a dance
        boolean had = danceSent || me != null && EMOTES.containsKey(me);
        if (me != null) {
            if (stop) EMOTES.remove(me);
            else EMOTES.put(emoteMe = me, new Emote(key, index, now, now, now + (dance ? Long.MAX_VALUE / 4 : EMOTE_KEEP_NS)));
        }
        danceThere = null;
        danceRetryAt = 0;
        danceFails = 0;
        if (stop) danceSent = false;
        if (!sharing() || localOnly()) return true;
        if (stop && !had) return true;                                   // nothing to stop on the server
        if (!stop && now - lastEmoteSent < EMOTE_GAP_NS) {               // the server takes one a second
            if (danceSent) post("none");                                 // but the dance before must not go on there
            danceSent = false;
            return true;                                                 // a dance is sent a moment later: keepDance
        }
        if (!stop) lastEmoteSent = now;
        danceSent = dance;
        post(stop ? "none" : key);
        return true;
    }

    /** Every tick while you dance: tells the server when it does not know yet, and again before it would forget it. */
    static void keepDance(String key) {
        if (!sharing()) { danceThere = null; return; }                    // switched on again: told at once
        long now = System.nanoTime(), since = now - lastEmoteSent;
        if (since < EMOTE_GAP_NS || emoteOut || key.equals(danceThere) && since < DANCE_AGAIN_NS) return;
        if (danceRetryAt != 0 && now < danceRetryAt || localOnly()) return;
        lastEmoteSent = now;
        danceSent = true;
        post(key);
    }

    /** A dance that was started in the Lobby (nobody ends it there) must not go on when you come into a world. */
    static void endLobbyDance() { if (danceSent) sendEmote(null); }

    /** Somebody who dances walked away: over here at once; the next answer of the server says whether they really go on. */
    static void dropDance(UUID id) { EMOTES.remove(id); }

    /** The server tells its time with every answer: takes it as the clock all dancers follow. */
    private static void clock(HttpResponse<String> r, long sentMs, long sentNanos) {
        long at = r.headers().firstValueAsLong("x-krovex-now").orElse(0);
        if (at > 0) EmoteDuo.sync(at / 1e3, sentMs / 1e3, (System.nanoTime() - sentNanos) / 1e9);
    }

    private static void post(String key) {
        synchronized (EMOTE_OUT) {
            emoteNext = key;
            emoteNo++;
            if (emoteOut) return;
            emoteOut = true;
        }
        Thread.ofVirtual().start(() -> {
            while (true) {
                String k;
                int no;
                synchronized (EMOTE_OUT) {
                    k = emoteNext;
                    no = emoteNo;
                    emoteNext = null;
                    if (k == null) { emoteOut = false; return; }
                }
                int code = 0;
                try {
                    HttpResponse<String> r = call("POST", "/emote", "{\"emote\":\"" + k + "\"}");
                    if (r != null) code = r.statusCode();
                } catch (Exception | LinkageError ignored) { }
                synchronized (EMOTE_OUT) {
                    if (no != emoteNo || !EmotePoses.dance(Outfits.emoteIndex(k))) continue;
                    danceThere = code == 200 ? k : null;
                    danceRetryAt = code == 200 ? 0 : System.nanoTime() + (code == 429 ? EMOTE_GAP_NS : code == 400 ? 60_000_000_000L
                            : ++danceFails == 1 ? 3_000_000_000L : 15_000_000_000L);        // soon the first time: before others lose it
                    if (code == 200) danceFails = 0;
                }
            }
        });
    }

    /** The emote this player is doing right now (yourself included), or null. Cheap: safe to call every frame. */
    public static Emote emoteOf(UUID id) {
        if (id == null) return null;
        Emote e = EMOTES.get(id);
        if (e == null || !sharing() && !id.equals(emoteMe)) return null;
        if (System.nanoTime() - e.untilNanos() > 0) { EMOTES.remove(id, e); return null; }
        return e;
    }

    /**
     * Asks which nearby Krovex players are doing an emote (game thread, called from tick): everybody in range every 4 s
     * (2 s for a minute after a dance began, so that starting and stopping shows soon), and
     * while your hand is up for a high five, handshake or fist bump only those in front of you, once a second.
     */
    private static void pollEmotes(MinecraftClient mc, long now) {
        if (emoteBusy) return;
        boolean all = now - lastEmotePoll >= (Emotes.danceNews(now) ? DANCE_POLL_NS : EMOTE_POLL_NS);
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
                long sentMs = System.currentTimeMillis(), sentNanos = System.nanoTime();
                HttpResponse<String> r = HTTP.send(request("/emotes").POST(HttpRequest.BodyPublishers.ofString(uuidsJson(ask))).build(),
                        HttpResponse.BodyHandlers.ofString());
                if (r.statusCode() != 200) { emoteFailedAt = System.nanoTime(); return; }
                emoteFailedAt = 0;
                clock(r, sentMs, sentNanos);
                heard(ask, Json.parseObject(r.body()), System.nanoTime());
            } catch (Exception e) {
                emoteFailedAt = System.nanoTime();
            } finally { emoteBusy = false; }
        });
    }

    /** One answer of /emotes about the players in {@code ask}, at {@code t}. */
    static void heard(List<UUID> ask, Map<String, Object> got, long t) {
        for (UUID id : ask) {
            Emote old = EMOTES.get(id);
            Object v = got.get(id.toString().replace("-", ""));
            int index = v instanceof Map<?, ?> o ? Outfits.emoteIndex(o.get("emote")) : -1;
            if (index < 0) {
                // stopped (or never started): forget it unless the server would have dropped it by age anyway (a dance is over when it is gone there)
                if (old != null && (EmotePoses.dance(old.index()) || t - old.startNanos() < EMOTE_SERVER_NS)) EMOTES.remove(id, old);
                continue;
            }
            Object age = ((Map<?, ?>) v).get("age_ms");
            long ageMs = age instanceof Number n ? Math.clamp(n.longValue(), 0L, 60_000L) : 0L;
            long start = t - ageMs * 1_000_000L;
            String key = Outfits.EMOTE_KEYS[index];
            if (EmotePoses.dance(index)) {                        // sent again every 25 s: the same dance goes on
                boolean goesOn = old != null && old.index() == index;
                EMOTES.put(id, new Emote(key, index, goesOn ? old.startNanos() : start, goesOn ? old.seenNanos() : t, Math.max(start + DANCE_KEEP_NS, t + 5_000_000_000L)));
                continue;
            }
            // the same emote seen again (start within 1.5 s of what we have) keeps its first times
            if (old != null && old.key().equals(key) && Math.abs(old.startNanos() - start) < 1_500_000_000L) continue;
            EMOTES.put(id, new Emote(key, index, start, t, t + EMOTE_KEEP_NS));
        }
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
        forget();
        Friends.accountChanged();
    }

    private static void forget() {
        token = null;
        account = Account.UNKNOWN;
        sent = "";
        sharedOnce = woreOnce = danceSent = false;
        danceThere = null;
        accountNo++;
        signFailedAt = 0;
        failedAt = 0;
        sendFailedAt = 0;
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

    /** After {@link #deleteMe}: nobody signs in until Friends or sharing is switched on again ({@code GONE} = not even then, it is still running). */
    private static final int OPEN = 0, WAIT = 1, GONE = 2;
    private static volatile int shut;

    private static synchronized String signIn() {
        if (token != null) return token;
        if (localOnly() || shut == GONE) return null;
        if (shut == WAIT) {
            if (!sharing() && !Friends.on()) return null;
            shut = OPEN;
        }
        String mine = myId();
        long gone = DeletedData.at(mine);
        if (gone > 0) {
            if ((long) Features.value("capes", DeletedData.SEEN, 0) != gone) {      // deleted in another instance: it is off here too
                shut = WAIT;
                because("you deleted your Krovex data");
                MinecraftClient.getInstance().execute(() -> Privacy.deletedElsewhere(gone));
                return null;
            }
            DeletedData.clear(mine);                    // it was off here, and you switched something on again
        }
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

    /** The id the Krovex server knows this account under, 32 hex ("" = none). */
    static String myId() {
        var session = MinecraftClient.getInstance().getSession();
        UUID id = session == null ? null : ownId(session, offline(session));
        return id == null ? "" : id.toString().replace("-", "");
    }

    /**
     * Deletes everything the server has about this account; "" = done, else a plain sentence. Blocking. From the question on nothing else signs in
     * (another answer that comes back "not signed in" would make the account anew), and the caller ends it with {@link #deleteOver}.
     */
    static String deleteMe() {
        if (localOnly()) return "The Krovex server has nothing about this account.";
        int who = accountNo;
        String mine = myId();
        boolean done = false;
        deleting = true;
        try {
            for (int i = 0; i < 100 && busy; i++) Thread.sleep(50);           // an outfit that is on its way would come back after it
            for (int i = 0; i < 2; i++) {
                String t = token();
                if (t == null) {
                    return localOnly() ? "The Krovex server has nothing about this account."
                            : account == Account.UNREACHABLE ? accountNote() : "Could not sign in to the Krovex server. Try again in a moment.";
                }
                shut = GONE;
                DeletedData.mark(mine);                 // before it is gone: other instances and the launcher must not sign in again
                int code = HTTP.send(authed("DELETE", "/me", null, t), HttpResponse.BodyHandlers.ofString()).statusCode();
                if (code == 401 && i == 0) { shut = OPEN; token = null; DeletedData.clear(mine); continue; }     // it ran out: once more with a new one
                if (code == 404) return "The Krovex server can't do this yet. Nothing was deleted.";
                if (code != 200) return "The Krovex server did not answer. Try again in a moment.";
                if (who != accountNo) return "You switched to another account meanwhile. The data of the account before is deleted.";
                done = true;
                return "";
            }
            return "Could not sign in to the Krovex server. Try again in a moment.";
        } catch (InterruptedException | java.io.IOException e) {
            return "The Krovex server could not be reached. Try again in a moment.";
        } finally {
            if (!done) { shut = OPEN; DeletedData.clear(mine); }
        }
    }

    private static volatile boolean deleting;

    /** Game thread, after {@link #deleteMe} (and after Friends and sharing are off when it worked). */
    static void deleteOver(boolean deleted) {
        deleting = false;
        if (!deleted) return;
        forget();
        EMOTES.clear();
        shut = WAIT;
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
        if (busy || deleting) return;
        boolean settled = now - wantSince > 1_200_000_000L;
        boolean mayRetry = sendFailedAt == 0 || now - sendFailedAt >= RETRY_NS;
        int who = accountNo;
        // a second game of the same account (or a server that did not know animations or skins yet) can take your styles off: send them again now and then
        boolean again = inWorld && want.equals(sent) && now - sentAt > AGAIN_NS && !mc.isInSingleplayer()
                && (!PlayerAnims.wire().isEmpty() || !WeaponSkins.wire().isEmpty());
        if (settled && mayRetry && (!want.equals(sent) || again) && !localOnly()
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
                        else if (code == 200) { sentAt = System.nanoTime(); sent = want; }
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
        int max = me == null ? 100 : 99;                       // the server takes 100 ids
        List<UUID> ask = new ArrayList<>(), ride = new ArrayList<>();
        for (var p : mc.world.getPlayers()) {
            if (p instanceof PreviewActor) continue;
            if (p == mc.player) continue;
            if (p.getUuid().version() != 4 && p.getUuid().version() != 3) continue;        // a server's own figure, not a player
            Object[] e = CACHE.get(p.getUuid());
            // players close by are asked about every minute, so a new cape or animation shows soon; when one of them is due, the
            // others close by ride along in the same question: about one a minute, however many they are
            boolean near = p.squaredDistanceTo(mc.player) < EMOTE_RANGE_SQ;
            long age = e == null ? Long.MAX_VALUE : now - (Long) e[1];
            if (age > (near ? NEAR_NS : KEEP_NS)) ask.add(p.getUuid());
            else if (near && age > RIDE_NS) ride.add(p.getUuid());
            if (ask.size() >= max) break;
        }
        if (!ask.isEmpty()) for (UUID id : ride) { if (ask.size() >= max) break; ask.add(id); }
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
