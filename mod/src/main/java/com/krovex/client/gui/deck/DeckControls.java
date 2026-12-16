package com.krovex.client.gui.deck;

import com.krovex.client.gui.deck.DeckGfx.Grad;
import com.krovex.client.gui.deck.DeckHits.Cursor;
import com.krovex.client.gui.deck.DeckType.Style;

import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;

/**
 * The toggle switch (PROMPT 6.5) and the setting cells of an open card (PROMPT 6.6) of the new menu.
 * Geometry in design px; everything draws through DeckGfx / DeckType and registers its hit rects with DeckHits.
 *
 * Krovex extensions (not in the PROMPT): a Choice whose pills do not fit one row wraps them onto more rows (row gap 6);
 * colour swatches that do not fit wrap the same way (row gap 8); an Action is a button drawn like the keybind button;
 * labels / button texts too wide for the cell are shortened with an ellipsis.
 */
final class DeckControls {
    private DeckControls() {}

    /** Setting column width. */
    static final float CW = 227.5f;
    static final float LABEL_CY = 7.57f;
    /** Control top below the cell top (label 15.13 + gap 8). */
    static final float CTRL = 23.13f;
    /** Colour picker cell: hue bar 12 + gap 6 + shade bar 12. */
    static final float H_PICK = 30f, PICK_BAR = 12f;
    static final float H_SLIDER = 16f, H_COLOUR = 22f, H_KEY = 25.18f, H_BOOL = 24f, H_ENUM = 26f;
    static final float PILL_GAP = 6f, PILL_ROW_GAP = 6f;
    static final float SWATCH = 22f, SWATCH_STEP = 30f, SWATCH_ROW_GAP = 8f;
    static final String ELLIPSIS = "\u2026";

    // track / ring / active fills depend on the look: DeckFx.trackOff(), sliderTrack(), ringOuter(), ringInner()

    // ------------------------------------------------------------------ small caches (no per-frame garbage)

    private static final Map<Integer, Grad> SOLIDS = new HashMap<>();

    static Grad solid(int argb) {
        Grad g = SOLIDS.get(argb);
        if (g == null) {
            if (SOLIDS.size() > 1024) SOLIDS.clear();
            g = Grad.solid(argb);
            SOLIDS.put(argb, g);
        }
        return g;
    }

    private static final Map<String, String> ELLIPSIZED = new HashMap<>();

    /** The text, or its longest prefix + U+2026 that fits maxW design px (at least the ellipsis). Cached. */
    static String ellipsize(Style st, String text, float maxW) {
        if (text == null || text.isEmpty()) return "";
        if (DeckType.width(st, text) <= maxW) return text;
        String key = st.ordinal() + "|" + Math.round(maxW * 100) + "|" + text;
        String r = ELLIPSIZED.get(key);
        if (r == null) {
            if (ELLIPSIZED.size() > 2048) ELLIPSIZED.clear();
            int n = text.length();
            r = ELLIPSIS;
            // binary search the longest prefix that fits with the ellipsis
            int lo = 0, hi = n;
            while (lo < hi) {
                int mid = (lo + hi + 1) >>> 1;
                String cand = text.substring(0, mid).stripTrailing() + ELLIPSIS;
                if (DeckType.width(st, cand) <= maxW) lo = mid; else hi = mid - 1;
            }
            if (lo > 0) r = text.substring(0, lo).stripTrailing() + ELLIPSIS;
            ELLIPSIZED.put(key, r);
        }
        return r;
    }

    // ------------------------------------------------------------------ ids of one card's controls

    /** Stable hit ids of one module's setting cells, built once per card. */
    static final class Ids {
        final String[] hit;      // "set:<id>:<i>"
        final String[] drag;     // "<id>#<i>" (DeckState.draggingId)
        final String[][] sub;    // "set:<id>:<i>:<j>" (enum pills, swatches)
        final String key;        // "set:<id>:key"
        final String modId;

        Ids(String modId, java.util.List<DeckModules.Setting> settings) {
            this.modId = modId;
            int n = settings.size();
            hit = new String[n];
            drag = new String[n];
            sub = new String[n][];
            for (int i = 0; i < n; i++) {
                hit[i] = "set:" + modId + ":" + i;
                drag[i] = modId + "#" + i;
                int count = switch (settings.get(i)) {
                    case DeckModules.Choice c -> c.options().length;
                    case DeckModules.Colour c -> c.swatches().length;
                    default -> 0;
                };
                sub[i] = new String[count];
                for (int j = 0; j < count; j++) sub[i][j] = hit[i] + ":" + j;
            }
            key = "set:" + modId + ":key";
        }
    }

