package com.krovex.client.hud;

import com.krovex.client.features.CombatHud;
import com.krovex.client.features.Features;
import com.krovex.client.features.Waypoints;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;

import java.awt.Rectangle;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Combo Counter, Reach Display, Direction HUD and Server Info, in the same glass look as the other HUD modules. */
final class CombatWidgets {
    private CombatWidgets() {}

    // 16-unit icons
    private static final String SWORDS = "M2 2h3l7 7 1-1 1 1-2 2 2 2-1 1-2-2-2 2-1-1 1-1-7-7z";
    private static final String RULER = "M1 5h14v6H1zM3 5v3h1V5zM6 5v2h1V5zM9 5v3h1V5zM12 5v2h1V5z";
    private static final String GLOBE = "M8 1A7 7 0 1 0 8 15A7 7 0 1 0 8 1ZM8 3A5 5 0 0 1 12.6 6H3.4A5 5 0 0 1 8 3ZM3 8h10A5 5 0 0 1 3 8Z";

    // ------------------------------------------------------------------ combo

    static Rectangle combo(DrawContext c, HudElementLayout layout, boolean editor) {
        int n = CombatHud.combo();
        if (n <= 0) {
            if (editor) n = 5;
            else if (Features.flag(CombatHud.COMBO, "hidezero", true)) return null;
        }
        String value = Integer.toString(n), label = "COMBO";
        float pop = editor ? 0 : CombatHud.comboPop();
        float[] m = HudWidgets.measure(c, layout, () -> new float[] {Glass.w(value, 16, 700), Glass.spacedW(label, 11, 600, .08f)});
        float w = Glass.quant(13 + 16 + 9 + m[0] + 9 + m[1] + 13), h = 36;
        float k = Glass.strength(CombatHud.COMBO);
        return Glass.place(c, layout, w, h, () -> {
            Glass.k = k;
            Glass.panel(0, 0, w, h, 12);
            if (pop > 0) Glass.outline(0, 0, w, h, 12, 1.5f, Glass.alpha(Glass.accent, pop));
            Glass.icon16(SWORDS, 13, 10, 16, HudContrast.accent());
            Glass.mid(value, 13 + 16 + 9, h / 2, 16, 700, pop > 0 ? Glass.mix(HudContrast.accent(), Glass.text, pop * .8f) : Glass.text);
            Glass.spaced(label, 13 + 16 + 9 + m[0] + 9, h / 2 + .5f, 11, 600, Glass.dim, .08f);
        });
    }

    // ------------------------------------------------------------------ totem pops

    static Rectangle pops(DrawContext c, HudElementLayout layout, boolean editor) {
        int me = CombatHud.myPops(), them = CombatHud.theirPops();
        String name = CombatHud.popName();
        if (editor) { if (me == 0 && them == 0) { me = 1; them = 2; } if (name.isEmpty()) name = "Steve"; }
        else if (me == 0 && them == 0 && Features.flag(CombatHud.POPS, "hidezero", true)) return null;
        String label = name.isEmpty() || !Features.flag(CombatHud.POPS, "name", true) ? "POPS" : "YOU : " + name.toUpperCase(Locale.ROOT);
        return HudWidgets.chip(c, layout, CombatHud.POPS, SWORDS, me + " : " + them, label);
    }

    // ------------------------------------------------------------------ reach

    static Rectangle reach(DrawContext c, HudElementLayout layout, boolean editor) {
        double r = CombatHud.reach();
        if (r < 0) {
            if (!editor) return null;
            r = 2.87;
        }
        int decimals = 1 + (int) Math.clamp(Math.round(Features.value(CombatHud.REACH, "decimals", 1)), 0, 2);
        return HudWidgets.chip(c, layout, CombatHud.REACH, RULER, String.format(Locale.ROOT, "%." + decimals + "f", r), "BLOCKS");
    }

    // ------------------------------------------------------------------ server info

