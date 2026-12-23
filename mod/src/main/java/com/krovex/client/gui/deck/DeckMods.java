package com.krovex.client.gui.deck;

import com.krovex.client.gui.deck.DeckGfx.Grad;
import com.krovex.client.gui.deck.DeckHits.Cursor;
import com.krovex.client.gui.deck.DeckType.Style;
import com.krovex.client.mods.ModAdder;
import com.krovex.client.mods.ModEntry;
import com.krovex.client.mods.ModEntry.Need;
import com.krovex.client.mods.ModEntry.Part;
import com.krovex.client.mods.ModEntry.State;
import com.krovex.client.mods.ModText;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.client.input.KeyInput;

/**
 * The Mod Menu page (page id "Mods"): every mod in this game on the left, the chosen one on the right. The new menu draws it
 * in its own frame, the classic menu through {@code ModsPage}. It only draws what {@link #set} gave it; reading the mods and
 * everything that touches the game is behind {@link Host} ({@link DeckModsLive} in the game).
 */
public final class DeckMods {
    private DeckMods() {}

    /** What the page asks the game for. */
    interface Host {
        /** Read the mods again (calls {@link #set} later). */
        void refresh();
        /** Called every frame the page shows: looks for changes now and then. */
        void poll();
        void settings(ModEntry m);
        void link(String url);
        void folder();
        /** The screen of the mod "Mod Menu". */
        void original();
        void add(List<Path> files);
    }

    static final String PAGE = "Mods";
    static Host host = new DeckModsLive();

    private enum Filter {
        ALL("All mods"), SETTINGS("Has settings"), UPDATE("Update available"), NEEDS("Needs other mods"), OFF("Turned off"), WAITING("After a restart");
        final String label;
        Filter(String label) { this.label = label; }

        boolean takes(ModEntry m) {
            return switch (this) {
                case ALL -> true;
                case SETTINGS -> m.settings;
                case UPDATE -> m.update != null;
                case NEEDS -> m.needsOthers();
                case OFF -> m.state == State.OFF;
                case WAITING -> m.state == State.WAITING;
            };
        }
    }

    // ------------------------------------------------------------------ geometry (design px)
    private static final float GAP = 14, R = 18, PAD = 12, LIST_MIN = 320, LIST_MAX = 420, NARROW = 660;
    private static final float ROW_H = 56, ROW_GAP = 2, ROW_ICON = 38, HEAD_H = 112, BIG_ICON = 72, BODY_PAD = 24;
    private static final float CHIP_H = 28, CHIP_GAP = 8, BAR_BTN_H = 28;
    /** Long lists of names stay folded to this many until asked for. */
    private static final int FOLD = 14;

    private static final String I_FILTER = "M4 5.500h16l-6.200 7.200V19l-3.600-2v-4.300z", I_UP = "M12 19V6M6.500 11.500L12 6l5.500 5.500",
            I_ADD_FILE = "M12 4v10M7.500 9.500L12 14l4.500-4.500M5 19h14", I_BUG = "M8 9a4 4 0 0 1 8 0M7 9h10v5a5 5 0 0 1-10 0zM3.500 12H7M17 12h3.500M5 6l2.500 3M19 6l-2.500 3M5 19l3-2.500M19 19l-3-2.500",
            I_CODE = "M9 7l-5 5 5 5M15 7l5 5-5 5";

    // ------------------------------------------------------------------ what it shows
    /** Null until the first reading is done. */
    private static List<ModEntry> mods;
    private static boolean modMenu;
    static boolean adding;
    static List<ModAdder.Result> results = List.of();

    private static ModEntry chosen;
    private static final DeckLine SEARCH = new DeckLine(48);
    private static Filter filter = Filter.ALL;
    private static boolean libraries = true, zToA, filterOpen, searchFocus;
    /** Narrow only: the details cover the list. */
    private static boolean detail;
    private static boolean narrow;
    private static List<ModEntry> shown = List.of();
    private static boolean dirty = true;
    private static final Scroller LIST = new Scroller("mods:bar:l"), BODY = new Scroller("mods:bar:r");
    private static Scroller drag;
    private static float grab;
    private static boolean allNeededBy, openInside, allThanks;
    private static long lastDrawn;
    private static final Map<String, List<String>> LINES = new HashMap<>();
    private static float linesW;
    private static String tip;
    private static float tipX, tipY;

    /** New data. The chosen mod and the scroll position stay. */
    static void set(List<ModEntry> now, boolean hasModMenu) {
        ModEntry was = chosen;
        mods = now;
        modMenu = hasModMenu;
        chosen = null;
        if (was != null) {
            for (ModEntry m : now) if (m.id.equals(was.id) && (chosen == null || m.fileName.equals(was.fileName))) chosen = m;
        }
        LINES.clear();
        dirty = true;
    }

    /** Updates or settings marks changed. */
    static void touched() { dirty = true; }

    static List<ModEntry> mods() { return mods; }

    /** A menu was opened: start clean. */
    public static void reset() {
        SEARCH.set("");
        filter = Filter.ALL;
        results = List.of();
        filterOpen = searchFocus = detail = false;
        drag = null;
        chosen = null;
        LIST.at.snap(0);
        BODY.at.snap(0);
        lastDrawn = 0;
        dirty = true;
    }

    // ------------------------------------------------------------------ frame