    // ------------------------------------------------------------------ 6.5 toggle switch

    /** 40 x 24 switch at (x, y); on 0..1. */
    static void toggle(float x, float y, float on) {
        DeckTheme.Palette p = DeckTheme.palette();
        if (on > 0) DeckGfx.shadow(x, y, 40, 24, DeckTheme.R_SWITCH, 0, 0, 16, DeckTheme.a(p.switchGlow(), DeckTheme.SWITCH_GLOW_A * on));
        DeckGfx.box(x, y, 40, 24, DeckTheme.R_SWITCH, DeckFx.trackOff(), DeckTheme.LINE_2, 0);
        if (on > 0) {
            DeckGfx.pushAlpha(on);
            DeckGfx.box(x, y, 40, 24, DeckTheme.R_SWITCH, DeckFx.trackOn(p), DeckTheme.LINE_2, 0);
            if (DeckFx.strong()) DeckFx.gloss(x, y, 40, 24, DeckTheme.R_SWITCH);
            DeckGfx.popAlpha();
        }
        int knob = DeckTheme.lerp(DeckTheme.KNOB_OFF, DeckTheme.KNOB_ON, on);
        DeckGfx.box(x + 3 + 16 * on, y + 3, 18, 18, DeckTheme.R_KNOB, solid(knob), 0, 0);
    }

    // ------------------------------------------------------------------ enum pill / swatch layout (cached per options array)

    /** Pill positions of one Choice in a cell of width CW: x offset and row per option, shown labels, row count. */
    static final class Pills {
        final float[] x, w;
        final int[] row;
        final String[] text;
        final int rows;

        Pills(String[] options, float cw) {
            int n = options.length;
            x = new float[n]; w = new float[n]; row = new int[n]; text = new String[n];
            float cur = 0;
            int r = 0;
            for (int j = 0; j < n; j++) {
                String t = ellipsize(Style.LABEL, options[j] == null ? "" : options[j], cw - 20);
                float pw = DeckType.width(Style.LABEL, t) + 20;
                if (j > 0 && cur + pw > cw + .01f) { r++; cur = 0; }
                text[j] = t; w[j] = pw; x[j] = cur; row[j] = r;
                cur += pw + PILL_GAP;
            }
            rows = n == 0 ? 1 : r + 1;
        }
    }

    private static final Map<String[], Pills> PILLS = new IdentityHashMap<>();

    static Pills pills(String[] options) {
        Pills p = PILLS.get(options);
        if (p == null) {
            if (PILLS.size() > 512) PILLS.clear();
            p = new Pills(options, CW);
            PILLS.put(options, p);
        }
        return p;
    }

    /** Swatches per row in a cell of width cw (22 px circles every 30 px). */
    static int swatchesPerRow(float cw) { return Math.max(1, (int) Math.floor((cw - SWATCH) / SWATCH_STEP) + 1); }

    // ------------------------------------------------------------------ cell heights

    static float cellHeight(DeckModules.Setting s) {
        return CTRL + switch (s) {
            case DeckModules.Slider sl -> H_SLIDER;
            case DeckModules.Bool b -> H_BOOL;
            case DeckModules.Choice c -> {
                int rows = pills(c.options()).rows;
                yield rows * H_ENUM + (rows - 1) * PILL_ROW_GAP;
            }
            case DeckModules.Colour c -> {
                int per = swatchesPerRow(CW);
                int rows = Math.max(1, (c.swatches().length + per - 1) / per);
                yield rows * H_COLOUR + (rows - 1) * SWATCH_ROW_GAP;
            }
            case DeckModules.Picker pk -> H_PICK;
            case DeckModules.Action a -> H_KEY;
        };
    }

    static float keybindCellHeight() { return CTRL + H_KEY; }

    // ------------------------------------------------------------------ cells

    private static void label(String text, float cx, float cy, float maxW) {
        DeckType.draw(Style.LABEL, ellipsize(Style.LABEL, text, maxW), cx, cy + LABEL_CY, DeckTheme.TEXT_2);
    }

