package com.krovex.client.lobby;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.krovex.client.features.CapeSync;
import com.krovex.client.features.Capes;
import com.krovex.client.features.EmotePoses;
import com.krovex.client.features.Features;
import com.krovex.client.features.Friends;
import com.krovex.client.features.Outfits;
import com.krovex.client.features.Party;
import com.krovex.client.features.StreamerMode;
import com.krovex.client.gui.kx.KxAccount;
import com.krovex.client.gui.kx.KxPrefs;
import com.krovex.client.gui.kx.SkinFiles;
import com.krovex.client.lobby.LobbyFigure.Picture;
import com.krovex.client.lobby.LobbyPeople.Person;
import com.krovex.client.lobby.live.LobbyLive;
import com.mojang.authlib.GameProfile;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.GameOptions;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.client.util.DefaultSkinHelper;
import net.minecraft.entity.player.PlayerModelPart;
import net.minecraft.entity.player.PlayerSkinType;
import net.minecraft.entity.player.SkinTextures;
import net.minecraft.util.Identifier;
import net.minecraft.util.Util;

/**
 * What the lobby knows from the game: who is there, their skins and cosmetics, their emotes. The only part of the people
 * that needs a running game (render thread; the network and picture files are read on other threads).
 */
final class LobbySkins {
    private LobbySkins() {}

    /** An emote somebody does; {@code seen} tells one from the next. */
    record Doing(int index, long seen) {}

    private static final long SECOND = 1_000_000_000L, EMOTES_EVERY = 4 * SECOND, RETRY = 120 * SECOND;

    /** Reduce animations: nobody walks or slides in. */
    static boolean still() { return KxPrefs.get().reduceAnimations; }

    // ------------------------------------------------------------------ who is there

    /** You, then your party, then the other friends who are online. */
    static List<Person> guests() {
        listen();
        List<Person> out = new ArrayList<>(), others = new ArrayList<>();
        GameProfile me = MinecraftClient.getInstance().getGameProfile();
        out.add(me());
        if (!Friends.on()) return out;
        for (Friends.Friend f : Friends.friends()) {
            UUID id = uuid(f.uuid());
            if (id == null || id.equals(me.id()) || !f.mutual() || !f.online()) continue;
            boolean party = Party.with(f.uuid()) || Party.isMember(id);
            (party ? out : others).add(new Person(id, f.name(), false, party, Party.isLeader(id), where(f.server())));
        }
        for (Party.Member m : Party.everyone()) if (!m.you()) member(out, m);
        out.addAll(others);
        ask(out);
        return out;
    }

    static Person me() {
        return new Person(MinecraftClient.getInstance().getGameProfile().id(), KxAccount.name(), true, Party.inParty(), Party.leading(), "You");
    }

    /** Somebody in a shared Lobby. */
    static Person guest(LobbyLive.Guest g) {
        if (g.you()) return new Person(g.uuid(), g.name(), true, Party.inParty(), Party.leading(), "You");
        return new Person(g.uuid(), g.name(), false, Party.isMember(g.uuid()) || Party.with(LobbyShared.hex(g.uuid())), Party.isLeader(g.uuid()), g.host() ? "Host" : "Visiting");
    }

    /** Somebody of the party who is no friend of yours; a friend who went offline is not here. */
    private static void member(List<Person> out, Party.Member who) {
        UUID id = uuid(who.uuid());
        Friends.Friend f = Friends.friend(who.uuid());
        if (id == null || f != null && f.mutual()) return;
        for (Person p : out) if (p.uuid().equals(id)) return;
        out.add(new Person(id, who.name(), false, true, who.leader(), "In your party"));
    }

    private static String where(String server) {
        if (server == null || server.isEmpty()) return "In the menus";
        if (server.equals(com.krovex.client.features.FriendWorld.HOSTED) || server.equals(com.krovex.client.features.FriendWorld.VISITING)
                || server.equals(com.krovex.client.features.FriendLobby.HOSTED)) return com.krovex.client.features.FriendWorld.place(server);
        String shown = StreamerMode.friend(server);
        return "Singleplayer".equals(shown) ? "Playing Singleplayer" : "Playing on " + shown;
    }

