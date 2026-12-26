package com.krovex.client.packmaker;

import com.krovex.client.KrovexConfigPaths;
import com.krovex.client.gui.kx.Kx;
import com.krovex.client.stats.KxStats;
import com.krovex.theme.json.Json;
import net.minecraft.client.MinecraftClient;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.MemoryCacheImageOutputStream;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletionException;
import java.util.stream.Stream;

/**
 * The Pack Maker's state and work, shared by the menu page and the Try-it banner: the recipe being edited, the live
 * preview (built off the render thread from exactly the pictures that go in the zip), making / saving / turning on
 * packs with progress and Cancel, pack lines, and saved recipes in config/krovex-client/pack-maker/. Kept for the
 * session so closing and reopening the menu keeps what you were making.
 */
public final class PackMaker {
    private PackMaker() {}

    public static Recipe r = new Recipe();
    public static int step;
    public static boolean recolor;
    public static Path pick;
    /** Mix: the pack each part comes from (a part that is missing keeps Minecraft's own look). Kept out of the recipe: a mix is never shared. */
    public static boolean mix;
    public static final Map<PackMix.Part, Path> mixParts = new java.util.EnumMap<>(PackMix.Part.class);
    /** The chosen logo (256 x 256), or null. Its data URL is in the recipe's "logo". */
    public static Img logo;
    public static final Map<String, Path> soundFiles = new HashMap<>();
    public static String code = "";
    public static final boolean[] line = new boolean[Recipe.PRESETS.size()];
    static { for (int i = 0; i < 6; i++) line[i] = true; }

    /** Restores every Pack Maker setting (Reset to default). Packs already made are not touched. */
    public static void reset() {
        r = new Recipe();
        step = 0;
        start("new");
        pick = null;
        mixParts.clear();
        logo = null;
        soundFiles.clear();
        code = "";
        for (int i = 0; i < line.length; i++) line[i] = i < 6;
        made = null;
    }

    /** Where the pack starts from: "new", "recolor" or "mix". */
    public static void start(String way) {
        recolor = way.equals("recolor");
        mix = way.equals("mix");
        if (mix) scanMix();
    }

    public static String start() { return mix ? "mix" : recolor ? "recolor" : "new"; }

    public static Path packDir() { return MinecraftClient.getInstance().getResourcePackDir(); }
    public static Path recipeDir() { return KrovexConfigPaths.configDir().resolve("pack-maker"); }

    /** The skin for "Totem: my skin": your account's own, or null while it is loading or when there is none (offline account). Render thread. */
    public static TotemFigure.Skin skin() {
        return com.krovex.client.gui.kx.KxAccount.defaultSkin() ? null
                : com.krovex.client.visuals.SkinPixels.read(com.krovex.client.gui.kx.KxAccount.skin(), true);
    }

    /** The skin when the pack being made asks for it. */
    private static TotemFigure.Skin wantedSkin() { return r.b("totemSkin") ? skin() : null; }

    // ------------------------------------------------------------------ live preview

    /** The pictures on the right of the page. */
    public static final class Preview {
        public PmPic cover, sky;
        public final Map<String, PmPic> items = new LinkedHashMap<>(), glint = new LinkedHashMap<>();
        /** Mix: a picture of each picked part. */
        public final Map<PackMix.Part, PmPic> parts = new java.util.EnumMap<>(PackMix.Part.class);
        public int textures;
        public boolean hasGlint;
        void upload() {
            for (PmPic p : all()) p.upload();
        }
        List<PmPic> all() {
            List<PmPic> l = new ArrayList<>(items.values());
            l.addAll(glint.values());
            l.addAll(parts.values());
            if (cover != null) l.add(cover);
            if (sky != null) l.add(sky);
            return l;
        }
        void free() { for (PmPic p : all()) p.free(); }
    }

    public static Preview preview;
    public static String previewError;
    private static String wantKey = "", builtKey = "", runningKey;
    private static long changedAt;

    private static String key() {
        String logo = r.s("logo");
        Recipe k = r;
        if (logo.length() > 64) { k = r.copy(); k.set("logo", "#" + logo.length() + ":" + logo.hashCode()); }
        return Recipe.jsonCompact(k.diff()) + "|" + recolor + "|" + pick + "|" + soundFiles + (mix ? "|" + mixParts : "")
                + (r.b("totemSkin") ? "|" + System.identityHashCode(skin()) : "");
    }

