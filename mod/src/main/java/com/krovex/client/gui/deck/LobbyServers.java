package com.krovex.client.gui.deck;

import com.krovex.client.features.FriendChat;
import com.krovex.client.features.Friends;
import com.krovex.client.features.ServerNotes;
import com.krovex.client.features.StreamerMode;
import com.krovex.client.gui.DragRows;
import com.krovex.client.gui.ServerMessage;
import com.krovex.client.gui.deck.DeckHits.Cursor;
import com.krovex.client.gui.deck.DeckType.Style;
import com.krovex.client.gui.deck.LobbyGames.Server;
import com.krovex.client.gui.deck.LobbyGames.State;
import com.krovex.client.gui.kx.Kx;
import com.krovex.client.gui.kx.screens.KxProxyScreen;
import com.krovex.client.lobby.LobbyStage;
import com.krovex.client.proxy.ProxyStore;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.input.CharInput;
import net.minecraft.client.input.KeyInput;
import net.minecraft.client.network.ServerInfo;
import net.minecraft.client.realms.gui.screen.RealmsMainScreen;
import net.minecraft.component.type.ProfileComponent;
import net.minecraft.entity.player.SkinTextures;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** All servers: search, favourites, the ones friends play on, worlds on this network, Realms; add, edit, move, delete; the chosen one and the friends who are online on the right. */
final class LobbyServers implements LobbyPage {
    /** A friend who is online. {@code where} = as it may be shown, {@code address} = "" when their game cannot be joined. */
    record Online(String uuid, String name, String where, String address, SkinTextures skin) {}

    private static final String[] FILTERS = {"All", "Favourites", "Friends"};
    private static final int FAVOURITES = 1, FRIENDS = 2;
    private static final int ENTER = 257, PAD_ENTER = 335, DELETE = 261, F5 = 294;
    private static final float CARD_H = 112, REALMS_H = 56, FACE_ROW = 50;
    /** {@code SAID} = a server's words where it picked no colour. */
    private static final int FAINT = 0xFF6B7080, SAID = 0xFFC3C6D2;
    /** The narrowest card, and how wide a message is in Minecraft's own list (font pixels). */
    private static final int CARD_W = 380, FULL = 267;
    private static final String I_SHIELD = "M12 3l8 4v6c0 4-3.5 7-8 8c-4.5-1-8-4-8-8V7z", I_NOTE = "M6 3h9l4 4v14H6zM9 12h7M9 16h7", I_NETWORK = "M9 4h6v5H9zM4 15h6v5H4zM14 15h6v5h-6zM12 9v3M7 15v-3h10v3";

    private final DeckLine search = new DeckLine(64);
    private final LobbyTiles cards = new LobbyTiles();
    private final LobbyKit.Scroll friendScroll = new LobbyKit.Scroll();
    /** How high the chosen server's panel is; it differs with what the server says. */
    private final DeckAnim.Smooth infoH = new DeckAnim.Smooth(0);
    private int filter;
    private boolean searching;
    LobbyServerForm form;

    /** The cards on the page now, in drawing order, and their ids. */
    private List<Server> visible = List.of();
    private List<String> ids = List.of();
    /** Minecraft's entries behind the first cards, those on the player's list: a card is made anew with every ping, its entry stays. */
    private List<ServerInfo> infos = List.of();
    private Map<ServerInfo, String> idOf = new IdentityHashMap<>();
    private Map<String, List<Online>> playing = Map.of();

    /** Moving cards by hand, and the part of the screen the list has. */
    private final DragRows<ServerInfo> drag = new DragRows<>();
    private float listY, listH;
    /** Screen pixels per pixel of Minecraft's font in every message on the page. */
    private int letters = 1;

    @Override public LobbyStage.View view() { return LobbyStage.View.PAGE; }
    @Override public boolean bar() { return true; }

    @Override public void show(boolean on) {
        form = null;
        searching = false;
        drag.cancel();
        if (on) { search.set(""); cards.scroll.top(); }
        else LobbyGames.stopLan();
    }

    @Override public void draw(LobbyKit.Frame f) {
        LobbyGames.lookForLan();
        if (Friends.on()) Friends.pageOpen();
        draw(f, Friends.on() ? online() : null);
    }

    /** {@code online} = the friends who are online, null = Friends is switched off. */
    void draw(LobbyKit.Frame f, List<Online> online) {
        Map<String, List<Online>> at = new HashMap<>();
        if (online != null) for (Online o : online) if (!o.address().isEmpty()) at.computeIfAbsent(ServerNotes.key(o.address()), k -> new ArrayList<>()).add(o);
        playing = at;
        collect();
        LobbyKit.panel(f.mainX(), f.mainY(), f.mainW(), f.mainH());
        head(f, at);
        list(f, at);
        float info = info(f);
        friends(f.sideX(), f.sideY() + info, f.sideW(), f.sideH() - info, online);
        if (form != null) form.draw(f.mainX(), f.mainY(), f.mainW(), f.mainH());
    }

