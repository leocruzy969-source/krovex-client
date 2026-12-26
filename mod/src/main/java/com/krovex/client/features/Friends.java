package com.krovex.client.features;

import com.krovex.theme.json.Json;
import net.minecraft.client.MinecraftClient;

import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Krovex friends, through the cape server (same sign-in as capes). Settings live on the "capes" module state:
 * flag "friends" (default off) = take part at all, flag "friendsServer" (default on) = show my server to mutual friends.
 * While on: tells the server "I am playing" about every 30 s (with the server address or "Singleplayer" when shared),
 * reads the friends list while the Friends page is open, and reads new messages (about every 15 s, every 4 s while a
 * chat is open). Messages and party invites go only between MUTUAL friends (the server checks) and are kept in memory
 * per friend; the server keeps them 7 days. Somebody who has not added you back yet can get two messages (message requests):
 * they see them with your friend request, and both sides find them in the conversation once it is accepted. Everything runs off the game thread; listeners are called ON the game thread.
 */
public final class Friends {
    private Friends() {}

    /** offline = an offline (non-Microsoft) account: label it, its name is not verified by Mojang. */
    /**
     * agoMs = time since a mutual friend was last online (-1 = unknown or online now). Only for somebody who has not added you
     * back: left = how many message requests you may still send them (0-2), closed = they take no message requests.
     */
    public record Friend(String uuid, String name, boolean mutual, boolean online, String server, boolean offline, long agoMs, int left, boolean closed) {
        public Friend(String uuid, String name, boolean mutual, boolean online, String server, boolean offline, long agoMs) {
            this(uuid, name, mutual, online, server, offline, agoMs, 0, false);
        }
        public Friend(String uuid, String name, boolean mutual, boolean online, String server, boolean offline) {
            this(uuid, name, mutual, online, server, offline, -1);
        }
        /** You may write to them now: a mutual friend, or a message request that is still free. */
        public boolean writable() { return mutual || left > 0 && !closed; }
    }
    /** Somebody who added you. messages = the message requests they wrote with it (at most 2, oldest first; not mine). */
    public record Request(String uuid, String name, boolean offline, List<Message> messages) {
        public Request(String uuid, String name, boolean offline) { this(uuid, name, offline, List.of()); }
    }
    /** How many messages somebody may send before the other one accepts. */
    public static final int MESSAGE_REQUESTS = 2;

    /**
     * One chat entry. friend = uuid (32 hex, no dashes) of the OTHER player, name = their name as the server knows it
     * ("" for your own entries), mine = you sent it, invite = a party invite (then text is the server address),
     * at = server time in epoch milliseconds, id = server id (ordering).
     */
    public record Message(long id, String friend, String name, boolean mine, boolean invite, String text, long at) {}

    /** Hooks for the UI. All calls happen on the game thread. Every method has an empty default. */
    public interface Listener {
        /**
         * A text message from a friend. live = it arrived while the game runs (toast / chat line material);
         * false = history read at game start (already in the conversation, counted as unread when it is new).
         */
        default void message(Message m, boolean live) {}
        /** A party invite from a friend (m.text() = server address). Same meaning of live. Never join by itself. */
        default void invite(Message m, boolean live) {}
        /** A friend invites you into the world they host (features/HostWorld). Only ones that arrive while the game runs. */
        default void world(String friendUuid, String name, String world) {}
        /** A friend invites you to their Lobby (lobby/live). Only ones that arrive while the game runs. */
        default void lobby(String friendUuid, String name) {}
        /** Your own message / invite reached the server (it is now in the conversation). */
        default void sent(Message m) {}
        /** Sending did not work. reason = a plain sentence for the player. */
        default void sendFailed(String friendUuid, String reason) {}
    }

    private static final int KEEP_PER_FRIEND = 200;
    private static final long INVITE_MS = 5 * 60_000L;
    private static final long POLL_NS = 15_000_000_000L, POLL_OPEN_NS = 4_000_000_000L, POLL_MAX_NS = 300_000_000_000L;

    private static volatile List<Friend> friends = List.of();
    private static volatile List<Request> requests = List.of();
    private static volatile String status = "";
    private static volatile boolean busy, loaded, wasOn;
    private static volatile long lastBeat, lastList;

