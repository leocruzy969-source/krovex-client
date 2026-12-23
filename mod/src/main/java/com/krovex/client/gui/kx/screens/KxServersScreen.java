package com.krovex.client.gui.kx.screens;

import com.krovex.client.gui.DragRows;
import com.krovex.client.gui.ServerMessage;
import com.krovex.client.gui.kx.Kx;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.multiplayer.MultiplayerScreen;
import net.minecraft.client.gui.screen.multiplayer.MultiplayerServerListWidget;
import net.minecraft.client.gui.screen.world.WorldIcon;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.client.input.CharInput;
import net.minecraft.client.input.KeyInput;
import net.minecraft.client.network.LanServerInfo;
import net.minecraft.client.network.ServerInfo;
import net.minecraft.client.option.ServerList;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Krovex Multiplayer screen (design/new-gui/Servers.dc.html). It IS vanilla's MultiplayerScreen (list, LAN scan,
 * pinging, buttons): Krovex draws the design and presses vanilla's buttons. The search box is the design's addition: it
 * only filters which rows are shown. Servers can be dragged, moved with the arrows on their picture or with Shift + Up / Down;
 * the order is saved in Minecraft's own list.
 */
public final class KxServersScreen extends MultiplayerScreen implements KxSwap.Custom {
    private final Screen back;
    private final long openedAt = System.nanoTime();
    private String search = "";
    private boolean doubled;
    private MultiplayerServerListWidget.Entry lastClick;       // chosen by the last click; null after an arrow, a star or a drag
    private long lastClickAt;

    /** Moving servers by hand. The rows are known by Minecraft's entries: those stay the same while their order changes. */
    private final DragRows<MultiplayerServerListWidget.Entry> drag = new DragRows<>();
    private final Map<ServerInfo, String> ids = new IdentityHashMap<>();
    private String listId = "servers-list";                    // the scroll area that is on screen
    private boolean moved;                                     // the order was changed here
    private MultiplayerServerListWidget.Entry follow, aimed;   // to scroll into sight; the server the pressed arrow is for
    private int arrow;                                         // the arrow that was pressed: -1 up, 1 down, 0 none
    private float arrowX, arrowY;

    public KxServersScreen(Screen parent) {
        super(parent);
        this.back = parent;
    }

    @Override public Screen vanilla() { return new MultiplayerScreen(back); }

