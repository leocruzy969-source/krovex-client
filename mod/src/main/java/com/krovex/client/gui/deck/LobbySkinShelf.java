package com.krovex.client.gui.deck;

import static com.krovex.client.gui.deck.LobbyKit.*;

import com.krovex.client.account.SkinShelf;
import com.krovex.client.account.SkinShelf.Skin;
import com.krovex.client.account.SkinUpload;
import com.krovex.client.gui.deck.DeckHits.Cursor;
import com.krovex.client.gui.deck.DeckType.Style;
import com.krovex.client.gui.deck.LobbyCloset.Cloth;
import com.krovex.client.gui.deck.LobbyCloset.Sign;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.input.CharInput;
import net.minecraft.client.input.KeyInput;

/**
 * Three tabs of the shelf in the Wardrobe and of the Skins window: saved outfits, the skins on this PC (the same as in the
 * launcher) and other players' skins. Each is one row: on the left what adds something, in the middle the cards, and on the
 * right, while a skin is tried on, what can be done with it. The left and the right part stay, the cards scroll between them.
 */
final class LobbySkinShelf {
    /** The order of the tabs in both windows. */
    static final int SKINS = 0, GET = 1, OUTFITS = 2;
    private static final float GAP = 10, CARD = 122, ADD = 176, NAME = 296, SIDE = 336, NOTE = 288;
    /** How the figures on the cards stand; the one under the mouse turns from here. */
    private static final float YAW = 24;
    /** From the middle of a figure's picture down to its soles, and its height, in skin pixels (see {@link LobbyFigures#person}). */
    private static final float SOLES = (float) (24 * Math.cos(Math.toRadians(9))) - 4, TALL = 43;

    private final LobbyCloset closet;
    final LobbySkins skins;
    final LobbyOutfitRow outfits;
    private final LobbyKit.Row skinRow = new LobbyKit.Row(), foundRow = new LobbyKit.Row(), capeRow = new LobbyKit.Row();
    private int tab;
    /** The Skins tab shows the capes of the Minecraft account, or has its name box open. */
    private boolean capes, byName;

    private final DeckLine name = new DeckLine(SkinShelf.MAX_NAME), who = new DeckLine(16);
    /** The file of the skin that gets a new name; null = nothing. */
    private String renaming;
    private boolean typing, wasPressed;
    /** The look of each skin file, to mark the one that is worn. */
    private final Map<String, Cloth> cloths = new HashMap<>();
    private Cloth wornCloth;
    private String wornLook = "";
    /** The card of a skin that was just picked stays in sight while the right part takes its room. */
    private LobbySkins.Trying followed;
    private long followUntil;
    /** The one figure that turns: the card under the mouse, or the last one on its way back. */
    private final SkinFigure live = new SkinFigure();
    private String liveId = "";
    private float liveYaw = YAW;

    LobbySkinShelf(LobbyCloset closet) {
        this.closet = closet;
        skins = new LobbySkins(closet);
        outfits = new LobbyOutfitRow(closet);
    }

    void open() {
        renaming = null;
        typing = tab == GET;
        wasPressed = true;                                    // the press that opened the box is no press beside it (row)
        capes = byName = false;
        who.set("");
        skins.open();
    }

    void close() { close(false); }

    void close(boolean keepTrying) {
        outfits.close();
        rename();
        if (!keepTrying) skins.stopTrying();
        cloths.clear();
    }

    /** The "Get a skin" box waits for a name by itself, so it only counts once something is in it. */
    boolean typing() { return outfits.typing() || renaming != null || naming() && typing && (byName || !who.text().isEmpty()); }

    /** Does the box for a player's name show? */
    private boolean naming() { return tab == GET || tab == SKINS && byName && !capes; }

    void tab(int t) {
        if (tab == OUTFITS && t != OUTFITS) outfits.close();
        rename();
        tab = t;
        typing = t == GET;
        wasPressed = true;
        capes = byName = false;
        skins.problem = null;
    }

