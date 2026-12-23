package com.krovex.client.gui.deck;

import static com.krovex.client.gui.deck.LobbyKit.*;

import com.krovex.client.account.SkinUpload;
import com.krovex.client.features.Capes;
import com.krovex.client.features.Emotes;
import com.krovex.client.features.Outfits;
import com.krovex.client.features.Pets;
import com.krovex.client.features.Trails;
import com.krovex.client.gui.deck.DeckGfx.Grad;
import com.krovex.client.gui.deck.DeckHits.Cursor;
import com.krovex.client.gui.deck.DeckType.Style;
import com.krovex.client.gui.deck.LobbyCloset.Look;

import java.util.List;
import java.util.function.Consumer;

/**
 * What you can put on, for the Wardrobe's shelf: one row of cards per slot, and the emotes. What belongs to the thing you
 * wear (its colour, its sky, how it moves) stands as small buttons at the right end of the tabs, with a small panel over them.
 * Capes come in two groups: those of the Minecraft account, which everybody sees, and the Krovex ones.
 */
final class LobbyWearing {
    static final int CAPE = 0, WINGS = 1, HAT = 2, PET = 3, TRAIL = 4, EMOTES = 5;
    /** Which capes a row shows: both groups, each with its heading, or one of them. */
    static final int BOTH = 0, MINECRAFT = 1, KROVEX = 2;
    private static final float CARD = 118, GAP = 10, CHIP = 28, HEAD = 22, SPLIT = 24, NOTE = 270;
    /** The card of a slot's choices from left to right: "nothing" first, and the colour of your own choice last, as on Cosmetics. */
    private static final int[][] ORDER = new int[EMOTES + 1][];
    static {
        for (int s = 0; s <= EMOTES; s++) {
            int[] o = new int[s == EMOTES ? Emotes.count() : names(s).length + (s == CAPE ? 1 : 0)];
            for (int i = 0; i < o.length; i++) o[i] = s != CAPE ? i : i <= Capes.CUSTOM ? i - 1 : i == o.length - 1 ? Capes.CUSTOM : i;
            ORDER[s] = o;
        }
    }

    /** The small panels. */
    private enum Pop { NONE, COLOUR, WIND }

    private final LobbyCloset closet;
    /** Shows your back, where capes and wings are. */
    private final Runnable showBack;
    /** The Minecraft account and its capes. */
    private final LobbySkins skins;
    private final Row cards = new Row();
    /** The look when the page opened: what "Undo" goes back to. */
    private Look opened = Look.NOTHING;
    private int slot = -1, which;
    /** The account's capes were asked for since the page opened; they are in the row. */
    private boolean asked, came;
    /** The row shows the skies a "Your sky" cape or wings can have. */
    private boolean skies;
    /** A new row starts at what you wear. */
    private boolean find;
    private Pop pop = Pop.NONE;
    private long popAt;
    /** The bar being dragged, or null. */
    private String drag;
    /** Hue of a colour bar while its colour is grey. */
    private float hue;

    LobbyWearing(LobbyCloset closet, LobbySkins skins, Runnable showBack) {
        this.closet = closet;
        this.skins = skins;
        this.showBack = showBack;
        skins.onCape = showBack;
    }

    void open() {
        opened = closet.look();
        asked = false;
        close();
    }

    /** Back to the plain row of a slot. */
    void close() {
        endDrag();
        slot = -1;
        skies = false;
        pop = Pop.NONE;
    }

    /** Leaves the small panel, then the skies; false when neither is open. */
    boolean back() {
        if (drag != null) endDrag();
        else if (pop != Pop.NONE) pop = Pop.NONE;
        else if (skies) skies(false);
        else return false;
        return true;
    }

    boolean popped() { return pop != Pop.NONE; }
    boolean dragging() { return drag != null; }
    boolean wheel(float mx, float my, float amount) { return cards.wheel(mx, my, amount); }

    private void skies(boolean on) {
        skies = on;
        pop = Pop.NONE;
        cards.start();
        find = true;
    }

    // ------------------------------------------------------------------ the row