    private MultiplayerServerListWidget list() { return KxHost.field(this, MultiplayerServerListWidget.class); }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        MultiplayerServerListWidget list = list();
        if (list != null) {                       // vanilla pings each server while its row renders: render rows invisibly
            context.enableScissor(0, 0, 0, 0);
            for (MultiplayerServerListWidget.Entry e : list.children())
                if (e instanceof MultiplayerServerListWidget.ServerEntry se && se.getServer().getStatus() == ServerInfo.Status.INITIAL)
                    try { se.render(context, -1000, -1000, false, delta); } catch (RuntimeException ignored) { }
            list.render(context, -1000, -1000, delta);
            context.disableScissor();
        }
        KxHost.render(this, context, mouseX, mouseY, 900f, this::ui);
    }

    @Override public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta) { }

    private void ui() {
        float t = (System.nanoTime() - openedAt) / 1e9f;
        if (KxSceneLook.on()) { sceneUi(t); return; }      // Title: Scene has its own layout; classic stays as below
        KxHost.background(.4f);
        float px = 200 + KxHost.ox(), py = 56, pw = 1040, ph = 744, pad = 26;
        Kx.enter(t, .5f, 12, .97f, px + pw / 2, py + ph / 2);
        KxHost.panel(px, py, pw, ph);
        float x = px + pad, w = pw - 2 * pad, y = py + pad;
        KxHost.title("Multiplayer", "Pick a server to join", x, y);
        search = Kx.field("servers-search", search, "Search servers", x + w - 320, y + 4, 320, 44, 22, null, 64);
        if (KxHost.btn("servers-proxy", proxyLabel(), x + w - 320 - 10 - 150, y + 4, 150, 44, false, true)) openProxy();
        y += 54 + 14;

        float gridH = 48 * 2 + 10, gy = py + ph - pad - gridH, cw = (w - 30) / 4;
        rows(x, y, w, gy - 14 - y, t);

        String[][] grid = {{"selectServer.select", "Join Server"}, {"selectServer.direct", "Direct Connection"}, {"selectServer.add", "Add Server"},
                {"selectServer.edit", "Edit"}, {"selectServer.delete", "Delete"}, {"selectServer.refresh", "Refresh"}, {"gui.back", "Back"}};
        List<ClickableWidget> ws = KxHost.widgets(this);
        for (int i = 0; i < grid.length; i++) {
            ClickableWidget b = KxHost.find(ws, grid[i][0]);
            float bx = x + (i % 4) * (cw + 10), by = gy + (i / 4) * 58, bw = i == 6 ? cw * 2 + 10 : cw;
            if (KxHost.btn("servers-" + i, grid[i][1], bx, by, bw, 48, i == 0, KxHost.active(b))) KxHost.press(b);
        }
        Kx.endEnter();
    }

    /** The Proxy button's words: whether servers are joined through a proxy right now. */
    private static String proxyLabel() { return com.krovex.client.proxy.ProxyStore.isOn() ? "Proxy: On" : "Proxy: Off"; }

    private void openProxy() { KxHost.later(() -> client.setScreen(new KxProxyScreen(this))); }

    // ------------------------------------------------------------------ Title: Scene layout

    /**
     * Scene look: the landscape behind, back arrow and title top left, search and Add Server top right, the servers on the
     * left and the chosen server's details with Join, Edit and Delete on the right.
     */
    private void sceneUi(float t) {
        float W = Kx.W, H = Kx.H, M = KxSceneLook.M;
        KxHost.background(.55f);
        List<ClickableWidget> ws = KxHost.widgets(this);
        if (KxSceneLook.top("srv-back", "Multiplayer", "Servers and friends", M, t)) KxHost.press(this, "gui.back");

        // top right: search, Proxy and Add Server (the search shrinks first in a narrow window, never over the title)
        float addW = 168, proxyW = 150, room = W - M - (M + KxSceneLook.topW("Multiplayer", "Servers and friends") + 24) - addW - 10 - proxyW - 10;
        Kx.enter(t, .5f, 10, .98f, W - M - 200, M + 26);
        ClickableWidget add = KxHost.find(ws, "selectServer.add");
        if (KxSceneLook.action("srv-add", "Add Server", KxSceneLook.IC_PLUS, W - M - addW, M + 3, addW, 46, false, false, KxHost.active(add)))
            KxHost.press(add);
        if (KxSceneLook.action("srv-proxy", proxyLabel(), KxSceneLook.IC_SHIELD, W - M - addW - 10 - proxyW, M + 3, proxyW, 46, false, false, true))
            openProxy();
        if (room >= 160) search = KxSceneLook.search("servers-search", search, "Search servers", W - M - addW - 10 - proxyW - 10 - Math.min(320, room), M + 3, Math.min(320, room));
        else search = "";                    // no room for the box: never filter by a search nobody can see
        Kx.endEnter();

        float side = KxSceneLook.sideW(), gap = 24, y = KxSceneLook.TOP;
        float lw = W - 2 * M - gap - side, lh = H - y - M;
        Kx.enter(t, .55f, 12, .98f, M + lw / 2, y + lh / 2);
        sceneRows(M, y, lw, lh, t);
        Kx.endEnter();
        Kx.enter(t - .08f, .55f, 12, .98f, W - M - side / 2, y + lh / 2);
        sceneSide(ws, W - M - side, y, side, lh);
        Kx.endEnter();
    }

    private void sceneRows(float x, float y, float w, float h, float t) {
        MultiplayerServerListWidget list = list();
        if (list == null) return;
        List<Row> rows = rows();
        if (rows.isEmpty()) {
            KxSceneLook.card(x, y, w, Math.min(h, 150), 22);
            Kx.textC(search.isBlank() ? "No servers yet" : "No servers match your search", x + w / 2, y + 48, Kx.sz(16), 800, 0xFFFFFFFF, Kx.Font.BODY);
            Kx.textC(search.isBlank() ? "Press Add Server to add your first one." : "Try another name or address.", x + w / 2, y + 78, Kx.sz(13), 500, KxSceneLook.SUB, Kx.Font.BODY);
            return;
        }
        drawRows(true, rows, x, y, w, h, t);
    }

    /** One row of the Scene look; true when its star or note was clicked. */
    private boolean sceneRow(Row r, float x, float ry, float rw, float rowH, boolean sel, boolean over, float hv) {
        var favs = com.krovex.client.gui.kx.KxPrefs.get().favouriteServers;
        Kx.box(x, ry, rw, rowH, 18, Kx.grad(160, KxSceneLook.GLASS_TOP, KxSceneLook.GLASS_BOTTOM), sel ? 2 : 1,
                sel ? 0xFFC4B5FD : over ? 0x66FFFFFF : KxSceneLook.LINE);
        if (hv > 0) Kx.rect(x, ry, rw, rowH, 18, (Math.round(hv * 0x14) << 24) | 0xFFFFFF);
        if (sel) Kx.rect(x + 2, ry + 18, 4, rowH - 36, 2, 0xFFC4B5FD);
        KxSceneLook.picture(r.icon != null ? r.icon.getTextureId() : null, x + 16, ry + 12, 60, 14);
        float tx = x + 16 + 60 + 16, right = x + rw - 16;
        boolean starClicked = false;
        if (r.info != null) {
            boolean fav = favs.contains(r.info.address);
            if (com.krovex.client.gui.kx.menu.ModulesPage.starButton("srv-scene-star-" + r.id, right - 32, ry + rowH / 2 - 16, fav)) {
                starClicked = true;
                if (fav) favs.remove(r.info.address); else favs.add(r.info.address);
                com.krovex.client.gui.kx.KxPrefs.get().save();
            }
            right -= 32 + 14;
            if (noteButton("srv-scene-note-" + r.id, right - 32, ry + rowH / 2 - 16, r.info)) starClicked = true;
            right -= 32 + 14;
            if (r.info.getStatus() == ServerInfo.Status.SUCCESSFUL) right = pingBarsAt(r.info.ping, right, ry + rowH / 2) - 14;
        }
        float chipW = r.chip.isEmpty() ? 0 : Kx.chipW(r.chip, 11);
        if (!r.chip.isEmpty()) Kx.chip(r.chip, right - chipW, ry + rowH / 2 - 11);
        float textW = right - (chipW > 0 ? chipW + 14 : 0) - tx;
        words(r, tx, ry, textW, rowH, Kx.sz(16), Kx.sz(13), KxSceneLook.SUB);
        return starClicked;
    }

    private static final String NOTE_PAGE = "M6 3h9l4 4v14H6z", NOTE_ICON = NOTE_PAGE + "M14 3v5h5M9 12h7M9 16h7", NOTE_LINES = "M9 12h7M9 16h7";

    /** The server's note button (next to the star): a filled page when the server has a note. Opens the note editor. */
    private boolean noteButton(String id, float x, float y, ServerInfo info) {
        boolean on = com.krovex.client.features.ServerNotes.has(info.address), over = Kx.hover(id, x, y, 32, 32);
        Kx.rect(x, y, 32, 32, 10, on ? 0xFF8A4FFF : 0xB31A0B3D);         // a server with a note: an accent tile
        if (Kx.fade(id + "#h", over, .15f) > 0) Kx.rect(x, y, 32, 32, 10, 0x24FFFFFF);
        if (on) {
            com.krovex.client.gui.kx.KxPaint.iconFilled(Kx.c, NOTE_PAGE, Kx.px(x + 8), Kx.px(y + 8), Kx.px(16), Kx.col(0xFFFFFFFF));
            Kx.icon(NOTE_LINES, x + 8, y + 8, 16, 2, 0xFF1A0B3D);
        } else {
            Kx.icon(NOTE_ICON, x + 8, y + 8, 16, 2, over ? 0xFFFFFFFF : 0xB3FFFFFF);
        }
        if (!Kx.area(id, x, y, 32, 32)) return false;
        String address = info.address, name = info.name;
        KxHost.later(() -> com.krovex.client.gui.deck.DeckServerNoteScreen.open(address, name));
        return true;
    }

    /** Ping bars and "[n] ms" ending at {@code right}, centred on {@code cy}; returns their left edge. */
    private static float pingBarsAt(long ms, float right, float cy) {
        int bars = pingBars(ms), col = pingColour(ms);
        String msTxt = ms + " ms";
        float mw = Math.max(30, Kx.textW(msTxt, 11, 700));
        float bx = right - mw / 2 - 15, by = cy + 4;
        for (int b = 0; b < 5; b++) {
            float bh = 5 + b * 3.5f;
            Kx.rect(bx + b * 6, by - bh, 4, bh, 1.5f, b < bars ? col : 0x33FFFFFF);
        }
        Kx.text(msTxt, right - mw, by + 5, 11, 700, col);
        return right - mw;
    }

    /** The chosen server: picture, name, address, players, ping, version, message; Join, Edit, Delete; Direct, Refresh. */
    private void sceneSide(List<ClickableWidget> ws, float x, float y, float w, float h) {
        KxSceneLook.card(x, y, w, h, 22);
        float pad = 20, ix = x + pad, iw = w - 2 * pad;
        MultiplayerServerListWidget list = list();
        MultiplayerServerListWidget.Entry sel = list == null ? null : list.getSelectedOrNull();

        // ---------------- the buttons, from the bottom up
        float bottom = y + h - pad, rowH = 46, g = 8;
        float moreY = bottom - rowH, half = (iw - g) / 2;
        ClickableWidget direct = KxHost.find(ws, "selectServer.direct"), refresh = KxHost.find(ws, "selectServer.refresh");
        if (KxSceneLook.action("srv-direct", "Direct Connect", KxSceneLook.IC_LINK, ix, moreY, half, rowH, false, false, KxHost.active(direct))) KxHost.press(direct);
        if (KxSceneLook.action("srv-refresh", "Refresh", KxSceneLook.IC_REFRESH, ix + half + g, moreY, half, rowH, false, false, KxHost.active(refresh))) KxHost.press(refresh);
        float lineY = moreY - 14;
        Kx.rect(ix, lineY, iw, 1, 0, 0x1FFFFFFF);
        float editY = lineY - 14 - rowH;
        ClickableWidget edit = KxHost.find(ws, "selectServer.edit"), del = KxHost.find(ws, "selectServer.delete");
        if (KxSceneLook.action("srv-edit", "Edit", KxSceneLook.IC_EDIT, ix, editY, half, rowH, false, false, KxHost.active(edit))) KxHost.press(edit);
        if (KxSceneLook.action("srv-delete", "Delete", KxSceneLook.IC_TRASH, ix + half + g, editY, half, rowH, false, true, KxHost.active(del))) KxHost.press(del);
        float joinH = 62, joinY = editY - g - joinH;
        ClickableWidget join = KxHost.find(ws, "selectServer.select");
        String joinLine = sel instanceof MultiplayerServerListWidget.ServerEntry se ? se.getServer().name
                : sel instanceof MultiplayerServerListWidget.LanServerEntry ? "LAN world" : "Pick a server first";
        if (KxSceneLook.tile("srv-join", "Join Server", joinLine, KxSceneLook.IC_PLAY, ix, joinY, iw, joinH, true, KxHost.active(join))) KxHost.press(join);

        // ---------------- the details, from the top (cut off before the buttons in a short window)
        float infoBottom = joinY - 16, cy = y + pad;
        Kx.clip(x, y, w, Math.max(0, infoBottom - y));
        if (sel instanceof MultiplayerServerListWidget.ServerEntry se) {
            ServerInfo s = se.getServer();
            WorldIcon icon = KxHost.field(se, WorldIcon.class);
            KxSceneLook.picture(icon != null ? icon.getTextureId() : null, ix, cy, 72, 16);
            float nx = ix + 72 + 14, nw = iw - 72 - 14;
            List<String> name = Kx.wrap(com.krovex.client.features.StreamerMode.place(s.name), nw, Kx.sz(17), 800);
            float ny = cy + 6;
            for (int i = 0; i < Math.min(2, name.size()); i++, ny += Kx.sz(17) + 4)
                Kx.text(i == 1 && name.size() > 2 ? Kx.fit(name.get(1) + "…", nw, Kx.sz(17), 800) : name.get(i), nx, ny, Kx.sz(17), 800, 0xFFFFFFFF);
            Kx.text(Kx.fit(com.krovex.client.features.StreamerMode.address(s.address), nw, Kx.sz(12), 500), nx, ny + 2, Kx.sz(12), 500, KxSceneLook.FAINT);
            cy += 72 + 20;
            cy = fact("Players", s.getStatus() == ServerInfo.Status.SUCCESSFUL && s.playerCountLabel != null ? s.playerCountLabel.getString() : "—", ix, cy, iw);
            cy = fact("Ping", s.getStatus() == ServerInfo.Status.SUCCESSFUL ? s.ping + " ms" : status(s), ix, cy, iw);
            if (s.version != null && !s.version.getString().isBlank()) cy = fact("Version", s.version.getString(), ix, cy, iw);
            ServerMessage says = ServerMessage.of(s);
            if (!says.isEmpty()) {
                cy += 10;
                KxSceneLook.label("Message", ix, cy);
                int k = letters(Kx.sz(13));
                while (k > 1 && Kx.px(iw) / k < 100) k--;
                says.within((int) (Kx.px(iw) / k)).draw(Kx.c, Math.round(Kx.px(ix)), Math.round(Kx.px(cy + 22)), k, Kx.a(Kx.col(SAID)));
            }
        } else if (sel instanceof MultiplayerServerListWidget.LanServerEntry le) {
            LanServerInfo lan = KxHost.field(le, LanServerInfo.class);
            KxSceneLook.picture(null, ix, cy, 72, 16);
            Kx.text(Kx.fit(lan != null ? lan.getMotd() : "LAN World", iw - 86, Kx.sz(17), 800), ix + 86, cy + 14, Kx.sz(17), 800, 0xFFFFFFFF);
            Kx.text("A world on your network", ix + 86, cy + 40, Kx.sz(12), 500, KxSceneLook.FAINT);
        } else {
            Kx.icon(KxSceneLook.IC_SEARCH, ix, cy + 2, 22, 2f, 0xB3FFFFFF);
            Kx.text("No server chosen", ix + 34, cy + 3, Kx.sz(16), 800, 0xFFFFFFFF);
            float ly = cy + 36;
            for (String line : Kx.wrap("Click a server on the left to see it here. Double-click to join straight away.", iw, Kx.sz(13), 500)) {
                Kx.text(line, ix, ly, Kx.sz(13), 500, KxSceneLook.SUB);
                ly += Kx.sz(13) + 6;
            }
        }
        Kx.unclip();
    }

    /** A server's own words where it picked no colour. */
    private static final int SAID = 0xFFBFB9D3;

    /** Screen pixels per pixel of Minecraft's font, whole ones so its letters stay sharp: about as high as text of that size. */
    private static int letters(float size) { return Math.max(2, Math.round(Kx.px(size) * .105f)); }

    /** A row's words: the name, and under it what the server says, as Minecraft shows it (its address until it has answered). */
    private static void words(Row r, float x, float y, float w, float h, float name, float sub, int subColour) {
        ServerMessage says = r.info == null ? null : ServerMessage.of(r.info);
        boolean said = says != null && !says.isEmpty();
        int k = letters(sub);                                       // small enough for two lines, so it is the same in every row
        while (k > 1 && (ServerMessage.TALL * k > Kx.px(h - name - 16) || said && says.width() * k > Kx.px(w))) k--;
        float under = said ? says.height() * k / Kx.u : r.sub.isEmpty() ? 0 : sub;
        float free = h - 3 - name - under, gap = under > 0 ? Math.min(10, free / 3) : 0;
        float ty = y + Kx.approach(r.id + "#words", (free - gap) / 2, .25f);
        Kx.text(Kx.fit(r.name, w, name, 800), x, ty, name, 800, 0xFFFFFFFF);
        ty += name + gap;
        if (said) {
            Kx.clip(x, y, w, h);
            says.draw(Kx.c, Math.round(Kx.px(x)), Math.round(Kx.px(ty)), k, Kx.a(Kx.col(SAID)));
            Kx.unclip();
        } else if (!r.sub.isEmpty()) Kx.text(Kx.fit(r.sub, w, sub, 500), x, ty, sub, 500, subColour);
    }

    /** One "Label .... value" line of the details; returns the next y. */
    private static float fact(String label, String value, float x, float y, float w) {
        float ts = Kx.sz(13), lw = Kx.textW(label, ts, 600);
        Kx.text(label, x, y, ts, 600, KxSceneLook.FAINT);
        String v = Kx.fit(value, w - lw - 16, ts, 700);
        Kx.text(v, x + w - Kx.textW(v, ts, 700), y, ts, 700, 0xFFFFFFFF);
        Kx.rect(x, y + ts + 9, w, 1, 0, 0x14FFFFFF);
        return y + ts + 19;
    }

    /** {@code group}: rows with the same number can change places (an odd one = not starred); -1 = stays where it is. */
    private record Row(MultiplayerServerListWidget.Entry entry, String id, String name, String sub, String chip, WorldIcon icon, ServerInfo info, int group) {}

    private List<Row> rows() {
        List<Row> out = new ArrayList<>();
        MultiplayerServerListWidget list = list();
        if (list == null) return out;
        String q = search.trim().toLowerCase(Locale.ROOT);
        Map<ServerInfo, Integer> place = new IdentityHashMap<>();
        ServerList saved = getServerList();
        for (int i = 0; i < saved.size(); i++) place.put(saved.get(i), i);
        if (moved) keepOrder(list, place);
        int[] run = DragRows.runs(list.children().stream().mapToInt(e -> place.getOrDefault(info(e), -1)).toArray());
        var fav = com.krovex.client.gui.kx.KxPrefs.get().favouriteServers;
        int i = 0, lans = 0, extras = 0;
        for (MultiplayerServerListWidget.Entry e : list.children()) {
            int group = run[i] < 0 ? -1 : run[i] * 2 + (fav.contains(info(e).address) ? 0 : 1);
            i++;
            Row r;
            if (e instanceof MultiplayerServerListWidget.ServerEntry se) {
                ServerInfo s = se.getServer();
                // an id that stays with the server when it moves, or its hover and a click would jump to another one
                String id = place.containsKey(s) ? ids.computeIfAbsent(s, k -> "server-" + ids.size()) : "server-extra-" + extras++;
                r = new Row(e, id, com.krovex.client.features.StreamerMode.place(s.name), com.krovex.client.features.StreamerMode.address(s.address), status(s), KxHost.field(se, WorldIcon.class), s, group);
            } else if (e instanceof MultiplayerServerListWidget.LanServerEntry le) {
                LanServerInfo lan = KxHost.field(le, LanServerInfo.class);
                r = new Row(e, "lan-" + lans++, lan != null ? lan.getMotd() : "LAN World", net.minecraft.text.Text.translatable("lanServer.title").getString(), "LAN", null, null, -1);
            } else {
                r = new Row(e, "scan-" + i, net.minecraft.text.Text.translatable("lanServer.scanning").getString(), "", "", null, null, -1);
            }
            if (!q.isEmpty() && !(r.name + "\n" + r.sub + "\n" + (r.info == null ? "" : ServerMessage.of(r.info).words())).toLowerCase(Locale.ROOT).contains(q)) continue;
            out.add(r);
        }
        // favourites (star) first, keeping the list's own order otherwise
        out.sort(Comparator.comparingInt(r -> r.info != null && fav.contains(r.info.address) ? 0 : 1));
        return out;
    }

    /** Ping bars colour: green / yellow / orange / red by ms. */
    private static int pingColour(long ms) {
        return ms < 80 ? 0xFF5BE38A : ms < 150 ? 0xFFE6D65B : ms < 300 ? 0xFFF29B4B : 0xFFF2575B;
    }

    private static int pingBars(long ms) {
        return ms < 0 ? 0 : ms < 80 ? 5 : ms < 150 ? 4 : ms < 300 ? 3 : ms < 600 ? 2 : 1;
    }

    /** "[Ping] ms · [Players] online" or the server's state. */
    private static String status(ServerInfo s) {
        return switch (s.getStatus()) {
            case SUCCESSFUL -> (s.playerCountLabel == null ? "?" : s.playerCountLabel.getString()) + " online";
            case INCOMPATIBLE -> s.version == null ? "Incompatible" : s.version.getString();
            case UNREACHABLE -> "Can't connect";
            default -> "Pinging…";
        };
    }

    private void rows(float x, float y, float w, float h, float t) {
        MultiplayerServerListWidget list = list();
        if (list == null) return;
        List<Row> rows = rows();
        if (rows.isEmpty()) {
            Kx.textC(search.isBlank() ? "No servers yet. Add one below." : "No servers match your search", x + w / 2, y + h / 2 - 10, 15, 700, 0xFFD6CCF7, Kx.Font.BODY);
            return;
        }
        drawRows(false, rows, x, y, w, h, t);
    }

    /** One row of the classic look; true when its star or note was clicked. */
    private boolean classicRow(Row r, float x, float ry, float w, float rowH, boolean sel, float hv) {
        Kx.glass(x, ry, w, rowH, 18);
        if (hv > 0) Kx.rect(x, ry, w, rowH, 18, (Math.round(hv * 0x1A) << 24) | 0xFFFFFF);
        Kx.outline(x, ry, w, rowH, 18, sel ? 2 : 1, sel ? 0xFFFFFFFF : 0x33FFFFFF);
        Kx.rect(x + 14, ry + 10, 56, 56, 12, Kx.grad(145, Kx.L2, Kx.ACC3));
        if (r.icon != null) {
            var m = Kx.c.getMatrices();
            m.pushMatrix();
            m.translate(Kx.px(x + 14), Kx.px(ry + 10));
            m.scale(Kx.px(56) / 64f, Kx.px(56) / 64f);
            Kx.c.drawTexture(RenderPipelines.GUI_TEXTURED, r.icon.getTextureId(), 0, 0, 0f, 0f, 64, 64, 64, 64, Kx.raw(0xFFFFFFFF));
            m.popMatrix();
        }
        Kx.outline(x + 14, ry + 10, 56, 56, 12, 1, 0x4DFFFFFF);
        float tx = x + 84, chipW = r.chip.isEmpty() ? 0 : Kx.chipW(r.chip, 11);
        float right = x + w - 14;
        boolean starClicked = false;
        if (r.info != null) {                                   // favourite star, far right
            var favs = com.krovex.client.gui.kx.KxPrefs.get().favouriteServers;
            boolean fav = favs.contains(r.info.address);
            if (com.krovex.client.gui.kx.menu.ModulesPage.starButton("srv-star-" + r.id, right - 32, ry + rowH / 2 - 16, fav)) {
                starClicked = true;
                if (fav) favs.remove(r.info.address); else favs.add(r.info.address);
                com.krovex.client.gui.kx.KxPrefs.get().save();
            }
            right -= 32 + 12;
            if (noteButton("srv-note-" + r.id, right - 32, ry + rowH / 2 - 16, r.info)) starClicked = true;
            right -= 32 + 12;
            if (r.info.getStatus() == ServerInfo.Status.SUCCESSFUL) {   // ping bars + ms
                long ms = r.info.ping;
                int bars = pingBars(ms), col = pingColour(ms);
                float bx = right - 5 * 6, by = ry + rowH / 2 + 6;
                for (int b = 0; b < 5; b++) {
                    float bh = 5 + b * 3.5f;
                    Kx.rect(bx + b * 6, by - bh, 4, bh, 1.5f, b < bars ? col : 0x33FFFFFF);
                }
                String msTxt = ms + " ms";
                float mw = Kx.textW(msTxt, 11, 700);
                Kx.text(msTxt, right - 30 + 15 - mw / 2, by + 4, 11, 700, col);
                right -= 30 + 12;
            }
        }
        float textW = right - tx - chipW - 12;
        words(r, tx, ry, textW, rowH, 16, 13, 0xFFD6CCF7);
        if (!r.chip.isEmpty()) Kx.chip(r.chip, right - chipW, ry + rowH / 2 - 11);
        return starClicked;
    }

    // ------------------------------------------------------------------ the list: gliding, dragging, clicks

    private static final float GAP = 10;

    /** The rows of both looks: they glide to their places, one can be picked up and dragged, and each answers to clicks. */
    private void drawRows(boolean scene, List<Row> rows, float x, float y, float w, float h, float t) {
        float rowH = scene ? 84 : 76, step = rowH + GAP, content = rows.size() * step - GAP;
        listId = scene ? "servers-scene-list" : "servers-list";
        for (int i = 0; i < rows.size(); i++) if (rows.get(i).entry == follow) Kx.scrollShow(listId, i * step, i * step + rowH, h);
        follow = null;
        if (drag.lifted()) Kx.scrollBy(listId, drag.edge(Kx.my, y, y + h) * Kx.dt);
        float off = Kx.beginScroll(listId, x, y, w, h, content);
        if (scene && content > h) w -= 10;                         // room for the scroll bar
        List<MultiplayerServerListWidget.Entry> entries = rows.stream().map(Row::entry).toList();
        drag.frame(entries, i -> rows.get(i).group, 1, 0, step, x, y - off, Kx.dt, !Kx.reduced());
        hold(rows, y, y + h - rowH);

        if (drag.lifted()) Kx.outline(x, drag.slotY(), w, rowH, 18, 2, 0x80C4B5FD);       // here it would land
        MultiplayerServerListWidget.Entry selected = list().getSelectedOrNull(), top = drag.top();
        int n = rows.size(), last = top == null ? -1 : entries.indexOf(top);
        float ps = scene ? 60 : 56, pr = scene ? 14 : 12;
        for (int k = 0; k < n; k++) {
            int i = last < 0 || k < last ? k : k == n - 1 ? last : k + 1;                 // the lifted one last, above the others
            Row r = rows.get(i);
            float ry = drag.y(r.entry), up = r.entry == top ? drag.lift() : 0;
            if (ry + rowH < y || ry > y + h) continue;
            boolean sel = r.entry == selected, over = Kx.hover(r.id, x, ry, w, rowH);
            float hv = Kx.fade(r.id + "#h", over, .15f);
            Kx.pushAlpha(Math.clamp(scene ? (t - .05f * Math.min(i, 6)) / .45f : (t - .06f * Math.min(i, 6)) / .5f, 0f, 1f));
            if (up > 0) {                                          // a shadow, and solid: the rows below must not shine through
                Kx.pushAlpha(up);
                Kx.shadow(x, ry, w, rowH, 18, 12, 32, 0xB3000000);
                Kx.rect(x, ry, w, rowH, 18, scene ? Kx.grad(160, 0xFF000000 | KxSceneLook.GLASS_TOP, 0xFF000000 | KxSceneLook.GLASS_BOTTOM) : Kx.grad(160, 0xFF401E8C, 0xFF1A0B3D));
                Kx.popAlpha();
            }
            boolean small = scene ? sceneRow(r, x, ry, w, rowH, sel, over, hv) : classicRow(r, x, ry, w, rowH, sel, hv);
            float px = x + (scene ? 16 : 14), py = ry + (scene ? 12 : 10);
            if (hv > 0 && r.entry != top && (can(rows, i, -1) || can(rows, i, 1)))
                arrows(px, py, ps, r.icon != null ? 0 : pr, hv, can(rows, i, -1), can(rows, i, 1), over ? arrowAt(rows, i, px, py, ps, Kx.mx, Kx.my) : 0);
            if (up > 0) {
                Kx.pushAlpha(up);
                Kx.outline(x, ry, w, rowH, 18, 2, Kx.L1);
                Kx.popAlpha();
            }
            Kx.popAlpha();
            if (small) { lastClick = null; doubled = false; continue; }
            boolean was = Kx.isActive(r.id), hit = Kx.clicked(r.id, x, ry, w, rowH);
            if (!was && (hit || Kx.isActive(r.id))) pressed(r, arrowAt(rows, i, px, py, ps, Kx.pressX(), Kx.pressY()));
            if (hit) {                                             // a row that stays, or down and up within this one frame
                drag.cancel();
                if (r.group < 0 || Math.hypot(Kx.releaseX() - Kx.pressX(), Kx.releaseY() - Kx.pressY()) <= DragRows.LIFT) click(rows, r);
            }
        }
        Kx.endScroll();
        if (drag.lifted()) starTip(rows, x + 14, rowH);
    }

    /** The row under the held button follows the pointer; letting go drops it, or was a click when it never moved. */
    private void hold(List<Row> rows, float min, float max) {
        Row r = null;
        for (Row o : rows) if (o.entry == drag.held()) r = o;
        if (r == null) return;
        boolean up = Kx.released(r.id);
        if (!up && !Kx.isActive(r.id)) { drag.cancel(); return; }  // the press ended while the list was not drawn
        drag.move(up ? Kx.releaseX() : Kx.mx, up ? Kx.releaseY() : Kx.my, min, max);
        if (drag.lifted()) {                                       // a drag is no click, and no half of a double click
            lastClick = null;
            doubled = false;
            arrow = 0;
            Kx.occlude(0, 0, Kx.W, Kx.H);                          // nothing else answers to the pointer meanwhile
        }
        if (!up && drag.lost(Kx.leftDown(), Kx.dt)) {
            up = true;
            Kx.forgetPress();
        }
        if (!up) return;
        boolean click = !drag.lifted();
        put(drag.drop());
        if (click) click(rows, r);
    }

    /** Held over the starred ones (or a starred one over the others): say why it does not land there. */
    private void starTip(List<Row> rows, float x, float rowH) {
        int near = rows.get(drag.nearest()).group, held = -1;
        for (Row r : rows) if (r.entry == drag.held()) held = r.group;
        if (near < 0 || (near - held) % 2 == 0) return;
        float y = drag.y(drag.held());
        boolean starred = held % 2 == 0;                           // on the side where the free place is
        Kx.tip("Starred servers stay on top", x, starred ? y : y + rowH + 24, !starred);
    }

    /** Can the row change places with the one {@code by} further on? */
    private static boolean can(List<Row> rows, int i, int by) {
        int to = i + by;
        return rows.get(i).group >= 0 && to >= 0 && to < rows.size() && rows.get(to).group == rows.get(i).group;
    }

    /** The arrow of a picture at a point: -1 = up (top half), 1 = down, 0 = none there or one that leads nowhere. */
    private static int arrowAt(List<Row> rows, int i, float px, float py, float s, float mx, float my) {
        if (mx < px || my < py || mx >= px + s || my >= py + s) return 0;
        int by = my < py + s / 2 ? -1 : 1;
        return can(rows, i, by) ? by : 0;
    }

    /** Like in Minecraft's list: the picture of the server under the pointer goes dark and shows where it can go. */
    private static void arrows(float x, float y, float s, float r, float show, boolean up, boolean down, int at) {
        float is = s * .42f, ix = x + (s - is) / 2;
        Kx.pushAlpha(show);
        Kx.rect(x, y, s, s, r, 0xBF000000);
        if (up) Kx.icon("M6 15l6-6 6 6", ix, y + s * .27f - is / 2, is, 3f, at < 0 ? 0xFFFFFFFF : 0x99FFFFFF);
        if (down) Kx.icon("M6 9l6 6 6-6", ix, y + s * .73f - is / 2, is, 3f, at > 0 ? 0xFFFFFFFF : 0x99FFFFFF);
        Kx.popAlpha();
    }

    /** The button went down on a row. Again on the spot of the last arrow = that server again, though another one stands there now. */
    private void pressed(Row r, int at) {
        float px = Kx.pressX(), py = Kx.pressY();
        if (r.group >= 0) drag.press(r.entry, px, py);
        if (arrow != 0 && System.currentTimeMillis() - lastClickAt < 1000 && Math.hypot(px - arrowX, py - arrowY) < 4) return;
        arrow = at;
        aimed = r.entry;
        arrowX = px;
        arrowY = py;
    }

    /** A click on a row: an arrow moves the server, anything else chooses it, and the second one in a row joins. */
    private void click(List<Row> rows, Row r) {
        Kx.blip();
        long now = System.currentTimeMillis();
        boolean twice = r.entry == lastClick && (doubled || now - lastClickAt < 350);
        doubled = false;
        lastClick = arrow == 0 ? r.entry : null;
        lastClickAt = now;
        if (arrow != 0) { step(rows, aimed, arrow); return; }
        list().setSelected(r.entry);
        if (twice) KxHost.press(this, "selectServer.select");
    }

    /** Moves a server one place up (-1) or down (1) among its own kind and chooses it. */
    private void step(List<Row> rows, MultiplayerServerListWidget.Entry e, int by) {
        for (int i = 0; i < rows.size(); i++) {
            if (rows.get(i).entry != e || !can(rows, i, by)) continue;
            put(new DragRows.Move<>(e, rows.get(i + by).entry, by > 0));
            list().setSelected(e);
            return;
        }
    }

    private static ServerInfo info(MultiplayerServerListWidget.Entry e) {
        return e instanceof MultiplayerServerListWidget.ServerEntry se ? se.getServer() : null;
    }

    /** Puts a server next to another one in Minecraft's own list, so its menu and the Lobby show the same order, and saves once. */
    private void put(DragRows.Move<MultiplayerServerListWidget.Entry> m) {
        ServerList saved = getServerList();
        if (m == null || !DragRows.put(saved.size(), saved::get, saved::set, info(m.row()), info(m.beside()), m.after())) return;
        saved.saveFile();
        moved = true;
        follow = m.row();
    }

    /**
     * Vanilla makes its rows anew in the old order whenever a world on the network shows up. Once a server was moved here,
     * the own servers between two other rows follow the saved list again; the other rows stay where they are.
     */
    private static void keepOrder(MultiplayerServerListWidget list, Map<ServerInfo, Integer> place) {
        List<MultiplayerServerListWidget.Entry> rows = new ArrayList<>(list.children());
        for (int i = 0, end; i < rows.size(); i = end + 1) {
            for (end = i; end < rows.size() && place.containsKey(info(rows.get(end))); ) end++;
            rows.subList(i, end).sort(Comparator.comparingInt(e -> place.get(info(e))));
        }
        if (rows.equals(list.children())) return;
        MultiplayerServerListWidget.Entry chosen = list.getSelectedOrNull();
        list.replaceEntries(rows);                                 // keeps the entries, and with them their pictures and pings
        list.setSelected(chosen);
    }

    /** Up and Down like in Minecraft's list: choose the server above or below; with Shift the chosen one moves. */
    private void arrowKey(int by, boolean move) {
        MultiplayerServerListWidget list = list();
        if (list == null) return;
        List<Row> rows = rows();
        MultiplayerServerListWidget.Entry chosen = list.getSelectedOrNull();
        lastClick = null;
        if (move) { step(rows, chosen, by); return; }
        int to = by > 0 ? 0 : rows.size() - 1;
        for (int i = 0; i < rows.size(); i++) if (rows.get(i).entry == chosen) to = i + by;
        while (to >= 0 && to < rows.size() && !choosable(rows.get(to))) to += by;
        if (to < 0 || to >= rows.size()) return;
        follow = rows.get(to).entry;
        list.setSelected(follow);
    }

    /** Not "Scanning..." and not a headline another mod put into the list (those have the address 0.0.0.0). */
    private static boolean choosable(Row r) {
        return r.info != null ? !r.info.address.equals("0.0.0.0") : r.entry instanceof MultiplayerServerListWidget.LanServerEntry;
    }

    private void putBack() {
        drag.cancel();
        Kx.forgetPress();
    }

    // ------------------------------------------------------------------ input

    @Override
    public boolean mouseClicked(Click click, boolean doubled) {
        if (drag.lifted()) {
            if (click.button() == 1) putBack();
            return true;
        }
        if (click.button() == 0) this.doubled = doubled;
        return KxHost.click(click);
    }

    /** Only the left button: Kx would take any other for the end of the press that holds a server. */
    @Override public boolean mouseReleased(Click click) { return click.button() != 0 || KxHost.release(click); }

    @Override
    public boolean mouseScrolled(double x, double y, double h, double v) {
        if (!drag.lifted()) return KxHost.scroll(v);
        Kx.scrollBy(listId, (float) -v * 48);                      // the list itself is covered while a server is held
        return true;
    }

    @Override public boolean mouseDragged(Click click, double dx, double dy) { return true; }
    @Override public boolean charTyped(CharInput input) { return drag.lifted() || KxHost.chars(input); }

    @Override
    public boolean keyPressed(KeyInput input) {
        int key = input.key();
        if (drag.lifted()) {
            if (key == 256) putBack();
            return true;
        }
        if (!Kx.hasFocus() && !Kx.confirmOpen()) {
            if (key == 257 || key == 335) { KxHost.press(this, "selectServer.select"); return true; }
            if (key == 294) { KxHost.press(this, "selectServer.refresh"); return true; }   // F5 like vanilla
            if (key == 265 || key == 264) { arrowKey(key == 265 ? -1 : 1, input.hasShift()); return true; }
        }
        return KxHost.key(input, this::close);
    }

    @Override
    public void removed() {
        if (drag.held() != null) putBack();
        super.removed();
    }
}