    private static UUID uuid(String hex) {
        String s = hex == null ? "" : hex.replace("-", "");
        if (s.length() != 32) return null;
        try {
            return new UUID(Long.parseUnsignedLong(s, 0, 16, 16), Long.parseUnsignedLong(s, 16, 32, 16));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    // ------------------------------------------------------------------ who says something

    private static final Map<UUID, Long> SPOKE = new HashMap<>();
    private static Friends.Listener listener;

    static void listen() {
        if (listener != null) return;
        listener = new Friends.Listener() {
            @Override public void message(Friends.Message m, boolean live) { if (live) said(uuid(m.friend())); }
            @Override public void sent(Friends.Message m) { said(MinecraftClient.getInstance().getGameProfile().id()); }
        };
        Friends.addListener(listener);
    }

    private static void said(UUID who) { if (who != null) SPOKE.put(who, System.nanoTime()); }

    /** When this friend last wrote something (0 = not since the lobby is open): the others turn to them. */
    static long spoke(UUID who) { return SPOKE.getOrDefault(who, 0L); }

    // ------------------------------------------------------------------ emotes

    /** The game only asks for the emotes of players in the same world; in the lobby it is the friends who stand there. */
    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).build();
    private static final String SERVER = System.getProperty("krovex.capeServer", "https://krovex-capes.krovex-capes.workers.dev");
    private static final Map<UUID, Doing> DOING = new ConcurrentHashMap<>();
    private static volatile boolean asking;
    private static volatile long askAt;

    /** -1 = a dance is over. */
    static void sendEmote(int index) {
        if (index < Outfits.EMOTE_KEYS.length) CapeSync.sendEmote(index < 0 ? null : Outfits.EMOTE_KEYS[index]);
    }

    /** What this friend started in the last few seconds (a dance: was still doing when asked last), or null. */
    static Doing emoteOf(UUID who) {
        Doing d = DOING.get(who);
        return d == null || System.nanoTime() - d.seen > 8 * SECOND ? null : d;
    }

    private static double mouseX, mouseY;
    private static long movedAt;

    /** Somebody sits in front of the title: the window is in front and the mouse moved in the last ten minutes. */
    private static boolean watched(long now) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (movedAt == 0 || mc.mouse.getX() != mouseX || mc.mouse.getY() != mouseY) {
            mouseX = mc.mouse.getX();
            mouseY = mc.mouse.getY();
            movedAt = now;
        }
        return mc.isWindowFocused() && now - movedAt < 600 * SECOND;
    }