    /** The open tab as one row, for the shelf at the bottom. */
    void row(LobbyKit.Rect r) {
        if (tab == OUTFITS) { outfits.row(r); return; }
        boolean pressed = closet.pressed();
        if (pressed && !wasPressed) {                         // a click anywhere else ends typing
            if (renaming != null && !DeckHits.isTop("shelf:name")) rename();
            if (typing && !DeckHits.isTop("shelf:who") && !DeckHits.isTop("shelf:find")) typing = false;
        }
        wasPressed = pressed;
        if (skins.trying != followed) {
            followed = skins.trying;
            followUntil = System.nanoTime() + 700_000_000L;
        }
        float left = tab == GET ? NAME : capes ? capesHead(r) : lerp(ADD, NAME, ease("shelf:byname", byName, 220));
        if (tab == SKINS && !capes && !byName) add(r, left);
        else if (naming()) name(r, left);

        float want = skins.trying != null ? SIDE : note() != null ? NOTE : 0, room = DeckAnim.smooth("shelf:side" + tab, want).to(want, 240);
        LobbyKit.Rect mid = new LobbyKit.Rect(r.x() + left + GAP, r.y(), r.w() - left - GAP - (room < 1 ? 0 : room + GAP), r.h());
        if (tab == GET) found(mid);
        else if (capes) capes(mid);
        else skins(mid);
        if (want == 0) return;
        float in = Math.clamp(room / want, 0, 1), x = r.r() - want + (1 - in) * 30;
        DeckGfx.pushAlpha(in * in);
        if (skins.trying != null) trying(skins.trying, x, r.y(), want, r.h());
        else note(note(), x, r.y(), want, r.h());
        DeckGfx.popAlpha();
    }

    private static float lerp(float a, float b, float t) { return a + (b - a) * t; }

    // ------------------------------------------------------------------ cards

    /** Light behind the figure on a card, so dark skins stand out too. */
    private static void light(float x, float y, float w, float h) {
        DeckGfx.box(x + 6, y + 6, w - 12, h - 50, 10, DeckGfx.Grad.of(180, white(.13), white(.03)), 0, 0);
    }

    /** A figure without a hat, as big as the light on the card allows; the pictures leave room for hats above it. Under the mouse it turns. */
    private void skin(String id, Cloth cloth, boolean slim, float cx, float y, float h, boolean over) {
        float fh = (h - 68) / .755f, fw = fh * .58f, top = y + h - 54 - fh * .965f, unit = fh / TALL;
        if (over && !id.equals(liveId)) { liveId = id; liveYaw = YAW; }
        if (id.equals(liveId)) {
            float dt = DeckGfx.dtMs() / 1000;
            if (DeckAnim.reduced()) liveYaw = YAW;
            else if (over) liveYaw = (liveYaw + dt * 80) % 360;
            else liveYaw += ((liveYaw > YAW + 180 ? YAW + 360 : YAW) - liveYaw) * Math.min(1, dt * 9);
            if (!over && Math.abs(Math.sin(Math.toRadians(liveYaw - YAW) / 2)) < .004) liveId = "";
            else if (live.draw(closet, cloth, slim, LobbyCloset.Look.NOTHING, liveYaw, cx, top + fh / 2 + SOLES * unit, unit)) return;
        }
        LobbyThumbs.person(closet, cloth, slim, null, YAW, cx - fw / 2, top, fw, fh);
    }

