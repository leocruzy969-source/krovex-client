package com.krovex.client.gui.deck;

import com.krovex.client.KrovexClientMod;
import com.krovex.client.KrovexConfigPaths;
import com.krovex.client.gui.deck.DeckHits.Cursor;
import com.krovex.client.gui.deck.DeckType.Style;
import com.krovex.client.gui.kx.KxPrefs;
import com.krovex.client.gui.kx.menu.KxMenuScreen;
import net.minecraft.client.MinecraftClient;

import java.util.List;

/**
 * "Menus" page of the new menu (More tab): every menu-look option in one place, drawn with the deck engine (no hosted
 * Kx page). Three section cards (Pause menu, Krovex menu, Game screens), each with a title, a line of text and a row
 * grid of the open-card setting cells ({@link DeckControls#drawCell}). Same prefs and files as Settings used to write.
 */
final class DeckMenusPage {
    private DeckMenusPage() {}

    static final String NAME = "Menus";

    // body rect (the grid clip of the shell) and card geometry, design px
    private static final float CLIP_X = DeckGrid.CLIP_X, CLIP_Y = DeckGrid.CLIP_Y, CLIP_W = DeckMenuScreen.IN_R - DeckMenuScreen.IN_X,
            CLIP_H = DeckGrid.CLIP_H;
    private static final float LEFT = DeckMenuScreen.GRID_LEFT, WIDTH = DeckMenuScreen.RIGHT - DeckMenuScreen.GRID_LEFT;
    private static final float TOP = DeckGrid.FIRST_TOP, CARD_GAP = 14, PAD = 19, CELL_TOP = 80, COL_GAP = 24, ROW_GAP = 14;
    private static final int COLS = 4;

    private record Section(String id, String title, String text, String icon, List<DeckModules.Setting> settings, DeckControls.Ids ids) {}

    private static List<Section> sections;
    private static final DeckAnim.Smooth SCROLL = new DeckAnim.Smooth(0);
    private static float maxScroll;
    private static boolean dirtyPrefs;
    /** The shell, for "Menu style: Classic" (reopens the classic menu with the same parent). */
    private static DeckMenuScreen shell;

    // ------------------------------------------------------------------ the settings

    private static KxPrefs p() { return KxPrefs.get(); }

    private static void savePopup() {
        var pop = KrovexClientMod.popupPreference();
        if (pop != null) pop.save(KrovexConfigPaths.popupPreferenceFile());
    }