    /** The choices of one slot (CAPE ... EMOTES) as one row of cards. */
    void row(int slot, Rect r) { row(slot, BOTH, r); }

    void row(int slot, int which, Rect r) {
        if (slot != this.slot || which != this.which) {
            this.slot = slot;
            this.which = which;
            came = skins.account != null;
            skies(false);
        }
        Look l = closet.look();
        if (skies && !sky(l)) skies(false);
        if (pop == Pop.COLOUR && l.cape() != Capes.CUSTOM || pop == Pop.WIND && l.cape() < 0) pop = Pop.NONE;
        if (skies) skyRow(l, r);
        else slotRow(l, r);
    }

    private void slotRow(Look l, Rect all) {
        boolean minecraft = slot == CAPE && which != KROVEX, both = minecraft && which == BOTH;
        int[] order = minecraft && !both ? new int[0] : ORDER[slot];
        int worn = value(slot, l);
        Rect r = both ? new Rect(all.x(), all.y() + HEAD, all.w(), all.h() - HEAD) : all;
        float left = cards.begin("wr:row", all.x(), all.y(), all.w(), all.h()), step = CARD + GAP, start = 0, at = 0;
        if (minecraft) {
            float w = minecraft(l, left, r);
            if (l.cape() < 0) at = active;
            start = both ? w + SPLIT : w;
            if (both) {
                heading("Minecraft capes", left, w, all);
                heading("Krovex capes", left + start, order.length * step - GAP, all);
                DeckGfx.box(left + w + SPLIT / 2 - .5f, all.y() + 4, 1, all.h() - 8, .5f, DeckControls.solid(white(.16)), 0, 0);
            }
        }
        float x = left + start;
        for (int k = 0; k < order.length; k++) {
            int v = order[k];
            boolean on = slot != EMOTES && v == worn;
            if (on && (!minecraft || v >= 0)) at = start + k * step;
            float cx = x + k * step;
            if (!cards.sees(cx, CARD)) continue;
            boolean none = nothing(slot, v);
            String id = "wr:c" + slot + ":" + v;
            float hv = hover(id), py = card(cx, r.y(), CARD, r.h(), hv, on), ph = r.b() - 36 - r.y() - 6;
            if (none) DeckGfx.icon(LobbyThumbs.I_NONE, cx + CARD / 2 - 14, py - 14, 28, 1.6f, DeckTheme.lerp(MUTED, WHITE, hv));
            else thumb(v, l, cx + CARD / 2, py, ph);
            name(id, none ? "Nothing" : names(slot)[v], cx, r, CARD, on, hv);
            cards.hit(id, cx, r.y(), CARD, r.h(), () -> pick(v));
        }
        cards.end(order.length == 0 ? start : start + order.length * step - GAP);
        if (minecraft && !came && skins.account != null) came = find = true;      // the capes that came moved the others
        if (both) {                                          // a group that is out of sight is one click away
            if (left + start < all.x() + 1) jump("wr:toMinecraft", "Minecraft capes", I_BACK, all, () -> cards.show(0, CARD));
            else if (left + start > all.r() - CARD / 2) { float to = start; jump("wr:toKrovex", "Krovex capes", I_NEXT, all, () -> cards.show(to, all.w())); }
        }
        if (!skies) reveal(at, CARD);                        // a click in this very frame may have opened the skies
    }

    /** A small link at the right end of the headings. */
    private static void jump(String id, String s, String icon, Rect all, Runnable press) {
        float w = DeckType.width(Style.L_SUB_B, s) + 18, x = all.r() - w - 2, cy = all.y() + 8;
        int c = DeckTheme.lerp(TEXT_2, WHITE, hover(id));
        DeckGfx.icon(icon, icon.equals(I_BACK) ? x : x + w - 13, cy - 6.5f, 13, 2.2f, c);
        DeckType.draw(Style.L_SUB_B, s, icon.equals(I_BACK) ? x + 18 : x, cy, c);
        DeckHits.add(id, x - 6, all.y() - 4, w + 12, 24, Cursor.HAND, press);
    }

