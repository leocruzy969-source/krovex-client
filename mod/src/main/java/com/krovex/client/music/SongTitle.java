package com.krovex.client.music;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Tidies song names from web players: "Artist - Song (Official Video)" by "ArtistVEVO" becomes "Song" by "Artist". Only
 * for showing and for the lyrics lookup; nothing is sent back to the app.
 */
record SongTitle(String title, String artist) {
    /** "(Official Music Video)", "[Lyrics]", "(HD)" ... but not "(Remix)" or "(feat. Somebody)". */
    private static final Pattern TAGS = Pattern.compile("\\s*[(\\[][^()\\[\\]]*\\b(official|video|audio|lyrics?|visuali[sz]er|music video|m/?v|hd|hq|4k|full album)\\b[^()\\[\\]]*[)\\]]",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern TAIL = Pattern.compile("\\s*[|\\-\\u2013]\\s*(official\\s+)?(music\\s+)?(video|audio|lyrics?|lyric video|visuali[sz]er)\\s*$",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern DASH = Pattern.compile("\\s+[-\\u2013\\u2014]\\s+");

    /** {@code source} = the id of the app that plays it. */
    static SongTitle of(String title, String artist, String source) {
        String a = artist == null ? "" : artist.trim(), t = title.trim();
        // Apple Music reports "Artist \u2014 Album" as the artist
        if (MusicApp.APPLE_MUSIC.owns(source)) return new SongTitle(t, DASH.split(a, 2)[0]);
        if (!MusicApp.browser(source)) return new SongTitle(t, a);
        String channel = a.replaceAll("(?i)\\s+-\\s+topic$", "").replaceAll("(?<=\\S)VEVO$", "").trim();
        boolean music = !channel.equals(a);
        String clean = TAIL.matcher(TAGS.matcher(t).replaceAll("")).replaceFirst("").trim();
        if (clean.isEmpty()) clean = t;
        music |= !clean.equals(t);
        String[] parts = DASH.split(clean, 2);
        // "A - B" is only read as artist and song when something else says it is music, or the channel is called A
        if (parts.length == 2 && (music || !squeeze(parts[0]).isEmpty() && squeeze(channel).contains(squeeze(parts[0])))) return new SongTitle(parts[1].trim(), parts[0].trim());
        return new SongTitle(clean, channel);
    }

    /** What to ask the lyrics database for: here "A - B" is always taken as artist and song for something from the web. */
    static SongTitle forLookup(String title, String artist, boolean web) {
        String[] parts = web ? DASH.split(title, 2) : new String[] {title};
        return parts.length == 2 ? new SongTitle(parts[1].trim(), parts[0].trim()) : new SongTitle(title, artist == null ? "" : artist);
    }

    private static String squeeze(String s) { return s.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]", ""); }
}
