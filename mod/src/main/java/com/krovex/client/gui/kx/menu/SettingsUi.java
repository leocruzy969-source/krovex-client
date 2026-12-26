package com.krovex.client.gui.kx.menu;

import com.krovex.client.gui.deck.DeckTheme;
import com.krovex.client.gui.kx.Kx;
import com.krovex.client.gui.kx.KxPrefs;

/**
 * Flat, Essential-style widgets for {@link SettingsPage}. Everything is immediate-mode on top of {@link Kx}:
 * call these while drawing, in the order the widgets should win clicks.
 *
 * <p>Surface and text colours go through Kx.rect/Kx.text, so the menu theme (Monochrome, Black, Custom hue)
 * recolours them. Accent colours are taken already themed (from DeckTheme in the new menu) and drawn raw.
 */
final class SettingsUi {
    static final String IC_GENERAL = "M4 6h10M18 6h2M4 12h4M12 12h8M4 18h12M16 4v4M10 10v4M18 16v4";
    static final String IC_MENU = "M3 4h18v16H3zM3 9h18M9 9v11";
    static final String IC_PAUSE = "M12 3a9 9 0 1 0 0 18a9 9 0 0 0 0-18zM10 9v6M14 9v6";
    static final String IC_ACCESS = "M2 12c2.5-4.5 6-7 10-7s7.5 2.5 10 7c-2.5 4.5-6 7-10 7s-7.5-2.5-10-7zM12 15a3 3 0 1 0 0-6a3 3 0 0 0 0 6z";
    static final String IC_PRIVACY = "M12 3l7 3v5c0 4.500-3 8-7 10c-4-2-7-5.500-7-10V6zM9 12l2 2 4-4";
    static final String IC_BELL = "M6 16V11a6 6 0 0 1 12 0v5l2 2H4zM10 21h4";
    static final String IC_SHARE = "M4 13v6a1 1 0 0 0 1 1h14a1 1 0 0 0 1-1v-6M12 3v12M8 7l4-4 4 4";
    static final String IC_SEARCH = "M11 4a7 7 0 1 0 0 14a7 7 0 0 0 0-14zM20 20l-4-4";
    static final String IC_CLOSE = "M7 7l10 10M17 7L7 17";
    static final String IC_DOWN = "M6 9l6 6 6-6";
    static final String IC_UP = "M6 15l6-6 6 6";
    static final String IC_CHECK = "M5 12l5 5 9-10";
    static final String IC_INFO = "M12 3a9 9 0 1 0 0 18a9 9 0 0 0 0-18zM12 11v5M12 8h.01";

    static final float SWITCH_W = 40.0F;
    static final float SWITCH_H = 22.0F;
    static final float CONTROL_H = 30.0F;

    enum Style {
        NORMAL,
        PRIMARY,
        DANGER
    }

    private SettingsUi() {
    }

    private static boolean hc() {
        return KxPrefs.get().highContrast;
    }

    // ---- colours (theme-tinted by Kx when drawn through Kx.rect / Kx.text) ----

    static int panelFill() {
        return hc() ? 0xFA07070B : 0xE60D0C15;
    }

    static int rowFill() {
        return hc() ? 0xF80B0B10 : 0xE0141320;
    }

    static int controlFill() {
        return hc() ? 0xFF15151C : 0xFF1F1E2B;
    }

    static int line() {
        return hc() ? 0x8CFFFFFF : 0x17FFFFFF;
    }

    static int controlLine() {
        return hc() ? 0xA6FFFFFF : 0x29FFFFFF;
    }

    static int descText() {
        return hc() ? 0xFFDAD6EA : 0xFFA9A5BA;
    }

    static int navText() {
        return hc() ? 0xFFE4E1F0 : 0xFFB7B3C7;
    }

    static int sectionText() {
        // light enough (luminance over .58) that Nightfall keeps it a readable grey instead of turning it into dark slate
        // ("DANGER ZONE" was nearly invisible)
        return hc() ? 0xFFCFCBDD : 0xFF9E9AB0;
    }

    static int trackOff() {
        return hc() ? 0xFF3A3848 : 0xFF2D2B3A;
    }

    /** Light accent (bars, slider fill), already themed: draw with Kx.rectRaw. */
    static int accent(boolean deck) {
        if (deck) {
            try {
                return DeckTheme.palette().accentArgb();
            } catch (RuntimeException | LinkageError ignored) {
            }
        }

        return Kx.themed(Kx.L2);
    }

