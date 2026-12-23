package com.krovex.client.music;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Parses a standard `.lrc` synced-lyrics file (section 3: "let me import a synced
 * .lrc file"). Format: lines like `[01:23.45]Some lyric text`, optionally several
 * timestamps sharing one line (`[00:01.00][00:15.00]Chorus`). Word times inside a line (`<00:12.30>word <00:12.70>word`)
 * are taken out of the text and kept with it.
 */
public final class LrcLyrics {

    private static final Pattern TIMESTAMP = Pattern.compile("\\[(\\d{1,2}):(\\d{2})(?:[.:](\\d{1,3}))?]");

    private static final Pattern WORD_TIME = Pattern.compile("<(\\d{1,2}):(\\d{2})(?:[.:](\\d{1,3}))?>");

    /** {@code marks} = the word times the file has: character in {@code text} -> when it is sung (ms in the song); empty when it has none. */
    public record Line(long timestampMs, String text, java.util.NavigableMap<Integer, Long> marks) {
        public Line(long timestampMs, String text) { this(timestampMs, text, java.util.Collections.emptyNavigableMap()); }
    }

    private final List<Line> lines; // sorted ascending by timestamp

    private LrcLyrics(List<Line> lines) {
        this.lines = lines;
    }

    public static LrcLyrics parse(String lrcContent) {
        List<Line> result = new ArrayList<>();
        for (String rawLine : lrcContent.split("\\r?\\n")) {
            Matcher matcher = TIMESTAMP.matcher(rawLine);
            List<Long> timestamps = new ArrayList<>();
            int lastEnd = 0;
            while (matcher.find()) {
                timestamps.add(millis(matcher));
                lastEnd = matcher.end();
            }
            if (timestamps.isEmpty()) continue; // metadata line ([ar:...], [ti:...]) or blank -- not a lyric line
            String text = rawLine.substring(lastEnd).trim();
            if (text.indexOf('<') < 0 || !WORD_TIME.matcher(text).find()) {
                for (long ts : timestamps) result.add(new Line(ts, text));
                continue;
            }
            var marks = new java.util.TreeMap<Integer, Long>();
            String plain = takeWordTimes(text, marks);
            long first = timestamps.get(0);
            for (long ts : timestamps) {                    // the word times belong to the first one: a repeat is sung the same way later
                var moved = new java.util.TreeMap<Integer, Long>();
                marks.forEach((at, ms) -> moved.put(at, ms + ts - first));
                result.add(new Line(ts, plain, moved));
            }
        }
        result.sort((a, b) -> Long.compare(a.timestampMs(), b.timestampMs()));
        return new LrcLyrics(result);
    }

    private static long millis(Matcher m) {
        String fraction = m.group(3);
        return Long.parseLong(m.group(1)) * 60_000 + Long.parseLong(m.group(2)) * 1000 + (fraction == null ? 0 : (long) (Double.parseDouble("0." + fraction) * 1000));
    }

    /** The text without its `<mm:ss.xx>` marks (and without double spaces they leave behind). */
    private static String takeWordTimes(String text, java.util.Map<Integer, Long> marks) {
        StringBuilder out = new StringBuilder();
        Matcher m = WORD_TIME.matcher(text);
        int at = 0;
        while (true) {
            boolean more = m.find();
            for (int i = at; i < (more ? m.start() : text.length()); i++) {
                char c = text.charAt(i);
                if (Character.isWhitespace(c) && (out.isEmpty() || out.charAt(out.length() - 1) == ' ')) continue;
                out.append(Character.isWhitespace(c) ? ' ' : c);
            }
            if (!more) break;
            marks.putIfAbsent(out.length(), millis(m));
            at = m.end();
        }
        return out.toString().stripTrailing();
    }

    public static LrcLyrics loadFromFile(Path file) throws IOException {
        return parse(Files.readString(file));
    }

    public boolean isEmpty() { return lines.isEmpty(); }

    /** The lyric line active at a given playback position, or empty string if before the first line. */
    public String lineAt(long playbackPositionMs) {
        String current = "";
        for (Line line : lines) {
            if (line.timestampMs() > playbackPositionMs) break;
            current = line.text();
        }
        return current;
    }

    public List<Line> lines() { return List.copyOf(lines); }

    public int size() { return lines.size(); }

    /** Index of the line playing at this position, or -1 before the first line. */
    public int indexAt(long playbackPositionMs) {
        int low = 0, high = lines.size() - 1, found = -1;
        while (low <= high) {
            int mid = (low + high) >>> 1;
            if (lines.get(mid).timestampMs() <= playbackPositionMs) { found = mid; low = mid + 1; } else high = mid - 1;
        }
        return found;
    }

    public String text(int index) { return index < 0 || index >= lines.size() ? "" : lines.get(index).text(); }

    /** The word times of a line, see {@link Line#marks}. */
    public java.util.NavigableMap<Integer, Long> marks(int index) {
        return index < 0 || index >= lines.size() ? java.util.Collections.emptyNavigableMap() : lines.get(index).marks();
    }

    public long startMs(int index) { return index < 0 ? 0 : lines.get(Math.min(index, lines.size() - 1)).timestampMs(); }

    /** When a line stops being current: the next line's start (or a few seconds after the last line). */
    public long endMs(int index) {
        if (index < 0) return lines.isEmpty() ? 0 : lines.get(0).timestampMs();
        return index + 1 < lines.size() ? lines.get(index + 1).timestampMs() : lines.get(index).timestampMs() + 5_000;
    }
}
