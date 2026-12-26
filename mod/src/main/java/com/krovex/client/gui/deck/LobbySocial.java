package com.krovex.client.gui.deck;

import static com.krovex.client.gui.deck.LobbyKit.*;

import com.krovex.client.features.Friends;
import com.krovex.client.features.Party;
import com.krovex.client.features.Privacy;
import com.krovex.client.features.StreamerMode;
import com.krovex.client.gui.deck.DeckHits.Cursor;
import com.krovex.client.gui.deck.DeckType.Style;
import com.krovex.client.gui.deck.LobbyFriends.Act;
import com.krovex.client.gui.deck.LobbyFriends.Data;
import com.krovex.client.gui.deck.LobbyFriends.Link;
import com.krovex.client.gui.deck.LobbyFriends.Member;
import com.krovex.client.gui.deck.LobbyFriends.Pal;
import com.krovex.client.gui.deck.LobbyFriends.Switch;
import com.krovex.client.gui.deck.LobbyFriends.With;
import com.krovex.client.gui.kx.KxAccount;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.client.input.CharInput;
import net.minecraft.client.input.KeyInput;
import net.minecraft.entity.player.SkinTextures;

/**
 * Social, a drawer at the right edge. Its first page: you and what friends see, the faces of who is online, what waits for an
 * answer, then conversations and friends in one list. A conversation and a friend's profile slide in over it. It knows nothing
 * of the screen it is on ({@link Host}): the Lobby holds one, {@code gui.kx.screens.KxSocialScreen} shows it over every other title.
 */
public final class LobbySocial {
    /** The screen the drawer is on. */
    public interface Host {
        /** Slides the drawer away. */
        void close();
        /** Leaves for another screen, which comes back here. */
        void open(net.minecraft.client.gui.screen.Screen s);
    }

    private enum Focus { NONE, FIND, ADD, MESSAGE }

    /** What is on screen: the first page (depth 0), a conversation (1) or a profile (2), and of whom. */
    private record Page(int depth, String uuid) {}
    private static final Page HOME = new Page(0, "");

    /** What lies over the first page: the switches under your name, the players you blocked, your party, who is in the Lobby you share. */
    private enum Sheet { NONE, SETTINGS, BLOCKED, PARTY, LOBBY }

    record Me(String name, SkinTextures skin) {}
    /** You, for the line at the top; pictures made outside the game put their own here. */
    static Supplier<Me> me = () -> new Me(KxAccount.name(), KxAccount.skin());

    private static final float ROW = 58, SIDE = 20, FACE = 66;
    private static final String I_WINGS = "M10.500 9C8 5.500 5 4.500 2 4.500c0 3.500 1 6 3 7 0 2.500 1 4 2.500 4.500 0 1.500 1.500 3 3 3.500zM13.500 9C16 5.500 19 4.500 22 4.500c0 3.500-1 6-3 7 0 2.500-1 4-2.500 4.500 0 1.500-1.500 3-3 3.500z",
            I_PAW = "M12 12c-3 0-5 3-5 5s2 2.500 5 1.500c3 1 5 .500 5-1.500s-2-5-5-5ZM5.500 11v.500M9.500 6.500v.500M14.500 6.500v.500M18.500 11v.500";

    private final Host host;
    private final Act act;
    private Data d = new Data();

    /** Is the drawer open (and not just sliding out)? */
    private boolean shown;
    /** The open conversation and, over it, the open profile (a friend's uuid); null = none. */
    private String open, profile;
    private boolean adding;
    private Sheet sheet = Sheet.NONE;
    private Focus focus = Focus.NONE;
    private final DeckLine find = new DeckLine(32), name = new DeckLine(16);
    private final Map<String, DeckLine> drafts = new HashMap<>();
    private final Scroll list = new Scroll(), blockedList = new Scroll();
    private final Row faces = new Row();
    private final LobbyChat chat = new LobbyChat();

    private Page page = HOME, before = HOME;
    /** From {@link #before} (0) to {@link #page} (1). */
    private final DeckAnim.Smooth slide = new DeckAnim.Smooth(1);
    private boolean fresh = true;

    public LobbySocial(Host host) { this(host, new LobbyFriends.Live()); }
    LobbySocial(Host host, Act act) {
        this.host = host;
        this.act = act;
    }

    // ------------------------------------------------------------------ opening things

    /** Opens the conversation with this player (a click on a friend in the lobby). */
    public void message(UUID friend) { if (friend != null) message(friend.toString().replace("-", "")); }

    void message(String uuid) {
        open = uuid;
        profile = null;
        sheet = Sheet.NONE;
        focus = Focus.MESSAGE;
        chat.newest();
    }

    /** Shows this friend's profile. */
    public void profile(UUID friend) {
        if (friend == null) return;
        open = null;
        look(friend.toString().replace("-", ""));
    }

    private void look(String uuid) {
        profile = uuid;
        sheet = Sheet.NONE;
        focus = Focus.NONE;
    }

    /** Opens the box for a new friend's name. */
    void addFriend() {
        open = profile = null;
        adding = true;
        focus = Focus.ADD;
    }

    private void noAdding() {
        adding = false;
        name.set("");
        focus = Focus.NONE;
    }

    /** Back to the friends list: Social was opened from outside, not for one friend. */
    void home() {
        open = profile = null;
        sheet = Sheet.NONE;
        focus = Focus.NONE;
    }

    private DeckLine draft() { return drafts.computeIfAbsent(open, k -> new DeckLine(300)); }

    /** The drawer came in (true) or left (false). */
    public void show(boolean on) {
        shown = on;
        if (on) {
            fresh = true;
            act.opened();
            return;
        }
        act.closed();
        adding = false;
        sheet = Sheet.NONE;
        profile = null;
        focus = Focus.NONE;
    }

    /** Escape: true = something inside was closed, false = the drawer itself goes. */
    public boolean back() {
        if (sheet != Sheet.NONE) sheet = sheet == Sheet.BLOCKED ? Sheet.SETTINGS : Sheet.NONE;
        else if (profile != null) profile = null;
        else if (open != null) open = null;
        else if (adding) noAdding();
        else if (!find.text().isEmpty()) find.set("");
        else return false;
        focus = open != null && profile == null ? Focus.MESSAGE : Focus.NONE;
        return true;
    }

    // ------------------------------------------------------------------ keys and wheel

    public boolean typing() { return d.on && line() != null; }

    private DeckLine line() {
        return switch (focus) {
            case FIND -> find;
            case ADD -> name;
            case MESSAGE -> {
                Pal p = page.depth() == 1 && open != null ? d.pal(open) : null;
                yield p != null && p.writable() ? draft() : null;
            }
            default -> null;
        };
    }

    public boolean key(KeyInput in) {
        if (!d.on || in.key() == 256) return false;
        boolean enter = in.key() == 257 || in.key() == 335;
        if (enter && page.depth() == 1 && focus != Focus.MESSAGE) { focus = Focus.MESSAGE; return true; }
        if (enter) switch (focus) {
            case MESSAGE -> send();
            case ADD -> add();
            case FIND -> { if (!query().isEmpty() && !rows().isEmpty()) press(rows().getFirst()); }
            default -> { return false; }
        }
        DeckLine l = line();
        return enter || l != null && l.key(in);
    }

