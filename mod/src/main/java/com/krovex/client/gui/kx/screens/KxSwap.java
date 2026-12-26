package com.krovex.client.gui.kx.screens;

import com.krovex.client.gui.kx.KxPrefs;
import net.minecraft.client.gui.screen.Screen;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/**
 * Custom menu: when it is ON, every vanilla screen that has a Krovex version is replaced the moment the game opens it
 * (MinecraftClient.setScreen, see KrovexScreenSwapMixin); OFF shows the vanilla screen. One setting for all screens:
 * flipping it on any corner switch or in Settings > General changes it everywhere, and the current screen is swapped
 * at once to its other version.
 */
public final class KxSwap {
    private KxSwap() {}

    /** A Krovex screen that stands in for a vanilla one; {@link #vanilla()} builds the vanilla screen it replaces. */
    public interface Custom { Screen vanilla(); }

    private record Rule(Class<? extends Screen> type, Function<Screen, Screen> make) {}

    /**
     * Krovex versions of the game's menus (swapped screens, KxSkin and KxPaintOver): Custom menu on and a Krovex title
     * (Scene or classic). With the "Vanilla" title every menu is the game's own too. The pause menu (Pause setting) and
     * the chat (Custom chat) keep their own settings, and start-up (setup, crash report, "Updated") still shows.
     */
    public static boolean menusOn() {
        return KxPrefs.get().customMenu && !com.krovex.client.gui.kx.screens.title.TitleStyle.vanillaMenus();
    }

    /** Swaps that follow their own setting, not the title style: start-up and the pause menu. */
    private static boolean ownSetting(Class<? extends Screen> type) {
        return type == net.minecraft.client.gui.screen.TitleScreen.class || type == net.minecraft.client.gui.screen.GameMenuScreen.class;
    }
    private static final List<Rule> RULES = new ArrayList<>();

    /** Registers: when the game opens exactly {@code type} and Custom menu is on, open {@code make(original)} instead. */
    public static <T extends Screen> void register(Class<T> type, Function<T, Screen> make) {
        RULES.add(new Rule(type, s -> make.apply(type.cast(s))));
    }

    /** Called with every screen the game is about to open. */
    public static Screen swap(Screen screen) {
        // you died or the server opened a container over the Spotlight pause: the camera, hand and HUD come back now
        // (PauseCam otherwise stays in front of you while any screen is open)
        if (screen instanceof net.minecraft.client.gui.screen.DeathScreen || screen instanceof net.minecraft.client.gui.screen.ingame.HandledScreen<?>)
            com.krovex.client.features.PauseCam.letGo();
        // Custom chat is its own setting (Custom menu does not change the chat)
        if (screen != null && screen.getClass() == net.minecraft.client.gui.screen.ChatScreen.class && KxPrefs.get().customChat) {
            try { return KxChatScreen.of((net.minecraft.client.gui.screen.ChatScreen) screen); } catch (RuntimeException e) { return screen; }
        }
        // a shared Lobby is the title for as long as it lasts, also where the game's own one is picked
        if (screen != null && screen.getClass() == net.minecraft.client.gui.screen.TitleScreen.class && !KxPrefs.get().customMenu
                && com.krovex.client.lobby.live.LobbyLive.shows()) return new KxTitleScreen();
        if (screen == null || screen instanceof Custom || !KxPrefs.get().customMenu) return screen;
        boolean menus = menusOn();
        for (Rule r : RULES) {
            if (screen.getClass() == r.type()) {
                if (!menus && !ownSetting(r.type())) return screen;         // "Vanilla" title: the game's own menu
                try { return r.make().apply(screen); } catch (RuntimeException e) { return screen; }   // never block a screen
            }
        }
        return screen;
    }

    private static boolean registered, startupShown;

    /**
     * Start-up order: first-time setup, else a crash report from last time, else "Updated" once, then the title. The
     * title is the one picked in Settings > Menu > Title screen: the Krovex one (Scene or classic, same screen) or, for
     * "Vanilla", the game's own {@code original}, which is passed through unchanged.
     */
    private static Screen firstScreen(Screen original) {
        if (KxWelcomeScreen.needed()) return new KxWelcomeScreen();
        Screen title = com.krovex.client.gui.kx.screens.title.TitleStyle.vanilla() ? original : new KxTitleScreen();
        if (startupShown) return title;
        startupShown = true;
        Screen next = title;
        if (KxUpdateScreen.justUpdated()) next = new KxUpdateScreen(KxUpdateScreen.State.UPDATED, next);
        java.nio.file.Path crash = KxCrashScreen.pending();
        if (crash != null && KxCrashScreen.shownByLauncher(crash)) crash = null;   // the launcher explained it when it happened
        return crash != null ? new KxCrashScreen(crash, next) : next;
    }