    /** The bottom of a card: name (or the box to type a new one) and a small second line. */
    private void label(String key, String shown, String line, boolean on, float x, float y, float w, float h, boolean over) {
        float cx = x + w / 2;
        if (key.equals(renaming)) {
            field("shelf:name", name, "Name", null, x + 6, y + h - 38, w - 12, 32, true, () -> {});
            return;
        }
        String cut = fit(Style.L_SUB_B, shown, w - 16);
        DeckType.drawCentre(Style.L_SUB_B, cut, cx, y + h - (line == null ? 21 : 29), WHITE);
        if (line != null) {
            float tw = DeckType.width(Style.L_SMALL, line);
            if (on) DeckGfx.icon(I_CHECK, cx - tw / 2 - 8, y + h - 19.5f, 11, 2.6f, GREEN);
            DeckType.drawCentre(Style.L_SMALL, line, on ? cx + 6 : cx, y + h - 14, on ? GREEN : MUTED);
        }
        if (over && !cut.equals(shown)) tip(shown, cx, y + h);
    }

    /** The three dots in the corner of a card: quiet until the mouse is on it. */
    private void dots(String key, float x, float y, float w, boolean over, String shown) {
        float a = ease("shelf:dots" + key, over, 140);
        DeckGfx.pushAlpha(.35f + .65f * a);
        icon("shelf:more" + key, I_MORE, x + w - 18, y + 18, 26, null, false, 0, () -> menu(x + w - 4, y + 34, List.of(
                new Entry("Rename", I_EDIT, false, () -> startRename(key, shown)),
                new Entry("Delete", I_TRASH, true, () -> ask("Delete " + shown + "?",
                        "It also leaves the launcher's Skins page, and launcher outfits with it go too. What you wear on your account does not change.", "Delete", true, () -> skins.delete(key))))));
        DeckGfx.popAlpha();
    }

    private static boolean over(String id, String key) { return DeckHits.isTop(id) || DeckHits.isTop("shelf:more" + key); }

    /** One of the things on the left: an icon tile and two lines. {@code press} null = greyed out. */
    private static void action(String id, String icon, String title, String line, float x, float y, float w, float h, Runnable press) {
        if (press == null) DeckGfx.pushAlpha(.5f);
        card(x, y, w, h, 14, press == null ? 0 : hover(id), false);
        float cy = y + h / 2;
        tile(x + 12, cy - 18, 36, 11);
        DeckGfx.icon(icon, x + 21, cy - 9, 18, 1.9f, WHITE);
        text(Style.L_ROW, title, x + 58, cy - 8, w - 66, WHITE);
        text(Style.L_SMALL, line, x + 58, cy + 10, w - 66, MUTED);
        if (press == null) DeckGfx.popAlpha();
        DeckHits.add(id, x, y, w, h, press == null ? Cursor.ARROW : Cursor.HAND, press);
    }

    private void startRename(String key, String now) {
        renaming = key;
        wasPressed = true;
        name.set(now.length() > SkinShelf.MAX_NAME ? now.substring(0, SkinShelf.MAX_NAME) : now);
        name.key(new KeyInput(65, 0, 2));                      // Ctrl+A: typing replaces the old name
    }

    private void rename() {
        if (renaming == null) return;
        String key = renaming, to = name.text().strip();
        renaming = null;
        if (!to.isEmpty()) skins.rename(key, to);
    }

    // ------------------------------------------------------------------ skins

    /** Two ways to a new skin, one over the other. */
    private void add(LobbyKit.Rect r, float w) {
        float h = (r.h() - GAP) / 2;
        boolean free = skins.busy == null;
        action("shelf:add", I_FOLDER, "Add a file", "A PNG from your PC", r.x(), r.y(), w, h, free ? skins::pick : null);
        action("shelf:byname", I_SEARCH, "By player", "Any player's skin", r.x(), r.y() + h + GAP, w, h, free ? () -> { byName = typing = wasPressed = true; who.set(""); } : null);
    }

