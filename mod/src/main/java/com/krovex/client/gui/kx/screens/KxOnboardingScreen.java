package com.krovex.client.gui.kx.screens;

import com.krovex.client.gui.deck.DeckOnboarding;
import com.krovex.client.gui.kx.KxScreen;
import com.mojang.text2speech.Narrator;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.option.AccessibilityOptionsScreen;
import net.minecraft.client.gui.screen.option.LanguageOptionsScreen;
import net.minecraft.client.input.KeyInput;
import net.minecraft.client.option.NarratorMode;
import net.minecraft.sound.SoundCategory;
import net.minecraft.text.Text;

import java.lang.reflect.Field;

/**
 * The game's very first screen (narrator, accessibility, language) in the new menu's look, drawn by {@link DeckOnboarding};
 * the Krovex setup comes after it. It keeps what Minecraft's own does for players who cannot see the screen: the question
 * is read out loud after two seconds, the narrator row has the focus so Enter turns it on, and every row is read when the
 * keyboard reaches it.
 */
public final class KxOnboardingScreen extends KxScreen implements KxSwap.Custom, DeckOnboarding.Data {
    private static final int NARRATOR = 0, ACCESSIBILITY = 1, LANGUAGE = 2;
    private static final float ASK_AFTER = 2f;

    private final Screen original;
    private final Runnable after;                                // opens whatever the game shows next
    private final DeckOnboarding view = new DeckOnboarding(this);
    private int focus;
    private boolean asked;

    /** For {@link KxSwap}: throws when the game's screen looks different than expected, which keeps the game's own. */
    public KxOnboardingScreen(AccessibilityOnboardingScreen original) {
        super(original.getTitle(), null);
        this.original = original;
        this.after = after(original);
        focus = narratorUsable() ? NARRATOR : DeckOnboarding.ROWS - 1;
    }

    private static Runnable after(AccessibilityOnboardingScreen s) {
        try {
            for (Field f : AccessibilityOnboardingScreen.class.getDeclaredFields()) {
                if (f.getType() != Runnable.class) continue;
                f.setAccessible(true);
                if (f.get(s) instanceof Runnable r) return r;
            }
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
        throw new IllegalStateException("no next screen");
    }

    @Override public Screen vanilla() { return original; }
    @Override public boolean shouldPause() { return false; }

    // ------------------------------------------------------------------ what the page shows and changes

    private static net.minecraft.client.MinecraftClient mc() { return net.minecraft.client.MinecraftClient.getInstance(); }

    @Override public int narrator() { return mc().options.getNarrator().getValue().getId(); }
    @Override public boolean narratorUsable() { return mc().getNarratorManager().isActive(); }

    /** The option itself tells the narrator, which says the new mode. */
    @Override
    public void setNarrator(int mode) {
        if (!narratorUsable()) return;
        asked = true;
        mc().options.getNarrator().setValue(NarratorMode.byId(mode));
        mc().options.write();
    }

    @Override
    public String language() {
        var languages = mc().getLanguageManager();
        var now = languages.getLanguage(languages.getLanguage());
        return now == null ? languages.getLanguage() : now.getDisplayText().getString();
    }

    @Override public void openLanguage() { open(new LanguageOptionsScreen(this, mc().options, mc().getLanguageManager())); }
    @Override public void openAccessibility() { open(new AccessibilityOptionsScreen(this, mc().options)); }

    private void open(Screen screen) {
        quiet();
        mc().setScreen(screen);
    }

    /** Continue: remembered by the game, so this screen never comes back. */
    @Override
    public void next() {
        quiet();
        mc().options.setAccessibilityOnboarded();
        KxTitleScreen.revealAt = 0;                              // the next screen plays its own entrance
        after.run();
    }

    private void quiet() {
        asked = true;
        Narrator.getNarrator().clear();
    }

    // ------------------------------------------------------------------ drawing

    private float since() {
        long start = KxTitleScreen.revealAt != 0 ? KxTitleScreen.revealAt : openedAt;
        return (System.nanoTime() - start) / 1e9f;
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        super.render(context, mouseX, mouseY, delta);
        if (KxIntro.active()) { KxIntro.render(context, mouseX, mouseY); return; }
        if (!asked && since() > ASK_AFTER && narratorUsable() && mc().isWindowFocused()) {
            asked = true;
            Narrator.getNarrator().say(Text.translatable("accessibility.onboarding.screen.narrator").getString(), true,
                    mc().options.getSoundVolume(SoundCategory.VOICE));
        }
    }

    @Override
    protected void drawBackdrop(DrawContext context, int mouseX, int mouseY, float delta) {
        view.draw(context, mouseX, mouseY, since(), focus);
    }

    /** Everything is drawn by {@link DeckOnboarding}. */
    @Override
    protected void ui() { }

    // ------------------------------------------------------------------ input

    @Override
    public boolean mouseClicked(Click click, boolean doubled) {
        if (KxIntro.active()) { KxIntro.skip(); return true; }
        if (click.button() == 0) {
            focus = -1;                                          // the ring is for the keyboard only
            view.press();
        }
        return true;
    }

    @Override
    public boolean keyPressed(KeyInput input) {
        if (KxIntro.active()) { KxIntro.skip(); return true; }
        switch (input.key()) {
            case 258 -> move((input.modifiers() & 1) != 0 ? -1 : 1);      // Tab, Shift + Tab
            case 264 -> move(1);                                          // Down
            case 265 -> move(-1);                                         // Up
            case 262 -> { if (focus == NARRATOR) cycle(1); else move(1); }
            case 263 -> { if (focus == NARRATOR) cycle(-1); else move(-1); }
            case 257, 335, 32 -> { if (focus >= 0) view.activate(focus); }   // Enter, Space
            default -> { return super.keyPressed(input); }
        }
        return true;
    }

    private void cycle(int by) { setNarrator(Math.floorMod(narrator() + by, 4)); }

    private void move(int by) {
        do {
            focus = focus < 0 ? (by > 0 ? 0 : DeckOnboarding.ROWS - 1) : Math.floorMod(focus + by, DeckOnboarding.ROWS);
        } while (focus == NARRATOR && !narratorUsable());
        asked = true;                                            // using the keyboard already: no need to ask
        if (mc().options.getNarrator().getValue().shouldNarrateSystem()) mc().getNarratorManager().narrateSystemImmediately(spoken(focus));
    }

    private String spoken(int row) {
        return switch (row) {
            case NARRATOR -> mc().options.getNarrator().toString() + ". " + mc().options.getNarrator().getValue().getName().getString();
            case ACCESSIBILITY -> Text.translatable("options.accessibility").getString();
            case LANGUAGE -> Text.translatable("options.language").getString() + ". " + language();
            default -> Text.translatable("gui.continue").getString();
        };
    }

    /** Escape = Continue, like Minecraft's own. */
    @Override
    protected boolean onEscape() {
        next();
        return true;
    }

    @Override public void close() { }
}
