package com.krovex.launcher.ui.screens;

import com.krovex.launcher.launch.ManagedClientMod;
import com.krovex.launcher.model.Installation;
import com.krovex.launcher.network.FabricMetaClient;
import com.krovex.theme.json.Json;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.zip.ZipInputStream;

/**
 * Many modpacks ask for an older Fabric Loader than the Krovex mod needs, and Fabric then refuses to start the game. Newer
 * loaders run the same mods, so such an instance gets the newest one.
 */
final class LoaderFix {
    private LoaderFix() {}

    /** Off the event thread. The line to show when the loader was changed (save the instance then), else null. Never throws. */
    static String raise(Installation instance) {
        try {
            String has = instance.loaderVersion();
            if (has == null || !ManagedClientMod.supports(instance.minecraftVersion(), instance.loader())) return null;
            String needs = needed();
            if (needs == null || compare(has, needs) >= 0) return null;
            var all = new FabricMetaClient().compatibleLoaderVersions(instance.minecraftVersion());
            var best = all.stream().filter(FabricMetaClient.LoaderVersion::stable).findFirst().orElse(all.isEmpty() ? null : all.getFirst());
            if (best == null || compare(best.version(), needs) < 0) return null;
            instance.setLoaderVersion(best.version());
            return "Fabric Loader " + has + " is too old for Krovex, now using " + best.version() + ".";
        } catch (IOException | RuntimeException offline) {
            return null;                                               // Fabric says itself what is missing
        } catch (InterruptedException stop) {
            Thread.currentThread().interrupt();
            return null;
        }
    }

    /** The loader the bundled Krovex mod asks for ("&gt;=0.19.0" in its fabric.mod.json). */
    private static String needed() throws IOException {
        try (var jar = ManagedClientMod.class.getResourceAsStream("/assets/managed-mods/" + ManagedClientMod.bundledKrovexName())) {
            if (jar == null) return null;
            var zip = new ZipInputStream(jar);
            for (var e = zip.getNextEntry(); e != null; e = zip.getNextEntry()) {
                if (!e.getName().equals("fabric.mod.json")) continue;
                var mod = Json.parseObject(new String(zip.readNBytes(262_144), StandardCharsets.UTF_8));
                return mod.get("depends") instanceof Map<?, ?> d && d.get("fabricloader") instanceof String range && range.startsWith(">=")
                        ? range.substring(2).strip() : null;
            }
        }
        return null;
    }

    static int compare(String a, String b) {
        String[] x = a.split("[^0-9]+"), y = b.split("[^0-9]+");
        for (int i = 0; i < Math.max(x.length, y.length); i++) {
            int d = part(x, i) - part(y, i);
            if (d != 0) return d;
        }
        return 0;
    }

    private static int part(String[] parts, int i) { return i < parts.length && !parts[i].isEmpty() ? Integer.parseInt(parts[i]) : 0; }
}
