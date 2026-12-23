package com.krovex.client.features;

import com.krovex.client.gui.deck.KrovexToast;
import com.krovex.client.gui.kx.Kx;
import net.minecraft.client.MinecraftClient;
import net.minecraft.nbt.NbtString;
import net.minecraft.text.ClickEvent;
import net.minecraft.text.HoverEvent;
import net.minecraft.text.MutableText;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Identifier;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Play together: a small party of mutual Krovex friends. You invite friends from the Friends page; who accepts joins your
 * party. While you lead a party, every time you join a multiplayer server your members get a chat line and a toast with a
 * [Join] link (it still asks before connecting). Nothing ever connects by itself.
 * <p>
 * Everything goes through the cape server as "party" messages between mutual friends (invite / accept / leave /
 * go:&lt;address&gt;); the party itself lives only in memory on each side, so a game restart ends it. Game thread only.
 */
public final class Party {
    private Party() {}

    private static final long INVITE_MS = 10 * 60_000L;
    private static final String ACCEPT = "party_accept", JOIN = "party_join";
    public static final int MAX_MEMBERS = 8;

    /** Your party when you lead it: uuid -> name, in the order they joined. */
    private static final Map<String, String> MEMBERS = new LinkedHashMap<>();
    /** Invites you sent: uuid -> when. */
    private static final Map<String, Long> SENT = new LinkedHashMap<>();
    /** Invites you got: leader uuid -> [name, when]. */
    private static final Map<String, Object[]> GOT = new LinkedHashMap<>();
    /** The party you are in (someone else leads it), "" = none. */
    private static String leader = "", leaderName = "";
    /** The last server address the leader sent (for the [Join] link). */
    private static String leaderAddress = "";
    private static String lastAddress = "";

    public static boolean leading() { return !MEMBERS.isEmpty(); }
    public static boolean inParty() { return leading() || !leader.isEmpty(); }
    public static Map<String, String> members() { return MEMBERS; }
    public static String leader() { return leader; }
    public static String leaderName() { return leaderName; }

    /** Waiting for this friend to answer your invite. */
    public static boolean invited(String uuid) {
        Long at = SENT.get(norm(uuid));
        return at != null && System.currentTimeMillis() - at < INVITE_MS;
    }

    /** This friend is in your party (you lead), or leads the party you are in. */
    public static boolean with(String uuid) {
        String u = norm(uuid);
        return MEMBERS.containsKey(u) || u.equals(leader);
    }

    /** A party invite from this friend you have not answered yet. */
    public static boolean invitedBy(String uuid) {
        Object[] g = GOT.get(norm(uuid));
        return g != null && System.currentTimeMillis() - (Long) g[1] < INVITE_MS;
    }

    // ------------------------------------------------------------------------------------------------ actions

    public static void invite(String uuid, String name) {
        String u = norm(uuid);
        if (!leader.isEmpty()) { Kx.toastFailed("Leave " + leaderName + "'s party first to start your own."); return; }
        if (MEMBERS.size() >= MAX_MEMBERS) { Kx.toastFailed("A party can have up to " + MAX_MEMBERS + " friends."); return; }
        if (MEMBERS.containsKey(u)) return;
        SENT.put(u, System.currentTimeMillis());
        Friends.sendParty(u, "invite");
        Kx.toast("Party invite sent to " + name, u);
    }

    public static void accept(String leaderUuid) {
        String u = norm(leaderUuid);
        Object[] g = GOT.remove(u);
        if (g == null || System.currentTimeMillis() - (Long) g[1] >= INVITE_MS) { Kx.toastFailed("That party invite has run out."); return; }
        if (leading()) endOwn();
        if (!leader.isEmpty() && !leader.equals(u)) Friends.sendParty(leader, "leave");
        leader = u;
        leaderName = (String) g[0];
        leaderAddress = "";
        Friends.sendParty(u, "accept");
        say(u, Text.literal("You joined " + leaderName + "'s party. When they join a server you get a Join link here."));
    }

    public static void decline(String leaderUuid) { GOT.remove(norm(leaderUuid)); }

    /** Leave the party you are in, or end the one you lead. */
    public static void leave() {
        if (leading()) { endOwn(); say(Text.literal("You ended your party.")); return; }
        if (leader.isEmpty()) return;
        Friends.sendParty(leader, "leave");
        say(leader, Text.literal("You left " + leaderName + "'s party."));
        clearLeader();
    }

    /** Remove one friend from the party you lead. */
    public static void kick(String uuid) {
        String u = norm(uuid);
        String name = MEMBERS.remove(u);
        if (name == null) return;
        Friends.sendParty(u, "leave");
        if (!leading()) lastAddress = "";
    }

    private static void endOwn() {
        for (String m : MEMBERS.keySet()) Friends.sendParty(m, "leave");
        MEMBERS.clear();
        SENT.clear();
        lastAddress = "";
    }

    private static void clearLeader() { leader = ""; leaderName = ""; leaderAddress = ""; }

    // ------------------------------------------------------------------------------------------------ from the server

