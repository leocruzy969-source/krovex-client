package com.krovex.client.gui.deck;

import com.krovex.client.KrovexClientMod;
import com.krovex.client.gui.deck.DeckGfx.Grad;
import com.krovex.client.gui.deck.DeckHits.Cursor;
import com.krovex.client.gui.deck.DeckType.Style;
import com.krovex.client.gui.kx.Kx;
import com.krovex.client.gui.kx.KxBind;
import com.krovex.client.gui.kx.KxPrefs;
import com.krovex.client.gui.kx.KxProfiles;
import com.krovex.client.gui.kx.menu.Pages;
import com.krovex.client.sky.SkyPreset;
import com.krovex.client.sky.SkyPreviews;
import com.krovex.client.sky.SkyRenderer;
import net.minecraft.client.gui.DrawContext;

import java.util.ArrayList;
import java.util.List;

/**
 * First-time setup in the new menu's look: the same panel, header, heading row and footer as {@link DeckMenuScreen}, with
 * the steps where the tabs are. Steps: colour, sky (every preset, with its real picture), HUD, menu key, menus (title
 * screen and pause menu look, with a small drawn picture of each), "You're all set".
 * The screen itself ({@code KxWelcomeScreen}) owns the input events and the intro; every choice applies and saves at once.
 */
public final class DeckWelcome {
    /** What the setup shows and changes. The game uses {@link #GAME}; offline pictures bring their own. */
    public interface Data {
        Kx.Look look();
        void useLook(Kx.Look l);
        List<SkyPreset> skies();
        /** The sky in use; null = Minecraft's own. */
        String activeSky();
        void pickSky(SkyPreset s);
        /** The sky's picture (SkyPreviews.W x H), or null while it is being made. */
        int[] picture(SkyPreset s);
        List<String> profiles();
        String activeProfile();
        void pickProfile(String name);
        String menuKey();
        boolean listening();
        void listen();
        /** The title look (TitleStyle.LABELS order) and the pause look (PauseStyle.LABELS order); picking saves at once. */
        default int titleChoice() { return com.krovex.client.gui.kx.screens.title.TitleStyle.choice(); }
        default void pickTitle(int i) { com.krovex.client.gui.kx.screens.title.TitleStyle.setChoice(i); }
        default int pauseChoice() { return KxPrefs.pauseChoice(); }
        default void pickPause(int i) { KxPrefs.setPauseChoice(i); }
    }

    private static final float X0 = DeckMenuScreen.GRID_LEFT, X1 = DeckMenuScreen.RIGHT, W = X1 - X0;
    private static final float TOP = DeckMenuScreen.BODY_T, BOTTOM = DeckMenuScreen.FOOT_T - 14;
    private static final String[] STEPS = {"1  Colour", "2  Sky", "3  HUD", "4  Menu key", "5  Menus"};
    private static final String[][] HEADINGS = {{"Pick your colour", "for every screen."}, {"Pick a sky", "to play under."},
            {"Pick a HUD config", "to start with."}, {"Set your menu key", "to open Krovex."},
            {"Choose your menus", "title and pause."}, {"You're all set", "have fun."}};
    private static final String[] NOTES = {"Change it any time on the Theme page.", "Scroll for more. Change it any time on the Sky page.",
            "Switch or make your own on the Configs page.", "You can also change it in Controls.",
            "Change them any time on the title, pause and Options screens."};
    private static final String[] TAGS = {"All", "Calm", "Night", "Storm", "Vivid"};
    private static final int DONE = STEPS.length;

    private final Data data;
    private final Runnable finish;
    private int step;
    private String tag = "All";
    private final DeckAnim.Smooth scroll = new DeckAnim.Smooth(0);
    private float maxScroll;
    private boolean barDragged;
    private float barGrab;
    private boolean asked;

    public DeckWelcome(Data data, Runnable finish) {
        this.data = data;
        this.finish = finish;
        DeckState.resetForOpen();
    }

    public int step() { return step; }

    public void go(int s) {
        step = Math.clamp(s, 0, DONE);
        barDragged = false;
        KxBind.cancel();
    }

    /** Enter, or the button on the right of the footer. */
    public void next() { if (step == DONE) finish.run(); else go(step + 1); }

    // ------------------------------------------------------------------ input

    public void press() { DeckHits.press(); }
    public void release() { barDragged = false; }
    public void wheel(float v) {
        if (step == 1 && !barDragged) scroll.target = Math.clamp(scroll.target - v * 72, 0, maxScroll);
    }

    // ------------------------------------------------------------------ frame

    /** One frame; {@code shown} = seconds since the screen appeared (the entrance). */
    public void draw(DrawContext ctx, double mouseX, double mouseY, float shown) {
        DeckTheme.refresh();
        DeckGfx.setFrameExtraLeft(0);
        DeckGfx.begin(ctx, mouseX, mouseY);
        try {
            DeckHits.begin();
            if (!asked) {                                       // the pictures are made while the colour is being picked
                asked = true;
                for (SkyPreset s : data.skies()) data.picture(s);
                loadMenuPictures();
            }
            backdrop();
            float rise = DeckAnim.reduced() ? 1 : DeckAnim.out(Math.clamp(shown / 1.1f, 0f, 1f));
            DeckGfx.pushAlpha(rise);
            DeckGfx.pushOffset(0, DeckMenuScreen.RISE_PX * (1 - rise));
            try {
                DeckMenuScreen.panelAt(DeckMenuScreen.RING_X, DeckMenuScreen.RING_Y, DeckMenuScreen.RING_W, DeckMenuScreen.RING_H);
                header();
                heading();
                switch (step) {
                    case 0 -> colours();
                    case 1 -> skies();
                    case 2 -> profiles();
                    case 3 -> menuKey();
                    case 4 -> menus();
                    default -> finished();
                }
                footer();
            } finally {
                DeckGfx.popOffset();
                DeckGfx.popAlpha();
            }
            DeckHits.applyCursor();
        } finally {
            DeckGfx.end();
        }
    }

