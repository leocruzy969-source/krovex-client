package com.krovex.client.gui.deck;

import com.krovex.client.features.ServerNotes;
import com.krovex.client.features.StreamerMode;
import com.krovex.client.gui.DragRows;
import com.krovex.client.gui.ServerMessage;
import com.krovex.client.gui.kx.KxPrefs;
import com.krovex.client.gui.kx.screens.KxTitleScreen;
import com.krovex.client.stats.ServersPlayed;
import net.minecraft.SharedConstants;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.multiplayer.ConnectScreen;
import net.minecraft.client.network.LanServerInfo;
import net.minecraft.client.network.LanServerQueryManager;
import net.minecraft.client.network.MultiplayerServerListPinger;
import net.minecraft.client.network.ServerAddress;
import net.minecraft.client.network.ServerInfo;
import net.minecraft.client.option.ServerList;
import net.minecraft.network.NetworkingBackend;
import net.minecraft.text.Text;
import net.minecraft.text.TranslatableTextContent;
import net.minecraft.util.Formatting;

import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * The servers and worlds the lobby shows, and starting them. Everything is read in the background; the lists are never null.
 * Servers are Minecraft's own list (servers.dat), so its Multiplayer screen always shows the same. Worlds: {@link LobbySaves}.
 */
final class LobbyGames {
    private LobbyGames() {}

    enum State { UNKNOWN, PINGING, ONLINE, OFFLINE }

    /**
     * {@code name} = as it may be shown (Streamer Mode); show the address only through {@code StreamerMode.address}.
     * {@code icon} = PNG bytes or null; {@code motd} = the bare words of its message; {@code lastPlayed} = ms, 0 = never.
     */
    record Server(String name, String address, State state, int players, int max, int ping, List<String> motd, byte[] icon, boolean favourite, long lastPlayed) {}
    /** {@code line} = "Survival, 2 hours ago"; {@code icon} = the world's icon.png or null. */
    record World(String id, String name, String line, java.nio.file.Path icon, long lastPlayed, boolean canPlay) {}

    /** What only the Servers page shows. {@code says} = its message, null = none; {@code version} = the server's version when this game's is not accepted, else "". */
    record Detail(ServerMessage says, String version, String iconKey, boolean lan) {}
    static final Detail NO_DETAIL = new Detail(null, "", "", false);

    /** The last thing a server answered; kept while it is asked again, so the list does not flicker. */
    private record Answer(State state, int players, int max, int ping, Text label, String version) {}
    private static final class Asked {
        final ServerInfo info;
        volatile long since;                           // when its thread began; 0 = still waiting for its turn
        volatile boolean answered, failed;
        Asked(ServerInfo info) { this.info = info; }
    }

    private static final int AT_ONCE = 5;
    private static final long GIVE_UP_MS = 9000, ENOUGH_MS = 3000;

    static volatile List<Server> servers = List.of(), lan = List.of();
    static volatile boolean serversLoaded;
    static final Map<Server, Detail> DETAILS = new java.util.IdentityHashMap<>();

    private static ServerList list;
    private static List<ServerInfo> shown = List.of(), shownLan = List.of();
    private static final Map<String, Answer> ANSWERS = new HashMap<>();
    private static final ArrayDeque<Asked> WAITING = new ArrayDeque<>();
    private static final List<Asked> ASKING = new ArrayList<>();
    private static final MultiplayerServerListPinger PINGER = new MultiplayerServerListPinger();
    private static ExecutorService pool;
    private static int generation;
    private static boolean changed, hidden;

    // ------------------------------------------------------------------ what the lobby shows

    /** Favourites first, then the order of Minecraft's own list. */
    static List<Server> servers() { return servers; }
    static List<World> worlds() { return LobbySaves.worlds; }
    static boolean worldsLoaded() { return LobbySaves.loaded; }
    /** Worlds other players opened on this network. */
    static List<Server> lan() { return lan; }
    static Detail detail(Server s) { return DETAILS.getOrDefault(s, NO_DETAIL); }

    /** Most recently played first, at most {@code n}. Servers that were never joined are left out. */
    static List<Server> recentServers(int n) {
        return servers.stream().filter(s -> s.lastPlayed() > 0).sorted(Comparator.comparingLong(Server::lastPlayed).reversed()).limit(n).toList();
    }

