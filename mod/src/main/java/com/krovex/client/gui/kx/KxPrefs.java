package com.krovex.client.gui.kx;

import com.krovex.client.KrovexConfigPaths;
import com.krovex.theme.json.Json;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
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
    // Fixed-accent menu themes. The string is the value saved in ui-settings.json, so never rename one.
    // Hue, surfaces, description and card order live in the theme table in Kx.
    public static final String NIGHTFALL = "Nightfall";
    public static final String OCEAN = "Ocean", EMERALD = "Emerald", MINT = "Mint", SUNSET = "Sunset", GOLD = "Gold",
            CRIMSON = "Crimson", ROSE = "Rose", MIDNIGHT = "Midnight", OBSIDIAN_RED = "Obsidian Red";
    /** Every menu theme name, in the Theme page's order. */
    public static boolean validTheme(String s) { return Kx.themeIndex(s) >= 0; }

    public String theme = NIGHTFALL;
    public int hue = 0;                 // Custom theme accent: hue rotation in degrees from the purple
    public boolean reduceAnimations, reduceBlur, largerText, highContrast, colourBlind;
    public boolean clickSounds = true, customMenu = true, customChat = true, playIntro = true;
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
    /** Pause screen look: the new one (STYLE_NEW, default, also for existing installs), the classic Krovex pause (STYLE_CLASSIC) or Minecraft's own (STYLE_VANILLA). */
    public String pauseStyle = STYLE_NEW;
    public static final String STYLE_VANILLA = "vanilla";
    /** The new pause screen with the camera swung round to look at your real player (PauseCam). */
    public static final String STYLE_SPOTLIGHT = "spotlight";

    /**
     * The pause look as one choice: 0 New, 1 Krovex classic, 2 Vanilla. Vanilla is also shown when the older "Custom Pause
     * Appearance" switch (escape-menu.json) is off, so the two never disagree.
     */
    public static int pauseChoice() {
        KxPrefs p = get();
        var esc = com.krovex.client.KrovexClientMod.escapeMenuSettings();
        if (STYLE_VANILLA.equals(p.pauseStyle) || (esc != null && !esc.customPauseAppearanceEnabled())) return 2;
        if (STYLE_SPOTLIGHT.equals(p.pauseStyle)) return 3;
        return STYLE_CLASSIC.equals(p.pauseStyle) ? 1 : 0;
    }

    /** Sets the pause look (0 New, 1 Krovex classic, 2 Vanilla) and saves; New / classic also turn Custom Pause Appearance back on. */
    public static void setPauseChoice(int i) {
        KxPrefs p = get();
        p.pauseStyle = i == 3 ? STYLE_SPOTLIGHT : i == 2 ? STYLE_VANILLA : i == 1 ? STYLE_CLASSIC : STYLE_NEW;
        p.save();
        var esc = com.krovex.client.KrovexClientMod.escapeMenuSettings();
        if (i != 2 && esc != null && !esc.customPauseAppearanceEnabled()) {
            esc.setCustomPauseAppearanceEnabled(true);
            esc.save(KrovexConfigPaths.escapeMenuSettingsFile());
        }
    }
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
            Map<String, Object> m = Json.parseObject(Files.readString(f, StandardCharsets.UTF_8));
            p.theme = m.get("theme") instanceof String s && validTheme(s) ? s : PURPLE;
            p.hue = num(m, "hue", 0) % 360;
            p.reduceAnimations = bool(m, "reduceAnimations", false);
            p.reduceBlur = bool(m, "reduceBlur", false);
            p.largerText = bool(m, "largerText", false);
            p.highContrast = bool(m, "highContrast", false);
            p.colourBlind = bool(m, "colourBlind", false);
            p.clickSounds = bool(m, "clickSounds", true);
            p.customMenu = bool(m, "customMenu", true);
            p.customChat = bool(m, "customChat", true);
            p.playIntro = bool(m, "playIntro", true);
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
            p.pauseStyle = STYLE_CLASSIC.equals(m.get("pauseStyle")) ? STYLE_CLASSIC
                    : STYLE_VANILLA.equals(m.get("pauseStyle")) ? STYLE_VANILLA
                    : STYLE_SPOTLIGHT.equals(m.get("pauseStyle")) ? STYLE_SPOTLIGHT : STYLE_NEW;
            p.pauseMedia = bool(m, "pauseMedia", true);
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
        } catch (IOException | RuntimeException ignored) {
            // unreadable: keep defaults, the next save rewrites it
        }
        return p;
    }

    public void save() {
        freshFile = false;
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("theme", theme);
        m.put("hue", hue);
        m.put("reduceAnimations", reduceAnimations);
        m.put("reduceBlur", reduceBlur);
        m.put("largerText", largerText);
        m.put("highContrast", highContrast);
        m.put("colourBlind", colourBlind);
        m.put("clickSounds", clickSounds);
        m.put("customMenu", customMenu);
        m.put("customChat", customChat);
        m.put("playIntro", playIntro);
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
        m.put("pauseStyle", pauseStyle);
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
        try {
            Files.createDirectories(file().getParent());
            Path tmp = file().resolveSibling("ui-settings.json.tmp");
            Files.writeString(tmp, Json.write(m, true), StandardCharsets.UTF_8);
            Files.move(tmp, file(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException ignored) {
            // a lost preference is not worth crashing for
        }
    }

    private static boolean bool(Map<String, Object> m, String k, boolean def) { return m.get(k) instanceof Boolean b ? b : def; }
    private static int num(Map<String, Object> m, String k, int def) { return m.get(k) instanceof Number n ? n.intValue() : def; }
}