    public boolean chr(CharInput in) {
        if (!d.on || page.depth() == 2) return false;
        if (focus == Focus.NONE) {
            // 1 to 4 are the title's own keys until somebody writes
            if (page.depth() == 0 && in.codepoint() >= '1' && in.codepoint() <= '4') return false;
            focus = page.depth() == 1 ? Focus.MESSAGE : Focus.FIND;
        }
        DeckLine l = line();
        if (l != null) l.type(in.asString());
        return l != null;
    }

    public boolean wheel(float mx, float my, float amount) {
        return switch (page.depth()) {
            case 0 -> sheet == Sheet.BLOCKED ? blockedList.wheel(mx, my, amount) : manyFaces && faces.wheel(mx, my, amount) || list.wheel(mx, my, amount);
            case 1 -> chat.wheel(mx, my, amount);
            default -> false;
        };
    }

    private void send() {
        String s = draft().text();
        Pal p = d.pal(open);
        if (s.isBlank() || p == null || !p.writable()) return;
        act.send(open, s);
        draft().set("");
        chat.newest();
    }

    private void add() {
        if (name.text().isBlank()) return;
        act.add(name.text().strip());
        name.set("");
    }

    // ------------------------------------------------------------------ the drawer

    /** Inside a deck frame; {@code r} = where the drawer is this frame (it slides). Its glass is drawn here too. */
    public void draw(Rect r) {
        d = act.data();
        drawer(r);
        DeckHits.add("so:mid", r.x(), r.y(), r.w(), r.h(), Cursor.ARROW, () -> focus = Focus.NONE);
        if (!d.on) { off(r); return; }
        if (d.loaded) {
            if (open != null && d.pal(open) == null) { open = null; focus = Focus.NONE; }
            if (profile != null && d.pal(profile) == null) profile = null;
        }
        Page now = profile != null && d.pal(profile) != null ? new Page(2, profile) : open != null && d.pal(open) != null ? new Page(1, open) : HOME;
        if (!now.equals(page)) {
            boolean jump = fresh || now.depth() == page.depth();
            before = page;
            page = now;
            slide.snap(jump ? 1 : 0);
        }
        fresh = false;
        if (shown) act.reading(page.depth() == 1 ? page.uuid() : null);          // what comes in while it slides out is not read

        float t = slide.to(1, 420);
        if (t > .998f) { page(page, r); return; }
        int way = page.depth() > before.depth() ? 1 : -1;
        DeckGfx.clip(r.x() + 1, r.y() + 1, r.w() - 2, r.h() - 2);
        DeckHits.pushClip(0, 0, 0, 0);                              // what leaves takes no clicks
        DeckGfx.pushOffset(-way * t * r.w(), 0);
        page(before, r);
        DeckGfx.popOffset();
        DeckHits.popClip();
        DeckHits.pushClip(r.x(), r.y(), r.w(), r.h());
        DeckGfx.pushOffset(way * (1 - t) * r.w(), 0);
        page(page, r);
        DeckGfx.popOffset();
        DeckHits.popClip();
        DeckGfx.unclip();
    }

    private void page(Page p, Rect r) {
        Pal who = p.depth() == 0 ? null : d.pal(p.uuid());
        if (p.depth() == 0) home(r.x(), r.y(), r.w(), r.h());
        else if (who == null) return;                              // removed just now
        else if (p.depth() == 1) conversation(who, r.x(), r.y(), r.w(), r.h());
        else profile(who, r.x(), r.y(), r.w(), r.h());
    }

    /** Friends is switched off: what it is, what it shares, and the button. */
    private void off(Rect r) {
        float w = r.w(), x = r.x(), y = r.y(), room = w - 118;
        DeckType.draw(Style.L_TITLE, "Social", x + SIDE + 4, y + 36, WHITE);
        icon("so:x", I_CLOSE, x + w - 34, y + 36, 34, "Close", false, 0, host::close);
        tile(x + 24, y + 84, 58, 17);
        DeckGfx.icon(I_PEOPLE, x + 39, y + 99, 28, 1.7f, WHITE);
        text(Style.L_TITLE, "Play with your friends", x + 98, y + 101, room, WHITE);
        text(Style.L_SUB, "Friends is off right now. Nobody sees when you are online.", x + 98, y + 126, room, TEXT_2);
        String[][] lines = {{I_PERSON_ADD, "Add friends by name", "They need Krovex too, and have to add you back."},
                {I_CHAT, "Write to each other and play in a party", "Messages are kept for 7 days, then deleted."},
                {I_GLOBE, "They see when you are online", "And which server you are on. You can switch the server off."},
                {I_CHECK, "Krovex keeps your name, ID and friends list", "Krovex checks your account once per game start."}};
        for (int i = 0; i < lines.length; i++) {
            float ry = y + 176 + i * 60;
            DeckGfx.icon(lines[i][0], x + 43, ry + 9, 20, 1.8f, accentText());
            text(Style.L_ROW, lines[i][1], x + 98, ry + 10, room, WHITE);
            text(Style.L_SUB, lines[i][2], x + 98, ry + 30, room, MUTED);
        }
        button("so:on", "Turn on Friends", null, x + 24, y + 430, w - 48, 46, Look.PRIMARY, () -> act.set(Switch.FRIENDS, true));
    }

    // ------------------------------------------------------------------ first page

