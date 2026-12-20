package com.krovex.client.gui.kx.menu;

import com.krovex.client.gui.kx.Kx;
import com.krovex.client.gui.kx.Kx.Pill;
import com.krovex.client.gui.kx.KxBind;
import com.krovex.client.gui.kx.KxKeys;
import com.krovex.client.gui.kx.KxPrefs;
import com.krovex.client.modules.ModuleDefinition;
import com.krovex.client.modules.ModuleRegistry;
import net.minecraft.client.option.KeyBinding;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Keybinds (Main.dc.html isKeys): a banner that names any key two modules share (amber border), then every module
 * with its key chip (amber when shared, plus the warning mark in Colour-blind friendly mode) and a Set button that
 * opens that module's settings.
 */
final class KeybindsPage implements Page {
    @Override
    public void draw(KxMenuScreen menu, float x, float y, float w, float h, float t) {
        List<ModuleDefinition> mods = ModuleRegistry.all();
        Map<String, List<String>> used = new LinkedHashMap<>();
        int bound = 0;
        for (ModuleDefinition d : mods) {
            KeyBinding b = KxKeys.binding(d.id());
            if (b == null || b.isUnbound()) continue;
            bound++;
            used.computeIfAbsent(b.getBoundKeyTranslationKey(), k -> new ArrayList<>()).add(d.displayName());
        }
        if (bound == 0) {          // States.dc.html "Keybinds · empty"
            if (Ui.state("kb-empty", "Keybinds · empty", false, "No keys set",
                    "No module has a key yet. Open a module and set one in its settings.", "Go to modules", x + w / 2, y + h * .4f, 420))
                menu.go("Modules");
            return;
        }
        List<String> clash = new ArrayList<>();
        for (var e : used.entrySet()) if (e.getValue().size() > 1) clash.add(e.getKey());
        StringBuilder banner = new StringBuilder();
        if (clash.isEmpty()) banner.append("No shared keys · ").append(bound).append(bound == 1 ? " module has a key" : " modules have a key");
        else {
            banner.append("Shared key: ");
            for (int i = 0; i < clash.size(); i++) {
                if (i > 0) banner.append(" · ");
                String k = clash.get(i);
                banner.append(net.minecraft.client.util.InputUtil.fromTranslationKey(k).getLocalizedText().getString())
                        .append(" (").append(String.join(", ", used.get(k))).append(")");
            }
        }
        boolean cb = KxPrefs.get().colourBlind;
        Kx.enter(t, .5f, 12, .97f, x + w / 2, y + 24);
        Kx.glass(x, y, w, 48, 22);
        if (!clash.isEmpty()) Kx.outline(x, y, w, 48, 22, 2, 0xFFFBBF24);
        String bt = (clash.isEmpty() || !cb ? "" : "⚠ ") + banner;
        Kx.text(Kx.fit(bt, w - 290, 14, 700), x + 18, y + 16, 14, 700, 0xFFFFFFFF);
        Kx.textR("Keys are set inside each module", x + w - 18, y + 17, Kx.sz(13), 500, Kx.SUB);
        Kx.endEnter();

        float gy = y + 48 + 10, gh = y + h - gy;
        int rows = (mods.size() + 1) / 2;
        float rh = Math.max(52, Math.min(64, (gh - (rows - 1) * 10) / rows));
        float cw = (w - 10) / 2;
        float off = Kx.beginScroll("kb-list", x - 4, gy - 4, w + 8, gh + 8, rows * (rh + 10) + 8);
        for (int i = 0; i < mods.size(); i++) {
            ModuleDefinition d = mods.get(i);
            float rx = x + (i % 2) * (cw + 10), ry = gy + (i / 2) * (rh + 10) - off;
            Kx.enter(t - Math.min(i * .6f * .045f, .8f), .5f, 12, .97f, rx + cw / 2, ry + rh / 2);
            Kx.glass(rx, ry, cw, rh, 22);
            KeyBinding b = KxKeys.binding(d.id());
            boolean bad = b != null && !b.isUnbound() && used.getOrDefault(b.getBoundKeyTranslationKey(), List.of()).size() > 1;
            String note = d.displayName();
            if (bad) {
                List<String> others = new ArrayList<>(used.get(b.getBoundKeyTranslationKey()));
                others.remove(d.displayName());
                note = (cb ? "⚠ " : "") + "Shared with " + String.join(", ", others);
            } else note = ModuleSpecs.category(d);
            Kx.textBox(Kx.fit(d.displayName(), cw - 200, 15, 800), rx + 16, ry + rh / 2 - 17, 15, 800, 0xFFFFFFFF);
            Kx.textBox(Kx.fit(note, cw - 200, Kx.sz(12), 500), rx + 16, ry + rh / 2 + 3, Kx.sz(12), 500, 0xFFE6DEFB);
            String key = KxBind.name(b);
            float sw = Kx.textW("Set", 13, 700) + 28;
            float kw = Kx.chipW(key, 11);
            Kx.chip(key, rx + cw - 16 - sw - 8 - kw, ry + (rh - (Kx.sz(11) + 10)) / 2, bad ? 0xFFB45309 : Kx.CHIP, 11);   // chip is sz + 10 high
            if (Kx.pill("kb-set-" + d.id(), "", rx + cw - 16 - sw, ry + (rh - 36) / 2, sw, 36, Pill.GLASS, 12, true))
                menu.jump("Modules", () -> Pages.openModule(menu, d.id()));
            Kx.textBoxC("Set", rx + cw - 16 - sw / 2, ry + (rh - Kx.sz(13)) / 2, Kx.sz(13), 700, 0xFFFFFFFF);
            Kx.endEnter();
        }
        Kx.endScroll();
    }
}