    private static final Map<String, CopyOnWriteArrayList<Message>> CHATS = new ConcurrentHashMap<>();
    private static final Map<String, Integer> UNREAD = new ConcurrentHashMap<>();
    private static final java.util.Set<Long> SEEN = ConcurrentHashMap.newKeySet();
    /** Message requests read with the friend requests: when the server sends them again after you accepted, they are no news. */
    private static final java.util.Set<Long> ASKED = ConcurrentHashMap.newKeySet();
    private static final List<Listener> LISTENERS = new CopyOnWriteArrayList<>();
    private static volatile boolean msgBusy, backlogDone;
    private static volatile long cursor, lastPoll, pollWait = POLL_NS, chatOpenUntil, readUpTo = -1;
    private static volatile String openFriend;

    public static boolean on() { return Features.flag("capes", "friends", false); }
    public static boolean shareServer() { return Features.flag("capes", "friendsServer", true); }
    /** Toast when a mutual friend comes online (flag "friendsNotify", default on). */
    public static boolean notifyOnline() { return Features.flag("capes", "friendsNotify", true); }

    private static volatile java.util.Set<String> onlineBefore;     // null = not known yet (first list only sets the baseline)
    /** Lists are compared with the one before: {@code era} goes up when that one no longer counts, {@code asks / shown} keep them in order. */
    private static int era;
    private static long asks, shown;
    private static final Object LISTS = new Object();
    public static List<Friend> friends() { return friends; }
    public static List<Request> requests() { return requests; }
    public static boolean loaded() { return loaded; }
    /** Last error / info line for the page ("" = none). */
    public static String status() { return status; }

    /** The friend with this uuid (dashes or not), or null. */
    public static Friend friend(String uuid) {
        String id = norm(uuid);
        for (Friend f : friends) if (f.uuid().equals(id)) return f;
        return null;
    }

    /** The friend with this name (case ignored; a mutual friend wins when two share a name), or null. For /kmsg. */
    public static Friend friendByName(String name) {
        Friend hit = null;
        for (Friend f : friends)
            if (f.name().equalsIgnoreCase(name) && (hit == null || (f.mutual() && !hit.mutual()))) hit = f;
        return hit;
    }

    private static String where(MinecraftClient mc) {
        if (mc.world == null) return FriendLobby.presence();
        if (mc.isInSingleplayer()) return HostWorld.presence().isEmpty() ? "Singleplayer" : HostWorld.presence();
        var e = mc.getCurrentServerEntry();
        if (e == null) return "";
        return e.isRealm() ? "Realms" : FriendWorld.is(e.address) ? FriendWorld.VISITING : e.address;
    }