    /** Draws setting i of a module as a cell with top-left (cx, cy), width CW, and registers its hit rects. */
    static void drawCell(Ids ids, int i, DeckModules.Setting s, float cx, float cy) {
        float cw = CW;
        float top = cy + CTRL;
        switch (s) {
            case DeckModules.Slider sl -> slider(ids, i, sl, cx, cy, cw, top);
            case DeckModules.Bool b -> {
                label(b.label(), cx, cy, cw);
                boolean on = b.get().getAsBoolean();
                toggle(cx, top, on ? 1 : 0);
                DeckHits.add(ids.hit[i], cx, top, 40, 24, Cursor.HAND, () -> b.set().accept(!b.get().getAsBoolean()));
            }
            case DeckModules.Choice c -> choice(ids, i, c, cx, cy, cw, top);
            case DeckModules.Colour c -> colour(ids, i, c, cx, cy, cw, top);
            case DeckModules.Picker pk -> picker(ids, i, pk, cx, cy, cw, top);
            case DeckModules.Action a -> {
                label(a.label(), cx, cy, cw);
                button(ids.hit[i], a.button(), cx, top, cw, false, a.run());
            }
        }
    }

    /** The last cell: "Keybind" with the key button (PROMPT 6.6). Click toggles listening. */
    static void drawKeybindCell(Ids ids, float cx, float cy) {
        float cw = CW;
        label("Keybind", cx, cy, cw);
        boolean listening = ids.modId.equals(DeckState.listeningId);
        String text = listening ? "Press a key" : DeckModules.keyName(ids.modId);
        final String id = ids.modId;
        button(ids.key, text, cx, cy + CTRL, cw, listening,
                () -> DeckState.listeningId = id.equals(DeckState.listeningId) ? null : id);
    }

    /** Keybind-style button: width textW(VALUE) + 20, height 25.18, radius 6, no fill, LINE_2 border (accent when active). */
    private static void button(String hitId, String text, float x, float top, float cw, boolean active, Runnable onPress) {
        String t = ellipsize(Style.VALUE, text == null ? "" : text, cw - 20);
        float bw = DeckType.width(Style.VALUE, t) + 20;
        int border = active ? DeckTheme.palette().accentArgb() : DeckTheme.LINE_2;
        boolean glossy = DeckFx.strong() && DeckHits.isTop(hitId);
        if (glossy) DeckGfx.box(x, top, bw, H_KEY, DeckTheme.R_KEYBIND, solid(DeckTheme.CHIP_BG), 0, 0);
        DeckGfx.box(x, top, bw, H_KEY, DeckTheme.R_KEYBIND, null, border, 0);
        if (glossy) DeckFx.gloss(x, top, bw, H_KEY, DeckTheme.R_KEYBIND);
        DeckType.draw(Style.VALUE, t, x + 10, top + H_KEY / 2f, active ? DeckTheme.TEXT : DeckTheme.TEXT_2);
        DeckHits.add(hitId, x, top, bw, H_KEY, Cursor.HAND, onPress);
    }

    private static String format(DeckModules.Slider sl, double v) {
        if (sl.format() != null) {
            String f = sl.format().apply(v);
            if (f != null) return f;
        }
        String unit = sl.unit() == null ? "" : sl.unit();
        if (sl.integer()) return Math.round(v) + unit;
        if (sl.step() >= 1) return Math.round(v) + unit;
        return String.format(java.util.Locale.ROOT, "%.1f", v) + unit;
    }

    private static void slider(Ids ids, int i, DeckModules.Slider sl, float cx, float cy, float cw, float top) {
        String dragId = ids.drag[i];
        boolean dragging = dragId.equals(DeckState.draggingId);
        if (dragging) {
            if (!DeckState.mouseDown) {
                DeckState.draggingId = null;
                dragging = false;
            } else {
                apply(sl, DeckGfx.mouseX() - DeckGfx.offsetX(), cx, cw);
            }
        }
        double v = sl.get().getAsDouble();
        String vt = format(sl, v);
        float vw = DeckType.width(Style.VALUE, vt);
        DeckType.drawRight(Style.VALUE, vt, cx + cw, cy + LABEL_CY, DeckTheme.TEXT);
        label(sl.label(), cx, cy, Math.max(0, cw - vw - 8));

        double range = sl.max() - sl.min();
        float frac = range == 0 ? 0 : (float) Math.max(0, Math.min(1, (v - sl.min()) / range));
        float thumbX = cx + 8 + (cw - 16) * frac;
        int accent = DeckTheme.palette().accentArgb();
        // track
        DeckGfx.box(cx, top + 4.5f, cw, 7, DeckTheme.R_SLIDER, DeckFx.sliderTrack(), DeckTheme.SLIDER_BORDER, 0);
        // fill (cx, top + 4.5, thumbX - cx, 7): drawn full width and cut at thumbX with the scissor, so a moving thumb
        // never makes a new texture; the cut end (and the rounding of the scissor to whole GUI units) lies under the thumb
        if (thumbX - cx > 1) {
            DeckGfx.clip(cx, top, thumbX - cx, 16);
            DeckGfx.box(cx, top + 4.5f, cw, 7, DeckTheme.R_SLIDER, solid(accent), 0, 0);
            DeckGfx.unclip();
        }
        // thumb
        float r = dragging ? DeckTheme.R_THUMB_DRAG : DeckTheme.R_THUMB;
        DeckGfx.box(thumbX - r, top + 8 - r, 2 * r, 2 * r, r, solid(accent), 0, 0);
        final float fcx = cx, fcw = cw;
        DeckHits.add(ids.hit[i], cx - 4, top - 4, cw + 8, 24, Cursor.HAND, () -> {
            DeckState.draggingId = dragId;
            apply(sl, DeckGfx.mouseX() - DeckGfx.offsetX(), fcx, fcw);
        });
    }

