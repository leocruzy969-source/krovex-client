package com.krovex.client.gui.kx.screens;

import com.krovex.client.gui.kx.Kx;
import it.unimi.dsi.fastutil.objects.Object2BooleanMap;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.client.gui.widget.CyclingButtonWidget;
import net.minecraft.client.resource.language.I18n;
import net.minecraft.resource.ResourcePackProfile;

import java.util.ArrayList;
import java.util.List;

/**
 * Experiments (vanilla's ExperimentsScreen): one card per experiment. The switches press vanilla's own buttons and Done
 * is vanilla's, so its "are you sure" question and the reload of the world's data are unchanged.
 */
public final class KxExperiments {
    private KxExperiments() {}

    record Card(String id, String name, String about, boolean on, Runnable flip) {}

    @SuppressWarnings("unchecked")
    public static void draw(Screen s, float age) {
        Object2BooleanMap<ResourcePackProfile> map = KxHost.field(s, Object2BooleanMap.class);
        if (map == null) throw new IllegalStateException("not the vanilla screen Krovex knows");   // KxPaintOver then shows vanilla's
        List<ClickableWidget> buttons = KxVideoScreen.deep(s).stream().filter(b -> b instanceof CyclingButtonWidget<?>).toList();
        List<Card> cards = new ArrayList<>();
        map.forEach((p, on) -> {                                          // vanilla makes its buttons in this same order
            ClickableWidget b = buttons.size() == map.size() ? buttons.get(cards.size()) : null;
            String key = "dataPack." + p.getId() + ".name";
            cards.add(new Card(p.getId(), I18n.hasTranslation(key) ? I18n.translate(key) : p.getDisplayName().getString(), p.getDescription().getString(), on,
                    () -> { if (b == null || !KxHost.press(b)) map.put(p, !on); }));
        });
        int press = paint(cards, age);
        if (press == 1) KxHost.press(s, "gui.done");
        if (press == 2) KxHost.press(s, "gui.cancel");
    }

    /** Draws the menu. Returns 1 = Done, 2 = Cancel. */
    static int paint(List<Card> cards, float age) {
        float w0 = KxHost.fitPanel(760, 732)[2] - 2 * KxWorldForms.PAD, textW = w0 - 12 - 16 - 14 - 56 - 16;
        String warn = "These features are not finished, so things might break. They can\u2019t be turned off once the world is made.";
        List<String> warning = Kx.wrap(warn, w0 - 58, 13, 600);
        float warnH = warning.size() * 18 + 19, total = -10;
        float[] hs = new float[cards.size()];
        for (int i = 0; i < hs.length; i++) {
            hs[i] = 34 + Math.max(1, Kx.wrap(cards.get(i).about(), textW, 13, 500).size()) * 17 + 14;
            total += hs[i] + 10;
        }
        KxWorldForms.Frame f = KxWorldForms.open("Experiments", "Try features Minecraft is still working on", 760,
                26 + 68 + warnH + 14 + Math.max(60, total) + 14 + 52 + 26, 0, age);
        float x = f.x(), w = f.w(), y = f.y();
        Kx.rect(x, y, w, warnH, 14, 0x26F59E0B);
        Kx.outline(x, y, w, warnH, 14, 1, 0x99F59E0B);
        Kx.textBoxC("!", x + 22, y + (warnH - 18) / 2, 18, 800, 0xFFFBBF24);
        KxWorldForms.lines(warning, x + 42, y + 12, 18, 13, 600, 0xFFFDE68A);
        y += warnH + 14;
        float h = f.bottom() - y;
        if (cards.isEmpty()) Kx.textC("There are no experiments in this version", x + w / 2, y + 20, 14, 500, KxWorldForms.SUB, Kx.Font.BODY);
        boolean scrolls = total > h + 1;
        float cy = y - Kx.beginScroll("ex-list", x, y, w, h, scrolls ? total : h), cw = scrolls ? w - 12 : w;
        for (int i = 0; i < hs.length; i++) {
            Card c = cards.get(i);
            if (cy + hs[i] > y && cy < y + h) {
                String id = "ex-" + c.id();
                KxWorldForms.row(id, x, cy, cw, hs[i], false, true);
                KxWorldForms.line(c.name(), x + 16, cy + 13, textW, 15, 700, 0xFFFFFFFF);
                KxWorldForms.lines(Kx.wrap(c.about(), textW, 13, 500), x + 16, cy + 36, 17, 13, 500, KxWorldForms.SUB);
                boolean flip = Kx.toggle(id + "#t", x + cw - 14 - 56, cy + (hs[i] - 44) / 2, c.on()) != c.on();
                if (Kx.area(id, x, cy, cw, hs[i]) || flip) c.flip().run();
            }
            cy += hs[i] + 10;
        }
        Kx.endScroll();
        float bw = (w - 10) / 2;
        int press = 0;
        if (KxHost.btn("ex-done", "Done", x, f.by(), bw, 52, true, true)) press = 1;
        if (KxHost.btn("ex-cancel", "Cancel", x + bw + 10, f.by(), bw, 52, false, true)) press = 2;
        Kx.endEnter();
        return press;
    }
}
