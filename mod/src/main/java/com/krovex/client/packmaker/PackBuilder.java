package com.krovex.client.packmaker;

import com.krovex.client.packmaker.PackArt.Anim;
import com.krovex.theme.json.Json;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CancellationException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import java.util.zip.CRC32;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

/**
 * Builds a pack from a recipe: the web version's buildStarter (New pack) and buildRecolor (Recolor a pack), same files,
 * same paths, same order. Pictures stay as {@link Img} until the zip is written, so the preview is made from exactly
 * the images that go in the zip. Runs on any thread; {@link Progress#cancelled()} stops it between steps.
 */
public final class PackBuilder {
    public static final String TEX = "assets/minecraft/textures/";
    static final Map<String, int[]> MAT = Map.of("wooden", new int[] {150, 111, 64}, "stone", new int[] {140, 140, 140}, "copper", new int[] {214, 122, 84},
            "iron", new int[] {224, 224, 224}, "golden", new int[] {250, 214, 74}, "diamond", new int[] {92, 224, 214}, "netherite", new int[] {74, 66, 70},
            "chainmail", new int[] {150, 152, 158});
    static final List<String> TOOL_MATS = List.of("wooden", "stone", "copper", "iron", "golden", "diamond", "netherite");
    static final List<String> ARMOR_MATS = List.of("chainmail", "copper", "iron", "golden", "diamond", "netherite");
    public static final String[][] SOUNDS = {{"crit", "Critical hit", "entity.player.attack.crit"}, {"strong", "Strong hit", "entity.player.attack.strong"},
            {"knock", "Knockback hit", "entity.player.attack.knockback"}, {"sweep", "Sweep attack", "entity.player.attack.sweep"}, {"hurt", "Getting hurt", "entity.player.hurt"},
            {"totem", "Totem pop", "item.totem.use"}, {"mace", "Mace smash", "item.mace.smash_ground"}, {"ding", "Arrow hit ding", "entity.arrow.hit_player"},
            {"levelup", "Level up", "entity.player.levelup"}, {"shield", "Shield block", "item.shield.block"}, {"pearl", "Ender pearl throw", "entity.ender_pearl.throw"},
            {"bow", "Bow shot", "entity.arrow.shoot"}, {"eat", "Eating", "entity.generic.eat"}};
    static final Map<String, String> REPNAME = Map.ofEntries(Map.entry("sword", "netherite_sword"), Map.entry("spear", "netherite_spear"), Map.entry("mace", "mace"), Map.entry("axe", "netherite_axe"), Map.entry("pickaxe", "netherite_pickaxe"), Map.entry("helmet", "netherite_helmet"), Map.entry("chestplate", "netherite_chestplate"), Map.entry("totem", "totem_of_undying"), Map.entry("pearl", "ender_pearl"), Map.entry("apple", "golden_apple"), Map.entry("steak", "cooked_beef"));

    /** Extra items (EXTRA): flag, path pattern, preview key, the file shown in the preview. */
    record Extra(String flag, Pattern re, String key, String repPath) {}
    static final List<Extra> EXTRA = List.of(
            new Extra("iShovel", Pattern.compile("^item/(\\w+)_shovel\\.png$"), "shovel", "item/netherite_shovel.png"),
            new Extra("iHoe", Pattern.compile("^item/(\\w+)_hoe\\.png$"), "hoe", "item/netherite_hoe.png"),
            new Extra("iBow", Pattern.compile("^item/bow(_pulling_\\d)?\\.png$"), "bow", "item/bow.png"),
            new Extra("iCrossbow", Pattern.compile("^item/crossbow_\\w+\\.png$"), "crossbow", "item/crossbow_standby.png"),
            new Extra("iTrident", Pattern.compile("^(item/trident|entity/trident)\\.png$"), "trident", "item/trident.png"),
            new Extra("iArrow", Pattern.compile("^(item/(arrow|spectral_arrow)|entity/projectiles/(arrow|spectral_arrow))\\.png$"), "arrow", "item/arrow.png"),
            new Extra("iElytra", Pattern.compile("^(item/elytra|entity/equipment/wings/elytra)\\.png$"), "elytra", "item/elytra.png"),
            new Extra("iProj", Pattern.compile("^(item/(wind_charge|snowball|egg|fire_charge)|entity/projectiles/wind_charge)\\.png$"), "charge", "item/wind_charge.png"),
            new Extra("iShield", Pattern.compile("^entity/shield_base(_nopattern)?\\.png$"), "shield", "entity/shield_base_nopattern.png"),
            new Extra("iUtil", Pattern.compile("^item/(fishing_rod|fishing_rod_cast|shears|flint_and_steel)\\.png$"), "rod", "item/fishing_rod.png"),
            new Extra("iCrystal", Pattern.compile("^(item/end_crystal|entity/end_crystal/end_crystal)\\.png$"), "crystal", "item/end_crystal.png"));

    public interface Progress {
        /** 0..1 */
        void at(double fraction);
        boolean cancelled();
        Progress NONE = new Progress() { public void at(double f) {} public boolean cancelled() { return false; } };
    }

    /** One file of the pack: bytes, or a picture that becomes a PNG when the zip is written. */
    public static class PackFile {
        public final String path;
        private byte[] data;
        public final Img img;
        PackFile(String path, byte[] data, Img img) { this.path = path; this.data = data; this.img = img; }
        public byte[] bytes() { if (data == null) data = img.png(); return data; }
        public boolean isPng() { return img != null || path.toLowerCase().endsWith(".png"); }
    }