    /** Reads the lists again and pings (called when the lobby opens and when it comes back). */
    static void refresh() {
        ServersPlayed.register();
        LobbySaves.load();
        MinecraftClient mc = MinecraftClient.getInstance();
        int mine = ++generation;
        CompletableFuture.supplyAsync(() -> {
            ServerList l = new ServerList(mc);
            l.loadFile();
            ServersPlayed.last("");                    // reads that file here, not while drawing
            return l;
        }).thenAccept(l -> mc.execute(() -> {
            if (mine != generation) return;            // read again, or changed by the player in the meantime
            use(l);
            pingAll();
        }));
    }

    /** The player pressed Refresh: like {@link #refresh}, and the old answers go. */
    static void again() {
        ANSWERS.clear();
        build();
        refresh();
    }

    /** Keeps the pings going; the shell calls it once per tick. */
    static void tick() {
        PINGER.tick();
        LobbySaves.tick();
        long now = System.currentTimeMillis();
        for (var it = ASKING.iterator(); it.hasNext(); ) {
            Asked a = it.next();
            long waited = a.since == 0 ? 0 : now - a.since;
            boolean gone = a.failed || waited > 700 && refused(a.info);
            boolean enough = a.info.version != null && waited > ENOUGH_MS;      // the list data came, only the ping time is missing
            if (!a.answered && !gone && !enough && waited < GIVE_UP_MS) continue;
            it.remove();
            ANSWERS.put(a.info.address, a.answered || a.info.version != null ? answer(a) : new Answer(State.OFFLINE, 0, 0, -1, null, ""));
            changed = true;
        }
        while (ASKING.size() < AT_ONCE && !WAITING.isEmpty()) ask(WAITING.poll());
        tickLan(now);
        if (hidden != StreamerMode.hidesAddresses()) { hidden = !hidden; changed = true; }        // OBS was started or closed
        if (changed) build();
    }

    // ------------------------------------------------------------------ asking the servers

    private static void use(ServerList l) {
        list = l;
        serversLoaded = true;
        changed = true;
    }

    private static void pingAll() {
        stopPings();
        for (int i = 0; i < list.size(); i++) WAITING.add(new Asked(list.get(i)));
    }

    private static void stopPings() {
        WAITING.clear();
        ASKING.clear();
        PINGER.cancel();
    }

    private static void ask(Asked a) {
        ASKING.add(a);
        MinecraftClient mc = MinecraftClient.getInstance();
        ServerInfo info = a.info;
        info.setStatus(ServerInfo.Status.PINGING);
        info.label = Text.empty();
        info.playerCountLabel = Text.empty();
        info.players = null;
        info.version = null;
        ServerList from = list;
        NetworkingBackend net = NetworkingBackend.remote(mc.options.shouldUseNativeTransport());
        if (pool == null) {                            // a dead address holds its thread for 20 seconds: the next ones get their own
            var p = new ThreadPoolExecutor(4 * AT_ONCE, 4 * AT_ONCE, 30, TimeUnit.SECONDS, new LinkedBlockingQueue<>(), r -> {
                Thread t = new Thread(r, "Krovex server ping");
                t.setDaemon(true);
                return t;
            });
            p.allowCoreThreadTimeOut(true);
            pool = p;
        }
        pool.execute(() -> {                           // looking up the address can take seconds
            a.since = System.currentTimeMillis();
            try {
                PINGER.add(info, () -> mc.execute(() -> { if (from == list) from.saveFile(); }), () -> {
                    boolean fits = info.protocolVersion == SharedConstants.getGameVersion().protocolVersion();
                    info.setStatus(fits ? ServerInfo.Status.SUCCESSFUL : ServerInfo.Status.INCOMPATIBLE);
                    a.answered = true;
                }, net);
            } catch (Exception e) {                    // also a refused connection, which netty throws without saying so
                info.setStatus(ServerInfo.Status.UNREACHABLE);
                a.failed = true;
            }
        });
    }

    /** Has the pinger written its "Can't connect" note into the entry? (It has no other way to say so.) */
    private static boolean refused(ServerInfo info) {
        return info.version == null && info.label != null && info.label.getContent() instanceof TranslatableTextContent t
                && t.getKey().startsWith("multiplayer.status.cannot");
    }

    private static Answer answer(Asked a) {
        ServerInfo i = a.info;
        boolean fits = i.protocolVersion == SharedConstants.getGameVersion().protocolVersion();
        String version = fits ? "" : i.version == null || i.version.getString().isBlank() ? "another version" : plain(i.version.getString());
        return new Answer(State.ONLINE, i.players == null ? 0 : i.players.online(), i.players == null ? 0 : i.players.max(), a.answered ? (int) i.ping : -1, i.label, version);
    }