    // ------------------------------------------------------------------ which cards

    private void collect() {
        String q = search.text().trim().toLowerCase(Locale.ROOT);
        name();
        List<Server> out = new ArrayList<>();
        List<ServerInfo> mine = new ArrayList<>();
        List<String> names = new ArrayList<>();
        for (Server s : LobbyGames.servers()) {
            ServerInfo e = LobbyGames.entry(s);
            if (e == null || !matches(s, q) || filter == FAVOURITES && !s.favourite() || filter == FRIENDS && !playing.containsKey(ServerNotes.key(s.address()))) continue;
            out.add(s);
            mine.add(e);
            names.add(idOf.get(e));
        }
        if (filter == 0) for (Server s : LobbyGames.lan()) {
            if (!matches(s, q)) continue;
            String id = base(s);
            while (names.contains(id)) id += "+";
            out.add(s);
            names.add(id);
        }
        visible = out;
        infos = mine;
        ids = names;
        String on = null;                                              // two equal entries: the one that was chosen stays it
        for (int i = 0; i < out.size(); i++) if (LobbyPlay.picked(out.get(i)) && (on == null || names.get(i).equals(cards.chosen))) on = names.get(i);
        if (on != null) cards.chosen = on;
    }

    private static String base(Server s) { return "sv:" + s.address() + "|" + s.name(); }

    /** Every server's id. The same server may be on the list twice: each keeps its own id when they change places. */
    private void name() {
        Map<ServerInfo, String> was = idOf;
        Set<String> used = new HashSet<>();
        idOf = new IdentityHashMap<>();
        for (Server s : LobbyGames.servers()) {
            ServerInfo e = LobbyGames.entry(s);
            String id = was.get(e);
            if (id != null && id.startsWith(base(s)) && used.add(id)) idOf.put(e, id);
        }
        for (Server s : LobbyGames.servers()) {
            ServerInfo e = LobbyGames.entry(s);
            if (idOf.containsKey(e)) continue;
            String id = base(s);
            while (!used.add(id)) id += "+";
            idOf.put(e, id);
        }
    }

    private static boolean matches(Server s, String q) {
        if (q.isEmpty() || s.name().toLowerCase(Locale.ROOT).contains(q)) return true;
        if (!StreamerMode.hidesAddresses() && s.address().toLowerCase(Locale.ROOT).contains(q)) return true;
        for (String line : s.motd()) if (line.toLowerCase(Locale.ROOT).contains(q)) return true;
        return false;
    }

    private Server chosen() {
        int i = ids.indexOf(cards.chosen);
        return i < 0 ? null : visible.get(i);
    }

    private void pick(int i) {
        cards.choose(ids.get(i));
        LobbyPlay.pick(visible.get(i));
    }

    // ------------------------------------------------------------------ moving servers

    /** The shown server {@code by} places further on, or null when this one may not go there: favourites stay on top. */
    private ServerInfo beside(ServerInfo e, int by) {
        int i = infos.indexOf(e), to = i + by;
        return i < 0 || to < 0 || to >= infos.size() || visible.get(i).favourite() != visible.get(to).favourite() ? null : infos.get(to);
    }

    private void move(ServerInfo e, int by) {
        ServerInfo b = beside(e, by);
        if (b == null) return;
        LobbyGames.put(e, b, by > 0);
        collect();                                                 // a second key may come before the next frame
    }

    /** Shift and an arrow key move the chosen card: one place left or right, a whole row up or down. True when it was one. */
    private boolean shift(int key) {
        int i = ids.indexOf(cards.chosen), cols = cards.cols;
        int by = switch (key) { case 263 -> -1; case 262 -> 1; case 265 -> -cols; case 264 -> cols; default -> 0; };
        if (by == 0 || i < 0 || i >= infos.size()) return false;
        ServerInfo e = infos.get(i);
        int to = i + by;                                           // no card right there: the nearest one it may go to in that row
        while (to != i && beside(e, to - i) == null) to -= Integer.signum(by);
        if (to == i || key >= 264 && to / cols == i / cols) return true;
        move(e, to - i);
        cards.choose(idOf.get(e));
        return true;
    }

    /** While the button holds a card: it follows the mouse, and near the edge the list scrolls. */
    private void hold() {
        if (drag.held() == null) return;
        float my = DeckGfx.mouseY(), dt = DeckGfx.dtMs() / 1000;
        drag.move(DeckGfx.mouseX(), my, listY, listY + listH - CARD_H);
        if (drag.lifted()) {
            cards.once();                                          // a drag is no half of a double click
            cards.scroll.by(drag.edge(my, listY, listY + listH) * dt);
        }
        if (drag.lost(Kx.leftDown(), dt)) release();
    }

