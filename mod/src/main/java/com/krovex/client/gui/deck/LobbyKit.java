package com.krovex.client.gui.deck;

import com.krovex.client.gui.deck.DeckGfx.Grad;
import com.krovex.client.gui.deck.DeckHits.Cursor;
import com.krovex.client.gui.deck.DeckType.Style;
import java.util.List;
import java.util.function.IntConsumer;
import net.minecraft.client.input.KeyInput;
import net.minecraft.entity.player.SkinTextures;

/**
 * The parts every lobby page is made of, so they all look the same: dark see-through glass with a thin light line, icon
 * tiles, bold Inter, the accent on what is chosen (the look of the Gateway title). Positions come from {@link #frame}.
 * Everything is in design px inside a deck frame, and follows the menu theme.
 */
final class LobbyKit {
    private LobbyKit() {}

    // ------------------------------------------------------------------ where things go

    /** A rectangle in design px. */
    record Rect(float x, float y, float w, float h) {
        float r() { return x + w; }
        float b() { return y + h; }
        float cx() { return x + w / 2; }
        float cy() { return y + h / 2; }
    }

    /**
     * The places of one frame, from the window size. {@code l t r b} = the window's edges. {@code page} = everything right of
     * the rail between the top bar and the footer; {@code main} and {@code side} = the same, cut into a wide and a narrow panel.
     * {@code bar} = the Play bar, {@code shelf} = the Wardrobe's shelf, {@code drawer} = Social when it is open all the way.
     * {@code midX} = the middle of the part of the scene one sees (left of the drawer).
     */
    record Frame(float l, float t, float r, float b, Rect page, Rect main, Rect side, Rect bar, Rect shelf, Rect drawer, float midX, float age) {
        float w() { return r - l; }
        float h() { return b - t; }
        float cx() { return (l + r) / 2; }
        float mainX() { return main.x; }
        float mainY() { return main.y; }
        float mainW() { return main.w; }
        float mainH() { return main.h; }
        float sideX() { return side.x; }
        float sideY() { return side.y; }
        float sideW() { return side.w; }
        float sideH() { return side.h; }
    }

    /** Edge of the window, between panels, the narrow panel, the top bar, the footer line. */
    static final float MARGIN = 26, GAP = 14, SIDE_W = 306, TOP = 66, FOOT = 38;
    /** The rail: its distance to the edge and its width. */
    static final float RAIL_X = 14, RAIL_W = 72;
    static final float BAR_W = 880, BAR_H = 84, SHELF_H = 236, DRAWER_W = 520, DRAWER_X = 14;

    /** {@code age} = seconds since the page opened. */
    static Frame frame(float age) { return frame(age, 0, false); }

    /** {@code open} = how far the Social drawer is in, 0..1: the Play bar makes room for it. {@code bar} = the page shows the Play bar too: its panels end above it. */
    static Frame frame(float age, float open, boolean bar) {
        float[] w = DeckGfx.window();
        float l = w[0], t = w[1], r = l + w[2], b = t + w[3], left = l + RAIL_X + RAIL_W + 16, right = r - MARGIN, top = t + TOP, low = b - FOOT;
        Rect page = new Rect(left, top, right - left, low - top - (bar ? BAR_H + GAP : 0));
        Rect side = new Rect(right - SIDE_W, top, SIDE_W, page.h), main = new Rect(left, top, side.x - GAP - left, page.h);
        float seen = r - open * (DRAWER_X + DRAWER_W), mid = (l + r) / 2 * (1 - open) + (left + seen) / 2 * open;
        float bw = Math.min(BAR_W, 2 * Math.min(mid - left, seen - MARGIN - mid));
        return new Frame(l, t, r, b, page, main, side, new Rect(mid - bw / 2, low - BAR_H, bw, BAR_H), new Rect(left, low - SHELF_H, page.w, SHELF_H),
                new Rect(r - DRAWER_X - DRAWER_W, top, DRAWER_W, b - 14 - top), mid, age);
    }

    // ------------------------------------------------------------------ the mouse button

    private static boolean held;
    /** Is the left button down since a press on this screen (sliders, rows that are dragged)? The screen tells with {@link #held(boolean)}. */
    static boolean held() { return held; }
    public static void held(boolean down) { held = down; }

    // ------------------------------------------------------------------ colours

    static final int WHITE = 0xFFFFFFFF, TEXT_2 = 0xFFC3C6D2, MUTED = 0xFF9397A8, GREEN = 0xFF4ADE80, AMBER = 0xFFFBBF24, RED = 0xFFF87171;

    static int accent() { return 0xFF000000 | DeckPauseKit.accentRgb(); }
    static int accent(double alpha) { return DeckTheme.a(DeckPauseKit.accentRgb(), alpha); }
    static int white(double alpha) { return DeckTheme.a(0xFFFFFF, alpha); }

    private static int gradFor;
    private static Grad primary, glass, glassSolid, tile;