    /** The page in the rect; its buttons sit in a bar around {@code barY}, {@code barW} wide. Between DeckGfx.begin and end. */
    public static void draw(float x, float y, float w, float h, float barY, float barW) {
        long now = System.nanoTime();
        if (now - lastDrawn > 1_000_000_000L) host.refresh();           // just opened, or back from another screen
        lastDrawn = now;
        host.poll();
        if (dirty) sift();
        tip = null;
        narrow = w < NARROW;
        if (!narrow) detail = false;
        float lw = narrow ? w : Math.clamp(w * .385f, LIST_MIN, LIST_MAX);
        LIST.seen = !detail;
        BODY.seen = !narrow || detail;
        if (!detail) list(x, y, lw, h);
        if (!narrow) details(x + lw + GAP, y, w - lw - GAP, h);
        else if (detail) details(x, y, w, h);
        bar(x, barY, barW);
        if (filterOpen && !detail) filterPanel(x + lw - PAD, y + PAD + 36 + 8, x);
        if (!results.isEmpty()) resultCard(x, barY - BAR_BTN_H / 2 - 12, Math.min(500, w));
        if (tip != null) drawTip(x, x + w);
    }

    private static void sift() {
        dirty = false;
        if (mods == null) { shown = List.of(); return; }
        if (filter != Filter.ALL && !offered(filter)) filter = Filter.ALL;
        String q = SEARCH.text().strip().toLowerCase(Locale.ROOT);
        Comparator<ModEntry> byName = Comparator.comparing(m -> m.name, String.CASE_INSENSITIVE_ORDER);
        shown = mods.stream().filter(m -> (libraries || !m.library) && filter.takes(m) && m.search.contains(q))
                .sorted(Comparator.comparing((ModEntry m) -> !m.krovex()).thenComparing(zToA ? byName.reversed() : byName)).toList();
        if (!shown.isEmpty() && !shown.contains(chosen) && !detail) choose(shown.get(0), false);
    }

    /** Update and settings marks need Mod Menu; the restart filter only shows when there is something to load. */
    private static boolean offered(Filter f) {
        return switch (f) {
            case SETTINGS, UPDATE -> modMenu;
            case WAITING -> count(f) > 0;
            default -> true;
        };
    }

    private static int count(Filter f) {
        int n = 0;
        if (mods != null) for (ModEntry m : mods) if (f.takes(m) && (libraries || !m.library)) n++;
        return n;
    }

    private static void choose(ModEntry m, boolean open) {
        if (m != chosen) {
            BODY.at.snap(0);
            LINES.clear();
            allNeededBy = openInside = allThanks = false;
        }
        chosen = m;
        if (open && narrow) detail = true;
    }

    /** From a link inside the details: also when the mod is filtered out of the list right now. */
    private static void go(String id) {
        ModEntry to = null;
        for (ModEntry m : mods) if (m.id.equals(id) && (to == null || m.state == State.ON)) to = m;
        if (to == null) return;
        if (!shown.contains(to)) {
            SEARCH.set("");
            filter = Filter.ALL;
            libraries |= to.library;
            chosen = to;
            sift();
        }
        choose(to, true);
        BODY.at.snap(0);
        reveal();
    }

    private static void reveal() {
        int i = shown.indexOf(chosen);
        if (i >= 0) LIST.reveal(i * (ROW_H + ROW_GAP), ROW_H);
    }

    // ------------------------------------------------------------------ left: search, filter, list

    private static void list(float x, float y, float w, float h) {
        DeckPauseKit.card(x, y, w, h, R);
        float fy = y + PAD, fw = w - 2 * PAD - 36 - 8;
        search(x + PAD, fy, fw, 36);
        boolean sifted = filter != Filter.ALL || !libraries || zToA;
        float bx = x + w - PAD - 36;
        DeckPauseKit.iconButton("mods:filter", I_FILTER, bx, fy, 36, false, 17, 1.8f, () -> filterOpen = !filterOpen);
        if (sifted) DeckGfx.box(bx + 26, fy + 4, 7, 7, 3.5f, DeckControls.solid(accent()), 0, 0);
        if (DeckHits.isTop("mods:filter") && !filterOpen) tip("Filter and sort", bx + 18, fy + 40);

        float cy = fy + 36 + 17, right = x + w - PAD - 4;
        if (filter != Filter.ALL) {
            String id = "mods:unfilter", t = filter.label;
            float tw = DeckType.width(Style.L_SMALL, t), cw = tw + 32;
            boolean over = DeckHits.isTop(id);
            DeckGfx.box(right - cw, cy - 10, cw, 20, 10, DeckControls.solid(over ? DeckTheme.a(0xFFFFFF, .10) : DeckTheme.CHIP_BG), DeckTheme.LINE_2, 0);
            DeckType.draw(Style.L_SMALL, t, right - cw + 9, cy, DeckTheme.TEXT_2);
            DeckGfx.icon(LobbyKit.I_CLOSE, right - 19, cy - 5, 10, 2.4f, over ? DeckTheme.TEXT : DeckTheme.MUTED);
            DeckHits.add(id, right - cw, cy - 10, cw, 20, Cursor.HAND, () -> pick(Filter.ALL));
            right -= cw + 8;
        }
        int all = mods == null ? 0 : mods.size();
        String count = mods == null ? "Reading your mods..." : shown.size() == all ? "Showing " + all + (all == 1 ? " mod" : " mods") : "Showing " + shown.size() + " of " + all + " mods";
        DeckType.draw(Style.FOOT, DeckPauseKit.fit(Style.FOOT, count, right - x - PAD - 4), x + PAD + 4, cy, DeckTheme.MUTED);

        float ly = cy + 15, lh = y + h - 8 - ly;
        if (mods != null && shown.isEmpty()) {
            empty(filter == Filter.UPDATE && SEARCH.text().isEmpty() ? "No updates found" : "Nothing found",
                    SEARCH.text().isEmpty() ? "No mod fits this filter." : "No mod is called \u201c" + SEARCH.text() + "\u201d" + (filter == Filter.ALL ? "." : " in this filter."), x + w / 2, ly + lh / 2 - 26, w - 60);
            String t = "Show all mods";
            button("mods:all", t, null, x + w / 2 - buttonW(t, null) / 2, ly + lh / 2 + 26, 32, () -> { SEARCH.set(""); libraries = true; pick(Filter.ALL); });
            return;
        }
        float ry = LIST.begin(x + 6, ly, w - 12, lh);
        for (int i = 0; i < shown.size(); i++) {
            float at = ry + i * (ROW_H + ROW_GAP);
            if (LIST.sees(at, ROW_H)) row(shown.get(i), i, x + 6, at, w - 12 - (LIST.max > 0 ? 9 : 0));
        }
        LIST.end(shown.size() * (ROW_H + ROW_GAP));
    }