    /** The new menu's backdrop, without a world behind it. */
    static void backdrop() {
        float[] win = DeckGfx.window();
        DeckTheme.Palette pal = DeckTheme.palette();
        DeckGfx.rect(win[0], win[1], win[2], win[3], 0xFF000000 | DeckTheme.BG);
        int top = pal.bgGlowTop(), bot = pal.bgGlowBottom();
        DeckGfx.radial(640, -64, 2200, 1240, new int[] {DeckTheme.a(top, .38), DeckTheme.a(top, .20), DeckTheme.a(top, .06), DeckTheme.a(top, 0),
                DeckTheme.a(top, 0)}, new double[] {0, .35, .62, .80, 1});
        DeckGfx.radial(640, 896, 1800, 1000, new int[] {DeckTheme.a(bot, .28), DeckTheme.a(bot, 0), DeckTheme.a(bot, 0)}, new double[] {0, .78, 1});
        DeckMenuScreen.stars(win[0], win[1], win[2], win[3], .70f * DeckMenuScreen.twinkle());
    }

    private void header() {
        float cy = DeckMenuScreen.HEADER_CY, nx = DeckMenuScreen.NAME_X;
        DeckPauseKit.logo(X0, cy);
        DeckType.draw(Style.WORD_B, "Krovex", nx, cy, DeckTheme.TEXT);
        nx += DeckType.width(Style.WORD_B, "Krovex") + DeckType.space(Style.WORD_B);
        DeckType.draw(Style.WORD, "Client", nx, cy, DeckTheme.MUTED);
        DeckPauseKit.tag("setup", nx + DeckType.width(Style.WORD, "Client") + DeckMenuScreen.TAG_GAP, cy);
        if (step == DONE) return;
        Runnable[] jump = new Runnable[STEPS.length];
        for (int i = 0; i < jump.length; i++) { int s = i; jump[i] = () -> go(s); }
        DeckPauseKit.tabs("setup:step:", STEPS, step, jump, DeckMenuScreen.CENTRE_X, cy, X0 + 220, X1 - 120);
        quiet("setup:skip", "Skip setup", X1 - quietWidth("Skip setup"), cy - 16, 32, true, finish);
    }

    private void heading() {
        String[] h = HEADINGS[step];
        float cy = DeckMenuScreen.HEADING_CY;
        DeckType.draw(Style.EYEBROW, step == DONE ? "Setup done" : "Step " + (step + 1) + " of " + DONE, X0, DeckMenuScreen.EYEBROW_CY, DeckTheme.MUTED);
        DeckType.draw(Style.HEADING, h[0], X0, cy, DeckTheme.TEXT);
        DeckType.draw(Style.HEADING_EM, h[1], X0 + DeckType.width(Style.HEADING, h[0]) + DeckType.space(Style.HEADING), cy, DeckTheme.MUTED);
        if (step == 1) tagPills();
        DeckGfx.rect(DeckMenuScreen.IN_X, DeckMenuScreen.DIVIDER_Y, DeckMenuScreen.IN_R - DeckMenuScreen.IN_X, 1, DeckTheme.LINE);
    }

    private void footer() {
        if (step == DONE) return;
        DeckGfx.rect(DeckMenuScreen.IN_X, BOTTOM, DeckMenuScreen.IN_R - DeckMenuScreen.IN_X, 1, DeckTheme.LINE);
        float by = BOTTOM + 10, h = 34;
        quiet("setup:back", "Back", X0, by, h, step > 0, () -> go(step - 1));
        DeckType.drawCentre(Style.FOOT, NOTES[step], DeckMenuScreen.CENTRE_X, by + h / 2, DeckTheme.MUTED);
        DeckPauseKit.primary("setup:next", step == DONE - 1 ? "Finish" : "Next", X1 - 120, by, 120, h, true, this::next);
    }

    private static float quietWidth(String label) { return DeckType.width(Style.BUTTON, label) + 32; }

    /** A quiet outline button. */
    private static void quiet(String id, String label, float x, float y, float h, boolean enabled, Runnable press) {
        float w = quietWidth(label), r = DeckTheme.pill(h);
        boolean over = enabled && DeckHits.isTop(id);
        if (!enabled) DeckGfx.pushAlpha(.35f);
        DeckGfx.box(x, y, w, h, r, DeckControls.solid(over ? DeckTheme.a(0xFFFFFF, .09) : DeckTheme.CHIP_BG),
                over ? DeckTheme.a(DeckTheme.palette().hoverBorder(), .70) : DeckTheme.LINE_2, 0);
        DeckType.drawCentre(Style.BUTTON, label, x + w / 2, y + h / 2, over ? DeckTheme.TEXT : DeckTheme.TEXT_2);
        if (!enabled) DeckGfx.popAlpha();
        DeckHits.add(id, x, y, w, h, enabled ? Cursor.HAND : Cursor.ARROW, enabled ? press : null);
    }

    private static float hover(String id) { return DeckAnim.smooth(id + ":h", 0).to(DeckHits.isTop(id) ? 1 : 0, 300); }

    /** A card that can be picked: brighter under the mouse, an accent ring while it is the choice. */
    private static void pickCard(String id, float x, float y, float w, float h, float r, boolean on, Runnable press) {
        float hv = hover(id);
        DeckPauseKit.card(x, y, w, h, r);
        if (hv > 0) DeckGfx.box(x, y, w, h, r, DeckControls.solid(DeckTheme.a(0xFFFFFF, .05 * hv)), 0, 0);
        ring(x, y, w, h, r, on, hv);
        DeckHits.add(id, x, y, w, h, Cursor.HAND, press);
    }

