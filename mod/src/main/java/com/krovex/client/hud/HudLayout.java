package com.krovex.client.hud;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * One HUD layout of a config ("Main", "Bedwars", ...): where every element sits, how big it is and which HUD modules are
 * on. A config ({@link HudProfile}) can hold several; one of them is in use. For the layout in use the on / off part is
 * the live module switches, not the copy in here: that copy is refreshed whenever the layout is left, copied or shown.
 */
public final class HudLayout {
    public static final String MAIN = "Main";
    public static final int MAX_NAME = 24, MAX_WORDS = 8, MAX_WORD = 32;

    /** The HUD modules a layout switches on and off. */
    public static final List<String> MODULES = List.of("fps-counter", "ping", "coordinates", "player-ping", "potion-timers",
            "keystrokes", "cps-counter", "equipped-item-indicator", "armor-status", "item-counter", "clock",
            "saturation", "combo-counter", "totem-pops", "reach-display", "direction-hud", "server-info", "party-hud", "inventory-hud");
    /**
     * Elements a layout only shows or hides (their "visible"), because their switch does more than draw on the HUD:
     * the music pill, the music card and the label of Toggle Sprint.
     */
    public static final String MUSIC_PILL = "music-widget", MUSIC_CARD = "hud-lyrics", SPRINT = "toggle-sprint";

    /**
     * Names of game modes. Only these may leave this PC (share codes, exported packs): anything else a player types as a
     * word could be a server or a name, so it is kept in a file of its own (see HudProfileStore).
     */
    private static final Set<String> GAME_MODES = Set.of("bed wars", "bedwars", "bed fight", "bedfight", "crystal", "crystal pvp",
            "cpvp", "survival", "smp", "sky wars", "skywars", "skyblock", "sky block", "one block", "oneblock", "duel", "duels", "uhc",
            "kit pvp", "kitpvp", "pvp", "mace", "mace pvp", "sumo", "bridge", "the bridge", "practice", "parkour", "murder mystery",
            "build battle", "hunger games", "survival games", "capture the flag", "lobby", "hub", "factions", "prison", "lifesteal",
            "boxing", "sword", "axe", "pot", "netherite", "anarchy", "creative", "minigames", "arcade", "tnt run", "tnt tag",
            "spleef", "arena", "ffa", "practice pvp", "tournament");

    final Map<String, HudElementLayout> elements = new LinkedHashMap<>();
    final Map<String, Boolean> modules = new LinkedHashMap<>();
    final List<String> words = new ArrayList<>();
    String name;

    HudLayout(String name) { this.name = name; }

    public String name() { return name; }
    public Map<String, HudElementLayout> elements() { return Map.copyOf(elements); }
    /** Module id -> on, as it was when this layout was last left. Empty for one that was never left. */
    public Map<String, Boolean> modules() { return Map.copyOf(modules); }
    public List<String> words() { return List.copyOf(words); }

    /** Where {@code id} sits in this layout (its shipped place when it was never moved). Never adds anything. */
    public HudElementLayout element(String id) {
        HudElementLayout l = elements.get(id);
        return l != null ? l : new HudElementLayout(id);
    }

    void put(HudElementLayout l) { elements.put(l.elementId(), l); }

    /** Keeps the live switches ({@code on} also lists modules that are off); unknown ids are left out. */
    void remember(Map<String, Boolean> on) {
        if (on == null) return;
        for (String id : MODULES) if (on.get(id) != null) modules.put(id, on.get(id));
    }

    HudLayout copy(String newName) {
        HudLayout c = new HudLayout(newName);
        for (var e : elements.entrySet()) c.put(HudElementLayout.fromMap(e.getKey(), e.getValue().toMap()));
        c.modules.putAll(modules);
        c.words.addAll(words);
        return c;
    }

    // ------------------------------------------------------------------ words

