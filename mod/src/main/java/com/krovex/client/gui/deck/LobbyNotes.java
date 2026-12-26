package com.krovex.client.gui.deck;

import com.krovex.client.features.FriendRequests;
import com.krovex.client.features.FriendWorld;
import com.krovex.client.features.Friends;
import com.krovex.client.features.Party;
import com.krovex.client.features.Privacy;
import com.krovex.client.features.StreamerMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.util.DefaultSkinHelper;
import net.minecraft.component.type.ProfileComponent;
import net.minecraft.entity.player.SkinTextures;

/** What waits for you from other players: for the bell, the cards in the Social drawer and the number on every Social button. Render thread. */
public final class LobbyNotes {
    private LobbyNotes() {}

    enum Kind { REQUEST, PARTY, SERVER, LOBBY, CHAT }

    /** One of them. {@code address} = the server of a SERVER invite, else "". {@code count, at} = how many unread messages and when the newest came (CHAT, else 0). {@code words} = the messages a REQUEST came with. */
    record Note(Kind kind, String uuid, String name, SkinTextures skin, String line, String address, int count, long at, List<Friends.Message> words) {
        Note(Kind kind, String uuid, String name, SkinTextures skin, String line, String address, int count, long at) { this(kind, uuid, name, skin, line, address, count, at, List.of()); }
        Note(Kind kind, String uuid, String name, SkinTextures skin, String line, String address) { this(kind, uuid, name, skin, line, address, 0, 0); }
    }

    private static final Map<String, Supplier<SkinTextures>> SKINS = new HashMap<>();

    /** Asked for every frame by several parts, so it is only read again five times a second and after an answer. */
    private static List<Note> list = List.of();
    private static int count;
    private static long readAt;

    /** Requests you just accepted: hidden at once, back when the server has not made you friends after a while. */
    private static final Map<String, Accepted> ACCEPTED = new HashMap<>();
    private static final long ACCEPT_NS = 15_000_000_000L;
    private record Accepted(String name, long at) {}

    /** Requests, invites and unread messages: the number on a badge; 0 with Friends off. */
    public static int count() { read(); return count; }

    /** What waits for an answer: requests, party invites, invites to a server, then unread messages, the newest first. */
    static List<Note> list() { read(); return list; }

    /** Something was answered: the next look reads again. */
    static void changed() { readAt = 0; }

    private static void read() {
        long now = System.nanoTime();
        if (readAt != 0 && now - readAt < 200_000_000L) return;
        readAt = now;
        count = 0;
        if (!Friends.on()) { list = List.of(); return; }
        List<Note> l = new ArrayList<>(), chats = new ArrayList<>();
        for (Friends.Request r : Friends.requests())
            if (waits(r.uuid())) l.add(new Note(Kind.REQUEST, r.uuid(), r.name(), skin(r.uuid()), requestLine(r.offline()), "", 0, 0, r.messages()));
        for (Friends.Friend f : Friends.friends()) {
            if (Party.invitedBy(f.uuid())) l.add(new Note(Kind.PARTY, f.uuid(), f.name(), skin(f.uuid()), PARTY_LINE, ""));
        }
        for (Friends.Friend f : Friends.friends())
            if (FriendWorld.invited(f.uuid()) && f.mutual()) l.add(new Note(Kind.SERVER, f.uuid(), f.name(), skin(f.uuid()), WORLD_LINE, FriendWorld.join(f)));
        for (Friends.Friend f : Friends.friends())
            if (LobbyTogether.asks(f.uuid(), f.mutual())) l.add(new Note(Kind.LOBBY, f.uuid(), f.name(), skin(f.uuid()), LobbyTogether.INVITED, ""));
        count = l.size();
        for (Friends.Friend f : Friends.friends()) {
            int n = Friends.unread(f.uuid());
            if (n <= 0) continue;
            count += n;
            Friends.Message invite = Friends.activeInvite(f.uuid()), last = null;
            int texts = 0, seen = 0;
            boolean open = false;
            List<Friends.Message> talk = List.copyOf(Friends.conversation(f.uuid()));       // the list lives on another thread
            for (int i = talk.size() - 1; i >= 0 && seen < n; i--) {
                Friends.Message m = talk.get(i);
                if (m.mine()) continue;
                seen++;
                if (m.invite()) open |= invite != null && m.id() == invite.id();
                else { texts++; if (last == null) last = m; }
            }
            if (open) l.add(new Note(Kind.SERVER, f.uuid(), f.name(), skin(f.uuid()), serverLine(StreamerMode.friend(invite.text())), invite.text()));
            if (texts > 0) chats.add(new Note(Kind.CHAT, f.uuid(), f.name(), skin(f.uuid()), last.text(), "", texts, last.at()));
            else if (!open) chats.add(new Note(Kind.CHAT, f.uuid(), f.name(), skin(f.uuid()), "Invited you to a server", "", n, talk.isEmpty() ? 0 : talk.getLast().at()));
        }
        chats.sort(Comparator.comparingLong(Note::at).reversed());
        l.addAll(chats);
        list = l;
    }

