package com.krovex.client.hud;

import com.krovex.client.music.LrcLyrics;

import java.text.BreakIterator;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.NavigableMap;

/**
 * Cuts a line of lyrics into the pieces that light up one after another (words; single characters for Chinese and Japanese)
 * and works out when each one is sung. Most files only say when a LINE starts: then the time is shared out by syllables,
 * with a short rest after a comma and a longer last word. Word times of the file are used when it has them.
 */
final class SkyLyricsTiming {
    private SkyLyricsTiming() {}

    /** One piece. {@code space} = a gap stands before it. {@code start / end} = when it is sung, ms in the song. */
    record Piece(String text, boolean space, long start, long end) {}

    /** The three dots counted down before the singing starts. */
    static final String DOTS = "\u2022 \u2022 \u2022";

    static List<Piece> pieces(LrcLyrics lyrics, int index) {
        return pieces(lyrics.text(index), lyrics.startMs(index), lyrics.endMs(index), lyrics.marks(index));
    }

    static List<Piece> pieces(String raw, long start, long end, NavigableMap<Integer, Long> marks) {
        String text = raw == null ? "" : raw.strip();
        List<int[]> cuts = cut(text);
        List<Piece> out = new ArrayList<>(cuts.size());
        if (cuts.isEmpty()) return out;
        double[] weight = new double[cuts.size()];
        double sum = 0;
        for (int i = 0; i < weight.length; i++) {
            weight[i] = weight(text.substring(cuts.get(i)[0], cuts.get(i)[1]));
            if (i == weight.length - 1) weight[i] = weight[i] * 1.25 + .3;           // the last word is usually held
            sum += weight[i];
        }
        // a line followed by a long instrumental part is not sung slower: about a third of a second for a syllable at most
        long room = Math.max(400, end - start);
        double span = Math.min(room * .94, Math.max(900, sum * 340 + 250));
        double t = start;
        for (int i = 0; i < weight.length; i++) {
            String word = text.substring(cuts.get(i)[0], cuts.get(i)[1]);
            double length = span * weight[i] / sum, rest = length * rest(word);
            long a = Math.round(t), b = Math.round(t + length - rest);
            if (!marks.isEmpty()) {
                a = marked(marks, cuts.get(i)[0], a, start);
                Integer next = marks.higherKey(cuts.get(i)[0]);
                b = next != null ? marked(marks, Math.min(cuts.get(i)[1], text.length()), b, start) : Math.min(end, a + Math.max(250, Math.round(weight[i] * 300)));
                b = Math.max(a + 60, Math.min(b, a + 4000));
            }
            out.add(new Piece(word, i > 0 && cuts.get(i)[2] == 1, a, Math.max(a + 60, b)));
            t += length;
        }
        return out;
    }

    /** For words that hang on their own: characters of Chinese and Japanese stay together in small groups that read like a word. */
    static List<Piece> groups(List<Piece> pieces) {
        List<Piece> out = new ArrayList<>();
        for (Piece p : pieces) {
            Piece last = out.isEmpty() ? null : out.get(out.size() - 1);
            boolean join = last != null && !p.space() && ideograph(p.text().charAt(0))
                    && (last.text().length() < 2 || p.text().charAt(0) < 0x3400 && last.text().length() < 5);
            if (join) out.set(out.size() - 1, new Piece(last.text() + p.text(), last.space(), last.start(), p.end()));
            else out.add(p);
        }
        return out;
    }

    /** The time of a character: its own mark, else between the marks around it. */
    private static long marked(NavigableMap<Integer, Long> marks, int at, long fallback, long start) {
        var before = marks.floorEntry(at);
        var after = marks.ceilingEntry(at);
        if (before == null) return after == null ? fallback : Math.min(start, after.getValue());
        if (after == null || after.getKey().equals(before.getKey())) return before.getValue();
        // a space may stand between the word and the next mark
        if (after.getKey() - at <= 1) return after.getValue();
        return before.getValue() + (after.getValue() - before.getValue()) * (at - before.getKey()) / (after.getKey() - before.getKey());
    }

    /** Pieces as {from, to, 1 when a space stands before it}. */
    private static List<int[]> cut(String text) {
        List<int[]> out = new ArrayList<>();
        int from = -1;
        boolean space = false;
        for (int i = 0; i <= text.length(); ) {
            int c = i < text.length() ? text.codePointAt(i) : ' ';
            if (Character.isWhitespace(c)) {
                if (from >= 0) word(text, from, i, space, out);
                from = -1;
                space = true;
                i++;
                continue;
            }
            if (from < 0) from = i;
            i += Character.charCount(c);
        }
        return out;
    }

