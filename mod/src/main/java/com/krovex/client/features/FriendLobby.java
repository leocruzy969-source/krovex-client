package com.krovex.client.features;

import com.krovex.client.gui.kx.KxAccount;
import com.krovex.client.lobby.live.LobbyLive;
import com.krovex.client.sky.SkyRenderer;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.MinecraftClient;
import net.minecraft.text.Text;

/**
 * Lobby together, the friends' side of it: invites that came in, and what friends are told while your Lobby is open for all of them. The shared
 * Lobby itself is {@link LobbyLive}; this class also hands it the few things only this package may touch (sign-in, server, blocked players).
 */
public final class FriendLobby {
    private FriendLobby() {}

    /** Presence of a host whose friends may simply walk in. The space keeps it from being an address. */
    public static final String HOSTED = "Krovex Lobby";
    private static final long INVITE_MS = 5 * 60_000L;

    private record Invite(String name, long until, boolean used) {}

    /** Invites that came in this run of the game. */
    private static final Map<UUID, Invite> INVITES = new ConcurrentHashMap<>();
    private static String said = "";

    // ------------------------------------------------------------------------------------------------ invites

    /** Keeps an invite; false = there is no such player id. */
    static boolean invite(String uuid, String name) {
        UUID id = HostWorld.uuid(HostWorld.norm(uuid));
        if (id == null) return false;
        long now = System.currentTimeMillis();
        INVITES.values().removeIf(i -> i.until <= now);
        INVITES.put(id, new Invite(name, now + INVITE_MS, false));
        return true;
    }

    /** They invited you to their Lobby in the last five minutes. */
    public static boolean invited(UUID friend) {
        Invite i = friend == null ? null : INVITES.get(friend);
        return i != null && i.until > System.currentTimeMillis();
    }

    /** The same, and you have not been there yet: they are waiting for you. */
    public static boolean asks(UUID friend) { return invited(friend) && !INVITES.get(friend).used; }

    /** You went there: no card asks any more, but you may still go back. */
    public static void used(UUID friend) { INVITES.computeIfPresent(friend, (id, i) -> new Invite(i.name, i.until, true)); }

    /** Not a friend any more, or blocked. */
    public static void drop(UUID friend) { INVITES.remove(friend); }

    /** Another account: its invites are not yours. */
    static void forget() { INVITES.clear(); }

    /** A [Visit] in chat. */
    static void click(String uuid) {
        UUID id = HostWorld.uuid(HostWorld.norm(uuid));
        Invite i = id == null ? null : INVITES.get(id);
        if (i == null || i.until <= System.currentTimeMillis())
            MinecraftClient.getInstance().inGameHud.setOverlayMessage(Text.literal("That invite has run out. Ask your friend for a new one."), false);
        else LobbyLive.visit(id, i.name);
    }

    // ------------------------------------------------------------------------------------------------ what friends are told

    /** Where you are while you are in no world, for your friends. */
    static String presence() {
        return LobbyLive.on() && LobbyLive.hosting() && LobbyLive.walkIn() && !Privacy.get(Privacy.Choice.APPEAR_OFFLINE) ? HOSTED : "";
    }

    /** Every tick: friends hear of it now, not in half a minute. */
    public static void tick() {
        String now = Friends.shareServer() ? presence() : "";
        if (now.equals(said)) return;
        said = now;
        Friends.presenceChanged();
    }

    // ------------------------------------------------------------------------------------------------ for LobbyLive

    /** One line that says why this can't work now, "" = it can. */
    public static String missing() { return missing(KxAccount.online() && !CapeSync.offlineAccount(), Friends.on()); }

    static String missing(boolean microsoft, boolean friends) {
        return !microsoft ? "You need a Microsoft account for this." : !friends ? "Turn on Friends first." : "";
    }

    /** The Krovex world server also carries Lobbies. */
    public static String base() { return HostWorld.base(); }
    /** Signs in when needed; not on the game's thread. Null = it did not work. */
    public static String token() { return CapeSync.token(); }
    public static void badToken() { CapeSync.dropToken(); }
    /** Your own sky for the others, "" = you have none that can be told. */
    public static String sky() { return PartySky.write(SkyRenderer.ownCustom()); }
}