    private static void ring(float x, float y, float w, float h, float r, boolean on, float hv) {
        DeckTheme.Palette pal = DeckTheme.palette();
        if (on) {
            DeckGfx.ring(x - 1, y - 1, w + 2, h + 2, r + 1, pal.accentArgb());
            DeckGfx.ring(x, y, w, h, r, pal.accentArgb());
        } else if (hv > 0) DeckGfx.ring(x, y, w, h, r, DeckTheme.a(pal.hoverBorder(), .70 * hv));
    }

    // ------------------------------------------------------------------ 1 colour

    private void colours() {
        Kx.Look cur = data.look();
        float w = W, y = TOP + 16;
        DeckType.draw(Style.EYEBROW, "Accent", X0, y + 6, DeckTheme.MUTED);
        y += 22;
        int ai = Kx.accentIndex(cur);
        float cw = (w - 5 * 12) / 6, ch = 90;
        for (int i = 0; i < Kx.accentCount(); i++) {
            float x = X0 + (i % 6) * (cw + 12), cy = y + (i / 6) * (ch + 12);
            Kx.Look l = new Kx.Look(cur.base(), Kx.accentHue(i), Kx.accentSat(i), 100);
            pickCard("setup:accent:" + i, x, cy, cw, ch, 14, i == ai, () -> data.useLook(l));
            int a = Kx.accentMap(DeckTheme.L2, l.hue(), l.sat(), 100), b = Kx.accentMap(DeckTheme.ACC, l.hue(), l.sat(), 100);
            DeckGfx.box(x + cw / 2 - 18, cy + 14, 36, 36, 18, Grad.of(145, a, b), 0x40FFFFFF, 0);
            DeckType.drawCentre(Style.NAV, Kx.accentName(i), x + cw / 2, cy + 69, i == ai ? DeckTheme.TEXT : DeckTheme.TEXT_2);
        }
        y += 2 * (ch + 12) + 6;
        DeckType.draw(Style.EYEBROW, "Background", X0, y + 6, DeckTheme.MUTED);
        y += 22;
        float bw = (w - 2 * 12) / 3, bh = 56;
        for (int i = 0; i < Kx.baseCount(); i++) {
            float x = X0 + (i % 3) * (bw + 12), by = y + (i / 3) * (bh + 10);
            Kx.Look l = new Kx.Look(i, cur.hue(), cur.sat(), cur.bright());
            boolean on = i == cur.base();
            pickCard("setup:base:" + i, x, by, bw, bh, 14, on, () -> data.useLook(l));
            int[] m = DeckTheme.mini(l);
            DeckGfx.box(x + 12, by + 12, 32, 32, 9, Grad.of(180, 0xFF000000 | m[0], 0xFF000000 | m[1]), DeckTheme.LINE_2, 0);
            DeckGfx.box(x + 18, by + 34, 20, 4, 2, DeckControls.solid(m[15]), 0, 0);
            DeckType.draw(Style.NAV, Kx.baseName(i), x + 56, by + 20, on ? DeckTheme.TEXT : DeckTheme.TEXT_2);
            DeckType.draw(Style.LABEL, DeckPauseKit.fit(Style.LABEL, Kx.baseDescription(i), bw - 66), x + 56, by + 38, DeckTheme.MUTED);
        }
    }

    /** "Nightfall" for a ready-made pair, else "Slate + Mint". */
    private static String lookName(Kx.Look l) {
        String name = Kx.presetFor(l);
        if (!KxPrefs.CUSTOM.equals(name)) return name;
        int ai = Kx.accentIndex(l);
        return Kx.baseName(l.base()) + " + " + (ai >= 0 ? Kx.accentName(ai) : "own colour");
    }

    // ------------------------------------------------------------------ 2 sky

    private static final int COLS = 4;
    private static final float GAP = 14, VIEW_H = BOTTOM - TOP;
    private static final float TILE_W = (W - 16 - (COLS - 1) * GAP) / COLS, TILE_H = Math.round(TILE_W * SkyPreviews.H / SkyPreviews.W);

    private void tagPills() {
        float gw = 10 - DeckMenuScreen.PILL_GAP, pad = DeckMenuScreen.PILL_PAD, ph = DeckMenuScreen.PILL_H;
        for (String t : TAGS) gw += DeckType.width(Style.PILL, t) + 2 * pad + DeckMenuScreen.PILL_GAP;
        float x = X1 - gw;
        DeckGfx.box(x, DeckMenuScreen.PILLS_GROUP_Y, gw, DeckMenuScreen.PILLS_GROUP_H, DeckTheme.R_CATEGORY_GROUP, Grad.solid(DeckTheme.CHIP_BG), DeckTheme.LINE, 0);
        x += 5;
        for (String t : TAGS) {
            float pw = DeckType.width(Style.PILL, t) + 2 * pad;
            String id = "setup:tag:" + t;
            boolean on = t.equals(tag);
            if (on) DeckFx.activePill(x, DeckMenuScreen.PILL_Y, pw, ph, DeckTheme.R_PILL);
            DeckType.draw(Style.PILL, t, x + pad, DeckMenuScreen.PILL_CY, on || DeckHits.isTop(id) ? DeckTheme.TEXT : DeckTheme.TEXT_2);
            DeckHits.add(id, x, DeckMenuScreen.PILL_Y, pw, ph, Cursor.HAND, () -> { tag = t; scroll.snap(0); });
            x += pw + DeckMenuScreen.PILL_GAP;
        }
    }

    /** The skies of the chosen filter, Minecraft's own first. */
    private List<SkyPreset> shownSkies() {
        List<SkyPreset> shown = new ArrayList<>();
        boolean all = tag.equals("All");
        for (SkyPreset s : data.skies()) {
            if (s.isVanilla()) { if (all) shown.add(0, s); }
            else if (all || !s.isImageSky() && Pages.skyTag(s).equals(tag)) shown.add(s);
        }
        return shown;
    }

