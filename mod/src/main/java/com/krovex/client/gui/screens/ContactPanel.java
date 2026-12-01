package com.krovex.client.gui.screens;

import com.krovex.client.gui.KrovexMenuScreen;
import com.krovex.client.gui.MenuStyle;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.util.Util;

import java.net.URI;

/** Where to report bugs and make suggestions: the Discord server and the support email. */
public final class ContactPanel implements KrovexSubPanel {
    private static final String DISCORD = "https://discord.gg/HZk2wXyQRu";
    private static final String EMAIL = "apexmoto.com1@gmail.com";

    /** Which "Copy" button was pressed last (0 none, 1 Discord, 2 email) and when, for the short "Copied" note. */
    private int copied;
    private long copiedAt;

    @Override
    public void createWidgets(Screen host, int x, int y, int w, int h) {
        if (!(host instanceof KrovexMenuScreen menu)) return;
        int buttonsRight = x + w - 12;
        menu.addPanelWidget(MenuStyle.button("Open Discord", buttonsRight - 178, y + 106, 92, 20, MenuStyle.LIME, () -> {
            try { Util.getOperatingSystem().open(URI.create(DISCORD)); } catch (RuntimeException ignored) { copy(1, DISCORD); }
        }));
        menu.addPanelWidget(MenuStyle.button("Copy link", buttonsRight - 82, y + 106, 82, 20, MenuStyle.CARD, () -> copy(1, DISCORD)));
        menu.addPanelWidget(MenuStyle.button("Copy email", buttonsRight - 82, y + 178, 82, 20, MenuStyle.CARD, () -> copy(2, EMAIL)));
    }

    private void copy(int which, String value) {
        MinecraftClient.getInstance().keyboard.setClipboard(value);
        copied = which;
        copiedAt = System.nanoTime();
    }

    @Override
    public void render(DrawContext c, int x, int y, int w, int h, int mx, int my, float delta) {
        MenuStyle.card(c, x, y + 4, w, 82, 9, MenuStyle.EDGE, MenuStyle.CARD);
        MenuStyle.text(c, "Found a bug or have an idea?", x + 14, y + 14, MenuStyle.WHITE, 1.3f);
        MenuStyle.text(c, "If you have any bugs or recommendations, join the Discord", x + 14, y + 36, MenuStyle.MUTED, 1);
        MenuStyle.text(c, "or email " + EMAIL + ".", x + 14, y + 49, MenuStyle.MUTED, 1);
        MenuStyle.text(c, "The Discord is checked much more often, so you will usually get a faster reply there.", x + 14, y + 66, MenuStyle.LIME, .9f);

        MenuStyle.card(c, x, y + 94, w, 44, 9, MenuStyle.EDGE, MenuStyle.PANEL);
        MenuStyle.text(c, "Discord", x + 14, y + 103, MenuStyle.WHITE, 1.16f);
        MenuStyle.text(c, DISCORD, x + 14, y + 118, MenuStyle.MUTED, 1);

        MenuStyle.card(c, x, y + 166, w, 44, 9, MenuStyle.EDGE, MenuStyle.PANEL);
        MenuStyle.text(c, "Email", x + 14, y + 175, MenuStyle.WHITE, 1.16f);
        MenuStyle.text(c, EMAIL, x + 14, y + 190, MenuStyle.MUTED, 1);

        if (copied != 0 && System.nanoTime() - copiedAt < 2_000_000_000L) {
            int noteY = copied == 1 ? y + 130 : y + 202;
            MenuStyle.text(c, copied == 1 ? "Link copied" : "Email copied", x + w - 94, noteY + 2, MenuStyle.LIME, .9f);
        }
    }
}