    /** Lets the held card go: it lands in the free place, or was only clicked. */
    @Override public void release() {
        ServerInfo e = drag.held();
        if (e == null) return;
        drag.move(DeckGfx.mouseX(), DeckGfx.mouseY(), listY, listY + listH - CARD_H);
        boolean click = !drag.lifted();
        DragRows.Move<ServerInfo> m = drag.drop();
        if (m != null) LobbyGames.put(m.row(), m.beside(), m.after());
        int at = infos.indexOf(e);
        if (click && at >= 0) click(at);
    }

    private void click(int i) {
        boolean twice = cards.twice(ids.get(i));
        pick(i);
        if (twice) LobbyGames.join(visible.get(i));
    }

    @Override public boolean dragging() { return drag.lifted(); }

    // ------------------------------------------------------------------ the head of the panel

    private void head(LobbyKit.Frame f, Map<String, List<Online>> at) {
        float x = f.mainX(), y = f.mainY(), r = x + f.mainW() - LobbyTiles.PAD;
        float titleEnd = LobbyKit.title("sv-back", "Servers", x + 26, y + 36, () -> { if (!back()) LobbyShell.get().go(LobbyShell.PLAY); });
        float addW = LobbyKit.buttonW("Add server", LobbyKit.I_PLUS), dirW = LobbyKit.buttonW("Direct connect", null);
        LobbyKit.button("sv-add", "Add server", LobbyKit.I_PLUS, r - addW, y + 18, addW, 36, LobbyKit.Look.PRIMARY, this::add);
        LobbyKit.button("sv-direct", "Direct connect", null, r - addW - 10 - dirW, y + 18, dirW, 36, LobbyKit.Look.GLASS, () -> form = LobbyServerForm.direct(() -> form = null));
        float sx = titleEnd + 24;
        LobbyKit.field("sv-search", search, "Search servers", LobbyKit.I_SEARCH, sx, y + 18, Math.min(320, r - addW - dirW - 34 - sx), 36, form == null && (searching || !search.text().isEmpty()), () -> searching = true);

        int favs = 0, withFriends = 0;
        for (Server s : LobbyGames.servers()) {
            if (s.favourite()) favs++;
            if (at.containsKey(ServerNotes.key(s.address()))) withFriends++;
        }
        LobbyKit.pills("sv-filter", FILTERS, new int[] {LobbyGames.servers().size(), favs, withFriends}, filter, x + LobbyTiles.PAD, y + 70, 28, i -> { filter = i; cards.scroll.top(); });
        LobbyKit.icon("sv-refresh", LobbyKit.I_REFRESH, r - 15, y + 84, 32, "Refresh", false, 0, LobbyGames::again);
        boolean proxy = ProxyStore.isOn();
        LobbyKit.icon("sv-proxy", I_SHIELD, r - 51, y + 84, 32, proxy ? "Proxy: on" : "Proxy: off", proxy, 0, () -> LobbyGames.open(new KxProxyScreen(LobbyGames.home())));
    }

    /** The form for a new server; one that is open already keeps what was typed. */
    void add() { if (form == null) form = LobbyServerForm.add(() -> form = null); }

    // ------------------------------------------------------------------ the cards