    private static List<Section> sections() {
        if (sections != null) return sections;
        List<DeckModules.Setting> pause = List.of(
                new DeckModules.Choice("Pause menu", com.krovex.client.gui.kx.screens.pause.PauseStyle.LABELS,
                        KxPrefs::pauseChoice, KxPrefs::setPauseChoice),
                new DeckModules.Bool("Media card", () -> p().pauseMedia, v -> { p().pauseMedia = v; p().save(); }),
                new DeckModules.Bool("Performance card", () -> p().pausePerf, v -> { p().pausePerf = v; p().save(); }),
                new DeckModules.Bool("Player card", () -> p().pausePlayer, v -> { p().pausePlayer = v; p().save(); }));
        List<DeckModules.Setting> menu = List.of(
                new DeckModules.Choice("Menu style", new String[] {"New", "Classic"},
                        () -> KxPrefs.STYLE_CLASSIC.equals(p().menuStyle) ? 1 : 0, DeckMenusPage::setMenuStyle),
                new DeckModules.Choice("New menu colour", new String[] {"Violet", "Blue"},
                        () -> "blue".equals(p().deckAccent) ? 1 : 0, i -> { p().deckAccent = i == 1 ? "blue" : "violet"; p().save(); }),
                new DeckModules.Bool("Strong glass", () -> p().deckStrongGlass, v -> { p().deckStrongGlass = v; p().save(); }),
                new DeckModules.Bool("Sidebar instead of tabs", () -> p().deckSidebar, v -> { p().deckSidebar = v; p().save(); }),
                new DeckModules.Bool("Quick popup", () -> {
                    var pop = KrovexClientMod.popupPreference();
                    return pop != null && pop.showQuickPopup();
                }, v -> {
                    var pop = KrovexClientMod.popupPreference();
                    if (pop != null) { pop.setShowQuickPopup(v); savePopup(); }
                }),
                new DeckModules.Bool("Click sounds", () -> p().clickSounds, v -> { p().clickSounds = v; p().save(); }),
                new DeckModules.Bool("Reduce blur", () -> p().reduceBlur, v -> { p().reduceBlur = v; p().save(); }),
                new DeckModules.Slider("Classic menu opacity", 0, 100, 1, "%", true, () -> p().backgroundOpacity,
                        v -> {
                            int n = (int) Math.round(v);
                            if (n != p().backgroundOpacity) { p().backgroundOpacity = n; dirtyPrefs = true; }
                        }, null));
        List<DeckModules.Setting> screens = List.of(
                new DeckModules.Bool("Krovex screens", () -> p().customMenu, v -> { p().customMenu = v; p().save(); }),
                new DeckModules.Choice("Title screen", com.krovex.client.gui.kx.screens.title.TitleStyle.LABELS,
                        com.krovex.client.gui.kx.screens.title.TitleStyle::choice, com.krovex.client.gui.kx.screens.title.TitleStyle::setChoice));
        sections = List.of(
                new Section("pause", "Pause menu", "What Esc shows in a world. The three cards are on the new pause screen.",
                        "M6 4h4v16H6zM14 4h4v16h-4z", pause, new DeckControls.Ids("menus-pause", pause)),
                new Section("menu", "Krovex menu",
                        "This menu: the new card menu or the classic one, its colour and look. Quick popup: the menu key opens a small popup first.",
                        KxMenuScreen.ICONS.get("Modules"), menu, new DeckControls.Ids("menus-menu", menu)),
                new Section("screens", "Game screens",
                        "Krovex versions of the title, worlds, servers, options and pause screens. Off shows Minecraft's own screens.",
                        "M3 5h18v12H3zM8 21h8M12 17v4", screens, new DeckControls.Ids("menus-screens", screens)));
        return sections;
    }

    private static void setMenuStyle(int i) {
        String want = i == 1 ? KxPrefs.STYLE_CLASSIC : KxPrefs.STYLE_NEW;
        if (want.equals(p().menuStyle)) return;
        p().menuStyle = want;
        p().save();
        DeckMenuScreen s = shell;
        if (i == 1 && s != null) {
            // the classic menu has no Menus page: its Settings > General has every menu option (BACK RULE: same parent)
            var parent = s.parent();
            MinecraftClient mc = MinecraftClient.getInstance();
            mc.send(() -> mc.setScreen(KxMenuScreen.open(parent, "Settings")));
        }
    }

    // ------------------------------------------------------------------ layout

    private static float cellW() { return (WIDTH - 2 * PAD - (COLS - 1) * COL_GAP) / COLS; }

    private static float gridHeight(Section s) {
        float acc = 0;
        int n = s.settings().size();
        for (int r = 0; r * COLS < n; r++) {
            float rowH = 0;
            for (int c = 0; c < COLS && r * COLS + c < n; c++) rowH = Math.max(rowH, DeckControls.cellHeight(s.settings().get(r * COLS + c)));
            acc += rowH + ROW_GAP;
        }
        return n == 0 ? 0 : acc - ROW_GAP;
    }

    private static float cardHeight(Section s) { return CELL_TOP + gridHeight(s) + PAD + 4; }

    // ------------------------------------------------------------------ draw (inside the deck frame)

