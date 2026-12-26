package com.krovex.client.packmaker;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Pack Maker "Mix": one pack put together from the player's own packs, part by part. A part's files keep their place;
 * anything they need that is not part of it (a shared model, another texture, another pack's own folder) is copied to a
 * private folder and the reference is pointed there, so a sword from one pack never changes the blocks of another.
 * No Minecraft classes: it runs on a background thread and in the headless test.
 */
public final class PackMix {
    private PackMix() {}

    public enum Part {
        SWORD("Sword", "All swords", "sword"),
        TOOLS("Axe and pickaxe", "With shovel and hoe", "axe"),
        MACE("Mace and spear", "With the trident", "mace"),
        BOW("Bow and crossbow", "With the arrows", "bow"),
        SHIELD("Shield", "", ""),
        TOTEM("Totem", "", "totem"),
        CRYSTAL("End crystal", "", "crystal"),
        ANCHOR("Respawn anchor", "", ""),
        ARMOR("Armor", "Icons and worn, with elytra", "helmet"),
        PEARL("Pearl and wind charge", "", "pearl"),
        APPLE("Golden apple", "", "apple"),
        POTIONS("Potions", "Bottles and effect icons", ""),
        HOTBAR("Hotbar and hearts", "With hunger, armor and XP", ""),
        INVENTORY("Inventory", "Chests and other screens too", ""),
        CROSSHAIR("Crosshair", "", ""),
        FIRE("Fire", "", ""),
        SKY("Sky", "Sun, moon, clouds, custom sky", ""),
        PARTICLES("Particles", "With the enchant glint", ""),
        SOUNDS("Sounds", "", "");

        public final String label, hint;
        /** Its picture in the preview's line-up ({@link PackMaker#LINEUP}), or "" when it has a tile of its own. */
        public final String lineup;
        Part(String label, String hint, String lineup) { this.label = label; this.hint = hint; this.lineup = lineup; }
    }

    /** One of the player's packs and the parts it has. */
    public record Pack(Path path, String name, Set<Part> parts) {}

    private static final String MC = "assets/minecraft/", T = MC + "textures/";
    /** The private folder of a mixed pack. */
    static final String NS = "krovex_mix";
    /** Same as the Pack Maker's recolor: bigger packs are refused instead of filling the memory. */
    private static final long LIMIT = 80L * 1024 * 1024;

    // ------------------------------------------------------------------ which part a file belongs to

    private static final Pattern FIRE = Pattern.compile("(soul_)?fire(_(0|1|floor|side|up).*)?|template_fire_.*");

    private static Part ofItem(String n) {
        if (n.matches("(.*_)?(helmet|chestplate|leggings|boots|elytra)(_.*)?")) return Part.ARMOR;
        if (n.matches("(.*_)?(bow|crossbow|arrow)(_.*)?")) return Part.BOW;
        if (n.matches("(.*_)?(axe|pickaxe|shovel|hoe)(_.*)?")) return Part.TOOLS;
        if (n.matches("(.*_)?sword(_.*)?")) return Part.SWORD;
        if (n.matches("(.*_)?(mace|spear|trident)(_.*)?")) return Part.MACE;
        if (n.matches("shield(_.*)?")) return Part.SHIELD;
        if (n.startsWith("totem_of_undying")) return Part.TOTEM;
        if (n.startsWith("end_crystal")) return Part.CRYSTAL;
        if (n.startsWith("respawn_anchor")) return Part.ANCHOR;
        if (n.startsWith("ender_pearl") || n.startsWith("wind_charge")) return Part.PEARL;
        if (n.matches("(enchanted_)?golden_apple(_.*)?")) return Part.APPLE;
        if (n.matches("(splash_|lingering_)?potion(_.*)?|experience_bottle|glass_bottle")) return Part.POTIONS;
        return null;
    }

    private static Part ofBlock(String n) { return n.startsWith("respawn_anchor") ? Part.ANCHOR : FIRE.matcher(n).matches() ? Part.FIRE : null; }

    /** The part a file of a pack belongs to, or null (blocks, mobs, menus ... are not part of a mix). */
    static Part partOf(String path) {
        if (!path.startsWith("assets/")) return null;
        int s = path.indexOf('/', 7);
        if (s < 0) return null;
        String ns = path.substring(7, s), f = path.substring(s + 1);
        if (f.equals("sounds.json") || f.startsWith("sounds/")) return Part.SOUNDS;
        if (ns.equals("fabricskyboxes") || ns.equals("nuit")) return Part.SKY;
        if (!ns.equals("minecraft")) return null;
        if (f.endsWith(".mcmeta")) f = f.substring(0, f.length() - 7);
        String n = f.substring(f.lastIndexOf('/') + 1);
        int dot = n.lastIndexOf('.');
        if (dot > 0) n = n.substring(0, dot);
        if (f.startsWith("items/") || f.startsWith("models/item/") || f.startsWith("textures/item/")) return ofItem(n);
        if (f.startsWith("blockstates/") || f.startsWith("models/block/") || f.startsWith("textures/block/")) return ofBlock(n);
        if (f.startsWith("equipment/") || f.startsWith("textures/entity/equipment/") || f.startsWith("textures/trims/")) return Part.ARMOR;
        if (f.startsWith("textures/entity/shield")) return Part.SHIELD;
        if (f.startsWith("textures/entity/end_crystal/")) return Part.CRYSTAL;
        if (f.startsWith("textures/entity/trident")) return Part.MACE;
        if (f.startsWith("textures/entity/projectiles/")) return n.startsWith("wind_charge") ? Part.PEARL : Part.BOW;
        if (f.startsWith("textures/mob_effect/")) return Part.POTIONS;
        if (f.startsWith("textures/gui/sprites/hud/crosshair")) return Part.CROSSHAIR;
        if (f.startsWith("textures/gui/sprites/hud/") || f.startsWith("textures/gui/sprites/boss_bar/")) return Part.HOTBAR;
        if (f.startsWith("textures/gui/container/") || f.startsWith("textures/gui/sprites/container/") || f.startsWith("textures/gui/sprites/recipe_book/")
                || f.equals("textures/gui/recipe_book.png")) return Part.INVENTORY;
        if (f.startsWith("textures/environment/") || f.startsWith("optifine/sky/") || f.startsWith("mcpatcher/sky/")) return Part.SKY;
        if (f.startsWith("textures/particle/") || f.startsWith("particles/") || f.startsWith("textures/misc/enchanted_glint_")) return Part.PARTICLES;
        return null;
    }

    // ------------------------------------------------------------------ looking through the packs

    private static final Map<String, Pack> SEEN = new ConcurrentHashMap<>();

    /** Every pack in the folder and what it has (file names only, remembered until a pack changes). Slow the first time: not on the render thread. */
    public static List<Pack> scan(Path dir) {
        List<Path> files;
        try (Stream<Path> s = Files.list(dir)) { files = s.sorted().toList(); } catch (IOException e) { return List.of(); }
        List<Pack> out = new ArrayList<>();
        for (Path p : files) {
            if (!Files.isDirectory(p) && !p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".zip")) continue;
            Pack pack = look(p);
            if (!pack.parts().isEmpty()) out.add(pack);
        }
        out.sort((a, b) -> a.name().compareToIgnoreCase(b.name()));
        return out;
    }

    static Pack look(Path p) {
        String key;
        try { key = p + "|" + Files.getLastModifiedTime(p).toMillis() + "|" + Files.size(p); } catch (IOException e) { key = p.toString(); }
        Pack known = Files.isDirectory(p) ? null : SEEN.get(key);      // a folder's own date does not change with the files deeper in it
        if (known != null) return known;
        Set<Part> parts = EnumSet.noneOf(Part.class);
        try (MixSource src = new MixSource(p)) {
            for (String n : src.names()) {
                Part part = n.endsWith(".mcmeta") ? null : partOf(n);
                if (part != null) parts.add(part);
            }
        } catch (IOException | RuntimeException e) {
            parts.clear();                                             // not a pack, or a damaged zip
        }
        Pack pack = new Pack(p, nameOf(p), parts);
        SEEN.put(key, pack);
        return pack;
    }

    /** A pack's name as the player knows it: no .zip, no colour codes, no underscores. */
    public static String nameOf(Path p) {
        String n = p.getFileName().toString().replaceAll("(?i)\\.zip$", "").replaceAll("\u00a7.", "").replace('_', ' ');
        n = n.replaceFirst("^bauloo cloud ", "").replaceAll("\\s+", " ").strip();
        return n.isEmpty() ? p.getFileName().toString() : n;
    }

    /** A picture of one part of a pack, for the list, or null. Reads one or two small files. */
    public static Tex sample(Path pack, Part part) {
        try (MixSource src = new MixSource(pack)) { return partPicture(part, src::picture, src::json, src.names()); }
        catch (IOException | RuntimeException e) { return null; }
    }

    // ------------------------------------------------------------------ building

    /** The mixed pack. {@code logo}: the player's own cover, or null. {@code preview}: leaves out what the preview does not show (sounds). */
    public static PackBuilder.Result build(Map<Part, Path> picks, Recipe r, Vanilla van, Img logo, boolean preview, PackBuilder.Progress progress) throws IOException {
        return build(picks, r, van, logo, null, preview, progress);
    }

    /** With {@code skin}: "Totem: my skin", which takes the place of the totem picked from a pack. */
    public static PackBuilder.Result build(Map<Part, Path> all, Recipe r, Vanilla van, Img logo, TotemFigure.Skin skin, boolean preview, PackBuilder.Progress progress) throws IOException {
        boolean mine = skin != null && r.b("totemSkin");
        Map<Part, Path> picks = new EnumMap<>(Part.class);
        picks.putAll(all);
        if (mine) picks.remove(Part.TOTEM);
        PackBuilder.Result out = new PackBuilder.Result();
        Map<Path, MixSource> open = new LinkedHashMap<>();
        Job job = new Job(progress);
        try {
            int done = 0;
            for (var e : new EnumMap<>(picks).entrySet()) {
                MixSource src = open.get(e.getValue());
                if (src == null) {
                    if (!Files.exists(e.getValue())) throw new IOException(nameOf(e.getValue()) + " is no longer in your resourcepacks folder.");
                    open.put(e.getValue(), src = new MixSource(e.getValue()));
                }
                if (!preview || e.getKey() != Part.SOUNDS) job.take(src, new ArrayList<>(open.keySet()).indexOf(e.getValue()) + 1, e.getKey());
                progress.at(.9 * ++done / picks.size());
            }
        } catch (UncheckedIOException e) {
            throw e.getCause();
        } finally {
            for (MixSource s : open.values()) try { s.close(); } catch (IOException ignored) { }
        }
        out.files.add(meta(picks, r));
        if (!picks.isEmpty()) out.files.add(new PackBuilder.PackFile("mixed-from.txt", credits(picks).getBytes(StandardCharsets.UTF_8), null));
        if (mine) for (PackBuilder.PackFile f : TotemFigure.files("", skin, 1, 1)) job.out.put(f.path, f);
        out.files.addAll(job.out.values());
        pictures(out, job, picks, van);
        if (mine) out.rep.put("totem", Tex.of(TotemFigure.picture(skin, 48)));
        List<Tex> texes = new ArrayList<>();
        for (String k : List.of("sword", "mace", "spear", "totem", "axe", "chestplate")) if (out.rep.get(k) != null && texes.size() < 3) texes.add(out.rep.get(k));
        out.cover = logo != null ? logo : PackArt.cover(r, texes, false);
        out.files.add(new PackBuilder.PackFile("pack.png", null, out.cover));
        progress.at(1);
        return out;
    }

    private static List<String> sources(Map<Part, Path> picks) { return new EnumMap<>(picks).values().stream().distinct().map(PackMix::nameOf).toList(); }

    private static PackBuilder.PackFile meta(Map<Part, Path> picks, Recipe r) {
        List<String> from = sources(picks);
        String list = from.size() < 2 ? String.join("", from) : String.join(", ", from.subList(0, from.size() - 1)) + " and " + from.getLast();
        String own = r.s("desc").strip(), desc = (own.isEmpty() ? "" : own + "\n") + (from.isEmpty() ? r.name() : "Mixed from " + list);
        return new PackBuilder.PackFile("pack.mcmeta", Recipe.jsonPretty(Recipe.obj("pack",
                Recipe.obj("description", desc, "pack_format", MixSource.FORMAT, "min_format", MixSource.FORMAT, "max_format", 89))).getBytes(StandardCharsets.UTF_8), null);
    }

    private static String credits(Map<Part, Path> picks) {
        StringBuilder b = new StringBuilder("Mixed with the Krovex Pack Maker for your own use. The parts belong to the people who made these packs:\n\n");
        new EnumMap<>(picks).forEach((part, p) -> b.append(part.label).append(": ").append(nameOf(p)).append('\n'));
        return b.toString();
    }

    /** Items that vanilla draws with a shared model: a pack that changes only that model changes them too. */
    private static final Map<Part, String> SHARED = Map.of(Part.SWORD, "_sword:handheld", Part.TOOLS, "_axe:handheld,_pickaxe:handheld,_shovel:handheld,_hoe:handheld",
            Part.MACE, "mace:handheld_mace,_spear:generated,_spear_in_hand:spear_in_hand", Part.TOTEM, "totem_of_undying:generated", Part.CRYSTAL, "end_crystal:generated",
            Part.PEARL, "ender_pearl:generated,wind_charge:generated", Part.APPLE, "golden_apple:generated");

    private static final class Job {
        final Map<String, PackBuilder.PackFile> out = new LinkedHashMap<>();
        private final PackBuilder.Progress progress;
        private long bytes;
        // the pack and part being taken
        private MixSource src;
        private int index;
        private Part part;

        Job(PackBuilder.Progress progress) { this.progress = progress; }

        void take(MixSource src, int index, Part part) throws IOException {
            this.src = src;
            this.index = index;
            this.part = part;
            for (String n : src.names()) if (partOf(n) == part) copy(n);
            if (SHARED.containsKey(part)) sharedModels();
            if (part.ordinal() <= Part.POTIONS.ordinal()) cit();
            if (part == Part.ARMOR) atlases();
        }

        private void add(PackBuilder.PackFile f) throws IOException {
            if (progress.cancelled()) throw new CancellationException();
            bytes += f.bytes().length;
            if (bytes > LIMIT) throw new IOException("These parts are over 80 MB together. Pick a smaller sky or fewer parts.");
            out.put(f.path, f);
        }

        private void copy(String name) throws IOException { copy(name, name); }

        private void copy(String name, String as) throws IOException {
            if (out.containsKey(as)) return;
            PackBuilder.PackFile f = src.file(name, as);
            if (f == null) return;
            String kind = name.substring(name.indexOf('/', 7) + 1);
            if (name.endsWith(".json")) {
                if (kind.startsWith("models/")) { model(name, as, kind.startsWith("models/block/"), true); return; }
                Map<String, Object> j = kind.startsWith("sounds") ? null : src.json(name);
                if (j != null && (kind.startsWith("items/") || kind.startsWith("blockstates/"))) {
                    boolean block = kind.startsWith("blockstates/");
                    boolean[] changed = {false};
                    strings(j, Set.of("model", "base"), ref -> modelRef(ref, block, changed));
                    if (changed[0]) f = json(as, j);
                } else if (j != null && kind.startsWith("equipment/")) equipment(j);
                else if (j != null && kind.startsWith("particles/") && j.get("textures") instanceof List<?> l) {
                    for (Object o : l) if (o instanceof String s) with(ref(s, "textures/particle/", ".png"));
                } else if (j != null) strings(j, null, s -> { if (s.endsWith(".png")) with(ref(s, "", "")); return s; });      // sky mods name full paths
            } else if (name.endsWith(".properties") && part == Part.SKY) sky(name, MixSource.text(f.bytes()));
            add(f);
        }

        /** A file another one needs, at its own place, with its animation. */
        private void with(String name) {
            try {
                if (!src.has(name)) return;
                copy(name);
                if (src.has(name + ".mcmeta")) copy(name + ".mcmeta");
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }

        private static PackBuilder.PackFile json(String as, Object j) {
            return new PackBuilder.PackFile(as, Recipe.jsonPretty(j).getBytes(StandardCharsets.UTF_8), null);
        }

        /** Calls {@code change} for every text under one of the keys (null = any key), and writes back what it returns. */
        @SuppressWarnings("unchecked")
        private static void strings(Object o, Set<String> keys, Function<String, String> change) {
            if (o instanceof Map<?, ?> m) {
                for (var e : ((Map<String, Object>) m).entrySet()) {
                    if (e.getValue() instanceof String s) { if (keys == null || keys.contains(e.getKey())) e.setValue(change.apply(s)); }
                    else strings(e.getValue(), keys, change);
                }
            } else if (o instanceof List<?> l) {
                for (int i = 0; i < l.size(); i++) {
                    if (l.get(i) instanceof String s) { if (keys == null) ((List<Object>) l).set(i, change.apply(s)); }
                    else strings(l.get(i), keys, change);
                }
            }
        }

        // ---- models

        /** "ns:path" (or "path") as a file: assets/ns/folder path end. */
        private static String ref(String s, String folder, String end) {
            int c = s.indexOf(':');
            return "assets/" + (c < 0 ? "minecraft" : s.substring(0, c)) + "/" + folder + s.substring(c + 1) + end;
        }

        /** The model reference to write: the same one, or the private copy when the pack's model is not part of this part. */
        private String modelRef(String ref, boolean block, boolean[] changed) {
            String file = ref(ref, "models/", ".json");
            if (!src.files.containsKey(file) || partOf(file) == part) return ref;
            String path = "p" + index + "/" + (block ? "b/" : "") + file.substring(7, file.length() - 5).replaceFirst("/models/", "/");
            String as = "assets/" + NS + "/models/" + path + ".json";
            try { if (!out.containsKey(as)) model(file, as, block, false); }
            catch (IOException e) { throw new UncheckedIOException(e); }
            changed[0] = true;
            return NS + ":" + path;
        }

        /** Copies a model with everything it needs. {@code block}: its textures have to be block textures. */
        private void model(String name, String as, boolean block, boolean top) throws IOException {
            PackBuilder.PackFile raw = src.file(name, as);
            Map<String, Object> j = src.json(name);
            if (j == null) { add(raw); return; }
            out.put(as, raw);                                           // first, so models that point at each other end
            // the game bakes a model from one picture sheet only: block textures or item textures, never both
            boolean blocks = block || top && usesBlocks(name, new HashSet<>());
            boolean[] changed = {false};
            if (j.get("parent") instanceof String p) j.put("parent", modelRef(p, blocks, changed));
            if (j.get("textures") instanceof Map<?, ?> t) {
                @SuppressWarnings("unchecked") Map<String, Object> tex = (Map<String, Object>) t;
                for (var e : tex.entrySet()) {
                    if (e.getValue() instanceof String s) e.setValue(textureRef(s, blocks, changed));
                    else if (e.getValue() instanceof Map<?, ?> m && m.get("sprite") instanceof String s) {
                        @SuppressWarnings("unchecked") Map<String, Object> o = (Map<String, Object>) m;
                        o.put("sprite", textureRef(s, blocks, changed));
                    }
                }
            }
            add(changed[0] ? json(as, j) : raw);
        }

        private boolean usesBlocks(String model, Set<String> seen) {
            Map<String, Object> j = seen.add(model) && src.files.containsKey(model) ? src.json(model) : null;
            if (j == null) return false;
            if (j.get("textures") instanceof Map<?, ?> t)
                for (Object o : t.values()) {
                    String s = o instanceof Map<?, ?> m ? String.valueOf(m.get("sprite")) : String.valueOf(o);
                    String file = ref(s, "textures/", ".png");
                    if (s.replaceFirst("^minecraft:", "").startsWith("block/") && (!src.has(file) || partOf(file) == part)) return true;
                }
            return j.get("parent") instanceof String p && usesBlocks(ref(p, "models/", ".json"), seen);
        }

        private String textureRef(String s, boolean block, boolean[] changed) {
            if (s.startsWith("#")) return s;
            String file = ref(s, "textures/", ".png"), sheet = block ? "block/" : "item/";
            if (!src.has(file)) {
                String mapped = single(s);
                if (mapped == null) return s;                           // a vanilla texture
                file = mapped;
            }
            if (partOf(file) == part && file.startsWith(T + sheet)) return s;   // comes along at its own place
            String path = sheet + "p" + index + "/" + file.substring(7, file.length() - 4).replaceFirst("/textures/", "/");
            String as = "assets/" + NS + "/textures/" + path + ".png";
            try {
                if (!out.containsKey(as)) {
                    add(src.file(file, as));
                    if (src.has(file + ".mcmeta")) add(src.file(file + ".mcmeta", as + ".mcmeta"));
                }
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
            changed[0] = true;
            return NS + ":" + path;
        }

        /** A sprite the pack's atlas files give another name: the picture behind it, or null. */
        private String single(String sprite) {
            for (String n : List.of("blocks", "items")) {
                Map<String, Object> j = src.files.containsKey(MC + "atlases/" + n + ".json") ? src.json(MC + "atlases/" + n + ".json") : null;
                if (j == null || !(j.get("sources") instanceof List<?> l)) continue;
                for (Object o : l)
                    if (o instanceof Map<?, ?> m && m.get("resource") instanceof String res && m.get("sprite") instanceof String name
                            && ref(name, "", "").equals(ref(sprite, "", "")) && src.has(ref(res, "textures/", ".png"))) return ref(res, "textures/", ".png");
            }
            return null;
        }

        /** The pack has its own handheld.json (small swords ...) but no model for the item itself: the item gets one that uses it. */
        private void sharedModels() throws IOException {
            for (String entry : SHARED.get(part).split(",")) {
                String[] e = entry.split(":");
                if (!src.files.containsKey(MC + "models/item/" + e[1] + ".json")) continue;
                List<String> items = e[0].startsWith("_") ? PackBuilder.TOOL_MATS.stream().map(m -> m + e[0]).toList() : List.of(e[0]);
                for (String item : items) {
                    String file = MC + "models/item/" + item + ".json";
                    if (out.containsKey(file)) continue;
                    String parent = modelRef("minecraft:item/" + e[1], false, new boolean[1]);
                    add(json(file, Recipe.obj("parent", parent, "textures", Recipe.obj("layer0", "minecraft:item/" + item))));
                }
            }
        }

        // ---- everything else that points at files

        private void equipment(Map<String, Object> j) {
            if (!(j.get("layers") instanceof Map<?, ?> layers)) return;
            for (var e : layers.entrySet())
                if (e.getValue() instanceof List<?> l)
                    for (Object o : l) if (o instanceof Map<?, ?> m && m.get("texture") instanceof String s) with(ref(s, "textures/entity/equipment/" + e.getKey() + "/", ".png"));
        }

        /** Armor trims are made from colour palettes named in the atlas files: the pack's lists come along with what they name. */
        private void atlases() throws IOException {
            for (String n : List.of("armor_trims", "items", "blocks")) {
                String file = MC + "atlases/" + n + ".json";
                Map<String, Object> j = src.files.containsKey(file) ? src.json(file) : null;
                if (j == null || !(j.get("sources") instanceof List<?> l)) continue;
                List<Object> keep = new ArrayList<>();
                for (Object o : l) {
                    if (!(o instanceof Map<?, ?> m) || !String.valueOf(m.get("type")).endsWith("paletted_permutations")) continue;
                    strings(o, null, s -> { with(ref(s, "textures/", ".png")); return s; });
                    keep.add(o);
                }
                if (!keep.isEmpty()) add(json(file, Recipe.obj("sources", keep)));
            }
        }

        /** An OptiFine sky layer: its picture is the one with its own name, or source=. */
        private void sky(String name, String text) {
            String folder = name.substring(0, name.lastIndexOf('/') + 1);
            for (String line : text.split("\\R")) {
                String l = line.strip();
                if (!l.startsWith("source")) continue;
                String v = l.substring(l.indexOf('=') + 1).strip();
                with(v.startsWith("./") ? folder + v.substring(2) : v.startsWith("~/") ? MC + "optifine/" + v.substring(2)
                        : v.startsWith("assets/") ? v : v.contains("/") ? ref(v, "", "") : folder + v);
            }
        }

        /** Custom item textures (OptiFine CIT) of this part's items, in a folder per pack so two packs never mix up their files. */
        private void cit() throws IOException {
            for (String n : List.copyOf(src.files.keySet())) {
                if (!n.endsWith(".properties") || !n.startsWith(MC + "optifine/cit/") && !n.startsWith(MC + "mcpatcher/cit/")) continue;
                String text = MixSource.text(src.read(n));
                String own = n.substring(n.lastIndexOf('/') + 1, n.length() - 11);
                boolean mine = false, named = false;
                for (String line : text.split("\\R")) {
                    if (!line.strip().matches("(items|matchItems)\\s*[=:].*")) continue;
                    named = true;
                    for (String item : line.replaceFirst("^\\s*\\w+\\s*[=:]\\s*", "").strip().split("\\s+"))
                        mine |= ofItem(item.replaceFirst("^minecraft:", "")) == part;
                }
                if (!(named ? mine : ofItem(own) == part)) continue;
                String folder = n.substring(0, n.lastIndexOf('/') + 1);
                for (String f : List.copyOf(src.files.keySet()))
                    if (f.startsWith(folder) && f.indexOf('/', folder.length()) < 0 && !f.endsWith(".properties") && !out.containsKey(moved(f))) add(src.file(f, moved(f)));
                if (!out.containsKey(moved(n)))
                    add(new PackBuilder.PackFile(moved(n), moved(text).getBytes(StandardCharsets.UTF_8), null));
            }
        }

        private String moved(String s) { return s.replaceAll("(optifine|mcpatcher|~)/cit/(?!p\\d+/)", "$1/cit/p" + index + "/"); }
    }

    // ------------------------------------------------------------------ pictures

    /** The pictures of the preview: the line-up (vanilla where a part is on Default), one per picked part, sky and glint. */
    private static void pictures(PackBuilder.Result res, Job job, Map<Part, Path> picks, Vanilla van) {
        Function<String, Img> mixed = n -> {
            PackBuilder.PackFile f = job.out.get(n);
            if (f == null) return null;
            try { return f.img != null ? f.img : Img.read(f.bytes()); } catch (IOException | RuntimeException e) { return null; }
        };
        Function<String, Map<String, Object>> json = n -> {
            PackBuilder.PackFile f = job.out.get(n);
            try { return f == null ? null : com.krovex.theme.json.Json.parseObject(MixSource.text(f.bytes())); } catch (RuntimeException e) { return null; }
        };
        for (Part p : picks.keySet()) {
            Tex t = partPicture(p, mixed, json, job.out.keySet());
            if (t != null) res.rep.put("part:" + p, t);
        }
        for (String[] k : LINEUP) {
            Tex t = item(List.of(k).subList(1, k.length), mixed, json);
            for (int i = 1; i < k.length && t == null; i++) {
                Img v = van.get("item/" + k[i] + ".png");
                if (v != null) t = Tex.of(v);
            }
            if (t != null) res.rep.put(k[0], t);
        }
        res.glintItem = mixed.apply(T + "misc/enchanted_glint_item.png");
        res.glintArmor = mixed.apply(T + "misc/enchanted_glint_armor.png");
        res.sky = sky(mixed, job.out.keySet());
    }

    /** Line-up picture, then the items to take it from, best first. */
    private static final String[][] LINEUP = {
            {"sword", "netherite_sword", "diamond_sword", "iron_sword", "golden_sword", "stone_sword", "wooden_sword"}, {"mace", "mace"},
            {"spear", "netherite_spear", "diamond_spear", "iron_spear", "golden_spear", "wooden_spear"}, {"axe", "netherite_axe", "diamond_axe", "iron_axe"},
            {"pickaxe", "netherite_pickaxe", "diamond_pickaxe", "iron_pickaxe"}, {"bow", "bow", "bow_pulling_2"}, {"trident", "trident"},
            {"helmet", "netherite_helmet", "diamond_helmet", "iron_helmet"}, {"chestplate", "netherite_chestplate", "diamond_chestplate", "iron_chestplate"},
            {"totem", "totem_of_undying"}, {"pearl", "ender_pearl"}, {"apple", "golden_apple"}, {"crossbow", "crossbow_standby"}, {"arrow", "arrow"},
            {"elytra", "elytra"}, {"crystal", "end_crystal"}, {"charge", "wind_charge"}, {"shovel", "netherite_shovel"}, {"hoe", "netherite_hoe"}};

    /** The first of these items the files have a picture for: what its model shows, else its own texture. */
    private static Tex item(List<String> items, Function<String, Img> img, Function<String, Map<String, Object>> json) {
        for (String it : items) {
            Map<?, ?> tx = json.apply(MC + "models/item/" + it + ".json") instanceof Map<String, Object> m && m.get("textures") instanceof Map<?, ?> x ? x : Map.of();
            Tex t = tx.get("layer0") instanceof String s ? texture(img, json, Job.ref(s, "textures/", ".png")) : null;
            if (t == null) t = texture(img, json, T + "item/" + it + ".png");
            if (t == null) for (Object o : tx.values()) if (t == null && o instanceof String s && !s.startsWith("#")) t = texture(img, json, Job.ref(s, "textures/", ".png"));
            if (t != null) return t;
        }
        return null;
    }

    private static Tex texture(Function<String, Img> img, Function<String, Map<String, Object>> json, String file) {
        Img i = img.apply(file);
        if (i == null) return null;
        Map<String, Object> meta = json.apply(file + ".mcmeta");
        int ft = meta != null && meta.get("animation") instanceof Map<?, ?> a && a.get("frametime") instanceof Number n ? n.intValue() : 1;
        return Tex.of(i, ft);
    }

    private static Tex partPicture(Part p, Function<String, Img> img, Function<String, Map<String, Object>> json, Iterable<String> names) {
        return switch (p) {
            case SHIELD -> cut(img.apply(T + "entity/shield_base_nopattern.png"), 1, 1, 12, 22, 64) instanceof Tex t ? t : cut(img.apply(T + "entity/shield_base.png"), 1, 1, 12, 22, 64);
            case ANCHOR -> first(img, json, T + "block/respawn_anchor_side4.png", T + "block/respawn_anchor_side0.png", T + "block/respawn_anchor_top.png");
            case CRYSTAL -> item(List.of("end_crystal"), img, json) instanceof Tex t ? t : first(img, json, T + "entity/end_crystal/end_crystal.png");
            case ARMOR -> item(List.of("netherite_chestplate", "diamond_chestplate", "iron_chestplate", "netherite_helmet", "diamond_helmet", "elytra"), img, json) instanceof Tex t ? t
                    : cut(firstImg(img, T + "entity/equipment/humanoid/netherite.png", T + "entity/equipment/humanoid/diamond.png", T + "entity/equipment/humanoid/iron.png"), 20, 20, 8, 12, 64);
            case HOTBAR -> cut(img.apply(T + "gui/sprites/hud/hotbar.png"), 0, 0, 42, 22, 182) instanceof Tex t ? t
                    : first(img, json, T + "gui/sprites/hud/heart/full.png", T + "gui/sprites/hud/food_full.png");
            case INVENTORY -> cut(firstImg(img, T + "gui/container/inventory.png", T + "gui/container/generic_54.png", T + "gui/container/crafting_table.png"), 0, 0, 176, 166, 256);
            case CROSSHAIR -> first(img, json, T + "gui/sprites/hud/crosshair.png");
            case FIRE -> first(img, json, T + "block/fire_0.png", T + "block/fire_1.png", T + "block/soul_fire_0.png");
            case SKY -> {
                Img s = sky(img, names);
                yield s != null ? new Tex(PackArt.skySwatch(s, 48, 48), 1, 1) : first(img, json, T + "environment/celestial/sun.png", T + "environment/clouds.png");
            }
            case PARTICLES -> {
                Tex t = first(img, json, T + "particle/critical_hit.png", T + "particle/sweep_3.png", T + "particle/generic_7.png", T + "particle/flame.png");
                if (t == null) for (String n : names) if (n.startsWith(T + "particle/") && n.endsWith(".png")) { t = first(img, json, n); break; }
                yield t != null ? t : first(img, json, T + "misc/enchanted_glint_item.png");
            }
            case SOUNDS -> null;
            case POTIONS -> item(List.of("potion", "splash_potion", "experience_bottle"), img, json) instanceof Tex t ? t : first(img, json, T + "mob_effect/speed.png", T + "mob_effect/strength.png");
            case SWORD -> item(List.of(LINEUP[0]).subList(1, LINEUP[0].length), img, json);
            case TOOLS -> item(List.of("netherite_axe", "diamond_axe", "iron_axe", "netherite_pickaxe", "diamond_pickaxe", "iron_pickaxe", "wooden_axe", "wooden_pickaxe"), img, json);
            case MACE -> item(List.of("mace", "netherite_spear", "diamond_spear", "iron_spear", "wooden_spear", "trident"), img, json);
            case BOW -> item(List.of("bow", "bow_pulling_2", "crossbow_standby", "arrow"), img, json);
            case TOTEM -> item(List.of("totem_of_undying"), img, json);
            case PEARL -> item(List.of("ender_pearl", "wind_charge"), img, json);
            case APPLE -> item(List.of("golden_apple", "enchanted_golden_apple"), img, json);
        };
    }

    private static Img firstImg(Function<String, Img> img, String... files) {
        for (String f : files) { Img i = img.apply(f); if (i != null) return i; }
        return null;
    }

    private static Tex first(Function<String, Img> img, Function<String, Map<String, Object>> json, String... files) {
        for (String f : files) { Tex t = texture(img, json, f); if (t != null) return t; }
        return null;
    }

    /** A piece of a picture, in pixels of one {@code base} wide. */
    private static Tex cut(Img i, int x, int y, int w, int h, int base) {
        if (i == null) return null;
        double k = i.w / (double) base;
        Img out = new Img((int) Math.round(w * k), (int) Math.round(h * k));
        out.draw(i, (int) Math.round(x * k), (int) Math.round(y * k), out.w, out.h, 0, 0, out.w, out.h);
        return new Tex(out, 1, 1);
    }

    /** The first custom sky picture (six faces, three wide and two high). */
    private static Img sky(Function<String, Img> img, Iterable<String> names) {
        for (String n : names) {
            if (!n.endsWith(".png") || !n.startsWith(MC + "optifine/sky/") && !n.startsWith(MC + "mcpatcher/sky/")) continue;
            Img i = img.apply(n);
            if (i != null && Math.abs(i.w / (double) i.h - 1.5) <= .01) return i;
        }
        return null;
    }
}
