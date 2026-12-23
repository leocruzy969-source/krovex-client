package com.krovex.launcher.ui.screens;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipInputStream;

/**
 * The crash popup's "turn this mod off" helper. Finds the jar in the instance's mods folder that holds the mod a crash
 * started in (its own fabric.mod.json id or "provides", else the one jar that bundles it as jar-in-jar), and turns it
 * off the same way the Content tab's switch does: the file gets ".disabled" added to its name, nothing is deleted.
 * Never offered for Krovex Client, Fabric API, known library mods or a mod another enabled mod needs ("depends").
 */
final class CrashMods {
    private CrashMods() {}

    /** A mod jar the popup may turn off. {@code bundledIn} is true when the crash id was found inside this jar. */
    record Target(Path file, String id, String name, boolean bundledIn) {}

    /** Mods many others need: turning them off would stop the game from loading at all. */
    private static final Set<String> LIBRARIES = Set.of(
            "krovex-client", "minecraft", "java", "fabricloader", "fabric", "fabric-api", "fabric-api-base", "quilted_fabric_api",
            "fabric-language-kotlin", "fabric_language_kotlin", "mixinextras", "mixinsquared", "cloth-config", "cloth-config2",
            "cloth-basic-math", "yet_another_config_lib_v3", "yacl", "architectury", "owo", "owo-lib", "geckolib",
            "playeranimator", "player-animator", "trinkets", "accessories", "forgeconfigapiport", "puzzleslib", "balm",
            "collective", "resourcefulconfig", "resourcefullib", "midnightlib", "oneconfig", "polycompose", "konkrete",
            "fzzy_config", "lithostitched", "bookshelf", "framework", "moonlight", "creativecore", "libipn", "satin",
            "iceberg", "prism", "placeholder-api", "fabric-permissions-api-v0", "cardinal-components", "kotlinforforge",
            "modmenu", "indium", "terrablender", "supermartijn642corelib", "lambdynamicslib", "spruceui");

    static boolean library(String id) {
        String l = id.toLowerCase(Locale.ROOT);
        return LIBRARIES.contains(l) || l.startsWith("fabric-") || l.startsWith("fabric_") || l.startsWith("cardinal-components")
                || l.startsWith("krovex");
    }

    /** One jar's fabric.mod.json, the parts we use. */
    private record Info(String id, String name, Set<String> provides, Set<String> depends, Set<String> nested) {}

    /**
     * The enabled jar in {@code <gameDir>/mods} to turn off for a crash that started in {@code culprit}, or null when
     * there is none we should offer (unknown id, Krovex, a library, needed by another mod, bundled in several jars).
     */
    static Target find(Path gameDir, String culprit) {
        if (culprit == null || culprit.isBlank() || library(culprit)) return null;
        Path mods = gameDir.resolve("mods");
        if (!Files.isDirectory(mods)) return null;
        Map<Path, Info> jars = new HashMap<>();
        try (var files = Files.list(mods)) {
            for (Path file : (Iterable<Path>) files::iterator) {
                String n = file.getFileName().toString().toLowerCase(Locale.ROOT);
                if (!n.endsWith(".jar") || !Files.isRegularFile(file)) continue;    // only enabled jars
                Info info = read(file);
                if (info != null) jars.put(file, info);
            }
        } catch (IOException | RuntimeException error) {
            return null;
        }
        Path match = null;
        boolean bundled = false;
        for (var e : jars.entrySet()) {
            Info i = e.getValue();
            if (culprit.equals(i.id()) || i.provides().contains(culprit)) { match = e.getKey(); break; }
        }
        if (match == null) {
            List<Path> parents = new ArrayList<>();
            for (var e : jars.entrySet()) if (e.getValue().nested().contains(culprit)) parents.add(e.getKey());
            if (parents.size() != 1) return null;            // not there, or a shared library many mods bundle
            match = parents.get(0);
            bundled = true;
        }
        Info target = jars.get(match);
        if (library(target.id()) || ModUpdates.isKrovexClient(match)) return null;
        Set<String> ids = new HashSet<>(target.provides());
        ids.add(target.id());
        ids.add(culprit);
        for (var e : jars.entrySet()) {
            if (e.getKey().equals(match)) continue;
            for (String d : e.getValue().depends()) if (ids.contains(d)) return null;     // another mod needs it
        }
        String name = target.name() == null || target.name().isBlank() ? target.id() : target.name();
        return new Target(match, target.id(), name.replaceAll("\u00a7.?", "").trim(), bundled);
    }

    /** Turns the jar off like the Content tab's switch: adds ".disabled" to its name. Returns the new path. */
    static Path disable(Path jar) throws IOException {
        Path target = jar.resolveSibling(jar.getFileName() + ".disabled");
        if (Files.exists(target)) throw new IOException("A turned-off copy of this mod is already in the mods folder.");
        return Files.move(jar, target);
    }

    /** Undo of {@link #disable}. */
    static Path enable(Path disabled) throws IOException {
        String n = disabled.getFileName().toString();
        if (!n.endsWith(".disabled")) return disabled;
        Path target = disabled.resolveSibling(n.substring(0, n.length() - ".disabled".length()));
        if (Files.exists(target)) throw new IOException("This mod is already turned on.");
        return Files.move(disabled, target);
    }

    // ------------------------------------------------------------------ crash history (same mod twice?)

    private static final String HISTORY = "crash-mods.txt";