    static void draw(DeckMenuScreen screen) {
        shell = screen;
        // a slider drag that ended: save once (like the module cards)
        if (dirtyPrefs && DeckState.draggingId == null) { dirtyPrefs = false; p().save(); }
        List<Section> list = sections();
        float content = 0;
        for (Section s : list) content += cardHeight(s) + CARD_GAP;
        content -= CARD_GAP;
        maxScroll = Math.max(0, content + (TOP - CLIP_Y) + 24 - CLIP_H);
        SCROLL.target = Math.max(0, Math.min(maxScroll, SCROLL.target));
        float y = TOP - SCROLL.step(450);
        DeckGfx.clip(CLIP_X, CLIP_Y, CLIP_W, CLIP_H);
        DeckHits.pushClip(CLIP_X, CLIP_Y, CLIP_W, CLIP_H);
        try {
            int index = 0;
            for (Section s : list) {
                float h = cardHeight(s);
                float rise = DeckAnim.rise(DeckState.changedAtMs == 0 ? 300 + index * 70f
                        : (DeckState.changedAtMs - DeckState.openedAtMs) + index * 45f);
                DeckGfx.pushAlpha(rise);
                DeckGfx.pushOffset(0, 18 * (1 - rise));
                try {
                    if (y + h + 80 >= CLIP_Y && y - 80 <= CLIP_Y + CLIP_H) card(s, LEFT, y, WIDTH, h);
                } finally {
                    DeckGfx.popOffset();
                    DeckGfx.popAlpha();
                }
                y += h + CARD_GAP;
                index++;
            }
            DeckGfx.rectGrad(CLIP_X, 678.82f, CLIP_W, 28, DeckFx.gridFade());
        } finally {
            DeckHits.popClip();
            DeckGfx.unclip();
        }
        // while a slider is dragged the pointing hand stays everywhere (as on the module cards)
        String drag = DeckState.draggingId;
        if (drag != null && drag.startsWith("menus-")) {
            int hash = drag.lastIndexOf('#');
            float[] win = DeckGfx.window();
            if (hash > 0) DeckHits.add("set:" + drag.substring(0, hash) + ":" + drag.substring(hash + 1),
                    win[0] - 10000, win[1] - 10000, win[2] + 20000, win[3] + 20000, Cursor.HAND, null);
        }
    }

    private static void card(Section s, float x, float y, float w, float h) {
        float r = DeckTheme.R_CARD;
        DeckGfx.shadow(x, y, w, h, r, 0, 20, 50, DeckTheme.a(DeckTheme.INK, .45f));
        DeckGfx.box(x, y, w, h, r, DeckFx.cardFill(), DeckTheme.LINE, DeckTheme.CARD_INSET);
        DeckHits.add("menus:card:" + s.id(), x, y, w, h, Cursor.ARROW, null);
        // icon tile, title, text
        if (DeckFx.strong()) DeckGfx.shadow(x + PAD, y + 17, 36, 36, DeckTheme.R_ICON_TILE, 0, 6, 16, DeckTheme.tint(0x667C3AED));
        DeckGfx.box(x + PAD, y + 17, 36, 36, DeckTheme.R_ICON_TILE, DeckFx.tileFill(), DeckTheme.LINE_2, 0);
        if (DeckFx.strong()) DeckFx.gloss(x + PAD, y + 17, 36, 36, DeckTheme.R_ICON_TILE);
        if (s.icon() != null) DeckGfx.icon(s.icon(), x + PAD + 9.5f, y + 26.5f, 17, 1.8f, 0xFFFFFFFF);
        float tx = x + PAD + 36 + 14;
        DeckType.draw(Style.NAME, s.title(), tx, y + 27, DeckTheme.TEXT);
        DeckType.draw(Style.DESC, DeckControls.ellipsize(Style.DESC, s.text(), w - (tx - x) - PAD), tx, y + 46, DeckTheme.MUTED);
        DeckGfx.rect(x + PAD, y + CELL_TOP - 14, w - 2 * PAD, 1, DeckTheme.LINE);
        // setting cells, COLS per row
        float cw = cellW(), cy = y + CELL_TOP;
        List<DeckModules.Setting> st = s.settings();
        for (int row = 0; row * COLS < st.size(); row++) {
            float rowH = 0;
            for (int c = 0; c < COLS && row * COLS + c < st.size(); c++) {
                int i = row * COLS + c;
                DeckControls.drawCell(s.ids(), i, st.get(i), x + PAD + c * (cw + COL_GAP), cy);
                rowH = Math.max(rowH, DeckControls.cellHeight(st.get(i)));
            }
            cy += rowH + ROW_GAP;
        }
    }

    /** Mouse wheel over the body. */
    static void wheel(float vertical) {
        if (maxScroll <= 0) return;
        SCROLL.target = Math.max(0, Math.min(maxScroll, SCROLL.target - vertical * 48));
    }

    /** Back to the top (on every open of the page). */
    static void resetScroll() {
        SCROLL.target = 0;
        SCROLL.value = 0;
    }
}