    public static void registerAll() {
        if (registered) return;
        registered = true;
        register(net.minecraft.client.gui.screen.TitleScreen.class, KxSwap::firstScreen);
        register(net.minecraft.client.gui.screen.AccessibilityOnboardingScreen.class, KxOnboardingScreen::new);   // the very first screen
        register(net.minecraft.client.gui.screen.world.SelectWorldScreen.class, s -> new KxWorldsScreen(KxHost.parentOf(s)));
        register(net.minecraft.client.gui.screen.multiplayer.MultiplayerScreen.class, s -> new KxServersScreen(KxHost.parentOf(s)));
        register(net.minecraft.client.gui.screen.multiplayer.AddServerScreen.class, KxAddServerScreen::of);
        // pause: Krovex look when Custom menu AND Custom Pause Appearance are on (F3+Esc pause without menu stays vanilla)
        RULES.add(new Rule(net.minecraft.client.gui.screen.GameMenuScreen.class, s ->
                ((net.minecraft.client.gui.screen.GameMenuScreen) s).shouldShowMenu()
                        && com.krovex.client.KrovexClientMod.escapeMenuSettings().customPauseAppearanceEnabled()
                        && !KxPrefs.STYLE_VANILLA.equals(KxPrefs.get().pauseStyle)   // Menus > Pause menu "Vanilla"
                        ? new KxPauseScreen() : s));       // also with Essential: it is kept off this one screen (KrovexEssentialPause*Mixin)
        register(net.minecraft.client.gui.screen.option.OptionsScreen.class,
                s -> new KxOptionsScreen(KxHost.parentOf(s), net.minecraft.client.MinecraftClient.getInstance().options));
        // vanilla pause: no corner switch, its "Pause:" drop-down is the way back (pause.VanillaPauseHook)
        register(net.minecraft.client.gui.screen.option.ControlsOptionsScreen.class,
                s -> new KxControlsScreen(KxHost.parentOf(s), net.minecraft.client.MinecraftClient.getInstance().options));
        register(net.minecraft.client.gui.screen.option.VideoOptionsScreen.class, s -> new KxVideoScreen(KxHost.parentOf(s)));
        try {     // Sodium's own video screen: Krovex's replaces it (Sodium's options are shown inside, see KxVideoScreen)
            @SuppressWarnings("unchecked") Class<? extends Screen> sod = (Class<? extends Screen>) Class.forName("net.caffeinemc.mods.sodium.client.gui.VideoSettingsScreen");
            RULES.add(new Rule(sod, s -> new KxVideoScreen(KxHost.parentOf(s))));
        } catch (ClassNotFoundException | LinkageError ignored) { }
        var mcl = net.minecraft.client.MinecraftClient.getInstance();
        register(net.minecraft.client.gui.screen.option.LanguageOptionsScreen.class,
                s -> new KxLanguageScreen(KxHost.parentOf(s), mcl.options, mcl.getLanguageManager()));
        register(net.minecraft.client.gui.screen.option.AccessibilityOptionsScreen.class,
                s -> new KxAccessibilityScreen(KxHost.parentOf(s), mcl.options));
        KxSkin.register();
        // painted over like KxSkin's, after it: the menus behind Create New World, Realms and the message card
        KxPaintOver.add(net.minecraft.client.gui.screen.world.EditGameRulesScreen.class, KxGameRules::draw);
        KxPaintOver.add(net.minecraft.client.gui.screen.world.ExperimentsScreen.class, KxExperiments::draw);
        KxPaintOver.add(net.minecraft.client.gui.screen.world.CustomizeBuffetLevelScreen.class, KxCustomizeWorld::biome);
        KxPaintOver.add(net.minecraft.client.gui.screen.world.CustomizeFlatLevelScreen.class, KxCustomizeWorld::flat);
        KxPaintOver.add(net.minecraft.client.gui.screen.world.PresetsScreen.class, KxCustomizeWorld::presets);
        KxPaintOver.register();
        KxChatScreen.registerVanillaCorner();
        com.krovex.client.gui.kx.screens.pause.VanillaPauseHook.register();     // vanilla pause: "Pause:" drop-down
        OptionsStyle.register();                                                 // vanilla Options: "Title:" / "Pause:" drop-down
        com.krovex.client.gui.kx.screens.title.VanillaTitleHook.register();      // title style "Vanilla": switch + intro
    }
}
