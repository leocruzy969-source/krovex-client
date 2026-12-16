package com.krovex.client.gui.deck;

/**
 * Pure placement maths of the card grid (PROMPT 6.3): a 3-column CSS grid with {@code grid-auto-flow: row dense}.
 * No Minecraft classes, so it can be tested in a plain JVM.
 */
final class DeckGridLayout {
    private DeckGridLayout() {}

    static final int COLS = 3;
    static final float LEFT = 105f;
    static final float GRID_W = 774f;
    static final float GAP = 14f;
    /** (774 - 28) / 3 = 248.667. */
    static final float COL_W = (GRID_W - 2 * GAP) / 3f;

    /** Result of {@link #place}: column, row, x and y (relative to the first row's top) per card, plus the row heights. */
    static final class Result {
        int n, rows;
        int[] col = new int[0], row = new int[0];
        float[] x = new float[0], y = new float[0], rowH = new float[0];
        float contentH;

        void ensure(int count) {
            if (col.length < count) {
                int c = Math.max(count, col.length * 2);
                col = new int[c]; row = new int[c]; x = new float[c]; y = new float[c]; rowH = new float[c];
            }
        }
    }

    /**
     * Dense placement: for each card in order, span = spans[i] (3 for the open card, else 1); starting from row 0 every
     * time, the first row that has span free columns side by side, at the lowest column. Every card of a row gets the
     * row's tallest height (heights[i] is the card's own height). y = sum of (rowH + GAP) of the rows above.
     */
    static Result place(int n, int[] spans, float[] heights, Result out) {
        if (out == null) out = new Result();
        out.ensure(Math.max(1, n));
        out.n = n;
        int[] mask = new int[Math.max(1, n)];
        int rows = 0;
        for (int i = 0; i < n; i++) {
            int sp = Math.max(1, Math.min(COLS, spans[i]));
            int want = (1 << sp) - 1;
            for (int r = 0; ; r++) {
                if (r >= mask.length) mask = java.util.Arrays.copyOf(mask, mask.length * 2);
                int found = -1;
                for (int c = 0; c + sp <= COLS; c++) {
                    if ((mask[r] & (want << c)) == 0) { found = c; break; }
                }
                if (found >= 0) {
                    mask[r] |= want << found;
                    out.col[i] = found;
                    out.row[i] = r;
                    rows = Math.max(rows, r + 1);
                    break;
                }
            }
        }
        out.rows = rows;
        for (int r = 0; r < rows; r++) out.rowH[r] = 0;
        for (int i = 0; i < n; i++) out.rowH[out.row[i]] = Math.max(out.rowH[out.row[i]], heights[i]);
        // row tops
        float[] rowTop = new float[Math.max(1, rows)];
        float acc = 0;
        for (int r = 0; r < rows; r++) { rowTop[r] = acc; acc += out.rowH[r] + GAP; }
        out.contentH = rows == 0 ? 0 : acc - GAP;
        for (int i = 0; i < n; i++) {
            out.x[i] = LEFT + out.col[i] * (COL_W + GAP);
            out.y[i] = rowTop[out.row[i]];
        }
        return out;
    }

    /** maxScroll = max(0, contentH + 18 + 24 - 496.45). */
    static float maxScroll(float contentH) {
        return Math.max(0f, contentH + 18f + 24f - 496.45f);
    }

    /** Closed card height: 106.15 + 19.5 x L. */
    static float closedHeight(int lines) { return 106.15f + 19.5f * lines; }

    /**
     * Open card height: max(leftH, rightH) + 2 with leftH = 104.15 + 19.5 x L and rightH = 32 + gridH.
     */
    static float openHeight(int lines, float gridH) {
        return Math.max(104.15f + 19.5f * lines, 32f + gridH) + 2f;
    }

    /** Slider value from a design-px mouse x (PROMPT 6.6): clamped fraction, snapped to the step, rounded when integer. */
    static double sliderValue(double mouseX, double cx, double cw, double min, double max, double step, boolean integer) {
        double f = (mouseX - cx - 8) / (cw - 16);
        f = f < 0 ? 0 : f > 1 ? 1 : f;
        double v = min + f * (max - min);
        if (step > 0) v = min + Math.round((v - min) / step) * step;
        if (integer) v = Math.round(v);
        if (v < Math.min(min, max)) v = Math.min(min, max);
        if (v > Math.max(min, max)) v = Math.max(min, max);
        return v;
    }
}
