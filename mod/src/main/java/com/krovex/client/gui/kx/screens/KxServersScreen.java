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

    private record Row(MultiplayerServerListWidget.Entry entry, String id, String name, String sub, String chip, WorldIcon icon) {}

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
                r = new Row(e, "server-" + i + "-" + s.address, s.name, s.address, status(s), KxHost.field(se, WorldIcon.class));
            } else if (e instanceof MultiplayerServerListWidget.LanServerEntry le) {
                LanServerInfo lan = KxHost.field(le, LanServerInfo.class);
                r = new Row(e, "lan-" + i, lan != null ? lan.getMotd() : "LAN World", net.minecraft.text.Text.translatable("lanServer.title").getString(), "LAN", null);
            } else {
                r = new Row(e, "scan-" + i, net.minecraft.text.Text.translatable("lanServer.scanning").getString(), "", "", null);
            }
            if (!q.isEmpty() && !(r.name.toLowerCase(Locale.ROOT).contains(q) || r.sub.toLowerCase(Locale.ROOT).contains(q))) continue;
            out.add(r);
        }
        return out;
    }

    /** "[Ping] ms · [Players] online" or the server's state. */
    private static String status(ServerInfo s) {
        return switch (s.getStatus()) {
            case SUCCESSFUL -> s.ping + " ms · " + (s.playerCountLabel == null ? "?" : s.playerCountLabel.getString()) + " online";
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
            Kx.text(Kx.fit(r.name, w - 100 - chipW, 16, 800), tx, ry + 18, 16, 800, 0xFFFFFFFF);
            if (!r.sub.isEmpty()) Kx.text(Kx.fit(r.sub, w - 100 - chipW, 13, 500), tx, ry + 42, 13, 500, 0xFFD6CCF7);
            if (!r.chip.isEmpty()) Kx.chip(r.chip, x + w - 14 - chipW, ry + rowH / 2 - 11);
            Kx.popAlpha();
            if (Kx.area(r.id, x, ry, w, rowH)) {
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