    private void list(LobbyKit.Frame f, Map<String, List<Online>> at) {
        float x = f.mainX() + LobbyTiles.PAD, w = f.mainW() - 2 * LobbyTiles.PAD, y = f.mainY() + 110, h = f.mainY() + f.mainH() - y - 1;
        boolean plain = filter == 0 && search.text().isBlank();
        float top = cards.scroll.begin(x - 8, y, w + 20, h), cy = top + 2;
        if (plain) {
            realms(x, cy, w);
            cy += REALMS_H + LobbyTiles.GAP;
        }
        cards.cols = Math.max(1, (int) ((w + LobbyTiles.GAP) / (CARD_W + LobbyTiles.GAP)));
        float cw = (w - (cards.cols - 1) * LobbyTiles.GAP) / cards.cols;
        letters = letters(cw - 28);
        int onList = infos.size();
        listY = y;
        listH = h;
        drag.frame(infos, i -> visible.get(i).favourite() ? 0 : 1, cards.cols, cw + LobbyTiles.GAP, CARD_H + LobbyTiles.GAP, x, cy, DeckGfx.dtMs() / 1000, !DeckAnim.reduced());
        hold();
        if (drag.lifted()) DeckGfx.ring(drag.slotX(), drag.slotY(), cw, CARD_H, 14, LobbyKit.accent(.6));      // here it would land
        ServerInfo hand = drag.top();                              // the one in the hand is drawn last
        for (int i = 0; i < visible.size(); i++) {
            boolean lan = i >= onList;
            int k = lan ? i - onList : i, col = k % cards.cols;
            if (lan && k == 0) {
                if (onList > 0) cy += CARD_H + LobbyTiles.GAP + 6;
                LobbyKit.text(Style.L_SUB_B, "On your network", x + 2, cy + 8, LobbyKit.TEXT_2);
                cy += 26;
            } else if (k > 0 && col == 0) cy += CARD_H + LobbyTiles.GAP;
            if (ids.get(i).equals(cards.chosen)) cards.follow(top, cy, CARD_H, x, y, h);
            float px = lan ? x + col * (cw + LobbyTiles.GAP) : drag.x(infos.get(i)), py = lan ? cy : drag.y(infos.get(i));
            if (!lan && infos.get(i) == hand || !cards.scroll.sees(py - 20, CARD_H + 40)) continue;
            LobbyTiles.pushEnter(f.age(), i);
            card(i, px, py, cw, at.getOrDefault(ServerNotes.key(visible.get(i).address()), List.of()));
            DeckGfx.popAlpha();
        }
        int up = hand == null ? -1 : infos.indexOf(hand);
        if (up >= 0) lifted(up, drag.x(hand), drag.y(hand), cw, at.getOrDefault(ServerNotes.key(visible.get(up).address()), List.of()));
        if (!visible.isEmpty()) cy += CARD_H;
        else if (LobbyGames.serversLoaded) empty(x + w / 2, Math.max(cy + 110, y + h * .46f), w);
        cards.scroll.end(cy - top + 18);
    }

    /** The card in the hand, above the others: solid, so they do not shine through, with a shadow and the accent line. */
    private void lifted(int i, float x, float y, float w, List<Online> here) {
        DeckGfx.pushAlpha(drag.lift());
        LobbyKit.sheet(x, y, w, CARD_H, 14);
        DeckGfx.popAlpha();
        card(i, x, y, w, here);
        DeckGfx.pushAlpha(drag.lift());
        DeckGfx.ring(x, y, w, CARD_H, 14, LobbyKit.accent());
        DeckGfx.popAlpha();
        if (drag.lifted() && drag.nearest() < infos.size() && visible.get(drag.nearest()).favourite() != visible.get(i).favourite())
            LobbyKit.tip("Favourites stay on top", x + w / 2, y + CARD_H);
    }

    private void empty(float cx, float cy, float w) {
        if (!search.text().isBlank()) LobbyKit.empty(LobbyKit.I_SEARCH, "Nothing found", "No server matches \"" + search.text().trim() + "\".", cx, cy, Math.min(340, w));
        else if (filter == FAVOURITES) LobbyKit.empty(LobbyKit.I_STAR, "No favourites yet", "Press the star on a server to keep it on top.", cx, cy, Math.min(340, w));
        else if (filter == FRIENDS) LobbyKit.empty(LobbyKit.I_PEOPLE, "No friends here now", "Servers from your list show up here while a friend plays on them.", cx, cy, Math.min(340, w));
        else {
            LobbyKit.empty(LobbyKit.I_GLOBE, "No servers yet", "Add one and it shows up here.", cx, cy, Math.min(340, w));
            float bw = LobbyKit.buttonW("Add server", LobbyKit.I_PLUS);
            LobbyKit.button("sv-add2", "Add server", LobbyKit.I_PLUS, cx - bw / 2, cy + 56, bw, 36, LobbyKit.Look.PRIMARY, this::add);
        }
    }

    private static void realms(float x, float y, float w) {
        LobbyKit.card(x, y, w, REALMS_H, 14, 0, false);
        LobbyKit.tile(x + 11, y + 11, 34, 10);
        DeckGfx.icon(LobbyKit.I_WORLD, x + 19, y + 19, 18, 1.8f, LobbyKit.WHITE);
        float bw = LobbyKit.buttonW("Open Realms", null);
        LobbyKit.text(Style.L_ROW, "Minecraft Realms", x + 58, y + 20, LobbyKit.WHITE);
        LobbyKit.text(Style.L_SUB, "Your own servers and the ones you were invited to", x + 58, y + 38, w - 58 - bw - 26, LobbyKit.MUTED);
        LobbyKit.button("sv-realms", "Open Realms", null, x + w - bw - 11, y + 11, bw, 34, LobbyKit.Look.GLASS, () -> LobbyGames.open(new RealmsMainScreen(LobbyGames.home())));
    }

