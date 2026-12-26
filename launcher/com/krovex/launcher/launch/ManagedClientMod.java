package com.krovex.launcher.launch;

import com.krovex.launcher.model.Installation;
import com.krovex.theme.json.Json;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.zip.ZipFile;

public final class ManagedClientMod {
    private static final String VERSION = "1.21.11";
    private static final String KROVEX = "Krovex-Client-1.21.11-0.1.356.jar";
    private static final String FABRIC_API = "fabric-api-0.141.6+1.21.11.jar";

    private ManagedClientMod() {}

    public static boolean supports(String version, Installation.Loader loader) {
        return VERSION.equals(version) && loader == Installation.Loader.FABRIC;
    }

    public static List<Path> prepare(Path home, Installation installation) throws IOException {
        if (!supports(installation.minecraftVersion(), installation.loader())) return List.of();
        Set<String> existing = activeModIds(installation.modsDirectory());
        Path cache = home.resolve("managed-mods").resolve(VERSION).toAbsolutePath();
        List<Path> managed = new ArrayList<>(2);
        // A Krovex jar the player put in the mods folder themselves (e.g. downloaded from the site) would stay old forever:
        // when the launcher carries a newer build, swap that jar for it (same file name, before the game starts)
        refreshUserCopy(installation.modsDirectory(), cache);
        if (!existing.contains("krovex-client")) managed.add(extract(cache, KROVEX));
        if (!existing.contains("fabric-api")) managed.add(extract(cache, FABRIC_API));
        return managed;
    }

    /** The update notes of the bundled mod build (its assets/krovex-client/changelog.json), or null. Read on any thread. */
    public static java.util.Map<String, Object> bundledChangelog() {
        try (var resource = ManagedClientMod.class.getResourceAsStream("/assets/managed-mods/" + KROVEX)) {
            if (resource == null) return null;
            try (var zip = new java.util.zip.ZipInputStream(resource)) {
                for (var e = zip.getNextEntry(); e != null; e = zip.getNextEntry()) {
                    if (!e.getName().equals("assets/krovex-client/changelog.json")) continue;
                    byte[] bytes = zip.readNBytes(65_536);
                    return Json.parseObject(new String(bytes, StandardCharsets.UTF_8));
                }
            }
        } catch (IOException | RuntimeException ignored) { }
        return null;
    }

    /** Version of the Krovex mod this launcher carries. */
    public static String bundledModVersion() { return bundledVersion(); }

    /** File name of the Krovex mod jar this launcher carries. */
    public static String bundledKrovexName() { return KROVEX; }

    /** File name of the Fabric API jar this launcher carries (added when an instance has none). */
    public static String bundledFabricApiName() { return FABRIC_API; }

    /** Opens a jar this launcher carries (one of the two names above). The caller closes it. */
    public static InputStream openBundled(String name) throws IOException {
        if (!KROVEX.equals(name) && !FABRIC_API.equals(name)) throw new IOException("Not a bundled client file: " + name);
        InputStream resource = ManagedClientMod.class.getResourceAsStream("/assets/managed-mods/" + name);
        if (resource == null) throw new IOException("Missing bundled client file " + name);
        return resource;
    }

    /** The Fabric mod id inside a jar (its fabric.mod.json), or null when it has none or cannot be read. */
    public static String modId(Path jar) {
        try (var archive = new ZipFile(jar.toFile())) {
            var entry = archive.getEntry("fabric.mod.json");
            if (entry == null) return null;
            try (var metadata = archive.getInputStream(entry)) {
                byte[] bytes = metadata.readNBytes(65_537);
                if (bytes.length > 65_536) return null;
                return Json.parseObject(new String(bytes, StandardCharsets.UTF_8)).get("id") instanceof String id ? id : null;
            }
        } catch (IOException | RuntimeException ignored) {
            return null;
        }
    }

    /** Version of the build this launcher carries, taken from the bundled file name. */
    private static String bundledVersion() {
        return KROVEX.substring("Krovex-Client-1.21.11-".length(), KROVEX.length() - ".jar".length());
    }

