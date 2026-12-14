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
    public static final String PURPLE = "Purple Glass", MONO = "Monochrome", CUSTOM = "Custom";

    public String theme = PURPLE;
    public int hue = 0;                 // Custom theme accent: hue rotation in degrees from the purple
    public boolean reduceAnimations, reduceBlur, largerText, highContrast, colourBlind;
    public boolean clickSounds = true, customMenu = true, customChat = true, playIntro = true;
    public int menuScale = 100;         // 80..130 step 5
    public int backgroundOpacity = 100; // menu panel opacity, 0..100
    public boolean sidebarCompact;
    /** Outline of HUD modules whose background is at 0%: width in tenths of a design px (10..60) and white or theme colour. */
    public int hudOutlineWidth = 25;
    public boolean hudOutlineTheme;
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
            p.theme = m.get("theme") instanceof String s && (s.equals(PURPLE) || s.equals(MONO) || s.equals(CUSTOM)) ? s : PURPLE;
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
            p.hudOutlineWidth = Math.clamp(num(m, "hudOutlineWidth", 25), 10, 60);
            p.hudOutlineTheme = bool(m, "hudOutlineTheme", false);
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
        m.put("hudOutlineWidth", hudOutlineWidth);
        m.put("hudOutlineTheme", hudOutlineTheme);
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
