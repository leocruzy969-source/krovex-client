package com.krovex.client.gui.deck;

import com.krovex.client.KrovexClientMod;
import com.krovex.client.gui.deck.DeckGfx.Grad;
import com.krovex.client.gui.deck.DeckHits.Cursor;
import com.krovex.client.gui.deck.DeckType.Style;
import com.krovex.client.gui.deck.LobbyKit.Entry;
import com.krovex.client.gui.deck.LobbyKit.Look;
import com.krovex.client.gui.deck.LobbyPlaceCard.Info;
import com.krovex.client.gui.kx.KxPrefs;
import com.krovex.client.gui.kx.menu.KxMenuScreen;
import com.krovex.client.lobby.LobbyPlaces;
import com.krovex.client.lobby.LobbyPlaces.Place;
import com.krovex.client.lobby.LobbyScene;
import com.krovex.client.lobby.LobbyStage;
import com.krovex.client.lobby.live.LobbyLive;
import com.krovex.client.lobby.place.SpawnStore;
import com.krovex.client.sky.SkyPreset;
import com.krovex.client.sky.SkyPresetStore;
import com.krovex.client.sky.SkyPreviews;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/** "Places" beside the rail: where the lobby is (Krovex places and the spawns of your servers), and on a second tab the sky. A click changes it at once. */
final class LobbyChooser {
    private LobbyChooser() {}

    /**
     * What it shows; {@code sky} = a preset's id, {@code broken} = the 3D lobby cannot be
     * drawn here. {@code infos} by place key; {@code saving} = joining a server adds its spawn; {@code reading} = the list is not there yet.
     */
    record View(String place, List<Place> places, List<Place> servers, String sky, List<SkyPreset> skies, boolean broken, Map<String, Info> infos, boolean saving, boolean reading) {
        /** The place on screen: a spawn that is gone shows the first built-in one, the way the stage does it. */
        boolean on(Place p) {
            if (p.key().equals(place)) return p.ready();
            return p.key().equals(LobbyScene.KEYS[0]) && LobbyPlaces.server(place) && !reading && servers.stream().noneMatch(s -> s.key().equals(place) && s.ready());
        }
    }

    // ------------------------------------------------------------------ from the game

    private record Servers(List<Place> list, Map<String, Info> infos) {}
    private static Servers servers;
    private static CompletableFuture<Servers> reading;
    private static long readAt;

    static View live(boolean broken) {
        read();
        List<SkyPreset> skies = new ArrayList<>();
        String sky = "vanilla";
        SkyPresetStore store = KrovexClientMod.skyPresetStore();
        if (store != null) {
            skies.addAll(store.all());
            if (skies.stream().noneMatch(SkyPreset::isVanilla)) skies.addFirst(SkyPreset.vanilla());
            if (store.enabled()) sky = id(store.active());
        }
        Servers s = servers;
        return new View(LobbyStage.get().scene(), LobbyPlaces.builtIn(), s == null ? List.of() : s.list, sky, skies, broken,
                s == null ? Map.of() : s.infos, KxPrefs.get().lobbyServers, s == null || !LobbyGames.serversLoaded);
    }

    /** The servers a few times a second, in the background: the store may be busy writing a spawn. */
    private static void read() {
        if (reading != null && reading.isDone()) {
            if (!reading.isCompletedExceptionally()) servers = reading.join();
            reading = null;
        }
        long now = System.nanoTime();
        if (reading != null || servers != null && now - readAt < 300_000_000L) return;
        readAt = now;
        List<LobbyGames.Server> list = LobbyGames.servers();
        Map<LobbyGames.Server, String> icons = new java.util.IdentityHashMap<>();
        for (LobbyGames.Server s : list) icons.put(s, LobbyGames.detail(s).iconKey());
        reading = CompletableFuture.supplyAsync(() -> collect(list, icons));
    }

    /** The list as Minecraft has it, then saved spawns of servers that are not on it (any more), so those can be picked and deleted too. */
    private static Servers collect(List<LobbyGames.Server> list, Map<LobbyGames.Server, String> icons) {
        List<LobbyPlaces.Server> all = new ArrayList<>();
        Map<String, LobbyGames.Server> known = new HashMap<>();
        for (LobbyGames.Server s : list) {
            all.add(new LobbyPlaces.Server(s.name(), s.address()));
            known.putIfAbsent(LobbyPlaces.key(s.address()), s);
        }
        Map<String, Info> infos = new HashMap<>();
        known.forEach((key, s) -> infos.put(key, new Info(0, false, true, s.icon(), icons.get(s))));
        for (SpawnStore.Entry e : SpawnStore.all()) {
            String key = LobbyPlaces.key(e.address());
            LobbyGames.Server s = known.get(key);
            if (s == null) all.add(new LobbyPlaces.Server(e.name(), e.address()));
            infos.put(key, new Info(e.saved(), e.again(), s != null, s == null ? null : s.icon(), s == null ? "" : icons.get(s)));
        }
        return new Servers(LobbyPlaces.servers(all), infos);
    }

