package com.krovex.client.gui.deck;

import com.krovex.client.features.StreamerMode;
import com.krovex.client.gui.deck.DeckHits.Cursor;
import com.krovex.client.gui.deck.DeckType.Style;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.input.KeyInput;
import net.minecraft.client.network.ServerAddress;
import net.minecraft.client.network.ServerInfo;

/** Add a server, change one, or join an address directly: a small form over the Servers page. */
final class LobbyServerForm {
    private enum Kind { ADD, EDIT, DIRECT }
    private static final ServerInfo.ResourcePackPolicy[] PACKS = {ServerInfo.ResourcePackPolicy.PROMPT, ServerInfo.ResourcePackPolicy.ENABLED, ServerInfo.ResourcePackPolicy.DISABLED};
    private static final String[] PACK_NAMES = {"Ask me", "Always", "Never"};
    private static final int ENTER = 257, PAD_ENTER = 335, TAB = 258;

    private final Kind kind;
    private final ServerInfo entry;
    private final DeckLine name = new DeckLine(64), address = new DeckLine(128);
    private final Runnable close;
    private final long openedAt = System.nanoTime();
    private DeckLine focus;
    private int packs;

    private LobbyServerForm(Kind kind, ServerInfo entry, Runnable close) {
        this.kind = kind;
        this.entry = entry;
        this.close = close;
    }

    static LobbyServerForm add(Runnable close) {
        LobbyServerForm f = new LobbyServerForm(Kind.ADD, null, close);
        f.focus = f.address;
        return f;
    }

    static LobbyServerForm edit(ServerInfo entry, Runnable close) {
        LobbyServerForm f = new LobbyServerForm(Kind.EDIT, entry, close);
        f.name.set(entry.name);
        f.address.set(entry.address);
        for (int i = 0; i < PACKS.length; i++) if (PACKS[i] == entry.getResourcePackPolicy()) f.packs = i;
        f.focus = f.name;
        return f;
    }

    static LobbyServerForm direct(Runnable close) {
        LobbyServerForm f = new LobbyServerForm(Kind.DIRECT, null, close);
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc != null && mc.options.lastServer != null && !StreamerMode.hidesAddresses()) f.address.set(mc.options.lastServer.trim());
        f.focus = f.address;
        return f;
    }

    private String typed() { return address.text().trim(); }
    private boolean ready() { return !typed().isEmpty() && typed().indexOf(' ') < 0 && ServerAddress.isValid(typed()); }

    private void done() {
        if (!ready()) return;
        String n = name.text().trim();
        if (n.isEmpty()) n = "Minecraft Server";
        close.run();
        switch (kind) {
            case ADD -> LobbyGames.add(n, typed(), PACKS[packs]);
            case EDIT -> LobbyGames.edit(entry, n, typed(), PACKS[packs]);
            case DIRECT -> LobbyGames.direct(typed());
        }
    }

    void key(KeyInput in) {
        if (in.key() == ENTER || in.key() == PAD_ENTER) done();
        else if (in.key() == TAB && kind != Kind.DIRECT) focus = focus == name ? address : name;
        else focus.key(in);
    }

    void type(String s) { focus.type(s); }

    /** Over the page's panel (x, y, w, h). */
    void draw(float x, float y, float w, float h) {
        float in = DeckAnim.reduced() ? 1 : DeckAnim.out(Math.clamp((System.nanoTime() - openedAt) / 2e8f, 0, 1));
        DeckGfx.pushAlpha(in);
        DeckGfx.box(x, y, w, h, 20, DeckControls.solid(0xA6060710), 0, 0);
        DeckHits.add("sf:veil", x, y, w, h, Cursor.ARROW, null);      // a stray click does not lose what was typed
        boolean direct = kind == Kind.DIRECT;
        float fw = Math.min(420, w - 32), fh = direct ? 214 : 380, fx = x + (w - fw) / 2, fy = y + Math.max(16, (h - fh) * .42f), ix = fx + 24, iw = fw - 48;
        DeckGfx.pushOffset(0, 10 * (1 - in));
        LobbyKit.sheet(fx, fy, fw, fh, 20);
        DeckHits.add("sf:sheet", fx, fy, fw, fh, Cursor.ARROW, null);
        LobbyKit.text(Style.L_TITLE, switch (kind) { case ADD -> "Add a server"; case EDIT -> "Edit server"; case DIRECT -> "Direct connect"; }, ix, fy + 34, LobbyKit.WHITE);
        LobbyKit.icon("sf:x", LobbyKit.I_CLOSE, fx + fw - 32, fy + 34, 32, null, false, 0, close);
        float ty = fy + 66;
        if (!direct) {
            label("Name", ix, ty);
            LobbyKit.field("sf:name", name, "Minecraft Server", null, ix, ty + 14, iw, 38, focus == name, () -> focus = name);
            ty += 72;
        }
        label("Address", ix, ty);
        boolean masked = StreamerMode.hidesAddresses() && focus != address && !typed().isEmpty();
        LobbyKit.field("sf:address", masked ? MASK : address, "play.example.net", null, ix, ty + 14, iw, 38, focus == address, () -> focus = address);
        boolean wrong = !typed().isEmpty() && !ready();
        if (wrong || direct) LobbyKit.text(Style.L_SUB, wrong ? "That address does not look right" : "Joins without adding it to your list", ix, ty + 66, iw, wrong ? LobbyKit.RED : LobbyKit.MUTED);
        if (!direct) {
            ty += 98;
            label("Resource packs from this server", ix, ty);
            LobbyKit.segments("sf:packs", PACK_NAMES, packs, ix, ty + 14, iw, 36, i -> packs = i);
        }
        float by = fy + fh - 24 - 40, bw = (iw - 10) / 2;
        LobbyKit.button("sf:cancel", "Cancel", null, ix, by, bw, 40, LobbyKit.Look.GLASS, close);
        LobbyKit.button("sf:ok", switch (kind) { case ADD -> "Add server"; case EDIT -> "Save"; case DIRECT -> "Join"; }, null, ix + bw + 10, by, bw, 40, LobbyKit.Look.PRIMARY, ready() ? this::done : null);
        DeckGfx.popOffset();
        DeckGfx.popAlpha();
    }

    private static final DeckLine MASK = new DeckLine(64);
    static { MASK.set("Hidden by Streamer Mode"); }

    private static void label(String s, float x, float cy) { LobbyKit.text(Style.L_SUB_B, s, x, cy, LobbyKit.TEXT_2); }
}
