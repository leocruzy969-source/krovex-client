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
        KxHost.background(.4f);
        float px = 200 + KxHost.ox(), py = 56, pw = 1040, ph = 744, pad = 26;
        Kx.enter(t, .5f, 12, .97f, px + pw / 2, py + ph / 2);
        KxHost.panel(px, py, pw, ph);
        float x = px + pad, w = pw - 2 * pad, y = py + pad;
        KxHost.title("Multiplayer", "Pick a server to join", x, y);
        search = Kx.field("servers-search", search, "Search servers", x + w - 320, y + 4, 320, 44, 22, null, 64);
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
        KxCorner.draw(this);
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
                r = new Row(e, "server-" + i + "-" + s.address, s.name, sub(s), status(s), KxHost.field(se, WorldIcon.class), s);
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
            if (!motd.isEmpty()) return motd;
        }
        return s.address;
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