    /** Called every frame the page is drawn: rebuilds the preview a moment after the settings stop changing. */
    public static void tickPreview() {
        String k = key();
        long now = System.currentTimeMillis();
        if (!k.equals(wantKey)) { wantKey = k; changedAt = now; }
        if (runningKey != null || k.equals(builtKey) || now - changedAt < 300) return;
        if (recolor && pick == null) { builtKey = k; freePreview(); return; }
        runningKey = k;
        Recipe rc = r.copy();
        boolean rec = recolor;
        Path src = pick;
        Img lg = logo;
        TotemFigure.Skin me = wantedSkin();
        Map<PackMix.Part, Path> parts = mix ? new java.util.EnumMap<>(mixParts) : null;
        Thread th = new Thread(() -> {
            Preview p = null;
            String err = null;
            try {
                Vanilla v = VanillaGame.get().join();
                PackBuilder b = new PackBuilder(rc, v, lg, Map.of(), PackBuilder.Progress.NONE).skin(me);
                PackBuilder.Result res = parts != null ? PackMix.build(parts, rc, v, lg, me, true, PackBuilder.Progress.NONE) : rec ? b.buildRecolor(src) : b.buildStarter();
                p = picturesOf(res);
            } catch (IOException | RuntimeException e) {
                Throwable c = e instanceof CompletionException && e.getCause() != null ? e.getCause() : e;
                err = c.getMessage() == null ? "Could not make the preview." : c.getMessage();
            }
            Preview fp = p;
            String fe = err;
            MinecraftClient.getInstance().execute(() -> {
                runningKey = null;
                builtKey = k;
                previewError = fe;
                if (fp != null && !(MinecraftClient.getInstance().currentScreen instanceof com.krovex.client.gui.kx.menu.KxMenuScreen)) {
                    fp.free();                  // the menu closed while it was being made: nothing to show it in
                    builtKey = "";
                    return;
                }
                if (fp != null) {
                    fp.upload();
                    if (preview != null) preview.free();
                    preview = fp;
                }
            });
        }, "krovex-pack-maker-preview");
        th.setDaemon(true);
        th.start();
    }

    /** Frees every preview texture (the menu closed). The next visit rebuilds them. */
    public static void freePreview() {
        if (preview != null) preview.free();
        preview = null;
        builtKey = "";
        freeSamples();
    }

    // ------------------------------------------------------------------ mix

    /** The player's packs and what each has, newest look; empty until the first look is done. */
    public static List<PackMix.Pack> mixPacks = List.of();
    private static boolean looking;
    public static boolean lookingAtPacks() { return looking; }

    /** Looks through the resourcepacks folder on its own thread (it can hold more than a hundred packs). */
    public static void scanMix() {
        if (looking) return;
        looking = true;
        Path dir = packDir();
        Thread th = new Thread(() -> {
            List<PackMix.Pack> found;
            try { found = PackMix.scan(dir); } catch (RuntimeException e) { found = List.of(); }
            List<PackMix.Pack> packs = found;
            MinecraftClient.getInstance().execute(() -> {
                looking = false;
                mixPacks = packs;
                mixParts.values().removeIf(p -> !Files.exists(p));
            });
        }, "krovex-pack-maker-scan");
        th.setDaemon(true);
        th.setPriority(Thread.MIN_PRIORITY);
        th.start();
    }

    /** Small pictures of single packs for the list you pick from: read one after another in the background, only when they show. */
    private static final Map<String, PmPic> SAMPLES = new HashMap<>();
    private static final java.util.concurrent.ExecutorService SAMPLER = java.util.concurrent.Executors.newSingleThreadExecutor(run -> {
        Thread th = new Thread(run, "krovex-pack-maker-samples");
        th.setDaemon(true);
        return th;
    });
    private static int samplesOf;                // goes up when the list closes: older pictures are not kept

    /** The picture of a pack's part, or null while it is being read (or when the pack has none to show). */
    public static PmPic sample(Path pack, PackMix.Part part) {
        String k = part + "|" + pack;
        if (SAMPLES.containsKey(k)) return SAMPLES.get(k);
        SAMPLES.put(k, null);
        int list = samplesOf;
        SAMPLER.execute(() -> {
            if (list != samplesOf) return;
            Tex t = PackMix.sample(pack, part);
            if (t == null) return;
            PmPic pic = PmPic.of(t);
            MinecraftClient.getInstance().execute(() -> {
                if (list != samplesOf) { pic.free(); return; }
                pic.upload();
                SAMPLES.put(k, pic);
            });
        });
        return null;
    }