    private void home(float x, float y, float w, float h) {
        you(x, y, w);
        icon("so:x", I_CLOSE, x + w - 34, y + 38, 34, "Close", false, 0, host::close);
        float ly = online(x, y + 76, w);

        if (adding) {
            float bw = 64, end = x + w - SIDE;
            field("so:addf", name, "Their Minecraft name", I_PERSON_ADD, x + SIDE, ly, w - 2 * SIDE - bw - 8 - 40, 38, focus == Focus.ADD, () -> focus = Focus.ADD);
            button("so:addb", "Add", null, end - 40 - bw, ly, bw, 38, Look.PRIMARY, name.text().isBlank() ? null : this::add);
            icon("so:addx", I_CLOSE, end - 16, ly + 19, 32, "Cancel", false, 0, this::noAdding);
        } else {
            float bw = buttonW("Add friend", I_PERSON_ADD);
            field("so:find", find, "Search friends and messages", I_SEARCH, x + SIDE, ly, w - 2 * SIDE - bw - 8, 38, focus == Focus.FIND, () -> focus = Focus.FIND);
            button("so:add", "Add friend", I_PERSON_ADD, x + w - SIDE - bw, ly, bw, 38, Look.GLASS, this::addFriend);
        }
        ly += 38;
        String note = !d.status.isEmpty() ? d.status : adding ? d.offlineMe ? "They see you once they add you back." : "They see you once they add you back. Until then you can send them " + Friends.MESSAGE_REQUESTS + " messages." : d.note;
        if (!note.isEmpty()) {
            for (String s : DeckType.wrap(Style.L_SUB, note, w - 2 * SIDE - 8)) { DeckType.draw(Style.L_SUB, s, x + SIDE + 4, ly + 16, d.status.isEmpty() ? MUTED : WHITE); ly += 17; }
            ly += 4;
        }
        ly += 12;

        String q = query();
        float top = list.begin(x + 8, ly, w - 11, y + h - 8 - ly), ry = top;
        if (q.isEmpty()) {
            ry = LobbyAsks.draw(d, act, x + SIDE, ry, w - 2 * SIDE);
            if (d.group != null) ry = party(x + SIDE, ry, w - 2 * SIDE);
            if (d.loaded && LobbyTogether.card(!here().isEmpty())) ry = LobbyTogether.card(x + SIDE, ry, w - 2 * SIDE, ROW, () -> sheet = Sheet.LOBBY);
            if (ry > top) ry += 4;
        }
        List<Pal> rows = rows();
        for (Pal p : rows) {
            if (list.sees(ry, ROW)) friend(p, x + 10, ry, w - 20, !q.isEmpty());
            ry += ROW + 2;
        }
        boolean none = ry <= top;
        if (!none && q.isEmpty()) {
            ry += 12;
            for (String s : DeckType.wrap(Style.L_SMALL, "Being online, messages and invites work with friends who added you back; before that you can send 2 messages. Krovex keeps your Minecraft name and ID, your friends list, "
                    + "when you were last online, the server you are on (if you show it) and your messages for 7 days.", w - 2 * SIDE - 8)) { DeckType.draw(Style.L_SMALL, s, x + SIDE + 4, ry + 8, MUTED); ry += 15; }
            ry += 12;
        }
        list.end(ry - top);
        if (none) nobody(x + w / 2, ly + (y + h - ly) / 2 - 20, w - 100, q);
        if (sheet == Sheet.PARTY && d.group == null) sheet = Sheet.NONE;      // it ended just now
        if (sheet == Sheet.LOBBY && !com.krovex.client.lobby.live.LobbyLive.on()) sheet = Sheet.NONE;
        if (sheet == Sheet.NONE) return;
        DeckHits.add("so:sout", x, y, w, h, Cursor.ARROW, () -> sheet = Sheet.NONE);        // a click anywhere else in the drawer closes it
        switch (sheet) {
            case SETTINGS -> settings(x + 12, y + 72, w - 24);
            case BLOCKED -> blocked(x + 12, y + 72, w - 24, h - 84);
            case LOBBY -> LobbyTogether.list("so:t", x + 12, y + 72, w - 24, u -> d.pal(u) != null, null, () -> sheet = Sheet.NONE);
            default -> partySheet(x + 12, y + 72, w - 24);
        }
    }

    /** You, and what friends see of you; a click opens the switches. */
    private void you(float x, float y, float w) {
        Me m = me.get();
        String line = d.link != Link.OK ? d.linkLabel : d.hidden ? "You appear offline" : d.showServer ? "Online \u00b7 friends see your server" : "Online \u00b7 your server is hidden";
        float room = w - 150, tw = Math.min(room, Math.max(DeckType.width(Style.L_HEAD, m.name()), DeckType.width(Style.L_SUB, line) + 20)), hv = Math.max(hover("so:status"), sheet == Sheet.SETTINGS || sheet == Sheet.BLOCKED ? 1 : 0);
        if (hv > 0) DeckGfx.box(x + 10, y + 10, tw + 80, 56, 15, DeckControls.solid(white(.08 * hv)), 0, 0);
        roundFace(m.skin(), m.name(), x + SIDE + 21, y + 38, 42, switch (d.link) { case OK -> d.hidden ? MUTED : GREEN; case WAIT -> AMBER; case DOWN -> RED; default -> MUTED; }, 0);
        text(Style.L_HEAD, m.name(), x + 76, y + 28, tw, WHITE);
        float lw = text(Style.L_SUB, line, x + 76, y + 49, tw - 18, TEXT_2);
        DeckGfx.icon(I_DOWN, x + 76 + lw + 6, y + 43, 12, 2.2f, DeckTheme.lerp(MUTED, WHITE, hv));
        DeckHits.add("so:status", x + 10, y + 10, tw + 80, 56, Cursor.HAND, () -> sheet = Sheet.SETTINGS);
    }

    private boolean manyFaces;

    /** The round faces of who is online, those who wrote first; a click opens the conversation. Returns where the next part starts. */
    private float online(float x, float y, float w) {
        List<Pal> l = here();
        boolean playing = !d.here.isEmpty();                       // on a server of your own: everybody can be asked over
        float room = w - 28, all = (l.size() + (playing ? 1 : 0)) * FACE;
        manyFaces = all > room;
        if (l.isEmpty()) return y;
        float fx = faces.begin("so:faces", x + 14, y, room, 82);
        if (playing) {
            float hv = hover("so:oall"), cx = fx + FACE / 2, cy = y + 30;
            DeckGfx.box(cx - 24, cy - 24, 48, 48, 24, DeckControls.solid(accent(.20 + .14 * hv)), accent(.55), 0);
            DeckGfx.icon(I_GLOBE, cx - 11, cy - 11, 22, 1.8f, WHITE);
            DeckType.drawCentre(Style.L_SMALL, "Invite all", cx, y + 71, DeckTheme.lerp(TEXT_2, WHITE, hv));
            faces.hit("so:oall", fx, y, FACE, 82, this::inviteAll);
            if (DeckHits.isTop("so:oall")) tip("To " + StreamerMode.address(d.here), cx, y + 78);
            fx += FACE;
        }
        for (Pal p : l) {
            if (faces.sees(fx, FACE)) {
                String id = "so:o" + p.uuid();
                float hv = hover(id), cx = fx + FACE / 2, cy = y + 30;
                if (p.unread() > 0) DeckGfx.ring(cx - 28, cy - 28, 56, 56, 28, accent(.95));
                else if (hv > 0) DeckGfx.ring(cx - 28, cy - 28, 56, 56, 28, white(.45 * hv));
                roundFace(p.skin(), p.name(), cx, cy, 48, GREEN, p.unread());
                String s = fit(Style.L_SMALL, p.name(), FACE - 6);
                DeckType.drawCentre(Style.L_SMALL, s, cx, y + 71, DeckTheme.lerp(TEXT_2, WHITE, p.unread() > 0 ? 1 : hv));
                faces.hit(id, fx, y, FACE, 82, () -> message(p.uuid()));
                if (DeckHits.isTop(id)) tip(s.equals(p.name()) ? p.line() : p.name() + ": " + p.line(), cx, y + 78);
            }
            fx += FACE;
        }
        faces.end(all);
        return y + 94;
    }

    private void inviteAll() {
        int n = act.inviteAll(d.here);
        toast(n == 0 ? "No friends are online" : "Invited " + n + (n == 1 ? " friend to " : " friends to ") + StreamerMode.address(d.here));
    }

    // the lists are made again only with new data or another search
    private Data listOf;
    private String listQuery;
    private final List<Pal> rows = new ArrayList<>(), here = new ArrayList<>();

    private String query() { return adding ? "" : find.text().toLowerCase(Locale.ROOT).strip(); }

