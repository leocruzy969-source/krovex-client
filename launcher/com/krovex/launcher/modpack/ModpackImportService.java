package com.krovex.launcher.modpack;

import com.krovex.launcher.model.Installation;
import com.krovex.launcher.model.InstallationStore;
import java.io.IOException;
import java.io.InterruptedIOException;
import java.nio.file.Path;
import java.util.function.BiConsumer;

/** Reads modpack files of every kind the launcher knows and makes instances from them. */
public final class ModpackImportService {
    private final KrovexPackImporter krovexImporter = new KrovexPackImporter();
    private final MrpackImporter mrpackImporter = new MrpackImporter();
    private final ForeignPackImporter foreignImporter = new ForeignPackImporter();

    /** What the file is and what is in it. Changes nothing. */
    public ModpackPreview preview(Path archive) throws IOException {
        ModpackFormat format = ModpackFormat.detect(archive);
        return switch (format) {
            case KROVEX -> krovexImporter.preview(archive);
            case MODRINTH_MRPACK -> mrpackImporter.preview(archive);
            case CURSEFORGE, MULTIMC_PRISM, UNKNOWN -> foreignImporter.preview(archive, format);
        };
    }

    /** An import that can be cancelled and that says which files are missing, see {@link PackImport}. */
    public PackImport open(Path archive, ModpackPreview preview, InstallationStore store) {
        return new PackImport(archive, store, switch (preview.format()) {
            case KROVEX -> krovexImporter.format();
            case MODRINTH_MRPACK -> mrpackImporter.format(archive);
            case CURSEFORGE, MULTIMC_PRISM, UNKNOWN -> foreignImporter.format(preview.suggestedInstanceName(),
                    preview.minecraftVersion(), loader(preview.loaderName()));
        });
    }

    /** All in one go, without asking: files that cannot be downloaded are left out and noted down in the instance. */
    public Installation importAsNewInstance(Path archive, ModpackPreview preview, InstallationStore installationStore,
                                            BiConsumer<Integer, Integer> onProgress) throws IOException {
        return allAtOnce(open(archive, preview, installationStore), onProgress);
    }

    static Installation allAtOnce(PackImport job, BiConsumer<Integer, Integer> onProgress) throws IOException {
        try {
            job.run(new PackDownloads.Watch() {
                @Override public void at(int number, int count, String name, long bytes, long total) {
                    if (onProgress != null) onProgress.accept(number - 1, count);
                }
                @Override public boolean cancelled() { return false; }
            });
            if (onProgress != null && job.count() > 0) onProgress.accept(job.count(), job.count());
            return job.finish();
        } catch (InterruptedException stopped) {
            Thread.currentThread().interrupt();
            throw new InterruptedIOException("Cancelled.");
        } finally {
            job.discard();
        }
    }

    private static Installation.Loader loader(String name) {
        try {
            return name == null ? null : Installation.Loader.valueOf(name);
        } catch (IllegalArgumentException unknown) {
            return null;
        }
    }
}
