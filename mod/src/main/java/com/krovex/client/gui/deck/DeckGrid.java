package com.krovex.client.gui.deck;

import com.krovex.client.gui.deck.DeckGfx.Grad;
import com.krovex.client.gui.deck.DeckHits.Cursor;
import com.krovex.client.gui.deck.DeckType.Style;
import com.krovex.client.gui.kx.menu.ModulesPage;
import org.lwjgl.glfw.GLFW;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The card grid of the new menu (PROMPT 6.3 - 6.6, 9.2 - 9.4). CONTRACT FILE: the grid agent fills in the bodies; the shell
 * calls these between DeckGfx.begin and DeckGfx.end. Signatures are fixed; methods may be added.
 *
 * <p>Hit ids (stable between frames): {@code card:<id>} (the closed card, or the left 249 px of the open card),
 * {@code sw:<id>} (its switch), {@code star:<id>} (its favourite star), {@code panel:<id>} (the settings panel background of the open card),
 * {@code set:<id>:<i>} (setting i: slider, bool switch, action button), {@code set:<id>:<i>:<j>} (enum pill / swatch j),
 * {@code set:<id>:key} (the keybind button). Every id starting with {@code set:} is a setting control
 * ({@link #isSettingControl}). Page cards ({@code Mod.page() != null}) have ids {@code card:page:<name>} and nothing else.
 */
public final class DeckGrid {
    private DeckGrid() {}

    // ------------------------------------------------------------------ layout constants (PROMPT 5.1 / 6.3)

    static final float CLIP_X = 81f, CLIP_Y = 210.37f, CLIP_W = 899f - 81f, CLIP_H = 706.82f - 210.37f;
    static final float FIRST_TOP = 228.37f;
    static final float COL_W = DeckGridLayout.COL_W;
    static final float GRID_W = DeckGridLayout.GRID_W;
    /** Closed description width: 248.667 - 2 - 36. Open: 212. */
    static final float DESC_W_CLOSED = COL_W - 38f, DESC_W_OPEN = 212f;
    static final float OPEN_LEFT = 249f;
    static final float SET_X = 272f, SET_COL_GAP = 24f, SET_ROW_GAP = 14f;

    // fills depend on the look (normal / strong glass): DeckFx.cardFill(), tileFill(), settingsFill(), gridFade()
    private static final String EMPTY_NOTE = "No modules match that search.";

    // ------------------------------------------------------------------ per-card cache

    /** Everything about one card that does not change between frames (wrapped lines, heights, ids, cell layout). */
    private static final class Card {
        final DeckModules.Mod mod;
        final String hitCard, hitSw, hitStar, hitPanel, setPrefix;
        final String sHover, sBorder, sTiltX, sTiltY, sKnob;
        final List<String> linesClosed, linesOpen;
        final float hClosed, hOpen;
        final DeckControls.Ids ids;
        final int cells;
        final boolean keyCell;
        final int[] cellCol;
        final float[] cellY;
        final float gridH;
        final Runnable press, swPress, starPress, panelPress;
        /** Width of the cost label: the star sits left of it. */
        final float costW;
        String nameShown;
        float nameW = -1, nameMax = -1;
        float gx = .5f, gy = .5f;

        Card(DeckModules.Mod m) {
            mod = m;
            String id = m.id();
            hitCard = "card:" + id;
            hitSw = "sw:" + id;
            hitStar = "star:" + id;
            hitPanel = "panel:" + id;
            setPrefix = "set:" + id + ":";
            sHover = "card:" + id + ":hover";
            sBorder = "card:" + id + ":border";
            sTiltX = "card:" + id + ":tiltX";
            sTiltY = "card:" + id + ":tiltY";
            sKnob = "card:" + id + ":knob";
            String desc = m.description() == null ? "" : m.description();
            linesClosed = List.copyOf(DeckType.wrap(Style.DESC, desc, DESC_W_CLOSED));
            linesOpen = List.copyOf(DeckType.wrap(Style.DESC, desc, DESC_W_OPEN));
            hClosed = DeckGridLayout.closedHeight(Math.max(1, linesClosed.size()));
            boolean page = m.page() != null;
            List<DeckModules.Setting> settings = page || m.settings() == null ? List.of() : m.settings();
            ids = new DeckControls.Ids(id, settings);
            keyCell = !page && DeckModules.hasKey(id);
            cells = settings.size() + (keyCell ? 1 : 0);
            cellCol = new int[cells];
            cellY = new float[cells];
            float acc = 0;
            int rows = (cells + 1) / 2;
            for (int r = 0; r < rows; r++) {
                float rowH = 0;
                for (int c = 0; c < 2; c++) {
                    int k = r * 2 + c;
                    if (k >= cells) break;
                    cellCol[k] = c;
                    cellY[k] = acc;
                    float h = k < settings.size() ? DeckControls.cellHeight(settings.get(k)) : DeckControls.keybindCellHeight();
                    rowH = Math.max(rowH, h);
                }
                acc += rowH + SET_ROW_GAP;
            }
            gridH = rows == 0 ? 0 : acc - SET_ROW_GAP;
            hOpen = DeckGridLayout.openHeight(Math.max(1, linesOpen.size()), gridH);
            press = () -> {
                DeckState.listeningId = null;
                if (mod.page() != null) {
                    DeckState.openPage.accept(mod.page());
                    return;
                }
                DeckState.openId = mod.id().equals(DeckState.openId) ? null : mod.id();
            };
            swPress = () -> {
                DeckState.listeningId = null;
                DeckModules.setEnabled(mod.id(), !DeckModules.enabled(mod.id()));
            };
            starPress = () -> {
                DeckState.listeningId = null;
                DeckModules.toggleFavourite(mod);
            };
            costW = m.cost() == null ? 0 : DeckType.width(Style.COST, m.cost().name()) + 8;
            panelPress = () -> DeckState.listeningId = null;
        }

        boolean owns(String hitId) {
            return hitId != null && (hitId.equals(hitCard) || hitId.equals(hitSw) || hitId.equals(hitStar) || hitId.equals(hitPanel) || hitId.startsWith(setPrefix));
        }

        /** Name, shortened with an ellipsis only when it would run past the description width (minus the lock). */
        String name(float maxW) {
            if (maxW != nameMax) {
                nameMax = maxW;
                nameShown = DeckControls.ellipsize(Style.NAME, mod.name() == null ? "" : mod.name(), maxW);
                nameW = DeckType.width(Style.NAME, nameShown);
            }
            return nameShown;
        }
    }

    private static final Map<String, Card> CARDS = new HashMap<>();

    private static Card card(DeckModules.Mod m) {
        Card c = CARDS.get(m.id());
        if (c == null || c.mod != m) {
            if (CARDS.size() > 600) CARDS.clear();
            c = new Card(m);
            CARDS.put(m.id(), c);
        }
        return c;
    }

    // ------------------------------------------------------------------ scroll

    private static final DeckAnim.Smooth SCROLL = new DeckAnim.Smooth(0);
    private static float maxScroll;

    // ------------------------------------------------------------------ reusable per-frame buffers

    private static DeckGridLayout.Result placed = new DeckGridLayout.Result();
    private static int[] spans = new int[64];
    private static float[] heights = new float[64];
    private static Card[] frameCards = new Card[64];

    // ------------------------------------------------------------------ contract

    /** Draws the grid for these cards (DeckModules.visible() or morePages()): clip, cards, bottom fade, empty note; registers DeckHits. */
    public static void draw(List<DeckModules.Mod> cards) {
        int n = cards == null ? 0 : cards.size();
        if (spans.length < n) {
            int c = Math.max(n, spans.length * 2);
            spans = new int[c]; heights = new float[c]; frameCards = new Card[c];
        }
        String open = DeckState.openId;
        for (int i = 0; i < n; i++) {
            Card c = card(cards.get(i));
            frameCards[i] = c;
            boolean isOpen = c.mod.page() == null && c.mod.id().equals(open);
            spans[i] = isOpen ? 3 : 1;
            heights[i] = isOpen ? c.hOpen : c.hClosed;
        }
        placed = DeckGridLayout.place(n, spans, heights, placed);
        maxScroll = DeckGridLayout.maxScroll(placed.contentH);
        SCROLL.target = clamp(SCROLL.target, 0, maxScroll);
        float scroll = SCROLL.step(450);
        float top = FIRST_TOP - scroll;

        String topId = DeckHits.top();
        DeckGfx.clip(CLIP_X, CLIP_Y, CLIP_W, CLIP_H);
        DeckHits.pushClip(CLIP_X, CLIP_Y, CLIP_W, CLIP_H);
        try {
            for (int i = 0; i < n; i++) {
                float x = placed.x[i];
                float y = top + placed.y[i];
                float w = spans[i] == 3 ? GRID_W : COL_W;
                float h = placed.rowH[placed.row[i]];
                drawCard(frameCards[i], i, x, y, w, h, spans[i] == 3, topId);
            }
            DeckGfx.rectGrad(CLIP_X, 678.82f, CLIP_W, 28, DeckFx.gridFade());
            if (n == 0 && DeckState.searching()) DeckType.drawBaseline(Style.NOTE, EMPTY_NOTE, 109, top + 38, DeckTheme.MUTED);
        } finally {
            DeckHits.popClip();
            DeckGfx.unclip();
        }
        // while a slider is dragged it keeps the pointing hand everywhere (PROMPT 7), even outside the grid
        String drag = DeckState.draggingId;
        if (drag != null) {
            int hash = drag.lastIndexOf('#');
            if (hash > 0) {
                float[] win = DeckGfx.window();
                DeckHits.add("set:" + drag.substring(0, hash) + ":" + drag.substring(hash + 1),
                        win[0] - 10000, win[1] - 10000, win[2] + 20000, win[3] + 20000, Cursor.HAND, null);
            }
        }
        for (int i = 0; i < n; i++) frameCards[i] = null;
    }

    private static float clamp(float v, float lo, float hi) { return v < lo ? lo : v > hi ? hi : v; }

    private static void drawCard(Card c, int index, float x, float y, float w, float h, boolean open, String topId) {
        // rise (PROMPT 9.3), card index in placement order
        float delay = DeckState.changedAtMs == 0 ? 300 + index * 70f
                : (DeckState.changedAtMs - DeckState.openedAtMs) + index * 45f;
        float rise = DeckAnim.rise(delay);
        DeckModules.Mod m = c.mod;
        boolean page = m.page() != null;

        // smooth values always advance (also for cards scrolled out of view), so nothing jumps when they come back
        boolean listening = DeckState.listeningId != null, dragging = DeckState.draggingId != null;
        boolean hovered = !listening && !dragging && c.owns(topId);
        DeckGfx.pushOffset(0, 18 * (1 - rise));
        if (hovered) {
            float mx = DeckGfx.mouseX() - DeckGfx.offsetX(), my = DeckGfx.mouseY() - DeckGfx.offsetY();
            c.gx = clamp((mx - x) / w, 0, 1);
            c.gy = clamp((my - y) / h, 0, 1);
        }
        float hover = DeckAnim.smooth(c.sHover, 0).to(hovered ? 1 : 0, 400);
        float border = DeckAnim.smooth(c.sBorder, open ? 1 : 0).to(hovered || open ? 1 : 0, 300);
        DeckAnim.Smooth tx = DeckAnim.smooth(c.sTiltX, 0), ty = DeckAnim.smooth(c.sTiltY, 0);
        float rotX, rotY;
        if (open) {
            tx.snap(0);
            ty.snap(0);
            rotX = rotY = 0;
        } else {
            float dur = hovered ? 450 : 600;
            rotX = tx.to(hovered ? (.5f - c.gy) * 8f : 0, dur);
            rotY = ty.to(hovered ? (c.gx - .5f) * 8f : 0, dur);
        }
        boolean on = !page && DeckModules.enabled(m.id());
        float knob = page ? 0 : DeckAnim.smooth(c.sKnob, on ? 1 : 0).to(on ? 1 : 0, 350);

        // cull (with room for the shadows and the rise offset); hit rects outside the clip would never count anyway
        if (y + h + 120 < CLIP_Y || y - 120 > CLIP_Y + CLIP_H) {
            DeckGfx.popOffset();
            return;
        }

        DeckGfx.pushAlpha(rise);
        try {
            DeckTheme.Palette p = DeckTheme.palette();
            float r = DeckTheme.R_CARD;
            // 1. shadows (not tilted)
            float restA = .45f * (1 - hover);
            if (restA > 0) DeckGfx.shadow(x, y, w, h, r, 0, 20, 50, DeckTheme.a(DeckTheme.INK, restA));
            if (hover > 0) {
                DeckGfx.shadow(x, y, w, h, r, 0, 30, 70, DeckTheme.a(DeckTheme.INK, .60f * hover));
                DeckGfx.shadow(x, y, w, h, r, 0, 0, 50, DeckTheme.a(p.cardGlow(), .08f * hover));
            }
            // 2. tilt (closed cards only)
            DeckGfx.beginTilt(x + w / 2f, y + h / 2f, rotX, rotY);
            try {
                // 3. box
                DeckGfx.box(x, y, w, h, r, DeckFx.cardFill(), DeckTheme.LINE, DeckTheme.CARD_INSET);
                if (DeckTheme.nightfall() && knob > 0) DeckGfx.ring(x, y, w, h, r, DeckTheme.a(p.accent(), .42f * knob));   // on = violet edge
                // 4. hover ring
                if (border > 0) DeckGfx.ring(x, y, w, h, r, DeckTheme.a(p.hoverBorder(), (open ? .32f : .28f) * border));
                // 5. glare + edge light (PROMPT 9.4)
                if (hover >= .003f) glareAndEdge(c, p, x, y, w, h, hover);
                // 6. contents
                contents(c, x, y, w, h, open, page, knob, open ? 1 : hover, c.hitStar.equals(topId));
            } finally {
                DeckGfx.endTilt();
            }
            // hit rects (flat, never tilted)
            float hitW = open ? OPEN_LEFT : w;
            DeckHits.add(c.hitCard, x, y, hitW, h, Cursor.HAND, c.press);
            if (!page) {
                float swX = open ? x + 191 : x + w - 59;
                DeckHits.add(c.hitSw, swX, y + 23, 40, 24, Cursor.HAND, c.swPress);
                DeckHits.add(c.hitStar, starX(c, swX) - 6, y + 21, STAR_SIZE + 12, 28, Cursor.HAND, c.starPress);
            }
            if (open) settings(c, x, y, w, h);
        } finally {
            DeckGfx.popAlpha();
            DeckGfx.popOffset();
        }
    }

    private static final float STAR_SIZE = 16;

    /** Left edge of the favourite star: left of the switch and its cost label. */
    private static float starX(Card c, float swX) { return swX - 10 - c.costW - STAR_SIZE; }

    private static void glareAndEdge(Card c, DeckTheme.Palette p, float x, float y, float w, float h, float hover) {
        final float px = c.gx * w, py = c.gy * h, hv = hover;
        final int glare = p.glare();
        DeckGfx.meshFill(x, y, w, h, DeckTheme.R_CARD, 14, 9, (vx, vy) -> {
            float d = (float) Math.hypot(vx - px, vy - py) / 420f;
            float al;
            if (d < .35f) al = .10f + (.04f - .10f) * (d / .35f);
            else if (d < .65f) al = .04f * (1 - (d - .35f) / .30f);
            else return 0;
            return DeckTheme.a(glare, al * hv);
        });
        final int inner = 0xFF000000 | p.edgeInner(), outer = 0xFF000000 | p.edgeOuter();
        DeckGfx.meshRing(x, y, w, h, DeckTheme.R_CARD, 18, 12, (vx, vy) -> {
            float d = (float) Math.hypot(vx - px, vy - py) / 260f;
            if (d < .4f) {
                float t = d / .4f;
                return DeckTheme.a(DeckTheme.lerp(inner, outer, t), (.85f + (.25f - .85f) * t) * hv);
            }
            if (d < .7f) return DeckTheme.a(outer, .25f * (1 - (d - .4f) / .3f) * hv);
            return 0;
        });
    }

    /** Card contents (PROMPT 6.4); for an open card the left part (6.6). */
    private static void contents(Card c, float x, float y, float w, float h, boolean open, boolean page, float knob, float outline, boolean overStar) {
        DeckModules.Mod m = c.mod;
        // icon tile + icon
        if (DeckFx.strong()) DeckGfx.shadow(x + 19, y + 17, 36, 36, DeckTheme.R_ICON_TILE, 0, 6, 16, DeckTheme.tint(0x667C3AED));
        DeckGfx.box(x + 19, y + 17, 36, 36, DeckTheme.R_ICON_TILE, DeckFx.tileFill(), DeckTheme.LINE_2, 0);
        if (DeckFx.strong()) DeckFx.gloss(x + 19, y + 17, 36, 36, DeckTheme.R_ICON_TILE);
        DeckGfx.icon(m.icon() != null ? m.icon() : m.category() != null ? m.category().icon() : null,
                x + 28.5f, y + 26.5f, 17, 1.8f, DeckTheme.nightfall() ? DeckTheme.TEXT_2 : 0xFFFFFFFF);
        // switch + cost
        if (!page) {
            float swX = open ? x + 191 : x + w - 59;
            DeckControls.toggle(swX, y + 23, knob);
            if (m.cost() != null) DeckType.drawRight(Style.COST, m.cost().name(), swX - 10, y + 35, DeckTheme.cost(m.cost().name()));
            // favourite star: filled when it is one, otherwise a quiet outline while the card is pointed at (or open)
            float sx = starX(c, swX), sy = y + 35 - STAR_SIZE / 2;
            if (DeckModules.favourite(m.id())) {
                int col = overStar ? DeckTheme.TEXT : DeckTheme.palette().accentArgb();
                DeckGfx.iconFilled(ModulesPage.STAR, sx, sy, STAR_SIZE, col);
                DeckGfx.icon(ModulesPage.STAR, sx, sy, STAR_SIZE, 1.8f, col);
            } else if (outline > 0) {
                DeckGfx.icon(ModulesPage.STAR, sx, sy, STAR_SIZE, 1.8f, DeckTheme.a(overStar ? DeckTheme.TEXT : DeckTheme.MUTED, outline));
            }
        }
        // name (+ lock)
        float descW = open ? DESC_W_OPEN : DESC_W_CLOSED;
        String name = c.name(m.restricted() ? descW - 19 : descW);
        DeckType.draw(Style.NAME, name, x + 19, y + 75.075f, DeckTheme.TEXT);
        if (m.restricted()) {
            DeckGfx.icon(DeckIcons.LOCK, x + 19 + c.nameW + 7, y + 69.075f, 12, 2.2f, DeckTheme.palette().accentArgb());
        }
        // description
        List<String> lines = open ? c.linesOpen : c.linesClosed;
        for (int i = 0; i < lines.size(); i++) {
            DeckType.draw(Style.DESC, lines.get(i), x + 19, y + 98.9f + 19.5f * i, DeckTheme.MUTED);
        }
    }

    /** Settings panel and the settings grid of the open card (PROMPT 6.6). */
    private static void settings(Card c, float x, float y, float w, float h) {
        float px = x + OPEN_LEFT;
        DeckGfx.box(px, y + 1, w - 250, h - 2, DeckTheme.R_SETTINGS, DeckGfx.Square.LEFT, DeckFx.settingsFill(), 0, 0);
        DeckGfx.rect(px, y + 1, 1, h - 2, DeckTheme.LINE);
        DeckHits.add(c.hitPanel, px, y, w - OPEN_LEFT, h, Cursor.ARROW, c.panelPress);
        float gridTop = y + 1 + (h - 2 - c.gridH) / 2f;
        List<DeckModules.Setting> settings = c.mod.settings();
        int nSet = c.cells - (c.keyCell ? 1 : 0);
        for (int k = 0; k < c.cells; k++) {
            float cx = x + SET_X + c.cellCol[k] * (DeckControls.CW + SET_COL_GAP);
            float cy = gridTop + c.cellY[k];
            if (k < nSet) DeckControls.drawCell(c.ids, k, settings.get(k), cx, cy);
            else DeckControls.drawKeybindCell(c.ids, cx, cy);
        }
    }

    /** Mouse wheel over the grid clip rect on a grid tab: notches (+ = up). */
    public static void wheel(float notches) {
        float mx = DeckGfx.mouseX(), my = DeckGfx.mouseY();
        if (mx < CLIP_X || my < CLIP_Y || mx >= CLIP_X + CLIP_W || my >= CLIP_Y + CLIP_H) return;
        SCROLL.target = clamp(SCROLL.target - notches * 60f, 0, maxScroll);
    }

    /** Snap the scroll to 0 (category / tab change, typing a search). */
    public static void resetScroll() {
        SCROLL.snap(0);
    }

    /** A key went down. True when the grid used it (keybind listening: Esc cancels, Backspace / Delete unbind, any other key binds). */
    public static boolean keyPressed(int glfwKey) {
        String id = DeckState.listeningId;
        if (id == null) return false;
        if (glfwKey == GLFW.GLFW_KEY_UNKNOWN) return true;   // a key GLFW cannot name: keep listening
        DeckState.listeningId = null;
        if (glfwKey == GLFW.GLFW_KEY_ESCAPE) return true;
        if (glfwKey == GLFW.GLFW_KEY_BACKSPACE || glfwKey == GLFW.GLFW_KEY_DELETE) DeckModules.bindKey(id, -1);
        else DeckModules.bindKey(id, glfwKey);
        return true;
    }

    /** Left button released (ends a slider drag). */
    public static void mouseReleased() {
        DeckState.draggingId = null;
    }

    /**
     * A press landed on something that is not a setting control: cancel keybind listening. Safe to call for every press:
     * when the press is on a setting control (hit id starting with "set:") it does nothing, so the keybind button's own
     * click can toggle listening off.
     */
    public static void cancelListening() {
        if (DeckState.listeningId == null) return;
        if (isSettingControl(DeckHits.top())) return;
        DeckState.listeningId = null;
    }

    /** True for hit ids of setting controls (slider, switch, pill, swatch, action button, keybind button). */
    public static boolean isSettingControl(String hitId) {
        return hitId != null && hitId.startsWith("set:");
    }

    /** Current eased scroll (design px), for the shell if it needs it. */
    public static float scroll() { return SCROLL.value; }
}