    /** What a build makes: the files, and the pictures the preview shows. */
    public static final class Result {
        public final List<PackFile> files = new ArrayList<>();
        public final Map<String, Tex> rep = new LinkedHashMap<>();
        public Img cover, glintItem, glintArmor, sky;
        public Tex fire;
        public String error;

        public int textures() { int n = 0; for (PackFile f : files) if (f.isPng()) n++; return n; }
    }

    private final Recipe r;
    private final Vanilla van;
    private final Img logo;
    private final Map<String, Path> soundFiles;
    private final Progress progress;
    private final Result out = new Result();
    private TotemFigure.Skin skin;

    public PackBuilder(Recipe r, Vanilla van, Img logo, Map<String, Path> soundFiles, Progress progress) {
        this.r = r;
        this.van = van == null ? new Vanilla() : van;
        this.logo = logo;
        this.soundFiles = soundFiles == null ? Map.of() : soundFiles;
        this.progress = progress == null ? Progress.NONE : progress;
    }

    /** The skin for "Totem: my skin"; null (not loaded, or none) leaves the totem as it is without it. */
    public PackBuilder skin(TotemFigure.Skin skin) { this.skin = skin; return this; }

    private boolean skinTotem() { return skin != null && r.b("totemSkin"); }

    // ------------------------------------------------------------------ step runner

    private record Step(double weight, Runnable run) {}
    private final List<Step> steps = new ArrayList<>();
    private void step(double w, Runnable run) { steps.add(new Step(w, run)); }

    private void runSteps(double from, double to) {
        double total = 0, done = 0;
        for (Step s : steps) total += s.weight();
        for (Step s : steps) {
            if (progress.cancelled()) throw new CancellationException();
            s.run().run();
            done += s.weight();
            progress.at(from + (to - from) * done / Math.max(1e-9, total));
        }
        steps.clear();
    }

    private void json(String path, Object o) { out.files.add(new PackFile(path, Recipe.jsonPretty(o).getBytes(StandardCharsets.UTF_8), null)); }
    private void png(String path, Img cv) { if (cv != null) out.files.add(new PackFile(path, null, cv)); }
    private void tex(String path, Tex t) {
        if (t == null) return;
        png(path, t.img());
        if (t.frames() > 1) json(path + ".mcmeta", Recipe.obj("animation", Recipe.obj("frametime", t.ft())));
    }

    // ------------------------------------------------------------------ New pack

    private Tex itemTex(String name, Anim anim) {
        Img v = van.get("item/" + name + ".png");
        if (v == null) return null;
        return PackArt.animate(PackArt.recolor(v, r, hasHandle(name)), r, anim);
    }

    /**
     * Whether an item texture has a handle the "handles" setting applies to: tools and weapons do; wooden tools are
     * wood all over, food is brown all over, and armor has no handle at all (treating armor as a tool kept the dark
     * shading of golden / copper armor in its own brown).
     */
    static boolean hasHandle(String name) {
        if (name.startsWith("wooden") || FOOD.contains(name)) return false;
        for (String piece : List.of("helmet", "chestplate", "leggings", "boots")) if (name.endsWith(piece)) return false;
        return true;
    }

    static final List<String> FOOD = List.of("cooked_beef");

    private List<String> matsFor(List<String> all) {
        return switch (r.s("mats")) { case "all" -> all; case "top" -> List.of("diamond", "netherite"); default -> List.of("netherite"); };
    }

