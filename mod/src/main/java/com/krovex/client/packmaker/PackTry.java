package com.krovex.client.packmaker;

import com.krovex.client.gui.kx.Kx;
import com.krovex.client.gui.kx.menu.KxMenuScreen;
import com.krovex.client.stats.KxStats;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * The Pack Maker's "Try it" banner (Main.dc.html pmTrying): after Try it the pack is on and the menu is closed; this
 * banner stays at the bottom of the screen with Keep and Undo. It is drawn on the HUD while playing and on top of any
 * other screen (press Esc to get the mouse and click it there). Undo puts the player's previous enabled pack list
 * back exactly, and removes the zip again if Try it created it.
 */
public final class PackTry {
    private PackTry() {}

    private static boolean active;
    private static String name, file;
    private static List<String> previous = List.of();
    private static Path created;
    private static Path deleteLater;
    private static long deleteUntil;
    private static boolean pressedOnBanner;
    /** Last drawn button rectangles (design units) and the units they were drawn with. */
    private static float[] keepR, undoR;
    private static float lastU = 1, lastGui = 2;

    public static boolean active() { return active; }

    static void begin(String packName, String fileName, List<String> enabledBefore, Path createdFile) {
        active = true;
        name = packName;
        file = fileName;
        previous = new ArrayList<>(enabledBefore);
        created = createdFile;
    }

    public static void register() {
        HudRenderCallback.EVENT.register((ctx, tick) -> {
            if (active && MinecraftClient.getInstance().currentScreen == null) draw(ctx, -1, -1, false);
        });
        ScreenEvents.AFTER_INIT.register((client, screen, w, h) -> {
            ScreenEvents.afterRender(screen).register((s, ctx, mx, my, delta) -> {
                if (!active || s instanceof KxMenuScreen) return;
                ctx.createNewRootLayer();
                draw(ctx, mx, my, true);
            });
            ScreenMouseEvents.allowMouseClick(screen).register((s, click) -> {
                if (!active || s instanceof KxMenuScreen) return true;
                float x = (float) (click.x() * lastGui / lastU), y = (float) (click.y() * lastGui / lastU);
                if (in(keepR, x, y)) { pressedOnBanner = true; keep(); return false; }
                if (in(undoR, x, y)) { pressedOnBanner = true; undo(); return false; }
                return true;
            });
            ScreenMouseEvents.allowMouseRelease(screen).register((s, click) -> {
                if (!pressedOnBanner) return true;
                pressedOnBanner = false;
                return false;
            });
        });
        ClientTickEvents.END_CLIENT_TICK.register(c -> {
            if (deleteLater == null) return;
            try {
                Files.deleteIfExists(deleteLater);
                deleteLater = null;
            } catch (Exception e) {
                if (System.currentTimeMillis() > deleteUntil) deleteLater = null;     // still locked after a minute: leave it
            }
        });
    }

    private static boolean in(float[] r, float x, float y) { return r != null && x >= r[0] && y >= r[1] && x < r[0] + r[2] && y < r[1] + r[3]; }

    static void keep() {
        if (!active) return;
        active = false;
        KxStats.packMade();
        Kx.toast(name + " stays on");
    }

    static void undo() {
        if (!active) return;
        active = false;
        var mc = MinecraftClient.getInstance();
        var mgr = mc.getResourcePackManager();
        mgr.scanPacks();
        mgr.setEnabledProfiles(previous);
        mc.options.refreshResourcePacks(mgr);
        if (created != null) {
            // the game lets go of the zip once the reload is done: delete it then (retried for up to a minute)
            deleteLater = created;
            deleteUntil = System.currentTimeMillis() + 60_000;
        }
        Kx.toast("Back to your old packs");
    }

    private static void draw(DrawContext ctx, int mouseX, int mouseY, boolean screenOpen) {
        Kx.beginOverlay(ctx, 810f);
        try {
            lastU = Kx.u;
            lastGui = Kx.guiScale();
            float mx = mouseX * lastGui / lastU, my = mouseY * lastGui / lastU;
            float w = Math.min(620, Kx.W - 32), h = 72;
            String sub = "You are seeing it in game now. Keep it on, or undo to go back to your old packs.";
            if (!screenOpen) sub += " Press Esc to use the buttons.";
            float textW = w - 20 - 16 - 14 - 2 * 14 - keepW() - undoW();
            List<String> lines = Kx.wrap(sub, textW, Kx.sz(13), 500);
            h = Math.max(72, 14 + 20 + lines.size() * Kx.sz(13) * 1.35f + 14);
            float x = (Kx.W - w) / 2, y = 28;           // top of the screen: never over the hotbar or chat
            Kx.glass(x, y, w, h, 22, Kx.grad(160, 0xF0401E8C, 0xF51A0B3D));
            float ty = y + (h - (20 + lines.size() * Kx.sz(13) * 1.35f)) / 2;
            Kx.text(Kx.fit("Trying " + name, textW, 15, 800), x + 20, ty, 15, 800, 0xFFFFFFFF);
            for (int i = 0; i < lines.size(); i++) Kx.text(lines.get(i), x + 20, ty + 21 + i * Kx.sz(13) * 1.35f, Kx.sz(13), 500, Kx.SUB);
            float ux = x + w - 16 - undoW(), kx = ux - 14 - keepW(), by = y + (h - 44) / 2;
            keepR = new float[] {kx, by, keepW(), 44};
            undoR = new float[] {ux, by, undoW(), 44};
            Kx.box(kx, by, keepW(), 44, 22, Kx.on(), 0, 0);
            Kx.gloss(kx, by, keepW(), 44, 22);
            Kx.glass(ux, by, undoW(), 44, 22);
            if (screenOpen && in(keepR, mx, my)) Kx.rect(kx, by, keepW(), 44, 22, 0x2EFFFFFF);
            if (screenOpen && in(undoR, mx, my)) Kx.rect(ux, by, undoW(), 44, 22, 0x2EFFFFFF);
            Kx.textC("Keep", kx + keepW() / 2, by + (44 - Kx.sz(14)) / 2, Kx.sz(14), 700, 0xFFFFFFFF, Kx.Font.BODY);
            Kx.textC("Undo", ux + undoW() / 2, by + (44 - Kx.sz(14)) / 2, Kx.sz(14), 700, 0xFFFFFFFF, Kx.Font.BODY);
        } finally {
            Kx.endOverlay();
        }
    }

    private static float keepW() { return Kx.textW("Keep", Kx.sz(14), 700) + 44; }
    private static float undoW() { return Kx.textW("Undo", Kx.sz(14), 700) + 44; }

    /** The file name being tried (for the page). */
    public static String file() { return file; }
}
