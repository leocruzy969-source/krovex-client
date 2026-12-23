package com.krovex.client.gui.kx.screens;

import com.krovex.client.gui.kx.Kx;

import java.util.function.IntConsumer;
import java.util.function.IntSupplier;

/**
 * A small "Name: choice" drop-down pill (the title screen's "Title:" and the pause screen's "Pause:" switch). Each
 * screen family keeps one instance; {@link #draw} must run inside a Kx frame that takes input. Clicks on the pill or its
 * open list never need to reach the screen below: screens ask {@link #coversGui} first.
 */
public final class StylePicker {
    private final String id, name;
    private final String[] labels, descriptions;
    private final IntSupplier choice;
    private final IntConsumer pick;
    private boolean open, fixed;
    private float[] pill = new float[4], list = new float[4];
    /** Units the switch was drawn with: clicks arrive between frames, when Kx.u may hold another frame's. */
    private float unit = 1;

    /** {@code choice} = the row to show as current; {@code pick} is called with the row the player clicks. */
    public StylePicker(String id, String name, String[] labels, String[] descriptions, IntSupplier choice, IntConsumer pick) {
        this.id = id; this.name = name; this.labels = labels; this.descriptions = descriptions; this.choice = choice; this.pick = pick;
    }

    /** Always as wide as its longest choice, so nothing beside it moves when the choice changes. */
    public StylePicker fixedWidth() { fixed = true; return this; }

    public boolean isOpen() { return open; }
    public void close() { open = false; }

    private int current() { return Math.clamp(choice.getAsInt(), 0, labels.length - 1); }
    private String label() { return name + ": " + labels[current()]; }

    /** Width of the pill in design units: for the current choice, or for the longest one with {@link #fixedWidth}. */
    public float width() {
        float w = Kx.textW(label(), Kx.sz(13), 700);
        if (fixed) for (String l : labels) w = Math.max(w, Kx.textW(name + ": " + l, Kx.sz(13), 700));
        return w + 16 + 18 + 10 + 14 + 14;
    }

    /** Pill (and open list) in design units. */
    public boolean covers(float x, float y) {
        if (inside(pill, x, y)) return true;
        return open && inside(list, x, y);
    }

    /** Same, for a point in GUI pixels (mouse events); uses the scale it was drawn with. */
    public boolean coversGui(double gx, double gy) {
        return covers((float) (gx * Kx.guiScale() / unit), (float) (gy * Kx.guiScale() / unit));
    }

    private static boolean inside(float[] r, float x, float y) { return x >= r[0] && y >= r[1] && x < r[0] + r[2] && y < r[1] + r[3]; }

    /** Draws the pill with its top-left at ({@code x}, {@code y}), 36 high; the list opens below, or above when {@code up}. */
    public void draw(float x, float y, boolean up) {
        float w = width(), h = 36;
        pill = new float[] {x, y, w, h};
        unit = Kx.u;
        int cur = current();
        float rowH = 52, pad = 6, lw0 = Math.max(w, 300), lh = labels.length * rowH + 2 * pad;
        for (int i = 0; i < labels.length; i++)                         // widest line + its padding + the tick, so nothing runs past the edge
            lw0 = Math.max(lw0, Math.max(Kx.textW(descriptions[i], Kx.sz(12), 500), Kx.textW(labels[i], Kx.sz(14), 800)) + 2 * pad + 14 + 46);
        final float lw = Math.min(lw0, Kx.W - 32);
        float lx = x, ly = up ? y - 6 - lh : y + h + 6;
        if (lx + lw > Kx.W - 16) lx = Kx.W - 16 - lw;
        if (lx < 16) lx = 16;
        list = new float[] {lx, ly, lw, lh};
        if (open) {
            int picked = -1;
            for (int i = 0; i < labels.length; i++) if (Kx.clickedTop(id + "-opt-" + i, lx + pad, ly + pad + i * rowH, lw - 2 * pad, rowH)) picked = i;
            if (picked >= 0) {
                Kx.blip();
                open = false;
                pick.accept(picked);
                return;
            }
            // a press anywhere else closes the list (and still does what it was meant to do)
            if (Kx.pressPending() && !inside(list, Kx.pressX(), Kx.pressY()) && !inside(pill, Kx.pressX(), Kx.pressY())) open = false;
            Kx.occlude(lx, ly, lw, lh);
        }
        boolean over = Kx.hover(id, x, y, w, h);
        float hv = Kx.fade(id + "#h", over || open, .15f);
        Kx.box(x, y, w, h, h / 2, Kx.solid(0xB3120A26), 1, 0x40FFFFFF);
        if (hv > 0) Kx.rect(x, y, w, h, h / 2, (Math.round(hv * 0x24) << 24) | 0xFFFFFF);
        float ts = Kx.sz(13);
        Kx.icon("M3 4h18v16H3zM3 9h18M9 9v11", x + 14, y + (h - 16) / 2, 16, 2f, 0xFFFFFFFF);
        Kx.textBox(label(), x + 14 + 18 + 8, y + (h - ts) / 2, ts, 700, 0xFFFFFFFF);
        Kx.icon(open != up ? "M6 15l6-6 6 6" : "M6 9l6 6 6-6", x + w - 14 - 14, y + (h - 14) / 2, 14, 2.2f, 0xCCFFFFFF);
        if (Kx.area(id, x, y, w, h)) open = !open;
        if (!open) return;
        float flx = lx, fly = ly;
        Kx.overlay(() -> {
            Kx.shadow(flx, fly, lw, lh, 18, 10, 30, 0x99000000);
            Kx.box(flx, fly, lw, lh, 18, Kx.grad(160, 0xF7201338, 0xFA120A24), 1, 0x40FFFFFF);
            for (int i = 0; i < labels.length; i++) {
                float iy = fly + pad + i * rowH;
                boolean sel = i == cur, hov = Kx.over(flx + pad, iy, lw - 2 * pad, rowH);
                if (sel) Kx.rect(flx + pad, iy, lw - 2 * pad, rowH, 13, Kx.navOn());
                else if (hov) Kx.rect(flx + pad, iy, lw - 2 * pad, rowH, 13, 0x1FFFFFFF);
                Kx.textBox(labels[i], flx + pad + 14, iy + 9, Kx.sz(14), 800, 0xFFFFFFFF);
                Kx.textBox(descriptions[i], flx + pad + 14, iy + 29, Kx.sz(12), 500, sel ? 0xF2FFFFFF : 0xB8FFFFFF);
                if (sel) Kx.icon("M5 12l5 5 9-10", flx + lw - pad - 14 - 16, iy + (rowH - 16) / 2, 16, 2.4f, 0xFFFFFFFF);
            }
        });
    }
}
