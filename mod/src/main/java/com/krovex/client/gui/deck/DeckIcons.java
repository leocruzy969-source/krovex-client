package com.krovex.client.gui.deck;

import java.util.Map;

/**
 * Icon paths of the new menu (PROMPT 12): 24 x 24 viewBox SVG path data, stroke only, round caps and joins, drawn white
 * and tinted. The PROMPT's own example paths are reused where a Krovex module matches; the rest are new paths in the
 * same style. A module without its own icon uses its category's icon.
 */
public final class DeckIcons {
    private DeckIcons() {}

    // ---------------------------------------------------------------- utility (PROMPT 12)
    public static final String SEARCH = "M18 11a7 7 0 1 1-14 0 7 7 0 0 1 14 0ZM20 20l-4-4";
    /** Discord's mark (Simple Icons, CC0): draw it with DeckGfx.iconFilled. */
    static final String DISCORD = "M20.317 4.3698a19.7913 19.7913 0 0 0-4.8851-1.5152.0741.0741 0 0 0-.0785.0371c-.211.3753-.4447.8648-.6083 1.2495"
            + "-1.8447-.2762-3.68-.2762-5.4868 0-.1636-.3933-.4058-.8742-.6177-1.2495a.077.077 0 0 0-.0785-.037 19.7363 19.7363 0 0 0-4.8852 1.515"
            + ".0699.0699 0 0 0-.0321.0277C.5334 9.0458-.319 13.5799.0992 18.0578a.0824.0824 0 0 0 .0312.0561c2.0528 1.5076 4.0413 2.4228 5.9929 3.0294"
            + "a.0777.0777 0 0 0 .0842-.0276c.4616-.6304.8731-1.2952 1.226-1.9942a.076.076 0 0 0-.0416-.1057c-.6528-.2476-1.2743-.5495-1.8722-.8923"
            + "a.077.077 0 0 1-.0076-.1277c.1258-.0943.2517-.1923.3718-.2914a.0743.0743 0 0 1 .0776-.0105c3.9278 1.7933 8.18 1.7933 12.0614 0"
            + "a.0739.0739 0 0 1 .0785.0095c.1202.099.246.1981.3728.2924a.077.077 0 0 1-.0066.1276 12.2986 12.2986 0 0 1-1.873.8914"
            + ".0766.0766 0 0 0-.0407.1067c.3604.698.7719 1.3628 1.225 1.9932a.076.076 0 0 0 .0842.0286c1.961-.6067 3.9495-1.5219 6.0023-3.0294"
            + "a.077.077 0 0 0 .0313-.0552c.5004-5.177-.8382-9.6739-3.5485-13.6604a.061.061 0 0 0-.0312-.0286z"
            + "M8.02 15.3312c-1.1825 0-2.1569-1.0857-2.1569-2.419 0-1.3332.9555-2.4189 2.157-2.4189 1.2108 0 2.1757 1.0952 2.1568 2.419 0 1.3332-.9555 2.4189-2.1569 2.4189z"
            + "m7.9748 0c-1.1825 0-2.1569-1.0857-2.1569-2.419 0-1.3332.9554-2.4189 2.1569-2.4189 1.2108 0 2.1757 1.0952 2.1568 2.419 0 1.3332-.946 2.4189-2.1568 2.4189z";
    public static final String LOCK = "M6 11h12v9H6zM9 11V8a3 3 0 0 1 6 0v3";

