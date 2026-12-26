package com.krovex.client.gui.deck;

import com.krovex.client.KrovexClientMod;
import com.krovex.client.KrovexConfigPaths;
import com.krovex.client.features.OtherMods;
import com.krovex.client.features.StretchedRes;
import com.krovex.client.gui.kx.KxBind;
import com.krovex.client.gui.kx.KxKeys;
import com.krovex.client.gui.kx.KxPrefs;
import com.krovex.client.gui.kx.menu.KxMenuScreen;
import com.krovex.client.gui.kx.menu.ModuleSpecs;
import com.krovex.client.gui.kx.menu.Pages;
import com.krovex.client.modules.ModuleDefinition;
import com.krovex.client.modules.ModuleRegistry;
import com.krovex.client.modules.ModuleState;
import com.krovex.client.visuals.StormWeather;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;
import java.util.function.DoubleFunction;
import java.util.function.DoubleSupplier;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;

/**
 * The new menu's module model (PROMPT 14) over the REAL Krovex modules: display categories, cost labels, icons and
 * every per-module setting of {@link ModuleSpecs} with the same keys, ranges, defaults and value texts, read and
 * written through the same stores as the classic Modules page, so nothing changes on disk.
 *
 * <p>Saving follows the classic page: switches, choices and buttons save at once; sliders change the value live and
 * save once when the drag ends (when {@link DeckState#draggingId} goes back to null, checked on the next
 * {@link #visible()} / {@link #enabled} call), and {@link #saveAll()} writes everything now.
 */
public final class DeckModules {
    private DeckModules() {}

    public enum Cost { LOW, MED, HIGH }

    public record Category(String key, String title, String accent, String icon) {}

    public sealed interface Setting permits Slider, Bool, Choice, Colour, Picker, Action {}

    public record Slider(String label, double min, double max, double step, String unit, boolean integer,
                         DoubleSupplier get, DoubleConsumer set, DoubleFunction<String> format) implements Setting {}

    public record Bool(String label, BooleanSupplier get, Consumer<Boolean> set) implements Setting {}

    public record Choice(String label, String[] options, IntSupplier get, IntConsumer set) implements Setting {}

    public record Colour(String label, int[] swatches, IntSupplier get, IntConsumer set) implements Setting {}

    /** Krovex extension: hue bar + shade bar for a free RGB colour (0xRRGGBB); {@code save} runs once a drag ends. */
    public record Picker(String label, IntSupplier get, IntConsumer set, Runnable save) implements Setting {}

    /** Krovex extension: a button drawn exactly like the keybind button (opens an editor, runs a test...). */
    public record Action(String label, String button, Runnable run) implements Setting {}

    /**
     * One card. {@code page != null}: a pseudo card for a Krovex page (More tab, and page matches while searching): no
     * switch, no cost, no settings; clicking it calls {@code DeckState.openPage.accept(page)}.
     */
    public record Mod(String id, String name, String description, Category category, Cost cost, String icon,
                      List<Setting> settings, boolean restricted, String page) {}

    // ------------------------------------------------------------------ categories