    private void skins(LobbyKit.Rect r) {
        List<Skin> all = skins.skins;
        boolean account = skins.sign != Sign.OFFLINE;
        int first = account ? 1 : 0, n = all == null ? 0 : all.size();
        if (all != null && all.isEmpty()) {
            float used = account ? CARD + GAP : 0;
            empty(I_PERSON, "No saved skins yet", "Skins you add stay here and on the launcher's Skins page.", r.x() + used + (r.w() - used) / 2, r.cy() - 2, Math.min(400, r.w() - used - 20));
        }
        LobbyKit.Row row = skinRow;
        float x = row.begin("shelf:row1", r.x(), r.y(), r.w(), r.h()), y = r.y(), h = r.h();
        if (account && row.sees(x, CARD)) capeCard(row, x, y, h);
        for (int i = 0; i < n; i++) {
            float at = (i + first) * (CARD + GAP), cx = x + at;
            Skin s = all.get(i);
            boolean trying = skins.trying != null && s.file().equals(skins.trying.file());
            if (trying && System.nanoTime() < followUntil) row.show(at, CARD);
            if (!row.sees(cx, CARD)) continue;
            Cloth cloth = cloth(s);
            String id = "shelf:s" + s.file();
            boolean over = over(id, s.file()), worn = worn(cloth);
            card(cx, y, CARD, h, 14, hover(id), trying);
            row.hit(id, cx, y, CARD, h, () -> { if (trying) skins.stopTrying(); else skins.tryOn(s); });
            light(cx, y, CARD, h);
            skin(id, cloth, s.slim(), cx + CARD / 2, y, h, over);
            label(s.file(), s.name(), worn ? "Worn now" : s.slim() ? "Slim arms" : "Wide arms", worn, cx, y, CARD, h, over);
            dots(s.file(), cx, y, CARD, over, s.name());
        }
        row.end((n + first) * (CARD + GAP) - GAP);
    }

    /** Is this the skin of the account now? */
    private boolean worn(Cloth skin) {
        LobbyCloset.Me me = closet.me();
        if (me != null && me.skin() != wornCloth) wornLook = SkinShelf.look((wornCloth = me.skin()).argb());
        return me != null && skin.key().equals(wornLook);
    }

    private Cloth cloth(Skin s) {
        return cloths.computeIfAbsent(s.file(), f -> {
            int[] px = SkinShelf.shown(s.picture());
            return new Cloth(SkinShelf.look(px), px);
        });
    }

    // ------------------------------------------------------------------ Minecraft's own capes (Migrator, events...), which belong to the account

    private void capeCard(LobbyKit.Row row, float x, float y, float h) {
        SkinUpload.Cape on = null;
        if (skins.account != null) for (SkinUpload.Cape c : skins.account.capes()) if (c.active()) on = c;
        boolean none = skins.account != null && skins.account.capes().isEmpty();
        card(x, y, CARD, h, 14, hover("shelf:cape"), false);
        light(x, y, CARD, h);
        capePicture(on, x + CARD / 2, y + 6 + (h - 50) / 2, h - 82);
        label("shelf:cape", "Minecraft cape", none ? "You have none" : on != null ? fit(Style.L_SMALL, on.name(), CARD - 16) : skins.account != null ? "None worn" : "Choose one", false, x, y, CARD, h, false);
        row.hit("shelf:cape", x, y, CARD, h, none || skins.busy != null || skins.sign == null ? null : skins.sign == Sign.MISSING ? this::signIn : () -> skins.capes(() -> {
            if (tab != SKINS || skins.account.capes().isEmpty()) return;
            capes = true;
            capeRow.start();
        }));
    }

    /** {@code c} null or not loaded yet = a drawn cape. */
    static void capePicture(SkinUpload.Cape c, float cx, float cy, float h) {
        float w = h * 10 / 16;
        if (c == null || !LobbyPics.draw("mc:" + c.url(), () -> cape(c.url()), cx - w / 2, cy - h / 2, w, h, 3)) DeckGfx.icon(I_CAPE, cx - 18, cy - 18, 36, 1.4f, MUTED);
    }

