package com.krovex.client.features;

import com.krovex.client.gui.deck.KrovexToast;
import com.krovex.client.gui.kx.Kx;
import com.krovex.client.gui.kx.KxAccount;
import com.krovex.theme.json.Json;
import net.minecraft.client.MinecraftClient;
import net.minecraft.nbt.NbtString;
import net.minecraft.text.ClickEvent;
import net.minecraft.text.HoverEvent;
import net.minecraft.text.MutableText;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Identifier;

import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Play together: a small party of mutual Krovex friends. You invite friends from the Friends page; who accepts joins your
 * party. While you lead a party, every time you join a multiplayer server your members get a chat line and a toast with a
 * [Join] link (it still asks before connecting). Nothing ever connects by itself.
 * <p>
 * Everything goes through the cape server as "party" messages between mutual friends (invite / accept / leave /
 * go:&lt;address&gt;). The server also keeps who is in it and says so with every look for new messages: that is the truth, it shows the
 * members to each other, and a game restart does not end the party. An answer that was asked for before your last own step does not
 * count, and without such answers (an old server) the messages alone make the party, as before. Game thread only.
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
    /** The others in the party somebody else leads, without them and you: uuid -> name. Only the server knows them. */
    private static final Map<String, String> ROSTER = new LinkedHashMap<>();

    /** {@code era} counts account switches, {@code steps} your own steps, {@code open} those the server has not answered yet. */
    private static int era, steps, open;
    /** The server was heard about parties since the start / it has the party shown now / the next answer is taken over without "joined" lines. */
    private static boolean heard, confirmed, quiet;
    /** The sky of the leader; yours as you want it shared (null = not known yet for this party), as the server has it (null = not known), and the way there. */
    private static String sky = "", skyWant, skySent;
    private static boolean skyBusy;
    private static long skyAgain;

    /** Made anew by {@link #changed} whenever something above changes. */
    private static List<Member> everyone = List.of();
    private static Set<UUID> others = Set.of();
    private static UUID leaderId;

    public static boolean leading() { return !MEMBERS.isEmpty(); }
    public static boolean inParty() { return leading() || !leader.isEmpty(); }
    public static Map<String, String> members() { return MEMBERS; }
    public static String leader() { return leader; }
    public static String leaderName() { return leaderName; }

    /** Somebody in the party you are in or lead. uuid = 32 hex without dashes. */
    public record Member(String uuid, String name, boolean leader, boolean you) {}

    /** Everybody in the party, the leader first, you included; empty = no party. Members see each other, not only the leader. */
    public static List<Member> everyone() { return everyone; }

    /** Does this player lead the party you are in or lead? Yourself included. Cheap: asked every frame per player. */
    public static boolean isLeader(UUID id) {
        if (id == null || leaderId == null) return false;
        if (id.equals(leaderId)) return true;
        var p = leading() ? MinecraftClient.getInstance().player : null;                // a server can know you under another id
        return p != null && id.equals(p.getUuid());
    }

    /** Is this player in your party (leader included, you not)? Cheap. */
    public static boolean isMember(UUID id) { return id != null && others.contains(id); }

    /** The sky the leader shares, as {@code PartySky} writes it; "" = none, or you lead. */
    public static String leaderSky() { return leader.isEmpty() ? "" : sky; }

    /** Leading: tells the server your sky ("" = none). Only sends when it changed. Game thread. */
    static void shareSky(String wire) { skyWant = wire == null ? "" : wire; }

    /** Only once the server has your party, and again after a while when it did not work. */
    private static void sendSky() {
        if (!leading() || !confirmed || skyBusy || skyWant == null || skyWant.equals(skySent) || System.nanoTime() - skyAgain < 0) return;
        String wire = skyWant;
        int then = era;
        skyBusy = true;
        Thread.ofVirtual().start(() -> {
            int code = 0;
            try {
                HttpResponse<String> r = CapeSync.call("PUT", "/party/sky", "{\"sky\":" + Json.write(wire, false) + "}");
                code = r == null ? 0 : r.statusCode();
            } catch (Exception ignored) { }
            int got = code;
            MinecraftClient.getInstance().execute(() -> {
                if (then != era) return;
                skyBusy = false;
                if (got == 200 || got == 400) skySent = wire;                              // 400 = it does not take this one, asking again does not help
                else skyAgain = System.nanoTime() + 60_000_000_000L;
            });
        });
    }

    /** Waiting for this friend to answer your invite. */
    public static boolean invited(String uuid) {
        Long at = SENT.get(norm(uuid));
        if (MEMBERS.containsKey(norm(uuid))) return false;
        return at != null && System.currentTimeMillis() - at < INVITE_MS;
    }

    /** This player is in the same party: one you lead, or one you are in. */
    public static boolean with(String uuid) {
        String u = norm(uuid);
        return MEMBERS.containsKey(u) || !u.isEmpty() && u.equals(leader) || ROSTER.containsKey(u);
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
        send(u, "invite");
        Kx.toast("Party invite sent to " + name, u);
    }

    public static void accept(String leaderUuid) {
        String u = norm(leaderUuid);
        Object[] g = GOT.remove(u);
        if (g == null || System.currentTimeMillis() - (Long) g[1] >= INVITE_MS) { Kx.toastFailed("That party invite has run out."); return; }
        if (leading()) endOwn();
        if (!leader.isEmpty() && !leader.equals(u)) send(leader, "leave");
        clearLeader();
        leader = u;
        leaderName = (String) g[0];
        send(u, "accept");
        changed();
        say(u, Text.literal("You joined " + leaderName + "'s party. When they join a server you get a Join link here."));
    }

    public static void decline(String leaderUuid) { GOT.remove(norm(leaderUuid)); }

    /** Leave the party you are in, or end the one you lead. */
    public static void leave() {
        if (leading()) { endOwn(); changed(); say(Text.literal("You ended your party.")); return; }
        if (leader.isEmpty()) return;
        send(leader, "leave");
        say(leader, Text.literal("You left " + leaderName + "'s party."));
        clearLeader();
        changed();
    }

    /** Remove one friend from the party you lead. */
    public static void kick(String uuid) {
        String u = norm(uuid);
        String name = MEMBERS.remove(u);
        if (name == null) return;
        send(u, "leave");
        if (!leading()) clearOwn();
        changed();
    }

    private static void endOwn() {
        for (String m : MEMBERS.keySet()) send(m, "leave");
        MEMBERS.clear();
        SENT.clear();
        clearOwn();
    }

    private static void clearOwn() { lastAddress = ""; confirmed = false; skySent = skyWant = null; }

    private static void clearLeader() { leader = ""; leaderName = ""; leaderAddress = ""; sky = ""; ROSTER.clear(); confirmed = false; }

    /** You blocked or removed them: one of your members is out, or you are out of theirs, without a word. The server does the same by itself; its answer goes to {@link #answered(int)}. */
    static int blocked(String uuid) {
        String u = norm(uuid);
        SENT.remove(u);
        GOT.remove(u);
        boolean member = MEMBERS.remove(u) != null, led = !u.isEmpty() && u.equals(leader);
        if (!member && !led) return -1;
        if (led) {
            say(Text.literal("You left " + leaderName + "'s party."));
            clearLeader();
        } else if (!leading()) clearOwn();
        changed();
        quiet = true;
        return step();
    }

    // ------------------------------------------------------------------------------------------------ your steps and the server's answers

    /** A step of yours the server has to hear about first: until {@link #answered(int)} its answers about the party are old. */
    private static int step() { steps++; open++; return era; }

    static void answered(int then) {
        if (then != era || open == 0) return;
        open--;
        steps++;
        Friends.pollSoon();
    }

    private static void send(String to, String what) { Friends.sendParty(to, what, what.equals("accept") || what.equals("leave") ? step() : era); }

    /** Remember this before asking the server for the party, and hand it back with the answer. */
    static int mark() { return open > 0 ? -1 : steps; }

    /** The party as the server has it: null or {leader, address, sky, members: [{uuid, name}]}. */
    static void server(int asked, Object party) {
        if (asked != steps || open > 0 || !Friends.on()) return;
        String me = CapeSync.myId(), lead = "", address = "", its = "";
        Map<String, String> all = new LinkedHashMap<>();
        if (party instanceof Map<?, ?> m) {
            lead = norm(String.valueOf(m.get("leader")));
            address = m.get("address") instanceof String a ? a : "";
            its = m.get("sky") instanceof String s ? s : "";
            if (m.get("members") instanceof List<?> l)
                for (Object x : l) if (x instanceof Map<?, ?> p && all.size() <= MAX_MEMBERS) {
                    String u = norm(String.valueOf(p.get("uuid")));
                    if (u.matches("[0-9a-f]{32}")) all.put(u, Friends.shown(p.get("name")));
                }
        }
        boolean still = !heard, silent = quiet;
        heard = true;
        quiet = false;
        String name = all.remove(lead);
        all.remove(me);
        if (!lead.matches("[0-9a-f]{32}") || lead.equals(me) && all.isEmpty()) over();
        else if (lead.equals(me)) lead(all, its, still, silent);
        else follow(lead, name == null ? "A player" : name, all, address, its, still, silent);
        changed();
    }

    private static void over() {
        if (leading()) say(Text.literal("Your party is over."));
        else if (!leader.isEmpty()) say(leader, Text.literal(confirmed ? "You are no longer in " + leaderName + "'s party."
                : "You could not join " + leaderName + "'s party. It is full or over."));
        MEMBERS.clear();
        clearOwn();
        clearLeader();
    }

    private static void lead(Map<String, String> now, String its, boolean still, boolean silent) {
        clearLeader();
        confirmed = true;
        if (!skyBusy && skySent == null) skySent = its;       // not later: a second game with this account may share another one, and the two would never stop
        if (!leading() && still) {
            MEMBERS.putAll(now);
            say(Text.literal("You still lead your party with " + String.join(", ", now.values()) + "."));
            return;
        }
        for (String u : List.copyOf(MEMBERS.keySet())) if (!now.containsKey(u)) {
            String name = MEMBERS.remove(u);
            if (!silent) say(u, Text.literal(name + " left your party."));
        }
        for (var e : now.entrySet()) {
            if (MEMBERS.containsKey(e.getKey())) MEMBERS.put(e.getKey(), e.getValue());
            else if (silent) MEMBERS.put(e.getKey(), e.getValue());
            else joined(e.getKey(), e.getValue());
        }
    }

    private static void follow(String lead, String name, Map<String, String> now, String address, String its, boolean still, boolean silent) {
        boolean same = lead.equals(leader), told = same && confirmed && !silent;
        if (leading()) { MEMBERS.clear(); SENT.clear(); clearOwn(); }
        if (!same) {
            clearLeader();
            say(lead, Text.literal((still || silent ? "You are still in " : "You are in ") + name + "'s party."));
        }
        leader = lead;
        leaderName = name;
        leaderAddress = Friends.validAddress(address) && FriendChat.joinable(address) ? address : "";
        sky = its;
        confirmed = true;
        GOT.remove(lead);
        if (told) {
            for (var e : now.entrySet()) if (!ROSTER.containsKey(e.getKey())) say(e.getKey(), Text.literal(e.getValue() + " joined the party."));
            for (var e : ROSTER.entrySet()) if (!now.containsKey(e.getKey())) say(e.getKey(), Text.literal(e.getValue() + " left the party."));
        }
        ROSTER.clear();
        ROSTER.putAll(now);
    }

    /** Somebody new in the party you lead, known by their message or from the server, whichever comes first. */
    private static void joined(String uuid, String who) {
        SENT.remove(uuid);
        MEMBERS.put(uuid, who);
        String then = "They get a Join link when you join a server";
        news(uuid, who, Text.literal(who + " joined your party."), who + " joined your party", then, then);
        String addr = Friends.inviteAddress();
        if (Friends.validAddress(addr)) send(uuid, "go:" + addr);
    }

    /** The lists the pages, name tags and the party HUD read every frame. */
    private static void changed() {
        if (!inParty()) { everyone = List.of(); others = Set.of(); leaderId = null; return; }
        List<Member> l = new ArrayList<>();
        Member me = new Member(CapeSync.myId(), KxAccount.name(), leading(), true);
        if (leading()) l.add(me);
        else l.add(new Member(leader, leaderName, true, false));
        (leading() ? MEMBERS : ROSTER).forEach((u, n) -> l.add(new Member(u, n, false, false)));
        if (!leading()) l.add(me);
        Set<UUID> ids = new HashSet<>();
        for (Member m : l) if (!m.you) ids.add(HostWorld.uuid(m.uuid));
        everyone = List.copyOf(l);
        others = ids;
        leaderId = HostWorld.uuid(l.get(0).uuid);
    }

    // ------------------------------------------------------------------------------------------------ from the server

    static void incoming(String from, String name, String what) {
        if (!Friends.on()) return;
        String who = name == null || name.isBlank() ? "A friend" : name;
        switch (what) {
            case "invite" -> {
                if (from.equals(leader)) { send(from, "accept"); return; }       // their older Krovex was restarted and forgot that you are in it
                if (MEMBERS.containsKey(from)) return;
                GOT.put(from, new Object[] {who, System.currentTimeMillis()});
                MutableText line = prefix().append(Text.literal(who + " invited you to play together "))
                        .append(link("[Accept]", ACCEPT, from, "Join " + who + "'s party"));
                news(from, who, line, who + " invited you to a party", "Click to answer", "Accept in chat or on the Friends page");
            }
            case "accept" -> {
                if (SENT.remove(from) == null || !leader.isEmpty()) return;      // only friends we invited, while we lead
                if (MEMBERS.containsKey(from)) return;                           // the server's list was faster
                if (MEMBERS.size() >= MAX_MEMBERS) { send(from, "leave"); return; }
                joined(from, who);
                lookAgain();
            }
            case "leave" -> {
                if (from.equals(leader)) {
                    say(from, Text.literal("You are no longer in " + leaderName + "'s party."));    // ended, removed or full
                    clearLeader();
                    lookAgain();
                } else if (MEMBERS.remove(from) != null) {
                    say(from, Text.literal(who + " left your party."));
                    if (!leading()) clearOwn();
                    lookAgain();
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

    /** A message changed the party: the list that comes with it may be from just before, so it is read once more. */
    private static void lookAgain() {
        steps++;
        changed();
        Friends.pollSoon();
    }

    /** The server's answer to one of our party messages (200 = it has it, 0 = not reached). */
    static void answered(int then, String to, String what, int code) {
        if (then != era) return;                                                 // of the account before, or Friends is off now
        boolean leave = what.equals("leave"), accept = what.equals("accept");
        if (code != 200) {
            SENT.remove(to);
            if (leave) quiet = true;                                             // who is still there did not just join
            if (accept && to.equals(leader) && !confirmed) { clearLeader(); changed(); }
            // somebody who is no friend any more needs no goodbye, and no link
            if (code != 403 || accept || what.equals("invite"))
                Kx.toastFailed(code == 403 ? "You can only party with friends who added you back."
                        : code == 429 ? "Slow down a little, then try again." : "The Krovex server could not be reached.");
        }
        if (leave || accept) answered(then);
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
        sendSky();
        String addr = Friends.inviteAddress();
        if (addr.equals(lastAddress)) return;
        lastAddress = addr;
        if (!Friends.validAddress(addr)) return;
        for (String m : MEMBERS.keySet()) send(m, "go:" + addr);
    }

    /** Friends was turned off: you leave, and nobody is left waiting for you. */
    static void quit() {
        if (leading()) endOwn();
        else if (!leader.isEmpty()) send(leader, "leave");
        reset();
    }

    /** Account switch: the party belongs to the old account. */
    static void reset() {
        era++;
        open = 0;
        steps++;
        heard = quiet = skyBusy = false;
        skyAgain = 0;
        MEMBERS.clear(); SENT.clear(); GOT.clear(); clearLeader(); clearOwn();
        changed();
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
