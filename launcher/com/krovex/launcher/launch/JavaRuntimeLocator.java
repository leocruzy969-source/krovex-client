package com.krovex.launcher.launch;

import com.krovex.theme.json.Json;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Finds a Java runtime for the game. Looks in JAVA_HOME, the launcher's own runtime, the usual install folders (Oracle, Temurin,
 * Microsoft, Zulu, Corretto, ...), the runtime the official Minecraft launcher downloads, and the runtimes Krovex installs itself.
 * When nothing suitable exists, {@link #findCompatible(int)} downloads a Temurin JRE (from adoptium.net, checksum verified) into
 * {@code <krovex home>/runtimes}, so a player never has to install Java by hand.
 */
public final class JavaRuntimeLocator {
    public record JavaRuntime(Path javaBinary, int majorVersion, String versionString, boolean is64Bit) {}

    private static final Pattern VERSION = Pattern.compile("version \"(\\d+)(?:\\.(\\d+))?[^\"]*\"");

    public JavaRuntimeLocator() {}

    private static Path krovexHome() {
        String override = System.getenv("KROVEX_HOME");
        if (override != null && !override.isBlank()) return Path.of(override);
        return Path.of(System.getProperty("user.home"), ".krovex");
    }

    private static Path runtimesDir() { return krovexHome().resolve("runtimes"); }

    public List<Path> candidateJavaHomes() {
        Set<Path> homes = new LinkedHashSet<>();
        String javaHome = System.getenv("JAVA_HOME");
        if (javaHome != null && !javaHome.isBlank()) homes.add(Path.of(javaHome));
        String own = System.getProperty("java.home");
        if (own != null && !own.isBlank()) homes.add(Path.of(own));
        String os = System.getProperty("os.name", "").toLowerCase();
        List<Path> roots = new ArrayList<>();
        roots.add(runtimesDir());
        if (os.contains("windows")) {
            for (String root : new String[] {"C:/Program Files/Java", "C:/Program Files/Eclipse Adoptium", "C:/Program Files/Microsoft",
                    "C:/Program Files/Zulu", "C:/Program Files/Amazon Corretto", "C:/Program Files/BellSoft", "C:/Program Files/Semeru",
                    "C:/Program Files/Eclipse Foundation", "C:/Program Files (x86)/Java"}) roots.add(Path.of(root));
            String profile = System.getenv("USERPROFILE");
            if (profile != null) roots.add(Path.of(profile, ".jdks"));
            String appData = System.getenv("APPDATA");
            if (appData != null) roots.add(Path.of(appData, ".minecraft", "runtime"));
            String local = System.getenv("LOCALAPPDATA");
            if (local != null) {
                Path packages = Path.of(local, "Packages");
                if (Files.isDirectory(packages)) {
                    try (var stream = Files.list(packages)) {
                        stream.filter(p -> p.getFileName().toString().startsWith("Microsoft.4297127D64EC6"))
                                .forEach(p -> roots.add(p.resolve("LocalCache").resolve("Local").resolve("runtime")));
                    } catch (IOException ignored) { }
                }
            }
        } else if (os.contains("mac")) {
            roots.add(Path.of("/Library/Java/JavaVirtualMachines"));
        } else {
            roots.add(Path.of("/usr/lib/jvm"));
            roots.add(Path.of("/opt/java"));
        }
        for (Path root : roots) {
            if (!Files.isDirectory(root)) continue;
            try (var stream = Files.list(root)) {
                for (Path child : stream.toList()) {
                    homes.add(child);
                    // the official Minecraft launcher nests them: runtime/<name>/<platform>/<name>
                    if (Files.isDirectory(child)) {
                        try (var inner = Files.list(child)) {
                            for (Path platform : inner.toList()) {
                                if (!Files.isDirectory(platform)) continue;
                                try (var deepest = Files.list(platform)) { deepest.forEach(homes::add); } catch (IOException ignored) { }
                            }
                        } catch (IOException ignored) { }
                    }
                }
            } catch (IOException ignored) { }
        }
        return homes.stream().filter(p -> Files.isDirectory(p)).toList();
    }

    public List<JavaRuntime> discoverRuntimes() {
        List<JavaRuntime> found = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        for (Path home : candidateJavaHomes()) {
            Optional<JavaRuntime> runtime = probe(home);
            if (runtime.isPresent() && seen.add(runtime.get().javaBinary().toAbsolutePath().normalize().toString())) found.add(runtime.get());
        }
        return found;
    }

    /** Accepts a Java home folder, or the path of the java executable itself. */
    public Optional<JavaRuntime> probe(Path path) {
        if (path == null) return Optional.empty();
        Path binary = executableIn(path);
        if (binary == null) return Optional.empty();
        // Every Java install has a "release" file that names its version: reading it takes a millisecond, where running
        // "java -version" took 100-300 ms per install, for every install on the PC, before every launch.
        Optional<JavaRuntime> described = fromReleaseFile(binary);
        if (described.isPresent()) return described;
        try {
            Process process = new ProcessBuilder(binary.toString(), "-version").redirectErrorStream(true).start();
            String output;
            try (InputStream in = process.getInputStream()) { output = new String(in.readNBytes(16_384), StandardCharsets.UTF_8); }
            if (!process.waitFor(15, java.util.concurrent.TimeUnit.SECONDS)) { process.destroyForcibly(); return Optional.empty(); }
            return parseVersionOutput(binary, output);
        } catch (IOException error) {
            return Optional.empty();
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
            return Optional.empty();
        }
    }

    private static Path executableIn(Path path) {
        boolean windows = System.getProperty("os.name", "").toLowerCase().contains("windows");
        if (Files.isRegularFile(path)) return Files.isExecutable(path) ? path : null;
        if (!Files.isDirectory(path)) return null;
        Path direct = path.resolve("bin").resolve(windows ? "java.exe" : "java");
        if (Files.isExecutable(direct)) return direct;
        Path mac = path.resolve("Contents/Home/bin/java");
        if (Files.isExecutable(mac)) return mac;
        // a folder that holds one extracted runtime (e.g. the zip's top folder)
        return null;
    }

    private static final Pattern RELEASE_VERSION = Pattern.compile("(?m)^JAVA_VERSION=\"?(\\d+)(?:\\.(\\d+))?([^\"\\r\\n]*)\"?");
    private static final Pattern RELEASE_ARCH = Pattern.compile("(?m)^OS_ARCH=\"?([^\"\\r\\n]*)\"?");

    /** The version and bitness from {@code <java home>/release} (bin/java -> home), or empty when it has none. */
    private static Optional<JavaRuntime> fromReleaseFile(Path binary) {
        try {
            Path bin = binary.toAbsolutePath().getParent();
            Path home = bin == null ? null : bin.getParent();
            if (home == null) return Optional.empty();
            Path release = home.resolve("release");
            if (!Files.isRegularFile(release) || Files.size(release) > 65_536) return Optional.empty();
            String text = Files.readString(release, StandardCharsets.ISO_8859_1);
            Matcher version = RELEASE_VERSION.matcher(text), arch = RELEASE_ARCH.matcher(text);
            if (!version.find() || !arch.find()) return Optional.empty();
            int major = Integer.parseInt(version.group(1));
            if (major == 1 && version.group(2) != null) major = Integer.parseInt(version.group(2));        // 1.8.0_392 -> 8
            String full = version.group(1) + (version.group(2) != null ? "." + version.group(2) : "") + version.group(3);
            String a = arch.group(1).toLowerCase(java.util.Locale.ROOT);
            return Optional.of(new JavaRuntime(binary, major, full, a.contains("64")));
        } catch (IOException | RuntimeException error) {
            return Optional.empty();
        }
    }

    private Optional<JavaRuntime> parseVersionOutput(Path binary, String output) {
        Matcher matcher = VERSION.matcher(output);
        if (!matcher.find()) return Optional.empty();
        try {
            int major = Integer.parseInt(matcher.group(1));
            if (major == 1 && matcher.group(2) != null) major = Integer.parseInt(matcher.group(2));      // 1.8.0 -> 8
            return Optional.of(new JavaRuntime(binary, major, matcher.group(0).replaceAll("^version \"|\"$", ""), output.contains("64-Bit")));
        } catch (NumberFormatException error) {
            return Optional.empty();
        }
    }

    /** A runtime of at least this major version (the closest one, 64-bit preferred); downloads a Temurin JRE when none is installed. */
    public Optional<JavaRuntime> findCompatible(int required) {
        Optional<JavaRuntime> installed = best(discoverRuntimes(), required);
        if (installed.isPresent()) return installed;
        try {
            Path home = downloadTemurin(required);
            Optional<JavaRuntime> fresh = probe(home);
            if (fresh.isPresent() && fresh.get().majorVersion() >= required) return fresh;
        } catch (IOException | RuntimeException error) {
            System.err.println("Could not download Java: " + error);
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
        }
        return Optional.empty();
    }

    private static Optional<JavaRuntime> best(List<JavaRuntime> runtimes, int required) {
        return runtimes.stream().filter(r -> r.majorVersion() >= required)
                .min(Comparator.comparingInt((JavaRuntime r) -> r.is64Bit() ? 0 : 1).thenComparingInt(JavaRuntime::majorVersion));
    }

    public static String describeIncompatibility(int required, JavaRuntime found) {
        String base = found == null
                ? "Krovex could not find Java " + required + " on this PC and could not download it."
                : "Java " + found.majorVersion() + " is too old: Minecraft needs Java " + required + " or newer.";
        return base + " Check your internet connection and try again, or install Temurin " + required
                + " from adoptium.net and restart the launcher.";
    }

    // ------------------------------------------------------------------ automatic download

    private static int downloadMajor(int required) {
        if (required <= 8) return 8;
        if (required <= 11) return 11;
        if (required <= 17) return 17;
        if (required <= 21) return 21;
        return 25;
    }

    /** Downloads (once) a Temurin JRE for this requirement into the runtimes folder and returns its home folder. */
    private static synchronized Path downloadTemurin(int required) throws IOException, InterruptedException {
        String os = System.getProperty("os.name", "").toLowerCase();
        String arch = System.getProperty("os.arch", "").toLowerCase();
        if (!os.contains("windows") || !(arch.contains("amd64") || arch.contains("x86_64"))) {
            throw new IOException("Automatic Java download is only available on 64-bit Windows.");
        }
        int major = downloadMajor(required);
        Path runtimes = runtimesDir();
        Files.createDirectories(runtimes);
        HttpClient client = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL).connectTimeout(Duration.ofSeconds(20)).build();
        String api = "https://api.adoptium.net/v3/assets/latest/" + major + "/hotspot?os=windows&architecture=x64&image_type=jre&vendor=eclipse";
        HttpResponse<String> listing = client.send(HttpRequest.newBuilder(URI.create(api)).timeout(Duration.ofSeconds(30)).build(),
                HttpResponse.BodyHandlers.ofString());
        if (listing.statusCode() != 200) throw new IOException("Adoptium answered " + listing.statusCode());
        if (!(Json.parse(listing.body()) instanceof List<?> assets) || assets.isEmpty()) throw new IOException("No Java " + major + " build found.");
        String link = null, checksum = null, name = null;
        if (assets.get(0) instanceof Map<?, ?> asset && asset.get("binary") instanceof Map<?, ?> binary
                && binary.get("package") instanceof Map<?, ?> pkg) {
            link = pkg.get("link") instanceof String s ? s : null;
            checksum = pkg.get("checksum") instanceof String s ? s : null;
            name = pkg.get("name") instanceof String s ? s : null;
        }
        if (link == null || checksum == null || name == null || !name.endsWith(".zip") || !link.startsWith("https://")) {
            throw new IOException("Unexpected answer from Adoptium.");
        }
        String folder = "temurin-" + major + "-" + name.substring(0, name.length() - 4).replaceAll("[^A-Za-z0-9._+-]", "_");
        Path target = runtimes.resolve(folder);
        if (executableIn(target) != null) return target;

        Path zip = Files.createTempFile(runtimes, "download-", ".zip");
        Path staging = Files.createTempDirectory(runtimes, "unpack-");
        try {
            HttpResponse<InputStream> response = client.send(HttpRequest.newBuilder(URI.create(link)).timeout(Duration.ofMinutes(10)).build(),
                    HttpResponse.BodyHandlers.ofInputStream());
            if (response.statusCode() != 200) throw new IOException("Download answered " + response.statusCode());
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            try (InputStream in = response.body(); var out = Files.newOutputStream(zip)) {
                byte[] buffer = new byte[256 * 1024];
                for (int read; (read = in.read(buffer)) > 0;) { digest.update(buffer, 0, read); out.write(buffer, 0, read); }
            }
            if (!java.util.HexFormat.of().formatHex(digest.digest()).equalsIgnoreCase(checksum)) throw new IOException("The Java download did not match its checksum.");
            try (ZipInputStream in = new ZipInputStream(Files.newInputStream(zip))) {
                for (ZipEntry entry; (entry = in.getNextEntry()) != null;) {
                    Path out = staging.resolve(entry.getName()).normalize();
                    if (!out.startsWith(staging)) throw new IOException("Unsafe path in the Java download.");
                    if (entry.isDirectory()) { Files.createDirectories(out); continue; }
                    Files.createDirectories(out.getParent());
                    Files.copy(in, out, StandardCopyOption.REPLACE_EXISTING);
                }
            }
            Path top = staging;
            try (var children = Files.list(staging)) {
                List<Path> list = children.toList();
                if (list.size() == 1 && Files.isDirectory(list.get(0))) top = list.get(0);
            }
            if (executableIn(top) == null) throw new IOException("The Java download had no java.exe.");
            Files.move(top, target, StandardCopyOption.REPLACE_EXISTING);
            return target;
        } catch (java.security.NoSuchAlgorithmException error) {
            throw new IOException(error);
        } finally {
            Files.deleteIfExists(zip);
            deleteTree(staging);
        }
    }

    private static void deleteTree(Path root) {
        try (var walk = Files.walk(root)) {
            walk.sorted(Comparator.reverseOrder()).forEach(p -> { try { Files.deleteIfExists(p); } catch (IOException ignored) { } });
        } catch (IOException ignored) { }
    }
}
