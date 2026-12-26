package com.krovex.client.gui.kx.screens.title;

import com.krovex.client.gui.kx.KxPrefs;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Random;

/**
 * What the Scene title screen shows, read from {@link KxPrefs} (sceneLand, sceneTrees, ...). The id strings are the
 * values saved in ui-settings.json and share codes, so never rename one; the labels are what the editor shows.
 * There are two styles, and each remembers its own picks: "photo" ({@link ScenePhoto}, real screenshots: three lands, one
 * of four tree kinds) and "world" ({@link SceneWorld}, the built block world: every land, any mix of tree kinds, extras).
 * Time and weather are shared. While there are no screenshots at all ({@link ScenePhoto#any}) the editor only offers the
 * block world. {@link #terrainKey()} changes only when the landscape itself must be built again (another time or weather only takes a
 * new picture of it; clouds are drawn live).
 */
public record SceneSpec(String land, List<String> trees, int amount, String time, String weather,
                        boolean clouds, boolean water, boolean puddles, boolean flowers, boolean fireflies, int seed) {

    /** The two styles (KxPrefs.sceneStyle; "" there = not chosen yet, see {@link #style}). */
    public static final String PHOTO = "photo", WORLD = "world";
    public static final String[] STYLES = {PHOTO, WORLD}, STYLE_LABELS = {"Screenshot", "Block world"};

    /** Everything the block world can build. SceneWorld uses a tree kind's place in TREES, so keep the order. */
    public static final String[] LANDS = {"hills", "plains", "mountains", "beach", "snowy", "desert", "island", "lagoon", "badlands", "swamp"};
    public static final String[] LAND_LABELS = {"Hills", "Plains", "Mountains", "Beach", "Snowy", "Desert", "Floating islands", "Lagoon", "Badlands", "Swamp"};
    public static final String[] TREES = {"oak", "birch", "spruce", "cherry", "jungle", "acacia", "dark_oak", "pale_oak"};
    public static final String[] TREE_LABELS = {"Oak", "Birch", "Spruce", "Cherry", "Jungle", "Acacia", "Dark oak", "Pale oak"};
    /** Leaf colour of each tree kind, in the order of TREES. */
    private static final int[] TREE_COLOURS = {0xFF5AAD2F, 0xFF80A755, 0xFF3F7A52, 0xFFF2A7C8, 0xFF34B80F, 0xFFA3A02C, 0xFF3D7A22, 0xFFB9BFAE};
    /** What there are screenshots of (the labels are looked up in the lists above). */
    public static final String[] PHOTO_LANDS = {"plains", "hills", "mountains"};
    public static final String[] PHOTO_TREES = {"cherry", "spruce", "oak", "pale_oak"};
    public static final String[] AMOUNT_LABELS = {"None", "Few", "Many"};
    public static final String[] TIMES = {"sunrise", "day", "sunset", "night", "cycle"};
    public static final String[] TIME_LABELS = {"Sunrise", "Day", "Sunset", "Night", "Cycle"};
    public static final String[] WEATHERS = {"clear", "rain", "snow"};
    public static final String[] WEATHER_LABELS = {"Clear", "Rain", "Snow"};

    /** The look new installs get, in the Screenshot style (and Reset goes back to). The field defaults in KxPrefs say the same. */
    public static final SceneSpec DEFAULT = new SceneSpec("hills", List.of("cherry"), 2, "day", "clear", true, true, false, true, true, 52);

    public static boolean validStyle(String s) { return index(STYLES, s) >= 0; }
    public static boolean validLand(String s) { return index(LANDS, s) >= 0; }
    public static boolean validTime(String s) { return index(TIMES, s) >= 0; }
    public static boolean validWeather(String s) { return index(WEATHERS, s) >= 0; }

    public static int index(String[] list, String s) {
        for (int i = 0; i < list.length; i++) if (list[i].equals(s)) return i;
        return -1;
    }

    /** Keeps only known tree ids, in the editor's order, without repeats ("" = no kinds picked). */
    public static String cleanTrees(String s) {
        List<String> out = new ArrayList<>();
        for (String t : TREES) for (String part : (s == null ? "" : s).toLowerCase(Locale.ROOT).split(",")) if (part.trim().equals(t)) { out.add(t); break; }
        return String.join(",", out);
    }

    public static String landLabel(String land) { return LAND_LABELS[Math.max(0, index(LANDS, land))]; }
    public static String treeLabel(String tree) { return TREE_LABELS[Math.max(0, index(TREES, tree))]; }
    public static int treeColour(String tree) { return TREE_COLOURS[Math.max(0, index(TREES, tree))]; }

    private static List<String> treeList(String saved) {
        String clean = cleanTrees(saved);
        return clean.isEmpty() ? List.of() : List.of(clean.split(","));
    }

    /**
     * The style in use. Not chosen yet (an older file or share code): Block world when the saved land or a saved tree kind
     * has no screenshots, so nobody's scene changes, else Screenshot.
     */
    public static String style(KxPrefs p) {
        if (validStyle(p.sceneStyle)) return p.sceneStyle;
        if (validLand(p.sceneLand) && index(PHOTO_LANDS, p.sceneLand) < 0) return WORLD;
        for (String t : treeList(p.sceneTrees)) if (index(PHOTO_TREES, t) < 0) return WORLD;
        return PHOTO;
    }

    /** True while the Screenshot style is in use. */
    public static boolean photoStyle() { return PHOTO.equals(style(KxPrefs.get())); }

    /** The one tree kind a screenshot shows. */
    public String tree() { return trees.isEmpty() ? DEFAULT.trees.getFirst() : trees.getFirst(); }

    /** The current settings, as the style in use shows them. */
    public static SceneSpec current() { return of(KxPrefs.get()); }

    static SceneSpec of(KxPrefs p) {
        String time = validTime(p.sceneTime) ? p.sceneTime : DEFAULT.time, weather = validWeather(p.sceneWeather) ? p.sceneWeather : DEFAULT.weather;
        if (PHOTO.equals(style(p))) {
            // nothing picked in this style yet: the block world's land and tree kind where there are screenshots of them
            String land = index(PHOTO_LANDS, p.scenePhotoLand) >= 0 ? p.scenePhotoLand : index(PHOTO_LANDS, p.sceneLand) >= 0 ? p.sceneLand : DEFAULT.land;
            String tree = DEFAULT.trees.getFirst();
            if (index(PHOTO_TREES, p.scenePhotoTree) >= 0) tree = p.scenePhotoTree;
            else for (String t : treeList(p.sceneTrees)) if (index(PHOTO_TREES, t) >= 0) { tree = t; break; }
            return new SceneSpec(land, List.of(tree), DEFAULT.amount, time, weather, p.sceneClouds, p.sceneWater, p.scenePuddles, p.sceneFlowers, p.sceneFireflies, DEFAULT.seed);   // the switches count for the block world that stands in for a missing picture
        }
        return new SceneSpec(validLand(p.sceneLand) ? p.sceneLand : DEFAULT.land, treeList(p.sceneTrees), Math.clamp(p.sceneTreeAmount, 0, 2), time, weather,
                p.sceneClouds, p.sceneWater, p.scenePuddles, p.sceneFlowers, p.sceneFireflies, p.sceneSeed);
    }

    /** Everything the built landscape depends on (snow weather whitens the ground, so it counts). */
    public String terrainKey() {
        return land + "|" + String.join(",", trees) + "|" + amount + "|" + water + "|" + puddles + "|" + flowers + "|" + fireflies + "|" + seed
                + "|" + "snow".equals(weather);
    }

    /** No tree kinds picked or amount None. */
    public boolean noTrees() { return amount == 0 || trees.isEmpty(); }

    /** Puts {@code s} into {@code p} as the picks of {@code style}; the other style keeps its own land and trees. */
    static void put(KxPrefs p, SceneSpec s, String style) {
        p.sceneStyle = style;
        p.sceneTime = s.time;
        p.sceneWeather = s.weather;
        if (PHOTO.equals(style)) {
            p.scenePhotoLand = s.land;
            p.scenePhotoTree = s.tree();
            return;
        }
        p.sceneLand = s.land;
        p.sceneTrees = String.join(",", s.trees);
        p.sceneTreeAmount = s.amount;
        p.sceneClouds = s.clouds;
        p.sceneWater = s.water;
        p.scenePuddles = s.puddles;
        p.sceneFlowers = s.flowers;
        p.sceneFireflies = s.fireflies;
        p.sceneSeed = s.seed;
    }

    /** Back to what a new install shows (the editor's Reset): the picks of both styles, and the Screenshot style. */
    static void reset(KxPrefs p) {
        put(p, DEFAULT, WORLD);
        put(p, DEFAULT, PHOTO);
        p.sceneRain = p.sceneSnow = 1;
    }

    /** A random scene in {@code style} (the editor's Randomize). Screenshot: any of its lands and tree kinds. */
    public static SceneSpec random(Random r, String style) {
        if (!PHOTO.equals(style)) return randomWorld(r);
        int w = r.nextInt(10);
        return new SceneSpec(PHOTO_LANDS[r.nextInt(PHOTO_LANDS.length)], List.of(PHOTO_TREES[r.nextInt(PHOTO_TREES.length)]), DEFAULT.amount,
                TIMES[r.nextInt(4)], w < 7 ? "clear" : w < 9 ? "rain" : "snow", true, true, false, true, true, DEFAULT.seed);
    }

    /** A random block world: any land, one to three tree kinds, a fixed time, mostly clear weather. */
    private static SceneSpec randomWorld(Random r) {
        String land = LANDS[r.nextInt(LANDS.length)];
        List<String> pool = new ArrayList<>(List.of(TREES));
        java.util.Collections.shuffle(pool, r);
        int n = 1 + r.nextInt(3);
        List<String> trees = List.of(cleanTrees(String.join(",", pool.subList(0, n))).split(","));
        String time = TIMES[r.nextInt(4)];
        int w = r.nextInt(10);
        String weather = w < 7 ? "clear" : w < 9 ? "rain" : "snow";
        if ("desert".equals(land) && "snow".equals(weather)) weather = "clear";
        return new SceneSpec(land, trees, 1 + r.nextInt(2), time, weather, true, r.nextInt(3) > 0, r.nextInt(5) < ("rain".equals(weather) ? 4 : 1), r.nextBoolean() || "plains".equals(land),
                true, r.nextInt(1_000_000));
    }
}