    private void skies() {
        List<SkyPreset> shown = shownSkies();
        int rows = (shown.size() + COLS - 1) / COLS;
        float content = 16 + rows * (TILE_H + GAP) + 2;
        maxScroll = Math.max(0, content - VIEW_H);
        if (barDragged && maxScroll > 0) {
            float room = VIEW_H - 16 - barHeight(content);
            scroll.snap(Math.clamp((DeckGfx.mouseY() - barGrab - TOP - 8) / room, 0f, 1f) * maxScroll);
        }
        scroll.target = Math.clamp(scroll.target, 0f, maxScroll);
        float off = scroll.step(300);
        String active = data.activeSky();
        DeckGfx.clip(X0 - 12, TOP, W + 24, VIEW_H);
        DeckHits.pushClip(X0 - 12, TOP, W + 24, VIEW_H);
        try {
            for (int i = 0; i < shown.size(); i++) {
                float x = X0 + (i % COLS) * (TILE_W + GAP), y = TOP + 16 + (i / COLS) * (TILE_H + GAP) - off;
                if (y > TOP + VIEW_H || y + TILE_H < TOP) continue;
                SkyPreset s = shown.get(i);
                sky(s, s.isVanilla() ? active == null : s.id().equals(active), x, y);
            }
        } finally {
            DeckHits.popClip();
            DeckGfx.unclip();
        }
        if (maxScroll > 0) bar(content, off);
    }

    private void sky(SkyPreset s, boolean on, float x, float y) {
        String id = "setup:sky:" + s.id();
        float r = 14, hv = hover(id);
        DeckGfx.shadow(x, y, TILE_W, TILE_H, r, 0, 8, 22, DeckTheme.a(DeckTheme.INK, .45));
        int[] px = data.picture(s);
        if (px != null) {
            DeckGfx.image("setup-sky|" + s.id(), x, y, TILE_W, TILE_H, 0xFFFFFFFF, false, (w, h) -> cover(px, w, h, r * w / TILE_W));
        } else {
            DeckGfx.box(x, y, TILE_W, TILE_H, r, colours(s), 0, 0);
            DeckType.drawCentre(Style.LABEL, "Loading preview", x + TILE_W / 2, y + TILE_H / 2, 0xCCFFFFFF);
        }
        if (hv > 0) DeckGfx.box(x, y, TILE_W, TILE_H, r, DeckControls.solid(DeckTheme.a(0xFFFFFF, .10 * hv)), 0, 0);
        DeckGfx.ring(x, y, TILE_W, TILE_H, r, DeckTheme.LINE_2);
        ring(x, y, TILE_W, TILE_H, r, on, hv);
        String name = s.isVanilla() ? "Vanilla (off)" : DeckPauseKit.fit(Style.PILL, s.name(), TILE_W - 60);
        DeckGfx.box(x + 10, y + TILE_H - 36, DeckType.width(Style.PILL, name) + 20, 26, 13, DeckControls.solid(0xB30A0B12), 0x33FFFFFF, 0);
        DeckType.draw(Style.PILL, name, x + 20, y + TILE_H - 23, 0xFFFFFFFF);
        if (on) {
            float d = 24, tx = x + TILE_W - 10 - d, ty = y + 10;
            DeckGfx.box(tx, ty, d, d, d / 2, DeckControls.solid(DeckTheme.palette().accentArgb()), 0, 0);
            DeckGfx.icon("M5 12l4 4 10-10", tx + 5, ty + 5, 14, 3, DeckPauseKit.onAccent());
        }
        DeckHits.add(id, x, y, TILE_W, TILE_H, Cursor.HAND, () -> data.pickSky(s));
    }

    private static float barHeight(float content) { return Math.max(36, (VIEW_H - 16) * VIEW_H / content); }

    /** The scroll bar: shows there is more below, and can be dragged. */
    private void bar(float content, float off) {
        float h = barHeight(content), x = X1 - 6, y = TOP + 8 + (VIEW_H - 16 - h) * off / maxScroll;
        boolean over = barDragged || DeckHits.isTop("setup:bar");
        DeckGfx.box(x, TOP + 8, 6, VIEW_H - 16, 3, DeckControls.solid(DeckTheme.a(0xFFFFFF, .06)), 0, 0);
        DeckGfx.box(x, y, 6, h, 3, DeckControls.solid(DeckTheme.a(0xFFFFFF, over ? .55 : .30)), 0, 0);
        DeckHits.add("setup:bar", x - 5, y, 16, h, Cursor.HAND, () -> { barDragged = true; barGrab = DeckGfx.mouseY() - y; });
    }

    /** The sky's own colours, top to horizon: stands in until its picture is ready. */
    private static Grad colours(SkyPreset s) {
        int[] c = s.isVanilla() || s.isImageSky() ? null : SkyRenderer.previewColors(s.kind());
        if (c == null || c.length == 0) return Grad.of(180, 0xFF78A7FF, 0xFFB8D4FF);
        int[] out = new int[Math.max(2, c.length)];
        for (int i = 0; i < out.length; i++) out[i] = 0xFF000000 | c[Math.min(i, c.length - 1)];
        return Grad.of(180, out);
    }

    /** A preview picture scaled to w x h (covering it) with rounded corners. */
    private static int[] cover(int[] src, int w, int h, double r) { return cover(src, SkyPreviews.W, SkyPreviews.H, w, h, r); }