    /** Lower case, only letters, digits and single spaces, so "\u00a7e\u00a7lBED  WARS!" and "bed wars" are the same. */
    public static String plain(String s) {
        if (s == null) return "";
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < s.length(); ) {
            int c = s.codePointAt(i);
            i += Character.charCount(c);
            if (c == '\u00a7') { if (i < s.length()) i += Character.charCount(s.codePointAt(i)); continue; }   // colour code
            if (Character.isLetterOrDigit(c)) b.appendCodePoint(c);
            else if (c != '\'' && !b.isEmpty() && b.charAt(b.length() - 1) != ' ') b.append(' ');
        }
        return b.toString().strip().toLowerCase(Locale.ROOT);
    }

    /** True when the scoreboard title {@code plainTitle} (see {@link #plain}) has one of this layout's words in it. */
    public boolean matches(String plainTitle) {
        if (plainTitle == null || plainTitle.isEmpty()) return false;
        String padded = " " + plainTitle + " ";
        for (String w : words) {
            String p = plain(w);
            if (p.length() < 2) continue;
            if (padded.contains(" " + p + " ")) return true;
            // "bedwars" also finds "BED WARS"; short words only as whole words ("pot" is not in "spotless")
            String tight = p.replace(" ", "");
            if (tight.length() >= 5 && plainTitle.replace(" ", "").contains(tight)) return true;
        }
        return false;
    }

    /** Adds a word; false when it is empty, already there or the list is full. */
    boolean addWord(String word) {
        String w = cleanWord(word);
        if (w.length() < 2 || words.contains(w) || words.size() >= MAX_WORDS) return false;
        words.add(w);
        return true;
    }

    private static String cleanWord(String word) {
        String w = plain(word);
        return w.length() > MAX_WORD ? w.substring(0, MAX_WORD).strip() : w;
    }

    /** True for the name of a game mode, the only words that may leave this PC. */
    public static boolean shareable(String word) { return GAME_MODES.contains(plain(word)); }

    // ------------------------------------------------------------------ json

    static String cleanName(String s) {
        if (s == null) return "";
        StringBuilder b = new StringBuilder();
        s.codePoints().filter(c -> !Character.isISOControl(c) && c != '\u00a7' && (c < 0xD800 || c > 0xDFFF)).limit(MAX_NAME).forEach(b::appendCodePoint);
        return b.toString().strip();
    }

    /** {@code withElements} false = the layout in use, whose places are the config's own "elements". */
    Map<String, Object> toMap(boolean withElements) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("name", name);
        if (!modules.isEmpty()) m.put("modules", new LinkedHashMap<String, Object>(modules));
        List<Object> shared = new ArrayList<>();
        for (String w : words) if (shareable(w)) shared.add(w);
        if (!shared.isEmpty()) m.put("words", shared);
        if (withElements) {
            Map<String, Object> els = new LinkedHashMap<>();
            for (var e : elements.entrySet()) els.put(e.getKey(), e.getValue().toMap());
            m.put("elements", els);
        }
        return m;
    }

    /** One stored layout, or null when it has no usable name. Parts that make no sense are left out. */
    @SuppressWarnings("unchecked")
    static HudLayout fromMap(Map<?, ?> m) {
        String name = m.get("name") instanceof String s ? cleanName(s) : "";
        if (name.isEmpty()) return null;
        HudLayout l = new HudLayout(name);
        if (m.get("modules") instanceof Map<?, ?> on) for (String id : MODULES) if (on.get(id) instanceof Boolean b) l.modules.put(id, b);
        if (m.get("words") instanceof List<?> list) for (Object o : list) if (o instanceof String s) l.addWord(s);
        if (m.get("elements") instanceof Map<?, ?> els) l.readElements(els);
        return l;
    }

    @SuppressWarnings("unchecked")
    void readElements(Map<?, ?> els) {
        for (var e : els.entrySet()) {
            // one bad element goes back to its default place; the rest of the layout stays
            String id = String.valueOf(e.getKey());
            if (e.getValue() instanceof Map<?, ?> v) put(HudElementLayout.fromMap(id, (Map<String, Object>) v));
        }
    }
}