    private static String plain(String s) {
        String t = Formatting.strip(s);
        return t == null ? "" : t.replaceAll("\\s+", " ").trim();
    }

    // ------------------------------------------------------------------ the server's message

    /** The words as Minecraft shows them. Made from a copy: a server that did not answer the ping has a message too, but its entry says "still asking". */
    static ServerMessage says(Text label) {
        ServerInfo copy = new ServerInfo("", "", ServerInfo.ServerType.OTHER);
        copy.setStatus(ServerInfo.Status.SUCCESSFUL);
        copy.label = label;
        return ServerMessage.of(copy);
    }

    // ------------------------------------------------------------------ the list

    private static void build() {
        changed = false;
        if (list == null) return;
        var fav = KxPrefs.get().favouriteServers;
        List<ServerInfo> order = new ArrayList<>();
        for (int i = 0; i < list.size(); i++) order.add(list.get(i));
        order.sort(Comparator.comparingInt(i -> fav.contains(i.address) ? 0 : 1));
        List<Server> out = new ArrayList<>();
        Map<Server, Detail> details = new java.util.IdentityHashMap<>();
        for (ServerInfo i : order) {
            Answer a = ANSWERS.get(i.address);
            ServerMessage says = a == null || a.label() == null ? null : says(a.label());
            if (says != null && says.isEmpty()) says = null;
            Server s = new Server(shownName(i.name), i.address, a == null ? State.PINGING : a.state(), a == null ? 0 : a.players(), a == null ? 0 : a.max(), a == null ? -1 : a.ping(),
                    says == null ? List.of() : List.of(says.words()), i.getFavicon(), fav.contains(i.address), ServersPlayed.last(i.address));
            out.add(s);
            details.put(s, new Detail(says, a == null ? "" : a.version(), i.getFavicon() == null ? "" : i.address + "|" + Arrays.hashCode(i.getFavicon()), false));
        }
        for (Server s : lan) details.put(s, new Detail(null, "", "", true));
        DETAILS.clear();
        DETAILS.putAll(details);
        shown = order;
        servers = List.copyOf(out);
    }

    private static String shownName(String name) {
        String n = plain(name == null ? "" : name);
        return n.isEmpty() ? "Minecraft Server" : StreamerMode.place(n);
    }

    /** Minecraft's entry behind a card, or null when it has gone. */
    static ServerInfo entry(Server s) {
        for (int i = 0; i < servers.size() && i < shown.size(); i++) if (servers.get(i) == s) return shown.get(i);
        for (int i = 0; i < lan.size() && i < shownLan.size(); i++) if (lan.get(i) == s) return shownLan.get(i);
        ServerInfo same = null;                        // an older copy of the card: the same address, best with the same name
        for (ServerInfo i : shown) if (i.address.equals(s.address()) && (same == null || shownName(i.name).equals(s.name()))) same = i;
        return same;
    }

    /** The list, ready to be changed. A read that is still under way would bring back the old one: it is dropped. */
    private static ServerList own() {
        generation++;
        if (list == null) {
            ServerList l = new ServerList(MinecraftClient.getInstance());
            l.loadFile();
            use(l);
        }
        return list;
    }

    private static void saved() {
        list.saveFile();
        changed = true;
        build();
    }

    static void favourite(Server s) {
        var fav = KxPrefs.get().favouriteServers;
        if (!fav.remove(s.address())) fav.add(s.address());
        KxPrefs.get().save();
        build();
    }

    /** Adds a server like Minecraft does: one that was only joined directly before moves to the visible list. */
    static void add(String name, String address, ServerInfo.ResourcePackPolicy packs) {
        ServerList l = own();
        ServerInfo made = new ServerInfo(name, address, ServerInfo.ServerType.OTHER), old = l.tryUnhide(address);
        made.setResourcePackPolicy(packs);
        if (old == null) l.add(made, false);
        else old.copyWithSettingsFrom(made);
        WAITING.add(new Asked(old == null ? made : old));
        saved();
    }

    static void edit(ServerInfo opened, String name, String address, ServerInfo.ResourcePackPolicy packs) {
        ServerList l = own();
        ServerInfo entry = null;                       // the list may have been read again while the form was open
        for (int i = 0; i < l.size(); i++) {
            ServerInfo e = l.get(i);
            if (e == opened) { entry = e; break; }
            if (entry == null && e.address.equals(opened.address) && e.name.equals(opened.name)) entry = e;
        }
        if (entry == null) { LobbyKit.toastFailed("That server is no longer on your list"); return; }
        var fav = KxPrefs.get().favouriteServers;
        if (!entry.address.equals(address) && fav.remove(entry.address)) {      // the star stays with the server
            fav.add(address);
            KxPrefs.get().save();
        }
        entry.name = name;
        entry.address = address;
        entry.setResourcePackPolicy(packs);
        WAITING.add(new Asked(entry));
        saved();
    }

