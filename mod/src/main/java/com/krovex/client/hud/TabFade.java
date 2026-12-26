package com.krovex.client.hud;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.PlayerListEntry;
import net.minecraft.scoreboard.ScoreboardDisplaySlot;

import java.awt.Rectangle;
import java.util.HashMap;
import java.util.Map;

/**
 * HUD modules that sit where the Tab player list opens fade out while Tab is held and come back when it is let go.
 * Every widget reports where it was drawn last frame ({@link #seen}); the Tab list's area is estimated like vanilla
 * lays it out (up to 20 rows per column, head + name + ping per entry, header and footer lines); the Krovex look knows it.
 */
public final class TabFade {
    private TabFade() {}

    private static final Map<String, Rectangle> LAST = new HashMap<>();
    private static final Map<String, Float> ALPHA = new HashMap<>();
    private static long lastNanos, frameNanos;
    private static Rectangle tab;
    private static float dt;

    public static void seen(String id, Rectangle r) { if (r != null) LAST.put(id, r); }

    /** Once per HUD frame, before the widgets. */
    public static void frame(MinecraftClient mc, int sw) {
        long now = System.nanoTime();
        dt = lastNanos == 0 ? 0f : Math.min(.1f, (now - lastNanos) / 1e9f);
        lastNanos = now;
        frameNanos = now;
        TabList.on();                                     // in every frame: VanillaHUD has to know before the key is down
        tab = shown(mc) ? estimate(mc, sw) : null;
    }

    /** The alpha multiplier for widget {@code id} this frame (1 = untouched). */
    public static float alpha(String... ids) {
        float out = HudLayouts.fade();                    // 1, except for the moment of a HUD layout switch
        for (String id : ids) {
            Rectangle r = LAST.get(id);
            float target = tab != null && r != null && r.intersects(tab) ? 0f : 1f;
            float a = ALPHA.getOrDefault(id, 1f);
            a = target + (a - target) * (float) Math.exp(-dt * 14f);
            if (Math.abs(a - target) < .01f) a = target;
            ALPHA.put(id, a);
            out = Math.min(out, a);
        }
        return out;
    }

    private static boolean shown(MinecraftClient mc) {
        if (mc.player == null || mc.world == null || !mc.options.playerListKey.isPressed()) return false;
        var objective = mc.world.getScoreboard().getObjectiveForSlot(ScoreboardDisplaySlot.LIST);
        return !(mc.isInSingleplayer() && mc.player.networkHandler.getListedPlayerListEntries().size() <= 1 && objective == null);
    }

    private static Rectangle estimate(MinecraftClient mc, int sw) {
        Rectangle ours = TabList.area(mc, sw);
        if (ours != null) return ours;
        var entries = mc.player.networkHandler.getListedPlayerListEntries();
        int n = Math.min(80, Math.max(1, entries.size()));
        int maxW = 0, i = 0;
        for (PlayerListEntry e : entries) {
            if (i++ >= 80) break;
            maxW = Math.max(maxW, mc.textRenderer.getWidth(mc.inGameHud.getPlayerListHud().getPlayerName(e)));
        }
        int rows = n, cols = 1;
        while (rows > 20) { cols++; rows = (n + cols - 1) / cols; }
        int colW = maxW + 9 + 13 + 12;
        int w = Math.min(cols * colW + (cols - 1) * 5, sw - 50) + 16;
        int h = 10 + rows * 9 + 40;                       // header / footer lines are not known: leave room for a few
        return new Rectangle(sw / 2 - w / 2, 0, w, h);
    }
}