    /** buildStarter(r). Building only (pictures are not encoded); {@link #writeZip} encodes them. */
    public Result buildStarter() {
        Map<String, Tex> rep = out.rep;
        boolean lace = r.s("animStyle").equals("lace");
        int ft = r.i("animSpeed");
        Anim anim = r.b("animated") ? new Anim(r.s("animStyle"), 12, ft, lace ? 1 : r.s("animStyle").equals("pulse") ? 0.35 : 0.8, true) : null;
        Anim soft = anim != null ? (lace ? new Anim("lace", 63, ft, 0.3, false) : new Anim("pulse", 12, ft, 0.12, false)) : null;
        Anim mid = anim != null && lace ? new Anim("lace", 63, ft, 1, false) : soft;
        double itemW = anim != null && lace ? 1 : .25;
        List<String> tools = matsFor(TOOL_MATS), armors = matsFor(ARMOR_MATS);
        for (String[] kf : new String[][] {{"sword", "iSword"}, {"axe", "iAxe"}, {"pickaxe", "iPick"}})
            if (r.b(kf[1])) for (String m : tools) step(itemW, () -> {
                Tex t = itemTex(m + "_" + kf[0], anim);
                if (m.equals("netherite") && t != null) rep.put(kf[0], t);
                tex(TEX + "item/" + m + "_" + kf[0] + ".png", t);
            });
        if (r.b("iSpear")) for (String m : tools) step(itemW * 2, () -> {
            Tex t = itemTex(m + "_spear", anim);
            if (m.equals("netherite") && t != null) rep.put("spear", t);
            tex(TEX + "item/" + m + "_spear.png", t);
            tex(TEX + "item/" + m + "_spear_in_hand.png", itemTex(m + "_spear_in_hand", anim));
        });
        if (r.b("iMace")) step(itemW, () -> { Tex t = itemTex("mace", anim); if (t != null) rep.put("mace", t); tex(TEX + "item/mace.png", t); });
        if (r.b("iArmor")) for (String piece : List.of("helmet", "chestplate", "leggings", "boots")) for (String m : armors) step(itemW, () -> {
            Tex t = itemTex(m + "_" + piece, soft);
            if (m.equals("netherite") && t != null) rep.put(piece, t);
            tex(TEX + "item/" + m + "_" + piece + ".png", t);
        });
        if (skinTotem()) step(.1, () -> {
            out.files.addAll(TotemFigure.files("", skin, r.n("fp") / 100, r.n("tp") / 100));
            rep.put("totem", Tex.of(TotemFigure.picture(skin, 48)));
        });
        else if (r.b("iTotem")) step(itemW, () -> { Tex t = itemTex("totem_of_undying", mid); if (t != null) rep.put("totem", t); tex(TEX + "item/totem_of_undying.png", t); });
        if (r.b("iPearl")) step(itemW, () -> { Tex t = itemTex("ender_pearl", mid); if (t != null) rep.put("pearl", t); tex(TEX + "item/ender_pearl.png", t); });
        if (r.b("iApple")) step(itemW * 2, () -> {
            Tex t = itemTex("golden_apple", mid);
            if (t != null) rep.put("apple", t);
            tex(TEX + "item/golden_apple.png", t);
            tex(TEX + "item/enchanted_golden_apple.png", itemTex("enchanted_golden_apple", mid));
        });
        if (r.b("iSteak")) step(itemW, () -> { Tex t = itemTex("cooked_beef", mid); if (t != null) rep.put("steak", t); tex(TEX + "item/cooked_beef.png", t); });
        if (r.b("iWorn")) for (String m : armors) step(.3, () -> {
            String wm = m.equals("golden") ? "gold" : m;
            for (String layer : List.of("humanoid", "humanoid_leggings")) {
                Img v = van.get("entity/equipment/" + layer + "/" + wm + ".png");
                if (v != null) png(TEX + "entity/equipment/" + layer + "/" + wm + ".png", PackArt.recolor(v, r, false));
            }
        });
        for (Extra ex : EXTRA) if (r.b(ex.flag())) step(1, () -> {
            List<Map.Entry<String, Img>> all;
            synchronized (van.tex) { all = new ArrayList<>(van.tex.entrySet()); }
            for (var e : all) {
                String path = e.getKey();
                Matcher mt = ex.re().matcher(path);
                if (!mt.matches()) continue;
                if ((ex.key().equals("shovel") || ex.key().equals("hoe")) && !tools.contains(mt.group(1))) continue;
                Img c = PackArt.recolor(e.getValue(), r, ex.key().equals("shovel") || ex.key().equals("hoe") || ex.key().equals("rod"));
                boolean isItem = path.startsWith("item/") && c.w == c.h;
                boolean weapon = ex.key().equals("bow") || ex.key().equals("crossbow") || ex.key().equals("trident");
                Tex t = isItem && anim != null && (weapon || ex.key().equals("charge")) ? PackArt.animate(c, r, ex.key().equals("charge") ? mid : anim) : Tex.of(c);
                if (path.equals(ex.repPath())) rep.put(ex.key(), t);
                if (isItem) tex(TEX + path, t); else png(TEX + path, c);
            }
        });
        runSteps(0, .55);

        // pack.mcmeta first, then the cover
        String desc = r.s("desc").strip().isEmpty() ? r.name() : r.s("desc").strip();
        int ver = Integer.parseInt(r.s("ver"));
        Map<String, Object> meta = ver == 46
                ? Recipe.obj("description", desc, "pack_format", 46, "supported_formats", Recipe.list(46, 89), "min_format", 46, "max_format", 89)
                : Recipe.obj("description", desc, "pack_format", ver, "min_format", ver, "max_format", 89);
        out.files.add(0, new PackFile("pack.mcmeta", Recipe.jsonPretty(Recipe.obj("pack", meta)).getBytes(StandardCharsets.UTF_8), null));
        step(.5, () -> {
            out.cover = logo != null ? logo : PackArt.cover(r, coverTexes(), r.b("animated"));
            png("pack.png", out.cover);
        });
        if (!r.s("hotbar").equals("vanilla")) step(.3, () -> {
            png(TEX + "gui/sprites/hud/hotbar.png", PackArt.hotbar(r));
            png(TEX + "gui/sprites/hud/hotbar_selection.png", PackArt.selection(r));
            png(TEX + "gui/sprites/hud/hotbar_offhand_left.png", PackArt.offhand(r, true));
            png(TEX + "gui/sprites/hud/hotbar_offhand_right.png", PackArt.offhand(r, false));
        });
        if (!r.s("buttons").equals("vanilla")) step(.05, () -> {
            Map<String, Object> nine = Recipe.obj("gui", Recipe.obj("scaling", Recipe.obj("type", "nine_slice", "width", 200, "height", 20, "border", 3)));
            for (int i = 0; i < 3; i++) {
                String f = TEX + "gui/sprites/widget/button" + new String[] {"", "_highlighted", "_disabled"}[i] + ".png";
                Img b = PackArt.button(r, i);
                if (i == 0) rep.put("button", Tex.of(b));
                png(f, b);
                json(f + ".mcmeta", nine);
            }
        });
        if (!r.s("cross").equals("vanilla")) step(.05, () -> png(TEX + "gui/sprites/hud/crosshair.png", PackArt.crosshair(r.s("cross"))));
        if (r.b("hearts")) step(.05, () -> {
            // every plain, hardcore and blinking heart, so taking a hit never flashes the vanilla red
            for (String hc : List.of("", "hardcore_")) for (String part : List.of("full", "half")) for (String bl : List.of("", "_blinking")) {
                String name = "gui/sprites/hud/heart/" + hc + part + bl + ".png";
                Img v = van.get(name);
                if (v == null) continue;
                Img c = PackArt.recolor(v, r, false);
                if (name.endsWith("/full.png")) rep.put("heart", Tex.of(c));
                png(TEX + name, c);
            }
        });
        if (r.b("xp")) step(.05, () -> {
            Img[] x = PackArt.xp(r);
            png(TEX + "gui/sprites/hud/experience_bar_background.png", x[0]);
            png(TEX + "gui/sprites/hud/experience_bar_progress.png", x[1]);
        });
        for (String[] fk : new String[][] {{"armorBar", "armor"}, {"foodBar", "food"}}) if (r.b(fk[0])) step(.05, () -> {
            String G = "gui/sprites/hud/" + fk[1] + "_";
            Img vf = van.get(G + "full.png"), vh = van.get(G + "half.png");
            if (vf != null && vh != null) {
                Img full = PackArt.recolor(vf, r, false);
                rep.put(fk[1], Tex.of(full));
                png(TEX + G + "full.png", full);
                png(TEX + G + "half.png", PackArt.recolor(vh, r, false));
                if (fk[1].equals("food")) {
                    // AppleSkin's saturation outline, traced around these icons in a lighter tone of the pack colour
                    Img[] as = PackArt.appleSkin(full, van.get(G + "empty.png"), r);
                    png("assets/appleskin/textures/icons.png", as[0]);
                    png("assets/appleskin/textures/gui/sprites/tooltip_hunger_outline.png", as[1]);
                }
            }
        });
        if (r.b("stations")) step(.3, () -> {
            for (var e : PackArt.STATIONS.entrySet()) png(TEX + "gui/container/" + e.getKey() + ".png", PackArt.container(e.getValue().h(), e.getValue().slots(), e.getValue().invY()));
        });
        step(.05, () -> {
            Map<String, Object> snd = new LinkedHashMap<>();
            for (String[] q : SOUNDS) {
                String mode = r.s("snd_" + q[0]);
                if (mode.equals("mute")) snd.put(q[2], Recipe.obj("replace", true, "sounds", Recipe.list()));
                else if (mode.equals("file")) {
                    Path f = soundFiles.get(q[0]);
                    if (f == null) continue;
                    byte[] data;
                    try { data = Files.readAllBytes(f); } catch (IOException e) { throw new IllegalStateException("Could not read the sound file " + f.getFileName() + "."); }
                    if (data.length < 4 || !new String(data, 0, 4, StandardCharsets.ISO_8859_1).equals("OggS"))
                        throw new IllegalStateException("The file for \"" + f.getFileName() + "\" is not an .ogg sound. Minecraft only plays .ogg files.");
                    out.files.add(new PackFile("assets/minecraft/sounds/packmaker/" + q[0] + ".ogg", data, null));
                    snd.put(q[2], Recipe.obj("replace", true, "sounds", Recipe.list("packmaker/" + q[0])));
                }
            }
            if (!snd.isEmpty()) json("assets/minecraft/sounds.json", snd);
        });
        if (r.b("inv")) step(.1, () -> png(TEX + "gui/container/inventory.png", PackArt.inventory()));
        if (r.b("chest")) step(.1, () -> png(TEX + "gui/container/generic_54.png", PackArt.chest()));
        if (r.b("glint")) step(1, () -> {
            out.glintArmor = PackArt.makeGlint(r, 0, van.get("misc/enchanted_glint_armor.png"));
            out.glintItem = PackArt.makeGlint(r, 1.3, van.get("misc/enchanted_glint_item.png"));
            png(TEX + "misc/enchanted_glint_armor.png", out.glintArmor);
            png(TEX + "misc/enchanted_glint_item.png", out.glintItem);
            json(TEX + "misc/enchanted_glint_armor.png.mcmeta", Recipe.obj("texture", Recipe.obj("blur", true)));
            json(TEX + "misc/enchanted_glint_item.png.mcmeta", Recipe.obj("texture", Recipe.obj("blur", true)));
        });
        if (!r.s("fire").equals("off")) step(.2, () -> {
            out.fire = PackArt.makeFire(r, van.get("block/fire_0.png"));
            tex(TEX + "block/fire_0.png", out.fire);
            tex(TEX + "block/fire_1.png", PackArt.makeFire(r, van.get("block/fire_1.png")));
        });
        if (r.b("particles")) step(.05, () -> {
            // the web version draws these two from its own pixel art; Krovex recolours the game's own particles instead
            Img crit = van.get("particle/critical_hit.png"), spark = van.get("particle/enchanted_hit.png");
            if (crit != null) { Tex t = Tex.of(PackArt.recolor(crit, r, false)); rep.put("crit", t); tex(TEX + "particle/critical_hit.png", t); }
            if (spark != null) tex(TEX + "particle/enchanted_hit.png", Tex.of(PackArt.recolor(spark, r, false)));
        });
        if (r.b("pumpkin")) step(.02, () -> png(TEX + "misc/pumpkinblur.png", new Img(256, 256)));
        if (r.b("rain")) step(.02, () -> png(TEX + "environment/rain.png", new Img(64, 256)));
        if (!r.s("trims").equals("vanilla")) step(.03, () -> {
            Px.Shades sh = Px.shades(r.s(r.s("trims").equals("second") && r.b("two") ? "c2" : "c1"));
            synchronized (van.tex) {
                for (var e : van.tex.entrySet())
                    if (e.getKey().startsWith("trims/color_palettes/")) png(TEX + e.getKey(), PackArt.trimPalette(e.getValue(), sh));
            }
        });
        if (!r.s("bedwars").equals("vanilla")) step(.04, () -> {
            String bw = r.s("bedwars");
            int[] edge = bw.equals("clean") ? null : Px.shades(r.s(bw.equals("second") && r.b("two") ? "c2" : "c1")).L();
            synchronized (van.tex) {
                for (var e : van.tex.entrySet()) {
                    String k = e.getKey();
                    if (!k.startsWith("block/")) continue;
                    boolean glass = k.contains("glass"), pane = k.endsWith("pane_top.png");
                    if (k.endsWith("_wool.png") || k.endsWith("terracotta.png") || k.endsWith("end_stone.png") || glass)
                        png(TEX + k, PackArt.bedwarsBlock(e.getValue(), edge, glass, pane));
                }
            }
        });
        if (!r.s("textTint").equals("vanilla")) step(.05, () -> {
            String tt = r.s("textTint");
            Px.Shades sh = Px.shades(r.s(tt.equals("second") && r.b("two") ? "c2" : "c1"));
            int[] c = tt.equals("light") ? sh.L() : sh.A();
            for (String f : new String[] {"font/ascii.png", "font/accented.png", "font/nonlatin_european.png"}) {
                Img v = van.get(f);
                if (v != null) png(TEX + f, PackArt.tintFont(v, c));
            }
        });
        if (r.b("clearView")) step(.02, () -> {
            png(TEX + "misc/vignette.png", new Img(256, 256));
            png(TEX + "misc/underwater.png", new Img(64, 64));
            png(TEX + "misc/powder_snow_outline.png", new Img(256, 256));
        });
        if (!r.s("splash").strip().isEmpty())
            step(.01, () -> out.files.add(new PackFile("assets/minecraft/texts/splashes.txt", (r.s("splash").strip() + "\n").getBytes(StandardCharsets.UTF_8), null)));
        if (!r.s("sky").equals("off")) {
            int F = r.i("skyRes") == 512 ? 512 : 256;
            step(F == 512 ? 12 : 4, () -> {
                out.sky = PackArt.sky(r, F, () -> { if (progress.cancelled()) throw new CancellationException(); });
                int move = r.i("skyMove");
                String props = "source=./custom_sky.png\nblend=replace\n" + (move != 0 ? "rotate=true\nspeed=" + move + ".0\naxis=0.0 1.0 0.0\n" : "rotate=false\n");
                byte[] pb = props.getBytes(StandardCharsets.UTF_8);
                PackFile skyPng = new PackFile("assets/minecraft/optifine/sky/world0/custom_sky.png", null, out.sky);
                for (String dir : List.of("optifine", "mcpatcher")) {
                    out.files.add(dir.equals("optifine") ? skyPng : new SharedPng("assets/minecraft/mcpatcher/sky/world0/custom_sky.png", skyPng));
                    out.files.add(new PackFile("assets/minecraft/" + dir + "/sky/world0/sky1.properties", pb, null));
                }
            });
        }
        step(.05, () -> {
            double fp = r.n("fp") / 100, tp = r.n("tp") / 100;
            if (fp != 1 || tp != 1) {
                String M = "assets/minecraft/models/item/";
                json(M + "handheld.json", Recipe.obj("parent", "item/generated", "display", Recipe.obj(
                        "thirdperson_righthand", d(l(0, -90, 55), l(0, 4.0, 0.5), new double[] {0.85, 0.85, 0.85}, tp),
                        "thirdperson_lefthand", d(l(0, 90, -55), l(0, 4.0, 0.5), new double[] {0.85, 0.85, 0.85}, tp),
                        "firstperson_righthand", d(l(0, -90, 25), l(1.13, 3.2, 1.13), new double[] {0.68, 0.68, 0.68}, fp),
                        "firstperson_lefthand", d(l(0, 90, -25), l(1.13, 3.2, 1.13), new double[] {0.68, 0.68, 0.68}, fp))));
                json(M + "generated.json", Recipe.obj("parent", "builtin/generated", "gui_light", "front", "display", Recipe.obj(
                        "ground", Recipe.obj("rotation", l(0, 0, 0), "translation", l(0, 2, 0), "scale", l(0.5, 0.5, 0.5)),
                        "head", Recipe.obj("rotation", l(0, 180, 0), "translation", l(0, 13, 7), "scale", l(1, 1, 1)),
                        "thirdperson_righthand", d(l(0, 0, 0), l(0, 3, 1), new double[] {0.55, 0.55, 0.55}, tp),
                        "firstperson_righthand", d(l(0, -90, 25), l(1.13, 3.2, 1.13), new double[] {0.68, 0.68, 0.68}, fp),
                        "fixed", Recipe.obj("rotation", l(0, 180, 0), "scale", l(1, 1, 1)))));
                json(M + "handheld_mace.json", Recipe.obj("parent", "item/handheld", "display", Recipe.obj(
                        "thirdperson_righthand", d(l(0, -90, 55), l(0, 4.0, 1), new double[] {1, 1, 1}, tp),
                        "thirdperson_lefthand", d(l(0, 90, -55), l(0, 4.0, 1), new double[] {1, 1, 1}, tp),
                        "firstperson_righthand", d(l(0, -90, 25), l(0, 3, 0.8), new double[] {0.9, 0.9, 0.9}, fp),
                        "firstperson_lefthand", d(l(0, 90, -25), l(0, 3, 0.8), new double[] {0.9, 0.9, 0.9}, fp))));
                json(M + "spear_in_hand.json", Recipe.obj("parent", "item/generated", "gui_light", "front", "display", Recipe.obj(
                        "firstperson_righthand", d(l(-20, 90, -35), l(3.13, 2.0, 0.13), new double[] {1.36, 1.36, 0.68}, fp),
                        "firstperson_lefthand", d(l(-20, -90, 35), l(3.13, 2.0, 0.13), new double[] {1.36, 1.36, 0.68}, fp),
                        "thirdperson_righthand", d(l(5, 270, -40), l(0, 2, 2), new double[] {1.7, 1.7, 0.85}, tp),
                        "thirdperson_lefthand", d(l(5, -270, 40), l(0, 2, 2), new double[] {1.7, 1.7, 0.85}, tp))));
            }
            if (!r.s("blockLine").equals("off") && r.s("ver").equals("75"))
                out.files.add(new PackFile("assets/minecraft/shaders/core/rendertype_lines.vsh", PackArt.outlineShader(r).getBytes(StandardCharsets.UTF_8), null));
        });
        runSteps(.55, 1);
        return out;
    }