    static void delete(Server s) {
        ServerInfo e = entry(s);
        if (e == null) return;
        own().remove(e);
        saved();
    }

    /** Puts a server directly behind ({@code after}) or in front of another one; all others keep their order. Saves once. */
    static void put(ServerInfo e, ServerInfo beside, boolean after) {
        ServerList l = own();
        if (DragRows.put(l.size(), l::get, l::set, e, beside, after)) saved();
    }

    // ------------------------------------------------------------------ worlds on this network

    private static LanServerQueryManager.LanServerDetector detector;
    private static LanServerQueryManager.LanServerEntryList found;
    private static long lanWanted, lanFailed;

    /** The Servers page shows: look for worlds on this network (it stops by itself soon after). */
    static void lookForLan() { lanWanted = System.currentTimeMillis(); }

    private static void tickLan(long now) {
        if (now - lanWanted > 2000) { stopLan(); return; }
        if (detector == null && now - lanFailed > 30_000) {
            try {
                found = new LanServerQueryManager.LanServerEntryList();
                detector = new LanServerQueryManager.LanServerDetector(found);
                detector.start();
            } catch (IOException | RuntimeException e) {
                detector = null;
                lanFailed = now;
            }
        }
        List<LanServerInfo> news = detector == null ? null : found.getEntriesIfUpdated();
        if (news == null) return;
        List<ServerInfo> infos = new ArrayList<>();
        List<Server> out = new ArrayList<>();
        for (LanServerInfo i : news) {
            infos.add(new ServerInfo(i.getMotd(), i.getAddressPort(), ServerInfo.ServerType.LAN));
            out.add(new Server(shownName(i.getMotd()), i.getAddressPort(), State.ONLINE, 0, 0, -1, List.of(), null, false, 0));
        }
        shownLan = infos;
        lan = List.copyOf(out);
        changed = true;
    }

    static void stopLan() {
        lanWanted = 0;
        if (detector == null) return;
        detector.interrupt();
        detector = null;
        shownLan = List.of();
        lan = List.of();
    }

    // ------------------------------------------------------------------ joining

    static void join(Server s) {
        ServerInfo e = entry(s);
        connect(e != null ? e : new ServerInfo(s.name(), s.address(), ServerInfo.ServerType.OTHER));
    }

    /** Direct connect: joins an address without putting it on the list (Minecraft keeps its settings out of sight). */
    static void direct(String address) {
        MinecraftClient mc = MinecraftClient.getInstance();
        ServerList l = own();
        ServerInfo e = l.get(address);
        if (e == null) {
            e = new ServerInfo(Text.translatable("selectServer.defaultName").getString(), address, ServerInfo.ServerType.OTHER);
            l.add(e, true);
            l.saveFile();
        }
        mc.options.lastServer = address;
        mc.options.write();
        connect(e);
    }

    /** Why this account cannot play online, or null. */
    static String online() {
        Text why = KxTitleScreen.multiplayerDisabled(MinecraftClient.getInstance());
        return why == null ? null : why.getString();
    }

    private static void connect(ServerInfo info) {
        String why = online();
        if (why == null && !ServerAddress.isValid(info.address)) why = "That address does not look right";
        if (why != null) { LobbyKit.toastFailed(why); return; }
        MinecraftClient mc = MinecraftClient.getInstance();
        Screen back = home();
        Runnable go = () -> {
            stopPings();
            stopLan();
            ConnectScreen.connect(back, mc, ServerAddress.parse(info.address), info, false, null);
        };
        if (mc.options.skipMultiplayerWarning) mc.send(go);
        else open(new LobbyWarning(back, go));
    }

    static void play(World w) { LobbySaves.play(w); }

    /** The screen to come back to. */
    static Screen home() {
        LobbyShell shell = LobbyShell.get();
        return shell != null && shell.title() != null ? shell.title() : MinecraftClient.getInstance().currentScreen;
    }

    static void open(Screen s) {
        LobbyShell shell = LobbyShell.get();
        MinecraftClient mc = MinecraftClient.getInstance();
        if (shell != null) shell.screen(s);
        else mc.send(() -> mc.setScreen(s));
    }

    /** Is this friend's server the same one? */
    static boolean same(String address, String other) { return ServerNotes.key(address).equals(ServerNotes.key(other)); }
}
