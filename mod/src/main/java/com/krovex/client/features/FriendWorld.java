package com.krovex.client.features;

import com.krovex.client.features.world.GuestTunnel;
import com.krovex.client.features.world.WorldException;
import com.krovex.client.gui.deck.KrovexToast;
import com.krovex.client.gui.kx.Kx;
import com.krovex.client.gui.kx.KxAccount;
import com.krovex.client.gui.kx.screens.KxSocialScreen;
import com.krovex.client.gui.kx.screens.KxTitleScreen;
import com.krovex.client.gui.kx.screens.KxWorldJoinScreen;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.ChatScreen;
import net.minecraft.client.gui.screen.ConfirmScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.client.gui.screen.multiplayer.ConnectScreen;
import net.minecraft.client.network.ServerAddress;
import net.minecraft.client.network.ServerInfo;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.text.Text;

/**
 * Joining a world that a friend hosts ({@link HostWorld} is the other side). A friend's world has no address: buttons and invites carry a
 * {@link #key} with a space in it, which no part of Krovex (also not older versions) takes for a server. Joining always asks first; then a
 * {@link GuestTunnel} is opened and Minecraft connects to its port on this PC. The game only ever hears the steady name "[id].krovex-world",
 * so waypoints and configs find the world again and nothing shows the port.
 */
public final class FriendWorld {
    private FriendWorld() {}

    /** Presence of a host whose friends may simply join, and of somebody who is a guest. The spaces keep both from being an address. */
    public static final String HOSTED = "Krovex world", VISITING = "A friend's world";
    private static final String KEY = "krovex world ", STEADY = ".krovex-world";
    private static final long INVITE_MS = 5 * 60_000L, LOST_NS = 60_000_000_000L;

    private record Invite(String name, String world, long until) {}

    /** Invites that came in this run of the game. */
    private static final Map<String, Invite> INVITES = new ConcurrentHashMap<>();

    /** The line to the world you are in (or on the way to), and whose it is. */
    private static volatile GuestTunnel tunnel;
    private static String host = "";
    private static long nowhereSince;

    // ------------------------------------------------------------------------------------------------ keys and words

    /** What a Join button for this friend's world carries. */
    static String key(String uuid) { return KEY + HostWorld.norm(uuid); }

    public static boolean isKey(String s) { return s != null && s.length() == KEY.length() + 32 && s.startsWith(KEY); }

    /** The name the game knows a friend's world by; nobody can connect to it. */
    static String steady(String uuid) { return HostWorld.norm(uuid).substring(0, 8) + STEADY; }

    /** Is this the address of a friend's world? It can't be shown, sent, saved as a server or joined. */
    public static boolean is(String address) {
        if (address == null) return false;
        String a = address.strip().toLowerCase(Locale.ROOT);
        int port = a.lastIndexOf(':');
        if (port > 0) a = a.substring(0, port);
        while (a.endsWith(".")) a = a.substring(0, a.length() - 1);
        return a.endsWith(STEADY);
    }

    /** The key for this friend's Join button, "" = they have no world for you. */
    public static String join(Friends.Friend f) {
        if (f == null || !f.mutual()) return "";
        return invited(f.uuid()) || f.online() && HOSTED.equals(f.server()) ? key(f.uuid()) : "";
    }

    /** They invited you to their world in the last five minutes. */
    public static boolean invited(String uuid) {
        Invite i = INVITES.get(HostWorld.norm(uuid));
        return i != null && i.until > System.currentTimeMillis();
    }

    /** Where a friend plays, in a few words, as it may be shown. */
    public static String place(String server) {
        return HOSTED.equals(server) ? "Hosting a world" : VISITING.equals(server) ? "In a friend's world" : FriendLobby.HOSTED.equals(server) ? "In their Lobby" : StreamerMode.friend(server);
    }

    /** The same as a line of its own: "Playing on ..." ({@code server} is not empty). */
    public static String line(String server) {
        return HOSTED.equals(server) || VISITING.equals(server) || FriendLobby.HOSTED.equals(server) ? place(server) : "Playing on " + StreamerMode.friend(server);
    }

    /** The same inside a line: "playing on ...". */
    public static String inline(String server) {
        String l = line(server);
        return Character.toLowerCase(l.charAt(0)) + l.substring(1);
    }

    /** What a Join button leads to: a server as it may be shown, or "their world". */
    public static String target(String join) { return isKey(join) ? "their world" : StreamerMode.address(join); }

    // ------------------------------------------------------------------------------------------------ invites

    /** Keeps an invite; false = there is no such player id. */
    static boolean invite(String uuid, String name, String world) {
        String id = HostWorld.norm(uuid);
        if (!id.matches("[0-9a-f]{32}")) return false;
        long now = System.currentTimeMillis();
        INVITES.values().removeIf(i -> i.until <= now);
        INVITES.put(id, new Invite(name, world, now + INVITE_MS));
        return true;
    }