    /** The mcpatcher copy of the sky: the same picture, encoded once. */
    private static final class SharedPng extends PackFile {
        private final PackFile src;
        SharedPng(String path, PackFile src) { super(path, null, src.img); this.src = src; }
        @Override public byte[] bytes() { return src.bytes(); }
    }

    private static List<Object> l(double... v) { List<Object> o = new ArrayList<>(); for (double x : v) o.add(x); return o; }

    /** d(rotation, translation, sc, k): a display transform whose scale is sc * k, rounded like (n*k).toFixed(3). */
    private static Map<String, Object> d(List<Object> rotation, List<Object> translation, double[] sc, double k) {
        List<Object> s = new ArrayList<>();
        for (double n : sc) s.add(Recipe.fixed(n * k, 3));
        return Recipe.obj("rotation", rotation, "translation", translation, "scale", s);
    }

    /** coverTexes(r, rep): the pack type's cover items (the built textures, or the plain recoloured item). */
    private List<Tex> coverTexes() {
        List<Tex> o = new ArrayList<>();
        for (String k : Recipe.TYPE_COVER.getOrDefault(r.s("type"), List.of("sword"))) {
            Tex t = out.rep.get(k);
            if (t == null) {
                Img v = van.get("item/" + REPNAME.getOrDefault(k, k) + ".png");
                if (v != null) t = Tex.of(PackArt.recolor(v, r, hasHandle(REPNAME.getOrDefault(k, k))));
            }
            if (t != null) o.add(t);
        }
        return o;
    }