    private static void apply(DeckModules.Slider sl, float mouseX, float cx, float cw) {
        double v = DeckGridLayout.sliderValue(mouseX, cx, cw, sl.min(), sl.max(), sl.step(), sl.integer());
        if (Math.abs(v - sl.get().getAsDouble()) > 1e-9) sl.set().accept(v);
    }

    private static void choice(Ids ids, int i, DeckModules.Choice c, float cx, float cy, float cw, float top) {
        label(c.label(), cx, cy, cw);
        Pills p = pills(c.options());
        int sel = c.get().getAsInt();
        for (int j = 0; j < p.text.length; j++) {
            float px = cx + p.x[j], py = top + p.row[j] * (H_ENUM + PILL_ROW_GAP);
            boolean active = j == sel;
            if (active && DeckFx.strong()) DeckFx.activePill(px, py, p.w[j], H_ENUM, DeckTheme.R_ENUM_PILL);
            else DeckGfx.box(px, py, p.w[j], H_ENUM, DeckTheme.R_ENUM_PILL, active ? DeckFx.activeSolid() : null,
                    active ? DeckTheme.LINE_2 : DeckTheme.LINE, 0);
            DeckType.draw(Style.LABEL, p.text[j], px + 10, py + H_ENUM / 2f, active ? DeckTheme.TEXT : DeckTheme.TEXT_2);
            final int jj = j;
            DeckHits.add(ids.sub[i][j], px, py, p.w[j], H_ENUM, Cursor.HAND, () -> c.set().accept(jj));
        }
    }

    /** Swatches; Colour.get / set are the INDEX of the selected swatch. */
    private static void colour(Ids ids, int i, DeckModules.Colour c, float cx, float cy, float cw, float top) {
        label(c.label(), cx, cy, cw);
        int sel = c.get().getAsInt();
        int per = swatchesPerRow(cw);
        int[] sw = c.swatches();
        for (int j = 0; j < sw.length; j++) {
            float sx = cx + (j % per) * SWATCH_STEP, sy = top + (j / per) * (SWATCH + SWATCH_ROW_GAP);
            if (j == sel) {
                DeckGfx.box(sx - 3.5f, sy - 3.5f, 29, 29, DeckTheme.R_SWATCH_RING_OUTER, DeckFx.ringOuter(), 0, 0);
                DeckGfx.box(sx - 2, sy - 2, 26, 26, DeckTheme.R_SWATCH_RING_INNER, DeckFx.ringInner(), 0, 0);
            }
            DeckGfx.box(sx, sy, SWATCH, SWATCH, DeckTheme.R_SWATCH, solid(sw[j]), DeckTheme.LINE_2, 0);
            final int jj = j;
            DeckHits.add(ids.sub[i][j], sx, sy, SWATCH, SWATCH, Cursor.HAND, () -> c.set().accept(jj));
        }
    }

    // ------------------------------------------------------------------ colour picker (Krovex extension)

    /** Hue of a grey, remembered per picker so dragging the shade bar keeps the hue (as Kx.colourPicker). */
    private static final Map<String, Float> PICK_HUE = new HashMap<>();
    private static final int[] RAINBOW = {0xFFFF0000, 0xFFFFFF00, 0xFF00FF00, 0xFF00FFFF, 0xFF0000FF, 0xFFFF00FF, 0xFFFF0000};
    private static final double[] RAINBOW_AT = {0, 1 / 6d, 2 / 6d, 3 / 6d, 4 / 6d, 5 / 6d, 1};