    private static void grads() {
        int a = DeckPauseKit.accentRgb(), key = a ^ DeckTheme.version() * 31;
        if (primary != null && key == gradFor) return;
        gradFor = key;
        // a grey accent (Monochrome) starts and ends darker, else white words on it are hard to read
        int r = a >> 16 & 255, g = a >> 8 & 255, b = a & 255;
        boolean grey = Math.max(r, Math.max(g, b)) - Math.min(r, Math.min(g, b)) < 24 && DeckPauseKit.onAccent() == WHITE;
        primary = Grad.of(135, 0xFF000000 | (grey ? DeckTheme.lerp(0xFF000000 | a, 0xFF05060C, .16) : DeckTheme.lerp(0xFF000000 | a, 0xFFFFFFFF, .14)),
                0xFF000000 | DeckTheme.lerp(0xFF000000 | a, 0xFF05060C, grey ? .46 : .30));
        int deep = DeckTheme.lerp(0xFF000000 | DeckTheme.BG & 0xFFFFFF, 0xFF07080E, .55) & 0xFFFFFF;
        glass = Grad.of(180, DeckTheme.a(DeckTheme.lerp(0xFF000000 | deep, 0xFF20243A, .30), .74), DeckTheme.a(deep, .80));
        glassSolid = Grad.of(180, DeckTheme.a(DeckTheme.lerp(0xFF000000 | deep, 0xFF20243A, .30), .97), DeckTheme.a(deep, .97));
        tile = Grad.of(180, white(.17), white(.10));
    }

    static Grad primaryFill() { grads(); return primary; }
    /** The theme's colours for a card that is painted on another thread. */
    static ToastPicture.Colours toastColours() { grads(); return new ToastPicture.Colours(glassSolid, tile, accent(), DeckPauseKit.onAccent()); }

    // ------------------------------------------------------------------ surfaces

    /** A big panel (pages, the Play card). */
    static void panel(float x, float y, float w, float h) { panel(x, y, w, h, 20); }

    static void panel(float x, float y, float w, float h, float r) {
        grads();
        DeckGfx.shadow(x, y, w, h, r, 0, 14, 40, 0x66000000);
        DeckGfx.box(x, y, w, h, r, glass, white(.10), white(.09));
    }

    /** The same, nearly solid: for things that lie over other text (menus, questions). */
    static void sheet(float x, float y, float w, float h, float r) {
        grads();
        DeckGfx.shadow(x, y, w, h, r, 0, 18, 50, 0x99000000);
        DeckGfx.box(x, y, w, h, r, glassSolid, white(.13), white(.10));
    }

    /** A card or row inside a panel. {@code hv} = hover 0..1; {@code on} = chosen (accent line). */
    static void card(float x, float y, float w, float h, float r, float hv, boolean on) {
        DeckGfx.box(x, y, w, h, r, DeckControls.solid(white(.05 + .05 * hv)), on ? accent(.95) : white(.08 + .08 * hv), 0);
        if (on) DeckGfx.box(x, y, w, h, r, DeckControls.solid(accent(.13)), 0, 0);
    }

    /** A rounded square behind an icon. */
    static void tile(float x, float y, float size, float r) { grads(); DeckGfx.box(x, y, size, size, r, tile, 0, 0); }

    static void divider(float x, float y, float w) { DeckGfx.rect(x, y, w, 1, white(.09)); }

    static void dot(float cx, float cy, int argb) { DeckGfx.box(cx - 3.5f, cy - 3.5f, 7, 7, 3.5f, DeckControls.solid(argb), 0, 0); }

    // ------------------------------------------------------------------ text

    static void text(Style st, String s, float x, float cy, int argb) { DeckType.draw(st, s, x, cy, argb); }

    /** Cut with "..." to {@code maxW}. Returns the width drawn. */
    static float text(Style st, String s, float x, float cy, float maxW, int argb) {
        String t = fit(st, s, maxW);
        DeckType.draw(st, t, x, cy, argb);
        return DeckType.width(st, t);
    }

    static String fit(Style st, String s, float maxW) { return DeckControls.ellipsize(st, s == null ? "" : s, maxW); }

    /** Page title with an optional back arrow in front; returns where it ends. */
    static float title(String id, String s, float x, float cy, Runnable back) {
        if (back != null) {
            float hv = hover(id, x - 7, cy - 17, 34, 34);
            if (hv > 0) DeckGfx.box(x - 7, cy - 17, 34, 34, 11, DeckControls.solid(white(.10 * hv)), 0, 0);
            DeckGfx.icon(I_BACK, x, cy - 10, 20, 2, WHITE);
            DeckHits.add(id, x - 7, cy - 17, 34, 34, Cursor.HAND, back);
            x += 34;
        }
        DeckType.draw(Style.L_TITLE, s, x, cy, WHITE);
        return x + DeckType.width(Style.L_TITLE, s);
    }

    // ------------------------------------------------------------------ hover

    /** Eased 0..1 while the mouse is on the hit rect {@code id} (added with DeckHits.add; the rect values are only for readability). */
    static float hover(String id, float x, float y, float w, float h) { return DeckAnim.smooth(id + "#h", 0).to(DeckHits.isTop(id) ? 1 : 0, 150); }
    static float hover(String id) { return hover(id, 0, 0, 0, 0); }

    /** Eased 0..1 for anything that is on or off. */
    static float ease(String id, boolean on, float ms) { return DeckAnim.smooth(id, on ? 1 : 0).to(on ? 1 : 0, ms); }

    // ------------------------------------------------------------------ buttons

    enum Look { PRIMARY, WHITE, GLASS, GHOST, DANGER }