    /** The left part while the capes show: what this is, and the way back. Returns its width. */
    private float capesHead(LobbyKit.Rect r) {
        action("shelf:capesBack", I_BACK, "Back to skins", "Your saved skins", r.x(), r.y(), ADD, 54, () -> capes = false);
        float y = r.y() + 76;
        text(Style.L_SUB_B, "Minecraft capes", r.x() + 4, y, WHITE);
        y += 18;
        for (String s : DeckType.wrap(Style.L_SUB, "They belong to your account. Everybody sees the one you wear.", ADD - 8)) { text(Style.L_SUB, s, r.x() + 4, y, MUTED); y += 17; }
        return ADD;
    }

    private void capes(LobbyKit.Rect r) {
        if (skins.account == null) { capes = false; return; }  // the account changed meanwhile
        List<SkinUpload.Cape> all = skins.account.capes();
        boolean bare = all.stream().noneMatch(SkinUpload.Cape::active);
        float x = capeRow.begin("shelf:row3", r.x(), r.y(), r.w(), r.h()), y = r.y(), h = r.h();
        for (int i = 0; i <= all.size(); i++) {
            float cx = x + i * (CARD + GAP);
            if (!capeRow.sees(cx, CARD)) continue;
            SkinUpload.Cape c = i == 0 ? null : all.get(i - 1);
            boolean on = c == null ? bare : c.active();
            String id = "shelf:c" + i;
            card(cx, y, CARD, h, 14, hover(id), on);
            light(cx, y, CARD, h);
            if (c == null) DeckGfx.icon(LobbyThumbs.I_NONE, cx + CARD / 2 - 16, y + 6 + (h - 50) / 2 - 16, 32, 1.5f, MUTED);
            else capePicture(c, cx + CARD / 2, y + 6 + (h - 50) / 2, h - 74);
            label(id, c == null ? "No cape" : c.name(), on ? "Worn now" : null, on, cx, y, CARD, h, DeckHits.isTop(id));
            capeRow.hit(id, cx, y, CARD, h, skins.busy != null || on && (c == null || closet.look().cape() < 0) ? null : () -> skins.wearCape(c));
        }
        capeRow.end((all.size() + 1) * (CARD + GAP) - GAP);
    }

    private static LobbyPics.Px cape(String url) {
        var b = LobbySkins.capePicture(url);
        if (b == null || b.getWidth() < 64) return null;
        int k = b.getWidth() / 64;
        return new LobbyPics.Px(10 * k, 16 * k, b.getRGB(k, k, 10 * k, 16 * k, null, 0, 10 * k));
    }

    private void signIn() {
        ask("Sign in first", "Krovex needs its own Microsoft sign-in for this account to change its skin or cape.", "Open accounts", false, closet::openAccounts);
    }

    // ------------------------------------------------------------------ another player's skin

    /** The box for a player's name, with what comes of it under the box. */
    private void name(LobbyKit.Rect r, float w) {
        float x = r.x() + 12, y = r.y(), iw = w - 24;
        card(r.x(), y, w, r.h(), 14, 0, false);
        text(Style.L_ROW, "Whose skin?", x + 2, y + 21, iw - 34, WHITE);
        if (tab == SKINS) icon("shelf:nameClose", I_CLOSE, r.x() + w - 22, y + 21, 26, "Close", false, 0, this::closeName);
        field("shelf:who", who, "Player name", I_SEARCH, x, y + 36, iw, 34, typing, () -> typing = true);
        String line = skins.looking ? skins.busy != null ? skins.busy : skins.problem : null;
        if (line != null) message(line, x + 2, y + 86, iw - 4, 2);
        else {
            float ty = y + 86;
            for (String s : DeckType.wrap(Style.L_SUB, "See it on yourself, then wear it or save it. The player is not told.", iw - 4)) { text(Style.L_SUB, s, x + 2, ty, MUTED); ty += 16; }
        }
        button("shelf:find", "Get skin", null, x, y + r.h() - 46, iw, 34, LobbyKit.Look.PRIMARY, !who.text().isBlank() && skins.busy == null ? this::find : null);
    }