    /** Everybody who matches: new messages first, then the latest conversations, then friends without one (online first), then who has not added you back. */
    private List<Pal> rows() {
        String q = query();
        if (listOf == d && q.equals(listQuery)) return rows;
        listOf = d;
        listQuery = q;
        rows.clear();
        here.clear();
        for (Pal p : d.friends) {
            if (p.mutual() && p.online()) here.add(p);
            if (q.isEmpty() || p.name().toLowerCase(Locale.ROOT).contains(q) || p.last().toLowerCase(Locale.ROOT).contains(q)) rows.add(p);
        }
        here.sort(Comparator.comparing((Pal p) -> p.unread() == 0));        // the rest stays as it comes: by name
        rows.sort(Comparator.comparing((Pal p) -> !p.mutual()).thenComparing(p -> p.unread() == 0).thenComparing(Pal::lastAt, Comparator.reverseOrder()).thenComparing(p -> !p.online()));
        return rows;
    }

    private List<Pal> here() { rows(); return here; }

    private void press(Pal p) { if (p.mutual() || p.writable() || p.lastAt() > 0) message(p.uuid()); else look(p.uuid()); }

    /** One friend: who, what they do, the newest message, when. {@code answers} = their invite has no card above, so its button is here. */
    private void friend(Pal p, float x, float y, float w, boolean answers) {
        String id = "so:f" + p.uuid(), at = DeckHits.top();
        float hv = ease(id + "#in", at != null && at.startsWith(id), 150), mid = y + ROW / 2, right = x + w - 10;
        if (hv > 0) DeckGfx.box(x, y, w, ROW, 15, DeckControls.solid(white(.07 * hv)), 0, 0);
        DeckHits.add(id, x, y, w, ROW, Cursor.HAND, () -> press(p));
        roundFace(p.skin(), p.name(), x + 10 + 21, mid, 42, p.online() ? GREEN : 0, 0);

        boolean said = p.lastAt() > 0, fresh = p.unread() > 0;
        if (hv < .98f) {                                           // how long ago, the number of new ones; the mouse brings the menu instead
            DeckGfx.pushAlpha(1 - hv);
            if (said) DeckType.drawRight(Style.L_SMALL, age(System.currentTimeMillis() - p.lastAt()), right, y + 20, fresh ? accentText() : MUTED);
            if (fresh) badge(p.unread(), right - 7, y + 39);
            DeckGfx.popAlpha();
        }
        if (hv > .02f) {
            DeckGfx.pushAlpha(hv);
            icon(id + "m", I_MORE, right - 12, mid, 32, null, false, 0, () -> more(p, DeckGfx.mouseX(), DeckGfx.mouseY() + 12));
            DeckGfx.popAlpha();
        }
        float end = right - 40;
        if (answers && p.party() == With.ASKED) {
            float bw = buttonW("Join party", null) - 6;
            button(id + "a", "Join party", null, end -= bw, mid - 15, bw, 30, Look.PRIMARY, () -> act.acceptParty(p.uuid()));
        } else if (!p.join().isEmpty() && (answers || !p.invited())) {
            button(id + "j", "Join", null, end -= 54, mid - 15, 54, 30, Look.GLASS, () -> act.join(p.join(), p.name(), p.invited()));
        } else if (lobby(p).visit() && (answers || !lobby(p).asks())) {
            button(id + "v", "Visit", null, end -= 58, mid - 15, 58, 30, Look.GLASS, () -> visit(p));
        }
        float tx = x + 66, room = end - 12 - tx, chip = chipW(p);
        float nx = tx + text(Style.L_ROW, p.name(), tx, y + 20, Math.max(40, room - chip), WHITE) + 8;
        chip(p, nx, y + 20);
        nx += chip;
        String draft = drafts.containsKey(p.uuid()) ? drafts.get(p.uuid()).text() : "";
        boolean words = said || !draft.isBlank();
        if (words && p.online() && !p.line().equals("Online") && tx + room - nx > 60) text(Style.L_SMALL, p.line(), nx, y + 20.5f, tx + room - nx, MUTED);
        if (!draft.isBlank()) {
            float dw = DeckType.width(Style.L_SUB_B, "Draft:") + 5;
            DeckType.draw(Style.L_SUB_B, "Draft:", tx, y + 39, accentText());
            text(Style.L_SUB, draft, tx + dw, y + 39, room - dw, MUTED);
        } else if (said) text(fresh ? Style.L_SUB_B : Style.L_SUB, (p.lastMine() ? "You: " : "") + p.last(), tx, y + 39, room, fresh ? WHITE : MUTED);
        else text(Style.L_SUB, p.line(), tx, y + 39, room, p.online() ? TEXT_2 : MUTED);
    }

    private void nobody(float cx, float cy, float w, String q) {
        if (!d.loaded) {
            if (d.link == Link.DOWN || d.link == Link.LOCAL) empty(I_GLOBE, "Can't load your friends right now", d.linkDetail, cx, cy, w);
            else empty(I_REFRESH, "Loading your friends", "One moment.", cx, cy, w);
            return;
        }
        String who = find.text().strip();
        boolean named = !q.isEmpty() && who.matches("\\w{3,16}");
        if (q.isEmpty()) empty(I_PEOPLE, "No friends yet", "Add a friend by name to see when they are online and write to them.", cx, cy, w);
        else empty(I_SEARCH, "Nobody found", "No friend and no message matches \"" + who + "\".", cx, cy, w);
        if (adding || !q.isEmpty() && !named) return;
        String s = named ? "Add " + who : "Add friend";
        float bw = Math.min(w, buttonW(s, I_PERSON_ADD) + 10);
        button("so:add2", s, I_PERSON_ADD, cx - bw / 2, cy + 66, bw, 40, Look.PRIMARY, named ? () -> { act.add(who); find.set(""); focus = Focus.NONE; } : this::addFriend);
    }

    private static String chipText(Pal p) { return p.party() == With.IN ? "In your party" : p.offlineAccount() ? "Offline account" : ""; }
    private static float chipW(Pal p) { String s = chipText(p); return s.isEmpty() ? 0 : DeckType.width(Style.L_TINY, s) + 22; }

    private static void chip(Pal p, float x, float cy) {
        String s = chipText(p);
        if (s.isEmpty()) return;
        boolean in = p.party() == With.IN;
        DeckGfx.box(x, cy - 8.5f, chipW(p) - 8, 17, 8.5f, DeckControls.solid(in ? accent(.24) : white(.09)), 0, 0);
        DeckType.draw(Style.L_TINY, s, x + 7, cy, in ? WHITE : TEXT_2);
    }

    // ------------------------------------------------------------------ your party

    /** Your party as one card: the faces behind each other, who is in it, and its menu. */
    private float party(float x, float y, float w) {
        List<Member> l = d.group.members();
        String at = d.group.join();
        card(x, y, w, ROW, 14, hover("so:pcard"), false);
        DeckHits.add("so:pcard", x, y, w, ROW, Cursor.HAND, () -> sheet = Sheet.PARTY);
        int shown = Math.min(5, l.size());
        for (int i = shown - 1; i >= 0; i--) {
            float cx = x + 29 + i * 21;
            DeckGfx.box(cx - 18, y + ROW / 2 - 18, 36, 36, 18, DeckControls.solid(0xFF10131F), 0, 0);
            roundFace(l.get(i).skin(), l.get(i).name(), cx, y + ROW / 2, 32, 0, 0);
            if (l.get(i).leader()) DeckGfx.iconFilled(LobbyPlates.CROWN, cx - 8, y + 2, 16, AMBER);
        }
        float tx = x + 29 + (shown - 1) * 21 + 29, right = x + w - 24;
        icon("so:pm", I_MORE, right, y + ROW / 2, 32, null, false, 0, () -> sheet = Sheet.PARTY);
        right -= 24;
        if (!at.isEmpty()) button("so:pj", "Join", null, right -= 58, y + 13, 58, 32, Look.PRIMARY, () -> act.join(at, d.group.leaderName(), true));
        float room = right - 10 - tx;
        text(Style.L_ROW, d.group.leading() ? "Your party" : d.group.leaderName() + "'s party", tx, y + 20, room, WHITE);
        text(Style.L_SUB, at.isEmpty() ? names(l) : "Playing on " + StreamerMode.address(at), tx, y + 39, room, MUTED);
        return y + ROW + 8;
    }