    private static void row(ModEntry m, int i, float x, float y, float w) {
        String id = "mods:row:" + i;
        boolean on = m == chosen && !narrow, over = DeckHits.isTop(id), idle = m.state != State.ON;
        if (on) DeckFx.activePill(x, y, w, ROW_H, 12);
        else if (over) DeckGfx.box(x, y, w, ROW_H, 12, DeckControls.solid(DeckTheme.a(0xFFFFFF, .055)), 0, 0);
        if (idle) DeckGfx.pushAlpha(.55f);
        DeckModIcons.draw(m, x + 9, y + (ROW_H - ROW_ICON) / 2, ROW_ICON, 9);
        if (idle) DeckGfx.popAlpha();
        float tx = x + 9 + ROW_ICON + 12, right = x + w - 12;
        if (m.update != null) {
            float cx = right - 9, cy = y + ROW_H / 2;
            int c = on ? DeckTheme.TEXT : DeckTheme.LIVE;                       // green is lost on a coloured pill
            DeckGfx.box(cx - 9, cy - 9, 18, 18, 9, DeckControls.solid(DeckTheme.a(c, .18)), DeckTheme.a(c, .55), 0);
            DeckGfx.icon(I_UP, cx - 6, cy - 6, 12, 2.4f, c);
            right -= 26;
        }
        float room = right - tx, bw = badgesW(m), nameW = Math.min(DeckType.width(Style.BUTTON, m.name), Math.max(room - bw, room * .45f));
        DeckType.draw(Style.BUTTON, DeckPauseKit.fit(Style.BUTTON, m.name, nameW + .5f), tx, y + 19, idle ? DeckTheme.TEXT_2 : DeckTheme.TEXT);
        badges(m, tx + nameW + 8, y + 19.5f, right);
        String line = m.description.isEmpty() ? m.authors.isEmpty() ? m.version : "By " + String.join(", ", m.authors) : first(m.description);
        DeckType.draw(Style.FOOT, DeckPauseKit.fit(Style.FOOT, line, room), tx, y + 38, on ? DeckTheme.TEXT_2 : DeckTheme.MUTED);
        DeckHits.add(id, x, y, w, ROW_H, Cursor.HAND, () -> { searchFocus = false; choose(m, true); });
    }

    /** The start of a text, short enough to measure quickly. */
    private static String first(String s) {
        int cut = s.indexOf('\n');
        if (cut >= 0) s = s.substring(0, cut);
        return s.length() > 160 ? s.substring(0, 160) : s;
    }

    private static List<String> badgesOf(ModEntry m) {
        List<String> l = new ArrayList<>(3);
        if (m.state == State.OFF) l.add("Off");
        if (m.state == State.WAITING) l.add("After a restart");
        if (m.krovex()) l.add("Krovex");
        else if (m.client) l.add("Client");
        if (m.library) l.add("Library");
        if (m.deprecated) l.add("Outdated");
        return l;
    }

    private static float badgesW(ModEntry m) {
        float w = 0;
        for (String b : badgesOf(m)) w += DeckType.width(Style.L_SMALL, b) + 14 + 5;
        return w == 0 ? 0 : w + 3;
    }

    /** Badges from x on, as many as end before {@code right}. */
    private static void badges(ModEntry m, float x, float cy, float right) {
        for (String b : badgesOf(m)) {
            float w = DeckType.width(Style.L_SMALL, b) + 14;
            if (x + w > right + 1) return;
            int c = switch (b) {
                case "Krovex" -> DeckTheme.palette().hoverBorder();
                case "Library" -> 0x7FB8D9;
                case "Off", "Outdated" -> DeckTheme.WARN;
                case "After a restart" -> DeckTheme.LIVE;
                default -> 0xB9BDCB;
            };
            DeckGfx.box(x, cy - 8.5f, w, 17, 5, DeckControls.solid(DeckTheme.a(c, .11)), DeckTheme.a(c, .32), 0);
            DeckType.draw(Style.L_SMALL, b, x + 7, cy, DeckTheme.a(DeckTheme.lerp(c | 0xFF000000, 0xFFFFFFFF, .25), .95));
            x += w + 5;
        }
    }

    private static void search(float x, float y, float w, float h) {
        String id = "mods:search", s = SEARCH.text();
        boolean lit = searchFocus || !s.isEmpty();
        float cy = y + h / 2, tx = x + 36, end = x + w - 12;
        DeckGfx.box(x, y, w, h, 12, DeckControls.solid(DeckTheme.INPUT_BG), lit ? DeckTheme.SEARCH_BORDER_ACTIVE : DeckHits.isTop(id) ? DeckTheme.a(DeckTheme.palette().hoverBorder(), .5) : DeckTheme.LINE_2, 0);
        DeckGfx.icon(DeckIcons.SEARCH, x + 13, cy - 7.5f, 15, 2, lit ? DeckTheme.TEXT_2 : DeckTheme.MUTED);
        DeckHits.add(id, x, y, w, h, Cursor.IBEAM, () -> searchFocus = true);
        if (!s.isEmpty()) {
            boolean over = DeckHits.isTop("mods:clear");
            DeckGfx.icon(LobbyKit.I_CLOSE, end - 13, cy - 6.5f, 13, 2.2f, over ? DeckTheme.TEXT : DeckTheme.MUTED);
            DeckHits.add("mods:clear", end - 20, y, 32, h, Cursor.HAND, () -> { SEARCH.set(""); typed(); });
            end -= 22;
        } else DeckType.draw(Style.NAV, DeckPauseKit.fit(Style.NAV, "Search for mods", end - tx), tx + (searchFocus ? 3 : 0), cy, DeckTheme.SEARCH_PLACEHOLDER);
        while (!s.isEmpty() && DeckType.width(Style.NAV, s) > end - tx - 3) s = s.substring(s.offsetByCodePoints(0, 1));
        float tw = s.isEmpty() ? 0 : DeckType.width(Style.NAV, s);
        if (SEARCH.all()) DeckGfx.box(tx - 2, cy - 10, tw + 4, 20, 4, DeckControls.solid(DeckTheme.a(accent(), .40)), 0, 0);
        if (!s.isEmpty()) DeckType.draw(Style.NAV, s, tx, cy, DeckTheme.TEXT);
        if (lit && DeckLine.caretOn()) DeckGfx.rect(tx + tw + 1, cy - 8, 1.4f, 16, DeckTheme.TEXT);
    }