    /** The name of a group over its cards; it stays in sight while its cards scroll by. */
    private static void heading(String s, float x, float w, Rect all) {
        float tw = DeckType.width(Style.L_SUB_B, s);
        text(Style.L_SUB_B, s, Math.min(Math.max(x, all.x()) + 2, x + Math.max(w, tw) - tw), all.y() + 8, TEXT_2);
    }

    // ------------------------------------------------------------------ the capes of the Minecraft account

    /** Where the card of the Minecraft cape worn now starts. */
    private float active;

    /** Draws them from {@code x} on, or a card that says why there are none; returns how wide that is. */
    private float minecraft(Look l, float x, Rect r) {
        active = 0;
        if (skins.account == null) {
            if (!asked && skins.sign == LobbyCloset.Sign.READY && skins.busy == null) {      // only now: opening the page asks for nothing
                asked = true;
                skins.capes(() -> {});
            }
            switch (skins.sign) {
                case OFFLINE -> note("No Minecraft capes", "Offline accounts have none. Krovex capes work with every account.", x, r, null);
                case MISSING -> note("Sign in to see them", "Krovex needs its own Microsoft sign-in once to show and change this account's capes.", x, r, closet::openAccounts);
                case null, default -> {
                    if (skins.problem == null || skins.busy != null) note("One moment", "Asking Minecraft for your capes\u2026", x, r, null);
                    else note("Could not load them", skins.problem + " Click here to ask again.", x, r, () -> asked = false);
                }
            }
            return NOTE;
        }
        if (skins.problem != null) { toastFailed(skins.problem); skins.problem = null; }
        List<SkinUpload.Cape> all = skins.account.capes();
        if (all.isEmpty()) { note("No Minecraft capes", "Minecraft gives them out at events. This account has none yet.", x, r, null); return NOTE; }
        boolean bare = all.stream().noneMatch(SkinUpload.Cape::active);
        float step = CARD + GAP;
        for (int i = 0; i <= all.size(); i++) {
            SkinUpload.Cape c = i == 0 ? null : all.get(i - 1);
            boolean on = c == null ? bare : c.active();
            if (on) active = i * step;
            float cx = x + i * step;
            if (!cards.sees(cx, CARD)) continue;
            String id = "wr:m" + i;
            float hv = hover(id), py = card(cx, r.y(), CARD, r.h(), hv, on);
            if (c == null) DeckGfx.icon(LobbyThumbs.I_NONE, cx + CARD / 2 - 14, py - 14, 28, 1.6f, DeckTheme.lerp(MUTED, WHITE, hv));
            else LobbySkinShelf.capePicture(c, cx + CARD / 2, py, r.h() - 62);
            name(id, c == null ? "No cape" : c.name(), cx, r, CARD, on, hv);
            // the one worn can be clicked while a Krovex cape is over it
            cards.hit(id, cx, r.y(), CARD, r.h(), skins.busy != null || on && (c == null || l.cape() < 0) ? null : () -> skins.wearCape(c));
        }
        return (all.size() + 1) * step - GAP;
    }

    private void note(String title, String line, float x, Rect r, Runnable press) {
        LobbyKit.card(x, r.y(), NOTE, r.h(), 14, press == null ? 0 : hover("wr:note"), false);
        DeckGfx.icon(I_CAPE, x + 16, r.y() + 14, 22, 1.7f, MUTED);
        text(Style.L_ROW, title, x + 48, r.y() + 25, NOTE - 60, WHITE);
        float y = r.y() + 56;
        for (String s : DeckType.wrap(Style.L_SUB, line, NOTE - 32)) {
            if (y > r.b() - 10) break;
            text(Style.L_SUB, s, x + 16, y, NOTE - 28, TEXT_2);
            y += 17;
        }
        cards.hit("wr:note", x, r.y(), NOTE, r.h(), press);
    }

