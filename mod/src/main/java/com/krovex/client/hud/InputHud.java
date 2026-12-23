package com.krovex.client.hud;

import com.krovex.theme.KrovexTheme;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import org.lwjgl.glfw.GLFW;

/**
 * Keystrokes and the CPS chip in the redesign's look (RedesignModules.dc.html): Compact (W A S D + Space, default) or
 * Full (the left side of the keyboard + a mouse with live LEFT / RIGHT click counts). Layout = module value "layout"
 * (0 compact, 1 full), chosen in the module's settings.
 */
final class InputHud {
    private record Key(String label, int code, float width) {}

    private static Key key(String label, int code, float width) { return new Key(label, code, width); }

    private static final Key[][] FULL = {
            {key("Esc", GLFW.GLFW_KEY_ESCAPE, 44), key("1", GLFW.GLFW_KEY_1, 34), key("2", GLFW.GLFW_KEY_2, 34),
                    key("3", GLFW.GLFW_KEY_3, 34), key("4", GLFW.GLFW_KEY_4, 34), key("5", GLFW.GLFW_KEY_5, 34)},
            {key("Tab", GLFW.GLFW_KEY_TAB, 50), key("Q", GLFW.GLFW_KEY_Q, 34), key("W", GLFW.GLFW_KEY_W, 34),
                    key("E", GLFW.GLFW_KEY_E, 34), key("R", GLFW.GLFW_KEY_R, 34), key("T", GLFW.GLFW_KEY_T, 34)},
            {key("Caps", GLFW.GLFW_KEY_CAPS_LOCK, 56), key("A", GLFW.GLFW_KEY_A, 34), key("S", GLFW.GLFW_KEY_S, 34),
                    key("D", GLFW.GLFW_KEY_D, 34), key("F", GLFW.GLFW_KEY_F, 34), key("G", GLFW.GLFW_KEY_G, 34)},
            {key("Shift", GLFW.GLFW_KEY_LEFT_SHIFT, 68), key("Z", GLFW.GLFW_KEY_Z, 34), key("X", GLFW.GLFW_KEY_X, 34),
                    key("C", GLFW.GLFW_KEY_C, 34), key("V", GLFW.GLFW_KEY_V, 34)},
            {key("Ctrl", GLFW.GLFW_KEY_LEFT_CONTROL, 46), key("Alt", GLFW.GLFW_KEY_LEFT_ALT, 40), key("SPACE", GLFW.GLFW_KEY_SPACE, 120)}
    };
    private static final Key[][] COMPACT = {
            {key("W", GLFW.GLFW_KEY_W, 40)},
            {key("A", GLFW.GLFW_KEY_A, 40), key("S", GLFW.GLFW_KEY_S, 40), key("D", GLFW.GLFW_KEY_D, 40)},
            {key("SPACE", GLFW.GLFW_KEY_SPACE, 144)}
    };

    private InputHud() {}

    /** A number that changes whenever a key or mouse button is pressed or released (for Dynamic HUD). */
    static int activity(MinecraftClient client, int leftClicks, int rightClicks) {
        long window = client.getWindow().getHandle();
        int hash = 17;
        for (Key[] row : FULL) for (Key k : row) hash = hash * 31 + (GLFW.glfwGetKey(window, k.code()) == GLFW.GLFW_PRESS ? 1 : 0);
        hash = hash * 31 + GLFW.glfwGetMouseButton(window, 0) + 2 * GLFW.glfwGetMouseButton(window, 1);
        return hash * 31 + Math.min(1, leftClicks + rightClicks);
    }

    static boolean full() {
        return com.krovex.client.KrovexClientMod.moduleStateStore().stateFor("keystrokes").value("layout", 0) >= .5;
    }