    private static void typed() {
        LIST.at.snap(0);
        sift();
        if (!shown.isEmpty()) choose(shown.get(0), false);
    }

    private static void pick(Filter f) {
        filter = f;
        LIST.at.snap(0);
        sift();
    }

    /** Right edge and top; {@code minX} = where the page starts. */
    private static void filterPanel(float right, float y, float minX) {
        float w = 262, x = Math.max(minX, right - w);
        List<Filter> offered = new ArrayList<>();
        for (Filter f : Filter.values()) if (offered(f)) offered.add(f);
        float h = 12 + 24 + offered.size() * 34 + 10 + 42 + 10 + 24 + 32 + 14;
        float[] win = DeckGfx.window();
        DeckHits.add("mods:veil", win[0], win[1], win[2], win[3], Cursor.ARROW, () -> filterOpen = false);
        floating(x, y, w, h);
        DeckHits.add("mods:panel", x, y, w, h, Cursor.ARROW, null);
        float cy = y + 12;
        DeckType.draw(Style.EYEBROW, "Show", x + 16, cy + 11, DeckTheme.MUTED);
        cy += 24;
        for (Filter f : offered) {
            String id = "mods:f:" + f;
            boolean on = f == filter, over = DeckHits.isTop(id);
            if (on) DeckFx.activePill(x + 8, cy, w - 16, 32, 10);
            else if (over) DeckGfx.box(x + 8, cy, w - 16, 32, 10, DeckControls.solid(DeckTheme.a(0xFFFFFF, .06)), 0, 0);
            DeckType.draw(Style.NAV, f.label, x + 18, cy + 16, on || over ? DeckTheme.TEXT : DeckTheme.TEXT_2);
            DeckType.drawRight(Style.VALUE, String.valueOf(count(f)), x + w - 18, cy + 16, on ? DeckTheme.TEXT_2 : DeckTheme.MUTED);
            DeckHits.add(id, x + 8, cy, w - 16, 32, Cursor.HAND, () -> { pick(f); filterOpen = false; });
            cy += 34;
        }
        cy += 5;
        DeckPauseKit.divider(x + 16, cy, w - 32);
        cy += 5;
        DeckType.draw(Style.NAV, "Show libraries", x + 18, cy + 21, DeckTheme.TEXT_2);
        DeckControls.toggle(x + w - 18 - 40, cy + 9, DeckAnim.smooth("mods:lib", 1).to(libraries ? 1 : 0, 160));
        DeckHits.add("mods:libs", x + 8, cy, w - 16, 42, Cursor.HAND, () -> { libraries = !libraries; LIST.at.snap(0); sift(); });
        cy += 42 + 5;
        DeckPauseKit.divider(x + 16, cy, w - 32);
        cy += 5;
        DeckType.draw(Style.EYEBROW, "Sort", x + 16, cy + 11, DeckTheme.MUTED);
        cy += 24;
        float sw = (w - 32) / 2;
        DeckGfx.box(x + 16, cy, w - 32, 32, 10, DeckControls.solid(DeckTheme.CHIP_BG), DeckTheme.LINE, 0);
        for (int i = 0; i < 2; i++) {
            boolean z = i == 1, on = z == zToA;
            String id = "mods:sort:" + i;
            if (on) DeckFx.activePill(x + 16 + i * sw + 3, cy + 3, sw - 6, 26, 8);
            DeckType.drawCentre(Style.PILL, z ? "Z to A" : "A to Z", x + 16 + i * sw + sw / 2, cy + 16, on || DeckHits.isTop(id) ? DeckTheme.TEXT : DeckTheme.TEXT_2);
            DeckHits.add(id, x + 16 + i * sw, cy, sw, 32, Cursor.HAND, () -> { zToA = z; LIST.at.snap(0); sift(); });
        }
    }

    // ------------------------------------------------------------------ right: the chosen mod

