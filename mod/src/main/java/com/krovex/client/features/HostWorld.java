package com.krovex.client.features;

import com.krovex.client.features.world.HostTunnel;
import com.krovex.client.features.world.Rules;
import com.krovex.client.features.world.WorldInvite;
import com.krovex.client.gui.deck.KrovexToast;
import com.krovex.client.gui.kx.Kx;
import com.krovex.client.gui.kx.KxAccount;
import com.krovex.client.mixin.IntegratedServerAccess;
import com.krovex.client.mixin.ServerNetworkIoAccess;
import io.netty.channel.ChannelFuture;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.SocketAddress;
import java.net.UnknownHostException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.server.PlayerConfigEntry;
import net.minecraft.server.PlayerManager;
import net.minecraft.server.integrated.IntegratedServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.NetworkUtils;
import net.minecraft.world.GameMode;
import org.slf4j.LoggerFactory;

/**
 * Host World, the host's side: your singleplayer world, open for Krovex friends from anywhere. Minecraft opens the world itself (openToLan), but only
 * on 127.0.0.1 and without telling the home network (KrovexHostWorldMixin); {@link HostTunnel} carries friends to that port through the Krovex world
 * server, so nobody needs port forwarding or sees an IP address. Two locks: the world server only takes friends that {@link Rules} lets in, and this
 * game refuses everybody the tunnel did not announce (KrovexHostLockMixin). The other side is {@link FriendWorld}.
 * Everything runs on the render thread unless it says otherwise.
 */
public final class HostWorld {
    private HostWorld() {}

    public enum Who { FRIENDS, PARTY, INVITED }

    /** At most this many guests. */
    public static final int MOST = 7;
    /** 127.0.0.1: only this PC can reach a port that listens here. */
    public static final InetAddress LOCAL = local();
    private static final long AGAIN_MS = 30_000, GOODBYE_MS = 800;

    /** Somebody the tunnel let in. {@code playing} = they are in the world, else still on the way. */
    public record Guest(String uuid, String name, boolean playing) {}

    /** One hosted world, from the moment its port opens until it is closed. */
    private static final class Session {
        final IntegratedServer server;
        final String host, world;
        /** Tunnel id -> guest, kept by the tunnel's threads. */
        final Map<Integer, HostTunnel.Guest> in = new ConcurrentHashMap<>();
        final Set<String> kicked = ConcurrentHashMap.newKeySet(), invited = ConcurrentHashMap.newKeySet();
        final Map<String, Long> askedAt = new ConcurrentHashMap<>();
        /** Party members who got their invite by themselves; it counts only while they are in the party and you host for it. */
        final Set<String> partyAsked = new HashSet<>();
        volatile HostTunnel tunnel;
        ChannelFuture port;
        volatile Rules told;
        volatile boolean ready, closing;

        Session(IntegratedServer server, String host, String world) { this.server = server; this.host = host; this.world = world; }

        Set<String> letIn() {
            Set<String> s = new HashSet<>();
            for (HostTunnel.Guest g : in.values()) s.add(norm(g.uuid()));
            return s;
        }
    }

    /** What you host now, null = nothing. */
    private static volatile Session session;
    /** The world whose port is open, also the moment after hosting ended: it decides who may come in. */
    private static volatile Session lock;
    /** The world that Krovex opens right now (Minecraft's own Open to LAN never sets it). */
    private static volatile IntegratedServer opening;
    private static boolean starting;
    private static String trouble = "";
    private static String saidPresence = "";

    /** What was chosen last; the game mode and cheats belong to one world. */
    private static Who who = Who.FRIENDS;
    private static int max = 4;
    private static GameMode mode = GameMode.SURVIVAL;
    private static boolean cheats;
    private static IntegratedServer choicesOf;

    private static InetAddress local() {
        try { return InetAddress.getByAddress(new byte[] {127, 0, 0, 1}); }
        catch (UnknownHostException e) { throw new IllegalStateException(e); }        // cannot happen: four bytes
    }

