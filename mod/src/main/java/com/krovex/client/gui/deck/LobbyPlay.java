package com.krovex.client.gui.deck;

import com.krovex.client.features.StreamerMode;
import com.krovex.client.gui.deck.DeckGfx.Grad;
import com.krovex.client.gui.deck.DeckHits.Cursor;
import com.krovex.client.gui.deck.DeckType.Style;
import com.krovex.client.gui.deck.LobbyGames.Server;
import com.krovex.client.gui.deck.LobbyGames.World;
import com.krovex.client.gui.deck.LobbyKit.Frame;
import com.krovex.client.gui.deck.LobbyKit.Look;
import java.nio.file.Files;
import java.util.List;
import java.util.Locale;

/** The Play bar (bottom middle): what the big button starts, the last ones, and whether that is a world or a server. */
final class LobbyPlay {
    private LobbyPlay() {}

    /**
     * What one frame shows; {@code blocked} = why this account cannot play online, or null; {@code hide} = addresses are hidden
     * (Streamer Mode); {@code problem} = why the worlds could not be read, or null.
     */
    record View(boolean multi, Server server, World world, List<Server> servers, List<World> worlds, int serverCount, int worldCount, boolean worldsLoaded, String blocked, boolean hide,
                boolean serversLoaded, String problem) {}

    /** null = not chosen yet: whatever was played last. */
    private static Boolean multi;
    private static String server = "", world = "";

    /** Puts this server / world on the Play bar (single click in the lists). */
    static void pick(Server s) { multi = true; server = key(s); }
    static void pick(World w) { multi = false; world = w.id(); }
    /** Is it the one on the bar now? */
    static boolean picked(Server s) {
        View v = seen;
        return v != null && v.multi && v.server != null && key(v.server).equals(key(s));
    }
    static boolean picked(World w) {
        View v = seen;
        return v != null && !v.multi && v.world != null && v.world.id().equals(w.id());
    }

    private static String key(Server s) { return s.address() + "\n" + s.name(); }

    private static View seen;

    // ------------------------------------------------------------------ from the game

    private static List<Server> from = List.of(), recent = List.of();

    static View live() {
        List<Server> all = LobbyGames.servers(), lan = LobbyGames.lan();
        if (all != from) {                                         // a new list after every answer, not every frame
            from = all;
            recent = LobbyGames.recentServers(TILES);
            if (recent.isEmpty()) recent = all.subList(0, Math.min(TILES, all.size()));
        }
        List<World> worlds = LobbyGames.worlds();                  // last played first

        Server s = find(all);
        if (s == null) s = find(lan);
        if (s == null) s = !recent.isEmpty() ? recent.getFirst() : lan.isEmpty() ? null : lan.getFirst();
        World w = null;
        for (World x : worlds) if (x.id().equals(world)) w = x;
        if (w == null && !worlds.isEmpty()) w = worlds.getFirst();

        boolean online = multi != null ? multi : s != null && (w == null ? LobbyGames.worldsLoaded() : s.lastPlayed() >= w.lastPlayed());
        var title = LobbyShell.get() == null ? null : LobbyShell.get().title();
        var why = title == null ? null : title.multiplayerDisabled();
        seen = new View(online, s, w, recent, worlds.subList(0, Math.min(TILES, worlds.size())), all.size(), worlds.size(), LobbyGames.worldsLoaded(), why == null ? null : why.getString(),
                StreamerMode.hidesAddresses(), LobbyGames.serversLoaded, LobbySaves.problem);
        return seen;
    }

    private static Server find(List<Server> in) {
        if (server.isEmpty()) return null;
        for (Server x : in) if (key(x).equals(server)) return x;
        return null;
    }

    // ------------------------------------------------------------------ the bar

    private static final int TILES = 3;
    private static final float PAD = 14, ICON = 56, TILE = 42, STEP = 48;

