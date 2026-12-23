package com.krovex.client.mods;

import com.krovex.client.mods.ModEntry.Link;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Turns the free text of mod metadata into something that can be drawn, and its contact values into named links. */
public final class ModText {
    private ModText() {}

    private static final int LONGEST = 6000;

    /** Without colour codes, control characters and doubled spaces. Line breaks stay (at most one empty line in a row). */
    public static String clean(String s) {
        if (s == null) return "";
        StringBuilder b = new StringBuilder(Math.min(s.length(), LONGEST));
        int breaks = 0;
        for (int i = 0; i < s.length() && b.length() < LONGEST; i++) {
            char c = s.charAt(i);
            if (c == '\u00a7') { i++; continue; }
            if (c == '\n') {
                while (!b.isEmpty() && b.charAt(b.length() - 1) == ' ') b.setLength(b.length() - 1);
                if (!b.isEmpty() && ++breaks <= 2) b.append(c);
                continue;
            }
            if (Character.isWhitespace(c) || c == '\u00a0') {
                if (!b.isEmpty() && b.charAt(b.length() - 1) != ' ' && b.charAt(b.length() - 1) != '\n') b.append(' ');
                continue;
            }
            if (Character.isISOControl(c)) continue;
            breaks = 0;
            b.append(c);
        }
        return b.toString().strip();
    }

    /** One line. */
    public static String line(String s) { return clean(s).replaceAll("\\s*\\n\\s*", " "); }

    /** The address when it is a normal web address, else null: nothing else may ever be opened from here. */
    public static URI web(String url) {
        if (url == null || url.length() > 2000) return null;
        try {
            URI u = new URI(url.strip());
            String scheme = u.getScheme() == null ? "" : u.getScheme().toLowerCase(Locale.ROOT);
            return (scheme.equals("https") || scheme.equals("http")) && u.getHost() != null ? u : null;
        } catch (URISyntaxException e) {
            return null;
        }
    }

    private static final Map<String, String> NAMES = Map.ofEntries(
            Map.entry("homepage", "Website"), Map.entry("website", "Website"), Map.entry("issues", "Issues"),
            Map.entry("sources", "Source"), Map.entry("source", "Source"), Map.entry("repo", "Source"),
            Map.entry("discord", "Discord"), Map.entry("kofi", "Ko-fi"), Map.entry("modrinth", "Modrinth"),
            Map.entry("curseforge", "CurseForge"), Map.entry("github_releases", "GitHub releases"), Map.entry("wiki", "Wiki"),
            Map.entry("donate", "Donate"), Map.entry("paypal", "PayPal"), Map.entry("youtube", "YouTube"));
    private static final List<String> FIRST = List.of("Website", "Issues", "Source", "Discord");

    /**
     * Links from the contact block and Mod Menu's own "links" value: known ones first and in a fixed order, no address and no
     * name twice, only http(s).
     */
    static List<Link> links(Map<String, String> contact, Map<String, String> modMenu) {
        Map<String, String> byName = new LinkedHashMap<>();
        for (var e : contact.entrySet()) put(byName, e.getKey(), e.getValue());
        for (var e : modMenu.entrySet()) put(byName, e.getKey().startsWith("modmenu.") ? e.getKey().substring(8) : e.getKey(), e.getValue());
        List<Link> out = new ArrayList<>();
        for (String n : FIRST) if (byName.containsKey(n)) out.add(new Link(n, byName.remove(n)));
        byName.forEach((n, url) -> { if (out.stream().noneMatch(l -> l.url().equals(url))) out.add(new Link(n, url)); });
        return List.copyOf(out);
    }

    private static void put(Map<String, String> to, String key, String url) {
        URI u = web(url);
        if (u == null) return;
        String name = NAMES.get(key.toLowerCase(Locale.ROOT));
        if (name == null) {
            // a translation key of another mod ("midnightlib.wiki") or plain words ("Patched Bugs")
            String k = key.indexOf(' ') < 0 && key.indexOf('.') >= 0 ? key.substring(key.lastIndexOf('.') + 1) : key;
            name = NAMES.getOrDefault(k.toLowerCase(Locale.ROOT), line(k.replace('_', ' ')));
            if (name.isEmpty()) return;
            name = Character.toUpperCase(name.charAt(0)) + name.substring(1);
        }
        to.putIfAbsent(name, u.toString());
    }

    /** "any version", ">=0.5" or ">=1.21 or 1.20.4". */
    static String range(List<String> ranges) {
        List<String> l = ranges.stream().map(ModText::line).filter(s -> !s.isEmpty()).distinct().toList();
        return l.isEmpty() || l.contains("*") ? "" : String.join(" or ", l);
    }

    public static String size(long bytes) {
        if (bytes < 0) return "";
        if (bytes < 1024 * 1024) return Math.max(1, Math.round(bytes / 1024.0)) + " KB";
        return String.format(Locale.ROOT, "%.1f MB", bytes / 1048576.0);
    }
}