    /** The Krovex world server. */
    static String base() {
        String s = System.getProperty("krovex.worldServer", "").strip();
        if (s.isEmpty()) return "https://krovex-worlds.krovex-capes.workers.dev";
        return s.endsWith("/") ? s.substring(0, s.length() - 1) : s;
    }

    public static void register() {
        ClientLifecycleEvents.CLIENT_STOPPING.register(c -> {
            Session s = session;
            session = null;
            if (s != null && s.tunnel != null) s.tunnel.close();
            FriendWorld.leave();
            com.krovex.client.lobby.live.LobbyLive.stopping();
        });
    }

    // ------------------------------------------------------------------------------------------------ what the card asks

    public static boolean hosting() { return session != null; }
    public static boolean starting() { return starting; }
    /** Friends can come in (the line to the world server stands). */
    public static boolean open() {
        Session s = session;
        if (s == null || !s.ready) return false;
        HostTunnel t = s.tunnel;
        return t != null && t.online();
    }

    /** The line broke and is being made again; that ends well or with {@link #trouble} within a minute. */
    public static boolean again() { Session s = session; return s != null && s.ready && !open(); }
    /** What went wrong last ("" = nothing). */
    public static String trouble() { return trouble; }
    /** The hosted world that ended is still being closed; the next one has to wait a moment. */
    public static boolean closing() { return session == null && lock != null; }

    public static Who who() { return who; }
    public static int max() { return max; }
    public static GameMode mode() { choices(); return mode; }
    public static boolean cheats() { choices(); return cheats; }

    /** Another world starts with its own game mode and without cheats. */
    private static void choices() {
        IntegratedServer now = MinecraftClient.getInstance().getServer();
        if (now == null || now == choicesOf) return;
        choicesOf = now;
        mode = now.getDefaultGameMode();
        cheats = false;
    }

    public static void mode(GameMode m) { choices(); mode = m; }
    public static void cheats(boolean on) { choices(); cheats = on; }

    /** Also while hosting: guests who are in stay in. */
    public static void who(Who w) {
        if (who == w) return;
        who = w;
        tell();
        if (w == Who.PARTY) inviteParty();
    }

    public static void max(int n) { max = Math.clamp(n, 1, MOST); tell(); }

    /** The row in the pause menu. */
    public static String label() { return label(session != null, session == null ? 0 : session.in.size()); }

    static String label(boolean hosting, int guests) { return !hosting ? "Host World" : "Hosting: " + guests + (guests == 1 ? " guest" : " guests"); }

    /** One line that says why hosting is not possible now, "" = it is. */
    public static String missing() {
        MinecraftClient mc = MinecraftClient.getInstance();
        IntegratedServer server = mc.getServer();
        return missing(server != null && mc.world != null, KxAccount.online() && !CapeSync.offlineAccount(), Friends.on(), server != null && server.isRemote() && lock == null);
    }

    static String missing(boolean world, boolean microsoft, boolean friends, boolean lan) {
        if (!world) return "Open a singleplayer world first.";
        if (!microsoft) return "You need a Microsoft account to host. You are playing with an offline one.";
        if (lan) return "This world is already open to LAN. Save and quit, open it again, then host it.";
        if (!friends) return "Turn on Friends first. Only your Krovex friends can join.";
        return "";
    }

    /** The guests, those who are playing first. */
    public static List<Guest> guests() {
        Session s = session;
        if (s == null) return List.of();
        var net = MinecraftClient.getInstance().getNetworkHandler();
        List<Guest> l = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (HostTunnel.Guest g : s.in.values()) {
            String id = norm(g.uuid());
            if (!seen.add(id)) continue;
            UUID u = uuid(id);
            l.add(new Guest(id, g.name(), u != null && net != null && net.getPlayerListEntry(u) != null));
        }
        l.sort(java.util.Comparator.comparing((Guest g) -> !g.playing()).thenComparing(Guest::name, String.CASE_INSENSITIVE_ORDER));
        return l;
    }

    /** An invite went out a moment ago. */
    public static boolean invited(String uuid) {
        Session s = session;
        Long at = s == null ? null : s.askedAt.get(norm(uuid));
        return at != null && System.currentTimeMillis() - at < AGAIN_MS;
    }

