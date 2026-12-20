package com.krovex.client.gui.kx.screens;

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

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Krovex Multiplayer screen (design/new-gui/Servers.dc.html). It IS vanilla's MultiplayerScreen (list, LAN scan,
 * pinging, buttons): Krovex draws the design and presses vanilla's buttons. The search box is the design's addition: it
 * only filters which rows are shown.
 */
public final class KxServersScreen extends MultiplayerScreen implements KxSwap.Custom {
    private final Screen back;
    private final long openedAt = System.nanoTime();
    private String search = "", lastClickId;
    private long lastClickAt;
    private boolean doubled;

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
        float rowH = 84, gap = 10;
        float content = rows.size() * (rowH + gap) - gap;
        float off = Kx.beginScroll("servers-scene-list", x, y, w, h, content);
        boolean bar = content > h;
        float rw = bar ? w - 10 : w;                               // room for the scroll bar
        MultiplayerServerListWidget.Entry selected = list.getSelectedOrNull();
        var favs = com.krovex.client.gui.kx.KxPrefs.get().favouriteServers;
        for (int i = 0; i < rows.size(); i++) {
            Row r = rows.get(i);
            float ry = y + i * (rowH + gap) - off;
            if (ry + rowH < y || ry > y + h) continue;
            boolean sel = r.entry == selected, over = Kx.hover(r.id, x, ry, rw, rowH);
            float hv = Kx.fade(r.id + "#h", over, .15f);
            Kx.pushAlpha(Math.clamp((t - .05f * Math.min(i, 6)) / .45f, 0f, 1f));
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
                if (r.info.getStatus() == ServerInfo.Status.SUCCESSFUL) right = pingBarsAt(r.info.ping, right, ry + rowH / 2) - 14;
            }
            float chipW = r.chip.isEmpty() ? 0 : Kx.chipW(r.chip, 11);
            if (!r.chip.isEmpty()) Kx.chip(r.chip, right - chipW, ry + rowH / 2 - 11);
            float textW = right - (chipW > 0 ? chipW + 14 : 0) - tx;
            Kx.text(Kx.fit(r.name, textW, Kx.sz(16), 800), tx, ry + 20, Kx.sz(16), 800, 0xFFFFFFFF);
            if (!r.sub.isEmpty()) Kx.text(Kx.fit(r.sub, textW, Kx.sz(13), 500), tx, ry + 46, Kx.sz(13), 500, KxSceneLook.SUB);
            Kx.popAlpha();
            if (!starClicked && Kx.area(r.id, x, ry, rw, rowH)) {
                long now = System.currentTimeMillis();
                boolean dbl = r.id.equals(lastClickId) && now - lastClickAt < 350 || doubled;
                doubled = false;
                lastClickId = r.id;
                lastClickAt = now;
                list.setSelected(r.entry);
                if (dbl) KxHost.press(this, "selectServer.select");
            }
        }
        Kx.endScroll();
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
            String motd = s.getStatus() == ServerInfo.Status.SUCCESSFUL && s.label != null ? s.label.getString().replaceAll("[ \\t]+", " ").trim() : "";
            if (!motd.isEmpty()) {
                cy += 10;
                KxSceneLook.label("Message", ix, cy);
                cy += 22;
                for (String part : motd.split("\n")) {
                    for (String line : Kx.wrap(part.trim(), iw, Kx.sz(13), 500)) {
                        if (cy + Kx.sz(13) > infoBottom) break;
                        Kx.text(line, ix, cy, Kx.sz(13), 500, KxSceneLook.SUB);
                        cy += Kx.sz(13) + 6;
                    }
                }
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

    /** One "Label .... value" line of the details; returns the next y. */
    private static float fact(String label, String value, float x, float y, float w) {
        float ts = Kx.sz(13), lw = Kx.textW(label, ts, 600);
        Kx.text(label, x, y, ts, 600, KxSceneLook.FAINT);
        String v = Kx.fit(value, w - lw - 16, ts, 700);
        Kx.text(v, x + w - Kx.textW(v, ts, 700), y, ts, 700, 0xFFFFFFFF);
        Kx.rect(x, y + ts + 9, w, 1, 0, 0x14FFFFFF);
        return y + ts + 19;
    }

    private record Row(MultiplayerServerListWidget.Entry entry, String id, String name, String sub, String chip, WorldIcon icon, ServerInfo info) {}

    private List<Row> rows() {
        List<Row> out = new ArrayList<>();
        MultiplayerServerListWidget list = list();
        if (list == null) return out;
        String q = search.trim().toLowerCase(Locale.ROOT);
        int i = 0;
        for (MultiplayerServerListWidget.Entry e : list.children()) {
            i++;
            Row r;
            if (e instanceof MultiplayerServerListWidget.ServerEntry se) {
                ServerInfo s = se.getServer();
                r = new Row(e, "server-" + i + "-" + s.address, com.krovex.client.features.StreamerMode.place(s.name), sub(s), status(s), KxHost.field(se, WorldIcon.class), s);
            } else if (e instanceof MultiplayerServerListWidget.LanServerEntry le) {
                LanServerInfo lan = KxHost.field(le, LanServerInfo.class);
                r = new Row(e, "lan-" + i, lan != null ? lan.getMotd() : "LAN World", net.minecraft.text.Text.translatable("lanServer.title").getString(), "LAN", null, null);
            } else {
                r = new Row(e, "scan-" + i, net.minecraft.text.Text.translatable("lanServer.scanning").getString(), "", "", null, null);
            }
            if (!q.isEmpty() && !(r.name.toLowerCase(Locale.ROOT).contains(q) || r.sub.toLowerCase(Locale.ROOT).contains(q))) continue;
            out.add(r);
        }
        // favourites (star) first, keeping the list's own order otherwise
        var fav = com.krovex.client.gui.kx.KxPrefs.get().favouriteServers;
        out.sort(java.util.Comparator.comparingInt(r -> r.info != null && fav.contains(r.info.address) ? 0 : 1));
        return out;
    }

    /** The server's message of the day once pinged (one line), else its address. */
    private static String sub(ServerInfo s) {
        if (s.getStatus() == ServerInfo.Status.SUCCESSFUL && s.label != null) {
            String motd = s.label.getString().replaceAll("\\s+", " ").trim();
            if (!motd.isEmpty()) return com.krovex.client.features.StreamerMode.place(motd);
        }
        return com.krovex.client.features.StreamerMode.address(s.address);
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
        float rowH = 76, gap = 10;
        float off = Kx.beginScroll("servers-list", x, y, w, h, rows.size() * (rowH + gap) - gap);
        MultiplayerServerListWidget.Entry selected = list.getSelectedOrNull();
        for (int i = 0; i < rows.size(); i++) {
            Row r = rows.get(i);
            float ry = y + i * (rowH + gap) - off;
            if (ry + rowH < y || ry > y + h) continue;
            boolean sel = r.entry == selected, over = Kx.hover(r.id, x, ry, w, rowH);
            float hv = Kx.fade(r.id + "#h", over, .15f);
            Kx.pushAlpha(Math.clamp((t - .06f * Math.min(i, 6)) / .5f, 0f, 1f));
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
            Kx.text(Kx.fit(r.name, textW, 16, 800), tx, ry + 18, 16, 800, 0xFFFFFFFF);
            if (!r.sub.isEmpty()) Kx.text(Kx.fit(r.sub, textW, 13, 500), tx, ry + 42, 13, 500, 0xFFD6CCF7);
            if (!r.chip.isEmpty()) Kx.chip(r.chip, right - chipW, ry + rowH / 2 - 11);
            Kx.popAlpha();
            if (!starClicked && Kx.area(r.id, x, ry, w, rowH)) {
                long now = System.currentTimeMillis();
                boolean dbl = r.id.equals(lastClickId) && now - lastClickAt < 350 || doubled;
                doubled = false;
                lastClickId = r.id;
                lastClickAt = now;
                list.setSelected(r.entry);
                if (dbl) KxHost.press(this, "selectServer.select");
            }
        }
        Kx.endScroll();
    }

    @Override public boolean mouseClicked(Click click, boolean doubled) { this.doubled = doubled; return KxHost.click(click); }
    @Override public boolean mouseReleased(Click click) { return KxHost.release(click); }
    @Override public boolean mouseScrolled(double x, double y, double h, double v) { return KxHost.scroll(v); }
    @Override public boolean mouseDragged(Click click, double dx, double dy) { return true; }
    @Override public boolean charTyped(CharInput input) { return KxHost.chars(input); }

    @Override
    public boolean keyPressed(KeyInput input) {
        if (!Kx.hasFocus() && !Kx.confirmOpen()) {
            if (input.key() == 257 || input.key() == 335) { KxHost.press(this, "selectServer.select"); return true; }
            if (input.key() == 294) { KxHost.press(this, "selectServer.refresh"); return true; }   // F5 like vanilla
        }
        return KxHost.key(input, this::close);
    }
}
