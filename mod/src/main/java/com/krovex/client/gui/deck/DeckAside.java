package com.krovex.client.gui.deck;

import com.krovex.client.gui.deck.DeckGfx.Grad;
import com.krovex.client.gui.deck.DeckHits.Cursor;
import com.krovex.client.gui.deck.DeckType.Style;
import net.minecraft.client.MinecraftClient;

import java.util.List;

/**
 * The "live preview" aside right of the card grid (design/deck/PROMPT.md 6.7, 13): preview box with the sword scene,
 * live chip, title, description, optional warning, stats and the Save button. Drawn by the shell between
 * DeckGfx.begin and DeckGfx.end; all numbers are design px.
 */
public final class DeckAside {
    private DeckAside() {}

    // ------------------------------------------------------------------ geometry (6.7)
    static final float X = 903, W = 272, RIGHT = 1175;
    static final float TOP = 230.37f, BOTTOM = 686.82f, COLUMN_H = 456.45f;
    static final float FLEX_GAP = 16;
    static final float BOX_H = 212, BTN_H = 40, BTN_MIN_H = 19;
    static final float TITLE_LINE = 20.6f, TITLE_GAP = 6, DESC_LINE = 20.15f;
    static final float WARN_TOP_GAP = 10, WARN_LINE = 18, WARN_X = 917, WARN_WRAP = 258;
    static final float STAT_ROW = 15.18f, STAT_GAP = 9;
    static final float SHADE_H = 75, GROUND_H = 46, GROUND_TOP_H = 2;
    static final float GLOW_D = 200;
    /** Size of the large icon shown when a module has no real preview. */
    static final float ICON = 64;
    static final float CHIP_DX = 10, CHIP_DY = 9, CHIP_H = 23.2f;

    static final String CHIP_TEXT = "Live preview";
    static final String WARNING = "Many servers ban this. Only turn it on where it's allowed.";
    static final String S_SLIDERS = " Move the sliders and watch it change.";
    static final String S_NO_SLIDERS = " Set a key to toggle it in game.";
    static final String S_CLOSED = " Click its card to tune it.";
    static final String S_PAGE = " Click its card to open it.";

    public static void draw() {
        kxPreviewId = null;
        chipX = Float.NaN;
        List<DeckModules.Mod> cards = DeckState.tab.equals(DeckMenuScreen.TAB_MORE) ? DeckModules.morePages() : DeckModules.visible();
        DeckModules.Mod m = shown(cards);
        boolean open = m != null && m.page() == null && m.id().equals(DeckState.openId);

        // ---- text block sizes (flex-shrink rule)
        String body = m == null ? "" : description(m, open);
        List<String> desc = DeckType.wrap(Style.DESC, body, W);
        boolean warn = m != null && m.restricted();
        List<String> warnLines = warn ? DeckType.wrap(Style.WARN_TEXT, WARNING, WARN_WRAP) : List.of();
        float textH = TITLE_LINE + TITLE_GAP + DESC_LINE * desc.size() + (warn ? WARN_TOP_GAP + WARN_LINE * warnLines.size() : 0);
        String[][] stats = stats();
        int n = stats.length;
        float statsH = n * STAT_ROW + (n - 1) * STAT_GAP;
        float overflow = Math.max(0, BOX_H + FLEX_GAP + textH + FLEX_GAP + FLEX_GAP + statsH + FLEX_GAP + BTN_H - COLUMN_H);
        float boxH = Math.max(0, BOX_H - overflow * BOX_H / (BOX_H + BTN_H));
        float btnH = Math.max(BTN_MIN_H, BTN_H - overflow * BTN_H / (BOX_H + BTN_H));
        if (m == null || m.page() != null || !safeHasReal(m.id())) boxH = 0;      // no preview: name and description only
        float btnY = BOTTOM - btnH;
        float statsTop = btnY - FLEX_GAP - statsH;

        // ---- preview box
        if (boxH > 0) preview(m, boxH);

        // ---- text block
        float ty = TOP + boxH + FLEX_GAP;
        if (m != null) {
            DeckType.draw(Style.PV_TITLE, m.name(), X, ty + TITLE_LINE / 2, DeckTheme.TEXT);
            float firstCy = ty + TITLE_LINE + TITLE_GAP + DESC_LINE / 2;
            for (int i = 0; i < desc.size(); i++) DeckType.draw(Style.DESC, desc.get(i), X, firstCy + DESC_LINE * i, DeckTheme.TEXT_2);
            if (warn) {
                float ly = ty + TITLE_LINE + TITLE_GAP + DESC_LINE * desc.size() + WARN_TOP_GAP;
                DeckGfx.glow(X + 3, ly + 8, 14, DeckTheme.a(DeckTheme.WARN, .50));
                DeckGfx.box(X, ly + 5, 6, 6, DeckTheme.R_DOT, Grad.solid(DeckTheme.WARN), 0, 0);
                for (int i = 0; i < warnLines.size(); i++) DeckType.draw(Style.WARN_TEXT, warnLines.get(i), WARN_X, ly + 9 + WARN_LINE * i, DeckTheme.WARN);
            }
        }

        // ---- stats
        for (int i = 0; i < n; i++) {
            float cy = statsTop + i * (STAT_ROW + STAT_GAP) + STAT_ROW / 2;
            DeckType.draw(Style.LABEL, stats[i][0], X, cy, DeckTheme.MUTED);
            DeckType.drawRight(Style.VALUE, stats[i][1], RIGHT, cy, DeckTheme.TEXT_2);
        }

        // ---- Save button
        saveButton(btnY, btnH);
    }