    private static String names(List<Member> l) {
        StringBuilder b = new StringBuilder("You");
        for (Member m : l) if (!m.you()) b.append(", ").append(m.name());
        return b.toString();
    }

    /** Everybody in the party with what you can do with them, the party sky and the way out. */
    private void partySheet(float x, float y, float w) {
        List<Member> l = d.group.members();
        boolean lead = d.group.leading();
        float row = 46, h = 54 + l.size() * row + 14 + 50 + 50, ry = y + 50;
        sheet(x, y, w, h, 16);
        DeckHits.add("so:sbg", x, y, w, h, Cursor.ARROW, null);
        String n = l.size() + " of " + (Party.MAX_MEMBERS + 1);
        DeckType.drawRight(Style.L_SUB, n, x + w - 20, y + 27, MUTED);
        text(Style.L_HEAD, lead ? "Your party" : d.group.leaderName() + "'s party", x + 18, y + 27, w - 50 - DeckType.width(Style.L_SUB, n), WHITE);
        for (Member m : l) {
            String id = "so:r" + m.uuid(), at = DeckHits.top();
            float hv = m.you() ? 0 : ease(id + "#in", at != null && at.startsWith(id), 150), mid = ry + row / 2, room = w - 72 - 56;
            if (hv > 0) DeckGfx.box(x + 8, ry, w - 16, row, 11, DeckControls.solid(white(.07 * hv)), 0, 0);
            roundFace(m.skin(), m.name(), x + 38, mid, 32, m.online() ? GREEN : 0, 0);
            float nw = text(Style.L_ROW, m.name(), x + 68, mid - 8, room - 22, WHITE);
            if (m.leader()) DeckGfx.iconFilled(LobbyPlates.CROWN, x + 68 + nw + 7, mid - 16, 15, AMBER);
            text(Style.L_SUB, !m.leader() ? m.line() : m.you() ? "You lead the party" : m.line().isEmpty() ? "Leads the party" : "Leads the party \u00b7 " + m.line(), x + 68, mid + 9, room, MUTED);
            if (!m.you()) {
                Runnable menu = () -> memberMenu(m, DeckGfx.mouseX(), DeckGfx.mouseY() + 12);
                DeckHits.add(id, x + 8, ry, w - 16, row, Cursor.HAND, menu);
                icon(id + "m", I_MORE, x + w - 32, mid, 32, null, false, 0, menu);
            }
            ry += row;
        }
        ry += 5;
        divider(x + 14, ry, w - 28);
        ry += 4;
        if (lead) {
            text(Style.L_ROW, "Party sky", x + 18, ry + 17, w - 36, WHITE);
            text(Style.L_SUB, "Your friends can choose to see your Krovex sky.", x + 18, ry + 35, w - 36, MUTED);
        } else toggle("so:psky", "Party sky", d.group.sky().isEmpty() ? "See the sky of " + d.group.leaderName() + ". They share none right now." : "See the sky of " + d.group.leaderName() + ": " + d.group.sky(),
                d.partySky, true, x, ry, w, () -> act.set(Switch.PARTY_SKY, !d.partySky));
        button("so:pend", lead ? "End party" : "Leave party", null, x + 12, ry + 56, w - 24, 36, Look.GLASS, () -> ask(lead ? "End your party?" : "Leave the party?",
                lead ? "Everybody leaves it. You can start a new one any time." : "You no longer get a Join link when " + d.group.leaderName() + " joins a server.", lead ? "End party" : "Leave", false, act::leaveParty));
    }

    private void memberMenu(Member m, float x, float y) {
        Pal p = d.pal(m.uuid());
        List<Entry> l = new ArrayList<>();
        if (p == null) l.add(new Entry("Add friend", I_PERSON_ADD, false, () -> act.add(m.uuid())));
        else {
            l.add(new Entry("Profile", I_PERSON, false, () -> look(p.uuid())));
            if (p.mutual() || p.writable()) l.add(new Entry(words(p), I_CHAT, false, () -> message(p.uuid())));
        }
        if (p != null) LobbyTogether.entries(l, p.uuid(), p.name(), p.mutual(), p.online());
        if (d.group != null && d.group.leading()) l.add(new Entry("Remove from the party", I_CLOSE, false, () -> askRemove(m.name(), () -> act.kick(m.uuid()))));
        l.add(new Entry("Block", I_BLOCK, true, () -> block(m.uuid(), m.name(), m.skin())));
        menu(x + 10, y, l);
    }

    /** The question before a friend leaves the party you lead, here and in the Lobby's menu of a friend. */
    static void askRemove(String name, Runnable kick) {
        ask("Remove " + name + " from the party?", "They no longer get a Join link when you join a server.", "Remove", false, kick);
    }

    // ------------------------------------------------------------------ what you can do with a friend

    /** The question before somebody is blocked, here, under the bell and in the Lobby. */
    static void askBlock(String name, SkinTextures skin, Runnable block) {
        ask("Block " + name + "?", "You are no longer friends or in one party, and they can't write to you or ask you any more. They are not told. You can unblock them in the switches under your name.",
                "Block", true, () -> { block.run(); toast("Blocked " + name + ". They are not told.", skin, name); });
    }

    private void block(String uuid, String name, SkinTextures skin) {
        askBlock(name, skin, () -> {
            act.block(uuid, name);
            if (uuid.equals(open)) open = null;
            if (uuid.equals(profile)) profile = null;
            focus = Focus.NONE;
        });
    }

    /** What the way to a conversation is called: before they add you back you can only send a few messages. */
    private static String words(Pal p) { return p.mutual() || !p.writable() ? "Message" : "Message (" + p.left() + " left)"; }

    private static LobbyTogether.Ways lobby(Pal p) { return LobbyTogether.ways(p.uuid(), p.mutual(), p.online()); }
    private static void visit(Pal p) { LobbyTogether.run(() -> LobbyTogether.visit(p.uuid(), p.name())); }

