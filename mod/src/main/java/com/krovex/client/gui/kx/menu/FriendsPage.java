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
import com.krovex.client.features.StreamerMode;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.realms.util.RealmsUtil;
import net.minecraft.util.Identifier;
import com.krovex.client.gui.kx.Kx;
import com.krovex.client.gui.kx.Kx.Pill;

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
 * other); people who added you appear as requests. Settings sit on the "capes" module state (flags "friends",
 * "friendsServer", "friendsNotify", "friendsChat"), see features/Friends and features/FriendChat.
 * Clicking a mutual friend opens the conversation with them (bubbles, newest at the bottom, Enter sends).
 */
final class FriendsPage implements Page {
    private static final String MSG = "fr-msg", SCROLL = "fr-chat";
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT);
    private static final DateTimeFormatter DAY_TIME = DateTimeFormatter.ofPattern("d MMM HH:mm", Locale.ENGLISH);

    private String addName = "";
    /** The friend whose profile card is open (null = none). */
    private String profile;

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
        if (Friends.on()) ConnChip.draw("fr-conn", x + w - 22, y + 12);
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

        List<Friends.Request> reqs = Friends.requests().stream().filter(r -> !com.krovex.client.features.FriendRequests.ignored(r.uuid())).toList();
        List<Friends.Friend> fr = Friends.friends();
        String address = Friends.inviteAddress();

        float ly = y + top + 12;
        String st = Friends.status();
        String note = CapeSync.accountNote();
        if (!note.isEmpty() && !note.equals(st)) { Kx.text(Kx.fit(note, w - 8, Kx.sz(13), 600), x + 4, ly, Kx.sz(13), 600, Kx.SUB); ly += 24; }
        int onlineNow = 0;
        for (int i = 0; i < fr.size(); i++) if (fr.get(i).mutual() && fr.get(i).online()) onlineNow++;
        if (onlineNow > 0) {
            float iw = Ui.pillW("Invite all online");
            if (!st.isEmpty()) Kx.textBox(Kx.fit(st, w - 20 - iw, Kx.sz(13), 600), x + 4, ly + (40 - Kx.sz(13)) / 2, Kx.sz(13), 600, Kx.SUB);
            if (Kx.hover("fr-inv-all#tip", x + w - iw, ly, iw, 40))
                Kx.tip(address.isEmpty() ? "Join a multiplayer server first, then you can invite friends to it"
                        : "Sends " + address + " to every friend who is online", x + w - iw, ly, false);
            if (pill("fr-inv-all", "Invite all online", x + w - iw, ly, iw, 40, !address.isEmpty())) {
                int n = Friends.inviteAllOnline(address);
                Kx.toast(n == 0 ? "No friends are online" : "Invited " + n + (n == 1 ? " friend to " : " friends to ") + address);
            }
            ly += 50;
        } else if (!st.isEmpty()) { Kx.text(Kx.fit(st, w - 8, Kx.sz(13), 600), x + 4, ly, Kx.sz(13), 600, Kx.SUB); ly += 26; }
        if (Party.inParty()) ly = partyCard(x, ly, w) + 10;

        float rh = 64, gap = 10;
        int count = reqs.size() + fr.size();
        float lh = y + h - ly;
        float off = Kx.beginScroll("fr-list", x - 4, ly - 4, w + 8, lh + 8, Math.max(1, count) * (rh + gap) + 60);
        float ry = ly - off;
        if (count == 0) {
            Kx.glass(x, ry, w, rh, 20);
            Kx.text(Friends.loaded() ? "No friends yet" : CapeSync.connection() == CapeSync.Conn.NOT_CONNECTED ? "Can't load your friends right now" : "Loading...", x + 18, ry + 14, 15, 800, 0xFFFFFFFF);
            Kx.text("Add a friend by name. They see you once they add you back.", x + 18, ry + 36, Kx.sz(13), 500, Kx.SUB);
            ry += rh + gap;
        }
        for (int i = 0; i < reqs.size(); i++) {
            var r = reqs.get(i);
            Kx.glass(x, ry, w, rh, 20);
            Kx.text(Kx.fit(r.name(), w - 260, 15, 800), x + 18, ry + 14, 15, 800, 0xFFFFFFFF);
            Kx.text(r.offline() ? "Added you (offline account). Add them back to see each other online."
                    : "Added you. Add them back to see each other online.", x + 18, ry + 36, Kx.sz(13), 500, Kx.SUB);
            float bw = Ui.pillW("Add back");
            if (Ui.whitePill("fr-req-" + i, "Add back", x + w - 18 - bw, ry + (rh - 40) / 2, bw, 40)) Friends.add(r.uuid());
            ry += rh + gap;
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
                    if (Ui.smallPill("fr-kick-" + i, "Kick", rx, py, pw, 40)) {
                        Party.kick(f.uuid());
                        Kx.toast(f.name() + " is no longer in your party", f.uuid());
                    }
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
                if (inv != null && FriendChat.joinable(inv.text())) {
                    String jl = Kx.fit("Join " + inv.text(), 230, Kx.sz(13), 700);
                    float jw = Ui.pillW(jl);
                    rx -= 8 + jw;
                    if (Ui.whitePill("fr-join-" + i, jl, rx, py, jw, 40)) FriendChat.askJoin(inv.text(), f.name(), true);
                } else if (f.online() && joinable(f.server())) {
                    float jw = Ui.pillW("Join");
                    rx -= 8 + jw;
                    if (Ui.whitePill("fr-join-" + i, "Join", rx, py, jw, 40)) FriendChat.askJoin(f.server(), f.name(), false);
                }
            }
            // the name opens the profile card, the rest of the row the conversation (after the buttons: they take their own clicks)
            float tw = Math.max(60, rx - 12 - (x + 36));
            float pw0 = Math.min(tw, Kx.textW(Kx.fit(f.name(), tw, 15, 800), 15, 800)) + 36;
            if (Kx.hover("fr-prof-" + i + "#tip", x + 8, ry + 8, pw0, 26)) Kx.tip("See " + f.name() + "'s profile", x + 8, ry + 8, false);
            if (Kx.area("fr-prof-" + i, x + 8, ry + 8, pw0, 26)) profile = f.uuid();
            if (f.mutual()) {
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
            String line = !f.mutual() ? "Waiting for them to add you back"
                    : unread > 0 ? (unread == 1 ? "1 new message" : unread + " new messages")
                    : Party.with(f.uuid()) && !f.online() ? "In your party \u00b7 offline"
                    : !f.online() ? (f.agoMs() >= 0 ? "Last online " + ago(f.agoMs()) : "Offline")
                    : Party.with(f.uuid()) ? "In your party" + (f.server().isEmpty() ? "" : " \u00b7 " + StreamerMode.friend(f.server()))
                    : f.server().isEmpty() ? "Online" : "Playing on " + com.krovex.client.features.StreamerMode.friend(f.server());
            Kx.text(Kx.fit(line, tw, Kx.sz(13), 500), x + 36, ry + 36, Kx.sz(13), 500, Kx.SUB);
            ry += rh + gap;
        }
        Kx.para("Online status, servers, messages and invites work only with friends who added you back. Krovex keeps your "
                + "Minecraft ID and name, your friends list, when you were last online, (if you share it) the server you are on, "
                + "and your messages for 7 days.",
                x + 4, ry + 4, w - 8, Kx.sz(12), 500, Kx.SUB, 1.5f);
        Kx.endScroll();
        if (open != null) openChat(open);
        if (profile != null) drawProfile(x, y, w, h);
    }

    // ------------------------------------------------------------------------------------------------ party

    /** "Your party" / "In X's party" card above the list. Returns its bottom. */
    private static float partyCard(float x, float y, float w) {
        float h = 64, py = y + (h - 40) / 2;
        Kx.glass(x, y, w, h, 20);
        Kx.rectRaw(x + 18, y + 18, 10, 10, 5, Kx.solid(0xFF4ADE80));
        float rx = x + w - 18;
        String title, line;
        if (Party.leading()) {
            title = "Your party";
            line = "With " + String.join(", ", Party.members().values()) + ". They get a Join link when you join a server.";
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
        return y + h;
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
            float tx = cx + 24 + face + 18, tw = cw - (tx - cx) - 24;
            Kx.text(Kx.fit(f.name(), tw, 20, 800), tx, cy + 30, 20, 800, 0xFFFFFFFF);
            int dot = !f.mutual() ? 0xFF6B6B80 : f.online() ? 0xFF4ADE80 : 0xFF8A8A99;
            Kx.rectRaw(tx, cy + 64, 10, 10, 5, Kx.solid(dot));
            String status = !f.mutual() ? "Waiting for them to add you back"
                    : f.online() ? (f.server().isEmpty() ? "Online now" : "Online \u00b7 playing on " + StreamerMode.friend(f.server()))
                    : f.agoMs() >= 0 ? "Last online " + ago(f.agoMs()) : "Offline";
            Kx.text(Kx.fit(status, tw - 16, Kx.sz(13), 600), tx + 16, cy + 60, Kx.sz(13), 600, Kx.SUB);
            if (Party.with(f.uuid())) Kx.chip("IN YOUR PARTY", tx, cy + 82, Kx.CHIP, 10);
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
                if (f.online() && joinable(f.server())) {
                    float jw = Ui.pillW("Join");
                    bx -= 8 + jw;
                    if (Ui.whitePill("fr-prof-join", "Join", bx, by, jw, 40)) { profile = null; FriendChat.askJoin(f.server(), f.name(), false); return; }
                }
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

    private static boolean joinable(String server) {
        return !server.equals("Singleplayer") && !server.equals("Realms") && FriendChat.joinable(server);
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
        if (inv != null && FriendChat.joinable(inv.text())) {
            String jl = Kx.fit("Join " + inv.text(), 260, Kx.sz(13), 700);
            float jw = Ui.pillW(jl);
            rx -= jw;
            if (Ui.whitePill("fr-chat-join", jl, rx, y + 12, jw, 40)) FriendChat.askJoin(inv.text(), f.name(), true);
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
                : f.server().isEmpty() ? "Online" : "Playing on " + com.krovex.client.features.StreamerMode.friend(f.server())) + (f.offline() ? " (offline account)" : "");
        Kx.text(Kx.fit(line, tw - 18, Kx.sz(13), 500), tx + 18, y + 36, Kx.sz(13), 500, Kx.SUB);

        // input row (bottom)
        float iy = y + h - 44;
        String err = FriendChat.errorFor(f.uuid());
        float ah = iy - 10 - (err.isEmpty() ? 0 : 22) - (y + hh + 10);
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
        Kx.textC(rows.isEmpty() ? "No messages yet. Say hi! Messages are kept for 7 days."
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

        if (!err.isEmpty()) Kx.text(Kx.fit(err, w - 8, Kx.sz(12), 600), x + 4, iy - 10 - 18, Kx.sz(12), 600, 0xFFFCA5A5);
        if (!f.mutual()) {
            Kx.text(Kx.fit(f.name() + " needs to add you back before you can chat.", w - 8, Kx.sz(13), 600),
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
        if (uuid.equals(rowsFor) && size == rowsSize && last == rowsLast && maxW == rowsMaxW && ts == rowsTs) return false;
        rowsFor = uuid;
        rowsSize = size;
        rowsLast = last;
        rowsMaxW = maxW;
        rowsTs = ts;
        rows.clear();
        rowsH = 0;
        ZoneId zone = ZoneId.systemDefault();
        LocalDate today = LocalDate.now(zone);
        for (Friends.Message m : msgs) {
            String text = !m.invite() ? m.text() : m.mine() ? "You invited them to " + m.text() : "Party invite: " + m.text();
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
