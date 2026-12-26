package com.krovex.client.music;

import com.krovex.client.config.ConfigFiles;
import com.krovex.theme.json.Json;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Section 3's Music settings. Defaults to OFF, and stays off unless explicitly turned
 * on in-game or via an imported Krovex Settings bundle that enables it (section 3:
 * "Music defaults to OFF unless I explicitly import Krovex settings that enable it").
 * Turning it off must not pause whatever is actually playing -- this class
 * only ever gates Krovex's own widget/lyrics/shortcuts, never sends a pause command.
 */
public final class MusicPreferences {

    public enum WidgetCorner { TOP_LEFT, TOP_RIGHT, BOTTOM_LEFT, BOTTOM_RIGHT }

    private boolean enabled = true;   // music detection on by default (the Music module switch still hides the pill)
    private WidgetCorner widgetCorner = WidgetCorner.TOP_LEFT;
    private float widgetScale = 1.1122448f;        // "widget size" (the author's setting)
    private float backgroundOpacity = 0.6f;
    private boolean showProgressBar = true;
    private boolean hideWhenStopped = true;
    private boolean hudLyricsEnabled = true;  // independent toggle, see section 3 (on in the shipped defaults)
    private boolean skyLyricsEnabled = false;  // independent toggle, see section 3
    private String playPauseKeybind = null;    // null = unassigned, per spec default
    private String nextTrackKeybind = null;    // null = unassigned, per spec default
    private String hudLyricsStyle = "SPOTLIGHT";   // SPOTLIGHT (no cover) or SONG_COVER
    /** SKY = arc over the horizon, WALL = karaoke wall, FLOATING = words around you, STARS = written by a comet. */
    public static final java.util.List<String> SKY_STYLES = java.util.List.of("SKY", "WALL", "FLOATING", "STARS");
    public static final java.util.List<String> SKY_COLOURS = java.util.List.of("THEME", "CUSTOM", "COVER");
    private String skyStyle = "SKY";
    private boolean skyFollowView = false;          // false: the text hangs in the sky and turns after you, true: always in front of you
    private boolean skyOutline = false;             // false: letters shaded in the colour, true: white letters with a line around them
    private float skyHeight = 26;                   // degrees over the horizon
    private float skyGlow = 1;                      // 0 .. 2
    private String skyColour = "THEME";
    private int skyCustomColour = 0x8A4FFF;
    private boolean skyThrough = true;              // shows faintly behind hills and roofs, so a line can always be read
    private float skyScale = 1.0f;
    private float skyLetterSpacing = 2.5f;          // extra pixels between letters of a sky word (in a 28px letter), 0 .. 8
    private boolean autoLyrics = true;        // look lyrics up automatically for the playing song
    private boolean mediaKeysInitialised = false; // one-time: give the music keys their arrow-key defaults
    private String lyricsFilePath = null;      // only from versions before OwnLyrics: one .lrc for every song, moved over at the first start

    /** The app whose songs are shown; see {@link MusicApp}. */
    private MusicApp musicApp = MusicApp.SPOTIFY;
    /** Also look lyrics up for a browser / "Whatever is playing", which sends the names of videos to LRCLIB: off by default. */
    private boolean videoLyrics;
    public MusicApp musicApp() { return musicApp; }
    public void setMusicApp(MusicApp v) { this.musicApp = v; }
    public boolean videoLyrics() { return videoLyrics; }
    public void setVideoLyrics(boolean v) { this.videoLyrics = v; }