    static int[] cover(int[] src, int sw, int sh, int w, int h, double r) {
        int taps = 3;
        double k = Math.min((double) sw / w, (double) sh / h), ox = (sw - w * k) / 2, oy = (sh - h * k) / 2;
        int[] out = new int[w * h];
        java.util.stream.IntStream.range(0, h).parallel().forEach(y -> {
            double[] c = new double[3];
            for (int x = 0; x < w; x++) {
                double qx = Math.abs(x + .5 - w / 2.0) - (w / 2.0 - r), qy = Math.abs(y + .5 - h / 2.0) - (h / 2.0 - r);
                double in = Math.clamp(.5 - (Math.hypot(Math.max(qx, 0), Math.max(qy, 0)) + Math.min(Math.max(qx, qy), 0) - r), 0, 1);
                if (in <= 0) continue;
                c[0] = c[1] = c[2] = 0;
                for (int t = 0; t < taps * taps; t++) {
                    double fx = Math.clamp(ox + (x + (t % taps + .5) / taps) * k - .5, 0, sw - 1);
                    double fy = Math.clamp(oy + (y + (t / taps + .5) / taps) * k - .5, 0, sh - 1);
                    int x0 = (int) fx, y0 = (int) fy, x1 = Math.min(sw - 1, x0 + 1), y1 = Math.min(sh - 1, y0 + 1);
                    double ax = fx - x0, ay = fy - y0;
                    add(c, src[y0 * sw + x0], (1 - ax) * (1 - ay));
                    add(c, src[y0 * sw + x1], ax * (1 - ay));
                    add(c, src[y1 * sw + x0], (1 - ax) * ay);
                    add(c, src[y1 * sw + x1], ax * ay);
                }
                int n = taps * taps;
                out[y * w + x] = (int) Math.round(in * 255) << 24 | (int) Math.round(c[0] / n) << 16 | (int) Math.round(c[1] / n) << 8 | (int) Math.round(c[2] / n);
            }
        });
        return out;
    }

    private static void add(double[] c, int rgb, double k) {
        c[0] += (rgb >> 16 & 255) * k;
        c[1] += (rgb >> 8 & 255) * k;
        c[2] += (rgb & 255) * k;
    }

    // ------------------------------------------------------------------ 3 HUD config

    private void profiles() {
        List<String> names = data.profiles();
        float w = (W - 2 * GAP) / 3, h = 190, y = TOP + (VIEW_H - h) / 2;
        for (int i = 0; i < Math.min(3, names.size()); i++) {
            String name = names.get(i);
            boolean on = name.equals(data.activeProfile());
            float x = X0 + i * (w + GAP);
            pickCard("setup:hud:" + name, x, y, w, h, 18, on, () -> data.pickProfile(name));
            DeckPauseKit.tile(x + 22, y + 24, 46, 46, 13);
            DeckGfx.icon(switch (name) {
                case "PvP" -> "M14 4h6v6L9 21l-4-4zM5 13l6 6";
                case "Recording" -> "M3 7h12v10H3zM15 11l6-4v10l-6-4";
                default -> "M4 11l8-7 8 7v9h-5v-6H9v6H4z";
            }, x + 34, y + 36, 22, 1.8f, DeckTheme.TEXT);
            if (on) DeckPauseKit.tag("in use", x + w - 22 - DeckPauseKit.tagWidth("in use"), y + 40);
            DeckType.draw(Style.PV_TITLE, DeckPauseKit.fit(Style.PV_TITLE, name, w - 44), x + 22, y + 112, DeckTheme.TEXT);
            DeckType.draw(Style.DESC, DeckPauseKit.fit(Style.DESC, KxProfiles.desc(name), w - 44), x + 22, y + 140, DeckTheme.TEXT_2);
        }
    }

    // ------------------------------------------------------------------ 4 menu key

    private void menuKey() {
        float w = 460, h = 270, x = DeckMenuScreen.CENTRE_X - w / 2, y = TOP + (VIEW_H - h) / 2, cx = x + w / 2;
        DeckPauseKit.card(x, y, w, h, 20);
        boolean listening = data.listening();
        String key = listening ? "Press a key" : data.menuKey(), id = "setup:key";
        float kw = Math.max(150, DeckType.width(Style.HEADING, key) + 64), kh = 86, kx = cx - kw / 2, ky = y + 44;
        DeckGfx.box(kx, ky + 6, kw, kh, 18, DeckControls.solid(DeckTheme.a(0x000000, .45)), 0, 0);       // the side of the key
        DeckGfx.box(kx, ky, kw, kh, 18, DeckFx.tileFill(), DeckTheme.LINE_2, DeckTheme.CARD_INSET);
        ring(kx, ky, kw, kh, 18, listening, hover(id));
        DeckType.drawCentre(Style.HEADING, key, cx, ky + kh / 2, DeckTheme.TEXT);
        DeckHits.add(id, kx, ky, kw, kh, Cursor.HAND, data::listen);
        DeckType.drawCentre(Style.NAME, listening ? "Waiting for a key" : "Click the key to change it", cx, y + 182, DeckTheme.TEXT);
        DeckType.drawCentre(Style.DESC, "It opens and closes the Krovex menu in game.", cx, y + 210, DeckTheme.TEXT_2);
    }

    // ------------------------------------------------------------------ 5 menus

    private static final String[] TITLE_LABELS = com.krovex.client.gui.kx.screens.title.TitleStyle.LABELS;
    private static final String[] PAUSE_LABELS = com.krovex.client.gui.kx.screens.pause.PauseStyle.LABELS;
    private static final String[] TITLE_LINES = {"Friends under your sky", "Your own landscape", "A hall onto your sky", "Buttons in a bar",
            "Big Krovex cards", "Minecraft's own title"};
    private static final String[] PAUSE_LINES = {"Glass cards, menu on the right", "Big cards with your skin", "Minecraft's own pause",
            "The camera turns to you", "You in front, buttons in a bar"};

    /** Screenshots of every look (assets/krovex-client/textures/menu_preview/<title|pause>_<key>.png), 320 x 180. */
    private static final String[] TITLE_KEYS = {"lobby", "scene", "gateway", "dock", "classic", "vanilla"};
    private static final String[] PAUSE_KEYS = {"new", "classic", "vanilla", "spotlight", "dock"};
    private static final int MENU_W = 320, MENU_H = 180;
    private static final java.util.Map<String, int[]> MENU_PIX = new java.util.concurrent.ConcurrentHashMap<>();
    private static volatile boolean menuAsked;

