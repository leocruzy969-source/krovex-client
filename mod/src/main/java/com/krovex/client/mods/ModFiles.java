package com.krovex.client.mods;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.google.gson.stream.JsonReader;
import com.krovex.client.mods.ModEntry.Dep;
import com.krovex.client.mods.ModEntry.Part;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipInputStream;
import net.fabricmc.loader.api.Version;
import net.fabricmc.loader.api.VersionParsingException;
import net.fabricmc.loader.api.metadata.version.VersionPredicate;

/** Reads what a mod jar says about itself, for files the game does not run (yet): turned off, just added, or dropped on the window. */
public final class ModFiles {
    private ModFiles() {}

    static final String META = "fabric.mod.json";
    private static final int MAX_META = 4 << 20, MAX_ICON = 16 << 20, MAX_INNER = 64 << 20;

    /** A jar's metadata. {@code breaks} = mods it refuses to run with. */
    public record ModFile(ModEntry entry, List<Dep> breaks, String environment) {}

    /** Null when the file is a readable jar but not a Fabric mod. Throws when it cannot be read at all. */
    public static ModFile read(Path jar) throws IOException {
        try (ZipFile zip = new ZipFile(jar.toFile())) {
            byte[] meta = bytes(zip, META, MAX_META);
            if (meta == null) return null;
            JsonObject o = json(meta);
            ModEntry e = new ModEntry();
            fill(e, o);
            e.fileName = jar.getFileName().toString();
            e.fileSize = Files.size(jar);
            String icon = icon(o.get("icon"));
            if (icon != null && zip.getEntry(icon) != null) e.icon = () -> {
                try (ZipFile z = new ZipFile(jar.toFile())) { return bytes(z, icon, MAX_ICON); }
            };
            List<Part> inside = new ArrayList<>();
            for (String inner : jars(o)) inside(bytes(zip, inner, MAX_INNER), e.id, inside, 3);
            e.inside = List.copyOf(inside);
            return new ModFile(e, deps(o.get("breaks")), string(o, "environment", "*"));
        } catch (JsonParseException | IllegalStateException | ClassCastException | UnsupportedOperationException ex) {
            throw new IOException("bad " + META, ex);
        }
    }

    /** The loader a jar that is not a Fabric mod was made for, or null. */
    static String otherLoader(Path jar) {
        try (ZipFile zip = new ZipFile(jar.toFile())) {
            if (zip.getEntry("META-INF/neoforge.mods.toml") != null) return "NeoForge";
            if (zip.getEntry("META-INF/mods.toml") != null || zip.getEntry("mcmod.info") != null) return "Forge";
            if (zip.getEntry("quilt.mod.json") != null) return "Quilt";
        } catch (IOException ignored) {
            // read() already told what is wrong with the file
        }
        return null;
    }

    /** Is the version inside one of the ranges? {@code unsure} is the answer when one of them cannot be understood. */
    static boolean fits(List<String> ranges, String version, boolean unsure) {
        if (ranges.isEmpty()) return true;
        if (version == null) return unsure;
        try {
            Version v = Version.parse(version);
            for (String r : ranges) if (VersionPredicate.parse(r).test(v)) return true;
            return false;
        } catch (VersionParsingException | RuntimeException e) {
            return unsure;
        }
    }

    // ------------------------------------------------------------------ fabric.mod.json

    private static void fill(ModEntry e, JsonObject o) {
        e.id = ModText.line(string(o, "id", ""));
        if (e.id.isEmpty()) throw new IllegalStateException("no id");
        e.name = ModText.line(string(o, "name", ""));
        e.version = ModText.line(string(o, "version", ""));
        e.description = ModText.clean(string(o, "description", ""));
        e.authors = people(o.get("authors"));
        e.contributors = people(o.get("contributors"));
        e.licences = strings(o.get("license")).stream().map(ModText::line).toList();
        e.client = "client".equals(string(o, "environment", "*"));
        e.depends = deps(o.get("depends"));
        e.provides = strings(o.get("provides"));
        JsonObject custom = object(o.get("custom")), mm = object(custom.get("modmenu"));
        List<String> badges = strings(mm.get("badges"));
        e.library = badges.contains("library") || ModEntry.FABRIC_API.equals(e.id);
        e.deprecated = badges.contains("deprecated");
        JsonElement parent = mm.get("parent");
        if (parent != null && parent.isJsonObject()) {
            e.parentId = string(parent.getAsJsonObject(), "id", "");
            e.parentName = ModText.line(string(parent.getAsJsonObject(), "name", ""));
        } else if (parent != null && parent.isJsonPrimitive()) e.parentId = parent.getAsString();
        e.links = ModText.links(map(object(o.get("contact"))), map(object(mm.get("links"))));
        ModCatalog.finish(e);
    }