    // ------------------------------------------------------------------ Recolor a pack

    private static boolean keepAsIs(String path) {
        String p = path.toLowerCase();
        return !p.endsWith(".png") || p.endsWith("/" + TotemFigure.PICTURE + ".png") || p.contains("/textures/block/") || p.contains("shield") || p.contains("crosshair") || p.contains("/font/") || p.contains("/colormap/");
    }

    /** Reads a pack zip or folder into (path, bytes), in the zip's order. */
    public static List<PackFile> readPack(Path pack) throws IOException {
        List<PackFile> out = new ArrayList<>();
        if (Files.isDirectory(pack)) {
            try (Stream<Path> s = Files.walk(pack)) {
                for (Path p : s.filter(Files::isRegularFile).sorted().toList())
                    out.add(new PackFile(pack.relativize(p).toString().replace('\\', '/'), Files.readAllBytes(p), null));
            }
            return out;
        }
        if (Files.size(pack) > 80L * 1024 * 1024) throw new IOException("That zip is over 80 MB, which is too big to recolor here.");
        try (ZipFile z = new ZipFile(pack.toFile())) {
            var en = z.entries();
            while (en.hasMoreElements()) {
                ZipEntry e = en.nextElement();
                if (e.isDirectory()) continue;
                try (InputStream in = z.getInputStream(e)) { out.add(new PackFile(e.getName(), in.readAllBytes(), null)); }
            }
        }
        return out;
    }