    static void render(DrawContext context, MinecraftClient client, HudProfile profile, KrovexTheme theme, int left, int right,
                       java.util.Map<String, java.awt.Rectangle> bounds) {
        HudElementLayout keys = profile.layoutFor("keystrokes");
        HudElementLayout cps = profile.layoutFor("cps-counter");
        boolean showKeys = keys.visible() && KrovexHudOverlay.enabled("keystrokes");
        boolean showCps = cps.visible() && KrovexHudOverlay.enabled("cps-counter");
        java.awt.Rectangle keyRect = null;
        final int base = Glass.accent;                   // each module may use its own colour (ModuleColour)
        if (showKeys) {
            Glass.accent = com.krovex.client.features.ModuleColour.accent("keystrokes", base);
            HudContrast.begin("keystrokes", bounds == null);
            try { keyRect = full() ? drawFull(context, client, keys, left, right) : drawCompact(context, client, keys); }
            finally { Glass.accent = base; HudContrast.end("keystrokes", keyRect, bounds == null); }
            TabFade.seen("keystrokes", keyRect);
            if (bounds != null) bounds.put("keystrokes", keyRect);
        }
        if (showCps && keyRect != null && sameSpot(cps, keys)) {
            // both still at one saved spot (an old default): the chip sits just above the keystrokes, right-aligned
            int sw = context.getScaledWindowWidth(), sh = context.getScaledWindowHeight();
            int ch = Math.round(18 * cps.scale()), cw = Math.round(46 * cps.scale());
            HudElementLayout moved = new HudElementLayout("cps-counter");
            moved.dragTo(Math.max(0, keyRect.x + keyRect.width - cw), Math.max(0, keyRect.y - ch - 5), sw, sh, cw, ch, 0);
            moved.setScale(cps.scale());
            cps = moved;
        } else if (showCps && keyRect != null) {
            // never on top of the keystrokes (the shipped spot covered the SPACE bar at big GUI scales): dock beside them
            java.awt.Rectangle cr = HudWidgets.chipArea(context, cps, Integer.toString(left), "CPS");
            int sw = context.getScaledWindowWidth(), sh = context.getScaledWindowHeight();
            int[] at = HudElementLayout.dockBeside(new int[] {cr.x, cr.y, cr.width, cr.height},
                    new int[] {keyRect.x, keyRect.y, keyRect.width, keyRect.height}, sw, sh, Math.max(2, Math.round(7 * cps.scale())),
                    HudElementLayout.hotbarArea(sw, sh, 1f));
            if (at != null) {
                HudElementLayout moved = new HudElementLayout("cps-counter");
                moved.dragTo(at[0], at[1], sw, sh, cr.width, cr.height, 0);
                moved.setScale(cps.scale());
                cps = moved;
            }
        }
        if (showCps) {
            Glass.accent = com.krovex.client.features.ModuleColour.accent("cps-counter", base);
            java.awt.Rectangle r = null;
            HudContrast.begin("cps-counter", bounds == null);
            try { r = HudWidgets.chip(context, cps, "cps-counter", HudWidgets.CURSOR, Integer.toString(left), "CPS"); }
            finally { Glass.accent = base; HudContrast.end("cps-counter", r, bounds == null); }
            TabFade.seen("cps-counter", r);
            if (bounds != null) bounds.put("cps-counter", r);
        }
    }

    private static boolean sameSpot(HudElementLayout a, HudElementLayout b) {
        return a.anchor() == b.anchor() && Math.abs(a.offsetXFraction() - b.offsetXFraction()) < .005f
                && Math.abs(a.offsetYFraction() - b.offsetYFraction()) < .005f;
    }

    private static boolean down(long window, int code) {
        return code == GLFW.GLFW_KEY_ESCAPE ? false : GLFW.glfwGetKey(window, code) == GLFW.GLFW_PRESS;
    }

    /** One key cap (.k / .kd of the design). */
    private static void cap(float x, float y, float w, float h, float r, String label, float size, boolean pressed) {
        if (pressed) {
            y += 1;
            Glass.shadow(x, y, w, h, r, 16, Glass.alpha(Glass.accent, .7f));
            Glass.box(x, y, w, h, r, Glass.grad(180, Glass.mix(Glass.accent, 0xFFFFFFFF, .7f), Glass.accent),
                    Glass.mix(Glass.accent, 0xFFFFFFFF, .6f), 0);
            Glass.rect(x + r * .6f, y + 1, w - r * 1.2f, 1, .5f, 0x66FFFFFF);       // inset 0 1px 0 rgba(255,255,255,.4)
        } else {
            Glass.box(x, y, w, h, r, Glass.grad(180, 0x1FFFFFFF, 0x0AFFFFFF), 0x29FFFFFF, 0x40000000);
        }
        String fitted = Glass.fit(label, w - 6, size, 600);
        Glass.centre(fitted, x + w / 2, y + h / 2 - 1.5f, size, 600, pressed ? 0xFFFFFFFF : Glass.text);
    }