    /** Width a button needs for its label (and icon). */
    static float buttonW(String label, String icon) { return DeckType.width(Style.L_BTN, label) + (icon == null ? 0 : label.isEmpty() ? 16 : 24) + 30; }

    /** {@code press} null = greyed out. {@code icon} may be null; an empty label = icon only. */
    static void button(String id, String label, String icon, float x, float y, float w, float h, Look look, Runnable press) {
        grads();
        float r = Math.min(12, h * .32f), hv = press == null ? 0 : hover(id), cy = y + h / 2;
        if (press == null) DeckGfx.pushAlpha(.42f);
        int ink = WHITE;
        switch (look) {
            case PRIMARY -> {
                DeckGfx.shadow(x, y, w, h, r, 0, 6, 22, accent(.45));
                DeckGfx.box(x, y, w, h, r, primary, white(.22), white(.25));
                ink = DeckPauseKit.onAccent();
            }
            case WHITE -> { DeckGfx.box(x, y, w, h, r, DeckControls.solid(0xFFF4F6FB), 0, 0); ink = 0xFF10131F; }
            case GLASS -> DeckGfx.box(x, y, w, h, r, DeckControls.solid(white(.09)), white(.13), 0);
            case DANGER -> { DeckGfx.box(x, y, w, h, r, DeckControls.solid(0xE6DC2F3C), 0x33FFFFFF, 0x30FFFFFF); }
            default -> { }
        }
        if (hv > 0) DeckGfx.box(x, y, w, h, r, DeckControls.solid(look == Look.WHITE ? DeckTheme.a(0, .07 * hv) : white((look == Look.GHOST ? .10 : .12) * hv)), 0, 0);
        Style st = h >= 44 ? Style.L_PLAY : Style.L_BTN;
        float is = h >= 44 ? 20 : 16, tw = label.isEmpty() ? 0 : DeckType.width(st, label), iw = icon == null ? 0 : is + (label.isEmpty() ? 0 : 8), sx = x + (w - tw - iw) / 2;
        if (icon != null) DeckGfx.icon(icon, sx, cy - is / 2, is, 1.9f, ink);
        if (!label.isEmpty()) DeckType.draw(st, fit(st, label, w - iw - 14), sx + iw, cy, ink);
        if (press == null) DeckGfx.popAlpha();
        DeckHits.add(id, x, y, w, h, press == null ? Cursor.ARROW : Cursor.HAND, press);
    }

    /** A bare icon with a round hover and a tooltip; {@code badge} &gt; 0 = a small number on it. {@code size} = the click square, the icon is half of it. */
    static void icon(String id, String path, float cx, float cy, float size, String tip, boolean on, int badge, Runnable press) {
        float hv = hover(id), is = size * .5f;
        if (hv > 0 || on) DeckGfx.box(cx - size / 2, cy - size / 2, size, size, size * .32f, DeckControls.solid(on ? accent(.28) : white(.11 * hv)), 0, 0);
        DeckGfx.icon(path, cx - is / 2, cy - is / 2, is, 1.9f, on || hv > .5f ? WHITE : 0xFFE2E4EC);
        if (badge > 0) badge(badge, cx + is * .72f, cy - is * .55f);
        DeckHits.add(id, cx - size / 2, cy - size / 2, size, size, Cursor.HAND, press);
        if (tip != null && DeckHits.isTop(id)) tip(tip, cx, cy + size / 2);
    }

    /** A small accent pill with a number, centred on the point. */
    static void badge(int n, float cx, float cy) {
        String s = n > 99 ? "99+" : Integer.toString(n);
        float w = Math.max(15, DeckType.width(Style.L_TINY, s) + 8);
        DeckGfx.box(cx - w / 2, cy - 7.5f, w, 15, 7.5f, DeckControls.solid(accent()), 0, 0);
        DeckType.drawCentre(Style.L_TINY, s, cx, cy, DeckPauseKit.onAccent());
    }

    /** One rounded box with 2-4 choices; the accent slides to the chosen one. */
    static void segments(String id, String[] labels, int active, float x, float y, float w, float h, IntConsumer pick) {
        grads();
        float r = Math.min(12, h * .32f), cw = (w - 6) / labels.length;
        DeckGfx.box(x, y, w, h, r, DeckControls.solid(DeckTheme.a(0x000000, .28)), white(.10), 0);
        float at = DeckAnim.smooth(id + "#at", active).to(active, 260);
        if (active >= 0) DeckGfx.box(x + 3 + at * cw, y + 3, cw, h - 6, r - 2, primary, white(.18), white(.20));
        for (int i = 0; i < labels.length; i++) {
            int k = i;
            float cx = x + 3 + cw * (i + .5f);
            DeckType.drawCentre(Style.L_BTN, fit(Style.L_BTN, labels[i], cw - 8), cx, y + h / 2,
                    i == active ? DeckPauseKit.onAccent() : DeckTheme.lerp(TEXT_2, WHITE, hover(id + i)));
            DeckHits.add(id + i, x + 3 + cw * i, y, cw, h, Cursor.HAND, i == active ? null : () -> pick.accept(k));
        }
    }

