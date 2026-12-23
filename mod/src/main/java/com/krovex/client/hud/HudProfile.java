package com.krovex.client.hud;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The HUD of one config: one or more named layouts ({@link HudLayout}), one of them in use. Everything that asks for an
 * element ({@link #layoutFor}, {@link #allLayouts}, resets) works on the layout in use, so the overlay and the editors
 * need not know about the others. A config from before layouts existed has exactly one, "Main", and is written back the
 * way it was.
 */
public final class HudProfile {
    /** Layouts one config can hold. */
    public static final int MAX_LAYOUTS = 8;

    private final String name;
    private String appearanceThemeId;
    private final List<HudLayout> layouts = new ArrayList<>();
    private HudLayout use = new HudLayout(HudLayout.MAIN);

    public HudProfile(String name) {
        this.name = name;
        layouts.add(use);
    }

    public String appearanceThemeId() { return appearanceThemeId; }
    public void setAppearanceThemeId(String id) { appearanceThemeId = id; }

    public String name() { return name; }

    public HudElementLayout layoutFor(String elementId) {
        return use.elements.computeIfAbsent(elementId, HudElementLayout::new);
    }

    public void putLayout(HudElementLayout layout) { use.put(layout); }

    /** Every element of the layout in use. */
    public Map<String, HudElementLayout> allLayouts() { return Map.copyOf(use.elements); }

    public void resetElement(String elementId) {
        layoutFor(elementId).reset();
    }

    public void resetAll() {
        for (HudElementLayout layout : use.elements.values()) layout.reset();
    }

    // ------------------------------------------------------------------ layouts

    public List<HudLayout> layouts() { return List.copyOf(layouts); }
    /** The layout in use. */
    public HudLayout inUse() { return use; }
    public boolean full() { return layouts.size() >= MAX_LAYOUTS; }

    public HudLayout findLayout(String layoutName) {
        for (HudLayout l : layouts) if (l.name.equals(layoutName)) return l;
        return null;
    }

    /** The layout after the one in use, going round. */
    public HudLayout nextLayout() { return layouts.get((layouts.indexOf(use) + 1) % layouts.size()); }

    /** Keeps the live module switches in the layout in use. */
    public void remember(Map<String, Boolean> live) { use.remember(live); }

    /**
     * Puts another layout in use. {@code live} = the HUD module switches as they are now, kept in the layout being left.
     * Returns the switches the new one wants (modules it does not know are not in there and stay as they are), or null
     * when nothing changed.
     */
    public Map<String, Boolean> useLayout(String layoutName, Map<String, Boolean> live) {
        HudLayout to = findLayout(layoutName);
        if (to == null || to == use) return null;
        use.remember(live);
        use = to;
        return to.modules();
    }

    /** Adds a copy of {@code source} (null = the layout in use, with the live switches). Null when there is no room. */
    public HudLayout addCopy(HudLayout source, String wantedName, Map<String, Boolean> live) {
        if (full()) return null;
        if (source == null) source = use;
        if (source == use) use.remember(live);
        HudLayout c = source.copy(freeName(wantedName));
        c.words.clear();                                   // two layouts with the same words: only the first would ever win
        layouts.add(c);
        return c;
    }

    /** Adds a ready-made layout. Null when there is no room. */
    public HudLayout addPreset(HudPreset preset) {
        if (full()) return null;
        HudLayout l = preset.make(freeName(preset.title));
        for (HudLayout other : layouts) l.words.removeAll(other.words);
        layouts.add(l);
        return l;
    }

    /** Returns the name it has afterwards: the old one when the new one is empty or taken. */
    public String renameLayout(String from, String to) {
        HudLayout l = findLayout(from);
        String clean = HudLayout.cleanName(to);
        if (l == null || clean.isEmpty() || findLayout(clean) != null) return from;
        l.name = clean;
        return clean;
    }

    /** Never the last one and never the one in use (switch first). */
    public boolean removeLayout(String layoutName) {
        HudLayout l = findLayout(layoutName);
        return l != null && l != use && layouts.size() > 1 && layouts.remove(l);
    }

    public boolean addWord(String layoutName, String word) {
        HudLayout l = findLayout(layoutName);
        return l != null && l.addWord(word);
    }

    public void removeWord(String layoutName, String word) {
        HudLayout l = findLayout(layoutName);
        if (l != null) l.words.remove(word);
    }

    /** Name of the first layout with a word in the scoreboard title, or null. */
    public String layoutForTitle(String plainTitle) {
        for (HudLayout l : layouts) if (l.matches(plainTitle)) return l.name;
        return null;
    }

    private String freeName(String wanted) {
        String base = HudLayout.cleanName(wanted);
        if (base.isEmpty()) base = "Layout";
        String n = base;
        for (int i = 2; findLayout(n) != null; i++) {
            String end = " " + i;
            n = HudLayout.cleanName(base.substring(0, Math.min(base.length(), HudLayout.MAX_NAME - end.length()))) + end;
        }
        return n;
    }

    /** Takes over every layout of {@code src} (copies), with the same one in use. */
    public void copyLayoutsFrom(HudProfile src) {
        if (src == this) return;
        layouts.clear();
        for (HudLayout l : src.layouts) {
            HudLayout c = l.copy(l.name);
            layouts.add(c);
            if (l == src.use) use = c;
        }
    }

    /** Only the layout in use is left, as a plain "Main" (a config made from a code without layouts). */
    public void onlyMain() {
        layouts.clear();
        layouts.add(use);
        use.name = HudLayout.MAIN;
        use.words.clear();
        use.modules.clear();
    }

    /** False for a config with just an untouched "Main": such a config is stored and shared exactly as before. */
    boolean hasLayouts() { return layouts.size() > 1 || !HudLayout.MAIN.equals(use.name) || !use.words.isEmpty(); }

    // ------------------------------------------------------------------ json

    /** The layout in use the way every Krovex version reads it: name, theme, elements. */
    public Map<String, Object> inUseMap() {
        Map<String, Object> m = new LinkedHashMap<>();
        Map<String, Object> elementsMap = new LinkedHashMap<>();
        for (var e : use.elements.entrySet()) elementsMap.put(e.getKey(), e.getValue().toMap());
        m.put("name", name);
        if (appearanceThemeId != null) m.put("appearanceThemeId", appearanceThemeId);
        m.put("elements", elementsMap);
        return m;
    }

    /** {"use": name, "list": [...]} for a share code, or null for a plain "Main" only. The one in use has no elements in it. */
    public Map<String, Object> layoutsMap() {
        if (!hasLayouts()) return null;
        List<Object> list = new ArrayList<>();
        for (HudLayout l : layouts) list.add(l.toMap(l != use));
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("use", use.name);
        m.put("list", list);
        return m;
    }

    /**
     * Reads {@link #layoutsMap}: replaces the layouts; the places of the one in use now become those of the named one.
     * Entries that make no sense, doubles and more than the limit are left out. False (and nothing changes) when none is left.
     */
    public boolean readLayouts(Map<?, ?> m) {
        if (!(m.get("list") instanceof List<?> list)) return false;
        List<HudLayout> read = new ArrayList<>();
        for (Object o : list) {
            HudLayout l = o instanceof Map<?, ?> lm ? HudLayout.fromMap(lm) : null;
            if (l == null || read.size() >= MAX_LAYOUTS || read.stream().anyMatch(r -> r.name.equals(l.name))) continue;
            read.add(l);
        }
        if (read.isEmpty()) return false;
        HudLayout in = null;
        for (HudLayout l : read) if (l.name.equals(m.get("use"))) in = l;
        if (in == null) {
            // the one in use is damaged or missing: its places are still there, so it stays as a layout of its own
            String was = HudLayout.cleanName(m.get("use") instanceof String s ? s : "");
            in = new HudLayout(was.isEmpty() ? HudLayout.MAIN : was);
            for (HudLayout l : read) if (l.name.equals(in.name)) in = l;
            if (!read.contains(in)) {
                if (read.size() >= MAX_LAYOUTS) read.remove(read.size() - 1);
                read.add(0, in);
            }
        }
        in.elements.clear();
        in.elements.putAll(use.elements);
        layouts.clear();
        layouts.addAll(read);
        use = in;
        return true;
    }

    public Map<String, Object> toMap() {
        Map<String, Object> m = inUseMap();
        Map<String, Object> all = layoutsMap();
        if (all != null) m.put("layouts", all);
        return m;
    }

    @SuppressWarnings("unchecked")
    public static HudProfile fromMap(Map<String, Object> m) {
        String name = m.get("name") instanceof String s ? s : "Default";   // never trust a share code's types
        HudProfile profile = new HudProfile(name);
        if (m.get("appearanceThemeId") instanceof String id) profile.appearanceThemeId = id;
        if (m.get("elements") instanceof Map<?, ?> elementsMap) profile.use.readElements(elementsMap);
        if (m.get("layouts") instanceof Map<?, ?> all) profile.readLayouts(all);
        return profile;
    }

    /** The three built-in starting points named in the spec; all start from the same sensible defaults. */
    public static HudProfile createBuiltin(String name) {
        return new HudProfile(name);
    }
}
