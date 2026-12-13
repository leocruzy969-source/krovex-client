package com.krovex.client.gui.kx.screens;

import com.krovex.client.KrovexClientMod;
import com.krovex.client.gui.kx.Kx;
import com.krovex.client.gui.kx.KxAccount;
import com.krovex.client.gui.kx.KxBigText;
import com.krovex.client.gui.kx.KxPaint;
import com.krovex.client.gui.kx.KxPaint.Gradient;
import com.krovex.client.gui.kx.KxScreen;
import com.krovex.client.gui.kx.menu.KxMenuScreen;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.client.gui.screen.multiplayer.MultiplayerScreen;
import net.minecraft.client.gui.screen.multiplayer.MultiplayerWarningScreen;
import net.minecraft.client.gui.screen.option.AccessibilityOptionsScreen;
import net.minecraft.client.gui.screen.option.LanguageOptionsScreen;
import net.minecraft.client.gui.screen.option.OptionsScreen;
import net.minecraft.client.gui.screen.world.SelectWorldScreen;
import net.minecraft.client.realms.gui.screen.RealmsMainScreen;
import net.minecraft.text.Text;

/**
 * The Krovex title screen (design/new-gui/Title.dc.html): the active sky as the background, the KROVEX wordmark, the
 * three big cards (Singleplayer, Multiplayer, Realms), the button bar (Krovex Menu, Options, Language, Accessibility,
 * Quit Game), version and sky chips, the player card and the Custom menu corner switch. Every vanilla title action
 * is kept (Credits sits next to the version chip; Mods appears in the bar when Mod Menu is installed).
 */
public final class KxTitleScreen extends KxScreen implements KxSwap.Custom {
    /** When set (the launch intro / first-launch setup), entrances start at this time instead of on open. */
    public static long revealAt;

    public KxTitleScreen() {
        super(Text.translatable("narrator.screen.title"), null);
        layoutHeight = 900f;
        if (!KxIntro.active()) revealAt = 0;          // later visits (back from a world): the normal open animation
    }

    @Override
    public void render(net.minecraft.client.gui.DrawContext context, int mouseX, int mouseY, float delta) {
        super.render(context, mouseX, mouseY, delta);
        if (KxIntro.active()) KxIntro.render(context, mouseX, mouseY);
    }

    @Override
    public boolean mouseClicked(net.minecraft.client.gui.Click click, boolean doubled) {
        if (KxIntro.active()) { KxIntro.skip(); return true; }
        return super.mouseClicked(click, doubled);
    }

    @Override
    public boolean keyPressed(net.minecraft.client.input.KeyInput input) {
        if (KxIntro.active()) { KxIntro.skip(); return true; }
        return super.keyPressed(input);
    }

    @Override public Screen vanilla() { return new TitleScreen(); }
    @Override public boolean shouldPause() { return false; }
    @Override public boolean shouldCloseOnEsc() { return false; }
    @Override public void close() { }

    @Override
    protected void drawBackdrop(net.minecraft.client.gui.DrawContext context, int mouseX, int mouseY, float delta) {
        // drawn in ui(): the sky picture fills the whole screen
    }

    private float since() {
        long start = revealAt != 0 ? revealAt : openedAt;
        return (System.nanoTime() - start) / 1e9f;
    }

