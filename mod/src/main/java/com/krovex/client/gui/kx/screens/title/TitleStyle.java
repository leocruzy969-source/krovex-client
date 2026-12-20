package com.krovex.client.gui.kx.screens.title;

import com.krovex.client.gui.kx.Kx;
import com.krovex.client.gui.kx.KxAccount;
import com.krovex.client.gui.kx.KxBigText;
import com.krovex.client.gui.kx.KxPrefs;
import com.krovex.client.gui.kx.screens.KxAccountsScreen;
import com.krovex.client.gui.kx.screens.KxTitleScreen;
import com.krovex.client.gui.kx.screens.StylePicker;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.TitleScreen;

/**
 * Which title screen shows when Custom menu is on (KxPrefs.titleStyle): the Scene (a Minecraft landscape you can
 * change), the Gateway ({@link GatewayTitle}), the classic Krovex title, or Minecraft's own. "Vanilla" also makes every other menu the game's own
 * ({@link com.krovex.client.gui.kx.screens.KxSwap#menusOn}); with Custom menu off every screen is vanilla anyway.
 * Also draws the small "Title: ..." switch shown on all three (also while Custom menu is off), so the look can be changed
 * right on the title screen. It replaces the Custom menu corner switch there.
 */
public final class TitleStyle {
    private TitleStyle() {}

    /** Choice order everywhere (Settings dropdown, the switch): Scene, Gateway, Dock, Krovex classic, Vanilla. */
    public static final String[] LABELS = {"Scene", "Gateway", "Dock", "Krovex classic", "Vanilla"};
    private static final String[] VALUES = {KxPrefs.TITLE_SCENE, KxPrefs.TITLE_GATEWAY, KxPrefs.TITLE_DOCK, KxPrefs.TITLE_CLASSIC, KxPrefs.TITLE_VANILLA};
    private static final String[] DESCRIPTIONS = {"A Minecraft landscape you can change", "A stone hall that opens onto your sky", "Your player in front, the buttons in a bar", "Big cards on the Krovex colours", "Minecraft's own title screen and menus"};

    public static int choice() {
        String s = KxPrefs.get().titleStyle;
        for (int i = 0; i < VALUES.length; i++) if (VALUES[i].equals(s)) return i;
        return CLASSIC;                             // unknown value: the classic Krovex title (the default)
    }

    private static final int SCENE = 0, GATEWAY = 1, DOCK = 2, CLASSIC = 3, VANILLA = 4;

    public static boolean scene() { return choice() == SCENE; }
    public static boolean dock() { return choice() == DOCK; }
    /** The titles that stand in front of the Scene landscape: Scene and Dock. */
    public static boolean landscape() { int c = choice(); return c == SCENE || c == DOCK; }
    public static boolean gateway() { return choice() == GATEWAY; }
    public static boolean vanilla() { return choice() == VANILLA; }

    /**
     * Saves the choice and, if a title screen is open, shows the new one at once (Settings, Menus page). Custom menu is
     * left as it is.
     */
    public static void setChoice(int i) { apply(i, false); }

    /** The on-screen switch: a Krovex look (Scene or classic) also turns Custom menu back on, so it is always a way back. */
    private static void pick(int i) {
        if (i == shown()) return;                    // the row already shown (also "Vanilla" while Custom menu is off)
        apply(i, true);
    }

    private static void apply(int i, boolean mayTurnOn) {
        KxPrefs p = KxPrefs.get();
        int pickedI = Math.clamp(i, 0, VALUES.length - 1);
        String want = VALUES[pickedI];
        boolean turnOn = mayTurnOn && pickedI != VANILLA && !p.customMenu;
        if (want.equals(p.titleStyle) && !turnOn) return;
        p.titleStyle = want;
        if (turnOn) p.customMenu = true;
        p.save();
        MinecraftClient mc = MinecraftClient.getInstance();
        Screen now = mc.currentScreen;
        // Scene <-> classic is the same screen (it reads the setting every frame); vanilla is another screen
        if (now instanceof KxTitleScreen && pickedI == VANILLA) mc.send(() -> mc.setScreen(new TitleScreen()));
        else if (now != null && now.getClass() == TitleScreen.class && pickedI != VANILLA && p.customMenu) mc.send(() -> mc.setScreen(new TitleScreen()));
    }

    /** The title screen to show after start-up screens: vanilla's, or the Krovex one (classic or scene). */
    public static Screen titleScreen() { return vanilla() ? new TitleScreen() : new KxTitleScreen(); }

    // ------------------------------------------------------------------ the switch

    /** What the switch shows: with Custom menu off the game's own title is on screen, so "Vanilla". */
    private static int shown() { return KxPrefs.get().customMenu ? choice() : VANILLA; }

    private static final StylePicker PICKER = new StylePicker("title-style", "Title", LABELS, DESCRIPTIONS, TitleStyle::shown, TitleStyle::pick).fixedWidth();

    public static boolean pickerOpen() { return PICKER.isOpen(); }
    public static void closePicker() { PICKER.close(); }

