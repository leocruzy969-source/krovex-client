package com.krovex.client.gui.kx.menu;

import com.krovex.client.gui.kx.Kx;
import com.krovex.client.gui.kx.KxAccount;
import com.krovex.client.gui.kx.KxPrefs;
import com.krovex.client.modules.ModuleRegistry;
import com.krovex.client.stats.KxStats;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.entity.model.EntityModelLayers;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.entity.player.PlayerSkinType;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * Profile (Main.dc.html isAcct): the player's real skin as a 3D model (slow spin, turn left/right, Pause/Spin), name,
 * account badge, the privacy line and Reset stats; on the right the local play stats. Empty state until there is data.
 * The design's "Preview: Online/Offline" button and its sample numbers are mockup-only and not built.
 */
final class ProfilePage implements Page {
    private float angle = 20f;           // degrees, the auto spin adds to it
    private boolean paused;
    private PlayerEntityModel wide, slim;

    @Override
    public void draw(KxMenuScreen menu, float x, float y, float w, float h, float t) {
        float lw = 300;
        Kx.enter(t, .5f, 12, .97f, x + lw / 2, y + h / 2);
        skinCard(x, y, lw, h);
        Kx.endEnter();
        float rx = x + lw + 14, rw = w - lw - 14;
        stats(rx, y, rw, h, t);
    }

    // ------------------------------------------------------------------ skin card

    private void skinCard(float x, float y, float w, float h) {
        Kx.glass(x, y, w, h, 26);
        Ui.label("YOUR SKIN", x + 18, y + 18);
        boolean def = KxAccount.defaultSkin();
        String chip = def ? "Default skin" : "Your skin";
        Kx.chip(chip, x + w - 18 - Kx.chipW(chip, 11), y + 14);
        float sh = Math.min(270, h - 300);
        float sy = y + 44;
        // soft glow under the feet
        Kx.blob(x + w / 2, sy + sh * .86f, 150, 6, 0x8CC4B5FD);
        if (!Kx.reduced() && !paused) angle += Kx.dt * 360f / 14f;        // one turn every 14 s (design: skinspin 14s)
        drawSkin(x + w / 2 - 70, sy, 140, sh - 18);
        if (def && !KxAccount.online()) Kx.textC("Offline accounts use the default skin", x + w / 2, sy + sh - 12, 11, 600, Kx.SUB, Kx.Font.BODY);
        else if (def) Kx.textC("Your skin could not be loaded, showing the default", x + w / 2, sy + sh - 12, 11, 600, Kx.SUB, Kx.Font.BODY);
        float by = sy + sh + 10;
        float pw = Kx.textW(paused ? "Spin" : "Pause", 13, 700) + 36, aw = 48;
        float bx = x + (w - (aw * 2 + pw + 16)) / 2;
        if (Ui.smallPill("skin-left", "←", bx, by, aw, 36)) { paused = true; angle -= 45; }
        if (Ui.smallPill("skin-pause", paused ? "Spin" : "Pause", bx + aw + 8, by, pw, 36)) paused = !paused;
        if (Ui.smallPill("skin-right", "→", bx + aw + 8 + pw + 8, by, aw, 36)) { paused = true; angle += 45; }
        // name, badge, privacy
        float ny = y + h - 18 - 32 - 8 - 32 - 8 - 40;
        Kx.head(Kx.fit(KxAccount.name(), w - 36, 22, 700), x + 18, ny, 22, 700, 0xFFFFFFFF);
        Kx.text("Minecraft player", x + 18, ny + 28, Kx.sz(13), 500, Kx.SUB);
        boolean online = KxAccount.online();
        String badge = online ? "Microsoft account · Online" : "Offline account";
        float bw = Kx.textW(badge, 12, 700) + 24 + 16;
        float cy = y + h - 18 - 32 - 8 - 32;
        Kx.box(x + 18, cy, bw, 30, 8, Kx.solid(Kx.CHIP), 1, 0x33FFFFFF);
        Kx.rectRaw(x + 18 + 12, cy + 10.5f, 9, 9, 4.5f, online ? 0xFF34D399 : 0xFF9CA3AF);
        Kx.text(badge, x + 18 + 12 + 9 + 7, cy + 8, 12, 700, 0xFFFFFFFF);
        float py = y + h - 18 - 32;
        float rsw = Kx.textW("Reset stats", 12, 700) + 28;
        String privacy = "Stats stay on this PC and are never sent anywhere.";
        int lines = Kx.wrap(privacy, w - 36 - rsw - 8, 12, 500).size();
        // centred on the Reset stats pill, and never below the card's bottom edge
        float ptop = Math.min(py + 16 - lines * 12 * 1.3f / 2, y + h - 10 - lines * 12 * 1.3f);
        Kx.para(privacy, x + 18, ptop, w - 36 - rsw - 8, 12, 500, Kx.SUB, 1.3f);
        if (Ui.smallPill("stats-reset", "Reset stats", x + w - 18 - rsw, py, rsw, 32))
            Kx.confirmDanger("Reset your play stats?", "Playtime, sessions and activity are cleared. Your settings, profiles and keybinds are not touched. This can not be undone.",
                    "Reset stats", () -> { KxStats.reset(); Kx.toast("Stats reset"); });
    }