    /** A run without spaces: one piece, or many for scripts that do not write spaces. */
    private static void word(String text, int from, int to, boolean space, List<int[]> out) {
        boolean split = false, thai = false;
        for (int i = from; i < to; i++) {
            char c = text.charAt(i);
            split |= ideograph(c);
            thai |= c >= 0x0E00 && c < 0x0F00 || c >= 0x1780 && c < 0x1800 || c >= 0x1000 && c < 0x10A0;      // Thai, Lao, Khmer, Burmese
        }
        if (thai) {
            BreakIterator it = BreakIterator.getWordInstance(Locale.of("th"));
            it.setText(text.substring(from, to));
            int a = it.first(), b;
            for (boolean first = true; (b = it.next()) != BreakIterator.DONE; a = b, first = false) out.add(new int[] {from + a, from + b, first && space ? 1 : 0});
            return;
        }
        if (!split) {
            // a very long run (Nananana...) is made in parts: one picture for all of it would be too wide and take too long
            for (int a = from, b; a < to; a = b) {
                b = to - a <= 48 ? to : a + 40;
                if (b < to && Character.isLowSurrogate(text.charAt(b))) b++;
                out.add(new int[] {a, b, a == from && space ? 1 : 0});
            }
            return;
        }
        int at = from;
        boolean first = true;
        while (at < to) {
            int e = at;
            while (e < to && opens(text.charAt(e))) e++;
            if (e < to && ideograph(text.charAt(e))) e++;
            else while (e < to && !ideograph(text.charAt(e)) && !opens(text.charAt(e))) e++;       // Latin or numbers inside
            while (e < to && hangs(text.charAt(e))) e++;
            if (e == at) e++;
            out.add(new int[] {at, e, first && space ? 1 : 0});
            first = false;
            at = e;
        }
    }

    private static boolean ideograph(char c) {
        return c >= 0x3041 && c <= 0x30FF || c >= 0x3400 && c <= 0x9FFF || c >= 0xF900 && c <= 0xFAFF || c == 0x3005;
    }

    private static boolean opens(char c) { return "\u300C\u300E\uFF08\u3010\u300A\u3008(\"\u201C".indexOf(c) >= 0; }

    /** Never starts a piece: small kana, the long mark, closing brackets, full stops. */
    private static boolean hangs(char c) {
        return "\u3041\u3043\u3045\u3047\u3049\u3063\u3083\u3085\u3087\u30A1\u30A3\u30A5\u30A7\u30A9\u30C3\u30E3\u30E5\u30E7\u30FC\u3001\u3002\uFF0C\uFF01\uFF1F\u300D\u300F\uFF09\u3011\u300B\u3009\u2026!?,.)\"\u201D~\uFF5E".indexOf(c) >= 0;
    }

    static boolean rightToLeft(String text) {
        for (int i = 0; i < text.length(); i++) {
            byte d = Character.getDirectionality(text.charAt(i));
            if (d == Character.DIRECTIONALITY_LEFT_TO_RIGHT) return false;
            if (d == Character.DIRECTIONALITY_RIGHT_TO_LEFT || d == Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC) return true;
        }
        return false;
    }

    /** About how long a piece takes to sing: syllables plus a little for every word. */
    private static double weight(String word) {
        int groups = 0, other = 0, letters = 0;
        boolean vowel = false;
        for (int i = 0; i < word.length(); i++) {
            char c = Character.toLowerCase(word.charAt(i));
            if (!Character.isLetterOrDigit(c)) { vowel = false; continue; }
            letters++;
            if (c >= 0x3041 && c <= 0x9FFF || c >= 0xAC00 && c <= 0xD7A3) { other++; continue; }     // one syllable each
            boolean v = "aeiouy\u00E0\u00E1\u00E2\u00E3\u00E4\u00E5\u00E6\u00E8\u00E9\u00EA\u00EB\u00EC\u00ED\u00EE\u00EF\u00F2\u00F3\u00F4\u00F5\u00F6\u00F8\u00F9\u00FA\u00FB\u00FC\u0430\u0435\u0451\u0438\u043E\u0443\u044B\u044D\u044E\u044F".indexOf(c) >= 0;
            if (v && !vowel) groups++;
            vowel = v;
        }
        String w = word.toLowerCase(Locale.ROOT).replaceAll("[^a-z]", "");
        if (groups > 1 && w.endsWith("e") && !w.endsWith("le") && !w.endsWith("ee")) groups--;       // a silent e
        double base = Math.max(groups + other, letters == 0 ? .5 : letters > 0 && groups + other == 0 ? Math.max(1, letters / 3.0) : 1);
        return (base + (other > 0 ? 0 : .35)) / (1 - rest(word));
    }

    /** The part of a piece's time that is a rest after it. */
    private static double rest(String word) {
        char last = word.charAt(word.length() - 1);
        if (",;:\u3001\uFF0C)".indexOf(last) >= 0) return .22;
        return ".!?\u2026\u3002\uFF01\uFF1F-\u2014".indexOf(last) >= 0 ? .3 : .04;
    }
}