    private void skyRow(Look l, Rect r) {
        List<String[]> all = LobbyThumbs.SKIES;
        String now = LobbyThumbs.sky(l.sky())[0];
        int at = 0;
        float cw = 186, step = cw + GAP, x = cards.begin("wr:sky", r.x(), r.y(), r.w(), r.h());
        for (int i = 0; i < all.size(); i++) {
            String[] s = all.get(i);
            boolean on = s[0].equals(now);
            if (on) at = i;
            float cx = x + i * step;
            if (!cards.sees(cx, cw)) continue;
            String id = "wr:s" + i;
            float hv = hover(id);
            LobbyKit.card(cx, r.y(), cw, r.h(), 14, hv, on);
            LobbyThumbs.sky(s[0], cx + 6, r.y() + 6, cw - 12, r.h() - 42, 9);
            if (on) check(cx + cw, r.y());
            name(id, s[1], cx, r, cw, on, hv);
            cards.hit(id, cx, r.y(), cw, r.h(), () -> closet.wear(closet.look().sky(s[0]), true));
        }
        cards.end(all.size() * step - GAP);
        reveal(at * step, cw);
    }

    /** Once the row knows how long it is: brings what you wear into sight, with the card before it. */
    private void reveal(float from, float w) {
        if (!find) return;
        find = false;
        cards.show(from, w + GAP + 60);
    }

    /** A card with a soft light behind its picture, so that dark things stand out too; returns the middle line of the picture. */
    static float card(float x, float y, float w, float h, float hv, boolean on) {
        LobbyKit.card(x, y, w, h, 14, hv, on);
        DeckGfx.box(x + 6, y + 6, w - 12, h - 42, 9, Grad.of(180, white(.17 + .05 * hv), white(.05)), 0, 0);
        if (on) check(x + w, y);
        return y + 6 + (h - 42) / 2 - 2 * hv;
    }

    /** The mark of what you wear, in the top right corner of a card. */
    static void check(float right, float y) {
        DeckGfx.box(right - 28, y + 9, 19, 19, 9.5f, primaryFill(), white(.25), 0);
        DeckGfx.icon(I_CHECK, right - 24.5f, y + 12.5f, 12, 2.6f, DeckPauseKit.onAccent());
    }

    private static void name(String id, String s, float x, Rect r, float w, boolean on, float hv) {
        String shown = fit(Style.L_SUB_B, s, w - 14);
        DeckType.drawCentre(Style.L_SUB_B, shown, x + w / 2, r.b() - 18, on ? WHITE : DeckTheme.lerp(TEXT_2, WHITE, hv));
        if (!shown.equals(s) && DeckHits.isTop(id)) tip(s, x + w / 2, r.y() - 34);
    }

    private void pick(int v) {
        if (slot == EMOTES) { closet.emote(v); return; }
        Look l = closet.look();
        closet.wear(switch (slot) { case CAPE -> l.cape(v); case WINGS -> l.wings(v); case HAT -> l.hat(v); case PET -> l.pet(v); default -> l.trail(v); }, true);
        if (slot <= WINGS && !nothing(slot, v)) showBack.run();
        if (slot == CAPE && v == Capes.CUSTOM) pop(Pop.COLOUR);
        else if (sky(slot, v)) skies(true);
    }

    private static boolean nothing(int slot, int v) { return slot == CAPE ? v < 0 : slot != EMOTES && v == 0; }
    private static boolean sky(int slot, int v) { return slot == CAPE && LobbyThumbs.skyCape(v) || slot == WINGS && LobbyThumbs.skyWings(v); }
    /** Does what you wear in this slot show a sky? */
    private boolean sky(Look l) { return sky(slot, value(slot, l)); }
    /** Is anything worn in this slot? */
    boolean worn(int slot, int which) {
        Look l = closet.look();
        return slot == CAPE ? which != MINECRAFT && l.cape() >= 0 || which != KROVEX && closet.minecraftCape() != null : slot < EMOTES && !nothing(slot, value(slot, l));
    }

    interface Worn { boolean at(int tab); }