    // ------------------------------------------------------------------------------------------------ start

    /** Signs in to Krovex off the thread, then opens the world. What goes wrong is in {@link #trouble}. */
    public static void start() {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (starting || session != null || lock != null) return;
        choices();
        trouble = missing();
        if (!trouble.isEmpty()) return;
        starting = true;
        IntegratedServer server = mc.getServer();
        Thread.ofVirtual().start(() -> {
            String t = null;
            try { t = CapeSync.token(); } catch (RuntimeException ignored) { }
            String token = t;
            mc.execute(() -> {
                starting = false;
                if (mc.getServer() != server || mc.world == null || mc.player == null) return;       // left meanwhile
                trouble = missing();
                if (!trouble.isEmpty()) return;
                if (token == null) { trouble = "Could not sign in to the Krovex server. Try again in a moment."; return; }
                try {
                    open(mc, server, token);
                } catch (RuntimeException e) {
                    LoggerFactory.getLogger("krovex-client").warn("Host World could not start", e);
                    Session s = session != null ? session : lock;
                    if (s != null) end(s);
                    trouble = "Your world could not be opened. Try again.";
                }
            });
        });
    }

    private static void open(MinecraftClient mc, IntegratedServer server, String token) {
        Session s = new Session(server, norm(mc.player.getUuid().toString()), server.getSaveProperties().getLevelName());
        List<ChannelFuture> ports = ((ServerNetworkIoAccess) server.getNetworkIo()).krovex$channels(), before = List.copyOf(ports);
        lock = s;                                                             // locked before there is a port
        int number = NetworkUtils.findLocalPort();
        boolean opened;
        opening = server;
        try { opened = server.openToLan(mode, cheats, number); }
        finally { opening = null; }
        for (ChannelFuture f : List.copyOf(ports)) if (!before.contains(f)) s.port = f;
        String wrong = !opened || s.port == null ? "Minecraft could not open the world. Try again."
                : !onlyHere(s.port.channel().localAddress()) || !locked(server) ? "Another mod changes how worlds are opened, so hosting is not safe here." : "";
        if (!wrong.isEmpty()) {
            LoggerFactory.getLogger("krovex-client").warn("Host World did not start: opened {}, port {}", opened, s.port == null ? "none" : s.port.channel().localAddress());
            if (opened || s.port != null) end(s); else lock = null;
            trouble = wrong;
            return;
        }
        session = s;
        s.told = rules(who, s.invited, party(), s.kicked, max);
        s.tunnel = HostTunnel.open(base(), token, number, s.told, new HostTunnel.Events() {
            @Override public void ready() { s.ready = true; mc.execute(() -> { if (session == s && who == Who.PARTY) inviteParty(); }); }

            /**
             * Before their first byte reaches the game. Somebody you removed left with a message, so their connection was gone before the world
             * server could be told; when they try again it is, and it keeps them out from then on.
             */
            @Override public void joined(HostTunnel.Guest g) {
                HostTunnel t = s.tunnel;
                if (t != null && s.kicked.contains(norm(g.uuid()))) { t.kick(g.uuid()); return; }
                // an invite from the party that does not count any more: the lock refuses them, and they may try again when it does
                Rules now = s.told;
                if (now.friends() || now.invited().contains(norm(g.uuid()))) s.in.put(g.id(), g);
            }

            @Override public void left(HostTunnel.Guest g) { s.in.remove(g.id()); }

            @Override public void ended(String reason) {
                mc.execute(() -> {
                    if (session != s) return;                                  // you ended it yourself
                    trouble = reason == null || reason.isBlank() ? "The Krovex world server closed the line." : reason;
                    end(s);
                    KrovexToast.warn("host-world", "Your world is closed for guests", trouble, null);
                });
            }
        });
        mc.updateWindowTitle();
    }

    static boolean onlyHere(SocketAddress a) { return a instanceof InetSocketAddress i && i.getAddress() != null && i.getAddress().isLoopbackAddress(); }