    // ------------------------------------------------------------------ the panel

    /** How wide the panel is. */
    static final float W = 372;
    private static final float PAD = 18, HEAD = 104, GAP = 8;
    private static final String[] TABS = {"Place", "Sky"};
    private static final LobbyKit.Scroll SCROLL = new LobbyKit.Scroll();
    private static long at;
    private static int tab;
    /** Frames until the list moves to what is picked (0 = done), and where that was drawn last. */
    private static int follow;
    private static float pickedEnd;

    static void opened() {
        at = System.nanoTime();
        tab = 0;
        readAt = 0;
        follow = 3;
        SCROLL.top();
        LobbyPlaceCard.again();
    }

    static boolean wheel(float mx, float my, float amount) { return SCROLL.wheel(mx, my, amount); }

    private static void tab(int to) {
        tab = to;
        follow = 3;
        SCROLL.top();
    }

    /** {@code r} = where it may be; it is as high as what it shows. */
    static void draw(LobbyShell shell, LobbyKit.Rect r, View s) {
        float a = DeckAnim.reduced() ? 1 : DeckAnim.out(Math.clamp((System.nanoTime() - at) / 2.4e8f, 0, 1));
        float x = r.x(), y = r.y(), w = r.w(), in = w - 2 * PAD, content = content(s, in), h = Math.min(r.h(), HEAD + content);
        DeckGfx.pushAlpha(a);
        DeckGfx.pushOffset(-18 * (1 - a), 0);
        LobbyKit.sheet(x, y, w, h, 20);
        DeckHits.add("lb:ch:bg", x, y, w, h, Cursor.ARROW, null);
        DeckType.draw(Style.L_TITLE, "Places", x + PAD, y + 30, LobbyKit.WHITE);
        LobbyKit.icon("lb:ch:x", LobbyKit.I_CLOSE, x + w - 28, y + 29, 32, null, false, 0, () -> shell.chooser(false));
        LobbyKit.segments("lb:ch:tab", TABS, tab, x + PAD, y + 56, in, 36, LobbyChooser::tab);

        float cy = SCROLL.begin(x, y + HEAD - 4, w, h - HEAD - 2) + 4, line = LobbyKit.ease("lb:ch:line", cy < y + HEAD - 2, 140);
        pickedEnd = 0;
        if (tab == 0) places(shell, s, x + PAD, cy, in);
        else skies(shell, s, x + PAD, cy, in);
        SCROLL.end(content - 2);
        if (line > .01f) DeckGfx.rect(x + 1, y + HEAD - 5, w - 2, 1, LobbyKit.white(.12 * line));
        if (follow > 0 && !(tab == 0 && s.reading) && --follow == 0) SCROLL.by(Math.max(0, pickedEnd + 14 - (y + h - 6)));
        DeckGfx.popOffset();
        DeckGfx.popAlpha();
    }

    private static float content(View s, float w) {
        if (tab == 1) return 4 + PAD + (s.skies.size() + 2) / 3 * (skyH(w) + GAP) + 4 + 36;
        return 4 + PAD + (s.broken ? EMPTY_H + 44 : 24 + big(w) + GAP + small(w) + 18 + 24 + SAVE_H + 8 + (s.servers.isEmpty() ? EMPTY_H + 44 : s.servers.size() * (LobbyPlaceCard.ROW_H + 6) - 6));
    }

    /** Heights of the cards two and three in a row. */
    private static float big(float w) { return Math.round((w - GAP) / 2 * .5625f); }
    private static float small(float w) { return Math.round((w - 2 * GAP) / 3 * .5625f); }
    private static float skyH(float w) { return Math.round((w - 2 * GAP) / 3 * .62f); }

    /** A small heading; {@code line} on the right may be empty. */
    private static float heading(String s, String line, float x, float y, float w) {
        DeckType.draw(Style.L_SUB_B, s, x, y + 8, LobbyKit.TEXT_2);
        if (!line.isEmpty()) DeckType.drawRight(Style.L_SUB, LobbyKit.fit(Style.L_SUB, line, w - DeckType.width(Style.L_SUB_B, s) - 14), x + w, y + 8, LobbyKit.MUTED);
        return y + 24;
    }

    // ------------------------------------------------------------------ places

    private static final float EMPTY_H = 176, SAVE_H = 46;