    public static final Category HUD = new Category("hud", "HUD", "at a glance.", DeckIcons.CAT_HUD);
    public static final Category COMBAT = new Category("combat", "Combat", "in focus.", DeckIcons.CAT_COMBAT);
    public static final Category INTERFACE = new Category("interface", "Interface", "on screen.", "M4 4h16v12H8l-4 4V4ZM8 9h8M8 12h5");
    public static final Category VISUALS = new Category(
        "visuals", "Visuals", "up close.", DeckIcons.CAT_VISUALS
    );
    public static final Category WORLD = new Category(
        "world", "World", "around you.", DeckIcons.CAT_WORLD
    );
    public static final Category CAMERA = new Category(
        "camera", "Camera", "in motion.", DeckIcons.CAT_CAMERA
    );
    public static final Category UTILITY = new Category(
        "utility", "Utility", "for every day.", DeckIcons.CAT_UTILITY
    );
    public static final Category ALL = new Category(
        "all", "All", "modules.", "M12 3 3 7.5l9 4.5 9-4.5L12 3ZM3 12l9 4.5 9-4.5M3 16.5l9 4.5 9-4.5"
    );
    public static final Category PAGES = new Category(
        "pages", "More", "to explore.", DeckIcons.CAT_PAGES
    );
    /** Pill and "All" order. Every module id is listed under exactly one category, in the order its cards appear. */
    private static final List<Category> ORDER = List.of(HUD, COMBAT, INTERFACE, VISUALS, WORLD, CAMERA, UTILITY);
    private static final Map<Category, List<String>> MEMBERS = Map.of(
        HUD,
        List.of(
            "fps-counter",
            "ping",
            "coordinates",
            "clock",
            "server-info",
            "direction-hud",
            "keystrokes",
            "potion-timers",
            "armor-status",
            "item-counter",
            "inventory-hud",
            "saturation",
            "party-hud",
            "dynamic-hud"
        ),
        COMBAT,
        List.of(
            "cps-counter",
            "combo-counter",
            "reach-display",
            "totem-pops",
            "player-ping",
            "equipped-item-indicator",
            "custom-crosshair",
            "crosshair-indicator",
            "attack-indicator",
            "mace-colours",
            "tier-tagger",
            "hitboxes",
            "hit-colour",
            "hit-particles",
            "kill-effects",
            "totem-effects"
        ),
        INTERFACE,
        List.of("custom-hotbar", "scoreboard", "boss-titles", "better-tab", "chat-plus", "chat-heads", "clear-inventory", "inventory-tools", "shulker-preview", "enderchest-preview", "durability-tooltip", "heart-hunger", "map-viewer"),
        VISUALS,
        List.of(
            "low-fire",
            "clear-view",
            "3d-skin",
            "player-animations",
            "hand-animations",
            "screen-animations",
            "small-held-items",
            "shield-size",
            "totem-size",
            "skin-totem",
            "glint-colour",
            "item-physics",
            "item-names",
            "loot-beams",
            "sheathed",
            "weapon-skins",
            "shield-skins",
            "transparent-shield",
            "break-particles",
            "block-outline",
            "block-overlay",
            "better-grass",
            "player-outline",
            "own-nametag",
            "krovex-badge",
            "clean-explosions",
            "projectile-trails"
        ),
        WORLD,
        List.of("time-changer", "weather-changer", "dynamic-lights", "dimension-fog", "puddles", "weather-audio", "tnt-timer", "cobweb-outline", "clear-glass"),
        CAMERA,
        List.of("zoom", "stretched-res", "freelook", "motion-controls", "motion-blur"),
        UTILITY,
        List.of(
            "toggle-sprint",
            "waypoints",
            "screenshot-tools",
            "streamer-mode",
            "discord-rpc",
            "borderless-fullscreen",
            "background-fps",
            "particle-controls"
        )
    );
    /** Module id to category, and module id to its position in the card order (category by category). */
    private static final Map<String, Category> CATEGORY_OF = new HashMap<>();
    private static final Map<String, Integer> RANK = new HashMap<>();

    static {
        for (Category c : ORDER) {
            for (String id : MEMBERS.getOrDefault(c, List.of())) {
                if (CATEGORY_OF.putIfAbsent(id, c) == null) {
                    RANK.put(id, RANK.size());
                }
            }
        }
    }

    /** Modules the Modules grid does not show: they live on Cosmetics (capes) and Settings > General (auto-update). */
    public static final Set<String> HIDDEN = Set.of("capes", "auto-update");

    /** Modules missing from {@link #MEMBERS} land in Utility, so a new module is never filed somewhere misleading. */
    private static Category categoryOf(String id) {
        return CATEGORY_OF.getOrDefault(id, UTILITY);
    }

    private static int rankOf(String id) {
        return RANK.getOrDefault(id, Integer.MAX_VALUE);
    }

    /** Only notable costs get a badge; a "LOW" tag on most cards says nothing. */
    private static Cost costOf(String id) {
        return switch (id) {
            case "puddles", "motion-blur" -> Cost.HIGH;
            case "hit-particles", "kill-effects", "totem-effects", "projectile-trails", "player-outline", "hitboxes", "weather-changer", "3d-skin" -> Cost.MED;
            default -> null;
        };
    }

    static String pageTitle(String page) {
        return PAGE_TITLES.getOrDefault(page, page);
    }

    /** Modules shown with the lock icon and the "many servers ban this" line. */
    private static boolean restricted(String id) { return id.equals("freelook"); }

    /** The module's description, or why it does nothing next to another mod that is installed. */
    private static String describe(ModuleDefinition d) { return OtherMods.describe(d.id(), d.description()); }

    // ------------------------------------------------------------------ the cached model

    private static List<Mod> all = List.of();
    private static Map<String, Mod> byId = Map.of();
    private static int builtFrom = -1;

