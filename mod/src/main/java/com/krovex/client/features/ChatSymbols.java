package com.krovex.client.features;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Better Chat's symbols: plain text characters that Minecraft's own font has and servers take like any letter. Typing
 * {@code :heart:} puts the symbol in when you type a space after it or send the message.
 */
public final class ChatSymbols {
    private ChatSymbols() {}

    public record Symbol(String text, String name) {}
    public record Group(String title, List<Symbol> symbols) {}

    public static final List<Group> GROUPS = List.of(
            group("Hearts and stars", "\u2764", "heart", "\u2665", "hearts", "\u2661", "heart2", "\u2763", "heart3", "\u2605", "star", "\u2606", "star2",
                    "\u2b50", "gold_star", "\u2744", "snow", "\u2600", "sun", "\u263d", "moon", "\u26a1", "zap", "\u2604", "comet", "\ud83d\udd25", "fire",
                    "\u266a", "note", "\u266b", "music", "\u2602", "umbrella", "\u2603", "snowman", "\ud83d\udd14", "bell"),
            group("Fighting", "\u2694", "swords", "\ud83d\udde1", "sword", "\ud83c\udff9", "bow", "\ud83e\ude93", "axe", "\ud83d\udd31", "trident",
                    "\ud83d\udee1", "shield", "\u2620", "skull", "\u26cf", "pickaxe", "\ud83c\udfa3", "rod", "\ud83e\uddea", "potion", "\ud83e\udea3", "bucket",
                    "\ud83c\udf56", "food", "\u2691", "flag", "\u2693", "anchor"),
            group("Signs", "\u2714", "check", "\u2718", "cross", "\u274c", "x", "\u26a0", "warning", "\u2139", "info", "\u2022", "dot", "\u25cf", "circle",
                    "\u25a0", "square", "\u25c6", "diamond", "\u221e", "infinity", "\u2122", "tm", "\u2709", "mail", "\u270e", "pen", "\u231a", "watch", "\u231b", "hourglass",
                    "\u262e", "peace", "\u262f", "yinyang", "\u2680", "dice"),
            group("Arrows", "\u2192", "right", "\u2190", "left", "\u2191", "up", "\u2193", "down", "\u2194", "both", "\u21d2", "implies", "\u25b6", "play",
                    "\u25c0", "back", "\u25b2", "rise", "\u25bc", "fall", "\u261e", "point", "\u261c", "point_left"),
            group("Faces", "\u263a", "smile", "\u263b", "smile2", "\u2639", "sad", "\u00af\\_(\u30c4)_/\u00af", "shrug", "(\u256f\u00b0\u25a1\u00b0)\u256f\ufe35 \u253b\u2501\u253b", "tableflip",
                    "\u252c\u2500\u252c \u30ce( \u309c-\u309c\u30ce)", "unflip", "(\u2022_\u2022)", "stare", "\u0ca0_\u0ca0", "look",
                    "(^_^)", "happy", "(T_T)", "cry", "(>_<)", "ouch", "\\o/", "yay", "<3", "love", "o7", "salute"));

    private static final Map<String, String> BY_NAME = new HashMap<>();
    static { for (Group g : GROUPS) for (Symbol s : g.symbols()) BY_NAME.put(s.name(), s.text()); }

    private static Group group(String title, String... textAndName) {
        List<Symbol> l = new ArrayList<>();
        for (int i = 0; i < textAndName.length; i += 2) l.add(new Symbol(textAndName[i], textAndName[i + 1]));
        return new Group(title, List.copyOf(l));
    }

    private static final Pattern NAMED = Pattern.compile(":([a-z0-9_]{1,16}):");
    /** Commands whose text is a message. Other commands may use colons for something else. */
    private static final Pattern TALK = Pattern.compile("/(?:msg|w|tell|whisper|r|reply|me|teammsg|tm|message|m|dm|pm|kmsg|p|pc|party|g|gc|guild|ac|shout) .*", Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

    /** {@code text} with every known ":name:" as its symbol. The same text when there is none. */
    public static String replace(String text) {
        if (text == null || text.indexOf(':') < 0 || text.startsWith("/") && !TALK.matcher(text).matches()) return text;
        Matcher m = NAMED.matcher(text);
        StringBuilder out = new StringBuilder();
        int from = 0, search = 0;
        while (m.find(search)) {
            String s = BY_NAME.get(m.group(1));
            if (s == null) { search = m.end() - 1; continue; }           // the last ":" may begin the next name
            out.append(text, from, m.start()).append(s);
            from = search = m.end();
        }
        if (from == 0) return text;
        String done = out.append(text, from, text.length()).toString();
        return done.length() > 256 ? text : done;                        // longer than a message may be
    }
}