    private void card(int i, float x, float y, float w, List<Online> here) {
        Server s = visible.get(i);
        LobbyGames.Detail d = LobbyGames.detail(s);
        String id = ids.get(i), more = id + "#more", star = id + "#star", note = id + "#note";
        boolean over = DeckHits.isTop(id) || DeckHits.isTop(more) || DeckHits.isTop(star) || DeckHits.isTop(note);
        float hv = LobbyKit.ease(id + "#in", over, 150);
        boolean live = s.state() == State.ONLINE;
        String key = "srv|" + d.iconKey();
        int rgb = s.icon() == null ? -1 : LobbyTiles.colour(key, () -> LobbyPics.png(s.icon()));
        LobbyTiles.card(x, y, w, CARD_H, s.state() == State.OFFLINE ? -1 : rgb, hv, id.equals(cards.chosen));
        ServerInfo e = d.lan() ? null : infos.get(i);
        DeckHits.add(id, x, y, w, CARD_H, Cursor.HAND, () -> {
            if (e != null) { drag.press(e, DeckGfx.mouseX(), DeckGfx.mouseY()); return; }      // chosen or dragged: release() knows
            int at = ids.indexOf(id);
            if (at >= 0) click(at);
        });

        if (s.state() == State.OFFLINE) DeckGfx.pushAlpha(.55f);
        if (s.icon() == null || !LobbyPics.draw(key, () -> LobbyPics.png(s.icon()), x + 14, y + 13, 48, 48, 11)) {
            LobbyKit.tile(x + 14, y + 13, 48, 11);
            DeckGfx.icon(d.lan() ? I_NETWORK : LobbyKit.I_GLOBE, x + 26, y + 25, 24, 1.7f, LobbyKit.WHITE);
        }
        if (s.state() == State.OFFLINE) DeckGfx.popAlpha();

        // the small buttons in the corner
        float bx = x + w - 21, by = y + 25;
        LobbyKit.icon(more, LobbyKit.I_MORE, bx, by, 28, null, false, 0, () -> LobbyKit.menu(x + w - 6, y + 42, menu(s)));
        bx -= 27;
        if (!d.lan() && (s.favourite() || hv > .02f)) {
            star(star, bx, by, s.favourite(), s.favourite() ? 1 : hv, () -> LobbyGames.favourite(s));
            bx -= 27;
        }
        if (!d.lan() && ServerNotes.has(s.address())) {
            LobbyKit.icon(note, I_NOTE, bx, by, 28, ServerNotes.get(s.address()), false, 0, () -> note(s));
            bx -= 27;
        }

        float tx = x + 74;
        LobbyKit.text(Style.L_ROW, s.name(), tx, y + 25, bx + 12 - tx, LobbyKit.WHITE);
        float faces = here.isEmpty() ? 0 : faces(id, here, x + w - 14, y + 47);
        LobbyKit.dot(tx + 4, y + 47, switch (s.state()) {
            case ONLINE -> !d.version().isEmpty() || s.ping() >= 250 ? LobbyKit.AMBER : LobbyKit.GREEN;
            case OFFLINE -> FAINT;
            default -> LobbyKit.white(DeckAnim.reduced() ? .4 : .45 + .25 * Math.sin(System.nanoTime() / 2.2e8));
        });
        LobbyKit.text(Style.L_SUB, status(s, d), tx + 14, y + 47, w - 74 - 28 - faces, live ? LobbyKit.TEXT_2 : LobbyKit.MUTED);

        float room = w - 28;
        if (live && d.says() != null) {
            DeckGfx.box(x + 7, y + 68, w - 14, CARD_H - 75, 9, DeckControls.solid(0x4D000000), 0, 0);      // servers pick their colours for a dark list
            DeckGfx.clip(x + 14, y + 68, room, CARD_H - 75);
            message(d.says(), letters, x + 14, y + 86.5f, room);
            DeckGfx.unclip();
        } else LobbyKit.text(Style.L_SUB, d.lan() ? "Someone opened this world to your network" : StreamerMode.address(s.address()), x + 14, y + 86.5f, room, FAINT);
    }

    private static String status(Server s, LobbyGames.Detail d) {
        if (d.lan()) return "LAN world";
        return switch (s.state()) {
            case ONLINE -> {
                String n = s.max() == 0 && s.players() == 0 ? "Online" : String.format(Locale.ROOT, "%,d online", s.players());
                yield !d.version().isEmpty() ? n + " \u00b7 needs " + d.version() : s.ping() < 0 ? n : n + " \u00b7 " + s.ping() + " ms";
            }
            case OFFLINE -> "Can't reach it right now";
            default -> "Looking it up...";
        };
    }

    /** Whole ones, so the letters stay sharp, and few enough that a message keeps its lines in this much room. */
    private static int letters(float room) {
        float px = DeckGfx.s();
        int k = Math.max(1, Math.round(1.22f * px));
        while (k > 1 && FULL * k > room * px) k--;
        return k;
    }

