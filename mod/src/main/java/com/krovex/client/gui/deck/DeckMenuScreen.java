package com.krovex.client.gui.deck;

import com.krovex.client.KrovexClientMod;
import com.krovex.client.gui.deck.DeckGfx.Grad;
import com.krovex.client.gui.deck.DeckHits.Cursor;
import com.krovex.client.gui.deck.DeckType.Style;
import com.krovex.client.gui.kx.Kx;
import com.krovex.client.gui.kx.KxBind;
import com.krovex.client.gui.kx.KxPrefs;
import com.krovex.client.gui.kx.menu.KxMenuScreen;
import com.krovex.client.gui.kx.menu.ModulesPage;
import com.krovex.client.gui.kx.menu.Page;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.input.CharInput;
import net.minecraft.client.input.KeyInput;
import net.minecraft.client.option.KeyBinding;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The new Krovex menu ("deck", design/deck/PROMPT.md 2, 4, 5, 6.1, 6.2, 6.8, 6.9, 7, 8, 9.3, 9.5): backdrop, glass
 * panel, header (logo, name, BETA tag, tabs, key hint, search), heading row (eyebrow, heading, category pills),
 * body (card grid + aside, or a hosted classic Krovex page) and footer. Everything deck-drawn is in DESIGN px of the
 * fixed 1280 x 800 frame through {@link DeckGfx}.
 *
 * <p>Stays a {@link KxMenuScreen} so the menu key close check and every {@link Page} keep working. Hosted pages
 * (Cosmetics / Theme / HUD editor tabs and every page of the More tab) are the existing Kx pages, drawn after the deck
 * frame ends, in Kx units chosen so the body rect is about {@value #HOST_UNITS} Kx units tall.
 */
public final class DeckMenuScreen extends KxMenuScreen {
    private static final Logger LOG = LoggerFactory.getLogger("Krovex deck menu");

    // ------------------------------------------------------------------ 5.1 layout constants (design px)
    static final float FRAME_W = 1280, FRAME_H = 800;
    static final float RING_X = 80, RING_Y = 52, RING_W = 1120, RING_H = 696;
    static final float IN_X = 81, IN_Y = 53, IN_R = 1199, IN_B = 747;
    static final float HEADER_CY = 92.175f;
    static final float HEAD_TOP = 137.35f, EYEBROW_CY = 144.61f, HEADING_CY = 175.62f, HEAD_BOTTOM = 191.37f;
    static final float DIVIDER_Y = 209.37f, BODY_T = 210.37f, FOOT_T = 706.82f, FOOT_CY = 727.41f;
    static final float GRID_X0 = 81, GRID_X1 = 899, GRID_LEFT = 105, GRID_W = 774, GAP = 14, COL_W = 248.667f;
    static final float ASIDE_X = 903, ASIDE_W = 272, RIGHT = 1175;
    static final float CENTRE_X = 640;
    static final float RISE_PX = 18;

    // header (6.1)
    static final float LOGO_X = 105, LOGO_Y = 78.175f, LOGO_W = 30, LOGO_H = 28;
    static final float LOGO_GLOW_X = 122, LOGO_GLOW_D = 46;
    static final float NAME_X = 145, TAG_GAP = 10;
    static final float TAG_MONO_H = 21.2f, TAG_MONO_PAD = 9;
    /** Eight tabs (Modules ... Profile, More) fit between the name block and the search with padding 10 / gap 3 (see tabs()). */
    static final float TAB_PAD = 7, TAB_H = 30.35f, TAB_GROUP_H = 42.35f, TAB_GROUP_Y = 71.0f, TAB_ITEM_Y = 77.0f, TAB_GAP = 3;
    /** Space kept free between the tab group and the name block / search box. */
    static final float TAB_MARGIN = 16;
    static final float KEY_Y = 80.915f, KEY_H = 22.52f, KEY_PAD = 8, RIGHT_GAP = 10;
    static final float SEARCH_W = 170, SEARCH_H = 38, SEARCH_Y = 73.175f, SEARCH_ICON_DX = 15, SEARCH_ICON_Y = 84.675f,
            SEARCH_ICON = 15, SEARCH_TEXT_DX = 38, CARET_Y = 84.175f, CARET_H = 16;
    static final int SEARCH_MAX = 32;
    static final long CARET_MS = 530;

    // heading row (6.2)
    static final float PILL_PAD = 12, PILL_H = 30, PILLS_GROUP_H = 40, PILLS_GROUP_Y = 151.37f, PILL_Y = 156.37f, PILL_GAP = 4,
            PILL_CY = 171.37f;

    // backdrop (4)
    static final float TILE_W = 320, TILE_H = 300;
    static final float[][] STARS = {{30, 40, 1}, {170, 120, 1}, {260, 210, 1.4f}, {90, 260, 1}};
    /** Star colours by index: 0 = STAR_BLUE, 1 = STAR_WHITE (read live: the tokens follow the menu theme). */
    static final int[] STAR_COLOUR = {0, 0, 1, 0};
    static final int STREAKS = 14;
    static final float STREAK_CX = 640, STREAK_CY = 400;
    static final long STREAK_MS = 1500;

    // hosted pages: the body rect (design px) and the Kx units it must hold
    static final float HOST_X0 = 105, HOST_X1 = 1175, HOST_Y0 = 228.37f, HOST_Y1 = 690f;
    static final float HOST_UNITS = 620f;
    /** Layout height of the classic menu (used while no page is hosted, e.g. for the Kx confirm window). */
    static final float CLASSIC_LAYOUT_H = 810f;

    /** Search box placeholder; sized to fit the 170-wide box. */
    static final String SEARCH_HINT = "Modules & settings";
    static final String FOOT_NOTE = "Every effect on its own toggle. Click a card to tune it.";

    // sidebar (Settings > "Sidebar instead of top tabs"): its own glass panel left of the main one, in a widened frame
    static final float SIDE_EXTRA = 224;
    static final float SIDE_X = -144, SIDE_Y = 52, SIDE_W = 208, SIDE_H = 696;
    static final float SIDE_PAD = 8, SIDE_ROW_H = 30, SIDE_ROW_GAP = 2, SIDE_LABEL_H = 26, SIDE_ICON = 16;
    private static final DeckAnim.Smooth SIDE_SCROLL = new DeckAnim.Smooth(0);
    private static float sideMaxScroll;

    // ------------------------------------------------------------------ tabs
    static final String TAB_MORE = "More";
    static final List<String> TABS = List.of("Home", DeckState.TAB_MODULES, "Cosmetics", "Theme", "HUD Editor", "Settings", "Profile", TAB_MORE);
    /** The retired "Menus" page id. Its options now live on the Settings page, in the category below. */
    private static final String MENUS_PAGE = "Menus";
    private static final String SETTINGS_PAGE = "Settings";
    private static final String MENU_SETTINGS_TAB = "Menu";

    /** Accent word after a hosted page's title (Krovex spec for the three tab pages; the others are our own). */
    private static final Map<String, String> ACCENTS = Map.ofEntries(
        Map.entry("Cosmetics", "for your look."),
        Map.entry("Theme", "your way."),
        Map.entry("HUD Editor", "at a glance."),
        Map.entry("Home", "all in one place."),
        Map.entry("Sky", "above you."),
        Map.entry("Color Grading", "in your tone."),
        Map.entry("Keybinds", "at hand."),
        Map.entry("Music", "while you play."),
        Map.entry("Friends", "on Krovex."),
        Map.entry("Profiles", "for every mode."),
        Map.entry("Profile", "that's you."),
        Map.entry("Textures", "your packs."),
        Map.entry("Shaders", "in the light."),
        Map.entry("Pack Maker", "in your colours."),
        Map.entry("Mods", "in this game."),
        Map.entry("Screenshots", "you've taken."),
        Map.entry("Settings", "for your client."),
        Map.entry("Contact", "the team."),
        Map.entry("About", "the client.")
    );
    // ------------------------------------------------------------------ per screen
    /** Page shown in the body (Kx page name), or null for the card grid. */
    private String hosted;
    /** Tab a Back / Esc returns to (TAB_MORE, or Modules for the classic module page), or null for the tab pages. */
    private String backTo;
    /** Settings category to select once the start page has been shown (shown() may reset it). */
    private String pendingSettingsTab;
    private boolean needShown;
    private DrawContext frameCtx;
    private int frameMouseX, frameMouseY;
    /** Kx-unit rects of the hosted page {x, y, w, h} and its clip, worked out inside the deck frame. */
    private final float[] hostRect = new float[4], hostClip = new float[4];
    /** A key the grid used this event: the char event of the same press must not reach the search. */
    private boolean swallowChar;
    private boolean closed;
    /** Sidebar mode of this frame (read once per frame from KxPrefs, so a Settings change applies on the next frame). */
    private boolean side;
    private static boolean warned;

    public DeckMenuScreen(Screen parent, String startPage) {
        super(parent, startPage == null ? "Home" : startPage);
        DeckState.resetForOpen();
        DeckState.openPage = n -> openHosted(n, null);
        Target target = Target.of(startPage == null ? "Home" : startPage);
        String start = target.page();
        if (target.settingsTab() != null) {
            settingsTab = target.settingsTab();
            pendingSettingsTab = target.settingsTab();
        }
        // every open: the Modules tab is reset to the "All" category with no card open
        DeckState.category = DeckModules.ALL.key();
        DeckState.openId = null;
        safe(DeckGrid::resetScroll);
        if (start.equals(DeckState.TAB_MODULES)) {
            DeckState.tab = DeckState.TAB_MODULES;
        } else if (start.equals(TAB_MORE)) {
            DeckState.tab = TAB_MORE;
        } else if (isPageTab(start)) {
            DeckState.tab = start;
            hosted = start;
        } else {
            DeckState.tab = TAB_MORE;
            hosted = start;
            backTo = TAB_MORE;
        }
        if (hosted != null && hosted.equals(DeckState.TAB_MODULES)) { hosted = null; backTo = null; }
        page = hosted != null ? hosted : DeckState.tab;
        needShown = hosted != null;
        pageAt = System.nanoTime();
    }

    private static boolean isPageTab(String t) {
        return t.equals("Home") || t.equals("Cosmetics") || t.equals("Theme") || t.equals("HUD Editor") || t.equals("Settings") || t.equals("Profile");
    }
    private boolean gridTab() { return hosted == null; }

    @Override
    public boolean deckShell() { return true; }

    // ------------------------------------------------------------------ navigation

    /** Pages call menu.go(name): navigate inside the new shell. */
    @Override
    public void go(String p) { openHosted(p, null); }

    @Override
    public void jump(String p, Runnable extra) { openHosted(p, extra); }

    private void openHosted(String name, Runnable extra) {
        if (name == null) return;
        if (name.equals(DeckModules.NEWS)) {                // its own screen; Done comes back to where you were
            net.minecraft.client.MinecraftClient.getInstance().setScreen(new DeckNewsScreen(this));
            return;
        }
        Target target = Target.of(name);
        String dest = target.page();
        if (target.settingsTab() != null) {
            String tab = target.settingsTab();
            Runnable then = extra;
            extra = () -> {
                settingsTab = tab;
                if (then != null) then.run();
            };
        }
        if (dest.equals(DeckState.TAB_MODULES)) {
            if (extra == null) setTab(DeckState.TAB_MODULES, true);
            else host(DeckState.TAB_MODULES, DeckState.TAB_MODULES, extra);
            return;
        }
        if (isPageTab(dest)) {
            setTab(dest, true);
            if (extra != null) extra.run();
            return;
        }
        host(dest, backTarget(), extra);
    }

    /** Where Back goes from a page opened now: the tab page it was opened from (e.g. Home), otherwise the More grid. */
    private String backTarget() {
        return hosted != null && isPageTab(hosted) ? hosted : TAB_MORE;
    }

    // asked for while a page is drawing, done at the start of the next frame
    private boolean leaveAsked;
    private String cardAsked;

    @Override
    public boolean leaveModule() {
        leaveAsked = true;
        return true;
    }

    /** Modules have no separate settings page in this menu: wherever one is asked for, its card opens. */
    @Override
    public boolean showModuleCard(String id) {
        if (DeckModules.byId(id) == null) return false;
        cardAsked = id;
        return true;
    }

    private void applyAsked() {
        if (leaveAsked) {
            leaveAsked = false;
            if (DeckState.TAB_MODULES.equals(hosted)) goBack();
        }
        if (cardAsked != null) {
            var m = DeckModules.byId(cardAsked);
            cardAsked = null;
            if (m == null) return;
            DeckState.category = DeckModules.ALL.key();
            setTab(DeckState.TAB_MODULES, true);
            DeckState.query = m.name();                     // so the card is on screen
            DeckState.openId = m.id();
        }
    }

    /** Switches tab (header click, typing, pages): clears the search, replays the card rise, snaps the scroll. */
    private void setTab(String t, boolean force) {
        if (!force && t.equals(DeckState.tab) && backTo == null && !DeckState.searching()) return;
        safe(DeckGrid::cancelListening);
        DeckState.tab = t;
        hosted = isPageTab(t) ? t : null;
        backTo = null;
        page = hosted != null ? hosted : t;
        clearSearch();
        DeckState.listChanged();
        safe(DeckGrid::resetScroll);
        if (hosted != null) showPage(null);
    }

    private void host(String name, String back, Runnable extra) {
        safe(DeckGrid::cancelListening);
        DeckState.tab = back;
        hosted = name;
        backTo = back;
        page = name;
        clearSearch();
        DeckState.listChanged();
        showPage(extra);
    }

    private void showPage(Runnable extra) {
        pageAt = System.nanoTime();
        if (extra != null) extra.run();
        pageFor(hosted).shown();
        needShown = false;
    }

    /** Back / Esc from a hosted page: return to the grid of {@link #backTo}. */
    private void goBack() {
        if (hosted != null && hosted.equals(DeckState.TAB_MODULES)) {
            Page p = pageFor(DeckState.TAB_MODULES);
            if (!p.modal()) p.escape();   // closes the classic module view so it is clean next time
        }
        String t = backTo == null ? DeckState.TAB_MODULES : backTo;
        if (side && t.equals(TAB_MORE)) t = DeckState.TAB_MODULES;   // the sidebar lists every page: no More grid to go back to
        if (isPageTab(t)) { setTab(t, true); return; }   // e.g. Music -> back to the Home page
        hosted = null;
        backTo = null;
        DeckState.tab = t;
        page = t;
        DeckState.listChanged();
        safe(DeckGrid::resetScroll);
    }

    private static void clearSearch() {
        DeckState.query = "";
        DeckState.searchFocused = false;
    }

    // ------------------------------------------------------------------ frame

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        frameCtx = context;
        frameMouseX = mouseX;
        frameMouseY = mouseY;
        swallowChar = false;
        // looks chosen in Settings: colour tokens and the sidebar frame, both picked up every frame
        DeckTheme.refresh();
        boolean sb;
        try {
            sb = KxPrefs.get().deckSidebar;
        } catch (RuntimeException e) {
            sb = false;
        }
        side = sb;
        DeckGfx.setFrameExtraLeft(side ? SIDE_EXTRA : 0);
        layoutHeight = hosted == null ? CLASSIC_LAYOUT_H : hostedLayoutHeight();
        super.render(context, mouseX, mouseY, delta);
    }

    /**
     * Kx layout height for a hosted page: Kx's unit becomes (body rect physical height) / {@value #HOST_UNITS}, so the
     * page sees at least that many units of height (only ever a scale-down: Kx.begin multiplies by "Menu size", which
     * is divided back out here, so the page always gets the same room).
     */
    private float hostedLayoutHeight() {
        var win = MinecraftClient.getInstance().getWindow();
        int fw = Math.max(1, win.getFramebufferWidth()), fh = Math.max(1, win.getFramebufferHeight());
        float s = Math.min(fw / (FRAME_W + DeckGfx.frameExtraLeft()), fh / FRAME_H);
        float bodyPhysH = (HOST_Y1 - HOST_Y0) * s;
        float ms = KxPrefs.get().menuScale / 100f;
        float u = Math.min(fh / CLASSIC_LAYOUT_H * ms, bodyPhysH / HOST_UNITS);
        return fh * ms / Math.max(1e-3f, u);
    }

    /** PROMPT 4: blurred world (or panorama + blur), dim, two glows, twinkling stars, opening streaks. */
    @Override
    protected void drawBackdrop(DrawContext context, int mouseX, int mouseY, float delta) {
        boolean world = client != null && client.world != null;
        if (!world) renderPanoramaBackground(context, delta);
        if (!KxPrefs.get().reduceBlur) context.applyBlur();
        DeckGfx.begin(context, mouseX, mouseY);
        try {
            DeckHits.begin();
            float[] win = DeckGfx.window();
            DeckTheme.Palette pal = DeckTheme.palette();
            DeckGfx.rect(win[0], win[1], win[2], win[3], DeckTheme.a(DeckTheme.BG, world ? .68 : .55));
            int top = pal.bgGlowTop();
            float gcx = CENTRE_X - DeckGfx.frameExtraLeft() / 2;     // centre of the (possibly widened) frame
            DeckGfx.radial(gcx, -64, 2200, 1240,
                    new int[] {DeckTheme.a(top, .38), DeckTheme.a(top, .20), DeckTheme.a(top, .06), DeckTheme.a(top, 0), DeckTheme.a(top, 0)},
                    new double[] {0, .35, .62, .80, 1});
            int bot = pal.bgGlowBottom();
            DeckGfx.radial(gcx, 896, 1800, 1000,
                    new int[] {DeckTheme.a(bot, .28), DeckTheme.a(bot, 0), DeckTheme.a(bot, 0)}, new double[] {0, .78, 1});
            stars(win[0], win[1], win[2], win[3], .70f * twinkle());
            streaks();
        } finally {
            DeckGfx.end();
        }
    }

    /** PROMPT 4 step 5: the 320 x 300 star tile anchored at design (0, 0); only dots whose centre is inside the rect. */
    static void stars(float rx, float ry, float rw, float rh, float opacity) {
        if (opacity <= 0 || rw <= 0 || rh <= 0) return;
        int tx0 = (int) Math.floor(rx / TILE_W), tx1 = (int) Math.floor((rx + rw) / TILE_W);
        int ty0 = (int) Math.floor(ry / TILE_H), ty1 = (int) Math.floor((ry + rh) / TILE_H);
        for (int ty = ty0; ty <= ty1; ty++) {
            for (int tx = tx0; tx <= tx1; tx++) {
                for (int i = 0; i < STARS.length; i++) {
                    float cx = tx * TILE_W + STARS[i][0], cy = ty * TILE_H + STARS[i][1];
                    if (cx < rx || cy < ry || cx >= rx + rw || cy >= ry + rh) continue;
                    DeckGfx.glow(cx, cy, STARS[i][2] * 2.6f, DeckTheme.a(STAR_COLOUR[i] == 1 ? DeckTheme.STAR_WHITE : DeckTheme.STAR_BLUE, opacity));
                }
            }
        }
    }

    /** twinkle = 1 - .65 * IN_OUT(tri) over a 6 s cycle; 1 with Reduce motion. */
    static float twinkle() {
        if (DeckAnim.reduced()) return 1;
        float t = (DeckGfx.nowMs() % 6000) / 6000f;
        float tri = t < .5f ? 2 * t : 2 * (1 - t);
        return 1 - .65f * DeckAnim.inOut(tri);
    }

    private static void streaks() {
        if (DeckAnim.reduced()) return;
        long elapsed = DeckGfx.nowMs() - DeckState.openedAtMs;
        if (elapsed < 0 || elapsed >= STREAK_MS) return;
        for (int k = 0; k < STREAKS; k++) {
            float t = (elapsed - (k % 4) * 40f) / 1300f;
            if (!(t > 0 && t < 1)) continue;
            float angle = k * 360f / STREAKS + 7;
            float len = 260 + (k % 3) * 90;
            float scaleX = .05f + .95f * DeckAnim.out(t);
            float op = t < .35f ? .9f * DeckAnim.out(t / .35f) : .9f * (1 - DeckAnim.out((t - .35f) / .65f));
            DeckGfx.streak(STREAK_CX - DeckGfx.frameExtraLeft() / 2, STREAK_CY, angle, len * scaleX, 1.5f,
                    DeckTheme.a(DeckTheme.STAR_BLUE, 0), DeckTheme.a(DeckTheme.STAR_BLUE, op));
        }
    }

    @Override
    protected void ui() {
        if (closed) return;
        applyAsked();
        if (needShown && hosted != null) { pageFor(hosted).shown(); needShown = false; }
        if (pendingSettingsTab != null) {
            settingsTab = pendingSettingsTab;
            pendingSettingsTab = null;
        }
        boolean configs = DeckConfigs.PAGE.equals(hosted);          // drawn with the deck engine, not the classic page
        boolean packs = DeckPackMaker.PAGE.equals(hosted);          // the Pack Maker too
        boolean mods = DeckMods.PAGE.equals(hosted);                // and the Mod Menu page
        if (!configs) DeckConfigs.reset();
        if (!packs) DeckPackMaker.reset();
        Page hostedPage = hosted == null || configs || packs || mods ? null : pageFor(hosted);
        if (hostedPage != null && hostedPage.modal()) Kx.modalComing();
        float rise = DeckAnim.rise(0);
        DeckGfx.begin(frameCtx != null ? frameCtx : Kx.c, frameMouseX, frameMouseY);
        DeckGfx.pushAlpha(rise);
        DeckGfx.pushOffset(0, RISE_PX * (1 - rise));
        try {
            if (side) safe(this::sidebar);
            panel();
            header();
            headingRow();
            footer(hosted == null && DeckState.tab.equals(DeckState.TAB_MODULES));
            if (hosted == null) {
                List<DeckModules.Mod> cards = DeckState.tab.equals(TAB_MORE) ? DeckModules.morePages() : DeckModules.visible();
                safe(() -> DeckGrid.draw(cards));
                safe(DeckAside::draw);
            } else if (configs) {
                safe(DeckConfigs::draw);
            } else if (packs) {
                safe(DeckPackMaker::draw);
            } else if (mods) {
                safe(() -> DeckMods.draw(HOST_X0, BODY_T + 12, HOST_X1 - HOST_X0, FOOT_T - 10 - BODY_T - 12, FOOT_CY,
                        HOST_X1 - HOST_X0 - DeckType.width(Style.VALUE, "beta \u00b7 v" + version()) - 16));
            } else {
                float u = Kx.u;
                hostRect[0] = DeckGfx.physX(HOST_X0) / u;
                hostRect[1] = DeckGfx.physY(HOST_Y0) / u;
                hostRect[2] = (DeckGfx.physX(HOST_X1) - DeckGfx.physX(HOST_X0)) / u;
                hostRect[3] = (DeckGfx.physY(HOST_Y1) - DeckGfx.physY(HOST_Y0)) / u;
                hostClip[0] = DeckGfx.physX(IN_X) / u;
                hostClip[1] = DeckGfx.physY(BODY_T) / u;
                hostClip[2] = (DeckGfx.physX(IN_R) - DeckGfx.physX(IN_X)) / u;
                hostClip[3] = (DeckGfx.physY(FOOT_T) - DeckGfx.physY(BODY_T)) / u;
            }
        } finally {
            DeckGfx.popOffset();
            DeckGfx.popAlpha();
            if (!Kx.confirmOpen()) DeckHits.applyCursor();
            DeckGfx.end();
        }
        if (packs) {
            // the Pack Maker's preview pictures are GPU textures: drawn with Kx right after the deck frame
            Kx.pushAlpha(rise);
            try {
                DeckPackMaker.drawPictures();
            } catch (RuntimeException e) {
                if (!warned) { warned = true; LOG.warn("Krovex Pack Maker preview failed", e); }
            } finally {
                Kx.popAlpha();
            }
        }
        if (hostedPage == null && !configs && !packs && !mods && DeckAside.hasKxPreview()) {
            // the aside's real module preview is Kx drawing: between the two deck passes, then the live chip on top
            Kx.pushAlpha(rise);
            try {
                DeckAside.drawKxPreview();
            } catch (RuntimeException e) {
                if (!warned) { warned = true; LOG.warn("Krovex menu preview failed", e); }
            } finally {
                Kx.popAlpha();
            }
            DeckGfx.begin(frameCtx != null ? frameCtx : Kx.c, frameMouseX, frameMouseY);
            DeckGfx.pushAlpha(rise);
            DeckGfx.pushOffset(0, RISE_PX * (1 - rise));
            try {
                safe(DeckAside::drawOverlay);
            } finally {
                DeckGfx.popOffset();
                DeckGfx.popAlpha();
                DeckGfx.end();
            }
        }
        if (hostedPage != null) {
            // the classic page, in Kx units, on top of the deck panel (DeckGfx frame ended: never mix the two)
            Kx.pushAlpha(rise);
            Kx.clip(hostClip[0], hostClip[1], hostClip[2], hostClip[3]);
            Kx.host(true, DeckTheme.strong() ? null : DeckFx.kxLook());
            try {
                hostedPage.draw(this, hostRect[0], hostRect[1], hostRect[2], hostRect[3], (System.nanoTime() - pageAt) / 1e9f);
            } finally {
                Kx.host(false, null);
                Kx.unclip();
                Kx.popAlpha();
            }
        }
    }

    // ------------------------------------------------------------------ 5 panel

    private static void panel() {
        panelAt(RING_X, RING_Y, RING_W, RING_H);
    }

    /** The glass panel look (shadows, 1px gradient ring, body) for a ring rect; the body is the rect inset by 1. */
    static void panelAt(float x, float y, float w, float h) {
        DeckTheme.Palette pal = DeckTheme.palette();
        DeckGfx.shadow(x, y, w, h, DeckTheme.R_PANEL_RING, 0, 40, 90, DeckTheme.a(DeckTheme.INK, .70));
        DeckGfx.shadow(x, y, w, h, DeckTheme.R_PANEL_RING, 0, 0, 70, DeckTheme.a(pal.panelGlow(), DeckFx.strong() ? .18 : .10));
        DeckGfx.box(x, y, w, h, DeckTheme.R_PANEL_RING,
                Grad.stops(160, new int[] {DeckTheme.RING_0, DeckTheme.RING_1, DeckTheme.RING_2, DeckTheme.a(pal.panelRingEnd(), .30)},
                        new double[] {0, .35, .65, 1}), 0, 0);
        DeckGfx.box(x + 1, y + 1, w - 2, h - 2, DeckTheme.R_PANEL, DeckFx.panelFill(), 0, DeckFx.strong() ? 0x40FFFFFF : 0);
    }

    // ------------------------------------------------------------------ sidebar (option "Sidebar instead of top tabs")

    /** CLIENT pages: Modules first, then the classic sidebar's order without Home / Modules. */
    private static List<String> sideMain() {
        List<String> l = new java.util.ArrayList<>();
        l.add("Home");
        l.add(DeckState.TAB_MODULES);
        for (String n : KxMenuScreen.NAV_MAIN) if (!n.equals("Home") && !n.equals(DeckState.TAB_MODULES)) l.add(n);
        return l;
    }

    private static List<String> sideMore() {
        return new ArrayList<>(KxMenuScreen.navMore());
    }

    /** The page the sidebar marks as active (null on the More grid). */
    private String sideActive() {
        if (hosted != null) return hosted;
        return DeckState.tab.equals(DeckState.TAB_MODULES) ? DeckState.TAB_MODULES : null;
    }

    private void sidebar() {
        float x = SIDE_X, y = SIDE_Y, w = SIDE_W, h = SIDE_H;
        panelAt(x, y, w, h);
        DeckHits.add("shell:side:bg", x, y, w, h, Cursor.ARROW, null);
        float ix = x + 1, iy = y + 1, iw = w - 2, ih = h - 2;
        float rowX = ix + SIDE_PAD, rowW = iw - 2 * SIDE_PAD;
        float profY = iy + ih - 10 - SIDE_ROW_H;
        float listTop = iy + 10, listBottom = profY - 13;
        List<String> main = sideMain(), more = sideMore();
        float contentH = 2 * SIDE_LABEL_H + 8 + (main.size() + more.size()) * (SIDE_ROW_H + SIDE_ROW_GAP);
        sideMaxScroll = Math.max(0, contentH - (listBottom - listTop));
        SIDE_SCROLL.target = Math.max(0, Math.min(sideMaxScroll, SIDE_SCROLL.target));
        float off = SIDE_SCROLL.step(300);
        String active = sideActive();
        DeckGfx.clip(ix, listTop, iw, listBottom - listTop);
        DeckHits.pushClip(ix, listTop, iw, listBottom - listTop);
        try {
            float cy = listTop - off;
            DeckType.draw(Style.EYEBROW, "CLIENT", rowX + 12, cy + SIDE_LABEL_H / 2, DeckTheme.MUTED);
            cy += SIDE_LABEL_H;
            for (String n : main) { sideRow(n, rowX, cy, rowW, active); cy += SIDE_ROW_H + SIDE_ROW_GAP; }
            cy += 8;
            DeckType.draw(Style.EYEBROW, "GAME & MORE", rowX + 12, cy + SIDE_LABEL_H / 2, DeckTheme.MUTED);
            cy += SIDE_LABEL_H;
            for (String n : more) { sideRow(n, rowX, cy, rowW, active); cy += SIDE_ROW_H + SIDE_ROW_GAP; }
        } finally {
            DeckHits.popClip();
            DeckGfx.unclip();
        }
        DeckGfx.rect(ix + 12, listBottom + 6, iw - 24, 1, DeckTheme.LINE);
        sideRow("Profile", rowX, profY, rowW, active);
    }

    private void sideRow(String name, float x, float y, float w, String active) {
        String id = "shell:side:" + name;
        boolean on = name.equals(active);
        boolean over = DeckHits.isTop(id);
        if (on) DeckFx.activePill(x, y, w, SIDE_ROW_H, DeckTheme.R_PILL);
        else if (over) DeckGfx.box(x, y, w, SIDE_ROW_H, DeckTheme.R_PILL, DeckControls.solid(DeckTheme.a(0xFFFFFF, .07)), 0, 0);
        int col = on || over ? DeckTheme.TEXT : DeckTheme.TEXT_2;
        String icon = KxMenuScreen.ICONS.get(name.equals("Profile") ? "Profiles" : name);
        if (icon != null) DeckGfx.icon(icon, x + 12, y + (SIDE_ROW_H - SIDE_ICON) / 2, SIDE_ICON, 2, col);
        DeckType.draw(Style.NAV, DeckControls.ellipsize(Style.NAV, tabTitle(name), w - 12 - SIDE_ICON - 10 - 8), x + 12 + SIDE_ICON + 10, y + SIDE_ROW_H / 2, col);
        DeckHits.add(id, x, y, w, SIDE_ROW_H, Cursor.HAND, () -> go(name));
    }

    /** True when the design point is over the sidebar panel (wheel scrolls its list). */
    private boolean overSidebar(float mx, float my) {
        return side && mx >= SIDE_X && mx < SIDE_X + SIDE_W && my >= SIDE_Y && my < SIDE_Y + SIDE_H;
    }

    // ------------------------------------------------------------------ 6.1 header

    private void header() {
        DeckTheme.Palette pal = DeckTheme.palette();
        // logo: glow, then the K mark in the 30 x 28 slot
        DeckGfx.glow(LOGO_GLOW_X, HEADER_CY, LOGO_GLOW_D, DeckTheme.a(pal.logoGlow(), .22));
        DeckGfx.image("deck-k-logo", LOGO_X, LOGO_Y, LOGO_W, LOGO_H, 0xFFFFFFFF, false, DeckMenuScreen::kLogo);

        // name: "Krovex" bold, one bold space, "Client" muted
        DeckType.draw(Style.WORD_B, "Krovex", NAME_X, HEADER_CY, DeckTheme.TEXT);
        float nx = NAME_X + DeckType.width(Style.WORD_B, "Krovex") + DeckType.space(Style.WORD_B);
        DeckType.draw(Style.WORD, "Client", nx, HEADER_CY, DeckTheme.MUTED);
        float nameEnd = nx + DeckType.width(Style.WORD, "Client");

        // edition tag (mono)
        float tagX = nameEnd + TAG_GAP;
        float tagW = DeckType.width(Style.TAG_MONO, "beta") + 2 * TAG_MONO_PAD;
        float tagY = HEADER_CY - TAG_MONO_H / 2;
        float tagR = DeckTheme.pill(TAG_MONO_H);
        DeckGfx.shadow(tagX, tagY, tagW, TAG_MONO_H, tagR, 0, 0, 14, DeckTheme.TAG_MONO_GLOW);
        DeckGfx.box(tagX, tagY, tagW, TAG_MONO_H, tagR, Grad.solid(DeckTheme.TAG_MONO_FILL), DeckTheme.TAG_MONO_BORDER, 0);
        DeckType.draw(Style.TAG_MONO, "beta", tagX + TAG_MONO_PAD, HEADER_CY, DeckTheme.TAG_MONO_TEXT);

        // tabs: a pill group centred on x 640 (not drawn in sidebar mode: the sidebar lists every page)
        if (!side) tabs();

        // right group: key hint, then the search box to its left
        searchAndKey();
    }

    private void tabs() {
        float groupW = 12;
        float[] tw = new float[TABS.size()];
        for (int i = 0; i < TABS.size(); i++) {
            tw[i] = DeckType.width(Style.NAV, tabTitle(TABS.get(i))) + 2 * TAB_PAD;
            groupW += tw[i] + (i > 0 ? TAB_GAP : 0);
        }
        // centred on the panel (x 640); slides left only as far as needed to clear the search box, never over the name block
        float left = NAME_X + DeckType.width(Style.WORD_B, "Krovex") + DeckType.space(Style.WORD_B) + DeckType.width(Style.WORD, "Client")
                + TAG_GAP + DeckType.width(Style.TAG_MONO, "beta") + 2 * TAG_MONO_PAD + TAB_MARGIN;
        float right = RIGHT - (DeckType.width(Style.KEY_HINT, menuKeyShort()) + 2 * KEY_PAD) - RIGHT_GAP - SEARCH_W - TAB_MARGIN;
        float gx = Math.max(left, Math.min(CENTRE_X - groupW / 2, right - groupW));
        DeckGfx.box(gx, TAB_GROUP_Y, groupW, TAB_GROUP_H, DeckTheme.R_TAB_GROUP, Grad.solid(DeckTheme.CHIP_BG), DeckTheme.LINE, 0);
        float ix = gx + 6;
        for (int i = 0; i < TABS.size(); i++) {
            String t = TABS.get(i);
            String id = "shell:tab:" + t;
            boolean active = t.equals(DeckState.tab);
            boolean over = DeckHits.isTop(id);
            if (active) DeckFx.activePill(ix, TAB_ITEM_Y, tw[i], TAB_H, DeckTheme.R_TAB);
            DeckType.draw(Style.NAV, tabTitle(t), ix + TAB_PAD, HEADER_CY, active || over ? DeckTheme.TEXT : DeckTheme.TEXT_2);
            DeckHits.add(id, ix, TAB_ITEM_Y, tw[i], TAB_H, Cursor.HAND, () -> setTab(t, false));
            ix += tw[i] + TAB_GAP;
        }
    }

    private void searchAndKey() {
        String key = menuKeyShort();
        float kw = DeckType.width(Style.KEY_HINT, key) + 2 * KEY_PAD;
        float kx = RIGHT - kw;
        DeckGfx.box(kx, KEY_Y, kw, KEY_H, DeckTheme.R_KEY_HINT, null, DeckTheme.LINE_2, 0);
        DeckType.draw(Style.KEY_HINT, key, kx + KEY_PAD, HEADER_CY, DeckTheme.MUTED);
        DeckHits.add("shell:key", kx, KEY_Y, kw, KEY_H, Cursor.ARROW, null);

        float sx = RIGHT - kw - RIGHT_GAP - SEARCH_W;
        String q = DeckState.query;
        boolean lit = DeckState.searchFocused || !q.isEmpty();
        DeckGfx.box(sx, SEARCH_Y, SEARCH_W, SEARCH_H, DeckTheme.R_SEARCH, Grad.solid(DeckTheme.INPUT_BG),
                lit ? DeckTheme.SEARCH_BORDER_ACTIVE : DeckTheme.LINE_2, 0);
        DeckGfx.icon(DeckIcons.SEARCH, sx + SEARCH_ICON_DX, SEARCH_ICON_Y, SEARCH_ICON, 2, DeckTheme.MUTED);
        float textX = sx + SEARCH_TEXT_DX;
        // typed text stays inside the box (32 characters can be wider than it)
        DeckGfx.clip(sx, SEARCH_Y, SEARCH_W - DeckTheme.R_SEARCH / 2, SEARCH_H);
        try {
            if (q.isEmpty()) DeckType.draw(Style.NAV, SEARCH_HINT, textX, HEADER_CY, DeckTheme.SEARCH_PLACEHOLDER);
            else DeckType.draw(Style.NAV, q, textX, HEADER_CY, DeckTheme.TEXT);
            if (DeckState.searchFocused && (DeckGfx.nowMs() / CARET_MS) % 2 == 0) {
                float w = q.isEmpty() ? 0 : DeckType.width(Style.NAV, q);
                DeckGfx.rect(textX + w + 1, CARET_Y, 1, CARET_H, DeckTheme.TEXT);
            }
        } finally {
            DeckGfx.unclip();
        }
        DeckHits.add("shell:search", sx, SEARCH_Y, SEARCH_W, SEARCH_H, Cursor.IBEAM, () -> DeckState.searchFocused = true);
    }

    private static String tabTitle(String t) { return DeckModules.pageTitle(t); }

    // ------------------------------------------------------------------ 6.2 heading row / 6.8 hosted heading

    private void headingRow() {
        String eyebrow, title, accent;
        boolean pills = false, back = false;
        if (hosted == null) {
            if (DeckState.tab.equals(TAB_MORE)) {
                eyebrow = "More · " + DeckModules.morePages().size();
                title = DeckModules.PAGES.title();
                accent = DeckModules.PAGES.accent();
            } else if (DeckState.searching()) {
                eyebrow = "Search · " + DeckModules.visible().size() + " found";
                title = "Results";
                accent = "for “" + DeckState.query.trim() + "”";
            } else {
                int n = DeckModules.visible().size();      // also settles DeckState.category on a known category
                DeckModules.Category cat = currentCategory();
                eyebrow = "Modules · " + n;
                title = cat == null ? "Modules" : cat.title();
                accent = cat == null ? "" : cat.accent();
                pills = true;
            }
        } else if (hosted.equals(DeckState.TAB_MODULES)) {
            eyebrow = "Modules";
            title = "Modules";
            accent = "";
            back = true;
        } else {
            // pages opened from the sidebar need no Back pill (every page is one click away there)
            // the sidebar has no More grid, so a page opened from More has nothing to go back to there
            boolean canGoBack = backTo != null && !(side && backTo.equals(TAB_MORE));
            eyebrow = canGoBack ? tabTitle(backTo) : "Krovex";
            title = tabTitle(hosted);
            accent = ACCENTS.getOrDefault(hosted, "");
            back = canGoBack;
        }
        DeckType.draw(Style.EYEBROW, eyebrow, GRID_LEFT, EYEBROW_CY, DeckTheme.MUTED);
        DeckType.draw(Style.HEADING, title, GRID_LEFT, HEADING_CY, DeckTheme.TEXT);
        if (!accent.isEmpty()) {
            float ax = GRID_LEFT + DeckType.width(Style.HEADING, title) + DeckType.space(Style.HEADING);
            DeckType.draw(Style.HEADING_EM, accent, ax, HEADING_CY, DeckTheme.MUTED);
        }
        if (pills) allOffPill(categoryPills());
        if (back) backPill();
        DeckGfx.rect(IN_X, DIVIDER_Y, IN_R - IN_X, 1, DeckTheme.LINE);
    }

    private static DeckModules.Category currentCategory() {
        for (DeckModules.Category c : DeckModules.categories()) if (c.key().equals(DeckState.category)) return c;
        return null;
    }

    /** Returns the left edge of the group. */
    private float categoryPills() {
        List<DeckModules.Category> cats = DeckModules.categories();
        if (cats.isEmpty()) return RIGHT;
        float[] pw = new float[cats.size()];
        float groupW = 10;
        for (int i = 0; i < cats.size(); i++) {
            pw[i] = DeckType.width(Style.PILL, cats.get(i).title()) + 2 * PILL_PAD;
            groupW += pw[i] + (i > 0 ? PILL_GAP : 0);
        }
        float gx = RIGHT - groupW;
        DeckGfx.box(gx, PILLS_GROUP_Y, groupW, PILLS_GROUP_H, DeckTheme.R_CATEGORY_GROUP, Grad.solid(DeckTheme.CHIP_BG), DeckTheme.LINE, 0);
        float x = gx + 5;
        boolean searching = DeckState.searching();
        for (int i = 0; i < cats.size(); i++) {
            DeckModules.Category c = cats.get(i);
            String id = "shell:pill:" + c.key();
            boolean active = !searching && c.key().equals(DeckState.category);
            boolean over = DeckHits.isTop(id);
            if (active) DeckFx.activePill(x, PILL_Y, pw[i], PILL_H, DeckTheme.R_PILL);
            DeckType.draw(Style.PILL, c.title(), x + PILL_PAD, PILL_CY, active || over ? DeckTheme.TEXT : DeckTheme.TEXT_2);
            DeckHits.add(id, x, PILL_Y, pw[i], PILL_H, Cursor.HAND, () -> pickCategory(c.key()));
            x += pw[i] + PILL_GAP;
        }
        return gx;
    }

    /** "Turn all off" / "Turn back on", left of the category pills, drawn like the Back pill. */
    private void allOffPill(float right) {
        String label = com.krovex.client.gui.kx.menu.ModulesPage.allOffLabel(this);
        float pw = DeckType.width(Style.PILL, label) + 2 * PILL_PAD, gx = right - RIGHT_GAP - pw - 10;
        DeckGfx.box(gx, PILLS_GROUP_Y, pw + 10, PILLS_GROUP_H, DeckTheme.R_CATEGORY_GROUP, Grad.solid(DeckTheme.CHIP_BG), DeckTheme.LINE, 0);
        boolean over = DeckHits.isTop("shell:alloff");
        DeckType.draw(Style.PILL, label, gx + 5 + PILL_PAD, PILL_CY, over ? DeckTheme.TEXT : DeckTheme.TEXT_2);
        DeckHits.add("shell:alloff", gx + 5, PILL_Y, pw, PILL_H, Cursor.HAND, () -> com.krovex.client.gui.kx.menu.ModulesPage.allOffPressed(this));
    }

    private void pickCategory(String key) {
        if (key.equals(DeckState.category) && !DeckState.searching()) return;
        DeckState.category = key;
        clearSearch();
        DeckState.listChanged();
        safe(DeckGrid::resetScroll);
    }

    /** "Back" on a hosted page: one pill in a group, drawn like an inactive category pill. */
    private void backPill() {
        float pw = DeckType.width(Style.PILL, "Back") + 2 * PILL_PAD;
        float groupW = 10 + pw;
        float gx = RIGHT - groupW;
        DeckGfx.box(gx, PILLS_GROUP_Y, groupW, PILLS_GROUP_H, DeckTheme.R_CATEGORY_GROUP, Grad.solid(DeckTheme.CHIP_BG), DeckTheme.LINE, 0);
        float x = gx + 5;
        boolean over = DeckHits.isTop("shell:back");
        DeckType.draw(Style.PILL, "Back", x + PILL_PAD, PILL_CY, over ? DeckTheme.TEXT : DeckTheme.TEXT_2);
        DeckHits.add("shell:back", x, PILL_Y, pw, PILL_H, Cursor.HAND, this::goBack);
    }

    // ------------------------------------------------------------------ 6.9 footer

    private static void footer(boolean moduleTip) {
        DeckGfx.rect(IN_X, FOOT_T, IN_R - IN_X, 1, DeckTheme.LINE);
        if (moduleTip) DeckType.draw(Style.FOOT, FOOT_NOTE, GRID_LEFT, FOOT_CY, DeckTheme.MUTED);
        DeckType.drawRight(Style.VALUE, "beta · v" + version(), RIGHT, FOOT_CY, DeckTheme.TEXT_2);
    }

    private static String version;

    static String version() {
        if (version == null) {
            String v = FabricLoader.getInstance().getModContainer("krovex-client")
                    .map(c -> c.getMetadata().getVersion().getFriendlyString()).orElse("");
            int plus = v.indexOf('+');
            version = plus >= 0 ? v.substring(0, plus) : v;
        }
        return version;
    }

    // ------------------------------------------------------------------ the K logo (30 x 28 slot)

    /** The Krovex K (one solid outline in a 30 x 28 box), the same as the launcher's DeckIcons.kShape and the app icon. */
    private static final double[][] K = {{2, 1}, {9, 1}, {7.5, 12}, {21, 1}, {29, 1}, {15.5, 13}, {26, 27}, {17.5, 27},
            {9.8, 16.8}, {8.4, 27}, {1.5, 27}};
    /** The same outline as a filled icon (24 x 24). */
    public static final String K_ICON = kIcon();

    private static String kIcon() {
        StringBuilder b = new StringBuilder();
        for (double[] p : K) b.append(b.isEmpty() ? 'M' : 'L').append(Math.round(p[0] * 80) / 100.0).append(' ').append(Math.round(p[1] * 80 + 80) / 100.0);
        return b.append('Z').toString();
    }

    private static final int K_FROM = 0xFFFFFFFF, K_TO = 0xFFC9CDE0;

    static int[] kLogo(int w, int h) {
        int[] out = new int[w * h];
        double k = Math.min(LOGO_W / 30.0, LOGO_H / 28.0), offX = (LOGO_W - 30 * k) / 2, offY = (LOGO_H - 28 * k) / 2;
        final int ss = 4;
        for (int py = 0; py < h; py++) {
            for (int px = 0; px < w; px++) {
                int hits = 0;
                for (int sy = 0; sy < ss; sy++) {
                    for (int sx = 0; sx < ss; sx++) {
                        double bx = (px + (sx + .5) / ss) / w * LOGO_W, by = (py + (sy + .5) / ss) / h * LOGO_H;
                        if (inside(K, (bx - offX) / k, (by - offY) / k)) hits++;
                    }
                }
                if (hits == 0) continue;
                double a = hits / (double) (ss * ss);
                double bx = (px + .5) / w * LOGO_W, by = (py + .5) / h * LOGO_H;
                double t = Math.max(0, Math.min(1, (bx + by) / (LOGO_W + LOGO_H)));
                int c = DeckTheme.lerp(K_FROM, K_TO, t);
                out[py * w + px] = (int) Math.round(a * 255) << 24 | (c & 0xFFFFFF);
            }
        }
        return out;
    }

    /** Even-odd test: is (x, y) inside the outline? */
    private static boolean inside(double[][] p, double x, double y) {
        boolean in = false;
        for (int i = 0, j = p.length - 1; i < p.length; j = i++) {
            double[] a = p[i], b = p[j];
            if (a[1] > y != b[1] > y && x < (b[0] - a[0]) * (y - a[1]) / (b[1] - a[1]) + a[0]) in = !in;
        }
        return in;
    }

    // ------------------------------------------------------------------ the menu key

    /** Short name of the bound menu key (PROMPT 6.6 names: "R-Shift" ...), "Not set" when unbound. */
    static String menuKeyShort() {
        KeyBinding b = KrovexClientMod.KROVEX_MENU_KEY;
        if (b == null || b.isUnbound()) return "Not set";
        String tk = b.getBoundKeyTranslationKey();
        String k = tk.startsWith("key.keyboard.") ? tk.substring("key.keyboard.".length()) : null;
        if (k != null) {
            switch (k) {
                case "left.shift": return "L-Shift";
                case "right.shift": return "R-Shift";
                case "left.control": return "L-Ctrl";
                case "right.control": return "R-Ctrl";
                case "left.alt": return "L-Alt";
                case "right.alt": return "R-Alt";
                case "space": return "Space";
                case "tab": return "Tab";
                case "caps.lock": return "Caps";
                case "enter": return "Enter";
                case "page.up": return "PgUp";
                case "page.down": return "PgDn";
                case "up": return "Up";
                case "down": return "Down";
                case "left": return "Left";
                case "right": return "Right";
                default: break;
            }
            if (k.length() == 1 && Character.isLetterOrDigit(k.charAt(0))) return k.toUpperCase(Locale.ROOT);
            if (k.matches("f\\d{1,2}")) return k.toUpperCase(Locale.ROOT);
            if (k.matches("keypad\\.\\d")) return "Num " + k.substring(7);
        }
        String chip = KxBind.menuChip();
        return chip == null || chip.isEmpty() ? "Not set" : chip;
    }

    private static boolean menuKeyDown() {
        KeyBinding b = KrovexClientMod.KROVEX_MENU_KEY;
        return b != null && b.isPressed();
    }

    // ------------------------------------------------------------------ closing

    /**
     * Every outside close goes through here (the menu key's tick handler calls close()): the menu key does not close
     * the menu while the search box is focused. Saves every store, then the BACK RULE (no close animation).
     */
    @Override
    public void close() {
        if ((DeckState.searchFocused || DeckMods.PAGE.equals(hosted) && DeckMods.typing()) && menuKeyDown()) return;
        closeMenu();
    }

    private void closeMenu() {
        if (closed) return;
        closed = true;
        safe(DeckGrid::cancelListening);
        DeckState.listeningId = null;
        DeckState.draggingId = null;
        DeckModules.saveAll();
        finishClose();
    }

    // ------------------------------------------------------------------ input (PROMPT 7, 8)

    private Page hostedPage() { return hosted == null ? null : pageFor(hosted); }

    @Override
    public boolean mouseClicked(Click click, boolean doubled) {
        if (Kx.confirmOpen()) { Kx.mousePressed(click.x(), click.y(), click.button()); return true; }
        String top = DeckHits.top();
        if (DeckConfigs.PAGE.equals(hosted)) {
            if (click.button() == 0) {
                DeckState.searchFocused = "shell:search".equals(top);
                DeckConfigs.pressed(top);
                safeBool(DeckHits::press);
            }
            return true;
        }
        if (DeckPackMaker.PAGE.equals(hosted)) {
            if (click.button() == 0) {
                DeckState.mouseDown = true;
                DeckState.searchFocused = "shell:search".equals(top);
                DeckPackMaker.pressed(top);
                safeBool(DeckHits::press);
            }
            return true;
        }
        if (DeckMods.PAGE.equals(hosted)) {
            if (click.button() == 0) {
                DeckState.searchFocused = "shell:search".equals(top);
                DeckMods.pressed(top);
                safeBool(DeckHits::press);
            }
            return true;
        }
        Page hp = hostedPage();
        if (hp != null && hp.modal()) { Kx.mousePressed(click.x(), click.y(), click.button()); return true; }
        if (click.button() == 0) {
            DeckState.mouseDown = true;
            // clicking anywhere else unfocuses the search; anything that is not a grid control cancels key listening
            DeckState.searchFocused = "shell:search".equals(top);
            if (DeckState.listeningId != null && (top == null || top.startsWith("shell:") || top.startsWith("aside:")))
                safe(DeckGrid::cancelListening);
            // the aside's real preview is Kx (e.g. the "Preview in game" button of shield / totem): give it the click
            if (hp == null && DeckAside.overKxPreview(DeckGfx.mouseX(), DeckGfx.mouseY()))
                Kx.mousePressed(click.x(), click.y(), click.button());
            if (safeBool(DeckHits::press)) return true;
        } else if (top != null && hp == null) {
            return true;               // only the left button does anything on the deck
        }
        if (hp != null) Kx.mousePressed(click.x(), click.y(), click.button());
        return true;
    }

    @Override
    public boolean mouseReleased(Click click) {
        if (click.button() == 0) {
            DeckState.mouseDown = false;
            safe(DeckGrid::mouseReleased);
            DeckMods.released();
        }
        Kx.mouseReleased(click.x(), click.y(), click.button());
        return true;
    }

    @Override
    public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        if (!Kx.confirmOpen() && overSidebar(DeckGfx.mouseX(), DeckGfx.mouseY())) {
            if (sideMaxScroll > 0)
                SIDE_SCROLL.target = Math.max(0, Math.min(sideMaxScroll, SIDE_SCROLL.target - (float) vertical * 48));
            return true;
        }
        if (!Kx.confirmOpen() && hosted == null) {
            float mx = DeckGfx.mouseX(), my = DeckGfx.mouseY();
            if (mx >= GRID_X0 && mx < GRID_X1 && my >= BODY_T && my < FOOT_T) {
                safe(() -> DeckGrid.wheel((float) vertical));
                return true;
            }
            return true;
        }
        if (!Kx.confirmOpen() && DeckConfigs.PAGE.equals(hosted)) {
            DeckConfigs.wheel((float) vertical);
            return true;
        }
        if (!Kx.confirmOpen() && DeckPackMaker.PAGE.equals(hosted)) {
            DeckPackMaker.wheel((float) vertical);
            return true;
        }
        if (!Kx.confirmOpen() && DeckMods.PAGE.equals(hosted)) {
            DeckMods.wheel((float) vertical);
            return true;
        }
        Kx.scrolled(vertical);
        return true;
    }

    @Override
    public boolean keyPressed(KeyInput input) {
        if (Kx.confirmOpen()) return super.keyPressed(input);
        int key = input.key();
        if (DeckConfigs.PAGE.equals(hosted) && !DeckState.searchFocused && DeckConfigs.key(key, input.modifiers())) {
            swallowChar = false;
            return true;
        }
        if (DeckPackMaker.PAGE.equals(hosted) && !DeckState.searchFocused && DeckPackMaker.key(key, input.modifiers())) {
            swallowChar = false;
            return true;
        }
        if (DeckMods.PAGE.equals(hosted) && !DeckState.searchFocused && DeckMods.key(input)) {
            swallowChar = false;
            return true;
        }
        if (DeckState.listeningId != null && safeBool(() -> DeckGrid.keyPressed(key))) {
            swallowChar = true;
            return true;
        }
        boolean deckTyping = hosted == null || DeckState.searchFocused;
        if (!deckTyping) return super.keyPressed(input);     // hosted page: Kx gets it (Esc -> onEscape below)
        if (key == 256) {                                     // Esc
            if (DeckState.searching()) {
                clearSearch();
                safe(DeckGrid::resetScroll);
                return true;
            }
            if (hosted != null) {                             // search box focused over a hosted page
                DeckState.searchFocused = false;
                return super.keyPressed(input);
            }
            closeMenu();
            return true;
        }
        if (key == 259) {                                     // Backspace: also when unfocused
            String q = DeckState.query;
            if (!q.isEmpty()) {
                boolean ctrl = (input.modifiers() & 2) != 0;
                DeckState.query = ctrl ? "" : q.substring(0, q.length() - 1);
                safe(DeckGrid::resetScroll);
            }
            return true;
        }
        if (hosted != null) return super.keyPressed(input);
        return true;
    }

    /** Escape on a hosted page with nothing focused: the page's own sub-view, then Back, then a search, then close. */
    @Override
    protected boolean onEscape() {
        Page hp = hostedPage();
        if (hp != null) {
            if (hosted.equals(DeckState.TAB_MODULES)) {
                if (hp.modal()) return hp.escape();
                goBack();
                return true;
            }
            if (hp.escape()) return true;
            if (backTo != null) { goBack(); return true; }
        }
        if (DeckState.searching()) { clearSearch(); return true; }
        return false;
    }

    @Override
    public boolean charTyped(CharInput input) {
        if (Kx.confirmOpen()) return super.charTyped(input);
        if (swallowChar) { swallowChar = false; return true; }
        if (DeckConfigs.PAGE.equals(hosted) && !DeckState.searchFocused && DeckConfigs.busy()) {
            if (input.isValidChar()) DeckConfigs.type(input.asString());
            return true;
        }
        if (DeckPackMaker.PAGE.equals(hosted) && !DeckState.searchFocused && DeckPackMaker.busy()) {
            if (input.isValidChar()) DeckPackMaker.type(input.asString());
            return true;
        }
        if (DeckMods.PAGE.equals(hosted) && !DeckState.searchFocused) {      // typing searches the mods
            if (input.isValidChar()) DeckMods.type(input.asString());
            return true;
        }
        if (DeckState.listeningId != null) return true;           // typed characters never reach the search while listening
        boolean deckTyping = hosted == null || DeckState.searchFocused;
        if (!deckTyping) return super.charTyped(input);
        if (!input.isValidChar()) return true;
        String s = input.asString();
        if (s.isEmpty()) return true;
        String q = DeckState.query;
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (Character.isISOControl(ch)) continue;
            if (q.length() >= SEARCH_MAX) break;
            if (q.isEmpty() && ch == ' ') continue;
            q += ch;
        }
        if (q.equals(DeckState.query)) return true;
        if (hosted != null || !DeckState.tab.equals(DeckState.TAB_MODULES)) setTab(DeckState.TAB_MODULES, true);
        DeckState.query = q;
        DeckState.searchFocused = true;
        safe(DeckGrid::resetScroll);
        return true;
    }

    // ------------------------------------------------------------------ helpers

    /** Runs a grid / aside call; a failure is logged once instead of taking the game down. */
    /**
     * A navigation target. "Settings/Pause" names a Settings category; the retired "Menus" page resolves to Settings on
     * its Menu category.
     */
    private record Target(String page, String settingsTab) {
        static Target of(String name) {
            String page = name;
            String tab = null;
            int sep = name.indexOf(DeckModules.SUB_PAGE);
            if (sep >= 0) {
                page = name.substring(0, sep);
                tab = name.substring(sep + 1);
            }
            if (page.equals(MENUS_PAGE)) {
                page = SETTINGS_PAGE;
                tab = MENU_SETTINGS_TAB;
            }
            return new Target(page, SETTINGS_PAGE.equals(page) && tab != null && !tab.isEmpty() ? tab : null);
        }
    }

    static void safe(Runnable r) {
        try {
            r.run();
        } catch (RuntimeException e) {
            if (!warned) { warned = true; LOG.warn("Krovex menu part failed", e); }
        }
    }

    private static boolean safeBool(java.util.function.BooleanSupplier r) {
        try {
            return r.getAsBoolean();
        } catch (RuntimeException e) {
            if (!warned) { warned = true; LOG.warn("Krovex menu part failed", e); }
            return false;
        }
    }
}
