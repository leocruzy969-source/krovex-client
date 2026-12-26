package com.krovex.client.gui.kx;

import com.krovex.client.KrovexConfigPaths;
import com.krovex.client.config.ConfigFiles;
import com.krovex.client.gui.kx.screens.title.SceneSpec;
import com.krovex.theme.json.Json;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Interface settings of the purple glass GUI (config/krovex-client/ui-settings.json): menu theme, accessibility,
 * the Custom menu / Custom chat / Play launch intro switches, sidebar state, favourites and the first-launch flag.
 * Settings that already existed before (quick popup, Custom Pause Appearance, fonts, RGB wave, Bubbly) stay in their
 * own files; this class only holds what is new. Saved on every change (small file, written off the render path is
 * not needed: it is a few hundred bytes and only changes on a click).
 */
public final class KxPrefs {
    public static final String PURPLE = "Purple Glass", MONO = "Monochrome", CUSTOM = "Custom", BLACK = "Black";
    // Fixed menu themes (presets: a base + an accent). The string is the value saved in ui-settings.json, so never
    // rename one. Base, accent, description and card order live in the theme table in Kx (newer presets such as
    // "Arctic" or "Ember" only exist there).
    public static final String NIGHTFALL = "Nightfall";
    public static final String OCEAN = "Ocean", EMERALD = "Emerald", MINT = "Mint", SUNSET = "Sunset", GOLD = "Gold",
            CRIMSON = "Crimson", ROSE = "Rose", MIDNIGHT = "Midnight", OBSIDIAN_RED = "Obsidian Red";
    /** Every menu theme name, in the Theme page's order. */
    public static boolean validTheme(String s) { return Kx.themeIndex(s) >= 0; }

    public String theme = NIGHTFALL;
    public int hue = 0;                 // Custom theme accent: hue rotation in degrees from the purple
    /** Custom theme: the base (a Kx base id: glass, nightfall, oled, graphite, slate, navy, warm, forest, wine). */
    public String base = "glass";
    /** Custom theme accent: saturation (0 = Silver .. 100) and brightness (50..180) in percent, after the hue above. */
    public int accentSat = 100, accentBright = 100;
    /** The colour last picked in the custom accent picker (0xRRGGBB, -1 = none): only keeps the picker's thumbs in place. */
    public int accentRgb = -1;
    public boolean reduceAnimations, reduceBlur, largerText, highContrast, colourBlind;
    public boolean clickSounds = true, customMenu = true, customChat = true, playIntro = true;
    /** The loading screen at the start of the game: a key of screens.intro.IntroStyle. */
    public String introStyle = "gate";
    public int menuScale = 100;         // 80..130 step 5
    public int backgroundOpacity = 100; // menu panel opacity, 0..100
    public boolean sidebarCompact;
    /** Which Krovex menu Right Shift opens: the new deck menu (gui.deck) or the classic sidebar menu. */
    public static final String STYLE_NEW = "new", STYLE_CLASSIC = "classic";
    public String menuStyle = STYLE_NEW;
    /** Accent palette of the new menu: "violet" or "blue". */
    public String deckAccent = "violet";
    /** HUD + menu font picked on the Theme page; "" = the active HUD colour preset's own font. Kept apart from the colours so picking a preset never makes a copy. */
    public String hudFont = "";
    /** One-time clean-up of the old "<name> (edited)" HUD colour copies has run. */
    public boolean themeCleanV1;
    /** New menu: classic-style strong glass + glossy buttons (false = the two-tone look). */
    public boolean deckStrongGlass = false;
    /** New menu: a left sidebar listing every page instead of the header tabs. */
    public boolean deckSidebar = false;
    /** Outline of HUD modules whose background is at 0%: width in tenths of a design px (10..60) and white or theme colour. */
    public int hudOutlineWidth = 25;
    public boolean hudOutlineTheme;
    /** HUD text turns dark over a bright world and light over a dark one (HudContrast). */
    public boolean hudAdaptiveText;
    /**
     * Pause screen look: the new one (STYLE_NEW, default), the classic Krovex pause (STYLE_CLASSIC),
     * Minecraft's own (STYLE_VANILLA), Spotlight or Dock. A choice saved in ui-settings.json is kept as it is.
     */
    public String pauseStyle = STYLE_NEW;
    public static final String STYLE_VANILLA = "vanilla";
    /** The new pause screen with the camera swung round to look at your real player (PauseCam). */
    public static final String STYLE_SPOTLIGHT = "spotlight";
    /** Your player in front of the blurred world, every button in one bar at the bottom (PauseDock). */
    public static final String STYLE_DOCK = "dock";

