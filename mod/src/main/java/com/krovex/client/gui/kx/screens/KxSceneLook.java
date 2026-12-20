package com.krovex.client.gui.kx.screens;

import com.krovex.client.gui.kx.Kx;
import com.krovex.client.gui.kx.KxPrefs;
import com.krovex.client.gui.kx.screens.title.ScenePhoto;
import com.krovex.client.gui.kx.screens.title.SceneRenderer;
import com.krovex.client.gui.kx.screens.title.SceneSpec;
import com.krovex.client.gui.kx.screens.title.TitleStyle;
import net.minecraft.client.MinecraftClient;

/**
 * The menus of the SCENE title look (Title: Scene). Every menu reached from that title screen shows the same landscape
 * behind it and uses the title's own parts: the dark violet glass of its buttons, icon tiles, a back arrow top left.
 * The Krovex classic look and Vanilla never come here: their screens stay exactly as they were.
 */
public final class KxSceneLook {
    private KxSceneLook() {}

    /** Glass of the Scene buttons and cards (same colours as the title's). */
    static final int GLASS_TOP = 0xC21A1036, GLASS_BOTTOM = 0xD10E0820;
    static final int LINE = 0x2EFFFFFF, LINE_HOVER = 0x66FFFFFF, SUB = 0xCCE9E2FF, FAINT = 0x99E9E2FF;
    /** Outer margin of every Scene menu, the same as the title's logo and buttons. */
    public static final float M = 48;

    public static final String IC_BACK = "M15 5l-7 7 7 7",
            IC_PLAY = "M7 4l13 8-13 8z",
            IC_PLUS = "M12 5v14M5 12h14",
            IC_EDIT = "M4 20h4l10-10-4-4L4 16zM13 7l4 4",
            IC_TRASH = "M5 7h14M10 7V4h4v3M7 7l1 13h8l1-13",
            IC_REFRESH = "M20 11a8 8 0 1 0-2.3 5.7M20 5v6h-6",
            IC_LINK = "M10 14a4 4 0 0 0 5.7 0l3-3a4 4 0 0 0-5.7-5.7l-1 1M14 10a4 4 0 0 0-5.7 0l-3 3a4 4 0 0 0 5.7 5.7l1-1",
            IC_RECREATE = "M4 12a8 8 0 0 1 14-5.3M20 12a8 8 0 0 1-14 5.3M18 3v4h-4M6 21v-4h4",
            IC_SEARCH = "M11 4a7 7 0 1 0 0 14a7 7 0 0 0 0-14zM16 16l4 4",
            IC_CHEVRON = "M9 6l6 6-6 6",
            IC_VIDEO = "M3 6h18v11H3zM8 21h8M12 17v4",
            IC_SOUND = "M4 9h4l5-4v14l-5-4H4zM16 9a4 4 0 0 1 0 6M18.5 6.5a8 8 0 0 1 0 11",
            IC_PACKS = "M4 7l8-4 8 4-8 4zM4 12l8 4 8-4M4 17l8 4 8-4",
            IC_CONTROLS = "M3 8h18v10H3zM7 12h.01M11 12h.01M15 12h.01M7 15h10",
            IC_CHAT = "M4 5h16v11H9l-5 4z",
            IC_LANG = "M4 5h9M8.5 3v2M6 5c0 4 3 7 6 8M11 5c0 4-3 8-7 9M13 21l4-10 4 10M14.5 17h5",
            IC_SKIN = "M8 3h8l4 4-3 2v12H7V9L4 7z",
            IC_ACCESS = "M12 6a2 2 0 1 0 0-4a2 2 0 0 0 0 4zM4 8l8 2 8-2M12 10v5l-3 6M12 15l3 6",
            IC_MENU = "M4 4h7v7H4zM13 4h7v7h-7zM4 13h7v7H4zM13 13h7v7h-7z",
            IC_FOV = "M2 12s4-7 10-7 10 7 10 7-4 7-10 7S2 12 2 12zM12 9a3 3 0 1 0 0 6a3 3 0 0 0 0-6z",
            IC_SHIELD = "M12 3l8 4v6c0 4-3.5 7-8 8c-4.5-1-8-4-8-8V7z";

