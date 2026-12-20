package com.krovex.client.gui.kx.screens;

import com.krovex.client.gui.kx.Kx;
import com.krovex.client.gui.kx.KxPrefs;
import com.krovex.client.proxy.ProxyStore;
import com.krovex.client.proxy.ProxyStore.Proxy;
import com.krovex.client.proxy.ProxyStore.Type;
import com.krovex.client.proxy.ProxyTest;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.input.CharInput;
import net.minecraft.client.input.KeyInput;
import net.minecraft.text.Text;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The proxy manager, opened from the Proxy button on the Multiplayer screen. A switch turns the proxy on or off; the
 * list holds the saved proxies (click one to edit it); the editor adds, tests, uses and deletes them. One proxy is used
 * at a time, for every server ({@link com.krovex.client.proxy.ProxyRoute}). Classic look: the violet page; Scene look:
 * the landscape (KxHost.background).
 */
public final class KxProxyScreen extends Screen {
    private static final int OK = 0xFF86EFAC, BAD = 0xFFFCA5A5;

    private final Screen parent;
    private final long openedAt = System.nanoTime();

    /** The proxy open in the editor: null = none, "" = a new one. */
    private String editId;
    private String name = "", host = "", port = "", user = "", pass = "", message = "";
    private boolean messageBad;
    private Type type = Type.SOCKS5;
    private final Map<String, ProxyTest.Outcome> tests = new ConcurrentHashMap<>();
    private final Set<String> testing = ConcurrentHashMap.newKeySet();

    public KxProxyScreen(Screen parent) {
        super(Text.literal("Proxy"));
        this.parent = parent;
        Proxy first = ProxyStore.chosen();
        if (first != null) open(first);
    }