    static void incoming(String from, String name, String what) {
        if (!Friends.on()) return;
        String who = name == null || name.isBlank() ? "A friend" : name;
        switch (what) {
            case "invite" -> {
                if (with(from)) return;
                GOT.put(from, new Object[] {who, System.currentTimeMillis()});
                MutableText line = prefix().append(Text.literal(who + " invited you to play together "))
                        .append(link("[Accept]", ACCEPT, from, "Join " + who + "'s party"));
                news(from, who, line, who + " invited you to a party", "Click to answer", "Accept in chat or on the Friends page");
            }
            case "accept" -> {
                if (SENT.remove(from) == null || !leader.isEmpty()) return;      // only friends we invited, while we lead
                if (MEMBERS.size() >= MAX_MEMBERS) { Friends.sendParty(from, "leave"); return; }
                MEMBERS.put(from, who);
                String then = "They get a Join link when you join a server";
                news(from, who, Text.literal(who + " joined your party."), who + " joined your party", then, then);
                String addr = Friends.inviteAddress();
                if (Friends.validAddress(addr)) Friends.sendParty(from, "go:" + addr);
            }
            case "leave" -> {
                if (from.equals(leader)) {
                    say(from, Text.literal("You are no longer in " + leaderName + "'s party."));    // ended, removed or full
                    clearLeader();
                } else if (MEMBERS.remove(from) != null) {
                    say(from, Text.literal(who + " left your party."));
                    if (!leading()) lastAddress = "";
                }
                GOT.remove(from);
            }
            default -> {
                if (!what.startsWith("go:") || !from.equals(leader)) return;
                String addr = what.substring(3);
                if (!Friends.validAddress(addr) || !FriendChat.joinable(addr)) return;
                leaderAddress = addr;
                String shown = StreamerMode.address(addr);
                news(from, leaderName, prefix().append(Text.literal(leaderName + " is playing on " + shown + " ")).append(link("[Join]", JOIN, addr, "Join " + shown)),
                        leaderName + " joined " + shown, "Click to open your chat with them", "Join from chat or the Friends page");
            }
        }
    }

    static void sendFailed(String to, int code) {
        String why = code == 403 ? "You can only party with friends who added you back."
                : code == 429 ? "Slow down a little, then try again." : "The Krovex server could not be reached.";
        SENT.remove(to);
        Kx.toastFailed(why);
    }

    /** krovex:party_accept / krovex:party_join from chat. False when the click is not ours. */
    public static boolean click(String what, String arg) {
        if (ACCEPT.equals(what)) { accept(arg); return true; }
        if (JOIN.equals(what)) {
            if (arg == null || leader.isEmpty() || !arg.equals(leaderAddress)) {
                MinecraftClient.getInstance().inGameHud.setOverlayMessage(Text.literal("That party link is old."), false);
                return true;
            }
            FriendChat.askJoin(arg, leaderName, true);
            return true;
        }
        return false;
    }

    /** The server the leader is on now ("" = none yet), for a Join button on the Friends page. */
    public static String leaderAddress() { return leaderAddress; }

    /** Leading: tell members each time you join another multiplayer server. Called from Friends.tick. */
    static void tick() {
        if (!leading()) return;
        String addr = Friends.inviteAddress();
        if (addr.equals(lastAddress)) return;
        lastAddress = addr;
        if (!Friends.validAddress(addr)) return;
        for (String m : MEMBERS.keySet()) Friends.sendParty(m, "go:" + addr);
    }

    /** Account switch or Friends turned off: the party belongs to the old account. */
    static void reset() {
        MEMBERS.clear(); SENT.clear(); GOT.clear(); clearLeader(); lastAddress = "";
    }

    // ------------------------------------------------------------------------------------------------ helpers

    private static MutableText prefix() {
        return Text.empty().append(Text.literal("[Krovex] ").formatted(Formatting.LIGHT_PURPLE));
    }

    private static MutableText link(String label, String id, String arg, String hover) {
        return Text.literal(label).styled(s -> s.withColor(Formatting.GREEN).withUnderline(true)
                .withClickEvent(new ClickEvent.Custom(Identifier.of("krovex", id), Optional.of(NbtString.of(arg))))
                .withHoverEvent(new HoverEvent.ShowText(Text.literal(hover))));
    }

    private static void say(Text line) { say("", line); }

    /** {@code friend} = whose face stands at it where there is no chat, "" = nobody's. */
    private static void say(String friend, Text line) {
        MinecraftClient mc = MinecraftClient.getInstance();
        Text full = line.getString().startsWith("[Krovex]") ? line : prefix().append(line);
        if (mc.world == null || mc.inGameHud == null) { Kx.toast(full.getString().replace("[Krovex] ", ""), friend); return; }
        mc.inGameHud.getChatHud().addMessage(full);
    }

    /**
     * On a title screen one card that a click answers ({@code there}); in a world the chat line and the card. Also in a pause menu: the card may go
     * by unseen there (Spotlight hides it with the HUD), and once the menu is closed its words are about that chat line.
     */
    private static void news(String friend, String name, Text chat, String title, String there, String line) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.world != null || !KrovexToast.on(mc.currentScreen)) say(friend, chat);
        KrovexToast.friends(java.util.List.of(new KrovexToast.Who(friend, name)), KrovexToast.Mark.PARTY, title, there, line);
    }

    private static String norm(String uuid) { return uuid == null ? "" : uuid.replace("-", "").toLowerCase(java.util.Locale.ROOT); }
}