    public static void freeSamples() {
        samplesOf++;
        for (PmPic p : SAMPLES.values()) if (p != null) p.free();
        SAMPLES.clear();
    }

    public static final List<String> LINEUP = List.of("sword", "spear", "mace", "axe", "pickaxe", "bow", "trident", "helmet", "chestplate", "totem", "pearl", "apple", "steak",
            "crossbow", "arrow", "elytra", "crystal", "charge", "rod", "shovel", "hoe");
    public static final List<String> GLINT_ITEMS = List.of("sword", "spear", "mace", "axe", "helmet", "chestplate");

    private static Preview picturesOf(PackBuilder.Result res) {
        Preview p = new Preview();
        p.textures = res.textures();
        if (res.cover != null) p.cover = PmPic.of(PackArt.scaled(res.cover, 192, 192));
        if (res.sky != null) p.sky = PmPic.of(PackArt.skySwatch(res.sky, 208, 96));
        for (PackMix.Part part : PackMix.Part.values()) {         // a mix shows what was picked first
            Tex t = res.rep.get("part:" + part);
            if (t == null) continue;
            p.parts.put(part, PmPic.of(t));
            if (part.lineup.isEmpty()) p.items.put(part.label, PmPic.of(t));
            else if (res.rep.get(part.lineup) instanceof Tex own) p.items.put(part.lineup, PmPic.of(own));
        }
        for (String k : LINEUP) { Tex t = res.rep.get(k); if (t != null && !p.items.containsKey(k)) p.items.put(k, PmPic.of(t)); }
        p.hasGlint = res.glintItem != null;
        if (res.glintItem != null)
            for (String k : GLINT_ITEMS) {
                Tex t = res.rep.get(k);
                if (t == null) continue;
                Img g = (k.equals("helmet") || k.equals("chestplate")) && res.glintArmor != null ? res.glintArmor : res.glintItem;
                p.glint.put(k, PmPic.of(glintStrip(t, g), 48, 128.0 / 22 / 48));
            }
        return p;
    }

    /** drawItem with glint: the glint texture scrolls over the item (additive, masked by the item), 48 frames of one loop. */
    static Img glintStrip(Tex item, Img g) {
        int S = 64, F = 48, tile = 128, w = item.w();
        Img out = new Img(S, S * F);
        for (int f = 0; f < F; f++) {
            double off = (double) f * tile / F;
            for (int y = 0; y < S; y++)
                for (int x = 0; x < S; x++) {
                    int p = item.img().px[(y * w / S) * w + x * w / S];
                    int a = p >>> 24;
                    if (a == 0) continue;
                    int gx = (int) (Math.floorMod((int) Math.floor(x - off), tile) * (long) g.w / tile);
                    int gy = (int) (Math.floorMod((int) Math.floor(y - off * 0.5), tile) * (long) g.h / tile);
                    int q = g.px[Math.min(g.h - 1, gy) * g.w + Math.min(g.w - 1, gx)];
                    double k = 0.75 * a / 255.0;
                    int r = Math.min(255, (p >> 16 & 255) + (int) ((q >> 16 & 255) * k));
                    int gg = Math.min(255, (p >> 8 & 255) + (int) ((q >> 8 & 255) * k));
                    int b = Math.min(255, (p & 255) + (int) ((q & 255) * k));
                    out.px[(f * S + y) * S + x] = a << 24 | r << 16 | gg << 8 | b;
                }
        }
        return out;
    }

    // ------------------------------------------------------------------ making packs

    /** A running make (one pack or a line): title, progress 0..1, Cancel. */
    public static final class Job {
        public volatile String title;
        public volatile double pct;
        public volatile boolean cancelled;
        Job(String title) { this.title = title; }
        PackBuilder.Progress span(double from, double to) {
            return new PackBuilder.Progress() {
                public void at(double f) { pct = from + (to - from) * Math.clamp(f, 0, 1); }
                public boolean cancelled() { return cancelled; }
            };
        }
    }

    public static volatile Job job;

    /** The "Saved to resourcepacks" card. */
    public record Made(String text) {}
    public static Made made;