    private static void ask(List<Person> here) {
        long now = System.nanoTime();
        if (!watched(now)) return;                           // a title left open must not keep the server busy
        if (asking || here.size() < 2 || now - askAt < 0 || !Features.flag("capes", "online", true)) return;
        askAt = now + EMOTES_EVERY;
        asking = true;
        StringBuilder ids = new StringBuilder("{\"uuids\":[");
        for (int i = 1; i < here.size(); i++) ids.append(i > 1 ? "," : "").append('"').append(here.get(i).uuid().toString().replace("-", "")).append('"');
        String body = ids.append("]}").toString();
        Thread.ofVirtual().start(() -> {
            try {
                HttpResponse<String> r = HTTP.send(HttpRequest.newBuilder(URI.create(SERVER + "/emotes")).timeout(Duration.ofSeconds(8))
                        .header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(body)).build(),
                        HttpResponse.BodyHandlers.ofString());
                if (r.statusCode() != 200) { askAt = System.nanoTime() + 60 * SECOND; return; }
                JsonObject got = JsonParser.parseString(r.body()).getAsJsonObject();
                long t = System.nanoTime();
                DOING.entrySet().removeIf(e -> EmotePoses.dance(e.getValue().index) && !got.has(e.getKey().toString().replace("-", "")));
                for (String key : got.keySet()) {
                    UUID id = uuid(key);
                    JsonObject o = got.getAsJsonObject(key);
                    int index = Outfits.emoteIndex(o.get("emote").getAsString());
                    long start = t - o.get("age_ms").getAsLong() * 1_000_000L;
                    Doing old = id == null ? null : DOING.get(id);
                    if (id != null && EmotePoses.dance(index)) {              // it goes on as long as the server names it
                        DOING.put(id, new Doing(index, t));
                        continue;
                    }
                    if (id == null || index < 0 || old != null && old.index == index && Math.abs(old.seen - start) < SECOND * 3 / 2) continue;
                    DOING.put(id, new Doing(index, start));
                }
            } catch (Exception e) {
                askAt = System.nanoTime() + 60 * SECOND;
            } finally {
                asking = false;
            }
        });
    }

    // ------------------------------------------------------------------ skins and cosmetics

    private static final Map<UUID, CompletableFuture<Optional<SkinTextures>>> SKINS = new HashMap<>();
    private static final Map<UUID, Long> FAILED = new HashMap<>();

    /** Puts on {@code f} what {@code who} wears now; {@code trying} = a skin to show instead of your own. */
    static void dress(LobbyFigure f, Person who, SkinTextures trying) {
        SkinTextures skin = who.you() ? KxAccount.skin() : skinOf(who.uuid());
        SkinTextures body = trying != null ? trying : skin;
        int layers = LobbyFigure.ALL, style = -1, wings = 0, sky = 0, hat = 0, pet = 0;
        boolean cape = true;
        if (who.you()) {
            GameOptions o = MinecraftClient.getInstance().options;
            layers = bit(o, PlayerModelPart.HAT, LobbyFigure.HAT) | bit(o, PlayerModelPart.JACKET, LobbyFigure.JACKET)
                    | bit(o, PlayerModelPart.RIGHT_SLEEVE, LobbyFigure.RIGHT_SLEEVE) | bit(o, PlayerModelPart.LEFT_SLEEVE, LobbyFigure.LEFT_SLEEVE)
                    | bit(o, PlayerModelPart.RIGHT_PANTS_LEG, LobbyFigure.RIGHT_TROUSER) | bit(o, PlayerModelPart.LEFT_PANTS_LEG, LobbyFigure.LEFT_TROUSER);
            cape = o.isPlayerModelPartEnabled(PlayerModelPart.CAPE);
            if (Features.on("capes")) style = Capes.myStyle();
            wings = Outfits.myWings();
            hat = Outfits.myHat();
            pet = Outfits.myPet();
            sky = (int) Math.round(Features.value("capes", "sky", 2));   // as Capes.skyKind saves it; 2 = aurora
        } else {
            int[] worn = CapeSync.profileOutfit(who.uuid());
            if (worn != null) {
                style = worn[0];
                wings = worn[1];
                hat = worn[2];
                pet = worn[3];
                if (worn.length > 5) sky = worn[5];
            }
        }
        Picture pixels = pixels(body.body().texturePath());
        if (pixels != null) f.skin(pixels, body.model() == PlayerSkinType.SLIM, layers);
        Identifier cloth = !cape ? null : style >= 0 ? Capes.texture(style)
                : wings == 0 && skin.cape() != null ? skin.cape().texturePath() : null;   // wings replace a normal cape
        Picture worn = cloth == null ? null : pixels(cloth);
        if (cloth == null || worn != null) f.cape(worn);
        f.outfit(wings, sky, hat, pet);
    }

    private static int bit(GameOptions o, PlayerModelPart part, int bit) { return o.isPlayerModelPartEnabled(part) ? bit : 0; }

    /** A friend's skin by their id; a default one until it is there (and for offline accounts). */
    private static SkinTextures skinOf(UUID who) {
        long now = System.nanoTime();
        CompletableFuture<Optional<SkinTextures>> f = SKINS.get(who);
        if (f != null && f.isDone()) {
            if (!f.isCompletedExceptionally() && f.join().isPresent()) return f.join().get();
            FAILED.put(who, now);
            SKINS.remove(who);
        } else if (f == null && who.version() == 4 && now - FAILED.getOrDefault(who, now - RETRY) >= RETRY) {
            MinecraftClient mc = MinecraftClient.getInstance();
            SKINS.put(who, CompletableFuture.supplyAsync(() -> mc.getApiServices().sessionService().fetchProfile(who, false), Util.getDownloadWorkerExecutor())
                    .thenCompose(r -> r == null ? CompletableFuture.completedFuture(Optional.empty()) : mc.getSkinProvider().fetchSkinTextures(r.profile())));
        }
        return DefaultSkinHelper.getSkinTextures(who);
    }

    // ------------------------------------------------------------------ pixels of a texture

    private static final class Read {
        volatile Picture picture;
        volatile boolean busy;
        long at;
    }

    private static final Map<Identifier, Read> READ = new HashMap<>();

    private static void load(Read into, java.util.concurrent.Callable<NativeImage> from) {
        into.busy = true;
        Util.getIoWorkerExecutor().execute(() -> {
            try (NativeImage img = from.call()) {
                into.picture = img == null ? null : new Picture(img.copyPixelsArgb(), img.getWidth(), img.getHeight());
            } catch (Exception e) {
                into.picture = null;                         // asked again a little later
            } finally {
                into.busy = false;
            }
        });
    }

    /** The pixels of a texture the game holds or of a game file; null until they are there. The same object = nothing changed. */
    private static Picture pixels(Identifier id) {
        long now = System.nanoTime();
        Read r = READ.get(id);
        boolean moving = id.getNamespace().equals("krovex-client");   // Krovex capes can be repainted in place
        if (r != null && (r.busy || r.picture != null && !moving || now - r.at < wait(r))) return r.picture;
        if (r == null) {
            if (READ.size() > 96) READ.clear();
            READ.put(id, r = new Read());
        }
        r.at = now;
        MinecraftClient mc = MinecraftClient.getInstance();
        var file = mc.getResourceManager().getResource(id);
        if (file.isPresent()) {                              // a default skin
            load(r, () -> { try (InputStream in = file.get().getInputStream()) { return NativeImage.read(in); } });
            return r.picture;
        }
        try {
            if (mc.getTextureManager().getTexture(id) instanceof NativeImageBackedTexture t && t.getImage() != null) {
                NativeImage img = t.getImage();
                if (same(img, r.picture)) return r.picture;
                int[] px = img.copyPixelsArgb();
                if (r.picture == null || !Arrays.equals(px, r.picture.argb())) r.picture = new Picture(px, img.getWidth(), img.getHeight());
            } else if (r.picture == null) load(r, () -> SkinFiles.read(id));   // its pixels were freed: the game's own copy on the disk
        } catch (RuntimeException e) {                       // closed just now: the old pixels stay
            return r.picture;
        }
        return r.picture;
    }

    /** Whether a big picture (a sky cape, 2 MB, looked at again and again) still shows the same, from some 800 of its pixels. */
    private static boolean same(NativeImage img, Picture had) {
        int w = img.getWidth(), h = img.getHeight();
        if (had == null || w <= 64 || had.w() != w || had.h() != h) return false;
        for (int i = 0; i < w * h; i += 633) if (img.getColorArgb(i % w, i / w) != had.argb()[i]) return false;
        return true;
    }

    /** How long pixels stay good: a moving cape 40 ms (a big one 80), one that is not there yet half a second. */
    private static long wait(Read r) {
        return r.picture == null ? SECOND / 2 : r.picture.w() > 64 ? SECOND / 12 : SECOND / 25;
    }

    /** Other resource packs: their default skins are read again. */
    static void packsChanged() { READ.clear(); }

    static void release() {
        READ.clear();
        DOING.clear();
        SPOKE.clear();
        SKINS.values().removeIf(CompletableFuture::isDone);
        if (listener != null) Friends.removeListener(listener);
        listener = null;
    }
}