    // ---------------------------------------------------------------- category fallbacks
    public static final String CAT_COMBAT = "M4 20 15 9M14 4l6 6M14 4c2-1 4 0 6 6";
    public static final String CAT_CAMERA = "M2 12s3.6-7 10-7 10 7 10 7-3.6 7-10 7S2 12 2 12ZM15 12a3 3 0 1 1-6 0 3 3 0 0 1 6 0Z";
    public static final String CAT_VISUALS = "M12 3 9.5 9.5 3 12l6.5 2.5L12 21l2.5-6.5L21 12l-6.5-2.5Z";
    public static final String CAT_WORLD = "M12 3v3M12 18v3M3 12h3M18 12h3M5.6 5.6l2.1 2.1M16.3 16.3l2.1 2.1M5.6 18.4l2.1-2.1M16.3 7.7l2.1-2.1";
    public static final String CAT_HUD = "M4 5h16v14H4zM4 9h16M9 9v10";
    public static final String CAT_PLAYERS = "M12 12a4 4 0 1 0 0-8 4 4 0 0 0 0 8ZM4 21a8 8 0 0 1 16 0";
    public static final String CAT_COSMETICS = "M3 8l4 4 5-7 5 7 4-4-2 11H5Z";
    /** New: a wrench, for Utility. */
    public static final String CAT_UTILITY = "M14.7 6.3a4 4 0 0 0-5.4 5.4L3 18l3 3 6.3-6.3a4 4 0 0 0 5.4-5.4l-2.5 2.5-2.4-.6-.6-2.4Z";
    /** New: four squares, for the More tab's page cards. */
    public static final String CAT_PAGES = "M4 4h7v7H4zM13 4h7v7h-7zM4 13h7v7H4zM13 13h7v7h-7z";

    // ---------------------------------------------------------------- PROMPT example module icons
    static final String HITP = "M12 2v4M12 18v4M2 12h4M18 12h4M5 5l3 3M16 16l3 3M5 19l3-3M16 8l3-3";
    static final String HITC = "M12 3s6 6.5 6 11a6 6 0 0 1-12 0c0-4.5 6-11 6-11Z";
    static final String KILL = "M13 2 4 14h7l-1 8 9-12h-7Z";
    static final String BLAST = "M12 15a3 3 0 1 0 0-6 3 3 0 0 0 0 6ZM12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18Z";
    static final String TILT = "M3 12a9 9 0 1 0 3-6.7M3 4v5h5";
    static final String COMBO = "M4 9h16M4 15h16M10 3 8 21M16 3l-2 18";
    static final String ZOOM = "M11 18a7 7 0 1 0 0-14 7 7 0 0 0 0 14ZM20 20l-4-4M11 8v6M8 11h6";
    static final String SNEAK = "M12 4v16M6 14l6 6 6-6";
    static final String HELD = "M7 11V6a2 2 0 0 1 4 0v5M11 10V4a2 2 0 0 1 4 0v6M15 10V7a2 2 0 0 1 4 0v6a7 7 0 0 1-7 7h-1a6 6 0 0 1-5-3l-2.5-4a2 2 0 0 1 3.4-2L7 13";
    static final String SHIELD = "M12 3l8 3v6c0 5-3.5 8-8 9-4.5-1-8-4-8-9V6Z";
    /** A star in the shield, and a shield in dashes. */
    static final String SHIELD_STAR = SHIELD + "M12 7.500 13.300 10.700 16.500 12 13.300 13.300 12 16.500 10.700 13.300 7.500 12 10.700 10.700Z";
    static final String SHIELD_CLEAR = "M8.500 4.300 12 3l3.500 1.300M18.500 5.450 20 6v3.500M19.800 13.500c-.5 1.900-1.500 3.500-2.900 4.700M14 20.300 12 21l-2-.7"
            + "M7.100 18.200c-1.400-1.200-2.400-2.800-2.900-4.700M4 9.500V6l1.500-.55M9.500 14.500l5-5";
    static final String FIRE = "M12 3c1 4 5 5 5 10a5 5 0 0 1-10 0c0-3 2-4 2-6 1 1 2 2 3 1-1-2 0-4 0-5Z";
    static final String OUTLINE = "M12 3 3 8v8l9 5 9-5V8ZM3 8l9 5 9-5M12 13v8";
    static final String BREAKF = "M4 4h7v7H4zM13 13h7v7h-7zM13 4h7v7h-7z";
    static final String SKY = "M20 14A8 8 0 1 1 10 4a6 6 0 0 0 10 10Z";
    static final String TIME = "M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18ZM12 7v5l3 2";
    static final String WEATHER = "M7 18h10a4 4 0 0 0 .5-8A6 6 0 0 0 6 9a4.5 4.5 0 0 0 1 9Z";
    static final String STEPS = "M4 18c2-2 4-2 6 0s4 2 6 0 3-2 4-1M4 12c2-2 4-2 6 0s4 2 6 0 3-2 4-1";
    static final String WAYPOINTS = "M12 21s-7-6-7-11a7 7 0 0 1 14 0c0 5-7 11-7 11ZM12 7v6M9 10h6";
    static final String PING = "M4 20v-3M9 20v-7M14 20V9M19 20V5";
    static final String FPS = "M3 12h4l3-8 4 16 3-8h4";
    static final String COORDS = "M12 21s-7-6-7-11a7 7 0 0 1 14 0c0 5-7 11-7 11ZM12 12a2 2 0 1 0 0-4 2 2 0 0 0 0 4Z";
    static final String ARMOUR = "M8 3 4 6v5h3v10h10V11h3V6l-4-3-2 3h-4Z";
    static final String POTIONS = "M9 3h6M10 3v6L5 19a1.5 1.5 0 0 0 1.3 2h11.4a1.5 1.5 0 0 0 1.3-2L14 9V3";
    static final String KEYS = "M3 7h18v10H3zM7 11h.01M11 11h.01M15 11h.01M8 14h8";
    static final String CPS = "M12 3a6 6 0 0 0-6 6v6a6 6 0 0 0 12 0V9a6 6 0 0 0-6-6ZM12 7v4";
    static final String PLATES = "M3 7h18v8H3zM7 11h6";
    static final String TAB = "M4 6h16M4 12h16M4 18h16";
    static final String CARD = "M3 5h18v14H3zM8 12a2 2 0 1 0 0-4 2 2 0 0 0 0 4ZM5 16a3 3 0 0 1 6 0M14 9h4M14 13h4";
    static final String HIDEACC = "M3 3l18 18M10.6 5.1A10 10 0 0 1 12 5c6.4 0 10 7 10 7a17 17 0 0 1-3.2 4.2M6.6 6.6C3.9 8.4 2 12 2 12s3.6 7 10 7a9.8 9.8 0 0 0 5.4-1.6";
    static final String CAPES = "M5 21V4h12l-2 4 2 4H5";
    static final String PHYSICS = "M3 8h10a3 3 0 1 0-3-3M3 12h15a3 3 0 1 1-3 3M3 16h7";
    static final String EMOTES = "M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18ZM8 14s1.5 2 4 2 4-2 4-2M9 9h.01M15 9h.01";