    /** A small dot on every other tab with something worn, placed as {@link LobbyKit#shelf} places its pills; returns where the tabs end. */
    static float marks(Rect r, String[] tabs, int open, Worn worn) {
        float x = r.x() + 18, y = r.y() + 14;
        for (int i = 0; i < tabs.length; i++) {
            float w = DeckType.width(Style.L_SUB_B, tabs[i]) + 24;
            if (i != open && worn.at(i)) DeckGfx.box(x + w - 10, y, 7, 7, 3.5f, DeckControls.solid(accent()), 0xFF10131F, 0);
            x += w + 6;
        }
        return x - 6;
    }

    /** What is worn in a slot, as an index of its list; "nothing" is -1 for the cape and 0 for the others. */
    private static int value(int slot, Look l) {
        return switch (slot) { case CAPE -> l.cape(); case WINGS -> l.wings(); case HAT -> l.hat(); case PET -> l.pet(); case TRAIL -> l.trail(); default -> 0; };
    }

    private static String[] names(int slot) {
        return switch (slot) { case CAPE -> Capes.NAMES; case WINGS -> Outfits.WING_NAMES; case HAT -> Outfits.HAT_NAMES; case PET -> Pets.NAMES; case TRAIL -> Trails.NAMES; default -> Emotes.NAMES; };
    }

    /** {@code h} = the height of the light it stands in. */
    private void thumb(int v, Look l, float cx, float cy, float h) {
        switch (slot) {
            case CAPE -> LobbyThumbs.cape(closet, v, l.colour(), l.sky(), cx, cy, h - 20);
            case WINGS -> LobbyThumbs.wings(closet, v, l.sky(), cx, cy, 98);
            case HAT -> LobbyThumbs.hat(closet, v, cx, cy, 76);
            case PET -> LobbyThumbs.pet(closet, v, cx, cy, 82);
            case TRAIL -> LobbyThumbs.trail(closet, v, cx, cy, 78);
            default -> LobbyThumbs.emote(closet, v, cx, cy, h - 6);
        }
    }

    // ------------------------------------------------------------------ the buttons at the right end of the tabs

    /** {@code r} = the shelf; {@code left} = where its tabs end. */
    void tools(Rect r, float left) {
        Look l = closet.look();
        float x = r.r() - 18, y = r.y() + 14;
        if (skies) {
            x = chip("wr:back", I_BACK, slot == CAPE ? "All capes" : "All wings", 0, x, y, false, null, () -> skies(false));
            String s = "Pick the sky it shows";
            if (x - DeckType.width(Style.L_SUB, s) - 6 > left) DeckType.drawRight(Style.L_SUB, s, x - 6, y + CHIP / 2, MUTED);
            return;
        }
        if (slot == EMOTES) {
            String s = "Click one and you do it";
            if (x - DeckType.width(Style.L_SUB, s) > left) DeckType.drawRight(Style.L_SUB, s, x, y + CHIP / 2, MUTED);
            return;
        }
        boolean minecraft = slot == CAPE && which == MINECRAFT;
        if (slot == CAPE && !closet.capeShown()) x = chip("wr:hidden", I_CAPE, "Capes are switched off", 0, x, y, true, "Off in Skin Customization, so none shows. Click to switch them on", closet::showCape);
        if (slot == CAPE && !minecraft && l.cape() >= 0) x = chip("wr:wind", I_WIND, "Wind", 0, x, y, pop == Pop.WIND, "How the cape moves", () -> pop(Pop.WIND));
        if (slot == CAPE && !minecraft && l.cape() == Capes.CUSTOM) x = chip("wr:colour", null, "Colour", 0xFF000000 | l.colour(), x, y, pop == Pop.COLOUR, null, () -> pop(Pop.COLOUR));
        if (!minecraft && sky(l)) x = chip("wr:skies", I_SKY, fit(Style.L_SUB_B, LobbyThumbs.sky(l.sky())[1], 110), 0, x, y, false, "Pick another sky", () -> skies(true));
        if (!l.equals(opened) && x - 80 > left) x = chip("wr:undo", I_UNDO, "Undo", 0, x, y, false, "Back to the look you came with", () -> closet.wear(opened, true));
        String s = slot != CAPE || which == KROVEX || skins.account == null ? null : skins.busy != null ? skins.busy : minecraft && l.cape() >= 0 ? "Your Krovex cape is on top" : l.wings() > 0 && l.cape() < 0 && closet.minecraftCape() != null ? "Your wings hide your Minecraft cape" : null;
        if (s != null && x - DeckType.width(Style.L_SUB, s) - 6 > left) DeckType.drawRight(Style.L_SUB, s, x - 6, y + CHIP / 2, MUTED);
    }

