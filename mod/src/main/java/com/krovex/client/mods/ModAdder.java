package com.krovex.client.mods;

import com.krovex.client.mods.ModEntry.Dep;
import com.krovex.client.mods.ModEntry.Part;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.fabricmc.loader.api.metadata.ModDependency;

/**
 * Copies mod jars dropped on the window into the mods folder. Every file is checked first, also for the things that would
 * keep the game from starting next time (wrong Minecraft version, a needed mod that is not there, a mod that refuses this one). Works on files: call it
 * off the render thread.
 */
public final class ModAdder {
    private ModAdder() {}

    /** What happened to one dropped file, in words for the player. */
    public record Result(boolean added, String text) {}

    /** {@code by} (a mod's name) does not run together with these versions of {@code id}. */
    record Refusal(String by, String id, List<String> ranges) {}

    public static List<Result> add(List<Path> dropped) {
        Map<String, String> have = new HashMap<>();
        List<Refusal> refusals = new ArrayList<>();
        for (ModContainer c : FabricLoader.getInstance().getAllMods()) {
            String v = c.getMetadata().getVersion().getFriendlyString();
            have.put(c.getMetadata().getId(), v);
            for (String p : c.getMetadata().getProvides()) have.putIfAbsent(p, v);
            for (ModDependency d : c.getMetadata().getDependencies())
                if (d.getKind() == ModDependency.Kind.BREAKS)
                    refusals.add(new Refusal(c.getMetadata().getName(), d.getModId(), d.getVersionRequirements().stream().map(Object::toString).toList()));
        }
        return add(dropped, ModCatalog.folder(), have, refusals);
    }

    /** {@code have} = id to version of everything the game runs. */
    static List<Result> add(List<Path> dropped, Path folder, Map<String, String> have, List<Refusal> refusals) {
        List<Result> out = new ArrayList<>();
        Map<Path, ModFiles.ModFile> good = new LinkedHashMap<>();
        Map<String, String> next = new HashMap<>(have);                     // what the game will run after a restart
        Map<String, String> there = inFolder(folder, have, next);           // id to the words "already ..." uses
        for (Path f : dropped) {
            String no = check(f, folder, have, there, good, refusals);
            if (no != null) out.add(new Result(false, no));
        }
        // a mod may need another one of the same drop; when that one is refused, this one is too
        for (boolean again = true; again; ) {
            again = false;
            Map<String, String> with = new HashMap<>(next);
            good.values().forEach(m -> bring(m.entry(), with));
            for (var it = good.entrySet().iterator(); it.hasNext(); ) {
                ModEntry e = it.next().getValue().entry();
                String need = missing(e, with);
                if (need == null) continue;
                out.add(new Result(false, e.name + " needs " + need + ". Drop both files together."));
                it.remove();
                again = true;
            }
        }
        for (var g : good.entrySet()) out.add(copy(g.getKey(), folder, g.getValue().entry()));
        return out;
    }