    private static void ensure() {
        List<ModuleDefinition> defs = ModuleRegistry.all();
        if (builtFrom == defs.size() && !all.isEmpty()) {
            storm();
            return;
        }
        List<Mod> list = new ArrayList<>();
        Map<String, Mod> map = new LinkedHashMap<>();
        for (ModuleDefinition d : defs) {
            if (HIDDEN.contains(d.id())) continue;
            Category c = categoryOf(d.id());
            String icon = DeckIcons.module(d.id());
            Mod m = new Mod(d.id(), d.displayName(), describe(d), c, costOf(d.id()), icon == null ? c.icon() : icon,
                    Collections.unmodifiableList(settings(d.id())), restricted(d.id()), null);
            list.add(m);
            map.put(m.id(), m);
        }
        list.sort(Comparator.comparingInt((Mod m) -> ORDER.indexOf(m.category())).thenComparingInt(m -> rankOf(m.id())));
        all = Collections.unmodifiableList(list);
        byId = map;
        builtFrom = defs.size();
        stormShown = StormWeather.shownControls();
        lastKey = null;
    }

    private static int stormShown;

    /** The Storm Shader card shows only the falling weather settings that matter for what falls, so it is made again when that changes. */
    private static void storm() {
        int now = StormWeather.shownControls();
        Mod old = byId.get(StormWeather.ID);
        if (now == stormShown || old == null || DeckState.draggingId != null) return;
        stormShown = now;
        Mod made = new Mod(old.id(), old.name(), old.description(), old.category(), old.cost(), old.icon(),
                Collections.unmodifiableList(settings(old.id())), old.restricted(), old.page());
        List<Mod> list = new ArrayList<>(all);
        list.replaceAll(m -> m == old ? made : m);
        all = Collections.unmodifiableList(list);
        byId.put(made.id(), made);
        lastKey = null;
    }

    public static List<Category> categories() {
        ensure();
        List<Category> out = new ArrayList<>();
        if (!all.isEmpty()) out.add(ALL);
        for (Category c : ORDER) for (Mod m : all) if (m.category() == c) { out.add(c); break; }
        return out;
    }

    public static List<Mod> all() { ensure(); return all; }

    public static Mod byId(String id) { ensure(); return byId.get(id); }

    /**
     * Favourites as they were when the list was last made anew (menu opened, tab or category changed): they come first.
     * Starring a card does not move it at once, so nothing jumps away under the mouse.
     */
    private static Set<String> firstIds = Set.of();
    private static long firstOpenedAt, firstChangedAt;

    private static void favouritesFirst(List<Mod> list) {
        if (!firstIds.isEmpty()) list.sort(Comparator.comparing((Mod m) -> !firstIds.contains(m.id())));
    }

    private static void readFavourites() {
        if (firstOpenedAt == DeckState.openedAtMs && firstChangedAt == DeckState.changedAtMs) return;
        firstOpenedAt = DeckState.openedAtMs;
        firstChangedAt = DeckState.changedAtMs;
        Set<String> now = new java.util.HashSet<>();
        for (Mod m : all) if (favourite(m.id())) now.add(m.id());
        if (now.equals(firstIds)) return;
        firstIds = now;
        lastKey = null;
    }

    public static boolean favourite(String id) { return state(id).favorite(); }

    /** The star on a card: the same mark, saved the same way, as on the classic Modules page. */
    public static void toggleFavourite(Mod m) {
        if (KrovexClientMod.moduleStateStore() == null) return;
        ModuleState s = state(m.id());
        s.setFavorite(!s.favorite());
        saveModules();
        com.krovex.client.gui.kx.Kx.toast(m.name() + (s.favorite() ? " added to favourites" : " removed from favourites"));
    }

    private static String lastKey;
    private static List<Mod> lastVisible = List.of();