    /**
     * Writes this crash to {@code krovex-launcher-logs/crash-mods.txt} and says whether the crash before it (a different
     * report file) started in the same mod. A crash file already written there is not counted twice.
     */
    static boolean sameAsLast(Path gameDir, Path crashFile, String mod) {
        Path log = gameDir.resolve("krovex-launcher-logs").resolve(HISTORY);
        String file = crashFile.getFileName().toString();
        String previous = null;
        try {
            if (Files.exists(log)) {
                List<String> lines = Files.readAllLines(log, StandardCharsets.UTF_8);
                for (String line : lines) {
                    String[] p = line.split("\t", -1);
                    if (p.length >= 3 && p[1].equals(file)) {                 // already written: look at the one before
                        return previous != null && mod != null && previous.equals(mod);
                    }
                    if (p.length >= 3) previous = p[2];
                }
            }
            Files.createDirectories(log.getParent());
            Files.writeString(log, System.currentTimeMillis() + "\t" + file.replace('\t', ' ') + "\t" + (mod == null ? "" : mod) + "\n",
                    StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException | RuntimeException ignored) { }
        return mod != null && !mod.isEmpty() && mod.equals(previous);
    }

    // ------------------------------------------------------------------ fabric.mod.json reading

    private static Info read(Path jar) {
        try (ZipFile zip = new ZipFile(jar.toFile())) {
            ZipEntry entry = zip.getEntry("fabric.mod.json");
            if (entry == null) entry = zip.getEntry("quilt.mod.json");
            if (entry == null) return null;
            String text;
            try (InputStream in = zip.getInputStream(entry)) { text = new String(in.readNBytes(1 << 20), StandardCharsets.UTF_8); }
            Map<String, String> top = topLevel(text);
            String id = unquote(top.get("id"));
            if (id == null) return null;
            Set<String> nested = new HashSet<>();
            var entries = zip.entries();
            while (entries.hasMoreElements()) {
                ZipEntry e = entries.nextElement();
                if (!e.getName().startsWith("META-INF/") || !e.getName().endsWith(".jar")) continue;
                try (ZipInputStream inner = new ZipInputStream(zip.getInputStream(e))) {
                    for (ZipEntry ie = inner.getNextEntry(); ie != null; ie = inner.getNextEntry()) {
                        if (!ie.getName().equals("fabric.mod.json")) continue;
                        Map<String, String> t = topLevel(new String(inner.readNBytes(1 << 20), StandardCharsets.UTF_8));
                        String nid = unquote(t.get("id"));
                        if (nid != null) nested.add(nid);
                        nested.addAll(strings(t.get("provides")));
                        break;
                    }
                } catch (IOException | RuntimeException skip) { }
            }
            return new Info(id, unquote(top.get("name")), strings(top.get("provides")), keys(top.get("depends")), nested);
        } catch (IOException | RuntimeException error) {
            return null;
        }
    }

    /** Top-level keys of a JSON object and the raw text of their values. Small, forgiving, no library needed. */
    static Map<String, String> topLevel(String json) {
        Map<String, String> out = new HashMap<>();
        if (json == null) return out;
        int i = json.indexOf('{');
        if (i < 0) return out;
        i++;
        while (i < json.length()) {
            i = skipSpace(json, i);
            if (i >= json.length() || json.charAt(i) == '}') break;
            if (json.charAt(i) == ',') { i++; continue; }
            if (json.charAt(i) != '"') return out;
            int keyEnd = endOfString(json, i);
            String key = json.substring(i + 1, keyEnd - 1);
            i = skipSpace(json, keyEnd);
            if (i >= json.length() || json.charAt(i) != ':') return out;
            i = skipSpace(json, i + 1);
            int end = endOfValue(json, i);
            out.putIfAbsent(key, json.substring(i, end));
            i = end;
        }
        return out;
    }

    private static int skipSpace(String s, int i) {
        while (i < s.length() && Character.isWhitespace(s.charAt(i))) i++;
        return i;
    }

    private static int endOfString(String s, int i) {          // i at the opening quote; returns index after the closing one
        for (int j = i + 1; j < s.length(); j++) {
            char c = s.charAt(j);
            if (c == '\\') j++;
            else if (c == '"') return j + 1;
        }
        return s.length();
    }

    private static int endOfValue(String s, int i) {
        if (i >= s.length()) return i;
        char c = s.charAt(i);
        if (c == '"') return endOfString(s, i);
        if (c == '{' || c == '[') {
            int depth = 0;
            for (int j = i; j < s.length(); j++) {
                char d = s.charAt(j);
                if (d == '"') { j = endOfString(s, j) - 1; continue; }
                if (d == '{' || d == '[') depth++;
                else if (d == '}' || d == ']') { if (--depth == 0) return j + 1; }
            }
            return s.length();
        }
        int j = i;
        while (j < s.length() && s.charAt(j) != ',' && s.charAt(j) != '}') j++;
        return j;
    }

    private static String unquote(String raw) {
        if (raw == null || raw.length() < 2 || raw.charAt(0) != '"') return null;
        return raw.substring(1, raw.length() - 1).replace("\\\"", "\"").replace("\\\\", "\\");
    }

    /** Strings of a JSON array value (provides). */
    private static Set<String> strings(String raw) {
        Set<String> out = new HashSet<>();
        if (raw == null || !raw.startsWith("[")) return out;
        int i = 1;
        while (i < raw.length()) {
            if (raw.charAt(i) == '"') { int end = endOfString(raw, i); out.add(raw.substring(i + 1, end - 1)); i = end; }
            else i++;
        }
        return out;
    }

    /** Keys of a JSON object value (depends). */
    private static Set<String> keys(String raw) {
        if (raw == null || !raw.startsWith("{")) return new HashSet<>();
        return new HashSet<>(topLevel(raw).keySet());
    }
}
