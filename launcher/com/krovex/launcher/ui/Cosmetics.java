package com.krovex.launcher.ui;

import com.krovex.theme.json.Json;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;

/**
 * The Krovex cosmetics you wear, shared with the game through {@code <krovex home>/cosmetics.json} (whoever changed it
 * last wins; the game looks at it every few seconds and when it starts). It holds only names of cosmetics, nothing of an
 * account. Until that file exists, what the instance you played last wears is shown.
 */
final class Cosmetics {
    static final String[] CAPE_NAMES = {"Krovex Purple", "Theme colour", "Midnight", "Aurora", "Ember", "Monochrome",
            "Sunset", "Ocean", "Forest", "Galaxy", "Stripes", "Gold", "Custom colour",
            "Nightfall", "Sakura", "Obsidian", "Arctic", "Neon", "Royal",
            "Starfall", "Flow", "Pulse", "Plasma", "Lava Lamp", "Voltage", "Fire Cape", "Cat Cape"};
    /** Same order as the lists in {@link OutfitArt}; index 0 = none. */
    static final String[] WING_NAMES = {"None", "Angel", "Dragon", "Theme colour", "Butterfly"};
    static final String[] HAT_NAMES = {"None", "Top hat", "Crown", "Bandana", "Halo"};
    static final String[] PET_NAMES = {"None", "Slime", "Cat", "Bird", "Ghost", "Robot", "Mini K", "Dragon", "Bee", "Fox", "Penguin", "Duck"};
    /** Like Outfits.TRAIL_KEYS in the mod: only to read an instance's own settings, trails have no card here. */
    private static final String[] TRAIL_KEYS = {"none", "sparks", "hearts", "flames", "notes", "stars", "snow", "bubbles", "petals", "sparkle", "smoke"};
    private static final int CUSTOM = 12, SKY_CAPE = 25, SKY_WINGS = 5, DEFAULT_SKY = 2, DEFAULT_COLOUR = 0x8A4FFF;

    /**
     * What is worn, by the game's names; null = nothing of that kind. The cape as the game shares it ("purple",
     * "custom-rrggbb", "sky-galaxy"), wings "sky" show {@code sky}. A name this launcher does not know is kept as it is.
     */
    record Look(String cape, String wings, String hat, String pet, String trail, String sky) {
        static final Look NONE = new Look(null, null, null, null, null, SkyArt.kind(DEFAULT_SKY));

        Look cape(String k) { return new Look(k, wings, hat, pet, trail, sky); }
        Look wings(String k) { return new Look(cape, k, hat, pet, trail, sky); }
        Look hat(String k) { return new Look(cape, wings, k, pet, trail, sky); }
        Look pet(String k) { return new Look(cape, wings, hat, k, trail, sky); }

        /** The same as the turning figures draw it. */
        LauncherFriends.Outfit outfit() { return new LauncherFriends.Outfit(cape, "sky".equals(wings) ? "sky-" + sky : wings, hat, pet, trail); }

        void write(Map<String, Object> m) {
            m.put("cape", cape);
            m.put("wings", wings);
            m.put("hat", hat);
            m.put("pet", pet);
            m.put("trail", trail);
            m.put("sky", sky);
        }

        /** Reads what {@link #write} wrote; what is missing or not a name stays as in {@code old}. */
        static Look read(Map<?, ?> m, Look old) {
            String sky = name(m, "sky", old.sky), cape = name(m, "cape", old.cape), wings = name(m, "wings", old.wings);
            if (sky == null || SkyArt.of("sky-" + sky) < 0) sky = old.sky;
            if ("sky".equals(cape)) cape = "sky-" + sky;
            if (SkyArt.of(wings) >= 0) { sky = wings.substring(4); wings = "sky"; }
            return new Look(cape, wings, name(m, "hat", old.hat), name(m, "pet", old.pet), name(m, "trail", old.trail), sky);
        }

        private static String name(Map<?, ?> m, String key, String old) {
            if (!m.containsKey(key)) return old;
            Object o = m.get(key);
            if (o == null || "none".equals(o)) return null;
            return o instanceof String s && s.matches("[a-z0-9_-]{1,40}") ? s : old;
        }
    }

    private final Path home, file;
    private Look look = Look.NONE;
    private int colour = DEFAULT_COLOUR;
    private long changed, seen = -1;

    Cosmetics(Path home) {
        this.home = home;
        file = home.resolve("cosmetics.json");
        reread();
    }

    Look look() { return look; }

    /** Your colour of the "Custom colour" cape, 0xRRGGBB. */
    int colour() { return colour; }

    /** What the game wrote since the last look; true when something else is worn now. */
    boolean reread() {
        Look before = look;
        int was = colour;
        try {
            if (!Files.isRegularFile(file)) {
                fromInstance();
            } else {
                long t = Files.getLastModifiedTime(file).toMillis();
                if (t == seen) return false;
                if (seen < 0) fromInstance();                        // for the colour of the custom cape, which the file only has while it is worn
                Map<String, Object> m = Json.parseObject(Files.readString(file, StandardCharsets.UTF_8));
                look = Look.read(m, look);
                if (m.get("changed") instanceof Number n) changed = n.longValue();
                seen = t;
            }
        } catch (IOException | RuntimeException ignored) {
            // being written or not readable just now: what is known stays, the next look tries again
        }
        if (look.cape != null && look.cape.matches("custom-[0-9a-f]{6}")) colour = Integer.parseInt(look.cape.substring(7), 16);
        return colour != was || !look.equals(before);
    }