    /** By {@link DeckState#category}, or by {@link DeckState#query} across all categories plus matching Krovex pages. */
    public static List<Mod> visible() {
        ensure();
        flushIfIdle();
        readFavourites();
        List<Category> cats = categories();
        boolean known = false;
        for (Category c : cats) if (c.key().equals(DeckState.category)) known = true;
        if (!known && !cats.isEmpty()) DeckState.category = cats.get(0).key();
        String key = DeckState.searching() ? "q:" + DeckState.query.trim().toLowerCase(Locale.ROOT) : "c:" + DeckState.category;
        if (key.equals(lastKey)) return lastVisible;
        List<Mod> out = new ArrayList<>();
        if (DeckState.searching()) {
            String q = DeckState.query.trim().toLowerCase(Locale.ROOT);
            List<Mod> bySetting = new ArrayList<>();
            for (Mod m : all) {
                if ((m.name() + " " + m.description()).toLowerCase(Locale.ROOT).contains(q)) { out.add(m); continue; }
                // also find a module by one of its settings (or a choice inside one): the card says which setting matched
                String found = settingMatch(m, q);
                if (found == null && StormWeather.ID.equals(m.id())) found = settingMatch(new Mod(m.id(), m.name(), "", m.category(), m.cost(), m.icon(), settings(m.id(), true), m.restricted(), m.page()), q);
                if (found != null) bySetting.add(new Mod(m.id(), m.name(), found, m.category(), m.cost(), m.icon(), m.settings(), m.restricted(), m.page()));
            }
            favouritesFirst(out);
            favouritesFirst(bySetting);
            out.addAll(bySetting);   // name matches first, then setting matches
            for (Mod p : searchPages()) {
                Mod hit = pageMatch(p, q);
                if (hit != null) out.add(hit);
            }
        } else {
            if (ALL.key().equals(DeckState.category)) out.addAll(all);
            else for (Mod m : all) if (m.category().key().equals(DeckState.category)) out.add(m);
            favouritesFirst(out);
        }
        lastKey = key;
        lastVisible = Collections.unmodifiableList(out);
        return lastVisible;
    }

    /**
     * A page card matches on its title, page id or subtitle; failing that, on one of its aliases. An alias hit says which
     * row matched, and for Settings opens the category that holds the row.
     */
    private static Mod pageMatch(Mod p, String q) {
        if (has(p.name(), q) || has(p.page(), q) || has(p.description(), q)) {
            return p;
        }

        List<String> aliases = ALIASES.getOrDefault(p.page(), List.of());
        String alias = aliases.stream().filter(a -> has(a, q)).findFirst()
            .orElseGet(() -> aliases.stream().filter(a -> has(ROW_WORDS.get(a), q)).findFirst().orElse(null));
        if (alias == null) {
            return null;
        }

        String tab = settingsTabOf(p.page(), alias);
        String page = tab == null ? p.page() : p.page() + SUB_PAGE + tab;
        String where = tab == null ? alias : tab + " > " + alias;
        return new Mod(p.id(), p.name(), "Setting: " + where, p.category(), p.cost(), p.icon(), p.settings(), p.restricted(), page);
    }

    static String settingsTabOf(String page, String row) {
        if ("Settings".equals(page)) {
            for (String tab : SETTINGS_TABS) {
                if (SETTINGS_ROWS.getOrDefault(tab, List.of()).contains(row)) {
                    return tab;
                }
            }
        }

        return null;
    }

    private static boolean has(String text, String q) {
        return text != null && text.toLowerCase(Locale.ROOT).contains(q);
    }

    /** "Setting: Opacity" / "Setting: Style (Corners)" when a setting label or a choice option contains q, else null. */
    private static String settingMatch(Mod m, String q) {
        if (m.settings() == null) return null;
        for (Setting st : m.settings()) {
            String label = switch (st) {
                case Slider sl -> sl.label();
                case Bool b -> b.label();
                case Choice c -> c.label();
                case Colour c -> c.label();
                case Picker pk -> pk.label();
                case Action ac -> ac.label();
            };
            if (label != null && label.toLowerCase(Locale.ROOT).contains(q)) return "Setting: " + label;
            if (st instanceof Choice c) for (String o : c.options())
                if (o != null && o.toLowerCase(Locale.ROOT).contains(q)) return "Setting: " + label + " (" + o + ")";
        }
        return null;
    }

    // ------------------------------------------------------------------ pages (More tab)