    public boolean enabled() { return enabled; }
    public void setEnabled(boolean v) { this.enabled = v; }
    public WidgetCorner widgetCorner() { return widgetCorner; }
    public void setWidgetCorner(WidgetCorner v) { this.widgetCorner = v; }
    /** Background of the music pill and card on the HUD, 0..1 (0 = outline only). */
    private float hudBackground = 1f;
    public float hudBackground() { return hudBackground; }
    /** Music pill + lyrics card colour: false = the theme accent (default), true = {@link #customColour}. */
    private boolean ownColour;
    private int customColour = 0x8A4FFF;
    public boolean ownColour() { return ownColour; }
    public void setOwnColour(boolean v) { this.ownColour = v; }
    public int customColour() { return customColour; }
    public void setCustomColour(int rgb) { this.customColour = rgb & 0xFFFFFF; }
    public void setHudBackground(float v) { this.hudBackground = Math.max(0f, Math.min(1f, v)); }
    public float widgetScale() { return widgetScale; }
    public void setWidgetScale(float v) { this.widgetScale = Math.max(0.5f, Math.min(2.0f, v)); }
    public float backgroundOpacity() { return backgroundOpacity; }
    public void setBackgroundOpacity(float v) { this.backgroundOpacity = Math.max(0f, Math.min(1f, v)); }
    public boolean showProgressBar() { return showProgressBar; }
    public void setShowProgressBar(boolean v) { this.showProgressBar = v; }
    public boolean hideWhenStopped() { return hideWhenStopped; }
    public void setHideWhenStopped(boolean v) { this.hideWhenStopped = v; }
    public boolean hudLyricsEnabled() { return hudLyricsEnabled; }
    public void setHudLyricsEnabled(boolean v) { this.hudLyricsEnabled = v; }
    public boolean skyLyricsEnabled() { return skyLyricsEnabled; }
    public void setSkyLyricsEnabled(boolean v) { this.skyLyricsEnabled = v; }
    public String playPauseKeybind() { return playPauseKeybind; }
    public void setPlayPauseKeybind(String v) { this.playPauseKeybind = v; }
    public String nextTrackKeybind() { return nextTrackKeybind; }
    public void setNextTrackKeybind(String v) { this.nextTrackKeybind = v; }
    public String hudLyricsStyle() { return hudLyricsStyle; }
    public void setHudLyricsStyle(String v) { this.hudLyricsStyle = "SONG_COVER".equals(v) ? "SONG_COVER" : "SPOTLIGHT"; }
    public String skyStyle() { return skyStyle; }
    public void setSkyStyle(String v) { this.skyStyle = v != null && SKY_STYLES.contains(v) ? v : "SKY"; }
    public boolean skyFollowView() { return skyFollowView; }
    public void setSkyFollowView(boolean v) { this.skyFollowView = v; }
    public boolean skyOutline() { return skyOutline; }
    public void setSkyOutline(boolean v) { this.skyOutline = v; }
    public float skyHeight() { return skyHeight; }
    public void setSkyHeight(float v) { this.skyHeight = Math.max(10f, Math.min(60f, v)); }
    public float skyGlow() { return skyGlow; }
    public void setSkyGlow(float v) { this.skyGlow = Math.max(0f, Math.min(2f, v)); }
    public String skyColour() { return skyColour; }
    public void setSkyColour(String v) { this.skyColour = v != null && SKY_COLOURS.contains(v) ? v : "THEME"; }
    public int skyCustomColour() { return skyCustomColour; }
    public void setSkyCustomColour(int rgb) { this.skyCustomColour = rgb & 0xFFFFFF; }
    public boolean skyThrough() { return skyThrough; }
    public void setSkyThrough(boolean v) { this.skyThrough = v; }
    public float skyScale() { return skyScale; }
    public void setSkyScale(float v) { this.skyScale = Math.max(0.4f, Math.min(2.0f, v)); }
    public float skyLetterSpacing() { return skyLetterSpacing; }
    public void setSkyLetterSpacing(float v) { this.skyLetterSpacing = Math.max(0f, Math.min(8f, v)); }
    public boolean autoLyrics() { return autoLyrics; }
    public void setAutoLyrics(boolean v) { this.autoLyrics = v; }
    public boolean mediaKeysInitialised() { return mediaKeysInitialised; }
    public void setMediaKeysInitialised(boolean v) { this.mediaKeysInitialised = v; }
    public String lyricsFilePath() { return lyricsFilePath; }
    public void setLyricsFilePath(String v) { this.lyricsFilePath = v; }

