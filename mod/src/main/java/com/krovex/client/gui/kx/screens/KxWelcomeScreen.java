package com.krovex.client.gui.kx.screens;

import com.krovex.client.gui.deck.DeckWelcome;
import com.krovex.client.gui.kx.Kx;
import com.krovex.client.gui.kx.KxBind;
import com.krovex.client.gui.kx.KxPrefs;
import com.krovex.client.gui.kx.KxScreen;
import com.krovex.client.sky.SkyPreviews;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.client.input.KeyInput;
import net.minecraft.text.Text;

/**
 * First-time setup, drawn in the new menu's look by {@link DeckWelcome}: shown once, on the first launch of this instance, before the
 * title screen (after the launch intro, which hands off into it). Steps: accent colour, sky, HUD profile, menu key,
 * title + pause menu looks, "You are set". Every choice applies and saves at once. The "setup done" flag (ui-settings.json) is written when the
 * player finishes, presses Start playing or Skip setup; quitting mid-way saves no flag, so it comes back. Back goes to
 * the previous step; Escape on the first step = Skip.
 */
public final class KxWelcomeScreen extends KxScreen implements KxSwap.Custom {
    private final DeckWelcome setup = new DeckWelcome(DeckWelcome.GAME, this::done);

    public KxWelcomeScreen() {
        super(Text.literal("Krovex first-time setup"), null);
        layoutHeight = 810f;
    }

    /** The first-launch check used by the screen swap: setup not done yet on this instance. */
    public static boolean needed() { return !KxPrefs.get().setupDone; }

    @Override public Screen vanilla() { return new TitleScreen(); }
    @Override public boolean shouldPause() { return false; }

    private void done() {
        KxBind.cancel();
        KxPrefs p = KxPrefs.get();
        p.setupDone = true;
        p.save();
        KxTitleScreen.revealAt = 0;
        client.setScreen(com.krovex.client.gui.kx.screens.title.TitleStyle.titleScreen());   // Scene / classic / vanilla
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        super.render(context, mouseX, mouseY, delta);
        if (KxIntro.active()) KxIntro.render(context, mouseX, mouseY);
    }

    @Override
    public boolean mouseClicked(Click click, boolean doubled) {
        if (KxIntro.active()) { KxIntro.skip(); return true; }
        if (Kx.confirmOpen()) return super.mouseClicked(click, doubled);
        if (click.button() == 0) setup.press();
        return true;
    }

    @Override
    public boolean mouseReleased(Click click) {
        setup.release();
        return super.mouseReleased(click);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        if (!Kx.confirmOpen()) setup.wheel((float) vertical);
        return true;
    }

    @Override
    public boolean keyPressed(KeyInput input) {
        if (KxIntro.active()) { KxIntro.skip(); return true; }
        if (input.key() == 257 && !KxBind.capturing() && !Kx.confirmOpen()) { setup.next(); return true; }   // Enter
        return super.keyPressed(input);
    }

    @Override
    protected boolean onEscape() {
        if (setup.step() == 0) done();                          // Escape on step 1 = Skip setup
        else setup.go(setup.step() - 1);
        return true;
    }

    @Override public void close() { }

    @Override
    public void removed() {
        SkyPreviews.dropPixels();
        DeckWelcome.dropMenuPictures();
        super.removed();
    }

    private float since() {
        long start = KxTitleScreen.revealAt != 0 ? KxTitleScreen.revealAt : openedAt;
        return (System.nanoTime() - start) / 1e9f;
    }

    @Override
    protected void drawBackdrop(DrawContext context, int mouseX, int mouseY, float delta) {
        setup.draw(context, mouseX, mouseY, since());
    }

    /** Everything is drawn by {@link DeckWelcome}; Kx only adds its "key already used" question on top. */
    @Override
    protected void ui() { }
}
