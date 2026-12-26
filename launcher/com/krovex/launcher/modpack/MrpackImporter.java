package com.krovex.launcher.modpack;

import com.krovex.launcher.model.Installation;
import com.krovex.launcher.model.InstallationStore;
import com.krovex.theme.json.Json;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** Modrinth's format, {@code .mrpack}: modrinth.index.json names the files to download, overrides/ holds the rest. */
public final class MrpackImporter {
    private static final String[][] LOADERS = {{"fabric-loader", "FABRIC"}, {"quilt-loader", "QUILT"}, {"forge", "FORGE"}, {"neoforge", "NEOFORGE"}};

    public ModpackPreview preview(Path archive) throws IOException {
        try (ZipFile zip = new ZipFile(archive.toFile())) {
            Map<String, Object> index = index(zip);
            Map<?, ?> needs = needs(index);
            String loader = null;
            for (String[] known : LOADERS) if (loader == null && needs.containsKey(known[0])) loader = known[1];
            Set<String> disabled = new LinkedHashSet<>();
            long downloads = 0, overrides = 0;
            for (Map<?, ?> file : files(index)) {
                downloads++;
                if (file.get("path") instanceof String path && isDisabled(path)) disabled.add(path);
            }
            var entries = zip.entries();
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                String path = entry.getName();
                if (entry.isDirectory() || !(path.startsWith("overrides/") || path.startsWith("client-overrides/"))) continue;
                overrides++;
                String relative = path.substring(path.indexOf('/') + 1);
                if (isDisabled(relative)) disabled.add(relative);
            }
            List<String> contents = new ArrayList<>(), warnings = new ArrayList<>();
            contents.add(downloads + " file(s) to download (mods/resource packs/shaders as declared by the pack)");
            if (overrides > 0) contents.add(overrides + " bundled override file(s) (configs, extra resources)");
            if (!disabled.isEmpty()) {
                contents.add(disabled.size() + " disabled file(s)");
                disabled.stream().limit(8).forEach(path -> contents.add("Disabled \u00b7 " + path));
                if (disabled.size() > 8) contents.add("And " + (disabled.size() - 8) + " more disabled files");
            }
            if (loader == null) warnings.add("Could not determine the mod loader from this pack's dependencies.");
            return new ModpackPreview(ModpackFormat.MODRINTH_MRPACK, text(index, "name", archive.getFileName().toString()),
                    text(needs, "minecraft", null), loader, contents, warnings);
        }
    }

    public Installation importAsNewInstance(Path archive, InstallationStore installationStore, BiConsumer<Integer, Integer> onProgress) throws IOException {
        return ModpackImportService.allAtOnce(new PackImport(archive, installationStore, format(archive)), onProgress);
    }

    PackImport.Format format(Path archive) {
        return (zip, into) -> {
            Map<String, Object> index = index(zip);
            Map<?, ?> needs = needs(index);
            into.name = text(index, "name", archive.getFileName().toString().replaceFirst("(?i)\\.mrpack$", ""));
            into.minecraft = text(needs, "minecraft", "unknown");
            for (String[] known : LOADERS) {
                if (!needs.containsKey(known[0])) continue;
                into.loader = Installation.Loader.valueOf(known[1]);
                into.loaderVersion = text(needs, known[0], null);
                break;
            }
            into.unpack(zip, "overrides/", "");
            into.unpack(zip, "client-overrides/", "");
            for (Map<?, ?> file : files(index)) {
                List<String> urls = file.get("downloads") instanceof List<?> list
                        ? list.stream().filter(String.class::isInstance).map(String.class::cast).toList() : List.of();
                Map<?, ?> hashes = file.get("hashes") instanceof Map<?, ?> map ? map : Map.of();
                into.add(text(file, "path", ""), urls, hashes.get("sha1"), hashes.get("sha512"),
                        file.get("fileSize") instanceof Number size ? size.longValue() : 0);
            }
        };
    }

    private static String text(Map<?, ?> map, String key, String otherwise) {
        return map.get(key) instanceof String value && !value.isBlank() ? value : otherwise;
    }

    private static Map<?, ?> needs(Map<String, Object> index) {
        return index.get("dependencies") instanceof Map<?, ?> map ? map : Map.of();
    }

    /** The files a client gets. */
    private static List<Map<?, ?>> files(Map<String, Object> index) {
        List<Map<?, ?>> out = new ArrayList<>();
        if (!(index.get("files") instanceof List<?> files)) return out;
        for (Object item : files) {
            if (item instanceof Map<?, ?> file
                    && !(file.get("env") instanceof Map<?, ?> env && "unsupported".equals(env.get("client")))) out.add(file);
        }
        return out;
    }

    private static boolean isDisabled(String path) { return PackFiles.low(path).endsWith(".disabled"); }

    private static Map<String, Object> index(ZipFile zip) throws IOException {
        ZipEntry entry = zip.getEntry("modrinth.index.json");
        if (entry == null) throw new IOException("Not a valid .mrpack (missing modrinth.index.json)");
        if (entry.getSize() > 64L << 20) throw new IOException("Not a valid .mrpack (its file list is too big)");
        try (InputStream input = zip.getInputStream(entry)) {
            return Json.parseObject(new String(input.readAllBytes(), StandardCharsets.UTF_8));
        } catch (RuntimeException broken) {
            throw new IOException("This modpack is broken (its file list could not be read).", broken);
        }
    }
}