    /** What the server says, as Minecraft shows it, {@code k} screen pixels per font pixel, its middle at {@code cy}. */
    private static void message(ServerMessage says, int k, float x, float cy, float room) {
        float px = DeckGfx.s();
        ServerMessage m = says.within((int) (room * px / k));
        words(m, k, x, cy - m.height() * k / px / 2);
    }

    private static void words(ServerMessage m, int k, float x, float y) {
        if (DeckGfx.ctx() == null || DeckGfx.alpha() < .02f) return;
        m.draw(DeckGfx.ctx(), Math.round(DeckGfx.physX(x)), Math.round(DeckGfx.physY(y)), k, DeckTheme.a(SAID, DeckGfx.alpha()));
    }

    private static void star(String id, float cx, float cy, boolean on, float show, Runnable press) {
        float hv = LobbyKit.hover(id);
        if (hv > 0) DeckGfx.box(cx - 14, cy - 14, 28, 28, 9, DeckControls.solid(LobbyKit.white(.11 * hv)), 0, 0);
        if (on) DeckGfx.iconFilled(LobbyKit.I_STAR, cx - 7.5f, cy - 7.5f, 15, LobbyKit.AMBER);
        else DeckGfx.icon(LobbyKit.I_STAR, cx - 7.5f, cy - 7.5f, 15, 1.9f, DeckTheme.a(0xE2E4EC, show));
        DeckHits.add(id, cx - 14, cy - 14, 28, 28, Cursor.HAND, press);
        if (DeckHits.isTop(id)) LobbyKit.tip(on ? "Remove from favourites" : "Add to favourites", cx, cy + 14);
    }

    /** Up to three friends who play there, from the right; returns the room they take. */
    private static float faces(String id, List<Online> here, float right, float cy) {
        int n = Math.min(3, here.size());
        float x = right - 18 - (n - 1) * 13, w = right - x;
        for (int i = n - 1; i >= 0; i--) face(here.get(i).skin(), x + i * 13, cy - 9, 18);
        String hit = id + "#faces";
        DeckHits.add(hit, x, cy - 10, w, 20, Cursor.ARROW, null);
        if (DeckHits.isTop(hit)) {
            StringBuilder b = new StringBuilder(here.get(0).name());
            for (int i = 1; i < n; i++) b.append(i == n - 1 && here.size() <= 3 ? " and " : ", ").append(here.get(i).name());
            if (here.size() > 3) b.append(" and ").append(here.size() - 3).append(" more");
            LobbyKit.tip(b + (here.size() == 1 ? " plays here" : " play here"), x + w / 2, cy + 10);
        }
        return w + 8;
    }

    private static void face(SkinTextures skin, float x, float y, float size) {
        if (DeckHeads.draw(skin, x, y, size)) return;
        LobbyKit.tile(x, y, size, size * .28f);
        DeckGfx.icon(LobbyKit.I_PERSON, x + size * .25f, y + size * .25f, size * .5f, 1.9f, LobbyKit.WHITE);
    }

    // ------------------------------------------------------------------ the three dots

    private List<LobbyKit.Entry> menu(Server s) {
        List<LobbyKit.Entry> m = new ArrayList<>();
        m.add(new LobbyKit.Entry("Join", LobbyKit.I_PLAY, false, () -> LobbyGames.join(s)));
        boolean lan = LobbyGames.detail(s).lan();
        if (!lan) m.add(new LobbyKit.Entry("Edit", LobbyKit.I_EDIT, false, () -> edit(s)));
        m.add(new LobbyKit.Entry("Copy address", LobbyKit.I_COPY, false, () -> {
            MinecraftClient.getInstance().keyboard.setClipboard(s.address());
            LobbyKit.toast("Address copied");
        }));
        if (lan) return m;
        m.add(new LobbyKit.Entry(ServerNotes.has(s.address()) ? "Edit note" : "Add a note", I_NOTE, false, () -> note(s)));
        ServerInfo e = LobbyGames.entry(s);
        if (beside(e, -1) != null) m.add(new LobbyKit.Entry("Move up", "M12 19V5M6 11l6-6 6 6", false, () -> move(e, -1)));
        if (beside(e, 1) != null) m.add(new LobbyKit.Entry("Move down", "M12 5v14M6 13l6 6 6-6", false, () -> move(e, 1)));
        m.add(new LobbyKit.Entry("Delete", LobbyKit.I_TRASH, true, () -> delete(s)));
        return m;
    }

    private void edit(Server s) {
        ServerInfo e = LobbyGames.entry(s);
        if (e != null) form = LobbyServerForm.edit(e, () -> form = null);
    }

    private static void note(Server s) {
        MinecraftClient.getInstance().send(() -> DeckServerNoteScreen.open(s.address(), s.name()));
    }