    /** Reads the pictures once, off the render thread (step 1 is on screen meanwhile). */
    private static void loadMenuPictures() {
        if (menuAsked) return;
        menuAsked = true;
        Thread t = new Thread(() -> {
            for (String[] g : new String[][] {TITLE_KEYS, PAUSE_KEYS}) {
                String kind = g == TITLE_KEYS ? "title_" : "pause_";
                for (String k : g) {
                    try (var in = DeckWelcome.class.getResourceAsStream("/assets/krovex-client/textures/menu_preview/" + kind + k + ".png")) {
                        if (in == null) continue;
                        java.awt.image.BufferedImage img = javax.imageio.ImageIO.read(in);
                        if (img == null || img.getWidth() != MENU_W || img.getHeight() != MENU_H) continue;
                        MENU_PIX.put(kind + k, img.getRGB(0, 0, MENU_W, MENU_H, null, 0, MENU_W));
                    } catch (java.io.IOException | RuntimeException ignored) { }
                }
            }
        }, "Krovex setup pictures");
        t.setDaemon(true);
        t.start();
    }

    /** Frees the pictures when the setup closes (they are only needed there). */
    public static void dropMenuPictures() {
        MENU_PIX.clear();
        menuAsked = false;
    }

    /** Two rows of small pictures: the title screen looks, then the pause menu looks. Skipping keeps the defaults. */
    private void menus() {
        float total = menuRowH(TITLE_LABELS.length) + menuRowH(PAUSE_LABELS.length) + 12;
        float y = TOP + Math.max(14, (VIEW_H - total) / 2);       // centred in the body
        y = menuRow("title", "Title screen", TITLE_LABELS, TITLE_LINES, data.titleChoice(), data::pickTitle, true, y);
        menuRow("pause", "Pause menu", PAUSE_LABELS, PAUSE_LINES, data.pauseChoice(), data::pickPause, false, y + 12);
    }

    /** Height of a row of {@code n} pictures with its heading. */
    private static float menuRowH(int n) { return 22 + Math.round(((W - (n - 1) * 12) / n - 16) * .56f) + 8 + 52; }

    private float menuRow(String key, String title, String[] labels, String[] lines, int cur, java.util.function.IntConsumer pick, boolean titles, float y) {
        DeckType.draw(Style.EYEBROW, title, X0, y + 6, DeckTheme.MUTED);
        y += 22;
        int n = labels.length;
        float cw = (W - (n - 1) * 12) / n, pich = Math.round((cw - 16) * .56f), ch = pich + 8 + 52;
        for (int i = 0; i < n; i++) {
            float x = X0 + i * (cw + 12);
            int pickI = i;
            boolean on = i == cur;
            pickCard("setup:" + key + ":" + i, x, y, cw, ch, 14, on, () -> pick.accept(pickI));
            String name = (titles ? "title_" + TITLE_KEYS[i] : "pause_" + PAUSE_KEYS[i]);
            int[] px = MENU_PIX.get(name);
            if (px != null) {
                float pw = cw - 16;
                DeckGfx.image("setup-menu|" + name, x + 8, y + 8, pw, pich, 0xFFFFFFFF, false, (w, h) -> cover(px, MENU_W, MENU_H, w, h, 6.0 * w / pw));
                DeckGfx.ring(x + 8, y + 8, pw, pich, 6, DeckTheme.LINE_2);
            } else menuPicture(titles, i, x + 8, y + 8, cw - 16, pich);      // picture missing: the drawn sketch
            DeckType.draw(Style.NAV, DeckPauseKit.fit(Style.NAV, labels[i], cw - 24), x + 12, y + 8 + pich + 20, on ? DeckTheme.TEXT : DeckTheme.TEXT_2);
            DeckType.draw(Style.LABEL, DeckPauseKit.fit(Style.LABEL, lines[i], cw - 24), x + 12, y + 8 + pich + 39, DeckTheme.MUTED);
            if (on) {
                float d = 20, tx = x + cw - 8 - 6 - d, ty = y + 8 + 6;
                DeckGfx.box(tx, ty, d, d, d / 2, DeckControls.solid(DeckTheme.palette().accentArgb()), 0, 0);
                DeckGfx.icon("M5 12l4 4 10-10", tx + 4, ty + 4, 12, 3, DeckPauseKit.onAccent());
            }
        }
        return y + ch;
    }