    /** The "Replace <name>?" question. */
    public record Ask(String title, Runnable yes) {}
    public static Ask ask;

    public static boolean busy() { return job != null; }

    /** Make pack / Make and turn on / Try it. */
    public static void make(boolean turnOn, boolean tryIt) {
        if (busy()) return;
        if (recolor && pick == null) { Kx.toast("Pick a pack to recolor in step 2 first"); return; }
        if (mix && mixParts.isEmpty() && wantedSkin() == null) { Kx.toast("Pick a pack for at least one part first"); return; }
        String file = r.fileName();
        Path target = packDir().resolve(file);
        Runnable go = () -> startMake(turnOn, tryIt, Files.exists(target));
        if (Files.exists(target)) ask = new Ask("Replace " + r.name() + "?", go);
        else go.run();
    }

    private static void startMake(boolean turnOn, boolean tryIt, boolean existed) {
        ask = null;
        made = null;
        Recipe rc = r.copy();
        boolean rec = recolor;
        Path src = pick;
        Img lg = logo;
        TotemFigure.Skin me = wantedSkin();
        Map<PackMix.Part, Path> parts = mix ? new java.util.EnumMap<>(mixParts) : null;
        Map<String, Path> sf = new HashMap<>(soundFiles);
        String name = rc.name(), file = rc.fileName();
        Job j = new Job("Making " + name);
        job = j;
        Thread th = new Thread(() -> {
            try {
                Vanilla v = VanillaGame.get().join();
                PackBuilder b = new PackBuilder(rc, v, lg, sf, j.span(0, .55)).skin(me);
                PackBuilder.Result res = parts != null ? PackMix.build(parts, rc, v, lg, me, false, j.span(0, .55)) : rec ? b.buildRecolor(src) : b.buildStarter();
                Path target = packDir().resolve(file);
                long size = save(res.files, target, j.span(.55, 1));
                int files = res.files.size();
                String ver = parts != null ? "1.21.11" : rc.verLabel();
                MinecraftClient.getInstance().execute(() -> {
                    job = null;
                    if (tryIt) {
                        List<String> before = enabledNow();
                        made = new Made(files + " files, " + mb(size) + " MB, for Minecraft " + ver + ". Trying it now.");
                        if (!turnOnFirst(file)) return;
                        PackTry.begin(name, file, before, existed ? null : target);
                        MinecraftClient.getInstance().setScreen(null);   // Try it: straight into the game (not back to the screen the menu came from)
                        return;
                    }
                    KxStats.packMade();
                    boolean on = turnOn && turnOnFirst(file);
                    made = new Made(files + " files, " + mb(size) + " MB, for Minecraft " + ver + (on ? ". Turned on." : ". Saved, not turned on."));
                    Kx.toast(on ? name + " made and turned on" : name + " saved to resourcepacks");
                });
            } catch (Throwable e) {
                fail(e);
            }
        }, "krovex-pack-maker");
        th.setDaemon(true);
        th.start();
    }

    /** Make line: one pack per ticked colour, each its own zip in resourcepacks. */
    public static void makeLine() {
        if (busy()) return;
        List<Recipe.Preset> picks = new ArrayList<>();
        for (int i = 0; i < line.length; i++) if (line[i]) picks.add(Recipe.PRESETS.get(i));
        if (picks.isEmpty()) { Kx.toast("Tick at least one colour"); return; }
        if (recolor || mix) { Kx.toast("A line is built from New pack. Switch the starting point in step 2."); return; }
        List<Recipe> recipes = new ArrayList<>();
        for (Recipe.Preset p : picks) {
            Recipe q = r.copy();
            q.set("c1", p.c1());
            q.set("c2", p.c2() != null ? p.c2() : r.s("c2"));
            q.set("two", p.two());
            q.set("sky", r.s("sky").equals("off") ? "off" : p.sky());
            q.set("name", p.theme() + " " + (r.b("animated") ? "animated" : r.label("type").toLowerCase(java.util.Locale.ROOT)) + " pack");
            q.set("desc", "");
            recipes.add(q);
        }
        List<String> existing = recipes.stream().map(Recipe::name).filter(n -> Files.exists(packDir().resolve(Recipe.fileName(n)))).toList();
        Runnable go = () -> startLine(recipes);
        if (!existing.isEmpty())
            ask = new Ask("Replace " + existing.getFirst() + (existing.size() > 1 ? " and " + (existing.size() - 1) + " more" : "") + "?", go);
        else go.run();
    }