    static final String I_WIND = "M3 9h10a3 3 0 1 0-3-3M3 13h15a3 3 0 1 1-3 3M3 17h6a2 2 0 1 1-2 2", I_SKY = "M7 18a4 4 0 0 1-.5-8A5.500 5.500 0 0 1 17 9a4.500 4.500 0 0 1 .5 9z";

    /** A small pill like the tabs, its right edge at {@code right}; returns where the next one to the left ends. {@code dot} = a round colour instead of an icon. */
    static float chip(String id, String icon, String label, int dot, float right, float y, boolean on, String tip, Runnable press) {
        float w = DeckType.width(Style.L_SUB_B, label) + 42, x = right - w, cy = y + CHIP / 2, hv = hover(id);
        DeckGfx.box(x, y, w, CHIP, CHIP / 2, DeckControls.solid(on ? accent(.30) : white(.09 + .08 * hv)), on ? accent(.9) : white(.13), 0);
        if (dot != 0) DeckGfx.box(x + 10, cy - 7, 14, 14, 7, DeckControls.solid(dot), white(.45), 0);
        else DeckGfx.icon(icon, x + 10, cy - 7.5f, 15, 1.9f, WHITE);
        DeckType.draw(Style.L_SUB_B, label, x + 30, cy, WHITE);
        DeckHits.add(id, x, y, w, CHIP, Cursor.HAND, press);
        if (tip != null && DeckHits.isTop(id)) tip(tip, x + w / 2, y - 34);
        return x - 6;
    }

    // ------------------------------------------------------------------ the small panel: colour, wind

    private void pop(Pop p) {
        endDrag();
        pop = pop == p ? Pop.NONE : p;
        popAt = System.nanoTime();
    }

    /** Drawn over everything else of the page; {@code r} = the shelf. */
    void pop(Rect r) {
        if (pop == Pop.NONE) return;
        boolean colour = pop == Pop.COLOUR, wavy = closet.flag("wavy", true);
        float w = 268, h = colour ? 118 : wavy ? 112 : 58, x = r.r() - 18 - w, y = r.y() - 8 - h;
        float in = DeckAnim.reduced() ? 1 : DeckAnim.out(Math.clamp((System.nanoTime() - popAt) / 1.8e8f, 0, 1));
        DeckGfx.pushAlpha(in);
        DeckGfx.pushOffset(0, 8 * (1 - in));
        sheet(x, y, w, h, 16);
        DeckHits.add("wr:pop", x, y, w, h, Cursor.ARROW, null);
        if (colour) colour(closet.look(), x + 18, y + 18, w - 36);
        else wind(wavy, x + 18, y + 16, w - 36);
        DeckGfx.popOffset();
        DeckGfx.popAlpha();
    }