    /** The real player model with the real skin (or the default skin), drawn by Minecraft's own skin renderer. */
    private void drawSkin(float x, float y, float w, float h) {
        var mc = MinecraftClient.getInstance();
        var skin = KxAccount.skin();
        if (wide == null) {
            var models = mc.getLoadedEntityModels();
            wide = new PlayerEntityModel(models.getModelPart(EntityModelLayers.PLAYER), false);
            // (yarn names two fields PLAYER_SLIM; the model layer is "minecraft:player_slim#main")
            slim = new PlayerEntityModel(models.getModelPart(new net.minecraft.client.render.entity.model.EntityModelLayer(
                    net.minecraft.util.Identifier.ofVanilla("player_slim"), "main")), true);
        }
        PlayerEntityModel model = skin.model() == PlayerSkinType.SLIM ? slim : wide;
        float g = Kx.guiScale();
        int x1 = Math.round(Kx.px(x) / g), y1 = Math.round(Kx.px(y) / g), x2 = Math.round(Kx.px(x + w) / g), y2 = Math.round(Kx.px(y + h) / g);
        float scale = .97f * (y2 - y1) / 2.125f;
        Kx.c.getMatrices().pushMatrix();
        Kx.c.getMatrices().scale(g, g);                       // back to GUI units for the entity element
        Kx.c.addPlayerSkin(model, skin.body().texturePath(), scale, -8f, angle, -1.0625f, x1, y1, x2, y2);
        Kx.c.getMatrices().popMatrix();
    }

    // ------------------------------------------------------------------ stats