    /** The change log card. */
    static final String NEWS = "What's new";
    /** Cards on the More grid, grouped: looks, then input and people, then files and tools, then help. */
    private static final List<String> MORE = List.of(
        "Sky", "Color Grading", "Shaders", "Music", "Keybinds", "Friends", "Profiles", "Screenshots", "Pack Maker", "Mods", NEWS, "Contact", "About"
    );
    /** Pages that have a top tab, offered as search results next to the More cards. */
    private static final List<String> TAB_PAGES = List.of("Home", "Cosmetics", "Theme", "HUD Editor", "Settings", "Profile");
    /** Display titles for page ids whose id reads badly as a label. Page ids themselves are cross-class keys and never change. */
    private static final Map<String, String> PAGE_TITLES = Map.of(
        "HUD Editor", "HUD editor", "Profiles", "Configs", "Mods", "Mod Menu", "Pack Maker", "Pack maker"
    );
    /** Settings page categories (KxMenuScreen.settingsTab values), in the order the page shows them. */
    private static final List<String> SETTINGS_TABS = List.of("General", "Menu", "Pause", "Privacy", "Notifications", "Accessibility");
    /** Settings page rows by the category that holds them. Search lists these so every row can be found. */
    private static final Map<String, List<String>> SETTINGS_ROWS = Map.ofEntries(
        Map.entry(
            "General",
            List.of("Menu key", "Quick popup", "Krovex screens", "Custom menu", "Custom chat", "Play launch intro", "Loading screen", "Click sounds", "Auto-update", "Reset everything")
        ),
        Map.entry("Menu", List.of("Menu style", "Theme", "Sidebar", "Accent", "Menu colour", "Strong glass", "Classic menu opacity")),
        Map.entry("Pause", List.of("Pause screen", "Pause menu", "Media card", "Performance card", "Player card")),
        Map.entry("Privacy", List.of("Krovex friends", "Appear offline", "Show my server to friends", "Friends can walk in", "Share my cosmetics", "Take friend requests", "Take message requests", "Blocked players", "Delete my Krovex data")),
        Map.entry("Notifications", List.of("Friend comes online or writes", "Friend messages in chat", "Friend requests", "Message requests")),
        Map.entry("Accessibility", List.of("Menu size", "Larger text", "High contrast", "Adaptive HUD text", "Colour-blind", "Reduce animations", "No flashing", "Reduce blur"))
    );
    /** More words that find a row of {@link #SETTINGS_ROWS}, looked at after the names of all rows. */
    static final Map<String, String> ROW_WORDS = Map.of("Loading screen",
        "intro startup splash animation film blocks old " + String.join(" ", com.krovex.client.gui.kx.screens.intro.IntroStyle.LABELS).toLowerCase(Locale.ROOT),
        "Appear offline", "privacy invisible hide online status", "Blocked players", "privacy block unblock ban", "Delete my Krovex data", "privacy erase remove account forget",
        "Friend comes online or writes", "notifications toast card", "Friends can walk in", "lobby together visit invite open privacy");
    /** Extra search words per page id, beyond the page's title, id and subtitle. */
    static final Map<String, List<String>> ALIASES = Map.ofEntries(
        Map.entry("Cosmetics", List.of("Krovex Capes", "Capes")),
        Map.entry("Friends", List.of("Party", "Party sky", "Lobby together", "Block a player")),
        Map.entry(NEWS, List.of("Changelog", "Updates")),
        Map.entry("Mods", List.of("Installed mods", "Mods folder", "Mod settings")),
        Map.entry("Profiles", List.of("HUD profiles", "Share code", "Import", "Backup file")),
        Map.entry("Settings", SETTINGS_TABS.stream().flatMap(tab -> SETTINGS_ROWS.getOrDefault(tab, List.of()).stream()).toList())
    );
    /**
     * Separates a page id from a sub-page in {@link Mod#page()} values, e.g. "Settings/Pause" opens Settings on its Pause category.
     * Page ids never contain it.
     */
    static final char SUB_PAGE = '/';
    private static List<Mod> more, searchPages;

    private static Mod pageCard(String name) {
        return new Mod("page:" + name, pageTitle(name), KxMenuScreen.SUBTITLES.getOrDefault(name, ""), PAGES, null, DeckIcons.page(name),
                List.of(), false, name);
    }

    /** The More tab's cards. */
    public static List<Mod> morePages() {
        if (more == null) {
            List<Mod> l = new ArrayList<>();
            for (String n : MORE) if (!n.equals("Pack Maker") || KxMenuScreen.PACK_MAKER_VISIBLE) l.add(pageCard(n));
            more = Collections.unmodifiableList(l);
        }
        return more;
    }

    static List<Mod> searchPages() {
        if (searchPages == null) {
            List<Mod> l = new ArrayList<>();
            for (String n : TAB_PAGES) l.add(pageCard(n));
            l.addAll(morePages());
            searchPages = Collections.unmodifiableList(l);
        }
        return searchPages;
    }

    // ------------------------------------------------------------------ switches

    private static ModuleState state(String id) {
        var store = KrovexClientMod.moduleStateStore();
        return store == null ? new ModuleState(id) : store.stateFor(id);
    }

    public static boolean enabled(String id) { flushIfIdle(); return state(id).switchedOn(); }