    /**
     * The address a party invite would carry right now: the multiplayer server you are on, or "" when there is none to
     * share (singleplayer, Realms, title screen, or an address the server would refuse). Game thread.
     */
    public static String inviteAddress() {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.world == null || mc.isInSingleplayer()) return "";
        var e = mc.getCurrentServerEntry();
        if (e == null || e.isRealm() || e.address == null) return "";
        String a = e.address.trim();
        return validAddress(a) ? a : "";
    }

    /** True for what the server takes as an invite: 1-100 of A-Z a-z 0-9 . _ : - (a friend's world is no server). */
    public static boolean validAddress(String a) {
        return a != null && a.length() <= 100 && a.matches("[A-Za-z0-9._:-]+") && !FriendWorld.is(a);
    }

    /** Friends are told where you are now, not in half a minute. */
    static void presenceChanged() { lastBeat = 0; }

    public static void tick(MinecraftClient mc) {
        boolean on = on();
        long now = System.nanoTime();
        if (!on) {
            if (wasOn) { wasOn = false; forgetList(); Party.quit(); run(() -> CapeSync.call("DELETE", "/presence", null)); }
            return;
        }
        if (Privacy.deleting()) return;
        wasOn = true;
        Party.tick();
        PartySky.tick();
        FriendNews.tick(mc);
        if (CapeSync.localOnly()) { status = CapeSync.accountNote(); return; }
        if (now - lastBeat > 30_000_000_000L || lastBeat == 0) {
            lastBeat = now;
            String server = shareServer() ? where(mc) : "";
            boolean share = shareServer();
            run(() -> CapeSync.call("POST", "/presence", "{\"server\":" + Json.write(server, false) + ",\"share\":" + share + "}"));
        }
        // the list is also read about once a minute in the background, so "came online" toasts work anywhere
        if (lastList == 0 || now - lastList > 60_000_000_000L) {
            lastList = now;
            refresh();
        }
        long wait = chatOpen() ? Math.min(pollWait, POLL_OPEN_NS) : pollWait;
        if (!msgBusy && (lastPoll == 0 || now - lastPoll > wait)) {
            lastPoll = now;
            pollMessages();
        }
    }

    /** Another account is in use now: its own friends and messages are read from the start. */
    static void accountChanged() {
        Party.reset();
        Privacy.reset();
        FriendRequests.reset();
        FriendWorld.forget();
        FriendLobby.forget();
        com.krovex.client.lobby.live.LobbyLive.accountChanged();
        friends = List.of();
        requests = List.of();
        status = "";
        loaded = false;
        forgetList();
        lastBeat = lastList = lastPoll = 0;
        pollWait = POLL_NS;
        CHATS.clear();
        UNREAD.clear();
        SEEN.clear();
        ASKED.clear();
        cursor = 0;
        readUpTo = -1;                           // the new account's own marker is read from the file
        openFriend = null;
    }

    /** The server deleted everything about you, and Friends is off now: nothing of it stays here either, and nobody is told anything more. */
    static void deleted() {
        String me = me();
        wasOn = false;
        accountChanged();
        FriendNews.forget(me);
        Thread.ofVirtual().start(() -> forgetRead(me));
    }

    /** You blocked them: gone from every list here before the server answers. */
    static void drop(String uuid) {
        synchronized (LISTS) {
            shown = asks;                        // a list that is on its way still has them
            friends = friends.stream().filter(f -> !f.uuid().equals(uuid)).toList();
            requests = requests.stream().filter(r -> !r.uuid().equals(uuid)).toList();
        }
        CHATS.remove(uuid);
        UNREAD.remove(uuid);
    }

    /** The list is read again at the next tick / the messages (and your party) are. */
    static void listSoon() { lastList = 0; }
    static void pollSoon() { lastPoll = 0; }

    /** The next list only sets the baseline, and one that is still on its way does not count. The next messages are history too: no cards for them. */
    private static void forgetList() {
        synchronized (LISTS) { era++; onlineBefore = null; backlogDone = false; FriendNews.reset(); }
    }

    /** Called by the Friends page every frame: refreshes the list every 10 s while it is open. */
    public static void pageOpen() {
        if (!on()) return;
        long now = System.nanoTime();
        if (lastList != 0 && now - lastList < 10_000_000_000L) return;
        lastList = now;
        refresh();
    }

    public static void refresh() {
        int then;
        long no;
        synchronized (LISTS) { then = era; no = ++asks; }
        String me = me();
        long choices = Privacy.mark();
        run(() -> {
            HttpResponse<String> r = CapeSync.call("GET", "/friends", null);
            if (r == null) { status = noAccount(); return; }
            if (r.statusCode() != 200) { status = "The Krovex server did not answer. Trying again soon."; return; }
            Map<String, Object> o = Json.parseObject(r.body());
            List<Friend> f = new ArrayList<>();
            if (o.get("friends") instanceof List<?> l)
                for (Object x : l) if (x instanceof Map<?, ?> m)
                    f.add(new Friend(str(m.get("uuid")), str(m.get("name")), Boolean.TRUE.equals(m.get("mutual")),
                            Boolean.TRUE.equals(m.get("online")), str(m.get("server")), Boolean.TRUE.equals(m.get("offline")),
                            m.get("ago") instanceof Number n ? n.longValue() : -1,
                            m.get("left") instanceof Number n ? Math.clamp(n.longValue(), 0, MESSAGE_REQUESTS) : 0, Boolean.TRUE.equals(m.get("closed"))));
            List<Request> q = new ArrayList<>();
            if (o.get("requests") instanceof List<?> l)
                for (Object x : l) if (x instanceof Map<?, ?> m)
                    q.add(new Request(str(m.get("uuid")), str(m.get("name")), Boolean.TRUE.equals(m.get("offline")), asked(m)));
            f.removeIf(x -> Privacy.isBlocked(x.uuid()));                  // blocked a moment ago: the server may not know yet
            q.removeIf(x -> Privacy.isBlocked(x.uuid()));
            java.util.Set<String> online = new java.util.HashSet<>();
            for (Friend x : f) if (x.mutual() && x.online()) online.add(x.uuid());
            synchronized (LISTS) {
                if (then != era || no < shown || !on()) return;            // of the account before, or older than what is shown
                shown = no;
                Privacy.server(choices, o.get("privacy"));
                for (Request x : q) for (Message m : x.messages()) ASKED.add(m.id());
                for (Request x : requests) if (!x.messages().isEmpty() && f.stream().anyMatch(y -> y.mutual() && y.uuid().equals(x.uuid()))) keep(x);
                List<Friend> accepted = FriendNews.list(me, f, q).accepted();
                java.util.Set<String> before = onlineBefore;
                if (before != null && notifyOnline()) {
                    List<Friend> came = new ArrayList<>();
                    for (Friend x : f) if (online.contains(x.uuid()) && !before.contains(x.uuid()) && !accepted.contains(x)) came.add(x);
                    if (!came.isEmpty()) toast(came);
                }
                onlineBefore = online;
                friends = f;
                requests = q;
                loaded = true;
                status = "";
            }
        });
    }

    /** The message requests that came with a friend request, oldest first. */
    private static List<Message> asked(Map<?, ?> request) {
        if (!(request.get("messages") instanceof List<?> l)) return List.of();
        List<Message> out = new ArrayList<>();
        for (Object x : l) if (x instanceof Map<?, ?> m && m.get("id") instanceof Number id && out.size() < MESSAGE_REQUESTS) {
            String text = clean(str(m.get("text")));
            if (!text.isEmpty()) out.add(new Message(id.longValue(), norm(str(request.get("uuid"))), clean(str(request.get("name"))), false, false, text,
                    m.get("at") instanceof Number n ? n.longValue() : System.currentTimeMillis()));
        }
        out.sort(java.util.Comparator.comparingLong(Message::id));
        return List.copyOf(out);
    }

    /** You accepted them: what they wrote with their request is the start of your conversation. You read it there, so it is not unread. */
    private static void keep(Request r) {
        long top = 0;
        for (Message m : r.messages()) {
            if (SEEN.add(m.id())) store(m);
            top = Math.max(top, m.id());
        }
        if (readUpTo >= 0 && top > readUpTo) { readUpTo = top; saveRead(); }
    }

    /** What the server just said about writing to somebody who has not added you back, until the next list. */
    private static void writable(String uuid, int left, boolean closed) {
        synchronized (LISTS) {
            shown = asks;                        // a list that is on its way was asked before
            friends = friends.stream().map(f -> !f.uuid().equals(uuid) || f.mutual() ? f : new Friend(f.uuid(), f.name(), false, f.online(), f.server(), f.offline(), f.agoMs(),
                    left < 0 ? f.left() : Math.min(left, MESSAGE_REQUESTS), closed)).toList();
            lastList = 0;
        }
    }

    /** The line shown when the server can't be used with this account. */
    private static String noAccount() {
        String note = CapeSync.accountNote();
        return note.isEmpty() ? "Could not sign in to the Krovex server. Trying again soon." : note;
    }

    public static void add(String nameOrUuid) { add(nameOrUuid, null); }

    /** {@code done} gets "" when the server took it, else a plain sentence why not. Game thread. */
    public static void add(String nameOrUuid, java.util.function.Consumer<String> done) {
        String v = nameOrUuid.trim();
        if (v.isEmpty()) return;
        run(() -> {
            boolean[] ok = {false};
            try { addNow(v, ok); }
            catch (Exception e) { status = "The Krovex server could not be reached."; }
            String said = ok[0] ? "" : status;
            if (done != null) onGame(() -> done.accept(said));
        });
    }

    private static void addNow(String v, boolean[] ok) throws Exception {
            String key = v.replace("-", "").matches("[0-9a-fA-F]{32}") ? "uuid" : "name";
            HttpResponse<String> r = CapeSync.call("POST", "/friends", "{\"" + key + "\":" + Json.write(v, false) + "}");
            if (r == null) status = noAccount();
            else if (r.statusCode() == 404) status = v + " has not used Krovex yet. They need to play once with Krovex and cosmetics sharing on.";
            else if (r.statusCode() == 400) {
                Object e = Json.parseObject(r.body()).get("error");
                status = "that is you".equals(e) ? "That's you." : "too many friends".equals(e) ? "Your friends list is full (200)." : "Could not add " + v + ".";
            } else if (r.statusCode() == 403 && "no requests".equals(error(r))) {
                status = (key.equals("name") ? v : nameOf(v)) + " doesn't take friend requests right now.";
            } else if (r.statusCode() == 200) {
                Map<String, Object> o = Json.parseObject(r.body());
                Privacy.added(str(o.get("uuid")));
                status = "Added " + (o.get("name") instanceof String n ? shown(n) : v) + ".";
                List<Message> said = asked(o);
                if (!said.isEmpty()) synchronized (LISTS) {
                    for (Message m : said) ASKED.add(m.id());
                    keep(new Request(norm(str(o.get("uuid"))), shown(o.get("name")), false, said));
                }
                ok[0] = true;
                lastList = 0;
            }
            else status = "Could not add " + v + ".";
    }

    private static String nameOf(String uuid) {
        String id = norm(uuid);
        for (Friend f : friends) if (f.uuid().equals(id)) return f.name();
        for (Request r : requests) if (r.uuid().equals(id)) return r.name();
        for (Party.Member m : Party.everyone()) if (m.uuid().equals(id)) return m.name();
        return "This player";
    }

    /** The plain word an answer that says no carries ("filtered", "requests used", ...), "" = none. */
    private static String error(HttpResponse<String> r) {
        try { return str(Json.parseObject(r.body()).get("error")); } catch (RuntimeException e) { return ""; }
    }

    public static void remove(String uuid) {
        HostWorld.unfriended(uuid);
        com.krovex.client.lobby.live.LobbyLive.unfriended(uuid);
        int party = Party.blocked(uuid);                 // you two are no longer in one party either
        run(() -> {
            try { CapeSync.call("DELETE", "/friends/" + uuid, null); }
            finally { onGame(() -> Party.answered(party)); }
            lastList = 0;
        });
    }

    // ------------------------------------------------------------------------------------------------ messages

    public static void addListener(Listener l) { if (l != null && !LISTENERS.contains(l)) LISTENERS.add(l); }
    public static void removeListener(Listener l) { LISTENERS.remove(l); }

    /**
     * Tell the net layer a chat is on screen: messages are then read every 4 s instead of every 15 s. Call it with
     * true EVERY FRAME while the chat is shown (it runs out by itself 3 s after the last call, so a closed screen can
     * never leave fast polling on); false ends it at once.
     */
    public static void setChatOpen(boolean open) {
        chatOpenUntil = open ? System.nanoTime() + 3_000_000_000L : 0;
        if (!open) openFriend = null;
    }

    /**
     * Same as setChatOpen(true), and names the friend whose conversation is on screen: their new messages count as
     * read at once. Call every frame while that conversation is shown; null = no conversation shown.
     */
    public static void setChatOpen(String friendUuid) {
        if (friendUuid == null) { setChatOpen(false); return; }
        String id = norm(friendUuid);
        openFriend = id;
        chatOpenUntil = System.nanoTime() + 3_000_000_000L;
        if (UNREAD.containsKey(id)) markRead(id);
    }

    private static boolean chatOpen() { return chatOpenUntil != 0 && System.nanoTime() < chatOpenUntil; }

    /** The conversation with this friend, oldest first (a live read-only view: safe to iterate on any thread). */
    public static List<Message> conversation(String friendUuid) {
        List<Message> l = CHATS.get(norm(friendUuid));
        return l == null ? List.of() : java.util.Collections.unmodifiableList(l);
    }

    public static int unread(String friendUuid) { return UNREAD.getOrDefault(norm(friendUuid), 0); }

    /** Unread messages and invites of all friends together (badge on the sidebar). */
    public static int unreadTotal() {
        if (UNREAD.isEmpty()) return 0;
        int n = 0;
        for (int v : UNREAD.values()) n += v;
        return n;
    }

    public static void markRead(String friendUuid) {
        String id = norm(friendUuid);
        UNREAD.remove(id);
        List<Message> l = CHATS.get(id);
        if (l == null || l.isEmpty()) return;
        long top = 0;
        for (Message m : l) if (!m.mine()) top = Math.max(top, m.id());
        if (top > readUpTo) { readUpTo = top; saveRead(); }
    }

    /**
     * The newest party invite FROM this friend if it is younger than 5 minutes (the "Join [address]" button), else
     * null. Uses this PC's clock against the server's time stamp.
     */
    public static Message activeInvite(String friendUuid) {
        List<Message> l = CHATS.get(norm(friendUuid));
        if (l == null) return null;
        long now = System.currentTimeMillis();
        for (int i = l.size() - 1; i >= 0; i--) {
            Message m;
            try { m = l.get(i); } catch (IndexOutOfBoundsException e) { continue; }
            if (m.at() < now - INVITE_MS) return null;
            if (m.invite() && !m.mine()) return validAddress(m.text()) ? m : null;
        }
        return null;
    }

    /**
     * Sends a chat message (1-300 characters after trimming) to a mutual friend, or as a message request to somebody who has not added
     * you back ({@link Friend#writable}). Result comes through the listeners.
     */
    public static void sendText(String friendUuid, String text) {
        String t = text == null ? "" : text.strip();
        if (t.isEmpty()) return;
        if (t.codePointCount(0, t.length()) > 300) t = t.substring(0, t.offsetByCodePoints(0, 300));
        send(norm(friendUuid), "text", t);
    }

    /** Sends a party invite carrying this server address (see inviteAddress()). Result comes through the listeners. */
    public static void sendInvite(String friendUuid, String address) {
        if (!validAddress(address)) { failed(norm(friendUuid), "This server address can't be sent as an invite."); return; }
        send(norm(friendUuid), "invite", address);
    }

    /** Invites every mutual friend who is online right now. Returns how many invites were started. Game thread. */
    public static int inviteAllOnline(String address) {
        if (!validAddress(address)) return 0;
        int n = 0;
        for (Friend f : friends) if (f.mutual() && f.online()) { send(f.uuid(), "invite", address); n++; }
        return n;
    }

    /** Sends a play-together party message ("invite", "accept", "leave" or "go:<address>"); {@link Party#answered} gets the answer (0 = none). */
    static void sendParty(String to, String what, int party) {
        String t = norm(to);
        if (!t.matches("[0-9a-f]{32}")) { onGame(() -> Party.answered(party, t, what, 400)); return; }
        Thread.ofVirtual().start(() -> {
            try {
                HttpResponse<String> r = CapeSync.call("POST", "/messages", "{\"to\":\"" + t + "\",\"party\":" + Json.write(what, false) + "}");
                int code = r == null ? 0 : r.statusCode();
                onGame(() -> Party.answered(party, t, what, code));
            } catch (Exception e) {
                onGame(() -> Party.answered(party, t, what, 0));
            }
        });
    }

    private static void send(String to, String field, String value) {
        if (!to.matches("[0-9a-f]{32}")) return;
        Thread.ofVirtual().start(() -> {
            try {
                HttpResponse<String> r = CapeSync.call("POST", "/messages", "{\"to\":\"" + to + "\",\"" + field + "\":" + Json.write(value, false) + "}");
                if (r == null) { failed(to, noAccount()); return; }
                int code = r.statusCode();
                if (code == 200) {
                    Map<String, Object> o = Json.parseObject(r.body());
                    long id = o.get("id") instanceof Number n ? n.longValue() : 0;
                    long at = o.get("at") instanceof Number n ? n.longValue() : System.currentTimeMillis();
                    String text = o.get("text") instanceof String s ? s : value;
                    Message m = new Message(id, to, "", true, "invite".equals(field), text, at);
                    if (id > 0 && !SEEN.add(id)) return;
                    store(m);
                    if ("request".equals(o.get("kind"))) writable(to, o.get("left") instanceof Number n ? n.intValue() : 0, false);
                    onGame(() -> { for (Listener l : LISTENERS) l.sent(m); });
                } else if (code == 403) {
                    String no = error(r);
                    if (no.equals("requests used")) writable(to, 0, false);
                    if (no.equals("requests off")) writable(to, -1, true);
                    failed(to, switch (no) {
                        case "requests used" -> "You can send " + MESSAGE_REQUESTS + " messages until they accept.";
                        case "requests off" -> "They don't take message requests.";
                        case "offline account" -> "Offline accounts can only message friends who added them back.";
                        default -> "You can only message friends who added you back.";
                    });
                }
                else if (code == 429) failed(to, "too many requests today".equals(error(r)) ? "You wrote to many new players today. Try again tomorrow."
                        : "You are sending messages too fast. Wait a moment.");
                else if (code == 400) failed(to, "filtered".equals(error(r)) ? "That message has words that are not allowed here." : "That message can't be sent.");
                else failed(to, "The Krovex server did not answer. Try again.");
            } catch (Exception e) {
                failed(to, "The Krovex server could not be reached.");
            }
        });
    }

    private static void failed(String to, String reason) {
        onGame(() -> { for (Listener l : LISTENERS) l.sendFailed(to, reason); });
    }

    /** Reads new messages (off-thread). The first read of a game run pages through the kept history (7 days). */
    private static void pollMessages() {
        msgBusy = true;
        int then;
        synchronized (LISTS) { then = era; }
        int party = Party.mark();
        Thread.ofVirtual().start(() -> {
            try {
                if (readUpTo < 0) loadRead();
                boolean live = backlogDone;
                for (int page = 0; page < 20; page++) {
                    HttpResponse<String> r = CapeSync.call("GET", "/messages?after=" + cursor + "&sent=1&party=1", null);
                    if (sinceChanged(then)) return;               // asked for the account before, or before Friends was off
                    if (r == null || r.statusCode() != 200) { pollWait = Math.min(POLL_MAX_NS, pollWait * 2); return; }
                    pollWait = POLL_NS;
                    int got = 0;
                    Map<String, Object> o = Json.parseObject(r.body());
                    if (o.get("messages") instanceof List<?> l)
                        for (Object x : l) if (x instanceof Map<?, ?> m) { got++; take(m, live); }
                    if (got < 50) {
                        // after the messages of the same answer; an old server says nothing about parties
                        if (o.containsKey("party")) onGame(() -> { if (!sinceChanged(then)) Party.server(party, o.get("party")); });
                        break;
                    }
                }
                synchronized (LISTS) { if (then == era) backlogDone = true; }
            } catch (Exception e) {
                pollWait = Math.min(POLL_MAX_NS, pollWait * 2);
            } finally { msgBusy = false; }
        });
    }

    private static boolean sinceChanged(int then) { synchronized (LISTS) { return then != era; } }

    private static void take(Map<?, ?> m, boolean live) {
        if (!(m.get("id") instanceof Number idn)) return;
        long id = idn.longValue();
        if (id > cursor) cursor = id;
        String kind = str(m.get("kind"));
        if (Privacy.isBlocked(str(m.get("from")))) return;
        if ("party".equals(kind)) {               // play-together parties: handled by Party, never part of a conversation
            if (m.get("to") instanceof String) return;         // our own party messages
            String from = norm(str(m.get("from"))), what = str(m.get("text")), who = clean(str(m.get("name")));
            if (!from.matches("[0-9a-f]{32}") || !SEEN.add(id)) return;
            if (live) onGame(() -> Party.incoming(from, who, what));
            return;
        }
        if ("world".equals(kind)) {               // into the world they host: only good for a few minutes, so not part of a conversation
            if (m.get("to") instanceof String) return;
            String from = norm(str(m.get("from"))), who = clean(str(m.get("name"))), world = clean(str(m.get("text")));
            if (!from.matches("[0-9a-f]{32}") || !SEEN.add(id)) return;
            if (live) onGame(() -> { for (Listener l : LISTENERS) l.world(from, who, world); });
            return;
        }
        if ("lobby".equals(kind)) {               // to their Lobby: the same
            if (m.get("to") instanceof String) return;
            String from = norm(str(m.get("from"))), who = clean(str(m.get("name")));
            if (!from.matches("[0-9a-f]{32}") || !SEEN.add(id)) return;
            if (live) onGame(() -> { for (Listener l : LISTENERS) l.lobby(from, who); });
            return;
        }
        boolean invite = "invite".equals(kind), mine = m.get("to") instanceof String;
        if (!invite && !"text".equals(kind) && !(mine && "request".equals(kind))) return;
        String other = norm(mine ? str(m.get("to")) : str(m.get("from")));
        String text = clean(str(m.get("text")));
        if (!other.matches("[0-9a-f]{32}") || text.isEmpty()) return;
        if (invite && !validAddress(text)) return;
        if (!SEEN.add(id)) return;
        long at = m.get("at") instanceof Number n ? n.longValue() : System.currentTimeMillis();
        Message msg = new Message(id, other, mine ? "" : clean(str(m.get("name"))), mine, invite, text, at);
        store(msg);
        if (mine || ASKED.contains(id)) return;                    // yours, or you read it with their request
        boolean showing = other.equals(openFriend) && chatOpen();
        if (showing) { if (id > readUpTo) { readUpTo = id; saveRead(); } }
        else if (id > readUpTo) UNREAD.merge(other, 1, Integer::sum);
        onGame(() -> {
            for (Listener l : LISTENERS) { if (invite) l.invite(msg, live); else l.message(msg, live); }
        });
    }

    /** Keeps what comes from the server printable: no control or formatting characters (the server strips them too). */
    static String clean(String s) {
        StringBuilder sb = null;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            boolean bad = c < 0x20 || (c >= 0x7f && c <= 0x9f) || c == 0xa7 || (c >= 0x200b && c <= 0x200f)
                    || (c >= 0x2028 && c <= 0x202e) || (c >= 0x2066 && c <= 0x2069) || c == 0xfeff;
            if (bad && sb == null) sb = new StringBuilder(s.substring(0, i));
            if (sb != null) sb.append(bad ? ' ' : c);
        }
        String out = sb == null ? s : sb.toString().strip();
        return out.length() > 400 ? out.substring(0, 400) : out;
    }

    /** A player's name from the server, only for showing. */
    static String shown(Object name) {
        String s = name instanceof String n ? clean(n) : "";
        return s.isBlank() ? "A player" : s.length() > 16 ? s.substring(0, 16) : s;
    }

    private static void store(Message m) {
        CopyOnWriteArrayList<Message> l = CHATS.computeIfAbsent(m.friend(), k -> new CopyOnWriteArrayList<>());
        synchronized (l) {
            int at = l.size();
            while (at > 0 && l.get(at - 1).id() > m.id() && m.id() > 0) at--;
            l.add(at, m);
            while (l.size() > KEEP_PER_FRIEND) l.remove(0);
        }
    }

    private static void onGame(Runnable r) { MinecraftClient.getInstance().execute(r); }

    // "read up to" marker, so history read at the next game start is not counted as unread again.
    // One line per account in config/krovex-client/friends-read.txt: "<your uuid> <highest read message id>".
    private static Path readFile() {
        return net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir().resolve("krovex-client").resolve("friends-read.txt");
    }

    private static String me() {
        var id = MinecraftClient.getInstance().getSession().getUuidOrNull();
        return id == null ? "-" : id.toString().replace("-", "");
    }

    private static synchronized void loadRead() {
        long v = 0;
        try {
            Path f = readFile();
            if (Files.isRegularFile(f)) {
                String me = me();
                for (String line : Files.readAllLines(f, StandardCharsets.UTF_8)) {
                    String[] p = line.trim().split(" ");
                    if (p.length == 2 && p[0].equals(me)) v = Long.parseLong(p[1]);
                }
            }
        } catch (Exception ignored) { }
        if (readUpTo < 0) readUpTo = v;
    }

    /** This account's line is gone from the file, the others stay. */
    private static synchronized void forgetRead(String me) {
        try {
            Path f = readFile();
            if (!Files.isRegularFile(f)) return;
            List<String> lines = new ArrayList<>();
            for (String line : Files.readAllLines(f, StandardCharsets.UTF_8)) if (!line.isBlank() && !line.startsWith(me + " ")) lines.add(line.trim());
            Files.write(f, lines, StandardCharsets.UTF_8);
        } catch (Exception ignored) { }
    }

    private static void saveRead() {
        Thread.ofVirtual().start(Friends::writeRead);
    }

    private static synchronized void writeRead() {
        try {
            if (readUpTo < 0) return;            // the account was just switched
            Path f = readFile();
            String me = me();
            List<String> lines = new ArrayList<>();
            if (Files.isRegularFile(f))
                for (String line : Files.readAllLines(f, StandardCharsets.UTF_8))
                    if (!line.isBlank() && !line.startsWith(me + " ") && lines.size() < 20) lines.add(line.trim());
            lines.add(me + " " + readUpTo);
            Files.createDirectories(f.getParent());
            Files.write(f, lines, StandardCharsets.UTF_8);
        } catch (Exception ignored) { }
    }

    // ------------------------------------------------------------------------------------------------ helpers

    private static void toast(List<Friend> came) {
        String title = came.size() == 1 ? came.get(0).name() + " is online"
                : came.size() == 2 ? came.get(0).name() + " and " + came.get(1).name() + " are online"
                : came.get(0).name() + " and " + (came.size() - 1) + " more friends are online";
        String line = came.size() == 1 && !came.get(0).server().isEmpty() ? FriendWorld.line(came.get(0).server()) : "Krovex friends";
        com.krovex.client.gui.deck.KrovexToast.friends(came.stream().map(f -> new com.krovex.client.gui.deck.KrovexToast.Who(f.uuid(), f.name())).toList(),
                com.krovex.client.gui.deck.KrovexToast.Mark.ONLINE, title, line, line);
    }

    private static String str(Object o) { return o == null ? "" : String.valueOf(o); }

    static String norm(String uuid) { return uuid == null ? "" : uuid.replace("-", "").toLowerCase(java.util.Locale.ROOT); }

    private interface Job { void run() throws Exception; }

    private static void run(Job job) {
        if (busy) { Thread.ofVirtual().start(() -> { try { job.run(); } catch (Exception ignored) { } }); return; }
        busy = true;
        Thread.ofVirtual().start(() -> {
            try { job.run(); } catch (Exception e) { status = "The Krovex server could not be reached."; }
            finally { busy = false; }
        });
    }
}