    private void closeName() {
        byName = typing = false;
        if (skins.looking) skins.problem = null;
    }

    private void found(LobbyKit.Rect r) {
        if (skins.recent.isEmpty()) {
            empty(I_PERSON_ADD, "Nobody looked up yet", "Players you look up stay here until you close the game.", r.cx(), r.cy() - 4, Math.min(440, r.w() - 40));
            return;
        }
        float x = foundRow.begin("shelf:row2", r.x(), r.y(), r.w(), r.h()), y = r.y(), h = r.h();
        int i = 0;
        for (SkinUpload.Found f : skins.recent) {
            float at = i++ * (CARD + GAP), cx = x + at;
            boolean trying = skins.trying != null && skins.trying.picture() == f.picture();
            if (trying && System.nanoTime() < followUntil) foundRow.show(at, CARD);
            if (!foundRow.sees(cx, CARD)) continue;
            Cloth cloth = cloths.computeIfAbsent("found:" + f.name() + System.identityHashCode(f.picture()), k -> {
                int[] px = SkinShelf.shown(f.picture());
                return new Cloth(SkinShelf.look(px), px);
            });
            String id = "shelf:r" + f.name();
            boolean over = DeckHits.isTop(id), worn = worn(cloth);
            card(cx, y, CARD, h, 14, hover(id), trying);
            foundRow.hit(id, cx, y, CARD, h, () -> { if (trying) skins.stopTrying(); else skins.tryOn(f); });
            light(cx, y, CARD, h);
            skin(id, cloth, f.slim(), cx + CARD / 2, y, h, over);
            label(id, f.name(), worn ? "Worn now" : f.slim() ? "Slim arms" : "Wide arms", worn, cx, y, CARD, h, over);
        }
        foundRow.end(i * (CARD + GAP) - GAP);
    }

    private void find() {
        typing = false;
        skins.find(who.text().strip());
    }

    // ------------------------------------------------------------------ the right part: the skin that is tried on, or what went wrong

    private void trying(LobbySkins.Trying t, float x, float y, float w, float h) {
        float ix = x + 14, iw = w - 28, by = y + h - 48;
        card(x, y, w, h, 14, 0, false);
        boolean on = worn(t.cloth()) && closet.me().slim() == t.slim(), offline = skins.sign == Sign.OFFLINE, missing = skins.sign == Sign.MISSING;
        String line = skins.looking && naming() ? null : skins.busy != null ? skins.busy : skins.problem;
        text(Style.L_ROW, t.name(), ix, y + 21, iw - 34, WHITE);
        icon("shelf:stop", I_CLOSE, x + w - 22, y + 21, 26, "Back to your own skin", false, 0, skins::stopTrying);
        if (line != null) message(line, ix, y + 44, iw, 2);
        else {
            float ty = y + 42;
            for (String s : DeckType.wrap(Style.L_SUB, on ? "This is the skin of your account." : offline ? "Offline accounts have no skin of their own. You can still try skins on and save them."
                    : missing ? "To wear it, sign in to this account in Krovex once." : "Only you see it until you wear it.", iw)) { text(Style.L_SUB, s, ix, ty, MUTED); ty += 16; }
        }
        float ay = y + 74;
        segments("shelf:arms", new String[] {"Wide", "Slim"}, t.slim() ? 1 : 0, ix, ay, 132, 32, i -> skins.arms(i == 1));
        boolean kept = t.file() != null;
        Runnable keep = kept || skins.busy != null ? null : skins::keep;
        if (offline) {                                         // nothing to wear it on: saving is the main thing
            text(Style.L_SUB, "Arms", ix + 142, ay + 16, MUTED);
            button("shelf:keep", kept ? "Saved in your skins" : "Save to my skins", kept ? I_CHECK : null, ix, by, iw, 36, LobbyKit.Look.PRIMARY, keep);
            return;
        }
        button("shelf:keep", kept ? "Saved" : "Save to skins", kept ? I_CHECK : I_SAVE, ix + 142, ay, iw - 142, 32, LobbyKit.Look.GLASS, keep);
        if (missing) button("shelf:wear", "Sign in to wear it", null, ix, by, iw, 36, LobbyKit.Look.PRIMARY, closet::openAccounts);
        else button("shelf:wear", on ? "You wear this skin" : "Wear this skin", on ? I_CHECK : null, ix, by, iw, 36, LobbyKit.Look.PRIMARY, skins.busy == null && skins.sign == Sign.READY && !on ? skins::wear : null);
    }