    private void stats(float x, float y, float w, float h, float t) {
        Map<String, Object> d = KxStats.data();
        double total = num(d, "total");
        if (total < 60) {
            Kx.enter(t - .07f, .5f, 12, .97f, x + w / 2, y + h / 2);
            Ui.state("stats-empty", "Profile · empty", false, "Play a bit and your stats show up here",
                    "Krovex counts your playtime, sessions and the modules you use, on this PC only.", null, x + w / 2, y + h * .4f, 460);
            Kx.endEnter();
            return;
        }
        Kx.text("Your account and your time in Krovex", x, y + 4, Kx.sz(13), 500, Kx.SUB);
        float gy = y + 28;
        Map<String, Object> days = map(d, "days");
        LocalDate today = LocalDate.now();
        double todaySec = days.get(today.toString()) instanceof Number n ? n.doubleValue() : 0;
        int sessions = (int) num(d, "sessions");
        int[] streak = streak(days, today);
        String favSky = top(map(d, "skies"));
        // ---------------- four tiles
        float tw = (w - 36) / 4, th = 104;
        String[][] tiles = {
                {"TODAY", dur(todaySec), "since the day started", "M12 3a9 9 0 1 0 0 18a9 9 0 0 0 0-18zM12 7v5l3 2"},
                {"TOTAL", dur(total), "across " + sessions + (sessions == 1 ? " session" : " sessions"), "M4 4h7v7H4zM13 4h7v7h-7zM4 13h7v7H4zM13 13h7v7h-7z"},
                {"STREAK", streak[0] + (streak[0] == 1 ? " day" : " days"), "best: " + streak[1] + (streak[1] == 1 ? " day" : " days") + " in a row", "M12 3c1 4 5 5 5 10a5 5 0 0 1-10 0c0-2 1-3 2-4 0 2 1 3 2 3 0-3-1-5 1-9z"},
                {"FAVOURITE", favSky == null ? "Vanilla" : favSky, "your most used sky", "M12 3l2.6 5.6 6.1.7-4.5 4.2 1.2 6L12 16.5 6.6 19.5l1.2-6L3.3 9.3l6.1-.7z"}};
        for (int i = 0; i < 4; i++) {
            float tx = x + i * (tw + 12);
            Kx.enter(t - .07f * (i + 1), .5f, 12, .97f, tx + tw / 2, gy + th / 2);
            Kx.glass(tx, gy, tw, th, 22);
            Ui.label(tiles[i][0], tx + 16, gy + 14);
            Kx.icon(tiles[i][3], tx + tw - 16 - 16, gy + 12, 16, 0xFFC9BCF2);
            Kx.head(Kx.fit(tiles[i][1], tw - 32, 26, 700), tx + 16, gy + 42, 26, 700, 0xFFFFFFFF);
            Kx.text(Kx.fit(tiles[i][2], tw - 32, Kx.sz(12), 500), tx + 16, gy + th - 14 - 14, Kx.sz(12), 500, Kx.SUB);
            Kx.endEnter();
        }
        gy += th + 12;
        // ---------------- this session + kills / deaths
        int sk = KxStats.sessionKills(), sd = KxStats.sessionDeaths();
        int tk = (int) num(d, "kills"), td = (int) num(d, "deaths");
        String[][] combat = {
                {"THIS SESSION", dur(KxStats.sessionSeconds()), "since you joined this world"},
                {"KILLS", Integer.toString(sk), tk + " in total"},
                {"DEATHS", Integer.toString(sd), td + " in total"},
                {"K/D", kd(sk, sd), "all time: " + kd(tk, td)}};
        float ch = 88;
        for (int i = 0; i < 4; i++) {
            float tx = x + i * (tw + 12);
            Kx.enter(t - .07f * (i + 1) - .1f, .5f, 12, .97f, tx + tw / 2, gy + ch / 2);
            Kx.glass(tx, gy, tw, ch, 22);
            Ui.label(combat[i][0], tx + 16, gy + 12);
            Kx.head(Kx.fit(combat[i][1], tw - 32, 22, 700), tx + 16, gy + 35, 22, 700, 0xFFFFFFFF);
            Kx.text(Kx.fit(combat[i][2], tw - 32, Kx.sz(12), 500), tx + 16, gy + ch - 12 - 14, Kx.sz(12), 500, Kx.SUB);
            Kx.endEnter();
        }
        gy += ch + 12;
        // ---------------- week bars + heatmap
        float hw = (w - 12) / 2, hh = Math.min(200, (y + h - gy - 12) / 2);
        Kx.enter(t - .28f, .5f, 12, .97f, x + hw / 2, gy + hh / 2);
        Kx.glass(x, gy, hw, hh, 22);
        Ui.label("PLAYTIME THIS WEEK", x + 16, gy + 14);
        double week = 0;
        double[] bars = new double[7];
        for (int i = 0; i < 7; i++) { LocalDate dd = today.minusDays(6 - i); bars[i] = days.get(dd.toString()) instanceof Number n ? n.doubleValue() : 0; week += bars[i]; }
        Kx.head(dur(week), x + 16, gy + 42, 26, 700, 0xFFFFFFFF);   // below the label (26 px head rises above its y)
        Kx.text(dur(week / 7) + " a day on average", x + 16 + Kx.textW(dur(week), 26, 700, Kx.Font.HEAD) + 10, gy + 52, Kx.sz(12), 500, Kx.SUB);
        double maxBar = 1;
        for (double b : bars) maxBar = Math.max(maxBar, b);
        float barArea = hh - 42 - 36 - 14 - 18, bw = (hw - 32 - 6 * 10) / 7, by = gy + hh - 14 - 18;
        for (int i = 0; i < 7; i++) {
            LocalDate dd = today.minusDays(6 - i);
            float bh = Math.max(4, (float) (bars[i] / maxBar) * barArea);
            float bx = x + 16 + i * (bw + 10);
            boolean isToday = i == 6;
            Kx.box(bx, by - bh, bw, bh, 6, isToday ? Kx.grad(180, 0xFFF3E8FF, Kx.L2) : Kx.grad(180, Kx.L2, Kx.ACC2), 0, 0);
            Kx.textC(dd.getDayOfWeek().getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.ENGLISH).substring(0, 2),
                    bx + bw / 2, by + 4, 11, 700, isToday ? 0xFFFFFFFF : Kx.SUB2, Kx.Font.BODY);
            if (Kx.over(bx, by - bh, bw, bh)) Kx.tip(dur(bars[i]), bx, by - bh, false);
        }
        Kx.endEnter();
        float hx = x + hw + 12;
        Kx.enter(t - .32f, .5f, 12, .97f, hx + hw / 2, gy + hh / 2);
        Kx.glass(hx, gy, hw, hh, 22);
        Ui.label("ACTIVITY, LAST 12 WEEKS", hx + 16, gy + 14);
        float cell = Math.min(13, (hh - 34 - 30 - 6 * 4) / 7);
        double maxDay = 1;
        int activeDays = 0;
        LocalDate start = today.minusDays(83);
        for (int i = 0; i < 84; i++) { double v = days.get(start.plusDays(i).toString()) instanceof Number n ? n.doubleValue() : 0; maxDay = Math.max(maxDay, v); if (v > 0) activeDays++; }
        for (int i = 0; i < 84; i++) {
            double v = days.get(start.plusDays(i).toString()) instanceof Number n ? n.doubleValue() : 0;
            float cx = hx + 16 + (i / 7) * (cell + 4), cy = gy + 36 + (i % 7) * (cell + 4);
            int col = v <= 0 ? 0x14FFFFFF : (Math.round((float) (.25 + .75 * Math.min(1, v / maxDay)) * 255) << 24) | 0xC4B5FD;
            Kx.rect(cx, cy, cell, cell, 4, col);
        }
        float sx = hx + 16 + 12 * (cell + 4) + 10;
        double longest = Math.max(num(d, "longest"), KxStats.sessionSeconds());
        String[][] side = {{"Active days", Integer.toString(activeDays)}, {"Longest session", dur(longest)}, {"Average session", dur(sessions == 0 ? 0 : total / sessions)}};
        for (int i = 0; i < 3; i++) {
            Kx.text(side[i][0], sx, gy + 36 + i * 38, 11, 500, Kx.SUB);
            Kx.text(side[i][1], sx, gy + 36 + i * 38 + 14, 15, 800, 0xFFFFFFFF);
        }
        float ky = gy + hh - 14 - 12;
        Kx.text("Less", hx + 16, ky, 11, 500, Kx.SUB2);
        float kx = hx + 16 + Kx.textW("Less", 11, 500) + 5;
        float[] alphas = {0, .3f, .6f, 1};
        for (int i = 0; i < 4; i++) { Kx.rect(kx, ky + 1, 11, 11, 3, i == 0 ? 0x14FFFFFF : (Math.round(alphas[i] * 255) << 24) | 0xC4B5FD); kx += 16; }
        Kx.text("More", kx, ky, 11, 500, Kx.SUB2);
        Kx.endEnter();
        gy += hh + 12;
        // ---------------- most used modules + where you play
        float bh = y + h - gy;
        Kx.enter(t - .36f, .5f, 12, .97f, x + hw / 2, gy + bh / 2);
        Kx.glass(x, gy, hw, bh, 22);
        Ui.label("MOST USED MODULES", x + 16, gy + 14);
        List<Map.Entry<String, Object>> mods = sorted(map(d, "modules"));
        double maxMod = mods.isEmpty() ? 1 : ((Number) mods.get(0).getValue()).doubleValue();
        for (int i = 0; i < Math.min(5, mods.size()); i++) {
            var e = mods.get(i);
            var def = ModuleRegistry.byId(e.getKey());
            String name = def == null ? e.getKey() : def.displayName();
            float ry = gy + 38 + i * 24;
            Kx.text(Integer.toString(i + 1), x + 16, ry, 12, 800, Kx.SUB2);
            Kx.text(Kx.fit(name, 120, 13, 700), x + 36, ry, 13, 700, 0xFFFFFFFF);
            float barX = x + 36 + 128, barW = hw - 36 - 128 - 16 - 56;
            Kx.rect(barX, ry + 4, barW, 8, 4, 0x1AFFFFFF);
            double v = ((Number) e.getValue()).doubleValue();
            Kx.box(barX, ry + 4, Math.max(8, barW * (float) (v / maxMod)), 8, 4, Kx.grad(90, Kx.L2, 0xFFE9D5FF), 0, 0);
            Kx.textR(dur(v), x + hw - 16, ry, 12, 500, Kx.SUB);
        }
        Kx.endEnter();
        Kx.enter(t - .4f, .5f, 12, .97f, hx + hw / 2, gy + bh / 2);
        Kx.glass(hx, gy, hw, bh, 22);
        Ui.label("WHERE YOU PLAY", hx + 16, gy + 14);
        Map<String, Object> where = map(d, "where");
        double sp = num(where, "sp"), mp = num(where, "mp"), both = Math.max(1, sp + mp);
        float barW = hw - 32, spW = (float) (sp / both) * barW;
        Kx.clip(hx + 16, gy + 36, barW, 14);
        Kx.rect(hx + 16, gy + 36, barW, 14, 7, 0xFFC4B5FD);
        if (spW > 0) Kx.box(hx + 16, gy + 36, spW, 14, 0, Kx.grad(90, Kx.L2, 0xFF8B5CF6), 0, 0);
        Kx.unclip();
        Kx.text("Singleplayer", hx + 16, gy + 58, 13, 800, 0xFFFFFFFF);
        Kx.text(Math.round(sp / both * 100) + "% · " + dur(sp), hx + 16 + Kx.textW("Singleplayer ", 13, 800), gy + 58, Kx.sz(13), 500, Kx.SUB);
        String mpLabel = Math.round(mp / both * 100) + "% · " + dur(mp);
        Kx.textR(mpLabel, hx + hw - 16, gy + 58, Kx.sz(13), 500, Kx.SUB);
        Kx.text("Multiplayer", hx + hw - 16 - Kx.textW(mpLabel, Kx.sz(13), 500) - 6 - Kx.textW("Multiplayer", 13, 800), gy + 58, 13, 800, 0xFFFFFFFF);
        String topServer = top(map(d, "servers")), topWorld = top(map(d, "worlds")), usual = top(map(d, "timeOfDay"));
        String[][] grid = {{"Top server", topServer == null ? "None yet" : com.krovex.client.features.StreamerMode.place(topServer)}, {"Top world", topWorld == null ? "None yet" : topWorld},
                {"Usual time", usual == null ? "-" : usual}, {"Packs made", Integer.toString((int) num(d, "packsMade"))}};
        for (int i = 0; i < 4; i++) {
            float cx = hx + 16 + (i % 2) * ((hw - 32) / 2 + 7), cy = gy + 84 + (i / 2) * 40;
            Kx.text(grid[i][0], cx, cy, 11, 500, Kx.SUB);
            Kx.text(Kx.fit(grid[i][1], (hw - 32) / 2 - 10, 13, 800), cx, cy + 14, 13, 800, 0xFFFFFFFF);
        }
        Kx.endEnter();
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> map(Map<String, Object> d, String key) {
        return d.get(key) instanceof Map<?, ?> m ? (Map<String, Object>) m : Map.of();
    }