    /** Names and versions of the jars bundled in a jar, and in those. */
    private static void inside(byte[] jar, String owner, List<Part> out, int depth) {
        if (jar == null) return;
        Map<String, byte[]> inner = new LinkedHashMap<>();
        JsonObject o = null;
        try (ZipInputStream in = new ZipInputStream(new ByteArrayInputStream(jar))) {
            for (ZipEntry z; (z = in.getNextEntry()) != null; ) {
                if (z.getName().equals(META)) o = json(in.readNBytes(MAX_META));
                else if (depth > 1 && z.getName().startsWith("META-INF/jars/") && z.getName().endsWith(".jar")) inner.put(z.getName(), in.readNBytes(MAX_INNER));
            }
            if (o == null) return;
            String id = string(o, "id", ""), version = ModText.line(string(o, "version", ""));
            if (id.isEmpty()) return;
            String name = ModText.line(string(o, "name", id));
            out.add(new Part(id, name.isEmpty() ? id : name, version, owner));
            for (String p : strings(o.get("provides"))) out.add(new Part(p, name, version, owner));
            for (String j : jars(o)) inside(inner.get(j), owner, out, depth - 1);
        } catch (IOException | RuntimeException ignored) {
            // a bundled file that cannot be read is simply not listed
        }
    }

    private static List<String> jars(JsonObject o) {
        List<String> l = new ArrayList<>();
        if (o.get("jars") instanceof JsonArray a)
            for (JsonElement j : a) if (j.isJsonObject()) l.add(string(j.getAsJsonObject(), "file", ""));
        return l;
    }

    private static byte[] bytes(ZipFile zip, String name, int max) throws IOException {
        ZipEntry e = zip.getEntry(name);
        if (e == null || e.getSize() > max) return null;
        try (InputStream in = zip.getInputStream(e)) {
            byte[] b = in.readNBytes(max + 1);
            return b.length > max ? null : b;
        }
    }

    /** Lenient like the loader's own reader: some mods have line breaks inside their texts, or a byte order mark. */
    private static JsonObject json(byte[] b) {
        String s = new String(b, StandardCharsets.UTF_8);
        if (s.startsWith("\ufeff")) s = s.substring(1);
        JsonReader r = new JsonReader(new StringReader(s));
        r.setStrictness(com.google.gson.Strictness.LENIENT);
        JsonElement e = JsonParser.parseReader(r);
        if (e.isJsonArray() && !e.getAsJsonArray().isEmpty()) e = e.getAsJsonArray().get(0);      // very old mods
        return e.getAsJsonObject();
    }

    private static JsonObject object(JsonElement e) { return e != null && e.isJsonObject() ? e.getAsJsonObject() : new JsonObject(); }

    private static String string(JsonObject o, String key, String otherwise) {
        JsonElement e = o.get(key);
        return e != null && e.isJsonPrimitive() ? e.getAsString() : otherwise;
    }

    /** A text or a list of texts. */
    private static List<String> strings(JsonElement e) {
        if (e == null) return List.of();
        if (e.isJsonPrimitive()) return List.of(e.getAsString());
        List<String> l = new ArrayList<>();
        if (e instanceof JsonArray a) for (JsonElement s : a) if (s.isJsonPrimitive()) l.add(s.getAsString());
        return List.copyOf(l);
    }

    private static Map<String, String> map(JsonObject o) {
        Map<String, String> m = new LinkedHashMap<>();
        for (var e : o.entrySet()) if (e.getValue().isJsonPrimitive()) m.put(e.getKey(), e.getValue().getAsString());
        return m;
    }

    /** Plain names, {"name": ..} objects, or (contributors of some mods) an object of name to role. */
    private static List<String> people(JsonElement e) {
        List<String> l = new ArrayList<>();
        if (e instanceof JsonArray a) for (JsonElement p : a) l.add(p.isJsonObject() ? string(p.getAsJsonObject(), "name", "") : p.isJsonPrimitive() ? p.getAsString() : "");
        else if (e != null && e.isJsonPrimitive()) l.add(e.getAsString());
        else if (e != null && e.isJsonObject()) l.addAll(e.getAsJsonObject().keySet());
        return ModCatalog.names(l);
    }

    private static List<Dep> deps(JsonElement e) {
        List<Dep> l = new ArrayList<>();
        for (var d : object(e).entrySet()) l.add(new Dep(d.getKey(), strings(d.getValue())));
        return List.copyOf(l);
    }

    /** The path of the icon; a mod may list several sizes, the largest up to 256 is taken. */
    private static String icon(JsonElement e) {
        if (e == null) return null;
        if (e.isJsonPrimitive()) return path(e.getAsString());
        String best = null;
        int size = -1;
        for (var i : object(e).entrySet()) {
            int s;
            try { s = Integer.parseInt(i.getKey().strip()); } catch (NumberFormatException x) { s = 0; }
            if (i.getValue().isJsonPrimitive() && s > size && (s <= 256 || size < 0)) { size = s; best = path(i.getValue().getAsString()); }
        }
        return best;
    }

    private static String path(String s) { return s.startsWith("./") ? s.substring(2) : s.startsWith("/") ? s.substring(1) : s; }
}
