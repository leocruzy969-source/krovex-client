package com.krovex.launcher.modpack;

import com.krovex.launcher.model.Installation;
import com.krovex.launcher.model.InstallationStore;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** The launcher's own older format, {@code .krovexpack}: krovexpack.json plus the files. Nothing is downloaded. */
public final class KrovexPackImporter {
    public ModpackPreview preview(Path archive) throws IOException {
        try (ZipFile zip = new ZipFile(archive.toFile())) {
            KrovexPackManifest manifest = manifest(zip);
            List<String> contents = new ArrayList<>();
            for (ContentCategory category : manifest.includedCategories) contents.add(category.label);
            return new ModpackPreview(ModpackFormat.KROVEX, manifest.packName, manifest.minecraftVersion, manifest.loader.name(),
                    contents, List.of());
        }
    }

    public Installation importAsNewInstance(Path archive, InstallationStore installationStore) throws IOException {
        return ModpackImportService.allAtOnce(new PackImport(archive, installationStore, format()), null);
    }

    PackImport.Format format() {
        return (zip, into) -> {
            KrovexPackManifest manifest = manifest(zip);
            if (manifest.packName != null && !manifest.packName.isBlank()) into.name = manifest.packName;
            if (manifest.minecraftVersion != null) into.minecraft = manifest.minecraftVersion;
            into.loader = manifest.loader;
            into.loaderVersion = manifest.loaderVersion;
            for (String folder : List.of("mods/", "resourcepacks/", "shaderpacks/", "config/")) into.unpack(zip, folder, folder);
            ZipEntry options = zip.getEntry("options.txt");
            if (options != null) into.unpack(zip, options, "options.txt");
            ZipEntry settings = zip.getEntry("krovex-settings.json");
            if (settings != null) into.unpack(zip, settings, "krovex-settings-imported.json");
        };
    }

    private static KrovexPackManifest manifest(ZipFile zip) throws IOException {
        ZipEntry entry = zip.getEntry("krovexpack.json");
        if (entry == null) throw new IOException("Not a valid Krovex pack (missing krovexpack.json)");
        try (InputStream in = zip.getInputStream(entry)) {
            return KrovexPackManifest.fromJson(new String(in.readAllBytes(), StandardCharsets.UTF_8));
        } catch (RuntimeException broken) {
            throw new IOException("This Krovex pack is broken (krovexpack.json could not be read).", broken);
        }
    }
}