    static void draw(LobbyShell shell, Frame f, View v) {
        LobbyKit.Rect b = f.bar();
        float x = b.x(), cy = b.cy(), right = b.r() - PAD;
        boolean tight = b.w() < 680;                               // the drawer is open in a narrow window
        LobbyKit.panel(x, b.y(), b.w(), b.h(), 22);
        DeckHits.add("lb:play:bg", x, b.y(), b.w(), b.h(), Cursor.ARROW, null);

        boolean no = v.multi && v.blocked != null, none = v.multi ? v.server == null : v.world == null, wait = none && !(v.multi ? v.serversLoaded : v.worldsLoaded),
                bad = none && !wait && !v.multi && v.problem != null;
        String to = v.multi ? LobbyShell.SERVERS : LobbyShell.WORLDS;
        boolean there = shell.page().equals(to);

        // from the right: the button, the switch, then what there is still room for
        String go = no || wait || !none ? "Play" : bad ? "Retry" : v.multi ? "Add" : "Create";
        float gw = tight ? 118 : 136;                              // always the same: the switch must not move under the mouse
        right -= gw;
        LobbyKit.button("lb:play:go", go, bad ? LobbyKit.I_REFRESH : go.equals("Play") ? LobbyKit.I_PLAY : LobbyKit.I_PLUS, right, cy - 26, gw, 52, Look.PRIMARY, press(shell, v, no, none, wait, bad));
        float mw = tight ? 136 : 192;
        right -= 12 + mw;
        mode(v.multi, right, cy - 21, mw, 42, !tight);

        float tx = x + PAD + ICON + 14;
        if (!none && !(no && tight)) {
            right -= 10 + TILE;
            all(shell, there ? LobbyShell.PLAY : to, there, v.multi ? v.serverCount : v.worldCount, right, cy - TILE / 2);
            int n = no ? 0 : Math.clamp((int) ((right - 24 - tx - 176) / STEP), 0, v.multi ? v.servers.size() : v.worlds.size());
            if (n == 1) n = 0;                                     // the one on the bar alone says nothing new
            right -= n * STEP;
            for (int i = 0; i < n; i++) tile(f, v, i, right + i * STEP, cy - TILE / 2);
            right -= 14;
            DeckGfx.rect(right, cy - 18, 1, 36, LobbyKit.white(.10));
        }

        float tw = right - 14 - tx;
        String now = no || none ? "-" : v.multi ? v.server.address() : v.world.id();
        float in = DeckAnim.smooth("lb:play:in|" + v.multi + now, 0).to(1, 260);
        DeckGfx.pushAlpha(in);
        DeckGfx.pushOffset(0, 5 * (1 - in));
        if (no || none) nothing(v, no, wait, bad, x + PAD, cy, tx, tw);
        else if (v.multi) {
            serverIcon(v.server, x + PAD, cy - ICON / 2, ICON, 13);
            name(f, v.hide ? StreamerMode.place(v.server.name()) : v.server.name(), "", tx, cy, tw);
            status(v.server, tx, cy + 12, tw);
        } else {
            boolean can = v.world.canPlay();
            String note = can ? "" : LobbySaves.detail(v.world).note(), line = can ? v.world.line() : note.isEmpty() ? "Can't be opened" : note;
            float at = can ? 0 : 13;
            worldIcon(v.world, x + PAD, cy - ICON / 2, ICON, 13);
            if (!can) LobbyKit.dot(tx + 3.5f, cy + 12, LobbyKit.AMBER);
            boolean cut = LobbyKit.text(Style.L_SUB, line, tx + at, cy + 12, tw - at, LobbyKit.TEXT_2) < DeckType.width(Style.L_SUB, line);
            name(f, v.world.name(), cut ? line : "", tx, cy, tw);
        }
        DeckGfx.popOffset();
        DeckGfx.popAlpha();
    }

    /** What the big button does now; null = it is greyed out. */
    private static Runnable press(LobbyShell shell, View v, boolean no, boolean none, boolean wait, boolean bad) {
        if (no || wait) return null;
        if (bad) return LobbySaves::load;
        if (none) return v.multi ? shell::addServer : LobbySaves::create;
        if (v.multi) return () -> LobbyGames.join(v.server);
        return v.world.canPlay() ? () -> LobbyGames.play(v.world) : null;
    }

    /** The name of what is on the bar. When it or {@code line} (the cut line under it, or "") does not fit, the mouse on it shows them whole. */
    private static void name(Frame f, String name, String line, float x, float cy, float w) {
        boolean whole = LobbyKit.text(Style.L_HEAD, name, x, cy - 11, w, LobbyKit.WHITE) >= DeckType.width(Style.L_HEAD, name);
        if (whole && line.isEmpty()) return;
        float hv = LobbyKit.hover("lb:play:name");
        DeckHits.add("lb:play:name", x, cy - 22, w, line.isEmpty() ? 22 : 44, Cursor.ARROW, null);
        if (hv > .02f) card(f, name, line, x + w / 2, f.bar().y() + 9, hv);
    }

    /** No server or world to show: says why, in up to two lines. */
    private static void nothing(View v, boolean no, boolean wait, boolean bad, float x, float cy, float tx, float tw) {
        stand(v.multi ? LobbyKit.I_GLOBE : LobbyKit.I_WORLD, x, cy - ICON / 2, ICON);
        String head = no ? "Can't play online" : wait ? v.multi ? "Your servers" : "Your worlds" : bad ? "Couldn't read your worlds" : v.multi ? "No servers yet" : "No worlds yet";
        String line = no ? v.blocked : wait ? "Loading..." : bad ? v.problem : v.multi ? "Add one to play with others" : "Make one and start playing";
        List<String> lines = DeckType.wrap(Style.L_SUB, line, tw);
        boolean two = lines.size() > 1;
        LobbyKit.text(Style.L_HEAD, head, tx, cy - (two ? 18 : 11), tw, LobbyKit.WHITE);
        LobbyKit.text(Style.L_SUB, lines.isEmpty() ? "" : lines.getFirst(), tx, cy + (two ? 4 : 12), tw, LobbyKit.TEXT_2);
        if (two) LobbyKit.text(Style.L_SUB, String.join(" ", lines.subList(1, lines.size())), tx, cy + 20, tw, LobbyKit.TEXT_2);
    }