    /** shade 0 = black, .5 = full colour, 1 = white (same scale as Kx.colourPicker). */
    private static int shadeRgb(float hue, float shade) {
        return (shade <= .5f ? java.awt.Color.HSBtoRGB(hue, 1, shade * 2) : java.awt.Color.HSBtoRGB(hue, 1 - (shade - .5f) * 2, 1)) & 0xFFFFFF;
    }

    private static void picker(Ids ids, int i, DeckModules.Picker pk, float cx, float cy, float cw, float top) {
        int rgb = pk.get().getAsInt() & 0xFFFFFF;
        String hueId = ids.drag[i] + ":h", shadeId = ids.drag[i] + ":s";
        float[] hsv = java.awt.Color.RGBtoHSB(rgb >> 16 & 255, rgb >> 8 & 255, rgb & 255, null);
        float hue = hsv[1] > .02f && hsv[2] > .02f ? hsv[0] : PICK_HUE.getOrDefault(ids.drag[i], hsv[0]);
        float shade = hsv[2] < .999f ? hsv[2] / 2f : 1f - hsv[1] / 2f;
        // drag in progress (or just ended: save once)
        String d = DeckState.draggingId;
        if (hueId.equals(d) || shadeId.equals(d)) {
            if (!DeckState.mouseDown) {
                DeckState.draggingId = null;
                pk.save().run();
            } else {
                float f = Math.max(0f, Math.min(.999f, (DeckGfx.mouseX() - DeckGfx.offsetX() - cx) / Math.max(1, cw)));
                if (hueId.equals(d)) { hue = f; PICK_HUE.put(ids.drag[i], hue); }
                else shade = Math.min(1f, f / .999f);
                int out = shadeRgb(hue, shade);
                if (out != rgb) { pk.set().accept(out); rgb = out; }
            }
        }
        // label + current colour dot on the right
        label(pk.label(), cx, cy, cw - 24);
        DeckGfx.box(cx + cw - 16, cy + LABEL_CY - 8, 16, 16, 8, solid(0xFF000000 | rgb), DeckTheme.LINE_2, 0);
        // hue bar (true colours, never themed)
        DeckGfx.box(cx, top, cw, PICK_BAR, PICK_BAR / 2, Grad.stops(90, RAINBOW, RAINBOW_AT), DeckTheme.LINE_2, 0);
        // shade bar for this hue: black -> colour -> white (hue in 64 steps, so a drag makes few new textures)
        float qh = Math.round(hue * 64) / 64f;
        int full = 0xFF000000 | java.awt.Color.HSBtoRGB(qh, 1, 1);
        float sy = top + PICK_BAR + 6;
        DeckGfx.box(cx, sy, cw, PICK_BAR, PICK_BAR / 2, Grad.stops(90, new int[] {0xFF000000, full, 0xFFFFFFFF}, new double[] {0, .5, 1}), DeckTheme.LINE_2, 0);
        // thumbs: white ring with the colour inside
        float hx = cx + 6 + (cw - 12) * hue, sx = cx + 6 + (cw - 12) * shade;
        DeckGfx.box(hx - 7, top + PICK_BAR / 2 - 7, 14, 14, 7, solid(0xFFFFFFFF), 0, 0);
        DeckGfx.box(hx - 5, top + PICK_BAR / 2 - 5, 10, 10, 5, solid(full), 0, 0);
        DeckGfx.box(sx - 7, sy + PICK_BAR / 2 - 7, 14, 14, 7, solid(0xFFFFFFFF), 0, 0);
        DeckGfx.box(sx - 5, sy + PICK_BAR / 2 - 5, 10, 10, 5, solid(0xFF000000 | rgb), 0, 0);
        final float fcx = cx, fcw = cw;
        final float fHue = hue, fShade = shade;
        DeckHits.add(ids.hit[i] + ":h", cx - 4, top - 3, cw + 8, PICK_BAR + 6, Cursor.HAND, () -> {
            DeckState.draggingId = hueId;
            float f = Math.max(0f, Math.min(.999f, (DeckGfx.mouseX() - DeckGfx.offsetX() - fcx) / Math.max(1, fcw)));
            PICK_HUE.put(ids.drag[i], f);
            pk.set().accept(shadeRgb(f, fShade));
        });
        DeckHits.add(ids.hit[i] + ":s", cx - 4, sy - 3, cw + 8, PICK_BAR + 6, Cursor.HAND, () -> {
            DeckState.draggingId = shadeId;
            float f = Math.max(0f, Math.min(1f, (DeckGfx.mouseX() - DeckGfx.offsetX() - fcx) / Math.max(1, fcw)));
            pk.set().accept(shadeRgb(fHue, f));
        });
    }
}
