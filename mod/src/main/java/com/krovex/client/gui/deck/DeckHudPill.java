package com.krovex.client.gui.deck;

import com.krovex.client.gui.deck.DeckType.Style;
import net.minecraft.client.gui.DrawContext;

/** The small note above the crosshair after a HUD layout switch: its name, and a dot for every layout of the config. */
public final class DeckHudPill {
    private DeckHudPill() {}

    /** {@code index} of {@code count} is shown; {@code ageMs} runs to {@code lifeMs}, then it is gone. */
    public static void draw(DrawContext context, String name, int index, int count, long ageMs, long lifeMs) {
        boolean calm = DeckAnim.reduced();
        float in = calm ? 1 : ease(ageMs / 180f), out = calm ? 1 : ease((lifeMs - ageMs) / 260f);
        float a = Math.min(in, out);
        if (a <= .01f) return;
        DeckTheme.refresh();
        DeckGfx.setFrameExtraLeft(0);
        DeckGfx.begin(context, 0, 0);
        try {
            float[] win = DeckGfx.window();
            boolean one = count < 2;
            String text = one ? "Only one HUD layout" : name;
            String hint = one ? "Add more in HUD Editor > Layouts" : null;
            float h = 44, dot = 7, step = 14, wide = 20;
            float tw = DeckType.width(Style.NAME, text);
            float right = one ? DeckType.width(Style.LABEL, hint) : (count - 1) * step + wide;
            float w = 16 + 18 + 11 + tw + 18 + right + 18;
            // between the top widgets and the crosshair: free in every ready-made layout, clear of the action bar and hotbar
            float x = win[0] + (win[2] - w) / 2, y = win[1] + win[3] * .32f - h / 2;
            DeckGfx.pushAlpha(a);
            DeckGfx.pushOffset(0, (1 - in) * 10);
            try {
                float r = h / 2, cy = y + h / 2;
                DeckGfx.shadow(x, y, w, h, r, 0, 10, 28, DeckTheme.a(DeckTheme.INK, .5));
                DeckGfx.box(x, y, w, h, r, DeckFx.panelFill(), DeckTheme.LINE_2, DeckTheme.CARD_INSET);
                DeckGfx.icon(DeckIcons.CAT_PAGES, x + 16, cy - 9, 18, 2, DeckTheme.a(DeckTheme.palette().hoverBorder(), 1));
                DeckType.draw(Style.NAME, text, x + 45, cy, DeckTheme.TEXT);
                float dx = x + w - 18 - right;
                if (one) DeckType.draw(Style.LABEL, hint, dx, cy, DeckTheme.TEXT_2);
                else {
                    // the long dot glides to the layout in use, pushing the others along
                    float at = calm ? index : DeckAnim.smooth("hudpill:at", index).to(index, 240);
                    for (int i = 0; i < count; i++) {
                        float near = Math.max(0, 1 - Math.abs(i - at));
                        float before = Math.clamp(i - at, 0, 1);
                        float bx = dx + i * step + before * (wide - dot);
                        float bw = dot + near * (wide - dot);
                        DeckGfx.box(bx, cy - dot / 2, bw, dot, dot / 2, DeckControls.solid(DeckTheme.a(0xFFFFFF, .28)), 0, 0);
                        if (near > .01f) DeckGfx.box(bx, cy - dot / 2, bw, dot, dot / 2,
                                DeckControls.solid(DeckTheme.a(DeckTheme.palette().hoverBorder(), near)), 0, 0);
                    }
                }
            } finally {
                DeckGfx.popOffset();
                DeckGfx.popAlpha();
            }
        } finally {
            DeckGfx.end();
        }
    }

    private static float ease(float t) {
        t = Math.clamp(t, 0, 1);
        return 1 - (1 - t) * (1 - t) * (1 - t);
    }
}
