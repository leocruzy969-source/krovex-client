package com.krovex.client.gui.kx.menu;

import com.krovex.client.gui.kx.Kx;
import com.krovex.client.gui.kx.Kx.Pill;

import java.util.List;

/** Small layout pieces many pages share (rows with a switch, section labels, empty states, side buttons). */
final class Ui {
    private Ui() {}

    /** ".glass card row": label 15/800 + .sub description on the left, a switch on the right. Returns the new value. */
    static boolean toggleRow(String id, String label, String desc, float x, float y, float w, float h, boolean on) {
        Kx.glass(x, y, w, h, 22);
        float tx = x + 18, maxW = w - 18 - 18 - 56 - 14;
        if (desc == null || desc.isEmpty()) Kx.text(Kx.fit(label, maxW, 15, 800), tx, y + (h - 15) / 2, 15, 800, 0xFFFFFFFF);
        else {
            List<String> lines = Kx.wrap(desc, maxW, Kx.sz(13), 500);
            float th = 19 + Math.min(2, lines.size()) * Kx.sz(13) * 1.3f;
            float ty = y + (h - th) / 2;
            Kx.text(Kx.fit(label, maxW, 15, 800), tx, ty, 15, 800, 0xFFFFFFFF);
            for (int i = 0; i < Math.min(2, lines.size()); i++)
                Kx.text(i == 1 && lines.size() > 2 ? Kx.fit(lines.get(1) + " " + lines.get(2), maxW, Kx.sz(13), 500) : lines.get(i),
                        tx, ty + 20 + i * Kx.sz(13) * 1.3f, Kx.sz(13), 500, Kx.SUB);
        }
        return Kx.toggle(id, x + w - 18 - 56, y + (h - 44) / 2, on);
    }

    /** ".glass card row" with a button instead of a switch. Returns true when the button is clicked. */
    static boolean buttonRow(String id, String label, String desc, String button, float x, float y, float w, float h) {
        Kx.glass(x, y, w, h, 22);
        float bw = Kx.textW(button, Kx.sz(13), 700) + 36;
        float maxW = w - 18 - 18 - bw - 14;
        float ty = y + (h - (desc == null ? 15 : 36)) / 2;
        Kx.text(Kx.fit(label, maxW, 15, 800), x + 18, ty, 15, 800, 0xFFFFFFFF);
        if (desc != null) Kx.text(Kx.fit(desc, maxW, Kx.sz(13), 500), x + 18, ty + 20, Kx.sz(13), 500, Kx.SUB);
        return smallPill(id, button, x + w - 18 - bw, y + (h - 44) / 2, bw, 44);
    }

    /** A glass pill with 13px text (the design's font-size: 13px pills). */
    static boolean smallPill(String id, String label, float x, float y, float w, float h) {
        boolean hit = Kx.pill(id, "", x, y, w, h, Pill.GLASS, h / 2, true);
        Kx.textC(label, x + w / 2, y + (h - Kx.sz(13)) / 2, Kx.sz(13), 700, 0xFFFFFFFF, Kx.Font.BODY);
        return hit;
    }

    static boolean whitePill(String id, String label, float x, float y, float w, float h) {
        boolean hit = Kx.pill(id, "", x, y, w, h, Pill.WHITE, h / 2, true);
        Kx.textC(label, x + w / 2, y + (h - Kx.sz(13)) / 2, Kx.sz(13), 800, Kx.INK, Kx.Font.BODY);
        return hit;
    }

    static float pillW(String label) { return Kx.textW(label, Kx.sz(13), 700) + 36; }

    /** The design's section label: 11px, 800, letter-spaced (spacing not available), #c9bcf2. */
    static void label(String s, float x, float y) { Kx.text(s, x, y, 11, 800, Kx.SUB2); }

    /**
     * An empty / error state (States.dc.html): glass gloss card, chip (red for errors), Unbounded 18 title, .sub text,
     * optional button. Returns true when the button is clicked.
     */
    static boolean state(String id, String chip, boolean error, String title, String text, String button, float cx, float cy, float w) {
        List<String> lines = Kx.wrap(text, w - 40, Kx.sz(14), 500);
        float h = 20 + 27 + 14 + 24 + 6 + lines.size() * Kx.sz(14) * 1.5f + (button == null ? 20 : 12 + 44 + 20);
        float x = cx - w / 2, y = cy - h / 2;
        Kx.glass(x, y, w, h, 24);
        Kx.gloss(x, y, w, h, 24);
        Kx.chip(chip, x + 20, y + 20, error ? 0xFF991B1B : Kx.CHIP, 11);
        Kx.head(title, x + 20, y + 20 + 27 + 14, 18, 500, 0xFFFFFFFF);
        float ty = y + 20 + 27 + 14 + 24 + 6;
        for (String l : lines) { Kx.text(l, x + 20, ty, Kx.sz(14), 500, Kx.SUB); ty += Kx.sz(14) * 1.5f; }
        if (button == null) return false;
        float bw = Kx.textW(button, 13, 700) + 40;
        return smallPill(id, button, x + 20, y + h - 20 - 44, bw, 44);
    }

    /** A filter / tab pill (aria-pressed): ON gradient when active, white .08 otherwise, 1px white .25 border. */
    static boolean tabPill(String id, String label, float x, float y, float h, boolean active) {
        float w = pillW(label);
        boolean over = Kx.hover(id, x, y, w, h);
        float hv = Kx.fade(id + "#h", over, .15f);
        Kx.box(x, y, w, h, h / 2, active ? Kx.on() : Kx.solid(0x14FFFFFF), 1, 0x40FFFFFF);
        if (hv > 0) Kx.rect(x, y, w, h, h / 2, (Math.round(hv * 0x2E) << 24) | 0xFFFFFF);
        Kx.textC(label, x + w / 2, y + (h - Kx.sz(13)) / 2, Kx.sz(13), 700, 0xFFFFFFFF, Kx.Font.BODY);
        return Kx.area(id, x, y, w, h);
    }
}