    /** Deep accent (switch track, primary button), already themed: draw with Kx.rectRaw. */
    static int accentDeep(boolean deck) {
        if (deck) {
            try {
                return 0xFF000000 | DeckTheme.palette().trackBottom();
            } catch (RuntimeException | LinkageError ignored) {
            }
        }

        return Kx.night() ? Kx.accentOnly(0xFF8B5CF6) : Kx.themed(Kx.ACC);
    }

    static boolean mouseIn(float x, float y, float w, float h) {
        return Kx.mx >= x && Kx.my >= y && Kx.mx < x + w && Kx.my < y + h;
    }

    private static int white(float a) {
        return Math.round(Math.clamp(a, 0.0F, 1.0F) * 255.0F) << 24 | 0xFFFFFF;
    }

    // ---- surfaces ----

    static void panel(float x, float y, float w, float h) {
        Kx.box(x, y, w, h, 12.0F, Kx.solid(panelFill()), 1.0F, line());
    }

    /**
     * Top of the line box for text of size ts centred in a box of height h. Draw it with Kx.textBox / textBoxC, which
     * place the letters by the font's real baseline at every GUI scale (the old fixed "- ts * 0.36" fudge with plain
     * Kx.text was only right at one GUI scale and window size).
     */
    static float mid(float y, float h, float ts) {
        return y + (h - ts) / 2.0F;
    }

    static void row(float x, float y, float w, float h, float hover) {
        Kx.box(x, y, w, h, 8.0F, Kx.solid(rowFill()), 1.0F, line());
        if (hover > 0.0F) {
            Kx.rect(x, y, w, h, 8.0F, white(0.035F * hover));
        }
    }

    static void section(String label, float x, float y) {
        Kx.text(label, x, y, 11.0F, 700, sectionText());
    }

    static void hoverFill(float x, float y, float w, float h, float r, float amount) {
        if (amount > 0.0F) {
            Kx.rect(x, y, w, h, r, white(0.05F * amount));
        }
    }

    // ---- controls ----

    /** Draws a flat 40x22 switch. The caller owns the click (usually the whole row). */
    static void switchTrack(String id, float x, float y, boolean on, boolean deck) {
        float w = SWITCH_W;
        float h = SWITCH_H;
        float k = Kx.approach(id + "#k", on ? 1.0F : 0.0F, 0.15F);
        Kx.box(x, y, w, h, h / 2.0F, Kx.solid(trackOff()), 1.0F, controlLine());
        if (k > 0.001F) {
            Kx.pushAlpha(k);
            Kx.rectRaw(x, y, w, h, h / 2.0F, accentDeep(deck));
            Kx.popAlpha();
        }

        if (KxPrefs.get().colourBlind) {
            float ts = 8.0F;
            float ty = mid(y, h, ts);
            if (on) {
                Kx.textBox("ON", x + 6.0F, ty, ts, 800, -1);
            } else {
                Kx.textBox("OFF", x + w - 5.0F - Kx.textW("OFF", ts, 800), ty, ts, 800, 0xFFD8D5E3);
            }
        }

        float ks = h - 6.0F;
        float kx = x + 3.0F + (w - 6.0F - ks) * k;
        Kx.rect(kx, y + 3.0F, ks, ks, ks / 2.0F, on ? -1 : 0xFFD8D5E3);
    }

    static float buttonW(String label) {
        return Math.min(170.0F, Kx.textW(label, Kx.sz(13.0F), 700) + 28.0F);
    }

    /** Flat button; returns true on click. Disabled buttons draw but never hover or click. */
    static boolean button(String id, String label, Style style, float x, float y, float w, float h, boolean enabled, boolean deck) {
        boolean over = enabled && Kx.hover(id, x, y, w, h);
        float hv = Kx.fade(id + "#h", over, 0.12F);
        boolean down = enabled && Kx.isActive(id) && over;
        int text = -1;
        switch (style) {
            case PRIMARY -> {
                Kx.rectRaw(x, y, w, h, 7.0F, accentDeep(deck));
                hoverFill(x, y, w, h, 7.0F, hv * 2.0F);
            }
            case DANGER -> {
                Kx.box(x, y, w, h, 7.0F, Kx.solid(0x2EEF4444), 1.0F, hc() ? 0xFFFF6B6B : 0x80EF4444);
                if (hv > 0.0F) {
                    Kx.rect(x, y, w, h, 7.0F, Math.round(hv * 0x30) << 24 | 0xEF4444);
                }

                text = 0xFFFF9A9A;
            }
            default -> {
                Kx.box(x, y, w, h, 7.0F, Kx.solid(controlFill()), 1.0F, controlLine());
                hoverFill(x, y, w, h, 7.0F, hv * 1.4F);
            }
        }

        if (down) {
            Kx.rect(x, y, w, h, 7.0F, 0x26000000);
        }

        float ts = Kx.sz(13.0F);
        String shown = Kx.fit(label, w - 16.0F, ts, 700);
        Kx.textBoxC(shown, x + w / 2.0F, mid(y, h, ts), ts, 700, text);
        return enabled && Kx.area(id, x, y, w, h);
    }

