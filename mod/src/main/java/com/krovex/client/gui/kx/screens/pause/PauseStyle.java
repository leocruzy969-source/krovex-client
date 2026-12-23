package com.krovex.client.gui.kx.screens.pause;

import com.krovex.client.features.PauseCam;
import com.krovex.client.gui.kx.Kx;
import com.krovex.client.gui.kx.KxPrefs;
import com.krovex.client.gui.kx.screens.KxPauseScreen;
import com.krovex.client.gui.kx.screens.StylePicker;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.GameMenuScreen;
import net.minecraft.client.gui.screen.Screen;

/**
 * The "Pause: ..." drop-down in the bottom-right corner of every pause look (New, Krovex classic, Spotlight, Dock and
 * Minecraft's own, see VanillaPauseHook). It replaces the Custom menu corner switch on the pause screen. Picking a
 * Krovex look turns Custom menu back on when it was off, so there is always a way back. Same choice as Settings > Pause
 * screen (KxPrefs.pauseChoice).
 */
public final class PauseStyle {
    private PauseStyle() {}

    public static final String[] LABELS = {"New", "Krovex classic", "Vanilla", "Spotlight", "Dock"};
    private static final String[] DESCRIPTIONS = {"Glass cards with the menu on the right", "Big Krovex cards with your skin",
            "Minecraft's own pause screen", "The camera turns round to look at you", "Your player in front of your scene, the buttons in a bar"};

    /** What the switch shows: with Custom menu off the game's own pause screen is on screen, so "Vanilla". */
    private static int shown() { return KxPrefs.get().customMenu ? KxPrefs.pauseChoice() : 2; }

    /** Minecraft's own pause screen is the one to show. */
    public static boolean vanilla() { return shown() == 2; }

    private static final StylePicker PICKER = new StylePicker("pause-style", "Pause", LABELS, DESCRIPTIONS, PauseStyle::shown, PauseStyle::pick);

    /** Saves the pick and swaps the open pause screen at once. */
    private static void pick(int i) {
        if (i == shown()) return;                               // the row already shown: keep the saved look as it is
        KxPrefs p = KxPrefs.get();
        boolean wasSpotlight = PauseNew.spotlight();
        KxPrefs.setPauseChoice(i);
        if (i != 2 && !p.customMenu) { p.customMenu = true; p.save(); }
        if (wasSpotlight && i != 3) PauseCam.letGo();          // swing the camera back now, not when the game resumes
        MinecraftClient mc = MinecraftClient.getInstance();
        Screen now = mc.currentScreen;
        // New / classic / Spotlight / Dock are the same screen (it reads the setting every frame); vanilla is another screen.
        // A fresh GameMenuScreen goes through KxSwap, which picks the right one.
        if (now instanceof KxPauseScreen && i == 2) mc.send(() -> mc.setScreen(new GameMenuScreen(true)));
        else if (now != null && now.getClass() == GameMenuScreen.class && i != 2) mc.send(() -> mc.setScreen(new GameMenuScreen(true)));
    }

    public static boolean isOpen() { return PICKER.isOpen(); }
    public static void close() { PICKER.close(); }

    /** Is a mouse point (GUI pixels) on the switch or its open list? */
    public static boolean coversGui(double gx, double gy) { return PICKER.coversGui(gx, gy); }

    /** Draws the switch in the bottom-right corner (where the corner switch was); the list opens upwards. In a Kx frame. */
    public static void draw() {
        PICKER.draw(Kx.W - 40 - PICKER.width(), Kx.H - 24 - 36, true);
    }

    /** The same switch for the Dock's top right corner (TitleStyle.corner): its list opens downwards. */
    static float width() { return PICKER.width(); }
    static void drawAt(float x, float y) { PICKER.draw(x, y, false); }

    /** For other screens that show this switch (Options, see OptionsStyle): its width, and drawn at any place. */
    public static float pickerW() { return PICKER.width(); }
    public static void picker(float x, float y, boolean up) { PICKER.draw(x, y, up); }
}