    private static void places(LobbyShell shell, View s, float x, float y, float w) {
        if (s.broken) {
            LobbyKit.empty(LobbyKit.I_PIN, "The 3D lobby can't be shown", "Something went wrong while drawing it, so there are no places to pick. It is tried again the next time Minecraft starts.", x + w / 2, y + 80, w - 40);
            LobbyKit.button("lb:ch:title", "Pick another title screen", null, x + w / 2 - 105, y + EMPTY_H + 4, 210, 36, Look.GLASS, shell::titles);
            return;
        }
        String line = "";                                          // what the mouse is on, else where you are
        for (Place p : s.places) if (s.on(p)) line = p.line();
        for (Place p : s.places) if (DeckHits.isTop("lb:ch:" + p.key())) line = p.line();
        y = heading("Krovex places", line, x, y, w);
        float cw = (w - GAP) / 2, sw = (w - 2 * GAP) / 3, bh = big(w), sh = small(w);
        for (int i = 0; i < s.places.size(); i++) {                // two big ones, the rest under them
            Place p = s.places.get(i);
            boolean top = i < 2;
            float cx = top ? x + i * (cw + GAP) : x + (i - 2) * (sw + GAP), ry = top ? y : y + bh + GAP;
            if (SCROLL.sees(ry, bh)) LobbyPlaceCard.picture("lb:ch:" + p.key(), p.label(), cx, ry, top ? cw : sw, top ? bh : sh, s.on(p), () -> pick(p, s),
                    (px, py, pw, ph, r) -> LobbyPlaceCard.place(p, Info.NONE, px, py, pw, ph, r));
        }
        y += bh + GAP + sh + 18;

        int saved = (int) s.servers.stream().filter(Place::ready).count();
        y = heading("Your servers", s.servers.isEmpty() ? "" : saved + " of " + s.servers.size() + " saved", x, y, w);
        saving(s, x, y, w);
        y += SAVE_H + 8;
        if (s.servers.isEmpty()) {
            if (s.reading) { DeckType.drawCentre(Style.L_SUB, "Reading your servers\u2026", x + w / 2, y + 40, LobbyKit.MUTED); return; }
            LobbyKit.empty(LobbyKit.I_GLOBE, "No servers yet", "Add a server and join it once. The spawn you arrive at becomes a place here.", x + w / 2, y + 84, w - 60);
            LobbyKit.button("lb:ch:servers", "Open servers", null, x + w / 2 - 70, y + EMPTY_H - 8, 140, 36, Look.GLASS, () -> shell.go(LobbyShell.SERVERS));
            return;
        }
        for (Place p : s.servers) {
            if (SCROLL.sees(y, LobbyPlaceCard.ROW_H)) {
                Info info = s.infos.getOrDefault(p.key(), Info.NONE);
                LobbyPlaceCard.server("lb:ch:" + p.key(), p, info, s.saving, x, y, w, s.on(p), () -> pick(p, s), (mx, my) -> LobbyKit.menu(mx, my, menu(p, info, s)));
            }
            if (s.on(p)) pickedEnd = y + LobbyPlaceCard.ROW_H;
            y += LobbyPlaceCard.ROW_H + 6;
        }
    }

    /** The switch: may joining a server add its spawn? */
    private static void saving(View s, float x, float y, float w) {
        String id = "lb:ch:save";
        float hv = LobbyKit.hover(id);
        if (hv > 0) DeckGfx.box(x - 8, y, w + 16, SAVE_H, 12, DeckControls.solid(LobbyKit.white(.05 * hv)), 0, 0);
        LobbyKit.text(Style.L_ROW, "Save server spawns", x, y + 15, w - 56, LobbyKit.WHITE);
        LobbyKit.text(Style.L_SUB, s.saving ? "Only the blocks, and only on this PC" : "Off: joining a server adds no place", x, y + 32, w - 56, LobbyKit.MUTED);
        DeckControls.toggle(x + w - 40, y + SAVE_H / 2 - 12, LobbyKit.ease(id + "#on", s.saving, 160));
        DeckHits.add(id, x - 8, y, w + 16, SAVE_H, Cursor.HAND, () -> saving(!s.saving));
    }

    private static void saving(boolean on) {
        KxPrefs.get().lobbyServers = on;
        KxPrefs.get().save();
    }

    /** Why the picture does not change now; {@code p} null = a sky. */
    private static void shared(Place p) {
        if (LobbyLive.visiting()) LobbyKit.toast("Saved for your own Lobby. You see it when you are home again.");
        else if (p != null && LobbyPlaces.server(p.key()) && LobbyLive.hosting())
            LobbyKit.toast("Server spawns stay on this PC. Everybody sees " + LobbyScene.LABELS[0] + " while your Lobby is open.");
    }