    /** Tries the second lock with somebody nobody knows. */
    private static boolean locked(IntegratedServer server) {
        Text no = server.getPlayerManager().checkCanJoin(new InetSocketAddress(LOCAL, 1), new PlayerConfigEntry(UUID.randomUUID(), "krovex_lock_test"));
        return no != null && no.getString().equals(STRANGER);
    }

    // ------------------------------------------------------------------------------------------------ the two mixins (any thread)

    /** Is Krovex opening this world right now? */
    public static boolean opening(IntegratedServer server) { return server != null && server == opening; }

    /** The answer to a player who wants to come in, null = Minecraft decides. Server thread. */
    public static Text refuses(PlayerManager players, PlayerConfigEntry who) {
        Session s = lock;
        if (s == null || players.getServer() != s.server) return null;
        String no = refusal(s.host, who == null || who.id() == null ? "" : norm(who.id().toString()), s.letIn(), s.kicked, s.closing);
        return no == null ? null : Text.literal(no);
    }

    private static final String STRANGER = "Only friends the host lets in can join this world.";

    static String refusal(String host, String player, Set<String> letIn, Set<String> kicked, boolean closing) {
        if (player.equals(host)) return null;
        if (closing) return "This world is closed for guests now.";
        if (kicked.contains(player)) return "The host removed you from this world.";
        return letIn.contains(player) ? null : STRANGER;
    }

    // ------------------------------------------------------------------------------------------------ while hosting

    static Rules rules(Who who, Collection<String> invited, Collection<String> party, Collection<String> kicked, int max) {
        Set<String> s = new HashSet<>(invited);
        if (who == Who.PARTY) s.addAll(party);
        s.removeAll(kicked);
        return new Rules(who == Who.FRIENDS, s, max);
    }

    /** Everybody in your party who is your friend: only friends can come in. */
    private static Set<String> party() {
        Set<String> s = new HashSet<>();
        for (Party.Member m : Party.everyone()) {
            if (m.you()) continue;
            Friends.Friend f = Friends.friend(m.uuid());
            if (f != null ? f.mutual() : !Friends.loaded()) s.add(norm(m.uuid()));
        }
        return s;
    }

    private static void tell() {
        Session s = session;
        if (s == null || s.tunnel == null) return;
        Rules now = rules(who, s.invited, party(), s.kicked, max);
        if (now.equals(s.told)) return;
        s.told = now;
        s.tunnel.rules(now);
    }

    private static void inviteParty() {
        Session s = session;
        if (s == null || !s.ready) return;
        Set<String> here = new HashSet<>(), in = s.letIn();
        for (String id : party()) {
            Friends.Friend f = Friends.friend(id);
            if (f == null || !f.mutual() || !f.online()) continue;
            here.add(id);
            // whoever you removed needs an invite from your own hand
            if (!in.contains(id) && !s.kicked.contains(id) && !invited(id) && s.partyAsked.add(id)) send(s, id, f.name(), false);
        }
        s.partyAsked.retainAll(here);                                         // back again later = a new invite
    }

    /** Sends a friend the way into this world; they may then join whatever is chosen above. */
    public static void invite(String uuid, String name) {
        Session s = session;
        String id = norm(uuid);
        if (s == null || !s.ready || invited(id)) return;
        s.kicked.remove(id);
        s.invited.add(id);
        tell();
        send(s, id, name, true);
    }

    private static void send(Session s, String id, String name, boolean byHand) {
        s.askedAt.put(id, System.currentTimeMillis());
        Thread.ofVirtual().start(() -> {
            String no;
            try {
                String token = CapeSync.token();
                no = token == null ? "Could not sign in to the Krovex server." : WorldInvite.send(base(), token, id, s.world);
            } catch (RuntimeException e) { no = "The invite could not be sent."; }
            String wrong = no;
            MinecraftClient.getInstance().execute(() -> {
                if (wrong == null || wrong.isEmpty()) { Kx.toast("Invited " + name + " to your world", id); return; }
                s.askedAt.remove(id);
                if (byHand) Kx.toastFailed(wrong);
            });
        });
    }