    /** True when the Scene look is on (Custom menu on, Title: Scene or Dock: both stand in front of the landscape). */
    public static boolean on() {
        return KxPrefs.get().customMenu && TitleStyle.landscape();
    }

    /** True when a menu should show the landscape: the Scene look, and no world open behind the menu. */
    public static boolean landscape() {
        return on() && MinecraftClient.getInstance().world == null;
    }

    // ------------------------------------------------------------------ background

    /**
     * The title's landscape (its screenshot, or the block world until there is one) under a dark veil that keeps text
     * readable: {@code veil} 0..1 darkens all of it, and the left side and the bottom a little more.
     */
    public static void backdrop(float veil) {
        float W = Kx.W, H = Kx.H;
        Kx.rect(0, 0, W, H, 0, Kx.BG);
        float mx = Kx.px(W / 2 + (Kx.mx - W / 2) * .5f);          // half the title's drift: calm behind a list
        boolean photo = SceneSpec.photoStyle() && !ScenePhoto.missing(SceneSpec.current());
        if (!photo || !ScenePhoto.draw(Kx.c, Kx.px(W), Kx.px(H), mx, 1f)) SceneRenderer.draw(Kx.c, Kx.px(W), Kx.px(H), mx, 1f);
        if (veil > 0) {
            int a = Math.round(Math.clamp(veil, 0f, 1f) * 0xB0);
            Kx.rect(0, 0, W, H, 0, (a << 24) | 0x07040F);
            Kx.box(0, 0, W * .6f, H, 0, Kx.grad(90, 0x6605030D, 0x0005030D), 0, 0);
            Kx.box(0, H * .7f, W, H * .3f, 0, Kx.grad(180, 0x00000000, 0x66000000), 0, 0);
        }
    }

    // ------------------------------------------------------------------ parts

    /**
     * The top of a Scene menu: a round back arrow, the title and a line under it. Returns true when the arrow is
     * clicked. Takes {@link #TOP} design units from the top of the screen.
     */
    public static boolean top(String id, String title, String sub, float x, float t) {
        Kx.enter(t, .45f, 10, .98f, x + 200, M + 30);
        float s = 52;
        boolean over = Kx.hover(id, x, M, s, s);
        float hv = Kx.fade(id + "#h", over, .15f);
        Kx.shadow(x, M, s, s, s / 2, 6, 18, 0x59000000);
        Kx.box(x, M, s, s, s / 2, Kx.grad(160, GLASS_TOP, GLASS_BOTTOM), 1, over ? LINE_HOVER : LINE);
        if (hv > 0) Kx.rect(x, M, s, s, s / 2, (Math.round(hv * 0x1F) << 24) | 0xFFFFFF);
        Kx.icon(IC_BACK, x + (s - 22) / 2 - 1, M + (s - 22) / 2, 22, 2.4f, 0xFFFFFFFF);
        if (over) Kx.tip("Back", x, M + s + 8, false);
        float tx = x + s + 20;
        Kx.head(title, tx, M - 2, 30, 500, 0xFFFFFFFF);
        if (sub != null) Kx.text(sub, tx, M + 38, Kx.sz(13), 500, SUB);
        Kx.endEnter();
        return Kx.area(id, x, M, s, s);
    }

    /** Width of {@link #top}'s arrow, gap and title (for what sits to its right). */
    public static float topW(String title, String sub) {
        float w = Kx.textW(title, 30, 500, Kx.Font.HEAD);
        if (sub != null) w = Math.max(w, Kx.textW(sub, Kx.sz(13), 500));
        return 52 + 20 + w;
    }