    /**
     * A small drawn picture of one menu look (not a screenshot): the parts that tell the looks apart, in their places.
     * {@code titles} = the title screen looks (TitleStyle order), else the pause looks (PauseStyle order).
     */
    static void menuPicture(boolean titles, int i, float x, float y, float w, float h) {
        float r = 4;                                 // small: square shapes are clipped, not rounded
        int acc = DeckTheme.palette().accentArgb();
        DeckGfx.clip(x, y, w, h);
        try {
            String look = titles ? TITLE_KEYS[i] : PAUSE_KEYS[i];
            boolean world = !titles;                     // a pause menu has your world behind it
            // ---- backdrop
            if (titles && look.equals("classic")) {
                DeckGfx.box(x, y, w, h, r, Grad.of(160, 0xFF2A1450, 0xFF0E0820), 0, 0);
            } else if (titles && look.equals("gateway")) {
                DeckGfx.box(x, y, w, h, r, Grad.of(180, 0xFF3A3A42, 0xFF1C1C22), 0, 0);
                float aw = w * .36f, ax = x + (w - aw) / 2, ay = y + h * .18f;
                DeckGfx.box(ax, ay, aw, h - (ay - y), aw / 2, Grad.of(180, 0xFF6FA8FF, 0xFFC9DEFF), 0, 0);
                for (int k = 0; k < 4; k++) {               // stone blocks on the walls
                    DeckGfx.rect(x + 6, y + 8 + k * h * .22f, w * .2f, 1, 0x40FFFFFF);
                    DeckGfx.rect(x + w - 6 - w * .2f, y + 8 + k * h * .22f, w * .2f, 1, 0x40FFFFFF);
                }
                DeckGfx.rect(x, y + h * .86f, w, h * .14f, 0xFF2A2A30);
            } else if (titles && look.equals("vanilla")) {
                DeckGfx.box(x, y, w, h, r, Grad.of(180, 0xFF7B9FC9, 0xFF55704A), 0, 0);
                DeckGfx.rect(x, y + h * .62f, w, h * .38f, 0xFF4A6A38);
            } else {
                landscape(x, y, w, h, r, world);
            }
            if (world && !look.equals("spotlight")) DeckGfx.rect(x, y, w, h, look.equals("vanilla") ? 0x73000000 : 0x8C0A0618);   // dimmed / blurred world
            // ---- the parts
            switch (look) {
                case "lobby" -> {
                    logoBar(x + w * .05f, y + h * .08f, w * .16f, 0xFFFFFFFF);
                    for (int k = 0; k < 4; k++) DeckGfx.rect(x + w * (.33f + k * .1f), y + h * .09f, w * .06f, 2, k == 0 ? acc : 0xB3FFFFFF);
                    player(x + w * .32f, y + h * .36f, h * .38f);
                    player(x + w * .47f, y + h * .3f, h * .5f);
                    player(x + w * .6f, y + h * .38f, h * .36f);
                    DeckGfx.box(x + w * .72f, y + h * .5f, w * .24f, h * .42f, 5, Grad.solid(0xB3101018), 0x40FFFFFF, 0);
                    pill(x + w * .74f, y + h * .74f, w * .2f, h * .11f, acc);
                }
                case "scene" -> {
                    logoBar(x + w * .07f, y + h * .14f, w * .3f, 0xFFFFFFFF);
                    for (int k = 0; k < 4; k++) pill(x + w * .07f, y + h * (.36f + k * .13f), w * .3f, h * .09f, k == 0 ? acc : 0x8CFFFFFF);
                }
                case "gateway" -> {
                    logoBar(x + (w - w * .3f) / 2, y + h * .06f, w * .3f, 0xFFFFFFFF);
                    for (int k = 0; k < 3; k++) pill(x + (w - w * .26f) / 2, y + h * (.52f + k * .13f), w * .26f, h * .09f, k == 0 ? acc : 0xB3FFFFFF);
                }
                case "dock" -> {
                    player(x + w / 2, y + h * .2f, h * .56f);
                    bar(x + w * .12f, y + h * .8f, w * .76f, h * .13f, acc);
                }
                case "classic" -> {
                    if (titles) {
                        logoBar(x + w * .07f, y + h * .1f, w * .3f, 0xFFFFFFFF);
                        float cw = (w * .86f - 8) / 3, ch = h * .5f;
                        for (int k = 0; k < 3; k++) {
                            DeckGfx.box(x + w * .07f + k * (cw + 4), y + h * .32f, cw, ch, 6, Grad.of(160, 0x59FFFFFF, 0x1FFFFFFF), 0x40FFFFFF, 0);
                            DeckGfx.rect(x + w * .07f + k * (cw + 4) + 5, y + h * .32f + ch - 9, cw * .5f, 3, 0xCCFFFFFF);
                        }
                        DeckGfx.rect(x + w * .07f + 5, y + h * .32f + 5, 10, 10, acc);
                    } else {
                        float cw = (w * .86f - 4) / 2;
                        DeckGfx.box(x + w * .07f, y + h * .14f, cw, h * .72f, 6, Grad.of(160, 0x59FFFFFF, 0x1FFFFFFF), 0x40FFFFFF, 0);
                        player(x + w * .07f + cw / 2, y + h * .24f, h * .52f);
                        for (int k = 0; k < 4; k++)
                            DeckGfx.box(x + w * .07f + cw + 4, y + h * (.14f + k * .185f), cw, h * .16f, 5, Grad.solid(k == 0 ? acc : 0x40FFFFFF), 0, 0);
                    }
                }
                case "vanilla" -> {
                    if (titles) logoBar(x + (w - w * .44f) / 2, y + h * .12f, w * .44f, 0xFFDDDDDD);
                    float bw = w * .5f, bx = x + (w - bw) / 2;
                    for (int k = 0; k < 4; k++) {
                        float by = y + h * ((titles ? .38f : .2f) + k * .14f);
                        DeckGfx.rect(bx, by, bw, h * .1f, 0xFF6F6F6F);
                        DeckGfx.rect(bx, by + h * .1f - 1, bw, 1, 0xFF2E2E2E);
                        DeckGfx.rect(bx + bw * .3f, by + h * .04f, bw * .4f, 1.5f, 0xCCFFFFFF);
                    }
                }
                case "new" -> {
                    player(x + w * .36f, y + h * .22f, h * .58f);
                    for (int k = 0; k < 5; k++) pill(x + w * .66f, y + h * (.16f + k * .14f), w * .28f, h * .1f, k == 0 ? acc : 0x59FFFFFF);
                    DeckGfx.box(x + w * .05f, y + h * .74f, w * .22f, h * .18f, 5, Grad.solid(0x40FFFFFF), 0x40FFFFFF, 0);
                }
                case "spotlight" -> {
                    player(x + w * .3f, y + h * .12f, h * .8f);
                    for (int k = 0; k < 5; k++) pill(x + w * .66f, y + h * (.16f + k * .14f), w * .28f, h * .1f, k == 0 ? acc : 0x80FFFFFF);
                }
                default -> { }
            }
        } finally {
            DeckGfx.unclip();
        }
        DeckGfx.ring(x, y, w, h, r, DeckTheme.LINE_2);
    }