    static Rectangle server(DrawContext c, MinecraftClient client, HudElementLayout layout, boolean editor) {
        String id = CombatHud.SERVER;
        boolean showAddr = Features.flag(id, "address", true), showPlayers = Features.flag(id, "players", true), showTps = Features.flag(id, "tps", true);
        String addr = null, players = null, tpsText = null;
        float tps = CombatHud.tps();
        if (showAddr) {
            var entry = client.getCurrentServerEntry();
            addr = client.isInSingleplayer() ? "Singleplayer" : entry != null && com.krovex.client.features.FriendWorld.is(entry.address) ? "Friend's world" : entry != null ? com.krovex.client.features.StreamerMode.address(entry.address) : client.world == null ? "play.example.net" : "Multiplayer";
        }
        if (showPlayers) {
            var net = client.getNetworkHandler();
            int n = net == null ? (editor ? 24 : -1) : net.getPlayerList().size();
            if (n >= 0) players = Integer.toString(n);
        }
        if (showTps) {
            if (tps < 0 && editor && client.world == null) tps = 19.8f;
            tpsText = tps < 0 ? "--" : String.format(Locale.ROOT, "%.1f", tps);
        }
        if (addr == null && players == null && tpsText == null) return null;
        final String a = addr, p = players, t = tpsText;
        final int tpsColour = !Features.flag(id, "quality", true) || tps < 0 || tps >= 18 ? Glass.text : HudContrast.warning(tps >= 15 ? 0xFFFBBF24 : 0xFFFF6B6B);
        float[] m = HudWidgets.measure(c, layout, () -> new float[] {
                a == null ? 0 : Math.min(260, Glass.w(a, 15, 700)),
                p == null ? 0 : Glass.w(p, 15, 700), Glass.spacedW("ONLINE", 11, 600, .08f),
                t == null ? 0 : Glass.w(t, 15, 700), Glass.spacedW("TPS", 11, 600, .08f)});
        float w0 = 13 + 16 + 9;
        if (a != null) w0 += m[0] + 14;
        if (p != null) w0 += m[1] + 7 + m[2] + 14;
        if (t != null) w0 += m[3] + 7 + m[4] + 14;
        float w = Glass.quant(w0 - 1), h = 36;
        float k = Glass.strength(id);
        return Glass.place(c, layout, w, h, () -> {
            Glass.k = k;
            Glass.panel(0, 0, w, h, 12);
            Glass.icon16(GLOBE, 13, 10, 16, HudContrast.accent());
            float x = 13 + 16 + 9;
            if (a != null) { Glass.mid(Glass.fit(a, 260, 15, 700), x, h / 2, 15, 700, Glass.text); x += m[0] + 14; }
            if (p != null) {
                Glass.mid(p, x, h / 2, 15, 700, Glass.text);
                Glass.spaced("ONLINE", x + m[1] + 7, h / 2 + .5f, 11, 600, Glass.dim, .08f);
                x += m[1] + 7 + m[2] + 14;
            }
            if (t != null) {
                Glass.mid(t, x, h / 2, 15, 700, tpsColour);
                Glass.spaced("TPS", x + m[3] + 7, h / 2 + .5f, 11, 600, Glass.dim, .08f);
            }
        });
    }

    // ------------------------------------------------------------------ direction strip

    private static final String[] POINTS = {"S", "SW", "W", "NW", "N", "NE", "E", "SE"};   // yaw 0 = south, +90 = west

    private static float wrap(float d) {
        d %= 360;
        if (d > 180) d -= 360;
        if (d < -180) d += 360;
        return d;
    }

    static Rectangle direction(DrawContext c, MinecraftClient client, HudElementLayout layout, boolean editor) {
        String id = "direction-hud";
        if (client.player == null && !editor) return null;
        float yaw = client.player == null ? 200 : client.player.getYaw(client.getRenderTickCounter().getTickProgress(false));
        boolean degrees = Features.flag(id, "degrees", true);
        float w = (float) Math.clamp(Features.value(id, "width", 360), 200, 700), h = degrees ? 54 : 40;
        final float span = 100;                       // degrees from the centre to either end
        // waypoints of this dimension, as bearings
        List<float[]> marks = new ArrayList<>();
        if (client.player != null && Features.flag(id, "waypoints", true) && Features.on(Waypoints.ID)) {
            String dim = Waypoints.currentDim();
            for (Waypoints.Point p : Waypoints.here()) {
                if (!p.dim().equals(dim)) continue;
                double dx = p.x() + .5 - client.player.getX(), dz = p.z() + .5 - client.player.getZ();
                if (dx * dx + dz * dz < 4) continue;
                float bearing = (float) Math.toDegrees(Math.atan2(-dx, dz));
                marks.add(new float[] {wrap(bearing - yaw), Waypoints.colourOf(p)});
                if (marks.size() >= 24) break;
            }
        }
        float k = Glass.strength(id);
        return Glass.place(c, layout, w, h, () -> {
            Glass.k = k;
            Glass.panel(0, 0, w, h, 12);
            float cx = w / 2, half = w / 2 - 14;
            for (int deg = 0; deg < 360; deg += 15) {
                float d = wrap(deg - yaw);
                if (Math.abs(d) > span) continue;
                float x = cx + d / span * half;
                float fade = Math.clamp((span - Math.abs(d)) / 30f, 0f, 1f);
                boolean named = deg % 45 == 0, main = deg % 90 == 0;
                if (named) {
                    String s = POINTS[deg / 45];
                    int col = s.equals("N") ? HudContrast.accent() : main ? Glass.text : Glass.dim;
                    Glass.centre(s, x, 15, main ? 15 : 11, main ? 800 : 600, Glass.alpha(col, fade));
                    Glass.rect(x - 1, 27, 2, 7, 1, Glass.alpha(Glass.text, fade * (main ? .9f : .55f)));
                } else {
                    Glass.rect(x - .5f, 29, 1, 5, 0, Glass.alpha(Glass.text, fade * .35f));
                }
            }
            for (float[] mk : marks) {
                if (Math.abs(mk[0]) > span) continue;
                float x = cx + mk[0] / span * half;
                float fade = Math.clamp((span - Math.abs(mk[0])) / 30f, 0f, 1f);
                Glass.rect(x - 3, 30, 6, 6, 3, Glass.alpha(0xFF000000 | (int) mk[1], fade));
            }
            // centre marker
            Glass.rect(cx - 1, 4, 2, 32, 1, Glass.alpha(Glass.accent, .9f));
            if (degrees) {
                int facing = Math.floorMod(Math.round(yaw + 180), 360);     // 0 = north, 90 = east
                Glass.centre(facing + "°", cx, 45, 11, 700, Glass.text);
            }
        });
    }
}
