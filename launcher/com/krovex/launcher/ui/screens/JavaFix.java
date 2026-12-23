package com.krovex.launcher.ui.screens;

import com.krovex.launcher.launch.JavaRuntimeLocator;
import com.krovex.launcher.model.Installation;
import com.krovex.launcher.network.VersionMetadata;
import com.krovex.theme.json.Json;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

/**
 * An instance can remember a Java that was uninstalled, moved or is too old for its Minecraft. GameLauncher only ever tries
 * that one, so the instance would never start again. Without a saved path it finds (or downloads) the right Java itself.
 */
final class JavaFix {
    private JavaFix() {}

    /** Off the event thread. The line to note when the saved path was dropped (save the instance then), else null. Never throws. */
    static String drop(Installation instance, Path krovexHome) {
        Path saved = instance.javaRuntimePath();
        if (saved == null) return null;
        String why;
        try {
            if (!Files.exists(saved)) why = "is gone";
            else {
                var runtime = new JavaRuntimeLocator().probe(saved);
                if (Thread.currentThread().isInterrupted()) return null;         // the check was cut short: it says nothing
                int needed = neededMajor(instance, krovexHome);
                if (runtime.isEmpty()) why = "does not work";
                else if (runtime.get().majorVersion() < needed) {
                    why = "is Java " + runtime.get().majorVersion() + " but Minecraft " + instance.minecraftVersion() + " needs Java " + needed;
                } else return null;
            }
        } catch (RuntimeException error) {
            return null;
        }
        instance.setJavaRuntimePath(null);
        return "The saved Java (" + saved + ") " + why + ". Krovex picks one by itself now.";
    }

    /**
     * The Java the game version asks for, from the version file GameLauncher keeps (same name as its metadataFile). Before the
     * first start there is no such file: then the known steps of the release numbers count, 0 for anything else (snapshots).
     */
    static int neededMajor(Installation instance, Path krovexHome) {
        String key = instance.minecraftVersion() + "|" + instance.loader() + "|" + instance.loaderVersion();
        Path file = krovexHome.resolve("versions").resolve("metadata")
                .resolve(UUID.nameUUIDFromBytes(key.getBytes(StandardCharsets.UTF_8)) + ".json");
        try {
            if (!Files.isRegularFile(file)) return byNumber(instance.minecraftVersion());
            return new VersionMetadata(Json.parseObject(Files.readString(file))).requiredJavaMajorVersion();
        } catch (IOException | RuntimeException unreadable) {
            return byNumber(instance.minecraftVersion());
        }
    }

    /** 1.17 needs Java 16, 1.18 Java 17, 1.20.5 Java 21 (never more than what is known for sure). */
    static int byNumber(String version) {
        var m = java.util.regex.Pattern.compile("1\\.(\\d{1,3})(?:\\.(\\d{1,3}))?").matcher(version == null ? "" : version);
        if (!m.matches()) return 0;
        int minor = Integer.parseInt(m.group(1)), patch = m.group(2) == null ? 0 : Integer.parseInt(m.group(2));
        if (minor > 20 || minor == 20 && patch >= 5) return 21;
        return minor >= 18 ? 17 : minor == 17 ? 16 : minor >= 1 ? 8 : 0;
    }
}