    private static void status(Server s, float x, float cy, float w) {
        LobbyGames.Detail d = LobbyGames.detail(s);
        boolean other = s.state() == LobbyGames.State.ONLINE && !d.version().isEmpty();
        LobbyKit.dot(x + 3.5f, cy, switch (s.state()) { case ONLINE -> other ? LobbyKit.AMBER : LobbyKit.GREEN; case OFFLINE -> LobbyKit.RED; default -> LobbyKit.MUTED; });
        x += 13;
        w -= 13;
        switch (s.state()) {
            case ONLINE -> LobbyKit.text(Style.L_SUB, d.lan() ? "World on your network" : other ? "Runs " + d.version() : players(s), x, cy, w, LobbyKit.TEXT_2);
            case OFFLINE -> {
                String id = "lb:play:again", again = "Try again";
                float aw = DeckType.width(Style.L_SUB_B, again), tw = LobbyKit.text(Style.L_SUB, "No answer", x, cy, w - aw - 10, LobbyKit.TEXT_2), ax = x + tw + 10;
                DeckType.draw(Style.L_SUB_B, again, ax, cy, DeckTheme.lerp(DeckTheme.lerp(LobbyKit.accent(), LobbyKit.WHITE, .35f), LobbyKit.WHITE, LobbyKit.hover(id)));
                DeckHits.add(id, ax - 4, cy - 10, aw + 8, 20, Cursor.HAND, LobbyGames::again);
            }
            default -> LobbyKit.text(Style.L_SUB, "Asking the server...", x, cy, w, LobbyKit.TEXT_2);
        }
    }

    private static String players(Server s) {
        return String.format(Locale.ROOT, s.ping() < 0 ? "%,d online" : "%,d online \u00b7 %d ms", s.players(), s.ping());
    }

    // ------------------------------------------------------------------ the parts of the bar

    /** Worlds | Servers. Light instead of the accent: the only bright thing on the bar is Play. */
    private static void mode(boolean servers, float x, float y, float w, float h, boolean icons) {
        float cw = (w - 8) / 2, at = DeckAnim.smooth("lb:play:mode#at", servers ? 1 : 0).to(servers ? 1 : 0, 260);
        DeckGfx.box(x, y, w, h, 13, DeckControls.solid(DeckTheme.a(0x000000, .30)), LobbyKit.white(.09), 0);
        DeckGfx.box(x + 4 + at * cw, y + 4, cw, h - 8, 10, DeckControls.solid(LobbyKit.white(.17)), LobbyKit.white(.10), LobbyKit.white(.10));
        for (int i = 0; i < 2; i++) {
            boolean on = i == 1 == servers, to = i == 1;
            String id = "lb:play:mode" + i, word = to ? "Servers" : "Worlds";
            float tw = DeckType.width(Style.L_BTN, word), all = tw + (icons ? 22 : 0), sx = x + 4 + cw * (i + .5f) - all / 2;
            int ink = DeckTheme.lerp(LobbyKit.MUTED, LobbyKit.WHITE, Math.max(to ? at : 1 - at, .7f * LobbyKit.hover(id)));
            if (icons) DeckGfx.icon(to ? LobbyKit.I_GLOBE : LobbyKit.I_WORLD, sx - 1, y + h / 2 - 8, 16, 1.8f, ink);
            DeckType.draw(Style.L_BTN, word, sx + (icons ? 22 : 0), y + h / 2, ink);
            DeckHits.add(id, x + 4 + cw * i, y, cw, h, on ? Cursor.ARROW : Cursor.HAND, on ? null : () -> multi = to);
        }
    }

    /** Opens the whole list, and leads back while it is open. */
    private static void all(LobbyShell shell, String to, boolean on, int count, float x, float y) {
        String id = "lb:play:all";
        float hv = LobbyKit.hover(id);
        DeckGfx.box(x, y, TILE, TILE, 12, DeckControls.solid(LobbyKit.white((on ? .17 : .07) + .08 * hv)), LobbyKit.white(.11 + .14 * hv), 0);
        String n = count > 999 ? "999+" : Integer.toString(count);
        DeckType.drawCentre(Style.L_SUB_B, "All", x + TILE / 2, y + 14.5f, LobbyKit.WHITE);
        DeckType.drawCentre(Style.L_SMALL, n, x + TILE / 2, y + 28.5f, LobbyKit.TEXT_2);
        DeckHits.add(id, x, y, TILE, TILE, Cursor.HAND, () -> shell.go(to));
    }