    private static void startLine(List<Recipe> recipes) {
        ask = null;
        made = null;
        Img lg = logo;
        TotemFigure.Skin me = wantedSkin();
        Map<String, Path> sf = new HashMap<>(soundFiles);
        Job j = new Job("Making line (1 of " + recipes.size() + ")");
        job = j;
        Thread th = new Thread(() -> {
            try {
                Vanilla v = VanillaGame.get().join();
                long total = 0;
                int n = recipes.size();
                for (int i = 0; i < n; i++) {
                    Recipe q = recipes.get(i);
                    double a = (double) i / n, b = (i + 1.0) / n;
                    var res = new PackBuilder(q, v, lg, sf, j.span(a, a + (b - a) * .55)).skin(me).buildStarter();
                    total += save(res.files, packDir().resolve(q.fileName()), j.span(a + (b - a) * .55, b));
                    MinecraftClient.getInstance().execute(KxStats::packMade);
                    if (i + 1 < n) j.title = "Making line (" + (i + 2) + " of " + n + ")";
                }
                long size = total;
                String ver = r.verLabel();
                MinecraftClient.getInstance().execute(() -> {
                    job = null;
                    made = new Made(n + " packs, " + mb(size) + " MB, for Minecraft " + ver + ". Saved, not turned on.");
                    Kx.toast(n + " packs saved to resourcepacks");
                });
            } catch (Throwable e) {
                fail(e);
            }
        }, "krovex-pack-maker-line");
        th.setDaemon(true);
        th.start();
    }

    public static String jobTitle() { Job j = job; return j == null ? "" : j.title; }

    public static void cancel() {
        Job j = job;
        if (j != null) j.cancelled = true;
    }

    private static void fail(Throwable e) {
        Throwable c = e;
        while ((c instanceof CompletionException || c instanceof java.util.concurrent.ExecutionException) && c.getCause() != null) c = c.getCause();
        boolean stopped = c instanceof CancellationException;
        String msg = stopped ? "Stopped. Nothing was saved." : c.getMessage() == null ? "Something went wrong while making the pack." : c.getMessage();
        if (!stopped) org.slf4j.LoggerFactory.getLogger("krovex-pack-maker").warn("Pack Maker could not make a pack", c);
        MinecraftClient.getInstance().execute(() -> { job = null; Kx.toast(stopped, msg); });
    }