    /** Small filter pills in a row; returns where they end. {@code counts} may be null (0 = no number). */
    static float pills(String id, String[] labels, int[] counts, int active, float x, float y, float h, IntConsumer pick) {
        for (int i = 0; i < labels.length; i++) {
            int k = i;
            boolean on = i == active;
            String n = counts == null || counts[i] <= 0 ? null : Integer.toString(counts[i]);
            float tw = DeckType.width(Style.L_SUB_B, labels[i]), w = tw + 24 + (n == null ? 0 : DeckType.width(Style.L_SUB, n) + 6), hv = hover(id + i);
            DeckGfx.box(x, y, w, h, h / 2, DeckControls.solid(on ? white(.92) : white(.06 + .06 * hv)), on ? 0 : white(.10), 0);
            DeckType.draw(Style.L_SUB_B, labels[i], x + 12, y + h / 2, on ? 0xFF10131F : TEXT_2);
            if (n != null) DeckType.draw(Style.L_SUB, n, x + 12 + tw + 6, y + h / 2, on ? 0xFF5A6072 : MUTED);
            DeckHits.add(id + i, x, y, w, h, Cursor.HAND, on ? null : () -> pick.accept(k));
            x += w + 6;
        }
        return x;
    }

    /** A search or text box; type into {@code line} (its key / type methods) while {@code focused}. {@code icon} may be null. */
    static void field(String id, DeckLine line, String hint, String icon, float x, float y, float w, float h, boolean focused, Runnable press) {
        float hv = hover(id), cy = y + h / 2, tx = x + 13;
        DeckGfx.box(x, y, w, h, Math.min(12, h * .32f), DeckControls.solid(DeckTheme.a(0x000000, .30)), focused ? accent(.9) : white(.11 + .08 * hv), 0);
        if (icon != null) { DeckGfx.icon(icon, tx, cy - 8, 16, 1.9f, focused ? WHITE : MUTED); tx += 24; }
        float room = x + w - 12 - tx;
        String s = line.text();
        if (s.isEmpty()) DeckType.draw(Style.L_FIELD, fit(Style.L_FIELD, hint, room), tx + (focused ? 3 : 0), cy, MUTED);
        while (!s.isEmpty() && DeckType.width(Style.L_FIELD, s) > room - 3) s = s.substring(s.offsetByCodePoints(0, 1));
        float tw = s.isEmpty() ? 0 : DeckType.width(Style.L_FIELD, s);
        if (line.all()) DeckGfx.box(tx - 2, cy - 10, tw + 4, 20, 4, DeckControls.solid(accent(.40)), 0, 0);
        if (!s.isEmpty()) DeckType.draw(Style.L_FIELD, s, tx, cy, WHITE);
        if (focused && DeckLine.caretOn()) DeckGfx.rect(tx + tw + 1, cy - 8, 1.4f, 16, WHITE);
        DeckHits.add(id, x, y, w, h, Cursor.IBEAM, press);
    }

    /** What a list shows when there is nothing in it, centred on the point. */
    static void empty(String icon, String title, String line, float cx, float cy, float maxW) {
        tile(cx - 27, cy - 66, 54, 16);
        DeckGfx.icon(icon, cx - 13, cy - 52, 26, 1.7f, 0xFFE2E4EC);
        DeckType.drawCentre(Style.L_HEAD, fit(Style.L_HEAD, title, maxW), cx, cy + 10, WHITE);
        float y = cy + 32;
        for (String s : DeckType.wrap(Style.L_SUB, line, maxW)) { DeckType.drawCentre(Style.L_SUB, s, cx, y, MUTED); y += 17; }
    }

    // ------------------------------------------------------------------ faces

    /** A player's face with round corners; a drawn person while there is no skin. */
    static void face(SkinTextures skin, float x, float y, float size) {
        if (DeckHeads.draw(skin, x, y, size)) return;
        tile(x, y, size, size * .2f);
        DeckGfx.icon(I_PERSON, x + size * .2f, y + size * .2f, size * .6f, 1.9f, WHITE);
    }

    /** A round face around the point; the first letter while there is no skin. {@code dot} = colour of the status dot (0 = none), {@code badge} = a number on it (0 = none). */
    static void roundFace(SkinTextures skin, String name, float cx, float cy, float size, int dot, int badge) {
        float x = cx - size / 2, y = cy - size / 2;
        if (!DeckHeads.drawRound(skin, x, y, size)) {
            tile(x, y, size, size / 2);
            DeckType.drawCentre(size >= 40 ? Style.L_HEAD : Style.L_ROW, name.isEmpty() ? "?" : name.substring(0, name.offsetByCodePoints(0, 1)).toUpperCase(java.util.Locale.ROOT), cx, cy, TEXT_2);
        }
        if (dot != 0) {
            float d = Math.max(9, size * .27f), at = size / 2 * .74f;
            DeckGfx.box(cx + at - d / 2 - 2, cy + at - d / 2 - 2, d + 4, d + 4, d / 2 + 2, DeckControls.solid(0xFF10131F), 0, 0);
            DeckGfx.box(cx + at - d / 2, cy + at - d / 2, d, d, d / 2, DeckControls.solid(dot), 0, 0);
        }
        if (badge > 0) badge(badge, cx + size * .36f, cy - size * .36f);
    }

    // ------------------------------------------------------------------ rail, island, drawer