    /** True when version a is older than b (dotted numbers; anything unreadable counts as not older, so we never overwrite by mistake). */
    private static boolean older(String a, String b) {
        try {
            String[] x = a.split("\\."), y = b.split("\\.");
            for (int i = 0; i < Math.max(x.length, y.length); i++) {
                int u = i < x.length ? Integer.parseInt(x[i].strip()) : 0, v = i < y.length ? Integer.parseInt(y[i].strip()) : 0;
                if (u != v) return u < v;
            }
        } catch (RuntimeException ignored) { }
        return false;
    }

    private static void refreshUserCopy(Path mods, Path cache) {
        if (!Files.isDirectory(mods)) return;
        try (var files = Files.list(mods)) {
            for (Path file : files.filter(p -> p.toString().endsWith(".jar")).toList()) {
                String installed = null;
                try (var archive = new ZipFile(file.toFile())) {
                    var entry = archive.getEntry("fabric.mod.json");
                    if (entry == null) continue;
                    try (var metadata = archive.getInputStream(entry)) {
                        byte[] bytes = metadata.readNBytes(65_537);
                        if (bytes.length > 65_536) continue;
                        var json = Json.parseObject(new String(bytes, StandardCharsets.UTF_8));
                        if ("krovex-client".equals(json.get("id")) && json.get("version") instanceof String v) installed = v;
                    }
                } catch (IOException | RuntimeException ignored) {
                    continue;
                }
                if (installed == null || !older(installed, bundledVersion())) continue;
                try {
                    Path fresh = extract(cache, KROVEX);
                    Path staging = Files.createTempFile(mods, "krovex-update-", ".tmp");
                    try {
                        Files.copy(fresh, staging, StandardCopyOption.REPLACE_EXISTING);
                        Files.move(staging, file, StandardCopyOption.REPLACE_EXISTING);
                    } finally {
                        Files.deleteIfExists(staging);
                    }
                } catch (IOException ignored) {
                    // locked or read-only: leave the player's copy as it is
                }
            }
        } catch (IOException ignored) { }
    }

    private static Path extract(Path cache, String name) throws IOException {
        Files.createDirectories(cache);
        Path destination = cache.resolve(name);
        if (Files.isRegularFile(destination) && Files.size(destination) > 0) return destination;
        try (var resource = ManagedClientMod.class.getResourceAsStream("/assets/managed-mods/" + name)) {
            if (resource == null) throw new IOException("Missing bundled client file " + name);
            Path staging = Files.createTempFile(cache, "managed-", ".tmp");
            try {
                Files.copy(resource, staging, StandardCopyOption.REPLACE_EXISTING);
                try {
                    Files.move(staging, destination, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                } catch (AtomicMoveNotSupportedException ignored) {
                    Files.move(staging, destination, StandardCopyOption.REPLACE_EXISTING);
                }
            } finally {
                Files.deleteIfExists(staging);
            }
        }
        return destination;
    }

    private static Set<String> activeModIds(Path mods) throws IOException {
        Set<String> ids = new HashSet<>();
        if (!Files.isDirectory(mods)) return ids;
        try (var files = Files.list(mods)) {
            for (Path file : files.filter(p -> p.toString().endsWith(".jar")).toList()) {
                try (var archive = new ZipFile(file.toFile())) {
                    var entry = archive.getEntry("fabric.mod.json");
                    if (entry == null) continue;
                    try (var metadata = archive.getInputStream(entry)) {
                        byte[] bytes = metadata.readNBytes(65_537);
                        if (bytes.length <= 65_536 && Json.parseObject(new String(bytes, StandardCharsets.UTF_8))
                                .get("id") instanceof String id) ids.add(id);
                    }
                } catch (IOException | RuntimeException ignored) {
                    // Fabric can report unreadable user-installed mods normally.
                }
            }
        }
        return ids;
    }
}
