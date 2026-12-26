package com.krovex.client.music;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * One spelling per song, so "Song (feat. B) - Remastered 2011" by "A, B" is the same song as "Song" by "A". Used to find the
 * lyrics file a player gave a song ({@link OwnLyrics}). What makes it another recording with other timing (live, remix,
 * acoustic, "Part 2" ...) stays in the key.
 */
final class SongKey {
    private SongKey() {}

    private static final Pattern BRACKET = Pattern.compile("[(\\[]([^()\\[\\]]*)[)\\]]");
    private static final Pattern DASH = Pattern.compile("\\s+[-\\u2013\\u2014]\\s+");
    private static final Pattern MARKS = Pattern.compile("[\\u0300-\\u036f]+");
    private static final Pattern NOT_WORD = Pattern.compile("[^\\p{L}\\p{N}\\p{M}]+");
    /** "Song feat. Somebody" without brackets, up to a bracket, a dash or the end. */
    private static final Pattern GUEST = Pattern.compile("\\s(feat|ft|featuring)\\b\\.?\\s.*?(?=\\s-\\s|[(\\[]|$)");
    /** Says who is on it or where it comes from. */
    private static final Pattern CREDIT = Pattern.compile("^\\s*((feat|ft|featuring|prod|produced by)\\b|with (?!(me|you|us|my|your|the|a|no|out)\\b)|from (the|[\"'\\u201c\\u2018])|original (motion picture )?soundtrack).*");
    /** The same recording in another wrapping. */
    private static final Pattern WRAPPING = Pattern.compile("\\b(remaster(ed)?|official|audio|video|videoclip|visuali[sz]er|lyrics?|explicit|clean|hd|hq|4k|mv|m/v|deluxe( edition)?|bonus track|album version|original mix|mono|stereo)\\b");
    private static final Pattern OTHER_TAKE = Pattern.compile("\\b(live|remix|acoustic|unplugged|instrumental|karaoke|demo|cover|sped|slowed|nightcore|reverb|extended|radio|edit|session)\\b");
    private static final Pattern ARTISTS = Pattern.compile("[,;&+]|\\s+(and|feat\\.?|ft\\.?|featuring|with|x|vs\\.?|y|und)\\s+");

    /** "artist|title", both simplified; the artist can be empty. */
    static String of(String artist, String title) { return artist(artist) + "|" + title(title); }

    /** Only the first artist counts: apps disagree about the others. */
    static String artist(String artist) {
        String a = plain(artist);
        for (String part : ARTISTS.split(a)) {
            String one = squeeze(part.trim().replaceFirst("^the\\s+(?=\\S)", ""));
            if (!one.isEmpty()) return one;
        }
        return squeeze(a);
    }

    static String title(String title) {
        String t = plain(title);
        String s = BRACKET.matcher(t).replaceAll(m -> java.util.regex.Matcher.quoteReplacement(CREDIT.matcher(m.group(1)).matches() || wrapping(m.group(1)) ? " " : m.group()));
        s = GUEST.matcher(s).replaceAll(" ");
        String[] parts = DASH.split(s);
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < parts.length; i++) if (i == 0 || !(wrapping(parts[i]) || parts[i].matches("\\s*from [\"'\\u201c\\u2018].*"))) out.append(parts[i]).append(' ');
        String key = squeeze(out.toString());
        return key.isEmpty() ? squeeze(t) : key;
    }

    private static boolean wrapping(String s) { return WRAPPING.matcher(s).find() && !OTHER_TAKE.matcher(s).find(); }

    /** Small letters without accents, wide forms as normal ones. */
    private static String plain(String s) {
        if (s == null) return "";
        String d = MARKS.matcher(Normalizer.normalize(s, Normalizer.Form.NFKD)).replaceAll("").toLowerCase(Locale.ROOT);
        return MARKS.matcher(d).replaceAll("").replace("\u00df", "ss").replace("\u00f8", "o").replace("\u00e6", "ae").replace("\u0153", "oe").replace("\u0142", "l").replace("\u0111", "d").replace("\u0131", "i").trim();
    }

    /** Letters and digits only ("&" counts as "and"); a name made of nothing but signs stays as it is. */
    private static String squeeze(String s) {
        String k = NOT_WORD.matcher(s.replace("&", " and ")).replaceAll("");
        return k.isEmpty() ? s.trim() : k;
    }
}