    private static void details(float x, float y, float w, float h) {
        DeckPauseKit.card(x, y, w, h, R);
        ModEntry m = chosen;
        if (m == null || mods == null || shown.isEmpty() && !detail) return;
        float ix = x + BODY_PAD, iy = y + 20;
        if (narrow) {
            DeckPauseKit.iconButton("mods:back", LobbyKit.I_BACK, x + 14, y + 38, 36, false, 18, 2, () -> detail = false);
            ix = x + 14 + 36 + 14;
        }
        DeckModIcons.draw(m, ix, iy, BIG_ICON, 16);
        float tx = ix + BIG_ICON + 18, right = x + w - BODY_PAD;
        if (m.settings) {
            float bw = 104;
            DeckPauseKit.primary("mods:settings", "Settings", right - bw, iy + 4, bw, 36, true, () -> host.settings(m));
            right -= bw + 16;
        }
        DeckType.draw(Style.L_TITLE, DeckPauseKit.fit(Style.L_TITLE, m.name, right - tx), tx, iy + 15, DeckTheme.TEXT);
        String v = m.version.isEmpty() ? "" : DeckPauseKit.fit(Style.VALUE, Character.isDigit(m.version.charAt(0)) ? "v" + m.version : m.version, Math.max(80, right - tx - badgesW(m)));
        float vw = v.isEmpty() ? 0 : DeckType.width(Style.VALUE, v) + 10;
        DeckType.draw(Style.VALUE, v, tx, iy + 39, DeckTheme.TEXT_2);
        badges(m, tx + vw, iy + 39, right);
        String by = m.authors.isEmpty() ? "" : "By " + String.join(", ", m.authors);
        DeckType.draw(Style.DESC, DeckPauseKit.fit(Style.DESC, by.length() > 300 ? by.substring(0, 300) : by, x + w - BODY_PAD - tx), tx, iy + 61, DeckTheme.MUTED);
        DeckGfx.rect(x + 1, y + HEAD_H, w - 2, 1, DeckTheme.LINE);
        body(m, x + BODY_PAD, y + HEAD_H + 1, w - 2 * BODY_PAD, h - HEAD_H - 9);
    }

    private static void body(ModEntry m, float x, float top, float w, float h) {
        if (Math.abs(linesW - w) > .5f) { LINES.clear(); linesW = w; }
        float start = BODY.begin(x - BODY_PAD + 1, top, w + 2 * BODY_PAD - 6, h), y = start + 18;
        if (m.state == State.OFF) y = notice(LobbyKit.I_POWER, DeckTheme.WARN, "This mod is turned off", "Its file ends in .disabled, so Minecraft does not load it.", null, null, x, y, w);
        if (m.state == State.WAITING) y = notice(LobbyKit.I_CLOCK, DeckTheme.LIVE, "Restart the game to load this mod", "It is in the mods folder since this game started.", null, null, x, y, w);
        if (m.state == State.ON && m.update != null) {
            var u = m.update;
            boolean number = !u.version().isEmpty() && u.version().indexOf(' ') < 0;
            y = notice(I_UP, DeckTheme.LIVE, number ? "Version " + u.version() + " is available on " + u.place() : u.version().isEmpty() ? "An update is available on " + u.place() : u.version(),
                    "You have " + m.version + ".", "Open page", () -> host.link(u.url()), x, y, w);
        }
        if (!m.links.isEmpty()) {
            float cx = x;
            for (int i = 0; i < m.links.size(); i++) {
                var l = m.links.get(i);
                String icon = switch (l.label()) { case "Website" -> LobbyKit.I_GLOBE; case "Issues" -> I_BUG; case "Source" -> I_CODE; case "Discord" -> DeckIcons.DISCORD; default -> null; };
                String label = DeckPauseKit.fit(Style.PILL, l.label(), w - 60);
                float bw = buttonW(label, icon);
                if (cx > x && cx + bw > x + w) { cx = x; y += 32 + CHIP_GAP; }
                if (BODY.sees(y, 32)) button("mods:link:" + i, label, icon, cx, y, 32, () -> host.link(l.url()));
                cx += bw + CHIP_GAP;
            }
            y += 32 + 18;
        }
        y = text(m.description.isEmpty() ? "This mod has no description." : m.description, "d", x, y, w, m.description.isEmpty() ? DeckTheme.MUTED : DeckTheme.TEXT_2) + 16;

        DeckGfx.rect(x, y, w, 1, DeckTheme.LINE);
        y += 14;
        y = fact("Runs on", m.client ? "Your game only" : "Your game and servers", x, y, w);
        if (!m.parentId.isEmpty()) y = fact("Adds to", m.parentName, x, y, w);
        if (!m.licences.isEmpty()) y = fact("Licence", String.join(", ", m.licences.stream().map(DeckMods::licence).toList()), x, y, w);
        if (!m.fileName.isEmpty()) y = fact("File", m.fileName + (m.fileSize < 0 ? "" : " \u00b7 " + ModText.size(m.fileSize)), x, y, w);
        y = fact("Mod id", m.id, x, y, w) + 12;

        if (!m.needs.isEmpty()) {
            y = head(m.missingNeed() ? "Needs \u00b7 something is missing" : "Needs", x, y);
            float cx = x;
            for (int i = 0; i < m.needs.size(); i++) {
                Need n = m.needs.get(i);
                String sub = n.have() == null ? "missing" : !n.fits() ? "needs " + n.range() + ", you have " + n.have() : n.have();
                float[] at = chip("mods:need:" + i, n.name(), sub, n.ok() ? DeckTheme.LIVE : n.have() == null ? DeckPauseKit.RED_ICON : DeckTheme.WARN,
                        n.owner().isEmpty() || n.owner().equals(m.id) ? null : () -> go(n.owner()), cx, y, x, w);
                cx = at[0];
                y = at[1];
            }
            y += CHIP_H + 20;
        }
        if (!m.neededBy.isEmpty()) {
            y = head("Needed by \u00b7 " + m.neededBy.size(), x, y);
            y = parts("mods:by:", m.neededBy, allNeededBy, () -> allNeededBy = true, true, x, y, w) + 20;
        }
        if (!m.inside.isEmpty()) {
            String id = "mods:inside";
            boolean over = DeckHits.isTop(id);
            String t = m.inside.size() == 1 ? "1 library inside" : m.inside.size() + " libraries inside";
            float tw = DeckType.width(Style.EYEBROW, t);
            DeckType.draw(Style.EYEBROW, t, x, y + 8, over ? DeckTheme.TEXT : DeckTheme.MUTED);
            DeckGfx.icon(openInside ? "M6 15l6-6 6 6" : "M6 9l6 6 6-6", x + tw + 8, y + 1, 14, 2, over ? DeckTheme.TEXT : DeckTheme.MUTED);
            DeckHits.add(id, x, y - 6, tw + 28, 28, Cursor.HAND, () -> openInside = !openInside);
            y += 24;
            if (openInside) y = parts("mods:in:", m.inside, true, null, false, x, y, w) + 8;
            y += 12;
        }
        if (m.authors.size() > 1) {
            y = head("Made by", x, y);
            y = text(String.join(", ", m.authors), "a", x, y, w, DeckTheme.TEXT_2) + 20;
        }
        if (!m.contributors.isEmpty()) {
            y = head("With help from", x, y);
            int n = m.contributors.size();
            boolean fold = n > 40 && !allThanks;
            y = text(String.join(", ", fold ? m.contributors.subList(0, 40) : m.contributors), fold ? "c" : "C", x, y, w, DeckTheme.TEXT_2) + 6;
            if (fold) {
                button("mods:thanks", "Show all " + n, null, x, y, CHIP_H, () -> allThanks = true);
                y += CHIP_H;
            }
            y += 14;
        }
        BODY.end(y - start);
    }

