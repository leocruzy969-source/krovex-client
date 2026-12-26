package com.krovex.client.music;

import com.krovex.client.KrovexClientMod;

import java.util.regex.Pattern;

/**
 * The app the music features follow (Music page, "Music app"). Nothing to sign in to for any of them: Windows keeps a
 * "media session" for every app that plays something, and each session carries the id of its app. {@link #sources} says
 * which ids belong to a choice; krovex-media-session.ps1 gets it and looks for that session.
 * Web apps installed from Edge have the address in their id, those from Chrome a code of their own (_crx_...).
 */
public enum MusicApp {
    SPOTIFY("spotify", "Spotify", "spotify|_crx_pjibgcllel"),
    APPLE_MUSIC("apple", "Apple Music", "AppleMusic|iTunes|music\\.apple\\.com|cider"),
    YOUTUBE_MUSIC("ytmusic", "YouTube Music", "youtube[-_. ]?music|music\\.youtube|ytmd|_crx_cinhimbnkk"),
    TIDAL("tidal", "Tidal", "tidal|WiMPMusic"),
    DEEZER("deezer", "Deezer", "deezer"),
    AMAZON_MUSIC("amazon", "Amazon Music", "Amazon[-_. ]?Music|music\\.amazon"),
    SOUNDCLOUD("soundcloud", "SoundCloud", "sound-?cloud"),
    // Firefox names itself with 16 hex digits made from its install folder
    BROWSER("browser", "Browser", "chrome|msedge|MicrosoftEdge|firefox|^[0-9A-F]{16}$|opera|brave|vivaldi|librewolf|^zen|^arc|TheBrowserCompany"),
    /** The session Windows itself calls the current one (what the media keys and the volume flyout show). */
    ANY("any", "Whatever is playing", "*");

    /** The browsers by name, for "Chrome" instead of "Browser" next to a song. */
    private static final String[][] BROWSERS = {{"chrome", "Chrome"}, {"edge", "Edge"}, {"firefox|^[0-9A-F]{16}$", "Firefox"},
            {"opera.?gx", "Opera GX"}, {"opera", "Opera"}, {"brave", "Brave"}, {"vivaldi", "Vivaldi"}};

    /** Saved in music-preferences.json as "musicApp". */
    public final String key;
    public final String label;
    /** Which session ids belong to this app (a pattern without regard to case; "*" = the current session). */
    final String sources;
    private final Pattern pattern;

    MusicApp(String key, String label, String sources) {
        this.key = key;
        this.label = label;
        this.sources = sources;
        this.pattern = "*".equals(sources) ? null : Pattern.compile(sources, Pattern.CASE_INSENSITIVE);
    }

    boolean owns(String source) { return pattern == null || pattern.matcher(source).find(); }

    /** Could be any video or web page, not just songs: lyrics are only looked up when the player asks for that. */
    public boolean videos() { return this == BROWSER || this == ANY; }

    /** What is chosen now. */
    public static MusicApp current() {
        MusicPreferences prefs = KrovexClientMod.musicPreferences();
        return prefs == null ? SPOTIFY : prefs.musicApp();
    }

    /** The choice saved under {@code key}; Spotify for anything unknown. */
    static MusicApp of(String key) {
        for (MusicApp a : values()) if (a.key.equals(key)) return a;
        return SPOTIFY;
    }

    /** The name of the app that plays the current song ("Spotify", "Chrome" ...), for the line under a song's title. */
    public static String playingName() {
        MusicApp chosen = current();
        if (!chosen.videos()) return chosen.label;
        String name = nameOf(LocalMediaSession.get().source());
        return name.isEmpty() ? chosen == BROWSER ? "Browser" : "Your PC" : name;
    }

    private static volatile String[] named = {"", ""};             // the last source and its name: asked every frame

    private static String nameOf(String source) {
        String[] last = named;
        if (!last[0].equals(source)) named = last = new String[] {source, findName(source)};
        return last[1];
    }

    private static String findName(String source) {
        for (MusicApp a : values()) if (!a.videos() && a.owns(source)) return a.label;
        for (String[] b : BROWSERS) if (Pattern.compile(b[0], Pattern.CASE_INSENSITIVE).matcher(source).find()) return b[1];
        return "";
    }

    static boolean browser(String source) { return BROWSER.owns(source); }

    /** True when the current song comes from a browser, where "Artist - Song" can be its title. */
    public static boolean webPlaying() { return current().videos() && browser(LocalMediaSession.get().source()); }
}