    /** Takes over every setting of {@code o}; the imported lyrics file, the one-time key setup, the music app and the video lyrics choice stay as they are. */
    public void copySettingsFrom(MusicPreferences o) {
        String lyrics = lyricsFilePath;
        boolean keys = mediaKeysInitialised, videos = videoLyrics;
        MusicApp app = musicApp;
        for (var f : MusicPreferences.class.getDeclaredFields()) {
            if (java.lang.reflect.Modifier.isStatic(f.getModifiers()) || java.lang.reflect.Modifier.isFinal(f.getModifiers())) continue;
            try { f.set(this, f.get(o)); }
            catch (IllegalAccessException e) { throw new IllegalStateException(e); }
        }
        lyricsFilePath = lyrics;
        mediaKeysInitialised = keys;
        videoLyrics = videos;
        musicApp = app;
    }

    public Map<String, Object> toMap() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("enabled", enabled);
        m.put("autoSpotify", true);
        m.put("widgetCorner", widgetCorner.name());
        m.put("widgetScale", (double) widgetScale);
        m.put("hudBackground", (double) hudBackground);
        m.put("ownColour", ownColour);
        m.put("customColour", (double) customColour);
        m.put("backgroundOpacity", (double) backgroundOpacity);
        m.put("showProgressBar", showProgressBar);
        m.put("hideWhenStopped", hideWhenStopped);
        m.put("hudLyricsEnabled", hudLyricsEnabled);
        m.put("skyLyricsEnabled", skyLyricsEnabled);
        m.put("playPauseKeybind", playPauseKeybind);
        m.put("nextTrackKeybind", nextTrackKeybind);
        m.put("autoLyrics", autoLyrics);
        m.put("musicApp", musicApp.key);
        m.put("videoLyrics", videoLyrics);
        m.put("hudLyricsStyle", hudLyricsStyle);
        m.put("skyStyle", skyStyle);
        m.put("skyFollowView", skyFollowView);
        m.put("skyOutline", skyOutline);
        m.put("skyScale", (double) skyScale);
        m.put("skyLetterSpacing", (double) skyLetterSpacing);
        m.put("skyHeight", (double) skyHeight);
        m.put("skyGlow", (double) skyGlow);
        m.put("skyColour", skyColour);
        m.put("skyCustomColour", (double) skyCustomColour);
        m.put("skyThrough", skyThrough);
        m.put("skyDefaultsV2", true);
        m.put("skyStyleV3", true);
        m.put("musicOnV2", true);
        m.put("mediaKeysInitialised", mediaKeysInitialised);
        m.put("lyricsFilePath", lyricsFilePath);
        return m;
    }

    public static MusicPreferences fromMap(Map<String, Object> m) {
        MusicPreferences prefs = new MusicPreferences();
        if (m == null) return prefs; // absent entirely -> stays at OFF defaults
        // configs written before auto-detect existed have no "autoSpotify" key and say "off" only because that
        // was the old default: switch them on once
        prefs.enabled = m.containsKey("autoSpotify") ? boolOr(m, "enabled", true) : true;
        // 0.1.69-0.1.158 shipped music OFF, and the only switch was hidden on the Music page, so players thought
        // music was broken: turn it on once for every existing config
        if (!boolOr(m, "musicOnV2", false)) prefs.enabled = true;
        try {
            prefs.widgetCorner = WidgetCorner.valueOf(m.get("widgetCorner") instanceof String s ? s : "TOP_LEFT");
        } catch (IllegalArgumentException ignored) { /* keep default */ }
        prefs.setWidgetScale((float) doubleOr(m, "widgetScale", 1.0));
        prefs.setHudBackground((float) doubleOr(m, "hudBackground", 1.0));
        prefs.ownColour = boolOr(m, "ownColour", false);
        prefs.setCustomColour((int) Math.round(doubleOr(m, "customColour", 0x8A4FFF)));
        prefs.setBackgroundOpacity((float) doubleOr(m, "backgroundOpacity", 0.6));
        prefs.showProgressBar = boolOr(m, "showProgressBar", true);
        prefs.hideWhenStopped = boolOr(m, "hideWhenStopped", true);
        prefs.hudLyricsEnabled = boolOr(m, "hudLyricsEnabled", false);
        prefs.skyLyricsEnabled = boolOr(m, "skyLyricsEnabled", false);
        prefs.playPauseKeybind = stringOrNull(m, "playPauseKeybind");
        prefs.nextTrackKeybind = stringOrNull(m, "nextTrackKeybind");
        prefs.autoLyrics = boolOr(m, "autoLyrics", true);
        prefs.musicApp = MusicApp.of(stringOrNull(m, "musicApp"));
        prefs.videoLyrics = boolOr(m, "videoLyrics", false);
        prefs.setHudLyricsStyle(stringOrNull(m, "hudLyricsStyle"));
        prefs.setSkyStyle(stringOrNull(m, "skyStyle"));
        prefs.skyFollowView = boolOr(m, "skyFollowView", true);
        prefs.skyOutline = boolOr(m, "skyOutline", false);
        prefs.setSkyScale((float) doubleOr(m, "skyScale", 0.8));
        prefs.setSkyLetterSpacing((float) doubleOr(m, "skyLetterSpacing", 2.5));
        if (!boolOr(m, "skyDefaultsV2", false)) {   // first load after the sky words redesign: words hang in the world, readable outline
            prefs.skyFollowView = false;
            prefs.skyOutline = true;
            prefs.skyScale = 1.0f;
        }
        // before 0.1.327 "FLOATING" was the default (flat words at random spots), so it says nothing about what a player wants:
        // everyone starts with the new arc once
        if (!boolOr(m, "skyStyleV3", false)) prefs.skyStyle = "SKY";
        prefs.setSkyHeight((float) doubleOr(m, "skyHeight", 26));
        prefs.setSkyGlow((float) doubleOr(m, "skyGlow", 1));
        prefs.setSkyColour(stringOrNull(m, "skyColour"));
        prefs.setSkyCustomColour((int) Math.round(doubleOr(m, "skyCustomColour", 0x8A4FFF)));
        prefs.skyThrough = boolOr(m, "skyThrough", true);
        prefs.mediaKeysInitialised = boolOr(m, "mediaKeysInitialised", false);
        prefs.lyricsFilePath = stringOrNull(m, "lyricsFilePath");
        return prefs;
    }

    /** A value of the wrong type counts as not set, so one bad entry does not cost the whole file. */
    private static String stringOrNull(Map<String, Object> m, String key) {
        return m.get(key) instanceof String s ? s : null;
    }

    private static boolean boolOr(Map<String, Object> m, String key, boolean def) {
        Object v = m.get(key);
        return v instanceof Boolean b ? b : def;
    }

    private static double doubleOr(Map<String, Object> m, String key, double def) {
        Object v = m.get(key);
        return v instanceof Number n ? n.doubleValue() : def;
    }

    public void save(Path file) {
        ConfigFiles.save(file, Json.write(toMap(), true));
    }

    @SuppressWarnings("unchecked")
    public static MusicPreferences load(Path file) {
        if (!Files.exists(file)) return new MusicPreferences(); // OFF by default, per spec
        try {
            Map<String, Object> m = Json.parseObject(ConfigFiles.readText(file));
            return fromMap(m);
        } catch (IOException | RuntimeException e) {   // unreadable file: defaults, never a crash at start-up
            ConfigFiles.keepBroken(file, e);
            return new MusicPreferences();
        }
    }
}