    public static void setEnabled(String id, boolean on) {
        if (KrovexClientMod.moduleStateStore() == null) return;
        Pages.setModule(id, on);
    }

    public static int enabledCount() {
        int n = 0;
        for (Mod m : all()) if (state(m.id()).switchedOn()) n++;
        return n;
    }

    // ------------------------------------------------------------------ keybinds

    public static boolean hasKey(String id) { return KxKeys.binding(id) != null; }

    /** Short key names of PROMPT 6.6; "Not set" when unbound. */
    public static String keyName(String id) {
        KeyBinding b = KxKeys.binding(id);
        if (b == null || b.isUnbound()) return "Not set";
        String tk = b.getBoundKeyTranslationKey();
        String k = tk.startsWith("key.keyboard.") ? tk.substring("key.keyboard.".length()) : null;
        if (k != null) {
            switch (k) {
                case "left.shift": return "L-Shift";
                case "right.shift": return "R-Shift";
                case "left.control": return "L-Ctrl";
                case "right.control": return "R-Ctrl";
                case "left.alt": return "L-Alt";
                case "right.alt": return "R-Alt";
                case "space": return "Space";
                case "tab": return "Tab";
                case "caps.lock": return "Caps";
                case "enter": return "Enter";
                case "page.up": return "PgUp";
                case "page.down": return "PgDn";
                case "up": return "Up";
                case "down": return "Down";
                case "left": return "Left";
                case "right": return "Right";
                default: break;
            }
            if (k.length() == 1 && Character.isLetterOrDigit(k.charAt(0))) return k.toUpperCase(Locale.ROOT);
            if (k.matches("f\\d{1,2}")) return k.toUpperCase(Locale.ROOT);
            if (k.matches("keypad\\.\\d")) return "Num " + k.substring(7);
        }
        return b.getBoundKeyLocalizedText().getString().toUpperCase(Locale.ROOT);
    }

    /**
     * Binds (glfwKey >= 0) or unbinds (-1) a module's toggle key. Binding goes through {@link KxBind}, exactly like the
     * classic page: with the Keybind Conflicts module on, a key that is already used asks first (Kx confirm window).
     */
    public static void bindKey(String id, int glfwKey) {
        KeyBinding b = KxKeys.binding(id);
        if (b == null) return;
        if (glfwKey < 0) {
            b.setBoundKey(InputUtil.UNKNOWN_KEY);
            KeyBinding.updateKeysByCode();
            MinecraftClient.getInstance().options.write();
            return;
        }
        Mod m = byId(id);
        KxBind.start(b, m == null ? id : m.name());
        KxBind.key(glfwKey);
    }

    // ------------------------------------------------------------------ profile + saving

    public static String profileName() {
        var p = KrovexClientMod.hudProfileStore();
        return p == null ? "PvP" : p.active().name();
    }

    private static boolean dirtyModules, dirtyHud;

    /** Slider writes save once the drag has ended (the classic page saves on release too). */
    private static void flushIfIdle() {
        if (DeckState.draggingId != null) return;
        if (dirtyModules) {
            dirtyModules = false;
            var s = KrovexClientMod.moduleStateStore();
            if (s != null) s.save();
        }
        if (dirtyHud) {
            dirtyHud = false;
            var h = KrovexClientMod.hudProfileStore();
            if (h != null) h.save();
        }
    }

    /** "Save config": writes every store the menu can change, now. */
    public static void saveAll() {
        dirtyModules = dirtyHud = false;
        run(() -> KrovexClientMod.moduleStateStore().save());
        run(() -> KrovexClientMod.hudProfileStore().save());
        run(() -> KxPrefs.get().save());
        run(() -> MinecraftClient.getInstance().options.write());
        run(() -> KrovexClientMod.skyPresetStore().save());
        run(() -> com.krovex.client.visuals.ColorGradeStore.get().save());
        run(() -> KrovexClientMod.musicPreferences().save(KrovexConfigPaths.musicPreferencesFile()));
        run(() -> KrovexClientMod.stylePreference().save(KrovexConfigPaths.stylePreferenceFile()));
        run(() -> KrovexClientMod.popupPreference().save(KrovexConfigPaths.popupPreferenceFile()));
        run(() -> KrovexClientMod.escapeMenuSettings().save(KrovexConfigPaths.escapeMenuSettingsFile()));
        run(com.krovex.client.gui.kx.KxProfiles::saveCurrent);
    }