    private static double num(Map<String, Object> m, String k) { return m.get(k) instanceof Number n ? n.doubleValue() : 0; }

    private static List<Map.Entry<String, Object>> sorted(Map<String, Object> m) {
        List<Map.Entry<String, Object>> l = new ArrayList<>();
        for (var e : m.entrySet()) if (e.getValue() instanceof Number) l.add(e);
        l.sort(Comparator.comparingDouble((Map.Entry<String, Object> e) -> ((Number) e.getValue()).doubleValue()).reversed());
        return l;
    }

    private static String top(Map<String, Object> m) {
        var l = sorted(m);
        return l.isEmpty() ? null : l.get(0).getKey();
    }

    /** {current streak, best streak} in days with any play, ending today (or yesterday if today has none yet). */
    private static int[] streak(Map<String, Object> days, LocalDate today) {
        int best = 0, run = 0;
        LocalDate first = today.minusDays(400);
        for (LocalDate dd = first; !dd.isAfter(today); dd = dd.plusDays(1)) {
            if (days.containsKey(dd.toString())) { run++; best = Math.max(best, run); } else run = 0;
        }
        int cur = 0;
        LocalDate dd = days.containsKey(today.toString()) ? today : today.minusDays(1);
        while (days.containsKey(dd.toString())) { cur++; dd = dd.minusDays(1); }
        return new int[] {cur, best};
    }

    private static String kd(int kills, int deaths) {
        if (deaths == 0) return kills == 0 ? "-" : Integer.toString(kills);
        return String.format(java.util.Locale.ROOT, "%.2f", kills / (double) deaths);
    }

    static String dur(double seconds) {
        long m = Math.round(seconds / 60);
        if (m < 60) return m + "m";
        return (m / 60) + "h " + String.format("%02d", m % 60) + "m";
    }
}