    /** Changes what is worn and writes it for the game. */
    void wear(UnaryOperator<Look> change) throws SkinService.Problem {
        reread();
        Look next = change.apply(look);
        long now = Math.max(System.currentTimeMillis(), changed + 1);
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("v", 1L);
        m.put("changed", now);
        m.put("by", "launcher");
        next.write(m);
        Path part = file.resolveSibling("cosmetics.json.part");
        try {
            Files.createDirectories(home);
            Files.writeString(part, Json.write(m, true), StandardCharsets.UTF_8);
            try { Files.move(part, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE); }
            catch (AtomicMoveNotSupportedException e) { Files.move(part, file, StandardCopyOption.REPLACE_EXISTING); }
            seen = Files.getLastModifiedTime(file).toMillis();
        } catch (IOException e) {
            throw new SkinService.Problem("This could not be saved. Try again.");
        }
        look = next;
        changed = now;
    }

    // ------------------------------------------------------------------ before the shared file exists

    /** The "capes" settings of the instance played last (only read). */
    private void fromInstance() {
        try {
            Path list = home.resolve("installations.json"), dir = null;
            if (!Files.isRegularFile(list) || !(Json.parse(Files.readString(list, StandardCharsets.UTF_8)) instanceof List<?> all)) return;
            long last = 0;
            for (Object o : all)
                if (o instanceof Map<?, ?> m && m.get("gameDirectory") instanceof String d && m.get("lastPlayedEpochMs") instanceof Number n && n.longValue() > last) {
                    Path modules = Path.of(d).resolve("config").resolve("krovex-client").resolve("modules.json");
                    if (Files.isRegularFile(modules)) { last = n.longValue(); dir = modules; }
                }
            if (dir == null || !(Json.parseObject(Files.readString(dir, StandardCharsets.UTF_8)).get("modules") instanceof List<?> modules)) return;
            for (Object o : modules) {
                if (!(o instanceof Map<?, ?> m) || !"capes".equals(m.get("moduleId"))) continue;
                Map<?, ?> v = m.get("values") instanceof Map<?, ?> x ? x : Map.of();
                colour = number(v, "capecolour", DEFAULT_COLOUR) & 0xFFFFFF;
                String sky = SkyArt.kind(number(v, "sky", DEFAULT_SKY));
                int cape = number(v, "cape", 0), wings = number(v, "wings", 0);
                String c = Boolean.FALSE.equals(m.get("enabled")) ? null : cape == CUSTOM ? custom(colour) : cape == SKY_CAPE ? "sky-" + sky : key(OutfitArt.CAPE_KEYS, cape > SKY_CAPE ? cape - 1 : cape);
                look = new Look(c, wings == SKY_WINGS ? "sky" : key(OutfitArt.WING_KEYS, wings), key(OutfitArt.HAT_KEYS, number(v, "hat", 0)),
                        key(OutfitArt.PET_KEYS, number(v, "pet", 0)), key(TRAIL_KEYS, number(v, "trail", 0)), sky);
            }
        } catch (IOException | RuntimeException ignored) {
            // nothing to show then
        }
    }

    private static int number(Map<?, ?> m, String key, int none) { return m.get(key) instanceof Number n ? (int) Math.round(n.doubleValue()) : none; }

    private static String key(String[] keys, int i) { return i < 0 || i >= keys.length || "none".equals(keys[i]) ? null : keys[i]; }

    static String custom(int rgb) { return String.format("custom-%06x", rgb & 0xFFFFFF); }

    // ------------------------------------------------------------------ names and pictures

    static String capeName(String key) {
        if (key == null) return "None";
        if (SkyArt.of(key) >= 0) return "Sky: " + SkyArt.name(SkyArt.of(key));
        int i = key.startsWith("custom-") ? CUSTOM : OutfitArt.index(OutfitArt.CAPE_KEYS, key);
        return i < 0 ? "Krovex cape" : CAPE_NAMES[i];
    }

    /** The cape's sheet as a picture; null for a name this launcher does not know. */
    static BufferedImage cape(String key) {
        int sky = SkyArt.of(key);
        int[] p = sky >= 0 ? SkyArt.cape(sky, SkyArt.FINE) : OutfitArt.cape(key, 1.6f);
        if (p == null) return null;
        int k = OutfitArt.fine(p);
        BufferedImage i = new BufferedImage(64 * k, 32 * k, BufferedImage.TYPE_INT_ARGB);
        i.setRGB(0, 0, 64 * k, 32 * k, p, 0, 64 * k);
        return i;
    }

    /** Wings (seen from behind), a hat or a pet by itself, as big as fits. */
    static BufferedImage item(LauncherFriends.Outfit one, int w, int h) {
        SkinModel m = new SkinModel(null, false, null);
        FriendFigure.dress(m, one, null, .4);
        return m.parts(w, h, one.wings() != null ? Math.PI - .3 : .5, .14);
    }
}
