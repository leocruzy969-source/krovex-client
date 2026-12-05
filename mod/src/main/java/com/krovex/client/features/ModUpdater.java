package com.krovex.client.features;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;

import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyFactory;
import java.security.Signature;
import java.security.spec.X509EncodedKeySpec;
import java.time.Duration;
import java.util.Base64;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipFile;

/**
 * Keeps a hand-installed Krovex mod jar up to date (players who use the mod in another launcher). Once per game
 * start it reads the public version.json of the releases repo; if a newer mod is out it downloads the jar and its
 * signature, checks the signature with the Krovex update key (the same key the launcher's updates use) and that
 * the jar really is that newer version, and stages it. The swap happens AFTER the game has closed (Windows locks a
 * running jar): a small hidden helper waits for this game process to end, removes the old jar and puts the new one
 * in the mods folder. Jars the Krovex launcher manages are skipped (the launcher updates those itself).
 * Nothing personal is sent: two plain downloads from GitHub.
 */
public final class ModUpdater {
    public static final String ID = "auto-update";
    private static final String BASE = "https://raw.githubusercontent.com/leocruzy969-source/krovex-releases/main/";
    private static final String PUBLIC_KEY = "MIIBojANBgkqhkiG9w0BAQEFAAOCAY8AMIIBigKCAYEAzq9c+piXoohZOq1+QAJCK2ZKiFu4XYsBzTVBDth5GGMXEyLp/ArwyqsmHVxomOKkmzr6f7eYxWr3Og5Cbbmfn9An/w1WRSyE3mRfg+OfEuMePs9hHhu0Vv6aFjtNWwfWCu9aiKs7b7NsaEQntxq9Y7OBzbvT0CtQXNRy024N4BQpOAPOPxp8nyjLEQdLsvJqNRpcYnzAjDAHyUzV9qKI5QeCGZrFXlGqANbZqnjMUeuddt0JNL0RfmLUMvEpRnGBjmqkAseSFUzbVkHFCFUckhK01KEesdwbajqcwfqb7m6GGwtTwIrmWytwhdZhYRfRXJFxF59JhJiEGJhR2DcYBzIRMcU78GT2L4Ii+4OdSP8NZMFyMlGhz6FhaFLJKdG1Eh5kO0yvsay30Xe5nbBlql8Ymow/c4frAXrN96jI2aUYnnCwwQONxQxWysWoomQfoznw+BPyD0kdhSnYOZS2K7YFM/V1KE9Hrycs3+3g8I71t9rsqLzMCC8POxe17kIZAgMBAAE=";
    private static final Pattern MOD_VERSION = Pattern.compile("\"mod\"\\s*:\\s*\"([0-9.]+)\"");
    private static final Pattern JAR_VERSION = Pattern.compile("\"version\"\\s*:\\s*\"([0-9.]+)\"");

    private static long firstTick;
    private static boolean started;

    private ModUpdater() {}

    public static void tick(MinecraftClient client) {
        if (started) return;
        long now = System.currentTimeMillis();
        if (firstTick == 0) firstTick = now;
        if (now - firstTick < 15_000) return;          // let the game finish starting first
        started = true;
        if (!Features.on(ID)) return;
        Thread t = new Thread(ModUpdater::check, "Krovex mod updater");
        t.setDaemon(true);
        t.start();
    }

    private static void log(String msg, Object... args) {
        org.slf4j.LoggerFactory.getLogger("krovex-client").info("Krovex updater: " + msg, args);
    }