    /** The three dots of a friend. */
    private void more(Pal p, float x, float y) {
        boolean talking = page.depth() == 1, looking = page.depth() == 2;
        List<Entry> l = new ArrayList<>();
        if (!looking) l.add(new Entry("Profile", I_PERSON, false, () -> look(p.uuid())));
        if (p.mutual()) {
            if (!talking) l.add(new Entry("Message", I_CHAT, false, () -> message(p.uuid())));
            if (p.party() == With.CAN) l.add(new Entry("Invite to your party", I_CROWN, false, () -> act.party(p)));
            if (!d.here.isEmpty() && p.online()) l.add(new Entry("Invite to my server", I_GLOBE, false, () -> {
                act.invite(p, d.here);
                toast("Inviting " + p.name() + " to " + StreamerMode.address(d.here), p.skin(), p.name());
            }));
            if (!p.join().isEmpty()) l.add(new Entry("Join " + fit(Style.L_ROW, com.krovex.client.features.FriendWorld.target(p.join()), 200), I_PLAY, false, () -> act.join(p.join(), p.name(), p.invited())));
            LobbyTogether.entries(l, p.uuid(), p.name(), true, p.online());
        }
        else if (!talking && p.writable()) l.add(new Entry(words(p), I_CHAT, false, () -> message(p.uuid())));
        l.add(new Entry(p.mutual() ? "Remove friend" : "Take back request", I_TRASH, true, () -> remove(p)));
        l.add(new Entry("Block", I_BLOCK, true, () -> block(p.uuid(), p.name(), p.skin())));
        menu(x + 10, y, l);
    }

    private void remove(Pal p) {
        if (p.mutual()) ask("Remove " + p.name() + "?", "They can no longer message or invite you, and you stop seeing each other online.", "Remove", true, () -> act.remove(p.uuid()));
        else ask("Take back your request?", p.name() + " has not added you back yet. You can ask again any time.", "Take back", false, () -> act.remove(p.uuid()));
    }

    // ------------------------------------------------------------------ a conversation

    private void conversation(Pal p, float x, float y, float w, float h) {
        float rx = x + w - 34, cy = y + 38, tx = x + 58, right = rx - 22;
        arrow("so:cback", x, cy, () -> { open = null; focus = Focus.NONE; });
        icon("so:cm", I_MORE, rx, cy, 34, null, false, 0, () -> more(p, rx, cy + 20));
        if (p.party() == With.ASKED) {
            float bw = buttonW("Join party", null);
            button("so:cp", "Join party", null, right -= bw, cy - 16, bw, 32, Look.PRIMARY, () -> act.acceptParty(p.uuid()));
            right -= 8;
        } else if (p.party() == With.CAN || p.party() == With.WAITING) {
            boolean can = p.party() == With.CAN;
            if (!can) DeckGfx.pushAlpha(.45f);
            icon("so:cp", I_CROWN, right - 12, cy, 34, can ? "Invite to your party" : "Waiting for " + p.name() + " to answer", false, 0, can ? () -> act.party(p) : null);
            if (!can) DeckGfx.popAlpha();
            right -= 38;
        }
        if (!p.join().isEmpty()) {
            float bw = buttonW("Join", I_PLAY);
            button("so:cj", "Join", I_PLAY, right -= bw, cy - 16, bw, 32, Look.PRIMARY, () -> act.join(p.join(), p.name(), p.invited()));
            right -= 8;
        } else if (lobby(p).visit()) {
            float bw = buttonW("Visit", LobbyTogether.I_HOME);
            button("so:cv", "Visit", LobbyTogether.I_HOME, right -= bw, cy - 16, bw, 32, Look.PRIMARY, () -> visit(p));
            right -= 8;
        }
        float hv = hover("so:cface"), room = right - 14 - (tx + 54);
        if (hv > 0) DeckGfx.box(tx - 6, cy - 25, right - 2 - tx, 50, 15, DeckControls.solid(white(.07 * hv)), 0, 0);
        roundFace(p.skin(), p.name(), tx + 20, cy, 40, p.online() ? GREEN : 0, 0);
        DeckHits.add("so:cface", tx - 6, cy - 25, right - 2 - tx, 50, Cursor.HAND, () -> look(p.uuid()));
        float nw = text(Style.L_HEAD, p.name(), tx + 52, cy - 9, Math.max(40, room - chipW(p)), WHITE);
        if (nw + 8 + chipW(p) <= room + 8) chip(p, tx + 60 + nw, cy - 9);
        text(Style.L_SUB, p.line(), tx + 52, cy + 11, room, TEXT_2);
        divider(x + SIDE, y + 74, w - 2 * SIDE);

        String error = act.error(p.uuid());
        List<Friends.Message> talk = act.messages(p.uuid());
        boolean writes = p.writable();
        List<String> note = p.mutual() ? List.of() : DeckType.wrap(Style.L_SUB, waiting(p), w - 2 * SIDE - 4);
        float ny = y + h - 16 - (writes ? 50 : 0) - note.size() * 17, iy = y + h - 58, end = (note.isEmpty() ? iy - 8 : ny - 6) - (error.isEmpty() ? 0 : 20);
        chat.draw(p.uuid(), p.name(), p.mutual() ? "Say hi to " + p.name() + ". Messages are kept for 7 days." : writes ? "Your messages reach " + p.name() + " with your friend request." : "You can write to each other once " + p.name() + " adds you back.", talk, p.invited() ? p.join() : "", x + 4, y + 75, w - 8, end - y - 75, a -> act.join(a, p.name(), true));
        if (!error.isEmpty()) text(Style.L_SUB_B, error, x + SIDE + 2, end + 14, w - 2 * SIDE, 0xFFFCA5A5);
        for (int i = 0; i < note.size(); i++) DeckType.draw(Style.L_SUB, note.get(i), x + SIDE + 2, ny + 8.5f + i * 17, TEXT_2);
        if (!writes) return;
        DeckLine l = drafts.computeIfAbsent(p.uuid(), k -> new DeckLine(300));
        field("so:msg", l, "Message " + p.name(), null, x + 16, iy, w - 32 - 50, 42, focus == Focus.MESSAGE && page.depth() == 1, () -> focus = Focus.MESSAGE);
        button("so:send", "", I_SEND, x + w - 16 - 42, iy, 42, 42, Look.PRIMARY, l.text().isBlank() ? null : this::send);
    }

    /** Under a conversation with somebody who has not added you back: what you can still do. */
    private String waiting(Pal p) {
        if (!d.privacyKnown && !p.writable()) return p.name() + " has to add you back before you can write to each other.";
        if (d.offlineMe) return "Only Microsoft accounts can write before they are friends. " + p.name() + " has to add you back first.";
        if (p.closed()) return p.name() + " doesn't take message requests. You can write once they add you back.";
        if (p.left() <= 0) return "You can write more once " + p.name() + " adds you back.";
        return "You can send " + p.left() + (p.left() == 1 ? " more message" : " messages") + " until " + p.name() + " adds you back.";
    }

    /** The way back at the top left of a page inside the drawer. */
    private static void arrow(String id, float x, float cy, Runnable back) {
        float hv = hover(id);
        if (hv > 0) DeckGfx.box(x + 14, cy - 17, 34, 34, 11, DeckControls.solid(white(.10 * hv)), 0, 0);
        DeckGfx.icon(I_BACK, x + 21, cy - 10, 20, 2, WHITE);
        DeckHits.add(id, x + 14, cy - 17, 34, 34, Cursor.HAND, back);
    }

    // ------------------------------------------------------------------ a friend's profile