    private void colour(Look l, float x, float y, float w) {
        int rgb = l.colour();
        float[] hsv = java.awt.Color.RGBtoHSB(rgb >> 16 & 255, rgb >> 8 & 255, rgb & 255, null);
        if (hsv[1] > .02f && hsv[2] > .02f && drag == null) hue = hsv[0];
        float shade = hsv[2] < .999f ? hsv[2] / 2 : 1 - hsv[1] / 2;
        text(Style.L_ROW, "Your colour", x, y + 8, WHITE);
        DeckType.drawRight(Style.L_SUB, String.format("#%06X", rgb & 0xFFFFFF), x + w - 26, y + 8, MUTED);
        DeckGfx.box(x + w - 18, y - 1, 18, 18, 9, DeckControls.solid(0xFF000000 | rgb), white(.3), 0);
        float hy = y + 35, sy = y + 63;
        int full = 0xFF000000 | java.awt.Color.HSBtoRGB(Math.round(hue * 64) / 64f, 1, 1);
        DeckGfx.box(x, hy, w, 12, 6, Grad.stops(90, RAINBOW, RAINBOW_AT), white(.18), 0);
        DeckGfx.box(x, sy, w, 12, 6, Grad.stops(90, new int[] {0xFF000000, full, 0xFFFFFFFF}, new double[] {0, .5, 1}), white(.18), 0);
        bar("hue", x, hy, w, 12, hue, full, v -> { hue = Math.min(v, .999f); recolour(hue, shade); });
        bar("shade", x, sy, w, 12, shade, 0xFF000000 | rgb, v -> recolour(hue, v));
    }

    private static final int[] RAINBOW = {0xFFFF0000, 0xFFFFFF00, 0xFF00FF00, 0xFF00FFFF, 0xFF0000FF, 0xFFFF00FF, 0xFFFF0000};
    private static final double[] RAINBOW_AT = {0, 1 / 6d, 2 / 6d, 3 / 6d, 4 / 6d, 5 / 6d, 1};

    /** {@code shade} 0 = black, .5 = the full colour, 1 = white. */
    private void recolour(float hue, float shade) {
        int rgb = (shade <= .5f ? java.awt.Color.HSBtoRGB(hue, 1, shade * 2) : java.awt.Color.HSBtoRGB(hue, 2 - shade * 2, 1)) & 0xFFFFFF;
        closet.wear(closet.look().colour(rgb), false);
    }

    private void wind(boolean wavy, float x, float y, float w) {
        text(Style.L_ROW, "Moves in the wind", x, y + 13, WHITE);
        DeckControls.toggle(x + w - 40, y + 1, ease("wr:wavy", wavy, 160));
        DeckHits.add("wr:wavy", x - 6, y - 4, w + 12, 34, Cursor.HAND, () -> closet.flag("wavy", true, !wavy));
        if (!wavy) return;
        float v = closet.wave() / 2, by = y + 69;
        text(Style.L_SUB, "How much", x, y + 47, TEXT_2);
        DeckType.drawRight(Style.L_SUB, Math.round(v * 200) + "%", x + w, y + 47, MUTED);
        DeckGfx.box(x, by, w, 6, 3, DeckControls.solid(white(.14)), 0, 0);
        DeckGfx.box(x, by, Math.max(6, 8 + (w - 16) * v), 6, 3, primaryFill(), 0, 0);
        bar("wave", x, by, w, 6, v, WHITE, t -> closet.wave(Math.round(t * 40) / 20f, false));
    }

    /** The round grip of a bar and its dragging; {@code set} gets 0..1 while it moves, the settings are saved when it is let go. */
    private void bar(String name, float x, float y, float w, float h, float at, int fill, Consumer<Float> set) {
        if (name.equals(drag)) {
            if (closet.pressed()) set.accept(Math.clamp((DeckGfx.mouseX() - x - 8) / (w - 16), 0f, 1f));
            else endDrag();
        }
        float gx = x + 8 + (w - 16) * Math.clamp(at, 0, 1), gy = y + h / 2;
        DeckGfx.box(gx - 8, gy - 8, 16, 16, 8, DeckControls.solid(WHITE), 0, 0);
        DeckGfx.box(gx - 5.5f, gy - 5.5f, 11, 11, 5.5f, DeckControls.solid(fill == WHITE ? accent() : fill), 0, 0);
        DeckHits.add("wr:bar:" + name, x - 4, gy - 11, w + 8, 22, Cursor.HAND, () -> {
            drag = name;
            set.accept(Math.clamp((DeckGfx.mouseX() - x - 8) / (w - 16), 0f, 1f));
        });
    }

    /** Saves what a bar changed. */
    void endDrag() {
        if (drag == null) return;
        drag = null;
        closet.wear(closet.look(), true);
    }
}
