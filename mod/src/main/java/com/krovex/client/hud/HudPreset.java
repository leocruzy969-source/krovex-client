package com.krovex.client.hud;

import com.krovex.client.hud.HudElementLayout.Anchor;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Ready-made HUD layouts for a game mode. Places are design px of a 1280 x 720 screen (stored as fractions), but widgets
 * keep their size when the screen gets smaller, so neighbours stand 52 px apart: enough down to 960 x 540 (1080p with
 * GUI scale 4). Every preset was checked for overlaps on seven screen sizes; check again after moving something.
 */
public enum HudPreset {
    BEDWARS("Bedwars", "Items, armor, keys and effects", List.of("bed wars", "bedwars"), true, List.of(
            at("fps-counter", Anchor.TOP_LEFT, 14, 14), at("ping", Anchor.TOP_LEFT, 14, 66),
            at("potion-timers", Anchor.TOP_RIGHT, 14, 14),
            at("item-counter", Anchor.CENTER, 0, 180),
            at("toggle-sprint", Anchor.BOTTOM_LEFT, 14, 14), at("armor-status", Anchor.BOTTOM_LEFT, 14, 66),
            at("keystrokes", Anchor.BOTTOM_RIGHT, 14, 14), at("cps-counter", Anchor.BOTTOM_RIGHT, 196, 14))),
    CRYSTAL("Crystal PvP", "Pops, reach, combo and armor", List.of("crystal", "crystal pvp", "cpvp"), true, List.of(
            at("fps-counter", Anchor.TOP_LEFT, 14, 14), at("ping", Anchor.TOP_LEFT, 14, 66),
            at("potion-timers", Anchor.TOP_RIGHT, 14, 14),
            at("player-ping", Anchor.TOP_CENTER, 0, 78), at("totem-pops", Anchor.TOP_CENTER, 0, 138),
            at("combo-counter", Anchor.CENTER, 0, 60), at("reach-display", Anchor.CENTER, 0, 112),
            at("item-counter", Anchor.CENTER, 0, 191),
            at("armor-status", Anchor.BOTTOM_LEFT, 14, 14), at("cps-counter", Anchor.BOTTOM_RIGHT, 14, 14))),
    SURVIVAL("Survival", "Coordinates, compass, clock and armor", List.of("survival", "smp"), true, List.of(
            at("fps-counter", Anchor.TOP_LEFT, 14, 14), at("coordinates", Anchor.TOP_LEFT, 14, 66), at("clock", Anchor.TOP_LEFT, 14, 118),
            at("potion-timers", Anchor.TOP_RIGHT, 14, 14),
            at("direction-hud", Anchor.TOP_CENTER, 0, 78),
            at("saturation", Anchor.TOP_LEFT, 14, 170), at("armor-status", Anchor.BOTTOM_LEFT, 14, 14),
            new Spot("equipped-item-indicator", Anchor.BOTTOM_RIGHT, 14, 14, .8f))),
    CLEAN("Clean", "Nothing on screen, for clips", List.of(), false, List.of());

    /** One element: anchor and distance in design px (1280 x 720), and its size. */
    public record Spot(String id, Anchor anchor, float x, float y, float scale) {}

    private static Spot at(String id, Anchor a, float x, float y) { return new Spot(id, a, x, y, 1f); }

    public final String title, about;
    private final List<String> words;
    private final boolean music;
    private final List<Spot> spots;

    HudPreset(String title, String about, List<String> words, boolean music, List<Spot> spots) {
        this.title = title;
        this.about = about;
        this.words = words;
        this.music = music;
        this.spots = spots;
    }

    /** A new layout made of this preset: its modules on, every other HUD module off, nothing else touched. */
    public HudLayout make(String name) {
        HudLayout l = new HudLayout(name);
        Set<String> on = new java.util.HashSet<>();
        for (Spot s : spots) {
            on.add(s.id());
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("anchor", s.anchor().name());
            m.put("offsetXFraction", (double) (s.x() / 1280f));
            m.put("offsetYFraction", (double) (s.y() / 720f));
            m.put("scale", (double) s.scale());
            l.put(HudElementLayout.fromMap(s.id(), m));
        }
        for (String id : HudLayout.MODULES) l.modules.put(id, on.contains(id));
        if (!on.contains(HudLayout.SPRINT)) hide(l, HudLayout.SPRINT);
        if (!music) { hide(l, HudLayout.MUSIC_PILL); hide(l, HudLayout.MUSIC_CARD); }
        l.words.addAll(words);
        return l;
    }

    private static void hide(HudLayout l, String id) {
        HudElementLayout e = new HudElementLayout(id);
        e.setVisible(false);
        l.put(e);
    }
}