    /** The open card; else the first visible card; else the first module overall. */
    static DeckModules.Mod shown(List<DeckModules.Mod> cards) {
        if (DeckState.openId != null) for (DeckModules.Mod c : cards) if (c.page() == null && c.id().equals(DeckState.openId)) return c;
        // standard order: a starred card must not start its scene by itself (by id: a search that matches a setting lists copies)
        for (DeckModules.Mod c : DeckModules.all()) for (DeckModules.Mod k : cards) if (k.page() == null && k.id().equals(c.id())) return k;
        if (!cards.isEmpty()) return cards.get(0);
        List<DeckModules.Mod> all = DeckModules.all();
        return all.isEmpty() ? null : all.get(0);
    }

    static String description(DeckModules.Mod m, boolean open) {
        String sentence;
        if (m.page() != null) sentence = S_PAGE;
        else if (!open) sentence = S_CLOSED;
        else sentence = hasSlider(m) ? (safeHasReal(m.id()) ? S_SLIDERS : "") : S_NO_SLIDERS;
        String d = m.description() == null ? "" : m.description().trim();
        if (d.isEmpty()) return sentence.trim();
        char last = d.charAt(d.length() - 1);
        if (Character.isLetterOrDigit(last)) d += ".";       // Krovex descriptions are not always full sentences
        return d + sentence;
    }

    private static boolean hasSlider(DeckModules.Mod m) {
        for (DeckModules.Setting s : m.settings()) if (s instanceof DeckModules.Slider) return true;
        return false;
    }

    private static String[][] stats() {
        String on = DeckModules.enabledCount() + " / " + DeckModules.all().size();
        String fps = Integer.toString(MinecraftClient.getInstance().getCurrentFps());
        return new String[][] {{"Modules on", on}, {"FPS", fps}, {"Config", DeckModules.profileName()}};
    }

    // ------------------------------------------------------------------ preview box

    /**
     * The module whose REAL preview (the classic settings page's: HUD widget, crosshair, visual mock) is drawn this
     * frame by {@link #drawKxPreview()} after the deck frame, or null. Set by {@link #draw()}.
     */
    private static String kxPreviewId;
    /** Inner rect of the preview box in PHYSICAL px {x0, y0, x1, y1} (offset / rise included), for the Kx pass. */
    private static final float[] kxBox = new float[4];
    /** Top-left of the live chip in design px (drawn by {@link #drawOverlay()} when a Kx preview covers the box). */
    private static float chipX = Float.NaN, chipY;

    private static void preview(DeckModules.Mod m, float boxH) {
        kxPreviewId = null;
        chipX = Float.NaN;
        DeckGfx.box(X, TOP, W, boxH, DeckTheme.R_PREVIEW, Grad.of(180, DeckTheme.PREVIEW_TOP, DeckTheme.PREVIEW_BOTTOM), DeckTheme.LINE_2, 0);
        float ix = X + 1, iy = TOP + 1, iw = W - 2, ih = boxH - 2;
        if (ih <= 0) return;
        DeckTheme.Palette pal = DeckTheme.palette();
        boolean real = m != null && m.page() == null && safeHasReal(m.id());
        DeckGfx.clip(ix, iy, iw, ih);
        try {
            DeckMenuScreen.stars(ix, iy, iw, ih, .60f * DeckMenuScreen.twinkle());
            DeckGfx.rectGrad(ix, iy + ih - SHADE_H, iw, SHADE_H, Grad.of(180, DeckTheme.a(DeckTheme.INK, 0), DeckTheme.a(DeckTheme.INK, .5)));
            if (real) {
                kxPreviewId = m.id();
                kxBox[0] = DeckGfx.physX(ix);
                kxBox[1] = DeckGfx.physY(iy);
                kxBox[2] = DeckGfx.physX(ix + iw);
                kxBox[3] = DeckGfx.physY(iy + ih);
            } else if (m != null) {
                // no real preview: the module's (or page's) icon, large, in the accent, with its colour glowing behind
                float cx = ix + iw / 2, cy = iy + ih / 2;
                DeckGfx.glow(cx, cy, Math.min(GLOW_D, ih * 1.1f), DeckTheme.a(glowColour(m, pal), .38));
                String icon = m.icon() != null ? m.icon() : m.category() != null ? m.category().icon() : null;
                DeckGfx.icon(icon, cx - ICON / 2, cy - ICON / 2, ICON, 1.6f, pal.accentArgb());
            }
        } finally {
            DeckGfx.unclip();
        }
        // live chip: after the clip ends, only where the box still has room for it; above a Kx preview it is drawn later
        if (boxH >= CHIP_DY + CHIP_H + 2) {
            if (real) { chipX = ix + CHIP_DX; chipY = iy + CHIP_DY; }
            else liveChip(ix + CHIP_DX, iy + CHIP_DY);
        }
    }