    private static void run(Runnable r) {
        try { r.run(); } catch (RuntimeException ignored) { /* a store that is not loaded (null) or failed: skip it */ }
    }

    // ------------------------------------------------------------------ settings (from ModuleSpecs)

    private static boolean whole(double v) { return Math.abs(v - Math.rint(v)) < 1e-9; }

    /** Every control of the classic settings page, mapped onto the contract's setting types. */
    static List<Setting> settings(String id) { return settings(id, false); }

    /** {@code hidden} = also the ones that do not matter at the moment (for the search). */
    private static List<Setting> settings(String id, boolean hidden) {
        List<Setting> out = new ArrayList<>();
        for (ModuleSpecs.Control c : ModuleSpecs.controls(id, hidden)) {
            switch (c) {
                case ModuleSpecs.Slider sl -> out.add(new Slider(sl.label(), sl.min(), sl.max(), sl.step(), "",
                        whole(sl.step()) && whole(sl.min()),
                        () -> state(id).value(sl.key(), sl.def()),
                        v -> {
                            ModuleState s = state(id);
                            if (Math.abs(s.value(sl.key(), sl.def()) - v) <= 1e-6) return;
                            s.setValue(sl.key(), v);
                            // dragging the custom shape also picks it, so there is no extra step
                            if (id.equals(StretchedRes.ID) && sl.key().equals("custom")) s.setValue("shape", StretchedRes.CUSTOM);
                            dirtyModules = true;
                        },
                        sl.fmt()));
                case ModuleSpecs.Setting st when st.onOff() -> out.add(new Bool(st.label(),
                        () -> state(id).setting(st.def()) == 1,
                        on -> { state(id).setSetting(on ? 1 : 0); saveModules(); }));
                case ModuleSpecs.Setting st -> out.add(new Slider(st.label(), st.min(), st.max(), st.step(), "", true,
                        () -> state(id).setting(st.def()),
                        v -> {
                            ModuleState s = state(id);
                            int n = (int) Math.round(v);
                            if (n != s.setting(st.def())) { s.setSetting(n); dirtyModules = true; }
                        },
                        v -> Integer.toString((int) Math.round(v))));
                case ModuleSpecs.Scale sc -> out.add(new Slider("Scale", 50, 300, 5, "%", true,
                        () -> {
                            var p = KrovexClientMod.hudProfileStore();
                            return p == null ? 100 : Math.round(p.active().layoutFor(id).scale() * 100);
                        },
                        v -> {
                            var p = KrovexClientMod.hudProfileStore();
                            if (p == null) return;
                            var layout = p.active().layoutFor(id);
                            int pct = (int) Math.round(v);
                            if (pct != Math.round(layout.scale() * 100)) { layout.setScale(pct / 100f); dirtyHud = true; }
                        },
                        v -> Math.round(v) + "%"));
                case ModuleSpecs.Opacity o -> out.add(new Slider("Opacity", 0, 100, 1, "%", true,
                        () -> state(id).backgroundOpacity(),
                        v -> {
                            ModuleState s = state(id);
                            int n = (int) Math.round(v);
                            if (n != s.backgroundOpacity()) { s.setBackgroundOpacity(n); dirtyModules = true; }
                        },
                        v -> Math.round(v) + "%"));
                case ModuleSpecs.Flag f -> out.add(new Bool(f.label(),
                        () -> state(id).flag(f.key(), f.def()),
                        on -> { state(id).setFlag(f.key(), on); saveModules(); }));
                case ModuleSpecs.Choice ch -> out.add(choice(id, ch.label(), ch.key(), ch.options()));
                case ModuleSpecs.Pick pk -> {
                    if (isCrosshair(id) && pk.options() == shapeOptions(id)) out.add(shapes(id, pk.key()));
                    else out.add(choice(id, pk.label(), pk.key(), pk.options(), pk.def()));
                }
                case ModuleSpecs.Buttons b -> {
                    if (isCrosshair(id)) break;                 // drawing has its own cells at the end of the card
                    for (int i = 0; i < b.labels().length; i++) out.add(new Action(b.labels()[i], verb(b.labels()[i]), b.actions()[i]));
                }
                // no card-sized equivalent: the classic settings page shows the list of shared keys
                case ModuleSpecs.Conflicts cf -> { }
                // the waypoint list (rename, colour, delete) is the Waypoints menu, already an Action ("Open waypoints menu")
                case ModuleSpecs.WaypointList wl -> { }
                // the picker is always in the card (the card list is built once); picking a colour also switches the
                // module's colour to "Custom", so there is no extra step
                case ModuleSpecs.CustomColour cc -> out.add(new Picker(cc.label() == null ? "Custom colour" : cc.label(),
                        () -> (int) Math.round(state(id).value(cc.key(), cc.def())) & 0xFFFFFF,
                        rgb -> {
                            state(id).setValue(cc.key(), rgb & 0xFFFFFF);
                            if (cc.whenIndex() > 0) state(id).setValue(cc.whenKey(), cc.whenIndex());
                        },
                        DeckModules::saveModules));
            }
        }
        if (ModuleSpecs.HUD.contains(id)) out.add(new Action("Position on screen", "Move on HUD", () -> DeckState.openPage.accept("HUD Editor")));
        // Crosshairs: your own drawing is its own thing, not one of the shapes, and there is no second settings page
        if (isCrosshair(id)) {
            String key = shapeKey(id);
            int drawn = drawnIndex(id);
            out.add(new Bool("Use my drawing",
                    () -> (int) Math.round(state(id).value(key, 0)) == drawn,
                    on -> {
                        ModuleState s = state(id);
                        if (on) s.setValue("lastshape", s.value(key, 0));
                        double before = s.value("lastshape", 0);
                        s.setValue(key, on ? drawn : before == drawn ? 0 : before);
                        saveModules();
                    }));
            out.add(new Action("Draw your own", "Draw", () -> {
                var mc = MinecraftClient.getInstance();
                mc.setScreen(new com.krovex.client.gui.kx.screens.KxCrosshairEditor(mc.currentScreen, id));
            }));
        }
        // no second settings page: the card holds every control, the live preview sits beside it
        out.add(new Action("Reset settings", "Reset", () -> reset(id)));
        return out;
    }

