package com.krovex.client.lobby.live;

import com.krovex.client.KrovexClientMod;
import com.krovex.client.features.Features;
import com.krovex.client.features.FriendLobby;
import com.krovex.client.features.Friends;
import com.krovex.client.features.HostWorld;
import com.krovex.client.features.Privacy;
import com.krovex.client.features.world.LobbyTunnel;
import com.krovex.client.gui.deck.KrovexToast;
import com.krovex.client.gui.kx.Kx;
import com.krovex.client.gui.kx.KxPrefs;
import com.krovex.client.gui.kx.screens.KxLobbyJoinScreen;
import com.krovex.client.gui.kx.screens.KxSocialScreen;
import com.krovex.client.gui.kx.screens.KxTitleScreen;
import com.krovex.client.lobby.LobbyPlaces;
import com.krovex.client.lobby.LobbyScene;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.ChatScreen;
import net.minecraft.client.gui.screen.ConfirmScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.text.Text;
import org.slf4j.LoggerFactory;

/**
 * Lobby together: friends walk around in one Lobby, live. The pages and the scene only use this class; the line to the
 * server is behind it ({@link LobbyCore}, {@link LobbyTunnel}). Render thread only.
 */
public final class LobbyLive {
    private LobbyLive() {}

    public enum State { OFF, CONNECTING, ON }

    /** Somebody in the shared Lobby. The host comes first, you are in the list too. */
    public record Guest(UUID uuid, String name, boolean host, boolean you) {}

    /**
     * Where somebody is. {@code flags}: {@link #SIT}, {@link #RUN}, {@link #AIR}. {@code at} = when it was true for them, on
     * this PC's clock in nanoseconds: draw a little (about 150 ms) behind now and slide from one to the next.
     */
    public record Move(float x, float y, float z, float yaw, int flags, long at) {}
    public static final int SIT = 1, RUN = 2, AIR = 4;

    /** Something somebody did once. The meaning of the numbers belongs to the scene (LobbyShared). */
    public record Act(String what, String id, float a, float b, float c, float d) {}

    /** The place the host shows: a built-in scene key and the sky as in PartySky's wire format ("" = your own sky). */
    public record Place(String scene, String sky) {}

    /** The scene listens here; all calls come from {@link #tick}. */
    public interface Scene {
        void move(UUID who, Move move);
        void act(UUID who, Act act);
        /** Somebody (or this player) just came in: the host's scene answers with what is on and off now, as acts for them. */
        List<Act> now();
    }

    private static final LobbyCore CORE = new LobbyCore(new LobbyCore.Home() {
        @Override public String base() { return FriendLobby.base(); }
        @Override public String token() { return FriendLobby.token(); }
        @Override public void badToken() { FriendLobby.badToken(); }
        @Override public boolean blocked(String uuid) { return Privacy.isBlocked(uuid); }
    });
    private static final String FLAG = "lobbyWalkIn";
    private static final long AGAIN_MS = 30_000;

    /** Friends to invite as soon as your Lobby is open, and who was invited when. */
    private static final Set<UUID> PENDING = new LinkedHashSet<>();
    private static final Map<UUID, Long> ASKED = new HashMap<>();
    /** The title shows the Lobby because of this, whatever look is picked. */
    private static boolean borrowed;
    /** On the way out of a world into a Lobby: that world does not end the visit. */
    private static boolean entering;
    private static boolean wasOn, wasHost;
    private static List<Privacy.Blocked> blocked = List.of();

    // ------------------------------------------------------------------------------------------------ for the pages

    public static State state() { return CORE.state(); }
    public static boolean on() { return state() == State.ON; }
    public static boolean hosting() { return CORE.hosting(); }
    public static boolean visiting() { return CORE.visiting(); }
    /** The host's name while visiting, else "". */
    public static String hostName() { return CORE.hostName(); }
    /** One plain line about what went wrong last, or "" ("Krz closed the Lobby."). */
    public static String trouble() { return CORE.trouble(); }
    public static void clearTrouble() { CORE.trouble("", false); }
    /** "" or why this PC can't do it now ("You need a Microsoft account for this."). */
    public static String missing() { return FriendLobby.missing(); }
    public static List<Guest> people() { return CORE.people(); }