    /** Why this file cannot be added, or null (it is then in {@code good}). */
    private static String check(Path f, Path folder, Map<String, String> have, Map<String, String> there, Map<Path, ModFiles.ModFile> good, List<Refusal> refusals) {
        String file = f.getFileName() == null ? f.toString() : f.getFileName().toString();
        if (Files.isDirectory(f)) return file + " is a folder. Drop the .jar files from it.";
        if (!file.toLowerCase(Locale.ROOT).endsWith(".jar")) return file + " is not a mod file (.jar).";
        ModFiles.ModFile m;
        try {
            m = ModFiles.read(f);
        } catch (IOException e) {
            return file + " is damaged or not a mod.";
        }
        if (m == null) {
            String loader = ModFiles.otherLoader(f);
            return loader == null ? file + " is not a Fabric mod." : file + " is made for " + loader + ". This game runs Fabric mods.";
        }
        ModEntry e = m.entry();
        if ("server".equals(m.environment())) return e.name + " only works on servers.";
        if (have.containsKey(e.id)) return e.name + " is already installed (" + have.get(e.id) + ").";
        if (there.containsKey(e.id)) return e.name + there.get(e.id);
        if (Files.exists(folder.resolve(file))) return "The mods folder already has a file called " + file + ".";
        if (good.values().stream().anyMatch(g -> g.entry().id.equals(e.id))) return e.name + " was dropped twice.";
        for (Dep d : e.depends) {
            String built = ModEntry.BUILT_IN.get(d.id()), v = have.get(d.id());
            if (built == null || v == null || ModFiles.fits(d.ranges(), v, true)) continue;
            return e.name + " needs " + built + " " + ModText.range(d.ranges()) + ". This game has " + v + ".";
        }
        for (Dep d : m.breaks()) {
            String v = have.get(d.id());
            if (v != null && ModFiles.fits(d.ranges(), v, false)) return e.name + " does not work together with " + d.id() + " " + v + ".";
        }
        for (Refusal r : refusals) if (refuses(r, e)) return e.name + " does not work together with " + r.by() + ".";
        for (ModFiles.ModFile g : good.values()) {                          // two files of the same drop
            for (Dep d : g.breaks()) if (refuses(new Refusal(g.entry().name, d.id(), d.ranges()), e)) return e.name + " does not work together with " + g.entry().name + ".";
            for (Dep d : m.breaks()) if (refuses(new Refusal(e.name, d.id(), d.ranges()), g.entry())) return e.name + " does not work together with " + g.entry().name + ".";
        }
        good.put(f, m);
        return null;
    }

    private static boolean refuses(Refusal r, ModEntry e) {
        return (r.id().equals(e.id) || e.provides.contains(r.id())) && ModFiles.fits(r.ranges(), e.version, false);
    }

    private static void bring(ModEntry e, Map<String, String> with) {
        with.putIfAbsent(e.id, e.version);
        for (String p : e.provides) with.putIfAbsent(p, e.version);
        for (Part p : e.inside) with.putIfAbsent(p.id(), p.version());
    }

    private static String missing(ModEntry e, Map<String, String> with) {
        for (Dep d : e.depends) {
            if (ModEntry.BUILT_IN.containsKey(d.id())) continue;
            String v = with.get(d.id()), range = ModText.range(d.ranges());
            if (v == null) return d.id() + (range.isEmpty() ? "" : " " + range) + ", which is not installed";
            if (!ModFiles.fits(d.ranges(), v, true)) return d.id() + " " + range + ", but you have " + v;
        }
        return null;
    }

    /** Mods in the folder that do not run: turned off, or added a moment ago (these also go into {@code next}). */
    private static Map<String, String> inFolder(Path folder, Map<String, String> have, Map<String, String> next) {
        Map<String, String> m = new HashMap<>();
        try (Stream<Path> s = Files.list(folder)) {
            for (Path f : s.toList()) {
                String n = f.getFileName().toString().toLowerCase(Locale.ROOT);
                boolean off = n.endsWith(".jar.disabled");
                if (!off && !n.endsWith(".jar")) continue;
                try {
                    ModFiles.ModFile mod = ModFiles.read(f);
                    if (mod == null || have.containsKey(mod.entry().id)) continue;
                    if (!off) bring(mod.entry(), next);
                    m.put(mod.entry().id, off ? " is already in the mods folder, but turned off." : " is already in the mods folder. Restart the game to load it.");
                } catch (IOException ignored) {
                    // unreadable files cannot be the same mod
                }
            }
        } catch (IOException ignored) {
            // no folder yet
        }
        return m;
    }

    private static Result copy(Path from, Path folder, ModEntry e) {
        Path part = null;
        try {
            Files.createDirectories(folder);
            part = Files.createTempFile(folder, "krovex-", ".part");           // never a half copied .jar in the folder
            Files.copy(from, part, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            Files.setLastModifiedTime(part, FileTime.fromMillis(System.currentTimeMillis()));   // the copy keeps the old date, and the list looks for new files
            Files.move(part, folder.resolve(from.getFileName().toString()));
            return new Result(true, e.name + " " + e.version + " is added.");
        } catch (IOException | SecurityException ex) {
            try { if (part != null) Files.deleteIfExists(part); } catch (IOException ignored) { /* a small leftover, not a mod */ }
            return new Result(false, e.name + " could not be copied into the mods folder.");
        }
    }
}
