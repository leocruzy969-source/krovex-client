package com.krovex.client.gui.kx.menu;

import com.krovex.client.KrovexClientMod;
import com.krovex.client.gui.kx.Kx;
import com.krovex.client.gui.kx.Kx.Pill;
import com.krovex.client.gui.kx.KxPaint.Gradient;
import com.krovex.client.modules.ModuleDefinition;
import com.krovex.client.modules.ModuleRegistry;
import com.krovex.client.modules.ModuleState;
import com.krovex.client.sky.SkyRenderer;

import java.util.ArrayList;
import java.util.List;

/** Home (Main.dc.html isHome): hero with the modules ring, sky card, favourites, now playing, HUD profile. */
final class HomePage implements Page {
    @Override
    public void draw(KxMenuScreen menu, float x, float y, float w, float h, float t) {
        var store = KrovexClientMod.moduleStateStore();
        List<ModuleDefinition> all = ModuleRegistry.all();
        int on = 0;
        List<ModuleDefinition> favs = new ArrayList<>();
        for (ModuleDefinition d : all) {
            ModuleState s = store.stateFor(d.id());
            if (s.enabled()) on++;
            if (s.favorite() && favs.size() < 6) favs.add(d);
        }

        // ---------------- top row (280 high)
        float topH = Math.min(280, h * .5f), skyW = 300, heroW = w - skyW - 18;
        Kx.enter(t, .5f, 12, .97f, x + heroW / 2, y + topH / 2);
        Kx.shadow(x, y, heroW, topH, 28, 22, 50, 0x8C5B21B6);
        Kx.box(x, y, heroW, topH, 28, Kx.gradStops(140, new int[] {Kx.L2, 0xFF8B5CF6, Kx.ACC2, Kx.ACC3}, new double[] {0, .35, .75, 1}), 1, 0x59FFFFFF);
        Kx.rect(x + 20, y, heroW - 40, 1, 0, 0x99FFFFFF);
        Kx.gloss(x, y, heroW, topH, 28);
        float ring = Math.min(180, topH - 48);
        float textW = Math.min(430, heroW - 60 - ring - 24);
        float ty = y + topH / 2 - 92;
        Kx.head("Your game, tuned", x + 30, ty, 28, 500, 0xFFFFFFFF);
        float yw = Kx.textW("your", 28, 500, Kx.Font.BODY) + Kx.textW(" ", 28, 500, Kx.Font.HEAD);
        Kx.text("your", x + 30, ty + 34, 28, 500, 0xFFFFFFFF);   // the design's serif italic "your": body font here
        Kx.head("way", x + 30 + yw, ty + 34, 28, 500, 0xFFFFFFFF);
        float py = ty + 34 + 34 + 12;
        py += Kx.para("Every module, sky and HUD element lives here. Nothing that touches combat, ever.", x + 30, py, textW, Kx.sz(14), 500, 0xFFF3EEFF, 1.5f);
        py += 16;
        float bw1 = Kx.textW("Browse modules", Kx.sz(14), 800) + 36, bw2 = Kx.textW("Pick a sky", Kx.sz(14), 700) + 36;
        if (Kx.pill("home-browse", "Browse modules", x + 30, py, bw1, 44, Pill.WHITE)) menu.go("Modules");
        if (Kx.pill("home-sky", "Pick a sky", x + 30 + bw1 + 10, py, bw2, 44, Pill.GHOST)) menu.go("Sky");
        float rx = x + heroW - 30 - ring, ry = y + (topH - ring) / 2;
        Kx.rect(rx + ring * 0.115f, ry + ring * 0.115f, ring * .77f, ring * .77f, ring * .385f, 0x59280C64);
        Kx.ring(rx + ring * 0.05f, ry + ring * 0.05f, ring * .9f, ring * 12 / 190f * 1.0f, 1, 0x40FFFFFF);
        float frac = Kx.approach("home-ring", all.isEmpty() ? 0 : (float) on / all.size(), .6f);
        if (frac > 0) Kx.ring(rx + ring * 0.05f, ry + ring * 0.05f, ring * .9f, ring * 12 / 190f, frac, 0xFFFFFFFF);
        Kx.textC(on + "/" + all.size(), rx + ring / 2, ry + ring / 2 - 24, 32, 700, 0xFFFFFFFF, Kx.Font.HEAD);
        Kx.textC("modules on", rx + ring / 2, ry + ring / 2 + 16, 12, 500, 0xFFF3EEFF, Kx.Font.BODY);
        Kx.endEnter();

        float sx = x + heroW + 18;
        Kx.enter(t - .07f, .5f, 12, .97f, sx + skyW / 2, y + topH / 2);
        Kx.glass(sx, y, skyW, topH, 28);
        Kx.head("Sky", sx + 18, y + 18, 15, 500, 0xFFFFFFFF);
        var skies = KrovexClientMod.skyPresetStore();
        int count = skies == null ? 0 : (int) skies.all().stream().filter(p -> !p.isVanilla()).count();
        Kx.textR(count + " presets", sx + skyW - 18, y + 20, Kx.sz(13), 500, Kx.SUB);
        float pvY = y + 18 + 20 + 12, pvH = topH - (pvY - y) - 12 - 44 - 18;
        var active = skies == null ? null : (skies.enabled() ? skies.active() : null);
        String skyName = active == null || active.isVanilla() ? "Vanilla (off)" : active.name();
        Gradient sky = SkyCards.gradient(active);
        SkyCards.picture(active, sx + 18, pvY, skyW - 36, pvH, 20);
        Kx.outline(sx + 18, pvY, skyW - 36, pvH, 20, 1, 0x4DFFFFFF);
        Kx.chip(skyName, sx + 30, pvY + pvH - 12 - 27, Kx.CHIP, 13);
        if (Kx.pill("home-presets", "All presets", sx + 18, y + topH - 18 - 44, skyW - 36, 44, Pill.GLASS, 14, true)) menu.go("Sky");
        Kx.endEnter();

        // ---------------- bottom row
        float by = y + topH + 18, bh = h - topH - 18, sideW = 300, favW = w - sideW - 14;
        Kx.enter(t - .14f, .5f, 12, .97f, x + favW / 2, by + bh / 2);
        Kx.glass(x, by, favW, bh, 22);
        Kx.head("Favourites", x + 18, by + 16, 15, 500, 0xFFFFFFFF);
        Kx.text(favs.isEmpty() ? "Star a module in Modules to pin it here" : "Your starred modules, one click away", x + 18, by + 38, Kx.sz(13), 500, Kx.SUB);
        float amW = Kx.textW("All modules", 13, 700) + 28;
        if (Kx.pill("home-allmods", "", x + favW - 18 - amW, by + 16, amW, 36, Pill.GLASS, 12, true)) menu.go("Modules");
        Kx.textC("All modules", x + favW - 18 - amW / 2, by + 16 + 11, Kx.sz(13), 700, 0xFFFFFFFF, Kx.Font.BODY);
        float gy = by + 16 + 44 + 12, gh = by + bh - 16 - gy, cw = (favW - 36 - 20) / 3, chh = (gh - 10) / 2;
        if (favs.isEmpty()) {
            Kx.outline(x + 18, gy, favW - 36, gh, 16, 1, 0x59FFFFFF);
            Kx.textC("No favourites yet. Star a module in Modules and it shows up here.", x + favW / 2, gy + gh / 2 - 8, Kx.sz(14), 500, Kx.SUB, Kx.Font.BODY);
        }
        for (int i = 0; i < favs.size(); i++) {
            ModuleDefinition d = favs.get(i);
            ModuleState s = store.stateFor(d.id());
            float cx = x + 18 + (i % 3) * (cw + 10), cy = gy + (i / 3) * (chh + 10);
            Kx.glass(cx, cy, cw, chh, 16);
            Kx.text(Kx.fit(d.displayName(), cw - 90, 15, 800), cx + 14, cy + chh / 2 - 17, 15, 800, 0xFFFFFFFF);
            Kx.text(Pages.keyName(d.id()), cx + 14, cy + chh / 2 + 3, Kx.sz(12), 500, Kx.SUB);
            if (Kx.rightClickOn("home-fav-ctx-" + d.id(), cx, cy, cw, chh)) menu.jump("Modules", () -> Pages.openModule(menu, d.id()));
            boolean nv = Kx.toggle("home-fav-" + d.id(), cx + cw - 14 - 56, cy + (chh - 44) / 2, s.enabled());
            if (nv != s.enabled()) Pages.setModule(d.id(), nv);
        }
        Kx.endEnter();

        float cx = x + favW + 14, half = (bh - 14) / 2;
        Kx.enter(t - .14f, .5f, 12, .97f, cx + sideW / 2, by + half / 2);
        var track = KrovexClientMod.spotifyNowPlayingClient() == null ? null : KrovexClientMod.spotifyNowPlayingClient().currentTrack().orElse(null);
        boolean playing = track != null && track.hasTrack();
        if (sideCard("home-music", cx, by, sideW, half, "Now playing",
                playing ? track.title() : "Nothing playing", playing ? track.artist() + " · open Music" : "Play a song in Spotify to see it here")) menu.go("Music");
        Kx.endEnter();
        Kx.enter(t - .21f, .5f, 12, .97f, cx + sideW / 2, by + half + 14 + half / 2);
        if (sideCard("home-profile", cx, by + half + 14, sideW, half, "HUD profile", Pages.activeProfileName(), "Click to switch profile"))
            Pages.cycleProfile();
        Kx.endEnter();
    }

    private static boolean sideCard(String id, float x, float y, float w, float h, String chip, String title, String sub) {
        boolean over = Kx.hover(id, x, y, w, h);
        float lift = Kx.fade(id + "#h", over, .15f);
        var m = Kx.c.getMatrices();
        m.pushMatrix();
        m.translate(0, Kx.px(-2 * lift));
        Kx.glass(x, y, w, h, 22);
        Kx.gloss(x, y, w, h, 22);
        if (lift > 0) Kx.rect(x, y, w, h, 22, (Math.round(lift * 0x1E) << 24) | 0xFFFFFF);
        Kx.chip(chip, x + 18, y + 16);
        Kx.text(Kx.fit(title, w - 36, 16, 800), x + 18, y + h - 16 - 18 - 22, 16, 800, 0xFFFFFFFF);
        Kx.text(Kx.fit(sub, w - 36, Kx.sz(13), 500), x + 18, y + h - 16 - 18, Kx.sz(13), 500, Kx.SUB);
        m.popMatrix();
        return Kx.area(id, x, y, w, h);
    }
}