    // ---------------------------------------------------------------- new module icons (same style)
    static final String CROSSHAIR = "M12 3v6M12 15v6M3 12h6M15 12h6";
    static final String CROSSHAIR_DOT = "M12 3v5M12 16v5M3 12h5M16 12h5M12 12h.01";
    static final String HITBOX = "M4 4h16v16H4zM9 9h6v6H9z";
    static final String TOTEM = "M8 3h8v6l-2 2v4l2 2v4H8v-4l2-2v-4L8 9Z";
    static final String RULER = "M3 8h18v8H3zM7 8v4M11 8v4M15 8v4M19 8v3";
    static final String HUNGER = "M7 21l4-4M15 3a6 6 0 0 0-5 9l-2 2 3 3 2-2a6 6 0 1 0 2-12Z";
    static final String COMPASS = "M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18ZM15.5 8.5l-2 5-5 2 2-5Z";
    static final String SCOREBOARD = "M4 4h16v16H4zM8 8h8M8 12h8M8 16h5";
    static final String BOSSBAR = "M4 8h16v4H4zM8 16h8";
    static final String HOTBAR = "M2 9h20v6H2zM6 9v6M10 9v6M14 9v6M18 9v6";
    static final String BAG = "M5 8h14l-1 12H6ZM9 8V6a3 3 0 0 1 6 0v2";
    static final String DOTS = "M5 5h.01M12 4h.01M19 6h.01M7 12h.01M16 11h.01M5 19h.01M12 18h.01M19 17h.01";
    static final String GRID = "M4 4h16v16H4zM4 10h16M10 4v16";
    /** A lantern with its shine. */
    static final String LANTERN = "M9 8h6v9H9zM10.5 8V5.5h3V8M12 5.5V3M12 11v3M5.5 9 4 8M5.5 15.5 4 16.5M18.5 9 20 8M18.5 15.5l1.5 1M8 20h8";
    /** A beam over something on the ground. */
    static final String SHEATHED = "M7 4.5a2.5 2.5 0 1 1 5 0a2.5 2.5 0 1 1-5 0M5 20v-6l1-5h7l1 5v6M9.500 13v7M20 5 11 16M17.500 4.500l3 3";
    static final String BLADE = "M20 4 10 14M20 4l-1 5-8 7M20 4l-5 1-7 8M6 12l6 6M8 16l-4 4";
    static final String TOTEM_POP = "M9 6h6v5H9zM7 11h10M10 11v8h4v-8M4 4l1.500 1.500M20 4l-1.500 1.500M3 15h2M19 15h2M12 2v1.500";
    static final String LOOT = "M10 14 11 3M14 14 13 3M12 13.5l3.5 3-3.5 3.5-3.5-3.5zM4 20.5h3M17 20.5h3M6 9v2M18 7v2";
    static final String TURF = "M4 7h16v13H4zM4 11l2.5 2.5L9 11l3 3 3-3 2.5 2.5L20 11M8 7V4M12 7V3M16 7V4";
    static final String TRAIL = "M4 20 14 10M14 10l2-6 4 4-6 2ZM4 14l3-3M8 20l3-3";
    static final String SPEECH = "M4 5h16v11H9l-5 4z";
    static final String CHAT = "M4 5h16v11H9l-5 4zM8 9h8M8 12h5";
    static final String CAMERA = "M4 7h4l2-3h4l2 3h4v12H4zM12 16a3 3 0 1 0 0-6a3 3 0 0 0 0 6z";
    /** A block head with its two eyes. */
    static final String SKIN3D = "M4 7l8-4 8 4v10l-8 4-8-4zM4 7l8 4 8-4M12 11v10M6.6 12.4v2M9.4 13.8v2";
    static final String BOX = "M4 7l8-4 8 4v10l-8 4-8-4zM4 7l8 4 8-4M12 11v10";
    static final String CORNERS = "M3 9V3h6M21 9V3h-6M3 15v6h6M21 15v6h-6";
    static final String RAIN = "M7 15h10a4 4 0 0 0 .5-8A6 6 0 0 0 6 6a4.5 4.5 0 0 0 1 9ZM8 19l-1 2M12 19l-1 2M16 19l-1 2";
    static final String BLUR = "M3 8h9M3 12h13M3 16h9M17 7a5 5 0 0 1 0 10";
    static final String SPARKLE = "M12 3v4M12 17v4M3 12h4M17 12h4M12 9l1 2 2 1-2 1-1 2-1-2-2-1 2-1Z";
    static final String CONFLICT = "M3 7h18v10H3zM12 9v4M12 15h.01";
    static final String MACE = "M9 9l7-6 5 5-6 7zM12 12 3 21M12.5 6l5.5 5.5";
    static final String STRETCH = "M8 5h8v14H8zM5 9l-3 3 3 3M19 9l3 3-3 3M2 12h3M19 12h3";
    static final String FADE = "M4 5h16v14H4zM8 9h.01M12 9h.01M16 9h.01M8 13h.01M12 13h.01";