    @Override
    protected void ui() {
        float W = Kx.W, H = Kx.H, t = since();
        // ---------------- background: follows the theme (purple / grey / custom hue)
        var skies = KrovexClientMod.skyPresetStore();
        var sky = skies != null && skies.enabled() ? skies.active() : null;
        // dark base first: while the sky fades up during the intro's hand-off, the screen behind is never black
        Kx.rect(0, 0, W, H, 0, Kx.BG);
        Kx.pushAlpha(Math.clamp((t + .15f) / .8f, 0f, 1f));      // the sky fades up from the start of the hand-off
        // always the theme backdrop: a chosen sky (e.g. grey Overcast) behind purple cards read as a mix of two themes;
        // the sky itself shows in-game and in the chip
        Gradient bg = Kx.gradStops(180, new int[] {0xFF1A0B3D, 0xFF4C1D95, 0xFF7C3AED, 0xFFE879F9, 0xFFFBCFE8}, new double[] {0, .3, .55, .82, 1});
        Kx.rectRaw(0, 0, W, H, 0, bg);
        KxPaint.glow(Kx.c, Kx.px(-120), Kx.px(520 - 60), Kx.px(W + 260), Kx.px(420), Kx.col(0x73F0ABFC));
        Kx.popAlpha();

        // ---------------- player card (top right)
        enter(t, 0, W - 48 - 200, 40);
        boolean online = KxAccount.online();
        String name = KxAccount.name(), status = online ? "Signed in" : "Offline";
        float cw = 10 + 40 + 12 + Math.max(Kx.textW(name, 14, 800), Kx.textW(status, 12, 500)) + 16;
        Kx.glass(W - 48 - cw, 40, cw, 60, 20);
        Kx.rect(W - 48 - cw + 10 - 1, 49, 42, 42, 12, 0x66FFFFFF);
        KxAccount.face(W - 48 - cw + 10, 50, 40);
        Kx.text(name, W - 48 - cw + 62, 52, 14, 800, 0xFFFFFFFF);
        Kx.text(status, W - 48 - cw + 62, 72, 12, 500, 0xFFE6DEFB);
        Kx.endEnter();

        // ---------------- sky chip (top left)
        Kx.chip("Sky: " + (sky == null || sky.isVanilla() ? "Vanilla" : sky.name()), 48, 52, Kx.CHIP, 12);

        // ---------------- wordmark
        enter(t, 0, W / 2, 190);
        Kx.shadow(W / 2 - 300, 150, 600, 90, 45, 12, 50, 0xB31A0B3D);
        KxBigText.drawCentered("KROVEX", W / 2, 120, 132, .06f, true, 0xFFFFFFFF);
        KxBigText.drawCentered("CLIENT · MINECRAFT 1.21.11", W / 2, 120 + 132 + 18, 16, .4f, "manrope_bold.ttf", 0xFFF3EEFF);
        Kx.endEnter();

        // ---------------- three cards
        float cx = 120, cwid = (W - 240 - 48) / 3, cy = 400, ch = 230;
        String[][] cards = {{"Singleplayer", "Your worlds", "M4 20l5-14 3 8 3-5 5 11z"},
                {"Multiplayer", "Servers and friends", "M12 3a9 9 0 1 0 0 18a9 9 0 0 0 0-18zM3 12h18M12 3c3 3 3 15 0 18M12 3c-3 3-3 15 0 18"},
                {"Minecraft Realms", "Private realms", "M12 3l8 4v6c0 4-3.500 7-8 8c-4.500-1-8-4-8-8V7z"}};
        for (int i = 0; i < 3; i++) {
            float x = cx + i * (cwid + 24);
            enter(t, .08f * (i + 1), x + cwid / 2, cy + ch / 2);
            if (card("title-card-" + i, cards[i], x, cy, cwid, ch, i == 0)) act(i);
            Kx.endEnter();
        }

        // ---------------- button bar
        boolean modMenu = FabricLoader.getInstance().isModLoaded("modmenu");
        String[] bar = modMenu ? new String[] {"Krovex Menu", "Options", "Mods", "Language", "Accessibility", "Quit Game"}
                : new String[] {"Krovex Menu", "Options", "Language", "Accessibility", "Quit Game"};
        float[] bw = new float[bar.length];
        float total = 16 + 6 * (bar.length - 1);
        for (int i = 0; i < bar.length; i++) {
            bw[i] = Kx.textW(bar[i], 14, 700) + 40 + (i == 0 ? 10 + Kx.chipW(com.krovex.client.gui.kx.KxBind.menuChip(), 11) : 0);
            total += bw[i];
        }
        float bx = (W - total) / 2, by = 690;
        enter(t, .32f, W / 2, by + 32);
        Kx.glass(bx, by, total, 64, 34, Kx.grad(160, 0xB828125A, 0xC7160934));
        float x = bx + 8;
        for (int i = 0; i < bar.length; i++) {
            String id = "title-bar-" + i;
            boolean over = Kx.hover(id, x, by + 8, bw[i], 48);
            float hv = Kx.fade(id + "#h", over, .15f);
            if (i == 0) {
                Kx.shadow(x, by + 8, bw[i], 48, 24, 8, 22, 0x8C7C3AED);
                Kx.box(x, by + 8, bw[i], 48, 24, Kx.navOn(), 1, 0x66FFFFFF);
            }
            if (hv > 0) Kx.rect(x, by + 8, bw[i], 48, 24, (Math.round(hv * (i == 0 ? 0x2E : 0x1E)) << 24) | 0xFFFFFF);
            float tx = x + 20;
            Kx.text(bar[i], tx, by + 8 + 17, 14, 700, 0xFFFFFFFF);
            if (i == 0) Kx.chip(com.krovex.client.gui.kx.KxBind.menuChip(), tx + Kx.textW(bar[i], 14, 700) + 10, by + 8 + 12);
            if (Kx.area(id, x, by + 8, bw[i], 48)) barAction(bar[i]);
            x += bw[i] + 6;
        }
        Kx.endEnter();

        // ---------------- version chip + credits (bottom left)
        String ver = FabricLoader.getInstance().getModContainer("krovex-client").map(c -> c.getMetadata().getVersion().getFriendlyString()).orElse("");
        float vw = Kx.chip("Minecraft 1.21.11 · Fabric · Krovex " + ver, 48, H - 36 - 26, Kx.CHIP, 12);
        float crw = Kx.chipW("Credits", 12);
        if (Kx.hover("title-credits", 48 + vw + 8, H - 36 - 26, crw, 26)) Kx.tip("Copyright Mojang AB. Do not distribute! Credits and attribution", 48 + vw + 8, H - 62, false);
        Kx.chip("Credits", 48 + vw + 8, H - 36 - 26, Kx.CHIP, 12);
        if (Kx.area("title-credits", 48 + vw + 8, H - 36 - 26, crw, 26))
            client.setScreen(new net.minecraft.client.gui.screen.option.CreditsAndAttributionScreen(this));

        KxCorner.draw(this);
    }

