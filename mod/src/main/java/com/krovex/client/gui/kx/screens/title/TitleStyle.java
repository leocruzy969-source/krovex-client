package com.krovex.client.gui.kx.screens.title;

import com.krovex.client.gui.deck.LobbyNotes;
import com.krovex.client.gui.kx.Kx;
import com.krovex.client.gui.kx.KxAccount;
import com.krovex.client.gui.kx.KxBigText;
import com.krovex.client.gui.kx.KxPrefs;
import com.krovex.client.gui.kx.screens.KxAccountsScreen;
import com.krovex.client.gui.kx.screens.KxSkinsScreen;
import com.krovex.client.gui.kx.screens.KxSocialScreen;
import com.krovex.client.gui.kx.screens.KxTitleScreen;
import com.krovex.client.gui.kx.screens.StylePicker;
import com.krovex.client.lobby.LobbyStage;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.TitleScreen;

/**
 * Which title screen shows when Custom menu is on (KxPrefs.titleStyle): the Lobby ({@code gui.deck.LobbyShell}), the Scene (a Minecraft landscape you can
 * change), the Gateway ({@link GatewayTitle}), the classic Krovex title, or Minecraft's own. "Vanilla" also makes every other menu the game's own
 * ({@link com.krovex.client.gui.kx.screens.KxSwap#menusOn}); with Custom menu off every screen is vanilla anyway.
 * Also draws the small "Title: ..." switch shown on the others (also while Custom menu is off), so the look can be changed
 * right on the title screen. It replaces the Custom menu corner switch there.
 */
public final class TitleStyle {
    private TitleStyle() {}

    /** Choice order everywhere (Settings dropdown, the switch): Lobby, Scene, Gateway, Dock, Krovex classic, Vanilla. */
    public static final String[] LABELS = {"Lobby", "Scene", "Gateway", "Dock", "Krovex classic", "Vanilla"};
    /** The saved word of each choice, same order as {@link #LABELS}. */
    private static final String[] VALUES = {KxPrefs.TITLE_LOBBY, KxPrefs.TITLE_SCENE, KxPrefs.TITLE_GATEWAY, KxPrefs.TITLE_DOCK, KxPrefs.TITLE_CLASSIC, KxPrefs.TITLE_VANILLA};
    private static final String[] DESCRIPTIONS = {"Stand with your friends under your sky", "A Minecraft landscape you can change", "A stone hall that opens onto your sky", "Your player in front, the buttons in a bar", "Big cards on the Krovex colours", "Minecraft's own title screen and menus"};

    public static int choice() {
        String s = KxPrefs.get().titleStyle;
        for (int i = 0; i < VALUES.length; i++) if (VALUES[i].equals(s)) return i;
        return index(KxPrefs.TITLE_CLASSIC);        // unknown value: the classic Krovex title (the default)
    }

    /** The saved word ("lobby", "scene", ...) of the one at {@code i}. */
    public static String value(int i) { return VALUES[i]; }

    private static int index(String value) {
        for (int i = 0; i < VALUES.length; i++) if (VALUES[i].equals(value)) return i;
        return 0;
    }

    /** While friends share a Lobby the title is the Lobby, whatever is picked; it goes back after. */
    private static boolean is(String value) { return com.krovex.client.lobby.live.LobbyLive.shows() ? KxPrefs.TITLE_LOBBY.equals(value) : VALUES[choice()].equals(value); }