    private static boolean safeHasReal(String id) {
        try {
            return com.krovex.client.gui.kx.menu.ModulesPage.hasRealPreview(id);
        } catch (RuntimeException | LinkageError e) {
            return false;
        }
    }

    /** True when {@link #drawKxPreview()} has something to draw this frame (call after {@link #draw()}). */
    public static boolean hasKxPreview() { return kxPreviewId != null; }

    /** True when the design point (mx, my) is inside this frame's Kx preview box (clicks there go to Kx). */
    public static boolean overKxPreview(float mx, float my) {
        if (kxPreviewId == null) return false;
        float px = DeckGfx.physX(mx), py = DeckGfx.physY(my);      // called between frames: no offset is pushed
        return px >= kxBox[0] && py >= kxBox[1] && px < kxBox[2] && py < kxBox[3];
    }

    /**
     * The real preview, drawn with the Kx toolkit OUTSIDE a DeckGfx frame (the shell calls it after DeckGfx.end, while
     * the Kx frame of the screen is active): converts the box to Kx units, clips to it, centres the preview in it.
     */
    public static void drawKxPreview() {
        String id = kxPreviewId;
        if (id == null) return;
        float u = com.krovex.client.gui.kx.Kx.u;
        if (!(u > 0)) return;
        float x = kxBox[0] / u, y = kxBox[1] / u, w = (kxBox[2] - kxBox[0]) / u, h = (kxBox[3] - kxBox[1]) / u;
        if (w <= 4 || h <= 4) return;
        com.krovex.client.gui.kx.Kx.clip(x, y, w, h);
        try {
            float top = CHIP_DY + CHIP_H;       // keep the preview clear of the live chip at the top
            float avH = h - top - 10;
            com.krovex.client.gui.kx.menu.ModulesPage.drawRealPreview(id, x + w / 2, y + top + avH / 2, w - 24, avH);
        } catch (RuntimeException e) {
            kxPreviewId = null;
        } finally {
            com.krovex.client.gui.kx.Kx.unclip();
        }
    }

    /** Second deck pass over the Kx preview: the live chip on top (call between DeckGfx.begin and end). */
    public static void drawOverlay() {
        if (Float.isNaN(chipX)) return;
        liveChip(chipX, chipY);
    }

    /** The module's first colour setting, else the accent. */
    private static int glowColour(DeckModules.Mod m, DeckTheme.Palette pal) {
        if (m != null) for (DeckModules.Setting s : m.settings()) {
            if (s instanceof DeckModules.Colour c) {
                int v = c.get().getAsInt();
                int[] sw = c.swatches();
                return sw != null && v >= 0 && v < sw.length ? sw[v] : v;
            }
        }
        return pal.accent();
    }

    private static void liveChip(float cx, float cy) {
        float w = 31 + DeckType.width(Style.CHIP, CHIP_TEXT);
        DeckGfx.box(cx, cy, w, CHIP_H, DeckTheme.R_LIVE_CHIP, Grad.solid(DeckTheme.LIVE_CHIP_FILL), DeckTheme.LINE, 0);
        DeckGfx.glow(cx + 12, cy + 11.6f, 14, DeckTheme.a(DeckTheme.LIVE, .60));
        DeckGfx.box(cx + 9, cy + 8.6f, 6, 6, DeckTheme.R_DOT, Grad.solid(DeckTheme.LIVE), 0, 0);
        DeckType.draw(Style.CHIP, CHIP_TEXT, cx + 22, cy + 11.6f, DeckTheme.LIVE_CHIP_TEXT);
    }

    // ------------------------------------------------------------------ Save

    private static void saveButton(float y, float h) {
        DeckTheme.Palette pal = DeckTheme.palette();
        boolean over = DeckHits.isTop("aside:save");
        float r = DeckTheme.pill(h);
        boolean strong = DeckFx.strong();
        DeckGfx.shadow(X, y, W, h, r, 0, strong ? 8 : 0, 28, DeckTheme.a(pal.buttonGlow(), strong ? (over ? .62 : .45) : (over ? .38 : .25)));
        DeckGfx.box(X, y, W, h, r, DeckFx.saveFill(), DeckTheme.SAVE_BORDER, DeckTheme.SAVE_BORDER);
        if (strong) DeckFx.gloss(X, y, W, h, r);
        String label = DeckGfx.nowMs() < DeckState.savedUntilMs ? "Saved" : "Save config";
        DeckType.drawCentre(Style.BUTTON, label, X + W / 2, y + h / 2, DeckTheme.SAVE_TEXT);
        DeckHits.add("aside:save", X, y, W, h, Cursor.HAND, () -> {
            DeckModules.saveAll();
            DeckState.savedUntilMs = System.currentTimeMillis() + 1600;
        });
    }
}