    private static final class Work { PackFile e; Img cv; int index; }

    /** buildRecolor(r, file): every texture in the pack's main colour shifted to the new colour. */
    public Result buildRecolor(Path packPath) throws IOException {
        List<PackFile> entries = new ArrayList<>(readPack(packPath));
        Pattern metaRe = Pattern.compile("(^|/)pack\\.mcmeta$");
        if (entries.stream().noneMatch(e -> metaRe.matcher(e.path).find()))
            throw new IOException("No pack.mcmeta found, so this does not look like a resource pack.");
        List<Work> work = new ArrayList<>();
        Map<PackFile, Img> byEntry = new LinkedHashMap<>();
        double[] bins = new double[36];
        double weight = 0;
        long greyN = 0, colourN = 0;                     // item pixels that are grey vs clearly coloured (sampled)
        for (int idx = 0; idx < entries.size(); idx++) {
            PackFile e = entries.get(idx);
            if (progress.cancelled()) throw new CancellationException();
            if (keepAsIs(e.path)) continue;
            Img cv;
            try { cv = Img.read(e.bytes()); } catch (IOException | RuntimeException ex) { continue; }
            int[] d = cv.px;
            int step = Math.max(4, (int) Math.floor(d.length / 20000.0) * 4) / 4;
            for (int i = 0; i < d.length; i += step) {
                int p = d[i];
                if ((p >>> 24) < 40) continue;
                double[] hsl = Px.rgbToHsl(p >> 16 & 255, p >> 8 & 255, p & 255);
                if (hsl[1] > 0.2 && hsl[2] > 0.1 && hsl[2] < 0.9) { bins[(int) Math.floor(hsl[0] * 36) % 36] += hsl[1]; weight += hsl[1]; }
                if (!e.path.toLowerCase().contains("/gui/") && hsl[2] > 0.06 && hsl[2] < 0.94) {
                    if (hsl[1] < 0.12) greyN++; else if (hsl[1] > 0.2) colourN++;
                }
            }
            Work w = new Work();
            w.e = e; w.cv = cv; w.index = idx;
            work.add(w);
            byEntry.put(e, cv);
            progress.at(.3 * idx / Math.max(1, entries.size()));
        }
        if (work.isEmpty()) throw new IOException("No textures to recolor were found in that zip.");
        int top = 0;
        for (int i = 1; i < 36; i++) if (bins[i] > bins[top]) top = i;
        double srcHue = (top + 0.5) / 36;
        double[] c1 = Px.rgbToHsl(Px.hexToRgb(r.s("c1")));
        double dh = c1[0], ds = c1[1], h2 = Px.rgbToHsl(Px.hexToRgb(r.s("c2")))[0];
        // A mostly grey pack (grey / silver / black blades with small coloured bits such as brown handles): the "main colour"
        // found above would only be those small bits, so the grey parts were never recoloured. Then the grey parts take the
        // new colour (shading kept) and the coloured bits stay as they are.
        boolean greyPack = greyN > colourN * 1.5 && greyN > 200;
        boolean shift = weight > 40 && !greyPack, two = r.b("two");
        int n = 0;
        for (Work w : work) {
            if (progress.cancelled()) throw new CancellationException();
            String lp = w.e.path.toLowerCase();
            boolean gui = lp.contains("/gui/"), skyFile = lp.contains("/sky/");
            int W = w.cv.w;
            boolean touched = false;
            int[] d = w.cv.px;
            if (shift || !gui || skyFile)
                for (int i = 0; i < d.length; i++) {
                    int p = d[i];
                    if ((p >>> 24) == 0) continue;
                    double[] hsl = Px.rgbToHsl(p >> 16 & 255, p >> 8 & 255, p & 255);
                    double h = hsl[0], s = hsl[1], l = hsl[2], nh, ns;
                    double target = two ? dh + (((h2 - dh + 1.5) % 1) - 0.5) * ((double) (i % W) / Math.max(1, W - 1)) : dh;
                    if (skyFile) { if (l > 0.97 || l < 0.01) continue; nh = target; ns = ds < 0.15 ? Math.min(s, ds) : Math.max(s, ds * 0.5); }
                    else if (greyPack) {
                        if (s >= 0.12 || l > 0.96 || l < 0.03) continue;   // only the grey parts; pure black / white outlines stay
                        nh = target;
                        ns = ds < 0.15 ? ds : ds * (0.75 + 0.25 * (1 - Math.abs(l - 0.5) * 2));   // strongest in the mid tones
                    }
                    else if (shift) {
                        if (s < 0.12) continue;
                        double dd = h - srcHue;
                        dd -= Px.jr(dd);
                        if (Math.abs(dd) > 0.17) continue;
                        nh = target + dd;
                        ns = ds < 0.15 ? Math.min(s, ds) : s;
                    } else { if (l > 0.93 || l < 0.02) continue; nh = target; ns = ds < 0.15 ? ds : Math.max(s, ds * 0.7); }
                    int[] c = Px.hslToRgb(nh, ns, l);
                    d[i] = p & 0xFF000000 | Px.c8(c[0]) << 16 | Px.c8(c[1]) << 8 | Px.c8(c[2]);
                    touched = true;
                }
            if (touched) entries.set(w.index, new PackFile(w.e.path, null, w.cv));
            progress.at(.3 + .6 * (++n) / work.size());
        }
        // the pack's description becomes the new description
        for (int i = 0; i < entries.size(); i++) {
            PackFile e = entries.get(i);
            if (!metaRe.matcher(e.path).find()) continue;
            try {
                String text = new String(e.bytes(), StandardCharsets.UTF_8).replaceFirst("^﻿", "");
                Map<String, Object> j = Json.parseObject(text);
                if (j.get("pack") instanceof Map<?, ?> pk) {
                    @SuppressWarnings("unchecked") Map<String, Object> pm = (Map<String, Object>) pk;
                    pm.put("description", r.s("desc").strip().isEmpty() ? r.name() : r.s("desc").strip());
                    entries.set(i, new PackFile(e.path, Recipe.jsonPretty(j).getBytes(StandardCharsets.UTF_8), null));
                }
            } catch (RuntimeException ignored) { }
            break;
        }
        if (skinTotem()) {
            // the pack's own totem model goes, also from its overlay folders, or it would win over the figure
            entries.removeIf(e -> e.path.matches("(.*/)?assets/minecraft/(items|models/item)/totem_of_undying\\.json|(.*/)?assets/minecraft/textures/item/" + TotemFigure.PICTURE + "\\.png(\\.mcmeta)?"));
            String mp = entries.stream().filter(e -> metaRe.matcher(e.path).find()).findFirst().map(e -> e.path).orElse("pack.mcmeta");
            entries.addAll(TotemFigure.files(mp.substring(0, mp.length() - "pack.mcmeta".length()), skin, 1, 1));
        }
        out.files.addAll(entries);
        // preview pictures from the recoloured files
        String[] order = {"netherite", "diamond", "iron", "golden", "copper", "stone", "wooden", "chainmail"};
        for (String k : List.of("sword", "spear", "axe", "pickaxe", "helmet", "chestplate", "leggings", "boots"))
            for (String m : order) { Img c = find("textures/item/" + m + "_" + k + ".png"); if (c != null) { out.rep.put(k, Tex.of(c)); break; } }
        for (String[] kn : new String[][] {{"mace", "mace"}, {"totem", "totem_of_undying"}, {"pearl", "ender_pearl"}, {"apple", "golden_apple"}, {"steak", "cooked_beef"}, {"bow", "bow"}, {"trident", "trident"}}) {
            Img c = find("textures/item/" + kn[1] + ".png");
            if (c != null) out.rep.put(kn[0], Tex.of(c));
        }
        if (skinTotem()) out.rep.put("totem", Tex.of(TotemFigure.picture(skin, 48)));
        out.glintItem = find("misc/enchanted_glint_item.png");
        out.glintArmor = find("misc/enchanted_glint_armor.png");
        Img sky = find("optifine/sky/world0/custom_sky.png");
        if (sky == null) sky = find("optifine/sky/world0/sky1.png");
        if (sky != null && Math.abs((double) sky.w / sky.h - 1.5) <= 0.01) out.sky = sky;
        Img coverSrc = find("pack.png");
        if (logo != null) {
            out.cover = logo;
            boolean put = false;
            for (int i = 0; i < out.files.size(); i++)
                if (out.files.get(i).path.matches("(^|.*/)pack\\.png$")) { out.files.set(i, new PackFile(out.files.get(i).path, null, logo)); put = true; break; }
            if (!put) {
                String mp = out.files.stream().filter(f -> metaRe.matcher(f.path).find()).findFirst().map(f -> f.path).orElse("pack.mcmeta");
                out.files.add(new PackFile(mp.replaceAll("pack\\.mcmeta$", "pack.png"), null, logo));
            }
        } else if (coverSrc != null) {
            Img c = new Img(256, 256);
            c.draw(coverSrc, 0, 0, coverSrc.w, coverSrc.h, 0, 0, 256, 256);
            out.cover = c;
        } else out.cover = PackArt.cover(r, coverTexes(), false);
        progress.at(1);
        return out;
    }