    /** Out, and not in again until you invite them. */
    public static void kick(String uuid) {
        Session s = session;
        if (s == null) return;
        String id = norm(uuid);
        s.kicked.add(id);
        s.invited.remove(id);
        s.askedAt.remove(id);
        tell();
        goodbye(s, id, "The host removed you from this world.");
        later(() -> s.tunnel.kick(id));
    }

    /** Somebody you take off your friends list does not stay in your world. Render thread. */
    static void unfriended(String uuid) {
        Session s = session;
        if (s == null) return;
        String id = norm(uuid);
        if (s.letIn().contains(id)) kick(id);
        else if (s.invited.remove(id)) tell();
    }

    /** Ends hosting; the world stays open for you, just as it was before. */
    public static void stop() {
        trouble = "";
        Session s = session;
        if (s != null) end(s);
    }

    /** {@code guest} null = all of them. */
    private static void goodbye(Session s, String guest, String words) {
        s.server.execute(() -> {
            for (ServerPlayerEntity p : List.copyOf(s.server.getPlayerManager().getPlayerList())) {
                String id = norm(p.getUuid().toString());
                if (!id.equals(s.host) && (guest == null || guest.equals(id))) p.networkHandler.disconnect(Text.literal(words));
            }
        });
    }

    /** A moment later, so that the words before it still reach the guest. */
    private static void later(Runnable r) {
        Thread.ofVirtual().start(() -> {
            try { Thread.sleep(GOODBYE_MS); } catch (InterruptedException e) { return; }
            r.run();
        });
    }

    private static void end(Session s) {
        s.closing = true;
        s.ready = false;
        if (session == s) session = null;
        goodbye(s, null, "The host stopped hosting this world.");
        later(() -> {
            if (s.tunnel != null) s.tunnel.close();
            s.server.execute(() -> closePort(s));
        });
    }

    /** Server thread. The world is a singleplayer world again: no port, no cheats that came with it, and it pauses with the menu. */
    private static void closePort(Session s) {
        if (s.port != null) {
            s.port.channel().close();
            ((ServerNetworkIoAccess) s.server.getNetworkIo()).krovex$channels().remove(s.port);
        }
        ((IntegratedServerAccess) s.server).krovex$lanPort(-1);
        PlayerManager players = s.server.getPlayerManager();
        players.setCheatsAllowed(false);                                      // the world's own commands setting still counts for you
        for (ServerPlayerEntity p : players.getPlayerList()) players.sendCommandTree(p);
        if (lock == s) lock = null;
        MinecraftClient mc = MinecraftClient.getInstance();
        mc.execute(mc::updateWindowTitle);
    }

    /** Every client tick. */
    public static void tick(MinecraftClient mc) {
        FriendWorld.tick(mc);
        Session s = session;
        if (s != null && mc.getServer() != s.server) {                        // you left the world: Minecraft closed it for everybody
            s.closing = true;
            session = null;
            s.tunnel.close();
        } else if (s != null && !Friends.on()) {
            end(s);
            trouble = "Friends is off, so your world is closed for guests.";
        } else if (s != null) {
            tell();
            if (who == Who.PARTY) inviteParty();
        }
        Session l = lock;
        if (l != null && session != l && mc.getServer() != l.server) lock = null;
        String now = presence();
        if (!now.equals(saidPresence)) { saidPresence = now; Friends.presenceChanged(); }
    }

    /** What friends are told about you: a world they can join, or "" = nothing special. */
    static String presence() { return open() && who == Who.FRIENDS ? FriendWorld.HOSTED : ""; }

    // ------------------------------------------------------------------------------------------------ helpers

    static String norm(String uuid) { return uuid == null ? "" : uuid.replace("-", "").toLowerCase(java.util.Locale.ROOT); }

    static UUID uuid(String plain) {
        String s = norm(plain);
        if (!s.matches("[0-9a-f]{32}")) return null;
        return new UUID(Long.parseUnsignedLong(s, 0, 16, 16), Long.parseUnsignedLong(s, 16, 32, 16));
    }
}