    /** The closed dropdown box (current value + chevron); returns true when clicked. */
    static boolean dropBox(String id, String value, float x, float y, float w, float h, boolean open, boolean enabled, boolean deck) {
        boolean over = enabled && Kx.hover(id, x, y, w, h);
        float hv = Kx.fade(id + "#h", over || open, 0.12F);
        Kx.box(x, y, w, h, 7.0F, Kx.solid(controlFill()), 1.0F, controlLine());
        hoverFill(x, y, w, h, 7.0F, hv * 1.2F);
        if (open) {
            int a = accent(deck);
            Kx.pushAlpha(0.85F);
            Kx.rectRaw(x + 7.0F, y + h - 2.0F, w - 14.0F, 1.5F, 0.75F, a);
            Kx.popAlpha();
        }

        float ts = Kx.sz(13.0F);
        Kx.textBox(Kx.fit(value, w - 12.0F - 26.0F, ts, 500), x + 12.0F, mid(y, h, ts), ts, 500, -1);
        Kx.icon(open ? IC_UP : IC_DOWN, x + w - 10.0F - 14.0F, y + (h - 14.0F) / 2.0F, 14.0F, 2.2F, descText());
        return enabled && Kx.area(id, x, y, w, h);
    }

    /** The open option list; drawn from an overlay so it sits above the page. Hover is checked by hand because the page is occluded. */
    static void dropList(String[] options, int current, float x, float y, float w, float h, float itemH, float pad) {
        Kx.shadow(x, y, w, h, 9.0F, 6.0F, 18.0F, 0x99000000);
        Kx.box(x, y, w, h, 9.0F, Kx.solid(hc() ? 0xFF0C0C11 : 0xFF191823), 1.0F, controlLine());
        float ts = Kx.sz(13.0F);

        for (int i = 0; i < options.length; i++) {
            float iy = y + pad + i * itemH;
            boolean sel = i == current;
            if (mouseIn(x + pad, iy, w - 2.0F * pad, itemH)) {
                Kx.rect(x + pad, iy, w - 2.0F * pad, itemH, 6.0F, white(0.07F));
            } else if (sel) {
                Kx.rect(x + pad, iy, w - 2.0F * pad, itemH, 6.0F, white(0.035F));
            }

            Kx.textBox(Kx.fit(options[i], w - 2.0F * pad - 40.0F, ts, sel ? 700 : 500), x + pad + 10.0F, mid(iy, itemH, ts), ts, sel ? 700 : 500, sel ? -1 : navText());
            if (sel) {
                Kx.icon(IC_CHECK, x + w - pad - 10.0F - 14.0F, iy + (itemH - 14.0F) / 2.0F, 14.0F, 2.4F, -1);
            }
        }
    }

    /**
     * Flat slider over [x, x+w]; returns the (possibly dragged) value. The caller saves when
     * {@code ModulesPage.released(id)} turns true.
     */
    static int slider(String id, float x, float y, float w, float h, int min, int max, int step, int value, boolean enabled, boolean deck) {
        boolean over = enabled && Kx.hover(id, x, y, w, h);
        boolean hit = enabled && Kx.clicked(id, x, y, w, h);
        float inset = 7.0F;
        if (enabled && (Kx.dragging(id) || hit)) {
            float t = Math.clamp((Kx.mx - x - inset) / Math.max(1.0F, w - 2.0F * inset), 0.0F, 1.0F);
            int v = Math.round(min + t * (max - min));
            if (step > 1) {
                v = Math.round((v - min) / (float)step) * step + min;
            }

            value = Math.clamp(v, min, max);
        }

        if (hit) {
            Kx.blip();
        }

        float t = (value - min) / (float)Math.max(1, max - min);
        float cy = y + h / 2.0F;
        Kx.rect(x, cy - 2.0F, w, 4.0F, 2.0F, trackOff());
        float fill = inset + (w - 2.0F * inset) * t;
        Kx.rectRaw(x, cy - 2.0F, fill, 4.0F, 2.0F, accent(deck));
        float grow = Kx.fade(id + "#h", over || Kx.dragging(id), 0.12F);
        float ks = 14.0F + 2.0F * grow;
        float kx = x + inset + (w - 2.0F * inset) * t;
        Kx.rect(kx - ks / 2.0F, cy - ks / 2.0F, ks, ks, ks / 2.0F, -1);
        return value;
    }
}