    /** Width of the switch (the same for every choice, so it never moves). */
    public static float pickerW() { return PICKER.width(); }

    /** Pill + list rectangles in design units (for screens that must keep clicks from reaching what is below). */
    public static boolean covers(float x, float y) { return PICKER.covers(x, y); }

    /** Same, for a mouse point in GUI pixels. */
    public static boolean coversGui(double gx, double gy) { return PICKER.coversGui(gx, gy); }

    /**
     * Draws the switch with its top-left at ({@code x}, {@code y}), 36 high; the list opens below (or above when
     * {@code up}). Must run in a Kx frame that takes input.
     */
    public static void picker(float x, float y, boolean up) { PICKER.draw(x, y, up); }

    // ------------------------------------------------------------------ the buttons in the top right corner

    private static final String IC_BRUSH = "M14 4l6 6-9 9H5v-6zM12 6l6 6";
    /** Customize and the player card where {@link #corner} last drew them (x, y, w, h in design units), and its units. */
    private static float[] cornerBox = new float[4];
    private static float cornerUnit = 1;

    /**
     * The title switch, Customize and the player card, top right, for the Gateway, Krovex classic and vanilla titles. Same places
     * as on the Scene title (SceneTitle draws its own). Keep the numbers equal, so
     * nothing moves when another title is picked. Customize switches to Scene with its editor open. Needs a 900-unit-high Kx frame that takes input.
     */
    public static void corner(Screen screen) {
        float[] at = cards(screen, 72 + KxBigText.width("KROVEX", 84, .06f, true) + 16, pickerW(), () -> {
            closePicker();
            if (KxPrefs.get().customMenu && gateway()) { GatewayTitle.openSkies(screen); return; }      // what you change on this one is the sky
            SceneTitle.editorOpen = true;            // there is only a scene to customize on the Scene title: go there
            pick(SCENE);
        });
        picker(at[0], at[1], false);
    }

    /**
     * Customize and the player card (the account switcher) in their fixed places, for every screen that has them (also the
     * Dock pause). {@code leftEnd} = where the things on the left of the top bar end; returns where the look switch
     * ({@code switchW} wide) goes: beside Customize, or under the card when there is no room.
     */
    public static float[] cards(Screen screen, float leftEnd, float switchW, Runnable onCustomize) {
        float W = Kx.W;
        boolean online = KxAccount.online();
        String name = KxAccount.name(), status = online ? "Signed in" : "Offline";
        float cw = 10 + 40 + 12 + Math.max(Kx.textW(name, 14, 800), Kx.textW(status, 12, 500)) + 16, px = W - 48 - cw;
        Kx.glass(px, 40, cw, 60, 20, Kx.grad(160, 0xB3170D33, 0xC70C0720));
        Kx.rect(px + 10 - 1, 49, 42, 42, 12, 0x66FFFFFF);
        KxAccount.face(px + 10, 50, 40);
        Kx.text(name, px + 62, 52, 14, 800, 0xFFFFFFFF);
        Kx.text(status, px + 62, 72, 12, 500, 0xFFE6DEFB);
        KxAccountsScreen.card(screen, px, 40, cw, 60);
        float cuW = Kx.textW("Customize", Kx.sz(13), 700) + 14 + 18 + 8 + 16, cuX = px - 12 - cuW;
        cornerBox = new float[] {cuX, 40, W - 48 - cuX, 60};
        cornerUnit = Kx.u;
        if (customize(cuX, 52, cuW, 36)) onCustomize.run();
        // narrow window: under the player card, by the same rule as the Scene title (its logo ends there)
        float pkX = cuX - 10 - switchW;
        boolean below = pkX < leftEnd;
        return new float[] {below ? W - 48 - switchW : pkX, below ? 112 : 52};
    }

    /** Is the GUI point on anything {@link #corner} drew (or the open list)? */
    public static boolean cornerCoversGui(double gx, double gy) {
        float x = (float) (gx * Kx.guiScale() / cornerUnit), y = (float) (gy * Kx.guiScale() / cornerUnit);
        float[] b = cornerBox;
        return coversGui(gx, gy) || x >= b[0] && y >= b[1] && x < b[0] + b[2] && y < b[1] + b[3];
    }

    private static boolean customize(float x, float y, float w, float h) {
        boolean over = Kx.hover("title-customize", x, y, w, h);
        float hv = Kx.fade("title-customize#h", over, .15f);
        Kx.shadow(x, y, w, h, h / 2, 6, 18, 0x807C3AED);
        Kx.box(x, y, w, h, h / 2, Kx.navOn(), 1, 0x59FFFFFF);
        if (hv > 0) Kx.rect(x, y, w, h, h / 2, (Math.round(hv * 0x2E) << 24) | 0xFFFFFF);
        float ts = Kx.sz(13);
        Kx.icon(IC_BRUSH, x + 14, y + (h - 16) / 2, 16, 2f, 0xFFFFFFFF);
        Kx.text("Customize", x + 14 + 18 + 8, y + (h - ts) / 2, ts, 700, 0xFFFFFFFF);
        return Kx.area("title-customize", x, y, w, h);
    }
}
