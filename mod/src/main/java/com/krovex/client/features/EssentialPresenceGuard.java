package com.krovex.client.features;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.entrypoint.PreLaunchEntrypoint;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Makes the Krovex Discord status the one people see: Essential sets its own Discord activity from the same game, so while
 * the Krovex "Discord Rich Presence" module is on, Essential's "Set activity status on Discord" option
 * ({@code essential/config.toml}, {@code set_activity_status_on_discord}) is switched off before Essential starts.
 * A marker file remembers that Krovex did it, so turning the Krovex module off gives Essential its status back on the next
 * start. Runs as a preLaunch entrypoint (before any mod initialises); any problem is ignored.
 */
public final class EssentialPresenceGuard implements PreLaunchEntrypoint {
    private static final Pattern OPTION = Pattern.compile("(set_activity_status_on_discord\\s*=\\s*)(true|false)");

    @Override
    public void onPreLaunch() {
        try {
            Path game = FabricLoader.getInstance().getGameDir();
            Path toml = game.resolve("essential").resolve("config.toml");
            Path marker = FabricLoader.getInstance().getConfigDir().resolve("krovex-client").resolve("essential-discord-off.marker");
            if (!Files.isRegularFile(toml)) return;
            String text = Files.readString(toml, StandardCharsets.UTF_8);
            Matcher m = OPTION.matcher(text);
            if (!m.find()) return;
            boolean essentialOn = m.group(2).equals("true");
            if (krovexPresenceOn()) {
                if (essentialOn) {
                    Files.writeString(toml, m.replaceFirst("$1false"), StandardCharsets.UTF_8);
                    Files.createDirectories(marker.getParent());
                    Files.writeString(marker, "Krovex switched Essential's Discord status off; it is switched back on when the Krovex one is off.\n");
                }
            } else if (Files.exists(marker)) {
                if (!essentialOn) Files.writeString(toml, m.replaceFirst("$1true"), StandardCharsets.UTF_8);
                Files.deleteIfExists(marker);
            }
        } catch (Exception ignored) {
        }
    }

    /** The module switch (default on) and the launcher's Privacy switch, read straight from the files. */
    private static boolean krovexPresenceOn() {
        boolean module = true;
        try {
            Path file = FabricLoader.getInstance().getConfigDir().resolve("krovex-client").resolve("modules.json");
            if (Files.isRegularFile(file)) {
                JsonElement root = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8));
                for (JsonElement e : root.getAsJsonObject().getAsJsonArray("modules")) {
                    var o = e.getAsJsonObject();
                    if ("discord-rpc".equals(o.get("moduleId").getAsString()) && o.has("enabled")) module = o.get("enabled").getAsBoolean();
                }
            }
        } catch (Exception ignored) {
        }
        if (!module) return false;
        String env = System.getenv("KROVEX_HOME");
        Path home = env != null && !env.isBlank() ? Path.of(env) : Path.of(System.getProperty("user.home"), ".krovex");
        java.util.Properties p = new java.util.Properties();
        try (var in = Files.newInputStream(home.resolve("launcher-settings.properties"))) {
            p.load(in);
            return !"false".equalsIgnoreCase(p.getProperty("discord.presence", "true").strip());
        } catch (Exception missing) {
            return true;
        }
    }
}