    public static boolean lobby() { return is(KxPrefs.TITLE_LOBBY); }
    public static boolean scene() { return is(KxPrefs.TITLE_SCENE); }
    public static boolean dock() { return is(KxPrefs.TITLE_DOCK); }
    /** The titles that stand in front of the Scene landscape: Scene and Dock. */
    public static boolean landscape() { return scene() || dock(); }
    public static boolean gateway() { return is(KxPrefs.TITLE_GATEWAY); }
    public static boolean vanilla() { return is(KxPrefs.TITLE_VANILLA); }
    /** Vanilla is picked: every menu is the game's own, also while the title itself shows a shared Lobby. */
    public static boolean vanillaMenus() { return KxPrefs.TITLE_VANILLA.equals(VALUES[choice()]); }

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
        boolean vanilla = KxPrefs.TITLE_VANILLA.equals(want), turnOn = mayTurnOn && !vanilla && !p.customMenu;
        // another look than the Lobby: you go home, or your guests do
        if (!KxPrefs.TITLE_LOBBY.equals(want) && com.krovex.client.lobby.live.LobbyLive.state() != com.krovex.client.lobby.live.LobbyLive.State.OFF) com.krovex.client.lobby.live.LobbyLive.leave();
        if (want.equals(p.titleStyle) && !turnOn) return;
        p.titleStyle = want;
        if (turnOn) p.customMenu = true;
        p.save();
        MinecraftClient mc = MinecraftClient.getInstance();
        Screen now = mc.currentScreen;
        // the Krovex looks are all the same screen (it reads the setting every frame); vanilla is another screen
        if (now instanceof KxTitleScreen && vanilla) mc.send(() -> mc.setScreen(new TitleScreen()));
        else if (now != null && now.getClass() == TitleScreen.class && !vanilla && p.customMenu) mc.send(() -> mc.setScreen(new TitleScreen()));
    }

    /**
     * True when the picture behind the title (lobby, landscape, stone hall) is there or will not come, so the launch intro can
     * hand over to it. Screens without one, like the first-time setup, never make it wait.
     */
    public static boolean pictureReady() {
        if (!(MinecraftClient.getInstance().currentScreen instanceof KxTitleScreen) || !KxPrefs.get().customMenu && !com.krovex.client.lobby.live.LobbyLive.shows()) return true;
        if (lobby()) return LobbyStage.get().ready();
        if (landscape()) return SceneRenderer.ready();
        return !gateway() || GatewayRenderer.ready();
    }

    /** The title screen to show after start-up screens: vanilla's, or the Krovex one (classic or scene). */
    public static Screen titleScreen() { return vanilla() ? new TitleScreen() : new KxTitleScreen(); }

    // ------------------------------------------------------------------ the switch

    /** What the switch shows: with Custom menu off the game's own title is on screen, so "Vanilla". */
    private static int shown() { return com.krovex.client.lobby.live.LobbyLive.shows() ? index(KxPrefs.TITLE_LOBBY) : KxPrefs.get().customMenu ? choice() : index(KxPrefs.TITLE_VANILLA); }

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

    private static final String IC_BRUSH = "M14 4l6 6-9 9H5v-6zM12 6l6 6", IC_SHIRT = "M8 3h8l4 4-3 2v12H7V9L4 7z",
            IC_PEOPLE = "M9 12a3.5 3.5 0 1 0 0-7 3.5 3.5 0 0 0 0 7ZM2.5 20a6.5 6.5 0 0 1 13 0M16 5.3a3.5 3.5 0 0 1 0 6.4M18.5 14.6a6.5 6.5 0 0 1 3 5.4";
    /** Social, Skins, Customize and the player card where {@link #cards} last drew them (x, y, w, h in design units), and its units. */
    private static float[] cornerBox = new float[4];
    private static float cornerUnit = 1, cornerEnd = 100, cornerLeft;
    private static long cornerAt;

    /** Where the row in the corner begins, in window pixels (the window's width on a title without it): a message card ends before it. */
    public static float cornerLeft() {
        return System.nanoTime() - cornerAt < 200_000_000L ? cornerLeft : MinecraftClient.getInstance().getWindow().getFramebufferWidth();
    }

    /**
     * The title switch, Social, Skins, Customize and the player card, top right, for the Gateway, Krovex classic and vanilla titles.
     * Customize switches to Scene with its editor open. Needs a 900-unit-high Kx frame that takes input.
     */
    public static void corner(Screen screen) {
        float logo = 72 + KxBigText.width("KROVEX", 84, .06f, true) + 16;
        // Minecraft's own logo is 256 GUI pixels wide, in the middle and as high up as this row
        if (screen.getClass() == TitleScreen.class) logo = Math.max(logo, Kx.W / 2 + 128 * Kx.guiScale() / Kx.u + 12);
        float[] at = cards(screen, logo, pickerW(), () -> {
            closePicker();
            if (KxPrefs.get().customMenu && gateway()) { GatewayTitle.openSkies(screen); return; }      // what you change on this one is the sky
            SceneTitle.editorOpen = true;            // there is only a scene to customize on the Scene title: go there
            pick(index(KxPrefs.TITLE_SCENE));
        });
        picker(at[0], at[1], false);
    }

    /** Where the row in the top right corner ends (design units): the player card, or the switch under it in a narrow window. */
    static float cornerBottom() { return cornerEnd; }

    /**
     * Social, Skins, Customize and the player card (the account switcher) in their fixed places, for every screen that has
     * them: all titles use this one, so nothing moves when another title is picked. {@code leftEnd} = where the things on the
     * left of the top bar end; returns where the look switch ({@code switchW} wide) goes: beside the buttons, or under the
     * card when there is no room. {@code onCustomize} null = Social and the player card only (the pause Dock).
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
        float x = px, y = 52, right = px - 12;
        // from right to left: Customize, Skins, Social
        int first = onCustomize != null ? 0 : 2, count = WORDS.length - first, social = count - 1;
        float[] w = new float[count], at = new float[count];
        for (int i = 0; i < count; i++) w[i] = pillW(WORDS[first + i]);
        int with = words(w, right - leftEnd, switchW);
        if (with < 0) {                                  // a small window and a long name: the buttons get a line of their own under the card
            y = 112;
            right = W - 48;
            with = Math.max(0, words(w, right - leftEnd, W));
        }
        for (int i = with; i < count; i++) w[i] = 36;
        for (int i = 0; i < count; i++) at[i] = x = (i == 0 ? right : at[i - 1] - 10) - w[i];
        if (onCustomize != null) {
            if (pill("title-customize", with > 0 ? WORDS[0] : null, IC_BRUSH, at[0], y, w[0], true)) onCustomize.run();
            if (pill("title-skins", with > 1 ? WORDS[1] : null, IC_SHIRT, at[1], y, w[1], false)) KxSkinsScreen.open(screen);
        }
        socialPill(screen, x, y, w[social], with > social);
        for (int i = with; i < count; i++) if (Kx.hover(IDS[first + i], at[i], y, 36, 36)) Kx.tip(WORDS[first + i], at[i], y + 42, false);
        x = Math.min(x, px);
        cornerBox = new float[] {x, 40, W - 48 - x, y == 52 ? 60 : 108};
        cornerUnit = Kx.u;
        float pkX = x - 10 - switchW, pkY = y == 52 ? 112 : y + 48;          // 12 below the card or the buttons
        boolean below = y != 52 || pkX < leftEnd;
        cornerEnd = below ? pkY + 36 : 100;
        cornerLeft = Kx.px(below ? x : pkX);
        cornerAt = System.nanoTime();
        return new float[] {below ? W - 48 - switchW : pkX, below ? pkY : 52};
    }

    /** Is the GUI point on anything {@link #corner} drew (or the open list)? */
    public static boolean cornerCoversGui(double gx, double gy) {
        float x = (float) (gx * Kx.guiScale() / cornerUnit), y = (float) (gy * Kx.guiScale() / cornerUnit);
        float[] b = cornerBox;
        return coversGui(gx, gy) || x >= b[0] && y >= b[1] && x < b[0] + b[2] && y < b[1] + b[3];
    }

    private static final String[] WORDS = {"Customize", "Skins", "Social"}, IDS = {"title-customize", "title-skins", "title-social"};

    /** The Social button with its number, in the corner of every title and of the pause screens; opens the drawer over {@code screen}. */
    private static void socialPill(Screen screen, float x, float y, float w, boolean word) {
        if (pill("title-social", word ? "Social" : null, IC_PEOPLE, x, y, w, false)) KxSocialScreen.open(screen, null);
        badge(LobbyNotes.count(), word ? 99 : 9, x + w - (word ? 7 : 5), y + 3);
    }

    /** Where {@link #social} last drew the button (x, y, w in design units), and its units. */
    private static float[] socialBox = new float[3];
    private static float socialUnit = 1;

    /** Only the Social button, top right, for the pause screens without the row of the titles (Krovex classic and Minecraft's own). */
    public static void social(Screen screen) {
        float w = pillW("Social"), x = Kx.W - 40 - w, y = 24;
        socialPill(screen, x, y, w, true);
        socialBox = new float[] {x, y, w};
        socialUnit = Kx.u;
        cornerAt(Kx.px(x));
    }

    /** Is the GUI point on the button {@link #social} drew? */
    public static boolean socialCoversGui(double gx, double gy) {
        float x = (float) (gx * Kx.guiScale() / socialUnit), y = (float) (gy * Kx.guiScale() / socialUnit);
        return x >= socialBox[0] && y >= socialBox[1] && x < socialBox[0] + socialBox[2] && y < socialBox[1] + 36;
    }

    /** A screen with its own row in the top right corner says where that begins, in window pixels ({@link #cornerLeft}). */
    public static void cornerAt(float left) {
        cornerLeft = left;
        cornerAt = System.nanoTime();
    }

    /** The number on Social alone, for a row with its own look: its width (0 = nothing new), and drawn with its middle at ({@code cx}, {@code cy}). */
    public static float newsW() { return badgeW(LobbyNotes.count(), 99); }
    public static void news(float cx, float cy) { badge(LobbyNotes.count(), 99, cx, cy); }

    /**
     * How many of the buttons keep their word, Customize first: as many as fit with the switch beside them (at least
     * Customize), else as many as fit without it, which then goes under the card; -1 = not even without words.
     * {@code w} = the widths with words.
     */
    static int words(float[] w, float room, float switchW) {
        for (int beside = 1; beside >= 0; beside--)
            for (int n = w.length; n >= beside; n--) {
                float need = 10 * (w.length - 1) + (beside == 1 ? 10 + switchW : 0);
                for (int i = 0; i < w.length; i++) need += i < n ? w[i] : 36;
                if (need <= room) return n;
            }
        return -1;
    }

    /** What waits for you (requests, invites, unread messages), on the corner of the Social button; nothing for 0. {@code most} = above it "9+" (less room without the word). */
    private static void badge(int n, int most, float cx, float cy) {
        if (n <= 0) return;
        String s = number(n, most);
        float w = badgeW(n, most);
        Kx.box(cx - w / 2, cy - 10, w, 20, 10, Kx.solid(0xFFFFFFFF), 2, 0xFF120A26);
        Kx.textBoxC(s, cx, cy - 6, 12, 800, 0xFF120A26);
    }

    private static String number(int n, int most) { return n > most ? most + "+" : Integer.toString(n); }
    private static float badgeW(int n, int most) { return n <= 0 ? 0 : Math.max(20, Kx.textW(number(n, most), 12, 800) + 11); }

    private static float pillW(String label) { return Kx.textW(label, Kx.sz(13), 700) + 14 + 18 + 8 + 16; }

    /** One round button of the corner, in the theme's colours ({@code main}) or dark glass like the switch. {@code label} null = only its icon. */
    private static boolean pill(String id, String label, String icon, float x, float y, float w, boolean main) {
        float h = 36, hv = Kx.fade(id + "#h", Kx.hover(id, x, y, w, h), .15f), ts = Kx.sz(13);
        if (main) Kx.shadow(x, y, w, h, h / 2, 6, 18, 0x807C3AED);
        Kx.box(x, y, w, h, h / 2, main ? Kx.navOn() : Kx.solid(0xB3120A26), 1, main ? 0x59FFFFFF : 0x40FFFFFF);
        if (hv > 0) Kx.rect(x, y, w, h, h / 2, (Math.round(hv * 0x2E) << 24) | 0xFFFFFF);
        Kx.icon(icon, label == null ? x + (w - 16) / 2 : x + 14, y + (h - 16) / 2, 16, 2f, 0xFFFFFFFF);
        if (label != null) Kx.textBox(label, x + 14 + 18 + 8, y + (h - ts) / 2, ts, 700, 0xFFFFFFFF);
        return Kx.area(id, x, y, w, h);
    }
}