    private static String licence(String l) {
        if (l.startsWith("LicenseRef-")) l = l.substring(11);
        return l.equals("ARR") || l.equalsIgnoreCase("All-Rights-Reserved") ? "All rights reserved" : l;
    }

    private static float head(String t, float x, float y) {
        if (BODY.sees(y, 16)) DeckType.draw(Style.EYEBROW, t, x, y + 8, DeckTheme.MUTED);
        return y + 24;
    }

    private static float text(String s, String key, float x, float y, float w, int colour) {
        for (String l : lines(s, key, w)) {
            if (!l.isEmpty() && BODY.sees(y, 20)) DeckType.draw(Style.DESC, l, x, y + 10, colour);
            y += l.isEmpty() ? 9 : 20;
        }
        return y;
    }

    private static float fact(String label, String value, float x, float y, float w) {
        if (BODY.sees(y, 20)) DeckType.draw(Style.LABEL, label, x, y + 10, DeckTheme.MUTED);
        return text(value, label, x + 92, y, w - 92, DeckTheme.TEXT_2) + 4;
    }

    /** Wrapped text, kept while the same mod is shown. Words that are wider than the line (addresses, file names) are cut in pieces. */
    private static List<String> lines(String s, String key, float w) {
        return LINES.computeIfAbsent(key, k -> {
            List<String> out = new ArrayList<>();
            for (String l : DeckType.wrap(Style.DESC, s, w)) {
                while (DeckType.width(Style.DESC, l) > w) {
                    int n = l.length();
                    while (n > 1 && DeckType.width(Style.DESC, l.substring(0, n)) > w) n = l.offsetByCodePoints(n, -1);
                    out.add(l.substring(0, Math.max(1, n)));
                    l = l.substring(Math.max(1, n));
                }
                out.add(l);
            }
            return out;
        });
    }

    /** A coloured box with a message and maybe a button. Returns where the next thing starts. */
    private static float notice(String icon, int colour, String title, String line, String action, Runnable press, float x, float y, float w) {
        float bw = action == null ? 0 : buttonW(action, null) + 16, h = 58;
        if (BODY.sees(y, h)) {
            DeckGfx.box(x, y, w, h, 13, DeckControls.solid(DeckTheme.a(colour, .09)), DeckTheme.a(colour, .34), 0);
            DeckGfx.icon(icon, x + 16, y + h / 2 - 9, 18, 2.2f, colour | 0xFF000000);
            float tx = x + 46, room = w - 46 - 14 - bw;
            DeckType.draw(Style.L_ROW, DeckPauseKit.fit(Style.L_ROW, title, room), tx, y + 21, DeckTheme.TEXT);
            DeckType.draw(Style.FOOT, DeckPauseKit.fit(Style.FOOT, line, room), tx, y + 39, DeckTheme.TEXT_2);
            if (action != null) button("mods:notice", action, null, x + w - bw + 2, y + 13, 32, press);
        }
        return y + h + 16;
    }

    /** Name chips that wrap; more than {@link #FOLD} stay folded behind a "+n more" chip. {@code live} = each opens its mod. */
    private static float parts(String id, List<Part> l, boolean all, Runnable unfold, boolean live, float x, float y, float w) {
        int n = all || l.size() <= FOLD + 2 ? l.size() : FOLD;
        float cx = x;
        for (int i = 0; i < n; i++) {
            Part p = l.get(i);
            float[] at = chip(id + i, p.name(), live ? "" : p.version(), 0, live ? () -> go(p.id()) : null, cx, y, x, w);
            cx = at[0];
            y = at[1];
        }
        if (n < l.size()) y = chip(id + "more", "+" + (l.size() - n) + " more", "", 0, unfold, cx, y, x, w)[1];
        return y + CHIP_H;
    }

    /** One chip at (cx, y), on a new line when it does not fit. Returns where the next one goes. */
    private static float[] chip(String id, String name, String sub, int dot, Runnable press, float cx, float y, float x, float w) {
        float dw = dot == 0 ? 0 : 14, max = w - 24 - dw;
        name = DeckPauseKit.fit(Style.LABEL, name, max);
        float nw = DeckType.width(Style.LABEL, name);
        sub = sub.isEmpty() || max - nw < 40 ? "" : DeckPauseKit.fit(Style.VALUE, sub, max - nw - 8);
        float cw = 24 + dw + nw + (sub.isEmpty() ? 0 : 8 + DeckType.width(Style.VALUE, sub));
        if (cx > x && cx + cw > x + w) { cx = x; y += CHIP_H + 7; }
        if (BODY.sees(y, CHIP_H)) {
            boolean over = press != null && DeckHits.isTop(id);
            DeckGfx.box(cx, y, cw, CHIP_H, 9, DeckControls.solid(over ? DeckTheme.a(0xFFFFFF, .09) : DeckTheme.CHIP_BG), over ? DeckTheme.a(DeckTheme.palette().hoverBorder(), .70) : DeckTheme.LINE, 0);
            float tx = cx + 12;
            if (dot != 0) { DeckGfx.box(tx, y + CHIP_H / 2 - 3, 6, 6, 3, DeckControls.solid(dot | 0xFF000000), 0, 0); tx += dw; }
            DeckType.draw(Style.LABEL, name, tx, y + CHIP_H / 2, over || press != null ? DeckTheme.TEXT : DeckTheme.TEXT_2);
            if (!sub.isEmpty()) DeckType.draw(Style.VALUE, sub, tx + nw + 8, y + CHIP_H / 2, DeckTheme.MUTED);
            if (press != null) DeckHits.add(id, cx, y, cw, CHIP_H, Cursor.HAND, press);
        }
        return new float[] {cx + cw + 7, y};
    }