    /**
     * The pause look as one choice: 0 New, 1 Krovex classic, 2 Vanilla, 3 Spotlight, 4 Dock. Vanilla is also shown when the older "Custom Pause
     * Appearance" switch (escape-menu.json) is off, so the two never disagree.
     */
    public static int pauseChoice() {
        KxPrefs p = get();
        var esc = com.krovex.client.KrovexClientMod.escapeMenuSettings();
        if (STYLE_VANILLA.equals(p.pauseStyle) || (esc != null && !esc.customPauseAppearanceEnabled())) return 2;
        if (STYLE_SPOTLIGHT.equals(p.pauseStyle)) return 3;
        if (STYLE_DOCK.equals(p.pauseStyle)) return 4;
        return STYLE_CLASSIC.equals(p.pauseStyle) ? 1 : 0;
    }

    /** Sets the pause look (numbers as in pauseChoice) and saves; every Krovex look also turns Custom Pause Appearance back on. */
    public static void setPauseChoice(int i) {
        KxPrefs p = get();
        p.pauseStyle = i == 4 ? STYLE_DOCK : i == 3 ? STYLE_SPOTLIGHT : i == 2 ? STYLE_VANILLA : i == 1 ? STYLE_CLASSIC : STYLE_NEW;
        p.save();
        var esc = com.krovex.client.KrovexClientMod.escapeMenuSettings();
        if (i != 2 && esc != null && !esc.customPauseAppearanceEnabled()) {
            esc.setCustomPauseAppearanceEnabled(true);
            esc.save(KrovexConfigPaths.escapeMenuSettingsFile());
        }
    }
    /**
     * Title screen look when Custom menu is on: the classic Krovex title (default), the Scene (a Minecraft landscape
     * you can change), the Gateway (a stone hall that opens onto your sky), the Dock (your player, the buttons in a bar), the Lobby (a place where you stand with your friends), or Minecraft's own. The strings are saved in ui-settings.json, so never rename one.
     */
    public static final String TITLE_SCENE = "scene", TITLE_GATEWAY = "gateway", TITLE_DOCK = "dock", TITLE_CLASSIC = "classic", TITLE_VANILLA = "vanilla", TITLE_LOBBY = "lobby";
    public String titleStyle = TITLE_CLASSIC;
    /** Lobby title: the key of the place it is in (lobby.LobbyPlaces), and whether Quit asks first. */
    public String lobbyScene = "campfire";
    public boolean lobbyQuitAsk = true;
    /** Lobby title: small sounds of steps and things, and whether the spawns of servers you join are saved as places. */
    public boolean lobbySounds = true, lobbyServers = true;
    /** Scene title background: "photo" (Screenshot) or "world" (Block world); "" = not chosen yet, SceneSpec.style decides. */
    public String sceneStyle = "";
    /** Scene title, Screenshot style: land and tree kind; "" = not picked there yet, taken from the block world's if possible. */
    public String scenePhotoLand = "", scenePhotoTree = "";
    /**
     * Scene title, Block world style (see title.SceneSpec for the allowed values): land, tree kinds (comma list), tree amount
     * 0 none / 1 few / 2 many. The defaults of all scene fields are SceneSpec.DEFAULT.
     */
    public String sceneLand = "hills", sceneTrees = "cherry";
    public int sceneTreeAmount = 2;
    /** Scene title: time of day (sunrise, day, sunset, night, cycle) and weather (clear, rain, snow). */
    public String sceneTime = "day", sceneWeather = "clear";
    public boolean sceneClouds = true, sceneWater = true, sceneFlowers = true, sceneFireflies = true, scenePuddles = false;
    /** Scene title: how much rain and snow falls (1 = normal, .1 to 2). */
    public float sceneRain = 1, sceneSnow = 1;
    /** Scene title: the random seed of the landscape (Randomize picks a new one). */
    public int sceneSeed = 52;
    /** Dock (pause and title): the blurred world instead of the Scene landscape (pause only), and the landscape blurred on the pause screen / on the title. */
    public boolean dockWorld, dockBlur = true, dockTitleBlur;
    /** New pause screen: which widget cards show at the bottom left. */
    public boolean pauseMedia = true, pausePerf = true, pausePlayer = true;
    public boolean setupDone;
    public String notesSeen = "";       // fingerprint of the update notes already shown (see KxUpdateScreen.justUpdated)
    public String lastVersion = "";     // the Krovex version that last ran here (the "Updated" screen shows once)
    public long lastNativeCrashSeen;    // newest hs_err_pid*.log (hard Java crash) already shown; 0 = not started yet
    public long lastCrashSeen;          // newest crash report already shown on the Crash screen (file time, ms)
    public String previousVersion = ""; // the version before the last update (shown on the Updated screen)
    public final Set<String> favouriteModules = new LinkedHashSet<>();
    public final Set<String> favouriteSkies = new LinkedHashSet<>();
    /** Server addresses starred in the Multiplayer screen (shown first). */
    public final Set<String> favouriteServers = new LinkedHashSet<>();