    static final String PARTY_LINE = "Invited you to their party", WORLD_LINE = "Invited you to their world";
    static String requestLine(boolean offline) { return offline ? "Wants to be friends (offline account)" : "Wants to be friends"; }
    static String serverLine(String server) { return "Come and play on " + server; }

    // ------------------------------------------------------------------ requests

    /** Does this request still wait for your answer? */
    static boolean waits(String uuid) {
        if (FriendRequests.ignored(uuid) || Privacy.isBlocked(uuid)) return false;
        Accepted a = ACCEPTED.get(uuid);
        return a == null || System.nanoTime() - a.at > ACCEPT_NS;
    }

    static void accept(String uuid, String name) {
        ACCEPTED.values().removeIf(a -> System.nanoTime() - a.at > ACCEPT_NS);
        ACCEPTED.put(uuid, new Accepted(name, System.nanoTime()));
        FriendRequests.forget(uuid);
        Friends.add(uuid);
        changed();
    }

    /** Adds somebody who has not asked (a player of your party) and says how it went once the server answered. */
    static void request(String uuid, String name) {
        Friends.add(uuid, no -> { if (no.isEmpty()) LobbyKit.toast("Friend request sent to " + name); else LobbyKit.toastFailed(no); });
        changed();
    }

    static void ignore(String uuid) {
        FriendRequests.ignore(uuid);
        changed();
    }

    /** The last word of the friends server; it knows somebody you accepted only by their id, players know the name. */
    static String status() {
        String s = Friends.status();
        if (!s.isEmpty()) for (var e : ACCEPTED.entrySet()) s = s.replace(e.getKey(), e.getValue().name);
        return s;
    }

    // ------------------------------------------------------------------ players

    /** Another player's skin; a default one until Mojang answered. */
    static SkinTextures skin(String uuid) {
        UUID id = uuid(uuid);
        if (id == null) return null;
        try {
            return SKINS.computeIfAbsent(uuid, k -> {
                var s = MinecraftClient.getInstance().getPlayerSkinCache().getSupplier(ProfileComponent.ofDynamic(id));
                return () -> s.get().getTextures();
            }).get();
        } catch (RuntimeException e) {
            return DefaultSkinHelper.getSkinTextures(id);
        }
    }

    /** The server writes player ids without dashes; null when it is none. */
    static UUID uuid(String u) {
        try {
            return UUID.fromString(u.length() != 32 ? u : u.substring(0, 8) + "-" + u.substring(8, 12) + "-" + u.substring(12, 16) + "-" + u.substring(16, 20) + "-" + u.substring(20));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /** "now", "5m", "2h", "3d" since a server time; "" = unknown. */
    static String age(long at) {
        if (at <= 0) return "";
        long m = (System.currentTimeMillis() - at) / 60_000;
        return m < 1 ? "now" : m < 60 ? m + "m" : m < 1440 ? m / 60 + "h" : m / 1440 + "d";
    }
}