    /** Own icon per module id; modules missing here use their category's icon. */
    private static final Map<String, String> MODULES = Map.ofEntries(
            Map.entry("fps-counter", FPS),
            Map.entry("background-fps", FPS),
            Map.entry("ping", PING),
            Map.entry("coordinates", COORDS),
            Map.entry("keystrokes", KEYS),
            Map.entry("cps-counter", CPS),
            Map.entry("player-ping", CARD),
            Map.entry("potion-timers", POTIONS),
            Map.entry("clear-inventory", GRID),
            Map.entry("particle-controls", DOTS),
            Map.entry("equipped-item-indicator", HELD),
            Map.entry("motion-controls", TILT),
            Map.entry("stretched-res", STRETCH),
            Map.entry("weather-audio", STEPS),
            Map.entry("dynamic-hud", FADE),
            Map.entry("keybind-conflicts", CONFLICT),
            Map.entry("puddles", RAIN),
            Map.entry("player-outline", OUTLINE),
            Map.entry("block-outline", OUTLINE),
            Map.entry("small-held-items", HELD),
            Map.entry("discord-rpc", SPEECH),
            Map.entry("zoom", ZOOM),
            Map.entry("custom-crosshair", CROSSHAIR),
            Map.entry("armor-status", ARMOUR),
            Map.entry("toggle-sprint", SNEAK),
            Map.entry("chat-plus", CHAT),
            Map.entry("own-nametag", PLATES),
            Map.entry("krovex-badge", PLATES),
            Map.entry("hit-colour", HITC),
            Map.entry("screenshot-tools", CAMERA),
            Map.entry("waypoints", WAYPOINTS),
            Map.entry("item-counter", BAG),
            Map.entry("inventory-hud", GRID),
            Map.entry("better-tab", TAB),
            Map.entry("scoreboard", SCOREBOARD),
            Map.entry("weather-changer", WEATHER),
            Map.entry("projectile-trails", TRAIL),
            Map.entry("custom-hotbar", HOTBAR),
            Map.entry("crosshair-indicator", CROSSHAIR_DOT),
            Map.entry("chat-heads", EMOTES),
            Map.entry("kill-effects", KILL),
            Map.entry("clean-explosions", BLAST),
            Map.entry("glint-colour", SPARKLE),
            Map.entry("player-animations", EMOTES),
            Map.entry("hand-animations", HELD),
            Map.entry("screen-animations", SPARKLE),
            Map.entry("motion-blur", BLUR),
            Map.entry("time-changer", TIME),
            Map.entry("boss-titles", BOSSBAR),
            Map.entry("capes", CAPES),
            Map.entry("low-fire", FIRE),
            Map.entry("clear-view", HIDEACC),
            Map.entry("map-viewer", "M3 6l6-3 6 3 6-3v15l-6 3-6-3-6 3zM9 3v15M15 6v15"),
            Map.entry("shulker-preview", BOX),
            Map.entry("enderchest-preview", BOX),
            Map.entry("durability-tooltip", ARMOUR),
            Map.entry("shield-size", SHIELD),
            Map.entry("totem-size", TOTEM),
            Map.entry("skin-totem", TOTEM),
            Map.entry("hitboxes", HITBOX),
            Map.entry("clock", TIME),
            Map.entry("saturation", HUNGER),
            Map.entry("borderless-fullscreen", CORNERS),
            Map.entry("combo-counter", COMBO),
            Map.entry("totem-pops", TOTEM),
            Map.entry("reach-display", RULER),
            Map.entry("direction-hud", COMPASS),
            Map.entry("server-info", PING),
            Map.entry("party-hud", PING),
            Map.entry("hit-particles", HITP),
            Map.entry("block-overlay", BREAKF),
            Map.entry("item-physics", PHYSICS),
            Map.entry("break-particles", DOTS),
            Map.entry("item-names", PLATES),
            Map.entry("loot-beams", LOOT),
            Map.entry("sheathed", SHEATHED),
            Map.entry("weapon-skins", BLADE),
            Map.entry("shield-skins", SHIELD_STAR),
            Map.entry("transparent-shield", SHIELD_CLEAR),
            Map.entry("totem-effects", TOTEM_POP),
            Map.entry("dynamic-lights", LANTERN),
            Map.entry("dimension-fog", BLUR),
            Map.entry("attack-indicator", CROSSHAIR_DOT),
            Map.entry("mace-colours", MACE),
            Map.entry("tier-tagger", PLATES),
            Map.entry("inventory-tools", BAG),
            Map.entry("heart-hunger", HUNGER),
            Map.entry("tnt-timer", TIME),
            Map.entry("cobweb-outline", GRID),
            Map.entry("clear-glass", HITBOX),
            Map.entry("3d-skin", SKIN3D),
            Map.entry("better-grass", TURF),
            Map.entry("streamer-mode", HIDEACC));

    /** The module's own icon, or null when it has none (use the category's). */
    public static String module(String id) { return MODULES.get(id); }

    /** Icon of a Krovex page in the More tab (the classic sidebar's stroke-2 24x24 paths). */
    public static String page(String name) {
        String p = com.krovex.client.gui.kx.menu.KxMenuScreen.ICONS.get(name);
        if (p == null && name.equals("Profile")) p = com.krovex.client.gui.kx.menu.KxMenuScreen.ICONS.get("Profiles");
        return p == null ? CAT_PAGES : p;
    }
}