    @Override public void close() { client.setScreen(parent); }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        if (client.world != null && !KxPrefs.get().reduceBlur) context.applyBlur();
        KxHost.render(this, context, mouseX, mouseY, 900f, this::ui);
    }

    @Override public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta) { }

    private void ui() {
        float t = (System.nanoTime() - openedAt) / 1e9f;
        if (client.world != null) Kx.rect(0, 0, Kx.W, Kx.H, 0, 0xCC12072B);
        else KxHost.background(.45f);
        float[] pr = KxHost.fitPanel(1000, 732);
        float px = pr[0], py = pr[1], pw = pr[2], ph = pr[3], pad = 26;
        Kx.enter(t, .5f, 12, .97f, px + pw / 2, py + ph / 2);
        KxHost.panel(px, py, pw, ph);
        float x = px + pad, y = py + pad, w = pw - 2 * pad;
        KxHost.title("Proxy", "Join servers through a SOCKS or HTTP proxy", x, y);
        if (KxHost.btn("proxy-done", "Done", x + w - 140, y + 4, 140, 46, false, true)) close();
        y += 54 + 14;

        // ---------------- on / off
        List<Proxy> all = ProxyStore.all();
        Proxy active = ProxyStore.active(), chosen = ProxyStore.chosen();
        Kx.glass(x, y, w, 72, 18);
        Kx.text(active != null ? "Proxy is on" : "Proxy is off", x + 18, y + 14, 16, 800, 0xFFFFFFFF);
        String state = active != null ? "Every server you join or ping goes through " + label(active) + " (" + active.type().label + " " + shown(active) + ")"
                : all.isEmpty() ? "Add a proxy below to get started"
                : "You join servers directly. Turn this on to use " + label(chosen != null ? chosen : all.get(0));
        Kx.textFit(state, x + 18, y + 42, w - 18 - 56 - 30, 13, 500, Kx.SUB, false);
        if (!all.isEmpty()) {
            boolean on = Kx.toggle("proxy-on", x + w - 18 - 56, y + 14, active != null);
            if (on != (active != null)) ProxyStore.setOn(on);
        }
        y += 72 + 18;

        // ---------------- the list and the editor (side by side, or one under the other in a narrow window)
        float footH = 36, bodyH = py + ph - pad - footH - 10 - y;
        if (w >= 720) {
            float gap = 20, lw = (w - gap) * .46f, ew = w - gap - lw;
            float off = Kx.beginScroll("proxy-list", x, y, lw, bodyH, listHeight(all));
            list(all, active, x, y - off, listHeight(all) > bodyH ? lw - 10 : lw);
            Kx.endScroll();
            float ex = x + lw + gap;
            off = Kx.beginScroll("proxy-edit", ex, y, ew, bodyH, editorHeight());
            editor(ex, y - off, editorHeight() > bodyH ? ew - 10 : ew, active);
            Kx.endScroll();
        } else {
            float content = listHeight(all) + 24 + editorHeight();
            float off = Kx.beginScroll("proxy-all", x, y, w, bodyH, content);
            float cw = content > bodyH ? w - 10 : w;
            list(all, active, x, y - off, cw);
            editor(x, y - off + listHeight(all) + 24, cw, active);
            Kx.endScroll();
        }

        String note = "Worlds on this PC and your home network always connect directly. Server names are looked up by your PC. "
                + "Passwords are saved on this PC, scrambled but not encrypted.";
        List<String> lines = Kx.wrap(note, w, 12, 500);
        float ny = py + ph - pad - footH + (footH - lines.size() * 16) / 2;
        for (int i = 0; i < Math.min(2, lines.size()); i++) Kx.text(lines.get(i), x, ny + i * 16, 12, 500, Kx.SUB);
        Kx.endEnter();
    }

    private static String label(Proxy p) { return p.name().isBlank() ? shown(p) : p.name(); }

    /** The address, hidden in Streamer Mode. */
    private static String shown(Proxy p) { return com.krovex.client.features.StreamerMode.address(p.address()); }

    // ------------------------------------------------------------------ the list

    private static final float ROW = 70, ROW_GAP = 10, LIST_HEAD = 44;

    private static float listHeight(List<Proxy> all) { return LIST_HEAD + (all.isEmpty() ? 84 : all.size() * (ROW + ROW_GAP) - ROW_GAP); }

    private void list(List<Proxy> all, Proxy active, float x, float y, float w) {
        Kx.text("YOUR PROXIES", x, y + 12, 11, 800, Kx.SUB);
        if (KxHost.btn("proxy-add", "Add proxy", x + w - 130, y, 130, 36, false, true)) openNew();
        y += LIST_HEAD;
        if (all.isEmpty()) {
            Kx.glass(x, y, w, 84, 18);
            Kx.textC("No proxies yet", x + w / 2, y + 20, Kx.sz(15), 800, 0xFFFFFFFF, Kx.Font.BODY);
            Kx.textC("Press Add proxy and type its address", x + w / 2, y + 46, Kx.sz(12), 500, Kx.SUB, Kx.Font.BODY);
            return;
        }
        for (int i = 0; i < all.size(); i++) {
            Proxy p = all.get(i);
            float ry = y + i * (ROW + ROW_GAP);
            String id = "proxy-row-" + p.id();
            boolean open = p.id().equals(editId), using = active != null && active.id().equals(p.id());
            boolean over = Kx.hover(id, x, ry, w, ROW);
            Kx.glass(x, ry, w, ROW, 16);
            if (Kx.fade(id + "#h", over, .15f) > 0 && !open) Kx.rect(x, ry, w, ROW, 16, 0x14FFFFFF);
            if (open) Kx.outline(x, ry, w, ROW, 16, 1, 0xFFC4B5FD);
            float chips = Kx.chipW(p.type().label, 11) + (using ? 8 + Kx.chipW("In use", 11) : 0);
            Kx.textFit(label(p), x + 16, ry + 12, w - 32 - chips - 10, 15, 800, 0xFFFFFFFF, false);
            float cx = x + w - 16 - chips;
            if (using) cx += Kx.chip("In use", cx, ry + 10, 0xCC7C3AED, 11) + 8;
            Kx.chip(p.type().label, cx, ry + 10);
            String line = shown(p) + (p.login() && !com.krovex.client.features.StreamerMode.hidesAddresses() ? (p.type() == Type.SOCKS4 ? " · user id " : " · login ") + p.user() : "");
            ProxyTest.Outcome o = tests.get(p.id());
            if (testing.contains(p.id())) line += " · testing…";
            Kx.textFit(line, x + 16, ry + 38, w - 32, 12, 500, Kx.SUB, false);
            if (o != null && !testing.contains(p.id())) Kx.textFit(o.text(), x + 16, ry + 54, w - 32, 11, 600, o.ok() ? OK : BAD, false);
            if (Kx.area(id, x, ry, w, ROW)) open(p);
        }
    }

    // ------------------------------------------------------------------ the editor

    private float editorHeight() {
        if (editId == null) return 130;
        float h = 34 + 80 + 78 + 80 + 80;                 // title, name, type, host + port, user
        if (type != Type.SOCKS4) h += 80;                  // password
        return h + 46 + 34;                                // buttons, message
    }

    private void editor(float x, float y, float w, Proxy active) {
        if (editId == null) {
            Kx.glass(x, y, w, 130, 18);
            Kx.textC("Pick a proxy to edit it", x + w / 2, y + 26, Kx.sz(15), 800, 0xFFFFFFFF, Kx.Font.BODY);
            Kx.textC("or add a new one", x + w / 2, y + 50, Kx.sz(12), 500, Kx.SUB, Kx.Font.BODY);
            if (KxHost.btn("proxy-add2", "Add proxy", x + w / 2 - 75, y + 74, 150, 40, false, true)) openNew();
            return;
        }
        Kx.text(editId.isEmpty() ? "New proxy" : "Edit proxy", x, y + 4, 16, 800, 0xFFFFFFFF);
        y += 34;
        name = KxHost.input("proxy-name", "Name (optional)", name, "My proxy", x, y, w, 40);
        y += 80;
        Kx.text("Type", x, y, 13, 800, 0xFFFFFFFF);
        Type[] types = Type.values();
        float tw = (w - 2 * 8) / 3;
        for (int i = 0; i < types.length; i++) {
            boolean sel = types[i] == type;
            if (Kx.pill("proxy-type-" + i, types[i].label, x + i * (tw + 8), y + 22, tw, 44, sel ? Kx.Pill.WHITE : Kx.Pill.GLASS, 14, true) && !sel) {
                type = types[i];
                message = "";
            }
        }
        y += 78;
        float portW = Math.min(130, w * .3f);
        host = KxHost.input("proxy-host", "Address", host, "proxy.example.com", x, y, w - portW - 10, 253);
        port = KxHost.input("proxy-port", "Port", port, String.valueOf(type.port), x + w - portW, y, portW, 5).replaceAll("[^0-9]", "");
        y += 80;
        user = KxHost.input("proxy-user", type == Type.SOCKS4 ? "User id (optional)" : "Username (optional)", user, "", x, y, w, 255);
        y += 80;
        if (type != Type.SOCKS4) {
            Kx.text("Password (optional)", x, y, 13, 800, 0xFFFFFFFF);
            pass = Kx.secret("proxy-pass", pass, "", x, y + 22, w, 46, 14, null, 255);
            y += 80;
        }

        boolean saved = !editId.isEmpty();
        boolean using = saved && active != null && active.id().equals(editId);
        String key = saved ? editId : "new";
        int n = saved ? 4 : 3;
        float bw = (w - (n - 1) * 8) / n;
        if (KxHost.btn("proxy-save", "Save", x, y, bw, 46, true, true)) save();
        if (KxHost.btn("proxy-test", testing.contains(key) ? "Testing…" : "Test", x + bw + 8, y, bw, 46, false, !testing.contains(key))) test(key);
        if (KxHost.btn("proxy-use", using ? "Stop using" : "Use", x + 2 * (bw + 8), y, bw, 46, false, true)) {
            if (using) ProxyStore.setOn(false);
            else {
                Proxy p = save();
                if (p != null) { ProxyStore.use(p.id()); say("Proxy on: " + label(p), false); }
            }
        }
        if (saved && KxHost.btn("proxy-delete", "Delete", x + 3 * (bw + 8), y, bw, 46, false, true)) {
            String id = editId;
            Proxy p = ProxyStore.byId(id);
            Kx.confirmDanger("Delete this proxy?", p == null ? "" : label(p) + " will be removed from your list.", "Delete", () -> {
                ProxyStore.remove(id);
                tests.remove(id);
                editId = null;
                message = "";
            });
        }
        y += 46 + 10;
        ProxyTest.Outcome o = tests.get(key);
        String line = !message.isEmpty() ? message : testing.contains(key) ? "Testing…" : o != null ? o.text() : "";
        int colour = !message.isEmpty() ? (messageBad ? BAD : OK) : o != null && !testing.contains(key) ? (o.ok() ? OK : BAD) : Kx.SUB;
        if (!line.isEmpty()) Kx.textFit(line, x, y, w, 12, 600, colour, false);
    }

    private void open(Proxy p) {
        editId = p.id();
        name = p.name();
        type = p.type();
        host = p.host();
        port = String.valueOf(p.port());
        user = p.user();
        pass = p.pass();
        message = "";
        Kx.clearFocus();
    }

    private void openNew() {
        editId = "";
        name = host = port = user = pass = message = "";
        type = Type.SOCKS5;
        Kx.clearFocus();
    }

    private void say(String text, boolean bad) { message = text; messageBad = bad; }

    /** The proxy as typed, or null (and a message) when something is missing. */
    private Proxy draft() {
        String h = host.strip();
        int scheme = h.indexOf("://");
        if (scheme >= 0) h = h.substring(scheme + 3);
        while (h.endsWith("/")) h = h.substring(0, h.length() - 1);
        String p = port;
        int colon = h.lastIndexOf(':');                   // "host:port" typed in the address box
        if (colon > 0 && h.indexOf(':') == colon && p.isEmpty()) { p = h.substring(colon + 1).replaceAll("[^0-9]", ""); h = h.substring(0, colon); }
        if (h.startsWith("[") && h.endsWith("]")) h = h.substring(1, h.length() - 1);
        if (h.isEmpty()) { say("Type the proxy's address", true); return null; }
        if (h.chars().anyMatch(Character::isWhitespace)) { say("The address cannot have spaces", true); return null; }
        int number;
        try {
            number = p.isEmpty() ? type.port : Integer.parseInt(p);
        } catch (NumberFormatException e) {
            number = -1;
        }
        if (number < 1 || number > 65535) { say("The port must be a number from 1 to 65535", true); return null; }
        host = h;
        port = String.valueOf(number);
        String id = editId == null || editId.isEmpty() ? UUID.randomUUID().toString() : editId;
        return new Proxy(id, name.strip(), type, h, number, user.strip(), type == Type.SOCKS4 ? "" : pass);
    }

    private Proxy save() {
        Proxy p = draft();
        if (p == null) return null;
        boolean fresh = editId == null || editId.isEmpty();
        ProxyStore.put(p);
        if (fresh && tests.containsKey("new")) tests.put(p.id(), tests.remove("new"));
        editId = p.id();
        say("Saved", false);
        return p;
    }

    private void test(String key) {
        Proxy p = draft();
        if (p == null) return;
        message = "";
        tests.remove(key);
        testing.add(key);
        ProxyTest.run(p).thenAccept(o -> {
            tests.put(key, o);
            testing.remove(key);
        });
    }

    // ------------------------------------------------------------------ input

    @Override public boolean mouseClicked(Click click, boolean doubled) { return KxHost.click(click); }
    @Override public boolean mouseReleased(Click click) { return KxHost.release(click); }
    @Override public boolean mouseScrolled(double x, double y, double h, double v) { return KxHost.scroll(v); }
    @Override public boolean mouseDragged(Click click, double dx, double dy) { return true; }
    @Override public boolean charTyped(CharInput input) { return KxHost.chars(input); }
    @Override public boolean keyPressed(KeyInput input) { return KxHost.key(input, this::close); }
}