    static boolean isCrosshair(String id) {
        return com.krovex.client.features.Crosshair.ID.equals(id) || com.krovex.client.features.Crosshair.INDICATOR.equals(id);
    }

    private static String shapeKey(String id) { return com.krovex.client.features.Crosshair.ID.equals(id) ? "style" : "shape"; }

    private static String[] shapeOptions(String id) {
        return com.krovex.client.features.Crosshair.ID.equals(id)
                ? com.krovex.client.features.Crosshair.STYLES : com.krovex.client.features.Crosshair.IND_SHAPES;
    }

    private static int drawnIndex(String id) { return java.util.Arrays.asList(shapeOptions(id)).indexOf("Drawn"); }

    /** The ready-made shapes only; none is lit while your drawing is in use. */
    private static Choice shapes(String id, String key) {
        String[] all = shapeOptions(id);
        int drawn = drawnIndex(id);
        String[] shown = new String[all.length - 1];
        for (int i = 0, j = 0; i < all.length; i++) if (i != drawn) shown[j++] = all[i];
        return new Choice("Shape", shown,
                () -> {
                    int v = (int) Math.round(state(id).value(key, 0));
                    return v == drawn ? -1 : v > drawn ? v - 1 : v;
                },
                i -> { state(id).setValue(key, i >= drawn ? i + 1 : i); saveModules(); });
    }

    private static void reset(String id) {
        var d = com.krovex.client.modules.ModuleRegistry.byId(id);
        if (d == null) return;
        com.krovex.client.gui.kx.Kx.confirmReset(d.displayName() + " goes back to its default settings and keybind.", () -> {
            ModuleSpecs.reset(d);
            KeyBinding binding = KxKeys.binding(id);
            if (binding != null) KxBind.reset(binding);
        });
    }

    private static Choice choice(String id, String label, String key, String[] options) { return choice(id, label, key, options, 0); }

    private static Choice choice(String id, String label, String key, String[] options, int def) {
        return new Choice(label, options,
                () -> (int) Math.round(state(id).value(key, def)),
                i -> { state(id).setValue(key, i); saveModules(); });
    }

    private static void saveModules() {
        var s = KrovexClientMod.moduleStateStore();
        if (s != null) s.save();
    }

    /** Short button text for an Action (the cell's label keeps the classic page's full text). */
    private static String verb(String label) {
        String l = label.toLowerCase(Locale.ROOT);
        if (l.startsWith("open")) return "Open";
        if (l.startsWith("preview")) return "Preview";
        if (l.startsWith("test")) return "Test";
        if (l.startsWith("draw")) return "Draw";
        if (l.startsWith("choose")) return "Choose";
        if (l.startsWith("add")) return "Add";
        if (l.startsWith("delete")) return "Delete";
        return "Run";
    }
}