    /** Another account: its invites are not yours. */
    static void forget() { INVITES.clear(); }

    /** A [Join] in chat. */
    static void click(String uuid) {
        String id = HostWorld.norm(uuid);
        Invite i = INVITES.get(id);
        if (i == null || i.until <= System.currentTimeMillis()) {
            MinecraftClient.getInstance().inGameHud.setOverlayMessage(Text.literal("That invite has run out. Ask your friend for a new one."), false);
            return;
        }
        askJoin(key(id), i.name, true);
    }

    // ------------------------------------------------------------------------------------------------ joining

    /** The question before joining. {@code who} = the friend's name, {@code invited} = they sent an invite. */
    static void askJoin(String key, String who, boolean invited) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (!isKey(key)) return;
        String id = key.substring(KEY.length()), name = who == null || who.isBlank() ? "your friend" : who;
        if (!KxAccount.online()) { Kx.toastFailed("You need a Microsoft account to join a friend's world."); return; }
        if (!Friends.on()) { Kx.toastFailed("Turn on Friends first."); return; }
        if (mc.world != null && tunnel != null && id.equals(host)) { Kx.toast("You are already in " + name + "'s world"); return; }
        Screen from = mc.currentScreen instanceof ChatScreen ? null : mc.currentScreen;
        String why = !invited ? name + " is hosting a world for friends." : name + " invited you.";
        if (HostWorld.hosting()) why += " Your own world is saved and closed for your guests.";
        else if (mc.world != null && mc.isInSingleplayer()) why += " Your own world is saved first.";
        String ask = mc.world == null ? "Join " : mc.isInSingleplayer() ? "Leave this world and join " : "Leave this server and join ";
        mc.setScreen(new ConfirmScreen(yes -> mc.setScreen(yes ? new KxWorldJoinScreen(from, id, name) : from),
                Text.literal(ask + name + "'s world?"), Text.literal(why), Text.literal("Join"), Text.literal("Cancel")));
    }

    /** Opens the line to the friend's world. Not on the render thread: it waits for the Krovex world server. */
    public static GuestTunnel reach(String uuid) throws WorldException {
        String token;
        try { token = CapeSync.token(); } catch (RuntimeException e) { token = null; }
        if (token == null) throw new WorldException("Could not sign in to the Krovex server. Try again in a moment.");
        return GuestTunnel.open(HostWorld.base(), token, uuid);
    }

    /** The line stands: leaves the world you are in and connects. {@code from} = where Join was pressed. */
    public static void enter(GuestTunnel line, String uuid, String name, Screen from) {
        MinecraftClient mc = MinecraftClient.getInstance();
        leave();                                                              // the friend's world before this one
        tunnel = line;
        host = HostWorld.norm(uuid);
        nowhereSince = 0;
        try {
            if (mc.world != null) { mc.disconnect(ClientWorld.QUITTING_MULTIPLAYER_TEXT); from = null; }    // waits until a world of your own is saved
            if (from instanceof KxSocialScreen s) from = s.title();
            Screen back = from instanceof KxTitleScreen || from instanceof TitleScreen ? from : new TitleScreen();
            ConnectScreen.connect(back, mc, new ServerAddress("127.0.0.1", line.port()),
                    new ServerInfo(name + "'s world", steady(uuid), ServerInfo.ServerType.OTHER), false, null);
        } catch (RuntimeException e) {
            leave();
            if (mc.world == null) mc.setScreen(new TitleScreen());
        }
    }

    /** Closes the line, if there is one. */
    static void leave() {
        GuestTunnel t = tunnel;
        tunnel = null;
        host = "";
        if (t != null) t.close();
    }

    /** Every client tick. A line ends by itself when the game hangs up; this one says why it broke, and clears away one that was never used. */
    static void tick(MinecraftClient mc) {
        GuestTunnel t = tunnel;
        if (t == null) return;
        boolean used = mc.world != null ? !mc.isInSingleplayer() && mc.getCurrentServerEntry() != null && is(mc.getCurrentServerEntry().address)
                : mc.getNetworkHandler() != null || mc.currentScreen instanceof ConnectScreen;
        long now = System.nanoTime();
        if (used) nowhereSince = 0;
        else if (nowhereSince == 0) nowhereSince = now;
        // while the game still uses it, a line that ended stays: the host's last words may be on their way
        if (used || t.alive() && now - nowhereSince <= LOST_NS) return;
        String why = t.endReason();
        leave();
        if (!why.isEmpty()) KrovexToast.warn("friend-world", "You left your friend's world", why, null);
    }
}
