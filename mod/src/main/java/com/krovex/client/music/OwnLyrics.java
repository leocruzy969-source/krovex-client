package com.krovex.client.music;

import com.krovex.client.config.ConfigFiles;
import com.krovex.theme.json.Json;
import com.krovex.theme.json.SafeFiles;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The lyrics files a player imported, each for one song. The file is copied into {@code config/krovex-client/lyrics-own}, so
 * it keeps working when the download is moved or deleted, and no path of this PC is saved; {@code songs.json} in there says which
 * copy belongs to which song ({@link SongKey}). The folder is never shared or exported.
 * A file that does not say its song waits for it: by its title, or (only the one file older versions had) by its length.
 * Everything but {@link #read} belongs on the game thread; files are read next to it, once.
 */
public final class OwnLyrics {
    /** The file of one song. {@code song} = its name for the player, {@code name} = what the file was called, {@code file} = our copy. */
    public record Song(String key, String song, String name, String file) {}

    /** A file that was read. {@code artist} / {@code title} = what its tags or its name say, else empty; {@code lengthMs} = 0 when it does not say. */
    public record Picked(String name, String text, LrcLyrics lyrics, String artist, String title, long lengthMs) {
        private long lastMs() { return lyrics.startMs(lyrics.size() - 1); }
    }

    /** What reading a copy gave; {@code lyrics} null = it cannot be used. */
    public record Loaded(String file, LrcLyrics lyrics) {}

    /** {@code title} empty = only the length can tell; {@code asked} = songs that did not fit. */
    private record Waiting(String title, String name, String file, long lengthMs, long lastMs, int asked) {}

    private static final long MAX_BYTES = 2 << 20;
    /** After this many songs of another length the old file is let go: one more try would only be a lucky guess. */
    private static final int LENGTH_TRIES = 5;
    private static final long STEADY_NS = 3_000_000_000L;
    private static final Pattern TAG = Pattern.compile("(?im)^\\s*\\[(ti|ar|length)\\s*:([^\\]\\r\\n]*)]");
    private static final Pattern LENGTH = Pattern.compile("\\s*(\\d{1,3}):(\\d{1,2})(?:[.:]\\d+)?\\s*");
    private static final Pattern DASH = Pattern.compile("\\s+[-\\u2013\\u2014]\\s+");
    /** File names that say nothing. */
    private static final Pattern NO_NAME = Pattern.compile("(?i)[\\d\\s._-]*|(new|my|untitled|synced|download(ed)?|unknown|file|text|lrc|lyrics?|songs?|track|audio|music|test)([\\s\\d_()-]++|(lrc|lyrics?|songs?|file)\\b)*");

    private final Path folder;
    private final Map<String, Song> songs = new LinkedHashMap<>();
    private final List<Waiting> waiting = new ArrayList<>();

    // the song asked for last: this is called every frame
    private String title, artist, key;
    private boolean web;
    private long durationMs, steadyFrom;
    private boolean lengthAsked;

    private Loaded loaded;
    private String loading;

    public OwnLyrics(Path folder) {
        this.folder = folder;
        Path index = folder.resolve("songs.json");
        if (!Files.exists(index)) return;
        try {
            Map<String, Object> m = Json.parseObject(ConfigFiles.readText(index));
            for (Map<?, ?> s : maps(m.get("songs"))) {
                Song one = new Song(text(s, "key"), text(s, "song"), text(s, "name"), text(s, "file"));
                if (!one.key().isEmpty() && ours(one.file())) songs.put(one.key(), one);
            }
            for (Map<?, ?> w : maps(m.get("waiting"))) {
                Waiting one = new Waiting(text(w, "title"), text(w, "name"), text(w, "file"), number(w, "lengthMs"), number(w, "lastMs"), (int) number(w, "asked"));
                if (ours(one.file())) waiting.add(one);
            }
        } catch (IOException | RuntimeException e) {
            songs.clear();
            waiting.clear();
            ConfigFiles.keepBroken(index, e);
        }
    }

    /** False when songs.json was locked at the start: this run does not save it, so nothing may be moved into it. */
    public boolean saves() { return !ConfigFiles.leftAlone(folder.resolve("songs.json")); }

    // ---------------------------------------------------------------- reading a file

    /** Reads a lyrics file from anywhere on this PC; can take a while, so not on the game thread. Null = it has no timed lines. */
    public static Picked read(Path file) throws IOException {
        if (Files.size(file) > MAX_BYTES) return null;
        String text = decode(Files.readAllBytes(file)), name = file.getFileName().toString();
        LrcLyrics lyrics = LrcLyrics.parse(text);
        if (lyrics.isEmpty()) return null;
        String ti = "", ar = "";
        long length = 0;
        for (Matcher m = TAG.matcher(text); m.find(); ) {
            String v = m.group(2).trim();
            switch (m.group(1).toLowerCase(java.util.Locale.ROOT)) {
                case "ti" -> { if (ti.isEmpty()) ti = v; }
                case "ar" -> { if (ar.isEmpty()) ar = v; }
                default -> { Matcher l = LENGTH.matcher(v); if (l.matches()) length = (Long.parseLong(l.group(1)) * 60 + Long.parseLong(l.group(2))) * 1000; }
            }
        }
        if (ti.isEmpty() || ar.isEmpty()) {
            String[] said = fromName(name);
            if (ti.isEmpty()) {
                ti = said[1];
                if (ar.isEmpty()) ar = said[0];
            } else if (!said[0].isEmpty() && SongKey.title(said[1]).equals(SongKey.title(ti))) ar = said[0];
            else if (DASH.split(ti, 2).length == 2) {                  // some files have "Artist - Title" as their title
                String[] both = DASH.split(ti, 2);
                ar = both[0].trim();
                ti = both[1].trim();
            }
        }
        return new Picked(name, text, lyrics, ar, ti, length);
    }

    /** "01 - Artist - Title (2).lrc" -> {Artist, Title}; {"", Title} without an artist, {"", ""} when it says nothing. */
    static String[] fromName(String name) {
        String n = name.replaceFirst("(?i)(\\.(lrc|txt))+$", "").replaceFirst("\\s*\\(\\d{1,2}\\)$", "").trim();
        if (n.indexOf(' ') < 0 && n.indexOf('_') > 0) n = n.replace("-", " - ").replace('_', ' ').replaceAll("\\s+", " ");
        n = n.replaceFirst("^(\\d{1,3}(\\.\\s*|\\s+-\\s+)|0\\d\\s+)(?=\\S*\\p{L})", "").trim();
        String[] parts = DASH.split(n, 2);
        if (parts.length == 2 && !parts[0].isBlank() && !parts[1].isBlank()) return new String[] {parts[0].trim(), parts[1].trim()};
        return new String[] {"", NO_NAME.matcher(n).matches() ? "" : n};
    }

    /** UTF-8, UTF-16 with its mark, else the old code page of this PC (many lyrics files are that old). */
    private static String decode(byte[] b) {
        if (b.length > 1 && (b[0] & 255) == 0xFF && (b[1] & 255) == 0xFE) return new String(b, 2, b.length - 2, StandardCharsets.UTF_16LE);
        if (b.length > 1 && (b[0] & 255) == 0xFE && (b[1] & 255) == 0xFF) return new String(b, 2, b.length - 2, StandardCharsets.UTF_16BE);
        try {
            String s = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(b)).toString();
            return s.startsWith("\uFEFF") ? s.substring(1) : s;
        } catch (CharacterCodingException e) {
            try {
                return new String(b, Charset.forName(System.getProperty("native.encoding", "windows-1252")));
            } catch (IllegalArgumentException unknown) {
                return new String(b, StandardCharsets.ISO_8859_1);
            }
        }
    }

    // ---------------------------------------------------------------- which file belongs to which song

    private static String keyOf(SpotifyTrack t, boolean web) {
        SongTitle s = SongTitle.forLookup(t.title(), t.artist(), web);
        return SongKey.of(s.artist(), s.title());
    }

    /** The player's own file for this song, or null. {@code web} = a browser plays it ("Artist - Title" can be its title). */
    public Song songFor(SpotifyTrack t, boolean web) {
        if (t == null || !t.hasTrack()) return null;
        boolean same = t.title().equals(title) && java.util.Objects.equals(t.artist(), artist) && web == this.web && t.durationMs() == durationMs;
        if (!same) {
            title = t.title();
            artist = t.artist();
            this.web = web;
            durationMs = t.durationMs();
            key = keyOf(t, web);
            steadyFrom = System.nanoTime();
            lengthAsked = false;
            byTitle(t);
        }
        if (!lengthAsked && !waiting.isEmpty() && durationMs > 0 && !web && System.nanoTime() - steadyFrom > STEADY_NS) {     // right after a change an app can still name the old length
            lengthAsked = true;
            byLength(t);
        }
        return songs.get(key);
    }

    private void byTitle(SpotifyTrack t) {
        if (waiting.isEmpty()) return;
        String want = key.substring(key.indexOf('|') + 1);
        for (Waiting w : waiting) {
            if (!w.title().equals(want) || songs.containsKey(key)) continue;
            if (durationMs > 0 && (w.lengthMs() > 0 ? Math.abs(durationMs - w.lengthMs()) > 10_000 : w.lastMs() > durationMs + 2_000)) continue;
            tie(w, t);
            return;
        }
    }

    private void byLength(SpotifyTrack t) {
        for (Waiting w : List.copyOf(waiting)) {
            if (!w.title().isEmpty() || songs.containsKey(key)) continue;
            boolean fits = w.lengthMs() > 0 ? Math.abs(durationMs - w.lengthMs()) <= 3_000 : w.lastMs() <= durationMs && durationMs - w.lastMs() <= 30_000;
            if (fits) { tie(w, t); return; }
            waiting.remove(w);
            if (w.asked() + 1 < LENGTH_TRIES) waiting.add(new Waiting("", w.name(), w.file(), w.lengthMs(), w.lastMs(), w.asked() + 1));
            else delete(w.file());
            save();
        }
    }

    private void tie(Waiting w, SpotifyTrack t) {
        waiting.remove(w);
        songs.put(key, new Song(key, nameOf(t.artist(), t.title()), w.name(), w.file()));
        save();
    }

    /**
     * Copies the file and gives it to {@code playing}, or when that is null to the song the file names itself. Returns the name of
     * that song, or null when nobody knows which song it is (nothing is kept then).
     */
    public String add(Picked p, SpotifyTrack playing, boolean web) {
        boolean song = playing != null && playing.hasTrack();
        if (!song && p.title().isEmpty()) return null;
        String who = song ? playing.artist() : p.artist(), what = song ? playing.title() : p.title();
        if (song || !who.isEmpty()) {
            String k = song ? keyOf(playing, web) : SongKey.of(who, what);
            Song now = new Song(k, nameOf(who, what), p.name(), newFile());
            copy(now.file(), p);
            Song before = songs.put(k, now);
            save();
            if (before != null) delete(before.file());
        } else park(p, SongKey.title(what));
        return what;
    }

    /** The one file older versions used for every song: to the song it names, else it waits for one of its length. */
    public void addOld(Picked p) {
        if (add(p, null, false) == null) park(p, "");
    }

    private void park(Picked p, String title) {
        Waiting now = new Waiting(title, p.name(), newFile(), p.lengthMs(), p.lastMs(), 0);
        copy(now.file(), p);
        List<Waiting> before = waiting.stream().filter(w -> w.title().equals(title)).toList();
        waiting.removeAll(before);
        waiting.add(now);
        save();
        before.forEach(w -> delete(w.file()));
        this.title = null;                                             // the song playing now gets asked again
    }

    /** The song goes back to the automatic lookup; the file the player picked is not touched, only our copy goes. */
    public void remove(Song s) {
        if (!songs.remove(s.key(), s)) return;
        save();
        delete(s.file());
    }

    // ---------------------------------------------------------------- the copies

    private static String nameOf(String artist, String title) { return artist == null || artist.isBlank() ? title : artist + " - " + title; }

    private static boolean ours(String file) { return file.matches("[0-9a-f]+\\.lrc"); }

    /** Nothing of the song in the name, so any title works as a file. */
    private static String newFile() { return java.util.UUID.randomUUID().toString().replace("-", "") + ".lrc"; }

    private synchronized void copy(String file, Picked p) {
        ConfigFiles.save(folder.resolve(file), p.text());
        loading = file;
        loaded = new Loaded(file, p.lyrics());
    }

    private void delete(String file) {
        if (songs.values().stream().anyMatch(s -> s.file().equals(file)) || waiting.stream().anyMatch(w -> w.file().equals(file))) return;
        Path f = folder.resolve(file);
        SafeFiles.forget(f);
        try { Files.deleteIfExists(f); } catch (IOException ignored) { }         // locked: a small file nobody uses stays behind
    }

    /** The lyrics of a song that has a file; null while they are being read. Read once, a broken file is not tried again. */
    public synchronized Loaded lyrics(Song s) {
        if (loaded != null && loaded.file().equals(s.file())) return loaded;
        if (!s.file().equals(loading)) {
            loading = s.file();
            Thread.ofVirtual().start(() -> done(s, load(s)));
        }
        return null;
    }

    private LrcLyrics load(Song s) {
        try {
            LrcLyrics l = LrcLyrics.parse(ConfigFiles.readText(folder.resolve(s.file())));
            if (!l.isEmpty()) return l;
            LoggerFactory.getLogger("krovex-client").warn("Krovex: the imported lyrics of a song are empty; looking them up instead");
        } catch (IOException | RuntimeException e) {
            LoggerFactory.getLogger("krovex-client").warn("Krovex: the imported lyrics of a song could not be read ({}); looking them up instead", e.getClass().getSimpleName());
        }
        return null;
    }

    private synchronized void done(Song s, LrcLyrics l) {
        if (s.file().equals(loading)) loaded = new Loaded(s.file(), l);     // else another song or a newer file came in between
    }

    // ---------------------------------------------------------------- songs.json

    private void save() {
        List<Object> all = new ArrayList<>(), later = new ArrayList<>();
        for (Song s : songs.values()) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("key", s.key());
            m.put("song", s.song());
            m.put("name", s.name());
            m.put("file", s.file());
            all.add(m);
        }
        for (Waiting w : waiting) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("title", w.title());
            m.put("name", w.name());
            m.put("file", w.file());
            m.put("lengthMs", (double) w.lengthMs());
            m.put("lastMs", (double) w.lastMs());
            m.put("asked", (double) w.asked());
            later.add(m);
        }
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("songs", all);
        m.put("waiting", later);
        ConfigFiles.save(folder.resolve("songs.json"), Json.write(m, true));
    }

    private static List<Map<?, ?>> maps(Object o) {
        List<Map<?, ?>> out = new ArrayList<>();
        if (o instanceof List<?> l) for (Object e : l) if (e instanceof Map<?, ?> m) out.add(m);
        return out;
    }

    private static String text(Map<?, ?> m, String k) { return m.get(k) instanceof String s ? s : ""; }

    private static long number(Map<?, ?> m, String k) { return m.get(k) instanceof Number n ? n.longValue() : 0; }
}