    private void delete(Server s) {
        if (LobbyGames.detail(s).lan()) return;
        LobbyKit.ask("Delete this server?", s.name() + " goes off your list. You can add it again later.", "Delete", true, () -> LobbyGames.delete(s));
    }

    // ------------------------------------------------------------------ the chosen server (right column)

    /** Its name, its whole message and what one wants to know before joining; returns the room it takes, 0 = nothing chosen. */
    private float info(LobbyKit.Frame f) {
        Server s = chosen();
        if (s == null) { infoH.snap(0); return 0; }
        LobbyGames.Detail d = LobbyGames.detail(s);
        float x = f.sideX(), y = f.sideY(), w = f.sideW(), ix = x + 20, iw = w - 40, px = DeckGfx.s();
        boolean live = s.state() == State.ONLINE;
        int k = letters;
        ServerMessage says = live && d.says() != null ? d.says().within((int) (iw * px / k)) : null;
        float sayH = says == null ? 0 : says.height() * k / px + 18;
        List<String[]> facts = new ArrayList<>();
        if (!d.lan()) facts.add(new String[] {"Address", StreamerMode.address(s.address())});
        if (live && s.max() > 0) facts.add(new String[] {"Players", String.format(Locale.ROOT, "%,d of %,d", s.players(), s.max())});
        if (live && !d.version().isEmpty()) facts.add(new String[] {"Made for", d.version()});
        if (!d.lan()) facts.add(new String[] {"Last played", s.lastPlayed() > 0 ? LobbySaves.ago(System.currentTimeMillis() - s.lastPlayed()) : "Never"});
        float full = 84 + sayH + facts.size() * 24 + (d.lan() ? 4 : 58);
        if (infoH.value == 0) infoH.snap(full);
        float h = infoH.to(full, 220);

        LobbyKit.panel(x, y, w, h);
        DeckGfx.clip(x, y, w, h);
        DeckHits.pushClip(x, y, w, h);
        String key = "srv|" + d.iconKey();
        if (s.icon() == null || !LobbyPics.draw(key, () -> LobbyPics.png(s.icon()), ix, y + 20, 46, 46, 11)) {
            LobbyKit.tile(ix, y + 20, 46, 11);
            DeckGfx.icon(d.lan() ? I_NETWORK : LobbyKit.I_GLOBE, ix + 11, y + 31, 24, 1.7f, LobbyKit.WHITE);
        }
        LobbyKit.text(Style.L_HEAD, s.name(), ix + 58, y + 33, iw - 58, LobbyKit.WHITE);
        LobbyKit.text(Style.L_SUB, d.lan() ? "A world on your network" : live ? s.ping() < 0 ? "Online" : "Online \u00b7 " + s.ping() + " ms" : status(s, d), ix + 58, y + 54, iw - 58, LobbyKit.MUTED);
        float cy = y + 84;
        if (says != null) {
            words(says, k, ix, cy);
            cy += sayH;
        }
        for (String[] fact : facts) {
            float lw = LobbyKit.text(Style.L_SUB, fact[0], ix, cy + 6, iw, LobbyKit.MUTED);
            DeckType.drawRight(Style.L_SUB_B, LobbyKit.fit(Style.L_SUB_B, fact[1], iw - lw - 14), ix + iw, cy + 6, LobbyKit.WHITE);
            cy += 24;
        }
        if (!d.lan()) {
            float bw = (iw - 8) / 2;
            LobbyKit.button("sv-edit", "Edit", LobbyKit.I_EDIT, ix, cy + 6, bw, 34, LobbyKit.Look.GLASS, form != null ? null : () -> edit(s));      // an open form keeps what was typed
            LobbyKit.button("sv-note", ServerNotes.has(s.address()) ? "Your note" : "Add note", I_NOTE, ix + bw + 8, cy + 6, bw, 34, LobbyKit.Look.GLASS, form != null ? null : () -> note(s));
        }
        DeckHits.popClip();
        DeckGfx.unclip();
        return h + LobbyKit.GAP;
    }

    // ------------------------------------------------------------------ friends (right column)

    private void friends(float x, float y, float w, float h, List<Online> online) {
        LobbyKit.panel(x, y, w, h);
        LobbyKit.text(Style.L_HEAD, "Friends online", x + 20, y + 30, LobbyKit.WHITE);
        if (online == null || online.isEmpty()) {
            boolean off = online == null;
            float cy = y + h / 2 + (off ? -10 : 6);
            LobbyKit.empty(LobbyKit.I_PEOPLE, off ? "Friends is off" : "No friends online", off ? "Turn it on to see where your friends play." : "They show up here when they are online.", x + w / 2, cy, w - 60);
            if (off) {
                float bw = LobbyKit.buttonW("Open Social", null);
                LobbyKit.button("sv-social", "Open Social", null, x + (w - bw) / 2, cy + 58, bw, 34, LobbyKit.Look.GLASS, () -> LobbyShell.get().go(LobbyShell.SOCIAL));
            }
            return;
        }
        LobbyKit.badge(online.size(), x + 20 + DeckType.width(Style.L_HEAD, "Friends online") + 18, y + 30);
        float top = friendScroll.begin(x + 8, y + 52, w - 16, h - 60), ry = top;
        for (Online o : online) {
            if (friendScroll.sees(ry, FACE_ROW)) friend(o, x + 8, ry, w - 16);
            ry += FACE_ROW;
        }
        friendScroll.end(ry - top);
    }