    private static void check() {
        try {
            var self = FabricLoader.getInstance().getModContainer("krovex-client").orElse(null);
            if (self == null) return;
            String current = self.getMetadata().getVersion().getFriendlyString();
            Path jar = self.getOrigin().getPaths().stream().filter(p -> p.toString().endsWith(".jar")).findFirst().orElse(null);
            if (jar == null || !Files.isRegularFile(jar)) { log("not running from a jar, skipped"); return; }
            String where = jar.toAbsolutePath().toString().replace('\\', '/').toLowerCase();
            if (where.contains("/managed-mods/")) { log("jar is managed by the Krovex launcher, skipped"); return; }

            HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).followRedirects(HttpClient.Redirect.NORMAL).build();
            String info = new String(get(http, BASE + "version.json"), StandardCharsets.UTF_8);
            Matcher m = MOD_VERSION.matcher(info);
            if (!m.find()) return;
            String latest = m.group(1);
            if (compare(latest, current) <= 0) { log("up to date ({})", current); return; }

            byte[] data = get(http, BASE + "downloads/Krovex-Client.jar");
            byte[] sig = get(http, BASE + "downloads/Krovex-Client.jar.sig");
            // the .sig file is base64 text (publish-site writes it that way, like the launcher update signatures); raw bytes also work
            String sigText = new String(sig, StandardCharsets.US_ASCII).trim();
            if (sigText.matches("[A-Za-z0-9+/=\\s]+")) sig = Base64.getMimeDecoder().decode(sigText);
            Signature verifier = Signature.getInstance("SHA256withRSA");
            verifier.initVerify(KeyFactory.getInstance("RSA").generatePublic(new X509EncodedKeySpec(Base64.getDecoder().decode(PUBLIC_KEY))));
            verifier.update(data);
            if (!verifier.verify(sig)) { log("update {} has no valid signature, ignored", latest); return; }

            Path dir = FabricLoader.getInstance().getConfigDir().resolve("krovex-client").resolve("update");
            Files.createDirectories(dir);
            Path staged = dir.resolve("Krovex-Client-1.21.11-" + latest + ".jar");
            Files.write(staged, data);
            String inside = jarVersion(staged);
            if (inside == null || compare(inside, current) <= 0) { Files.deleteIfExists(staged); log("downloaded jar is not newer ({}), ignored", inside); return; }

            Path target = jar.resolveSibling("Krovex-Client-1.21.11-" + inside + ".jar");
            if (!scheduleSwap(dir, staged, jar, target)) return;
            log("{} downloaded, it replaces {} when the game closes", inside, current);
            MinecraftClient mc = MinecraftClient.getInstance();
            mc.execute(() -> net.minecraft.client.toast.SystemToast.show(mc.getToastManager(),
                    net.minecraft.client.toast.SystemToast.Type.PERIODIC_NOTIFICATION,
                    net.minecraft.text.Text.literal("Krovex " + inside + " is ready"),
                    net.minecraft.text.Text.literal("It installs when you close the game.")));
        } catch (Exception e) {
            log("check failed: {}", e.toString());
        }
    }

    private static byte[] get(HttpClient http, String url) throws Exception {
        var req = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(60)).header("User-Agent", "Krovex-Client").GET().build();
        HttpResponse<byte[]> r = http.send(req, HttpResponse.BodyHandlers.ofByteArray());
        if (r.statusCode() != 200) throw new IllegalStateException("HTTP " + r.statusCode() + " for " + url);
        return r.body();
    }

    private static String jarVersion(Path jar) {
        try (ZipFile zip = new ZipFile(jar.toFile())) {
            var e = zip.getEntry("fabric.mod.json");
            if (e == null) return null;
            try (InputStream in = zip.getInputStream(e)) {
                String json = new String(in.readAllBytes(), StandardCharsets.UTF_8);
                if (!json.contains("\"krovex-client\"")) return null;
                Matcher m = JAR_VERSION.matcher(json);
                return m.find() ? m.group(1) : null;
            }
        } catch (Exception e) {
            return null;
        }
    }

    /** Dotted version numbers compared number by number (0.1.100 > 0.1.99). */
    static int compare(String a, String b) {
        String[] x = a.split("\\."), y = b.split("\\.");
        for (int i = 0; i < Math.max(x.length, y.length); i++) {
            int p = i < x.length ? parse(x[i]) : 0, q = i < y.length ? parse(y[i]) : 0;
            if (p != q) return Integer.compare(p, q);
        }
        return 0;
    }

    private static int parse(String s) {
        try { return Integer.parseInt(s.replaceAll("[^0-9]", "")); } catch (NumberFormatException e) { return 0; }
    }

    private static String ps(Path p) { return "'" + p.toAbsolutePath().toString().replace("'", "''") + "'"; }

    /** Writes and starts the helper that swaps the jar once this game process has ended. */
    private static boolean scheduleSwap(Path dir, Path staged, Path oldJar, Path newJar) throws Exception {
        long pid = ProcessHandle.current().pid();
        boolean windows = System.getProperty("os.name", "").toLowerCase().contains("win");
        if (!windows) {
            // other systems allow replacing an open jar: do it when the JVM shuts down
            Runtime.getRuntime().addShutdownHook(new Thread(() -> {
                try {
                    Files.deleteIfExists(oldJar);
                    Files.move(staged, newJar, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                } catch (Exception ignored) { }
            }, "Krovex update swap"));
            return true;
        }
        Path script = dir.resolve("apply-update.ps1");
        String body = "$ErrorActionPreference = 'SilentlyContinue'\r\n"
                + "$p = Get-Process -Id " + pid + " -ErrorAction SilentlyContinue\r\n"
                + "if ($p) { $p.WaitForExit() }\r\n"
                + "$old = " + ps(oldJar) + "; $new = " + ps(newJar) + "; $staged = " + ps(staged) + "\r\n"
                + "if (-not (Test-Path -LiteralPath $staged)) { exit }\r\n"
                + "for ($i = 0; $i -lt 60; $i++) {\r\n"
                + "  if (Test-Path -LiteralPath $old) { Remove-Item -LiteralPath $old -Force }\r\n"
                + "  if (-not (Test-Path -LiteralPath $old)) { Move-Item -LiteralPath $staged -Destination $new -Force; exit }\r\n"
                + "  Start-Sleep -Seconds 1\r\n"
                + "}\r\n";
        Files.writeString(script, body, StandardCharsets.UTF_8);
        String command = "powershell.exe -NoProfile -ExecutionPolicy Bypass -WindowStyle Hidden -File \"" + script.toAbsolutePath() + "\"";
        // started through WMI so it is not a child of the game (some launchers end every child when the game ends)
        // and through wscript, which has no console window to flash
        Path vbs = dir.resolve("apply-update.vbs");
        String vb = "Set s = GetObject(\"winmgmts:\\\\.\\root\\cimv2:Win32_ProcessStartup\").SpawnInstance_\r\n"
                + "s.ShowWindow = 0\r\n"
                + "Set p = GetObject(\"winmgmts:\\\\.\\root\\cimv2:Win32_Process\")\r\n"
                + "p.Create \"" + command.replace("\"", "\"\"") + "\", Null, s, id\r\n";
        Files.writeString(vbs, "\uFEFF" + vb, StandardCharsets.UTF_16LE);   // BOM: wscript then reads it as Unicode (paths with any letters)
        try {
            new ProcessBuilder("wscript.exe", "//B", "//Nologo", vbs.toAbsolutePath().toString()).start().waitFor(20, java.util.concurrent.TimeUnit.SECONDS);
            return true;
        } catch (Exception e) {
            log("wscript failed ({}), using PowerShell", e.toString());
        }
        String launch = "$si = New-CimInstance -ClassName Win32_ProcessStartup -ClientOnly -Property @{ShowWindow=[uint16]0}; "
                + "Invoke-CimMethod -ClassName Win32_Process -MethodName Create -Arguments @{CommandLine='" + command.replace("'", "''") + "'; ProcessStartupInformation=$si} | Out-Null";
        new ProcessBuilder("powershell.exe", "-NoProfile", "-WindowStyle", "Hidden", "-Command", launch).start().waitFor(20, java.util.concurrent.TimeUnit.SECONDS);
        return true;
    }
}