    /** Height the top takes, margin included: content starts at this y. */
    public static final float TOP = M + 52 + 28;

    /** A glass card (the title's button glass, a soft shadow, a fine light edge). */
    public static void card(float x, float y, float w, float h, float r) {
        Kx.shadow(x, y, w, h, r, 10, 28, 0x66000000);
        Kx.box(x, y, w, h, r, Kx.grad(160, GLASS_TOP, GLASS_BOTTOM), 1, LINE);
    }

    /** A small section label in capitals. */
    public static void label(String s, float x, float y) {
        Kx.text(s.toUpperCase(java.util.Locale.ROOT), x, y, 11, 800, FAINT);
    }

    /**
     * A big button: icon tile, title and a line under it, an arrow on the right. {@code primary} = filled with the
     * accent (one per screen). Disabled ones are dimmed and cannot be clicked.
     */
    public static boolean tile(String id, String title, String line, String icon, float x, float y, float w, float h,
                               boolean primary, boolean enabled) {
        boolean over = enabled && Kx.hover(id, x, y, w, h);
        float hv = Kx.fade(id + "#h", over, .15f);
        boolean down = enabled && Kx.isActive(id) && over;
        if (!enabled) Kx.pushAlpha(.45f);
        var m = Kx.c.getMatrices();
        m.pushMatrix();
        float s = down ? .98f : 1f;
        m.translate(Kx.px(x + w / 2), Kx.px(y + h / 2 - 2 * hv));
        m.scale(s, s);
        m.translate(-Kx.px(x + w / 2), -Kx.px(y + h / 2));
        float r = 18;
        if (primary && enabled) {
            Kx.shadow(x, y, w, h, r, 8, 24, 0x997C3AED);
            Kx.box(x, y, w, h, r, Kx.navOn(), 1, 0x59FFFFFF);
            Kx.gloss(x, y, w, h, r);
        } else {
            Kx.shadow(x, y, w, h, r, 8, 22, 0x59000000);
            Kx.box(x, y, w, h, r, Kx.grad(160, GLASS_TOP, GLASS_BOTTOM), 1, over ? 0x80C4B5FD : 0x33FFFFFF);
        }
        if (hv > 0) Kx.rect(x, y, w, h, r, (Math.round(hv * (primary ? 0x26 : 0x1A)) << 24) | 0xFFFFFF);
        float tile = Math.min(40, h - 16);
        Kx.box(x + 12, y + (h - tile) / 2, tile, tile, 12, Kx.solid(primary && enabled ? 0x40FFFFFF : 0x29FFFFFF), 0, 0);
        float is = tile * .5f;
        Kx.icon(icon, x + 12 + (tile - is) / 2, y + (h - is) / 2, is, 2f, 0xFFFFFFFF);
        float tx = x + 12 + tile + 14, ts = Kx.sz(15), ss = Kx.sz(12);
        float room = w - (tx - x) - 16 - 16 - 8;
        if (line == null || line.isEmpty()) {
            Kx.text(Kx.fit(title, room, ts, 800), tx, y + (h - ts) / 2 - 1, ts, 800, 0xFFFFFFFF);
        } else {
            float block = ts + 4 + ss, topY = y + (h - block) / 2 - 1;
            Kx.text(Kx.fit(title, room, ts, 800), tx, topY, ts, 800, 0xFFFFFFFF);
            Kx.text(Kx.fit(line, room, ss, 500), tx, topY + ts + 4, ss, 500, primary && enabled ? 0xF0FFFFFF : SUB);
        }
        Kx.icon(IC_CHEVRON, x + w - 16 - 16, y + (h - 16) / 2, 16, 2.2f, primary && enabled ? 0xE6FFFFFF : 0x99FFFFFF);
        m.popMatrix();
        if (!enabled) { Kx.popAlpha(); return false; }
        return Kx.area(id, x, y, w, h);
    }