    // ------------------------------------------------------------------ bottom bar and what became of dropped files

    private static void bar(float x, float cy, float w) {
        float bx = button("mods:folder", "Open mods folder", LobbyKit.I_FOLDER, x, cy - BAR_BTN_H / 2, BAR_BTN_H, host::folder) + CHIP_GAP;
        if (modMenu) {
            float at = bx;
            bx = button("mods:original", "Original screen", null, bx, cy - BAR_BTN_H / 2, BAR_BTN_H, host::original) + CHIP_GAP;
            if (DeckHits.isTop("mods:original")) tip("Opens the Mod Menu mod's own list", at + 60, cy - BAR_BTN_H / 2 - 34);
        }
        bx += 8;
        String t = adding ? "Checking the files..." : "Drop mod files here to add them";
        float room = x + w - bx - 24;
        if (room < 60) return;
        DeckGfx.icon(I_ADD_FILE, bx, cy - 8, 16, 1.8f, DeckTheme.MUTED);
        DeckType.draw(Style.FOOT, DeckPauseKit.fit(Style.FOOT, t, room), bx + 24, cy, DeckTheme.MUTED);
    }

    private static void resultCard(float x, float bottom, float w) {
        int most = Math.min(6, results.size()), added = 0;
        for (var r : results) if (r.added()) added++;
        List<List<String>> texts = new ArrayList<>();
        float h = 50 + 10;
        for (int i = 0; i < most; i++) {
            texts.add(DeckType.wrap(Style.DESC, results.get(i).text(), w - 66));
            h += texts.get(i).size() * 19 + 8;
        }
        if (results.size() > most) h += 24;
        float y = bottom - h;
        floating(x, y, w, h);
        DeckHits.add("mods:result", x, y, w, h, Cursor.ARROW, null);
        String title = added == 0 ? "Nothing was added" : added == 1 ? "Mod added. It loads after a restart." : added + " mods added. They load after a restart.";
        DeckType.draw(Style.L_HEAD, DeckPauseKit.fit(Style.L_HEAD, title, w - 70), x + 18, y + 26, DeckTheme.TEXT);
        DeckPauseKit.iconButton("mods:resultx", LobbyKit.I_CLOSE, x + w - 40, y + 12, 28, false, 13, 2.2f, () -> results = List.of());
        float cy = y + 50;
        for (int i = 0; i < most; i++) {
            boolean ok = results.get(i).added();
            DeckGfx.icon(ok ? LobbyKit.I_CHECK : LobbyKit.I_CLOSE, x + 20, cy + 3, 13, 2.4f, ok ? DeckTheme.LIVE : DeckPauseKit.RED_ICON);
            for (String l : texts.get(i)) { DeckType.draw(Style.DESC, l, x + 44, cy + 10, DeckTheme.TEXT_2); cy += 19; }
            cy += 8;
        }
        if (results.size() > most) DeckType.draw(Style.FOOT, "and " + (results.size() - most) + " more files", x + 44, cy + 6, DeckTheme.MUTED);
    }

    // ------------------------------------------------------------------ small parts

    private static int accent() { return DeckTheme.palette().hoverBorder() | 0xFF000000; }

    /** A panel above the page: opaque, so what is below does not shine through its text. */
    private static void floating(float x, float y, float w, float h) {
        DeckGfx.shadow(x, y, w, h, 16, 0, 18, 44, DeckTheme.a(DeckTheme.INK, .75));
        DeckGfx.box(x, y, w, h, 16, DeckControls.solid(DeckTheme.BG | 0xFF000000), 0, 0);
        DeckGfx.box(x, y, w, h, 16, DeckFx.panelFill(), DeckTheme.LINE_2, DeckTheme.HIGHLIGHT);
    }

    private static void empty(String title, String line, float cx, float cy, float maxW) {
        DeckType.drawCentre(Style.L_HEAD, DeckPauseKit.fit(Style.L_HEAD, title, maxW), cx, cy - 12, DeckTheme.TEXT);
        float y = cy + 12;
        for (String s : DeckType.wrap(Style.DESC, line, maxW)) { DeckType.drawCentre(Style.DESC, s, cx, y, DeckTheme.MUTED); y += 19; }
    }

    private static float buttonW(String label, String icon) { return DeckType.width(Style.PILL, label) + 28 + (icon == null ? 0 : 23); }

    /** The menu's outline button. Returns its right edge. */
    private static float button(String id, String label, String icon, float x, float y, float h, Runnable press) {
        float w = buttonW(label, icon), tx = x + 14;
        boolean over = DeckHits.isTop(id);
        int c = over ? DeckTheme.TEXT : DeckTheme.TEXT_2;
        DeckGfx.box(x, y, w, h, DeckTheme.pill(h), DeckControls.solid(over ? DeckTheme.a(0xFFFFFF, .09) : DeckTheme.CHIP_BG),
                over ? DeckTheme.a(DeckTheme.palette().hoverBorder(), .70) : DeckTheme.LINE_2, 0);
        if (icon != null) {
            if (icon.equals(DeckIcons.DISCORD)) DeckGfx.iconFilled(icon, tx - 1, y + h / 2 - 8, 16, c);
            else DeckGfx.icon(icon, tx - 1, y + h / 2 - 8, 16, 1.8f, c);
            tx += 22;
        }
        DeckType.draw(Style.PILL, label, tx, y + h / 2, c);
        DeckHits.add(id, x, y, w, h, Cursor.HAND, press);
        return x + w;
    }