    /** What to say while nothing is tried on; short waits say nothing. */
    private String note() {
        if (skins.looking && naming()) return null;
        return skins.busy == null ? skins.problem : System.nanoTime() - skins.busyAt > 300_000_000L ? skins.busy : null;
    }

    private void note(String line, float x, float y, float w, float h) {
        card(x, y, w, h, 14, 0, false);
        boolean busy = skins.busy != null, account = !busy && skins.sign == Sign.MISSING;
        text(Style.L_ROW, busy ? "One moment" : "That did not work", x + 14, y + 21, w - 60, WHITE);
        if (!busy) icon("shelf:ok", I_CLOSE, x + w - 22, y + 21, 26, "Close", false, 0, () -> skins.problem = null);
        message(line, x + 14, y + 48, w - 28, account ? 3 : 5);
        if (account) button("shelf:accounts", "Open accounts", null, x + 14, y + h - 48, w - 28, 36, LobbyKit.Look.GLASS, closet::openAccounts);
    }

    /** The line that says what goes on or went wrong, its first row centred on {@code y}. */
    private void message(String line, float x, float y, float w, int most) {
        List<String> rows = DeckType.wrap(Style.L_SUB, line, w - 16);
        dot(x + 4, y, skins.busy != null ? accent() : RED);
        for (int i = 0; i < Math.min(most, rows.size()); i++) {
            String s = i == most - 1 && rows.size() > most ? String.join(" ", rows.subList(i, rows.size())) : rows.get(i);
            text(Style.L_SUB, s, x + 16, y + i * 16, w - 16, TEXT_2);
        }
    }

    // ------------------------------------------------------------------ input

    boolean key(KeyInput in) {
        if (tab == OUTFITS) return outfits.key(in);
        boolean enter = in.key() == 257 || in.key() == 335;
        if (renaming != null) {
            if (in.key() == 256) renaming = null;
            else if (enter) rename();
            else name.key(in);
            return true;
        }
        if (!naming() || !typing) return false;
        if (enter) { if (!who.text().isBlank() && skins.busy == null) find(); return true; }
        if (in.key() == 256 || in.key() == 258) return false;  // Escape and Tab work as everywhere
        who.key(in);
        return true;                                           // nothing that is typed here may open something else
    }

    boolean type(CharInput in) {
        if (tab == OUTFITS) return outfits.chr(in);
        if (renaming != null) { name.type(in.asString()); return true; }
        if (!naming() || !typing) return false;
        who.type(in.asString());
        return true;
    }

    boolean wheel(float mx, float my, float amount) { return tab == OUTFITS ? outfits.wheel(mx, my, amount) : (tab == GET ? foundRow : capes ? capeRow : skinRow).wheel(mx, my, amount); }

    /** Escape: true when something was closed. */
    boolean back() {
        if (tab == OUTFITS) return outfits.back();
        if (renaming != null) renaming = null;
        else if (tab == SKINS && capes) capes = false;
        else if (tab == SKINS && byName && typing) closeName();
        else if (skins.trying != null) skins.stopTrying();
        else if (tab == SKINS && byName) closeName();
        else return false;
        return true;
    }
}