    private void profile(Pal p, float x, float y, float w, float h) {
        float cy = y + 38, in = x + SIDE, iw = w - 2 * SIDE;
        arrow("so:pback", x, cy, () -> { profile = null; focus = open != null ? Focus.MESSAGE : Focus.NONE; });
        DeckType.draw(Style.L_TITLE, "Profile", x + 58, cy, WHITE);
        icon("so:pm", I_MORE, x + w - 34, cy, 34, null, false, 0, () -> more(p, x + w - 34, cy + 20));

        // the figure on a lit floor
        float sy = y + 72, sh = Math.clamp(h - 416, 240, 420), mx = x + w / 2, floor = sy + sh - 26;
        DeckGfx.box(in, sy, iw, sh, 18, DeckGfx.Grad.of(180, accent(.10), accent(.30)), white(.09), 0);
        var px = p.skin() == null ? null : act.pixels(p.skin().body().texturePath());
        if (px != null) {
            DeckGfx.image("so:floor", mx - 130, floor - 25, 260, 46, 0xFFFFFFFF, false, LobbySocial::floor);
            LobbyDoll.draw(p.uuid() + px.argb().hashCode(), px, LobbyFriends.slim(p.skin()), mx, floor, sh - 46);
        } else roundFace(p.skin(), p.name(), mx, sy + sh / 2, 96, 0, 0);

        float ny = sy + sh + 30, nw = text(Style.L_TITLE, p.name(), in + 2, ny, iw - chipW(p) - 10, WHITE);
        chip(p, in + 12 + nw, ny + 1);
        dot(in + 6, ny + 26, p.online() ? GREEN : MUTED);
        text(Style.L_SUB, p.line(), in + 17, ny + 26, iw - 20, TEXT_2);

        // what they wear
        float gy = ny + 52;
        LobbyFriends.Outfit o = act.outfit(p.uuid());
        if (o == null || o.nothing()) {
            card(in, gy, iw, 50, 14, 0, false);
            text(Style.L_SUB, o == null ? "Looking up what they wear..." : "Wears no Krovex cosmetics right now.", in + 16, gy + 25, iw - 32, TEXT_2);
        } else {
            String[][] worn = {{"Cape", o.capeName(), I_CAPE}, {"Wings", o.wings(), I_WINGS}, {"Hat", o.hat(), I_CROWN}, {"Pet", o.pet(), I_PAW}, {"Trail", o.trail(), I_STAR}};
            var cape = o.cape() == null ? null : act.pixels(o.cape());
            float half = (iw - 10) / 2;
            int n = 0, all = 0;
            for (String[] s : worn) if (!s[1].isEmpty()) all++;
            for (String[] s : worn) {
                if (s[1].isEmpty()) continue;
                float cx = in + n % 2 * (half + 10), ty = gy + n / 2 * 58, cw = n == all - 1 && n % 2 == 0 ? iw : half;
                card(cx, ty, cw, 50, 14, 0, false);
                if (n == 0 && cape != null) cape(o.cape() + "|" + cape.argb().hashCode(), cape, cx + 16, ty + 7);
                else DeckGfx.icon(s[2], cx + 15, ty + 15, 20, 1.7f, accentText());
                text(Style.L_SMALL, s[0], cx + 50, ty + 16, cw - 62, MUTED);
                text(Style.L_ROW, s[1], cx + 50, ty + 33, cw - 62, WHITE);
                n++;
            }
        }

        // what you can do
        float by = y + h - 60;
        if (!p.mutual()) {
            boolean talk = p.writable() || p.lastAt() > 0;
            float half = talk ? (iw - 8) / 2 : iw;
            if (talk) button("so:pmsg", words(p), I_CHAT, in, by, half, 42, Look.PRIMARY, () -> message(p.uuid()));
            button("so:prem", "Take back request", I_TRASH, in + iw - half, by, half, 42, Look.GLASS, () -> remove(p));
            return;
        }
        boolean join = !p.join().isEmpty(), asked = p.party() == With.ASKED, waiting = p.party() == With.WAITING, party = asked || waiting || p.party() == With.CAN;
        LobbyTogether.Ways lobby = lobby(p);
        boolean visit = !join && lobby.visit(), guest = !join && !visit && lobby.mine() != LobbyTogether.Mine.NO, last = join || visit || guest;
        float bw = (iw - (last ? 8 : 0) - (party ? 8 : 0)) / (1 + (last ? 1 : 0) + (party ? 1 : 0)), bx = in;
        button("so:pmsg", "Message", I_CHAT, bx, by, bw, 42, join || visit ? Look.GLASS : Look.PRIMARY, () -> message(p.uuid()));
        if (party) button("so:pparty", asked ? "Join party" : waiting ? "Invited" : "Party", I_CROWN, bx += bw + 8, by, bw, 42, asked && !join && !visit ? Look.PRIMARY : Look.GLASS,
                waiting ? null : asked ? () -> act.acceptParty(p.uuid()) : () -> act.party(p));
        if (join) button("so:pjoin", "Join", I_PLAY, bx + bw + 8, by, bw, 42, Look.PRIMARY, () -> act.join(p.join(), p.name(), p.invited()));
        else if (visit) button("so:pvisit", "Visit Lobby", LobbyTogether.I_HOME, bx + bw + 8, by, bw, 42, Look.PRIMARY, () -> visit(p));
        else if (guest) button("so:plobby", lobby.mine() == LobbyTogether.Mine.CAN ? "To my Lobby" : "Invited", LobbyTogether.I_HOME, bx + bw + 8, by, bw, 42, Look.GLASS,
                lobby.mine() == LobbyTogether.Mine.CAN ? () -> LobbyTogether.run(() -> LobbyTogether.invite(p.uuid())) : null);
    }