    /** One entry of the rail: icon over a small word; {@code on} = its page is open. {@code badge} 0 = none. */
    static void railButton(String id, String icon, String word, float x, float y, float w, float h, boolean on, int badge, Runnable press) {
        grads();
        float hv = hover(id), at = ease(id + "#on", on, 220), cx = x + w / 2;
        if (hv > 0) DeckGfx.box(x, y, w, h, 14, DeckControls.solid(white(.09 * hv)), 0, 0);
        if (at > .01f) {
            DeckGfx.pushAlpha(at);
            DeckGfx.box(x, y, w, h, 14, primary, white(.20), white(.22));
            DeckGfx.popAlpha();
        }
        int ink = DeckTheme.lerp(DeckTheme.lerp(TEXT_2, WHITE, hv), DeckPauseKit.onAccent(), at);
        DeckGfx.icon(icon, cx - 10, y + h / 2 - 19, 20, 1.9f, ink);
        DeckType.drawCentre(Style.L_RAIL, fit(Style.L_RAIL, word, w - 4), cx, y + h - 14, ink);
        if (badge > 0) badge(badge, cx + 14, y + h / 2 - 18);
        DeckHits.add(id, x, y, w, h, Cursor.HAND, press);
    }

    /** One long pill of glass behind a row of icons. */
    static void island(float x, float y, float w, float h) {
        panel(x, y, w, h, h / 2);
        DeckHits.add("lk:island", x, y, w, h, Cursor.ARROW, null);
    }

    /** The drawer's glass, more solid than a panel because the scene behind it stays sharp. */
    static void drawer(Rect r) {
        grads();
        DeckGfx.shadow(r.x, r.y, r.w, r.h, 22, 0, 16, 60, 0x80000000);
        DeckGfx.box(r.x, r.y, r.w, r.h, 22, glassSolid, white(.12), white(.10));
        DeckHits.add("lk:drawer", r.x, r.y, r.w, r.h, Cursor.ARROW, null);
    }

    /** The shelf's glass with its tabs; returns the room under them for one row of cards (as wide as the shelf). */
    static Rect shelf(String id, Rect r, String[] tabs, int on, IntConsumer pick) {
        panel(r.x, r.y, r.w, r.h, 22);
        DeckHits.add(id + ":bg", r.x, r.y, r.w, r.h, Cursor.ARROW, null);
        pills(id + ":t", tabs, null, on, r.x + 18, r.y + 14, 28, pick);
        return new Rect(r.x + 16, r.y + 54, r.w - 32, r.h - 54 - 14);
    }

    /** A round glass button that stands free over the scene. */
    static void roundButton(String id, String icon, float cx, float cy, float size, String tip, boolean on, Runnable press) {
        grads();
        float x = cx - size / 2, y = cy - size / 2, hv = press == null ? 0 : hover(id);
        if (press == null) DeckGfx.pushAlpha(.42f);
        DeckGfx.shadow(x, y, size, size, size / 2, 0, 6, 20, 0x59000000);
        DeckGfx.box(x, y, size, size, size / 2, on ? primary : glass, white(.12 + .16 * hv), white(.09));
        if (hv > 0) DeckGfx.box(x, y, size, size, size / 2, DeckControls.solid(white(.10 * hv)), 0, 0);
        DeckGfx.icon(icon, cx - size * .23f, cy - size * .23f, size * .46f, 1.9f, on ? DeckPauseKit.onAccent() : WHITE);
        if (press == null) DeckGfx.popAlpha();
        DeckHits.add(id, x, y, size, size, press == null ? Cursor.ARROW : Cursor.HAND, press);
        if (tip != null && DeckHits.isTop(id)) tip(tip, cx, y + size);
    }

    /**
     * A row of cards that scrolls sideways: wheel, dragging, arrows at the ends. {@code float x = row.begin("id", x, y, w, h)},
     * draw the cards from x on (skip those {@link #sees} says no to), add their clicks with {@link #hit}, {@code row.end(width of
     * everything)}. A card is clicked when the button comes up without having been moved, so dragging never picks one.
     */
    static final class Row {
        private final DeckAnim.Smooth at = new DeckAnim.Smooth(0);
        private String id = "";
        private float x, y, w, h, max, lastX, moved;
        private boolean grabbed;
        private long drawn;
        private Runnable pending;

        float begin(String id, float x, float y, float w, float h) {
            this.id = id; this.x = x; this.y = y; this.w = w; this.h = h;
            if (DeckGfx.frame() - drawn > 4) grabbed = false;       // the page was left with the button down: that click is over
            drawn = DeckGfx.frame();
            if (grabbed) {
                float mx = DeckGfx.mouseX(), d = mx - lastX;
                lastX = mx;
                moved += Math.abs(d);
                if (moved > 6 && max > 0) at.snap(Math.clamp(at.value - d, 0, max));
                if (!held) {
                    grabbed = false;
                    if (moved <= 6 && pending != null) pending.run();
                }
            }
            at.target = Math.clamp(at.target, 0, max);
            DeckGfx.clip(x, y, w, h);
            DeckHits.pushClip(x, y, w, h);
            DeckHits.add(id + ":row", x, y, w, h, Cursor.ARROW, () -> grab(null));
            return x - at.step(240);
        }

        private void grab(Runnable press) {
            grabbed = true;
            pending = press;
            moved = 0;
            lastX = DeckGfx.mouseX();
        }

        /** The click of a card; {@code press} null = it can only be dragged. */
        void hit(String id, float x, float y, float w, float h, Runnable press) { DeckHits.add(id, x, y, w, h, press == null ? Cursor.ARROW : Cursor.HAND, () -> grab(press)); }

