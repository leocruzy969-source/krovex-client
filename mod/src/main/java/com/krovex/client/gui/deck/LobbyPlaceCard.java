package com.krovex.client.gui.deck;

import com.krovex.client.gui.deck.DeckGfx.Grad;
import com.krovex.client.gui.deck.DeckHits.Cursor;
import com.krovex.client.gui.deck.DeckType.Style;
import com.krovex.client.lobby.LobbyFiles;
import com.krovex.client.lobby.LobbyPlaces;
import com.krovex.client.lobby.LobbyPlaces.Place;
import com.krovex.client.lobby.place.SpawnPlace;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** How the chooser shows one thing to pick: a picture with its name on it, or a row with a small picture for a server. */
final class LobbyPlaceCard {
    private LobbyPlaceCard() {}

    /** What is known about a server's place besides {@link Place}: when it was saved (0 = not), whether the next join saves it again, whether the server is still on the list, its icon. */
    record Info(long saved, boolean again, boolean listed, byte[] icon, String iconKey) {
        static final Info NONE = new Info(0, false, true, null, "");
    }

    interface Picture { void draw(float x, float y, float w, float h, float r); }

    static final float ROW_H = 60;
    private static final float R = 12, THUMB_W = 88, THUMB_H = 50;

    // ------------------------------------------------------------------ a picture with its name on it

    static void picture(String id, String name, float x, float y, float w, float h, boolean on, Runnable press, Picture picture) {
        float hv = LobbyKit.hover(id), at = LobbyKit.ease(id + "#on", on, 180);
        picture.draw(x, y, w, h, R);
        float dark = Math.min(h, 54);
        DeckGfx.clip(x, y + h - dark, w, dark);                    // the whole card's shape, so the lower corners stay round
        DeckGfx.box(x, y, w, h, R, Grad.stops(180, new int[] {0x0005060C, 0x0005060C, 0xE005060C}, new double[] {0, 1 - dark / h, 1}), 0, 0);
        DeckGfx.unclip();
        if (hv > 0) DeckGfx.box(x, y, w, h, R, DeckControls.solid(LobbyKit.white(.09 * hv)), 0, 0);
        DeckGfx.ring(x, y, w, h, R, LobbyKit.white(.15 + .22 * hv));
        if (at > .01f) {                                           // a line around it with a little air between
            DeckGfx.pushAlpha(at);
            DeckGfx.ring(x - 3, y - 3, w + 6, h + 6, R + 3, LobbyKit.accent());
            DeckGfx.ring(x - 2.5f, y - 2.5f, w + 5, h + 5, R + 2.5f, LobbyKit.accent());
            check(x + w - 15, y + 15);
            DeckGfx.popAlpha();
        }
        Style st = w < 130 ? Style.L_RAIL : Style.L_SUB_B;
        LobbyKit.text(st, name, x + 10, y + h - 14, w - 16, on || hv > .5f ? LobbyKit.WHITE : 0xFFE2E4EC);
        if (DeckHits.isTop(id) && DeckType.width(st, name) > w - 16) LobbyKit.tip(name, x + w / 2, y + h);
        DeckHits.add(id, x, y, w, h, Cursor.HAND, press);
    }

    private static void check(float cx, float cy) {
        DeckGfx.box(cx - 8, cy - 8, 16, 16, 8, DeckControls.solid(LobbyKit.accent()), 0, 0);
        DeckGfx.icon(LobbyKit.I_CHECK, cx - 5, cy - 5, 10, 3.2f, DeckPauseKit.onAccent());
    }

    // ------------------------------------------------------------------ a server

    /** {@code saving} = joining adds spawns at all; {@code more} opens the menu of a saved one, with its top right corner at the given point. */
    static void server(String id, Place p, Info info, boolean saving, float x, float y, float w, boolean on, Runnable press, java.util.function.BiConsumer<Float, Float> more) {
        String dots = id + "#more";
        float hv = LobbyKit.ease(id + "#in", DeckHits.isTop(id) || DeckHits.isTop(dots), 150), tx = x + 5 + THUMB_W + 12, end = x + w - 40;
        LobbyKit.card(x, y, w, ROW_H, 13, hv, on);
        thumb(p, info, x + 5, y + 5, hv);
        if (on) check(x + 5 + THUMB_W - 12, y + 17);
        LobbyKit.text(Style.L_ROW, p.label(), tx, y + 22, end - tx, p.ready() || hv > .5f ? LobbyKit.WHITE : LobbyKit.TEXT_2);
        if (DeckHits.isTop(id) && DeckType.width(Style.L_ROW, p.label()) > end - tx) LobbyKit.tip(p.label(), x + w / 2, y + ROW_H);
        float lx = tx;
        if (p.ready() && info.again()) {
            DeckGfx.icon(LobbyKit.I_REFRESH, lx, y + 34, 12, 2.2f, LobbyKit.accent());
            lx += 17;
        }
        LobbyKit.text(Style.L_SUB, line(p, info, saving), lx, y + 40, end - lx, LobbyKit.MUTED);
        DeckHits.add(id, x, y, w, ROW_H, Cursor.HAND, press);
        if (p.ready()) LobbyKit.icon(dots, LobbyKit.I_MORE, x + w - 22, y + ROW_H / 2, 30, null, false, 0, () -> more.accept(x + w - 6, y + ROW_H / 2 + 18));
        else DeckGfx.icon(LobbyKit.I_NEXT, x + w - 30 + 2 * hv, y + ROW_H / 2 - 7, 14, 2, DeckTheme.lerp(0xFF6D7183, LobbyKit.WHITE, hv));
    }