    /** Every mutual friend may walk in while your Lobby is open; else only who you invited. Off by default (flag lobbyWalkIn). */
    public static boolean walkIn() { return Features.flag("capes", FLAG, false); }
    public static void walkIn(boolean on) {
        var store = KrovexClientMod.moduleStateStore();
        if (store == null) return;
        store.stateFor("capes").setFlag(FLAG, on);
        store.save();
    }

    /** Opens your own Lobby for friends. From inside a world it asks first. */
    public static void open() {
        if (hosting()) return;
        if (!able()) { PENDING.clear(); return; }
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.world == null) { start(); return; }
        Screen from = under(mc);
        ask("open your Lobby?", "", "Open", yes -> {
            if (!yes) { PENDING.clear(); mc.setScreen(from); return; }
            entering = true;
            try {
                mc.disconnect(ClientWorld.QUITTING_MULTIPLAYER_TEXT);          // waits until a world of your own is saved
                start();
                title(null);
            } finally { entering = false; }
        });
    }

    private static void start() {
        CORE.leave(0);
        ASKED.clear();
        KxPrefs p = KxPrefs.get();
        CORE.walkIn(walkIn());
        CORE.showing(shareable(p.lobbyScene), FriendLobby.sky(), System.nanoTime());
        CORE.open();
        settle();
    }

    /** The host closes it for everybody; a visitor goes home. */
    public static void leave() {
        PENDING.clear();
        CORE.leave(0);
        CORE.trouble("", false);
        wasOn = false;
        settle();
    }

    /** Opens your Lobby when it is closed, then sends the invite. */
    public static void invite(UUID friend) {
        if (friend == null || invited(friend)) return;
        if (visiting()) { Kx.toastFailed("You are visiting " + hostName() + ". Go home first."); return; }
        PENDING.add(friend);
        if (!hosting()) open();
    }

    /** The invite is on its way, or went out a moment ago. */
    public static boolean invited(UUID friend) {
        Long at = ASKED.get(friend);
        return PENDING.contains(friend) || at != null && System.currentTimeMillis() - at < AGAIN_MS;
    }

    private static void send(UUID to) {
        String id = to.toString();
        Friends.Friend f = Friends.friend(id.replace("-", ""));
        String name = f == null ? "your friend" : f.name();
        ASKED.put(to, System.currentTimeMillis());
        Thread.ofVirtual().start(() -> {
            String no;
            try { no = LobbyTunnel.invite(FriendLobby.base(), FriendLobby::token, FriendLobby::badToken, id); }
            catch (RuntimeException e) { no = "The invite could not be sent."; }
            String wrong = no;
            MinecraftClient.getInstance().execute(() -> {
                if (wrong.isEmpty()) { Kx.toast("Invited " + name + " to your Lobby", id); return; }
                ASKED.remove(to);
                Kx.toastFailed(wrong);
            });
        });
    }

    /** This friend's Lobby can be visited now: they invited you a moment ago, or it is open for all their friends. */
    public static boolean canVisit(UUID friend) {
        if (friend == null) return false;
        Friends.Friend f = Friends.friend(friend.toString().replace("-", ""));
        return f != null && f.mutual() && (FriendLobby.invited(friend) || f.online() && FriendLobby.HOSTED.equals(f.server()));
    }

    /** They invited you by name (a card or note may say so). */
    public static boolean asksMe(UUID friend) { return FriendLobby.asks(friend); }

    /** Goes there. From inside a world it asks first, leaves the world and shows the Lobby title. */
    public static void visit(UUID friend, String name) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (friend == null) return;
        if (visiting() && friend.equals(CORE.hostId())) { if (on() && mc.world == null && !(mc.currentScreen instanceof KxTitleScreen)) title(mc.currentScreen); return; }
        if (!able()) return;
        String who = name == null || name.isBlank() ? "your friend" : name;
        Screen from = under(mc);
        if (mc.world == null) { go(from, friend, who); return; }
        ask("visit " + who + "'s Lobby?", FriendLobby.invited(friend) ? who + " invited you." : "", "Visit", yes -> {
            if (yes) go(from, friend, who); else mc.setScreen(from);
        });
    }

    /** On the Lobby title the page shows how it goes; from anywhere else a small card does, and a "no" leaves everything as it was. */
    private static void go(Screen from, UUID friend, String name) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.world == null && lobbyTitle(from)) {
            if (mc.currentScreen != from) mc.setScreen(from);
            connect(friend, name);
        } else mc.setScreen(new KxLobbyJoinScreen(from, friend, name));
    }

    /** For {@link KxLobbyJoinScreen}: opens the line; {@link #tick} brings you in when it stands. */
    public static void connect(UUID friend, String name) {
        PENDING.clear();
        CORE.visit(friend, name);
        wasOn = false;
    }

    /** The host sends somebody home; they need a new invite. */
    public static void remove(UUID guest) {
        PENDING.remove(guest);
        ASKED.remove(guest);
        CORE.remove(guest);
    }

    // ------------------------------------------------------------------------------------------------ for the scene

    public static void scene(Scene s) { CORE.scene(s); }
    /** The place of the host while visiting, else null. */
    public static Place place() { return CORE.place(); }
    /** The host's own place and sky, every frame; sent when they change. A place made from a server's spawn is told as the first built-in one. */
    public static void showing(Place mine) {
        if (mine != null) CORE.showing(shareable(mine.scene()), mine.sky() == null ? "" : mine.sky(), System.nanoTime());
    }
    /** The place friends see when you show {@code key}: the spawn of a server never leaves this PC, so the first built-in place stands in for it. */
    public static String shareable(String key) { return key == null || LobbyPlaces.server(key) || !LobbyPlaces.valid(key) ? LobbyScene.KEYS[0] : key; }
    /** Where you are, every frame while on; sent only when it changes, at most 8 times a second. */
    public static void me(float x, float y, float z, float yaw, int flags) { CORE.me(x, y, z, yaw, flags, System.nanoTime()); }
    public static void act(Act act) { CORE.act(act); }

    // ------------------------------------------------------------------------------------------------ for the title screens and the friends' side

    /** The title is the Lobby now, whatever look is picked: friends are in yours, or you are in theirs. */
    public static boolean shows() { return borrowed; }

    /** Not a friend any more, or blocked. */
    public static void unfriended(String uuid) {
        UUID id = LobbyCore.id(uuid == null ? "" : uuid.replace("-", ""));
        FriendLobby.drop(id);
        if (visiting() && id.equals(CORE.hostId())) leave();
        else if (hosting()) { CORE.remove(id); PENDING.remove(id); ASKED.remove(id); }
    }

    /** Another account: nothing of the old one goes on. */
    public static void accountChanged() { leave(); ASKED.clear(); }

    /** The game closes: the visitors hear it now. */
    public static void stopping() { CORE.leave(500); }

    // ------------------------------------------------------------------------------------------------ every tick

    public static void tick(MinecraftClient mc) {
        if (state() == State.OFF && !borrowed && !wasOn) {
            if (!PENDING.isEmpty() && !(mc.currentScreen instanceof ConfirmScreen)) PENDING.clear();
            FriendLobby.tick();
            return;
        }
        boolean host = hosting(), was = state() != State.OFF;
        KxLobbyJoinScreen joining = mc.currentScreen instanceof KxLobbyJoinScreen j ? j : null;
        if (was && (mc.world != null || mc.getServer() != null) && !entering && joining == null) leave();
        else {
            String no = was ? missing() : "";
            if (!no.isEmpty()) { CORE.leave(0); CORE.trouble(no, true); }
            CORE.walkIn(walkIn());
            List<Privacy.Blocked> now = Privacy.blocked();
            if (now != blocked) { blocked = now; CORE.list(); }
            try { CORE.tick(System.nanoTime()); }
            catch (RuntimeException e) {
                LoggerFactory.getLogger("krovex-client").warn("Lobby together was closed", e);
                CORE.leave(0);
                CORE.trouble("Something went wrong in the Lobby, so it is closed.", true);
            }
            if (on()) {
                if (!wasOn) { wasOn = true; wasHost = host; if (visiting()) FriendLobby.used(CORE.hostId()); }
                if (joining != null && visiting()) arrive(mc, joining);
                if (hosting() && !PENDING.isEmpty()) { for (UUID id : PENDING) send(id); PENDING.clear(); }
            } else if (state() == State.OFF) {
                if (was) ended(mc, host, joining != null);
                wasOn = false;
                PENDING.clear();
            }
        }
        settle();
        FriendLobby.tick();
    }

    /** It ended, and not by your own hand. The Lobby page and the small card show {@link #trouble} themselves. */
    private static void ended(MinecraftClient mc, boolean host, boolean card) {
        if (trouble().isEmpty() || card) return;
        if (mc.currentScreen instanceof KxTitleScreen && lobbyLook()) return;
        if (!wasOn) Kx.toastFailed(trouble());
        else if (CORE.wrong()) KrovexToast.warn("lobby", wasHost ? "Your Lobby is closed for guests" : "You left your friend's Lobby", trouble(), null);
        else Kx.toast(trouble());
        clearTrouble();                                                        // told
    }

    private static void settle() { borrowed = state() != State.OFF && (borrowed || on() || hosting()); }

    /** The line stands: out of the world, if you are in one, and to the title. */
    private static void arrive(MinecraftClient mc, KxLobbyJoinScreen card) {
        if (card.arrived()) return;
        settle();
        mc.send(() -> {
            if (mc.currentScreen != card) { leave(); return; }                  // gone back in the last moment
            if (!visiting()) { card.again(); return; }
            entering = true;
            try {
                boolean world = mc.world != null;
                if (world) mc.disconnect(ClientWorld.QUITTING_MULTIPLAYER_TEXT);
                title(world ? null : card.from());
            } catch (RuntimeException e) {
                LoggerFactory.getLogger("krovex-client").warn("Could not leave the world for a visit", e);
                leave();
                if (mc.world == null) mc.setScreen(new TitleScreen());
            } finally { entering = false; }
        });
    }

    // ------------------------------------------------------------------------------------------------ helpers

    private static boolean able() {
        String no = missing();
        if (no.isEmpty()) return true;
        CORE.trouble(no, true);
        if (!lobbyTitle(MinecraftClient.getInstance().currentScreen)) { Kx.toastFailed(no); clearTrouble(); }
        return false;
    }

    /** This screen shows the Lobby now. */
    private static boolean lobbyTitle(Screen s) { return s instanceof KxTitleScreen && (borrowed || lobbyLook()); }

    /** The Lobby is the title that was picked. */
    private static boolean lobbyLook() { return KxPrefs.get().customMenu && KxPrefs.TITLE_LOBBY.equals(KxPrefs.get().titleStyle); }

    /** The screen a question goes back to. */
    private static Screen under(MinecraftClient mc) { return mc.currentScreen instanceof ChatScreen ? null : mc.currentScreen; }

    /** The title screen again: {@code from}, the one below it, or a new one. With {@link #shows} it is the Lobby. */
    private static void title(Screen from) {
        Screen t = from instanceof KxSocialScreen s ? s.title() : from;
        MinecraftClient.getInstance().setScreen(t instanceof KxTitleScreen ? t : new TitleScreen());
    }

    /** The question before a world is left. */
    private static void ask(String what, String why, String yes, it.unimi.dsi.fastutil.booleans.BooleanConsumer then) {
        MinecraftClient mc = MinecraftClient.getInstance();
        boolean own = mc.isInSingleplayer();
        String first = own ? "Leave this world and " : "Leave this server and ";
        String cost = HostWorld.hosting() ? "Your world is saved and closed for your guests." : own ? "Your world is saved first." : "";
        mc.setScreen(new ConfirmScreen(then, Text.literal(first + what), Text.literal((why + " " + cost).trim()), Text.literal(yes), Text.literal("Cancel")));
    }
}