    /** Entrance like the design's .in / hand-off: opacity, 12px rise, scale .97, .5 s ease-out, after {@code delay}. */
    private static void enter(float t, float delay, float cx, float cy) {
        Kx.enter(t - delay, .5f, 12, .97f, cx, cy);
    }

    private boolean card(String id, String[] c, float x, float y, float w, float h, boolean primary) {
        boolean over = Kx.hover(id, x, y, w, h);
        float lift = Kx.fade(id + "#h", over, .15f);
        var m = Kx.c.getMatrices();
        m.pushMatrix();
        m.translate(0, Kx.px(-2 * lift));
        if (primary) {
            Kx.shadow(x, y, w, h, 30, 8, 22, 0x8C7C3AED);
            Kx.box(x, y, w, h, 30, Kx.navOn(), 1, 0x66FFFFFF);
        } else Kx.glass(x, y, w, h, 30);
        Kx.gloss(x, y, w, h, 30);
        if (lift > 0) Kx.rect(x, y, w, h, 30, (Math.round(lift * 0x26) << 24) | 0xFFFFFF);
        Kx.box(x + 26, y + 26, 56, 56, 18, Kx.solid(0x8C1A0B3D), 1, 0x59FFFFFF);
        Kx.icon(c[2], x + 26 + 14, y + 26 + 14, 28, 0xFFFFFFFF);
        Kx.head(c[0], x + 26, y + h - 26 - 20 - 6 - 30, 24, 500, 0xFFFFFFFF);
        Kx.text(c[1], x + 26, y + h - 26 - 20, 14, 600, 0xFFF3EEFF);
        m.popMatrix();
        return Kx.area(id, x, y, w, h);
    }

    private void act(int card) {
        switch (card) {
            case 0 -> client.setScreen(new SelectWorldScreen(this));
            case 1 -> {
                Text why = multiplayerDisabled();
                if (why != null) { Kx.toast(why.getString()); return; }
                client.setScreen(client.options.skipMultiplayerWarning ? new MultiplayerScreen(this) : new MultiplayerWarningScreen(this));
            }
            default -> client.setScreen(new RealmsMainScreen(this));
        }
    }

    private Text multiplayerDisabled() {
        if (client.isMultiplayerEnabled()) return null;
        var banned = client.getMultiplayerBanDetails();
        if (banned != null) return Text.translatable("title.multiplayer.disabled.banned.permanent");
        return Text.translatable("title.multiplayer.disabled");
    }

    private void barAction(String label) {
        switch (label) {
            case "Krovex Menu" -> client.setScreen(new KxMenuScreen(this));
            case "Options" -> client.setScreen(new OptionsScreen(this, client.options));
            case "Mods" -> {
                try { client.setScreen((Screen) Class.forName("com.terraformersmc.modmenu.gui.ModsScreen").getConstructor(Screen.class).newInstance(this)); }
                catch (ReflectiveOperationException | RuntimeException e) { Kx.toast("Mod Menu could not be opened"); }
            }
            case "Language" -> client.setScreen(new LanguageOptionsScreen(this, client.options, client.getLanguageManager()));
            case "Accessibility" -> client.setScreen(new AccessibilityOptionsScreen(this, client.options));
            default -> client.scheduleStop();
        }
    }
}