    private static KxPrefs instance;
    private static Path file() { return KrovexConfigPaths.configDir().resolve("ui-settings.json"); }

    /** True when this file did not exist yet at load time (a brand new or pre-rebuild install). */
    public boolean freshFile;

    public static KxPrefs get() {
        if (instance == null) instance = load();
        return instance;
    }

    private static KxPrefs load() {
        KxPrefs p = new KxPrefs();
        Path f = file();
        if (!Files.exists(f)) { p.freshFile = true; return p; }
        try {
            Map<String, Object> m = Json.parseObject(ConfigFiles.readText(f));
            p.theme = m.get("theme") instanceof String s && validTheme(s) ? s : PURPLE;
            p.hue = num(m, "hue", 0) % 360;
            // files from before the base + accent split have none of these: Custom then stays Glass + the hue above
            p.base = m.get("base") instanceof String b && Kx.baseIndex(b) >= 0 ? b : "glass";
            p.accentSat = Math.clamp(num(m, "accentSat", 100), 0, 100);
            p.accentBright = Math.clamp(num(m, "accentBright", 100), 50, 180);
            p.accentRgb = num(m, "accentRgb", -1);
            p.reduceAnimations = bool(m, "reduceAnimations", false);
            p.reduceBlur = bool(m, "reduceBlur", false);
            p.largerText = bool(m, "largerText", false);
            p.highContrast = bool(m, "highContrast", false);
            p.colourBlind = bool(m, "colourBlind", false);
            p.clickSounds = bool(m, "clickSounds", true);
            p.customMenu = bool(m, "customMenu", true);
            p.customChat = bool(m, "customChat", true);
            p.playIntro = bool(m, "playIntro", true);
            if (m.get("introStyle") instanceof String is && com.krovex.client.gui.kx.screens.intro.IntroStyle.valid(is)) p.introStyle = is;
            p.menuScale = Math.clamp(Math.round(num(m, "menuScale", 100) / 5f) * 5, 80, 130);
            p.backgroundOpacity = Math.clamp(num(m, "backgroundOpacity", 100), 0, 100);
            p.sidebarCompact = bool(m, "sidebarCompact", false);
            p.menuStyle = STYLE_CLASSIC.equals(m.get("menuStyle")) ? STYLE_CLASSIC : STYLE_NEW;
            p.deckAccent = "blue".equals(m.get("deckAccent")) ? "blue" : "violet";
            p.deckStrongGlass = bool(m, "deckStrongGlass", false);
            p.hudFont = m.get("hudFont") instanceof String hf ? hf : "";
            p.themeCleanV1 = bool(m, "themeCleanV1", false);
            p.deckSidebar = bool(m, "deckSidebar", false);
            p.hudOutlineWidth = Math.clamp(num(m, "hudOutlineWidth", 25), 10, 60);
            p.hudOutlineTheme = bool(m, "hudOutlineTheme", false);
            p.hudAdaptiveText = bool(m, "hudAdaptiveText", false);
            // the test builds 0.1.253 - 0.1.269 saved "classic" as their default, which nobody picked: those get the new one
            boolean classic = STYLE_CLASSIC.equals(m.get("pauseStyle"))
                    && !(m.get("lastVersion") instanceof String v && v.matches("0\\.1\\.2(5[3-9]|6\\d)"));
            p.pauseStyle = classic ? STYLE_CLASSIC
                    : STYLE_VANILLA.equals(m.get("pauseStyle")) ? STYLE_VANILLA
                    : STYLE_SPOTLIGHT.equals(m.get("pauseStyle")) ? STYLE_SPOTLIGHT
                    : STYLE_DOCK.equals(m.get("pauseStyle")) ? STYLE_DOCK : STYLE_NEW;
            loadTitle(p, m);
            p.pauseMedia = bool(m, "pauseMedia", true);
        p.dockWorld = bool(m, "dockWorld", false);
        p.dockBlur = bool(m, "dockBlur", true);
        p.dockTitleBlur = bool(m, "dockTitleBlur", false);
            p.pausePerf = bool(m, "pausePerf", true);
            p.pausePlayer = bool(m, "pausePlayer", true);
            p.setupDone = bool(m, "setupDone", false);
            p.lastVersion = m.get("lastVersion") instanceof String s ? s : "";
            p.notesSeen = m.get("notesSeen") instanceof String s2 ? s2 : "";
            p.previousVersion = m.get("previousVersion") instanceof String s ? s : "";
            p.lastCrashSeen = m.get("lastCrashSeen") instanceof Number n ? n.longValue() : 0L;
            p.lastNativeCrashSeen = m.get("lastNativeCrashSeen") instanceof Number n2 ? n2.longValue() : 0L;
            if (m.get("favouriteModules") instanceof List<?> l) for (Object o : l) if (o instanceof String s) p.favouriteModules.add(s);
            if (m.get("favouriteSkies") instanceof List<?> l) for (Object o : l) if (o instanceof String s) p.favouriteSkies.add(s);
            if (m.get("favouriteServers") instanceof List<?> l) for (Object o : l) if (o instanceof String s) p.favouriteServers.add(s);
        } catch (IOException | RuntimeException e) {
            // unreadable: defaults, the old file is kept as ui-settings.json.broken. It existed, so this is not a first
            // launch: the setup must not come back
            ConfigFiles.keepBroken(f, e);
            p = new KxPrefs();
            p.setupDone = true;
        }
        return p;
    }