    private static void pick(Place p, View s) {
        if (p.ready()) {
            if (!p.key().equals(LobbyStage.get().scene())) { LobbyStage.get().scene(p.key()); shared(p); }
            return;
        }
        LobbyGames.Server server = listed(p);
        if (server == null) return;                                // taken off the list a moment ago
        LobbyKit.ask("Join " + p.label() + "?", s.saving ? "Stay a few seconds after you arrive. The blocks around the spawn are saved on this PC and become a place of your Lobby."
                : "Saving server spawns is off. This turns it on and joins. Stay a few seconds after you arrive: the blocks around the spawn become a place of your Lobby. They stay on this PC.", s.saving ? "Join" : "Turn on and join", false, () -> {
            if (!s.saving) saving(true);
            LobbyGames.join(server);
        });
    }

    private static LobbyGames.Server listed(Place p) {
        for (LobbyGames.Server s : LobbyGames.servers()) if (LobbyPlaces.key(s.address()).equals(p.key())) return s;
        return null;
    }

    private static List<Entry> menu(Place p, Info info, View s) {
        List<Entry> l = new ArrayList<>();
        LobbyGames.Server server = listed(p);
        if (server != null) l.add(new Entry("Join server", LobbyKit.I_PLAY, false, () -> LobbyGames.join(server)));
        if (server != null) l.add(info.again() ? new Entry("Don't refresh on next join", LobbyKit.I_UNDO, false, () -> again(p, false)) : new Entry("Refresh on next join", LobbyKit.I_REFRESH, false, () -> {
            if (s.saving) { again(p, true); return; }
            LobbyKit.ask("Turn on saving?", "Saving server spawns is off. It has to be on for " + p.label() + " to be saved again when you join.", "Turn on", false, () -> { saving(true); again(p, true); });
        }));
        l.add(new Entry("Delete place", LobbyKit.I_TRASH, true, () -> LobbyKit.ask("Delete the spawn of " + p.label() + "?",
                "Its saved blocks are removed from this PC. " + (server == null ? "The server is not on your list. To save its spawn again, add it to the list first."
                        : "The server stays on your list, and " + (s.saving ? "the next join saves the spawn again." : "you can save the spawn again later.")), "Delete", true, () -> delete(p))));
        return l;
    }

    private static void again(Place p, boolean on) { change(() -> SpawnStore.again(LobbyPlaces.id(p.key()), on)); }

    private static void delete(Place p) {
        if (p.key().equals(LobbyStage.get().scene())) LobbyStage.get().scene(LobbyScene.KEYS[0]);
        change(() -> SpawnStore.delete(LobbyPlaces.id(p.key())));
    }

    /** Changes the store in the background, then reads the list again. */
    private static void change(Runnable r) {
        List<LobbyGames.Server> list = LobbyGames.servers();
        Map<LobbyGames.Server, String> icons = new java.util.IdentityHashMap<>();
        for (LobbyGames.Server s : list) icons.put(s, LobbyGames.detail(s).iconKey());
        reading = CompletableFuture.supplyAsync(() -> { r.run(); return collect(list, icons); });
    }

    // ------------------------------------------------------------------ sky

    private static void skies(LobbyShell shell, View s, float x, float y, float w) {
        float cw = (w - 2 * GAP) / 3, ch = skyH(w);
        for (int i = 0; i < s.skies.size(); i++) {
            SkyPreset p = s.skies.get(i);
            float ry = y + i / 3 * (ch + GAP);
            if (id(p).equals(s.sky)) pickedEnd = ry + ch;
            if (SCROLL.sees(ry, ch)) LobbyPlaceCard.picture("lb:sky:" + id(p), name(p), x + i % 3 * (cw + GAP), ry, cw, ch, id(p).equals(s.sky), () -> { SkyPresetStore.pick(id(p)); shared(null); }, (px, py, pw, ph, r) -> sky(p, px, py, pw, ph, r));
        }
        y += (s.skies.size() + 2) / 3 * (ch + GAP) + 4;
        LobbyKit.button("lb:sky:all", "Sky settings", null, x, y, w, 36, Look.GLASS, () -> shell.screen(KxMenuScreen.open(shell.title(), "Sky")));
    }

    private static void sky(SkyPreset p, float x, float y, float w, float h, float r) {
        if (DeckGfx.again("lb-sky|" + SkyPreviews.id(p), x, y, w, h, 0, 0)) return;       // the graphics card has it: no pixels needed
        int[] px = SkyPreviews.pixels(p);
        if (px == null) { DeckGfx.box(x, y, w, h, r, Grad.of(180, p.primaryColorArgb(), p.secondaryColorArgb()), 0, 0); return; }
        DeckGfx.image("lb-sky|" + SkyPreviews.id(p), x, y, w, h, LobbyKit.WHITE, false, (iw, ih) -> DeckWelcome.cover(px, SkyPreviews.W, SkyPreviews.H, iw, ih, r * iw / w));
        SkyPreviews.dropPixels(p);
    }

    private static String id(SkyPreset p) { return p.isVanilla() ? "vanilla" : p.id(); }
    private static String name(SkyPreset p) { return p.isVanilla() ? "Vanilla" : p.name(); }
}
