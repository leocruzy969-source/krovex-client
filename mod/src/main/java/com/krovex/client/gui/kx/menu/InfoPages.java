package com.krovex.client.gui.kx.menu;

import com.krovex.client.gui.kx.Kx;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.util.Util;

import java.net.URI;

/** Contact and About (Main.dc.html isContact / isAbout). */
final class InfoPages {
    private InfoPages() {}

    static final String DISCORD = "https://discord.gg/HZk2wXyQRu";
    static final String EMAIL = "apexmoto.com1@gmail.com";
    static final String SOURCE = "https://github.com/leocruzy969-source/krovex-client";

    static void open(String url) {
        try { Util.getOperatingSystem().open(URI.create(url)); }
        catch (RuntimeException e) { MinecraftClient.getInstance().keyboard.setClipboard(url); Kx.toast("Link copied"); }
    }

    static final class Contact implements Page {
        @Override
        public void draw(KxMenuScreen menu, float x, float y, float w, float h, float t) {
            float cw = (w - 14) / 2, ch = 220;
            Kx.enter(t, .5f, 12, .97f, x + cw / 2, y + ch / 2);
            card(x, y, cw, ch, "Discord", "Support tickets, updates and the Krovex Client community.");
            float by = y + ch - 24 - 44;
            float ow = Kx.textW("Open Discord", Kx.sz(14), 800) + 36;
            if (Kx.pill("ct-discord", "Open Discord", x + 24, by, ow, 44, Kx.Pill.WHITE)) open(DISCORD);
            if (Kx.pill("ct-copy", "Copy link", x + 24 + ow + 8, by, Kx.textW("Copy link", Kx.sz(14), 700) + 36, 44, Kx.Pill.GLASS)) {
                MinecraftClient.getInstance().keyboard.setClipboard(DISCORD);
                Kx.toast("Link copied");
            }
            Kx.endEnter();
            float rx = x + cw + 14;
            Kx.enter(t - .07f, .5f, 12, .97f, rx + cw / 2, y + ch / 2);
            card(rx, y, cw, ch, "Email", EMAIL);
            if (Kx.pill("ct-email", "Copy email", rx + 24, by, Kx.textW("Copy email", Kx.sz(14), 700) + 36, 44, Kx.Pill.GLASS)) {
                MinecraftClient.getInstance().keyboard.setClipboard(EMAIL);
                Kx.toast("Email copied");
            }
            Kx.endEnter();
        }

        private static void card(float x, float y, float w, float h, String title, String text) {
            Kx.glass(x, y, w, h, 22);
            Kx.gloss(x, y, w, h, 22);
            Kx.head(title, x + 24, y + 24, 20, 500, 0xFFFFFFFF);
            Kx.para(text, x + 24, y + 24 + 26 + 6, w - 48, Kx.sz(13), 500, Kx.SUB, 1.45f);
        }
    }

    static final class About implements Page {
        @Override
        public void draw(KxMenuScreen menu, float x, float y, float w, float h, float t) {
            String mod = FabricLoader.getInstance().getModContainer("krovex-client").map(c -> c.getMetadata().getVersion().getFriendlyString()).orElse("?");
            String loader = FabricLoader.getInstance().getModContainer("fabricloader").map(c -> c.getMetadata().getVersion().getFriendlyString()).orElse("?");
            float hh = 110;
            Kx.enter(t, .5f, 12, .97f, x + w / 2, y + hh / 2);
            Kx.box(x, y, w, hh, 28, Kx.gradStops(140, new int[] {Kx.L2, Kx.ACC2, Kx.ACC3}, new double[] {0, .7, 1}), 1, 0x59FFFFFF);
            Kx.gloss(x, y, w, hh, 28);
            Kx.head("KROVEX CLIENT", x + 28, y + 28, 30, 700, 0xFFFFFFFF);
            Kx.text("Krovex " + com.krovex.client.gui.kx.screens.KxUpdateScreen.labelAndNumber() + " · Minecraft 1.21.11 · Fabric Loader " + loader, x + 28, y + 28 + 38 + 6, 14, 500, 0xFFF3EEFF);
            Kx.endEnter();
            float ry = y + hh + 12, rh = 70;
            Kx.enter(t - .07f, .5f, 12, .97f, x + w / 2, ry + rh / 2);
            Kx.glass(x, ry, w, rh, 22);
            Kx.text("Not a cheat client", x + 18, ry + rh / 2 - 18, 15, 800, 0xFFFFFFFF);
            Kx.text("HUD, visual and quality-of-life features only. No combat assistance.", x + 18, ry + rh / 2 + 2, Kx.sz(13), 500, Kx.SUB);
            Kx.endEnter();
            ry += rh + 12;
            Kx.enter(t - .14f, .5f, 12, .97f, x + w / 2, ry + rh / 2);
            if (Ui.buttonRow("ab-source", "Source code", "Readable on GitHub · all rights reserved", "View source", x, ry, w, rh)) open(SOURCE);
            Kx.endEnter();
            ry += rh + 12;
            Kx.enter(t - .21f, .5f, 12, .97f, x + w / 2, ry + rh / 2);
            if (Ui.buttonRow("ab-update", "Updates", "The launcher updates itself when a new release is out.", "Check now", x, ry, w, rh))
                Kx.toast("The Krovex Launcher checks for a new version every time it starts");
            Kx.endEnter();
        }
    }
}