    static java.awt.Rectangle drawCompact(DrawContext c, MinecraftClient client, HudElementLayout layout) {
        long window = client.getWindow().getHandle();
        float w = 168, h = 12 + 40 + 6 + 40 + 6 + 34 + 12;
        float k = Glass.strength("keystrokes");
        return Glass.place(c, layout, w, h, () -> {
            Glass.k = k;
            Glass.panel(0, 0, w, h, 18);
            float y = 12;
            for (Key[] row : COMPACT) {
                float rowW = -6, rh = row[0].label().equals("SPACE") ? 34 : 40;
                for (Key key : row) rowW += key.width() + 6;
                float x = (w - rowW) / 2;
                for (Key key : row) {
                    cap(x, y, key.width(), rh, 10, key.label(), 13, down(window, key.code()));
                    x += key.width() + 6;
                }
                y += rh + 6;
            }
        });
    }

    static java.awt.Rectangle drawFull(DrawContext c, MinecraftClient client, HudElementLayout layout, int left, int right) {
        long window = client.getWindow().getHandle();
        float w = 416, h = 14 + 11 + 12 + 5 * 34 + 4 * 5 + 16;
        float k = Glass.strength("keystrokes");
        boolean lmb = GLFW.glfwGetMouseButton(window, 0) == GLFW.GLFW_PRESS, rmb = GLFW.glfwGetMouseButton(window, 1) == GLFW.GLFW_PRESS;
        return Glass.place(c, layout, w, h, () -> {
            Glass.k = k;
            Glass.panel(0, 0, w, h, 20);
            Glass.spaced("KEYSTROKES", 16, 14 + 5.5f, 11, 800, Glass.dim, .14f);
            float y = 14 + 11 + 12, keysRight = 16;
            for (Key[] row : FULL) {
                float x = 16;
                for (Key key : row) {
                    cap(x, y, key.width(), 34, 9, key.label(), 12, down(window, key.code()));
                    x += key.width() + 5;
                }
                keysRight = Math.max(keysRight, x - 5);
                y += 34 + 5;
            }
            // mouse column (104 wide): drawing 46 x 68, then LEFT / RIGHT counts
            float colX = w - 16 - 104, mxx = colX + (104 - 46) / 2f, myy = 14 + 11 + 12;
            float bx = mxx + 3, by = myy + 3, bw = 40, bh = 62;
            Glass.rect(bx, by, bw, bh, 20, 0x0FFFFFFF);
            int pressCol = Glass.alpha(Glass.accent, .75f);
            if (lmb) { Glass.clip(bx, by, 20, 26); Glass.rect(bx, by, bw, bh, 20, pressCol); Glass.unclip(); }
            if (rmb) { Glass.clip(bx + 20, by, 20, 26); Glass.rect(bx, by, bw, bh, 20, pressCol); Glass.unclip(); }
            Glass.outline(bx, by, bw, bh, 20, 1.6f, 0x59FFFFFF);
            Glass.rect(bx, by + 26 - .8f, bw, 1.6f, 0, 0x59FFFFFF);          // M3 29h40
            Glass.rect(bx + 20 - .8f, by, 1.6f, 26, 0, 0x59FFFFFF);          // M23 3v26
            Glass.rect(mxx + 20.5f, myy + 9, 5, 11, 2.5f, 0x8CFFFFFF);       // wheel
            float cy = myy + 68 + 14;
            float cx0 = colX + (104 - (48 + 4 + 48)) / 2f;
            countColumn(cx0 + 24, cy, Integer.toString(left), "LEFT", left > 0);
            countColumn(cx0 + 48 + 4 + 24, cy, Integer.toString(right), "RIGHT", right > 0);
        });
    }

    private static void countColumn(float cx, float top, String value, String label, boolean active) {
        Glass.centre(value, cx, top + 11, 22, 800, active ? HudContrast.white() : Glass.alpha(Glass.text, .7f));
        float lw = Glass.spacedW(label, 9, 700, .1f);
        Glass.spaced(label, cx - lw / 2, top + 22 + 6 + 4.5f, 9, 700, Glass.dim, .1f);
    }
}