    /** A smaller button: icon and label, centred. {@code danger} = a red edge (Delete). */
    public static boolean action(String id, String label, String icon, float x, float y, float w, float h,
                                 boolean primary, boolean danger, boolean enabled) {
        boolean over = enabled && Kx.hover(id, x, y, w, h);
        float hv = Kx.fade(id + "#h", over, .15f);
        boolean down = enabled && Kx.isActive(id) && over;
        if (!enabled) Kx.pushAlpha(.45f);
        var m = Kx.c.getMatrices();
        if (down) { m.pushMatrix(); m.translate(Kx.px(x + w / 2), Kx.px(y + h / 2)); m.scale(.97f, .97f); m.translate(-Kx.px(x + w / 2), -Kx.px(y + h / 2)); }
        float r = 14;
        if (primary && enabled) {
            Kx.shadow(x, y, w, h, r, 6, 20, 0x997C3AED);
            Kx.box(x, y, w, h, r, Kx.navOn(), 1, 0x59FFFFFF);
            Kx.gloss(x, y, w, h, r);
        } else {
            int edge = danger && over ? 0xCCF2575B : danger ? 0x66F2575B : over ? LINE_HOVER : LINE;
            Kx.box(x, y, w, h, r, Kx.grad(160, 0xB8180F33, 0xC70D0720), 1, edge);
        }
        if (hv > 0) Kx.rect(x, y, w, h, r, (Math.round(hv * 0x1F) << 24) | 0xFFFFFF);
        float ts = Kx.sz(14), is = 18;
        float lw = Kx.textW(label, ts, 700);
        // the icon only where label and icon both fit; a narrow button keeps the word
        float gap = icon == null || lw + is + 10 > w - 20 ? 0 : is + 10;
        float room = w - 16 - gap;
        String shown = Kx.fit(label, room, ts, 700);
        float sw = Math.min(lw, room), sx = x + (w - sw - gap) / 2;
        int col = danger && over ? 0xFFFF9AA0 : 0xFFFFFFFF;
        if (gap > 0) Kx.icon(icon, sx, y + (h - is) / 2, is, 2f, col);
        Kx.text(shown, sx + gap, y + (h - ts) / 2, ts, 700, col);
        if (down) m.popMatrix();
        if (!enabled) { Kx.popAlpha(); return false; }
        return Kx.area(id, x, y, w, h);
    }

    /** The search box of a list screen, with its magnifier; returns the new text. */
    public static String search(String id, String value, String placeholder, float x, float y, float w) {
        float h = 46;
        Kx.shadow(x, y, w, h, 23, 6, 18, 0x40000000);
        String out = Kx.field(id, value, placeholder, x, y, w, h, 23, Kx.grad(160, GLASS_TOP, GLASS_BOTTOM), 64);
        return out;
    }

    /** A rounded picture slot (world or server icon) with the given texture, or the accent gradient when none. */
    public static void picture(net.minecraft.util.Identifier tex, float x, float y, float s, float r) {
        Kx.rect(x, y, s, s, r, Kx.grad(145, Kx.L2, Kx.ACC3));
        if (tex != null) {
            var m = Kx.c.getMatrices();
            m.pushMatrix();
            m.translate(Kx.px(x), Kx.px(y));
            m.scale(Kx.px(s) / 64f, Kx.px(s) / 64f);
            Kx.c.drawTexture(net.minecraft.client.gl.RenderPipelines.GUI_TEXTURED, tex, 0, 0, 0f, 0f, 64, 64, 64, 64, Kx.raw(0xFFFFFFFF));
            m.popMatrix();
        }
        Kx.outline(x, y, s, s, r, 1, 0x4DFFFFFF);
    }

    /**
     * Width of the details column of the list screens (worlds, servers): 360 on a wide window, down to 280, so the list
     * keeps at least 400.
     */
    public static float sideW() {
        return Math.clamp(Kx.W - 2 * M - 24 - 400, 280, 360);
    }
}