    /** A pool of light with the figure's shadow in its middle. */
    private static int[] floor(int w, int h) {
        int[] out = new int[w * h];
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            double dx = (x + .5) * 2 / w - 1, dy = (y + .5) * 2 / h - 1, light = Math.max(0, 1 - Math.hypot(dx, dy)), dark = Math.max(0, 1 - Math.hypot(dx * 2.4, dy * 2.2));
            light *= light * .34;
            dark = Math.min(1, dark * 1.4) * .55;
            double a = light + dark - light * dark;
            int c = a <= 0 ? 0 : (int) (255 * light * (1 - dark) / a);
            out[y * w + x] = (int) (255 * a) << 24 | c << 16 | c << 8 | c;
        }
        return out;
    }

    /** The outer side of a cape as a small picture, 22 x 36. */
    private static void cape(String key, LobbyPics.Px cape, float x, float y) {
        int k = Math.max(1, cape.w() / 64);
        boolean holes = com.krovex.client.features.Capes.seeThrough(cape.argb(), cape.w(), cape.h());      // the Fire Cape
        DeckGfx.image("so:cape|" + key, x, y, 22, 36, 0xFFFFFFFF, true, (cw, ch) -> {
            int[] out = new int[cw * ch];
            for (int cy = 0; cy < ch; cy++) for (int cx = 0; cx < cw; cx++) {
                int p = cape.argb()[(k + cy * 16 * k / ch) * cape.w() + k + cx * 10 * k / cw];
                out[cy * cw + cx] = holes && p >>> 24 < 128 ? 0 : 0xFF000000 | p;
            }
            return out;
        });
    }

    // ------------------------------------------------------------------ what friends see

    /** The switches under your name. */
    private void settings(float x, float y, float w) {
        List<String> detail = d.link != Link.OK ? DeckType.wrap(Style.L_SUB, d.linkDetail, w - 36) : List.of();
        float h = 8 * 50 + 60 + (detail.isEmpty() ? 0 : detail.size() * 17 + 20), ry = y + 8;
        sheet(x, y, w, h, 16);
        DeckHits.add("so:sbg", x, y, w, h, Cursor.ARROW, null);
        if (!detail.isEmpty()) {
            for (String s : detail) { DeckType.draw(Style.L_SUB, s, x + 18, ry + 13, TEXT_2); ry += 17; }
            divider(x + 14, ry + 12, w - 28);
            ry += 20;
        }
        setting(Switch.HIDDEN, "Appear offline", "Friends see you as offline. Messages and parties still work.", d.hidden, d.privacyKnown, x, ry, w);
        setting(Switch.SERVER, "Friends see my server", "Off: they only see that you are online", d.showServer, true, x, ry += 50, w);
        setting(Switch.WALK_IN, LobbyTogether.WALK_IN, LobbyTogether.WALK_IN_TIP, d.walkIn, true, x, ry += 50, w);
        setting(Switch.REQUESTS, "Take message requests", "Off: only friends can write to you", d.messageRequests, d.privacyKnown, x, ry += 50, w);
        setting(Switch.NOTIFY, "Tell me about friends and messages", "When they come online or write to you", d.notify, true, x, ry += 50, w);
        setting(Switch.CHAT, "Friend messages in the game chat", "Only you see these lines", d.chatLines, true, x, ry += 50, w);
        setting(Switch.HIGHLIGHT, "Mark friends in game", "In the player list and above their heads", d.highlight, true, x, ry += 50, w);
        ry += 50;
        float hv = hover("so:sblocked");
        if (hv > 0) DeckGfx.box(x + 8, ry, w - 16, 50, 11, DeckControls.solid(white(.07 * hv)), 0, 0);
        text(Style.L_ROW, "Blocked players", x + 18, ry + 17, w - 90, WHITE);
        text(Style.L_SUB, "They can't write to you, ask you or join your party", x + 18, ry + 35, w - 90, MUTED);
        DeckGfx.icon(I_NEXT, x + w - 36, ry + 17, 16, 2, DeckTheme.lerp(MUTED, WHITE, hv));
        DeckHits.add("so:sblocked", x + 8, ry, w - 16, 50, Cursor.HAND, () -> sheet = Sheet.BLOCKED);
        button("so:off", "Turn off Friends", null, x + 12, ry + 56, w - 24, 36, Look.GLASS, () -> {
            sheet = Sheet.NONE;
            ask("Turn off Friends?", "You go offline for your friends and get no messages or invites. Your friends list is kept.", "Turn off", false, () -> { open = null; act.set(Switch.FRIENDS, false); });
        });
    }

    private void setting(Switch s, String name, String tip, boolean on, boolean can, float x, float y, float w) { toggle("so:sw" + s, name, tip, on, can, x, y, w, () -> act.set(s, !on)); }

    /** A row with a switch, 50 high. {@code can} false = greyed out: the server has not told what is chosen. */
    static void toggle(String id, String name, String tip, boolean on, boolean can, float x, float y, float w, Runnable press) {
        float hv = can ? hover(id) : 0;
        if (hv > 0) DeckGfx.box(x + 8, y, w - 16, 50, 11, DeckControls.solid(white(.07 * hv)), 0, 0);
        if (!can) DeckGfx.pushAlpha(.45f);
        text(Style.L_ROW, name, x + 18, y + 17, w - 90, WHITE);
        text(Style.L_SUB, can ? tip : "Needs the Krovex server. It has not answered yet.", x + 18, y + 35, w - 90, MUTED);
        DeckControls.toggle(x + w - 58, y + 13, ease(id + "#on", on, 200));
        if (!can) DeckGfx.popAlpha();
        DeckHits.add(id, x + 8, y, w - 16, 50, can ? Cursor.HAND : Cursor.ARROW, can ? press : null);
    }

    /** The players you blocked, and the way to take it back. */
    private void blocked(float x, float y, float w, float maxH) {
        List<Privacy.Blocked> l = act.blocked();
        int n = l == null ? 0 : l.size();
        float row = 46, room = n == 0 ? 54 : Math.min(n * row, maxH - 62), h = 54 + room + 8;
        sheet(x, y, w, h, 16);
        DeckHits.add("so:sbg", x, y, w, h, Cursor.ARROW, null);
        arrow("so:sback", x, y + 28, () -> sheet = Sheet.SETTINGS);
        DeckType.draw(Style.L_HEAD, "Blocked players", x + 56, y + 28, WHITE);
        if (n == 0) {
            text(Style.L_SUB, l != null ? "Nobody is blocked." : d.link == Link.OK ? "One moment..." : "The Krovex server has not answered yet.", x + 20, y + 54 + 20, w - 40, TEXT_2);
            return;
        }
        float ry = blockedList.begin(x + 2, y + 54, w - 4, room);
        for (Privacy.Blocked b : l) {
            if (blockedList.sees(ry, row)) {
                float mid = ry + row / 2, bw = buttonW("Unblock", null);
                roundFace(act.skin(b.uuid()), b.name(), x + 38, mid, 32, 0, 0);
                text(Style.L_ROW, b.name(), x + 68, mid, w - 68 - bw - 34, WHITE);
                button("so:ub" + b.uuid(), "Unblock", null, x + w - 20 - bw, mid - 15, bw, 30, Look.GLASS, () -> { act.unblock(b.uuid()); toast("Unblocked " + b.name()); });
            }
            ry += row;
        }
        blockedList.end(n * row);
    }

    // ------------------------------------------------------------------ parts

    /** A rounded head; the first letter while the skin is not there. {@code online} = the green dot in its corner. */
    static void face(SkinTextures skin, String name, float x, float y, float size, boolean online) {
        if (!DeckHeads.draw(skin, x, y, size)) {
            tile(x, y, size, size * .2f);
            DeckType.drawCentre(size > 60 ? Style.L_NUM : Style.L_ROW, name.isEmpty() ? "?" : name.substring(0, 1).toUpperCase(Locale.ROOT), x + size / 2, y + size / 2, TEXT_2);
        }
        if (!online) return;
        DeckGfx.box(x + size - 8, y + size - 8, 12, 12, 6, DeckControls.solid(0xFF10131F), 0, 0);
        DeckGfx.box(x + size - 6, y + size - 6, 8, 8, 4, DeckControls.solid(GREEN), 0, 0);
    }

    /** The accent, light enough to read as text on the dark glass. */
    static int accentText() { return DeckTheme.lerp(accent(), WHITE, .35f); }

    /** "just now", "5 minutes ago". */
    static String ago(long ms) {
        long m = ms / 60_000;
        if (m < 1) return "just now";
        if (m < 60) return m + (m == 1 ? " minute ago" : " minutes ago");
        long h = m / 60;
        if (h < 24) return h + (h == 1 ? " hour ago" : " hours ago");
        long d = h / 24;
        return d + (d == 1 ? " day ago" : " days ago");
    }

    /** "now", "5m", "2h", "3d". */
    static String age(long ms) {
        long m = ms / 60_000;
        return m < 1 ? "now" : m < 60 ? m + "m" : m < 1440 ? m / 60 + "h" : m / 1440 + "d";
    }
}