    /** cvOf(suffix): the (recoloured) picture of the first file whose path ends with {@code suffix}. */
    private Img find(String suffix) {
        for (PackFile f : out.files) {
            if (!f.path.toLowerCase().endsWith(suffix)) continue;
            if (f.img != null) return f.img;
            try { return Img.read(f.bytes()); } catch (IOException | RuntimeException e) { return null; }
        }
        return null;
    }

    // ------------------------------------------------------------------ zip

    /** makeZip(files): STORE entries (PNGs are compressed already), UTF-8 names, encoded as it goes. */
    public static long writeZip(List<PackFile> files, OutputStream os, Progress progress) throws IOException {
        if (progress == null) progress = Progress.NONE;
        CountingOut count = new CountingOut(os);
        try (ZipOutputStream z = new ZipOutputStream(count, StandardCharsets.UTF_8)) {
            z.setMethod(ZipOutputStream.STORED);
            java.util.Set<String> seen = new java.util.HashSet<>();
            for (int i = 0; i < files.size(); i++) {
                if (progress.cancelled()) throw new CancellationException();
                PackFile f = files.get(i);
                if (!seen.add(f.path)) continue;
                byte[] data = f.bytes();
                ZipEntry e = new ZipEntry(f.path);
                CRC32 crc = new CRC32();
                crc.update(data);
                e.setSize(data.length);
                e.setCompressedSize(data.length);
                e.setCrc(crc.getValue());
                e.setTime(315532800000L);
                z.putNextEntry(e);
                z.write(data);
                z.closeEntry();
                progress.at((i + 1.0) / files.size());
            }
        }
        return count.n;
    }

    public static byte[] zipBytes(List<PackFile> files) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        writeZip(files, b, null);
        return b.toByteArray();
    }

    private static final class CountingOut extends java.io.FilterOutputStream {
        long n;
        CountingOut(OutputStream o) { super(o); }
        @Override public void write(int b) throws IOException { out.write(b); n++; }
        @Override public void write(byte[] b, int off, int len) throws IOException { out.write(b, off, len); n += len; }
    }
}