        void end(float content) {
            DeckHits.popClip();
            DeckGfx.unclip();
            max = Math.max(0, content - w);
            float left = ease(id + "#l", at.target > 1, 160), right = ease(id + "#r", at.target < max - 1, 160);
            if (left > .02f) arrow(id + ":l", I_BACK, x + 20, left, -1);
            if (right > .02f) arrow(id + ":r", I_NEXT, x + w - 20, right, 1);
        }

        private void arrow(String id, String icon, float cx, float a, int way) {
            DeckGfx.pushAlpha(a);
            roundButton(id, icon, cx, y + h / 2, 34, null, false, () -> at.target = Math.clamp(at.target + way * w * .8f, 0, max));
            DeckGfx.popAlpha();
        }

        /** True when the mouse is over the row. */
        boolean wheel(float mx, float my, float amount) {
            if (mx < x || my < y || mx >= x + w || my >= y + h) return false;
            at.target = Math.clamp(at.target - amount * 120, 0, max);
            return true;
        }

        /** Back to the first card. */
        void start() { at.snap(0); }
        /** Moves softly until the card that starts {@code from} px after the first one is in sight. */
        void show(float from, float cardW) { if (from < at.target) at.target = from; else if (from + cardW > at.target + w) at.target = from + cardW - w; }
        boolean sees(float cardX, float cardW) { return cardX + cardW > x && cardX < x + w; }
    }

    // ------------------------------------------------------------------ scrolling

    /** A scrolling area: {@code float y = s.begin(x, y, w, h)}, draw rows from y on, {@code s.end(height of everything)}. */
    static final class Scroll {
        private final DeckAnim.Smooth at = new DeckAnim.Smooth(0);
        private float x, y, w, h, max;

        float begin(float x, float y, float w, float h) {
            this.x = x; this.y = y; this.w = w; this.h = h;
            at.target = Math.clamp(at.target, 0, max);
            DeckGfx.clip(x, y, w, h);
            DeckHits.pushClip(x, y, w, h);
            return y - at.step(240);
        }

        void end(float content) {
            DeckHits.popClip();
            DeckGfx.unclip();
            max = Math.max(0, content - h);
            if (max <= 0) return;
            float bar = Math.max(28, h * h / content);
            DeckGfx.box(x + w - 5, y + (h - bar) * Math.clamp(at.value / max, 0, 1), 4, bar, 2, DeckControls.solid(white(.24)), 0, 0);
        }

        /** Mouse wheel; true when the mouse is over the area. */
        boolean wheel(float mx, float my, float amount) {
            if (mx < x || my < y || mx >= x + w || my >= y + h) return false;
            at.target = Math.clamp(at.target - amount * 56, 0, max);
            return true;
        }

        /** Scrolls by this much (below 0 = up), wherever the mouse is. */
        void by(float delta) { at.target = Math.clamp(at.target + delta, 0, max); }

        void top() { at.snap(0); }
        /** Is a row at this y worth drawing? */
        boolean sees(float rowY, float rowH) { return rowY + rowH > y && rowY < y + h; }
    }

    // ------------------------------------------------------------------ tooltip, menus, questions, messages (the shell draws them last)

    private static String tip;
    private static float tipX, tipY;

    /** A small note under (or, near the bottom, above) the point, this frame only. */
    static void tip(String text, float cx, float y) { tip = text; tipX = cx; tipY = y; }

    record Entry(String label, String icon, boolean danger, Runnable press) {}

    private static List<Entry> menu;
    private static float menuX, menuY;
    private static long menuAt;

    /** Opens a small menu with its top right corner at the point (moved to stay in the window). */
    static void menu(float rightX, float y, List<Entry> entries) { menu = entries; menuX = rightX; menuY = y; menuAt = System.nanoTime(); }
    static boolean menuOpen() { return menu != null; }

    private record Question(String title, String line, String yes, boolean danger, Runnable press) {}
    private static Question question;
    private static long questionAt;

    /** Asks before something that cannot be undone (or that is easy to press by mistake). */
    static void ask(String title, String line, String yes, boolean danger, Runnable press) { question = new Question(title, line, yes, danger, press); questionAt = System.nanoTime(); }

    /** {@code name} = whose face stands at it (null = nobody's). */
    private record Pill(String text, SkinTextures skin, String name, boolean failed) {}
    private static Pill note;
    private static long noteAt;
    static void toast(String text) { toast(text, null, null); }
    /** About one friend: with their face. */
    static void toast(String text, SkinTextures skin, String name) { note = new Pill(text, skin, name, false); noteAt = System.nanoTime(); }
    /** Something did not work. */
    static void toastFailed(String text) { note = new Pill(text, null, null, true); noteAt = System.nanoTime(); }

    static boolean blocked() { return menu != null || question != null; }
    static void closeAll() { menu = null; question = null; }

    private static float since(long at, float seconds) { return DeckAnim.out(Math.clamp((System.nanoTime() - at) / 1e9f / seconds, 0, 1)); }