    private static String clicked = "";
    private static long clickedAt;

    /** A small picture of one of the last ones: a click puts it on the bar, a double click starts it. */
    private static void tile(Frame f, View v, int i, float x, float y) {
        String id = "lb:play:r" + i, name, line;
        float hv = LobbyKit.hover(id);
        boolean on, dim = false;
        Runnable pick, start;
        if (v.multi) {
            Server s = v.servers.get(i);
            on = v.server != null && key(s).equals(key(v.server));
            name = v.hide ? StreamerMode.place(s.name()) : s.name();
            dim = s.state() == LobbyGames.State.OFFLINE;
            line = dim ? "No answer" : s.state() == LobbyGames.State.ONLINE ? players(s) : "Asking...";
            pick = () -> pick(s);
            start = () -> LobbyGames.join(s);
        } else {
            World w = v.worlds.get(i);
            on = v.world != null && w.id().equals(v.world.id());
            name = w.name();
            line = w.line();
            pick = () -> pick(w);
            start = w.canPlay() ? () -> LobbyGames.play(w) : pick;
        }
        DeckGfx.pushAlpha(dim ? .5f + .3f * hv : on ? 1 : .82f + .18f * hv);
        if (v.multi) serverIcon(v.servers.get(i), x, y, TILE, 12);
        else worldIcon(v.worlds.get(i), x, y, TILE, 12);
        DeckGfx.popAlpha();
        DeckGfx.ring(x, y, TILE, TILE, 12, LobbyKit.white(.12 + .34 * hv));
        float at = LobbyKit.ease(id + "#on", on, 200);
        if (at > .01f) {
            DeckGfx.pushAlpha(at);
            DeckGfx.box(x + TILE / 2 - 7, y + TILE + 5, 14, 3, 1.5f, DeckControls.solid(LobbyKit.accent()), 0, 0);
            DeckGfx.popAlpha();
        }
        DeckHits.add(id, x, y, TILE, TILE, Cursor.HAND, () -> {
            long now = System.nanoTime();
            boolean twice = clicked.equals(id) && now - clickedAt < 400_000_000L;
            clicked = twice ? "" : id;
            clickedAt = now;
            (twice ? start : pick).run();
        });
        if (hv > .02f) card(f, name, line, x + TILE / 2, y - 12, hv);
    }

    /** A name and a line under it, above the bar. */
    private static void card(Frame f, String name, String line, float cx, float bottom, float a) {
        String n = LobbyKit.fit(Style.L_SUB_B, name, 420), l = LobbyKit.fit(Style.L_SMALL, line, 420);
        float w = Math.max(DeckType.width(Style.L_SUB_B, n), DeckType.width(Style.L_SMALL, l)) + 26, h = l.isEmpty() ? 30 : 44, x = Math.clamp(cx - w / 2, f.l() + 8, f.r() - 8 - w), y = bottom - h - 14 + 4 * (1 - a);
        DeckGfx.pushAlpha(a);
        LobbyKit.sheet(x, y, w, h, 11);
        DeckType.drawCentre(Style.L_SUB_B, n, x + w / 2, y + 15, LobbyKit.WHITE);
        if (!l.isEmpty()) DeckType.drawCentre(Style.L_SMALL, l, x + w / 2, y + 30, LobbyKit.TEXT_2);
        DeckGfx.popAlpha();
    }

    private static void serverIcon(Server s, float x, float y, float size, float r) {
        byte[] png = s.icon();
        if (png == null || !LobbyPics.draw("play|" + s.address() + "|" + png.length + "|" + System.identityHashCode(png), () -> LobbyPics.png(png), x, y, size, size, r))
            stand(LobbyKit.I_GLOBE, x, y, size);
    }

    private static void worldIcon(World w, float x, float y, float size, float r) {
        if (w.icon() == null || !LobbyPics.draw("play|" + w.id() + "|" + w.lastPlayed(), () -> LobbyPics.png(Files.newInputStream(w.icon())), x, y, size, size, r))
            stand(LobbyKit.I_WORLD, x, y, size);
    }

    private static Grad tile;

    /** The tile of something without a picture. */
    private static void stand(String icon, float x, float y, float size) {
        if (tile == null) tile = Grad.of(180, LobbyKit.white(.15), LobbyKit.white(.08));
        DeckGfx.box(x, y, size, size, size > 50 ? 13 : 12, tile, LobbyKit.white(.08), 0);
        DeckGfx.icon(icon, x + size * .28f, y + size * .28f, size * .44f, 1.8f, 0xFFE2E4EC);
    }
}