    public void save() {
        freshFile = false;
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("theme", theme);
        m.put("hue", hue);
        m.put("base", base);
        m.put("accentSat", accentSat);
        m.put("accentBright", accentBright);
        m.put("accentRgb", accentRgb);
        m.put("reduceAnimations", reduceAnimations);
        m.put("reduceBlur", reduceBlur);
        m.put("largerText", largerText);
        m.put("highContrast", highContrast);
        m.put("colourBlind", colourBlind);
        m.put("clickSounds", clickSounds);
        m.put("customMenu", customMenu);
        m.put("customChat", customChat);
        m.put("playIntro", playIntro);
        m.put("introStyle", introStyle);
        m.put("menuScale", menuScale);
        m.put("backgroundOpacity", backgroundOpacity);
        m.put("sidebarCompact", sidebarCompact);
        m.put("menuStyle", menuStyle);
        m.put("deckAccent", deckAccent);
        m.put("deckStrongGlass", deckStrongGlass);
        m.put("hudFont", hudFont);
        m.put("themeCleanV1", themeCleanV1);
        m.put("deckSidebar", deckSidebar);
        m.put("hudOutlineWidth", hudOutlineWidth);
        m.put("hudOutlineTheme", hudOutlineTheme);
        m.put("hudAdaptiveText", hudAdaptiveText);
        m.put("pauseStyle", pauseStyle);
        m.put("titleStyle", titleStyle);
        m.put("lobbyScene", lobbyScene);
        m.put("lobbyQuitAsk", lobbyQuitAsk);
        m.put("lobbySounds", lobbySounds);
        m.put("lobbyServers", lobbyServers);
        m.put("sceneStyle", sceneStyle);
        m.put("scenePhotoLand", scenePhotoLand);
        m.put("scenePhotoTree", scenePhotoTree);
        m.put("sceneLand", sceneLand);
        m.put("sceneTrees", sceneTrees);
        m.put("sceneTreeAmount", sceneTreeAmount);
        m.put("sceneTime", sceneTime);
        m.put("sceneWeather", sceneWeather);
        m.put("sceneClouds", sceneClouds);
        m.put("sceneWater", sceneWater);
        m.put("scenePuddles", scenePuddles);
        m.put("sceneRain", (double) sceneRain);
        m.put("sceneSnow", (double) sceneSnow);
        m.put("sceneFlowers", sceneFlowers);
        m.put("sceneFireflies", sceneFireflies);
        m.put("sceneSeed", sceneSeed);
        m.put("dockWorld", dockWorld);
        m.put("dockBlur", dockBlur);
        m.put("dockTitleBlur", dockTitleBlur);
        m.put("pauseMedia", pauseMedia);
        m.put("pausePerf", pausePerf);
        m.put("pausePlayer", pausePlayer);
        m.put("setupDone", setupDone);
        m.put("lastVersion", lastVersion);
        m.put("notesSeen", notesSeen);
        m.put("previousVersion", previousVersion);
        m.put("lastCrashSeen", lastCrashSeen);
        m.put("lastNativeCrashSeen", lastNativeCrashSeen);
        m.put("favouriteModules", new ArrayList<Object>(favouriteModules));
        m.put("favouriteSkies", new ArrayList<Object>(favouriteSkies));
        m.put("favouriteServers", new ArrayList<Object>(favouriteServers));
        ConfigFiles.save(file(), Json.write(m, true));
    }