    private static void friend(Online o, float x, float y, float w) {
        String id = "sv-fr:" + o.uuid();
        face(o.skin(), x + 12, y + 8, 34);
        LobbyKit.dot(x + 44, y + 40, LobbyKit.GREEN);
        float right = x + w - 12;
        if (o.address().isEmpty()) {
            LobbyKit.icon(id, LobbyKit.I_CHAT, right - 15, y + 25, 32, "Message", false, 0, () -> LobbyShell.get().message(uuid(o.uuid())));
            right -= 40;
        } else {
            float bw = LobbyKit.buttonW("Join", null);
            LobbyKit.button(id, "Join", null, right - bw, y + 10, bw, 30, LobbyKit.Look.GLASS, () -> FriendChat.askJoin(o.address(), o.name(), false));
            right -= bw + 8;
        }
        LobbyKit.text(Style.L_ROW, o.name(), x + 58, y + 17, right - x - 58, LobbyKit.WHITE);
        LobbyKit.text(Style.L_SUB, o.where(), x + 58, y + 35, right - x - 58, LobbyKit.MUTED);
    }

    private static UUID uuid(String plain) {
        return UUID.fromString(plain.contains("-") ? plain : plain.replaceFirst("(\\w{8})(\\w{4})(\\w{4})(\\w{4})(\\w{12})", "$1-$2-$3-$4-$5"));
    }

    private static List<Online> online() {
        List<Online> on = new ArrayList<>(), rest = new ArrayList<>();
        for (Friends.Friend f : Friends.friends()) {
            if (!f.online() || !f.mutual()) continue;
            String at = FriendChat.joinable(f.server()) ? f.server() : "";
            SkinTextures skin = null;
            try { skin = MinecraftClient.getInstance().getPlayerSkinCache().get(ProfileComponent.ofDynamic(uuid(f.uuid()))).getTextures(); }
            catch (IllegalArgumentException ignored) { }                // a damaged id: the plain figure
            String where = f.server().isEmpty() ? "In the menus" : StreamerMode.friend(f.server());
            (at.isEmpty() ? rest : on).add(new Online(f.uuid(), f.name(), where, at, skin));
        }
        on.addAll(rest);
        return on;
    }

    // ------------------------------------------------------------------ keys

    @Override public boolean key(KeyInput in) {
        if (drag.lifted()) return true;
        if (form != null) {
            if (in.key() == 256) return false;                         // Escape comes in through back()
            form.key(in);
            return true;
        }
        if (LobbyKit.blocked()) return false;
        if (in.hasShift() && shift(in.key())) return true;
        int to = cards.arrow(in.key(), ids);
        if (to >= 0) { pick(to); return true; }
        Server s = chosen();
        if (in.key() == ENTER || in.key() == PAD_ENTER) {
            if (s != null) LobbyGames.join(s);
            return s != null;
        }
        if (in.key() == DELETE && !typing()) {                         // not while somebody searches
            if (s != null) delete(s);
            return s != null;
        }
        if (in.key() == F5) { LobbyGames.again(); return true; }
        return typed(() -> search.key(in));
    }

    @Override public boolean typing() { return form != null || searching || !search.text().isEmpty(); }

    @Override public boolean chr(CharInput in) {
        if (drag.lifted()) return true;
        if (form != null) { form.type(in.asString()); return true; }
        if (LobbyKit.blocked()) return false;
        typed(() -> { search.type(in.asString()); return true; });
        return true;
    }

    private boolean typed(java.util.function.BooleanSupplier edit) {
        String was = search.text();
        boolean used = edit.getAsBoolean();
        if (!was.equals(search.text())) cards.scroll.top();
        return used;
    }

    @Override public boolean wheel(float mx, float my, float amount) {
        if (drag.lifted()) { cards.scroll.by(-amount * 56); return true; }
        return form != null || cards.scroll.wheel(mx, my, amount) || friendScroll.wheel(mx, my, amount);
    }

    @Override public boolean back() {
        if (drag.cancel()) return true;                            // Escape or a right click: the card goes back to its place
        if (form != null) form = null;
        else if (!search.text().isEmpty()) search.set("");
        else return false;
        return true;
    }
}