    /** Drawn by the shell after everything else. */
    static void overlays(Frame f) {
        if (menu != null) {
            float w = 170;
            for (Entry e : menu) w = Math.max(w, DeckType.width(Style.L_ROW, e.label()) + 62);
            float h = menu.size() * 36 + 12, x = Math.clamp(menuX - w, f.l + 8, f.r - 8 - w), y = Math.clamp(menuY, f.t + 8, f.b - 8 - h), a = since(menuAt, .16f);
            DeckHits.add("lk:out", f.l, f.t, f.w(), f.h(), Cursor.ARROW, () -> menu = null);
            DeckGfx.pushAlpha(a);
            DeckGfx.pushOffset(0, -6 * (1 - a));
            sheet(x, y, w, h, 14);
            DeckHits.add("lk:menu", x, y, w, h, Cursor.ARROW, null);
            for (int i = 0; i < menu.size(); i++) {
                Entry e = menu.get(i);
                float ry = y + 6 + i * 36, hv = hover("lk:m" + i);
                if (hv > 0) DeckGfx.box(x + 6, ry, w - 12, 36, 10, DeckControls.solid(e.danger() ? DeckTheme.a(RED, .16 * hv) : white(.09 * hv)), 0, 0);
                int ink = e.danger() ? 0xFFFCA5A5 : WHITE;
                if (e.icon() != null) DeckGfx.icon(e.icon(), x + 18, ry + 10, 16, 1.9f, ink);
                DeckType.draw(Style.L_ROW, e.label(), x + 44, ry + 18, ink);
                DeckHits.add("lk:m" + i, x + 6, ry, w - 12, 36, Cursor.HAND, () -> { menu = null; if (e.press() != null) e.press().run(); });
            }
            DeckGfx.popOffset();
            DeckGfx.popAlpha();
        }
        if (question != null) {
            Question q = question;
            float a = since(questionAt, .2f), w = 420;
            List<String> lines = DeckType.wrap(Style.L_SUB, q.line(), w - 56);
            float h = 132 + lines.size() * 18, x = f.cx() - w / 2, y = (f.t + f.b - h) / 2 + 10 * (1 - a);
            DeckGfx.pushAlpha(a);
            DeckGfx.rect(f.l, f.t, f.w(), f.h(), DeckTheme.a(0x05060C, .62));
            DeckHits.add("lk:veil", f.l, f.t, f.w(), f.h(), Cursor.ARROW, null);
            sheet(x, y, w, h, 20);
            DeckType.draw(Style.L_HEAD, fit(Style.L_HEAD, q.title(), w - 56), x + 28, y + 36, WHITE);
            for (int i = 0; i < lines.size(); i++) DeckType.draw(Style.L_SUB, lines.get(i), x + 28, y + 64 + i * 18, TEXT_2);
            float bw = (w - 56 - 10) / 2, by = y + h - 62;
            button("lk:no", "Cancel", null, x + 28, by, bw, 38, Look.GLASS, () -> question = null);
            button("lk:yes", q.yes(), null, x + 28 + bw + 10, by, bw, 38, q.danger() ? Look.DANGER : Look.PRIMARY, () -> { question = null; q.press().run(); });
            DeckGfx.popAlpha();
        }
        if (note != null) {
            float t = (System.nanoTime() - noteAt) / 1e9f, a = Math.min(Math.clamp(t / .18f, 0, 1), Math.clamp((3 - t) / .4f, 0, 1));
            if (t > 3) note = null;
            else {
                float w = Math.min(560, DeckType.width(Style.L_BTN, note.text) + 62), x = f.cx() - w / 2, y = f.t + 74;
                DeckGfx.pushAlpha(a);
                sheet(x, y, w, 38, 13);
                if (note.name != null) roundFace(note.skin, note.name, x + 24, y + 19, 22, 0, 0);
                else if (note.failed) DeckGfx.icon(KrovexToast.I_WARN, x + 15, y + 10, 18, 2, RED);
                else DeckGfx.iconFilled(DeckMenuScreen.K_ICON, x + 17, y + 12, 14, WHITE);
                DeckType.draw(Style.L_BTN, fit(Style.L_BTN, note.text, w - 58), x + 42, y + 19, WHITE);
                DeckGfx.popAlpha();
            }
        }
        if (tip != null && !blocked()) {
            float w = DeckType.width(Style.L_SUB_B, tip) + 20, x = Math.clamp(tipX - w / 2, f.l + 6, f.r - 6 - w), y = tipY + 8 + 26 > f.b ? tipY - 72 : tipY + 6;
            sheet(x, y, w, 26, 8);
            DeckType.draw(Style.L_SUB_B, tip, x + 10, y + 13, WHITE);
        }
        tip = null;
    }

    /** Keys for an open question or menu; true = used. */
    static boolean key(KeyInput in) {
        if (question != null) {
            Question q = question;
            if (in.key() == 257 || in.key() == 335) { question = null; q.press().run(); }
            else if (in.key() == 256) question = null;
            return true;
        }
        if (menu == null) return false;
        if (in.key() == 256) menu = null;
        return true;                                               // nothing behind an open menu
    }

    // ------------------------------------------------------------------ icons every page uses (24 x 24 stroke paths)

