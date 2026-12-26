package com.krovex.client.gui.kx.menu;

import com.krovex.client.KrovexClientMod;
import com.krovex.client.features.CapeSync;
import com.krovex.client.features.FriendChat;
import com.krovex.client.features.Friends;
import com.krovex.client.features.Party;
import com.krovex.client.features.Capes;
import com.krovex.client.features.Outfits;
import com.krovex.client.features.Pets;
import com.krovex.client.features.Trails;
import com.krovex.client.features.FriendRequests;
import com.krovex.client.features.FriendWorld;
import com.krovex.client.features.PartySky;
import com.krovex.client.features.Privacy;
import com.krovex.client.features.StreamerMode;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.realms.util.RealmsUtil;
import net.minecraft.util.Identifier;
import com.krovex.client.gui.deck.LobbyTogether;
import com.krovex.client.gui.kx.Kx;
import com.krovex.client.gui.kx.Kx.Pill;
import com.krovex.client.lobby.live.LobbyLive;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Friends: Krovex players you added by name. Online status and server show only for MUTUAL friends (both added each
 * other); people who added you appear as requests, with the messages they wrote. Settings sit on the "capes" module state
 * (flags "friends", "friendsServer", "friendsNotify", "friendsChat"), see features/Friends and features/FriendChat; the
 * rest of them is on Settings > Privacy and Notifications.
 * Clicking a mutual friend opens the conversation with them (bubbles, newest at the bottom, Enter sends). Somebody who has
 * not added you back yet can get {@link Friends#MESSAGE_REQUESTS} messages.
 */
final class FriendsPage implements Page {
    private static final String MSG = "fr-msg", SCROLL = "fr-chat";
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT);
    private static final DateTimeFormatter DAY_TIME = DateTimeFormatter.ofPattern("d MMM HH:mm", Locale.ENGLISH);

    private String addName = "";
    /** The friend whose profile card is open (null = none). */
    private String profile;
    /** Height of the list as it was drawn last (requests and the party card differ in size). */
    private float listH = 1;
    /** Requests you just accepted (uuid -> when): they stay in the list until the server sent a new one. */
    private final java.util.Map<String, Long> accepting = new java.util.HashMap<>();
    /** Wrapped request messages, so a long list is not measured anew every frame. */
    private final java.util.Map<String, List<String>> wrapped = new java.util.HashMap<>();

    // the open conversation (null = the list)
    private String chat;
    private String draft = "";
    private boolean follow = true;
    private long followUntil;

    /** One laid-out chat entry (built when the conversation or the width changes, not per frame). */
    private record Row(boolean mine, List<String> lines, float w, float h, String time) {}
    private final List<Row> rows = new ArrayList<>();
    private String rowsFor = "";
    private int rowsSize = -1;
    private long rowsLast = -1;
    private float rowsMaxW, rowsTs, rowsH;

    @Override public void shown() { Friends.refresh(); }

    @Override
    public boolean escape() {
        if (chat == null) return false;
        closeChat();
        return true;
    }

    private void openChat(String uuid) {
        chat = uuid;
        draft = "";
        rowsFor = "";
        follow = true;
        followUntil = System.nanoTime() + 600_000_000L;
        Kx.scrollTo(SCROLL, 1e6f);
        Friends.markRead(uuid);
    }

    private void closeChat() {
        chat = null;
        draft = "";
        Friends.setChatOpen((String) null);
    }

    /** The unread count on the Friends entry of the sidebar (KxMenuScreen.navItem). */
    static void navBadge(float x, float y, float w, float h, boolean compact) {
        int n = FriendChat.unread();
        if (n <= 0) return;
        float bw = badgeW(n);
        badge(n, compact ? x + w - bw - 1 : x + w - 12 - bw, compact ? y + 1 : y + (h - 18) / 2);
    }

    private static float badgeW(int n) { return Math.max(18, Kx.textW(count(n), 11, 800) + 10); }

    private static String count(int n) { return n > 99 ? "99+" : Integer.toString(n); }

    private static void badge(int n, float x, float y) {
        float bw = badgeW(n);
        Kx.rectRaw(x, y, bw, 18, 9, 0xFFEF4444);
        Kx.textBoxC(count(n), x + bw / 2, y + (18 - 11) / 2f, 11, 800, 0xFFFFFFFF);
    }

    /** A glass pill with 13px text that can be greyed out. */
    private static boolean pill(String id, String label, float x, float y, float w, float h, boolean enabled) {
        boolean hit = Kx.pill(id, "", x, y, w, h, Pill.GLASS, h / 2, enabled);
        Kx.textBoxC(label, x + w / 2, y + (h - Kx.sz(13)) / 2, Kx.sz(13), 700, enabled ? 0xFFFFFFFF : 0x73FFFFFF);
        return hit;
    }

    @Override
    public void draw(KxMenuScreen menu, float x, float y, float w, float h, float t) {
        var store = KrovexClientMod.moduleStateStore();
        if (store == null) return;
        var s = store.stateFor("capes");
        String trouble = LobbyTogether.news();
        if (!trouble.isEmpty()) Kx.toastFailed(trouble);

        if (chat != null && Friends.on()) {
            Friends.Friend f = Friends.friend(chat);
            if (f != null) { drawChat(f, x, y, w, h, t); return; }
            closeChat();
        }

        if (profile != null && (!Friends.on() || Friends.friend(profile) == null)) profile = null;
        if (profile != null) Kx.modalComing();
        Kx.enter(t, .5f, 12, .97f, x + w / 2, y + 60);
        float top = Friends.on() ? 316 : 110;
        Kx.glass(x, y, w, top, 22);
        Kx.head("Friends", x + 22, y + 20, 15, 500, 0xFFFFFFFF);
        float hx = x + w - 22;
        if (Friends.on()) { ConnChip.draw("fr-conn", hx, y + 12); hx -= ConnChip.width() + 8; }
        float sw = Ui.pillW("Privacy settings");
        if (Kx.hover("fr-privacy#tip", hx - sw, y + 12, sw, 32)) Kx.tip("Appear offline, requests, blocked players and your data", hx - sw, y + 12, false);
        if (Ui.smallPill("fr-privacy", "Privacy settings", hx - sw, y + 12, sw, 32)) {
            if (menu.deckShell()) menu.go("Settings/" + SettingsPage.PRIVACY);
            else menu.jump("Settings", () -> menu.settingsTab = SettingsPage.PRIVACY);
        }
        if (Friends.on() && Privacy.known() && Privacy.get(Privacy.Choice.APPEAR_OFFLINE)) {
            float cx = x + 22 + Kx.textW("Friends", 15, 500, Kx.Font.HEAD) + 14;
            if (cx + Kx.chipW("YOU APPEAR OFFLINE", 10) < hx - sw - 8) Kx.chip("YOU APPEAR OFFLINE", cx, y + 18, Kx.CHIP, 10);
        }
        Kx.text("Use Krovex friends", x + 22, y + 60, Kx.sz(13), 600, 0xFFFFFFFF);
        boolean on = Kx.toggle("fr-on", x + w - 22 - 56, y + 48, Friends.on());
        if (on != Friends.on()) { s.setFlag("friends", on); store.save(); if (on) Friends.refresh(); }
        if (!on) {
            Kx.endEnter();
            Kx.para("Turn this on to add Krovex players by their Minecraft name, see when they are online and which server "
                    + "they play on, chat with them and invite them to your server. You sign in through Mojang once per game "
                    + "start, like Krovex Capes.",
                    x + 4, y + top + 14, w - 8, Kx.sz(12), 500, Kx.SUB, 1.5f);
            return;
        }
        Kx.text("Show my server to my friends", x + 22, y + 100, Kx.sz(13), 600, 0xFFFFFFFF);
        boolean share = Kx.toggle("fr-share", x + w - 22 - 56, y + 88, Friends.shareServer());
        if (share != Friends.shareServer()) { s.setFlag("friendsServer", share); store.save(); }
        Kx.text("Tell me when a friend comes online or writes to me", x + 22, y + 140, Kx.sz(13), 600, 0xFFFFFFFF);
        boolean ping = Kx.toggle("fr-notify", x + w - 22 - 56, y + 128, Friends.notifyOnline());
        if (ping != Friends.notifyOnline()) { s.setFlag("friendsNotify", ping); store.save(); }
        Kx.text("Show friend messages in chat", x + 22, y + 180, Kx.sz(13), 600, 0xFFFFFFFF);
        boolean lines = Kx.toggle("fr-chatlines", x + w - 22 - 56, y + 168, FriendChat.chatLines());
        if (lines != FriendChat.chatLines()) { s.setFlag("friendsChat", lines); store.save(); }
        Kx.text("Highlight friends in Tab and above their heads", x + 22, y + 220, Kx.sz(13), 600, 0xFFFFFFFF);
        boolean hl = Kx.toggle("fr-highlight", x + w - 22 - 56, y + 208, com.krovex.client.features.FriendHighlight.flag());
        if (hl != com.krovex.client.features.FriendHighlight.flag()) { s.setFlag("friendsHighlight", hl); store.save(); }
        float aw = Ui.pillW("Add friend");
        addName = Kx.field("fr-add", addName, "Minecraft name", x + 22, y + 252, w - 44 - aw - 10, 44, 22, null, 16);
        if (Ui.whitePill("fr-add-btn", "Add friend", x + w - 22 - aw, y + 252, aw, 44) && !addName.isBlank()) {
            Friends.add(addName);
            addName = "";
        }
        Kx.endEnter();
        Friends.pageOpen();
        Friends.setChatOpen(true);

        List<Friends.Request> reqs = Friends.requests().stream().filter(r -> !FriendRequests.ignored(r.uuid()) && !Privacy.isBlocked(r.uuid())).toList();
        List<Friends.Friend> fr = Friends.friends().stream().filter(f -> !Privacy.isBlocked(f.uuid())).toList();
        List<Party.Member> party = Party.inParty() ? Party.everyone() : List.of();
        String address = Friends.inviteAddress();

        float ly = y + top + 12;
        String st = Friends.status();
        String note = CapeSync.accountNote();
        if (!note.isEmpty() && !note.equals(st)) { Kx.text(Kx.fit(note, w - 8, Kx.sz(13), 600), x + 4, ly, Kx.sz(13), 600, Kx.SUB); ly += 24; }
        int onlineNow = 0;
        for (int i = 0; i < fr.size(); i++) if (fr.get(i).mutual() && fr.get(i).online()) onlineNow++;
        if (onlineNow > 0) {
            float iw = Ui.pillW("Invite all online"), ow = LobbyLive.state() == LobbyLive.State.OFF ? Ui.pillW("Open my Lobby") : -8;
            if (!st.isEmpty()) Kx.textBox(Kx.fit(st, w - 28 - iw - ow, Kx.sz(13), 600), x + 4, ly + (40 - Kx.sz(13)) / 2, Kx.sz(13), 600, Kx.SUB);
            if (Kx.hover("fr-inv-all#tip", x + w - iw, ly, iw, 40))
                Kx.tip(address.isEmpty() ? "Join a multiplayer server first, then you can invite friends to it"
                        : "Sends " + StreamerMode.address(address) + " to every friend who is online", x + w - iw, ly, false);
            if (pill("fr-inv-all", "Invite all online", x + w - iw, ly, iw, 40, !address.isEmpty())) {
                int n = Friends.inviteAllOnline(address);
                Kx.toast(n == 0 ? "No friends are online" : "Invited " + n + (n == 1 ? " friend to " : " friends to ") + StreamerMode.address(address));
            }
            if (ow > 0) {
                float ox = x + w - iw - 8 - ow;
                if (Kx.hover("fr-lobby-open#tip", ox, ly, ow, 40)) Kx.tip(LobbyLive.walkIn() ? "Your friends can walk in and walk around in it with you" : "Friends you invite can walk around in it with you", ox, ly, false);
                if (Ui.smallPill("fr-lobby-open", "Open my Lobby", ox, ly, ow, 40)) LobbyTogether.menu(LobbyTogether::open);
            }
            ly += 50;
        } else if (!st.isEmpty()) { Kx.text(Kx.fit(st, w - 8, Kx.sz(13), 600), x + 4, ly, Kx.sz(13), 600, Kx.SUB); ly += 26; }

        float rh = 64, gap = 10;
        int count = reqs.size() + fr.size();
        float lh = y + h - ly;
        float off = Kx.beginScroll("fr-list", x - 4, ly - 4, w + 8, lh + 8, listH);
        float ry = ly - off;
        if (LobbyLive.state() != LobbyLive.State.OFF) ry = lobbyCard(x, ry, w) + gap;
        if (Party.inParty()) ry = partyCard(party, x, ry, w) + gap;
        if (count == 0) {
            Kx.glass(x, ry, w, rh, 20);
            Kx.text(Friends.loaded() ? "No friends yet" : CapeSync.connection() == CapeSync.Conn.NOT_CONNECTED ? "Can't load your friends right now" : "Loading...", x + 18, ry + 14, 15, 800, 0xFFFFFFFF);
            Kx.text("Add a friend by name. They see you once they add you back.", x + 18, ry + 36, Kx.sz(13), 500, Kx.SUB);
            ry += rh + gap;
        }
        for (int i = 0; i < reqs.size(); i++) {
            var r = reqs.get(i);
            float mw = Math.max(120, Math.min(620, w - 36)), ts = Kx.sz(13), qh = rh;
            for (Friends.Message m : r.messages()) qh += requestLines(m, mw - 24, ts).size() * ts * 1.4f + 16 + 8;
            if (!r.messages().isEmpty()) qh += 6;
            if (ry + qh >= ly - 8 && ry <= y + h + 8) request(r, x, ry, w, rh, qh, mw, ts);
            ry += qh + gap;
        }
        String open = null;
        for (int i = 0; i < fr.size(); i++) {
            var f = fr.get(i);
            if (ry + rh < ly - 8 || ry > y + h + 8) { ry += rh + gap; continue; }
            Kx.glass(x, ry, w, rh, 20);
            float py = ry + (rh - 40) / 2;
            float rx = x + w - 18;
            float dw = Ui.pillW("Remove");
            rx -= dw;
            if (Ui.smallPill("fr-rm-" + i, "Remove", rx, py, dw, 40)) {
                String id = f.uuid(), name = f.name();
                Kx.confirmDanger("Remove " + name + "?", "They can no longer message or invite you, and you stop seeing each other online.",
                        "Yes, remove", () -> Friends.remove(id));
            }
            if (f.mutual()) {
                float cw = Ui.pillW("Chat");
                rx -= 8 + cw;
                if (Ui.smallPill("fr-chat-" + i, "Chat", rx, py, cw, 40)) open = f.uuid();
                if (Party.invitedBy(f.uuid())) {
                    float pw = Ui.pillW("Accept party");
                    rx -= 8 + pw;
                    if (Ui.whitePill("fr-pacc-" + i, "Accept party", rx, py, pw, 40)) Party.accept(f.uuid());
                } else if (Party.leading() && Party.with(f.uuid())) {
                    // not "Remove": that is the pill at the end of the row, which removes the friend
                    float pw = Ui.pillW("Kick");
                    rx -= 8 + pw;
                    if (Kx.hover("fr-kick-" + i + "#tip", rx, py, pw, 40)) Kx.tip("Remove " + f.name() + " from your party", rx, py, false);
                    if (Ui.smallPill("fr-kick-" + i, "Kick", rx, py, pw, 40)) kick(f.uuid(), f.name());
                } else if (f.online() && !Party.with(f.uuid()) && Party.leader().isEmpty()) {
                    boolean waiting = Party.invited(f.uuid());
                    String pl = waiting ? "Invited" : "Party";
                    float pw = Ui.pillW(pl);
                    rx -= 8 + pw;
                    if (Kx.hover("fr-party-" + i + "#tip", rx, py, pw, 40))
                        Kx.tip(waiting ? "Waiting for " + f.name() + " to accept" : "Play together: " + f.name()
                                + " gets a Join link every time you join a server", rx, py, false);
                    if (pill("fr-party-" + i, pl, rx, py, pw, 40, !waiting)) Party.invite(f.uuid(), f.name());
                }
                if (f.online()) {
                    float iw = Ui.pillW("Invite");
                    rx -= 8 + iw;
                    if (address.isEmpty() && Kx.hover("fr-inv-" + i + "#tip", rx, py, iw, 40))
                        Kx.tip("Join a multiplayer server first, then you can invite friends to it", rx, py, false);
                    if (pill("fr-inv-" + i, "Invite", rx, py, iw, 40, !address.isEmpty())) {
                        Friends.sendInvite(f.uuid(), address);
                        Kx.toast("Inviting " + f.name() + " to " + StreamerMode.address(address), f.uuid());
                    }
                }
                Friends.Message inv = Friends.activeInvite(f.uuid());
                String at = FriendChat.joinOf(f);
                LobbyTogether.Ways lobby = LobbyTogether.ways(f.uuid(), true, f.online());
                if (FriendWorld.isKey(at)) {
                    boolean asked = FriendWorld.invited(f.uuid());
                    String jl = asked ? "Join their world" : "Join";
                    float jw = Ui.pillW(jl);
                    rx -= 8 + jw;
                    if (Ui.whitePill("fr-join-" + i, jl, rx, py, jw, 40)) FriendChat.askJoin(at, f.name(), asked);
                } else if (inv != null && FriendChat.joinable(inv.text())) {
                    String jl = Kx.fit("Join " + StreamerMode.address(inv.text()), 230, Kx.sz(13), 700);
                    float jw = Ui.pillW(jl);
                    rx -= 8 + jw;
                    if (Ui.whitePill("fr-join-" + i, jl, rx, py, jw, 40)) FriendChat.askJoin(inv.text(), f.name(), true);
                } else if (!at.isEmpty()) {
                    float jw = Ui.pillW("Join");
                    rx -= 8 + jw;
                    if (Ui.whitePill("fr-join-" + i, "Join", rx, py, jw, 40)) FriendChat.askJoin(at, f.name(), false);
                } else if (lobby.visit()) {
                    float jw = Ui.pillW("Visit");
                    rx -= 8 + jw;
                    if (Kx.hover("fr-visit-" + i + "#tip", rx, py, jw, 40)) Kx.tip(lobby.asks() ? f.name() + " invited you to their Lobby" : "Go to " + f.name() + "'s Lobby", rx, py, false);
                    if (Ui.whitePill("fr-visit-" + i, "Visit", rx, py, jw, 40)) visit(f);
                }
                float ow = Ui.pillW("Lobby");
                if (!lobby.visit() && lobby.mine() != LobbyTogether.Mine.NO && rx - 8 - ow - x > 230) {      // the name comes first; the profile has this button too
                    rx -= 8 + ow;
                    askOver("fr-lobby-" + i, f, lobby, rx, py, ow);
                }
            } else if (talks(f)) {
                String ml = f.writable() ? "Message (" + f.left() + " left)" : "Messages";
                float mw = Ui.pillW(ml);
                rx -= 8 + mw;
                if (Kx.hover("fr-ask-" + i + "#tip", rx, py, mw, 40)) Kx.tip(askLine(f), rx, py, false);
                if (Ui.smallPill("fr-ask-" + i, ml, rx, py, mw, 40)) open = f.uuid();
            }
            // the name opens the profile card, the rest of the row the conversation (after the buttons: they take their own clicks)
            float tw = Math.max(60, rx - 12 - (x + 36));
            float pw0 = Math.min(tw, Kx.textW(Kx.fit(f.name(), tw, 15, 800), 15, 800)) + 36;
            if (Kx.hover("fr-prof-" + i + "#tip", x + 8, ry + 8, pw0, 26)) Kx.tip("See " + f.name() + "'s profile", x + 8, ry + 8, false);
            if (Kx.area("fr-prof-" + i, x + 8, ry + 8, pw0, 26)) profile = f.uuid();
            if (f.mutual() || talks(f)) {
                String id = "fr-open-" + i;
                float hv = Kx.fade(id + "#h", Kx.hover(id, x, ry, rx - 8 - x, rh), .15f);
                if (hv > 0) Kx.rect(x, ry, rx - 8 - x, rh, 20, (Math.round(hv * 0x18) << 24) | 0xFFFFFF);
                if (Kx.area(id, x, ry, rx - 8 - x, rh)) open = f.uuid();
            }
            int dot = !f.mutual() ? 0xFF6B6B80 : f.online() ? 0xFF4ADE80 : 0xFF8A8A99;
            Kx.rectRaw(x + 18, ry + 18, 10, 10, 5, Kx.solid(dot));
            int unread = Friends.unread(f.uuid());
            float extra = (unread > 0 ? badgeW(unread) + 8 : 0) + (f.offline() ? Kx.chipW("OFFLINE ACCOUNT", 10) + 8 : 0);
            String name = Kx.fit(f.name(), Math.max(40, tw - extra), 15, 800);
            Kx.text(name, x + 36, ry + 14, 15, 800, 0xFFFFFFFF);
            float nx = x + 36 + Kx.textW(name, 15, 800) + 8;
            if (unread > 0) { badge(unread, nx, ry + 13); nx += badgeW(unread) + 8; }
            if (f.offline()) Kx.chip("OFFLINE ACCOUNT", nx, ry + 12, Kx.CHIP, 10);
            boolean together = with(f, party);
            String line = !f.mutual() ? (f.closed() ? "Waiting for them to add you back. They don't take message requests" : "Waiting for them to add you back")
                    : unread > 0 ? (unread == 1 ? "1 new message" : unread + " new messages")
                    : together && !f.online() ? "In your party \u00b7 offline"
                    : !f.online() ? (f.agoMs() >= 0 ? "Last online " + ago(f.agoMs()) : "Offline")
                    : together ? "In your party" + (f.server().isEmpty() ? "" : " \u00b7 " + FriendWorld.place(f.server()))
                    : where(f);
            Kx.text(Kx.fit(line, tw, Kx.sz(13), 500), x + 36, ry + 36, Kx.sz(13), 500, Kx.SUB);
            ry += rh + gap;
        }
        String about = "Online status, servers and invites work only with friends who added you back. Until then you can send them "
                + Friends.MESSAGE_REQUESTS + " messages. Krovex keeps your Minecraft ID and name, your friends list and the players you blocked, your party, "
                + "when you were last online, (if you share it) the server you are on, and your messages for 7 days. You can delete all of it in "
                + "Settings, Privacy.";
        Kx.para(about, x + 4, ry + 4, w - 8, Kx.sz(12), 500, Kx.SUB, 1.5f);
        listH = ry + 4 + Kx.wrap(about, w - 8, Kx.sz(12), 500).size() * Kx.sz(12) * 1.5f + 8 - (ly - off);
        Kx.endScroll();
        if (open != null) openChat(open);
        if (profile != null) drawProfile(x, y, w, h);
    }

    // ------------------------------------------------------------------------------------------------ Lobby together

    /** What an online friend does. */
    private static String where(Friends.Friend f) {
        String lobby = LobbyTogether.line(f.uuid(), f.server());
        return !lobby.isEmpty() ? lobby : f.server().isEmpty() ? "Online" : FriendWorld.line(f.server());
    }

    private static void visit(Friends.Friend f) { LobbyTogether.menu(() -> LobbyTogether.visit(f.uuid(), f.name())); }

    /** The pill that asks a friend into your Lobby. */
    private static void askOver(String id, Friends.Friend f, LobbyTogether.Ways w, float x, float y, float pw) {
        boolean asked = w.mine() == LobbyTogether.Mine.INVITED;
        if (Kx.hover(id + "#tip", x, y, pw, 40)) Kx.tip(asked ? f.name() + " has your invite" : "Invite " + f.name() + " to your Lobby", x, y, false);
        if (pill(id, "Lobby", x, y, pw, 40, !asked)) LobbyTogether.menu(() -> LobbyTogether.invite(f.uuid()));
    }

    /** The Lobby you share right now: whose it is, who is there, and for the host the switch and the way to send somebody out. Returns its bottom. */
    private static float lobbyCard(float x, float y, float w) {
        boolean on = LobbyLive.on(), host = LobbyLive.hosting();
        List<LobbyLive.Guest> all = on ? LobbyLive.people() : List.of();
        float ts = Kx.sz(13), inner = w - 36, cx = x + 18, h = 64;
        int lines = all.isEmpty() ? 0 : 1;
        for (LobbyLive.Guest g : all) {
            float cw = guestW(g, host, inner);
            if (cx > x + 18 && cx + cw > x + 18 + inner) { lines++; cx = x + 18; }
            cx += cw + CHIP_GAP;
        }
        float roster = lines == 0 ? 0 : lines * (CHIP_H + CHIP_GAP) + 4, full = h + roster + (on && host ? SWITCH_ROW + 8 : 0);
        Kx.glass(x, y, w, full, 20);
        Kx.rectRaw(x + 18, y + 18, 10, 10, 5, Kx.solid(on ? 0xFF4ADE80 : 0xFFFFC83D));
        String out = !on ? "Cancel" : host ? "Close Lobby" : "Leave";
        float ow = Ui.pillW(out), rx = x + w - 18 - ow, tw = rx - 12 - (x + 36);
        if (Ui.smallPill("fr-lobby-out", out, rx, y + 12, ow, 40)) {
            if (host && LobbyTogether.others() > 0) Kx.confirm("Close your Lobby?", "Everybody who is here goes back to their own.", "Close", LobbyTogether::leave);
            else LobbyTogether.leave();
        }
        Kx.text(Kx.fit(LobbyTogether.title(), tw, 15, 800), x + 36, y + 14, 15, 800, 0xFFFFFFFF);
        Kx.text(Kx.fit(LobbyTogether.detail(), tw, ts, 500), x + 36, y + 36, ts, 500, Kx.SUB);
        cx = x + 18;
        float cy = y + h;
        for (LobbyLive.Guest g : all) {
            float cw = guestW(g, host, inner);
            if (cx > x + 18 && cx + cw > x + 18 + inner) { cx = x + 18; cy += CHIP_H + CHIP_GAP; }
            Kx.box(cx, cy, cw, CHIP_H, CHIP_H / 2, Kx.solid(0x1FFFFFFF), 1, 0x33FFFFFF);
            com.krovex.client.gui.kx.KxAccount.head(g.uuid(), cx + 8, cy + (CHIP_H - 22) / 2, 22);
            Kx.textBox(guestName(g, inner), cx + 38, cy + (CHIP_H - ts) / 2, ts, 700, 0xFFFFFFFF);
            if (host && !g.you() && chipIcon("fr-lkick-" + g.uuid(), CROSS, "Remove " + g.name() + " from your Lobby", cx + cw - 30, cy + (CHIP_H - 22) / 2))
                Kx.confirm("Remove " + g.name() + "?", "They can only come back to your Lobby when you invite them again.", "Remove", () -> LobbyTogether.remove(g.uuid()));
            cx += cw + CHIP_GAP;
        }
        if (on && host) {
            cy = y + h + roster;
            switchLine(LobbyTogether.WALK_IN, LobbyTogether.WALK_IN_TIP, x, cy, w - 36 - 70);
            boolean walk = LobbyLive.walkIn(), now = Kx.toggle("fr-lwalk", x + w - 18 - 56, cy + (SWITCH_ROW - 44) / 2, walk);
            if (now != walk) LobbyTogether.walkIn(now);
        }
        return y + full;
    }

    private static String guestName(LobbyLive.Guest g, float max) { return Kx.fit(g.name(), max - 110, Kx.sz(13), 700) + (g.you() ? " (you)" : g.host() ? " (host)" : ""); }
    private static float guestW(LobbyLive.Guest g, boolean host, float max) { return 38 + Kx.textW(guestName(g, max), Kx.sz(13), 700) + (host && !g.you() ? 30 : 0) + 12; }

    // ------------------------------------------------------------------------------------------------ party

    private static final float CHIP_H = 32, CHIP_GAP = 8, SWITCH_ROW = 46;
    private static final int GOLD = 0xFFFFC83D;
    private static final String CROWN = "M3.500 18.500h17l1.500-11.500-5.500 4L12 4.500 7.500 11 2 7z", CROSS = "M7 7l10 10M17 7L7 17", PLUS = "M12 5v14M5 12h14",
            BAN = "M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18ZM5.700 5.700l12.600 12.600";

    private static boolean with(Friends.Friend f, List<Party.Member> party) {
        if (Party.with(f.uuid())) return true;
        for (Party.Member m : party) if (m.uuid().equals(f.uuid())) return true;
        return false;
    }

    private static void kick(String uuid, String name) {
        Party.kick(uuid);
        Kx.toast(name + " is no longer in your party", uuid);
    }

    /** Somebody in the party who is not on your friends list: they can be added or blocked right there. */
    private static boolean stranger(Party.Member m) {
        if (m.you()) return false;
        for (Friends.Friend f : Friends.friends()) if (f.uuid().equals(m.uuid())) return false;
        return true;
    }

    private static float memberW(Party.Member m, String name) {
        return 8 + 22 + 8 + (m.leader() ? 20 : 0) + Kx.textW(name, Kx.sz(13), 700) + (Party.leading() && !m.you() ? 8 + 22 : 0) + (stranger(m) ? 8 + 22 + 26 : 0) + 12;
    }

    private static String memberName(Party.Member m, float max) { return Kx.fit(m.name(), max - 110, Kx.sz(13), 700) + (m.you() ? " (you)" : ""); }

    /** "Your party" / "In X's party" card on top of the list: everybody in it, the leader with a crown, and the party switches. Returns its bottom. */
    private float partyCard(List<Party.Member> all, float x, float y, float w) {
        float cx = x + 18, inner = w - 36;
        int lines = all.isEmpty() ? 0 : 1;
        for (Party.Member m : all) {
            float cw = memberW(m, memberName(m, inner));
            if (cx > x + 18 && cx + cw > x + 18 + inner) { lines++; cx = x + 18; }
            cx += cw + CHIP_GAP;
        }
        float roster = lines == 0 ? 0 : lines * (CHIP_H + CHIP_GAP) + 4;
        float h = 64, py = y + (h - 40) / 2, full = h + roster + 2 * SWITCH_ROW + 8;
        Kx.glass(x, y, w, full, 20);
        Kx.rectRaw(x + 18, y + 18, 10, 10, 5, Kx.solid(0xFF4ADE80));
        float rx = x + w - 18;
        String title, line;
        if (Party.leading()) {
            title = "Your party";
            line = (all.isEmpty() ? "With " + String.join(", ", Party.members().values()) + ". " : "") + "They get a Join link when you join a server.";
            float ew = Ui.pillW("End party");
            rx -= ew;
            if (Ui.smallPill("fr-party-end", "End party", rx, py, ew, 40)) Party.leave();
        } else {
            title = "In " + Party.leaderName() + "'s party";
            String addr = Party.leaderAddress();
            line = addr.isEmpty() ? "You get a Join link when they join a server." : "They are on " + StreamerMode.address(addr) + ".";
            float lw = Ui.pillW("Leave");
            rx -= lw;
            if (Ui.smallPill("fr-party-leave", "Leave", rx, py, lw, 40)) Party.leave();
            if (!addr.isEmpty() && FriendChat.joinable(addr)) {
                float jw = Ui.pillW("Join");
                rx -= 8 + jw;
                if (Ui.whitePill("fr-party-join", "Join", rx, py, jw, 40)) FriendChat.askJoin(addr, Party.leaderName(), true);
            }
        }
        float tw = rx - 12 - (x + 36);
        Kx.text(Kx.fit(title, tw, 15, 800), x + 36, y + 14, 15, 800, 0xFFFFFFFF);
        Kx.text(Kx.fit(line, tw, Kx.sz(13), 500), x + 36, y + 36, Kx.sz(13), 500, Kx.SUB);

        // everybody
        cx = x + 18;
        float cy = y + h;
        for (Party.Member m : all) {
            String name = memberName(m, inner);
            float cw = memberW(m, name), ts = Kx.sz(13);
            if (cx > x + 18 && cx + cw > x + 18 + inner) { cx = x + 18; cy += CHIP_H + CHIP_GAP; }
            Kx.box(cx, cy, cw, CHIP_H, CHIP_H / 2, Kx.solid(0x1FFFFFFF), 1, 0x33FFFFFF);
            java.util.UUID id = com.krovex.client.gui.kx.KxAccount.uuid(m.uuid());
            if (id != null) com.krovex.client.gui.kx.KxAccount.head(id, cx + 8, cy + (CHIP_H - 22) / 2, 22);
            float nx = cx + 8 + 22 + 8;
            if (m.leader()) {
                com.krovex.client.gui.kx.KxPaint.iconFilled(Kx.c, CROWN, Kx.px(nx - 1), Kx.px(cy + (CHIP_H - 16) / 2), Kx.px(16), Kx.a(GOLD));
                if (Kx.hover("fr-pm-" + m.uuid() + "#tip", cx, cy, cw, CHIP_H)) Kx.tip("Party leader", cx, cy, false);
                nx += 20;
            }
            Kx.textBox(name, nx, cy + (CHIP_H - ts) / 2, ts, 700, 0xFFFFFFFF);
            if (stranger(m)) {
                float ax = cx + cw - 12 - 18 - (Party.leading() ? 30 : 0) - 26, iy = cy + (CHIP_H - 22) / 2;
                if (chipIcon("fr-padd-" + m.uuid(), PLUS, "Add " + m.name() + " as a friend", ax, iy))
                    Friends.add(m.uuid(), no -> { if (no.isEmpty()) Kx.toast("Friend request sent to " + m.name(), m.uuid()); else Kx.toastFailed(no); });
                if (chipIcon("fr-pblock-" + m.uuid(), BAN, "Block " + m.name(), ax + 26, iy)) askBlock(m.uuid(), m.name(), true);
            }
            if (Party.leading() && !m.you()) {
                String kid = "fr-pkick-" + m.uuid();
                float kx = cx + cw - 12 - 18, ky = cy + (CHIP_H - 22) / 2;
                boolean over = Kx.hover(kid, kx, ky, 22, 22);
                if (over) { Kx.rect(kx, ky, 22, 22, 11, 0x33FFFFFF); Kx.tip("Remove " + m.name() + " from your party", kx, ky, false); }
                Kx.icon(CROSS, kx + 4, ky + 4, 14, 2.4f, over ? 0xFFFFFFFF : Kx.SUB);
                if (Kx.area(kid, kx, ky, 22, 22)) kick(m.uuid(), m.name());
            }
            cx += cw + CHIP_GAP;
        }

        // the switches
        cy = y + h + roster;
        String sky = PartySky.name();
        if (Party.leading()) {
            switchLine("Party sky", "Members who turn on Party sky see the Krovex sky you use.", x, cy, w - 36);
        } else {
            switchLine("Party sky", sky.isEmpty() ? Party.leaderName() + " shares no Krovex sky right now." : "See the same sky as " + Party.leaderName() + ": " + sky + ".", x, cy, w - 36 - 70);
            boolean on = Kx.toggle("fr-psky", x + w - 18 - 56, cy + (SWITCH_ROW - 44) / 2, PartySky.on());
            if (on != PartySky.on()) PartySky.set(on);
        }
        cy += SWITCH_ROW;
        switchLine("Show who leads the party", "A crown and the words Party leader above their head.", x, cy, w - 36 - 70);
        var store = KrovexClientMod.moduleStateStore();
        boolean mark = store.stateFor("capes").flag("partyMark", true), now = Kx.toggle("fr-pmark", x + w - 18 - 56, cy + (SWITCH_ROW - 44) / 2, mark);
        if (now != mark) { store.stateFor("capes").setFlag("partyMark", now); store.save(); }
        return y + full;
    }

    private static boolean chipIcon(String id, String icon, String tip, float x, float y) {
        boolean over = Kx.hover(id, x, y, 22, 22);
        if (over) { Kx.rect(x, y, 22, 22, 11, 0x33FFFFFF); Kx.tip(tip, x, y, false); }
        Kx.icon(icon, x + 4, y + 4, 14, 2.4f, over ? 0xFFFFFFFF : Kx.SUB);
        return Kx.area(id, x, y, 22, 22);
    }

    private static void switchLine(String label, String desc, float x, float y, float max) {
        float a = Kx.sz(13), b = Kx.sz(12), ty = y + (SWITCH_ROW - a - b - 4) / 2;
        Kx.textBox(Kx.fit(label, max, a, 700), x + 18, ty, a, 700, 0xFFFFFFFF);
        Kx.textBox(Kx.fit(desc, max, b, 500), x + 18, ty + a + 4, b, 500, Kx.SUB);
    }

    // ------------------------------------------------------------------------------------------------ requests

    /** Is there a conversation with somebody who has not added you back: one you may start, or one you started? */
    private static boolean talks(Friends.Friend f) { return !f.mutual() && (f.writable() || !Friends.conversation(f.uuid()).isEmpty()); }

    /** How writing to somebody works who has not added you back. */
    private static String askLine(Friends.Friend f) {
        if (f.closed()) return f.name() + " doesn't take message requests. You can write once they add you back.";
        if (!f.writable()) return "You can write to " + f.name() + " again once they accept.";
        return f.left() >= Friends.MESSAGE_REQUESTS ? "You can send " + f.name() + " " + f.left() + " messages until they accept. They see them with your friend request."
                : "You can send " + f.name() + " " + f.left() + (f.left() == 1 ? " more message" : " more messages") + " until they accept.";
    }

    private List<String> requestLines(Friends.Message m, float maxW, float ts) {
        if (wrapped.size() > 400) wrapped.clear();
        return wrapped.computeIfAbsent(m.friend() + m.id() + ":" + maxW + ":" + ts, k -> {
            List<String> l = breakLong(Kx.wrap(m.text(), maxW, ts, 500), maxW, ts);
            return l.isEmpty() ? List.of("") : l;
        });
    }

    /** Somebody who wants to be your friend, with what they wrote. {@code rh} = the row itself, {@code qh} = with the messages. */
    private void request(Friends.Request r, float x, float y, float w, float rh, float qh, float mw, float ts) {
        Kx.glass(x, y, w, qh, 20);
        String id = r.uuid();
        float py = y + (rh - 40) / 2, rx = x + w - 18;
        Long at = accepting.get(id);
        if (at != null && System.nanoTime() - at > 10_000_000_000L) { accepting.remove(id); at = null; }
        float bw = Ui.pillW("Block");
        rx -= bw;
        if (Ui.smallPill("fr-qblock-" + id, "Block", rx, py, bw, 40)) askBlock(id, r.name(), false);
        float iw = Ui.pillW("Ignore");
        rx -= 8 + iw;
        if (Kx.hover("fr-qno-" + id + "#tip", rx, py, iw, 40)) Kx.tip("Hides this request. " + r.name() + " is not told", rx, py, false);
        if (Ui.smallPill("fr-qno-" + id, "Ignore", rx, py, iw, 40)) {
            FriendRequests.ignore(id);
            Kx.toast("Request hidden. " + r.name() + " is not told.", id);
        }
        String al = at == null ? "Accept" : "Accepting...";
        float aw = Ui.pillW(al);
        rx -= 8 + aw;
        if (at != null) pill("fr-qwait-" + id, al, rx, py, aw, 40, false);
        else if (Ui.whitePill("fr-qyes-" + id, al, rx, py, aw, 40)) {
            accepting.put(id, System.nanoTime());
            FriendRequests.forget(id);
            Friends.add(id);
        }
        float tw = Math.max(40, rx - 12 - (x + 18)), chip = r.offline() ? Kx.chipW("OFFLINE ACCOUNT", 10) + 8 : 0;
        String name = Kx.fit(r.name(), Math.max(40, tw - chip), 15, 800);
        Kx.text(name, x + 18, y + 14, 15, 800, 0xFFFFFFFF);
        if (r.offline() && tw - chip >= 40) Kx.chip("OFFLINE ACCOUNT", x + 18 + Kx.textW(name, 15, 800) + 8, y + 12, Kx.CHIP, 10);
        Kx.text(Kx.fit(r.messages().isEmpty() ? "Wants to be your friend" : "Wants to be your friend and wrote to you. Accept to answer", tw, ts, 500), x + 18, y + 36, ts, 500, Kx.SUB);
        float my = y + rh;
        for (Friends.Message m : r.messages()) {
            List<String> lines = requestLines(m, mw - 24, ts);
            float lw = 0, bh = lines.size() * ts * 1.4f + 16;
            for (String l : lines) lw = Math.max(lw, Kx.textW(l, ts, 500));
            Kx.box(x + 18, my, Math.min(mw, lw + 24), bh, 14, Kx.solid(0x24FFFFFF), 1, 0x33FFFFFF);
            for (int l = 0; l < lines.size(); l++) Kx.text(lines.get(l), x + 30, my + 9 + l * ts * 1.4f, ts, 500, 0xFFFFFFFF);
            my += bh + 8;
        }
    }

    private void askBlock(String uuid, String name, boolean friend) {
        String title = "Block " + name + "?";
        Kx.confirmDanger(Kx.textW(title, 19, 500, Kx.Font.HEAD) > 400 ? "Block this player?" : title,
                (friend ? "You and " + name + " stop being friends and are no longer in one party. " : "The request from " + name + " goes away. ")
                + "They can't add you, write to you or invite you any more. They are not told. You can unblock them in Settings, Privacy.",
                "Yes, block", () -> {
                    if (uuid.equals(chat)) closeChat();
                    if (uuid.equals(profile)) profile = null;
                    Privacy.block(uuid, name);
                    Kx.toast(name + " is blocked", uuid);
                });
    }

    // ------------------------------------------------------------------------------------------------ profile card

    private void drawProfile(float x, float y, float w, float h) {
        Friends.Friend f = Friends.friend(profile);
        if (f == null) { profile = null; return; }
        Kx.beginModal();
        try {
            Kx.rect(x - 8, y - 8, w + 16, h + 16, 22, 0x99000000);
            float cw = Math.min(460, w - 40), ch = 360, cx = x + (w - cw) / 2, cy = y + Math.max(20, (h - ch) / 2);
            Kx.glass(cx, cy, cw, ch, 24);
            float face = 72;
            face(f.uuid(), cx + 24, cy + 24, face);
            float tx = cx + 24 + face + 18, blw = Ui.pillW("Block"), tw = cw - (tx - cx) - 24 - blw - 10;
            if (Ui.smallPill("fr-prof-block", "Block", cx + cw - 24 - blw, cy + 24, blw, 36)) {
                profile = null;                                             // the question lies over this card: it must not take its clicks
                askBlock(f.uuid(), f.name(), true);
                return;
            }
            Kx.text(Kx.fit(f.name(), tw, 20, 800), tx, cy + 30, 20, 800, 0xFFFFFFFF);
            int dot = !f.mutual() ? 0xFF6B6B80 : f.online() ? 0xFF4ADE80 : 0xFF8A8A99;
            Kx.rectRaw(tx, cy + 64, 10, 10, 5, Kx.solid(dot));
            String status = !f.mutual() ? "Waiting for them to add you back"
                    : f.online() ? (where(f).equals("Online") ? "Online now" : "Online \u00b7 " + Character.toLowerCase(where(f).charAt(0)) + where(f).substring(1))
                    : f.agoMs() >= 0 ? "Last online " + ago(f.agoMs()) : "Offline";
            Kx.text(Kx.fit(status, tw - 16, Kx.sz(13), 600), tx + 16, cy + 60, Kx.sz(13), 600, Kx.SUB);
            if (with(f, Party.everyone())) Kx.chip("IN YOUR PARTY", tx, cy + 82, Kx.CHIP, 10);
            else if (f.offline()) Kx.chip("OFFLINE ACCOUNT", tx, cy + 82, Kx.CHIP, 10);

            // what they wear (from the cape server)
            float oy = cy + 124;
            Kx.text("KROVEX OUTFIT", cx + 24, oy, Kx.sz(11), 800, Kx.SUB);
            int[] o = CapeSync.profileOutfit(java.util.UUID.fromString(dashed(f.uuid())));
            oy += 22;
            if (o == null) Kx.text("Loading...", cx + 24, oy, Kx.sz(13), 600, 0xFFFFFFFF);
            else {
                int cape = o[0];
                float cap = 0;
                if (cape >= 0) { drawCape(cape, cx + 24, oy, 36, 58); cap = 50; }
                String capeName = cape < 0 ? "None" : Capes.nameOf(cape);
                String[][] rows = {{"Cape", capeName}, {"Wings", o[1] == Outfits.WING_SKY && o.length > 5 ? "Sky: " + com.krovex.client.features.SkyCloth.name(o[5]) : name(Outfits.WING_NAMES, o[1])}, {"Hat", name(Outfits.HAT_NAMES, o[2])},
                        {"Pet", name(Pets.NAMES, o[3])}, {"Trail", name(Trails.NAMES, o[4])}};
                boolean any = cape >= 0 || o[1] > 0 || o[2] > 0 || o[3] > 0 || o[4] > 0;
                float lx = cx + 24 + cap, lw = cw - 48 - cap;
                if (!any) Kx.text("Not wearing any Krovex cosmetics right now.", lx, oy, Kx.sz(13), 500, Kx.SUB);
                else for (int i = 0; i < rows.length; i++) {
                    float ry = oy + i * 22;
                    Kx.text(rows[i][0], lx, ry, Kx.sz(13), 600, Kx.SUB);
                    Kx.text(Kx.fit(rows[i][1], lw - 70, Kx.sz(13), 700), lx + 70, ry, Kx.sz(13), 700, 0xFFFFFFFF);
                }
            }

            // buttons
            float by = cy + ch - 24 - 40, bx = cx + cw - 24;
            float clw = Ui.pillW("Close");
            bx -= clw;
            boolean close = Ui.smallPill("fr-prof-close", "Close", bx, by, clw, 40);
            if (f.mutual()) {
                float mw = Ui.pillW("Chat");
                bx -= 8 + mw;
                if (Ui.smallPill("fr-prof-chat", "Chat", bx, by, mw, 40)) { profile = null; openChat(f.uuid()); return; }
                if (Party.invitedBy(f.uuid())) {
                    float pw = Ui.pillW("Accept party");
                    bx -= 8 + pw;
                    if (Ui.whitePill("fr-prof-pacc", "Accept party", bx, by, pw, 40)) Party.accept(f.uuid());
                } else if (f.online() && !Party.with(f.uuid()) && Party.leader().isEmpty()) {
                    boolean waiting = Party.invited(f.uuid());
                    String pl = waiting ? "Invited" : "Invite to party";
                    float pw = Ui.pillW(pl);
                    bx -= 8 + pw;
                    if (pill("fr-prof-party", pl, bx, by, pw, 40, !waiting)) Party.invite(f.uuid(), f.name());
                }
                String at = FriendChat.joinOf(f);
                if (!at.isEmpty()) {
                    float jw = Ui.pillW("Join");
                    bx -= 8 + jw;
                    if (Ui.whitePill("fr-prof-join", "Join", bx, by, jw, 40)) { profile = null; FriendChat.askJoin(at, f.name(), FriendWorld.invited(f.uuid())); return; }
                } else {
                    LobbyTogether.Ways lobby = LobbyTogether.ways(f.uuid(), true, f.online());
                    float lw = Ui.pillW(lobby.visit() ? "Visit" : "Lobby");
                    if (lobby.visit()) {
                        if (Ui.whitePill("fr-prof-visit", "Visit", bx - 8 - lw, by, lw, 40)) { profile = null; visit(f); return; }
                    } else if (lobby.mine() != LobbyTogether.Mine.NO) askOver("fr-prof-lobby", f, lobby, bx - 8 - lw, by, lw);
                }
            } else if (talks(f)) {
                String ml = f.writable() ? "Message (" + f.left() + " left)" : "Messages";
                float mw = Ui.pillW(ml);
                bx -= 8 + mw;
                if (Ui.smallPill("fr-prof-ask", ml, bx, by, mw, 40)) { profile = null; openChat(f.uuid()); return; }
            }
            Kx.area("fr-prof-card", cx, cy, cw, ch);                       // the card itself swallows clicks
            if (close || Kx.area("fr-prof-bg", x - 8, y - 8, w + 16, h + 16)) profile = null;
        } finally {
            Kx.endModal();
        }
    }

    private static String name(String[] names, int i) { return i > 0 && i < names.length ? names[i] : "None"; }

    private static String dashed(String u) {
        return u.length() != 32 ? u : u.substring(0, 8) + "-" + u.substring(8, 12) + "-" + u.substring(12, 16) + "-" + u.substring(16, 20) + "-" + u.substring(20);
    }

    static String ago(long ms) {
        long m = ms / 60_000;
        if (m < 1) return "just now";
        if (m < 60) return m + (m == 1 ? " minute ago" : " minutes ago");
        long hr = m / 60;
        if (hr < 24) return hr + (hr == 1 ? " hour ago" : " hours ago");
        long d = hr / 24;
        return d + (d == 1 ? " day ago" : " days ago");
    }

    private static void face(String uuid, float x, float y, float size) {
        Kx.rect(x, y, size, size, 16, Kx.grad(145, Kx.L2, Kx.ACC3));
        try {
            var m = Kx.c.getMatrices();
            m.pushMatrix();
            m.translate(Kx.px(x + 8), Kx.px(y + 8));
            RealmsUtil.drawPlayerHead(Kx.c, 0, 0, Math.round(Kx.px(size - 16)), java.util.UUID.fromString(dashed(uuid)));
            m.popMatrix();
        } catch (IllegalArgumentException ignored) {}
        Kx.outline(x, y, size, size, 16, 1, 0x4DFFFFFF);
    }

    private static void drawCape(int style, float x, float y, float w, float h) {
        Identifier id = Capes.texture(style);
        if (id == null) return;
        var m = Kx.c.getMatrices();
        m.pushMatrix();
        m.translate(Kx.px(x), Kx.px(y));
        m.scale(Kx.px(w) / 10f, Kx.px(h) / 16f);
        Kx.c.drawTexture(RenderPipelines.GUI_TEXTURED, id, 0, 0, 1f, 1f, 10, 16, 64, 32, Kx.raw(0xFFFFFFFF));
        m.popMatrix();
    }

    // ------------------------------------------------------------------------------------------------ conversation

    private void drawChat(Friends.Friend f, float x, float y, float w, float h, float t) {
        Friends.pageOpen();
        Friends.setChatOpen(f.uuid());
        FriendChat.viewing(f.uuid());

        // header: Back, name + where they are, Invite / Join
        float hh = 64;
        Kx.glass(x, y, w, hh, 22);
        float bw = Ui.pillW("Back");
        boolean back = Ui.smallPill("fr-chat-back", "Back", x + 12, y + 12, bw, 40);
        float rx = x + w - 12;
        Friends.Message inv = Friends.activeInvite(f.uuid());
        String world = FriendWorld.join(f);
        if (!world.isEmpty()) {
            float jw = Ui.pillW("Join their world");
            rx -= jw;
            if (Ui.whitePill("fr-chat-join", "Join their world", rx, y + 12, jw, 40)) FriendChat.askJoin(world, f.name(), FriendWorld.invited(f.uuid()));
            rx -= 8;
        } else if (inv != null && FriendChat.joinable(inv.text())) {
            String jl = Kx.fit("Join " + StreamerMode.address(inv.text()), 260, Kx.sz(13), 700);
            float jw = Ui.pillW(jl);
            rx -= jw;
            if (Ui.whitePill("fr-chat-join", jl, rx, y + 12, jw, 40)) FriendChat.askJoin(inv.text(), f.name(), true);
            rx -= 8;
        } else if (LobbyTogether.ways(f.uuid(), f.mutual(), f.online()).visit()) {
            float jw = Ui.pillW("Visit their Lobby");
            rx -= jw;
            if (Ui.whitePill("fr-chat-visit", "Visit their Lobby", rx, y + 12, jw, 40)) visit(f);
            rx -= 8;
        }
        if (f.mutual() && f.online()) {
            String address = Friends.inviteAddress();
            float iw = Ui.pillW("Invite");
            rx -= iw;
            if (address.isEmpty() && Kx.hover("fr-chat-inv#tip", rx, y + 12, iw, 40))
                Kx.tip("Join a multiplayer server first, then you can invite friends to it", rx, y + 12, false);
            if (pill("fr-chat-inv", "Invite", rx, y + 12, iw, 40, !address.isEmpty())) {
                Friends.sendInvite(f.uuid(), address);
                Kx.toast("Inviting " + f.name() + " to " + StreamerMode.address(address), f.uuid());
            }
            rx -= 8;
        }
        float tx = x + 12 + bw + 16, tw = Math.max(60, rx - tx - 8);
        int dot = !f.mutual() ? 0xFF6B6B80 : f.online() ? 0xFF4ADE80 : 0xFF8A8A99;
        Kx.rectRaw(tx, y + 18, 10, 10, 5, Kx.solid(dot));
        Kx.text(Kx.fit(f.name(), tw - 18, 15, 800), tx + 18, y + 14, 15, 800, 0xFFFFFFFF);
        String line = (!f.mutual() ? "Has not added you back yet" : !f.online() ? "Offline"
                : where(f)) + (f.offline() ? " (offline account)" : "");
        Kx.text(Kx.fit(line, tw - 18, Kx.sz(13), 500), tx + 18, y + 36, Kx.sz(13), 500, Kx.SUB);

        // input row (bottom)
        float iy = y + h - 44;
        String err = FriendChat.errorFor(f.uuid());
        String how = f.writable() && !f.mutual() ? askLine(f) : "";
        float ah = iy - 10 - (err.isEmpty() ? 0 : 22) - (how.isEmpty() ? 0 : 22) - (y + hh + 10);
        float ay = y + hh + 10;

        // messages
        Kx.glass(x, ay, w, ah, 22);
        List<Friends.Message> msgs = Friends.conversation(f.uuid());
        float ts = Kx.sz(13), lh = ts * 1.4f;
        float maxW = Math.max(120, Math.min(520, (w - 48) * .66f));
        boolean grew = layout(f.uuid(), msgs, maxW, ts, lh);
        float pad = 14, content = rowsH + 2 * pad + 22;
        float max = Math.max(0, content - ah);
        if (grew && (follow || System.nanoTime() < followUntil)) Kx.scrollTo(SCROLL, 1e6f);
        float off = Kx.beginScroll(SCROLL, x, ay, w, ah, content);
        follow = max - off < 40;
        float cy = ay + pad - off + Math.max(0, ah - content);
        Kx.textC(rows.isEmpty() ? "No messages yet. Messages are kept for 7 days."
                : "Messages are kept for 7 days", x + w / 2, cy, Kx.sz(11), 600, Kx.SUB, Kx.Font.BODY);
        cy += 22;
        for (int i = 0; i < rows.size(); i++) {
            Row r = rows.get(i);
            if (cy + r.h() >= ay && cy <= ay + ah) {
                float bx = r.mine() ? x + w - pad - 6 - r.w() : x + pad;
                if (r.mine()) Kx.box(bx, cy, r.w(), r.h(), 14, Kx.on(), 0, 0);
                else Kx.box(bx, cy, r.w(), r.h(), 14, Kx.solid(0x24FFFFFF), 1, 0x33FFFFFF);
                for (int l = 0; l < r.lines().size(); l++) Kx.text(r.lines().get(l), bx + 12, cy + 9 + l * lh, ts, 500, 0xFFFFFFFF);
                if (r.mine()) Kx.textR(r.time(), bx - 8, cy + r.h() - 9 - 10, 10, 600, Kx.SUB);
                else Kx.text(r.time(), bx + r.w() + 8, cy + r.h() - 9 - 10, 10, 600, Kx.SUB);
            }
            cy += r.h() + 8;
        }
        Kx.endScroll();

        if (!err.isEmpty()) Kx.text(Kx.fit(err, w - 8, Kx.sz(12), 600), x + 4, iy - 10 - 18 - (how.isEmpty() ? 0 : 22), Kx.sz(12), 600, 0xFFFCA5A5);
        if (!how.isEmpty()) Kx.text(Kx.fit(how, w - 8, Kx.sz(12), 600), x + 4, iy - 10 - 18, Kx.sz(12), 600, Kx.SUB);
        if (!f.writable()) {
            Kx.text(Kx.fit(askLine(f), w - 8, Kx.sz(13), 600),
                    x + 4, iy + (44 - Kx.sz(13)) / 2, Kx.sz(13), 600, Kx.SUB);
        } else {
            float sw = Ui.pillW("Send");
            // Enter sends and the box keeps the focus (taken before the field would treat Enter as "done")
            boolean send = Kx.focused(MSG) && (Kx.consumeKey(257) | Kx.consumeKey(335));
            draft = Kx.field(MSG, draft, "Message " + f.name() + " (Enter sends)", x, iy, w - sw - 10, 44, 22, null, 300);
            if (Ui.whitePill("fr-send", "Send", x + w - sw, iy, sw, 44)) send = true;
            if (send && !draft.isBlank()) {
                Friends.sendText(f.uuid(), draft);
                draft = "";
                follow = true;
                followUntil = System.nanoTime() + 3_000_000_000L;
                Kx.scrollTo(SCROLL, 1e6f);
            }
        }
        if (back) closeChat();
    }

    /** Rebuilds the bubble layout when the conversation, the width or the text size changed. True = it was rebuilt. */
    private boolean layout(String uuid, List<Friends.Message> msgs, float maxW, float ts, float lh) {
        int size = msgs.size();
        long last = -1;
        if (size > 0) {
            try { last = msgs.get(size - 1).id(); } catch (IndexOutOfBoundsException e) { last = -2; }
        }
        String key = StreamerMode.hidesAddresses() ? uuid + " hidden" : uuid;
        if (key.equals(rowsFor) && size == rowsSize && last == rowsLast && maxW == rowsMaxW && ts == rowsTs) return false;
        rowsFor = key;
        rowsSize = size;
        rowsLast = last;
        rowsMaxW = maxW;
        rowsTs = ts;
        rows.clear();
        rowsH = 0;
        ZoneId zone = ZoneId.systemDefault();
        LocalDate today = LocalDate.now(zone);
        for (Friends.Message m : msgs) {
            String text = !m.invite() ? m.text() : m.mine() ? "You invited them to " + StreamerMode.address(m.text()) : "Party invite: " + StreamerMode.address(m.text());
            List<String> lines = breakLong(Kx.wrap(text, maxW, ts, 500), maxW, ts);
            if (lines.isEmpty()) lines = List.of("");
            float bw = 0;
            for (String l : lines) bw = Math.max(bw, Kx.textW(l, ts, 500));
            ZonedDateTime at = Instant.ofEpochMilli(m.at()).atZone(zone);
            String time = (at.toLocalDate().equals(today) ? TIME : DAY_TIME).format(at);
            Row r = new Row(m.mine(), lines, Math.min(maxW, bw) + 24, lines.size() * lh + 16, time);
            rows.add(r);
            rowsH += r.h() + 8;
        }
        return true;
    }

    /** Kx.wrap only breaks at spaces: cut lines that are still too wide (one very long word) by characters. */
    private static List<String> breakLong(List<String> lines, float maxW, float ts) {
        boolean any = false;
        for (String l : lines) if (Kx.textW(l, ts, 500) > maxW) { any = true; break; }
        if (!any) return lines;
        List<String> out = new ArrayList<>();
        for (String l : lines) {
            while (l.length() > 1 && Kx.textW(l, ts, 500) > maxW) {
                int lo = 1, hi = l.length() - 1;
                while (lo < hi) {
                    int mid = (lo + hi + 1) / 2;
                    if (Kx.textW(l.substring(0, mid), ts, 500) <= maxW) lo = mid; else hi = mid - 1;
                }
                if (Character.isHighSurrogate(l.charAt(lo - 1)) && lo > 1) lo--;
                out.add(l.substring(0, lo));
                l = l.substring(lo);
            }
            out.add(l);
        }
        return out;
    }
}
