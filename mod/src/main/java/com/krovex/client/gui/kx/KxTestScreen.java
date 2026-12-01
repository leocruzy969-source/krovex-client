package com.krovex.client.gui.kx;

import com.krovex.client.gui.kx.Kx.Pill;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;

/**
 * Stage A test bench: every component of the glass toolkit on one screen (glass panel, gloss, pills, toggles with
 * glow, chips, sliders, text field, tooltip, toast, confirm dialog, stagger entrance, tab-switch fade, accent and
 * accessibility switches). Opened with the client command /krovexui test.
 */
public final class KxTestScreen extends KxScreen {
    private boolean t1 = true, t2;
    private float s1 = 60, s2 = 100;
    private String field = "";
    private int tab;
    private long tabAt = System.nanoTime();
    private int fps;
    private long fpsAt = System.nanoTime(), frames;

    public KxTestScreen(Screen parent) { super(Text.literal("Krovex components"), parent); }

    @Override
    protected void ui() {
        frames++;
        if (System.nanoTime() - fpsAt > 1_000_000_000L) { fps = (int) frames; frames = 0; fpsAt = System.nanoTime(); }
        KxPrefs p = KxPrefs.get();
        float a = age();
        float x = 32, y = 32, w = Kx.W - 64, h = Kx.H - 64;
        Kx.enter(a, .45f, 0, .94f, Kx.W / 2, Kx.H / 2);
        Kx.glass(x, y, w, h, 34, Kx.grad(160, 0x8C28125A, 0x9E160934));
        Kx.head("Components", x + 28, y + 24, 28, 500, 0xFFFFFFFF);
        Kx.text("Every piece of the glass toolkit. FPS " + fps + (p.reduceBlur ? " (blur off)" : " (blur on)"), x + 28, y + 62, 14, 500, Kx.SUB);

        // column 1: buttons and chips
        float cx = x + 28, cy = y + 100;
        String[] tabs = {"General", "Accessibility", "Share"};
        float tx = cx;
        for (int i = 0; i < tabs.length; i++) {
            float tw = Kx.textW(tabs[i], 14, 700) + 32;
            if (Kx.pill("tab" + i, tabs[i], tx, cy, tw, 40, tab == i ? Pill.PRIMARY : Pill.SOFT)) { tab = i; tabAt = System.nanoTime(); }
            tx += tw + 8;
        }
        cy += 56;
        float tabAge = (System.nanoTime() - tabAt) / 1e9f;
        Kx.enter(tabAge, .5f, 12, .97f, cx + 200, cy + 60);
        Kx.glass(cx, cy, 400, 120, 22);
        Kx.text("Tab " + tabs[tab] + " content fades in like a page switch", cx + 18, cy + 18, 14, 700, 0xFFFFFFFF);
        Kx.chip("R-SHIFT", cx + 18, cy + 46);
        Kx.chip("HUD", cx + 100, cy + 46);
        Kx.chip("Shared key", cx + 160, cy + 46, 0xFFB45309, 11);
        Kx.endEnter();
        cy += 140;
        if (Kx.pill("b1", "Glass pill", cx, cy, 130, 44, Pill.GLASS)) Kx.toast("Glass pill clicked");
        if (Kx.pill("b2", "Primary", cx + 140, cy, 120, 44, Pill.PRIMARY)) Kx.toast("Primary clicked");
        if (Kx.pill("b3", "White", cx + 270, cy, 110, 44, Pill.WHITE)) Kx.toast("White clicked");
        cy += 54;
        if (Kx.pill("b4", "Dark gloss", cx, cy, 130, 44, Pill.DARK)) Kx.toast("Dark clicked");
        if (Kx.pill("b5", "Ghost", cx + 140, cy, 120, 44, Pill.GHOST)) Kx.toast("Ghost clicked");
        Kx.pill("b6", "Disabled", cx + 270, cy, 110, 44, Pill.GLASS, 22, false);
        cy += 54;
        if (Kx.pill("b7", "Reset to default", cx, cy, 180, 44, Pill.SOFT)) Kx.confirmReset("This test value goes back to its default.", () -> { s1 = 60; Kx.toast("Reset to default"); });
        if (Kx.hover("tipbtn", cx + 190, cy, 190, 44)) Kx.tip("Tooltips look like this: dark glass, 12px.", cx + 190, cy, false);
        Kx.pill("tipbtn", "Hover for a tooltip", cx + 190, cy, 190, 44, Pill.GLASS);

        // column 2: toggles, sliders, field, staggered cards
        float rx = x + 470, ry = y + 100;
        String[] names = {"Reduce animations", "Reduce blur", "Larger text", "High contrast", "Colour-blind friendly", "Monochrome"};
        for (int i = 0; i < names.length; i++) {
            Kx.enter(a - i * .045f, .5f, 12, .97f, rx + 200, ry + 22);
            Kx.glass(rx, ry, 400, 50, 18);
            Kx.text(names[i], rx + 16, ry + 16, 14, 700, 0xFFFFFFFF);
            boolean v = switch (i) {
                case 0 -> p.reduceAnimations; case 1 -> p.reduceBlur; case 2 -> p.largerText; case 3 -> p.highContrast;
                case 4 -> p.colourBlind; default -> Kx.mono();
            };
            boolean nv = Kx.toggle("tg" + i, rx + 400 - 70, ry + 3, v);
            if (nv != v) {
                switch (i) {
                    case 0 -> p.reduceAnimations = nv; case 1 -> p.reduceBlur = nv; case 2 -> p.largerText = nv;
                    case 3 -> p.highContrast = nv; case 4 -> p.colourBlind = nv; default -> p.theme = nv ? KxPrefs.MONO : KxPrefs.PURPLE;
                }
                p.save();
            }
            Kx.endEnter();
            ry += 58;
        }
        Kx.text("Accent hue " + p.hue + "°", rx, ry + 4, 14, 700, 0xFFFFFFFF);
        float hue = Kx.slider("hue", rx, ry + 22, 400, 32, 0, 359, 1, p.hue);
        if ((int) hue != p.hue) { p.hue = (int) hue; p.theme = p.hue == 0 ? KxPrefs.PURPLE : KxPrefs.CUSTOM; p.save(); }
        ry += 60;
        Kx.text("Menu size " + p.menuScale + "%", rx, ry + 4, 14, 700, 0xFFFFFFFF);
        float ms = Kx.slider("ms", rx, ry + 22, 400, 32, 80, 130, 5, p.menuScale);
        if (!Kx.dragging("ms") && (int) ms != p.menuScale) { p.menuScale = (int) ms; p.save(); }
        ry += 60;
        field = Kx.field("f1", field, "Type here", rx, ry, 400, 44, 22, null, 64);

        // column 3: ring, icons, blob
        float qx = x + w - 260, qy = y + 100;
        Kx.blob(qx + 110, qy + 110, 160, 40, 0x59E879F9);
        Kx.ring(qx + 20, qy + 20, 180, 12, 1, 0x40FFFFFF);
        Kx.ring(qx + 20, qy + 20, 180, 12, s1 / 100.0, 0xFFFFFFFF);
        Kx.textC(Math.round(s1) + "%", qx + 110, qy + 95, 32, 700, 0xFFFFFFFF, Kx.Font.HEAD);
        s1 = Kx.slider("s1", qx, qy + 220, 220, 32, 0, 100, 1, s1);
        t1 = Kx.toggle("t1", qx, qy + 260, t1);
        t2 = Kx.toggle("t2", qx + 70, qy + 260, t2);
        String[] icons = {"M3 11l9-8 9 8v9a1 1 0 0 1-1 1h-5v-6h-6v6H4a1 1 0 0 1-1-1z", "M7 18a4 4 0 0 1 0-8a5 5 0 0 1 9.6-1.5A4.5 4.5 0 0 1 17 18z",
                "M9 18V5l11-2v13M9 18a3 3 0 1 1-6 0a3 3 0 0 1 6 0zM20 16a3 3 0 1 1-6 0a3 3 0 0 1 6 0z", "M12 3a9 9 0 1 0 0 18a9 9 0 0 0 0-18zM12 11v5M12 8h.01"};
        for (int i = 0; i < icons.length; i++) Kx.icon(icons[i], qx + i * 34, qy + 320, 18, 0xFFFFFFFF);
        s2 = Kx.slider("s2", qx, qy + 350, 220, 32, 35, 100, 1, s2);
        Kx.text(Math.round(s2) + "%", qx + 230, qy + 358, 14, 700, 0xFFFFFFFF);

        if (Kx.pill("close", "Close", x + w - 150, y + 24, 122, 44, Pill.DARK)) close();
        Kx.endEnter();
    }
}