    static final String I_BACK = "M15 5l-7 7 7 7", I_NEXT = "M9 5l7 7-7 7", I_DOWN = "M5 9l7 7 7-7", I_CLOSE = "M6 6l12 12M18 6L6 18", I_CHECK = "M5 12.5l4.5 4.5L19 7.5",
            I_PLUS = "M12 5v14M5 12h14", I_SEARCH = DeckIcons.SEARCH, I_MORE = "M12 5h.01M12 12h.01M12 19h.01", I_PLAY = "M8 5.5v13l10.5-6.5z", I_ARROW = "M5 12h14M13 6l6 6-6 6",
            I_REFRESH = "M20 11a8 8 0 1 0-2.3 5.7M20 5v6h-6", I_TRASH = "M5 7h14M10 7V4h4v3M7 7l1 13h8l1-13M10 11v5M14 11v5", I_EDIT = "M4 20l1-4L16 5l3 3L8 19zM14 7l3 3",
            I_STAR = "M12 3.5l2.6 5.4 5.9.8-4.3 4.1 1 5.9-5.2-2.8-5.2 2.8 1-5.9L3.5 9.7l5.9-.8z", I_PERSON = "M12 12a4 4 0 1 0 0-8 4 4 0 0 0 0 8ZM4 21a8 8 0 0 1 16 0",
            I_PEOPLE = "M9 12a3.5 3.5 0 1 0 0-7 3.5 3.5 0 0 0 0 7ZM2.5 20a6.5 6.5 0 0 1 13 0M16 5.3a3.5 3.5 0 0 1 0 6.4M18.5 14.6a6.5 6.5 0 0 1 3 5.4",
            I_PERSON_ADD = "M10 12a4 4 0 1 0 0-8 4 4 0 0 0 0 8ZM2.5 21a7.5 7.5 0 0 1 13-5M19 14v6M16 17h6", I_GLOBE = "M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18ZM3 12h18M12 3c3 3 3 15 0 18M12 3c-3 3-3 15 0 18",
            I_WORLD = "M4 20l5-14 3 8 3-5 5 11z", I_CHAT = "M4 5h16v11H9l-5 4zM8 9h8M8 12h5", I_BELL = "M6 16V11a6 6 0 0 1 12 0v5l2 2H4zM10 21h4", I_GEAR = "M12 15.2a3.2 3.2 0 1 0 0-6.4 3.2 3.2 0 0 0 0 6.4ZM12 2.8v2.6M12 18.6v2.6M2.8 12h2.6M18.6 12h2.6M5.5 5.5l1.8 1.8M16.7 16.7l1.8 1.8M5.5 18.5l1.8-1.8M16.7 7.3l1.8-1.8",
            I_SLIDERS = "M4 7h9M17 7h3M4 17h3M11 17h9M13 7a2 2 0 1 0 4 0a2 2 0 0 0-4 0M7 17a2 2 0 1 0 4 0a2 2 0 0 0-4 0", I_PICTURE = "M4 5h16v14H4zM4 16l5-5 4 4 2.500-2.500L20 17M15.500 9.500h.01",
            I_SOUND = "M4 10v4h4l5 4V6L8 10zM16.500 9a4 4 0 0 1 0 6M19 6.500a8 8 0 0 1 0 11", I_FULL = "M4 9V4h5M20 9V4h-5M4 15v5h5M20 15v5h-5", I_LIST = "M4 6h16M4 12h16M4 18h10",
            I_CLOCK = "M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18ZM12 7v5l3 2", I_SMILE = "M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18ZM8 14s1.5 2 4 2 4-2 4-2M9 9h.01M15 9h.01", I_CAPE = "M6 4h12l1.500 16-7.500-2.500L4.500 20z",
            I_COPY = "M9 9h11v11H9zM5 15H4V4h11v1", I_FOLDER = "M3 7h6l2 2h10v10H3z", I_SEND = "M4 12l16-8-6 16-3-7z", I_BLOCK = "M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18ZM5.700 5.700l12.600 12.600", I_CROWN = "M4 18h16M4 18L3 7l5 4 4-6 4 6 5-4-1 11", I_POWER = "M12 4v8M7 6.500a8 8 0 1 0 10 0",
            I_MUTE = "M4 10v4h4l5 4V6L8 10zM17 9.500l5 5M22 9.500l-5 5", I_PIN = "M12 21s7-6.200 7-11.500a7 7 0 0 0-14 0C5 14.800 12 21 12 21zM12 12a2.500 2.500 0 1 0 0-5 2.500 2.500 0 0 0 0 5Z",
            I_UNDO = "M8 5L3.500 9.500 8 14M3.500 9.500H14a5.500 5.500 0 0 1 0 11H9", I_TURN = "M20 12a8 3.500 0 1 1-4-3M16 5v4h4", I_SHARE = "M12 15V4M8 8l4-4 4 4M5 13v7h14v-7",
            I_SAVE = "M5 4h11l3 3v13H5zM8 4v5h7V4M8 20v-6h8v6", I_ESSENTIAL = "M12 3l2.4 6.6L21 12l-6.6 2.4L12 21l-2.4-6.6L3 12l6.6-2.4z",
            I_PAUSE = "M8 5.500v13M16 5.500v13", I_PREVIOUS = "M18 6v12l-9-6zM6 6v12", I_FOLLOWING = "M6 6v12l9-6zM18 6v12", I_WAVE = "M8 13V6a1.500 1.500 0 0 1 3 0v5V4.500a1.500 1.500 0 0 1 3 0V11V6a1.500 1.500 0 0 1 3 0v8a6 6 0 0 1-11 3l-2.500-4a1.500 1.500 0 0 1 2.500-1.500z";
}