    private static void tip(String text, float cx, float y) { tip = text; tipX = cx; tipY = y; }

    private static void drawTip(float minX, float maxX) {
        float w = DeckType.width(Style.L_SUB, tip) + 20, x = Math.clamp(tipX - w / 2, minX, Math.max(minX, maxX - w));
        DeckGfx.box(x, tipY, w, 26, 8, DeckControls.solid(DeckTheme.BG | 0xFF000000), DeckTheme.LINE_2, 0);
        DeckType.draw(Style.L_SUB, tip, x + 10, tipY + 13, DeckTheme.TEXT);
    }

    /** A scrolling area with a bar that can be dragged: {@code y = begin(..)}, rows from y on, {@code end(height of everything)}. */
    private static final class Scroller {
        final String id;
        final DeckAnim.Smooth at = new DeckAnim.Smooth(0);
        float x, y, w, h, max;
        boolean seen;

        Scroller(String id) { this.id = id; }

        private float thumb() { return Math.max(30, h * h / (h + max)); }

        float begin(float x, float y, float w, float h) {
            this.x = x; this.y = y; this.w = w; this.h = h;
            if (drag == this && h > thumb()) at.snap(Math.clamp((DeckGfx.mouseY() - DeckGfx.offsetY() - grab - y) / (h - thumb()), 0, 1) * max);
            at.target = Math.clamp(at.target, 0, max);
            DeckGfx.clip(x, y, w, h);
            DeckHits.pushClip(x, y, w, h);
            return y - at.step(200);
        }

        void end(float content) {
            DeckHits.popClip();
            DeckGfx.unclip();
            max = Math.max(0, content - h);
            if (max <= 0) return;
            float th = thumb(), ty = y + (h - th) * Math.clamp(at.value / max, 0, 1);
            boolean over = drag == this || DeckHits.isTop(id);
            float bw = DeckAnim.smooth(id, 4).to(over ? 6 : 4, 140);
            DeckGfx.box(x + w - 4 - bw / 2, ty, bw, th, bw / 2, DeckControls.solid(DeckTheme.a(0xFFFFFF, over ? .36 : .20)), 0, 0);
            DeckHits.add(id, x + w - 9, y, 11, h, Cursor.HAND, () -> {
                float my = DeckGfx.mouseY(), t = y + (h - thumb()) * Math.clamp(at.value / max, 0, 1);
                grab = my >= t && my <= t + thumb() ? my - t : thumb() / 2;
                drag = this;
            });
        }

        boolean wheel(float mx, float my, float amount) {
            if (!seen || mx < x || my < y || mx >= x + w || my >= y + h) return false;
            at.target = Math.clamp(at.target - amount * 64, 0, max);
            return true;
        }

        /** Scrolls just far enough to show a row (measured from the start of the list). */
        void reveal(float top, float rowH) {
            if (top < at.target) at.target = top;
            else if (top + rowH > at.target + h) at.target = top + rowH - h;
        }

        boolean sees(float rowY, float rowH) { return rowY + rowH > y && rowY < y + h; }
    }

    // ------------------------------------------------------------------ input (the menus pass it on)

    /** The left button went down; {@code top} = the id under the mouse. */
    public static void pressed(String top) { searchFocus = "mods:search".equals(top); }

    public static void released() { drag = null; }

    /** True when the page used it (the classic menu's sidebar scrolls too). */
    public static boolean wheel(float amount) {
        if (filterOpen) return true;
        float mx = DeckGfx.mouseX(), my = DeckGfx.mouseY();
        return BODY.wheel(mx, my, amount) || LIST.wheel(mx, my, amount);
    }

    /** Is the player typing (so a letter bound to the menu key must not close the menu)? */
    public static boolean typing() { return searchFocus || !SEARCH.text().isEmpty(); }

    public static boolean key(KeyInput in) {
        int k = in.key(), page = Math.max(1, (int) (LIST.h / (ROW_H + ROW_GAP)) - 1);
        switch (k) {
            case 256: return escape();
            case 264: return move(1);
            case 265: return move(-1);
            case 267: return move(page);
            case 266: return move(-page);
            case 268: return move(-shown.size());
            case 269: return move(shown.size());
            case 257, 335:
                if (narrow && chosen != null && !shown.isEmpty()) detail = true;
                return true;
            default:
        }
        String was = SEARCH.text();
        boolean used = SEARCH.key(in);
        if (!was.equals(SEARCH.text())) typed();
        return used;
    }

    private static boolean move(int by) {
        if (shown.isEmpty()) return true;
        filterOpen = false;
        int at = shown.indexOf(chosen);
        choose(shown.get(Math.clamp(at + by, 0, shown.size() - 1)), false);
        reveal();
        return true;
    }

    public static void type(String s) {
        String was = SEARCH.text();
        SEARCH.type(s);
        filterOpen = detail = false;
        if (!was.equals(SEARCH.text())) typed();
    }

    /** Closes the topmost thing of the page; false = nothing open, the menu may go back. */
    public static boolean escape() {
        if (filterOpen) { filterOpen = false; return true; }
        if (!results.isEmpty()) { results = List.of(); return true; }
        if (detail) { detail = false; return true; }
        if (!SEARCH.text().isEmpty()) { SEARCH.set(""); typed(); return true; }
        if (searchFocus) { searchFocus = false; return true; }
        return false;
    }

    public static void dropped(List<Path> files) {
        if (!files.isEmpty() && !adding) host.add(files);
    }
}