    private static String line(Place p, Info info, boolean saving) {
        if (!p.ready()) return saving ? p.line() : "Saving spawns is off";
        if (info.again()) return saving ? "Refreshes on your next join" : "Saving spawns is off";
        if (!info.listed()) return "Not on your server list";
        return info.saved() == 0 ? p.line() : "Saved " + LobbySaves.ago(System.currentTimeMillis() - info.saved());
    }

    private static void thumb(Place p, Info info, float x, float y, float hv) {
        if (p.ready() && place(p, info, x, y, THUMB_W, THUMB_H, 9)) {
            DeckGfx.ring(x, y, THUMB_W, THUMB_H, 9, LobbyKit.white(.14 + .10 * hv));
            return;
        }
        DeckGfx.box(x, y, THUMB_W, THUMB_H, 9, DeckControls.solid(DeckTheme.a(0x000000, .26)), LobbyKit.white(.08 + .08 * hv), 0);
        float cx = x + THUMB_W / 2, cy = y + THUMB_H / 2;
        if (info.icon() != null && LobbyPics.draw("srv|" + info.iconKey(), () -> LobbyPics.png(info.icon()), cx - 15, cy - 15, 30, 30, 7)) return;
        DeckGfx.icon(p.ready() ? LobbyKit.I_PIN : LobbyKit.I_GLOBE, cx - 10, cy - 10, 20, 1.7f, LobbyKit.MUTED);
    }

    // ------------------------------------------------------------------ the pictures of places

    /** The place's picture; false while there is none (built-in ones then show their colours). */
    static boolean place(Place p, Info info, float x, float y, float w, float h, float r) {
        for (String done; (done = PAINTED.poll()) != null; ) LobbyPics.forget(done);
        if (LobbyPics.draw("place|" + p.key() + "|" + info.saved(), () -> load(p.key(), info.saved()), x, y, w, h, r)) return true;
        if (LobbyPlaces.server(p.key())) return false;
        int[] c = switch (p.key()) {                               // sky top, sky low, ground
            case "cherry" -> new int[] {0xFF5D7FC4, 0xFFF3C6D9, 0xFF5E8F4F};
            case "village" -> new int[] {0xFF1B2450, 0xFF6E5A8E, 0xFFD5DEEA};
            case "cave" -> new int[] {0xFF0D1420, 0xFF1D3A44, 0xFF2B2F38};
            case "arena" -> new int[] {0xFF3B2A5E, 0xFFD98A5A, 0xFF6B6258};
            default -> new int[] {0xFF16204A, 0xFF4A4378, 0xFF2F4A2F};
        };
        DeckGfx.box(x, y, w, h, r, Grad.stops(180, new int[] {c[0], c[1], c[2], c[2]}, new double[] {0, .7, .72, 1}), 0, 0);
        return true;
    }

    /** Servers whose picture was painted here once already: when that did not work, it will not the next time either. */
    private static final Set<String> TRIED = ConcurrentHashMap.newKeySet();
    /** One quiet thread of its own: painting a big spawn takes a moment, and the shared background threads are for others too. */
    private static final java.util.concurrent.ThreadPoolExecutor PAINTER = new java.util.concurrent.ThreadPoolExecutor(1, 1, 5, java.util.concurrent.TimeUnit.SECONDS,
            new java.util.concurrent.LinkedBlockingQueue<>(), r -> {
        Thread t = new Thread(r, "Krovex Lobby pictures");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY);
        return t;
    });
    static { PAINTER.allowCoreThreadTimeOut(true); }
    /** Painted since the last frame: their empty cards look for the picture again. */
    private static final java.util.Queue<String> PAINTED = new java.util.concurrent.ConcurrentLinkedQueue<>();

    /** In the background. A saved spawn without its picture (the game was closed while it was painted) gets one now. */
    private static LobbyPics.Px load(String key, long saved) throws java.io.IOException {
        var in = LobbyPlaces.picture(key);
        boolean fresh = System.currentTimeMillis() - saved < 60_000;              // it may be on its way
        if (in == null && LobbyPlaces.server(key) && !fresh && TRIED.add(key + saved)) {
            PAINTER.execute(() -> {
                try { SpawnPlace.picture(LobbyPlaces.id(key), LobbyFiles.GAME); PAINTED.add("place|" + key + "|" + saved); }
                catch (Exception | LinkageError | OutOfMemoryError e) { /* the card keeps its icon */ }
            });
        }
        return in == null ? null : LobbyPics.png(in);
    }

    /** Pictures that were not there the last time are looked for again. */
    static void again() { LobbyPics.forgetAll("place|server:"); }
}