    /** A small block landscape: sky, hills, ground. */
    private static void landscape(float x, float y, float w, float h, float r, boolean world) {
        DeckGfx.box(x, y, w, h, r, Grad.of(180, world ? 0xFF8FB8F0 : 0xFF6E9BE8, 0xFFE8C9A8), 0, 0);
        DeckGfx.box(x + w * .45f, y + h * .42f, w * .7f, h * .5f, h * .25f, Grad.solid(0xFF4F7D46), 0, 0);
        DeckGfx.box(x - w * .1f, y + h * .5f, w * .7f, h * .5f, h * .25f, Grad.solid(0xFF5E8F4F), 0, 0);
        DeckGfx.rect(x, y + h * .74f, w, h * .26f, 0xFF3E6B39);
        DeckGfx.rect(x + w * .55f, y + h * .8f, w * .3f, h * .07f, 0xFF4F8FD0);
    }

    private static void logoBar(float x, float y, float w, int argb) {
        DeckGfx.rect(x, y, w, 4, argb);
        DeckGfx.rect(x, y + 7, w * .6f, 2, (argb & 0xFFFFFF) | 0x8C000000);
    }

    private static void pill(float x, float y, float w, float h, int argb) {
        DeckGfx.box(x, y, w, h, h / 2, Grad.solid(argb), 0, 0);
    }

    /** The Dock's bar of buttons. */
    private static void bar(float x, float y, float w, float h, int acc) {
        DeckGfx.box(x, y, w, h, h / 2, Grad.solid(0x99101018), 0x40FFFFFF, 0);
        float cw = (w - 12) / 5;
        for (int k = 0; k < 5; k++) DeckGfx.box(x + 4 + k * (cw + 1), y + 3, cw - 2, h - 6, (h - 6) / 2, Grad.solid(k == 0 ? acc : 0x40FFFFFF), 0, 0);
    }

    /** A blocky player, {@code h} tall, its head's top centre at (cx, y). */
    private static void player(float cx, float y, float h) {
        float u = h / 32;
        DeckGfx.rect(cx - 4 * u, y, 8 * u, 8 * u, 0xFFC99B76);                 // head
        DeckGfx.rect(cx - 4 * u, y, 8 * u, 3 * u, 0xFF4A3222);                 // hair
        DeckGfx.rect(cx - 4 * u, y + 8 * u, 8 * u, 12 * u, 0xFF2FA4B0);        // shirt
        DeckGfx.rect(cx - 8 * u, y + 8 * u, 4 * u, 12 * u, 0xFF2A8F99);        // arms
        DeckGfx.rect(cx + 4 * u, y + 8 * u, 4 * u, 12 * u, 0xFF2A8F99);
        DeckGfx.rect(cx - 4 * u, y + 20 * u, 8 * u, 12 * u, 0xFF3C3F8F);       // legs
    }

    // ------------------------------------------------------------------ done

    private void finished() {
        float w = 520, h = 384, x = DeckMenuScreen.CENTRE_X - w / 2, y = TOP + (VIEW_H - h) / 2, ix = x + 30;
        DeckPauseKit.card(x, y, w, h, 20);
        String active = data.activeSky(), sky = "Vanilla";
        for (SkyPreset s : data.skies()) if (s.id().equals(active)) sky = s.name();
        String[][] rows = {{"Colour", lookName(data.look())}, {"Sky", sky}, {"HUD config", data.activeProfile()}, {"Menu key", data.menuKey()},
                {"Title screen", TITLE_LABELS[Math.clamp(data.titleChoice(), 0, TITLE_LABELS.length - 1)]},
                {"Pause menu", PAUSE_LABELS[Math.clamp(data.pauseChoice(), 0, PAUSE_LABELS.length - 1)]}};
        for (int i = 0; i < rows.length; i++) {
            float cy = y + 40 + i * 42;
            DeckType.draw(Style.NAV, rows[i][0], ix, cy, DeckTheme.MUTED);
            DeckType.drawRight(Style.NAME, DeckPauseKit.fit(Style.NAME, rows[i][1], w - 200), x + w - 30, cy, DeckTheme.TEXT);
            if (i < rows.length - 1) DeckPauseKit.divider(ix, cy + 21, w - 60);
        }
        float by = y + h - 68, bw = quietWidth("Change something");
        quiet("setup:again", "Change something", ix, by, 42, true, () -> go(0));
        DeckPauseKit.primary("setup:start", "Start playing", ix + bw + 12, by, w - 60 - bw - 12, 42, true, finish);
    }

    // ------------------------------------------------------------------ the game's own data

    public static final Data GAME = new Data() {
        @Override public Kx.Look look() { return Kx.look(); }
        @Override public void useLook(Kx.Look l) { Pages.useLook(l); }
        @Override public List<SkyPreset> skies() {
            var store = KrovexClientMod.skyPresetStore();
            return store == null ? List.of() : store.all();
        }
        @Override public String activeSky() {
            var store = KrovexClientMod.skyPresetStore();
            return store == null || !store.enabled() || store.active().isVanilla() ? null : store.active().id();
        }
        @Override public void pickSky(SkyPreset s) {
            var store = KrovexClientMod.skyPresetStore();
            if (store == null) return;
            if (s.isVanilla()) store.setEnabled(false);
            else Pages.pickSky(s.id());
        }
        @Override public int[] picture(SkyPreset s) { return SkyPreviews.pixels(s); }
        @Override public List<String> profiles() { return KxProfiles.all().stream().map(p -> p.name()).toList(); }
        @Override public String activeProfile() { return KxProfiles.active(); }
        @Override public void pickProfile(String name) { KxProfiles.switchTo(name); }
        @Override public String menuKey() { return KxBind.name(KrovexClientMod.KROVEX_MENU_KEY); }
        @Override public boolean listening() { return KxBind.capturing(KrovexClientMod.KROVEX_MENU_KEY); }
        @Override public void listen() { KxBind.start(KrovexClientMod.KROVEX_MENU_KEY, "Menu key"); }
    };
}
