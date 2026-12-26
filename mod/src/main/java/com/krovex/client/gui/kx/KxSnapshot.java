package com.krovex.client.gui.kx;

import com.krovex.client.KrovexClientMod;
import com.krovex.client.features.Crosshair;
import com.krovex.client.features.KeybindConflicts;
import com.krovex.client.hud.HudProfile;
import com.krovex.client.modules.ModuleRegistry;
import com.krovex.client.modules.ModuleState;
import com.krovex.client.music.MusicPreferences;
import com.krovex.client.sky.SkyPreset;
import com.krovex.client.sky.SkyPresetStore;
import com.krovex.client.visuals.ColorGradeStore;
import com.krovex.theme.ThemeJsonCodec;
import com.krovex.theme.json.Json;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Everything a config holds: every module, on or off, with its options and HUD opacity, Krovex keybinds, all skies with
 * their settings, menu theme and menu choices, HUD colours, music, pause and popup choices, Color Grading with the saved
 * looks, and (for share codes only) the HUD layouts. Never
 * the account, Spotify sign-in, worlds, servers, waypoints, files on this PC, sharing choices or play stats.
 *
 * Share code format: "KRX2-" + base64url(raw deflate(JSON without defaults)), see {@link #encode}; old "KRX1-" + base64(JSON)
 * codes still load. Newer formats (KRX3-...) are refused.
 */
public final class KxSnapshot {
    private KxSnapshot() {}

    public static final int VERSION = 1;

    /** The current settings. {@code withHud} adds the active HUD layout (share codes and backup files). */
    public static Map<String, Object> capture(String name, boolean withHud) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("v", VERSION);
        m.put("name", name == null ? "My setup" : name);
        var store = KrovexClientMod.moduleStateStore();
        List<Object> mods = new ArrayList<>();
        for (var d : ModuleRegistry.all()) mods.add(withoutPrivate(store.stateFor(d.id()).toMap()));
        m.put("modules", mods);
        Map<String, Object> keys = new LinkedHashMap<>();
        for (KeyBinding b : KeybindConflicts.ours()) keys.put(b.getId(), b.getBoundKeyTranslationKey());
        m.put("keys", keys);
        var skies = KrovexClientMod.skyPresetStore();
        if (skies != null) {
            Map<String, Object> sky = new LinkedHashMap<>();
            sky.put("enabled", skies.enabled());
            sky.put("active", skies.active().id());
            var tune = skies.active();
            sky.put("intensity", (double) tune.intensity());
            sky.put("speed", (double) tune.animationSpeed());
            sky.put("animate", tune.animationEnabled());
            sky.put("lowMotion", tune.lowMotion());
            sky.put("all", skiesMap(skies));
            m.put("sky", sky);
        }
        Map<String, Object> theme = new LinkedHashMap<>();
        KxPrefs p = KxPrefs.get();
        theme.put("menu", p.theme);
        theme.put("hue", p.hue);
        // the Custom mix (base + accent), also while another theme is on; older clients fall back to Custom = Glass + hue
        theme.put("base", p.base);
        if (p.accentSat != 100) theme.put("accentSat", p.accentSat);
        if (p.accentBright != 100) theme.put("accentBright", p.accentBright);
        theme.put("outlineWidth", p.hudOutlineWidth);
        theme.put("outlineTheme", p.hudOutlineTheme);
        theme.put("font", p.hudFont);          // "" = the HUD colour preset's own font (0.1.228 ignores it)
        var music = KrovexClientMod.musicPreferences();
        if (music != null) theme.put("musicBackground", (double) music.hudBackground());
        if (music != null && music.ownColour()) theme.put("musicColour", (double) music.customColour());
        var style = KrovexClientMod.stylePreference();
        if (style != null) { theme.put("rainbow", style.rainbow()); theme.put("rainbowSpeed", (double) style.rainbowSpeed()); theme.put("bubbly", style.bubbly()); }
        var ts = KrovexClientMod.themeStore();
        if (ts != null) theme.put("hudTheme", ts.getActiveThemeId());
        m.put("theme", theme);
        ColorGradeStore cg = ColorGradeStore.get();
        Map<String, Object> grade = new LinkedHashMap<>();
        grade.put("on", cg.enabled());
        grade.put("saturation", (double) cg.saturation());
        grade.put("contrast", (double) cg.contrast());
        grade.put("warmth", (double) cg.warmth());
        grade.put("shadows", (double) cg.shadows());
        grade.put("brightness", (double) cg.brightness());
        grade.put("tintHue", (double) cg.tintHue());
        grade.put("tint", (double) cg.tint());
        grade.put("preset", cg.activePreset());
        grade.put("looks", cg.savedLooks());
        m.put("cg", grade);
        m.put("prefs", prefsMap(p));
        if (music != null) m.put("music", musicMap(music));
        var popup = KrovexClientMod.popupPreference();
        if (popup != null) m.put("quickPopup", popup.showQuickPopup());
        var esc = KrovexClientMod.escapeMenuSettings();
        if (esc != null) m.put("customPause", esc.customPauseAppearanceEnabled());
        // the player's own HUD colours travel whole (a built-in preset is already named by theme.hudTheme)
        if (ts != null && !ts.getActiveTheme().builtin()) m.put("hudColours", ThemeJsonCodec.toMap(ts.getActiveTheme()));
        if (withHud) {
            HudProfile hud = KrovexClientMod.hudProfileStore().active();
            hud.remember(com.krovex.client.hud.HudLayouts.live());
            putHud(m, hud);
        }
        return m;
    }

    /** A stored (not active) config as a share code sends it: its own settings and HUD layout, without private choices. */
    @SuppressWarnings("unchecked")
    static Map<String, Object> stored(String name, Map<String, Object> snap, HudProfile layout) {
        Map<String, Object> m = new LinkedHashMap<>(snap);
        m.put("v", VERSION);
        m.put("name", name);
        List<Object> mods = new ArrayList<>();
        if (snap.get("modules") instanceof List<?> l) {
            for (Object o : l) if (o instanceof Map<?, ?> mm) mods.add(withoutPrivate((Map<String, Object>) mm));
        }
        // modules newer than the stored config: using it here leaves them as they are now, so that is what it sends
        java.util.Set<String> have = new java.util.HashSet<>();
        for (Object o : mods) have.add(String.valueOf(((Map<?, ?>) o).get("moduleId")));
        var store = KrovexClientMod.moduleStateStore();
        for (var d : ModuleRegistry.all()) if (!have.contains(d.id())) mods.add(withoutPrivate(store.stateFor(d.id()).toMap()));
        m.put("modules", mods);
        // saved before HUD colours travelled whole (0.1.228): the config only names the player's own set, so add it
        var ts = KrovexClientMod.themeStore();
        if (ts != null && !(m.get("hudColours") instanceof Map<?, ?>) && m.get("theme") instanceof Map<?, ?> theme && theme.get("hudTheme") instanceof String id) {
            try {
                ts.findById(id).filter(t -> !t.builtin()).ifPresent(t -> m.put("hudColours", ThemeJsonCodec.toMap(t)));
            } catch (RuntimeException ignored) { }   // a damaged theme file
        }
        putHud(m, layout);
        return m;
    }

    /**
     * "hud" = the layout in use, which is all that Krovex versions from before there were several look at; "hudLayouts" =
     * the full list, only when the config has more than its plain "Main". Words that are not the name of a game mode are
     * never in there (HudLayout.toMap).
     */
    static void putHud(Map<String, Object> m, HudProfile hud) {
        m.put("hud", hud.inUseMap());
        Map<String, Object> all = hud.layoutsMap();
        if (all != null) m.put("hudLayouts", all); else m.remove("hudLayouts");
    }

    /** Loads a snapshot into the live settings (and saves every store). The HUD layout is applied only if present. */
    @SuppressWarnings("unchecked")
    public static void apply(Map<String, Object> m) {
        var store = KrovexClientMod.moduleStateStore();
        if (m.get("modules") instanceof List<?> mods) {
            for (Object o : mods) if (o instanceof Map<?, ?> mm && mm.get("moduleId") instanceof String) {   // no id: skip, never a crash
                ModuleState s = ModuleState.fromMap(keepPrivate((Map<String, Object>) mm));
                if (ModuleRegistry.byId(s.moduleId()) != null) store.put(s);
            }
            store.save();
        }
        if (m.get("keys") instanceof Map<?, ?> keys) {
            boolean changed = false;
            for (KeyBinding b : KeybindConflicts.ours()) {
                if (keys.get(b.getId()) instanceof String k) {
                    try { b.setBoundKey(InputUtil.fromTranslationKey(k)); changed = true; } catch (RuntimeException ignored) { }
                }
            }
            if (changed) { KeyBinding.updateKeysByCode(); net.minecraft.client.MinecraftClient.getInstance().options.write(); }
        }
        var skies = KrovexClientMod.skyPresetStore();
        if (skies != null && m.get("sky") instanceof Map<?, ?> sky) {
            if (sky.get("all") instanceof Map<?, ?> all) applySkies(skies, all);
            boolean known = sky.get("active") instanceof String id && skies.findById(id).isPresent();
            if (known) skies.setActive((String) sky.get("active"));
            if (sky.get("enabled") instanceof Boolean b) skies.setEnabled(b);
            // a sky this PC does not have (a picture of the sender): its settings must not land on the receiver's own sky
            if (known || !(sky.get("active") instanceof String)) tune(skies.active(), sky);
            skies.save();
        }
        if (m.get("theme") instanceof Map<?, ?> theme) {
            KxPrefs p = KxPrefs.get();
            if (theme.get("menu") instanceof String t && KxPrefs.validTheme(t)) p.theme = t;
            if (theme.get("hue") instanceof Number h) p.hue = Math.floorMod(h.intValue(), 360);
            if (KxPrefs.CUSTOM.equals(p.theme) || theme.get("base") instanceof String) {
                // codes from before the base + accent split carry none of these: their Custom is Glass + the hue
                p.base = theme.get("base") instanceof String b && Kx.baseIndex(b) >= 0 ? b : "glass";
                p.accentSat = theme.get("accentSat") instanceof Number n ? Math.clamp(n.intValue(), 0, 100) : 100;
                p.accentBright = theme.get("accentBright") instanceof Number n ? Math.clamp(n.intValue(), 50, 180) : 100;
                p.accentRgb = -1;
            }
            if (theme.get("outlineWidth") instanceof Number ow) p.hudOutlineWidth = Math.clamp(ow.intValue(), 10, 60);
            if (theme.get("outlineTheme") instanceof Boolean ot) p.hudOutlineTheme = ot;
            if (theme.get("font") instanceof String hf) { p.hudFont = hf; com.krovex.client.gui.KrovexFontRegistry.invalidate(); }
            var music = KrovexClientMod.musicPreferences();
            if (music != null) {
                // a code made with Music on "Theme" colour carries no musicColour: it switches the own colour off
                music.setOwnColour(theme.get("musicColour") instanceof Number);
                if (theme.get("musicColour") instanceof Number mc) music.setCustomColour(mc.intValue());
                music.save(com.krovex.client.KrovexConfigPaths.musicPreferencesFile());
            }
            if (music != null && theme.get("musicBackground") instanceof Number mb) {
                music.setHudBackground(mb.floatValue());
                music.save(com.krovex.client.KrovexConfigPaths.musicPreferencesFile());
            }
            p.save();
            var style = KrovexClientMod.stylePreference();
            if (style != null) {
                if (theme.get("rainbow") instanceof Boolean b) style.setRainbow(b);
                if (theme.get("rainbowSpeed") instanceof Number n) style.setRainbowSpeed(n.floatValue());
                if (theme.get("bubbly") instanceof Boolean b) style.setBubbly(b);
                style.save(com.krovex.client.KrovexConfigPaths.stylePreferenceFile());
            }
            var ts = KrovexClientMod.themeStore();
            if (ts != null && theme.get("hudTheme") instanceof String id && ts.findById(id).isPresent()) ts.setActiveThemeId(id);
            com.krovex.client.gui.KrovexFontRegistry.invalidate();
        }
        applyExtras(m);
        if (m.get("cg") instanceof Map<?, ?> g) {
            ColorGradeStore cg = ColorGradeStore.get();
            if (g.get("saturation") instanceof Number n) cg.setSaturation(n.floatValue());
            if (g.get("contrast") instanceof Number n) cg.setContrast(n.floatValue());
            if (g.get("warmth") instanceof Number n) cg.setWarmth(n.floatValue());
            if (g.get("shadows") instanceof Number n) cg.setShadows(n.floatValue());
            if (g.get("brightness") instanceof Number n) cg.setBrightness(n.floatValue());
            if (g.get("tintHue") instanceof Number n) cg.setTintHue(n.floatValue());
            if (g.get("tint") instanceof Number n) cg.setTint(n.floatValue());
            if (g.get("looks") instanceof List<?> looks) cg.addLooks(looks);
            if (g.get("preset") instanceof String s) cg.markPreset(s);
            if (g.get("on") instanceof Boolean b) cg.setEnabled(b);
            cg.save();
        }
        if (m.get("hud") instanceof Map<?, ?> hud) {
            var profiles = KrovexClientMod.hudProfileStore();
            HudProfile src = HudProfile.fromMap((Map<String, Object>) hud);
            HudProfile dst = profiles.active();
            if (Boolean.TRUE.equals(m.get("hudFull"))) dst.resetAll();   // short codes leave default positions out
            for (var e : src.allLayouts().entrySet()) dst.putLayout(e.getValue());
            if (m.get("hudLayouts") instanceof Map<?, ?> all) dst.readLayouts(all);
            profiles.save();
        }
    }

    // ------------------------------------------------------------------ everything else Krovex keeps

    /** Module values that are personal choices about sharing: they stay on this PC and never travel in a config. */
    private static final Map<String, List<String>> PRIVATE = Map.of(
            "capes", List.of("online", "friends", "friendsServer", "friendsNotify", "friendsAskNotify", "friendsRequestNotify", "partySky", "deletedSeen", "lobbyWalkIn"),
            "discord-rpc", List.of("server"));

    @SuppressWarnings("unchecked")
    private static Map<String, Object> withoutPrivate(Map<String, Object> module) {
        List<String> keys = PRIVATE.get(String.valueOf(module.get("moduleId")));
        if (keys == null || !(module.get("values") instanceof Map<?, ?> values)) return module;
        Map<String, Object> copy = new LinkedHashMap<>(module);
        Map<String, Object> v = new LinkedHashMap<>((Map<String, Object>) values);
        keys.forEach(v::remove);
        if (v.isEmpty()) copy.remove("values"); else copy.put("values", v);
        return copy;
    }

    /** An incoming module with this PC's own sharing choices put back. */
    @SuppressWarnings("unchecked")
    private static Map<String, Object> keepPrivate(Map<String, Object> incoming) {
        List<String> keys = PRIVATE.get(String.valueOf(incoming.get("moduleId")));
        if (keys == null) return incoming;
        Map<String, Object> copy = new LinkedHashMap<>(withoutPrivate(incoming));
        var mine = KrovexClientMod.moduleStateStore().stateFor(String.valueOf(incoming.get("moduleId"))).toMap();
        Map<String, Object> v = copy.get("values") instanceof Map<?, ?> m ? new LinkedHashMap<>((Map<String, Object>) m) : new LinkedHashMap<>();
        if (mine.get("values") instanceof Map<?, ?> own) for (String k : keys) if (own.containsKey(k)) v.put(k, own.get(k));
        copy.put("values", v);
        return copy;
    }

    /** The settings of every built-in sky the player changed, in use or not (imported pictures stay on this PC). */
    private static Map<String, Object> skiesMap(SkyPresetStore skies) {
        Map<String, Object> all = new LinkedHashMap<>();
        for (SkyPreset shipped : SkyPresetStore.builtins()) {
            SkyPreset now = skies.findById(shipped.id()).orElse(null);
            if (now == null || !now.supportsAnimationControls()) continue;
            Map<String, Object> s = new LinkedHashMap<>();
            if (Math.abs(now.intensity() - shipped.intensity()) > .0005f) s.put("intensity", (double) now.intensity());
            if (Math.abs(now.animationSpeed() - shipped.animationSpeed()) > .0005f) s.put("speed", (double) now.animationSpeed());
            if (now.animationEnabled() != shipped.animationEnabled()) s.put("animate", now.animationEnabled());
            if (now.lowMotion() != shipped.lowMotion()) s.put("lowMotion", now.lowMotion());
            if (now.primaryColorArgb() != shipped.primaryColorArgb()) s.put("primary", (long) now.primaryColorArgb());
            if (now.secondaryColorArgb() != shipped.secondaryColorArgb()) s.put("secondary", (long) now.secondaryColorArgb());
            if (!s.isEmpty()) all.put(shipped.id(), s);
        }
        return all;
    }

    /** Every built-in sky gets the settings from {@code all}; what is not in there goes to how it ships. */
    private static void applySkies(SkyPresetStore skies, Map<?, ?> all) {
        for (SkyPreset shipped : SkyPresetStore.builtins()) {
            SkyPreset now = skies.findById(shipped.id()).orElse(null);
            if (now == null || !now.supportsAnimationControls()) continue;
            now.setIntensity(shipped.intensity());
            now.setAnimationSpeed(shipped.animationSpeed());
            now.setAnimationEnabled(shipped.animationEnabled());
            now.setLowMotion(shipped.lowMotion());
            now.setPrimaryColorArgb(shipped.primaryColorArgb());
            now.setSecondaryColorArgb(shipped.secondaryColorArgb());
            if (all.get(shipped.id()) instanceof Map<?, ?> s) {
                tune(now, s);
                if (s.get("primary") instanceof Number n) now.setPrimaryColorArgb(n.intValue());
                if (s.get("secondary") instanceof Number n) now.setSecondaryColorArgb(n.intValue());
            }
        }
    }

    private static void tune(SkyPreset sky, Map<?, ?> s) {
        if (s.get("intensity") instanceof Number n) sky.setIntensity(n.floatValue());
        if (s.get("speed") instanceof Number n) sky.setAnimationSpeed(n.floatValue());
        if (s.get("animate") instanceof Boolean b) sky.setAnimationEnabled(b);
        if (s.get("lowMotion") instanceof Boolean b) sky.setLowMotion(b);
    }

    private static Map<String, Object> prefsMap(KxPrefs p) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("menuStyle", p.menuStyle);
        m.put("deckAccent", p.deckAccent);
        m.put("deckStrongGlass", p.deckStrongGlass);
        m.put("deckSidebar", p.deckSidebar);
        m.put("pauseStyle", p.pauseStyle);
        m.put("titleStyle", p.titleStyle);
        // a server's spawn only exists on this PC, and which server it is stays private
        if (!com.krovex.client.lobby.LobbyPlaces.server(p.lobbyScene)) m.put("lobbyScene", p.lobbyScene);
        m.put("lobbySounds", p.lobbySounds);
        m.put("sceneStyle", p.sceneStyle);
        m.put("scenePhotoLand", p.scenePhotoLand);
        m.put("scenePhotoTree", p.scenePhotoTree);
        m.put("sceneLand", p.sceneLand);
        m.put("sceneTrees", p.sceneTrees);
        m.put("sceneTreeAmount", p.sceneTreeAmount);
        m.put("sceneTime", p.sceneTime);
        m.put("sceneWeather", p.sceneWeather);
        m.put("sceneClouds", p.sceneClouds);
        m.put("sceneWater", p.sceneWater);
        m.put("scenePuddles", p.scenePuddles);
        m.put("sceneRain", (double) p.sceneRain);
        m.put("sceneSnow", (double) p.sceneSnow);
        m.put("sceneFlowers", p.sceneFlowers);
        m.put("sceneFireflies", p.sceneFireflies);
        m.put("sceneSeed", p.sceneSeed);
        m.put("dockWorld", p.dockWorld);
        m.put("dockBlur", p.dockBlur);
        m.put("dockTitleBlur", p.dockTitleBlur);
        m.put("pauseMedia", p.pauseMedia);
        m.put("pausePerf", p.pausePerf);
        m.put("pausePlayer", p.pausePlayer);
        m.put("customMenu", p.customMenu);
        m.put("customChat", p.customChat);
        m.put("playIntro", p.playIntro);
        m.put("introStyle", p.introStyle);
        m.put("clickSounds", p.clickSounds);
        m.put("reduceAnimations", p.reduceAnimations);
        m.put("reduceBlur", p.reduceBlur);
        m.put("largerText", p.largerText);
        m.put("highContrast", p.highContrast);
        m.put("colourBlind", p.colourBlind);
        m.put("hudAdaptiveText", p.hudAdaptiveText);
        m.put("menuScale", p.menuScale);
        m.put("backgroundOpacity", p.backgroundOpacity);
        m.put("sidebarCompact", p.sidebarCompact);
        m.put("favouriteModules", new ArrayList<Object>(p.favouriteModules));
        m.put("favouriteSkies", new ArrayList<Object>(p.favouriteSkies));
        return m;
    }

    private static boolean bool(Map<?, ?> m, String k, boolean now) { return m.get(k) instanceof Boolean b ? b : now; }

    private static Map<String, Object> musicMap(MusicPreferences music) {
        Map<String, Object> m = new LinkedHashMap<>(music.toMap());
        m.remove("lyricsFilePath");           // a path on this PC
        m.remove("mediaKeysInitialised");
        return m;
    }

    private static void applyExtras(Map<String, Object> m) {
        if (m.get("prefs") instanceof Map<?, ?> in) {
            KxPrefs p = KxPrefs.get();
            if (in.get("menuStyle") instanceof String s) p.menuStyle = KxPrefs.STYLE_CLASSIC.equals(s) ? s : KxPrefs.STYLE_NEW;
            if (in.get("deckAccent") instanceof String s) p.deckAccent = "blue".equals(s) ? s : "violet";
            if (in.get("pauseStyle") instanceof String s && List.of(KxPrefs.STYLE_NEW, KxPrefs.STYLE_CLASSIC,
                    KxPrefs.STYLE_VANILLA, KxPrefs.STYLE_SPOTLIGHT, KxPrefs.STYLE_DOCK).contains(s)) p.pauseStyle = s;
            KxPrefs.loadTitle(p, in);        // title screen style and Scene settings (older codes have none: kept as they are)
            p.deckStrongGlass = bool(in, "deckStrongGlass", p.deckStrongGlass);
            p.deckSidebar = bool(in, "deckSidebar", p.deckSidebar);
            p.dockWorld = bool(in, "dockWorld", p.dockWorld);
            p.dockBlur = bool(in, "dockBlur", p.dockBlur);
            p.dockTitleBlur = bool(in, "dockTitleBlur", p.dockTitleBlur);
            p.pauseMedia = bool(in, "pauseMedia", p.pauseMedia);
            p.pausePerf = bool(in, "pausePerf", p.pausePerf);
            p.pausePlayer = bool(in, "pausePlayer", p.pausePlayer);
            p.customMenu = bool(in, "customMenu", p.customMenu);
            p.customChat = bool(in, "customChat", p.customChat);
            p.playIntro = bool(in, "playIntro", p.playIntro);
            if (in.get("introStyle") instanceof String s && com.krovex.client.gui.kx.screens.intro.IntroStyle.valid(s)) p.introStyle = s;
            p.clickSounds = bool(in, "clickSounds", p.clickSounds);
            p.reduceAnimations = bool(in, "reduceAnimations", p.reduceAnimations);
            p.reduceBlur = bool(in, "reduceBlur", p.reduceBlur);
            p.largerText = bool(in, "largerText", p.largerText);
            p.highContrast = bool(in, "highContrast", p.highContrast);
            p.colourBlind = bool(in, "colourBlind", p.colourBlind);
            p.hudAdaptiveText = bool(in, "hudAdaptiveText", p.hudAdaptiveText);
            p.sidebarCompact = bool(in, "sidebarCompact", p.sidebarCompact);
            if (in.get("menuScale") instanceof Number n) p.menuScale = Math.clamp(n.intValue(), 80, 130);
            if (in.get("backgroundOpacity") instanceof Number n) p.backgroundOpacity = Math.clamp(n.intValue(), 0, 100);
            if (in.get("favouriteModules") instanceof List<?> l) {
                p.favouriteModules.clear();
                for (Object o : l) if (o instanceof String s) p.favouriteModules.add(s);
            }
            if (in.get("favouriteSkies") instanceof List<?> l) {
                p.favouriteSkies.clear();
                for (Object o : l) if (o instanceof String s) p.favouriteSkies.add(s);
            }
            p.save();
        }
        var music = KrovexClientMod.musicPreferences();
        if (music != null && m.get("music") instanceof Map<?, ?> in) {
            Map<String, Object> full = new LinkedHashMap<>(music.toMap());
            Map<String, Object> incoming = new LinkedHashMap<>();
            for (var e : in.entrySet()) incoming.put(String.valueOf(e.getKey()), e.getValue());
            incoming.remove("lyricsFilePath");
            incoming.remove("mediaKeysInitialised");
            if (!incoming.containsKey("skyStyleV3")) incoming.remove("skyStyle");      // saved when the old flat words were the default
            full.putAll(incoming);
            try {
                music.copySettingsFrom(MusicPreferences.fromMap(full));
                music.save(com.krovex.client.KrovexConfigPaths.musicPreferencesFile());
            } catch (RuntimeException ignored) { }   // a damaged value: keep the music settings as they are
        }
        var popup = KrovexClientMod.popupPreference();
        if (popup != null && m.get("quickPopup") instanceof Boolean b) {
            popup.setShowQuickPopup(b);
            popup.save(com.krovex.client.KrovexConfigPaths.popupPreferenceFile());
        }
        var esc = KrovexClientMod.escapeMenuSettings();
        if (esc != null && m.get("customPause") instanceof Boolean b) {
            esc.setCustomPauseAppearanceEnabled(b);
            esc.save(com.krovex.client.KrovexConfigPaths.escapeMenuSettingsFile());
        }
        var ts = KrovexClientMod.themeStore();
        if (ts != null && m.get("hudColours") instanceof Map<?, ?> colours) {
            try {
                Map<String, Object> c = new LinkedHashMap<>();
                for (var e : colours.entrySet()) c.put(String.valueOf(e.getKey()), e.getValue());
                var theme = ThemeJsonCodec.fromMap(c);
                if (!theme.builtin() && !theme.id().startsWith("builtin")) {
                    ts.save(theme);
                    ts.setActiveThemeId(theme.id());
                    com.krovex.client.gui.KrovexFontRegistry.invalidate();
                }
            } catch (RuntimeException ignored) { }
        }
    }

    /**
     * For an imported code, before it is stored: HUD colours somebody made nearly always have the same id ("custom", the one
     * set the Theme page edits). When this PC's set with that id is different and not in use (so no config has saved it),
     * the incoming one gets an id of its own instead of replacing it.
     */
    static void keepOwnColours(Map<String, Object> m) {
        var ts = KrovexClientMod.themeStore();
        if (ts == null || !(m.get("hudColours") instanceof Map<?, ?> in) || !(in.get("id") instanceof String id) || id.equals(ts.getActiveThemeId())) return;
        try {
            var mine = ts.findById(id).orElse(null);
            if (mine == null || mine.builtin()) return;
            Map<String, Object> c = new LinkedHashMap<>();
            for (var e : in.entrySet()) c.put(String.valueOf(e.getKey()), e.getValue());
            c = ThemeJsonCodec.toMap(ThemeJsonCodec.fromMap(c));
            if (same(c, ThemeJsonCodec.toMap(mine))) return;
            c.put("id", id + "-" + Integer.toHexString(String.valueOf(round(c)).hashCode()));   // the same code twice: the same id
            c.put("name", "Imported colours");
            m.put("hudColours", c);
        } catch (RuntimeException ignored) { }   // damaged colours: apply() leaves them out
    }

    // ------------------------------------------------------------------ share codes

    /** Result of reading a code: ok + snapshot, or the design's message. */
    public record Parsed(boolean ok, String msg, Map<String, Object> snap) {}

    /**
     * Short share code (KRX2): every module, on or off, plus what differs from a fresh install (keybinds, menu choices
     * and HUD elements at their shipped defaults are left out), numbers rounded, then raw-deflated and base64url'd.
     * Around the 2000 characters a Discord message holds. Old KRX1 codes (plain base64 JSON) still load.
     */
    public static String encode(Map<String, Object> snap) {
        byte[] json = Json.write(compact(snap), false).getBytes(StandardCharsets.UTF_8);
        java.util.zip.Deflater d = new java.util.zip.Deflater(java.util.zip.Deflater.BEST_COMPRESSION, true);
        d.setInput(json);
        d.finish();
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        while (!d.finished()) out.write(buf, 0, d.deflate(buf));
        d.end();
        return "KRX2-" + Base64.getUrlEncoder().withoutPadding().encodeToString(out.toByteArray());
    }

    /** Rounds every number (4 decimals is far below anything visible) and turns whole numbers into longs. */
    @SuppressWarnings("unchecked")
    private static Object round(Object o) {
        if (o instanceof Double || o instanceof Float) {
            double v = Math.round(((Number) o).doubleValue() * 10000.0) / 10000.0;
            return v == Math.rint(v) && Math.abs(v) < 1e15 ? (Object) (long) v : (Object) v;
        }
        if (o instanceof Map<?, ?> m) {
            Map<String, Object> r = new LinkedHashMap<>();
            for (var e : m.entrySet()) r.put(String.valueOf(e.getKey()), round(e.getValue()));
            return r;
        }
        if (o instanceof List<?> l) {
            List<Object> r = new ArrayList<>();
            for (Object x : l) r.add(round(x));
            return r;
        }
        return o;
    }

    /** Same numbers compare equal whether they arrived as long or double. */
    private static boolean same(Object a, Object b) {
        return String.valueOf(round(a)).equals(String.valueOf(round(b)));
    }

    /**
     * Prefs and music values that are written even at their default: a left-out value is filled with the RECEIVER's
     * default, and these defaults have changed between versions (menu classic -> new, pause new -> classic, music and HUD
     * lyrics off -> on, scene lagoon + jungle -> hills + cherry; the title style goes with the pause one, the scene style with
     * the land). Whenever the default of a setting changes, add its key here.
     */
    private static final java.util.Set<String> ALWAYS = java.util.Set.of("menuStyle", "pauseStyle", "titleStyle", "introStyle",
            "sceneStyle", "sceneLand", "sceneTrees", "enabled", "hudLyricsEnabled", "skyStyle");

    /** Drops what is still at the shipped default, except modules, which always travel (and see {@link #ALWAYS}); {@link #expand} puts it back. */
    @SuppressWarnings("unchecked")
    private static Map<String, Object> compact(Map<String, Object> snap) {
        Map<String, Object> m = (Map<String, Object>) round(snap);
        if (m.get("modules") instanceof List<?> mods) {
            List<Object> kept = new ArrayList<>();
            for (Object o : mods) {
                if (!(o instanceof Map<?, ?> mm) || !(mm.get("moduleId") instanceof String)) continue;
                // also the ones nobody touched: another Krovex version may ship them with other defaults
                Map<String, Object> c = new LinkedHashMap<>((Map<String, Object>) mm);
                if (Boolean.FALSE.equals(c.get("favorite"))) c.remove("favorite");
                crosshairColour(c, Crosshair.DEFAULT_COLOUR);   // another default that has changed
                kept.add(c);
            }
            m.put("modules", kept);
        }
        if (m.get("keys") instanceof Map<?, ?> keys) {
            Map<String, Object> kept = new LinkedHashMap<>();
            for (KeyBinding b : KeybindConflicts.ours()) {
                Object k = keys.get(b.getId());
                if (k instanceof String s && !s.equals(b.getDefaultKey().getTranslationKey())) kept.put(b.getId(), s);
            }
            m.put("keys", kept);
        }
        stripDefaults(m, "prefs", prefsMap(new KxPrefs()));
        stripDefaults(m, "music", musicMap(new MusicPreferences()));
        if (m.get("hud") instanceof Map<?, ?> hud && hud.get("elements") instanceof Map<?, ?> els) {
            Map<String, Object> h = new LinkedHashMap<>();
            h.put("elements", movedOnly(els));
            m.put("hud", h);
            m.put("hudFull", true);   // elements left out are at their default position
        }
        if (m.get("hudLayouts") instanceof Map<?, ?> all && all.get("list") instanceof List<?> list) {
            for (Object o : list) if (o instanceof Map<?, ?> l && l.get("elements") instanceof Map<?, ?> els)
                ((Map<String, Object>) l).put("elements", movedOnly(els));      // round() made these maps, so they are ours
        }
        return m;
    }

    /** HUD elements that are not at their shipped place, without the parts that are at their usual value. */
    @SuppressWarnings("unchecked")
    private static Map<String, Object> movedOnly(Map<?, ?> els) {
        Map<String, Object> kept = new LinkedHashMap<>();
        for (var e : els.entrySet()) {
            String id = String.valueOf(e.getKey());
            if (!(e.getValue() instanceof Map<?, ?> v) || same(v, new com.krovex.client.hud.HudElementLayout(id).toMap())) continue;
            Map<String, Object> c = new LinkedHashMap<>((Map<String, Object>) v);
            if (same(c.get("opacity"), 1L)) c.remove("opacity");
            if (Boolean.TRUE.equals(c.get("visible"))) c.remove("visible");
            if (same(c.get("scale"), 1L)) c.remove("scale");
            kept.put(id, c);
        }
        return kept;
    }

    /** Writes the colour a Custom Crosshair, on or off, has when the player never picked one. */
    private static void crosshairColour(Map<String, Object> module, int colour) {
        if (!Crosshair.ID.equals(module.get("moduleId"))) return;
        Map<String, Object> v = new LinkedHashMap<>();
        if (module.get("values") instanceof Map<?, ?> now) for (var e : now.entrySet()) v.put(String.valueOf(e.getKey()), e.getValue());
        v.putIfAbsent("colour", (long) colour);
        module.put("values", v);
    }

    @SuppressWarnings("unchecked")
    private static void stripDefaults(Map<String, Object> m, String section, Map<String, Object> defaults) {
        if (!(m.get(section) instanceof Map<?, ?> values)) return;
        Map<String, Object> kept = new LinkedHashMap<>((Map<String, Object>) values);
        kept.entrySet().removeIf(e -> !ALWAYS.contains(e.getKey()) && same(e.getValue(), defaults.get(e.getKey())));
        m.put(section, kept);
    }

    @SuppressWarnings("unchecked")
    private static void fillDefaults(Map<String, Object> m, String section, Map<String, Object> defaults) {
        if (!(m.get(section) instanceof Map<?, ?> values)) return;
        Map<String, Object> full = new LinkedHashMap<>(defaults);
        full.putAll((Map<String, Object>) values);
        m.put(section, full);
    }

    /** Puts the left-out defaults back so {@link #apply} gets a complete setup. */
    @SuppressWarnings("unchecked")
    private static Map<String, Object> expand(Map<String, Object> m) {
        Map<String, Object> present = new LinkedHashMap<>();
        if (m.get("modules") instanceof List<?> mods) {
            for (Object o : mods) if (o instanceof Map<?, ?> mm && mm.get("moduleId") instanceof String id) present.put(id, mm);
        }
        List<Object> all = new ArrayList<>();
        for (var d : ModuleRegistry.all()) all.add(present.containsKey(d.id()) ? present.remove(d.id()) : new ModuleState(d.id()).toMap());
        all.addAll(present.values());
        m.put("modules", all);
        Map<String, Object> keys = m.get("keys") instanceof Map<?, ?> k ? new LinkedHashMap<>((Map<String, Object>) k) : new LinkedHashMap<>();
        for (KeyBinding b : KeybindConflicts.ours()) keys.putIfAbsent(b.getId(), b.getDefaultKey().getTranslationKey());
        m.put("keys", keys);
        if (m.get("prefs") instanceof Map<?, ?> prefs && prefs.containsKey("titleStyle") && !prefs.containsKey("sceneStyle")) {
            // from before the scene had two styles: a land or trees that were left out are that version's defaults
            Map<String, Object> full = new LinkedHashMap<>((Map<String, Object>) prefs);
            full.putIfAbsent("sceneLand", "lagoon");
            full.putIfAbsent("sceneTrees", "jungle");
            m.put("prefs", full);
        }
        boolean noIntro = m.get("prefs") instanceof Map<?, ?> prefs && !prefs.containsKey("introStyle");
        fillDefaults(m, "prefs", prefsMap(new KxPrefs()));
        if (noIntro) ((Map<String, Object>) m.get("prefs")).remove("introStyle");      // from before there was a choice: keep the reader's own
        fillDefaults(m, "music", musicMap(new MusicPreferences()));
        return m;
    }

    /** Longest code that is read, in characters: an old KRX1 code is about 23,500, a short KRX2 one about 2,000. */
    public static final int MAX_CODE = 60_000;

    /** The text of a setup file; at most one character more than {@link #MAX_CODE}, which {@link #parse} then refuses. */
    public static String readFile(java.nio.file.Path file) throws java.io.IOException {
        try (var in = java.nio.file.Files.newInputStream(file)) {
            return new String(in.readNBytes(MAX_CODE + 1), StandardCharsets.UTF_8);
        }
    }

    private static String cut(String s, int max) { return s.length() > max ? s.substring(0, max) : s; }

    @SuppressWarnings("unchecked")
    public static Parsed parse(String text) {
        if (text != null && text.length() > MAX_CODE)
            return new Parsed(false, "That is too long to be a Krovex code. Nothing was changed.", null);
        String t = text == null ? "" : text.replaceAll("\\s+", "");
        if (t.isEmpty()) return new Parsed(false, "Paste a code first.", null);
        var m = java.util.regex.Pattern.compile("^KRX(\\d+)-(.*)$").matcher(t);
        if (!m.matches()) return new Parsed(false, "That is not a Krovex code. It should start with KRX.", null);
        int format;
        try {
            format = Integer.parseInt(m.group(1));
            if (format > 2)
                return new Parsed(false, "This code was made with a newer Krovex. Update the client, then try again.", null);
        } catch (NumberFormatException e) {
            return new Parsed(false, "That is not a Krovex code. It should start with KRX.", null);
        }
        try {
            String json;
            if (format >= 2) {
                byte[] packed = Base64.getUrlDecoder().decode(m.group(2));
                java.util.zip.Inflater inf = new java.util.zip.Inflater(true);
                inf.setInput(packed);
                java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
                byte[] buf = new byte[4096];
                while (!inf.finished()) {
                    int n = inf.inflate(buf);
                    if (n == 0 && (inf.needsInput() || inf.needsDictionary())) throw new IllegalArgumentException("cut off");
                    out.write(buf, 0, n);
                    if (out.size() > 2_000_000) throw new IllegalArgumentException("too big");
                }
                inf.end();
                json = out.toString(StandardCharsets.UTF_8);
            } else {
                json = new String(Base64.getDecoder().decode(m.group(2)), StandardCharsets.UTF_8);
            }
            Map<String, Object> o = Json.parseObject(json);
            if (!(o.get("v") instanceof Number v) || v.intValue() != VERSION || !(o.get("modules") instanceof List<?> mods)) throw new IllegalArgumentException();
            if (format >= 2) o = expand(o);
            // KRX1 ended with 0.1.194, when a crosshair whose colour was never picked had the theme colour (0), not white
            else for (Object x : mods) if (x instanceof Map<?, ?> mm) crosshairColour((Map<String, Object>) mm, 0);
            String name = o.get("name") instanceof String s ? cut(s, 60) : "Shared setup";
            if (o.get("name") instanceof String) o.put("name", name);
            return new Parsed(true, "Code is valid: " + name, o);
        } catch (RuntimeException | StackOverflowError | java.util.zip.DataFormatException e) {   // StackOverflow: endless nesting
            return new Parsed(false, "This code is damaged or cut off. Copy it again in full. Nothing was changed.", null);
        }
    }

    /** The design's summary chips: "N on, N off" (modules), "N keybinds", sky, theme. */
    public static List<String> chips(Map<String, Object> o) {
        int on = 0, off = 0;
        if (o.get("modules") instanceof List<?> l) for (Object x : l) if (x instanceof Map<?, ?> mm) { if (Boolean.TRUE.equals(mm.get("enabled"))) on++; else off++; }
        int keys = 0;
        if (o.get("keys") instanceof Map<?, ?> k) for (Object v : k.values()) if (v instanceof String s && !s.equals("key.keyboard.unknown")) keys++;
        String sky = "Vanilla sky";
        if (o.get("sky") instanceof Map<?, ?> s && Boolean.TRUE.equals(s.get("enabled")) && s.get("active") instanceof String id) {
            var store = KrovexClientMod.skyPresetStore();
            sky = store == null ? id : store.findById(id).map(p -> p.name()).orElse(id);
        }
        String theme = o.get("theme") instanceof Map<?, ?> t && t.get("menu") instanceof String s ? s : KxPrefs.PURPLE;
        return List.of(on + " on, " + off + " off", keys + " keybinds", cut(sky, 30), cut(theme, 30));
    }
}
