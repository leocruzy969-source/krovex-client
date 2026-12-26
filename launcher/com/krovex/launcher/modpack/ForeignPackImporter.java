package com.krovex.launcher.modpack;

import com.krovex.launcher.model.Installation;
import com.krovex.launcher.model.InstallationStore;
import com.krovex.theme.json.Json;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** Packs of other launchers: brings the files that are inside, and says what it cannot bring. Nothing is downloaded. */
public final class ForeignPackImporter {
    public ModpackPreview preview(Path archive, ModpackFormat format) throws IOException {
        List<String> contents = new ArrayList<>(), warnings = new ArrayList<>();
        String name = archive.getFileName().toString().replaceAll("\\.[a-zA-Z0-9]+$", "");
        String minecraft = null, loader = null;
        try (ZipFile zip = new ZipFile(archive.toFile())) {
            long overrides = zip.stream().filter(entry -> !entry.isDirectory() && entry.getName().startsWith("overrides/")).count();
            if (overrides > 0) contents.add(overrides + " bundled file(s) under overrides/ will transfer");
            if (format == ModpackFormat.CURSEFORGE) {
                Map<?, ?> manifest = manifest(zip);
                if (manifest.get("name") instanceof String given && !given.isBlank()) name = given;
                if (manifest.get("minecraft") instanceof Map<?, ?> needs) {
                    if (needs.get("version") instanceof String version) minecraft = version;
                    loader = loader(needs);
                }
                int mods = manifest.get("files") instanceof List<?> files ? files.size() : 0;
                contents.add(mods + " mod reference(s) found in manifest.json");
                warnings.add("The launcher cannot download the " + mods + " mod(s) of a CurseForge pack. Only the files inside the pack "
                        + "(settings and extras) are imported. Add the mods yourself on the instance's Explore tab.");
            } else if (format == ModpackFormat.MULTIMC_PRISM) {
                warnings.add("Set the Minecraft version and the loader yourself after the import: they are not read from MultiMC and Prism packs. "
                        + "Mods, resource packs and shaders inside the pack are imported.");
                long mods = zip.stream().filter(entry -> !entry.isDirectory()
                        && (entry.getName().startsWith(".minecraft/mods/") || entry.getName().startsWith("minecraft/mods/"))).count();
                if (mods > 0) contents.add(mods + " mod file(s) found directly in the export");
            } else {
                warnings.add("The launcher does not know this kind of file. If it has a mods, resourcepacks or shaderpacks folder, those are "
                        + "imported. Everything else is skipped.");
            }
        }
        return new ModpackPreview(format, name, minecraft, loader, contents, warnings);
    }

    public Installation importAsNewInstance(Path archive, ModpackFormat format, String instanceName, String minecraftVersion,
                                            Installation.Loader loader, InstallationStore installationStore) throws IOException {
        return ModpackImportService.allAtOnce(new PackImport(archive, installationStore, format(instanceName, minecraftVersion, loader)), null);
    }

    PackImport.Format format(String name, String minecraft, Installation.Loader loader) {
        return (zip, into) -> {
            if (name != null && !name.isBlank()) into.name = name;
            if (minecraft != null) into.minecraft = minecraft;
            if (loader != null) into.loader = loader;
            into.unpack(zip, "overrides/", "");
            for (String root : List.of("", ".minecraft/", "minecraft/")) {
                for (String folder : List.of("mods/", "resourcepacks/", "shaderpacks/")) into.unpack(zip, root + folder, folder);
            }
        };
    }

    private static String loader(Map<?, ?> needs) {
        if (!(needs.get("modLoaders") instanceof List<?> loaders) || loaders.isEmpty()
                || !(loaders.get(0) instanceof Map<?, ?> first) || !(first.get("id") instanceof String id)) return null;
        for (String known : List.of("neoforge", "forge", "fabric", "quilt")) {
            if (PackFiles.low(id).startsWith(known)) return known.toUpperCase(java.util.Locale.ROOT);
        }
        return id;
    }

    private static Map<?, ?> manifest(ZipFile zip) throws IOException {
        ZipEntry entry = zip.getEntry("manifest.json");
        if (entry == null) return Map.of();
        try (InputStream in = zip.getInputStream(entry)) {
            return Json.parseObject(new String(in.readAllBytes(), StandardCharsets.UTF_8));
        } catch (RuntimeException broken) {
            throw new IOException("This CurseForge pack is broken (manifest.json could not be read).", broken);
        }
    }
}
