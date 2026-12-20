package com.krovex.client.features;

import com.krovex.client.KrovexConfigPaths;
import com.krovex.client.config.ConfigFiles;
import com.krovex.theme.json.Json;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Better Chat's words (config/krovex-client/chat-words.json): messages with a word in {@link #hide} are not shown, words
 * in {@link #highlight} stand out like your own name, {@link #recent} are the last symbols you put in.
 */
public final class ChatWords {
    private ChatWords() {}

    public static final int MAX = 30, LONGEST = 32, RECENT = 10;

    private static final List<String> HIDE = new ArrayList<>(), HIGHLIGHT = new ArrayList<>(), RECENTS = new ArrayList<>();
    private static boolean loaded;
    private static int version;
    private static Pattern hidePattern, markPattern;
    private static int hideFor = -1, markFor = -1;
    private static String markName = "";

    public static List<String> hide() { load(); return HIDE; }
    public static List<String> highlight() { load(); return HIGHLIGHT; }
    public static List<String> recent() { load(); return RECENTS; }
    /** Changes with every change to the words. */
    public static int version() { return version; }

    private static Path file() { return KrovexConfigPaths.configDir().resolve("chat-words.json"); }

    static void load() {
        if (loaded) return;
        loaded = true;
        Path f = file();
        if (!Files.exists(f)) return;
        try {
            Map<String, Object> m = Json.parseObject(ConfigFiles.readText(f));
            read(m.get("hide"), HIDE, MAX);
            read(m.get("highlight"), HIGHLIGHT, MAX);
            read(m.get("recent"), RECENTS, RECENT);
        } catch (Exception e) {
            ConfigFiles.keepBroken(f, e);
        }
        version++;
    }

    private static void read(Object from, List<String> to, int max) {
        if (!(from instanceof List<?> l)) return;
        for (Object o : l) if (o instanceof String s && !s.isBlank() && s.length() <= LONGEST && to.size() < max) to.add(s);
    }

    private static void save() {
        version++;
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("hide", new ArrayList<>(HIDE));
        m.put("highlight", new ArrayList<>(HIGHLIGHT));
        m.put("recent", new ArrayList<>(RECENTS));
        String text = Json.write(m, true);
        Path f = file();
        net.minecraft.util.Util.getIoWorkerExecutor().execute(() -> ConfigFiles.save(f, text));
    }

    /** Adds a word to one of the two lists; false when it is empty, already there or the list is full. */
    public static boolean add(List<String> list, String word) {
        load();
        String w = word == null ? "" : word.trim();
        if (w.isEmpty() || w.length() > LONGEST || list.size() >= MAX || list.stream().anyMatch(w::equalsIgnoreCase)) return false;
        list.add(w);
        save();
        return true;
    }

    public static void remove(List<String> list, String word) { if (list.remove(word)) save(); }

    public static void used(String symbol) {
        load();
        if (!RECENTS.isEmpty() && RECENTS.get(0).equals(symbol)) return;
        RECENTS.remove(symbol);
        RECENTS.add(0, symbol);
        while (RECENTS.size() > RECENT) RECENTS.remove(RECENTS.size() - 1);
        int v = version;
        save();
        version = v;                                                     // nothing about the messages changed
    }

    /** Finds a hidden word; null when there are none. */
    static Pattern hidden() {
        load();
        if (hideFor != version) { hideFor = version; hidePattern = any(HIDE, null); }
        return hidePattern;
    }

    /** Finds your name or a word to highlight. */
    static Pattern marked(String name) {
        load();
        if (markFor != version || !markName.equals(name)) { markFor = version; markName = name; markPattern = any(HIGHLIGHT, name); }
        return markPattern;
    }

    /** Whole words only ("gg" is not in "eggs"), any case. */
    private static Pattern any(List<String> words, String name) {
        StringBuilder b = new StringBuilder();
        if (name != null && !name.isEmpty()) b.append(Pattern.quote(name));
        for (String w : words) b.append(b.isEmpty() ? "" : "|").append(Pattern.quote(w));
        return b.isEmpty() ? null : Pattern.compile("(?<![\\p{L}\\p{N}_])(?:" + b + ")(?![\\p{L}\\p{N}_])", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    }
}