    /**
     * Reads the title screen settings from {@code m} (ui-settings.json or a share code); a missing or unknown value keeps
     * what {@code p} has, so older files load with the defaults.
     */
    public static void loadTitle(KxPrefs p, Map<?, ?> m) {
        if (m.get("titleStyle") instanceof String s && (TITLE_SCENE.equals(s) || TITLE_GATEWAY.equals(s) || TITLE_DOCK.equals(s) || TITLE_CLASSIC.equals(s) || TITLE_VANILLA.equals(s) || TITLE_LOBBY.equals(s))) p.titleStyle = s;
        if (m.get("lobbyScene") instanceof String s && com.krovex.client.lobby.LobbyPlaces.valid(s)) p.lobbyScene = s;
        if (m.get("lobbyQuitAsk") instanceof Boolean b) p.lobbyQuitAsk = b;
        if (m.get("lobbySounds") instanceof Boolean b) p.lobbySounds = b;
        if (m.get("lobbyServers") instanceof Boolean b) p.lobbyServers = b;
        if (m.get("sceneStyle") instanceof String || m.get("sceneLand") instanceof String) {
            // a scene from before there were two styles only has a land and trees: those decide the style (SceneSpec.style)
            p.sceneStyle = m.get("sceneStyle") instanceof String s && SceneSpec.validStyle(s) ? s : "";
            p.scenePhotoLand = m.get("scenePhotoLand") instanceof String s && SceneSpec.validLand(s) ? s : "";
            p.scenePhotoTree = m.get("scenePhotoTree") instanceof String s && SceneSpec.index(SceneSpec.TREES, s) >= 0 ? s : "";
        }
        if (m.get("sceneLand") instanceof String s && SceneSpec.validLand(s)) p.sceneLand = s;
        if (m.get("sceneTrees") instanceof String s) p.sceneTrees = SceneSpec.cleanTrees(s);
        if (m.get("sceneTreeAmount") instanceof Number n) p.sceneTreeAmount = Math.clamp(n.intValue(), 0, 2);
        if (m.get("sceneTime") instanceof String s && SceneSpec.validTime(s)) p.sceneTime = s;
        if (m.get("sceneWeather") instanceof String s && SceneSpec.validWeather(s)) p.sceneWeather = s;
        if (m.get("sceneClouds") instanceof Boolean b) p.sceneClouds = b;
        if (m.get("sceneWater") instanceof Boolean b) p.sceneWater = b;
        if (m.get("scenePuddles") instanceof Boolean b) p.scenePuddles = b;
        if (m.get("sceneRain") instanceof Number n) p.sceneRain = Math.clamp(n.floatValue(), .1f, 2f);
        if (m.get("sceneSnow") instanceof Number n) p.sceneSnow = Math.clamp(n.floatValue(), .1f, 2f);
        if (m.get("sceneFlowers") instanceof Boolean b) p.sceneFlowers = b;
        if (m.get("sceneFireflies") instanceof Boolean b) p.sceneFireflies = b;
        if (m.get("sceneSeed") instanceof Number n) p.sceneSeed = n.intValue();
    }

    private static boolean bool(Map<String, Object> m, String k, boolean def) { return m.get(k) instanceof Boolean b ? b : def; }
    private static int num(Map<String, Object> m, String k, int def) { return m.get(k) instanceof Number n ? n.intValue() : def; }
}