    /** Writes the zip to a temporary file first, then moves it into resourcepacks (an unfinished zip never shows up). */
    private static long save(List<PackBuilder.PackFile> files, Path target, PackBuilder.Progress p) throws IOException {
        Path dir = recipeDir();
        Files.createDirectories(dir);
        Files.createDirectories(target.getParent());
        Path tmp = Files.createTempFile(dir, "making-", ".tmp");
        try {
            long size;
            try (var os = Files.newOutputStream(tmp)) { size = PackBuilder.writeZip(files, os, p); }
            if (p.cancelled()) throw new CancellationException();
            try {
                try { Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE); }
                catch (AtomicMoveNotSupportedException e) { Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING); }
            } catch (IOException e) {
                throw new IOException("Could not save " + target.getFileName() + ". If that pack is turned on, turn it off in Textures and try again.");
            }
            return size;
        } finally {
            Files.deleteIfExists(tmp);
        }
    }

    static String mb(long bytes) { return String.format(java.util.Locale.ROOT, "%.1f", Math.max(0.1, bytes / 1048576.0)); }

    static List<String> enabledNow() { return new ArrayList<>(MinecraftClient.getInstance().getResourcePackManager().getEnabledIds()); }

    /** Puts the pack first in the selected packs (top priority) and reloads resources. */
    static boolean turnOnFirst(String file) {
        var mc = MinecraftClient.getInstance();
        var mgr = mc.getResourcePackManager();
        mgr.scanPacks();
        String id = "file/" + file;
        if (mgr.getProfile(id) == null) { Kx.toastFailed("The game did not find " + file + " in resourcepacks"); return false; }
        List<String> before = new ArrayList<>(mgr.getEnabledIds());
        List<String> en = new ArrayList<>(before);
        en.remove(id);
        en.add(id);
        mgr.setEnabledProfiles(en);
        mc.options.refreshResourcePacks(mgr);
        if (before.equals(new ArrayList<>(mgr.getEnabledIds()))) mc.reloadResources();      // same list, new file: reload anyway
        return true;
    }

    public static void openFolder() {
        try { Files.createDirectories(packDir()); net.minecraft.util.Util.getOperatingSystem().open(packDir()); }
        catch (Exception e) { Kx.toastFailed("Could not open the folder"); }
    }

    // ------------------------------------------------------------------ recipes

    public static void apply(Map<String, Object> o) {
        r = Recipe.apply(o);
        start("new");
        pick = null;
        logo = null;
        String data = r.s("logo");
        if (!data.isEmpty()) {
            try {
                byte[] bytes = Base64.getDecoder().decode(data.substring(data.indexOf(',') + 1));
                logo = PackArt.scaled(Img.read(bytes), 256, 256);
            } catch (IOException | RuntimeException e) { logo = null; r.set("logo", ""); }
        }
    }

    public record Saved(String name, Path file) {}

    public static List<Saved> saved() {
        List<Saved> out = new ArrayList<>();
        try (Stream<Path> s = Files.list(recipeDir())) {
            for (Path p : s.filter(f -> f.getFileName().toString().endsWith(".json")).sorted(Comparator.comparingLong(PackMaker::time).reversed()).toList()) {
                try {
                    Map<String, Object> o = Recipe.clean(Json.parse(Files.readString(p, StandardCharsets.UTF_8)));
                    out.add(new Saved(o.get("name") instanceof String n && !n.isBlank() ? n : "My pack", p));
                } catch (IOException | RuntimeException ignored) { }
            }
        } catch (IOException | RuntimeException ignored) { }
        return out;
    }

    private static long time(Path p) { try { return Files.getLastModifiedTime(p).toMillis(); } catch (IOException e) { return 0; } }

    /** Save on this device: config/krovex-client/pack-maker/&lt;name&gt; recipe.json (a recipe file the website also opens). */
    public static void saveHere() {
        try {
            Files.createDirectories(recipeDir());
            Path f = recipeDir().resolve(r.fileName().replaceAll("\\.zip$", " recipe.json"));
            Files.writeString(f, Recipe.jsonPretty(r.diff()), StandardCharsets.UTF_8);
            Kx.toast("Recipe saved");
        } catch (IOException e) {
            Kx.toastFailed("Could not save the recipe");
        }
    }

    public static boolean load(Path file) {
        try {
            apply(Recipe.clean(Json.parse(Files.readString(file, StandardCharsets.UTF_8))));
            return true;
        } catch (IOException | RuntimeException e) {
            return false;
        }
    }

    /** The logo's data URL as the web version stores it: 128 x 128 PNG, or JPEG when the PNG is too long. */
    static String logoData(Img square) {
        Img sm = PackArt.scaled(square, 128, 128);
        String data = "data:image/png;base64," + Base64.getEncoder().encodeToString(sm.png());
        if (data.length() <= 90000) return data;
        try {
            BufferedImage rgb = new BufferedImage(128, 128, BufferedImage.TYPE_INT_RGB);
            var g = rgb.createGraphics();
            g.setColor(java.awt.Color.BLACK);
            g.fillRect(0, 0, 128, 128);
            g.drawImage(sm.img, 0, 0, null);
            g.dispose();
            ImageWriter w = ImageIO.getImageWritersByFormatName("jpeg").next();
            ImageWriteParam param = w.getDefaultWriteParam();
            param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            param.setCompressionQuality(0.85f);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            try (var ios = new MemoryCacheImageOutputStream(out)) { w.setOutput(ios); w.write(null, new IIOImage(rgb, null, null), param); }
            w.dispose();
            return "data:image/jpeg;base64," + Base64.getEncoder().encodeToString(out.toByteArray());
        } catch (IOException | RuntimeException e) {
            return data;
        }
    }

    /** Sets the logo from a picture file (off the render thread). Returns an error message or null. */
    public static String setLogo(Path file) {
        try {
            Img src = Img.read(Files.readAllBytes(file));
            Img sq = PackArt.squareCrop(src, 256);
            String data = logoData(sq);
            MinecraftClient.getInstance().execute(() -> { logo = sq; r.set("logo", data); });
            return null;
        } catch (IOException | RuntimeException e) {
            return "That file is not a picture the game can open. Try a PNG or JPG.";
        }
    }

    public static void clearLogo() { logo = null; r.set("logo", ""); }
}
